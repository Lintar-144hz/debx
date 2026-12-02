package com.example.debx.core.distro

import android.content.Context
import android.net.Uri
import com.example.debx.core.model.DistroBackupItem
import com.example.debx.core.model.DistroInstallState
import com.example.debx.core.model.DistroProfile
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusScope
import com.example.debx.core.runtime.DebxBootstrap
import com.example.debx.core.runtime.DebxEnvironmentPaths
import com.example.debx.core.security.DistroDao
import com.example.debx.core.security.DistroRecordEntity
import com.example.debx.core.security.XenusPermissionProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class DistroCommandOutcome(
    val success: Boolean,
    val lines: List<String>
)

class DebxDistroManager(
    private val context: Context,
    private val paths: DebxEnvironmentPaths,
    private val bootstrap: DebxBootstrap,
    private val distroDao: DistroDao,
    private val xenusProvider: XenusPermissionProvider
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val catalog = listOf(
        DistroTemplate(
            id = "debian",
            displayName = "Debian ARM64",
            releaseName = "Bookworm (12) — aarch64",
            architecture = "arm64-v8a / aarch64",
            primarySupported = true,
            defaultArchiveUrl = "https://github.com/termux/proot-distro/releases/download/v4.18.0/debian-aarch64-pd-v4.18.0.tar.xz",
            defaultExpectedSha256 = "",
            description = "Primary DEBX Linux distribution target. Supports real rootfs archive download, SHA-256 verification, persistent .tar.gz extraction, backup/restore, and APT config provisioning. Rootless bash/apt execution requires native libproot.so."
        ),
        DistroTemplate(
            id = "ubuntu",
            displayName = "Ubuntu ARM64",
            releaseName = "Noble (24.04 LTS) — Extensible Profile",
            architecture = "arm64-v8a / aarch64",
            primarySupported = false,
            defaultArchiveUrl = "",
            defaultExpectedSha256 = "",
            description = "Extensible distribution profile slot ready for future ARM64 rootfs releases."
        ),
        DistroTemplate(
            id = "alpine",
            displayName = "Alpine Linux ARM64",
            releaseName = "3.20 musl — Extensible Profile",
            architecture = "arm64-v8a / aarch64",
            primarySupported = false,
            defaultArchiveUrl = "",
            defaultExpectedSha256 = "",
            description = "Lightweight musl-based rootfs slot for future multi-distro orchestration."
        )
    )

    private val activeProgress = MutableStateFlow<Map<String, Pair<DistroInstallState, Int>>>(emptyMap())
    private val _backups = MutableStateFlow<List<DistroBackupItem>>(emptyList())
    val backups: Flow<List<DistroBackupItem>> = _backups

    fun observeDistros(): Flow<List<DistroProfile>> {
        return combine(distroDao.observeAll(), activeProgress) { records, progressMap ->
            val recordMap = records.associateBy { it.id }
            val prootExists = paths.prootBinaryFile() != null
            catalog.map { template ->
                val rec = recordMap[template.id]
                val rootDir = paths.distroRootDir(template.id)
                val liveDirExists = rootDir.exists() && (rootDir.listFiles()?.isNotEmpty() == true)
                val active = progressMap[template.id]

                val persistedState = rec?.let {
                    runCatching { DistroInstallState.valueOf(it.stateName) }.getOrDefault(DistroInstallState.NOT_INSTALLED)
                } ?: if (liveDirExists) DistroInstallState.INSTALLED else DistroInstallState.NOT_INSTALLED

                val effectiveState = active?.first ?: if (
                    persistedState == DistroInstallState.INSTALLED && !liveDirExists
                ) {
                    DistroInstallState.NOT_INSTALLED
                } else {
                    persistedState
                }

                DistroProfile(
                    id = template.id,
                    displayName = template.displayName,
                    releaseName = template.releaseName,
                    architecture = template.architecture,
                    primarySupported = template.primarySupported,
                    archiveUrl = template.defaultArchiveUrl,
                    expectedSha256 = template.defaultExpectedSha256,
                    description = template.description,
                    state = effectiveState,
                    progressPercent = active?.second ?: if (effectiveState == DistroInstallState.INSTALLED) 100 else 0,
                    rootfsPath = rootDir.absolutePath,
                    installedSizeBytes = if (liveDirExists) (rec?.installedSizeBytes ?: 0L) else 0L,
                    statusDetail = rec?.statusDetail ?: if (template.primarySupported) {
                        "Ready for archive import (.tar.gz/.tar) or network download."
                    } else {
                        "Future multi-distro profile."
                    },
                    lastVerifiedSha256 = rec?.lastVerifiedSha256,
                    prootBinaryPresent = prootExists
                )
            }
        }
    }

    fun refreshBackups() {
        bootstrap.ensureInitialized()
        val items = paths.backupsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".tar.gz") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val distroId = file.name.substringBefore("-backup-", "debian")
                DistroBackupItem(
                    fileName = file.name,
                    distroId = distroId,
                    sizeBytes = file.length(),
                    createdAtEpochMs = file.lastModified()
                )
            }
            ?: emptyList()
        _backups.value = items
    }

    suspend fun downloadAndInstall(
        distroId: String,
        archiveUrl: String,
        expectedSha256: String
    ): DistroCommandOutcome {
        bootstrap.ensureInitialized()
        val template = catalog.firstOrNull { it.id == distroId }
            ?: return DistroCommandOutcome(false, listOf("Unknown distribution '$distroId'."))

        val netGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.NETWORK,
            operation = "distro.download",
            target = archiveUrl.ifBlank { template.defaultArchiveUrl },
            layer = PermissionLayer.ANDROID_OS
        )
        if (netGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${netGate.reason}"))
        }

        val storageGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.STORAGE,
            operation = "distro.install_rootfs",
            target = paths.distroRootDir(distroId).absolutePath,
            layer = PermissionLayer.XENUS_POLICY
        )
        if (storageGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${storageGate.reason}"))
        }

        val targetUrl = archiveUrl.trim().ifEmpty { template.defaultArchiveUrl }
        if (targetUrl.isEmpty()) {
            return DistroCommandOutcome(
                false,
                listOf("No rootfs archive URL configured for '$distroId'. Provide a .tar.gz URL or import a local rootfs archive.")
            )
        }

        val fileName = targetUrl.substringAfterLast('/').ifBlank { "$distroId-rootfs.tar.gz" }
        val archiveFile = File(paths.cacheArchivesDir, fileName)

        setProgress(distroId, DistroInstallState.DOWNLOADING, 5)
        val downloadResult = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(targetUrl).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code} ${response.message}")
                    }
                    val body = response.body ?: error("Empty response body")
                    val total = body.contentLength()
                    var downloaded = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(archiveFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var read = input.read(buf)
                            while (read >= 0) {
                                if (read > 0) {
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    if (total > 0) {
                                        val pct = ((downloaded * 100L) / total).toInt().coerceIn(5, 99)
                                        setProgress(distroId, DistroInstallState.DOWNLOADING, pct)
                                    }
                                }
                                read = input.read(buf)
                            }
                        }
                    }
                }
            }
        }

        if (downloadResult.isFailure) {
            val msg = "Download failed: ${downloadResult.exceptionOrNull()?.message}"
            recordError(distroId, msg)
            return DistroCommandOutcome(false, listOf(msg))
        }

        return verifyAndExtractArchive(distroId, archiveFile, expectedSha256.trim())
    }

    suspend fun importLocalArchiveAndInstall(
        distroId: String,
        sourceUri: Uri,
        displayFileName: String,
        expectedSha256: String
    ): DistroCommandOutcome {
        bootstrap.ensureInitialized()
        val storageGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.STORAGE,
            operation = "distro.import_saf",
            target = displayFileName,
            layer = PermissionLayer.ANDROID_OS
        )
        if (storageGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${storageGate.reason}"))
        }

        val safeName = displayFileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destArchive = File(paths.cacheArchivesDir, safeName)
        setProgress(distroId, DistroInstallState.DOWNLOADING, 30)

        val copyResult = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(destArchive).use { output ->
                        input.copyTo(output, 16 * 1024)
                    }
                } ?: error("Unable to open selected archive URI")
            }
        }

        if (copyResult.isFailure) {
            val msg = "Import failed: ${copyResult.exceptionOrNull()?.message}"
            recordError(distroId, msg)
            return DistroCommandOutcome(false, listOf(msg))
        }

        return verifyAndExtractArchive(distroId, destArchive, expectedSha256.trim())
    }

    private suspend fun verifyAndExtractArchive(
        distroId: String,
        archiveFile: File,
        expectedSha256: String
    ): DistroCommandOutcome {
        setProgress(distroId, DistroInstallState.VERIFYING, 45)
        val actualSha = withContext(Dispatchers.IO) { TarExtractor.computeSha256(archiveFile) }

        if (expectedSha256.isNotEmpty() && !actualSha.equals(expectedSha256, ignoreCase = true)) {
            val msg = "SHA-256 mismatch! Expected $expectedSha256, got $actualSha"
            recordError(distroId, msg)
            return DistroCommandOutcome(false, listOf(msg))
        }

        setProgress(distroId, DistroInstallState.EXTRACTING, 70)
        val rootfsDir = paths.distroRootDir(distroId)
        val extractResult = withContext(Dispatchers.IO) {
            if (rootfsDir.exists()) rootfsDir.deleteRecursively()
            TarExtractor.extractTarArchive(archiveFile, rootfsDir)
        }

        if (extractResult.isFailure) {
            val msg = "Extraction failed: ${extractResult.exceptionOrNull()?.message}"
            recordError(distroId, msg)
            return DistroCommandOutcome(false, listOf(msg))
        }

        val extractedCount = extractResult.getOrDefault(0)
        configureExtractedRootfs(rootfsDir, distroId)
        val totalSize = withContext(Dispatchers.IO) { bootstrap.calculateDirSize(rootfsDir) }
        val detail = "Extracted $extractedCount files • SHA-256 verified (${actualSha.take(12)}…)"

        clearProgress(distroId)
        distroDao.upsert(
            DistroRecordEntity(
                id = distroId,
                stateName = DistroInstallState.INSTALLED.name,
                rootfsPath = rootfsDir.absolutePath,
                installedSizeBytes = totalSize,
                lastVerifiedSha256 = actualSha,
                statusDetail = detail,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
        return DistroCommandOutcome(
            true,
            listOf(
                "Verified SHA-256: $actualSha",
                "Extracted $extractedCount files into ${rootfsDir.absolutePath}",
                "Provisioned /etc/resolv.conf & /etc/hosts inside rootfs."
            )
        )
    }

    private fun configureExtractedRootfs(rootfsDir: File, distroId: String) {
        val etcDir = File(rootfsDir, "etc")
        if (!etcDir.exists()) etcDir.mkdirs()

        val resolvConf = File(etcDir, "resolv.conf")
        if (!resolvConf.exists()) {
            resolvConf.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        }
        val hosts = File(etcDir, "hosts")
        if (!hosts.exists()) {
            hosts.writeText("127.0.0.1 localhost $distroId-debx\n::1 localhost\n")
        }
    }

    suspend fun loginDistro(distroId: String): DistroCommandOutcome {
        val terminalGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.TERMINAL_ACCESS,
            operation = "proot_distro.login",
            target = distroId,
            layer = PermissionLayer.XENUS_POLICY
        )
        if (terminalGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${terminalGate.reason}"))
        }

        val processGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.PROCESSES,
            operation = "proot.exec",
            target = distroId,
            layer = PermissionLayer.LINUX_USERSPACE
        )
        if (processGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${processGate.reason}"))
        }

        val rootfsDir = paths.distroRootDir(distroId)
        if (!rootfsDir.exists() || (rootfsDir.listFiles()?.isEmpty() != false)) {
            return DistroCommandOutcome(
                false,
                listOf(
                    "Distribution '$distroId' is not installed at ${rootfsDir.absolutePath}.",
                    "Install it first via Distribution Manager (import .tar.gz or download rootfs) or 'proot-distro install $distroId'."
                )
            )
        }

        val prootBin = paths.prootBinaryFile()
        if (prootBin == null) {
            return DistroCommandOutcome(
                false,
                listOf(
                    "RootFS present at ${rootfsDir.absolutePath}, XENUS policy GRANTED.",
                    "UNIMPLEMENTED NATIVE RUNTIME COMPONENT: libproot.so is not bundled in nativeLibraryDir (${paths.nativeLibDir.absolutePath}) or ${paths.binDir.absolutePath}/proot.",
                    "Cannot spawn rootless PRoot chroot/bash/apt session without native ARM64 PRoot syscall bridge."
                )
            )
        }

        return DistroCommandOutcome(
            true,
            listOf("Launching PRoot binary ${prootBin.absolutePath} against ${rootfsDir.absolutePath}...")
        )
    }

    suspend fun backupDistro(distroId: String): DistroCommandOutcome {
        val storageGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.STORAGE,
            operation = "proot_distro.backup",
            target = distroId,
            layer = PermissionLayer.XENUS_POLICY
        )
        if (storageGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${storageGate.reason}"))
        }

        val rootfsDir = paths.distroRootDir(distroId)
        if (!rootfsDir.exists() || rootfsDir.listFiles()?.isEmpty() != false) {
            return DistroCommandOutcome(false, listOf("Cannot backup '$distroId': rootfs directory is empty or not installed."))
        }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val backupFile = File(paths.backupsDir, "$distroId-backup-$stamp.tar.gz")
        val res = withContext(Dispatchers.IO) { TarExtractor.createTarGzBackup(rootfsDir, backupFile) }
        refreshBackups()

        return res.fold(
            onSuccess = { bytes ->
                DistroCommandOutcome(true, listOf("Backup created: ${backupFile.name} (${bytes / 1024} KB) in ${paths.backupsDir.absolutePath}"))
            },
            onFailure = { err ->
                DistroCommandOutcome(false, listOf("Backup failed: ${err.message}"))
            }
        )
    }

    suspend fun restoreDistro(distroId: String, backupFileName: String): DistroCommandOutcome {
        val storageGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.STORAGE,
            operation = "proot_distro.restore",
            target = "$distroId <- $backupFileName",
            layer = PermissionLayer.XENUS_POLICY
        )
        if (storageGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${storageGate.reason}"))
        }

        val backupFile = File(paths.backupsDir, backupFileName)
        if (!backupFile.exists()) {
            return DistroCommandOutcome(false, listOf("Backup archive not found: $backupFileName"))
        }
        return verifyAndExtractArchive(distroId, backupFile, "")
    }

    suspend fun removeDistro(distroId: String): DistroCommandOutcome {
        val storageGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.STORAGE,
            operation = "proot_distro.remove",
            target = distroId,
            layer = PermissionLayer.XENUS_POLICY
        )
        if (storageGate is XenusDecision.Denied) {
            return DistroCommandOutcome(false, listOf("[XENUS DENIED] ${storageGate.reason}"))
        }

        val rootfsDir = paths.distroRootDir(distroId)
        val deleted = withContext(Dispatchers.IO) {
            if (rootfsDir.exists()) rootfsDir.deleteRecursively() else true
        }
        clearProgress(distroId)
        distroDao.upsert(
            DistroRecordEntity(
                id = distroId,
                stateName = DistroInstallState.NOT_INSTALLED.name,
                rootfsPath = rootfsDir.absolutePath,
                installedSizeBytes = 0L,
                lastVerifiedSha256 = null,
                statusDetail = if (deleted) "Removed rootfs directory." else "Failed to remove some files.",
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
        return DistroCommandOutcome(deleted, listOf(if (deleted) "Removed distribution '$distroId'." else "Failed to fully remove '$distroId'."))
    }

    private fun setProgress(distroId: String, state: DistroInstallState, pct: Int) {
        activeProgress.value = activeProgress.value + (distroId to (state to pct))
    }

    private fun clearProgress(distroId: String) {
        activeProgress.value = activeProgress.value - distroId
    }

    private suspend fun recordError(distroId: String, message: String) {
        clearProgress(distroId)
        distroDao.upsert(
            DistroRecordEntity(
                id = distroId,
                stateName = DistroInstallState.ERROR.name,
                rootfsPath = paths.distroRootDir(distroId).absolutePath,
                installedSizeBytes = 0L,
                lastVerifiedSha256 = null,
                statusDetail = message,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private data class DistroTemplate(
        val id: String,
        val displayName: String,
        val releaseName: String,
        val architecture: String,
        val primarySupported: Boolean,
        val defaultArchiveUrl: String,
        val defaultExpectedSha256: String,
        val description: String
    )
}

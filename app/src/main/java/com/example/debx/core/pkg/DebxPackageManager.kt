package com.example.debx.core.pkg

import com.example.debx.core.model.DebxPackage
import com.example.debx.core.model.PackageRepoEntry
import com.example.debx.core.model.PackageType
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusScope
import com.example.debx.core.runtime.DebxBootstrap
import com.example.debx.core.runtime.DebxEnvironmentPaths
import com.example.debx.core.security.PackageDao
import com.example.debx.core.security.PackageEntity
import com.example.debx.core.security.XenusPermissionProvider
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class PkgOperationResult(
    val success: Boolean,
    val lines: List<String>
)

class DebxPackageManager(
    private val paths: DebxEnvironmentPaths,
    private val bootstrap: DebxBootstrap,
    private val packageDao: PackageDao,
    private val xenusProvider: XenusPermissionProvider
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val _repos = MutableStateFlow(
        listOf(
            PackageRepoEntry(
                name = "debx-core",
                url = "https://debx-repo.invalid/packages/arm64",
                enabled = true,
                lastSyncStatus = "Not synced (custom mirror configurable)"
            )
        )
    )
    val repos: StateFlow<List<PackageRepoEntry>> = _repos.asStateFlow()

    fun observePackages(): Flow<List<DebxPackage>> = packageDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun initializeCatalog() {
        bootstrap.ensureInitialized()
        val seed = listOf(
            PackageEntity(
                name = "debx-base",
                version = "0.1.0",
                latestVersion = "0.1.0",
                architecture = "all",
                description = "DEBX base directory layout, profile scripts, and environment diagnostics.",
                repository = "debx-core",
                packageType = PackageType.META_CONFIG.name,
                installed = true,
                upgradeAvailable = false,
                installedAtEpochMs = System.currentTimeMillis()
            ),
            PackageEntity(
                name = "proot-distro",
                version = "4.18.0-debx1",
                latestVersion = "4.18.0-debx1",
                architecture = "all",
                description = "DEBX distribution manager CLI wrapper (install, login, remove, backup, restore).",
                repository = "debx-core",
                packageType = PackageType.DEBX_SCRIPT.name,
                installed = false,
                upgradeAvailable = false,
                installedAtEpochMs = null
            ),
            PackageEntity(
                name = "xenus-cli",
                version = "0.1.0",
                latestVersion = "0.1.0",
                architecture = "all",
                description = "CLI bridge to inspect XENUS permission layers and launch XENUS display requests.",
                repository = "debx-core",
                packageType = PackageType.DEBX_SCRIPT.name,
                installed = false,
                upgradeAvailable = false,
                installedAtEpochMs = null
            ),
            PackageEntity(
                name = "debx-tools",
                version = "0.1.0",
                latestVersion = "0.2.0",
                architecture = "all",
                description = "POSIX helper scripts for PATH inspection, checksum checks, and archive listing.",
                repository = "debx-core",
                packageType = PackageType.DEBX_SCRIPT.name,
                installed = true,
                upgradeAvailable = true,
                installedAtEpochMs = System.currentTimeMillis()
            ),
            PackageEntity(
                name = "proot",
                version = "5.4.0-arm64",
                latestVersion = "5.4.0-arm64",
                architecture = "arm64-v8a",
                description = "Rootless user-space chroot/mount/binfmt_misc emulator (requires native libproot.so).",
                repository = "debx-core",
                packageType = PackageType.NATIVE_ELF_REQUIRED.name,
                installed = paths.prootBinaryFile() != null,
                upgradeAvailable = false,
                installedAtEpochMs = if (paths.prootBinaryFile() != null) System.currentTimeMillis() else null
            ),
            PackageEntity(
                name = "bash",
                version = "5.2.32-arm64",
                latestVersion = "5.2.32-arm64",
                architecture = "arm64-v8a",
                description = "GNU Bourne Again SHell native ARM64 ELF binary (requires native repo artifact).",
                repository = "debx-core",
                packageType = PackageType.NATIVE_ELF_REQUIRED.name,
                installed = File(paths.binDir, "bash").exists(),
                upgradeAvailable = false,
                installedAtEpochMs = null
            ),
            PackageEntity(
                name = "curl",
                version = "8.10.1-arm64",
                latestVersion = "8.10.1-arm64",
                architecture = "arm64-v8a",
                description = "Command-line HTTP/HTTPS transfer tool (requires native ARM64 ELF artifact).",
                repository = "debx-core",
                packageType = PackageType.NATIVE_ELF_REQUIRED.name,
                installed = File(paths.binDir, "curl").exists(),
                upgradeAvailable = false,
                installedAtEpochMs = null
            ),
            PackageEntity(
                name = "xorg-server-debx",
                version = "0.1.0-arm64",
                latestVersion = "0.1.0-arm64",
                architecture = "arm64-v8a",
                description = "Integrated X11 display server bridge (native libxdebx.so pending compilation).",
                repository = "debx-core",
                packageType = PackageType.NATIVE_ELF_REQUIRED.name,
                installed = paths.x11ServerBinaryFile() != null,
                upgradeAvailable = false,
                installedAtEpochMs = null
            )
        )
        packageDao.insertAllIgnore(seed)
    }

    fun updateRepoUrl(newUrl: String) {
        val trimmed = newUrl.trim()
        if (trimmed.isEmpty()) return
        _repos.value = _repos.value.mapIndexed { idx, entry ->
            if (idx == 0) entry.copy(url = trimmed) else entry
        }
        val sourcesList = File(paths.debxEtcDir, "sources.list")
        sourcesList.writeText(
            buildString {
                appendLine("# DEBX Base Package Repositories")
                _repos.value.filter { it.enabled }.forEach {
                    appendLine("deb ${it.url} main core")
                }
            }
        )
    }

    suspend fun updateRepositories(): PkgOperationResult {
        initializeCatalog()
        val pkgGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.PACKAGE_MANAGEMENT,
            operation = "pkg.update",
            target = "repositories",
            layer = PermissionLayer.XENUS_POLICY
        )
        if (pkgGate is XenusDecision.Denied) {
            return PkgOperationResult(false, listOf("[XENUS DENIED] ${pkgGate.reason}"))
        }

        val netGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.NETWORK,
            operation = "network.repo_sync",
            target = _repos.value.firstOrNull()?.url ?: "none",
            layer = PermissionLayer.ANDROID_OS
        )
        if (netGate is XenusDecision.Denied) {
            return PkgOperationResult(false, listOf("[XENUS DENIED] ${netGate.reason}"))
        }

        val outputLines = mutableListOf<String>()
        val updatedRepos = mutableListOf<PackageRepoEntry>()

        for (repo in _repos.value) {
            if (!repo.enabled) {
                updatedRepos.add(repo)
                continue
            }
            outputLines.add("Hit/Probe: ${repo.url}")
            val probeStatus = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("${repo.url.trimEnd('/')}/Packages.json").head().build()
                    httpClient.newCall(req).execute().use { resp ->
                        "HTTP ${resp.code} ${resp.message}"
                    }
                }.getOrElse { err ->
                    "Unreachable (${err::class.simpleName}: ${err.message})"
                }
            }
            val now = System.currentTimeMillis()
            updatedRepos.add(repo.copy(lastSyncedEpochMs = now, lastSyncStatus = probeStatus))
            outputLines.add(" -> $probeStatus")
        }

        _repos.value = updatedRepos
        val metaFile = File(paths.pkgDbDir, "last-sync.txt")
        metaFile.writeText(outputLines.joinToString("\n"))
        outputLines.add("Local DEBX script/config catalog synced (${packageDao.getAllOnce().size} entries).")
        return PkgOperationResult(true, outputLines)
    }

    suspend fun upgradePackages(): PkgOperationResult {
        initializeCatalog()
        val gate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.PACKAGE_MANAGEMENT,
            operation = "pkg.upgrade",
            target = "installed-packages",
            layer = PermissionLayer.XENUS_POLICY
        )
        if (gate is XenusDecision.Denied) {
            return PkgOperationResult(false, listOf("[XENUS DENIED] ${gate.reason}"))
        }

        val upgradable = packageDao.getAllOnce().filter { it.installed && it.upgradeAvailable }
        if (upgradable.isEmpty()) {
            return PkgOperationResult(true, listOf("All installed DEBX packages are up to date."))
        }

        val lines = mutableListOf<String>()
        for (pkg in upgradable) {
            if (pkg.packageType == PackageType.NATIVE_ELF_REQUIRED.name) {
                lines.add("Held back ${pkg.name}: native ARM64 ELF binary repository not provisioned.")
                continue
            }
            deployPackageArtifacts(pkg.name, pkg.latestVersion)
            packageDao.upsert(
                pkg.copy(
                    version = pkg.latestVersion,
                    upgradeAvailable = false,
                    installedAtEpochMs = System.currentTimeMillis()
                )
            )
            lines.add("Upgraded ${pkg.name} (${pkg.version} -> ${pkg.latestVersion}) into ${paths.binDir.absolutePath}")
        }
        return PkgOperationResult(true, lines)
    }

    suspend fun installPackage(packageName: String): PkgOperationResult {
        initializeCatalog()
        val gate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.PACKAGE_MANAGEMENT,
            operation = "pkg.install",
            target = packageName,
            layer = PermissionLayer.XENUS_POLICY
        )
        if (gate is XenusDecision.Denied) {
            return PkgOperationResult(false, listOf("[XENUS DENIED] ${gate.reason}"))
        }

        val pkg = packageDao.getByName(packageName.trim())
            ?: return PkgOperationResult(
                false,
                listOf("E: Unable to locate package '$packageName' in DEBX catalog. Run 'pkg search' to list available packages.")
            )

        if (pkg.installed) {
            return PkgOperationResult(true, listOf("${pkg.name} is already installed (${pkg.version})."))
        }

        if (pkg.packageType == PackageType.NATIVE_ELF_REQUIRED.name) {
            return PkgOperationResult(
                false,
                listOf(
                    "Native component required for '${pkg.name}' (${pkg.architecture}).",
                    "Reason: ${pkg.description}",
                    "DEBX does not simulate missing ARM64 ELF binaries. Configure a live ARM64 package repository in Settings or bundle native NDK artifacts."
                )
            )
        }

        val storageGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.STORAGE,
            operation = "pkg.write_artifacts",
            target = "${paths.binDir.absolutePath}/${pkg.name}",
            layer = PermissionLayer.LINUX_USERSPACE
        )
        if (storageGate is XenusDecision.Denied) {
            return PkgOperationResult(false, listOf("[XENUS DENIED] ${storageGate.reason}"))
        }

        deployPackageArtifacts(pkg.name, pkg.latestVersion)
        packageDao.upsert(
            pkg.copy(
                version = pkg.latestVersion,
                installed = true,
                upgradeAvailable = false,
                installedAtEpochMs = System.currentTimeMillis()
            )
        )
        return PkgOperationResult(
            true,
            listOf(
                "Unpacking ${pkg.name} (${pkg.latestVersion})...",
                "Installed manifest in ${paths.pkgDbDir.absolutePath}/${pkg.name}.list",
                "Installed executable/config into ${paths.prefixDir.absolutePath}"
            )
        )
    }

    suspend fun removePackage(packageName: String): PkgOperationResult {
        initializeCatalog()
        val gate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.PACKAGE_MANAGEMENT,
            operation = "pkg.remove",
            target = packageName,
            layer = PermissionLayer.XENUS_POLICY
        )
        if (gate is XenusDecision.Denied) {
            return PkgOperationResult(false, listOf("[XENUS DENIED] ${gate.reason}"))
        }

        if (packageName == "debx-base") {
            return PkgOperationResult(false, listOf("E: Refusing to remove essential base package 'debx-base'."))
        }

        val pkg = packageDao.getByName(packageName.trim())
            ?: return PkgOperationResult(false, listOf("E: Package '$packageName' is not in catalog."))

        if (!pkg.installed) {
            return PkgOperationResult(false, listOf("Package '${pkg.name}' is not currently installed."))
        }

        File(paths.binDir, pkg.name).delete()
        File(paths.pkgDbDir, "${pkg.name}.list").delete()
        packageDao.upsert(pkg.copy(installed = false, installedAtEpochMs = null))
        return PkgOperationResult(true, listOf("Removed ${pkg.name} and cleaned ${paths.pkgDbDir.absolutePath}/${pkg.name}.list"))
    }

    suspend fun searchPackages(query: String): List<DebxPackage> {
        initializeCatalog()
        val q = query.trim().lowercase()
        return packageDao.getAllOnce()
            .filter {
                q.isEmpty() ||
                    it.name.lowercase().contains(q) ||
                    it.description.lowercase().contains(q)
            }
            .map { it.toDomain() }
    }

    suspend fun listInstalled(): List<DebxPackage> {
        initializeCatalog()
        return packageDao.getAllOnce().filter { it.installed }.map { it.toDomain() }
    }

    private fun deployPackageArtifacts(name: String, version: String) {
        val manifest = File(paths.pkgDbDir, "$name.list")
        val scriptFile = File(paths.binDir, name)
        when (name) {
            "proot-distro" -> {
                scriptFile.writeText(
                    """#!/system/bin/sh
echo "proot-distro DEBX bridge ($version)"
echo "Distros directory: ${paths.distrosDir.absolutePath}"
echo "Use DEBX CLI 'proot-distro list|install|login|remove|backup|restore <distro>' inside DEBX Terminal."
"""
                )
                scriptFile.setExecutable(true, true)
                manifest.writeText("${scriptFile.absolutePath}\n${manifest.absolutePath}\n")
            }
            "xenus-cli" -> {
                scriptFile.writeText(
                    """#!/system/bin/sh
echo "XENUS Security & Display Interface ($version)"
echo "Policy Mode: ENFORCING"
echo "Display Socket Target: ${paths.x11SocketDir.absolutePath}/X0"
"""
                )
                scriptFile.setExecutable(true, true)
                manifest.writeText("${scriptFile.absolutePath}\n${manifest.absolutePath}\n")
            }
            "debx-tools" -> {
                scriptFile.writeText(
                    """#!/system/bin/sh
echo "DEBX Tools ($version) active in ${paths.binDir.absolutePath}"
ls -la "${paths.binDir.absolutePath}"
"""
                )
                scriptFile.setExecutable(true, true)
                manifest.writeText("${scriptFile.absolutePath}\n${manifest.absolutePath}\n")
            }
            else -> {
                manifest.writeText("${paths.etcDir.absolutePath}/debx-release\n")
            }
        }
    }

    private fun PackageEntity.toDomain(): DebxPackage = DebxPackage(
        name = name,
        version = version,
        architecture = architecture,
        description = description,
        repository = repository,
        packageType = runCatching { PackageType.valueOf(packageType) }.getOrDefault(PackageType.DEBX_SCRIPT),
        installed = installed,
        upgradeAvailable = upgradeAvailable,
        latestVersion = latestVersion,
        installedAtEpochMs = installedAtEpochMs
    )
}

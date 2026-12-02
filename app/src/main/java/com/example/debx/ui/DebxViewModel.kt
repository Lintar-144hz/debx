package com.example.debx.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.debx.DebxContainer
import com.example.debx.core.model.AuditLogRecord
import com.example.debx.core.model.DebxPackage
import com.example.debx.core.model.DebxUserSettings
import com.example.debx.core.model.DisplaySessionConfig
import com.example.debx.core.model.DistroBackupItem
import com.example.debx.core.model.DistroProfile
import com.example.debx.core.model.EnvironmentSnapshot
import com.example.debx.core.model.FileSystemNode
import com.example.debx.core.model.PackageRepoEntry
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.PolicyAction
import com.example.debx.core.model.TerminalSession
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusPolicyRule
import com.example.debx.core.model.XenusScope
import com.example.debx.core.security.AndroidPermissionStatus
import com.example.debx.core.security.LinuxPrivilegeBoundary
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FileExplorerUiState(
    val currentPath: String = "",
    val rootPath: String = "",
    val nodes: List<FileSystemNode> = emptyList(),
    val previewFileName: String? = null,
    val previewContent: String? = null,
    val errorMessage: String? = null
)

class DebxViewModel(application: Application) : AndroidViewModel(application) {
    val container = DebxContainer(application)

    private val _environment = MutableStateFlow(container.bootstrap.initialSnapshot())
    val environment: StateFlow<EnvironmentSnapshot> = _environment.asStateFlow()

    val settings: StateFlow<DebxUserSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DebxUserSettings())

    val sessions: StateFlow<List<TerminalSession>> = container.processManager.sessions
    val activeSessionId: StateFlow<String> = container.processManager.activeSessionId

    val distros: StateFlow<List<DistroProfile>> = container.distroManager.observeDistros()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val distroBackups: StateFlow<List<DistroBackupItem>> = container.distroManager.backups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val packages: StateFlow<List<DebxPackage>> = container.packageManager.observePackages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val repos: StateFlow<List<PackageRepoEntry>> = container.packageManager.repos

    val policies: StateFlow<List<XenusPolicyRule>> = container.xenusProvider.observePolicies()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogRecord>> = container.xenusProvider.observeAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val displaySession: StateFlow<DisplaySessionConfig> = container.displayManager.sessionConfig

    private val _pkgOutput = MutableStateFlow<List<String>>(emptyList())
    val pkgOutput: StateFlow<List<String>> = _pkgOutput.asStateFlow()

    private val _pkgBusy = MutableStateFlow(false)
    val pkgBusy: StateFlow<Boolean> = _pkgBusy.asStateFlow()

    private val _distroOutput = MutableStateFlow<List<String>>(emptyList())
    val distroOutput: StateFlow<List<String>> = _distroOutput.asStateFlow()

    private val _displayDiagnostics = MutableStateFlow<List<String>>(emptyList())
    val displayDiagnostics: StateFlow<List<String>> = _displayDiagnostics.asStateFlow()

    private val _fileExplorer = MutableStateFlow(
        FileExplorerUiState(
            currentPath = container.paths.rootDir.absolutePath,
            rootPath = container.paths.rootDir.absolutePath
        )
    )
    val fileExplorer: StateFlow<FileExplorerUiState> = _fileExplorer.asStateFlow()

    private val _commandHistory = MutableStateFlow<List<String>>(emptyList())
    val commandHistory: StateFlow<List<String>> = _commandHistory.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val androidPermissions: List<AndroidPermissionStatus> =
        container.xenusProvider.inspectAndroidPermissions(application)

    val linuxPrivilegeBoundary: LinuxPrivilegeBoundary =
        container.xenusProvider.inspectLinuxPrivilegeBoundary()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.bootstrap.ensureInitialized()
                container.xenusProvider.initializeDefaults()
                container.packageManager.initializeCatalog()
                container.distroManager.refreshBackups()
                _environment.value = container.bootstrap.inspectEnvironment()
                loadDirectory(container.paths.rootDir.absolutePath)
            }.onFailure { err ->
                emitEvent("Init warning: ${err.message ?: err::class.simpleName}")
            }
        }
        viewModelScope.launch {
            settings.collect { s ->
                container.displayManager.updateResolution(
                    s.defaultDisplayWidth,
                    s.defaultDisplayHeight,
                    s.defaultDisplayDpi
                )
            }
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch(Dispatchers.IO) {
            _environment.value = container.bootstrap.inspectEnvironment()
            container.distroManager.refreshBackups()
        }
    }

    // --- Terminal Operations ---

    fun createTerminalSession() {
        container.processManager.createSession()
    }

    fun selectTerminalSession(sessionId: String) {
        container.processManager.selectSession(sessionId)
    }

    fun closeTerminalSession(sessionId: String) {
        container.processManager.closeSession(sessionId)
    }

    fun stopActiveProcess(sessionId: String) {
        container.processManager.terminateRunningProcess(sessionId)
    }

    fun runTerminalCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        _commandHistory.value = (_commandHistory.value + trimmed).takeLast(50)
        val sessionId = activeSessionId.value
        val shell = settings.value.defaultShell
        viewModelScope.launch {
            container.commandRouter.dispatchCommand(sessionId, trimmed, shell)
            refreshEnvironment()
            loadDirectory(_fileExplorer.value.currentPath)
        }
    }

    // --- Package Manager Operations ---

    fun runPkgUpdate() {
        viewModelScope.launch {
            _pkgBusy.value = true
            val res = container.packageManager.updateRepositories()
            _pkgOutput.value = res.lines
            _pkgBusy.value = false
            emitEvent(if (res.success) "Package repositories synced" else "pkg update blocked or failed")
        }
    }

    fun runPkgUpgrade() {
        viewModelScope.launch {
            _pkgBusy.value = true
            val res = container.packageManager.upgradePackages()
            _pkgOutput.value = res.lines
            _pkgBusy.value = false
            refreshEnvironment()
            emitEvent(res.lines.firstOrNull() ?: "Upgrade complete")
        }
    }

    fun installPackage(name: String) {
        viewModelScope.launch {
            _pkgBusy.value = true
            val res = container.packageManager.installPackage(name)
            _pkgOutput.value = res.lines
            _pkgBusy.value = false
            refreshEnvironment()
            emitEvent(res.lines.firstOrNull() ?: "Operation finished")
        }
    }

    fun removePackage(name: String) {
        viewModelScope.launch {
            _pkgBusy.value = true
            val res = container.packageManager.removePackage(name)
            _pkgOutput.value = res.lines
            _pkgBusy.value = false
            refreshEnvironment()
            emitEvent(res.lines.firstOrNull() ?: "Package removed")
        }
    }

    // --- Distribution Manager Operations ---

    fun downloadAndInstallDistro(distroId: String, archiveUrl: String, expectedSha256: String) {
        viewModelScope.launch {
            val res = container.distroManager.downloadAndInstall(distroId, archiveUrl, expectedSha256)
            _distroOutput.value = res.lines
            refreshEnvironment()
            loadDirectory(_fileExplorer.value.currentPath)
            emitEvent(res.lines.lastOrNull() ?: "Distro task finished")
        }
    }

    fun importLocalDistroArchive(distroId: String, uri: Uri, expectedSha256: String) {
        viewModelScope.launch {
            val name = resolveDisplayName(uri) ?: "imported-rootfs.tar.gz"
            val res = container.distroManager.importLocalArchiveAndInstall(distroId, uri, name, expectedSha256)
            _distroOutput.value = res.lines
            refreshEnvironment()
            loadDirectory(_fileExplorer.value.currentPath)
            emitEvent(res.lines.lastOrNull() ?: "Archive import finished")
        }
    }

    fun loginDistro(distroId: String) {
        viewModelScope.launch {
            val res = container.distroManager.loginDistro(distroId)
            _distroOutput.value = res.lines
            emitEvent(res.lines.lastOrNull() ?: "Login check complete")
        }
    }

    fun backupDistro(distroId: String) {
        viewModelScope.launch {
            val res = container.distroManager.backupDistro(distroId)
            _distroOutput.value = res.lines
            refreshEnvironment()
            emitEvent(res.lines.firstOrNull() ?: "Backup finished")
        }
    }

    fun restoreDistro(distroId: String, backupFileName: String) {
        viewModelScope.launch {
            val res = container.distroManager.restoreDistro(distroId, backupFileName)
            _distroOutput.value = res.lines
            refreshEnvironment()
            emitEvent(res.lines.lastOrNull() ?: "Restore finished")
        }
    }

    fun removeDistro(distroId: String) {
        viewModelScope.launch {
            val res = container.distroManager.removeDistro(distroId)
            _distroOutput.value = res.lines
            refreshEnvironment()
            loadDirectory(_fileExplorer.value.currentPath)
            emitEvent(res.lines.firstOrNull() ?: "Distro removed")
        }
    }

    // --- File Explorer Operations ---

    fun loadDirectory(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val gate = container.xenusProvider.evaluateAndAudit(
                scope = XenusScope.STORAGE,
                operation = "files.list",
                target = path,
                layer = PermissionLayer.XENUS_POLICY
            )
            if (gate is XenusDecision.Denied) {
                _fileExplorer.value = _fileExplorer.value.copy(
                    nodes = emptyList(),
                    errorMessage = gate.reason
                )
                return@launch
            }
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory) {
                _fileExplorer.value = _fileExplorer.value.copy(
                    errorMessage = "Directory not found: $path"
                )
                return@launch
            }
            val children = dir.listFiles()
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                ?.map { file ->
                    val perm = buildString {
                        append(if (file.isDirectory) "d" else "-")
                        append(if (file.canRead()) "r" else "-")
                        append(if (file.canWrite()) "w" else "-")
                        append(if (file.canExecute()) "x" else "-")
                    }
                    FileSystemNode(
                        name = file.name,
                        absolutePath = file.absolutePath,
                        isDirectory = file.isDirectory,
                        sizeBytes = if (file.isFile) file.length() else 0L,
                        lastModifiedMs = file.lastModified(),
                        permissionsText = perm,
                        childCount = if (file.isDirectory) (file.listFiles()?.size ?: 0) else 0
                    )
                }
                ?: emptyList()
            _fileExplorer.value = _fileExplorer.value.copy(
                currentPath = dir.absolutePath,
                nodes = children,
                errorMessage = null
            )
        }
    }

    fun navigateUpDirectory() {
        val current = File(_fileExplorer.value.currentPath)
        val root = File(_fileExplorer.value.rootPath)
        if (current.absolutePath == root.absolutePath) return
        val parent = current.parentFile ?: return
        loadDirectory(parent.absolutePath)
    }

    fun openFilePreview(node: FileSystemNode) {
        if (node.isDirectory) {
            loadDirectory(node.absolutePath)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(node.absolutePath)
            val content = runCatching {
                if (file.length() > 128 * 1024) {
                    file.inputStream().bufferedReader().use { reader ->
                        val buf = CharArray(8192)
                        val read = reader.read(buf)
                        if (read > 0) String(buf, 0, read) + "\n\n... [Truncated at 8 KB]" else ""
                    }
                } else {
                    file.readText()
                }
            }.getOrElse { "Unable to read file as UTF-8 text (${it.message})." }

            _fileExplorer.value = _fileExplorer.value.copy(
                previewFileName = node.name,
                previewContent = content
            )
        }
    }

    fun dismissFilePreview() {
        _fileExplorer.value = _fileExplorer.value.copy(
            previewFileName = null,
            previewContent = null
        )
    }

    fun createDirectory(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains('/')) {
            emitEvent("Invalid directory name")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val target = File(_fileExplorer.value.currentPath, clean)
            val gate = container.xenusProvider.evaluateAndAudit(
                scope = XenusScope.STORAGE,
                operation = "files.mkdir",
                target = target.absolutePath,
                layer = PermissionLayer.XENUS_POLICY
            )
            if (gate is XenusDecision.Denied) {
                emitEvent(gate.reason)
                return@launch
            }
            val created = target.mkdirs()
            loadDirectory(_fileExplorer.value.currentPath)
            refreshEnvironment()
            emitEvent(if (created) "Created $clean" else "Could not create directory")
        }
    }

    fun deleteFileNode(node: FileSystemNode) {
        viewModelScope.launch(Dispatchers.IO) {
            val gate = container.xenusProvider.evaluateAndAudit(
                scope = XenusScope.STORAGE,
                operation = "files.delete",
                target = node.absolutePath,
                layer = PermissionLayer.XENUS_POLICY
            )
            if (gate is XenusDecision.Denied) {
                emitEvent(gate.reason)
                return@launch
            }
            val file = File(node.absolutePath)
            val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
            loadDirectory(_fileExplorer.value.currentPath)
            refreshEnvironment()
            emitEvent(if (ok) "Deleted ${node.name}" else "Delete failed")
        }
    }

    // --- Display Manager Operations ---

    fun updateDisplayResolution(width: Int, height: Int, dpi: Int) {
        viewModelScope.launch {
            container.displayManager.updateResolution(width, height, dpi)
            container.settingsRepository.setDisplayDimensions(width, height, dpi)
            emitEvent("Display config updated to ${width}x${height} @ ${dpi} DPI")
        }
    }

    fun requestXenusDisplayLaunch() {
        viewModelScope.launch {
            val result = container.displayManager.requestXenusDisplayLaunch("ui:DisplayManager")
            _displayDiagnostics.value = result.diagnostics
            emitEvent(
                if (!result.permitted) "XENUS denied display access"
                else if (!result.nativeServerAvailable) "Native X11 server (libxdebx.so) pending"
                else "Display surface ready"
            )
        }
    }

    // --- XENUS Permission Center Operations ---

    fun setXenusPolicy(scope: XenusScope, action: PolicyAction) {
        viewModelScope.launch {
            container.xenusProvider.setPolicy(scope, action)
            emitEvent("${scope.title} set to ${action.label}")
        }
    }

    fun clearXenusAuditLogs() {
        viewModelScope.launch {
            container.xenusProvider.clearAuditLogs()
            emitEvent("Audit logs cleared")
        }
    }

    // --- Settings Operations ---

    fun setTerminalFontSize(sizeSp: Int) {
        viewModelScope.launch {
            container.settingsRepository.setTerminalFontSize(sizeSp)
        }
    }

    fun updateCustomRepoUrl(url: String) {
        viewModelScope.launch {
            container.settingsRepository.setCustomRepoUrl(url)
            container.packageManager.updateRepoUrl(url)
            emitEvent("Repository URL saved")
        }
    }

    fun rebootstrapEnvironment() {
        viewModelScope.launch(Dispatchers.IO) {
            container.bootstrap.ensureInitialized()
            refreshEnvironment()
            emitEvent("DEBX base environment verified & bootstrapped")
        }
    }

    private suspend fun resolveDisplayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }

    private fun emitEvent(message: String) {
        _events.tryEmit(message)
    }
}

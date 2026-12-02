package com.example.debx.core.model

enum class XenusScope(
    val title: String,
    val description: String,
    val defaultAction: PolicyAction
) {
    STORAGE(
        title = "Storage Access",
        description = "Read, write, extract archives, and delete files inside DEBX persistent storage.",
        defaultAction = PolicyAction.ALLOW
    ),
    NETWORK(
        title = "Network & Repositories",
        description = "Fetch package repository metadata and download root filesystem archives.",
        defaultAction = PolicyAction.ALLOW
    ),
    PROCESSES(
        title = "Process Lifecycle",
        description = "Spawn, monitor, and terminate OS subprocesses and rootless runtime wrappers.",
        defaultAction = PolicyAction.ALLOW
    ),
    PACKAGE_MANAGEMENT(
        title = "Package Management",
        description = "Modify pkg repositories, install scripts/packages, and remove installed tools.",
        defaultAction = PolicyAction.ALLOW
    ),
    TERMINAL_ACCESS(
        title = "Terminal Shell Access",
        description = "Execute interactive commands and bind shell sessions to DEBX environment.",
        defaultAction = PolicyAction.ALLOW
    ),
    DISPLAY_ACCESS(
        title = "Integrated Display Access",
        description = "Allocate X11 display sockets (:0) and launch XENUS graphical surface requests.",
        defaultAction = PolicyAction.ALLOW
    )
}

enum class PolicyAction(val label: String) {
    ALLOW("Allow"),
    AUDIT_ONLY("Allow + Audit"),
    DENY("Deny")
}

enum class PermissionLayer(val label: String, val summary: String) {
    ANDROID_OS(
        label = "Android OS Layer",
        summary = "App sandbox, SELinux context, and Manifest permissions (INTERNET, ACCESS_NETWORK_STATE). Zero broad storage permissions requested."
    ),
    LINUX_USERSPACE(
        label = "Linux Userspace Layer",
        summary = "Unprivileged app UID execution; rootless PRoot UID/GID mapping requires native libproot.so. Never claims root."
    ),
    XENUS_POLICY(
        label = "XENUS Policy Layer",
        summary = "DEBX runtime policy enforcement gate validating every protected operation before execution and writing immutable audit records."
    )
}

sealed interface XenusDecision {
    data class Granted(val scope: XenusScope, val note: String) : XenusDecision
    data class Denied(val scope: XenusScope, val reason: String) : XenusDecision
}

data class XenusPolicyRule(
    val scope: XenusScope,
    val action: PolicyAction,
    val updatedAtEpochMs: Long
)

data class AuditLogRecord(
    val id: Long,
    val timestampEpochMs: Long,
    val scope: XenusScope,
    val layer: PermissionLayer,
    val operation: String,
    val target: String,
    val allowed: Boolean,
    val detail: String
)

enum class ComponentReadiness(val label: String) {
    ACTIVE("Active"),
    UNIMPLEMENTED("Native Pending"),
    ERROR("Unavailable")
}

data class NativeComponentStatus(
    val id: String,
    val name: String,
    val layer: String,
    val readiness: ComponentReadiness,
    val detail: String
)

data class EnvironmentSnapshot(
    val appUid: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val isRooted: Boolean,
    val privilegeStatement: String,
    val prefixPath: String,
    val homePath: String,
    val distrosPath: String,
    val cachePath: String,
    val backupsPath: String,
    val usedStorageBytes: Long,
    val availableStorageBytes: Long,
    val components: List<NativeComponentStatus>
)

enum class DistroInstallState(val label: String) {
    NOT_INSTALLED("Not Installed"),
    DOWNLOADING("Downloading"),
    VERIFYING("Verifying SHA-256"),
    EXTRACTING("Extracting RootFS"),
    INSTALLED("RootFS Ready"),
    ERROR("Error")
}

data class DistroProfile(
    val id: String,
    val displayName: String,
    val releaseName: String,
    val architecture: String,
    val primarySupported: Boolean,
    val archiveUrl: String,
    val expectedSha256: String,
    val description: String,
    val state: DistroInstallState,
    val progressPercent: Int = 0,
    val rootfsPath: String = "",
    val installedSizeBytes: Long = 0L,
    val statusDetail: String = "",
    val lastVerifiedSha256: String? = null,
    val prootBinaryPresent: Boolean = false
)

data class DistroBackupItem(
    val fileName: String,
    val distroId: String,
    val sizeBytes: Long,
    val createdAtEpochMs: Long
)

enum class PackageType(val label: String) {
    DEBX_SCRIPT("DEBX Script"),
    META_CONFIG("Environment Config"),
    NATIVE_ELF_REQUIRED("Native ELF Required")
}

data class DebxPackage(
    val name: String,
    val version: String,
    val architecture: String,
    val description: String,
    val repository: String,
    val packageType: PackageType,
    val installed: Boolean,
    val upgradeAvailable: Boolean = false,
    val latestVersion: String = version,
    val installedAtEpochMs: Long? = null
)

data class PackageRepoEntry(
    val name: String,
    val url: String,
    val enabled: Boolean,
    val lastSyncedEpochMs: Long? = null,
    val lastSyncStatus: String = "Local catalog"
)

enum class TerminalLineType {
    COMMAND,
    STDOUT,
    STDERR,
    SYSTEM,
    WARNING,
    XENUS_DENIED
}

data class TerminalLine(
    val id: Long,
    val text: String,
    val type: TerminalLineType,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class TerminalSession(
    val id: String,
    val title: String,
    val workingDirectory: String,
    val environmentTag: String,
    val isRunningProcess: Boolean = false,
    val activeCommand: String? = null,
    val lines: List<TerminalLine> = emptyList()
)

data class FileSystemNode(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val permissionsText: String,
    val childCount: Int = 0
)

enum class DisplayServerState(val label: String) {
    NATIVE_SERVER_UNIMPLEMENTED("Native X11 Server Pending"),
    SESSION_CONFIGURED("Socket Configured (Pending Native X11)")
}

data class DisplaySessionConfig(
    val displayId: String = ":0",
    val widthPx: Int = 1280,
    val heightPx: Int = 720,
    val dpi: Int = 160,
    val socketPath: String = "",
    val serverState: DisplayServerState = DisplayServerState.NATIVE_SERVER_UNIMPLEMENTED,
    val xenusSurfaceStatus: String = "Integrated X11 framebuffer & socket server (libxdebx.so) not yet implemented."
)

data class DebxUserSettings(
    val terminalFontSizeSp: Int = 13,
    val customRepoUrl: String = "https://debx-repo.invalid/packages/arm64",
    val defaultShell: String = "/system/bin/sh",
    val defaultDisplayWidth: Int = 1280,
    val defaultDisplayHeight: Int = 720,
    val defaultDisplayDpi: Int = 160
)

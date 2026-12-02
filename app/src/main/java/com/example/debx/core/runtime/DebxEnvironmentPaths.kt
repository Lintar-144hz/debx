package com.example.debx.core.runtime

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.StatFs
import com.example.debx.core.model.ComponentReadiness
import com.example.debx.core.model.EnvironmentSnapshot
import com.example.debx.core.model.NativeComponentStatus
import java.io.File

class DebxEnvironmentPaths(private val context: Context) {
    val rootDir: File = File(context.filesDir, "debx")
    val prefixDir: File = File(rootDir, "usr")
    val binDir: File = File(prefixDir, "bin")
    val etcDir: File = File(prefixDir, "etc")
    val debxEtcDir: File = File(etcDir, "debx")
    val varDir: File = File(prefixDir, "var")
    val pkgDbDir: File = File(varDir, "lib/debx/pkg")
    val logDir: File = File(varDir, "log")
    val tmpDir: File = File(prefixDir, "tmp")
    val x11SocketDir: File = File(tmpDir, ".X11-unix")
    val homeDir: File = File(rootDir, "home")
    val distrosDir: File = File(rootDir, "distros")
    val cacheArchivesDir: File = File(rootDir, "cache/archives")
    val backupsDir: File = File(rootDir, "backups")

    val nativeLibDir: File = File(context.applicationInfo.nativeLibraryDir)

    fun distroRootDir(distroId: String): File = File(distrosDir, distroId)

    fun prootBinaryFile(): File? {
        val jniProot = File(nativeLibDir, "libproot.so")
        if (jniProot.exists() && jniProot.canExecute()) return jniProot
        val usrProot = File(binDir, "proot")
        if (usrProot.exists() && usrProot.canExecute()) return usrProot
        return null
    }

    fun x11ServerBinaryFile(): File? {
        val jniX11 = File(nativeLibDir, "libxdebx.so")
        if (jniX11.exists()) return jniX11
        return null
    }

    fun buildEnvironmentMap(
        extraEnv: Map<String, String> = emptyMap(),
        customShell: String = "/system/bin/sh"
    ): Map<String, String> {
        val basePath = "${binDir.absolutePath}:/system/bin:/system/xbin:/vendor/bin"
        val map = linkedMapOf(
            "DEBX_ROOT" to rootDir.absolutePath,
            "PREFIX" to prefixDir.absolutePath,
            "HOME" to homeDir.absolutePath,
            "TMPDIR" to tmpDir.absolutePath,
            "PATH" to basePath,
            "SHELL" to customShell,
            "TERM" to "xterm-256color",
            "LANG" to "C.UTF-8",
            "DEBX_ARCH" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"),
            "DEBX_DISTROS_DIR" to distrosDir.absolutePath,
            "DEBX_X11_SOCKET_DIR" to x11SocketDir.absolutePath,
            "DISPLAY" to ":0",
            "XENUS_POLICY_MODE" to "ENFORCING"
        )
        map.putAll(extraEnv)
        return map
    }
}

class DebxBootstrap(
    private val paths: DebxEnvironmentPaths
) {
    fun ensureInitialized() {
        val requiredDirs = listOf(
            paths.rootDir,
            paths.prefixDir,
            paths.binDir,
            paths.etcDir,
            paths.debxEtcDir,
            paths.varDir,
            paths.pkgDbDir,
            paths.logDir,
            paths.tmpDir,
            paths.x11SocketDir,
            paths.homeDir,
            paths.distrosDir,
            paths.cacheArchivesDir,
            paths.backupsDir
        )
        requiredDirs.forEach { dir ->
            if (!dir.exists()) {
                dir.mkdirs()
            }
        }

        val releaseFile = File(paths.etcDir, "debx-release")
        if (!releaseFile.exists()) {
            releaseFile.writeText(
                buildString {
                    appendLine("DEBX_NAME=DEBX")
                    appendLine("DEBX_VERSION=0.1.0-milestone1")
                    appendLine("DEBX_ABI=${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}")
                    appendLine("DEBX_PREFIX=${paths.prefixDir.absolutePath}")
                    appendLine("XENUS_INTERFACE=v1")
                }
            )
        }

        val sourcesList = File(paths.debxEtcDir, "sources.list")
        if (!sourcesList.exists()) {
            sourcesList.writeText(
                buildString {
                    appendLine("# DEBX Base Package Repositories")
                    appendLine("deb https://debx-repo.invalid/packages/arm64 main core")
                    appendLine("# Local script & config manifests stored in ${paths.pkgDbDir.absolutePath}")
                }
            )
        }

        val profileFile = File(paths.etcDir, "profile")
        if (!profileFile.exists()) {
            profileFile.writeText(
                buildString {
                    appendLine("export PREFIX=\"${paths.prefixDir.absolutePath}\"")
                    appendLine("export HOME=\"${paths.homeDir.absolutePath}\"")
                    appendLine("export TMPDIR=\"${paths.tmpDir.absolutePath}\"")
                    appendLine("export PATH=\"${paths.binDir.absolutePath}:\$PATH\"")
                    appendLine("export DISPLAY=\":0\"")
                }
            )
        }

        val bashrcFile = File(paths.homeDir, ".bashrc")
        if (!bashrcFile.exists()) {
            bashrcFile.writeText(
                buildString {
                    appendLine("# DEBX default shell profile")
                    appendLine("PS1='debx@android:\\w$ '")
                    appendLine("alias ll='ls -la'")
                }
            )
        }

        val envInfoScript = File(paths.binDir, "debx-env")
        if (!envInfoScript.exists()) {
            envInfoScript.writeText(
                buildString {
                    appendLine("#!/system/bin/sh")
                    appendLine("echo \"DEBX Base Environment\"")
                    appendLine("echo \"PREFIX=\$PREFIX\"")
                    appendLine("echo \"HOME=\$HOME\"")
                    appendLine("echo \"DEBX_ARCH=\$DEBX_ARCH\"")
                    appendLine("echo \"UID=$(id -u) (unprivileged Android app sandbox)\"")
                }
            )
            envInfoScript.setExecutable(true, true)
        }
    }

    fun initialSnapshot(): EnvironmentSnapshot {
        val supportedAbis = Build.SUPPORTED_ABIS.toList()
        val primaryAbi = supportedAbis.firstOrNull() ?: "unknown"
        val uid = Process.myUid()
        return EnvironmentSnapshot(
            appUid = uid,
            primaryAbi = primaryAbi,
            supportedAbis = supportedAbis,
            isRooted = false,
            privilegeStatement = "Rootless Android App UID $uid (non-root). Kernel root is never claimed.",
            prefixPath = paths.prefixDir.absolutePath,
            homePath = paths.homeDir.absolutePath,
            distrosPath = paths.distrosDir.absolutePath,
            cachePath = paths.cacheArchivesDir.absolutePath,
            backupsPath = paths.backupsDir.absolutePath,
            usedStorageBytes = 0L,
            availableStorageBytes = 0L,
            components = emptyList()
        )
    }

    fun inspectEnvironment(): EnvironmentSnapshot {
        ensureInitialized()
        val availableBytes = runCatching {
            StatFs(paths.rootDir.absolutePath).availableBytes
        }.getOrDefault(0L)
        val usedBytes = runCatching { calculateDirSize(paths.rootDir) }.getOrDefault(0L)
        val supportedAbis = Build.SUPPORTED_ABIS.toList()
        val primaryAbi = supportedAbis.firstOrNull() ?: "unknown"
        val shellExists = File("/system/bin/sh").exists()
        val prootFile = paths.prootBinaryFile()
        val x11File = paths.x11ServerBinaryFile()

        val components = listOf(
            NativeComponentStatus(
                id = "android_shell",
                name = "Android POSIX Shell (/system/bin/sh)",
                layer = "Runtime Execution",
                readiness = if (shellExists) ComponentReadiness.ACTIVE else ComponentReadiness.ERROR,
                detail = if (shellExists) {
                    "Active via ProcessBuilder with persistent DEBX PREFIX & HOME."
                } else {
                    "/system/bin/sh unavailable in current environment."
                }
            ),
            NativeComponentStatus(
                id = "debx_fs",
                name = "DEBX Persistent Root & Package DB",
                layer = "Base Environment",
                readiness = ComponentReadiness.ACTIVE,
                detail = "Initialized at ${paths.rootDir.absolutePath}"
            ),
            NativeComponentStatus(
                id = "xenus_gate",
                name = "XENUS Permission Provider & Audit Log",
                layer = "Security Module",
                readiness = ComponentReadiness.ACTIVE,
                detail = "Enforcing Storage, Network, Process, Pkg, Terminal, and Display policies."
            ),
            NativeComponentStatus(
                id = "proot_runtime",
                name = "PRoot Rootless Syscall Bridge (libproot.so)",
                layer = "Native ARM64 Runtime",
                readiness = if (prootFile != null) ComponentReadiness.ACTIVE else ComponentReadiness.UNIMPLEMENTED,
                detail = if (prootFile != null) {
                    "Binary present at ${prootFile.absolutePath}"
                } else {
                    "Unimplemented native component: libproot.so not bundled. Archive download, SHA-256 verification, and rootfs extraction are active; rootless Debian chroot login requires NDK libproot.so."
                }
            ),
            NativeComponentStatus(
                id = "x11_display",
                name = "Integrated X11 Display Server (libxdebx.so)",
                layer = "Graphical Display",
                readiness = if (x11File != null) ComponentReadiness.ACTIVE else ComponentReadiness.UNIMPLEMENTED,
                detail = if (x11File != null) {
                    "Native X11 display bridge available at ${x11File.absolutePath}"
                } else {
                    "Unimplemented native component: integrated X11 framebuffer/socket server not yet compiled. Session config (:0) and XENUS display gate are active."
                }
            )
        )

        val uid = Process.myUid()
        return EnvironmentSnapshot(
            appUid = uid,
            primaryAbi = primaryAbi,
            supportedAbis = supportedAbis,
            isRooted = false,
            privilegeStatement = "Rootless Android App UID $uid (non-root). Kernel root is never claimed.",
            prefixPath = paths.prefixDir.absolutePath,
            homePath = paths.homeDir.absolutePath,
            distrosPath = paths.distrosDir.absolutePath,
            cachePath = paths.cacheArchivesDir.absolutePath,
            backupsPath = paths.backupsDir.absolutePath,
            usedStorageBytes = usedBytes,
            availableStorageBytes = availableBytes,
            components = components
        )
    }

    fun calculateDirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        val children = file.listFiles() ?: return 0L
        var total = 0L
        for (child in children) {
            total += calculateDirSize(child)
        }
        return total
    }
}

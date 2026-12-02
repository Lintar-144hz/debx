package com.example.debx.core.runtime

import com.example.debx.core.display.DebxDisplayManager
import com.example.debx.core.distro.DebxDistroManager
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.TerminalLineType
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusScope
import com.example.debx.core.pkg.DebxPackageManager
import com.example.debx.core.security.XenusPermissionProvider
import java.io.File
import kotlinx.coroutines.flow.first

class DebxCommandRouter(
    private val paths: DebxEnvironmentPaths,
    private val bootstrap: DebxBootstrap,
    private val processManager: DebxProcessManager,
    private val packageManager: DebxPackageManager,
    private val distroManager: DebxDistroManager,
    private val displayManager: DebxDisplayManager,
    private val xenusProvider: XenusPermissionProvider
) {

    suspend fun dispatchCommand(
        sessionId: String,
        rawInput: String,
        defaultShell: String = "/system/bin/sh"
    ) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val session = processManager.sessions.value.firstOrNull { it.id == sessionId } ?: return
        processManager.appendLine(sessionId, "$trimmed", TerminalLineType.COMMAND)

        val parts = tokenizeCommand(trimmed)
        if (parts.isEmpty()) return
        val cmd = parts[0]
        val args = parts.drop(1)

        when (cmd) {
            "clear" -> {
                processManager.clearSessionLines(sessionId)
            }
            "help" -> {
                printHelp(sessionId)
            }
            "cd" -> {
                handleCd(sessionId, session.workingDirectory, args.firstOrNull())
            }
            "export" -> {
                handleExport(sessionId, args)
            }
            "debx" -> {
                handleDebxInfo(sessionId, args)
            }
            "pkg" -> {
                handlePkgCommand(sessionId, args)
            }
            "proot-distro" -> {
                handleProotDistroCommand(sessionId, args)
            }
            "./xenus", "xenus" -> {
                handleXenusCommand(sessionId, args)
            }
            else -> {
                processManager.executeNativeShellCommand(sessionId, trimmed, defaultShell)
            }
        }
    }

    private fun handleCd(sessionId: String, currentDir: String, targetArg: String?) {
        val target = when {
            targetArg.isNullOrBlank() || targetArg == "~" -> paths.homeDir
            targetArg.startsWith("~/") -> File(paths.homeDir, targetArg.removePrefix("~/"))
            targetArg.startsWith("/") -> File(targetArg)
            else -> File(currentDir, targetArg)
        }
        val resolved = runCatching { target.canonicalFile }.getOrNull()
        if (resolved == null || !resolved.exists() || !resolved.isDirectory) {
            processManager.appendLine(sessionId, "cd: no such directory: ${targetArg ?: ""}", TerminalLineType.STDERR)
        } else {
            processManager.updateWorkingDirectory(sessionId, resolved)
        }
    }

    private fun handleExport(sessionId: String, args: List<String>) {
        if (args.isEmpty()) {
            val env = paths.buildEnvironmentMap(processManager.getSessionEnv(sessionId))
            env.forEach { (k, v) ->
                processManager.appendLine(sessionId, "$k=$v", TerminalLineType.STDOUT)
            }
            return
        }
        for (arg in args) {
            val eqIdx = arg.indexOf('=')
            if (eqIdx > 0) {
                val key = arg.substring(0, eqIdx)
                val value = arg.substring(eqIdx + 1).trim('"')
                processManager.setSessionEnv(sessionId, key, value)
                processManager.appendLine(sessionId, "exported $key=$value", TerminalLineType.SYSTEM)
            } else {
                processManager.appendLine(sessionId, "export: expected KEY=VALUE, got '$arg'", TerminalLineType.STDERR)
            }
        }
    }

    private suspend fun handleDebxInfo(sessionId: String, args: List<String>) {
        val sub = args.firstOrNull() ?: "status"
        if (sub == "status" || sub == "env") {
            val snap = bootstrap.inspectEnvironment()
            processManager.appendLine(sessionId, "=== DEBX Environment Diagnostics ===", TerminalLineType.SYSTEM)
            processManager.appendLine(sessionId, "ABI: ${snap.primaryAbi} | UID: ${snap.appUid} | Root: ${snap.isRooted}", TerminalLineType.STDOUT)
            processManager.appendLine(sessionId, "PREFIX: ${snap.prefixPath}", TerminalLineType.STDOUT)
            processManager.appendLine(sessionId, "HOME: ${snap.homePath}", TerminalLineType.STDOUT)
            processManager.appendLine(sessionId, "DISTROS: ${snap.distrosPath}", TerminalLineType.STDOUT)
            snap.components.forEach { comp ->
                val type = if (comp.readiness.name == "ACTIVE") TerminalLineType.STDOUT else TerminalLineType.WARNING
                processManager.appendLine(sessionId, "[${comp.readiness.label}] ${comp.name}: ${comp.detail}", type)
            }
        } else {
            processManager.appendLine(sessionId, "Usage: debx [status|env]", TerminalLineType.SYSTEM)
        }
    }

    private suspend fun handlePkgCommand(sessionId: String, args: List<String>) {
        val sub = args.firstOrNull()
        when (sub) {
            "update" -> {
                val res = packageManager.updateRepositories()
                res.lines.forEach {
                    processManager.appendLine(sessionId, it, if (res.success) TerminalLineType.STDOUT else TerminalLineType.STDERR)
                }
            }
            "upgrade" -> {
                val res = packageManager.upgradePackages()
                res.lines.forEach {
                    processManager.appendLine(sessionId, it, if (res.success) TerminalLineType.STDOUT else TerminalLineType.STDERR)
                }
            }
            "install" -> {
                val pkgName = args.getOrNull(1)
                if (pkgName.isNullOrBlank()) {
                    processManager.appendLine(sessionId, "Usage: pkg install <package-name>", TerminalLineType.STDERR)
                } else {
                    val res = packageManager.installPackage(pkgName)
                    res.lines.forEach {
                        val lineType = when {
                            it.startsWith("[XENUS DENIED]") -> TerminalLineType.XENUS_DENIED
                            res.success -> TerminalLineType.STDOUT
                            else -> TerminalLineType.WARNING
                        }
                        processManager.appendLine(sessionId, it, lineType)
                    }
                }
            }
            "remove", "uninstall" -> {
                val pkgName = args.getOrNull(1)
                if (pkgName.isNullOrBlank()) {
                    processManager.appendLine(sessionId, "Usage: pkg remove <package-name>", TerminalLineType.STDERR)
                } else {
                    val res = packageManager.removePackage(pkgName)
                    res.lines.forEach {
                        processManager.appendLine(sessionId, it, if (res.success) TerminalLineType.STDOUT else TerminalLineType.STDERR)
                    }
                }
            }
            "search" -> {
                val q = args.getOrNull(1) ?: ""
                val matches = packageManager.searchPackages(q)
                if (matches.isEmpty()) {
                    processManager.appendLine(sessionId, "No packages matching '$q'.", TerminalLineType.SYSTEM)
                } else {
                    matches.forEach { p ->
                        val tag = if (p.installed) "[installed]" else "[${p.packageType.label}]"
                        processManager.appendLine(sessionId, "${p.name}/${p.repository} ${p.version} $tag - ${p.description}", TerminalLineType.STDOUT)
                    }
                }
            }
            "list-installed" -> {
                val installed = packageManager.listInstalled()
                installed.forEach { p ->
                    processManager.appendLine(sessionId, "${p.name} (${p.version}) [${p.architecture}]", TerminalLineType.STDOUT)
                }
            }
            else -> {
                processManager.appendLine(
                    sessionId,
                    "DEBX pkg usage: pkg <update | upgrade | install <name> | remove <name> | search <query> | list-installed>",
                    TerminalLineType.SYSTEM
                )
            }
        }
    }

    private suspend fun handleProotDistroCommand(sessionId: String, args: List<String>) {
        val sub = args.firstOrNull()
        val target = args.getOrNull(1) ?: "debian"
        when (sub) {
            "list" -> {
                val distros = distroManager.observeDistros().first()
                distros.forEach { d ->
                    processManager.appendLine(
                        sessionId,
                        "${d.id.padEnd(10)} | ${d.displayName} | ${d.state.label} | ${d.rootfsPath}",
                        TerminalLineType.STDOUT
                    )
                }
            }
            "install" -> {
                val distros = distroManager.observeDistros().first()
                val profile = distros.firstOrNull { it.id == target }
                if (profile == null) {
                    processManager.appendLine(sessionId, "Unknown distribution '$target'.", TerminalLineType.STDERR)
                    return
                }
                processManager.appendLine(sessionId, "Downloading rootfs archive for ${profile.displayName}...", TerminalLineType.SYSTEM)
                val res = distroManager.downloadAndInstall(target, profile.archiveUrl, profile.expectedSha256)
                res.lines.forEach {
                    processManager.appendLine(sessionId, it, if (res.success) TerminalLineType.STDOUT else TerminalLineType.WARNING)
                }
            }
            "login" -> {
                val res = distroManager.loginDistro(target)
                res.lines.forEach {
                    val lineType = when {
                        it.startsWith("[XENUS DENIED]") -> TerminalLineType.XENUS_DENIED
                        res.success -> TerminalLineType.STDOUT
                        else -> TerminalLineType.WARNING
                    }
                    processManager.appendLine(sessionId, it, lineType)
                }
            }
            "backup" -> {
                val res = distroManager.backupDistro(target)
                res.lines.forEach {
                    processManager.appendLine(sessionId, it, if (res.success) TerminalLineType.STDOUT else TerminalLineType.STDERR)
                }
            }
            "remove" -> {
                val res = distroManager.removeDistro(target)
                res.lines.forEach {
                    processManager.appendLine(sessionId, it, if (res.success) TerminalLineType.STDOUT else TerminalLineType.STDERR)
                }
            }
            else -> {
                processManager.appendLine(
                    sessionId,
                    "proot-distro usage: proot-distro <list | install <distro> | login <distro> | backup <distro> | remove <distro>>",
                    TerminalLineType.SYSTEM
                )
            }
        }
    }

    private suspend fun handleXenusCommand(sessionId: String, args: List<String>) {
        val sub = args.firstOrNull()
        if (sub == "status" || sub == "policy") {
            val gate = xenusProvider.evaluateAndAudit(
                scope = XenusScope.TERMINAL_ACCESS,
                operation = "xenus.status",
                target = "policy-table",
                layer = PermissionLayer.XENUS_POLICY
            )
            if (gate is XenusDecision.Denied) {
                processManager.appendLine(sessionId, "[XENUS DENIED] ${gate.reason}", TerminalLineType.XENUS_DENIED)
                return
            }
            val policies = xenusProvider.observePolicies().first()
            policies.forEach { rule ->
                processManager.appendLine(sessionId, "${rule.scope.name.padEnd(20)} -> ${rule.action.label}", TerminalLineType.STDOUT)
            }
            return
        }

        val launch = displayManager.requestXenusDisplayLaunch("terminal:./xenus")
        launch.diagnostics.forEach { line ->
            val type = when {
                line.startsWith("[XENUS DENIED]") -> TerminalLineType.XENUS_DENIED
                line.startsWith("UNIMPLEMENTED") -> TerminalLineType.WARNING
                else -> TerminalLineType.SYSTEM
            }
            processManager.appendLine(sessionId, line, type)
        }
    }

    private fun printHelp(sessionId: String) {
        val lines = listOf(
            "DEBX Built-in Commands:",
            "  debx status                  Show runtime readiness, ABI, UID, and paths",
            "  pkg update | upgrade         Sync repo probes and upgrade installed DEBX scripts",
            "  pkg install|remove <pkg>     Manage DEBX packages (proot-distro, xenus-cli, etc.)",
            "  pkg search <query>           Search DEBX package catalog",
            "  proot-distro list|install|login|backup|remove <distro>",
            "  ./xenus                      Request XENUS graphical display session (:0)",
            "  xenus status                 Inspect active XENUS permission policies",
            "  cd <dir> / export K=V / clear",
            "POSIX Shell (/system/bin/sh):",
            "  Any other command (ls, pwd, uname -a, id, env, mkdir, cat, sha256sum, df -h, ...)",
            "  executes directly against the real Android OS shell in DEBX persistent storage."
        )
        lines.forEach { processManager.appendLine(sessionId, it, TerminalLineType.SYSTEM) }
    }

    private fun tokenizeCommand(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        for (ch in input) {
            when {
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        return tokens
    }
}

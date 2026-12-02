package com.example.debx.core.runtime

import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.TerminalLine
import com.example.debx.core.model.TerminalLineType
import com.example.debx.core.model.TerminalSession
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusScope
import com.example.debx.core.security.XenusPermissionProvider
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DebxProcessManager(
    private val paths: DebxEnvironmentPaths,
    private val bootstrap: DebxBootstrap,
    private val xenusProvider: XenusPermissionProvider,
    private val appScope: CoroutineScope
) {
    private val lineIdCounter = AtomicLong(1L)
    private val activeProcesses = ConcurrentHashMap<String, Process>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val sessionEnvOverrides = ConcurrentHashMap<String, MutableMap<String, String>>()

    private val _sessions = MutableStateFlow<List<TerminalSession>>(emptyList())
    val sessions: StateFlow<List<TerminalSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow("")
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    init {
        createSession(initial = true)
    }

    fun createSession(initial: Boolean = false): String {
        if (!initial) {
            bootstrap.ensureInitialized()
        }
        val id = UUID.randomUUID().toString().take(8)
        val index = _sessions.value.size + 1
        val session = TerminalSession(
            id = id,
            title = "tty$index",
            workingDirectory = paths.homeDir.absolutePath,
            environmentTag = "debx-base",
            lines = buildBannerLines(initial)
        )
        sessionEnvOverrides[id] = mutableMapOf()
        _sessions.update { it + session }
        if (initial || _activeSessionId.value.isEmpty()) {
            _activeSessionId.value = id
        } else {
            _activeSessionId.value = id
        }
        return id
    }

    fun selectSession(sessionId: String) {
        if (_sessions.value.any { it.id == sessionId }) {
            _activeSessionId.value = sessionId
        }
    }

    fun closeSession(sessionId: String) {
        terminateRunningProcess(sessionId)
        sessionEnvOverrides.remove(sessionId)
        val remaining = _sessions.value.filterNot { it.id == sessionId }
        if (remaining.isEmpty()) {
            _sessions.value = emptyList()
            createSession(initial = true)
        } else {
            _sessions.value = remaining
            if (_activeSessionId.value == sessionId) {
                _activeSessionId.value = remaining.last().id
            }
        }
    }

    fun clearSessionLines(sessionId: String) {
        updateSession(sessionId) { it.copy(lines = emptyList()) }
    }

    fun appendLine(sessionId: String, text: String, type: TerminalLineType) {
        val newLine = TerminalLine(
            id = lineIdCounter.getAndIncrement(),
            text = text,
            type = type
        )
        updateSession(sessionId) { session ->
            val trimmed = if (session.lines.size > 600) session.lines.takeLast(500) else session.lines
            session.copy(lines = trimmed + newLine)
        }
    }

    fun updateWorkingDirectory(sessionId: String, newDir: File) {
        updateSession(sessionId) { it.copy(workingDirectory = newDir.canonicalPath) }
    }

    fun setSessionEnv(sessionId: String, key: String, value: String) {
        sessionEnvOverrides.getOrPut(sessionId) { mutableMapOf() }[key] = value
    }

    fun getSessionEnv(sessionId: String): Map<String, String> =
        sessionEnvOverrides[sessionId]?.toMap() ?: emptyMap()

    fun terminateRunningProcess(sessionId: String) {
        activeProcesses.remove(sessionId)?.let { proc ->
            runCatching { proc.destroy() }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && proc.isAlive) {
                runCatching { proc.destroyForcibly() }
            }
            appendLine(sessionId, "^C Process terminated by user.", TerminalLineType.WARNING)
        }
        activeJobs.remove(sessionId)?.cancel()
        updateSession(sessionId) { it.copy(isRunningProcess = false, activeCommand = null) }
    }

    suspend fun executeNativeShellCommand(
        sessionId: String,
        command: String,
        shellExecutable: String = "/system/bin/sh"
    ) {
        val session = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        val terminalGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.TERMINAL_ACCESS,
            operation = "terminal.exec",
            target = command.take(64),
            layer = PermissionLayer.XENUS_POLICY
        )
        if (terminalGate is XenusDecision.Denied) {
            appendLine(sessionId, "[XENUS DENIED] ${terminalGate.reason}", TerminalLineType.XENUS_DENIED)
            return
        }

        val processGate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.PROCESSES,
            operation = "process.spawn",
            target = shellExecutable,
            layer = PermissionLayer.LINUX_USERSPACE
        )
        if (processGate is XenusDecision.Denied) {
            appendLine(sessionId, "[XENUS DENIED] ${processGate.reason}", TerminalLineType.XENUS_DENIED)
            return
        }

        val shellFile = File(shellExecutable)
        if (!shellFile.exists()) {
            appendLine(
                sessionId,
                "Shell executable not found at $shellExecutable",
                TerminalLineType.STDERR
            )
            return
        }

        val workDir = File(session.workingDirectory).takeIf { it.exists() && it.isDirectory }
            ?: paths.homeDir

        val job = appScope.launch(Dispatchers.IO) {
            updateSession(sessionId) { it.copy(isRunningProcess = true, activeCommand = command) }
            try {
                val envMap = paths.buildEnvironmentMap(
                    extraEnv = getSessionEnv(sessionId),
                    customShell = shellExecutable
                )
                val pb = ProcessBuilder(shellExecutable, "-c", command)
                pb.directory(workDir)
                pb.environment().putAll(envMap)

                val process = pb.start()
                activeProcesses[sessionId] = process

                val stdoutJob = launch(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            appendLine(sessionId, line, TerminalLineType.STDOUT)
                            line = reader.readLine()
                        }
                    }
                }
                val stderrJob = launch(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            appendLine(sessionId, line, TerminalLineType.STDERR)
                            line = reader.readLine()
                        }
                    }
                }

                stdoutJob.join()
                stderrJob.join()
                val exitCode = withContext(Dispatchers.IO) { process.waitFor() }
                if (exitCode != 0) {
                    appendLine(sessionId, "[exit $exitCode]", TerminalLineType.WARNING)
                }
            } catch (t: Throwable) {
                appendLine(
                    sessionId,
                    "Process error: ${t.message ?: t::class.simpleName}",
                    TerminalLineType.STDERR
                )
            } finally {
                activeProcesses.remove(sessionId)
                activeJobs.remove(sessionId)
                updateSession(sessionId) { it.copy(isRunningProcess = false, activeCommand = null) }
            }
        }
        activeJobs[sessionId] = job
    }

    private fun updateSession(sessionId: String, transform: (TerminalSession) -> TerminalSession) {
        _sessions.update { list ->
            list.map { if (it.id == sessionId) transform(it) else it }
        }
    }

    private fun buildBannerLines(initial: Boolean = false): List<TerminalLine> {
        val status = if (initial) bootstrap.initialSnapshot() else bootstrap.inspectEnvironment()
        val prootReady = status.components.firstOrNull { it.id == "proot_runtime" }?.readiness?.label ?: "Native Pending"
        val x11Ready = status.components.firstOrNull { it.id == "x11_display" }?.readiness?.label ?: "Native Pending"
        return listOf(
            TerminalLine(
                id = lineIdCounter.getAndIncrement(),
                text = "DEBX Base Environment v0.1.0 (${status.primaryAbi}) • UID ${status.appUid} (non-root)",
                type = TerminalLineType.SYSTEM
            ),
            TerminalLine(
                id = lineIdCounter.getAndIncrement(),
                text = "Runtime: /system/bin/sh [ACTIVE] • PRoot [$prootReady] • X11 [$x11Ready]",
                type = TerminalLineType.SYSTEM
            ),
            TerminalLine(
                id = lineIdCounter.getAndIncrement(),
                text = "Type 'help' for DEBX commands (pkg, proot-distro, xenus, debx) or run POSIX shell commands.",
                type = TerminalLineType.SYSTEM
            )
        )
    }
}

package com.example.debx.core.display

import com.example.debx.core.model.DisplayServerState
import com.example.debx.core.model.DisplaySessionConfig
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusScope
import com.example.debx.core.runtime.DebxEnvironmentPaths
import com.example.debx.core.security.XenusPermissionProvider
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class XenusDisplayLaunchResult(
    val permitted: Boolean,
    val nativeServerAvailable: Boolean,
    val diagnostics: List<String>
)

class DebxDisplayManager(
    private val paths: DebxEnvironmentPaths,
    private val xenusProvider: XenusPermissionProvider
) {
    private val _sessionConfig = MutableStateFlow(
        DisplaySessionConfig(
            displayId = ":0",
            widthPx = 1280,
            heightPx = 720,
            dpi = 160,
            socketPath = File(paths.x11SocketDir, "X0").absolutePath,
            serverState = if (paths.x11ServerBinaryFile() != null) {
                DisplayServerState.SESSION_CONFIGURED
            } else {
                DisplayServerState.NATIVE_SERVER_UNIMPLEMENTED
            }
        )
    )
    val sessionConfig: StateFlow<DisplaySessionConfig> = _sessionConfig.asStateFlow()

    fun updateResolution(width: Int, height: Int, dpi: Int) {
        _sessionConfig.update {
            it.copy(widthPx = width, heightPx = height, dpi = dpi)
        }
    }

    suspend fun requestXenusDisplayLaunch(source: String): XenusDisplayLaunchResult {
        val gate = xenusProvider.evaluateAndAudit(
            scope = XenusScope.DISPLAY_ACCESS,
            operation = "display.launch_xenus",
            target = "${_sessionConfig.value.displayId} ($source)",
            layer = PermissionLayer.XENUS_POLICY
        )
        if (gate is XenusDecision.Denied) {
            return XenusDisplayLaunchResult(
                permitted = false,
                nativeServerAvailable = false,
                diagnostics = listOf("[XENUS DENIED] ${gate.reason}")
            )
        }

        val x11Binary = paths.x11ServerBinaryFile()
        if (x11Binary == null) {
            val status = "XENUS Display Policy GRANTED, but integrated X11 native server (libxdebx.so) is not yet implemented."
            _sessionConfig.update {
                it.copy(
                    serverState = DisplayServerState.NATIVE_SERVER_UNIMPLEMENTED,
                    xenusSurfaceStatus = status
                )
            }
            return XenusDisplayLaunchResult(
                permitted = true,
                nativeServerAvailable = false,
                diagnostics = listOf(
                    "XENUS Display Access: GRANTED (audited)",
                    "Target DISPLAY=${_sessionConfig.value.displayId} (${_sessionConfig.value.widthPx}x${_sessionConfig.value.heightPx} @ ${_sessionConfig.value.dpi} DPI)",
                    "Reserved Socket Path: ${_sessionConfig.value.socketPath}",
                    "UNIMPLEMENTED NATIVE COMPONENT: Integrated X11 display server (libxdebx.so) is not yet implemented/tested.",
                    "DEBX will not render a fake desktop canvas. Graphical X11 surface will bind here once libxdebx.so is integrated."
                )
            )
        }

        _sessionConfig.update {
            it.copy(
                serverState = DisplayServerState.SESSION_CONFIGURED,
                xenusSurfaceStatus = "Native X11 bridge found at ${x11Binary.absolutePath}"
            )
        }
        return XenusDisplayLaunchResult(
            permitted = true,
            nativeServerAvailable = true,
            diagnostics = listOf("Native X11 server located at ${x11Binary.absolutePath}")
        )
    }
}

package com.example.debx.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.debx.core.model.DisplaySessionConfig
import com.example.debx.ui.components.BadgeTone
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxStatusBadge
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.debx.ui.components.MonospacePathLine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDebxColors

@Composable
fun DisplayScreen(
    config: DisplaySessionConfig,
    diagnostics: List<String>,
    onUpdateResolution: (width: Int, height: Int, dpi: Int) -> Unit,
    onRequestXenusLaunch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDebxColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            DebxSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DebxSectionHeader(
                        title = "Integrated Display Manager",
                        subtitle = "Built-in X11 session architecture (no Termux:X11 required)",
                        icon = Icons.Default.DesktopWindows
                    )
                }
                DebxStatusBadge(
                    text = config.serverState.label,
                    tone = BadgeTone.PENDING
                )
                Text(
                    text = config.xenusSurfaceStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = ext.statusPendingContainer,
                border = BorderStroke(1.dp, ext.statusPending.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = ext.statusPending
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Unimplemented Native X11 Server (libxdebx.so)",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.statusPending
                        )
                        Text(
                            text = "DEBX enforces XENUS DISPLAY_ACCESS policy, manages DISPLAY=${config.displayId} session parameters, and reserves the Unix domain socket path, but does not render a simulated X11 desktop before native X11 integration is built.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Display Session Profile (${config.displayId})",
                    subtitle = "Target framebuffer & DPI parameters"
                )
                MonospacePathLine("TARGET SOCKET", config.socketPath)
                Text(
                    text = "Active preset: ${config.widthPx} × ${config.heightPx} @ ${config.dpi} DPI",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )

                val presets = listOf(
                    Triple(1280, 720, 160),
                    Triple(1920, 1080, 213),
                    Triple(800, 600, 120)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (w, h, dpi) ->
                        FilterChip(
                            selected = config.widthPx == w && config.heightPx == h,
                            onClick = { onUpdateResolution(w, h, dpi) },
                            label = { Text("${w}x${h}", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Button(
                    onClick = onRequestXenusLaunch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("display_launch_xenus_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Test ./xenus Display Launch Gate")
                }
            }
        }

        if (diagnostics.isNotEmpty()) {
            item {
                DebxSurfaceCard(containerColor = ext.terminalSurface) {
                    Text(
                        text = "./xenus Launch Diagnostics",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    diagnostics.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

package com.example.debx.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.debx.core.model.AuditLogRecord
import com.example.debx.core.model.DebxPackage
import com.example.debx.core.model.DistroProfile
import com.example.debx.core.model.EnvironmentSnapshot
import com.example.debx.ui.components.BadgeTone
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxStatusBadge
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.debx.ui.components.MonospacePathLine
import com.example.debx.ui.components.formatByteSize
import com.example.debx.ui.components.toBadgeTone
import com.example.debx.ui.navigation.DebxDestination
import com.example.ui.theme.LocalDebxColors

@Composable
fun DashboardScreen(
    environment: EnvironmentSnapshot,
    distros: List<DistroProfile>,
    packages: List<DebxPackage>,
    recentAudits: List<AuditLogRecord>,
    onNavigate: (DebxDestination) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDebxColors.current
    val installedPkgCount = packages.count { it.installed }
    val installedDistroCount = distros.count { it.state.name == "INSTALLED" }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .heightIn(min = 188.dp)
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_debx_architecture_banner),
                    contentDescription = stringResource(R.string.cd_architecture_banner),
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    ext.terminalSurface.copy(alpha = 0.94f),
                                    ext.terminalSurface.copy(alpha = 0.78f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DebxStatusBadge(text = "DEBX PLATFORM v0.1", tone = BadgeTone.GOLD)
                        DebxStatusBadge(text = environment.primaryAbi, tone = BadgeTone.ACTIVE)
                    }
                    Text(
                        text = "Independent Linux Environment",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = environment.privilegeStatement,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onNavigate(DebxDestination.Terminal) },
                            modifier = Modifier.testTag("dashboard_open_terminal_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Terminal,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("Open Terminal")
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("dashboard_refresh_btn")
                        ) {
                            Text("Probe Runtime")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricTile(
                    title = "Installed Pkgs",
                    value = "$installedPkgCount / ${packages.size}",
                    icon = Icons.Default.Inventory2,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(DebxDestination.Packages) }
                )
                MetricTile(
                    title = "Distro RootFS",
                    value = "$installedDistroCount Ready",
                    icon = Icons.Default.Storage,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(DebxDestination.Distros) }
                )
                MetricTile(
                    title = "DEBX Used",
                    value = formatByteSize(environment.usedStorageBytes),
                    icon = Icons.Default.Folder,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(DebxDestination.Files) }
                )
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Quick Workspace Modules",
                    subtitle = "Direct access to all DEBX subsystems",
                    icon = Icons.Default.Build
                )
                val shortcuts = listOf(
                    Triple("Terminal", Icons.Default.Terminal, DebxDestination.Terminal),
                    Triple("Distros", Icons.Default.Storage, DebxDestination.Distros),
                    Triple("Packages", Icons.Default.Inventory2, DebxDestination.Packages),
                    Triple("Files", Icons.Default.Folder, DebxDestination.Files),
                    Triple("Display", Icons.Default.DesktopWindows, DebxDestination.Display),
                    Triple("XENUS", Icons.Default.Security, DebxDestination.Xenus),
                    Triple("Settings", Icons.Default.Settings, DebxDestination.Settings)
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shortcuts.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { (label, icon, dest) ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("quick_nav_${dest.route}")
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable { onNavigate(dest) },
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = label,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Runtime & Native Component Readiness",
                    subtitle = "Honest subsystem probe — active vs unimplemented native components",
                    icon = Icons.Default.Memory
                )
            }
        }

        items(environment.components, key = { it.id }) { component ->
            DebxSurfaceCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = component.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = component.layer,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DebxStatusBadge(
                        text = component.readiness.label,
                        tone = component.readiness.toBadgeTone()
                    )
                }
                Text(
                    text = component.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Persistent Environment Paths",
                    subtitle = "App-sandbox storage (${formatByteSize(environment.availableStorageBytes)} free)",
                    icon = Icons.Default.Folder
                )
                MonospacePathLine("PREFIX", environment.prefixPath)
                MonospacePathLine("HOME", environment.homePath)
                MonospacePathLine("DISTROS", environment.distrosPath)
                if (recentAudits.isNotEmpty()) {
                    Text(
                        text = "Latest XENUS Audit: ${recentAudits.first().operation} (${if (recentAudits.first().allowed) "ALLOWED" else "DENIED"})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, LocalDebxColors.current.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

package com.example.debx.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.debx.core.model.AuditLogRecord
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.PolicyAction
import com.example.debx.core.model.XenusPolicyRule
import com.example.debx.core.model.XenusScope
import com.example.debx.core.security.AndroidPermissionStatus
import com.example.debx.core.security.LinuxPrivilegeBoundary
import com.example.debx.ui.components.BadgeTone
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxStatusBadge
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun XenusScreen(
    policies: List<XenusPolicyRule>,
    auditLogs: List<AuditLogRecord>,
    androidPermissions: List<AndroidPermissionStatus>,
    linuxBoundary: LinuxPrivilegeBoundary,
    onSetPolicy: (XenusScope, PolicyAction) -> Unit,
    onClearAuditLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "XENUS Permission Center",
                    subtitle = "Explicit boundary separation: Android OS, Linux Userspace, and XENUS Policy",
                    icon = Icons.Default.Security
                )
                DebxStatusBadge(
                    text = "NON-ROOT UID ${linuxBoundary.appUid} (${linuxBoundary.effectiveUsername})",
                    tone = BadgeTone.GOLD
                )
                Text(
                    text = linuxBoundary.privilegeSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Three-Layer Security Architecture",
                    subtitle = "No blurred privilege claims",
                    icon = Icons.Default.Layers
                )
                PermissionLayer.entries.forEach { layer ->
                    Column(
                        modifier = Modifier.padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = layer.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = layer.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Android OS Permissions",
                    subtitle = "Least-privilege Manifest & sandbox status"
                )
                androidPermissions.forEach { perm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = perm.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = perm.layerNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DebxStatusBadge(
                            text = if (perm.granted) "GRANTED" else "MISSING",
                            tone = if (perm.granted) BadgeTone.ACTIVE else BadgeTone.DENIED
                        )
                    }
                }
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "XENUS Runtime Policy Rules",
                    subtitle = "Validated before protected operations across all modules",
                    icon = Icons.Default.Policy
                )
            }
        }

        items(policies, key = { it.scope.name }) { rule ->
            DebxSurfaceCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = rule.scope.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val tone = when (rule.action) {
                        PolicyAction.ALLOW -> BadgeTone.ACTIVE
                        PolicyAction.AUDIT_ONLY -> BadgeTone.GOLD
                        PolicyAction.DENY -> BadgeTone.DENIED
                    }
                    DebxStatusBadge(text = rule.action.label, tone = tone)
                }
                Text(
                    text = rule.scope.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PolicyAction.entries.forEach { action ->
                        FilterChip(
                            selected = rule.action == action,
                            onClick = { onSetPolicy(rule.scope, action) },
                            modifier = Modifier.testTag("xenus_policy_${rule.scope.name}_${action.name}"),
                            label = {
                                Text(action.label, style = MaterialTheme.typography.labelSmall)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "XENUS Audit Log (${auditLogs.size})",
                    subtitle = "Persistent Room record of policy checks",
                    trailing = {
                        IconButton(
                            onClick = onClearAuditLogs,
                            modifier = Modifier.testTag("xenus_clear_audit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear audit logs"
                            )
                        }
                    }
                )
                if (auditLogs.isEmpty()) {
                    Text(
                        text = "No audit events recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(auditLogs.take(40), key = { it.id }) { entry ->
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampEpochMs))
            DebxSurfaceCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$timeStr • ${entry.operation}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    DebxStatusBadge(
                        text = if (entry.allowed) "ALLOWED" else "DENIED",
                        tone = if (entry.allowed) BadgeTone.ACTIVE else BadgeTone.DENIED
                    )
                }
                Text(
                    text = "${entry.layer.label} | ${entry.scope.name} -> ${entry.target}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

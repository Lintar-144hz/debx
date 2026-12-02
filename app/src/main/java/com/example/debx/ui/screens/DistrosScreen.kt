package com.example.debx.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.debx.core.model.DistroBackupItem
import com.example.debx.core.model.DistroInstallState
import com.example.debx.core.model.DistroProfile
import com.example.debx.ui.components.BadgeTone
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxStatusBadge
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.debx.ui.components.MonospacePathLine
import com.example.debx.ui.components.formatByteSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDebxColors

@Composable
fun DistrosScreen(
    distros: List<DistroProfile>,
    backups: List<DistroBackupItem>,
    outputLines: List<String>,
    onDownloadInstall: (distroId: String, url: String, sha256: String) -> Unit,
    onImportLocalArchive: (distroId: String, uri: android.net.Uri, sha256: String) -> Unit,
    onLoginDistro: (distroId: String) -> Unit,
    onBackupDistro: (distroId: String) -> Unit,
    onRestoreDistro: (distroId: String, backupFileName: String) -> Unit,
    onRemoveDistro: (distroId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var downloadDialogDistro by remember { mutableStateOf<DistroProfile?>(null) }
    var importTargetDistroId by remember { mutableStateOf<String?>(null) }
    var importExpectedSha by remember { mutableStateOf("") }

    val archivePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val id = importTargetDistroId
        if (uri != null && id != null) {
            onImportLocalArchive(id, uri, importExpectedSha)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Distribution Manager",
                    subtitle = "proot-distro architecture • Debian ARM64 primary target",
                    icon = Icons.Default.Storage
                )
                Text(
                    text = "Archives are verified with SHA-256 and extracted persistently into app-private storage. Rootless bash/apt execution requires native libproot.so.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (outputLines.isNotEmpty()) {
            item {
                DebxSurfaceCard(containerColor = LocalDebxColors.current.terminalSurface) {
                    Text(
                        text = "Last Distro Operation Output",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    outputLines.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        items(distros, key = { it.id }) { distro ->
            val stateTone = when (distro.state) {
                DistroInstallState.INSTALLED -> BadgeTone.ACTIVE
                DistroInstallState.DOWNLOADING,
                DistroInstallState.VERIFYING,
                DistroInstallState.EXTRACTING -> BadgeTone.GOLD
                DistroInstallState.ERROR -> BadgeTone.DENIED
                DistroInstallState.NOT_INSTALLED -> BadgeTone.NEUTRAL
            }
            val inProgress = distro.state == DistroInstallState.DOWNLOADING ||
                distro.state == DistroInstallState.VERIFYING ||
                distro.state == DistroInstallState.EXTRACTING

            DebxSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = distro.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (distro.primarySupported) {
                                DebxStatusBadge(text = "PRIMARY", tone = BadgeTone.GOLD)
                            }
                        }
                        Text(
                            text = "${distro.releaseName} • ${distro.architecture}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DebxStatusBadge(text = distro.state.label, tone = stateTone)
                }

                Text(
                    text = distro.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (inProgress) {
                    LinearProgressIndicator(
                        progress = { distro.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                MonospacePathLine(
                    label = "ROOTFS PATH",
                    value = distro.rootfsPath
                )
                if (distro.installedSizeBytes > 0L) {
                    Text(
                        text = "Extracted size: ${formatByteSize(distro.installedSizeBytes)} • PRoot binary: ${if (distro.prootBinaryPresent) "Present" else "Pending libproot.so"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (distro.statusDetail.isNotBlank()) {
                    Text(
                        text = distro.statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (distro.state == DistroInstallState.INSTALLED) {
                        Button(
                            onClick = { onLoginDistro(distro.id) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("distro_login_${distro.id}")
                        ) {
                            Icon(Icons.Default.Terminal, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Login")
                        }
                        OutlinedButton(
                            onClick = { onBackupDistro(distro.id) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("distro_backup_${distro.id}")
                        ) {
                            Icon(Icons.Default.Backup, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Backup")
                        }
                        OutlinedButton(
                            onClick = { onRemoveDistro(distro.id) },
                            modifier = Modifier.testTag("distro_remove_${distro.id}")
                        ) {
                            Icon(Icons.Default.DeleteOutline, "Remove ${distro.displayName}", Modifier.size(18.dp))
                        }
                    } else if (distro.primarySupported) {
                        Button(
                            onClick = { downloadDialogDistro = distro },
                            enabled = !inProgress,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("distro_download_${distro.id}")
                        ) {
                            Icon(Icons.Default.CloudDownload, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Download")
                        }
                        OutlinedButton(
                            onClick = {
                                importTargetDistroId = distro.id
                                importExpectedSha = ""
                                archivePicker.launch(arrayOf("application/gzip", "application/x-tar", "application/octet-stream", "*/*"))
                            },
                            enabled = !inProgress,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("distro_import_${distro.id}")
                        ) {
                            Icon(Icons.Default.Archive, stringResource(R.string.cd_import_archive), Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Import .tar.gz")
                        }
                    } else {
                        DebxStatusBadge(text = "EXTENSIBLE SLOT", tone = BadgeTone.NEUTRAL)
                    }
                }
            }
        }

        if (backups.isNotEmpty()) {
            item {
                DebxSurfaceCard {
                    DebxSectionHeader(
                        title = "RootFS Backups",
                        subtitle = "Persistent .tar.gz snapshots in debx/backups",
                        icon = Icons.Default.Backup
                    )
                    backups.forEach { backup ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = backup.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${backup.distroId} • ${formatByteSize(backup.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { onRestoreDistro(backup.distroId, backup.fileName) },
                                modifier = Modifier.testTag("restore_${backup.fileName}")
                            ) {
                                Icon(Icons.Default.Restore, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Restore")
                            }
                        }
                    }
                }
            }
        }
    }

    downloadDialogDistro?.let { target ->
        var urlInput by remember(target.id) { mutableStateOf(target.archiveUrl) }
        var shaInput by remember(target.id) { mutableStateOf(target.expectedSha256) }
        AlertDialog(
            onDismissRequest = { downloadDialogDistro = null },
            title = { Text("Install ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter a .tar.gz rootfs archive URL and optional SHA-256 checksum for verification before extraction.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("RootFS Archive URL (.tar.gz / .tar)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = shaInput,
                        onValueChange = { shaInput = it },
                        label = { Text("Expected SHA-256 (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        downloadDialogDistro = null
                        onDownloadInstall(target.id, urlInput, shaInput)
                    },
                    modifier = Modifier.testTag("confirm_distro_download_btn")
                ) {
                    Text("Download & Verify")
                }
            },
            dismissButton = {
                TextButton(onClick = { downloadDialogDistro = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

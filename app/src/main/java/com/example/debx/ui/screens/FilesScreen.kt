package com.example.debx.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.debx.core.model.EnvironmentSnapshot
import com.example.debx.core.model.FileSystemNode
import com.example.debx.ui.FileExplorerUiState
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.debx.ui.components.formatByteSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDebxColors

@Composable
fun FilesScreen(
    state: FileExplorerUiState,
    environment: EnvironmentSnapshot,
    onNavigatePath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onOpenNode: (FileSystemNode) -> Unit,
    onCreateDirectory: (String) -> Unit,
    onDeleteNode: (FileSystemNode) -> Unit,
    onDismissPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMkdirDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Persistent File Explorer",
                    subtitle = "App-sandbox Linux root & user storage",
                    icon = Icons.Default.Folder,
                    trailing = {
                        Row {
                            IconButton(
                                onClick = onNavigateUp,
                                enabled = state.currentPath != state.rootPath,
                                modifier = Modifier.testTag("files_up_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_parent_directory))
                            }
                            IconButton(
                                onClick = { showMkdirDialog = true },
                                modifier = Modifier.testTag("files_mkdir_btn")
                            ) {
                                Icon(Icons.Default.CreateNewFolder, stringResource(R.string.cd_create_directory))
                            }
                            IconButton(
                                onClick = { onNavigatePath(state.currentPath) },
                                modifier = Modifier.testTag("files_refresh_btn")
                            ) {
                                Icon(Icons.Default.Refresh, stringResource(R.string.cd_refresh))
                            }
                        }
                    }
                )

                Text(
                    text = state.currentPath,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { onNavigatePath(state.rootPath) },
                        label = { Text("DEBX_ROOT") }
                    )
                    AssistChip(
                        onClick = { onNavigatePath(environment.homePath) },
                        label = { Text("HOME") }
                    )
                    AssistChip(
                        onClick = { onNavigatePath(environment.prefixPath) },
                        label = { Text("PREFIX/usr") }
                    )
                    AssistChip(
                        onClick = { onNavigatePath(environment.distrosPath) },
                        label = { Text("distros") }
                    )
                    AssistChip(
                        onClick = { onNavigatePath(environment.backupsPath) },
                        label = { Text("backups") }
                    )
                }

                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalDebxColors.current.statusDenied
                    )
                }
            }
        }

        if (state.nodes.isEmpty() && state.errorMessage == null) {
            item {
                DebxSurfaceCard {
                    Text(
                        text = "Directory is empty.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(state.nodes, key = { it.absolutePath }) { node ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenNode(node) }
                    .testTag("file_node_${node.name}"),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, LocalDebxColors.current.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (node.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                            contentDescription = if (node.isDirectory) "Directory" else "File",
                            tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = node.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = if (node.isDirectory) {
                                "${node.permissionsText} • ${node.childCount} items"
                            } else {
                                "${node.permissionsText} • ${formatByteSize(node.sizeBytes)}"
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDeleteNode(node) },
                        modifier = Modifier.testTag("delete_node_${node.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete ${node.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showMkdirDialog) {
        var dirName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            title = { Text("New Directory") },
            text = {
                OutlinedTextField(
                    value = dirName,
                    onValueChange = { dirName = it },
                    label = { Text("Directory name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMkdirDialog = false
                        onCreateDirectory(dirName)
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMkdirDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (state.previewFileName != null && state.previewContent != null) {
        AlertDialog(
            onDismissRequest = onDismissPreview,
            title = {
                Text(
                    text = state.previewFileName,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = state.previewContent,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissPreview) {
                    Text(stringResource(R.string.cd_close_dialog))
                }
            }
        )
    }
}

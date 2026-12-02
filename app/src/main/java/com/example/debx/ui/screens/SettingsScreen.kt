package com.example.debx.ui.screens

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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.debx.core.model.DebxUserSettings
import com.example.debx.core.model.EnvironmentSnapshot
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.debx.ui.components.MonospacePathLine
import com.example.debx.ui.components.formatByteSize
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: DebxUserSettings,
    environment: EnvironmentSnapshot,
    onTerminalFontSizeChange: (Int) -> Unit,
    onSaveRepoUrl: (String) -> Unit,
    onRebootstrap: () -> Unit,
    modifier: Modifier = Modifier
) {
    var repoInput by remember(settings.customRepoUrl) { mutableStateOf(settings.customRepoUrl) }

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
                    title = "Terminal Preferences",
                    subtitle = "Typography and shell defaults",
                    icon = Icons.Default.Terminal
                )
                Text(
                    text = "Terminal Font Size: ${settings.terminalFontSizeSp} sp",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Slider(
                    value = settings.terminalFontSizeSp.toFloat(),
                    onValueChange = { onTerminalFontSizeChange(it.roundToInt()) },
                    valueRange = 10f..20f,
                    steps = 9,
                    modifier = Modifier.testTag("settings_font_slider")
                )
                MonospacePathLine("DEFAULT SHELL", settings.defaultShell)
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Package Repository Configuration",
                    subtitle = "Configure custom DEBX ARM64 package mirror URL",
                    icon = Icons.Default.Settings
                )
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("Primary Repository URL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_repo_url_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { onSaveRepoUrl(repoInput) },
                        modifier = Modifier.testTag("settings_save_repo_btn")
                    ) {
                        Text("Save Repository")
                    }
                }
            }
        }

        item {
            DebxSurfaceCard {
                DebxSectionHeader(
                    title = "Persistent Environment & Storage",
                    subtitle = "Used: ${formatByteSize(environment.usedStorageBytes)} • Available: ${formatByteSize(environment.availableStorageBytes)}",
                    icon = Icons.Default.Storage
                )
                MonospacePathLine("SUPPORTED ABIS", environment.supportedAbis.joinToString(", "))
                MonospacePathLine("PREFIX", environment.prefixPath)
                MonospacePathLine("HOME", environment.homePath)
                MonospacePathLine("ARCHIVE CACHE", environment.cachePath)
                MonospacePathLine("BACKUPS", environment.backupsPath)

                OutlinedButton(
                    onClick = onRebootstrap,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_rebootstrap_btn")
                ) {
                    Icon(Icons.Default.Build, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Verify & Re-bootstrap DEBX Directories")
                }
            }
        }
    }
}

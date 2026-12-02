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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.debx.core.model.DebxPackage
import com.example.debx.core.model.PackageRepoEntry
import com.example.debx.core.model.PackageType
import com.example.debx.ui.components.BadgeTone
import com.example.debx.ui.components.DebxSectionHeader
import com.example.debx.ui.components.DebxStatusBadge
import com.example.debx.ui.components.DebxSurfaceCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDebxColors

private enum class PkgFilter(val label: String) {
    ALL("All"),
    INSTALLED("Installed"),
    SCRIPTS("DEBX Scripts"),
    NATIVE("Native ELF")
}

@Composable
fun PackagesScreen(
    packages: List<DebxPackage>,
    repos: List<PackageRepoEntry>,
    outputLines: List<String>,
    isBusy: Boolean,
    onPkgUpdate: () -> Unit,
    onPkgUpgrade: () -> Unit,
    onInstallPackage: (String) -> Unit,
    onRemovePackage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(PkgFilter.ALL) }

    val filtered = packages.filter { pkg ->
        val matchesQuery = searchQuery.isBlank() ||
            pkg.name.contains(searchQuery, ignoreCase = true) ||
            pkg.description.contains(searchQuery, ignoreCase = true)
        val matchesFilter = when (selectedFilter) {
            PkgFilter.ALL -> true
            PkgFilter.INSTALLED -> pkg.installed
            PkgFilter.SCRIPTS -> pkg.packageType != PackageType.NATIVE_ELF_REQUIRED
            PkgFilter.NATIVE -> pkg.packageType == PackageType.NATIVE_ELF_REQUIRED
        }
        matchesQuery && matchesFilter
    }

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
                    title = "DEBX Package Manager",
                    subtitle = "pkg update / upgrade / install / remove",
                    icon = Icons.Default.Inventory2
                )
                repos.forEach { repo ->
                    Text(
                        text = "${repo.name}: ${repo.url}\nStatus: ${repo.lastSyncStatus}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onPkgUpdate,
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pkg_update_btn")
                    ) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("pkg update")
                    }
                    OutlinedButton(
                        onClick = onPkgUpgrade,
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pkg_upgrade_btn")
                    ) {
                        Icon(Icons.Default.Upgrade, null, Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("pkg upgrade")
                    }
                }
            }
        }

        if (outputLines.isNotEmpty()) {
            item {
                DebxSurfaceCard(containerColor = LocalDebxColors.current.terminalSurface) {
                    Text(
                        text = "pkg Console Output",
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

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pkg_search_input"),
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    placeholder = { Text(stringResource(R.string.search_packages_placeholder)) },
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PkgFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        items(filtered, key = { it.name }) { pkg ->
            val tone = when {
                pkg.installed -> BadgeTone.ACTIVE
                pkg.packageType == PackageType.NATIVE_ELF_REQUIRED -> BadgeTone.PENDING
                else -> BadgeTone.GOLD
            }
            val badgeText = when {
                pkg.installed && pkg.upgradeAvailable -> "UPGRADEABLE"
                pkg.installed -> "INSTALLED"
                else -> pkg.packageType.label
            }

            DebxSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pkg.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "v${pkg.version} • ${pkg.architecture} • ${pkg.repository}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DebxStatusBadge(text = badgeText, tone = tone)
                }

                Text(
                    text = pkg.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (pkg.installed) {
                        if (pkg.name != "debx-base") {
                            OutlinedButton(
                                onClick = { onRemovePackage(pkg.name) },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("pkg_remove_${pkg.name}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Remove")
                            }
                        }
                    } else {
                        Button(
                            onClick = { onInstallPackage(pkg.name) },
                            enabled = !isBusy,
                            modifier = Modifier.testTag("pkg_install_${pkg.name}")
                        ) {
                            Icon(Icons.Default.Download, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Install")
                        }
                    }
                }
            }
        }
    }
}

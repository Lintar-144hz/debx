package com.example.debx.ui.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.debx.ui.DebxViewModel
import com.example.debx.ui.components.BadgeTone
import com.example.debx.ui.components.DebxStatusBadge
import com.example.debx.ui.screens.DashboardScreen
import com.example.debx.ui.screens.DisplayScreen
import com.example.debx.ui.screens.DistrosScreen
import com.example.debx.ui.screens.FilesScreen
import com.example.debx.ui.screens.PackagesScreen
import com.example.debx.ui.screens.SettingsScreen
import com.example.debx.ui.screens.TerminalScreen
import com.example.debx.ui.screens.XenusScreen
import kotlinx.coroutines.launch

sealed class DebxDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
    val showInBottomBar: Boolean
) {
    data object Dashboard : DebxDestination("dashboard", R.string.nav_dashboard, Icons.Default.Dashboard, true)
    data object Terminal : DebxDestination("terminal", R.string.nav_terminal, Icons.Default.Terminal, true)
    data object Distros : DebxDestination("distros", R.string.nav_distros, Icons.Default.Storage, true)
    data object Packages : DebxDestination("packages", R.string.nav_packages, Icons.Default.Inventory2, true)
    data object Files : DebxDestination("files", R.string.nav_files, Icons.Default.Folder, false)
    data object Display : DebxDestination("display", R.string.nav_display, Icons.Default.DesktopWindows, false)
    data object Xenus : DebxDestination("xenus", R.string.nav_xenus, Icons.Default.Security, true)
    data object Settings : DebxDestination("settings", R.string.nav_settings, Icons.Default.Settings, false)

    companion object {
        val all: List<DebxDestination> = listOf(
            Dashboard, Terminal, Distros, Packages, Files, Display, Xenus, Settings
        )
        val bottomBarItems: List<DebxDestination> = all.filter { it.showInBottomBar }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebxAppShell(
    viewModel: DebxViewModel
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: DebxDestination.Dashboard.route
    val currentDestination = DebxDestination.all.firstOrNull { it.route == currentRoute } ?: DebxDestination.Dashboard

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val environment by viewModel.environment.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val commandHistory by viewModel.commandHistory.collectAsStateWithLifecycle()
    val distros by viewModel.distros.collectAsStateWithLifecycle()
    val backups by viewModel.distroBackups.collectAsStateWithLifecycle()
    val distroOutput by viewModel.distroOutput.collectAsStateWithLifecycle()
    val packages by viewModel.packages.collectAsStateWithLifecycle()
    val repos by viewModel.repos.collectAsStateWithLifecycle()
    val pkgOutput by viewModel.pkgOutput.collectAsStateWithLifecycle()
    val pkgBusy by viewModel.pkgBusy.collectAsStateWithLifecycle()
    val fileExplorer by viewModel.fileExplorer.collectAsStateWithLifecycle()
    val displaySession by viewModel.displaySession.collectAsStateWithLifecycle()
    val displayDiagnostics by viewModel.displayDiagnostics.collectAsStateWithLifecycle()
    val policies by viewModel.policies.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val navigateTo: (DebxDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !isWideScreen,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_debx_launcher_foreground),
                                contentDescription = stringResource(R.string.cd_debx_logo),
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(MaterialTheme.shapes.small)
                            )
                            Column {
                                Text(
                                    text = "DEBX",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Linux Platform • ${environment.primaryAbi}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        DebxDestination.all.forEach { dest ->
                            val label = stringResource(dest.labelRes)
                            NavigationDrawerItem(
                                label = { Text(label) },
                                selected = currentRoute == dest.route,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    navigateTo(dest)
                                },
                                icon = { Icon(dest.icon, label) },
                                modifier = Modifier
                                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                                    .testTag("drawer_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Spacer(Modifier.size(8.dp))
                        DebxDestination.all.forEach { dest ->
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTo(dest) },
                                icon = { Icon(dest.icon, label) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = stringResource(currentDestination.labelRes),
                                        style = MaterialTheme.typography.headlineSmall
                                    )
                                    DebxStatusBadge(
                                        text = "UID ${environment.appUid}",
                                        tone = BadgeTone.GOLD
                                    )
                                }
                            },
                            navigationIcon = {
                                if (!isWideScreen) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_drawer_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Menu,
                                            contentDescription = stringResource(R.string.cd_open_drawer)
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    },
                    bottomBar = {
                        if (!isWideScreen) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                DebxDestination.bottomBarItems.forEach { dest ->
                                    val label = stringResource(dest.labelRes)
                                    NavigationBarItem(
                                        selected = currentRoute == dest.route,
                                        onClick = { navigateTo(dest) },
                                        icon = { Icon(dest.icon, label) },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier.testTag("bottom_nav_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = DebxDestination.Dashboard.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        composable(DebxDestination.Dashboard.route) {
                            DashboardScreen(
                                environment = environment,
                                distros = distros,
                                packages = packages,
                                recentAudits = auditLogs,
                                onNavigate = navigateTo,
                                onRefresh = viewModel::refreshEnvironment
                            )
                        }
                        composable(DebxDestination.Terminal.route) {
                            TerminalScreen(
                                sessions = sessions,
                                activeSessionId = activeSessionId,
                                commandHistory = commandHistory,
                                fontSizeSp = settings.terminalFontSizeSp,
                                onSelectSession = viewModel::selectTerminalSession,
                                onNewSession = viewModel::createTerminalSession,
                                onCloseSession = viewModel::closeTerminalSession,
                                onRunCommand = viewModel::runTerminalCommand,
                                onStopProcess = viewModel::stopActiveProcess
                            )
                        }
                        composable(DebxDestination.Distros.route) {
                            DistrosScreen(
                                distros = distros,
                                backups = backups,
                                outputLines = distroOutput,
                                onDownloadInstall = viewModel::downloadAndInstallDistro,
                                onImportLocalArchive = viewModel::importLocalDistroArchive,
                                onLoginDistro = viewModel::loginDistro,
                                onBackupDistro = viewModel::backupDistro,
                                onRestoreDistro = viewModel::restoreDistro,
                                onRemoveDistro = viewModel::removeDistro
                            )
                        }
                        composable(DebxDestination.Packages.route) {
                            PackagesScreen(
                                packages = packages,
                                repos = repos,
                                outputLines = pkgOutput,
                                isBusy = pkgBusy,
                                onPkgUpdate = viewModel::runPkgUpdate,
                                onPkgUpgrade = viewModel::runPkgUpgrade,
                                onInstallPackage = viewModel::installPackage,
                                onRemovePackage = viewModel::removePackage
                            )
                        }
                        composable(DebxDestination.Files.route) {
                            FilesScreen(
                                state = fileExplorer,
                                environment = environment,
                                onNavigatePath = viewModel::loadDirectory,
                                onNavigateUp = viewModel::navigateUpDirectory,
                                onOpenNode = viewModel::openFilePreview,
                                onCreateDirectory = viewModel::createDirectory,
                                onDeleteNode = viewModel::deleteFileNode,
                                onDismissPreview = viewModel::dismissFilePreview
                            )
                        }
                        composable(DebxDestination.Display.route) {
                            DisplayScreen(
                                config = displaySession,
                                diagnostics = displayDiagnostics,
                                onUpdateResolution = viewModel::updateDisplayResolution,
                                onRequestXenusLaunch = viewModel::requestXenusDisplayLaunch
                            )
                        }
                        composable(DebxDestination.Xenus.route) {
                            XenusScreen(
                                policies = policies,
                                auditLogs = auditLogs,
                                androidPermissions = viewModel.androidPermissions,
                                linuxBoundary = viewModel.linuxPrivilegeBoundary,
                                onSetPolicy = viewModel::setXenusPolicy,
                                onClearAuditLogs = viewModel::clearXenusAuditLogs
                            )
                        }
                        composable(DebxDestination.Settings.route) {
                            SettingsScreen(
                                settings = settings,
                                environment = environment,
                                onTerminalFontSizeChange = viewModel::setTerminalFontSize,
                                onSaveRepoUrl = viewModel::updateCustomRepoUrl,
                                onRebootstrap = viewModel::rebootstrapEnvironment
                            )
                        }
                    }
                }
            }
        }
    }
}

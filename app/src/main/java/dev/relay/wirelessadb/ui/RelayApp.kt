package dev.relay.wirelessadb.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.relay.wirelessadb.core.model.TroubleshootingActionType
import dev.relay.wirelessadb.ui.screens.ConnectionMonitorScreen
import dev.relay.wirelessadb.ui.screens.ConnectionSetupScreen
import dev.relay.wirelessadb.ui.screens.HomeDashboardScreen
import dev.relay.wirelessadb.ui.screens.SettingsScreen
import dev.relay.wirelessadb.ui.screens.TroubleshootingScreen
import dev.relay.wirelessadb.ui.screens.WindowsCommandsScreen

private object RelayRoutes {
    const val HOME = "home"
    const val COMMANDS = "commands"
    const val MONITOR = "monitor"
    const val SETTINGS = "settings"
    const val SETUP = "setup"
    const val TROUBLESHOOTING = "troubleshooting"
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(RelayRoutes.HOME, "Home", Icons.Rounded.Home),
    TopLevelDestination(RelayRoutes.COMMANDS, "Commands", Icons.Rounded.Terminal),
    TopLevelDestination(RelayRoutes.MONITOR, "Monitor", Icons.Rounded.MonitorHeart),
    TopLevelDestination(RelayRoutes.SETTINGS, "Settings", Icons.Rounded.Settings),
)

@Composable
fun RelayApp(
    viewModel: RelayViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var autoRunSetupOnNextVisit by remember { mutableStateOf(false) }

    // Pause monitoring cleanly when backgrounded (no background services)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> viewModel.onForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onForegroundChanged(false)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Storage Access Framework launcher for secure .bat file export
    val exportBatLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-bat"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val content = viewModel.buildBatScriptContent()
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: error("Unable to open output stream")

            val fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            viewModel.notifyExportSuccess(fileName)
        }.onFailure { err ->
            viewModel.notifyExportFailure(err.message ?: err.javaClass.simpleName)
        }
    }

    val launchExportBat = {
        exportBatLauncher.launch(viewModel.suggestedBatFilename())
    }

    val copyPrimaryCommands = {
        val script = state.commandBundle.primaryCopyAllScript(state.selectedTerminal)
        val hasSensitiveCode = state.ephemeralInput.pairingCode.isNotBlank() &&
            script.contains(state.ephemeralInput.pairingCode)
        viewModel.copyToClipboard(
            context = context,
            label = "Relay Windows Commands (${state.selectedTerminal.label})",
            text = script,
            isSensitive = hasSensitiveCode,
            confirmationMessage = "Copied ${state.selectedTerminal.label} commands to clipboard",
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevelRoute = topLevelDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

    val navigateToTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (isTopLevelRoute && !useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (isTopLevelRoute && useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = RelayRoutes.HOME,
                        enterTransition = { fadeIn(animationSpec = tween(220)) },
                        exitTransition = { fadeOut(animationSpec = tween(180)) },
                    ) {
                        composable(RelayRoutes.HOME) {
                            HomeDashboardScreen(
                                state = state,
                                onPrepareConnection = {
                                    autoRunSetupOnNextVisit = true
                                    navController.navigate(RelayRoutes.SETUP)
                                },
                                onOpenCommands = { navigateToTopLevel(RelayRoutes.COMMANDS) },
                                onOpenTroubleshooting = { navController.navigate(RelayRoutes.TROUBLESHOOTING) },
                                onRefresh = { viewModel.refreshAll(recheckRoot = false) },
                                onCheckRoot = { viewModel.checkRootAccess() },
                                onToggleWireless = { viewModel.toggleWirelessDebugging(it) },
                                onToggleUsb = { viewModel.toggleUsbDebugging(it) },
                                onDisableDeveloperOptions = { viewModel.disableDeveloperOptions() },
                                onOpenWirelessSettings = { viewModel.openWirelessDebuggingSettings(context) },
                                onCopyPrimaryCommands = copyPrimaryCommands,
                                onCopyEndpoint = { endpoint ->
                                    viewModel.copyToClipboard(
                                        context = context,
                                        label = "ADB Endpoint",
                                        text = endpoint,
                                        confirmationMessage = "Copied $endpoint",
                                    )
                                },
                            )
                        }

                        composable(
                            route = RelayRoutes.SETUP,
                            enterTransition = {
                                slideIntoContainer(
                                    AnimatedContentTransitionScope.SlideDirection.Start,
                                    tween(280),
                                ) + fadeIn(tween(220))
                            },
                            popExitTransition = {
                                slideOutOfContainer(
                                    AnimatedContentTransitionScope.SlideDirection.End,
                                    tween(250),
                                ) + fadeOut(tween(180))
                            },
                        ) {
                            val shouldAutoRun = autoRunSetupOnNextVisit
                            LaunchedEffect(shouldAutoRun) {
                                if (shouldAutoRun) {
                                    autoRunSetupOnNextVisit = false
                                }
                            }
                            ConnectionSetupScreen(
                                state = state,
                                autoRunOnOpen = shouldAutoRun,
                                onNavigateBack = { navController.popBackStack() },
                                onRunPrepare = { viewModel.prepareConnection() },
                                onSelectWorkflowMode = { viewModel.setWorkflowMode(it) },
                                onOpenCommands = {
                                    navController.popBackStack()
                                    navigateToTopLevel(RelayRoutes.COMMANDS)
                                },
                                onCopyAllCommands = copyPrimaryCommands,
                                onExportBat = launchExportBat,
                                onStartInAppPairing = { viewModel.startInAppPairing() },
                                onOpenWifiSettings = { viewModel.openWifiSettings(context) },
                                onOpenWirelessSettings = { viewModel.openWirelessDebuggingSettings(context) },
                                onRetryRoot = { viewModel.checkRootAccess() },
                            )
                        }

                        composable(RelayRoutes.COMMANDS) {
                            WindowsCommandsScreen(
                                state = state,
                                onSelectTerminal = { viewModel.setSelectedTerminal(it) },
                                onSelectWorkflowMode = { viewModel.setWorkflowMode(it) },
                                onUpdateManualIp = { viewModel.updateManualIpOverride(it) },
                                onUpdateManualConnectPort = { viewModel.updateManualConnectPortOverride(it) },
                                onUpdatePairingPort = { viewModel.updatePairingPort(it) },
                                onUpdatePairingCode = { viewModel.updatePairingCode(it) },
                                onClearPairingCode = { viewModel.clearPairingCode() },
                                onClearManualOverrides = { viewModel.clearManualOverrides() },
                                onStartInAppPairing = { viewModel.startInAppPairing() },
                                onStopInAppPairing = { viewModel.stopInAppPairing() },
                                onOpenWirelessSettings = { viewModel.openWirelessDebuggingSettings(context) },
                                onCopyCommand = { raw, isSensitive ->
                                    viewModel.copyToClipboard(
                                        context = context,
                                        label = "Relay Windows Command",
                                        text = raw,
                                        isSensitive = isSensitive,
                                        confirmationMessage = if (isSensitive) {
                                            "Copied temporary pairing command (marked sensitive)"
                                        } else {
                                            "Command copied to clipboard"
                                        },
                                    )
                                },
                                onCopyAll = copyPrimaryCommands,
                                onExportBat = launchExportBat,
                                onRefresh = { viewModel.refreshAll(recheckRoot = false) },
                            )
                        }

                        composable(RelayRoutes.MONITOR) {
                            ConnectionMonitorScreen(
                                state = state,
                                onRefresh = { viewModel.refreshAll(recheckRoot = false) },
                                onRestartWireless = { viewModel.restartWirelessDebugging() },
                                onDisconnect = {
                                    if (state.rootInfo.isGranted && state.wirelessState.wirelessDebuggingEnabled) {
                                        viewModel.toggleWirelessDebugging(false)
                                    } else {
                                        val endpoint = state.connectionSnapshot.endpointFormatted
                                        val cmd = if (endpoint != null) "adb disconnect $endpoint" else "adb disconnect"
                                        viewModel.copyToClipboard(
                                            context = context,
                                            label = "ADB Disconnect",
                                            text = cmd,
                                            confirmationMessage = "Copied `$cmd`",
                                        )
                                    }
                                },
                                onCopyEndpoint = { endpoint ->
                                    viewModel.copyToClipboard(
                                        context = context,
                                        label = "ADB Endpoint",
                                        text = endpoint,
                                        confirmationMessage = "Copied $endpoint",
                                    )
                                },
                            )
                        }

                        composable(RelayRoutes.SETTINGS) {
                            SettingsScreen(
                                state = state,
                                onRunRootDiagnostics = { viewModel.runRootDiagnostics() },
                                onDisableDeveloperOptions = { viewModel.disableDeveloperOptions() },
                                onSetAutoRefreshInterval = { viewModel.setAutoRefreshInterval(it) },
                                onSetPreferredTerminal = { viewModel.setPreferredTerminal(it) },
                                onSetIncludePathGuidance = { viewModel.setIncludePathGuidanceInExport(it) },
                                onSetIncludeVerification = { viewModel.setIncludeVerificationInExport(it) },
                                onSetBatPairingPolicy = { viewModel.setBatPairingCodePolicy(it) },
                                onSetKeepScreenAwake = { viewModel.setKeepScreenAwakeDuringSetup(it) },
                                onSetHapticFeedback = { viewModel.setHapticFeedbackEnabled(it) },
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetDynamicColor = { viewModel.setDynamicColorEnabled(it) },
                                onOpenTroubleshooting = { navController.navigate(RelayRoutes.TROUBLESHOOTING) },
                            )
                        }

                        composable(
                            route = RelayRoutes.TROUBLESHOOTING,
                            enterTransition = {
                                slideIntoContainer(
                                    AnimatedContentTransitionScope.SlideDirection.Start,
                                    tween(280),
                                ) + fadeIn(tween(220))
                            },
                            popExitTransition = {
                                slideOutOfContainer(
                                    AnimatedContentTransitionScope.SlideDirection.End,
                                    tween(250),
                                ) + fadeOut(tween(180))
                            },
                        ) {
                            TroubleshootingScreen(
                                state = state,
                                onNavigateBack = { navController.popBackStack() },
                                onRefresh = { viewModel.refreshAll(recheckRoot = true) },
                                onAction = { actionType ->
                                    when (actionType) {
                                        TroubleshootingActionType.RetryRoot -> viewModel.checkRootAccess()
                                        TroubleshootingActionType.OpenWifiSettings -> viewModel.openWifiSettings(context)
                                        TroubleshootingActionType.OpenWirelessDebugging ->
                                            viewModel.openWirelessDebuggingSettings(context)
                                        TroubleshootingActionType.RestartWirelessDebugging ->
                                            viewModel.restartWirelessDebugging()
                                        TroubleshootingActionType.CopyResetCommand -> viewModel.copyToClipboard(
                                            context = context,
                                            label = "ADB Reset",
                                            text = "adb kill-server && adb start-server",
                                            confirmationMessage = "Copied ADB reset command",
                                        )
                                    }
                                },
                                onCopyCommand = { cmd ->
                                    viewModel.copyToClipboard(
                                        context = context,
                                        label = "Troubleshooting Command",
                                        text = cmd,
                                        confirmationMessage = "Copied fix command",
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

package dev.relay.wirelessadb.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.PairingWorkflowMode
import dev.relay.wirelessadb.core.model.RootStatus
import dev.relay.wirelessadb.ui.RelayUiState
import dev.relay.wirelessadb.ui.components.PrimaryActionButton
import dev.relay.wirelessadb.ui.components.SectionLabel
import dev.relay.wirelessadb.ui.components.SetupProgressIndicator
import dev.relay.wirelessadb.ui.components.StatusPill
import dev.relay.wirelessadb.ui.components.StatusTone
import dev.relay.wirelessadb.ui.components.SyntaxHighlighter
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionSetupScreen(
    state: RelayUiState,
    autoRunOnOpen: Boolean,
    onNavigateBack: () -> Unit,
    onRunPrepare: () -> Unit,
    onSelectWorkflowMode: (PairingWorkflowMode) -> Unit,
    onOpenCommands: () -> Unit,
    onCopyAllCommands: () -> Unit,
    onExportBat: () -> Unit,
    onStartInAppPairing: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenWirelessSettings: () -> Unit,
    onRetryRoot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ext = RelayThemeTokens.extendedColors

    // Optionally keep screen awake during guided setup
    DisposableEffect(state.settings.keepScreenAwakeDuringSetup) {
        val window = (context as? Activity)?.window
        if (state.settings.keepScreenAwakeDuringSetup) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(autoRunOnOpen) {
        if (autoRunOnOpen && !state.preparationState.isRunning) {
            onRunPrepare()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Connection Setup") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRunPrepare,
                        enabled = !state.preparationState.isRunning,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Re-run setup",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Summary banner
            item(key = "setup_summary") {
                val prep = state.preparationState
                val bannerTone = when {
                    prep.isRunning -> StatusTone.Primary
                    prep.readyForWindowsExecution -> StatusTone.Success
                    prep.needsNetworkTrustApproval -> StatusTone.Warning
                    prep.hasRunOnce -> StatusTone.Warning
                    else -> StatusTone.Neutral
                }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusPill(
                                text = when {
                                    prep.isRunning -> "Running checks"
                                    prep.readyForWindowsExecution -> "Ready for Windows"
                                    prep.needsNetworkTrustApproval -> "Approve Wi-Fi"
                                    prep.hasRunOnce -> "Action needed"
                                    else -> "Idle"
                                },
                                tone = bannerTone,
                                pulsingDot = prep.isRunning,
                            )
                            if (!state.wirelessState.developerOptionsEnabled && state.wirelessState.wirelessDebuggingEnabled) {
                                StatusPill(
                                    text = "Dev Options off",
                                    tone = StatusTone.Success,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = prep.summaryMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Workflow selector (Already paired vs First-time pairing)
            item(key = "workflow_mode") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PairingWorkflowMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = state.workflowMode == mode,
                            onClick = { onSelectWorkflowMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = PairingWorkflowMode.entries.size,
                            ),
                        ) {
                            Text(mode.label)
                        }
                    }
                }
            }

            // 6-step Progress Timeline
            item(key = "progress_steps") {
                SetupProgressIndicator(
                    steps = state.preparationState.steps,
                    progressFraction = state.preparationState.progressFraction,
                    isRunning = state.preparationState.isRunning,
                )
            }

            // Contextual Remediation Actions when blocked
            if (!state.networkInfo.wifiConnected || state.preparationState.needsNetworkTrustApproval ||
                state.rootInfo.status == RootStatus.Denied || state.rootInfo.status == RootStatus.Revoked
            ) {
                item(key = "remediation_actions") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Quick actions",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            if (!state.networkInfo.wifiConnected) {
                                FilledTonalButton(
                                    onClick = onOpenWifiSettings,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Open Wi-Fi Settings")
                                }
                            }
                            if (state.rootInfo.status == RootStatus.Denied || state.rootInfo.status == RootStatus.Revoked) {
                                FilledTonalButton(
                                    onClick = onRetryRoot,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Request Root Permission Again")
                                }
                            }
                            if (state.preparationState.needsNetworkTrustApproval) {
                                OutlinedButton(
                                    onClick = onOpenWirelessSettings,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.DeveloperMode, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Open Wireless Debugging Settings")
                                }
                            }
                            OutlinedButton(
                                onClick = onRunPrepare,
                                enabled = !state.preparationState.isRunning,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Re-check now")
                            }
                        }
                    }
                }
            }

            // First-time pairing helper directly in setup
            if (state.workflowMode == PairingWorkflowMode.FirstTimePairing) {
                item(key = "setup_pairing_helper") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "First-time PC pairing",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "A Windows PC must pair once before `adb connect` works. The pairing port is temporary and distinct from the connection port.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (state.rootInfo.isGranted) {
                                    FilledTonalButton(
                                        onClick = {
                                            onStartInAppPairing()
                                            onOpenCommands()
                                        },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.size(8.dp))
                                        Text("Start In-App Pairing")
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = onOpenCommands,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("Enter Pairing Details")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Generated Command Preview & Windows Execution Instructions
            item(key = "windows_instructions") {
                SectionLabel("Next step on Windows PC")
                Spacer(modifier = Modifier.height(6.dp))
                val scriptPreview = state.commandBundle.primaryCopyAllScript(state.selectedTerminal)
                val highlighted = remember(scriptPreview, ext) {
                    SyntaxHighlighter.highlight(scriptPreview, ext)
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Windows must initiate the ADB connection over your shared Wi-Fi network:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "1. Copy the commands below or export a .bat script.\n" +
                                "2. Open Windows Terminal (${state.selectedTerminal.label}) on your PC.\n" +
                                "3. Paste and press Enter, then confirm your device appears as 'device'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ext.terminalSurface,
                            border = BorderStroke(1.dp, ext.terminalBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = highlighted,
                                style = RelayMonoStyle,
                                softWrap = false,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(14.dp),
                            )
                        }

                        PrimaryActionButton(
                            text = "Copy Windows Commands",
                            subtitle = "${state.selectedTerminal.label} · ${state.workflowMode.label}",
                            icon = Icons.Rounded.ContentCopy,
                            hapticEnabled = state.settings.hapticFeedbackEnabled,
                            onClick = onCopyAllCommands,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onOpenCommands,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("All Commands")
                            }
                            OutlinedButton(
                                onClick = onExportBat,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Export .bat")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

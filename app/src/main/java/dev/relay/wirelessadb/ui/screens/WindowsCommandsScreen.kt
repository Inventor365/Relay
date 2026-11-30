package dev.relay.wirelessadb.ui.screens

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.commands.CommandCategory
import dev.relay.wirelessadb.core.model.EndpointValidator
import dev.relay.wirelessadb.core.model.PairingWorkflowMode
import dev.relay.wirelessadb.core.model.TerminalType
import dev.relay.wirelessadb.ui.RelayUiState
import dev.relay.wirelessadb.ui.components.CommandCard
import dev.relay.wirelessadb.ui.components.PrimaryActionButton
import dev.relay.wirelessadb.ui.components.SectionLabel
import dev.relay.wirelessadb.ui.components.StatusPill
import dev.relay.wirelessadb.ui.components.StatusTone
import dev.relay.wirelessadb.ui.components.SyntaxHighlighter
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowsCommandsScreen(
    state: RelayUiState,
    onSelectTerminal: (TerminalType) -> Unit,
    onSelectWorkflowMode: (PairingWorkflowMode) -> Unit,
    onUpdateManualIp: (String) -> Unit,
    onUpdateManualConnectPort: (String) -> Unit,
    onUpdatePairingPort: (String) -> Unit,
    onUpdatePairingCode: (String) -> Unit,
    onClearPairingCode: () -> Unit,
    onClearManualOverrides: () -> Unit,
    onStartInAppPairing: () -> Unit,
    onStopInAppPairing: () -> Unit,
    onOpenWirelessSettings: () -> Unit,
    onCopyCommand: (String, Boolean) -> Unit,
    onCopyAll: () -> Unit,
    onExportBat: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val ext = RelayThemeTokens.extendedColors

    var showManualOverrides by rememberSaveable { mutableStateOf(false) }
    var showPathGuidance by rememberSaveable { mutableStateOf(false) }

    val primaryCommands = remember(state.commandBundle) {
        state.commandBundle.commands.filter { it.isPrimaryFlow }
    }
    val secondaryCommands = remember(state.commandBundle) {
        state.commandBundle.commands.filter { !it.isPrimaryFlow }
    }

    val ipError = EndpointValidator.validateIpv4Error(state.ephemeralInput.manualIpOverride)
    val connectPortError = EndpointValidator.validatePortError(state.ephemeralInput.manualConnectPortOverride)
    val pairingPortError = EndpointValidator.validatePortError(state.ephemeralInput.pairingPort)
    val pairingCodeError = EndpointValidator.validatePairingCodeError(state.ephemeralInput.pairingCode)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(text = "Windows Commands", maxLines = 1)
                        if (scrollBehavior.state.collapsedFraction < 0.45f) {
                            Text(
                                text = state.connectionSnapshot.endpointFormatted
                                    ?: "Waiting for Wi-Fi IP and active ADB port",
                                style = RelayMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh endpoint")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                scrollBehavior = scrollBehavior,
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
            // Terminal selector (PowerShell / CMD) + Workflow selector
            item(key = "selectors") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        TerminalType.entries.forEachIndexed { idx, terminal ->
                            SegmentedButton(
                                selected = state.selectedTerminal == terminal,
                                onClick = { onSelectTerminal(terminal) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = TerminalType.entries.size,
                                ),
                            ) {
                                Text(terminal.label)
                            }
                        }
                    }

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
            }

            // Primary Copy All + Export .bat Bar
            item(key = "copy_export_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryActionButton(
                        text = "Copy Windows Commands",
                        subtitle = "Copy executable ${state.selectedTerminal.label} script (${primaryCommands.size} steps)",
                        icon = Icons.Rounded.ContentCopy,
                        hapticEnabled = state.settings.hapticFeedbackEnabled,
                        onClick = onCopyAll,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onExportBat,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Export .bat script")
                        }
                        OutlinedButton(
                            onClick = { showManualOverrides = !showManualOverrides },
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Endpoint")
                        }
                    }
                }
            }

            // Validation notes when endpoint values are missing
            if (state.commandBundle.validationNotes.isNotEmpty()) {
                item(key = "validation_notes") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ext.warningContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Missing live values",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.onWarningContainer,
                            )
                            state.commandBundle.validationNotes.forEach { note ->
                                Text(
                                    text = "• $note",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.onWarningContainer,
                                )
                            }
                        }
                    }
                }
            }

            // First-Time Pairing Panel (in-app root pairing + manual inputs)
            if (state.workflowMode == PairingWorkflowMode.FirstTimePairing) {
                item(key = "pairing_panel") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "First-time pairing details",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                StatusPill(
                                    text = if (state.wirelessState.inAppPairingActive) "Pairing live" else "Temporary",
                                    tone = if (state.wirelessState.inAppPairingActive) StatusTone.Success else StatusTone.Warning,
                                    icon = Icons.Rounded.Lock,
                                    pulsingDot = state.wirelessState.inAppPairingActive,
                                )
                            }

                            Text(
                                text = "Pairing uses a separate temporary port from `adb connect`. The 6-digit code is kept strictly in memory and is never saved to disk or written into exported .bat files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            // Root In-App Pairing (zero Settings visit!)
                            if (state.rootInfo.isGranted) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (state.wirelessState.inAppPairingActive) {
                                        OutlinedButton(
                                            onClick = onStopInAppPairing,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.size(6.dp))
                                            Text("Stop Pairing & Clear Code")
                                        }
                                    } else {
                                        FilledTonalButton(
                                            onClick = onStartInAppPairing,
                                            enabled = !state.isPairingActionRunning && state.networkInfo.wifiConnected,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            if (state.isPairingActionRunning) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                            Spacer(modifier = Modifier.size(8.dp))
                                            Text("Start In-App Pairing (No Settings)")
                                        }
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onOpenWirelessSettings,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.DeveloperMode, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Open Wireless Debugging Pairing Screen")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = state.ephemeralInput.pairingPort,
                                    onValueChange = onUpdatePairingPort,
                                    label = { Text("Pairing port") },
                                    placeholder = {
                                        Text(state.wirelessState.activePairingPort?.toString() ?: "e.g. 37845")
                                    },
                                    isError = pairingPortError != null,
                                    supportingText = pairingPortError?.let { { Text(it) } },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = state.ephemeralInput.pairingCode,
                                    onValueChange = onUpdatePairingCode,
                                    label = { Text("6-digit code") },
                                    placeholder = { Text("123456") },
                                    isError = pairingCodeError != null,
                                    supportingText = pairingCodeError?.let { { Text(it) } },
                                    singleLine = true,
                                    trailingIcon = if (state.ephemeralInput.pairingCode.isNotEmpty()) {
                                        {
                                            IconButton(onClick = onClearPairingCode) {
                                                Icon(Icons.Rounded.Clear, contentDescription = "Clear pairing code")
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Manual Endpoint Override Panel (never hides fallback when port cannot be retrieved)
            if (showManualOverrides || !state.commandBundle.isEndpointComplete) {
                item(key = "manual_override_panel") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Endpoint override (optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                if (state.ephemeralInput.manualIpOverride.isNotEmpty() ||
                                    state.ephemeralInput.manualConnectPortOverride.isNotEmpty()
                                ) {
                                    TextButton(onClick = onClearManualOverrides) {
                                        Text("Use detected")
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = state.ephemeralInput.manualIpOverride,
                                    onValueChange = onUpdateManualIp,
                                    label = { Text("Device IPv4") },
                                    placeholder = { Text(state.networkInfo.ipv4Address ?: "192.168.1.42") },
                                    isError = ipError != null,
                                    supportingText = ipError?.let { { Text(it) } },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1.2f),
                                )
                                OutlinedTextField(
                                    value = state.ephemeralInput.manualConnectPortOverride,
                                    onValueChange = onUpdateManualConnectPort,
                                    label = { Text("Connect port") },
                                    placeholder = {
                                        Text(state.wirelessState.activeConnectPort?.toString() ?: "41235")
                                    },
                                    isError = connectPortError != null,
                                    supportingText = connectPortError?.let { { Text(it) } },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(0.9f),
                                )
                            }
                        }
                    }
                }
            }

            // Primary Ordered Command Sequence
            item(key = "primary_header") {
                SectionLabel("Execution sequence (${state.selectedTerminal.label})")
            }

            items(primaryCommands, key = { it.id }) { cmd ->
                CommandCard(
                    command = cmd,
                    terminalType = state.selectedTerminal,
                    hapticEnabled = state.settings.hapticFeedbackEnabled,
                    onCopy = { raw -> onCopyCommand(raw, cmd.isSensitive) },
                )
            }

            // Disconnect & Troubleshooting Commands
            item(key = "secondary_header") {
                SectionLabel("Disconnect & diagnostics")
            }

            items(secondaryCommands, key = { it.id }) { cmd ->
                CommandCard(
                    command = cmd,
                    terminalType = state.selectedTerminal,
                    hapticEnabled = state.settings.hapticFeedbackEnabled,
                    onCopy = { raw -> onCopyCommand(raw, false) },
                )
            }

            // Collapsible ADB PATH Configuration Guidance
            item(key = "path_guidance") {
                val pathCode = if (state.selectedTerminal == TerminalType.PowerShell) {
                    state.commandBundle.pathGuidancePowerShell
                } else {
                    state.commandBundle.pathGuidanceCmd
                }
                val highlightedPath = remember(pathCode, ext) {
                    SyntaxHighlighter.highlight(pathCode, ext)
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ADB PATH configuration (Windows)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "If Windows says 'adb' is not recognized",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { showPathGuidance = !showPathGuidance }) {
                                Icon(
                                    imageVector = if (showPathGuidance) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle PATH guidance",
                                )
                            }
                        }

                        if (showPathGuidance) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ext.terminalSurface,
                                border = BorderStroke(1.dp, ext.terminalBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = highlightedPath,
                                    style = RelayMonoStyle,
                                    softWrap = false,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(14.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            FilledTonalButton(
                                onClick = { onCopyCommand(pathCode, false) },
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Copy PATH snippet")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

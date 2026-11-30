package dev.relay.wirelessadb.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.ConnectionLifecycleState
import dev.relay.wirelessadb.ui.RelayUiState
import dev.relay.wirelessadb.ui.components.ConnectionStatusCard
import dev.relay.wirelessadb.ui.components.SectionLabel
import dev.relay.wirelessadb.ui.components.StatusPill
import dev.relay.wirelessadb.ui.components.StatusTone
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle
import dev.relay.wirelessadb.ui.util.TimeFormatters
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionMonitorScreen(
    state: RelayUiState,
    onRefresh: () -> Unit,
    onRestartWireless: () -> Unit,
    onDisconnect: () -> Unit,
    onCopyEndpoint: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snapshot = state.connectionSnapshot

    // Live uptime ticker — runs strictly while a wireless session is actively connected
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snapshot.sessionConnectedSinceMillis) {
        if (snapshot.sessionConnectedSinceMillis != null) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1_000L)
            }
        } else {
            nowMillis = System.currentTimeMillis()
        }
    }

    val uptimeDisplay = snapshot.sessionConnectedSinceMillis?.let { since ->
        TimeFormatters.formatDurationSeconds((nowMillis - since) / 1_000L)
    } ?: "Not connected"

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
                        Text(text = "Connection Monitor", maxLines = 1)
                        if (scrollBehavior.state.collapsedFraction < 0.45f) {
                            Text(
                                text = if (state.settings.autoRefreshIntervalSeconds > 0) {
                                    "Auto-refresh every ${state.settings.autoRefreshIntervalSeconds}s"
                                } else {
                                    "Manual refresh mode"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh monitor")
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
            // Live Connection Status Hero
            item(key = "monitor_hero") {
                ConnectionStatusCard(
                    snapshot = snapshot,
                    onCopyEndpoint = onCopyEndpoint,
                )
            }

            // Action Controls (Refresh / Restart / Disconnect)
            item(key = "monitor_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Refresh")
                    }
                    if (state.rootInfo.isGranted) {
                        OutlinedButton(
                            onClick = onRestartWireless,
                            enabled = !state.isWirelessActionRunning && state.networkInfo.wifiConnected,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Restart")
                        }
                    }
                }
                if (state.wirelessState.wirelessDebuggingEnabled || snapshot.endpointFormatted != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onDisconnect,
                        enabled = !state.isWirelessActionRunning,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            if (state.rootInfo.isGranted && state.wirelessState.wirelessDebuggingEnabled) {
                                "Disconnect & Stop Wireless Debugging"
                            } else {
                                "Copy Windows Disconnect Command"
                            },
                        )
                    }
                }
            }

            // Endpoint & Session Telemetry
            item(key = "session_metrics") {
                SectionLabel("Session telemetry")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MonitorMetricRow("Connection state", snapshot.state.label)
                        MonitorMetricRow("Device IPv4", snapshot.endpointIp ?: "Unavailable", monospace = true)
                        MonitorMetricRow(
                            "Active port",
                            snapshot.connectPort?.let { "$it (${snapshot.portSource.label})" } ?: "None",
                            monospace = snapshot.connectPort != null,
                        )
                        MonitorMetricRow("Transport", snapshot.transportMode.label)
                        MonitorMetricRow(
                            "adbd daemon",
                            when {
                                state.wirelessState.adbdPid != null -> "Running (PID ${state.wirelessState.adbdPid})"
                                state.wirelessState.adbdRunning -> "Active"
                                else -> "Stopped"
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Session uptime",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = uptimeDisplay,
                                style = RelayMonoStyle,
                                color = if (snapshot.state == ConnectionLifecycleState.Connected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        MonitorMetricRow(
                            "Last attempt",
                            if (snapshot.lastAttemptAtMillis != null) {
                                "${TimeFormatters.formatTimestamp(snapshot.lastAttemptAtMillis, nowMillis)}" +
                                    (snapshot.lastAttemptSummary?.let { " · $it" }.orEmpty())
                            } else {
                                "No attempts yet"
                            },
                        )
                        MonitorMetricRow(
                            "Last connected",
                            snapshot.lastSuccessfulEndpoint?.let {
                                "$it · ${TimeFormatters.formatTimestamp(snapshot.lastSuccessfulAtMillis, nowMillis)}"
                            } ?: "None recorded",
                        )
                    }
                }
            }

            // Connected ADB Clients (real kernel TCP socket peers only!)
            item(key = "connected_peers") {
                SectionLabel("Active ADB client sockets")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Computer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Connected peers",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            StatusPill(
                                text = "${snapshot.connectedPeers.size} active",
                                tone = if (snapshot.connectedPeers.isNotEmpty()) StatusTone.Success else StatusTone.Neutral,
                            )
                        }

                        if (!snapshot.socketInspectionAvailable) {
                            Text(
                                text = if (!state.rootInfo.isGranted) {
                                    "Root access is required to inspect live TCP sockets owned by `adbd`. Relay never simulates connected clients."
                                } else {
                                    "`adbd` is not currently running. Enable Wireless Debugging to monitor live sockets."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (snapshot.connectedPeers.isEmpty()) {
                            Text(
                                text = "No remote TCP clients are currently attached to `adbd`. Execute `adb connect` on your Windows PC and tap Refresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            snapshot.connectedPeers.forEach { peer ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column {
                                            Text(
                                                text = "${peer.remoteAddress}:${peer.remotePort}",
                                                style = RelayMonoStyle,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "Local adbd port ${peer.localPort}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        StatusPill(
                                            text = peer.socketState,
                                            tone = StatusTone.Success,
                                            pulsingDot = true,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Peer addresses come directly from Linux kernel TCP sockets owned by `adbd`. Android does not expose remote Windows hostnames over TCP sockets.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Authorized ADB Keys in Android Keystore
            if (snapshot.authorizedKeys.isNotEmpty()) {
                item(key = "authorized_keys") {
                    SectionLabel("Authorized host keys on device")
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "${snapshot.authorizedKeys.size} trusted key${if (snapshot.authorizedKeys.size > 1) "s" else ""} in /data/misc/adb/adb_keys",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            snapshot.authorizedKeys.forEach { key ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = key.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = key.keyPreview,
                                            style = RelayMonoStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "These are previously paired or USB-authorized keys stored by Android; presence here does not guarantee an active session.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun MonitorMetricRow(
    label: String,
    value: String,
    monospace: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = if (monospace) RelayMonoStyle else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

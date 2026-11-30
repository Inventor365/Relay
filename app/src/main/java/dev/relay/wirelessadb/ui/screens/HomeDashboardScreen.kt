package dev.relay.wirelessadb.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.ui.RelayUiState
import dev.relay.wirelessadb.ui.components.ConnectionStatusCard
import dev.relay.wirelessadb.ui.components.DeviceInformationCard
import dev.relay.wirelessadb.ui.components.PrimaryActionButton
import dev.relay.wirelessadb.ui.components.RootStatusCard
import dev.relay.wirelessadb.ui.components.SectionLabel
import dev.relay.wirelessadb.ui.components.WirelessDebuggingCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    state: RelayUiState,
    onPrepareConnection: () -> Unit,
    onOpenCommands: () -> Unit,
    onOpenTroubleshooting: () -> Unit,
    onRefresh: () -> Unit,
    onCheckRoot: () -> Unit,
    onToggleWireless: (Boolean) -> Unit,
    onToggleUsb: (Boolean) -> Unit,
    onDisableDeveloperOptions: () -> Unit,
    onOpenWirelessSettings: () -> Unit,
    onCopyPrimaryCommands: () -> Unit,
    onCopyEndpoint: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val activeIssuesCount = state.troubleshootingItems.count { it.isActiveOnDevice }

    val refreshTransition = rememberInfiniteTransition(label = "refresh_spin")
    val spinAngle by refreshTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "refresh_angle",
    )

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
                        Text(text = "Relay", maxLines = 1)
                        if (scrollBehavior.state.collapsedFraction < 0.45f) {
                            Text(
                                text = "Wireless ADB Manager",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenTroubleshooting) {
                        BadgedBox(
                            badge = {
                                if (activeIssuesCount > 0) {
                                    Badge { Text(activeIssuesCount.toString()) }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                contentDescription = "Troubleshooting",
                            )
                        }
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh status",
                            modifier = Modifier.rotate(if (state.isRefreshing) spinAngle else 0f),
                        )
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
            // Hero CTA: Prepare Connection
            item(key = "prepare_cta") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryActionButton(
                        text = if (state.preparationState.isRunning) {
                            "Preparing connection…"
                        } else {
                            "Prepare Connection"
                        },
                        subtitle = if (state.connectionSnapshot.endpointFormatted != null) {
                            "Verify endpoint & open Windows ADB workflow"
                        } else {
                            "Enable Wireless Debugging & generate Windows commands"
                        },
                        icon = Icons.Rounded.Bolt,
                        isLoading = state.preparationState.isRunning,
                        hapticEnabled = state.settings.hapticFeedbackEnabled,
                        onClick = onPrepareConnection,
                    )

                    if (state.commandBundle.isEndpointComplete) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onCopyPrimaryCommands,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Copy Windows Commands")
                            }
                            OutlinedButton(
                                onClick = onOpenCommands,
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Connection Status Hero Card (directly below Prepare Connection)
            item(key = "connection_status") {
                ConnectionStatusCard(
                    snapshot = state.connectionSnapshot,
                    onCopyEndpoint = onCopyEndpoint,
                )
            }

            // Direct Debugging Controls (Wireless + USB without Developer Options)
            item(key = "debugging_section") {
                SectionLabel("Debugging controls")
                Spacer(modifier = Modifier.height(6.dp))
                WirelessDebuggingCard(
                    wirelessState = state.wirelessState,
                    rootGranted = state.rootInfo.isGranted,
                    wifiConnected = state.networkInfo.wifiConnected,
                    isBusy = state.isWirelessActionRunning,
                    hapticEnabled = state.settings.hapticFeedbackEnabled,
                    onToggleWireless = onToggleWireless,
                    onToggleUsb = onToggleUsb,
                    onDisableDeveloperOptions = onDisableDeveloperOptions,
                    onOpenSettings = onOpenWirelessSettings,
                )
            }

            // Root Authorization Status
            item(key = "root_section") {
                SectionLabel("Privilege & environment")
                Spacer(modifier = Modifier.height(6.dp))
                RootStatusCard(
                    rootInfo = state.rootInfo,
                    onCheckRoot = onCheckRoot,
                )
            }

            // Device & Wi-Fi Network Card
            item(key = "device_info") {
                DeviceInformationCard(
                    device = state.deviceIdentity,
                    network = state.networkInfo,
                )
            }

            // Quick link to Troubleshooting
            item(key = "troubleshooting_footer") {
                OutlinedButton(
                    onClick = onOpenTroubleshooting,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = if (activeIssuesCount > 0) {
                            "Review $activeIssuesCount detected diagnostic issue${if (activeIssuesCount > 1) "s" else ""}"
                        } else {
                            "Open Troubleshooting & ADB Guide"
                        },
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

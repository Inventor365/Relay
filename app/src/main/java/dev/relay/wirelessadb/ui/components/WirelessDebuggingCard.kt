package dev.relay.wirelessadb.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.WirelessDebuggingState
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle

/**
 * Direct root-powered debugging control card.
 * Enables both Wireless Debugging and USB Debugging directly via Android system services
 * without enabling Developer Options or visiting Android Settings.
 */
@Composable
fun WirelessDebuggingCard(
    wirelessState: WirelessDebuggingState,
    rootGranted: Boolean,
    wifiConnected: Boolean,
    isBusy: Boolean,
    hapticEnabled: Boolean,
    onToggleWireless: (Boolean) -> Unit,
    onToggleUsb: (Boolean) -> Unit,
    onDisableDeveloperOptions: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val wirelessEnabled = wirelessState.wirelessDebuggingEnabled
    val usbEnabled = wirelessState.usbDebuggingEnabled

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // Row 1: Wireless Debugging toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (wirelessEnabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiTethering,
                            contentDescription = null,
                            tint = if (wirelessEnabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Wireless Debugging",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val subtitle = when {
                            wirelessState.awaitingNetworkApproval -> "Waiting for Wi-Fi network trust approval"
                            wirelessEnabled && wirelessState.tlsPort != null ->
                                "TLS port ${wirelessState.tlsPort} · ${wirelessState.tlsPortSource.label}"
                            wirelessEnabled -> "Active · probing TLS port"
                            !wifiConnected -> "Connect to Wi-Fi to enable"
                            rootGranted -> "Direct root activation (no Settings needed)"
                            else -> "Off — root or Settings required"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Switch(
                        checked = wirelessEnabled,
                        enabled = rootGranted && (wifiConnected || wirelessEnabled),
                        onCheckedChange = { next ->
                            performOptionalHaptic(haptic, hapticEnabled, HapticFeedbackType.TextHandleMove)
                            onToggleWireless(next)
                        },
                    )
                }
            }

            if (wirelessState.tlsPort != null || wirelessState.activePairingPort != null || wirelessState.legacyTcpPort != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    wirelessState.tlsPort?.let { port ->
                        PortChip(
                            label = "Connect port",
                            value = port.toString(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    wirelessState.activePairingPort?.let { pairPort ->
                        PortChip(
                            label = "Pairing port",
                            value = pairPort.toString(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (wirelessState.tlsPort == null && wirelessState.legacyTcpPort != null) {
                        PortChip(
                            label = "Legacy TCP",
                            value = wirelessState.legacyTcpPort.toString(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(14.dp))

            // Row 2: Direct USB Debugging toggle (works without enabling Developer Options)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (usbEnabled) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Usb,
                            contentDescription = null,
                            tint = if (usbEnabled) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "USB Debugging",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = when {
                                usbEnabled && !wirelessState.developerOptionsEnabled ->
                                    "Enabled without Developer Options"
                                usbEnabled -> "Enabled (adb_enabled=1)"
                                rootGranted -> "Toggle directly via root without Developer Options"
                                else -> "Off — requires root or Developer Options"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Switch(
                    checked = usbEnabled,
                    enabled = rootGranted && !isBusy,
                    onCheckedChange = { next ->
                        performOptionalHaptic(haptic, hapticEnabled, HapticFeedbackType.TextHandleMove)
                        onToggleUsb(next)
                    },
                )
            }

            // Row 3: Developer Options status strip
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (wirelessState.developerOptionsEnabled) {
                                "Developer Options: On (not required by Relay)"
                            } else if (wirelessState.stealthDebuggingActive) {
                                "Developer Options: Off · ADB active directly"
                            } else {
                                "Developer Options: Off (bypassed via root)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (rootGranted && wirelessState.developerOptionsEnabled) {
                        TextButton(
                            onClick = {
                                performOptionalHaptic(haptic, hapticEnabled)
                                onDisableDeveloperOptions()
                            },
                            enabled = !isBusy,
                        ) {
                            Text("Turn off")
                        }
                    }
                }
            }

            if (!rootGranted || wirelessState.awaitingNetworkApproval) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeveloperMode,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Open Wireless Debugging")
                    Spacer(modifier = Modifier.size(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PortChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = RelayMonoStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

package dev.relay.wirelessadb.ui.components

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
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.DeviceIdentity
import dev.relay.wirelessadb.core.model.NetworkInfo
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle

@Composable
fun DeviceInformationCard(
    device: DeviceIdentity,
    network: NetworkInfo,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Android ${device.androidVersion} (API ${device.sdkInt}) · ${device.buildId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(
                    text = if (network.wifiConnected) "Wi-Fi" else "Offline",
                    tone = if (network.wifiConnected) StatusTone.Success else StatusTone.Error,
                    icon = if (network.wifiConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InfoMetricTile(
                    label = "Local IPv4",
                    value = network.ipv4Address ?: "Unavailable",
                    monospace = true,
                    modifier = Modifier.weight(1f),
                )
                InfoMetricTile(
                    label = "Wi-Fi network",
                    value = when {
                        !network.wifiEnabled -> "Wi-Fi off"
                        !network.wifiConnected -> "Not connected"
                        !network.ssid.isNullOrBlank() -> network.ssid
                        else -> "Connected"
                    },
                    monospace = false,
                    modifier = Modifier.weight(1f),
                )
            }

            if (network.wifiConnected && (network.bandLabel != null || network.linkSpeedMbps != null || network.interfaceName != null)) {
                Spacer(modifier = Modifier.height(10.dp))
                val metaParts = buildList {
                    network.interfaceName?.let { add(it) }
                    network.bandLabel?.let { add(it) }
                    network.linkSpeedMbps?.let { add("$it Mbps") }
                    network.gatewayAddress?.let { add("GW $it") }
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InfoMetricTile(
    label: String,
    value: String,
    monospace: Boolean,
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
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = if (monospace) RelayMonoStyle else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

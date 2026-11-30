package dev.relay.wirelessadb.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.ConnectionLifecycleState
import dev.relay.wirelessadb.core.model.ConnectionSnapshot
import dev.relay.wirelessadb.ui.theme.RelayMonoLargeStyle
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens
import dev.relay.wirelessadb.ui.util.TimeFormatters

@Composable
fun ConnectionStatusCard(
    snapshot: ConnectionSnapshot,
    modifier: Modifier = Modifier,
    onCopyEndpoint: ((String) -> Unit)? = null,
) {
    val ext = RelayThemeTokens.extendedColors

    val (tone, targetBg, targetAccent, icon) = when (snapshot.state) {
        ConnectionLifecycleState.Connected -> Quad(
            StatusTone.Success,
            ext.successContainer.copy(alpha = 0.45f),
            ext.success,
            Icons.Rounded.CheckCircle,
        )
        ConnectionLifecycleState.ReadyToConnect -> Quad(
            StatusTone.Primary,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            MaterialTheme.colorScheme.primary,
            Icons.Rounded.Link,
        )
        ConnectionLifecycleState.AwaitingNetworkTrust -> Quad(
            StatusTone.Warning,
            ext.warningContainer.copy(alpha = 0.55f),
            ext.warning,
            Icons.Rounded.ErrorOutline,
        )
        ConnectionLifecycleState.WifiUnavailable -> Quad(
            StatusTone.Error,
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
            MaterialTheme.colorScheme.error,
            Icons.Rounded.WifiOff,
        )
        ConnectionLifecycleState.Error -> Quad(
            StatusTone.Error,
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
            MaterialTheme.colorScheme.error,
            Icons.Rounded.ErrorOutline,
        )
        ConnectionLifecycleState.Disabled, ConnectionLifecycleState.Disconnected -> Quad(
            StatusTone.Neutral,
            MaterialTheme.colorScheme.surfaceContainerLow,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.LinkOff,
        )
    }

    val containerColor by animateColorAsState(targetBg, label = "conn_card_bg")

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(28.dp),
        color = containerColor,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = snapshot.state.label,
                    tone = tone,
                    icon = if (snapshot.state == ConnectionLifecycleState.Connected) null else icon,
                    pulsingDot = snapshot.state == ConnectionLifecycleState.Connected,
                )
                if (snapshot.connectedPeers.isNotEmpty()) {
                    StatusPill(
                        text = "${snapshot.connectedPeers.size} active peer${if (snapshot.connectedPeers.size > 1) "s" else ""}",
                        tone = StatusTone.Success,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val endpoint = snapshot.endpointFormatted
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ADB endpoint",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = endpoint ?: "Not available yet",
                        style = RelayMonoLargeStyle,
                        color = if (endpoint != null) MaterialTheme.colorScheme.onSurface else targetAccent,
                    )
                }
                if (endpoint != null && onCopyEndpoint != null) {
                    FilledTonalIconButton(onClick = { onCopyEndpoint(endpoint) }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy endpoint",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val subline = when (snapshot.state) {
                ConnectionLifecycleState.Connected -> {
                    val peer = snapshot.connectedPeers.firstOrNull()
                    if (peer != null) {
                        "Active wireless ADB socket from ${peer.remoteAddress}:${peer.remotePort}"
                    } else {
                        "Wireless ADB session active."
                    }
                }
                ConnectionLifecycleState.ReadyToConnect ->
                    "Listening via ${snapshot.portSource.label}. Run the Windows command to establish the ADB session."
                ConnectionLifecycleState.AwaitingNetworkTrust ->
                    "Approve Android's \"Allow wireless debugging on this network?\" dialog, then refresh."
                ConnectionLifecycleState.WifiUnavailable ->
                    "Join the same Wi-Fi network as your Windows PC to expose an ADB endpoint."
                ConnectionLifecycleState.Disabled ->
                    "Tap Prepare Connection to enable Wireless Debugging and retrieve the active port."
                ConnectionLifecycleState.Disconnected, ConnectionLifecycleState.Error ->
                    "Enable Wireless Debugging or enter the port manually on the Commands tab."
            }

            Text(
                text = subline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!snapshot.lastSuccessfulEndpoint.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Last connected: ${snapshot.lastSuccessfulEndpoint} · ${
                        TimeFormatters.formatTimestamp(snapshot.lastSuccessfulAtMillis)
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

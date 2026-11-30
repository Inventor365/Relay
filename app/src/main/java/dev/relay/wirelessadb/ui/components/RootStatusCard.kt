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
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.RootInfo
import dev.relay.wirelessadb.core.model.RootProvider
import dev.relay.wirelessadb.core.model.RootStatus
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle

@Composable
fun RootStatusCard(
    rootInfo: RootInfo,
    onCheckRoot: () -> Unit,
    modifier: Modifier = Modifier,
    expandable: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    val (tone, statusLabel, icon) = when (rootInfo.status) {
        RootStatus.Granted -> Triple(StatusTone.Success, "Authorized", Icons.Rounded.VerifiedUser)
        RootStatus.Checking -> Triple(StatusTone.Primary, "Verifying…", Icons.Rounded.AdminPanelSettings)
        RootStatus.Denied -> Triple(StatusTone.Error, "Denied", Icons.Rounded.GppBad)
        RootStatus.Revoked -> Triple(StatusTone.Error, "Revoked", Icons.Rounded.GppBad)
        RootStatus.Unavailable -> Triple(StatusTone.Warning, "Unavailable", Icons.Rounded.Shield)
        RootStatus.Unknown -> Triple(StatusTone.Neutral, "Unverified", Icons.Rounded.Shield)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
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
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Root access",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val providerSummary = when {
                            rootInfo.isGranted -> {
                                val shortVer = rootInfo.providerVersion
                                    ?.substringBefore('(')
                                    ?.trim()
                                    ?.takeIf { it.isNotBlank() }
                                if (shortVer != null) {
                                    "${rootInfo.provider.displayName} · $shortVer"
                                } else {
                                    rootInfo.provider.displayName
                                }
                            }
                            rootInfo.provider != RootProvider.None ->
                                "${rootInfo.provider.displayName} detected (permission required)"
                            else -> "Superuser shell not verified"
                        }
                        Text(
                            text = providerSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = statusLabel,
                        tone = tone,
                        pulsingDot = rootInfo.status == RootStatus.Checking,
                    )
                    if (expandable) {
                        IconButton(onClick = { expanded = !expanded }) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "Hide root details" else "Show root details",
                            )
                        }
                    }
                }
            }

            if (expanded || !rootInfo.isGranted) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = rootInfo.diagnosticMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DetailRow("su binary", rootInfo.suBinaryPath ?: "Not found")
                        DetailRow("Shell identity", rootInfo.uidOutput ?: "Not verified")
                        if (!rootInfo.selinuxContext.isNullOrBlank()) {
                            DetailRow("SELinux", rootInfo.selinuxContext)
                        }
                        if (rootInfo.installedManagers.isNotEmpty()) {
                            DetailRow("Manager apps", rootInfo.installedManagers.joinToString(", "))
                        }
                    }
                }
            }

            if (!rootInfo.isGranted || expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = onCheckRoot,
                    enabled = rootInfo.status != RootStatus.Checking,
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = when (rootInfo.status) {
                            RootStatus.Granted -> "Re-verify root"
                            RootStatus.Denied, RootStatus.Revoked -> "Request root access"
                            else -> "Check root access"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(12.dp))
        Text(
            text = value,
            style = RelayMonoStyle,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

package dev.relay.wirelessadb.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.DiagnosticSeverity
import dev.relay.wirelessadb.core.model.TroubleshootingActionType
import dev.relay.wirelessadb.core.model.TroubleshootingItem
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens

@Composable
fun DiagnosticCard(
    item: TroubleshootingItem,
    onAction: (TroubleshootingActionType) -> Unit,
    onCopyCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(item.id) { mutableStateOf(item.isActiveOnDevice) }
    val ext = RelayThemeTokens.extendedColors

    val (tone, icon) = when (item.severity) {
        DiagnosticSeverity.Critical -> StatusTone.Error to Icons.Rounded.ErrorOutline
        DiagnosticSeverity.Warning -> StatusTone.Warning to Icons.Rounded.WarningAmber
        DiagnosticSeverity.Healthy -> StatusTone.Success to Icons.AutoMirrored.Rounded.HelpOutline
        DiagnosticSeverity.Info -> StatusTone.Neutral to Icons.AutoMirrored.Rounded.HelpOutline
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(24.dp),
        color = if (item.isActiveOnDevice) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (item.isActiveOnDevice) {
            BorderStroke(
                width = 1.dp,
                color = if (item.severity == DiagnosticSeverity.Critical) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                } else {
                    ext.warning.copy(alpha = 0.45f)
                },
            )
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPill(
                        text = if (item.isActiveOnDevice) "Detected" else item.severity.label,
                        tone = tone,
                        icon = icon,
                    )
                    Text(
                        text = item.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (expanded) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Common causes",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                item.causes.forEach { cause ->
                    Text(
                        text = "• $cause",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "How to resolve",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                item.steps.forEachIndexed { idx, step ->
                    Text(
                        text = "${idx + 1}. $step",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }

                if (!item.windowsFixCommand.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val highlighted = remember(item.windowsFixCommand, ext) {
                        SyntaxHighlighter.highlight(item.windowsFixCommand, ext)
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.terminalSurface,
                        border = BorderStroke(1.dp, ext.terminalBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = highlighted,
                                style = RelayMonoStyle,
                                softWrap = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                            )
                            IconButton(onClick = { onCopyCommand(item.windowsFixCommand) }) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy fix command",
                                    tint = ext.terminalOnSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                if (item.actionType != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { onAction(item.actionType) },
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(item.actionType.label)
                    }
                }
            }
        }
    }
}

package dev.relay.wirelessadb.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.commands.GeneratedCommand
import dev.relay.wirelessadb.core.model.TerminalType
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens
import kotlinx.coroutines.delay

/**
 * Material 3 Expressive terminal-inspired Windows command card with token syntax highlighting,
 * execution order indicator, description, and animated copy confirmation.
 */
@Composable
fun CommandCard(
    command: GeneratedCommand,
    terminalType: TerminalType,
    hapticEnabled: Boolean,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = RelayThemeTokens.extendedColors
    val haptic = LocalHapticFeedback.current
    val rawCommand = command.commandFor(terminalType)
    val highlighted = remember(rawCommand, ext) {
        SyntaxHighlighter.highlight(rawCommand, ext)
    }

    var justCopied by remember(rawCommand) { mutableStateOf(false) }
    LaunchedEffect(justCopied) {
        if (justCopied) {
            delay(1600L)
            justCopied = false
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (command.isPrimaryFlow) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = command.stepNumber.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (command.isPrimaryFlow) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    Column {
                        Text(
                            text = command.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = command.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (command.isSensitive) {
                        StatusPill(
                            text = "Temp code",
                            tone = StatusTone.Warning,
                            icon = Icons.Rounded.Lock,
                        )
                    } else if (command.requiresManualValue) {
                        StatusPill(
                            text = "Input needed",
                            tone = StatusTone.Warning,
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            performOptionalHaptic(haptic, hapticEnabled, HapticFeedbackType.TextHandleMove)
                            justCopied = true
                            onCopy(rawCommand)
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (justCopied) {
                                ext.successContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (justCopied) {
                                ext.onSuccessContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ),
                    ) {
                        AnimatedContent(targetState = justCopied, label = "copy_icon") { copied ->
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = if (copied) "Copied" else "Copy command",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = command.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Terminal code surface
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ext.terminalSurface,
                border = BorderStroke(1.dp, ext.terminalBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (terminalType == TerminalType.PowerShell) "PS> " else "C:\\> ",
                        style = RelayMonoStyle,
                        color = ext.syntaxComment,
                    )
                    Text(
                        text = highlighted,
                        style = RelayMonoStyle,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

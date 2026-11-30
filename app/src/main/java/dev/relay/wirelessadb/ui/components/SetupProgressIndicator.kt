package dev.relay.wirelessadb.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.SetupStepState
import dev.relay.wirelessadb.core.model.SetupStepStatus
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens

@Composable
fun SetupProgressIndicator(
    steps: List<SetupStepState>,
    progressFraction: Float,
    isRunning: Boolean,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        label = "setup_progress",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Setup progress",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${steps.count { it.status == SetupStepStatus.Success }} / ${steps.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isRunning) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    strokeCap = StrokeCap.Round,
                )
            } else {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    strokeCap = StrokeCap.Round,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            steps.forEachIndexed { index, step ->
                SetupStepRow(
                    step = step,
                    showConnector = index < steps.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    step: SetupStepState,
    showConnector: Boolean,
) {
    val ext = RelayThemeTokens.extendedColors
    val badgeBgTarget = when (step.status) {
        SetupStepStatus.Success -> ext.successContainer
        SetupStepStatus.InProgress -> MaterialTheme.colorScheme.primaryContainer
        SetupStepStatus.Warning, SetupStepStatus.ActionRequired -> ext.warningContainer
        SetupStepStatus.Error -> MaterialTheme.colorScheme.errorContainer
        SetupStepStatus.Pending -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFgTarget = when (step.status) {
        SetupStepStatus.Success -> ext.onSuccessContainer
        SetupStepStatus.InProgress -> MaterialTheme.colorScheme.onPrimaryContainer
        SetupStepStatus.Warning, SetupStepStatus.ActionRequired -> ext.onWarningContainer
        SetupStepStatus.Error -> MaterialTheme.colorScheme.onErrorContainer
        SetupStepStatus.Pending -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val badgeBg by animateColorAsState(badgeBgTarget, label = "step_bg_${step.stepNumber}")
    val badgeFg by animateColorAsState(badgeFgTarget, label = "step_fg_${step.stepNumber}")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(32.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = badgeBg,
                contentColor = badgeFg,
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (step.status) {
                        SetupStepStatus.InProgress -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = badgeFg,
                        )
                        SetupStepStatus.Success -> Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Complete",
                            modifier = Modifier.size(17.dp),
                        )
                        SetupStepStatus.Warning, SetupStepStatus.ActionRequired -> Icon(
                            imageVector = Icons.Rounded.PriorityHigh,
                            contentDescription = "Action required",
                            modifier = Modifier.size(17.dp),
                        )
                        SetupStepStatus.Error -> Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Failed",
                            modifier = Modifier.size(17.dp),
                        )
                        SetupStepStatus.Pending -> Text(
                            text = step.stepNumber.toString(),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            if (showConnector) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                        .background(
                            if (step.status == SetupStepStatus.Success) {
                                ext.success.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            },
                        ),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (showConnector) 16.dp else 2.dp),
        ) {
            Text(
                text = step.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = step.detail ?: step.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = when (step.status) {
                    SetupStepStatus.Error -> MaterialTheme.colorScheme.error
                    SetupStepStatus.Warning, SetupStepStatus.ActionRequired -> ext.warning
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

package dev.relay.wirelessadb.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens

enum class StatusTone {
    Neutral,
    Primary,
    Success,
    Warning,
    Error,
}

@Composable
fun StatusPill(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    pulsingDot: Boolean = false,
) {
    val ext = RelayThemeTokens.extendedColors
    val containerTarget = when (tone) {
        StatusTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHighest
        StatusTone.Primary -> MaterialTheme.colorScheme.primaryContainer
        StatusTone.Success -> ext.successContainer
        StatusTone.Warning -> ext.warningContainer
        StatusTone.Error -> MaterialTheme.colorScheme.errorContainer
    }
    val contentTarget = when (tone) {
        StatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
        StatusTone.Primary -> MaterialTheme.colorScheme.onPrimaryContainer
        StatusTone.Success -> ext.onSuccessContainer
        StatusTone.Warning -> ext.onWarningContainer
        StatusTone.Error -> MaterialTheme.colorScheme.onErrorContainer
    }
    val dotTarget = when (tone) {
        StatusTone.Neutral -> MaterialTheme.colorScheme.outline
        StatusTone.Primary -> MaterialTheme.colorScheme.primary
        StatusTone.Success -> ext.success
        StatusTone.Warning -> ext.warning
        StatusTone.Error -> MaterialTheme.colorScheme.error
    }

    val containerColor by animateColorAsState(containerTarget, label = "pill_container")
    val contentColor by animateColorAsState(contentTarget, label = "pill_content")
    val dotColor by animateColorAsState(dotTarget, label = "pill_dot")

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (pulsingDot) {
                PulsingStatusDot(color = dotColor)
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun PulsingStatusDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "status_dot_pulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "status_dot_alpha",
    )
    Box(
        modifier = modifier
            .size(8.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
    )
}

fun performOptionalHaptic(
    haptic: HapticFeedback,
    enabled: Boolean,
    type: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
) {
    if (enabled) {
        haptic.performHapticFeedback(type)
    }
}

package com.lanline.app.ui.theme

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeReachability

@Composable
fun nodeStatusDotColor(
    status: NodeReachability,
    highContrastOnTitleBar: Boolean = false,
): Color {
    val themeStyle = LocalLanlineThemeStyle.current
    if (highContrastOnTitleBar) {
        return when (status) {
            NodeReachability.ONLINE -> Color(0xFF4CFF6A)
            NodeReachability.OFFLINE -> Color(0xFFFF5A5A)
            NodeReachability.CHECKING,
            NodeReachability.UNKNOWN,
            -> Color(0xFFD0D0D0)
        }
    }
    return when (status) {
        NodeReachability.ONLINE -> MaterialTheme.colorScheme.tertiary
        NodeReachability.OFFLINE -> when {
            themeStyle.isWin98 -> Color(0xFFCC0000)
            themeStyle.isDark -> Color(0xFFFF6B6B)
            else -> Color(0xFFD32F2F)
        }
        NodeReachability.CHECKING,
        NodeReachability.UNKNOWN,
        -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
}

@Composable
fun nodeStatusTextColor(status: NodeReachability): Color {
    val themeStyle = LocalLanlineThemeStyle.current
    return when (status) {
        NodeReachability.ONLINE -> MaterialTheme.colorScheme.tertiary
        NodeReachability.OFFLINE -> when {
            themeStyle.isWin98 -> Color(0xFF990000)
            themeStyle.isDark -> Color(0xFFFF8A80)
            else -> MaterialTheme.colorScheme.error
        }
        NodeReachability.CHECKING,
        NodeReachability.UNKNOWN,
        -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

fun nodeStatusShortLabel(health: NodeHealth): String = when (health.status) {
    NodeReachability.ONLINE -> "Online"
    NodeReachability.OFFLINE -> health.detail?.takeIf { it.isNotBlank() && it.length <= 22 } ?: "Offline"
    NodeReachability.CHECKING -> "Checking\u2026"
    NodeReachability.UNKNOWN -> "Not checked"
}

/**
 * Live reachability indicator dot that adapts cleanly across System Default, Dynamic Color,
 * Castle Keep, LANline 98 (crisp square LED), and user custom themes.
 */
@Composable
fun NodeStatusDot(
    status: NodeReachability,
    size: Dp = 8.dp,
    highContrastOnTitleBar: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val baseColor = nodeStatusDotColor(
        status = status,
        highContrastOnTitleBar = highContrastOnTitleBar,
    )
    val shape = if (themeStyle.isWin98) RectangleShape else CircleShape

    val pulseAlpha = if (status == NodeReachability.CHECKING) {
        val transition = rememberInfiniteTransition(label = "node_ping_pulse")
        val animated by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "node_ping_alpha",
        )
        animated
    } else {
        1f
    }

    Box(
        modifier = modifier
            .size(size)
            .alpha(pulseAlpha)
            .clip(shape)
            .background(baseColor),
    )
}

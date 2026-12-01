package com.lanline.app.ui.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch

/**
 * Controller that adds a playful wobble/jiggle + subtle native haptic tick whenever the
 * retro LANline logo is tapped, sparking curiosity toward the hidden LANline 98 easter egg.
 */
class RetroBadgeJiggleState {
    var tapCount by mutableIntStateOf(0)
        internal set

    fun triggerTap() {
        tapCount++
    }
}

@Composable
fun rememberRetroBadgeJiggleState(): RetroBadgeJiggleState = remember { RetroBadgeJiggleState() }

@Composable
fun RetroJiggleBadgeContainer(
    jiggleState: RetroBadgeJiggleState,
    win98Unlocked: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val rotation = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    var previousUnlocked by remember { mutableStateOf(win98Unlocked) }

    // Crisp playful jiggle + subtle haptic tick on every tap.
    LaunchedEffect(jiggleState.tapCount) {
        if (jiggleState.tapCount == 0) return@LaunchedEffect
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

        val dir = if (jiggleState.tapCount % 2 == 1) -1f else 1f
        val energy = if (!win98Unlocked) {
            1f + ((jiggleState.tapCount.coerceAtMost(7) - 1) * 0.08f)
        } else {
            1f
        }

        launch {
            scale.snapTo(1f)
            scale.animateTo(1.11f * (1f + (energy - 1f) * 0.12f), tween(durationMillis = 55))
            scale.animateTo(0.95f, tween(durationMillis = 65))
            scale.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
        launch {
            rotation.animateTo(11f * dir * energy, tween(durationMillis = 48))
            rotation.animateTo(-10f * dir * energy, tween(durationMillis = 62))
            rotation.animateTo(6f * dir * energy, tween(durationMillis = 58))
            rotation.animateTo(-3f * dir, tween(durationMillis = 52))
            rotation.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    // Extra celebratory double-thump + hop the instant LANline 98 unlocks.
    LaunchedEffect(win98Unlocked) {
        val justUnlocked = !previousUnlocked && win98Unlocked
        previousUnlocked = win98Unlocked
        if (!justUnlocked) return@LaunchedEffect

        val confirmConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(confirmConstant)

        launch {
            scale.animateTo(1.22f, tween(durationMillis = 90))
            scale.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            rotationZ = rotation.value
            scaleX = scale.value
            scaleY = scale.value
        },
    ) {
        content()
    }
}

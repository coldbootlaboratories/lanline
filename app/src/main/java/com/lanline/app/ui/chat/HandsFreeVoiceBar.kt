package com.lanline.app.ui.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lanline.app.domain.util.HandsFreePhase
import com.lanline.app.domain.util.HandsFreeVoiceState
import com.lanline.app.ui.theme.LanlineTheme

@Composable
fun HandsFreeVoiceBar(
    state: HandsFreeVoiceState,
    workingStatusLabel: String?,
    serverName: String?,
    onPrimaryAction: () -> Unit,
    onEndSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pulseTransition = rememberInfiniteTransition(label = "hands_free_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hands_free_alpha",
    )

    val accentColor = when (state.phase) {
        HandsFreePhase.LISTENING -> MaterialTheme.colorScheme.error
        HandsFreePhase.THINKING -> MaterialTheme.colorScheme.primary
        HandsFreePhase.SPEAKING -> MaterialTheme.colorScheme.tertiary
        HandsFreePhase.PAUSED,
        HandsFreePhase.OFF,
        -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val badgeIcon = when (state.phase) {
        HandsFreePhase.LISTENING -> Icons.Rounded.Mic
        HandsFreePhase.THINKING -> Icons.Rounded.GraphicEq
        HandsFreePhase.SPEAKING -> Icons.AutoMirrored.Rounded.VolumeUp
        HandsFreePhase.PAUSED,
        HandsFreePhase.OFF,
        -> Icons.Rounded.Pause
    }

    val headline = when (state.phase) {
        HandsFreePhase.LISTENING -> "Listening\u2026"
        HandsFreePhase.THINKING -> workingStatusLabel?.takeIf { it.isNotBlank() } ?: "Thinking\u2026"
        HandsFreePhase.SPEAKING -> "Speaking reply\u2026"
        HandsFreePhase.PAUSED -> "Voice paused"
        HandsFreePhase.OFF -> "Hands-Free Voice"
    }

    val subtitle = when (state.phase) {
        HandsFreePhase.LISTENING -> state.liveTranscript.takeIf { it.isNotBlank() }
            ?: state.statusDetail
            ?: "Speak naturally \u2014 I'll send automatically when you pause."

        HandsFreePhase.THINKING -> state.liveTranscript.takeIf { it.isNotBlank() }
            ?.let { "\"$it\"" }
            ?: "Waiting for ${serverName ?: "your server"}\u2026"

        HandsFreePhase.SPEAKING -> "Tap Interrupt & Speak anytime to cut in."

        HandsFreePhase.PAUSED -> state.statusDetail
            ?: "Tap Speak whenever you're ready."

        HandsFreePhase.OFF -> ""
    }

    val shouldAnimatePulse = state.phase == HandsFreePhase.LISTENING ||
        state.phase == HandsFreePhase.THINKING ||
        state.phase == HandsFreePhase.SPEAKING

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = if (shouldAnimatePulse) 0.16f + 0.12f * pulseAlpha else 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier
                            .size(22.dp)
                            .alpha(if (shouldAnimatePulse) 0.65f + 0.35f * pulseAlpha else 1f),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Text(
                                text = "Hands-Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (state.phase) {
                    HandsFreePhase.LISTENING -> {
                        FilledTonalButton(
                            onClick = onPrimaryAction,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pause Mic", maxLines = 1)
                        }
                    }

                    HandsFreePhase.THINKING -> {
                        FilledTonalButton(
                            onClick = onPrimaryAction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Stop Reply", maxLines = 1)
                        }
                    }

                    HandsFreePhase.SPEAKING -> {
                        Button(
                            onClick = onPrimaryAction,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Interrupt & Speak", maxLines = 1)
                        }
                    }

                    HandsFreePhase.PAUSED,
                    HandsFreePhase.OFF,
                    -> {
                        Button(
                            onClick = onPrimaryAction,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Tap to Speak", maxLines = 1)
                        }
                    }
                }

                OutlinedButton(
                    onClick = onEndSession,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("End", maxLines = 1)
                }
            }
        }
    }
}

@Preview(name = "Hands-Free Voice - Listening & Speaking (Dark)", showBackground = true, widthDp = 390)
@Composable
fun HandsFreeVoiceBarPreviewDark() {
    LanlineTheme(darkTheme = true) {
        Surface(color = Color.Transparent) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HandsFreeVoiceBar(
                    state = HandsFreeVoiceState(
                        phase = HandsFreePhase.LISTENING,
                        liveTranscript = "What is the easiest way to roast broccoli so it gets crispy",
                    ),
                    workingStatusLabel = null,
                    serverName = "5090 Desktop",
                    onPrimaryAction = {},
                    onEndSession = {},
                )
                HandsFreeVoiceBar(
                    state = HandsFreeVoiceState(
                        phase = HandsFreePhase.SPEAKING,
                        speakingMessageId = "m1",
                    ),
                    workingStatusLabel = null,
                    serverName = "5090 Desktop",
                    onPrimaryAction = {},
                    onEndSession = {},
                )
            }
        }
    }
}

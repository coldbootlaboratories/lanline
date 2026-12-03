package com.lanline.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.SystemPromptPresets
import com.lanline.app.domain.util.ConversationContextSummary
import com.lanline.app.domain.util.ReplyStatsFormatter
import com.lanline.app.ui.theme.LanlineTheme
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatTuningSheet(
    activeNode: ServerNode?,
    chatOverrides: GenerationSettings,
    contextSummary: ConversationContextSummary = ConversationContextSummary(),
    canExportChat: Boolean = false,
    onExportChat: () -> Unit = {},
    onApply: (GenerationSettings) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ChatTuningSheetContent(
            activeNode = activeNode,
            chatOverrides = chatOverrides,
            contextSummary = contextSummary,
            canExportChat = canExportChat,
            onExportChat = {
                onDismiss()
                onExportChat()
            },
            onApply = { updated ->
                onApply(updated)
                onDismiss()
            },
            onReset = {
                onReset()
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatTuningSheetContent(
    activeNode: ServerNode?,
    chatOverrides: GenerationSettings,
    contextSummary: ConversationContextSummary = ConversationContextSummary(),
    canExportChat: Boolean = false,
    onExportChat: () -> Unit = {},
    onApply: (GenerationSettings) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var systemPromptDraft by remember(chatOverrides) {
        mutableStateOf(chatOverrides.systemPrompt.orEmpty())
    }
    var overrideTemp by remember(chatOverrides) {
        mutableStateOf(chatOverrides.temperature != null)
    }
    var temperatureDraft by remember(chatOverrides, activeNode) {
        mutableDoubleStateOf(
            chatOverrides.temperature
                ?: activeNode?.defaultTemperature
                ?: GenerationSettings.DEFAULT_TEMPERATURE_SLIDER,
        )
    }
    var overrideMaxTokens by remember(chatOverrides) {
        mutableStateOf(chatOverrides.maxTokens != null)
    }
    var maxTokensDraft by remember(chatOverrides, activeNode) {
        mutableStateOf(
            chatOverrides.maxTokens?.toString()
                ?: activeNode?.defaultMaxTokens?.toString()
                ?: "2048",
        )
    }

    val maxTokensError = remember(overrideMaxTokens, maxTokensDraft) {
        if (!overrideMaxTokens) {
            null
        } else {
            val parsed = maxTokensDraft.trim().toIntOrNull()
            when {
                parsed == null -> "Enter a whole number (e.g. 2048)."
                parsed < GenerationSettings.MIN_MAX_TOKENS || parsed > GenerationSettings.MAX_TOKENS_LIMIT ->
                    "Choose between ${GenerationSettings.MIN_MAX_TOKENS} and ${GenerationSettings.MAX_TOKENS_LIMIT}."
                else -> null
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Chat Instructions & Tuning",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val serverLabel = activeNode?.name ?: "Active server"
                Text(
                    text = "Overrides apply to this chat. Blank fields inherit $serverLabel defaults.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (chatOverrides.hasAnyOverride) {
                TextButton(onClick = onReset) {
                    Text("Reset")
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(weight = 1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!contextSummary.isEmpty) {
                val contextContainerColor = if (contextSummary.isLargeContext) {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val contextTitleColor = if (contextSummary.isLargeContext) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val contextBodyColor = if (contextSummary.isLargeContext) {
                    MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = contextContainerColor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Conversation Context",
                                style = MaterialTheme.typography.labelLarge,
                                color = contextTitleColor,
                            )
                            Text(
                                text = ReplyStatsFormatter.formatContextSummaryLabel(contextSummary),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (contextSummary.isLargeContext) {
                                    contextTitleColor
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                        val fillRatio = contextSummary.fillRatio
                        if (fillRatio != null) {
                            val barColor = when {
                                fillRatio >= 0.90f -> MaterialTheme.colorScheme.error
                                fillRatio >= 0.75f -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.primary
                            }
                            LinearProgressIndicator(
                                progress = { fillRatio },
                                color = barColor,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                        }
                        val msgWord = if (contextSummary.messageCount == 1) "message" else "messages"
                        val attPart = if (contextSummary.attachmentCount > 0) {
                            val attWord = if (contextSummary.attachmentCount == 1) "attachment" else "attachments"
                            " \u00B7 ${contextSummary.attachmentCount} $attWord"
                        } else {
                            ""
                        }
                        val sourceHint = buildString {
                            append(
                                if (contextSummary.isExactServerCount) {
                                    "Reported by server"
                                } else {
                                    "Estimated from chat text"
                                },
                            )
                            if (contextSummary.contextWindowTokens != null) {
                                append(
                                    if (contextSummary.isLoadedContextWindow) {
                                        " \u00B7 Loaded window"
                                    } else {
                                        " \u00B7 Model max"
                                    },
                                )
                            }
                        }
                        Text(
                            text = "${contextSummary.messageCount} $msgWord$attPart \u00B7 $sourceHint",
                            style = MaterialTheme.typography.bodySmall,
                            color = contextBodyColor,
                        )
                        if (contextSummary.isLargeContext) {
                            Text(
                                text = if (contextSummary.contextWindowTokens != null) {
                                    "This conversation is approaching the model's context limit. Start a new chat or branch if earlier details start dropping out."
                                } else {
                                    "This conversation is getting large and may exceed smaller local models' context windows. Consider starting a new chat or branching if replies lose earlier details."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = contextBodyColor,
                            )
                        }
                    }
                }
            }

            // Starter instruction presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Styles",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SystemPromptPresets.all.forEach { preset ->
                        val isSelected = if (preset.prompt == null) {
                            systemPromptDraft.isBlank()
                        } else {
                            systemPromptDraft.trim() == preset.prompt
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { systemPromptDraft = preset.prompt.orEmpty() },
                            label = { Text(preset.label) },
                        )
                    }
                }
            }

            // Custom system prompt field
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val inheritedPrompt = activeNode?.defaultSystemPrompt?.trim().orEmpty()
                OutlinedTextField(
                    value = systemPromptDraft,
                    onValueChange = { systemPromptDraft = it },
                    label = { Text("Custom Instructions (System Prompt)") },
                    placeholder = {
                        Text(
                            if (inheritedPrompt.isNotEmpty()) {
                                "Using ${activeNode?.name ?: "server"} default\u2026"
                            } else {
                                "Optional: tell the AI how to respond in this chat"
                            },
                        )
                    },
                    minLines = 3,
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (systemPromptDraft.isBlank() && inheritedPrompt.isNotEmpty()) {
                    Text(
                        text = "Server default active: \"${inheritedPrompt.take(72)}${if (inheritedPrompt.length > 72) "\u2026" else ""}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Creativity / Temperature card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Creativity (Temperature)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val tempSubtitle = when {
                                overrideTemp -> String.format(
                                    Locale.US,
                                    "%.1f \u00B7 %s",
                                    temperatureDraft,
                                    GenerationSettings.describeTemperature(temperatureDraft),
                                )
                                activeNode?.defaultTemperature != null -> String.format(
                                    Locale.US,
                                    "Server default (%.1f)",
                                    activeNode.defaultTemperature,
                                )
                                else -> "Using server/model default"
                            }
                            Text(
                                text = tempSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = overrideTemp,
                            onCheckedChange = { overrideTemp = it },
                        )
                    }

                    if (overrideTemp) {
                        Slider(
                            value = temperatureDraft.toFloat(),
                            onValueChange = { raw ->
                                val stepped = (raw * 10f).roundToInt() / 10.0
                                temperatureDraft = GenerationSettings.sanitizeTemperature(stepped)
                            },
                            valueRange = 0f..2f,
                            steps = 19,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "0.0 Precise",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "0.7 Balanced",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "2.0 Creative",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Max Reply Length (Max Tokens) card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Max Reply Length",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val tokenSubtitle = when {
                                overrideMaxTokens && maxTokensDraft.isNotBlank() ->
                                    "${maxTokensDraft.trim()} tokens"
                                activeNode?.defaultMaxTokens != null ->
                                    "Server default (${activeNode.defaultMaxTokens} tokens)"
                                else -> "Using server/model default"
                            }
                            Text(
                                text = tokenSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = overrideMaxTokens,
                            onCheckedChange = { overrideMaxTokens = it },
                        )
                    }

                    if (overrideMaxTokens) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TOKEN_PRESETS.forEach { presetVal ->
                                FilterChip(
                                    selected = maxTokensDraft.trim() == presetVal.toString(),
                                    onClick = { maxTokensDraft = presetVal.toString() },
                                    label = { Text(presetVal.toString()) },
                                )
                            }
                        }

                        OutlinedTextField(
                            value = maxTokensDraft,
                            onValueChange = { input ->
                                maxTokensDraft = input.filter { it.isDigit() }.take(6)
                            },
                            label = { Text("Max tokens") },
                            singleLine = true,
                            isError = maxTokensError != null,
                            supportingText = maxTokensError?.let { err -> { Text(err) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (canExportChat) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onExportChat),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Export chat as Markdown",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Share, save as .md, or copy transcript",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
            Button(
                onClick = {
                    val settings = GenerationSettings(
                        systemPrompt = systemPromptDraft.trim().takeIf { it.isNotEmpty() },
                        temperature = if (overrideTemp) temperatureDraft else null,
                        maxTokens = if (overrideMaxTokens) maxTokensDraft.trim().toIntOrNull() else null,
                    ).normalized()
                    onApply(settings)
                },
                enabled = maxTokensError == null,
            ) {
                Text("Apply", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private val TOKEN_PRESETS = listOf(512, 1024, 2048, 4096)

@Preview(name = "Chat Tuning Sheet (Dark)", showBackground = true, widthDp = 390)
@Composable
fun ChatTuningSheetPreviewDark() {
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ChatTuningSheetContent(
                activeNode = ServerNode(
                    id = "n1",
                    name = "5090 Desktop",
                    baseUrl = "http://100.64.1.20:1234/v1",
                    defaultSystemPrompt = "Be helpful and accurate.",
                ),
                chatOverrides = GenerationSettings(
                    systemPrompt = SystemPromptPresets.all[1].prompt,
                    temperature = 0.4,
                    maxTokens = 2048,
                ),
                contextSummary = ConversationContextSummary(
                    estimatedTokens = 11_420,
                    isExactServerCount = true,
                    messageCount = 12,
                    attachmentCount = 1,
                    contextWindowTokens = 32_768,
                    isLoadedContextWindow = true,
                ),
                onApply = {},
                onReset = {},
                onDismiss = {},
            )
        }
    }
}

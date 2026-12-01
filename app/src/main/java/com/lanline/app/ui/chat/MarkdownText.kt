package com.lanline.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanline.app.ui.theme.LocalLanlineThemeStyle
import com.lanline.app.ui.theme.LanlineTheme
import com.lanline.app.ui.theme.Win98ButtonFace
import com.lanline.app.ui.theme.lanlinePanelChrome
import com.lanline.app.ui.theme.topBarBrush
import com.lanline.app.ui.theme.win98Bevel
import kotlinx.coroutines.delay

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val blocks = remember(markdown) { MarkdownParser.parseBlocks(markdown) }
    val themeStyle = LocalLanlineThemeStyle.current
    val codeBackground = if (themeStyle.isWin98) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val codeTextColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = headingStyleFor(block.level)
                    SelectionContainer {
                        Text(
                            text = buildInlineAnnotatedString(
                                text = block.text,
                                codeBg = codeBackground,
                                codeFg = codeTextColor,
                                linkColor = linkColor,
                            ),
                            style = style,
                            color = textColor,
                            modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp),
                        )
                    }
                }

                is MarkdownBlock.Paragraph -> {
                    SelectionContainer {
                        Text(
                            text = buildInlineAnnotatedString(
                                text = block.text,
                                codeBg = codeBackground,
                                codeFg = codeTextColor,
                                linkColor = linkColor,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                        )
                    }
                }

                is MarkdownBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "\u2022",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 6.dp, end = 10.dp),
                                )
                                SelectionContainer(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = buildInlineAnnotatedString(
                                            text = item,
                                            codeBg = codeBackground,
                                            codeFg = codeTextColor,
                                            linkColor = linkColor,
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = textColor,
                                    )
                                }
                            }
                        }
                    }
                }

                is MarkdownBlock.NumberedList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "${item.number}.",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, end = 10.dp),
                                )
                                SelectionContainer(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = buildInlineAnnotatedString(
                                            text = item.text,
                                            codeBg = codeBackground,
                                            codeFg = codeTextColor,
                                            linkColor = linkColor,
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = textColor,
                                    )
                                }
                            }
                        }
                    }
                }

                is MarkdownBlock.Blockquote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(vertical = 8.dp, horizontal = 12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(20.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            Text(
                                text = buildInlineAnnotatedString(
                                    text = block.text,
                                    codeBg = codeBackground,
                                    codeFg = codeTextColor,
                                    linkColor = linkColor,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    FencedCodeBlockCard(
                        language = block.language,
                        code = block.code,
                    )
                }

                MarkdownBlock.HorizontalRule -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FencedCodeBlockCard(
    language: String?,
    code: String,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val themeStyle = LocalLanlineThemeStyle.current

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }

    val shape = themeStyle.shapeFor(14.dp)
    val bodyBackground = if (themeStyle.isCustomTheme) {
        themeStyle.codeBlockBackground
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val bodyTextColor = if (themeStyle.isCustomTheme) {
        themeStyle.onCodeBlock
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    val containerModifier = if (themeStyle.isWin98) {
        Modifier
            .fillMaxWidth()
            .background(bodyBackground)
            .win98Bevel(raised = false)
    } else {
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bodyBackground)
            .lanlinePanelChrome(
                style = themeStyle,
                fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                defaultRadius = 14.dp,
            )
    }

    Column(modifier = containerModifier) {
        // Header bar with language badge + 1-tap Copy button
        val headerModifier = if (themeStyle.isWin98) {
            Modifier
                .fillMaxWidth()
                .background(themeStyle.topBarBrush())
                .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
        }

        Row(
            modifier = headerModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (themeStyle.isWin98) {
                    "C:\\> ${language?.uppercase() ?: "COMMAND"}"
                } else {
                    language?.lowercase() ?: "code"
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (themeStyle.isWin98) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (themeStyle.isWin98) themeStyle.onTopBar else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (themeStyle.isWin98) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(Win98ButtonFace)
                        .win98Bevel(raised = true)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .let { mod ->
                            mod
                        },
                ) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        modifier = Modifier.height(20.dp),
                    ) {
                        Text(
                            text = if (copied) "Copied!" else "Copy",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.Black,
                        )
                    }
                }
            } else {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = if (copied) "Copied" else "Copy code",
                        modifier = Modifier.size(16.dp),
                        tint = if (copied) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (copied) "Copied!" else "Copy",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (copied) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        // Horizontally scrollable monospace code body
        SelectionContainer {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = code,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = bodyTextColor,
                    ),
                )
            }
        }
    }
}

@Composable
private fun headingStyleFor(level: Int): TextStyle = when (level) {
    1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    else -> MaterialTheme.typography.titleMedium
}

private fun buildInlineAnnotatedString(
    text: String,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color,
): AnnotatedString {
    val spans = MarkdownParser.parseInline(text)
    return buildAnnotatedString {
        spans.forEach { span ->
            when (span) {
                is InlineSpan.Plain -> append(span.text)
                is InlineSpan.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(span.text)
                }

                is InlineSpan.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(span.text)
                }

                is InlineSpan.BoldItalic -> withStyle(
                    SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                ) {
                    append(span.text)
                }

                is InlineSpan.Strikethrough -> withStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough),
                ) {
                    append(span.text)
                }

                is InlineSpan.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        background = codeBg,
                        color = codeFg,
                    ),
                ) {
                    append("\u00A0${span.text}\u00A0")
                }

                is InlineSpan.Link -> withStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline,
                    ),
                ) {
                    append(span.label)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MarkdownTextDarkPreview() {
    LanlineTheme(darkTheme = true) {
        Surface {
            MarkdownText(
                markdown = """
                    ## Local Server Setup
                    Here is how to check your **LM Studio** server with `curl`:

                    1. Turn on *Serve on Local Network* in LM Studio.
                    2. Run a quick test from another device:

                    ```bash
                    curl http://192.168.1.50:1234/v1/models
                    ```

                    - Works over home Wi-Fi with zero cloud accounts.
                    - Supports optional Bearer API keys for Hermes Agent.
                """.trimIndent(),
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

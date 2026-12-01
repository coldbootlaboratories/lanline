package com.lanline.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanline.app.domain.model.ThemeChromeStyle

// Authentic Windows 98 4-tone 3D bevel edge colors
val Win98BevelHighlight = Color(0xFFFFFFFF)
val Win98BevelLight = Color(0xFFDFDFDF)
val Win98BevelShadow = Color(0xFF808080)
val Win98BevelDark = Color(0xFF000000)
val Win98ButtonFace = Color(0xFFC0C0C0)

/**
 * Draws an authentic 2-layer Windows 98 raised (`raised = true`) or sunken (`raised = false`)
 * 3D pixel-sharp bevel border around any composable.
 */
fun Modifier.win98Bevel(raised: Boolean = true): Modifier = this.drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    val px = 1.dp.toPx().coerceAtLeast(1f)
    if (w < px * 4f || h < px * 4f) return@drawWithContent

    val outerTopLeft = if (raised) Win98BevelHighlight else Win98BevelShadow
    val outerBottomRight = if (raised) Win98BevelDark else Win98BevelHighlight
    val innerTopLeft = if (raised) Win98BevelLight else Win98BevelDark
    val innerBottomRight = if (raised) Win98BevelShadow else Win98BevelLight

    // Outer top & left
    drawRect(color = outerTopLeft, topLeft = Offset(0f, 0f), size = Size(w, px))
    drawRect(color = outerTopLeft, topLeft = Offset(0f, 0f), size = Size(px, h))
    // Outer bottom & right
    drawRect(color = outerBottomRight, topLeft = Offset(0f, h - px), size = Size(w, px))
    drawRect(color = outerBottomRight, topLeft = Offset(w - px, 0f), size = Size(px, h))

    // Inner top & left
    drawRect(color = innerTopLeft, topLeft = Offset(px, px), size = Size(w - px * 2f, px))
    drawRect(color = innerTopLeft, topLeft = Offset(px, px), size = Size(px, h - px * 2f))
    // Inner bottom & right
    drawRect(color = innerBottomRight, topLeft = Offset(px, h - px * 2f), size = Size(w - px * 2f, px))
    drawRect(color = innerBottomRight, topLeft = Offset(w - px * 2f, px), size = Size(px, h - px * 2f))
}

/**
 * Draws a medieval/RPG double-lined ornate frame with subtle corner rivets, ideal for
 * Castle Keep and tabletop themes.
 */
fun Modifier.ornateDoubleFrame(
    outerColor: Color,
    innerColor: Color,
    cornerRadius: Dp = 4.dp,
): Modifier = this.drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    val outerStroke = 1.5.dp.toPx()
    val inset = 3.5.dp.toPx()
    val innerStroke = 0.75.dp.toPx()
    val rOuter = cornerRadius.toPx()
    val rInner = (rOuter - inset * 0.5f).coerceAtLeast(0f)

    drawRoundRect(
        color = outerColor,
        topLeft = Offset(outerStroke / 2f, outerStroke / 2f),
        size = Size((w - outerStroke).coerceAtLeast(0f), (h - outerStroke).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(rOuter, rOuter),
        style = Stroke(width = outerStroke),
    )

    if (w > inset * 3f && h > inset * 3f) {
        drawRoundRect(
            color = innerColor.copy(alpha = 0.65f),
            topLeft = Offset(inset, inset),
            size = Size((w - inset * 2f).coerceAtLeast(0f), (h - inset * 2f).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(rInner, rInner),
            style = Stroke(width = innerStroke),
        )
        // Subtle corner diamond studs
        val dot = 2.dp.toPx()
        val pad = inset + 1.5.dp.toPx()
        drawRect(outerColor.copy(alpha = 0.85f), Offset(pad, pad), Size(dot, dot))
        drawRect(outerColor.copy(alpha = 0.85f), Offset(w - pad - dot, pad), Size(dot, dot))
        drawRect(outerColor.copy(alpha = 0.85f), Offset(pad, h - pad - dot), Size(dot, dot))
        drawRect(outerColor.copy(alpha = 0.85f), Offset(w - pad - dot, h - pad - dot), Size(dot, dot))
    }
}

/**
 * Draws a crisp high-contrast computer terminal border with corner bracket highlights.
 */
fun Modifier.terminalFrame(
    borderColor: Color,
    accentColor: Color,
): Modifier = this.drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    val stroke = 1.dp.toPx()
    drawRect(
        color = borderColor.copy(alpha = 0.75f),
        topLeft = Offset(stroke / 2f, stroke / 2f),
        size = Size((w - stroke).coerceAtLeast(0f), (h - stroke).coerceAtLeast(0f)),
        style = Stroke(width = stroke),
    )
    val tick = 6.dp.toPx().coerceAtMost(minOf(w, h) / 4f)
    val thick = 1.75.dp.toPx()
    // Top-left & bottom-right corner accent ticks
    drawRect(accentColor, Offset(0f, 0f), Size(tick, thick))
    drawRect(accentColor, Offset(0f, 0f), Size(thick, tick))
    drawRect(accentColor, Offset(w - tick, h - thick), Size(tick, thick))
    drawRect(accentColor, Offset(w - thick, h - tick), Size(thick, tick))
}

/**
 * Applies theme-aware outer panel framing (cards, welcome boxes, chips, message bubbles).
 */
fun Modifier.lanlinePanelChrome(
    style: LanlineThemeStyle,
    fallbackBorderColor: Color,
    defaultRadius: Dp = 16.dp,
    sunken: Boolean = false,
): Modifier {
    if (!style.isCustomTheme) {
        val shape = RoundedCornerShape(defaultRadius)
        return this.border(1.dp, fallbackBorderColor, shape)
    }
    val shape = style.shapeFor(defaultRadius)
    return when (style.chromeStyle) {
        ThemeChromeStyle.BEVEL_98 -> this.win98Bevel(raised = !sunken)
        ThemeChromeStyle.ORNATE_FRAME -> this.ornateDoubleFrame(
            outerColor = style.accentTrim.copy(alpha = if (sunken) 0.55f else 0.85f),
            innerColor = fallbackBorderColor,
            cornerRadius = style.cornerRadius.coerceAtMost(defaultRadius),
        )
        ThemeChromeStyle.TERMINAL -> this.terminalFrame(
            borderColor = fallbackBorderColor,
            accentColor = style.accentTrim,
        )
        ThemeChromeStyle.MODERN -> this.border(1.dp, fallbackBorderColor, shape)
    }
}

/**
 * Builds the horizontal title-bar brush for custom themes with styled top bars.
 */
fun LanlineThemeStyle.topBarBrush(): Brush =
    Brush.horizontalGradient(listOf(topBarStart, topBarEnd))

/**
 * Classic raised Windows 98 square toolbar button (`30.dp`–`34.dp`).
 */
@Composable
fun Win98SquareIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    iconTint: Color = Color.Black,
    faceColor: Color = Win98ButtonFace,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .background(faceColor)
            .win98Bevel(raised = true)
            .clip(RoundedCornerShape(0.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = iconTint,
        )
    }
}

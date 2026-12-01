package com.lanline.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanline.app.domain.model.LanlineThemePack
import com.lanline.app.domain.model.ResolvedThemeColors
import com.lanline.app.domain.model.ThemeChromeStyle
import com.lanline.app.domain.model.ThemeFontStyle
import com.lanline.app.domain.model.ThemePackCodec

data class LanlineThemeStyle(
    val pack: LanlineThemePack? = null,
    val isCustomTheme: Boolean = false,
    val isDark: Boolean = true,
    val chromeStyle: ThemeChromeStyle = ThemeChromeStyle.MODERN,
    val fontStyle: ThemeFontStyle = ThemeFontStyle.SANS,
    val cornerRadius: Dp = 16.dp,
    val topBarStart: Color = Color.Unspecified,
    val topBarEnd: Color = Color.Unspecified,
    val onTopBar: Color = Color.Unspecified,
    val welcomeBackdrop: Color = Color.Unspecified,
    val chatCanvas: Color = Color.Unspecified,
    val userBubble: Color = Color.Unspecified,
    val onUserBubble: Color = Color.Unspecified,
    val codeBlockBackground: Color = Color.Unspecified,
    val onCodeBlock: Color = Color.Unspecified,
    val accentTrim: Color = Color.Unspecified,
    val useLightStatusBarIcons: Boolean = true,
) {
    val isWin98: Boolean
        get() = isCustomTheme && chromeStyle == ThemeChromeStyle.BEVEL_98

    val isOrnate: Boolean
        get() = isCustomTheme && chromeStyle == ThemeChromeStyle.ORNATE_FRAME

    val isTerminal: Boolean
        get() = isCustomTheme && chromeStyle == ThemeChromeStyle.TERMINAL

    val hasStyledTopBar: Boolean
        get() = isCustomTheme && (
            isWin98 ||
                isOrnate ||
                isTerminal ||
                topBarStart != topBarEnd ||
                topBarStart != chatCanvas
            )

    fun shapeFor(defaultRadius: Dp, maxScale: Float = 1f): RoundedCornerShape {
        if (!isCustomTheme) return RoundedCornerShape(defaultRadius)
        if (cornerRadius == 0.dp) return RoundedCornerShape(0.dp)
        val scaled = (cornerRadius.value * maxScale).coerceAtMost(defaultRadius.value)
        return RoundedCornerShape(scaled.dp)
    }
}

val LocalLanlineThemeStyle = staticCompositionLocalOf { LanlineThemeStyle() }

object LanlineThemeEngine {

    fun toColor(argb: Long): Color = Color(argb.toInt())

    fun buildStyle(pack: LanlineThemePack): Pair<ResolvedThemeColors, LanlineThemeStyle> {
        val resolved = ThemePackCodec.resolveColors(pack)
        val style = LanlineThemeStyle(
            pack = pack,
            isCustomTheme = true,
            isDark = pack.isDark,
            chromeStyle = pack.chromeStyle,
            fontStyle = pack.fontStyle,
            cornerRadius = pack.cornerRadiusDp.coerceIn(0, 28).dp,
            topBarStart = toColor(resolved.topBarStart),
            topBarEnd = toColor(resolved.topBarEnd),
            onTopBar = toColor(resolved.onTopBar),
            welcomeBackdrop = toColor(resolved.welcomeBackdrop),
            chatCanvas = toColor(resolved.chatCanvas),
            userBubble = toColor(resolved.userBubble),
            onUserBubble = toColor(resolved.onUserBubble),
            codeBlockBackground = toColor(resolved.codeBlockBackground),
            onCodeBlock = toColor(resolved.onCodeBlock),
            accentTrim = toColor(resolved.accentTrim),
            useLightStatusBarIcons = resolved.useLightStatusBarIcons,
        )
        return resolved to style
    }

    fun buildColorScheme(
        pack: LanlineThemePack,
        resolved: ResolvedThemeColors,
    ): ColorScheme = if (pack.isDark) {
        darkColorScheme(
            primary = toColor(resolved.primary),
            onPrimary = toColor(resolved.onPrimary),
            primaryContainer = toColor(resolved.primaryContainer),
            onPrimaryContainer = toColor(resolved.onPrimaryContainer),
            secondary = toColor(resolved.secondary),
            onSecondary = toColor(resolved.onSecondary),
            secondaryContainer = toColor(resolved.secondaryContainer),
            onSecondaryContainer = toColor(resolved.onSecondaryContainer),
            tertiary = toColor(resolved.tertiary),
            onTertiary = toColor(resolved.onTertiary),
            tertiaryContainer = toColor(resolved.tertiaryContainer),
            onTertiaryContainer = toColor(resolved.onTertiaryContainer),
            background = toColor(resolved.background),
            onBackground = toColor(resolved.onSurface),
            surface = toColor(resolved.surface),
            onSurface = toColor(resolved.onSurface),
            surfaceVariant = toColor(resolved.surfaceHigh),
            onSurfaceVariant = toColor(resolved.onSurfaceVariant),
            surfaceContainerLowest = toColor(resolved.chatCanvas),
            surfaceContainerLow = toColor(resolved.surfaceLow),
            surfaceContainer = toColor(resolved.surfaceContainer),
            surfaceContainerHigh = toColor(resolved.surfaceHigh),
            surfaceContainerHighest = toColor(resolved.surfaceHighest),
            outline = toColor(resolved.outline),
            outlineVariant = toColor(resolved.outlineVariant),
            error = toColor(resolved.error),
            onError = toColor(resolved.onError),
            errorContainer = toColor(resolved.errorContainer),
            onErrorContainer = toColor(resolved.onErrorContainer),
        )
    } else {
        lightColorScheme(
            primary = toColor(resolved.primary),
            onPrimary = toColor(resolved.onPrimary),
            primaryContainer = toColor(resolved.primaryContainer),
            onPrimaryContainer = toColor(resolved.onPrimaryContainer),
            secondary = toColor(resolved.secondary),
            onSecondary = toColor(resolved.onSecondary),
            secondaryContainer = toColor(resolved.secondaryContainer),
            onSecondaryContainer = toColor(resolved.onSecondaryContainer),
            tertiary = toColor(resolved.tertiary),
            onTertiary = toColor(resolved.onTertiary),
            tertiaryContainer = toColor(resolved.tertiaryContainer),
            onTertiaryContainer = toColor(resolved.onTertiaryContainer),
            background = toColor(resolved.background),
            onBackground = toColor(resolved.onSurface),
            surface = toColor(resolved.surface),
            onSurface = toColor(resolved.onSurface),
            surfaceVariant = toColor(resolved.surfaceHigh),
            onSurfaceVariant = toColor(resolved.onSurfaceVariant),
            surfaceContainerLowest = toColor(resolved.chatCanvas),
            surfaceContainerLow = toColor(resolved.surfaceLow),
            surfaceContainer = toColor(resolved.surfaceContainer),
            surfaceContainerHigh = toColor(resolved.surfaceHigh),
            surfaceContainerHighest = toColor(resolved.surfaceHighest),
            outline = toColor(resolved.outline),
            outlineVariant = toColor(resolved.outlineVariant),
            error = toColor(resolved.error),
            onError = toColor(resolved.onError),
            errorContainer = toColor(resolved.errorContainer),
            onErrorContainer = toColor(resolved.onErrorContainer),
        )
    }

    fun buildTypography(fontStyle: ThemeFontStyle): Typography {
        val family = when (fontStyle) {
            ThemeFontStyle.SANS -> FontFamily.SansSerif
            ThemeFontStyle.SERIF -> FontFamily.Serif
            ThemeFontStyle.MONOSPACE -> FontFamily.Monospace
        }
        val sizeDelta = if (fontStyle == ThemeFontStyle.MONOSPACE) -0.75f else 0f
        return LanlineTypography.copy(
            headlineMedium = LanlineTypography.headlineMedium.copy(
                fontFamily = family,
                fontSize = (26f + sizeDelta * 2f).sp,
            ),
            titleLarge = LanlineTypography.titleLarge.copy(
                fontFamily = family,
                fontSize = (20f + sizeDelta).sp,
            ),
            titleMedium = LanlineTypography.titleMedium.copy(
                fontFamily = family,
                fontSize = (16f + sizeDelta).sp,
            ),
            titleSmall = LanlineTypography.titleSmall.copy(
                fontFamily = family,
                fontSize = (14f + sizeDelta).sp,
            ),
            bodyLarge = LanlineTypography.bodyLarge.copy(
                fontFamily = family,
                fontSize = (16f + sizeDelta).sp,
            ),
            bodyMedium = LanlineTypography.bodyMedium.copy(
                fontFamily = family,
                fontSize = (14f + sizeDelta).sp,
            ),
            bodySmall = LanlineTypography.bodySmall.copy(
                fontFamily = family,
                fontSize = (12f + sizeDelta * 0.5f).sp,
            ),
            labelLarge = LanlineTypography.labelLarge.copy(
                fontFamily = family,
                fontSize = (14f + sizeDelta).sp,
            ),
            labelMedium = LanlineTypography.labelMedium.copy(
                fontFamily = family,
                fontSize = (12f + sizeDelta * 0.5f).sp,
            ),
            labelSmall = LanlineTypography.labelSmall.copy(
                fontFamily = family,
                fontSize = (11f + sizeDelta * 0.5f).sp,
            ),
        )
    }

    fun buildShapes(cornerRadiusDp: Int): Shapes {
        val r = cornerRadiusDp.coerceIn(0, 28)
        if (r == 0) {
            val zero = RoundedCornerShape(0.dp)
            return Shapes(
                extraSmall = zero,
                small = zero,
                medium = zero,
                large = zero,
                extraLarge = zero,
            )
        }
        return Shapes(
            extraSmall = RoundedCornerShape((r / 3).coerceAtLeast(2).dp),
            small = RoundedCornerShape((r / 2).coerceAtLeast(3).dp),
            medium = RoundedCornerShape(r.dp),
            large = RoundedCornerShape((r + 4).coerceAtMost(28).dp),
            extraLarge = RoundedCornerShape((r + 8).coerceAtMost(28).dp),
        )
    }
}

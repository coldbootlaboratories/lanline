package com.lanline.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.lanline.app.domain.model.LanlineThemePack

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainerHigh,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerHigh,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

@Composable
fun LanlineTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    themePack: LanlineThemePack? = null,
    content: @Composable () -> Unit,
) {
    if (themePack != null) {
        val (colorScheme, typography, shapes, style) = remember(themePack) {
            val (resolved, builtStyle) = LanlineThemeEngine.buildStyle(themePack)
            CustomThemeBundle(
                colorScheme = LanlineThemeEngine.buildColorScheme(themePack, resolved),
                typography = LanlineThemeEngine.buildTypography(themePack.fontStyle),
                shapes = LanlineThemeEngine.buildShapes(themePack.cornerRadiusDp),
                style = builtStyle,
            )
        }
        CompositionLocalProvider(LocalLanlineThemeStyle provides style) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = typography,
                shapes = shapes,
                content = content,
            )
        }
        return
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val defaultStyle = remember(darkTheme, colorScheme) {
        LanlineThemeStyle(
            pack = null,
            isCustomTheme = false,
            isDark = darkTheme,
            topBarStart = colorScheme.background,
            topBarEnd = colorScheme.background,
            onTopBar = colorScheme.onSurface,
            welcomeBackdrop = colorScheme.background,
            chatCanvas = colorScheme.background,
            userBubble = colorScheme.surfaceContainerHigh,
            onUserBubble = colorScheme.onSurface,
            codeBlockBackground = colorScheme.surfaceContainerHighest,
            onCodeBlock = colorScheme.onSurface,
            accentTrim = colorScheme.primary,
            useLightStatusBarIcons = darkTheme,
        )
    }

    CompositionLocalProvider(LocalLanlineThemeStyle provides defaultStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LanlineTypography,
            shapes = Shapes(),
            content = content,
        )
    }
}

private data class CustomThemeBundle(
    val colorScheme: androidx.compose.material3.ColorScheme,
    val typography: androidx.compose.material3.Typography,
    val shapes: Shapes,
    val style: LanlineThemeStyle,
)

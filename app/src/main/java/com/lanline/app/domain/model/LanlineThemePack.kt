package com.lanline.app.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

const val THEME_PACK_SCHEMA_VERSION = 1

@Serializable
enum class ThemeChromeStyle(
    val displayName: String,
    val shortDescription: String,
) {
    MODERN("Modern", "Clean rounded surfaces with subtle outlines"),
    ORNATE_FRAME("Ornate Frame", "Double-lined trim borders for RPG & classic themes"),
    TERMINAL("Terminal", "Crisp high-contrast computer console borders"),
    BEVEL_98("Classic 98 Bevel", "Authentic raised & sunken 3D Windows 98 borders"),
}

@Serializable
enum class ThemeFontStyle(
    val displayName: String,
) {
    SANS("Sans"),
    SERIF("Serif"),
    MONOSPACE("Mono"),
}

@Serializable
data class LanlineThemeColors(
    val primary: String? = null,
    val onPrimary: String? = null,
    val primaryContainer: String? = null,
    val onPrimaryContainer: String? = null,
    val secondary: String? = null,
    val onSecondary: String? = null,
    val secondaryContainer: String? = null,
    val onSecondaryContainer: String? = null,
    val tertiary: String? = null,
    val onTertiary: String? = null,
    val tertiaryContainer: String? = null,
    val onTertiaryContainer: String? = null,
    val background: String? = null,
    val surface: String? = null,
    val surfaceLow: String? = null,
    val surfaceContainer: String? = null,
    val surfaceHigh: String? = null,
    val surfaceHighest: String? = null,
    val onSurface: String? = null,
    val onSurfaceVariant: String? = null,
    val outline: String? = null,
    val outlineVariant: String? = null,
    val error: String? = null,
    val onError: String? = null,
    val errorContainer: String? = null,
    val onErrorContainer: String? = null,
    val topBarStart: String? = null,
    val topBarEnd: String? = null,
    val onTopBar: String? = null,
    val welcomeBackdrop: String? = null,
    val chatCanvas: String? = null,
    val userBubble: String? = null,
    val onUserBubble: String? = null,
    val codeBlockBackground: String? = null,
    val onCodeBlock: String? = null,
    val accentTrim: String? = null,
) {
    fun hasAnyValidHexColor(): Boolean = listOf(
        primary,
        secondary,
        tertiary,
        background,
        surface,
        surfaceLow,
        surfaceContainer,
        surfaceHigh,
        onSurface,
        topBarStart,
        welcomeBackdrop,
        chatCanvas,
        userBubble,
        codeBlockBackground,
        accentTrim,
    ).any { ThemePackCodec.parseHexColor(it) != null }
}

@Serializable
data class LanlineThemePack(
    val schemaVersion: Int = THEME_PACK_SCHEMA_VERSION,
    val id: String = "",
    val name: String,
    val author: String = "",
    val description: String = "",
    val isDark: Boolean = true,
    val chromeStyle: ThemeChromeStyle = ThemeChromeStyle.MODERN,
    val fontStyle: ThemeFontStyle = ThemeFontStyle.SANS,
    val cornerRadiusDp: Int = 16,
    val colors: LanlineThemeColors = LanlineThemeColors(),
) {
    val isBuiltIn: Boolean
        get() = id.startsWith(BuiltInThemes.ID_PREFIX)

    val isWin98EasterEgg: Boolean
        get() = id == BuiltInThemes.ID_LANLINE_98

    fun normalized(assignIdIfBlank: Boolean = true): LanlineThemePack {
        val cleanName = name.trim().take(MAX_THEME_NAME_LENGTH).ifEmpty { "Custom Theme" }
        val cleanAuthor = author.trim().take(MAX_AUTHOR_LENGTH)
        val cleanDescription = description.trim().take(MAX_DESCRIPTION_LENGTH)
        val cleanId = id.trim().ifEmpty {
            if (assignIdIfBlank) "custom-${UUID.randomUUID()}" else ""
        }
        return copy(
            schemaVersion = THEME_PACK_SCHEMA_VERSION,
            id = cleanId,
            name = cleanName,
            author = cleanAuthor,
            description = cleanDescription,
            cornerRadiusDp = cornerRadiusDp.coerceIn(0, 28),
        )
    }

    companion object {
        const val MAX_THEME_NAME_LENGTH = 48
        const val MAX_AUTHOR_LENGTH = 48
        const val MAX_DESCRIPTION_LENGTH = 180
    }
}

data class ResolvedThemeColors(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val onSecondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val tertiary: Long,
    val onTertiary: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
    val background: Long,
    val surface: Long,
    val surfaceLow: Long,
    val surfaceContainer: Long,
    val surfaceHigh: Long,
    val surfaceHighest: Long,
    val onSurface: Long,
    val onSurfaceVariant: Long,
    val outline: Long,
    val outlineVariant: Long,
    val error: Long,
    val onError: Long,
    val errorContainer: Long,
    val onErrorContainer: Long,
    val topBarStart: Long,
    val topBarEnd: Long,
    val onTopBar: Long,
    val welcomeBackdrop: Long,
    val chatCanvas: Long,
    val userBubble: Long,
    val onUserBubble: Long,
    val codeBlockBackground: Long,
    val onCodeBlock: Long,
    val accentTrim: Long,
) {
    val useLightStatusBarIcons: Boolean
        get() = ThemePackCodec.relativeLuminance(topBarStart) < 0.45
}

object BuiltInThemes {
    const val ID_PREFIX = "builtin-"
    const val ID_CASTLE_KEEP = "builtin-castle-keep"
    const val ID_LANLINE_98 = "builtin-lanline-98"

    val CastleKeep: LanlineThemePack = LanlineThemePack(
        schemaVersion = THEME_PACK_SCHEMA_VERSION,
        id = ID_CASTLE_KEEP,
        name = "Castle Keep",
        author = "LANline",
        description = "Candlelit stone, aged parchment, antique gold trim, and storybook serif type — great for D&D.",
        isDark = true,
        chromeStyle = ThemeChromeStyle.ORNATE_FRAME,
        fontStyle = ThemeFontStyle.SERIF,
        cornerRadiusDp = 4,
        colors = LanlineThemeColors(
            primary = "#D9A84E",
            onPrimary = "#1F1608",
            primaryContainer = "#4B3716",
            onPrimaryContainer = "#F7DFAA",
            secondary = "#B85346",
            onSecondary = "#FFF4EC",
            secondaryContainer = "#4A231E",
            onSecondaryContainer = "#F8D8CE",
            tertiary = "#7FB069",
            onTertiary = "#10220A",
            tertiaryContainer = "#243A1C",
            onTertiaryContainer = "#CFEBC2",
            background = "#1B1713",
            surface = "#231E18",
            surfaceLow = "#211B15",
            surfaceContainer = "#2B241C",
            surfaceHigh = "#362D22",
            surfaceHighest = "#42372A",
            onSurface = "#F2E5C9",
            onSurfaceVariant = "#C2B192",
            outline = "#8F7343",
            outlineVariant = "#57462B",
            error = "#E87A6D",
            onError = "#2C0906",
            errorContainer = "#561D17",
            onErrorContainer = "#FAD5D0",
            topBarStart = "#3A1D19",
            topBarEnd = "#231712",
            onTopBar = "#F5E2B8",
            welcomeBackdrop = "#191511",
            chatCanvas = "#1F1A15",
            userBubble = "#33281D",
            onUserBubble = "#F5E8CE",
            codeBlockBackground = "#14110E",
            onCodeBlock = "#E5D3AF",
            accentTrim = "#C99A44",
        ),
    )

    val Lanline98: LanlineThemePack = LanlineThemePack(
        schemaVersion = THEME_PACK_SCHEMA_VERSION,
        id = ID_LANLINE_98,
        name = "LANline 98",
        author = "LANline",
        description = "Classic 1998 desktop teal, raised 3D silver bevels, navy gradient title bars, and MS-DOS code blocks.",
        isDark = false,
        chromeStyle = ThemeChromeStyle.BEVEL_98,
        fontStyle = ThemeFontStyle.SANS,
        cornerRadiusDp = 0,
        colors = LanlineThemeColors(
            primary = "#000080",
            onPrimary = "#FFFFFF",
            primaryContainer = "#000080",
            onPrimaryContainer = "#FFFFFF",
            secondary = "#008080",
            onSecondary = "#FFFFFF",
            secondaryContainer = "#000080",
            onSecondaryContainer = "#FFFFFF",
            tertiary = "#008000",
            onTertiary = "#FFFFFF",
            tertiaryContainer = "#C8E6C9",
            onTertiaryContainer = "#004D00",
            background = "#C0C0C0",
            surface = "#C0C0C0",
            surfaceLow = "#C0C0C0",
            surfaceContainer = "#C0C0C0",
            surfaceHigh = "#DFDFDF",
            surfaceHighest = "#FFFFFF",
            onSurface = "#000000",
            onSurfaceVariant = "#3F3F3F",
            outline = "#808080",
            outlineVariant = "#808080",
            error = "#800000",
            onError = "#FFFFFF",
            errorContainer = "#FFD6D6",
            onErrorContainer = "#600000",
            topBarStart = "#000080",
            topBarEnd = "#1084D0",
            onTopBar = "#FFFFFF",
            welcomeBackdrop = "#008080",
            chatCanvas = "#FFFFFF",
            userBubble = "#FFFFE1",
            onUserBubble = "#000000",
            codeBlockBackground = "#000000",
            onCodeBlock = "#C0C0C0",
            accentTrim = "#000080",
        ),
    )

    val all: List<LanlineThemePack> = listOf(CastleKeep, Lanline98)

    fun findById(id: String?): LanlineThemePack? = all.firstOrNull { it.id == id }
}

object ThemePackCodec {

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = true
    }

    fun encode(pack: LanlineThemePack): String = json.encodeToString(pack.normalized(assignIdIfBlank = false))

    /**
     * Parses a [LanlineThemePack] from raw JSON text (or an AI reply wrapped in markdown code
     * fences). Always assigns a safe non-builtin ID when importing untrusted user JSON.
     */
    fun decodeImported(rawInput: String): Result<LanlineThemePack> = runCatching {
        val cleaned = extractJsonObject(rawInput)
            ?: throw IllegalArgumentException("Could not find a valid JSON theme object. Paste the full { ... } block.")
        val parsed = json.decodeFromString<LanlineThemePack>(cleaned)
        require(parsed.schemaVersion in 1..THEME_PACK_SCHEMA_VERSION) {
            "This theme was created for a newer version of LANline (schema v${parsed.schemaVersion})."
        }
        require(parsed.name.trim().isNotEmpty()) {
            "Theme JSON must include a non-empty \"name\"."
        }
        require(parsed.colors.hasAnyValidHexColor()) {
            "Theme JSON must include at least one valid hex color (like \"#1B1713\") inside \"colors\"."
        }
        val safeId = parsed.id.trim().takeIf {
            it.isNotEmpty() && !it.startsWith(BuiltInThemes.ID_PREFIX)
        } ?: "custom-${UUID.randomUUID()}"
        parsed.copy(id = safeId).normalized(assignIdIfBlank = true)
    }

    /**
     * Decodes a persisted custom theme from Room without altering its ID.
     */
    fun decodeStored(rawJson: String, fallbackId: String): LanlineThemePack? = runCatching {
        val parsed = json.decodeFromString<LanlineThemePack>(rawJson)
        parsed.copy(id = fallbackId).normalized(assignIdIfBlank = false)
    }.getOrNull()

    fun extractJsonObject(rawInput: String): String? {
        var text = rawInput.trim()
        if (text.isEmpty()) return null

        // Strip markdown ```json ... ``` fences if present.
        val fenceRegex = Regex("""```(?:json)?\s*(\{[\s\S]*\})\s*```""", RegexOption.IGNORE_CASE)
        fenceRegex.find(text)?.groupValues?.getOrNull(1)?.let { return it.trim() }

        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            text = text.substring(firstBrace, lastBrace + 1).trim()
            return text
        }
        return null
    }

    fun parseHexColor(raw: String?): Long? {
        val cleaned = raw?.trim()?.removePrefix("#").orEmpty()
        if (cleaned.length != 6 && cleaned.length != 8) return null
        if (!cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        return if (cleaned.length == 6) {
            0xFF000000L or parsed
        } else {
            parsed and 0xFFFFFFFFL
        }
    }

    fun formatHexColor(argb: Long): String {
        val rgb = argb and 0x00FFFFFFL
        return String.format(Locale.US, "#%06X", rgb)
    }

    fun ensureOpaque(argb: Long): Long = 0xFF000000L or (argb and 0x00FFFFFFL)

    private fun parseOpaqueHexColor(raw: String?): Long? = parseHexColor(raw)?.let(::ensureOpaque)

    fun relativeLuminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun srgbLinearChannel(channel: Double): Double =
        if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

    private fun wcagLuminance(argb: Long): Double {
        val r = srgbLinearChannel(((argb shr 16) and 0xFF) / 255.0)
        val g = srgbLinearChannel(((argb shr 8) and 0xFF) / 255.0)
        val b = srgbLinearChannel((argb and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = wcagLuminance(fgArgb)
        val l2 = wcagLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun ensureReadableOnColor(
        candidateArgb: Long?,
        backgroundArgb: Long,
        minContrastRatio: Double = 3.0,
    ): Long {
        val bg = ensureOpaque(backgroundArgb)
        val candidate = candidateArgb?.let(::ensureOpaque)
        if (candidate != null && contrastRatio(candidate, bg) >= minContrastRatio) {
            return candidate
        }
        return contrastingOnColor(bg)
    }

    fun contrastingOnColor(backgroundArgb: Long): Long =
        if (relativeLuminance(backgroundArgb) >= 0.5) 0xFF141414L else 0xFFFFFFFFL

    fun blendArgb(baseArgb: Long, targetArgb: Long, fraction: Double): Long {
        val f = fraction.coerceIn(0.0, 1.0)
        val br = ((baseArgb shr 16) and 0xFF).toDouble()
        val bg = ((baseArgb shr 8) and 0xFF).toDouble()
        val bb = (baseArgb and 0xFF).toDouble()
        val tr = ((targetArgb shr 16) and 0xFF).toDouble()
        val tg = ((targetArgb shr 8) and 0xFF).toDouble()
        val tb = (targetArgb and 0xFF).toDouble()
        val r = (br + (tr - br) * f).toInt().coerceIn(0, 255).toLong()
        val g = (bg + (tg - bg) * f).toInt().coerceIn(0, 255).toLong()
        val b = (bb + (tb - bb) * f).toInt().coerceIn(0, 255).toLong()
        return 0xFF000000L or (r shl 16) or (g shl 8) or b
    }

    /**
     * Resolves all color slots for [pack], cleanly deriving any omitted optional shades,
     * forcing solid slots to stay opaque, and enforcing minimum text contrast so custom
     * or AI-generated theme packs never become unreadable.
     */
    fun resolveColors(pack: LanlineThemePack): ResolvedThemeColors {
        val c = pack.colors
        val dark = pack.isDark

        val defaultBg = if (dark) 0xFF131314L else 0xFFFFFFFFL
        val defaultPrimary = if (dark) 0xFFA8C7FAL else 0xFF1A73E8L
        val defaultSecondary = if (dark) 0xFFC2E7FFL else 0xFF00639BL
        val defaultTertiary = if (dark) 0xFF6DD58CL else 0xFF146C2EL
        val defaultError = if (dark) 0xFFF2B8B5L else 0xFFB3261EL

        val background = parseOpaqueHexColor(c.background) ?: defaultBg
        val surface = parseOpaqueHexColor(c.surface) ?: background
        val liftTarget = if (dark) 0xFFFFFFFFL else 0xFF000000L

        val surfaceLow = parseOpaqueHexColor(c.surfaceLow)
            ?: blendArgb(surface, liftTarget, if (dark) 0.04 else 0.03)
        val surfaceContainer = parseOpaqueHexColor(c.surfaceContainer)
            ?: blendArgb(surface, liftTarget, if (dark) 0.07 else 0.05)
        val surfaceHigh = parseOpaqueHexColor(c.surfaceHigh)
            ?: blendArgb(surface, liftTarget, if (dark) 0.12 else 0.09)
        val surfaceHighest = parseOpaqueHexColor(c.surfaceHighest)
            ?: blendArgb(surface, liftTarget, if (dark) 0.17 else 0.13)

        val onSurface = ensureReadableOnColor(parseOpaqueHexColor(c.onSurface), surface)
        val onSurfaceVariant = ensureReadableOnColor(
            candidateArgb = parseOpaqueHexColor(c.onSurfaceVariant) ?: blendArgb(onSurface, surface, 0.28),
            backgroundArgb = surface,
            minContrastRatio = 2.6,
        )

        val primary = parseOpaqueHexColor(c.primary) ?: defaultPrimary
        val onPrimary = ensureReadableOnColor(parseOpaqueHexColor(c.onPrimary), primary)
        val primaryContainer = parseOpaqueHexColor(c.primaryContainer)
            ?: blendArgb(surface, primary, if (dark) 0.28 else 0.18)
        val onPrimaryContainer = ensureReadableOnColor(parseOpaqueHexColor(c.onPrimaryContainer), primaryContainer)

        val secondary = parseOpaqueHexColor(c.secondary) ?: defaultSecondary
        val onSecondary = ensureReadableOnColor(parseOpaqueHexColor(c.onSecondary), secondary)
        val secondaryContainer = parseOpaqueHexColor(c.secondaryContainer)
            ?: blendArgb(surface, secondary, if (dark) 0.24 else 0.16)
        val onSecondaryContainer = ensureReadableOnColor(parseOpaqueHexColor(c.onSecondaryContainer), secondaryContainer)

        val tertiary = parseOpaqueHexColor(c.tertiary) ?: defaultTertiary
        val onTertiary = ensureReadableOnColor(parseOpaqueHexColor(c.onTertiary), tertiary)
        val tertiaryContainer = parseOpaqueHexColor(c.tertiaryContainer)
            ?: blendArgb(surface, tertiary, if (dark) 0.24 else 0.16)
        val onTertiaryContainer = ensureReadableOnColor(parseOpaqueHexColor(c.onTertiaryContainer), tertiaryContainer)

        val outline = parseOpaqueHexColor(c.outline) ?: blendArgb(surface, onSurface, 0.35)
        val outlineVariant = parseOpaqueHexColor(c.outlineVariant) ?: blendArgb(surface, onSurface, 0.20)

        val error = parseOpaqueHexColor(c.error) ?: defaultError
        val onError = ensureReadableOnColor(parseOpaqueHexColor(c.onError), error)
        val errorContainer = parseOpaqueHexColor(c.errorContainer)
            ?: blendArgb(surface, error, if (dark) 0.30 else 0.16)
        val onErrorContainer = ensureReadableOnColor(parseOpaqueHexColor(c.onErrorContainer), errorContainer)

        val topBarStart = parseOpaqueHexColor(c.topBarStart) ?: background
        val topBarEnd = parseOpaqueHexColor(c.topBarEnd) ?: topBarStart
        val onTopBar = ensureReadableOnColor(parseOpaqueHexColor(c.onTopBar), topBarStart)

        val welcomeBackdrop = parseOpaqueHexColor(c.welcomeBackdrop) ?: background
        val chatCanvas = parseOpaqueHexColor(c.chatCanvas) ?: background
        val userBubble = parseOpaqueHexColor(c.userBubble) ?: surfaceHigh
        val onUserBubble = ensureReadableOnColor(parseOpaqueHexColor(c.onUserBubble), userBubble)
        val codeBlockBackground = parseOpaqueHexColor(c.codeBlockBackground) ?: surfaceHighest
        val onCodeBlock = ensureReadableOnColor(parseOpaqueHexColor(c.onCodeBlock), codeBlockBackground)
        val accentTrim = parseOpaqueHexColor(c.accentTrim) ?: primary

        return ResolvedThemeColors(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            surface = surface,
            surfaceLow = surfaceLow,
            surfaceContainer = surfaceContainer,
            surfaceHigh = surfaceHigh,
            surfaceHighest = surfaceHighest,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            outlineVariant = outlineVariant,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            topBarStart = topBarStart,
            topBarEnd = topBarEnd,
            onTopBar = onTopBar,
            welcomeBackdrop = welcomeBackdrop,
            chatCanvas = chatCanvas,
            userBubble = userBubble,
            onUserBubble = onUserBubble,
            codeBlockBackground = codeBlockBackground,
            onCodeBlock = onCodeBlock,
            accentTrim = accentTrim,
        )
    }

    fun suggestThemeFilename(name: String): String {
        val slug = name.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(36)
            .ifEmpty { "custom" }
        return "lanline-theme-$slug.json"
    }

    fun buildAiThemeBuilderPrompt(): String = """
Create a custom theme JSON for my LANline Android chat app.
Reply ONLY with a single valid JSON object inside a ```json code block matching this schema:

```json
{
  "schemaVersion": 1,
  "name": "Theme Name",
  "author": "Your Name",
  "description": "Short 1-sentence description",
  "isDark": true,
  "chromeStyle": "ORNATE_FRAME",
  "fontStyle": "SERIF",
  "cornerRadiusDp": 6,
  "colors": {
    "background": "#1B1713",
    "surface": "#231E18",
    "surfaceLow": "#211B15",
    "surfaceContainer": "#2B241C",
    "surfaceHigh": "#362D22",
    "surfaceHighest": "#42372A",
    "onSurface": "#F2E5C9",
    "onSurfaceVariant": "#C2B192",
    "primary": "#D9A84E",
    "secondary": "#B85346",
    "tertiary": "#7FB069",
    "outline": "#8F7343",
    "topBarStart": "#3A1D19",
    "topBarEnd": "#231712",
    "onTopBar": "#F5E2B8",
    "welcomeBackdrop": "#191511",
    "chatCanvas": "#1F1A15",
    "userBubble": "#33281D",
    "onUserBubble": "#F5E8CE",
    "codeBlockBackground": "#14110E",
    "onCodeBlock": "#E5D3AF",
    "accentTrim": "#C99A44"
  }
}
```

Rules:
- chromeStyle must be one of: "MODERN", "ORNATE_FRAME", "TERMINAL", or "BEVEL_98"
- fontStyle must be one of: "SANS", "SERIF", or "MONOSPACE"
- cornerRadiusDp must be an integer from 0 to 28
- All colors must be 6-digit hex strings (#RRGGBB) with strong readable text contrast

Theme vibe I want: 
    """.trimIndent()
}

sealed interface EasterEggTapOutcome {
    data object AlreadyUnlocked : EasterEggTapOutcome
    data class Silent(val count: Int) : EasterEggTapOutcome
    data class Countdown(val remaining: Int) : EasterEggTapOutcome
    data object Unlocked : EasterEggTapOutcome
}

class Win98EasterEggTapTracker(
    private val requiredTaps: Int = DEFAULT_REQUIRED_TAPS,
    private val resetWindowMs: Long = DEFAULT_RESET_WINDOW_MS,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {
    private var tapCount: Int = 0
    private var lastTapMs: Long = 0L

    fun registerTap(alreadyUnlocked: Boolean): EasterEggTapOutcome {
        if (alreadyUnlocked) {
            tapCount = 0
            return EasterEggTapOutcome.AlreadyUnlocked
        }
        val now = nowProvider()
        if (lastTapMs > 0L && now - lastTapMs > resetWindowMs) {
            tapCount = 0
        }
        lastTapMs = now
        tapCount += 1

        return when {
            tapCount >= requiredTaps -> {
                tapCount = 0
                EasterEggTapOutcome.Unlocked
            }
            requiredTaps - tapCount <= COUNTDOWN_THRESHOLD -> {
                EasterEggTapOutcome.Countdown(remaining = requiredTaps - tapCount)
            }
            else -> EasterEggTapOutcome.Silent(count = tapCount)
        }
    }

    fun reset() {
        tapCount = 0
        lastTapMs = 0L
    }

    companion object {
        const val DEFAULT_REQUIRED_TAPS = 7
        const val DEFAULT_RESET_WINDOW_MS = 2_500L
        private const val COUNTDOWN_THRESHOLD = 3
    }
}

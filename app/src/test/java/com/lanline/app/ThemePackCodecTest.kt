package com.lanline.app

import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.LanlineThemeColors
import com.lanline.app.domain.model.LanlineThemePack
import com.lanline.app.domain.model.ThemeChromeStyle
import com.lanline.app.domain.model.ThemeFontStyle
import com.lanline.app.domain.model.ThemePackCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePackCodecTest {

    @Test
    fun parseHexColor_handlesValidAndInvalidFormats() {
        assertEquals(0xFF008080L, ThemePackCodec.parseHexColor("#008080"))
        assertEquals(0xFF008080L, ThemePackCodec.parseHexColor("008080"))
        assertEquals(0x80112233L, ThemePackCodec.parseHexColor("#80112233"))
        assertNull(ThemePackCodec.parseHexColor("#12345"))
        assertNull(ThemePackCodec.parseHexColor("#GGGGGG"))
        assertNull(ThemePackCodec.parseHexColor(""))
        assertNull(ThemePackCodec.parseHexColor(null))
    }

    @Test
    fun decodeImported_stripsMarkdownFencesAndProseFromAiReplies() {
        val aiReply = """
            Here is your custom D&D dungeon theme for LANline!

            ```json
            {
              "name": "Dungeon Torch",
              "author": "Hermes",
              "isDark": true,
              "chromeStyle": "ORNATE_FRAME",
              "fontStyle": "SERIF",
              "cornerRadiusDp": 6,
              "colors": {
                "background": "#181411",
                "primary": "#D4AF37",
                "topBarStart": "#3B1814"
              }
            }
            ```

            Paste this into LANline to apply it!
        """.trimIndent()

        val result = ThemePackCodec.decodeImported(aiReply)
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        assertEquals("Dungeon Torch", pack.name)
        assertEquals(ThemeChromeStyle.ORNATE_FRAME, pack.chromeStyle)
        assertEquals(ThemeFontStyle.SERIF, pack.fontStyle)
        assertEquals(6, pack.cornerRadiusDp)
        assertFalse(pack.isBuiltIn)
    }

    @Test
    fun decodeImported_preventsSpoofingBuiltInIdsAndClampsCornerRadius() {
        val json = """
            {
              "id": "builtin-lanline-98",
              "name": "Spoof Theme",
              "cornerRadiusDp": 999,
              "colors": { "background": "#112233" }
            }
        """.trimIndent()
        val pack = ThemePackCodec.decodeImported(json).getOrThrow()
        assertFalse(pack.id.startsWith(BuiltInThemes.ID_PREFIX))
        assertEquals(28, pack.cornerRadiusDp)
    }

    @Test
    fun decodeImported_rejectsBlankNameOrMissingColors() {
        assertTrue(ThemePackCodec.decodeImported("""{"name": "", "colors": {"background": "#000000"}}""").isFailure)
        assertTrue(ThemePackCodec.decodeImported("""{"name": "No Colors", "colors": {}}""").isFailure)
        assertTrue(ThemePackCodec.decodeImported("not json at all").isFailure)
    }

    @Test
    fun resolveColors_derivesReadableFallbacksAndStatusBarContrast() {
        val minimal = LanlineThemePack(
            id = "custom-min",
            name = "Minimal",
            isDark = false,
            colors = LanlineThemeColors(
                background = "#FAF6EE",
                primary = "#6B3FA0",
            ),
        )
        val resolved = ThemePackCodec.resolveColors(minimal)
        assertEquals(0xFFFAF6EEL, resolved.background)
        assertEquals(0xFF6B3FA0L, resolved.primary)
        // Light top bar -> dark status icons (useLightStatusBarIcons = false)
        assertFalse(resolved.useLightStatusBarIcons)

        // Win98 has light silver body, but dark #000080 navy title bar -> needs light status icons!
        val win98Resolved = ThemePackCodec.resolveColors(BuiltInThemes.Lanline98)
        assertTrue(win98Resolved.useLightStatusBarIcons)
        assertEquals(0xFF008080L, win98Resolved.welcomeBackdrop)
        assertEquals(0xFFFFFFFFL, win98Resolved.chatCanvas)
        assertEquals(0xFF000000L, win98Resolved.codeBlockBackground)
    }

    @Test
    fun resolveColors_forcesOpaqueColorsAndCorrectsUnreadableContrast() {
        val unreadable = LanlineThemePack(
            id = "custom-low-contrast",
            name = "Invisible Theme",
            isDark = true,
            colors = LanlineThemeColors(
                background = "#00112233", // transparent 8-digit hex must become opaque
                chatCanvas = "#111111",
                onSurface = "#151515", // dark-on-dark unreadable text
                userBubble = "#F5F5F5",
                onUserBubble = "#EEEEEE", // light-on-light unreadable text
                primary = "#D9A84E",
                onPrimary = "#D8A74D", // same-color text on button
            ),
        )
        val resolved = ThemePackCodec.resolveColors(unreadable)

        // All resolved colors must be fully opaque (alpha == 0xFF)
        assertEquals(0xFF000000L, resolved.background and 0xFF000000L)
        assertEquals(0xFF112233L, resolved.background)

        // Unreadable foreground colors must be corrected to pass WCAG AA readability (>= 4.5:1)
        assertTrue(ThemePackCodec.contrastRatio(resolved.onSurface, resolved.chatCanvas) >= 4.5)
        assertTrue(ThemePackCodec.contrastRatio(resolved.onUserBubble, resolved.userBubble) >= 4.5)
        assertTrue(ThemePackCodec.contrastRatio(resolved.onPrimary, resolved.primary) >= 4.5)
    }

    @Test
    fun encodeAndDecodeStored_roundTripsBuiltInsCleanly() {
        listOf(BuiltInThemes.CastleKeep, BuiltInThemes.Lanline98).forEach { pack ->
            val encoded = ThemePackCodec.encode(pack)
            val decoded = ThemePackCodec.decodeStored(encoded, fallbackId = pack.id)
            assertEquals(pack, decoded)
        }
    }
}

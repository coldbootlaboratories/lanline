package com.lanline.app

import com.lanline.app.domain.billing.ThemeEntitlementPolicy
import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.LanlineThemeColors
import com.lanline.app.domain.model.LanlineThemePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeEntitlementPolicyTest {

    private val customSample = LanlineThemePack(
        id = "custom-tavern",
        name = "Candlelit Tavern",
        colors = LanlineThemeColors(
            background = "#18120E",
            primary = "#D49B42",
        ),
    )

    @Test
    fun systemDefaultIsAlwaysAllowed() {
        assertTrue(
            ThemeEntitlementPolicy.canActivateTheme(
                themeId = null,
                win98ThemeUnlocked = false,
                customThemesUnlocked = false,
            ),
        )
        assertTrue(
            ThemeEntitlementPolicy.canActivateTheme(
                themeId = "   ",
                win98ThemeUnlocked = false,
                customThemesUnlocked = false,
            ),
        )
        assertNull(
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = null,
                win98ThemeUnlocked = false,
                customThemesUnlocked = false,
                installedCustomThemes = listOf(customSample),
            ),
        )
    }

    @Test
    fun win98EasterEggRemainsFreeWhenCustomThemesLocked() {
        assertFalse(
            ThemeEntitlementPolicy.canActivateTheme(
                themeId = BuiltInThemes.ID_LANLINE_98,
                win98ThemeUnlocked = false,
                customThemesUnlocked = false,
            ),
        )
        assertNull(
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = BuiltInThemes.ID_LANLINE_98,
                win98ThemeUnlocked = false,
                customThemesUnlocked = false,
                installedCustomThemes = emptyList(),
            ),
        )

        assertTrue(
            ThemeEntitlementPolicy.canActivateTheme(
                themeId = BuiltInThemes.ID_LANLINE_98,
                win98ThemeUnlocked = true,
                customThemesUnlocked = false,
            ),
        )
        assertEquals(
            BuiltInThemes.Lanline98,
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = BuiltInThemes.ID_LANLINE_98,
                win98ThemeUnlocked = true,
                customThemesUnlocked = false,
                installedCustomThemes = emptyList(),
            ),
        )
    }

    @Test
    fun castleKeepAndCustomThemesRequireThemePackUnlock() {
        assertFalse(
            ThemeEntitlementPolicy.canActivateTheme(
                themeId = BuiltInThemes.ID_CASTLE_KEEP,
                win98ThemeUnlocked = true,
                customThemesUnlocked = false,
            ),
        )
        assertNull(
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = BuiltInThemes.ID_CASTLE_KEEP,
                win98ThemeUnlocked = true,
                customThemesUnlocked = false,
                installedCustomThemes = listOf(customSample),
            ),
        )
        assertNull(
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = customSample.id,
                win98ThemeUnlocked = true,
                customThemesUnlocked = false,
                installedCustomThemes = listOf(customSample),
            ),
        )

        assertTrue(
            ThemeEntitlementPolicy.canActivateTheme(
                themeId = BuiltInThemes.ID_CASTLE_KEEP,
                win98ThemeUnlocked = false,
                customThemesUnlocked = true,
            ),
        )
        assertEquals(
            BuiltInThemes.CastleKeep,
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = BuiltInThemes.ID_CASTLE_KEEP,
                win98ThemeUnlocked = false,
                customThemesUnlocked = true,
                installedCustomThemes = listOf(customSample),
            ),
        )
        assertEquals(
            customSample,
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = customSample.id,
                win98ThemeUnlocked = false,
                customThemesUnlocked = true,
                installedCustomThemes = listOf(customSample),
            ),
        )
    }

    @Test
    fun unknownCustomThemeFallsBackCleanlyToSystemDefault() {
        assertNull(
            ThemeEntitlementPolicy.resolveActiveTheme(
                themeId = "custom-missing",
                win98ThemeUnlocked = true,
                customThemesUnlocked = true,
                installedCustomThemes = listOf(customSample),
            ),
        )
    }
}

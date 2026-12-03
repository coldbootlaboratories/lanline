package com.lanline.app.domain.billing

import android.app.Activity
import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.LanlineThemePack
import kotlinx.coroutines.flow.StateFlow

const val THEME_PACK_PRODUCT_ID = "lanline_theme_pack"

enum class ThemePackDistribution {
    OSS,
    PLAY,
}

data class ThemePackEntitlementState(
    val distribution: ThemePackDistribution = ThemePackDistribution.OSS,
    val isUnlocked: Boolean = false,
    val isCheckingStore: Boolean = false,
    val isPurchasing: Boolean = false,
    val formattedPrice: String? = null,
    val storeReady: Boolean = false,
    val statusMessage: String? = null,
) {
    val displayPrice: String?
        get() = formattedPrice?.takeIf { it.isNotBlank() }

    val priceBadgeLabel: String
        get() = displayPrice?.let { "$it \u00B7 One-time" } ?: "One-time unlock"

    val unlockButtonLabel: String
        get() = displayPrice?.let { "Unlock \u2014 $it" } ?: "Unlock Theme Pack"
}

/**
 * Pluggable entitlement boundary for LANline's Custom Themes.
 *
 * - The `oss` (GitHub) flavor supplies a zero-SDK implementation with all themes, Castle Keep,
 *   Theme Studio, and AI Theme Generator unlocked out of the box.
 * - The `play` (Google Play) flavor wraps Google Play Billing for the optional one-time
 *   `lanline_theme_pack` supporter product.
 *
 * The hidden 7-tap LANline 98 Easter Egg is always free in every flavor.
 */
interface ThemePackEntitlementManager {
    val state: StateFlow<ThemePackEntitlementState>

    fun refreshEntitlement()

    fun launchPurchase(activity: Activity)

    fun restorePurchases()

    fun clearStatusMessage()
}

/**
 * Pure policy rules governing which themes can be activated in a given entitlement state.
 */
object ThemeEntitlementPolicy {

    fun canActivateTheme(
        themeId: String?,
        win98ThemeUnlocked: Boolean,
        customThemesUnlocked: Boolean,
    ): Boolean {
        val cleanId = themeId?.trim().orEmpty()
        if (cleanId.isEmpty()) return true
        if (cleanId == BuiltInThemes.ID_LANLINE_98) return win98ThemeUnlocked
        return customThemesUnlocked
    }

    fun resolveActiveTheme(
        themeId: String?,
        win98ThemeUnlocked: Boolean,
        customThemesUnlocked: Boolean,
        installedCustomThemes: List<LanlineThemePack>,
    ): LanlineThemePack? {
        val cleanId = themeId?.trim().orEmpty()
        if (cleanId.isEmpty()) return null
        if (!canActivateTheme(cleanId, win98ThemeUnlocked, customThemesUnlocked)) {
            return null
        }
        if (cleanId == BuiltInThemes.ID_LANLINE_98) {
            return BuiltInThemes.Lanline98
        }
        return BuiltInThemes.findById(cleanId)
            ?: installedCustomThemes.firstOrNull { it.id == cleanId }
    }
}

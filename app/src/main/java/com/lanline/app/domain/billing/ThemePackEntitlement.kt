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
    val isDiyUnlocked: Boolean = false,
    val isCheckingStore: Boolean = false,
    val isPurchasing: Boolean = false,
    val formattedPrice: String? = null,
    val storeReady: Boolean = false,
    val statusMessage: String? = null,
) {
    val displayPrice: String
        get() = formattedPrice?.takeIf { it.isNotBlank() } ?: "\$2.99"
}

/**
 * Pluggable entitlement boundary for LANline's optional Custom Theme Pack.
 *
 * - The `oss` (GitHub) flavor supplies a zero-SDK implementation controlled solely by the
 *   honor-system Gradle flag `-PunlockThemes=true`.
 * - The `play` (Google Play) flavor wraps Google Play Billing for the one-time
 *   `lanline_theme_pack` non-consumable product.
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

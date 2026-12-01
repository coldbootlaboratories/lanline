package com.lanline.app.data.billing

import android.app.Activity
import android.content.Context
import com.lanline.app.BuildConfig
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.domain.billing.ThemePackDistribution
import com.lanline.app.domain.billing.ThemePackEntitlementManager
import com.lanline.app.domain.billing.ThemePackEntitlementState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Open-source (`oss`) flavor provider with zero Google Play SDK dependencies.
 *
 * Want to compile Custom Themes from source? Run:
 * `./gradlew assembleOssRelease -PunlockThemes=true`
 */
object ThemePackEntitlementProvider {
    fun create(
        context: Context,
        userPrefsStore: UserPrefsStore,
    ): ThemePackEntitlementManager = OssThemePackEntitlementManager(
        diyUnlocked = BuildConfig.DIY_THEMES_UNLOCKED,
    )
}

class OssThemePackEntitlementManager(
    diyUnlocked: Boolean,
) : ThemePackEntitlementManager {

    private val _state = MutableStateFlow(
        ThemePackEntitlementState(
            distribution = ThemePackDistribution.OSS,
            isUnlocked = diyUnlocked,
            isDiyUnlocked = diyUnlocked,
            storeReady = false,
        ),
    )
    override val state: StateFlow<ThemePackEntitlementState> = _state.asStateFlow()

    override fun refreshEntitlement() = Unit

    override fun launchPurchase(activity: Activity) = Unit

    override fun restorePurchases() = Unit

    override fun clearStatusMessage() = Unit
}

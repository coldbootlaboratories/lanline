package com.lanline.app

import com.lanline.app.data.billing.OssThemePackEntitlementManager
import com.lanline.app.domain.billing.ThemePackDistribution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OssThemeEntitlementTest {

    @Test
    fun ossBuildUnlocksCustomThemesOutOfTheBoxWithNoStoreDependency() {
        val state = OssThemePackEntitlementManager().state.value
        assertEquals(ThemePackDistribution.OSS, state.distribution)
        assertTrue(state.isUnlocked)
        assertFalse(state.storeReady)
    }
}

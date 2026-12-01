package com.lanline.app.data.repository

import com.lanline.app.data.local.CustomThemeDao
import com.lanline.app.data.local.CustomThemeEntity
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.domain.billing.ThemeEntitlementPolicy
import com.lanline.app.domain.billing.ThemePackEntitlementManager
import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.LanlineThemePack
import com.lanline.app.domain.model.ThemePackCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

class ThemeRepository(
    private val customThemeDao: CustomThemeDao,
    private val userPrefsStore: UserPrefsStore,
    private val entitlementManager: ThemePackEntitlementManager,
) {
    val customThemes: Flow<List<LanlineThemePack>> = customThemeDao.observeAll().map { entities ->
        entities.mapNotNull { entity ->
            ThemePackCodec.decodeStored(entity.themeJson, fallbackId = entity.id)
        }
    }

    val activeThemePack: Flow<LanlineThemePack?> = combine(
        customThemes,
        userPrefsStore.preferences,
        entitlementManager.state,
    ) { installed, prefs, entitlement ->
        ThemeEntitlementPolicy.resolveActiveTheme(
            themeId = prefs.activeThemeId,
            win98ThemeUnlocked = prefs.win98ThemeUnlocked,
            customThemesUnlocked = entitlement.isUnlocked,
            installedCustomThemes = installed,
        )
    }

    suspend fun selectTheme(themeId: String?) {
        val cleanId = themeId?.takeIf { it.isNotBlank() }
        val prefs = userPrefsStore.preferences.first()
        val allowed = ThemeEntitlementPolicy.canActivateTheme(
            themeId = cleanId,
            win98ThemeUnlocked = prefs.win98ThemeUnlocked,
            customThemesUnlocked = entitlementManager.state.value.isUnlocked,
        )
        if (!allowed) return
        userPrefsStore.setActiveThemeId(cleanId)
    }

    suspend fun unlockAndActivateWin98() {
        userPrefsStore.setWin98ThemeUnlocked(true)
        userPrefsStore.setActiveThemeId(BuiltInThemes.ID_LANLINE_98)
    }

    suspend fun importThemeJson(
        rawJson: String,
        activate: Boolean = true,
    ): Result<LanlineThemePack> {
        if (!entitlementManager.state.value.isUnlocked) {
            return Result.failure(IllegalStateException("Unlock the Supporter Theme Pack to install custom themes."))
        }
        val decoded = ThemePackCodec.decodeImported(rawJson)
        val pack = decoded.getOrElse { return Result.failure(it) }
        val saved = saveCustomTheme(pack, activate = activate)
        return Result.success(saved)
    }

    suspend fun saveCustomTheme(
        pack: LanlineThemePack,
        activate: Boolean = true,
    ): LanlineThemePack {
        val safeId = pack.id.trim().takeIf {
            it.isNotEmpty() && !it.startsWith(BuiltInThemes.ID_PREFIX)
        } ?: "custom-${UUID.randomUUID()}"
        val normalized = pack.copy(id = safeId).normalized(assignIdIfBlank = true)
        val now = System.currentTimeMillis()
        val existing = customThemeDao.getById(normalized.id)
        val entity = CustomThemeEntity(
            id = normalized.id,
            name = normalized.name,
            author = normalized.author,
            description = normalized.description,
            themeJson = ThemePackCodec.encode(normalized),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        customThemeDao.upsert(entity)
        if (activate && entitlementManager.state.value.isUnlocked) {
            userPrefsStore.setActiveThemeId(normalized.id)
        }
        return normalized
    }

    suspend fun duplicateThemeAsCustom(
        source: LanlineThemePack,
        activate: Boolean = false,
    ): LanlineThemePack {
        val copyName = "${source.name.take(38).trimEnd()} Copy"
        val copyPack = source.copy(
            id = "custom-${UUID.randomUUID()}",
            name = copyName,
            author = source.author.ifBlank { "Custom" },
        )
        return saveCustomTheme(copyPack, activate = activate)
    }

    suspend fun deleteCustomTheme(themeId: String) {
        customThemeDao.deleteById(themeId)
        val prefs = userPrefsStore.preferences.first()
        if (prefs.activeThemeId == themeId) {
            userPrefsStore.setActiveThemeId(null)
        }
    }
}

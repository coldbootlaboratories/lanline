package com.lanline.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lanline_user_prefs",
)

data class UserPreferences(
    val lastNodeId: String? = null,
    val lastModelName: String? = null,
    val useDynamicColor: Boolean = false,
    val tailscaleEnabled: Boolean = false,
    val tailscaleSignedIn: Boolean = false,
    val tailscaleHostname: String = DEFAULT_TAILSCALE_HOSTNAME,
    val notifyOnBackgroundComplete: Boolean = true,
    val hasPromptedNotifications: Boolean = false,
    val hasSeededPromptShortcuts: Boolean = false,
    val activeThemeId: String? = null,
    val win98ThemeUnlocked: Boolean = false,
    val themePackPurchased: Boolean = false,
    val streamReadTimeoutSeconds: Int = DEFAULT_STREAM_READ_TIMEOUT_SECONDS,
    val preferDirectWifiOverTailscale: Boolean = false,
    val assistantStartsHandsFreeVoice: Boolean = true,
) {
    companion object {
        const val DEFAULT_TAILSCALE_HOSTNAME = "lanline-android"
        const val DEFAULT_STREAM_READ_TIMEOUT_SECONDS = 300
        val STREAM_TIMEOUT_PRESETS_SECONDS: List<Int> = listOf(120, 300, 600, 0)

        fun formatStreamTimeoutLabel(seconds: Int): String = when {
            seconds <= 0 -> "No limit"
            seconds % 60 == 0 -> "${seconds / 60} min"
            else -> "${seconds}s"
        }
    }
}

class UserPrefsStore(context: Context) {

    private val dataStore = context.applicationContext.userPrefsDataStore

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            lastNodeId = prefs[KEY_LAST_NODE_ID],
            lastModelName = prefs[KEY_LAST_MODEL_NAME],
            useDynamicColor = prefs[KEY_USE_DYNAMIC_COLOR] ?: false,
            tailscaleEnabled = prefs[KEY_TAILSCALE_ENABLED] ?: false,
            tailscaleSignedIn = prefs[KEY_TAILSCALE_SIGNED_IN] ?: false,
            tailscaleHostname = prefs[KEY_TAILSCALE_HOSTNAME]
                ?.takeIf { it.isNotBlank() }
                ?: UserPreferences.DEFAULT_TAILSCALE_HOSTNAME,
            notifyOnBackgroundComplete = prefs[KEY_NOTIFY_ON_BACKGROUND_COMPLETE] ?: true,
            hasPromptedNotifications = prefs[KEY_HAS_PROMPTED_NOTIFICATIONS] ?: false,
            hasSeededPromptShortcuts = prefs[KEY_HAS_SEEDED_PROMPT_SHORTCUTS] ?: false,
            activeThemeId = prefs[KEY_ACTIVE_THEME_ID]?.takeIf { it.isNotBlank() },
            win98ThemeUnlocked = prefs[KEY_WIN98_THEME_UNLOCKED] ?: false,
            themePackPurchased = prefs[KEY_THEME_PACK_PURCHASED] ?: false,
            streamReadTimeoutSeconds = (prefs[KEY_STREAM_READ_TIMEOUT_SECONDS]
                ?: UserPreferences.DEFAULT_STREAM_READ_TIMEOUT_SECONDS).coerceAtLeast(0),
            preferDirectWifiOverTailscale = prefs[KEY_PREFER_DIRECT_WIFI_OVER_TAILSCALE] ?: false,
            assistantStartsHandsFreeVoice = prefs[KEY_ASSISTANT_STARTS_HANDS_FREE_VOICE] ?: true,
        )
    }

    suspend fun setLastSelection(nodeId: String?, modelName: String?) {
        dataStore.edit { prefs ->
            if (nodeId.isNullOrBlank()) {
                prefs.remove(KEY_LAST_NODE_ID)
            } else {
                prefs[KEY_LAST_NODE_ID] = nodeId
            }
            if (modelName.isNullOrBlank()) {
                prefs.remove(KEY_LAST_MODEL_NAME)
            } else {
                prefs[KEY_LAST_MODEL_NAME] = modelName
            }
        }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_USE_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setTailscaleEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_TAILSCALE_ENABLED] = enabled
        }
    }

    suspend fun setTailscaleSignedIn(signedIn: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_TAILSCALE_SIGNED_IN] = signedIn
        }
    }

    suspend fun setTailscaleHostname(hostname: String) {
        val clean = hostname.trim().ifEmpty { UserPreferences.DEFAULT_TAILSCALE_HOSTNAME }
        dataStore.edit { prefs ->
            prefs[KEY_TAILSCALE_HOSTNAME] = clean
        }
    }

    suspend fun setNotifyOnBackgroundComplete(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_NOTIFY_ON_BACKGROUND_COMPLETE] = enabled
        }
    }

    suspend fun setHasPromptedNotifications(prompted: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_PROMPTED_NOTIFICATIONS] = prompted
        }
    }

    suspend fun setHasSeededPromptShortcuts(seeded: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_SEEDED_PROMPT_SHORTCUTS] = seeded
        }
    }

    suspend fun setActiveThemeId(themeId: String?) {
        dataStore.edit { prefs ->
            val clean = themeId?.trim().orEmpty()
            if (clean.isEmpty()) {
                prefs.remove(KEY_ACTIVE_THEME_ID)
            } else {
                prefs[KEY_ACTIVE_THEME_ID] = clean
            }
        }
    }

    suspend fun setWin98ThemeUnlocked(unlocked: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_WIN98_THEME_UNLOCKED] = unlocked
        }
    }

    suspend fun setThemePackPurchased(purchased: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_PACK_PURCHASED] = purchased
        }
    }

    suspend fun setStreamReadTimeoutSeconds(seconds: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_STREAM_READ_TIMEOUT_SECONDS] = seconds.coerceAtLeast(0)
        }
    }

    suspend fun setPreferDirectWifiOverTailscale(preferWifi: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_PREFER_DIRECT_WIFI_OVER_TAILSCALE] = preferWifi
        }
    }

    suspend fun setAssistantStartsHandsFreeVoice(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ASSISTANT_STARTS_HANDS_FREE_VOICE] = enabled
        }
    }

    companion object {
        private val KEY_LAST_NODE_ID = stringPreferencesKey("last_node_id")
        private val KEY_LAST_MODEL_NAME = stringPreferencesKey("last_model_name")
        private val KEY_USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        private val KEY_TAILSCALE_ENABLED = booleanPreferencesKey("tailscale_enabled")
        private val KEY_TAILSCALE_SIGNED_IN = booleanPreferencesKey("tailscale_signed_in")
        private val KEY_TAILSCALE_HOSTNAME = stringPreferencesKey("tailscale_hostname")
        private val KEY_NOTIFY_ON_BACKGROUND_COMPLETE = booleanPreferencesKey("notify_on_background_complete")
        private val KEY_HAS_PROMPTED_NOTIFICATIONS = booleanPreferencesKey("has_prompted_notifications")
        private val KEY_HAS_SEEDED_PROMPT_SHORTCUTS = booleanPreferencesKey("has_seeded_prompt_shortcuts")
        private val KEY_ACTIVE_THEME_ID = stringPreferencesKey("active_theme_id")
        private val KEY_WIN98_THEME_UNLOCKED = booleanPreferencesKey("win98_theme_unlocked")
        private val KEY_THEME_PACK_PURCHASED = booleanPreferencesKey("theme_pack_purchased")
        private val KEY_STREAM_READ_TIMEOUT_SECONDS = intPreferencesKey("stream_read_timeout_seconds")
        private val KEY_PREFER_DIRECT_WIFI_OVER_TAILSCALE =
            booleanPreferencesKey("prefer_direct_wifi_over_tailscale")
        private val KEY_ASSISTANT_STARTS_HANDS_FREE_VOICE =
            booleanPreferencesKey("assistant_starts_hands_free_voice")
    }
}

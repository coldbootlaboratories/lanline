package com.lanline.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lanline.app.data.local.UserPreferences
import com.lanline.app.domain.model.ThemePackCodec
import com.lanline.app.domain.util.IncomingShareParser
import com.lanline.app.domain.util.IncomingSharePayload
import com.lanline.app.service.ReplyNotificationHelper
import com.lanline.app.ui.navigation.AppNavHost
import com.lanline.app.ui.theme.LanlineTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

data class OpenSessionRequest(
    val eventId: String = UUID.randomUUID().toString(),
    val sessionId: String,
)

data class AssistLaunchRequest(
    val eventId: String = UUID.randomUUID().toString(),
)

class MainActivity : ComponentActivity() {

    private val incomingShareFlow = MutableStateFlow<IncomingSharePayload?>(null)
    private val openSessionFlow = MutableStateFlow<OpenSessionRequest?>(null)
    private val assistLaunchFlow = MutableStateFlow<AssistLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            captureIncomingIntent(intent)
        }

        val container = (application as LanlineApp).container

        setContent {
            val prefs by container.userPrefsStore.preferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val activeThemePack by container.themeRepository.activeThemePack.collectAsStateWithLifecycle(
                initialValue = null,
            )
            val incomingShare by incomingShareFlow.collectAsStateWithLifecycle()
            val openSessionRequest by openSessionFlow.collectAsStateWithLifecycle()
            val assistLaunchRequest by assistLaunchFlow.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()

            val lightStatusBarIcons = activeThemePack?.let { pack ->
                ThemePackCodec.resolveColors(pack).useLightStatusBarIcons
            } ?: systemDark
            val lightNavBarIcons = activeThemePack?.isDark ?: systemDark

            LaunchedEffect(lightStatusBarIcons, lightNavBarIcons) {
                enableEdgeToEdge(
                    statusBarStyle = if (lightStatusBarIcons) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (lightNavBarIcons) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
            }

            LanlineTheme(
                darkTheme = systemDark,
                dynamicColor = prefs.useDynamicColor,
                themePack = activeThemePack,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppNavHost(
                        container = container,
                        incomingShare = incomingShare,
                        onConsumeIncomingShare = { handledId ->
                            if (incomingShareFlow.value?.id == handledId) {
                                incomingShareFlow.value = null
                            }
                        },
                        openSessionRequest = openSessionRequest,
                        onConsumeOpenSessionRequest = { handledEventId ->
                            if (openSessionFlow.value?.eventId == handledEventId) {
                                openSessionFlow.value = null
                            }
                        },
                        assistLaunchRequest = assistLaunchRequest,
                        onConsumeAssistLaunchRequest = { handledEventId ->
                            if (assistLaunchFlow.value?.eventId == handledEventId) {
                                assistLaunchFlow.value = null
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val sessionId = intent.getStringExtra(ReplyNotificationHelper.EXTRA_OPEN_SESSION_ID)
            ?.takeIf { it.isNotBlank() }
        if (sessionId != null) {
            openSessionFlow.value = OpenSessionRequest(sessionId = sessionId)
        }
        if (intent.action == Intent.ACTION_ASSIST) {
            assistLaunchFlow.value = AssistLaunchRequest()
        }
        val parsedShare = IncomingShareParser.parseIntent(intent)
        if (parsedShare != null) {
            incomingShareFlow.value = parsedShare
        }
    }
}

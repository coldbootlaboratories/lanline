package com.lanline.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lanline.app.LanlineApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Short-lived Android Foreground Service (`dataSync`) that stays alive ONLY while a reply
 * is actively streaming from LM Studio or Hermes Agent, preventing Android from freezing
 * sockets when the user locks the screen or switches apps.
 */
class ReplyStreamService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as? LanlineApp)?.container
        if (container == null) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        if (intent?.action == ReplyNotificationHelper.ACTION_STOP_STREAM) {
            container.chatStreamCoordinator.stopAllStreams()
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val activeList = container.chatStreamCoordinator.activeStreams.value.values.toList()
        val primary = activeList.lastOrNull()
        val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID) ?: primary?.sessionId
        val sessionTitle = intent?.getStringExtra(EXTRA_SESSION_TITLE)
            ?: primary?.sessionTitle
            ?: "LANline"
        val nodeName = intent?.getStringExtra(EXTRA_NODE_NAME)
            ?: primary?.nodeName
            ?: "Server"

        val notification = container.replyNotificationHelper.buildOngoingNotification(
            sessionId = if (activeList.size > 1) null else sessionId,
            sessionTitle = sessionTitle,
            nodeName = nodeName,
            workingLabel = primary?.workingLabel,
            contentChars = primary?.content?.length ?: 0,
            activeStreamCount = activeList.size.coerceAtLeast(1),
            activeNodeNames = activeList.map { it.nodeName },
        )

        val foregroundStarted = runCatching {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                ReplyNotificationHelper.NOTIFICATION_ID_STREAMING,
                notification,
                fgType,
            )
        }.isSuccess

        if (!foregroundStarted) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        if (!container.chatStreamCoordinator.isStreamRunning.value) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        startMonitoringActiveStream(container)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ graceful FGS timeout handler: release foreground lock cleanly.
        stopSelfSafely()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun startMonitoringActiveStream(container: com.lanline.app.AppContainer) {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            container.chatStreamCoordinator.isStreamRunning.collect { running ->
                if (!running) {
                    stopSelfSafely()
                }
            }
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            val existing = wakeLock
            if (existing?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                acquire(MAX_WAKE_LOCK_MS)
            }
            wakeLock = lock
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            val lock = wakeLock
            wakeLock = null
            if (lock?.isHeld == true) {
                lock.release()
            }
        }
    }

    private fun stopSelfSafely() {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    companion object {
        private const val EXTRA_SESSION_ID = "extra_session_id"
        private const val EXTRA_SESSION_TITLE = "extra_session_title"
        private const val EXTRA_NODE_NAME = "extra_node_name"
        private const val WAKE_LOCK_TAG = "LANline:ReplyStreamWakeLock"
        private const val MAX_WAKE_LOCK_MS = 15L * 60L * 1000L // 15-minute hard safety cap

        fun start(
            context: Context,
            sessionId: String,
            sessionTitle: String,
            nodeName: String,
        ) {
            runCatching {
                val intent = Intent(context, ReplyStreamService::class.java).apply {
                    putExtra(EXTRA_SESSION_ID, sessionId)
                    putExtra(EXTRA_SESSION_TITLE, sessionTitle)
                    putExtra(EXTRA_NODE_NAME, nodeName)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ReplyStreamService::class.java))
            }
        }
    }
}

package com.lanline.app

import android.app.Application
import com.lanline.app.data.billing.ThemePackEntitlementProvider
import com.lanline.app.data.local.ApiKeyStore
import com.lanline.app.data.local.AppDatabase
import com.lanline.app.data.local.AttachmentStorageManager
import com.lanline.app.data.local.LocalBackupManager
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.data.network.AndroidLanReachabilityChecker
import com.lanline.app.data.network.DirectLanTransportClient
import com.lanline.app.data.network.HybridTransportClient
import com.lanline.app.data.network.LanReachabilityChecker
import com.lanline.app.data.network.NodeWakeManager
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.network.TailscaleManager
import com.lanline.app.data.network.TailscaleTsnetTransportClient
import com.lanline.app.data.network.TransportClient
import com.lanline.app.data.repository.ChatRepository
import com.lanline.app.data.repository.ChatStreamCoordinator
import com.lanline.app.data.repository.NodeHealthMonitor
import com.lanline.app.data.repository.NodeRepository
import com.lanline.app.data.repository.PromptShortcutRepository
import com.lanline.app.data.repository.ThemeRepository
import com.lanline.app.domain.billing.ThemePackEntitlementManager
import com.lanline.app.service.AppForegroundTracker
import com.lanline.app.service.ReplyNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Lightweight application dependency container for LANline.
 *
 * Milestone 2 plugs [HybridTransportClient] (Direct LAN + embedded Go `tsnet`) into the
 * exact same [TransportClient] seam designed in Milestone 1.
 */
class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.create(application)
    val apiKeyStore: ApiKeyStore = ApiKeyStore(application)
    val userPrefsStore: UserPrefsStore = UserPrefsStore(application)
    val attachmentStorage: AttachmentStorageManager = AttachmentStorageManager(application)
    val foregroundTracker: AppForegroundTracker = AppForegroundTracker()
    val replyNotificationHelper: ReplyNotificationHelper = ReplyNotificationHelper(application)

    val tailscaleManager: TailscaleManager = TailscaleManager(
        context = application,
        userPrefsStore = userPrefsStore,
    )

    private val lanReachabilityChecker: LanReachabilityChecker =
        AndroidLanReachabilityChecker(application)

    private val directLanTransport: TransportClient = DirectLanTransportClient()
    private val tailscaleTransport: TransportClient = TailscaleTsnetTransportClient(
        proxyProvider = tailscaleManager,
    )

    val transportClient: TransportClient = HybridTransportClient(
        directLanTransport = directLanTransport,
        tailscaleTransport = tailscaleTransport,
        lanReachabilityChecker = lanReachabilityChecker,
        isTailscaleConnected = { tailscaleManager.isConnectedNow },
        preferDirectWifiOverTailscale = {
            runCatching { userPrefsStore.preferences.first().preferDirectWifiOverTailscale }
                .getOrDefault(false)
        },
    )

    val openAiApiClient: OpenAiApiClient = OpenAiApiClient(transportClient)

    val nodeRepository: NodeRepository = NodeRepository(
        serverNodeDao = database.serverNodeDao(),
        apiKeyStore = apiKeyStore,
        apiClient = openAiApiClient,
    )

    val chatRepository: ChatRepository = ChatRepository(
        database = database,
        chatSessionDao = database.chatSessionDao(),
        chatMessageDao = database.chatMessageDao(),
        chatFolderDao = database.chatFolderDao(),
        apiClient = openAiApiClient,
        attachmentStorage = attachmentStorage,
    )

    val promptShortcutRepository: PromptShortcutRepository = PromptShortcutRepository(
        promptShortcutDao = database.promptShortcutDao(),
        userPrefsStore = userPrefsStore,
    )

    val themePackEntitlementManager: ThemePackEntitlementManager =
        ThemePackEntitlementProvider.create(
            context = application,
            userPrefsStore = userPrefsStore,
        )

    val themeRepository: ThemeRepository = ThemeRepository(
        customThemeDao = database.customThemeDao(),
        userPrefsStore = userPrefsStore,
        entitlementManager = themePackEntitlementManager,
    )

    val chatStreamCoordinator: ChatStreamCoordinator = ChatStreamCoordinator(
        context = application,
        chatRepository = chatRepository,
        nodeRepository = nodeRepository,
        userPrefsStore = userPrefsStore,
        tailscaleManager = tailscaleManager,
        foregroundTracker = foregroundTracker,
        notificationHelper = replyNotificationHelper,
    )

    val nodeHealthMonitor: NodeHealthMonitor = NodeHealthMonitor(
        nodesFlow = nodeRepository.nodes,
        isInForeground = foregroundTracker.isInForeground,
        isStreamRunning = chatStreamCoordinator.isStreamRunning,
        tailscaleState = tailscaleManager.state,
        networkChangeCount = lanReachabilityChecker.networkChangeCount,
        pingNode = nodeRepository::pingNode,
        hasActiveNetwork = lanReachabilityChecker::hasActiveNetwork,
        onTransientTailscaleTimeout = tailscaleManager::nudgeNetworkIfConnected,
    ).also { monitor ->
        nodeRepository.attachHealthMonitor(monitor)
        chatStreamCoordinator.attachHealthMonitor(monitor)
    }

    val nodeWakeManager: NodeWakeManager = NodeWakeManager(
        transportClient = transportClient,
        lanReachabilityChecker = lanReachabilityChecker,
        nodeRepository = nodeRepository,
        nodeHealthMonitor = nodeHealthMonitor,
    )

    val localBackupManager: LocalBackupManager = LocalBackupManager(
        context = application,
        database = database,
        userPrefsStore = userPrefsStore,
        attachmentStorage = attachmentStorage,
    )
}

class LanlineApp : Application() {
    lateinit var container: AppContainer
        private set

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        registerActivityLifecycleCallbacks(container.foregroundTracker)
        container.nodeHealthMonitor.start()
        container.replyNotificationHelper.ensureChannels()
        container.tailscaleManager.autoStartIfEnabled()
        container.themePackEntitlementManager.refreshEntitlement()
        startupScope.launch {
            runCatching { container.chatRepository.recoverInterruptedStreams() }
            runCatching { container.promptShortcutRepository.seedDefaultsIfNeeded() }
        }
    }
}

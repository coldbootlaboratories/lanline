package com.lanline.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.lanline.app.AppContainer
import com.lanline.app.AssistLaunchRequest
import com.lanline.app.OpenSessionRequest
import com.lanline.app.domain.util.IncomingSharePayload
import com.lanline.app.ui.chat.ChatScreen
import com.lanline.app.ui.chat.ChatViewModel
import com.lanline.app.ui.nodes.NodesScreen
import com.lanline.app.ui.nodes.NodesViewModel

object Routes {
    const val CHAT = "chat"
    const val NODES = "nodes"
}

@Composable
fun AppNavHost(
    container: AppContainer,
    incomingShare: IncomingSharePayload? = null,
    onConsumeIncomingShare: (String) -> Unit = {},
    openSessionRequest: OpenSessionRequest? = null,
    onConsumeOpenSessionRequest: (String) -> Unit = {},
    assistLaunchRequest: AssistLaunchRequest? = null,
    onConsumeAssistLaunchRequest: (String) -> Unit = {},
) {
    val navController = rememberNavController()

    LaunchedEffect(incomingShare?.id, openSessionRequest?.eventId, assistLaunchRequest?.eventId) {
        if ((incomingShare != null || openSessionRequest != null || assistLaunchRequest != null) &&
            navController.currentDestination?.route != Routes.CHAT
        ) {
            navController.popBackStack(Routes.CHAT, inclusive = false)
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.CHAT,
    ) {
        composable(Routes.CHAT) {
            val chatViewModel: ChatViewModel = viewModel(
                factory = ChatViewModel.factory(
                    chatRepository = container.chatRepository,
                    nodeRepository = container.nodeRepository,
                    nodeHealthMonitor = container.nodeHealthMonitor,
                    nodeWakeManager = container.nodeWakeManager,
                    promptShortcutRepository = container.promptShortcutRepository,
                    themeRepository = container.themeRepository,
                    themePackEntitlementManager = container.themePackEntitlementManager,
                    userPrefsStore = container.userPrefsStore,
                    attachmentStorage = container.attachmentStorage,
                    streamCoordinator = container.chatStreamCoordinator,
                ),
            )
            ChatScreen(
                viewModel = chatViewModel,
                incomingShare = incomingShare,
                onConsumeIncomingShare = onConsumeIncomingShare,
                openSessionRequest = openSessionRequest,
                onConsumeOpenSessionRequest = onConsumeOpenSessionRequest,
                assistLaunchRequest = assistLaunchRequest,
                onConsumeAssistLaunchRequest = onConsumeAssistLaunchRequest,
                onNavigateToNodes = {
                    navController.navigate(Routes.NODES) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(Routes.NODES) {
            val nodesViewModel: NodesViewModel = viewModel(
                factory = NodesViewModel.factory(
                    nodeRepository = container.nodeRepository,
                    nodeHealthMonitor = container.nodeHealthMonitor,
                    nodeWakeManager = container.nodeWakeManager,
                    userPrefsStore = container.userPrefsStore,
                    tailscaleManager = container.tailscaleManager,
                    localBackupManager = container.localBackupManager,
                ),
            )
            NodesScreen(
                viewModel = nodesViewModel,
                onNavigateBack = {
                    navController.popBackStack()
                },
            )
        }
    }
}

package com.lanline.app.ui.nodes

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lanline.app.data.local.BackupPreviewSummary
import com.lanline.app.data.local.BackupRestoreMode
import com.lanline.app.data.local.UserPreferences
import com.lanline.app.data.network.NodeWakeProgress
import com.lanline.app.data.network.WakePhase
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeReachability
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.TailscaleState
import com.lanline.app.domain.util.TailscaleAddressDetector
import com.lanline.app.domain.util.UrlNormalizer
import com.lanline.app.ui.theme.LocalLanlineThemeStyle
import com.lanline.app.ui.theme.LanlineTheme
import com.lanline.app.ui.theme.NodeStatusDot
import com.lanline.app.ui.theme.Win98ButtonFace
import com.lanline.app.ui.theme.Win98SquareIconButton
import com.lanline.app.ui.theme.nodeStatusShortLabel
import com.lanline.app.ui.theme.topBarBrush
import com.lanline.app.ui.theme.win98Bevel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun NodesScreen(
    viewModel: NodesViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var isDefaultAssistant by remember { mutableStateOf(checkIsDefaultAssistant(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultAssistant = checkIsDefaultAssistant(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val assistantRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        isDefaultAssistant = checkIsDefaultAssistant(context)
    }

    fun openAssistantSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            ) {
                val roleIntent = runCatching {
                    roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                }.getOrNull()
                if (roleIntent != null && runCatching { assistantRoleLauncher.launch(roleIntent) }.isSuccess) {
                    return
                }
            }
        }
        val voiceSettings = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedVoice = runCatching { context.startActivity(voiceSettings) }.isSuccess
        if (!launchedVoice) {
            val defaultApps = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(defaultApps) }
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(uri)
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.inspectBackupForRestore(uri)
        }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshNodeHealthIfStale()
    }

    LaunchedEffect(uiState.pendingBrowserAuthUrl) {
        val authUrl = uiState.pendingBrowserAuthUrl ?: return@LaunchedEffect
        openExternalUrl(authUrl)
        viewModel.consumePendingAuthUrl()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissSnackbar()
    }

    NodesScreenContent(
        uiState = uiState,
        isDefaultAssistant = isDefaultAssistant,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onAddNode = viewModel::openAddNodeDialog,
        onEditNode = viewModel::openEditNodeDialog,
        onTestNode = viewModel::testSavedNode,
        onWakeNode = viewModel::wakeNode,
        onCancelWakeNode = viewModel::cancelWakeNode,
        onDismissWakeStatus = viewModel::dismissWakeStatus,
        onDeleteNode = viewModel::deleteNode,
        onConnectTailscale = viewModel::connectTailscale,
        onDisconnectTailscale = viewModel::disconnectTailscale,
        onLogoutTailscale = viewModel::logoutTailscale,
        onOpenAuthUrl = ::openExternalUrl,
        onCreateBackup = {
            createBackupLauncher.launch(viewModel.suggestBackupFilename())
        },
        onRestoreBackup = {
            restoreBackupLauncher.launch(
                arrayOf("application/zip", "application/json", "application/octet-stream", "*/*"),
            )
        },
        onConfirmRestore = viewModel::confirmRestore,
        onDismissRestore = viewModel::dismissRestoreDialog,
        onUpdateStreamTimeout = viewModel::updateStreamReadTimeoutSeconds,
        onUpdatePreferDirectWifi = viewModel::updatePreferDirectWifiOverTailscale,
        onOpenDefaultAssistantSettings = ::openAssistantSettings,
        onUpdateAssistantStartsHandsFreeVoice = viewModel::updateAssistantStartsHandsFreeVoice,
    )

    uiState.editor?.let { editorState ->
        NodeEditorDialog(
            state = editorState,
            isTailscaleConnected = uiState.tailscaleState is TailscaleState.Connected,
            tailscalePeers = uiState.tailscalePeers,
            isLoadingPeers = uiState.isLoadingPeers,
            peersError = uiState.peersError,
            onNameChange = viewModel::onNameChanged,
            onTailscaleUrlChange = viewModel::onTailscaleUrlChanged,
            onLocalWifiUrlChange = viewModel::onLocalWifiUrlChanged,
            onRoutingModeChange = viewModel::onRoutingModeChanged,
            onApiKeyChange = viewModel::onApiKeyChanged,
            onToggleClearExistingApiKey = viewModel::onToggleClearExistingApiKey,
            onDefaultSystemPromptChange = viewModel::onDefaultSystemPromptChanged,
            onToggleDefaultTemperature = viewModel::onToggleDefaultTemperature,
            onDefaultTemperatureChange = viewModel::onDefaultTemperatureChanged,
            onDefaultMaxTokensChange = viewModel::onDefaultMaxTokensChanged,
            onWakeMacAddressChange = viewModel::onWakeMacAddressChanged,
            onWakeWebhookUrlChange = viewModel::onWakeWebhookUrlChanged,
            onApplyPreset = viewModel::applyServerPreset,
            onOpenPeerPicker = viewModel::openPeerPicker,
            onDismissPeerPicker = viewModel::dismissPeerPicker,
            onRefreshPeers = viewModel::refreshTailscalePeers,
            onPickPeer = viewModel::applyTailscalePeer,
            onTestConnection = viewModel::testEditorConnection,
            onSave = viewModel::saveEditorNode,
            onDismiss = viewModel::dismissEditor,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodesScreenContent(
    uiState: NodesUiState,
    isDefaultAssistant: Boolean? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onNavigateBack: () -> Unit,
    onAddNode: () -> Unit,
    onEditNode: (ServerNode) -> Unit,
    onTestNode: (String) -> Unit,
    onWakeNode: (ServerNode) -> Unit = {},
    onCancelWakeNode: (String) -> Unit = {},
    onDismissWakeStatus: (String) -> Unit = {},
    onDeleteNode: (String) -> Unit,
    onConnectTailscale: (hostname: String, authKey: String) -> Unit,
    onDisconnectTailscale: () -> Unit,
    onLogoutTailscale: () -> Unit,
    onOpenAuthUrl: (String) -> Unit,
    onCreateBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onConfirmRestore: (BackupRestoreMode) -> Unit = {},
    onDismissRestore: () -> Unit = {},
    onUpdateStreamTimeout: (Int) -> Unit = {},
    onUpdatePreferDirectWifi: (Boolean) -> Unit = {},
    onOpenDefaultAssistantSettings: () -> Unit = {},
    onUpdateAssistantStartsHandsFreeVoice: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    var nodePendingDelete by remember { mutableStateOf<ServerNode?>(null) }
    var confirmTailscaleLogout by remember { mutableStateOf(false) }
    var showLicensesDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (themeStyle.isWin98) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(themeStyle.topBarBrush())
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Win98SquareIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to chat",
                            onClick = onNavigateBack,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "LANline 98 \u2014 Server Nodes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = themeStyle.onTopBar,
                        )
                    }
                }
            } else if (themeStyle.hasStyledTopBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(themeStyle.topBarBrush()),
                ) {
                    TopAppBar(
                        title = {
                            Text(
                                text = "Server Nodes",
                                style = MaterialTheme.typography.titleLarge,
                                color = themeStyle.onTopBar,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onNavigateBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back to chat",
                                    tint = themeStyle.onTopBar,
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            titleContentColor = themeStyle.onTopBar,
                        ),
                    )
                    HorizontalDivider(color = themeStyle.accentTrim.copy(alpha = 0.65f))
                }
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = "Server Nodes",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to chat",
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddNode,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add Server") },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 116.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Embedded Tailscale Card (Milestone 2)
            item(key = "tailscale_card") {
                EmbeddedTailscaleCard(
                    state = uiState.tailscaleState,
                    defaultHostname = uiState.tailscaleHostname,
                    hasSavedSession = uiState.hasSavedTailscaleSession,
                    onConnect = onConnectTailscale,
                    onDisconnect = onDisconnectTailscale,
                    onRequestLogout = { confirmTailscaleLogout = true },
                    onOpenAuthUrl = onOpenAuthUrl,
                )
            }

            item(key = "servers_header") {
                Text(
                    text = "Saved Servers",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                )
            }

            if (uiState.nodes.isEmpty()) {
                item(key = "nodes_empty") {
                    NodesEmptyCard(onAddNode = onAddNode)
                }
            } else {
                items(uiState.nodes, key = { it.id }) { node ->
                    ServerNodeCard(
                        node = node,
                        activeRoute = uiState.activeRouteByNodeId[node.id],
                        health = uiState.nodeHealthByNodeId[node.id] ?: NodeHealth(),
                        wakeProgress = uiState.wakeProgressByNodeId[node.id],
                        isTesting = node.id in uiState.testingNodeIds,
                        feedback = uiState.cardFeedbackByNodeId[node.id],
                        onTestClick = { onTestNode(node.id) },
                        onWakeClick = { onWakeNode(node) },
                        onCancelWakeClick = { onCancelWakeNode(node.id) },
                        onDismissWakeClick = { onDismissWakeStatus(node.id) },
                        onEditClick = { onEditNode(node) },
                        onDeleteClick = { nodePendingDelete = node },
                    )
                }
            }

            item(key = "streaming_settings_header") {
                Text(
                    text = "Routing & Streaming",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }

            item(key = "auto_routing_security_card") {
                AutoRoutingSecurityCard(
                    preferDirectWifi = uiState.preferDirectWifiOverTailscale,
                    onTogglePreferDirectWifi = onUpdatePreferDirectWifi,
                )
            }

            item(key = "reply_timeout_card") {
                ReplyTimeoutCard(
                    timeoutSeconds = uiState.streamReadTimeoutSeconds,
                    onSelectTimeout = onUpdateStreamTimeout,
                )
            }

            item(key = "phone_assistant_header") {
                Text(
                    text = "Phone Assistant & Voice",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }

            item(key = "phone_assistant_card") {
                PhoneAssistantCard(
                    isDefaultAssistant = isDefaultAssistant,
                    assistantStartsHandsFreeVoice = uiState.assistantStartsHandsFreeVoice,
                    onOpenDefaultAssistantSettings = onOpenDefaultAssistantSettings,
                    onToggleAssistantStartsHandsFreeVoice = onUpdateAssistantStartsHandsFreeVoice,
                )
            }

            item(key = "local_data_header") {
                Text(
                    text = "Local Data",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }

            item(key = "backup_card") {
                LocalBackupCard(
                    isBusy = uiState.isBackupBusy,
                    busyLabel = uiState.backupBusyLabel,
                    onCreateBackup = onCreateBackup,
                    onRestoreBackup = onRestoreBackup,
                )
            }

            item(key = "privacy_footer") {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "API keys are encrypted in Android Keystore. Tailscale runs privately inside LANline with zero system VPN conflict.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { showLicensesDialog = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Open-Source Licenses",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }

    uiState.pendingRestore?.let { pending ->
        BackupRestoreConfirmDialog(
            summary = pending.summary,
            onConfirm = onConfirmRestore,
            onDismiss = onDismissRestore,
        )
    }

    nodePendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { nodePendingDelete = null },
            title = { Text("Remove ${target.name}?") },
            text = {
                Text(
                    "This removes the server profile and its saved API key from LANline. Your past chat transcripts will remain safely stored for reading.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteNode(target.id)
                        nodePendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { nodePendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (confirmTailscaleLogout) {
        AlertDialog(
            onDismissRequest = { confirmTailscaleLogout = false },
            title = { Text("Sign out of Tailscale?") },
            text = {
                Text(
                    "This disconnects LANline's embedded Tailscale tunnel and clears its device keys from this phone. You can sign back in anytime.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmTailscaleLogout = false
                        onLogoutTailscale()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTailscaleLogout = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showLicensesDialog) {
        OpenSourceLicensesDialog(
            onDismiss = { showLicensesDialog = false },
        )
    }
}

@Composable
private fun OpenSourceLicensesDialog(
    onDismiss: () -> Unit,
) {
    val entries = remember {
        listOf(
            "Tailscale (tsnet)" to "BSD 3-Clause License — Copyright (c) Tailscale Inc & AUTHORS. Powers LANline's embedded WireGuard/Tailscale bridge without occupying Android's system VPN slot.",
            "PDFBox-Android / Apache PDFBox" to "Apache License 2.0 — Copyright The Apache Software Foundation & TomRoush. Used for 100% on-device PDF text extraction.",
            "OkHttp & Okio" to "Apache License 2.0 — Copyright Square, Inc. Used for HTTP/HTTPS networking and Server-Sent Events streaming.",
            "AndroidX, Jetpack Compose & Room" to "Apache License 2.0 — Copyright The Android Open Source Project. UI toolkit, navigation, DataStore, and local SQLite storage.",
            "Kotlin & Kotlinx (Coroutines, Serialization)" to "Apache License 2.0 — Copyright JetBrains s.r.o. and Kotlin Programming Language contributors.",
            "Material Components for Android" to "Apache License 2.0 — Copyright Google LLC. Material 3 icons and theming components.",
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open-Source Licenses") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "LANline is built with open-source libraries:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                entries.forEach { (name, details) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun EmbeddedTailscaleCard(
    state: TailscaleState,
    defaultHostname: String,
    hasSavedSession: Boolean,
    onConnect: (hostname: String, authKey: String) -> Unit,
    onDisconnect: () -> Unit,
    onRequestLogout: () -> Unit,
    onOpenAuthUrl: (String) -> Unit,
) {
    var hostnameDraft by rememberSaveable(defaultHostname) { mutableStateOf(defaultHostname) }
    var showAuthKeyField by rememberSaveable { mutableStateOf(false) }
    var authKeyDraft by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Embedded Tailscale",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Reach home servers anywhere · No VPN app needed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (state) {
                is TailscaleState.Connected -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connected as ${state.deviceName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                if (state.tailscaleIp.isNotBlank()) {
                                    Text(
                                        text = state.tailscaleIp,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Disconnect", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(
                            onClick = onRequestLogout,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Text("Sign Out", maxLines = 1)
                        }
                    }
                }

                is TailscaleState.Starting -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Connecting to Tailscale as ${state.deviceName}\u2026",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDisconnect) {
                            Text("Cancel")
                        }
                    }
                }

                is TailscaleState.NeedsLogin -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Approve this phone in your browser, then return to LANline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { onOpenAuthUrl(state.authUrl) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Open Tailscale Sign-In",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(onClick = onDisconnect) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }

                is TailscaleState.Disconnected,
                is TailscaleState.Error,
                -> {
                    if (state is TailscaleState.Error) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = hostnameDraft,
                        onValueChange = { hostnameDraft = it },
                        label = { Text("Device Name on Tailnet") },
                        placeholder = { Text("lanline-android") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    AnimatedVisibility(visible = showAuthKeyField) {
                        OutlinedTextField(
                            value = authKeyDraft,
                            onValueChange = { authKeyDraft = it },
                            label = { Text("Tailscale Auth Key (Optional)") },
                            placeholder = { Text("tskey-auth-...") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onConnect(hostnameDraft, authKeyDraft)
                                authKeyDraft = ""
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = when {
                                    authKeyDraft.isNotBlank() -> "Connect with Auth Key"
                                    hasSavedSession -> "Reconnect Tailscale"
                                    else -> "Sign in to Tailscale"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (hasSavedSession) {
                            TextButton(
                                onClick = onRequestLogout,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Text("Reset")
                            }
                        } else {
                            TextButton(onClick = { showAuthKeyField = !showAuthKeyField }) {
                                Text(if (showAuthKeyField) "Hide key" else "Auth Key")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NodesEmptyCard(
    onAddNode: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(54.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "No Servers Added Yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Add your home Wi-Fi or Tailscale LM Studio / Hermes Agent machines:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "LM Studio: 192.168.x.x:1234 or 100.x.x.x:1234",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Hermes:    192.168.x.x:8642 or 100.x.x.x:8642",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onAddNode,
                shape = RoundedCornerShape(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Server")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerNodeCard(
    node: ServerNode,
    activeRoute: ActiveRoute?,
    health: NodeHealth,
    wakeProgress: NodeWakeProgress? = null,
    isTesting: Boolean,
    feedback: ConnectionTestResult?,
    onTestClick: () -> Unit,
    onWakeClick: () -> Unit = {},
    onCancelWakeClick: () -> Unit = {},
    onDismissWakeClick: () -> Unit = {},
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val isOffline = health.status == NodeReachability.OFFLINE
    val isDualAuto = node.isDualPaired && node.routingMode == RoutingMode.AUTO
    val usesTailscale = when {
        isDualAuto -> activeRoute != ActiveRoute.DIRECT_WIFI
        node.routingMode == RoutingMode.DIRECT_LAN -> false
        node.routingMode == RoutingMode.TAILSCALE -> true
        else -> TailscaleAddressDetector.isTailscaleAddress(node.baseUrl)
    }

    val routeBadgeLabel = when {
        isDualAuto && !isOffline && activeRoute != null -> "${activeRoute.displayName} \u00B7 Auto"
        isDualAuto -> "Wi-Fi + Tailscale"
        node.routingMode == RoutingMode.DIRECT_LAN -> "Home Wi-Fi"
        node.routingMode == RoutingMode.TAILSCALE -> "Tailscale"
        usesTailscale -> "Tailscale"
        else -> "Direct Wi-Fi"
    }

    val routeBadgeIcon = when {
        isDualAuto && !isOffline && activeRoute == ActiveRoute.DIRECT_WIFI -> Icons.Rounded.Wifi
        isDualAuto -> Icons.Rounded.VpnLock
        usesTailscale -> Icons.Rounded.VpnLock
        else -> Icons.Rounded.Wifi
    }

    val routeBadgeHighlight = when {
        isOffline -> false
        isDualAuto && activeRoute == ActiveRoute.DIRECT_WIFI -> false
        isDualAuto -> true
        else -> usesTailscale
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NodeStatusDot(
                            status = health.status,
                            size = 9.dp,
                        )
                        Text(
                            text = node.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    if (node.isDualPaired) {
                        Text(
                            text = "TS: ${UrlNormalizer.shortHostLabel(node.baseUrl)}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "LAN: ${UrlNormalizer.shortHostLabel(node.localWifiUrl.orEmpty())}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = node.baseUrl,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTestClick,
                        enabled = !isTesting,
                        modifier = Modifier.size(48.dp),
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Test connection and refresh models",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit ${node.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove ${node.name}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Metadata pills: live status + route badge + cached models count + API key indicator
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (health.status != NodeReachability.UNKNOWN) {
                    val statusBg = when (health.status) {
                        NodeReachability.ONLINE -> MaterialTheme.colorScheme.tertiaryContainer
                        NodeReachability.OFFLINE -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val statusFg = when (health.status) {
                        NodeReachability.ONLINE -> MaterialTheme.colorScheme.onTertiaryContainer
                        NodeReachability.OFFLINE -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusBg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NodeStatusDot(
                                status = health.status,
                                size = 7.dp,
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = nodeStatusShortLabel(health),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusFg,
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isOffline -> MaterialTheme.colorScheme.surfaceContainerHigh
                        isDualAuto && activeRoute == ActiveRoute.DIRECT_WIFI ->
                            MaterialTheme.colorScheme.tertiaryContainer
                        routeBadgeHighlight ->
                            MaterialTheme.colorScheme.primaryContainer
                        else ->
                            MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    val badgeContentColor = when {
                        isOffline -> MaterialTheme.colorScheme.onSurfaceVariant
                        isDualAuto && activeRoute == ActiveRoute.DIRECT_WIFI ->
                            MaterialTheme.colorScheme.onTertiaryContainer
                        routeBadgeHighlight ->
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = routeBadgeIcon,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = badgeContentColor,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = routeBadgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeContentColor,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = when (node.cachedModels.size) {
                            0 -> "No models"
                            1 -> "1 model"
                            else -> "${node.cachedModels.size} models"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }

                if (node.hasApiKey) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "API key",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                if (node.canWake) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = when {
                                    !node.wakeMacAddress.isNullOrBlank() && !node.wakeWebhookUrl.isNullOrBlank() ->
                                        "WoL + Webhook"
                                    !node.wakeMacAddress.isNullOrBlank() -> "Wake-on-LAN"
                                    else -> "Wake Webhook"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (wakeProgress != null) {
                val wakeBg = when (wakeProgress.phase) {
                    WakePhase.AWAKE -> MaterialTheme.colorScheme.tertiaryContainer
                    WakePhase.FAILED -> MaterialTheme.colorScheme.errorContainer
                    WakePhase.SENDING,
                    WakePhase.WAITING,
                    -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                }
                val wakeFg = when (wakeProgress.phase) {
                    WakePhase.AWAKE -> MaterialTheme.colorScheme.onTertiaryContainer
                    WakePhase.FAILED -> MaterialTheme.colorScheme.onErrorContainer
                    WakePhase.SENDING,
                    WakePhase.WAITING,
                    -> MaterialTheme.colorScheme.onPrimaryContainer
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = wakeBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = wakeFg,
                            )
                            Text(
                                text = wakeProgress.detail ?: "Waking ${node.name}\u2026",
                                style = MaterialTheme.typography.bodySmall,
                                color = wakeFg,
                                modifier = Modifier.weight(1f),
                            )
                            if (wakeProgress.isInProgress) {
                                TextButton(onClick = onCancelWakeClick) {
                                    Text("Cancel", color = wakeFg)
                                }
                            } else {
                                TextButton(
                                    onClick = if (wakeProgress.phase == WakePhase.FAILED) onWakeClick else onDismissWakeClick,
                                ) {
                                    Text(
                                        text = if (wakeProgress.phase == WakePhase.FAILED) "Retry" else "OK",
                                        color = wakeFg,
                                    )
                                }
                            }
                        }
                        if (wakeProgress.isInProgress) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            } else if (node.canWake && health.status != NodeReachability.ONLINE) {
                FilledTonalButton(
                    onClick = onWakeClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Wake ${node.name}")
                }
            }

            // Inline test feedback banner when triggered from card
            when (feedback) {
                is ConnectionTestResult.Success -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = feedback.routeSummary ?: when (feedback.models.size) {
                                    0 -> "Connected — 0 models loaded"
                                    1 -> "Connected — 1 model available"
                                    else -> "Connected — ${feedback.models.size} models available"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }

                is ConnectionTestResult.Failure -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = feedback.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                null -> Unit
            }
        }
    }
}

@Composable
fun LocalBackupCard(
    isBusy: Boolean,
    busyLabel: String?,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Offline .zip archive of chats, folders, attachments & servers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "For your security, server API keys and your Tailscale sign-in stay locked on this phone and are never written to backup files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isBusy) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (!busyLabel.isNullOrBlank()) {
                        Text(
                            text = busyLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = onCreateBackup,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SaveAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onRestoreBackup,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun BackupRestoreConfirmDialog(
    summary: BackupPreviewSummary,
    onConfirm: (BackupRestoreMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedMode by rememberSaveable { mutableStateOf(BackupRestoreMode.MERGE) }
    val dateLabel = remember(summary.exportedAtMillis) {
        val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' HH:mm", Locale.US)
        formatter.format(
            Instant.ofEpochMilli(summary.exportedAtMillis).atZone(ZoneId.systemDefault()),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore LANline Backup?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Created $dateLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val countLine = buildList {
                            add("${summary.nodeCount} ${if (summary.nodeCount == 1) "server" else "servers"}")
                            if (summary.folderCount > 0) {
                                add("${summary.folderCount} ${if (summary.folderCount == 1) "folder" else "folders"}")
                            }
                            add("${summary.sessionCount} ${if (summary.sessionCount == 1) "chat" else "chats"}")
                            add("${summary.messageCount} ${if (summary.messageCount == 1) "message" else "messages"}")
                            if (summary.attachmentCount > 0) {
                                add("${summary.attachmentCount} ${if (summary.attachmentCount == 1) "attachment" else "attachments"}")
                            }
                            if (summary.promptShortcutCount > 0) {
                                add("${summary.promptShortcutCount} ${if (summary.promptShortcutCount == 1) "shortcut" else "shortcuts"}")
                            }
                            if (summary.customThemeCount > 0) {
                                add("${summary.customThemeCount} ${if (summary.customThemeCount == 1) "theme" else "themes"}")
                            }
                        }.joinToString(" \u00B7 ")
                        Text(
                            text = countLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                RestoreModeOptionRow(
                    selected = selectedMode == BackupRestoreMode.MERGE,
                    title = "Merge with current data (Recommended)",
                    subtitle = "Keeps existing chats and servers, and adds any missing ones from the backup.",
                    onClick = { selectedMode = BackupRestoreMode.MERGE },
                )

                RestoreModeOptionRow(
                    selected = selectedMode == BackupRestoreMode.REPLACE,
                    title = "Replace all data",
                    subtitle = "Clears current chats and servers on this phone before restoring this backup.",
                    onClick = { selectedMode = BackupRestoreMode.REPLACE },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMode) },
                colors = if (selectedMode == BackupRestoreMode.REPLACE) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(
                    if (selectedMode == BackupRestoreMode.REPLACE) "Replace & Restore" else "Merge Backup",
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun RestoreModeOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AutoRoutingSecurityCard(
    preferDirectWifi: Boolean,
    onTogglePreferDirectWifi: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (preferDirectWifi) Icons.Rounded.Wifi else Icons.Rounded.VpnLock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Prefer Home Wi-Fi over Tailscale",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (preferDirectWifi) {
                            "Direct LAN first on Wi-Fi (opt-in speed boost)"
                        } else {
                            "Encrypted Tailscale first when connected (Recommended)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = preferDirectWifi,
                    onCheckedChange = onTogglePreferDirectWifi,
                )
            }

            Text(
                text = if (preferDirectWifi) {
                    "Dual-paired servers in Auto mode will try your local Wi-Fi IP before Tailscale. Only keep this on if you trust every Wi-Fi network you join."
                } else {
                    "When Tailscale is connected, dual-paired servers in Auto mode stay inside your encrypted Tailscale tunnel so café or hotel Wi-Fi can never intercept API keys. Home Wi-Fi is still used automatically whenever Tailscale is disconnected."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReplyTimeoutCard(
    timeoutSeconds: Int,
    onSelectTimeout: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = UserPreferences.STREAM_TIMEOUT_PRESETS_SECONDS

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Reply Timeout",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Stop waiting if a server goes completely silent",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, seconds ->
                    val label = UserPreferences.formatStreamTimeoutLabel(seconds)
                    SegmentedButton(
                        selected = timeoutSeconds == seconds,
                        onClick = { onSelectTimeout(seconds) },
                        icon = {},
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = options.size,
                        ),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Text(
                text = if (timeoutSeconds <= 0) {
                    "No silence limit. Tap Stop anytime if a server stops responding."
                } else {
                    val label = UserPreferences.formatStreamTimeoutLabel(timeoutSeconds)
                    "Active replies can run as long as needed. LANline only times out if no data arrives for $label."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun checkIsDefaultAssistant(context: Context): Boolean? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
    return runCatching {
        if (roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        } else {
            null
        }
    }.getOrNull()
}

@Composable
private fun PhoneAssistantCard(
    isDefaultAssistant: Boolean?,
    assistantStartsHandsFreeVoice: Boolean,
    onOpenDefaultAssistantSettings: () -> Unit,
    onToggleAssistantStartsHandsFreeVoice: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isDefaultAssistant == true) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Assistant,
                        contentDescription = null,
                        tint = if (isDefaultAssistant == true) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Default Phone Assistant",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when (isDefaultAssistant) {
                            true -> "Active \u2014 holding power button opens LANline"
                            false -> "Not set as default assistant yet"
                            null -> "Open LANline with your phone's assistant gesture"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isDefaultAssistant == true) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Text(
                text = "Set LANline as your Android Digital Assistant to launch your own self-hosted AI from the power button or corner swipe \u2014 with zero always-on background listening.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FilledTonalButton(
                onClick = onOpenDefaultAssistantSettings,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isDefaultAssistant == true) {
                        "Change Default Assistant Settings"
                    } else {
                        "Set as Default Assistant"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Assistant launches Hands-Free Voice",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (assistantStartsHandsFreeVoice) {
                            "Starts listening immediately and reads replies aloud"
                        } else {
                            "Opens a fresh text chat ready for typing"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = assistantStartsHandsFreeVoice,
                    onCheckedChange = onToggleAssistantStartsHandsFreeVoice,
                )
            }
        }
    }
}

@Preview(name = "Reply Timeout Card (Dark)", showBackground = true, widthDp = 390)
@Composable
fun ReplyTimeoutCardPreviewDark() {
    LanlineTheme(darkTheme = true) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.padding(16.dp),
        ) {
            ReplyTimeoutCard(
                timeoutSeconds = UserPreferences.DEFAULT_STREAM_READ_TIMEOUT_SECONDS,
                onSelectTimeout = {},
            )
        }
    }
}

@Preview(name = "Local Backup Card (Dark)", showBackground = true, widthDp = 390)
@Composable
fun LocalBackupCardPreviewDark() {
    LanlineTheme(darkTheme = true) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.padding(16.dp),
        ) {
            LocalBackupCard(
                isBusy = false,
                busyLabel = null,
                onCreateBackup = {},
                onRestoreBackup = {},
            )
        }
    }
}

@Preview(name = "Nodes Screen - Dual Paired + Tailscale (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun NodesScreenPreview() {
    val nodes = listOf(
        ServerNode(
            id = "n1",
            name = "5090 Desktop",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            routingMode = RoutingMode.AUTO,
            cachedModels = listOf("qwen2.5-32b-instruct", "deepseek-r1-32b", "gemma-3-27b"),
        ),
        ServerNode(
            id = "n2",
            name = "Mac Mini Hermes",
            baseUrl = "http://100.64.1.60:8642/v1",
            routingMode = RoutingMode.AUTO,
            wakeMacAddress = "AA:BB:CC:DD:EE:FF",
            wakeWebhookUrl = "http://pi.ts.net:9000/wake",
            cachedModels = listOf("hermes-agent"),
            hasApiKey = true,
        ),
    )
    LanlineTheme(darkTheme = true) {
        NodesScreenContent(
            uiState = NodesUiState(
                nodes = nodes,
                activeRouteByNodeId = mapOf("n1" to ActiveRoute.DIRECT_WIFI),
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 1L, latencyMs = 14L),
                    "n2" to NodeHealth(status = NodeReachability.OFFLINE, checkedAtMs = 1L, detail = "Offline"),
                ),
                tailscaleState = TailscaleState.Connected(
                    deviceName = "lanline-android",
                    tailscaleIp = "100.92.14.8",
                ),
                cardFeedbackByNodeId = mapOf(
                    "n1" to ConnectionTestResult.Success(
                        models = nodes[0].cachedModels,
                        activeRoute = ActiveRoute.DIRECT_WIFI,
                        routeSummary = "Connected via Home Wi-Fi \u2014 3 models available",
                    ),
                ),
            ),
            onNavigateBack = {},
            onAddNode = {},
            onEditNode = {},
            onTestNode = {},
            onDeleteNode = {},
            onConnectTailscale = { _, _ -> },
            onDisconnectTailscale = {},
            onLogoutTailscale = {},
            onOpenAuthUrl = {},
        )
    }
}

@Preview(name = "Nodes Screen - Empty + Tailscale Sign-In (Light)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun NodesScreenEmptyPreview() {
    LanlineTheme(darkTheme = false) {
        NodesScreenContent(
            uiState = NodesUiState(
                tailscaleState = TailscaleState.NeedsLogin(
                    authUrl = "https://login.tailscale.com/a/example",
                    deviceName = "lanline-android",
                ),
            ),
            onNavigateBack = {},
            onAddNode = {},
            onEditNode = {},
            onTestNode = {},
            onDeleteNode = {},
            onConnectTailscale = { _, _ -> },
            onDisconnectTailscale = {},
            onLogoutTailscale = {},
            onOpenAuthUrl = {},
        )
    }
}

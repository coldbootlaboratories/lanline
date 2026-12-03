package com.lanline.app.ui.chat

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lanline.app.R
import com.lanline.app.data.repository.ActiveStreamOverlay
import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.ChatFolder
import com.lanline.app.domain.model.ChatSession
import com.lanline.app.domain.model.FolderColorPresets
import com.lanline.app.domain.model.ThemePackCodec
import com.lanline.app.domain.util.DrawerOrganizer
import com.lanline.app.domain.util.FolderWithSessions
import com.lanline.app.ui.theme.LanlineTheme
import com.lanline.app.ui.theme.LocalLanlineThemeStyle
import com.lanline.app.ui.theme.RetroJiggleBadgeContainer
import com.lanline.app.ui.theme.Win98ButtonFace
import com.lanline.app.ui.theme.lanlinePanelChrome
import com.lanline.app.ui.theme.rememberRetroBadgeJiggleState
import com.lanline.app.ui.theme.topBarBrush
import com.lanline.app.ui.theme.win98Bevel

@Composable
fun ChatDrawerContent(
    folders: List<ChatFolder> = emptyList(),
    sessions: List<ChatSession>,
    totalSessionCount: Int = sessions.size,
    searchQuery: String = "",
    activeSessionId: String?,
    streamingSessionId: String? = null,
    activeStreamsBySessionId: Map<String, ActiveStreamOverlay> = emptyMap(),
    notifyOnBackgroundComplete: Boolean = true,
    activeThemeName: String = "System Default",
    win98ThemeUnlocked: Boolean = false,
    useDynamicColor: Boolean = false,
    showDynamicColorToggle: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    onSearchQueryChange: (String) -> Unit = {},
    onRetroBadgeTap: () -> Unit = {},
    onNewChat: () -> Unit,
    onNewChatInFolder: (folderId: String) -> Unit = {},
    onSelectSession: (String) -> Unit,
    onStopSessionStream: (String) -> Unit = {},
    onRenameSession: (sessionId: String, newTitle: String) -> Unit,
    onTogglePinSession: (sessionId: String) -> Unit = {},
    onMoveSessionToFolder: (sessionId: String, folderId: String?) -> Unit = { _, _ -> },
    onExportSession: (String) -> Unit = {},
    onDeleteSession: (String) -> Unit,
    onCreateFolder: (name: String, colorHex: String?, assignSessionId: String?) -> Unit = { _, _, _ -> },
    onUpdateFolder: (folderId: String, name: String, colorHex: String?) -> Unit = { _, _, _ -> },
    onTogglePinFolder: (folderId: String) -> Unit = {},
    onDeleteFolder: (folderId: String) -> Unit = {},
    onOpenServerSettings: () -> Unit,
    onOpenThemes: () -> Unit = {},
    onToggleReplyAlerts: (Boolean) -> Unit = {},
    onToggleDynamicColor: (Boolean) -> Unit = {},
) {
    val themeStyle = LocalLanlineThemeStyle.current
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerShape = themeStyle.shapeFor(16.dp),
        modifier = Modifier
            .width(316.dp)
            .then(if (themeStyle.isWin98) Modifier.win98Bevel(raised = true) else Modifier),
    ) {
        ChatDrawerBody(
            folders = folders,
            sessions = sessions,
            totalSessionCount = totalSessionCount,
            searchQuery = searchQuery,
            activeSessionId = activeSessionId,
            streamingSessionId = streamingSessionId,
            activeStreamsBySessionId = activeStreamsBySessionId,
            notifyOnBackgroundComplete = notifyOnBackgroundComplete,
            activeThemeName = activeThemeName,
            win98ThemeUnlocked = win98ThemeUnlocked,
            onSearchQueryChange = onSearchQueryChange,
            onRetroBadgeTap = onRetroBadgeTap,
            onNewChat = onNewChat,
            onNewChatInFolder = onNewChatInFolder,
            onSelectSession = onSelectSession,
            onStopSessionStream = onStopSessionStream,
            onRenameSession = onRenameSession,
            onTogglePinSession = onTogglePinSession,
            onMoveSessionToFolder = onMoveSessionToFolder,
            onExportSession = onExportSession,
            onDeleteSession = onDeleteSession,
            onCreateFolder = onCreateFolder,
            onUpdateFolder = onUpdateFolder,
            onTogglePinFolder = onTogglePinFolder,
            onDeleteFolder = onDeleteFolder,
            onOpenServerSettings = onOpenServerSettings,
            onOpenThemes = onOpenThemes,
            onToggleReplyAlerts = onToggleReplyAlerts,
        )
    }
}

@Composable
fun ChatDrawerBody(
    folders: List<ChatFolder> = emptyList(),
    sessions: List<ChatSession>,
    totalSessionCount: Int = sessions.size,
    searchQuery: String = "",
    activeSessionId: String?,
    streamingSessionId: String? = null,
    activeStreamsBySessionId: Map<String, ActiveStreamOverlay> = emptyMap(),
    notifyOnBackgroundComplete: Boolean = true,
    activeThemeName: String = "System Default",
    win98ThemeUnlocked: Boolean = false,
    initialExpandedFolderIds: Set<String> = emptySet(),
    onSearchQueryChange: (String) -> Unit = {},
    onRetroBadgeTap: () -> Unit = {},
    onNewChat: () -> Unit,
    onNewChatInFolder: (folderId: String) -> Unit = {},
    onSelectSession: (String) -> Unit,
    onStopSessionStream: (String) -> Unit = {},
    onRenameSession: (sessionId: String, newTitle: String) -> Unit,
    onTogglePinSession: (sessionId: String) -> Unit = {},
    onMoveSessionToFolder: (sessionId: String, folderId: String?) -> Unit = { _, _ -> },
    onExportSession: (String) -> Unit = {},
    onDeleteSession: (String) -> Unit,
    onCreateFolder: (name: String, colorHex: String?, assignSessionId: String?) -> Unit = { _, _, _ -> },
    onUpdateFolder: (folderId: String, name: String, colorHex: String?) -> Unit = { _, _, _ -> },
    onTogglePinFolder: (folderId: String) -> Unit = {},
    onDeleteFolder: (folderId: String) -> Unit = {},
    onOpenServerSettings: () -> Unit,
    onOpenThemes: () -> Unit = {},
    onToggleReplyAlerts: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val itemShape = themeStyle.shapeFor(14.dp)
    val badgeJiggleState = rememberRetroBadgeJiggleState()

    var expandedFolderIds by remember { mutableStateOf(initialExpandedFolderIds) }
    var sessionToRename by remember { mutableStateOf<ChatSession?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var sessionToDelete by remember { mutableStateOf<ChatSession?>(null) }
    var sessionToMove by remember { mutableStateOf<ChatSession?>(null) }

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var pendingAssignSessionId by remember { mutableStateOf<String?>(null) }
    var folderToEdit by remember { mutableStateOf<ChatFolder?>(null) }
    var folderToDelete by remember { mutableStateOf<FolderWithSessions?>(null) }

    // Auto-expand the folder containing the active chat so users see where they are.
    val activeFolderId = remember(activeSessionId, sessions) {
        sessions.firstOrNull { it.id == activeSessionId }?.folderId
    }
    LaunchedEffect(activeFolderId) {
        if (activeFolderId != null) {
            expandedFolderIds = expandedFolderIds + activeFolderId
        }
    }

    val folderNameById = remember(folders) {
        folders.associate { it.id to it.name }
    }
    val folderById = remember(folders) {
        folders.associateBy { it.id }
    }
    val organized = remember(folders, sessions) {
        DrawerOrganizer.organize(folders = folders, sessions = sessions)
    }

    fun toggleFolderExpanded(folderId: String) {
        expandedFolderIds = if (folderId in expandedFolderIds) {
            expandedFolderIds - folderId
        } else {
            expandedFolderIds + folderId
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        // Retro LANline brand header (tapping jiggles with haptic tick; 7 taps unlocks LANline 98!)
        val brandTitle = if (themeStyle.isWin98) "LANline 98" else "LANline"
        val handleRetroTap = {
            badgeJiggleState.triggerTap()
            onRetroBadgeTap()
        }
        val headerModifier = when {
            themeStyle.isWin98 -> Modifier
                .fillMaxWidth()
                .background(themeStyle.topBarBrush())
                .clickable(onClick = handleRetroTap)
                .padding(horizontal = 8.dp, vertical = 7.dp)
            themeStyle.hasStyledTopBar -> Modifier
                .fillMaxWidth()
                .clip(themeStyle.shapeFor(10.dp))
                .background(themeStyle.topBarBrush())
                .lanlinePanelChrome(themeStyle, MaterialTheme.colorScheme.outlineVariant, defaultRadius = 10.dp)
                .clickable(onClick = handleRetroTap)
                .padding(horizontal = 10.dp, vertical = 8.dp)
            else -> Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = handleRetroTap)
                .padding(horizontal = 4.dp, vertical = 4.dp)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = headerModifier,
        ) {
            val badgeShape = themeStyle.shapeFor(8.dp)
            RetroJiggleBadgeContainer(
                jiggleState = badgeJiggleState,
                win98Unlocked = win98ThemeUnlocked,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_lanline_retro_mark),
                    contentDescription = "LANline",
                    modifier = Modifier
                        .size(28.dp)
                        .clip(badgeShape)
                        .border(
                            width = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            shape = badgeShape,
                        ),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = brandTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (themeStyle.isWin98) FontWeight.Bold else FontWeight.SemiBold,
                color = if (themeStyle.hasStyledTopBar) themeStyle.onTopBar else MaterialTheme.colorScheme.onSurface,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Prominent New Chat + compact New Folder action row
        if (themeStyle.isWin98) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .background(Win98ButtonFace)
                        .win98Bevel(raised = true)
                        .clickable(onClick = onNewChat),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = Color.Black,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "New Chat",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.Black,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Win98ButtonFace)
                        .win98Bevel(raised = true)
                        .clickable {
                            pendingAssignSessionId = null
                            showCreateFolderDialog = true
                        },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = "New folder",
                        modifier = Modifier.size(20.dp),
                        tint = Color.Black,
                    )
                }
            }
        } else {
            val btnShape = themeStyle.shapeFor(24.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onNewChat,
                    shape = btnShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .then(
                            if (themeStyle.isOrnate || themeStyle.isTerminal) {
                                Modifier.lanlinePanelChrome(
                                    style = themeStyle,
                                    fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    defaultRadius = 24.dp,
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "New Chat",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        pendingAssignSessionId = null
                        showCreateFolderDialog = true
                    },
                    shape = btnShape,
                    modifier = Modifier
                        .size(48.dp)
                        .then(
                            if (themeStyle.isOrnate || themeStyle.isTerminal) {
                                Modifier.lanlinePanelChrome(
                                    style = themeStyle,
                                    fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    defaultRadius = 24.dp,
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = "New folder",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (totalSessionCount > 0 || searchQuery.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            DrawerSearchField(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        val isSearching = searchQuery.isNotBlank()
        val hasAnyContent = sessions.isNotEmpty() || (!isSearching && folders.isNotEmpty())
        val activeStreamList = remember(activeStreamsBySessionId) {
            activeStreamsBySessionId.values.toList()
        }
        val streamingIds = remember(activeStreamsBySessionId, streamingSessionId) {
            buildSet {
                addAll(activeStreamsBySessionId.keys)
                if (!streamingSessionId.isNullOrBlank()) add(streamingSessionId)
            }
        }

        if (!hasAnyContent) {
            Text(
                text = if (isSearching) "Results (0)" else "Recent",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isSearching) {
                            "No chats match \"${searchQuery.trim()}\"."
                        } else {
                            "Your local chat history will appear here."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (isSearching) {
                        TextButton(onClick = { onSearchQueryChange("") }) {
                            Text("Clear search")
                        }
                    }
                }
            }
        } else if (isSearching) {
            Text(
                text = "Results (${sessions.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(sessions, key = { "search_${it.id}" }) { session ->
                    val folder = session.folderId?.let { folderById[it] }
                    SessionDrawerRow(
                        session = session,
                        isSelected = session.id == activeSessionId,
                        isStreaming = session.id in streamingIds,
                        streamingLabel = activeStreamsBySessionId[session.id]?.workingLabel,
                        folderTag = folder?.name,
                        folderColorHex = folder?.colorHex,
                        showPinBadge = session.isPinned,
                        onClick = { onSelectSession(session.id) },
                        onTogglePinClick = { onTogglePinSession(session.id) },
                        onMoveToFolderClick = { sessionToMove = session },
                        onRenameClick = {
                            renameDraft = session.title
                            sessionToRename = session
                        },
                        onExportClick = { onExportSession(session.id) },
                        onDeleteClick = { sessionToDelete = session },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 0. Active Now Section (concurrent live streaming chats)
                if (activeStreamList.isNotEmpty()) {
                    item(key = "section_active_now") {
                        DrawerSectionHeader(
                            title = if (activeStreamList.size == 1) {
                                "Active Now"
                            } else {
                                "Active Now (${activeStreamList.size})"
                            },
                        )
                    }
                    items(
                        items = activeStreamList,
                        key = { "active_stream_${it.sessionId}" },
                    ) { overlay ->
                        ActiveStreamQuickRow(
                            overlay = overlay,
                            isSelected = overlay.sessionId == activeSessionId,
                            onSelect = { onSelectSession(overlay.sessionId) },
                            onStop = { onStopSessionStream(overlay.sessionId) },
                        )
                    }
                    item(key = "active_now_spacer") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }

                // 1. Pinned Section (Pinned Folders + Pinned Chats)
                if (organized.hasPinnedSection) {
                    item(key = "section_pinned") {
                        DrawerSectionHeader(
                            title = "Pinned",
                            isPinnedHeader = true,
                        )
                    }

                    organized.pinnedFolders.forEach { group ->
                        val isExpanded = group.folder.id in expandedFolderIds
                        item(key = "pinned_folder_${group.folder.id}") {
                            FolderDrawerRow(
                                folder = group.folder,
                                chatCount = group.sessions.size,
                                isExpanded = isExpanded,
                                onToggleExpand = { toggleFolderExpanded(group.folder.id) },
                                onNewChatInFolder = { onNewChatInFolder(group.folder.id) },
                                onTogglePin = { onTogglePinFolder(group.folder.id) },
                                onEdit = { folderToEdit = group.folder },
                                onDelete = { folderToDelete = group },
                            )
                        }
                        if (isExpanded) {
                            if (group.sessions.isEmpty()) {
                                item(key = "pinned_folder_empty_${group.folder.id}") {
                                    EmptyFolderHintRow(
                                        onNewChatClick = { onNewChatInFolder(group.folder.id) },
                                    )
                                }
                            } else {
                                items(
                                    items = group.sessions,
                                    key = { "pinned_folder_chat_${group.folder.id}_${it.id}" },
                                ) { session ->
                                    FolderIndentedSessionRow(
                                        folderColorHex = group.folder.colorHex,
                                    ) {
                                        SessionDrawerRow(
                                            session = session,
                                            isSelected = session.id == activeSessionId,
                                            isStreaming = session.id in streamingIds,
                                            streamingLabel = activeStreamsBySessionId[session.id]?.workingLabel,
                                            showPinBadge = session.isPinned,
                                            onClick = { onSelectSession(session.id) },
                                            onTogglePinClick = { onTogglePinSession(session.id) },
                                            onMoveToFolderClick = { sessionToMove = session },
                                            onRenameClick = {
                                                renameDraft = session.title
                                                sessionToRename = session
                                            },
                                            onExportClick = { onExportSession(session.id) },
                                            onDeleteClick = { sessionToDelete = session },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(
                        items = organized.pinnedSessions,
                        key = { "pinned_chat_${it.id}" },
                    ) { session ->
                        val folder = session.folderId?.let { folderById[it] }
                        SessionDrawerRow(
                            session = session,
                            isSelected = session.id == activeSessionId,
                            isStreaming = session.id in streamingIds,
                            streamingLabel = activeStreamsBySessionId[session.id]?.workingLabel,
                            folderTag = folder?.name,
                            folderColorHex = folder?.colorHex,
                            showPinBadge = true,
                            onClick = { onSelectSession(session.id) },
                            onTogglePinClick = { onTogglePinSession(session.id) },
                            onMoveToFolderClick = { sessionToMove = session },
                            onRenameClick = {
                                renameDraft = session.title
                                sessionToRename = session
                            },
                            onExportClick = { onExportSession(session.id) },
                            onDeleteClick = { sessionToDelete = session },
                        )
                    }
                }

                // 2. Unpinned Folders Section
                if (organized.unpinnedFolders.isNotEmpty()) {
                    item(key = "section_folders") {
                        DrawerSectionHeader(
                            title = "Folders",
                            topPadding = if (organized.hasPinnedSection) 8.dp else 2.dp,
                        )
                    }

                    organized.unpinnedFolders.forEach { group ->
                        val isExpanded = group.folder.id in expandedFolderIds
                        item(key = "folder_${group.folder.id}") {
                            FolderDrawerRow(
                                folder = group.folder,
                                chatCount = group.sessions.size,
                                isExpanded = isExpanded,
                                onToggleExpand = { toggleFolderExpanded(group.folder.id) },
                                onNewChatInFolder = { onNewChatInFolder(group.folder.id) },
                                onTogglePin = { onTogglePinFolder(group.folder.id) },
                                onEdit = { folderToEdit = group.folder },
                                onDelete = { folderToDelete = group },
                            )
                        }
                        if (isExpanded) {
                            if (group.sessions.isEmpty()) {
                                item(key = "folder_empty_${group.folder.id}") {
                                    EmptyFolderHintRow(
                                        onNewChatClick = { onNewChatInFolder(group.folder.id) },
                                    )
                                }
                            } else {
                                items(
                                    items = group.sessions,
                                    key = { "folder_chat_${group.folder.id}_${it.id}" },
                                ) { session ->
                                    FolderIndentedSessionRow(
                                        folderColorHex = group.folder.colorHex,
                                    ) {
                                        SessionDrawerRow(
                                            session = session,
                                            isSelected = session.id == activeSessionId,
                                            isStreaming = session.id in streamingIds,
                                            streamingLabel = activeStreamsBySessionId[session.id]?.workingLabel,
                                            showPinBadge = session.isPinned,
                                            onClick = { onSelectSession(session.id) },
                                            onTogglePinClick = { onTogglePinSession(session.id) },
                                            onMoveToFolderClick = { sessionToMove = session },
                                            onRenameClick = {
                                                renameDraft = session.title
                                                sessionToRename = session
                                            },
                                            onExportClick = { onExportSession(session.id) },
                                            onDeleteClick = { sessionToDelete = session },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Recent Unfiled Chats Section
                if (organized.recentUnfiledSessions.isNotEmpty()) {
                    item(key = "section_recent") {
                        DrawerSectionHeader(
                            title = "Recent",
                            topPadding = if (organized.hasPinnedSection || organized.unpinnedFolders.isNotEmpty()) 8.dp else 2.dp,
                        )
                    }

                    items(
                        items = organized.recentUnfiledSessions,
                        key = { "recent_${it.id}" },
                    ) { session ->
                        SessionDrawerRow(
                            session = session,
                            isSelected = session.id == activeSessionId,
                            isStreaming = session.id in streamingIds,
                            streamingLabel = activeStreamsBySessionId[session.id]?.workingLabel,
                            showPinBadge = false,
                            onClick = { onSelectSession(session.id) },
                            onTogglePinClick = { onTogglePinSession(session.id) },
                            onMoveToFolderClick = { sessionToMove = session },
                            onRenameClick = {
                                renameDraft = session.title
                                sessionToRename = session
                            },
                            onExportClick = { onExportSession(session.id) },
                            onDeleteClick = { sessionToDelete = session },
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        // Bottom shortcut: Server Nodes & Settings
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(itemShape)
                .clickable(onClick = onOpenServerSettings)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Dns,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Server Nodes & Settings",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Appearance & Themes picker shortcut
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(itemShape)
                .clickable(onClick = onOpenThemes)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Appearance & Themes",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = activeThemeName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 104.dp),
            )
        }

        // Reply Alerts toggle (background completion notifications)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(itemShape)
                .clickable { onToggleReplyAlerts(!notifyOnBackgroundComplete) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (notifyOnBackgroundComplete) {
                    Icons.Rounded.NotificationsActive
                } else {
                    Icons.Rounded.NotificationsNone
                },
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (notifyOnBackgroundComplete) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Reply Alerts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = notifyOnBackgroundComplete,
                onCheckedChange = onToggleReplyAlerts,
            )
        }
    }

    // Create Folder dialog
    if (showCreateFolderDialog) {
        FolderEditorDialog(
            title = "New Folder",
            initialName = "",
            initialColorHex = null,
            confirmLabel = "Create",
            onConfirm = { name, colorHex ->
                val assignId = pendingAssignSessionId
                showCreateFolderDialog = false
                pendingAssignSessionId = null
                onCreateFolder(name, colorHex, assignId)
            },
            onDismiss = {
                showCreateFolderDialog = false
                pendingAssignSessionId = null
            },
        )
    }

    // Rename & Recolor Folder dialog
    folderToEdit?.let { target ->
        FolderEditorDialog(
            title = "Edit Folder",
            initialName = target.name,
            initialColorHex = target.colorHex,
            confirmLabel = "Save",
            onConfirm = { name, colorHex ->
                onUpdateFolder(target.id, name, colorHex)
                folderToEdit = null
            },
            onDismiss = { folderToEdit = null },
        )
    }

    // Safe Delete Folder confirmation dialog
    folderToDelete?.let { group ->
        val count = group.sessions.size
        val reassurance = when (count) {
            0 -> "This removes the empty folder."
            1 -> "The 1 chat inside will be kept safely in Recent."
            else -> "All $count chats inside will be kept safely in Recent."
        }
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            title = { Text("Remove \"${group.folder.name}\"?") },
            text = { Text(reassurance) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFolder(group.folder.id)
                        folderToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Move Chat to Folder picker dialog
    sessionToMove?.let { target ->
        MoveChatToFolderDialog(
            session = target,
            folders = folders,
            currentFolderName = target.folderId?.let { folderNameById[it] },
            onSelectFolder = { chosenFolderId ->
                onMoveSessionToFolder(target.id, chosenFolderId)
                if (chosenFolderId != null) {
                    expandedFolderIds = expandedFolderIds + chosenFolderId
                }
                sessionToMove = null
            },
            onCreateNewFolder = {
                pendingAssignSessionId = target.id
                sessionToMove = null
                showCreateFolderDialog = true
            },
            onDismiss = { sessionToMove = null },
        )
    }

    // Rename chat dialog
    sessionToRename?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToRename = null },
            title = { Text("Rename Chat") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameSession(target.id, renameDraft)
                        sessionToRename = null
                    },
                    enabled = renameDraft.trim().isNotEmpty(),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToRename = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Delete chat confirmation dialog
    sessionToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = { Text("Delete Chat?") },
            text = {
                Text("\"${target.title}\" and all of its messages will be permanently deleted from this phone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(target.id)
                        sessionToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun DrawerSectionHeader(
    title: String,
    isPinnedHeader: Boolean = false,
    topPadding: androidx.compose.ui.unit.Dp = 2.dp,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = topPadding, bottom = 3.dp),
    ) {
        if (isPinnedHeader) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun resolveFolderAccent(colorHex: String?): Color {
    val parsed = remember(colorHex) { ThemePackCodec.parseHexColor(colorHex) }
    return if (parsed != null) Color(parsed.toInt()) else MaterialTheme.colorScheme.primary
}

@Composable
private fun FolderDrawerRow(
    folder: ChatFolder,
    chatCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onNewChatInFolder: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val themeStyle = LocalLanlineThemeStyle.current
    val rowShape = themeStyle.shapeFor(14.dp)
    val accentColor = resolveFolderAccent(folder.colorHex)

    Surface(
        color = if (isExpanded) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = rowShape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .clickable(onClick = onToggleExpand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isExpanded) {
                    Icons.Rounded.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight
                },
                contentDescription = if (isExpanded) "Collapse folder" else "Expand folder",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
                tint = accentColor,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = themeStyle.shapeFor(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = chatCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Folder options",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("New chat here") },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onNewChatInFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (folder.isPinned) "Unpin folder" else "Pin to top") },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename & Color") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Remove folder",
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderIndentedSessionRow(
    folderColorHex: String?,
    content: @Composable () -> Unit,
) {
    val accent = resolveFolderAccent(folderColorHex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(accent.copy(alpha = 0.45f)),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}

@Composable
private fun EmptyFolderHintRow(
    onNewChatClick: () -> Unit,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 8.dp, top = 2.dp, bottom = 4.dp)
            .clip(themeStyle.shapeFor(10.dp))
            .clickable(onClick = onNewChatClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Empty — tap to start a chat here",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderEditorDialog(
    title: String,
    initialName: String,
    initialColorHex: String?,
    confirmLabel: String,
    onConfirm: (name: String, colorHex: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var selectedHex by remember(initialColorHex) { mutableStateOf(initialColorHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= ChatFolder.MAX_NAME_LENGTH) name = it },
                    label = { Text("Folder name") },
                    placeholder = { Text("e.g. D&D Campaign, Home Lab") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Folder color",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FolderColorPresets.all.forEach { option ->
                            val isSelected = selectedHex == option.hex
                            val dotColor = resolveFolderAccent(option.hex)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .semantics {
                                        contentDescription = "${option.label} folder color"
                                        selected = isSelected
                                    }
                                    .clickable { selectedHex = option.hex }
                                    .padding(4.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, selectedHex) },
                enabled = name.trim().isNotEmpty(),
            ) {
                Text(confirmLabel)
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
private fun MoveChatToFolderDialog(
    session: ChatSession,
    folders: List<ChatFolder>,
    currentFolderName: String?,
    onSelectFolder: (String?) -> Unit,
    onCreateNewFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = session.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))

                if (folders.isEmpty()) {
                    Text(
                        text = "You haven't created any folders yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        folders.forEach { folder ->
                            val isCurrent = session.folderId == folder.id
                            val accent = resolveFolderAccent(folder.colorHex)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isCurrent) {
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                        } else {
                                            Color.Transparent
                                        },
                                    )
                                    .clickable { onSelectFolder(folder.id) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                    tint = accent,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Current folder",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }

                if (currentFolderName != null) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectFolder(null) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOff,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Remove from \"$currentFolderName\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onCreateNewFolder)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "New Folder\u2026",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
private fun DrawerSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val shape = themeStyle.shapeFor(22.dp)
    val bgColor = if (themeStyle.isWin98) {
        Color.White
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(bgColor)
            .lanlinePanelChrome(
                style = themeStyle,
                fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                defaultRadius = 22.dp,
                sunken = themeStyle.isWin98,
            )
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search chats\u2026",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActiveStreamQuickRow(
    overlay: ActiveStreamOverlay,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onStop: () -> Unit,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val rowShape = themeStyle.shapeFor(14.dp)
    val statusText = overlay.workingLabel?.takeIf { it.isNotBlank() } ?: "Replying\u2026"

    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        },
        shape = rowShape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = overlay.sessionTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${overlay.nodeName} \u00B7 $statusText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onStop,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.StopCircle,
                    contentDescription = "Stop ${overlay.sessionTitle}",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SessionDrawerRow(
    session: ChatSession,
    isSelected: Boolean,
    isStreaming: Boolean = false,
    streamingLabel: String? = null,
    folderTag: String? = null,
    folderColorHex: String? = null,
    showPinBadge: Boolean = false,
    onClick: () -> Unit,
    onTogglePinClick: () -> Unit,
    onMoveToFolderClick: () -> Unit,
    onRenameClick: () -> Unit,
    onExportClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val themeStyle = LocalLanlineThemeStyle.current
    val rowShape = themeStyle.shapeFor(14.dp)
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        color = containerColor,
        shape = rowShape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (showPinBadge) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            modifier = Modifier.size(13.dp),
                            tint = if (isSelected && themeStyle.isWin98) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isStreaming) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = streamingLabel?.takeIf { it.isNotBlank() } ?: "Replying\u2026",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                        Text(
                            text = "\u00B7",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!folderTag.isNullOrBlank()) {
                        val folderTint = resolveFolderAccent(folderColorHex)
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = if (isSelected && themeStyle.isWin98) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                folderTint
                            },
                        )
                        Text(
                            text = folderTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected && themeStyle.isWin98) {
                                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 88.dp),
                        )
                        Text(
                            text = "\u00B7",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "${session.nodeNameSnapshot} \u00B7 ${session.modelName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected && themeStyle.isWin98) {
                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Chat options",
                        modifier = Modifier.size(18.dp),
                        tint = if (isSelected && themeStyle.isWin98) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(if (session.isPinned) "Unpin" else "Pin to top") },
                        leadingIcon = {
                            Icon(Icons.Rounded.PushPin, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onTogglePinClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to folder\u2026") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onMoveToFolderClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onRenameClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export Markdown") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Description, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onExportClick()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete",
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDeleteClick()
                        },
                    )
                }
            }
        }
    }
}

@Preview(name = "Drawer - Folders & Pins (Dark)", showBackground = true, heightDp = 720, widthDp = 316)
@Composable
fun ChatDrawerPreviewDark() {
    val folders = listOf(
        ChatFolder(
            id = "f1",
            name = "D&D Campaign",
            colorHex = "#E5A84B",
            isPinned = true,
            pinnedAt = 10L,
            updatedAt = 10L,
        ),
        ChatFolder(
            id = "f2",
            name = "Home Lab",
            colorHex = "#5B9BF8",
            isPinned = false,
            updatedAt = 8L,
        ),
    )
    val sessions = listOf(
        ChatSession(
            id = "s1",
            title = "Ravenhold Keep NPC Hooks",
            nodeId = "n1",
            nodeNameSnapshot = "5090 Desktop",
            modelName = "qwen2.5-32b-instruct",
            folderId = "f1",
            isPinned = false,
            createdAt = 1L,
            updatedAt = 9L,
        ),
        ChatSession(
            id = "s2",
            title = "Home NAS backup script in Python",
            nodeId = "n2",
            nodeNameSnapshot = "Mac Mini Hermes",
            modelName = "hermes-agent",
            folderId = "f2",
            isPinned = true,
            pinnedAt = 12L,
            createdAt = 1L,
            updatedAt = 7L,
        ),
        ChatSession(
            id = "s3",
            title = "Summarize weekend meal prep notes",
            nodeId = "n1",
            nodeNameSnapshot = "5090 Desktop",
            modelName = "qwen2.5-32b-instruct",
            createdAt = 1L,
            updatedAt = 5L,
        ),
    )
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ChatDrawerBody(
                folders = folders,
                sessions = sessions,
                totalSessionCount = sessions.size,
                searchQuery = "",
                activeSessionId = "s1",
                streamingSessionId = "s2",
                notifyOnBackgroundComplete = true,
                activeThemeName = "System Default",
                initialExpandedFolderIds = setOf("f1"),
                onSearchQueryChange = {},
                onNewChat = {},
                onSelectSession = {},
                onRenameSession = { _, _ -> },
                onExportSession = {},
                onDeleteSession = {},
                onOpenServerSettings = {},
                onOpenThemes = {},
                onToggleReplyAlerts = {},
            )
        }
    }
}

@Preview(name = "Drawer - LANline 98", showBackground = true, heightDp = 680, widthDp = 316)
@Composable
fun ChatDrawerWin98Preview() {
    val folders = listOf(
        ChatFolder(
            id = "f1",
            name = "Retro Scripts",
            colorHex = "#4CC38A",
            isPinned = true,
            pinnedAt = 10L,
            updatedAt = 10L,
        ),
    )
    val sessions = listOf(
        ChatSession(
            id = "s1",
            title = "Home NAS backup script in Python",
            nodeId = "n1",
            nodeNameSnapshot = "5090 Desktop",
            modelName = "qwen2.5-32b-instruct",
            folderId = "f1",
            createdAt = 1L,
            updatedAt = 3L,
        ),
        ChatSession(
            id = "s2",
            title = "Summarize weekend meal prep notes",
            nodeId = "n2",
            nodeNameSnapshot = "Mac Mini Hermes",
            modelName = "hermes-agent",
            isPinned = true,
            pinnedAt = 5L,
            createdAt = 1L,
            updatedAt = 2L,
        ),
    )
    LanlineTheme(themePack = BuiltInThemes.Lanline98) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ChatDrawerBody(
                folders = folders,
                sessions = sessions,
                totalSessionCount = sessions.size,
                searchQuery = "",
                activeSessionId = "s1",
                streamingSessionId = null,
                notifyOnBackgroundComplete = true,
                activeThemeName = "LANline 98",
                win98ThemeUnlocked = true,
                initialExpandedFolderIds = setOf("f1"),
                onSearchQueryChange = {},
                onNewChat = {},
                onSelectSession = {},
                onRenameSession = { _, _ -> },
                onExportSession = {},
                onDeleteSession = {},
                onOpenServerSettings = {},
                onOpenThemes = {},
                onToggleReplyAlerts = {},
            )
        }
    }
}

@Preview(name = "Drawer - Active Multi-Session (Dark)", showBackground = true, widthDp = 316, heightDp = 760)
@Composable
fun ChatDrawerActiveMultiSessionPreview() {
    val sessions = listOf(
        ChatSession(
            id = "s1",
            title = "Refactor Docker Compose stack",
            nodeId = "n2",
            nodeNameSnapshot = "Mac Mini Hermes",
            modelName = "hermes-agent",
            createdAt = 1L,
            updatedAt = 5L,
        ),
        ChatSession(
            id = "s2",
            title = "Explain Tailscale DERP relays",
            nodeId = "n1",
            nodeNameSnapshot = "5090 Desktop",
            modelName = "qwen2.5-32b-instruct",
            createdAt = 1L,
            updatedAt = 4L,
        ),
        ChatSession(
            id = "s3",
            title = "Weekend dinner ideas",
            nodeId = "n1",
            nodeNameSnapshot = "5090 Desktop",
            modelName = "qwen2.5-32b-instruct",
            createdAt = 1L,
            updatedAt = 2L,
        ),
    )
    val activeStreams = mapOf(
        "s1" to ActiveStreamOverlay(
            sessionId = "s1",
            sessionTitle = "Refactor Docker Compose stack",
            nodeName = "Mac Mini Hermes",
            messageId = "m1",
            content = "",
            reasoningContent = "",
            activityLog = emptyList(),
            thinkingDurationMs = null,
            workingLabel = "Using terminal\u2026",
        ),
        "s2" to ActiveStreamOverlay(
            sessionId = "s2",
            sessionTitle = "Explain Tailscale DERP relays",
            nodeName = "5090 Desktop",
            messageId = "m2",
            content = "DERP servers act as encrypted fallback relays...",
            reasoningContent = "",
            activityLog = emptyList(),
            thinkingDurationMs = null,
            workingLabel = null,
        ),
    )
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ChatDrawerBody(
                sessions = sessions,
                totalSessionCount = sessions.size,
                activeSessionId = "s2",
                activeStreamsBySessionId = activeStreams,
                onNewChat = {},
                onSelectSession = {},
                onStopSessionStream = {},
                onRenameSession = { _, _ -> },
                onDeleteSession = {},
                onOpenServerSettings = {},
            )
        }
    }
}

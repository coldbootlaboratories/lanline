package com.lanline.app.domain.util

import com.lanline.app.domain.model.ChatFolder
import com.lanline.app.domain.model.ChatSession

data class FolderWithSessions(
    val folder: ChatFolder,
    val sessions: List<ChatSession>,
)

data class OrganizedDrawerData(
    val pinnedFolders: List<FolderWithSessions>,
    val pinnedSessions: List<ChatSession>,
    val unpinnedFolders: List<FolderWithSessions>,
    val recentUnfiledSessions: List<ChatSession>,
) {
    val hasPinnedSection: Boolean
        get() = pinnedFolders.isNotEmpty() || pinnedSessions.isNotEmpty()
}

/**
 * Pure, deterministic organizer for the sidebar drawer:
 * - Pinned folders float to the top (sorted by pinnedAt DESC, then updatedAt DESC).
 * - Pinned chats (whether unfiled or inside a folder) appear in the top Pinned section so
 *   favorite chats stay 1 tap away even when folders are collapsed.
 * - Inside each folder, pinned chats sort to the top of that folder, followed by updatedAt DESC.
 * - Unfiled, unpinned chats appear in Recent sorted by updatedAt DESC (and any orphaned folderId
 *   gracefully falls back to Recent).
 */
object DrawerOrganizer {

    private val pinnedSessionComparator = compareByDescending<ChatSession> { it.pinnedAt ?: 0L }
        .thenByDescending { it.updatedAt }

    private val folderSessionComparator = compareByDescending<ChatSession> { it.isPinned }
        .thenByDescending { if (it.isPinned) (it.pinnedAt ?: 0L) else 0L }
        .thenByDescending { it.updatedAt }

    private val pinnedFolderComparator = compareByDescending<ChatFolder> { it.pinnedAt ?: 0L }
        .thenByDescending { it.updatedAt }
        .thenBy { it.name.lowercase() }

    private val unpinnedFolderComparator = compareByDescending<ChatFolder> { it.updatedAt }
        .thenBy { it.name.lowercase() }

    fun organize(
        folders: List<ChatFolder>,
        sessions: List<ChatSession>,
    ): OrganizedDrawerData {
        val validFolderIds = folders.mapTo(HashSet(folders.size)) { it.id }
        val sessionsByFolder = HashMap<String, MutableList<ChatSession>>()

        for (session in sessions) {
            val fid = session.folderId
            if (fid != null && fid in validFolderIds) {
                sessionsByFolder.getOrPut(fid) { mutableListOf() }.add(session)
            }
        }

        fun buildGroup(folder: ChatFolder): FolderWithSessions {
            val list = sessionsByFolder[folder.id]
                ?.sortedWith(folderSessionComparator)
                .orEmpty()
            return FolderWithSessions(folder = folder, sessions = list)
        }

        val pinnedFolders = folders
            .filter { it.isPinned }
            .sortedWith(pinnedFolderComparator)
            .map(::buildGroup)

        val unpinnedFolders = folders
            .filterNot { it.isPinned }
            .sortedWith(unpinnedFolderComparator)
            .map(::buildGroup)

        val pinnedSessions = sessions
            .filter { it.isPinned }
            .sortedWith(pinnedSessionComparator)

        val recentUnfiledSessions = sessions
            .filter { !it.isPinned && (it.folderId == null || it.folderId !in validFolderIds) }
            .sortedByDescending { it.updatedAt }

        return OrganizedDrawerData(
            pinnedFolders = pinnedFolders,
            pinnedSessions = pinnedSessions,
            unpinnedFolders = unpinnedFolders,
            recentUnfiledSessions = recentUnfiledSessions,
        )
    }
}

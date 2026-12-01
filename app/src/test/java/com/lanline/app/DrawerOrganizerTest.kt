package com.lanline.app

import com.lanline.app.domain.model.ChatFolder
import com.lanline.app.domain.model.ChatSession
import com.lanline.app.domain.util.DrawerOrganizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerOrganizerTest {

    private fun folder(
        id: String,
        name: String,
        isPinned: Boolean = false,
        pinnedAt: Long? = null,
        updatedAt: Long = 100L,
    ) = ChatFolder(
        id = id,
        name = name,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = 10L,
        updatedAt = updatedAt,
    )

    private fun session(
        id: String,
        title: String,
        folderId: String? = null,
        isPinned: Boolean = false,
        pinnedAt: Long? = null,
        updatedAt: Long = 100L,
    ) = ChatSession(
        id = id,
        title = title,
        nodeId = "n1",
        nodeNameSnapshot = "Server",
        modelName = "qwen",
        folderId = folderId,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = 10L,
        updatedAt = updatedAt,
    )

    @Test
    fun pinnedFoldersAndChatsFloatToTopInPinnedOrder() {
        val folders = listOf(
            folder("f_old", "Archive", isPinned = false, updatedAt = 100L),
            folder("f_pin1", "Work", isPinned = true, pinnedAt = 200L, updatedAt = 150L),
            folder("f_pin2", "D&D", isPinned = true, pinnedAt = 500L, updatedAt = 120L),
            folder("f_new", "Coding", isPinned = false, updatedAt = 400L),
        )
        val sessions = listOf(
            session("s_unfiled_recent", "Recent Unfiled", updatedAt = 900L),
            session("s_unfiled_old", "Older Unfiled", updatedAt = 200L),
            session("s_pinned_unfiled", "Pinned Quick Note", isPinned = true, pinnedAt = 300L, updatedAt = 100L),
            session(
                "s_pinned_in_folder",
                "Pinned Campaign Log",
                folderId = "f_pin2",
                isPinned = true,
                pinnedAt = 800L,
                updatedAt = 50L,
            ),
            session(
                "s_normal_in_folder",
                "Session 4 Notes",
                folderId = "f_pin2",
                isPinned = false,
                updatedAt = 700L,
            ),
            session("s_coding", "Compose Help", folderId = "f_new", updatedAt = 600L),
        )

        val organized = DrawerOrganizer.organize(folders, sessions)

        assertTrue(organized.hasPinnedSection)
        assertEquals(listOf("f_pin2", "f_pin1"), organized.pinnedFolders.map { it.folder.id })
        assertEquals(listOf("f_new", "f_old"), organized.unpinnedFolders.map { it.folder.id })

        // Pinned chats (including ones inside folders) appear in Pinned sorted by pinnedAt DESC
        assertEquals(listOf("s_pinned_in_folder", "s_pinned_unfiled"), organized.pinnedSessions.map { it.id })

        // Inside the folder itself, pinned chat also sorts ahead of newer unpinned chat
        val dndGroup = organized.pinnedFolders.first { it.folder.id == "f_pin2" }
        assertEquals(listOf("s_pinned_in_folder", "s_normal_in_folder"), dndGroup.sessions.map { it.id })

        // Unfiled unpinned chats land in Recent sorted by updatedAt DESC
        assertEquals(listOf("s_unfiled_recent", "s_unfiled_old"), organized.recentUnfiledSessions.map { it.id })
    }

    @Test
    fun orphanedFolderIdFallsBackGracefullyToRecent() {
        val folders = listOf(folder("f_valid", "Projects", updatedAt = 100L))
        val sessions = listOf(
            session("s_orphan", "Orphan Chat", folderId = "f_deleted", updatedAt = 500L),
            session("s_valid", "Valid Chat", folderId = "f_valid", updatedAt = 400L),
        )

        val organized = DrawerOrganizer.organize(folders, sessions)

        assertFalse(organized.hasPinnedSection)
        assertEquals(listOf("s_orphan"), organized.recentUnfiledSessions.map { it.id })
        assertEquals(listOf("s_valid"), organized.unpinnedFolders.single().sessions.map { it.id })
    }

    @Test
    fun emptyDrawerHasNoPinnedSection() {
        val organized = DrawerOrganizer.organize(emptyList(), emptyList())
        assertFalse(organized.hasPinnedSection)
        assertTrue(organized.pinnedFolders.isEmpty())
        assertTrue(organized.pinnedSessions.isEmpty())
        assertTrue(organized.unpinnedFolders.isEmpty())
        assertTrue(organized.recentUnfiledSessions.isEmpty())
    }
}

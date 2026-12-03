package com.lanline.app

import com.lanline.app.data.local.BACKUP_SCHEMA_VERSION
import com.lanline.app.data.local.BackupArchiveCodec
import com.lanline.app.data.local.BackupAttachmentRef
import com.lanline.app.data.local.BackupChatFolder
import com.lanline.app.data.local.BackupChatMessage
import com.lanline.app.data.local.BackupChatSession
import com.lanline.app.data.local.BackupCustomTheme
import com.lanline.app.data.local.BackupPreferences
import com.lanline.app.data.local.BackupPromptShortcut
import com.lanline.app.data.local.BackupRestoreMode
import com.lanline.app.data.local.BackupServerNode
import com.lanline.app.data.local.LanlineBackupArchive
import com.lanline.app.domain.model.AttachmentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class BackupArchiveSerializationTest {

    private val fixedTimeMs = Instant.parse("2026-11-30T14:05:00Z").toEpochMilli()

    private fun sampleArchive(): LanlineBackupArchive = LanlineBackupArchive(
        schemaVersion = BACKUP_SCHEMA_VERSION,
        exportedAtMillis = fixedTimeMs,
        preferences = BackupPreferences(
            lastNodeId = "n1",
            lastModelName = "qwen2.5-32b",
            useDynamicColor = true,
            tailscaleHostname = "lanline-android",
            activeThemeId = "custom-t1",
            win98ThemeUnlocked = true,
        ),
        nodes = listOf(
            BackupServerNode(
                id = "n1",
                name = "5090 Desktop",
                baseUrl = "http://100.64.1.20:1234/v1",
                localWifiUrl = "http://192.168.1.50:1234/v1",
                defaultSystemPrompt = "Be concise.",
                defaultTemperature = 0.4,
                defaultMaxTokens = 2048,
                cachedModelsJson = """["qwen2.5-32b"]""",
                createdAt = 100L,
                updatedAt = 200L,
            ),
            BackupServerNode(
                id = "n2",
                name = "Mac Mini Hermes",
                baseUrl = "http://100.64.1.60:8642/v1",
                createdAt = 110L,
                updatedAt = 210L,
            ),
        ),
        folders = listOf(
            BackupChatFolder(
                id = "f1",
                name = "Work Projects",
                colorHex = "#5B9BF8",
                isPinned = true,
                pinnedAt = 250L,
                createdAt = 150L,
                updatedAt = 260L,
            ),
            BackupChatFolder(
                id = "f2",
                name = "D&D Campaign",
                colorHex = "#E5A84B",
                isPinned = false,
                pinnedAt = null,
                createdAt = 160L,
                updatedAt = 270L,
            ),
        ),
        sessions = listOf(
            BackupChatSession(
                id = "s1",
                title = "Existing chat",
                nodeId = "n1",
                nodeNameSnapshot = "5090 Desktop",
                modelName = "qwen2.5-32b",
                folderId = "f1",
                isPinned = true,
                pinnedAt = 390L,
                createdAt = 300L,
                updatedAt = 400L,
            ),
            BackupChatSession(
                id = "s2",
                title = "Missing chat",
                nodeId = "n2",
                nodeNameSnapshot = "Mac Mini Hermes",
                modelName = "hermes-agent",
                folderId = "f2",
                isPinned = false,
                pinnedAt = null,
                createdAt = 500L,
                updatedAt = 600L,
            ),
        ),
        messages = listOf(
            BackupChatMessage(
                id = "m1",
                sessionId = "s1",
                role = "USER",
                content = "Hello existing",
                attachments = listOf(
                    BackupAttachmentRef(
                        id = "att1",
                        type = AttachmentType.IMAGE,
                        displayName = "photo.jpg",
                        mimeType = "image/jpeg",
                        archiveFileName = "att1.jpg",
                        byteSize = 1024L,
                    ),
                ),
                status = "COMPLETE",
                createdAt = 301L,
                orderIndex = 0,
            ),
            BackupChatMessage(
                id = "m2",
                sessionId = "s2",
                role = "USER",
                content = "Hello new",
                finishReason = "length",
                promptTokens = 820,
                completionTokens = 512,
                generationDurationMs = 9_400L,
                attachments = listOf(
                    BackupAttachmentRef(
                        id = "att2",
                        type = AttachmentType.TEXT_FILE,
                        displayName = "doc.pdf",
                        mimeType = "application/pdf",
                        archiveFileName = "att2.txt",
                        byteSize = 2048L,
                        charCount = 500,
                        pageCount = 2,
                    ),
                ),
                status = "COMPLETE",
                createdAt = 501L,
                orderIndex = 0,
            ),
            BackupChatMessage(
                id = "m_orphan",
                sessionId = "s_missing",
                role = "USER",
                content = "Orphan message",
                status = "COMPLETE",
                createdAt = 700L,
                orderIndex = 0,
            ),
        ),
        promptShortcuts = listOf(
            BackupPromptShortcut(
                id = "ps1",
                title = "Summarize",
                promptText = "Summarize this:",
                createdAt = 10L,
                updatedAt = 20L,
            ),
            BackupPromptShortcut(
                id = "ps2",
                title = "Hermes Check",
                promptText = "Check disk usage on Mac Mini.",
                createdAt = 30L,
                updatedAt = 40L,
            ),
        ),
        customThemes = listOf(
            BackupCustomTheme(
                id = "custom-t1",
                name = "Tavern Hearth",
                author = "User",
                description = "Warm D&D tavern",
                themeJson = """{"name":"Tavern Hearth","colors":{"background":"#1B1713"}}""",
                createdAt = 50L,
                updatedAt = 60L,
            ),
            BackupCustomTheme(
                id = "custom-t2",
                name = "CRT Green",
                author = "User",
                description = "Retro monitor",
                themeJson = """{"name":"CRT Green","colors":{"background":"#07120B"}}""",
                createdAt = 70L,
                updatedAt = 80L,
            ),
        ),
    )

    @Test
    fun encodeAndDecode_roundTripsCleanly() {
        val archive = sampleArchive()
        val raw = BackupArchiveCodec.encode(archive)
        val decoded = BackupArchiveCodec.decode(raw)
        assertEquals(archive, decoded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun decode_rejectsNewerUnsupportedSchemaVersion() {
        val futureJson = """{"schemaVersion":999,"exportedAtMillis":12345}"""
        BackupArchiveCodec.decode(futureJson)
    }

    @Test
    fun validateSafeAttachmentFilename_blocksTraversalAndInvalidNames() {
        assertEquals("abc-123_45.jpg", BackupArchiveCodec.validateSafeAttachmentFilename("abc-123_45.jpg"))
        assertNull(BackupArchiveCodec.validateSafeAttachmentFilename("../evil.jpg"))
        assertNull(BackupArchiveCodec.validateSafeAttachmentFilename("nested/file.jpg"))
        assertNull(BackupArchiveCodec.validateSafeAttachmentFilename("nested\\file.jpg"))
        assertNull(BackupArchiveCodec.validateSafeAttachmentFilename(".."))
        assertNull(BackupArchiveCodec.validateSafeAttachmentFilename(""))
        assertNull(BackupArchiveCodec.validateSafeAttachmentFilename("has space.jpg"))
    }

    @Test
    fun suggestBackupFilename_formatsDateCleanly() {
        assertEquals(
            "lanline-backup-2026-11-30.zip",
            BackupArchiveCodec.suggestBackupFilename(fixedTimeMs, ZoneOffset.UTC),
        )
    }

    @Test
    fun decode_supportsLegacyV1ArchiveWithoutPromptShortcuts() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "appName": "LANline",
              "exportedAtMillis": 1700000000000,
              "nodes": [],
              "sessions": [],
              "messages": []
            }
        """.trimIndent()
        val decoded = BackupArchiveCodec.decode(v1Json)
        assertEquals(1, decoded.schemaVersion)
        assertTrue(decoded.folders.isEmpty())
        assertTrue(decoded.promptShortcuts.isEmpty())
        assertTrue(decoded.customThemes.isEmpty())
        val summary = BackupArchiveCodec.buildPreviewSummary(decoded)
        assertEquals(0, summary.folderCount)
        assertEquals(0, summary.promptShortcutCount)
        assertEquals(0, summary.customThemeCount)
    }

    @Test
    fun decode_supportsLegacyV3ArchiveWithoutFoldersOrPinFields() {
        val v3Json = """
            {
              "schemaVersion": 3,
              "appName": "LANline",
              "exportedAtMillis": 1700000000000,
              "nodes": [],
              "sessions": [
                {
                  "id": "s_old",
                  "title": "Legacy chat",
                  "nodeNameSnapshot": "Desktop",
                  "modelName": "qwen",
                  "createdAt": 100,
                  "updatedAt": 200
                }
              ],
              "messages": []
            }
        """.trimIndent()
        val decoded = BackupArchiveCodec.decode(v3Json)
        assertEquals(3, decoded.schemaVersion)
        assertTrue(decoded.folders.isEmpty())
        val session = decoded.sessions.single()
        assertNull(session.folderId)
        assertEquals(false, session.isPinned)
        assertNull(session.pinnedAt)
    }

    @Test
    fun planRestore_mergeOnlyAddsMissingNodesFoldersSessionsShortcutsAndThemes() {
        val plan = BackupArchiveCodec.planRestore(
            archive = sampleArchive(),
            mode = BackupRestoreMode.MERGE,
            existingNodeIds = setOf("n1"),
            existingFolderIds = setOf("f1"),
            existingSessionIds = setOf("s1"),
            existingShortcutIds = setOf("ps1"),
            existingThemeIds = setOf("custom-t1"),
        )
        assertEquals(listOf("n2"), plan.nodesToInsert.map { it.id })
        assertEquals(listOf("f2"), plan.foldersToInsert.map { it.id })
        assertEquals(listOf("s2"), plan.sessionsToInsert.map { it.id })
        assertEquals(listOf("m2"), plan.messagesToInsert.map { it.id })
        assertEquals(listOf("ps2"), plan.promptShortcutsToInsert.map { it.id })
        assertEquals(listOf("custom-t2"), plan.customThemesToInsert.map { it.id })
        assertEquals(setOf("att2.txt"), plan.requiredAttachmentFiles)
    }

    @Test
    fun planRestore_replaceIncludesAllValidFoldersSessionsShortcutsThemesAndDropsOrphans() {
        val plan = BackupArchiveCodec.planRestore(
            archive = sampleArchive(),
            mode = BackupRestoreMode.REPLACE,
            existingNodeIds = setOf("n1"),
            existingFolderIds = setOf("f1"),
            existingSessionIds = setOf("s1"),
            existingShortcutIds = setOf("ps1"),
            existingThemeIds = setOf("custom-t1"),
        )
        assertEquals(listOf("n1", "n2"), plan.nodesToInsert.map { it.id })
        assertEquals(listOf("f1", "f2"), plan.foldersToInsert.map { it.id })
        assertEquals(listOf("s1", "s2"), plan.sessionsToInsert.map { it.id })
        assertEquals(listOf("m1", "m2"), plan.messagesToInsert.map { it.id })
        assertEquals(listOf("ps1", "ps2"), plan.promptShortcutsToInsert.map { it.id })
        assertEquals(listOf("custom-t1", "custom-t2"), plan.customThemesToInsert.map { it.id })
        assertTrue(plan.requiredAttachmentFiles.containsAll(setOf("att1.jpg", "att2.txt")))
    }
}

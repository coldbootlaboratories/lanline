package com.lanline.app.data.local

import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.RoutingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val BACKUP_SCHEMA_VERSION = 4
const val BACKUP_MANIFEST_ENTRY = "backup.json"
const val BACKUP_ATTACHMENTS_PREFIX = "attachments/"

@Serializable
data class LanlineBackupArchive(
    val schemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val appName: String = "LANline",
    val exportedAtMillis: Long,
    val preferences: BackupPreferences = BackupPreferences(),
    val nodes: List<BackupServerNode> = emptyList(),
    val folders: List<BackupChatFolder> = emptyList(),
    val sessions: List<BackupChatSession> = emptyList(),
    val messages: List<BackupChatMessage> = emptyList(),
    val promptShortcuts: List<BackupPromptShortcut> = emptyList(),
    val customThemes: List<BackupCustomTheme> = emptyList(),
)

@Serializable
data class BackupChatFolder(
    val id: String,
    val name: String,
    val colorHex: String? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupCustomTheme(
    val id: String,
    val name: String,
    val author: String = "",
    val description: String = "",
    val themeJson: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupPromptShortcut(
    val id: String,
    val title: String,
    val promptText: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupPreferences(
    val lastNodeId: String? = null,
    val lastModelName: String? = null,
    val useDynamicColor: Boolean = false,
    val tailscaleHostname: String = UserPreferences.DEFAULT_TAILSCALE_HOSTNAME,
    val activeThemeId: String? = null,
    val win98ThemeUnlocked: Boolean = false,
)

@Serializable
data class BackupServerNode(
    val id: String,
    val name: String,
    val baseUrl: String,
    val localWifiUrl: String? = null,
    val routingMode: String = RoutingMode.AUTO.name,
    val defaultSystemPrompt: String? = null,
    val defaultTemperature: Double? = null,
    val defaultMaxTokens: Int? = null,
    val wakeMacAddress: String? = null,
    val wakeWebhookUrl: String? = null,
    val cachedModelsJson: String = "[]",
    val lastCheckedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupChatSession(
    val id: String,
    val title: String,
    val nodeId: String? = null,
    val nodeNameSnapshot: String = "",
    val modelName: String = "",
    val systemPromptOverride: String? = null,
    val temperatureOverride: Double? = null,
    val maxTokensOverride: Int? = null,
    val folderId: String? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupChatMessage(
    val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val reasoningContent: String? = null,
    val activityLog: String? = null,
    val thinkingDurationMs: Long? = null,
    val finishReason: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val generationDurationMs: Long? = null,
    val attachments: List<BackupAttachmentRef> = emptyList(),
    val status: String,
    val errorMessage: String? = null,
    val createdAt: Long = 0L,
    val orderIndex: Int = 0,
)

@Serializable
data class BackupAttachmentRef(
    val id: String,
    val type: AttachmentType,
    val displayName: String,
    val mimeType: String,
    val archiveFileName: String,
    val byteSize: Long = 0L,
    val charCount: Int? = null,
    val wasTruncated: Boolean = false,
    val pageCount: Int? = null,
)

enum class BackupRestoreMode {
    MERGE,
    REPLACE,
}

data class BackupPreviewSummary(
    val schemaVersion: Int,
    val exportedAtMillis: Long,
    val nodeCount: Int,
    val folderCount: Int = 0,
    val sessionCount: Int,
    val messageCount: Int,
    val attachmentCount: Int,
    val promptShortcutCount: Int = 0,
    val customThemeCount: Int = 0,
)

data class BackupExportResult(
    val nodeCount: Int,
    val folderCount: Int = 0,
    val sessionCount: Int,
    val messageCount: Int,
    val attachmentCount: Int,
    val promptShortcutCount: Int = 0,
    val customThemeCount: Int = 0,
    val archiveByteSize: Long,
)

data class BackupRestoreResult(
    val nodesRestored: Int,
    val foldersRestored: Int = 0,
    val sessionsRestored: Int,
    val messagesRestored: Int,
    val attachmentsRestored: Int,
    val promptShortcutsRestored: Int = 0,
    val customThemesRestored: Int = 0,
    val mode: BackupRestoreMode,
)

data class RestorePlan(
    val nodesToInsert: List<BackupServerNode>,
    val foldersToInsert: List<BackupChatFolder> = emptyList(),
    val sessionsToInsert: List<BackupChatSession>,
    val messagesToInsert: List<BackupChatMessage>,
    val promptShortcutsToInsert: List<BackupPromptShortcut> = emptyList(),
    val customThemesToInsert: List<BackupCustomTheme> = emptyList(),
    val requiredAttachmentFiles: Set<String>,
)

object BackupArchiveCodec {

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = true
    }

    fun encode(archive: LanlineBackupArchive): String = json.encodeToString(archive)

    fun decode(rawJson: String): LanlineBackupArchive {
        val parsed = json.decodeFromString<LanlineBackupArchive>(rawJson)
        require(parsed.schemaVersion in 1..BACKUP_SCHEMA_VERSION) {
            "This backup was created by a newer version of LANline (schema v${parsed.schemaVersion}). Please update LANline first."
        }
        return parsed
    }

    fun suggestBackupFilename(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateStamp = DATE_FORMATTER.format(Instant.ofEpochMilli(nowMillis).atZone(zoneId))
        return "lanline-backup-$dateStamp.zip"
    }

    /**
     * Ensures a zip attachment filename is a flat, safe single-segment filename without
     * path separators or traversal segments.
     */
    fun validateSafeAttachmentFilename(rawName: String?): String? {
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 128) return null
        if (trimmed == "." || trimmed == "..") return null
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains("..")) return null
        if (!trimmed.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }) return null
        return trimmed
    }

    fun buildPreviewSummary(
        archive: LanlineBackupArchive,
        availableAttachmentFiles: Set<String>? = null,
    ): BackupPreviewSummary {
        val referenced = archive.messages
            .flatMap { it.attachments }
            .mapNotNull { validateSafeAttachmentFilename(it.archiveFileName) }
            .toSet()
        val attachmentCount = if (availableAttachmentFiles != null) {
            referenced.count { it in availableAttachmentFiles }
        } else {
            referenced.size
        }
        return BackupPreviewSummary(
            schemaVersion = archive.schemaVersion,
            exportedAtMillis = archive.exportedAtMillis,
            nodeCount = archive.nodes.size,
            folderCount = archive.folders.size,
            sessionCount = archive.sessions.size,
            messageCount = archive.messages.size,
            attachmentCount = attachmentCount,
            promptShortcutCount = archive.promptShortcuts.size,
            customThemeCount = archive.customThemes.size,
        )
    }

    /**
     * Computes exactly which nodes, folders, sessions, messages, shortcuts, custom themes, and
     * attachment files should be applied for [mode]. In [BackupRestoreMode.MERGE], existing
     * sessions are preserved untouched so chronological message order cannot be corrupted.
     */
    fun planRestore(
        archive: LanlineBackupArchive,
        mode: BackupRestoreMode,
        existingNodeIds: Set<String>,
        existingSessionIds: Set<String>,
        existingShortcutIds: Set<String> = emptySet(),
        existingThemeIds: Set<String> = emptySet(),
        existingFolderIds: Set<String> = emptySet(),
    ): RestorePlan {
        val distinctNodes = archive.nodes.distinctBy { it.id }
        val distinctFolders = archive.folders.distinctBy { it.id }
        val distinctSessions = archive.sessions.distinctBy { it.id }
        val distinctShortcuts = archive.promptShortcuts.distinctBy { it.id }
        val distinctThemes = archive.customThemes.distinctBy { it.id }

        val nodesToInsert = when (mode) {
            BackupRestoreMode.REPLACE -> distinctNodes
            BackupRestoreMode.MERGE -> distinctNodes.filter { it.id !in existingNodeIds }
        }

        val foldersToInsert = when (mode) {
            BackupRestoreMode.REPLACE -> distinctFolders
            BackupRestoreMode.MERGE -> distinctFolders.filter { it.id !in existingFolderIds }
        }

        val sessionsToInsert = when (mode) {
            BackupRestoreMode.REPLACE -> distinctSessions
            BackupRestoreMode.MERGE -> distinctSessions.filter { it.id !in existingSessionIds }
        }

        val promptShortcutsToInsert = when (mode) {
            BackupRestoreMode.REPLACE -> distinctShortcuts
            BackupRestoreMode.MERGE -> distinctShortcuts.filter { it.id !in existingShortcutIds }
        }

        val customThemesToInsert = when (mode) {
            BackupRestoreMode.REPLACE -> distinctThemes
            BackupRestoreMode.MERGE -> distinctThemes.filter { it.id !in existingThemeIds }
        }

        val targetSessionIds = sessionsToInsert.map { it.id }.toSet()
        val messagesToInsert = archive.messages
            .distinctBy { it.id }
            .filter { it.sessionId in targetSessionIds }

        val requiredFiles = messagesToInsert
            .flatMap { it.attachments }
            .mapNotNull { validateSafeAttachmentFilename(it.archiveFileName) }
            .toSet()

        return RestorePlan(
            nodesToInsert = nodesToInsert,
            foldersToInsert = foldersToInsert,
            sessionsToInsert = sessionsToInsert,
            messagesToInsert = messagesToInsert,
            promptShortcutsToInsert = promptShortcutsToInsert,
            customThemesToInsert = customThemesToInsert,
            requiredAttachmentFiles = requiredFiles,
        )
    }
}

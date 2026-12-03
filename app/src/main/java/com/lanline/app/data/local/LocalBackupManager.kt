package com.lanline.app.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.lanline.app.domain.model.ChatAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Creates and restores portable offline `.zip` backups of LANline's Room database,
 * saved attachments, and non-sensitive UI preferences.
 *
 * Security invariant: encrypted server API keys ([ApiKeyStore]) and Tailscale auth state
 * are NEVER exported into backup archives.
 */
class LocalBackupManager(
    context: Context,
    private val database: AppDatabase,
    private val userPrefsStore: UserPrefsStore,
    private val attachmentStorage: AttachmentStorageManager,
) {
    private val appContext = context.applicationContext

    suspend fun exportBackup(destinationUri: Uri): Result<BackupExportResult> =
        withContext(Dispatchers.IO + NonCancellable) {
        runCatching {
            val nodes = database.serverNodeDao().getAll()
            val folders = database.chatFolderDao().getAll()
            val sessions = database.chatSessionDao().getAll()
            val messages = database.chatMessageDao().getAll()
            val shortcuts = database.promptShortcutDao().getAll()
            val customThemes = database.customThemeDao().getAll()
            val prefs = userPrefsStore.preferences.first()

            val attachmentsDir = attachmentStorage.getAttachmentsDirectory()
            val rootCanonical = attachmentsDir.canonicalFile
            val filesToPack = LinkedHashMap<String, File>()

            val backupMessages = messages.map { entity ->
                val decoded = AttachmentStorageManager.decodeAttachments(entity.attachmentsJson)
                val refs = decoded.mapNotNull { att ->
                    val file = File(att.localPath)
                    val safeName = BackupArchiveCodec.validateSafeAttachmentFilename(file.name)
                        ?: return@mapNotNull null
                    val canonical = runCatching { file.canonicalFile }.getOrNull()
                    if (canonical != null && canonical.parentFile == rootCanonical && canonical.isFile) {
                        filesToPack[safeName] = canonical
                    }
                    BackupAttachmentRef(
                        id = att.id,
                        type = att.type,
                        displayName = att.displayName,
                        mimeType = att.mimeType,
                        archiveFileName = safeName,
                        byteSize = att.byteSize,
                        charCount = att.charCount,
                        wasTruncated = att.wasTruncated,
                        pageCount = att.pageCount,
                    )
                }
                BackupChatMessage(
                    id = entity.id,
                    sessionId = entity.sessionId,
                    role = entity.role,
                    content = entity.content,
                    reasoningContent = entity.reasoningContent,
                    activityLog = entity.activityLog,
                    thinkingDurationMs = entity.thinkingDurationMs,
                    finishReason = entity.finishReason,
                    promptTokens = entity.promptTokens,
                    completionTokens = entity.completionTokens,
                    generationDurationMs = entity.generationDurationMs,
                    attachments = refs,
                    status = entity.status,
                    errorMessage = entity.errorMessage,
                    createdAt = entity.createdAt,
                    orderIndex = entity.orderIndex,
                )
            }

            val archive = LanlineBackupArchive(
                schemaVersion = BACKUP_SCHEMA_VERSION,
                exportedAtMillis = System.currentTimeMillis(),
                preferences = BackupPreferences(
                    lastNodeId = prefs.lastNodeId,
                    lastModelName = prefs.lastModelName,
                    useDynamicColor = prefs.useDynamicColor,
                    tailscaleHostname = prefs.tailscaleHostname,
                    activeThemeId = prefs.activeThemeId,
                    win98ThemeUnlocked = prefs.win98ThemeUnlocked,
                ),
                nodes = nodes.map { it.toBackup() },
                folders = folders.map { it.toBackup() },
                sessions = sessions.map { it.toBackup() },
                messages = backupMessages,
                promptShortcuts = shortcuts.map { it.toBackup() },
                customThemes = customThemes.map { it.toBackup() },
            )

            val manifestBytes = BackupArchiveCodec.encode(archive).toByteArray(StandardCharsets.UTF_8)

            val outStream = appContext.contentResolver.openOutputStream(destinationUri)
                ?: error("Could not open that location to save the backup.")

            var bytesWritten = 0L
            outStream.use { rawOut ->
                val countingOut = CountingOutputStream(rawOut)
                ZipOutputStream(countingOut).use { zip ->
                    zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
                    zip.write(manifestBytes)
                    zip.closeEntry()

                    filesToPack.forEach { (safeName, file) ->
                        zip.putNextEntry(ZipEntry("$BACKUP_ATTACHMENTS_PREFIX$safeName"))
                        file.inputStream().use { input ->
                            input.copyTo(zip)
                        }
                        zip.closeEntry()
                    }
                }
                bytesWritten = countingOut.count
            }

            BackupExportResult(
                nodeCount = nodes.size,
                folderCount = folders.size,
                sessionCount = sessions.size,
                messageCount = messages.size,
                attachmentCount = filesToPack.size,
                promptShortcutCount = shortcuts.size,
                customThemeCount = customThemes.size,
                archiveByteSize = bytesWritten,
            )
        }
    }

    suspend fun inspectBackup(sourceUri: Uri): Result<BackupPreviewSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val inspected = readBackupSource(sourceUri, extractDir = null)
            BackupArchiveCodec.buildPreviewSummary(
                archive = inspected.archive,
                availableAttachmentFiles = inspected.attachmentFileNames,
            )
        }
    }

    suspend fun restoreBackup(
        sourceUri: Uri,
        mode: BackupRestoreMode,
    ): Result<BackupRestoreResult> = withContext(Dispatchers.IO + NonCancellable) {
        val stagingDir = File(appContext.cacheDir, "restore_staging_${UUID.randomUUID()}")
        try {
            stagingDir.mkdirs()
            val extracted = readBackupSource(sourceUri, extractDir = stagingDir)
            val archive = extracted.archive

            val existingNodeIds = database.serverNodeDao().getAll().map { it.id }.toSet()
            val existingFolderIds = database.chatFolderDao().getAll().map { it.id }.toSet()
            val existingSessionIds = database.chatSessionDao().getAll().map { it.id }.toSet()
            val existingShortcutIds = database.promptShortcutDao().getAll().map { it.id }.toSet()
            val existingThemeIds = database.customThemeDao().getAll().map { it.id }.toSet()

            val plan = BackupArchiveCodec.planRestore(
                archive = archive,
                mode = mode,
                existingNodeIds = existingNodeIds,
                existingSessionIds = existingSessionIds,
                existingShortcutIds = existingShortcutIds,
                existingThemeIds = existingThemeIds,
                existingFolderIds = existingFolderIds,
            )

            val attachmentsDir = attachmentStorage.getAttachmentsDirectory()
            val nodeEntities = plan.nodesToInsert.map { it.toEntity() }
            val folderEntities = plan.foldersToInsert.map { it.toEntity() }
            val sessionEntities = plan.sessionsToInsert.map { it.toEntity() }
            val messageEntities = plan.messagesToInsert.map { it.toEntity(attachmentsDir) }
            val shortcutEntities = plan.promptShortcutsToInsert.map { it.toEntity() }
            val themeEntities = plan.customThemesToInsert.map { it.toEntity() }
            val shouldReplaceShortcuts = mode == BackupRestoreMode.REPLACE &&
                (archive.schemaVersion >= 2 || shortcutEntities.isNotEmpty())
            val shouldReplaceThemes = mode == BackupRestoreMode.REPLACE &&
                (archive.schemaVersion >= 3 || themeEntities.isNotEmpty())
            val shouldReplaceFolders = mode == BackupRestoreMode.REPLACE &&
                (archive.schemaVersion >= 4 || folderEntities.isNotEmpty())

            database.withTransaction {
                if (mode == BackupRestoreMode.REPLACE) {
                    database.chatMessageDao().deleteAll()
                    database.chatSessionDao().deleteAll()
                    if (shouldReplaceFolders) {
                        database.chatFolderDao().deleteAll()
                    }
                    database.serverNodeDao().deleteAll()
                    if (shouldReplaceShortcuts) {
                        database.promptShortcutDao().deleteAll()
                    }
                    if (shouldReplaceThemes) {
                        database.customThemeDao().deleteAll()
                    }
                    if (nodeEntities.isNotEmpty()) database.serverNodeDao().upsertAll(nodeEntities)
                    if (folderEntities.isNotEmpty()) database.chatFolderDao().upsertAll(folderEntities)
                    if (sessionEntities.isNotEmpty()) database.chatSessionDao().upsertAll(sessionEntities)
                    if (messageEntities.isNotEmpty()) database.chatMessageDao().upsertAll(messageEntities)
                    if (shortcutEntities.isNotEmpty()) database.promptShortcutDao().upsertAll(shortcutEntities)
                    if (themeEntities.isNotEmpty()) database.customThemeDao().upsertAll(themeEntities)
                } else {
                    if (nodeEntities.isNotEmpty()) database.serverNodeDao().insertIgnoreAll(nodeEntities)
                    if (folderEntities.isNotEmpty()) database.chatFolderDao().insertIgnoreAll(folderEntities)
                    if (sessionEntities.isNotEmpty()) database.chatSessionDao().insertIgnoreAll(sessionEntities)
                    if (messageEntities.isNotEmpty()) database.chatMessageDao().insertIgnoreAll(messageEntities)
                    if (shortcutEntities.isNotEmpty()) database.promptShortcutDao().insertIgnoreAll(shortcutEntities)
                    if (themeEntities.isNotEmpty()) database.customThemeDao().insertIgnoreAll(themeEntities)
                }
            }

            // Copy attachment files only after Room commits cleanly.
            if (mode == BackupRestoreMode.REPLACE) {
                attachmentStorage.clearAllAttachments()
            }

            var attachmentsRestored = 0
            plan.requiredAttachmentFiles.forEach { safeName ->
                val staged = File(stagingDir, safeName)
                if (staged.exists() && staged.isFile) {
                    val dest = File(attachmentsDir, safeName)
                    if (mode == BackupRestoreMode.REPLACE || !dest.exists()) {
                        staged.inputStream().use { input ->
                            FileOutputStream(dest).use { output ->
                                input.copyTo(output)
                            }
                        }
                        attachmentsRestored++
                    }
                }
            }

            // Restore non-sensitive preferences (never touch Tailscale sign-in or API keys).
            val currentPrefs = userPrefsStore.preferences.first()
            if (mode == BackupRestoreMode.REPLACE) {
                userPrefsStore.setUseDynamicColor(archive.preferences.useDynamicColor)
                userPrefsStore.setTailscaleHostname(archive.preferences.tailscaleHostname)
                userPrefsStore.setLastSelection(
                    nodeId = archive.preferences.lastNodeId,
                    modelName = archive.preferences.lastModelName,
                )
                if (archive.schemaVersion >= 3) {
                    userPrefsStore.setWin98ThemeUnlocked(archive.preferences.win98ThemeUnlocked)
                    userPrefsStore.setActiveThemeId(archive.preferences.activeThemeId)
                }
            } else {
                if (currentPrefs.lastNodeId.isNullOrBlank() && !archive.preferences.lastNodeId.isNullOrBlank()) {
                    userPrefsStore.setLastSelection(
                        nodeId = archive.preferences.lastNodeId,
                        modelName = archive.preferences.lastModelName,
                    )
                }
                if (archive.preferences.win98ThemeUnlocked) {
                    userPrefsStore.setWin98ThemeUnlocked(true)
                }
            }

            if (shouldReplaceShortcuts || shortcutEntities.isNotEmpty()) {
                userPrefsStore.setHasSeededPromptShortcuts(true)
            }

            Result.success(
                BackupRestoreResult(
                    nodesRestored = nodeEntities.size,
                    foldersRestored = folderEntities.size,
                    sessionsRestored = sessionEntities.size,
                    messagesRestored = messageEntities.size,
                    attachmentsRestored = attachmentsRestored,
                    promptShortcutsRestored = shortcutEntities.size,
                    customThemesRestored = themeEntities.size,
                    mode = mode,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.message ?: "Could not restore backup.", t))
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private data class ReadBackupResult(
        val archive: LanlineBackupArchive,
        val attachmentFileNames: Set<String>,
    )

    private fun readBackupSource(
        sourceUri: Uri,
        extractDir: File?,
    ): ReadBackupResult {
        val rawStream = appContext.contentResolver.openInputStream(sourceUri)
            ?: error("Could not open that backup file.")

        BufferedInputStream(rawStream).use { buffered ->
            buffered.mark(8)
            val header = ByteArray(4)
            val headerRead = buffered.read(header)
            buffered.reset()

            if (headerRead <= 0) {
                error("That backup file is empty.")
            }

            val looksLikePlainJson = header.take(headerRead)
                .firstOrNull { !it.toInt().toChar().isWhitespace() }
                ?.toInt()?.toChar() == '{'

            if (looksLikePlainJson) {
                val jsonBytes = readBoundedStream(buffered, MAX_MANIFEST_BYTES)
                    ?: error("Backup JSON is too large to read.")
                val archive = BackupArchiveCodec.decode(String(jsonBytes, StandardCharsets.UTF_8))
                return ReadBackupResult(archive = archive, attachmentFileNames = emptySet())
            }

            var manifestText: String? = null
            val attachmentNames = LinkedHashSet<String>()
            var totalBytesExtracted = 0L

            ZipInputStream(buffered).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val entryName = entry.name.replace('\\', '/')
                        when {
                            entryName == BACKUP_MANIFEST_ENTRY -> {
                                val bytes = readBoundedStream(zip, MAX_MANIFEST_BYTES)
                                    ?: error("Backup manifest is unexpectedly large.")
                                totalBytesExtracted += bytes.size
                                if (totalBytesExtracted > MAX_TOTAL_RESTORE_BYTES) {
                                    error("Backup archive exceeds maximum supported size.")
                                }
                                manifestText = String(bytes, StandardCharsets.UTF_8)
                            }

                            entryName.startsWith(BACKUP_ATTACHMENTS_PREFIX) -> {
                                val rawFileName = entryName.removePrefix(BACKUP_ATTACHMENTS_PREFIX)
                                val safeName = BackupArchiveCodec.validateSafeAttachmentFilename(rawFileName)
                                if (safeName != null) {
                                    attachmentNames.add(safeName)
                                    if (extractDir != null) {
                                        val outFile = File(extractDir, safeName)
                                        val written = copyBounded(
                                            input = zip,
                                            outputFile = outFile,
                                            maxSingleBytes = MAX_SINGLE_ATTACHMENT_BYTES,
                                            remainingTotalBytes = MAX_TOTAL_RESTORE_BYTES - totalBytesExtracted,
                                        )
                                        totalBytesExtracted += written
                                    }
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            val rawManifest = manifestText
                ?: error("This file doesn't look like a LANline backup (missing backup.json).")
            val archive = BackupArchiveCodec.decode(rawManifest)
            return ReadBackupResult(archive = archive, attachmentFileNames = attachmentNames)
        }
    }

    private fun readBoundedStream(input: java.io.InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16_384)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun copyBounded(
        input: java.io.InputStream,
        outputFile: File,
        maxSingleBytes: Long,
        remainingTotalBytes: Long,
    ): Long {
        val limit = minOf(maxSingleBytes, remainingTotalBytes)
        if (limit <= 0L) error("Backup archive exceeds maximum supported size.")
        var total = 0L
        val buf = ByteArray(16_384)
        FileOutputStream(outputFile).use { fos ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > limit) {
                    error("Backup archive exceeds maximum supported size.")
                }
                fos.write(buf, 0, read)
            }
        }
        return total
    }

    private class CountingOutputStream(
        private val delegate: java.io.OutputStream,
    ) : java.io.OutputStream() {
        var count: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            count += len
        }

        override fun flush() = delegate.flush()
        override fun close() = delegate.close()
    }

    private fun ServerNodeEntity.toBackup() = BackupServerNode(
        id = id,
        name = name,
        baseUrl = baseUrl,
        localWifiUrl = localWifiUrl,
        routingMode = routingMode,
        defaultSystemPrompt = defaultSystemPrompt,
        defaultTemperature = defaultTemperature,
        defaultMaxTokens = defaultMaxTokens,
        wakeMacAddress = wakeMacAddress,
        wakeWebhookUrl = wakeWebhookUrl,
        cachedModelsJson = cachedModelsJson,
        lastCheckedAt = lastCheckedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun BackupServerNode.toEntity() = ServerNodeEntity(
        id = id,
        name = name,
        baseUrl = baseUrl,
        localWifiUrl = localWifiUrl,
        routingMode = routingMode,
        defaultSystemPrompt = defaultSystemPrompt,
        defaultTemperature = defaultTemperature,
        defaultMaxTokens = defaultMaxTokens,
        wakeMacAddress = wakeMacAddress,
        wakeWebhookUrl = wakeWebhookUrl,
        cachedModelsJson = cachedModelsJson,
        lastCheckedAt = lastCheckedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun ChatFolderEntity.toBackup() = BackupChatFolder(
        id = id,
        name = name,
        colorHex = colorHex,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun BackupChatFolder.toEntity() = ChatFolderEntity(
        id = id,
        name = name,
        colorHex = colorHex,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun ChatSessionEntity.toBackup() = BackupChatSession(
        id = id,
        title = title,
        nodeId = nodeId,
        nodeNameSnapshot = nodeNameSnapshot,
        modelName = modelName,
        systemPromptOverride = systemPromptOverride,
        temperatureOverride = temperatureOverride,
        maxTokensOverride = maxTokensOverride,
        folderId = folderId,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun BackupChatSession.toEntity() = ChatSessionEntity(
        id = id,
        title = title,
        nodeId = nodeId,
        nodeNameSnapshot = nodeNameSnapshot,
        modelName = modelName,
        systemPromptOverride = systemPromptOverride,
        temperatureOverride = temperatureOverride,
        maxTokensOverride = maxTokensOverride,
        folderId = folderId,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun BackupChatMessage.toEntity(attachmentsDir: File): ChatMessageEntity {
        val restoredAttachments = attachments.mapNotNull { ref ->
            val safeName = BackupArchiveCodec.validateSafeAttachmentFilename(ref.archiveFileName)
                ?: return@mapNotNull null
            ChatAttachment(
                id = ref.id,
                type = ref.type,
                displayName = ref.displayName,
                mimeType = ref.mimeType,
                localPath = File(attachmentsDir, safeName).absolutePath,
                byteSize = ref.byteSize,
                charCount = ref.charCount ?: 0,
                wasTruncated = ref.wasTruncated,
                pageCount = ref.pageCount,
            )
        }
        return ChatMessageEntity(
            id = id,
            sessionId = sessionId,
            role = role,
            content = content,
            reasoningContent = reasoningContent,
            activityLog = activityLog,
            thinkingDurationMs = thinkingDurationMs,
            finishReason = finishReason,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            generationDurationMs = generationDurationMs,
            attachmentsJson = AttachmentStorageManager.encodeAttachments(restoredAttachments),
            status = status,
            errorMessage = errorMessage,
            createdAt = createdAt,
            orderIndex = orderIndex,
        )
    }

    private fun PromptShortcutEntity.toBackup() = BackupPromptShortcut(
        id = id,
        title = title,
        promptText = promptText,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun BackupPromptShortcut.toEntity() = PromptShortcutEntity(
        id = id,
        title = title,
        promptText = promptText,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun CustomThemeEntity.toBackup() = BackupCustomTheme(
        id = id,
        name = name,
        author = author,
        description = description,
        themeJson = themeJson,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun BackupCustomTheme.toEntity() = CustomThemeEntity(
        id = id,
        name = name,
        author = author,
        description = description,
        themeJson = themeJson,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    companion object {
        private const val MAX_MANIFEST_BYTES = 32L * 1024L * 1024L
        private const val MAX_SINGLE_ATTACHMENT_BYTES = 25L * 1024L * 1024L
        private const val MAX_TOTAL_RESTORE_BYTES = 250L * 1024L * 1024L
    }
}

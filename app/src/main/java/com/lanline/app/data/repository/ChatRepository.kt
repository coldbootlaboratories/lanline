package com.lanline.app.data.repository

import androidx.room.withTransaction
import com.lanline.app.data.local.AppDatabase
import com.lanline.app.data.local.AttachmentStorageManager
import com.lanline.app.data.local.ChatFolderDao
import com.lanline.app.data.local.ChatFolderEntity
import com.lanline.app.data.local.ChatMessageDao
import com.lanline.app.data.local.ChatMessageEntity
import com.lanline.app.data.local.ChatSessionDao
import com.lanline.app.data.local.ChatSessionEntity
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.network.OpenAiMessageBuilder
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatFolder
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.ChatSession
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.ResolvedGenerationSettings
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.StreamEvent
import com.lanline.app.domain.util.ChatBranchFormatter
import com.lanline.app.domain.util.ChatSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class ChatRepository(
    private val database: AppDatabase,
    private val chatSessionDao: ChatSessionDao,
    private val chatMessageDao: ChatMessageDao,
    private val chatFolderDao: ChatFolderDao,
    private val apiClient: OpenAiApiClient,
    private val attachmentStorage: AttachmentStorageManager,
) {

    val folders: Flow<List<ChatFolder>> = chatFolderDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val sessions: Flow<List<ChatSession>> = chatSessionDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    fun searchSessions(rawQuery: String): Flow<List<ChatSession>> {
        val pattern = ChatSearchQuery.toSqlLikePattern(rawQuery) ?: return sessions
        return chatSessionDao.searchSessions(pattern).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    fun observeMessages(sessionId: String): Flow<List<ChatMessage>> =
        chatMessageDao.observeBySession(sessionId).map { entities ->
            entities.map { it.toDomain() }
        }

    suspend fun recoverInterruptedStreams() {
        chatMessageDao.markStaleStreamingAsStopped()
    }

    suspend fun getSession(sessionId: String): ChatSession? =
        chatSessionDao.getById(sessionId)?.toDomain()

    suspend fun getMessages(sessionId: String): List<ChatMessage> =
        chatMessageDao.getBySession(sessionId).map { it.toDomain() }

    suspend fun createSession(
        title: String,
        node: ServerNode,
        modelName: String,
        tuningOverrides: GenerationSettings = GenerationSettings(),
        folderId: String? = null,
    ): ChatSession {
        val now = System.currentTimeMillis()
        val normalized = tuningOverrides.normalized()
        val entity = ChatSessionEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifEmpty { "New chat" },
            nodeId = node.id,
            nodeNameSnapshot = node.name,
            modelName = modelName,
            systemPromptOverride = normalized.systemPrompt,
            temperatureOverride = normalized.temperature,
            maxTokensOverride = normalized.maxTokens,
            folderId = folderId,
            createdAt = now,
            updatedAt = now,
        )
        chatSessionDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun createFolder(
        name: String,
        colorHex: String? = null,
    ): ChatFolder? {
        val trimmed = name.trim().take(ChatFolder.MAX_NAME_LENGTH)
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val entity = ChatFolderEntity(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            colorHex = colorHex?.trim()?.takeIf { it.isNotEmpty() },
            isPinned = false,
            pinnedAt = null,
            createdAt = now,
            updatedAt = now,
        )
        chatFolderDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun updateFolder(
        folderId: String,
        name: String,
        colorHex: String?,
    ) {
        val trimmed = name.trim().take(ChatFolder.MAX_NAME_LENGTH)
        if (trimmed.isEmpty()) return
        chatFolderDao.updateMeta(
            id = folderId,
            name = trimmed,
            colorHex = colorHex?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun setFolderPinned(
        folderId: String,
        pinned: Boolean,
    ) {
        val now = System.currentTimeMillis()
        chatFolderDao.setPinned(
            id = folderId,
            isPinned = pinned,
            pinnedAt = if (pinned) now else null,
            updatedAt = now,
        )
    }

    suspend fun deleteFolder(folderId: String) {
        database.withTransaction {
            chatSessionDao.clearFolderForSessions(folderId)
            chatFolderDao.deleteById(folderId)
        }
    }

    suspend fun moveSessionToFolder(
        sessionId: String,
        folderId: String?,
    ) {
        chatSessionDao.setFolder(id = sessionId, folderId = folderId)
    }

    suspend fun setSessionPinned(
        sessionId: String,
        pinned: Boolean,
    ) {
        val now = System.currentTimeMillis()
        chatSessionDao.setPinned(
            id = sessionId,
            isPinned = pinned,
            pinnedAt = if (pinned) now else null,
        )
    }

    suspend fun renameSession(sessionId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        chatSessionDao.rename(
            id = sessionId,
            title = trimmed,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun updateSessionEndpoint(
        sessionId: String,
        node: ServerNode,
        modelName: String,
    ) {
        chatSessionDao.updateEndpoint(
            id = sessionId,
            nodeId = node.id,
            nodeNameSnapshot = node.name,
            modelName = modelName,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun updateSessionTuning(
        sessionId: String,
        tuningOverrides: GenerationSettings,
    ) {
        val normalized = tuningOverrides.normalized()
        chatSessionDao.updateTuning(
            id = sessionId,
            systemPromptOverride = normalized.systemPrompt,
            temperatureOverride = normalized.temperature,
            maxTokensOverride = normalized.maxTokens,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun deleteSession(sessionId: String) {
        val messages = chatMessageDao.getBySession(sessionId)
        val orphanedAttachments = messages.flatMap {
            AttachmentStorageManager.decodeAttachments(it.attachmentsJson)
        }
        chatSessionDao.deleteById(sessionId)
        if (orphanedAttachments.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                attachmentStorage.deleteAttachments(orphanedAttachments)
            }
        }
    }

    suspend fun addUserMessage(
        sessionId: String,
        content: String,
        attachments: List<ChatAttachment> = emptyList(),
    ): ChatMessage {
        val now = System.currentTimeMillis()
        val nextOrder = chatMessageDao.getMaxOrderIndex(sessionId) + 1
        val entity = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = MessageRole.USER.name,
            content = content,
            attachmentsJson = AttachmentStorageManager.encodeAttachments(attachments),
            status = MessageStatus.COMPLETE.name,
            errorMessage = null,
            createdAt = now,
            orderIndex = nextOrder,
        )
        chatMessageDao.upsert(entity)
        chatSessionDao.touch(sessionId, now)
        return entity.toDomain()
    }

    suspend fun createAssistantPlaceholder(sessionId: String): ChatMessage {
        val now = System.currentTimeMillis()
        val nextOrder = chatMessageDao.getMaxOrderIndex(sessionId) + 1
        val entity = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = MessageRole.ASSISTANT.name,
            content = "",
            status = MessageStatus.STREAMING.name,
            errorMessage = null,
            createdAt = now,
            orderIndex = nextOrder,
        )
        chatMessageDao.upsert(entity)
        chatSessionDao.touch(sessionId, now)
        return entity.toDomain()
    }

    suspend fun updateAssistantMessage(
        messageId: String,
        sessionId: String,
        content: String,
        status: MessageStatus,
        reasoningContent: String? = null,
        activityLog: List<String> = emptyList(),
        thinkingDurationMs: Long? = null,
        finishReason: String? = null,
        promptTokens: Int? = null,
        completionTokens: Int? = null,
        generationDurationMs: Long? = null,
        errorMessage: String? = null,
    ) {
        chatMessageDao.updateAssistantContent(
            id = messageId,
            content = content,
            reasoningContent = reasoningContent?.takeIf { it.isNotBlank() },
            activityLog = encodeActivityLog(activityLog),
            thinkingDurationMs = thinkingDurationMs?.takeIf { it > 0L },
            finishReason = finishReason?.trim()?.takeIf { it.isNotEmpty() },
            promptTokens = promptTokens?.takeIf { it >= 0 },
            completionTokens = completionTokens?.takeIf { it >= 0 },
            generationDurationMs = generationDurationMs?.takeIf { it > 0L },
            status = status.name,
            errorMessage = errorMessage,
        )
        chatSessionDao.touch(sessionId, System.currentTimeMillis())
    }

    suspend fun deleteMessage(messageId: String) {
        val existing = chatMessageDao.getById(messageId)
        chatMessageDao.deleteById(messageId)
        val attachments = AttachmentStorageManager.decodeAttachments(existing?.attachmentsJson)
        if (attachments.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                attachmentStorage.deleteAttachments(attachments)
            }
        }
    }

    /**
     * Removes [messageId] and any later turns in [sessionId], ensuring regenerated assistant
     * replies leave a consistent chronological history and cleaning up removed attachment files.
     */
    suspend fun deleteMessageAndFollowing(sessionId: String, messageId: String): Boolean {
        val target = chatMessageDao.getById(messageId) ?: return false
        if (target.sessionId != sessionId) return false
        val toRemove = chatMessageDao.getFromOrderIndex(sessionId, target.orderIndex)
        val orphaned = toRemove.flatMap { AttachmentStorageManager.decodeAttachments(it.attachmentsJson) }
        chatMessageDao.deleteFromOrderIndex(sessionId, target.orderIndex)
        chatSessionDao.touch(sessionId, System.currentTimeMillis())
        if (orphaned.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                attachmentStorage.deleteAttachments(orphaned)
            }
        }
        return true
    }

    /**
     * Updates a user message's text and trims all subsequent turns in [sessionId] so the
     * caller can immediately stream a fresh assistant reply from the edited turn.
     * Existing attachments on the edited message itself are preserved.
     */
    suspend fun editUserMessageAndTrimAfter(
        sessionId: String,
        messageId: String,
        newContent: String,
    ): Boolean {
        val trimmed = newContent.trim()
        val target = chatMessageDao.getById(messageId) ?: return false
        if (target.sessionId != sessionId || target.role != MessageRole.USER.name) return false
        val existingAttachments = AttachmentStorageManager.decodeAttachments(target.attachmentsJson)
        if (trimmed.isEmpty() && existingAttachments.isEmpty()) return false

        val toRemove = chatMessageDao.getAfterOrderIndex(sessionId, target.orderIndex)
        val orphaned = toRemove.flatMap { AttachmentStorageManager.decodeAttachments(it.attachmentsJson) }

        chatMessageDao.updateUserContent(messageId, trimmed)
        chatMessageDao.deleteAfterOrderIndex(sessionId, target.orderIndex)
        chatSessionDao.touch(sessionId, System.currentTimeMillis())

        if (orphaned.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                attachmentStorage.deleteAttachments(orphaned)
            }
        }
        return true
    }

    /**
     * Duplicates [sourceSessionId] up through [targetMessageId] into an independent new chat
     * session, preserving endpoint and per-chat tuning settings and cloning any attachment files
     * so deleting either conversation later never affects the other.
     */
    suspend fun branchSessionAtMessage(
        sourceSessionId: String,
        targetMessageId: String,
    ): ChatSession? {
        val sourceSession = chatSessionDao.getById(sourceSessionId) ?: return null
        val sourceMessages = chatMessageDao.getBySession(sourceSessionId)
        val targetIndex = sourceMessages.indexOfFirst { it.id == targetMessageId }
        if (targetIndex < 0) return null

        val messagesToCopy = sourceMessages.subList(0, targetIndex + 1)
        val now = System.currentTimeMillis()
        val newSessionId = UUID.randomUUID().toString()
        val newSession = ChatSessionEntity(
            id = newSessionId,
            title = ChatBranchFormatter.buildBranchTitle(sourceSession.title),
            nodeId = sourceSession.nodeId,
            nodeNameSnapshot = sourceSession.nodeNameSnapshot,
            modelName = sourceSession.modelName,
            systemPromptOverride = sourceSession.systemPromptOverride,
            temperatureOverride = sourceSession.temperatureOverride,
            maxTokensOverride = sourceSession.maxTokensOverride,
            folderId = sourceSession.folderId,
            createdAt = now,
            updatedAt = now,
        )

        val clonedAttachmentsForRollback = mutableListOf<ChatAttachment>()
        val copiedMessages = try {
            messagesToCopy.mapIndexed { index, msg ->
                val decoded = AttachmentStorageManager.decodeAttachments(msg.attachmentsJson)
                val clonedAttachments = if (decoded.isNotEmpty()) {
                    attachmentStorage.cloneAttachmentsForBranch(decoded).also {
                        clonedAttachmentsForRollback += it
                    }
                } else {
                    emptyList()
                }
                val safeStatus = if (msg.status == MessageStatus.STREAMING.name) {
                    MessageStatus.STOPPED.name
                } else {
                    msg.status
                }
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = newSessionId,
                    role = msg.role,
                    content = msg.content,
                    reasoningContent = msg.reasoningContent,
                    activityLog = msg.activityLog,
                    thinkingDurationMs = msg.thinkingDurationMs,
                    finishReason = msg.finishReason,
                    promptTokens = msg.promptTokens,
                    completionTokens = msg.completionTokens,
                    generationDurationMs = msg.generationDurationMs,
                    attachmentsJson = AttachmentStorageManager.encodeAttachments(clonedAttachments),
                    status = safeStatus,
                    errorMessage = msg.errorMessage,
                    createdAt = msg.createdAt,
                    orderIndex = index,
                )
            }
        } catch (t: Throwable) {
            if (clonedAttachmentsForRollback.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    attachmentStorage.deleteAttachments(clonedAttachmentsForRollback)
                }
            }
            throw t
        }

        try {
            database.withTransaction {
                chatSessionDao.upsert(newSession)
                if (copiedMessages.isNotEmpty()) {
                    chatMessageDao.upsertAll(copiedMessages)
                }
            }
        } catch (t: Throwable) {
            if (clonedAttachmentsForRollback.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    attachmentStorage.deleteAttachments(clonedAttachmentsForRollback)
                }
            }
            throw t
        }

        return newSession.toDomain()
    }

    fun streamReply(
        node: ServerNode,
        apiKey: String?,
        model: String,
        history: List<ChatMessage>,
        generationSettings: ResolvedGenerationSettings = ResolvedGenerationSettings(),
        readTimeoutSeconds: Int = com.lanline.app.data.local.UserPreferences.DEFAULT_STREAM_READ_TIMEOUT_SECONDS,
    ): Flow<StreamEvent> = flow {
        val apiMessages = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = generationSettings.systemPrompt,
            readFileText = attachmentStorage::readExtractedText,
            readImageDataUrl = attachmentStorage::readImageBase64DataUrl,
        )

        emitAll(
            apiClient.streamChatCompletion(
                node = node,
                apiKey = apiKey,
                model = model,
                messages = apiMessages,
                temperature = generationSettings.temperature,
                maxTokens = generationSettings.maxTokens,
                readTimeoutSeconds = readTimeoutSeconds,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun ChatFolderEntity.toDomain(): ChatFolder = ChatFolder(
        id = id,
        name = name,
        colorHex = colorHex,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun ChatSessionEntity.toDomain(): ChatSession = ChatSession(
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

    private fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
        id = id,
        sessionId = sessionId,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.ASSISTANT),
        content = content,
        reasoningContent = reasoningContent,
        activityLog = decodeActivityLog(activityLog),
        thinkingDurationMs = thinkingDurationMs,
        finishReason = finishReason,
        promptTokens = promptTokens,
        completionTokens = completionTokens,
        generationDurationMs = generationDurationMs,
        attachments = AttachmentStorageManager.decodeAttachments(attachmentsJson),
        status = runCatching { MessageStatus.valueOf(status) }.getOrDefault(MessageStatus.COMPLETE),
        errorMessage = errorMessage,
        createdAt = createdAt,
        orderIndex = orderIndex,
    )

    private fun encodeActivityLog(steps: List<String>): String? {
        val cleaned = steps
            .map { it.replace('\n', ' ').replace('\r', ' ').trim() }
            .filter { it.isNotEmpty() }
        return if (cleaned.isEmpty()) null else cleaned.joinToString("\n")
    }

    private fun decodeActivityLog(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    }
}

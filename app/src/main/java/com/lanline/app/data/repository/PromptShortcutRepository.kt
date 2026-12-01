package com.lanline.app.data.repository

import com.lanline.app.data.local.PromptShortcutDao
import com.lanline.app.data.local.PromptShortcutEntity
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.domain.model.DefaultPromptShortcuts
import com.lanline.app.domain.model.PromptShortcut
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

class PromptShortcutRepository(
    private val promptShortcutDao: PromptShortcutDao,
    private val userPrefsStore: UserPrefsStore,
) {
    val shortcuts: Flow<List<PromptShortcut>> = promptShortcutDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun seedDefaultsIfNeeded() {
        val prefs = userPrefsStore.preferences.first()
        if (prefs.hasSeededPromptShortcuts) return

        if (promptShortcutDao.count() == 0) {
            val baseTime = System.currentTimeMillis()
            val entities = DefaultPromptShortcuts.starterTemplates.mapIndexed { index, template ->
                val ts = baseTime + index
                PromptShortcutEntity(
                    id = template.id,
                    title = template.title,
                    promptText = template.promptText,
                    createdAt = ts,
                    updatedAt = ts,
                )
            }
            promptShortcutDao.insertIgnoreAll(entities)
        }
        userPrefsStore.setHasSeededPromptShortcuts(true)
    }

    suspend fun saveShortcut(
        existingId: String?,
        title: String,
        promptText: String,
    ): PromptShortcut? {
        val cleanTitle = title.trim()
        val cleanPrompt = promptText.trim()
        if (cleanTitle.isEmpty() || cleanPrompt.isEmpty()) return null

        val now = System.currentTimeMillis()
        val existing = existingId?.let { promptShortcutDao.getById(it) }
        val entity = PromptShortcutEntity(
            id = existing?.id ?: existingId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            title = cleanTitle,
            promptText = cleanPrompt,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        promptShortcutDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun deleteShortcut(id: String) {
        promptShortcutDao.deleteById(id)
    }

    private fun PromptShortcutEntity.toDomain(): PromptShortcut = PromptShortcut(
        id = id,
        title = title,
        promptText = promptText,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

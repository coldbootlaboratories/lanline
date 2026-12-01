package com.lanline.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PromptShortcutDao {
    @Query("SELECT * FROM prompt_shortcuts ORDER BY createdAt ASC, title ASC")
    fun observeAll(): Flow<List<PromptShortcutEntity>>

    @Query("SELECT * FROM prompt_shortcuts ORDER BY createdAt ASC, title ASC")
    suspend fun getAll(): List<PromptShortcutEntity>

    @Query("SELECT * FROM prompt_shortcuts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PromptShortcutEntity?

    @Query("SELECT COUNT(*) FROM prompt_shortcuts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PromptShortcutEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<PromptShortcutEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entities: List<PromptShortcutEntity>)

    @Query("DELETE FROM prompt_shortcuts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM prompt_shortcuts")
    suspend fun deleteAll()
}

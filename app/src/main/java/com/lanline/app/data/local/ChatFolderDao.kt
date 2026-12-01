package com.lanline.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatFolderDao {
    @Query("SELECT * FROM chat_folders ORDER BY isPinned DESC, COALESCE(pinnedAt, 0) DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ChatFolderEntity>>

    @Query("SELECT * FROM chat_folders ORDER BY createdAt ASC")
    suspend fun getAll(): List<ChatFolderEntity>

    @Query("SELECT * FROM chat_folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ChatFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ChatFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ChatFolderEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entities: List<ChatFolderEntity>)

    @Query("UPDATE chat_folders SET name = :name, colorHex = :colorHex, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateMeta(id: String, name: String, colorHex: String?, updatedAt: Long)

    @Query("UPDATE chat_folders SET isPinned = :isPinned, pinnedAt = :pinnedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: String, isPinned: Boolean, pinnedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM chat_folders WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM chat_folders")
    suspend fun deleteAll()
}

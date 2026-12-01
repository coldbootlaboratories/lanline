package com.lanline.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerNodeDao {
    @Query("SELECT * FROM server_nodes ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ServerNodeEntity>>

    @Query("SELECT * FROM server_nodes ORDER BY createdAt ASC")
    suspend fun getAll(): List<ServerNodeEntity>

    @Query("SELECT * FROM server_nodes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ServerNodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ServerNodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ServerNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entities: List<ServerNodeEntity>)

    @Query("UPDATE server_nodes SET cachedModelsJson = :modelsJson, lastCheckedAt = :checkedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCachedModels(
        id: String,
        modelsJson: String,
        checkedAt: Long,
        updatedAt: Long,
    )

    @Query("DELETE FROM server_nodes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM server_nodes")
    suspend fun deleteAll()
}

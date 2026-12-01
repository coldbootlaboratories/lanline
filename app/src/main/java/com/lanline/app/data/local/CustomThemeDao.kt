package com.lanline.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomThemeDao {
    @Query("SELECT * FROM custom_themes ORDER BY updatedAt DESC, name ASC")
    fun observeAll(): Flow<List<CustomThemeEntity>>

    @Query("SELECT * FROM custom_themes ORDER BY createdAt ASC, name ASC")
    suspend fun getAll(): List<CustomThemeEntity>

    @Query("SELECT * FROM custom_themes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomThemeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CustomThemeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CustomThemeEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entities: List<CustomThemeEntity>)

    @Query("DELETE FROM custom_themes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM custom_themes")
    suspend fun deleteAll()
}

package com.zettelium.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RepositoryDao {
    @Query("SELECT * FROM repositories ORDER BY `order` ASC, id ASC")
    fun observeAll(): Flow<List<Repository>>

    @Query("SELECT * FROM repositories WHERE id = :id")
    suspend fun getById(id: Long): Repository?

    /** Dépôt "primaire" (le premier ajouté) — voir `DurableConfigSync`, miroir durable des réglages/curseurs. */
    @Query("SELECT * FROM repositories ORDER BY id ASC LIMIT 1")
    suspend fun getFirst(): Repository?

    @Query("SELECT * FROM repositories ORDER BY id ASC")
    suspend fun getAllOnce(): List<Repository>

    @Insert
    suspend fun insert(repository: Repository): Long

    @Update
    suspend fun update(repository: Repository)

    @Delete
    suspend fun delete(repository: Repository)
}

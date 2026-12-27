package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** The private vault. Everything in it is sealed before it comes here. */
@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_item ORDER BY id")
    fun observeAll(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_item ORDER BY id")
    suspend fun all(): List<VaultItemEntity>

    @Insert
    suspend fun add(item: VaultItemEntity): Long

    @Query("UPDATE vault_item SET payload = :payload WHERE id = :id")
    suspend fun change(id: Long, payload: ByteArray)

    @Query("DELETE FROM vault_item WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM vault_item")
    suspend fun deleteAll()

    // The way back from an entry to the image it was read from.

    @Query("SELECT contentHash FROM screenshot WHERE id = :id")
    suspend fun hashOf(id: Long): String?

    @Query("SELECT id FROM screenshot WHERE contentHash = :hash LIMIT 1")
    suspend fun imageWith(hash: String): Long?

    @Transaction
    suspend fun addAll(items: List<VaultItemEntity>) = items.forEach { add(it) }
}

package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder WHERE doneAt IS NULL ORDER BY dueAt, id")
    fun observeOpen(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminder WHERE doneAt IS NOT NULL ORDER BY doneAt DESC, id DESC LIMIT 100")
    fun observeDone(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminder WHERE id = :id")
    suspend fun find(id: Long): ReminderEntity?

    /** Those that fell due after [after], up to and including [until]. */
    @Query("SELECT * FROM reminder WHERE doneAt IS NULL AND dueAt > :after AND dueAt <= :until ORDER BY dueAt")
    suspend fun due(after: Long, until: Long): List<ReminderEntity>

    @Query("SELECT MIN(dueAt) FROM reminder WHERE doneAt IS NULL AND dueAt > :after")
    suspend fun nextDue(after: Long): Long?

    @Insert
    suspend fun add(reminder: ReminderEntity): Long

    @Query("UPDATE reminder SET title = :title, dueAt = :dueAt, repeatRule = :repeatRule WHERE id = :id")
    suspend fun change(id: Long, title: String, dueAt: Long, repeatRule: String)

    @Query("UPDATE reminder SET dueAt = :dueAt WHERE id = :id")
    suspend fun move(id: Long, dueAt: Long)

    @Query("UPDATE reminder SET doneAt = :doneAt WHERE id = :id")
    suspend fun setDone(id: Long, doneAt: Long?)

    @Query("DELETE FROM reminder WHERE id = :id")
    suspend fun delete(id: Long)
}

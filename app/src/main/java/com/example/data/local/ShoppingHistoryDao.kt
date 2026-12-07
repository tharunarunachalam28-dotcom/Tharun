package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ShoppingHistoryDao {
    @Transaction
    @Query("SELECT * FROM shopping_sessions ORDER BY createdAtMillis DESC")
    fun getAllSessionsWithItems(): Flow<List<ShoppingSessionWithItems>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ShoppingSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ShoppingSessionItemEntity>)

    @Transaction
    suspend fun insertSessionWithItems(
        session: ShoppingSessionEntity,
        items: List<ShoppingSessionItemEntity>
    ): Long {
        val sessionId = insertSession(session)
        val linkedItems = items.map { it.copy(sessionId = sessionId) }
        insertItems(linkedItems)
        return sessionId
    }

    @Query("DELETE FROM shopping_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("DELETE FROM shopping_sessions")
    suspend fun clearAllSessions()
}

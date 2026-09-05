package com.samadhaansetu.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabase.JournalMode
import kotlinx.coroutines.flow.Flow

/**
 * 2G outbox: reports created offline wait here until the sync worker
 * POSTs them (client_request_id = idempotency key, so replays are safe).
 */
@Entity(tableName = "pending_sync")
data class PendingSync(
    @PrimaryKey val clientRequestId: String, // UUID string, doubles as Idempotency-Key
    val title: String,
    val description: String? = null,
    val category: String? = null,
    val lat: Double,
    val lon: Double,
    val district: String? = null,
    val mediaPath: String? = null, // local photo path until R2 PUT succeeds
    val status: String = "pending", // pending|syncing|synced|failed
    val retries: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface PendingSyncDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PendingSync)

    @Query("SELECT * FROM pending_sync ORDER BY createdAt")
    suspend fun pending(): List<PendingSync>

    @Query("SELECT COUNT(*) FROM pending_sync WHERE status = :status")
    suspend fun countByStatus(status: String): Int

    @Query("UPDATE pending_sync SET status = :status WHERE clientRequestId = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("UPDATE pending_sync SET status = 'failed', retries = :attempt WHERE clientRequestId = :id")
    suspend fun markFailed(id: String, attempt: Int)

    @Query("UPDATE pending_sync SET status = 'pending' WHERE status = 'failed'")
    suspend fun resetFailed()

    @Query("SELECT COUNT(*) FROM pending_sync WHERE status = 'failed'")
    fun failedCount(): Flow<Int>

    @Query("DELETE FROM pending_sync WHERE clientRequestId = :id")
    suspend fun delete(id: String)
}

@Database(entities = [PendingSync::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingSyncDao(): PendingSyncDao

    companion object {
        const val NAME = "app.db"
        val JOURNAL_MODE = JournalMode.WRITE_AHEAD_LOGGING
    }
}

package com.samadhaansetu.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingSyncDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(challenge: PendingSyncEntity)

    @Query("SELECT * FROM pending_sync ORDER BY createdAt DESC")
    fun getAllPendingFlow(): Flow<List<PendingSyncEntity>>

    @Query("SELECT * FROM pending_sync WHERE status IN ('pending', 'failed') ORDER BY createdAt ASC")
    suspend fun getUnsyncedList(): List<PendingSyncEntity>

    @Query("SELECT COUNT(*) FROM pending_sync WHERE status != 'synced'")
    fun getUnsyncedCountFlow(): Flow<Int>

    @Query("UPDATE pending_sync SET status = :status WHERE client_request_id = :requestId")
    suspend fun updateStatus(requestId: String, status: String)

    @Query("UPDATE pending_sync SET status = :status, upload_url = :uploadUrl, challenge_id = :challengeId WHERE client_request_id = :requestId")
    suspend fun updateIntakeSuccess(requestId: String, status: String, uploadUrl: String, challengeId: String)

    @Query("UPDATE pending_sync SET retryCount = retryCount + 1, status = 'failed' WHERE client_request_id = :requestId")
    suspend fun incrementRetry(requestId: String)

    @Query("DELETE FROM pending_sync WHERE client_request_id = :requestId")
    suspend fun deleteById(requestId: String)
}

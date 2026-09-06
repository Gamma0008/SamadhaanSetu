package com.samadhaansetu.data.repository

import android.content.Context
import androidx.work.*
import com.samadhaansetu.data.local.PendingSyncDao
import com.samadhaansetu.data.local.PendingSyncEntity
import com.samadhaansetu.data.remote.SamadhaanApiService
import com.samadhaansetu.data.remote.dto.*
import com.samadhaansetu.data.worker.ChallengeSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChallengeRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiService: SamadhaanApiService,
    private val pendingDao: PendingSyncDao
) {

    val pendingChallengesFlow: Flow<List<PendingSyncEntity>> = pendingDao.getAllPendingFlow()
    val unsyncedCountFlow: Flow<Int> = pendingDao.getUnsyncedCountFlow()

    suspend fun submitChallengeOffline(entity: PendingSyncEntity) {
        pendingDao.insert(entity)
        scheduleSyncWorker()
    }

    fun scheduleSyncWorker() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncWorkRequest = OneTimeWorkRequestBuilder<ChallengeSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag("challenge_sync")
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "samadhaan_challenge_sync",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            syncWorkRequest
        )
    }

    suspend fun getNearbyMarketplace(
        refLat: Double,
        refLon: Double,
        district: String? = null,
        category: String? = null,
        lang: String = "en"
    ): Result<List<MarketplaceItem>> {
        return try {
            val response = apiService.getMarketplace(
                status = "verified",
                district = district,
                category = category,
                refLat = refLat,
                refLon = refLon,
                lang = lang
            )
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("HTTP ${response.code()}: ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAllChallenges(
        status: String = "all",
        district: String? = null,
        lang: String = "en"
    ): Result<List<MarketplaceItem>> {
        return try {
            val response = apiService.getChallenges(status = status, district = district, lang = lang)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("HTTP ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun castVerification(
        challengeId: String,
        verifierId: String,
        verifierType: String
    ): Result<VerificationResponse> {
        return try {
            val response = apiService.postVerification(
                VerificationRequest(challengeId, verifierId, verifierType)
            )
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("HTTP ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun confirmMilestone(
        escrowId: String,
        milestoneN: Int,
        confirmerId: String,
        lat: Double,
        lon: Double
    ): Result<MilestoneConfirmResponse> {
        return try {
            val response = apiService.confirmMilestone(
                escrowId = escrowId,
                body = MilestoneConfirmRequest(milestoneN, confirmerId, lat, lon)
            )
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("HTTP ${response.code()}: ${response.errorBody()?.string()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getChallengeAudit(challengeId: String): Result<List<AuditEntry>> {
        return try {
            val response = apiService.getChallengeAudit(challengeId)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("HTTP ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getGlobalAudit(): Result<List<AuditEntry>> {
        return try {
            val response = apiService.getGlobalAudit(limit = 50)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("HTTP ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

package com.samadhaansetu.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.samadhaansetu.data.local.PendingSyncDao
import com.samadhaansetu.data.remote.SamadhaanApiService
import com.samadhaansetu.data.remote.dto.ChallengeIntakeRequest
import com.samadhaansetu.data.remote.dto.UploadConfirmRequest
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException

@HiltWorker
class ChallengeSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val pendingDao: PendingSyncDao,
    private val apiService: SamadhaanApiService,
    private val okHttpClient: OkHttpClient
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val pendingList = pendingDao.getUnsyncedList()

        if (pendingList.isEmpty()) {
            return Result.success()
        }

        for (item in pendingList) {
            try {
                pendingDao.updateStatus(item.client_request_id, "syncing")

                // Step 1: POST Intake to FastAPI with Idempotency Key
                val intakeResponse = apiService.postChallenge(
                    idempotencyKey = item.client_request_id,
                    body = ChallengeIntakeRequest(
                        client_request_id = item.client_request_id,
                        title = item.title,
                        category = item.category,
                        lat = item.lat,
                        lon = item.lon
                    )
                )

                if (!intakeResponse.isSuccessful || intakeResponse.body() == null) {
                    pendingDao.incrementRetry(item.client_request_id)
                    continue
                }

                val intakeBody = intakeResponse.body()!!
                val uploadUrl = intakeBody.upload_url
                val challengeId = intakeBody.challenge_id

                pendingDao.updateIntakeSuccess(
                    requestId = item.client_request_id,
                    status = "uploading_photo",
                    uploadUrl = uploadUrl,
                    challengeId = challengeId
                )

                // Step 2: Binary PUT directly to Cloudflare R2 (Bypasses FastAPI)
                val mediaFile = File(item.mediaPath)
                if (mediaFile.exists() && uploadUrl.startsWith("http")) {
                    val requestBody = mediaFile.asRequestBody("image/jpeg".toMediaTypeOrNull())
                    val putRequest = Request.Builder()
                        .url(uploadUrl)
                        .put(requestBody)
                        .header("Content-Type", "image/jpeg")
                        .build()

                    okHttpClient.newCall(putRequest).execute().use { putResponse ->
                        if (!putResponse.isSuccessful) {
                            throw IOException("R2 Direct PUT failed with HTTP code ${putResponse.code}")
                        }
                    }
                }

                // Step 3: Confirm Upload
                apiService.confirmUploaded(
                    challengeId = challengeId,
                    body = UploadConfirmRequest("challenges/$challengeId.jpg")
                )

                // Step 4: Mark Local SQLite Row as Synced
                pendingDao.updateStatus(item.client_request_id, "synced")

            } catch (e: Exception) {
                pendingDao.incrementRetry(item.client_request_id)
                return Result.retry()
            }
        }

        return Result.success()
    }
}

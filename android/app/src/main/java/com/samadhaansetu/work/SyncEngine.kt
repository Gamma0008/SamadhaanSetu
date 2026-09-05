package com.samadhaansetu.work

import androidx.work.ListenableWorker.Result
import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.CreateReq
import com.samadhaansetu.data.R2Client
import com.samadhaansetu.data.UploadedReq
import com.samadhaansetu.data.db.PendingSyncDao
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import retrofit2.HttpException

/** JPEG encode: Android has no progressive-JPEG writer, so q75 baseline. */
fun interface PhotoCompressor {
    fun compress(src: File, dst: File)
}

class AndroidPhotoCompressor @Inject constructor() : PhotoCompressor {
    override fun compress(src: File, dst: File) =
        com.samadhaansetu.ui.report.compressProof(src, dst)
}

/**
 * Outbox drain, UI-independent and unit-testable (ChallengeWorker is a
 * thin CoroutineWorker shell around this). Idempotency-Key =
 * clientRequestId on every create, so retried batches never dupe rows.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val api: ApiService,
    private val r2: R2Client,
    private val dao: PendingSyncDao,
    private val compressor: PhotoCompressor,
) {
    companion object {
        const val MAX_ATTEMPTS = 3
    }

    suspend fun syncOnce(attempt: Int): Result {
        val items = dao.pending().filter { it.status == "pending" || it.status == "failed" }
        if (items.isEmpty()) return Result.success()
        var transient = false
        val touched = mutableListOf<String>()
        for (item in items) {
            touched += item.clientRequestId
            dao.updateStatus(item.clientRequestId, "syncing")
            try {
                syncOne(item)
                dao.updateStatus(item.clientRequestId, "synced")
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code() == 429 || e.code() >= 500) {
                    transient = true
                    dao.updateStatus(item.clientRequestId, "pending")
                } else {
                    dao.updateStatus(item.clientRequestId, "failed")
                }
            } catch (e: java.io.IOException) {
                transient = true
                dao.updateStatus(item.clientRequestId, "pending")
            }
        }
        if (!transient) return Result.success()
        if (attempt >= MAX_ATTEMPTS - 1) {
            touched.forEach { dao.markFailed(it, attempt + 1) }
            return Result.failure()
        }
        return Result.retry()
    }

    private suspend fun syncOne(item: com.samadhaansetu.data.db.PendingSync) {
        val resp = api.create(
            CreateReq(
                client_request_id = item.clientRequestId,
                title = item.title,
                description = item.description,
                category = item.category,
                lat = item.lat,
                lon = item.lon,
            ),
            key = item.clientRequestId,
        )
        val mediaKey = "challenges/${resp.challenge_id}.jpg"
        val path = item.mediaPath
        if (path != null) {
            val src = File(path)
            if (src.exists()) {
                if (!resp.upload_url.startsWith("mock")) {
                    val tmp = File.createTempFile("upload", ".jpg")
                    try {
                        compressor.compress(src, tmp)
                        if (!r2.putDirect(resp.upload_url, tmp)) {
                            throw java.io.IOException("R2 PUT failed")
                        }
                    } finally {
                        tmp.delete()
                    }
                }
                // Dev backend has no R2 keys: mock upload_url means nothing
                // to PUT, and /uploaded skips verification in mock mode.
                api.uploaded(resp.challenge_id, UploadedReq(media_key = mediaKey))
            }
        }
    }
}

package com.samadhaansetu.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.samadhaansetu.data.db.PendingSyncDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

const val SYNC_WORK_NAME = "sync_pending"

/** Outbox scheduler: unique APPEND work, fires only when connected. */
class SyncScheduler @Inject constructor(
    private val wm: WorkManager,
    private val dao: PendingSyncDao,
) {
    fun enqueue() {
        val req = OneTimeWorkRequestBuilder<ChallengeWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(SYNC_WORK_NAME, ExistingWorkPolicy.APPEND, req)
    }

    suspend fun retryFailed() {
        dao.resetFailed()
        enqueue()
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WorkerModule {
    @Provides
    @Singleton
    fun workManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)

    @Provides
    @Singleton
    fun photoCompressor(): PhotoCompressor = AndroidPhotoCompressor()
}

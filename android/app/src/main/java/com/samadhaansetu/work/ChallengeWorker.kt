package com.samadhaansetu.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import javax.inject.Inject

/**
 * Thin shell: all logic lives in SyncEngine (unit-tested without
 * work-testing). Manual WorkerFactory: avoids the unpinned hilt-work
 * artifact (developer.android.com custom-configuration pattern).
 */
class ChallengeWorker(
    context: Context,
    params: WorkerParameters,
    private val engine: SyncEngine,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = engine.syncOnce(runAttemptCount)
}

class ChallengeWorkerFactory @Inject constructor(
    private val engine: SyncEngine,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? =
        if (workerClassName == ChallengeWorker::class.java.name) {
            ChallengeWorker(appContext, workerParameters, engine)
        } else {
            null
        }
}

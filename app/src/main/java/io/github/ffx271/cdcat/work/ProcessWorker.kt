package io.github.ffx271.cdcat.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.ffx271.cdcat.CdcatApp
import java.util.concurrent.TimeUnit

/** Background job that runs the [Processor] whenever there is network. */
class ProcessWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as CdcatApp
        val retry = app.processor.runAll()
        return if (retry && runAttemptCount < 8) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "process"
        private const val DELAYED_NAME = "process-delayed"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ProcessWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        /** Runs the processor once after [delayMs] (e.g. when Spotify's Retry-After expires). */
        fun enqueueDelayed(context: Context, delayMs: Long) {
            val request = OneTimeWorkRequestBuilder<ProcessWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(DELAYED_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

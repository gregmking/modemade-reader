package com.gregmking.modemade.reader.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Asks the sites for new articles every few hours. */
@HiltWorker
class CheckWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: ReaderRepository,
    private val texts: TextWork,
    private val notifier: Notifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = repository.check()
        texts.start()
        notifier.tell(result.newIds)
        // A site that is down is normal. All of them at once is more likely the connection.
        return if (result.sites > 0 && result.failed == result.sites && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "check-sites"
        private const val HOURS = 4L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CheckWorker>(HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

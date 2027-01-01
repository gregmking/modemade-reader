package com.gregmking.modemade.reader.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gregmking.modemade.reader.data.article.ArticleLoader
import com.gregmking.modemade.reader.di.ApplicationScope
import com.gregmking.modemade.reader.settings.ReaderSettings
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Gets the text of what is new or saved, as soon as there is a connection. */
@HiltWorker
class TextWorker @AssistedInject constructor(@Assisted context: Context, @Assisted params: WorkerParameters, private val loader: ArticleLoader) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (loader.loadAll() || runAttemptCount >= 3) Result.success() else Result.retry()
}

/** Asks for that work. */
fun interface TextWork {
    fun start()
    /** The same after what it waits for has changed. */
    fun startOver() = start()

    class Background @Inject constructor(@ApplicationContext private val context: Context, private val settings: ReaderSettings, @ApplicationScope private val scope: CoroutineScope) : TextWork {
        // What came since the last one started has to be seen too.
        override fun start() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)
        override fun startOver() = enqueue(ExistingWorkPolicy.REPLACE)

        private fun enqueue(policy: ExistingWorkPolicy) {
            scope.launch { enqueue(policy, if (settings.choices.first().isWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED) }
        }

        private fun enqueue(policy: ExistingWorkPolicy, network: NetworkType) {
            val request = OneTimeWorkRequestBuilder<TextWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("article-text", policy, request)
        }
    }
}

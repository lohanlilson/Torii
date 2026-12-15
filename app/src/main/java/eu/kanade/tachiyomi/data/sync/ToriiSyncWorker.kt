package eu.kanade.tachiyomi.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.TimeUnit

/** Torii: runs [ToriiDriveSync] when the app opens or closes, every 15 minutes, and when asked; offline, it waits for the internet. */
class ToriiSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!ToriiDriveSync.isOn(applicationContext)) return Result.success()
        return try {
            ToriiDriveSync.sync(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Torii sync failed" }
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "ToriiSync"
        private const val TAG_NOW = "ToriiSyncNow"

        private val constraints = Constraints(requiredNetworkType = NetworkType.CONNECTED)

        fun setupTask(context: Context) {
            if (!ToriiDriveSync.isOn(context)) return
            val request = PeriodicWorkRequestBuilder<ToriiSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .addTag(TAG)
                .build()
            context.workManager.enqueueUniquePeriodicWork(TAG, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun runNow(context: Context) {
            if (!ToriiDriveSync.isOn(context)) return
            val request = OneTimeWorkRequestBuilder<ToriiSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .addTag(TAG_NOW)
                .build()
            context.workManager.enqueueUniqueWork(TAG_NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        fun cancel(context: Context) {
            context.workManager.cancelUniqueWork(TAG)
            context.workManager.cancelUniqueWork(TAG_NOW)
        }
    }
}

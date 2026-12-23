package mx.ulew.drivesync.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.SyncInterval
import java.util.concurrent.TimeUnit

/**
 * Manages WorkManager PeriodicWorkRequests and OneTimeWorkRequests for each folder pair,
 * applying Wi-Fi-only (`NetworkType.UNMETERED`) and charging (`setRequiresCharging`) constraints.
 */
class SyncWorkScheduler(context: Context) {

    private val appContext = context.applicationContext
    private val workManager: WorkManager by lazy { WorkManager.getInstance(appContext) }

    fun scheduleOrCancelPair(pair: FolderPair) {
        val uniqueName = periodicWorkName(pair.id)
        if (!pair.enabled || pair.interval == SyncInterval.MANUAL) {
            workManager.cancelUniqueWork(uniqueName)
            return
        }

        val intervalMinutes = pair.interval.minutes.coerceAtLeast(15L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (pair.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresCharging(pair.chargingOnly)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(
            intervalMinutes,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setInputData(workDataOf(SyncWorker.KEY_PAIR_ID to pair.id))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .addTag(TAG_PERIODIC_SYNC)
            .build()

        workManager.enqueueUniquePeriodicWork(
            uniqueName,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancelPairSchedule(pairId: Long) {
        workManager.cancelUniqueWork(periodicWorkName(pairId))
    }

    fun enqueueImmediatePairSync(pairId: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(SyncWorker.KEY_PAIR_ID to pairId))
            .addTag(TAG_MANUAL_SYNC)
            .build()

        workManager.enqueueUniqueWork(
            "manual_sync_pair_$pairId",
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueImmediateGlobalSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(SyncWorker.KEY_PAIR_ID to SyncWorker.ALL_PAIRS_ID))
            .addTag(TAG_MANUAL_SYNC)
            .build()

        workManager.enqueueUniqueWork(
            "manual_sync_global",
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    private fun periodicWorkName(pairId: Long): String = "drivesync_periodic_pair_$pairId"

    companion object {
        private const val TAG_PERIODIC_SYNC = "drivesync_periodic"
        private const val TAG_MANUAL_SYNC = "drivesync_manual"
    }
}

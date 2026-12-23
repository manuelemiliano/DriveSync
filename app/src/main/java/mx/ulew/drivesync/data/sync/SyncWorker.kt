package mx.ulew.drivesync.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import mx.ulew.drivesync.DriveSyncApp
import mx.ulew.drivesync.domain.model.SyncStatus
import java.io.IOException

/**
 * WorkManager CoroutineWorker responsible for both periodic scheduled syncs and
 * on-demand background sync tasks, honoring Wi-Fi and charging constraints.
 */
class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DriveSyncApp
            ?: return Result.failure(workDataOf(KEY_ERROR to "DriveSyncApp no inicializada."))
        val syncEngine = app.container.syncEngine
        val pairId = inputData.getLong(KEY_PAIR_ID, ALL_PAIRS_ID)

        return try {
            val summaries = if (pairId > 0L) {
                listOf(
                    syncEngine.syncPair(pairId) { progress ->
                        setProgressAsync(
                            workDataOf(
                                KEY_PROGRESS_FILE to progress.currentFile,
                                KEY_PROGRESS_COMPLETED to progress.completedSteps,
                                KEY_PROGRESS_TOTAL to progress.totalSteps
                            )
                        )
                    }
                )
            } else {
                syncEngine.syncAllEnabledPairs { progress ->
                    setProgressAsync(
                        workDataOf(
                            KEY_PROGRESS_FILE to progress.currentFile,
                            KEY_PROGRESS_COMPLETED to progress.completedSteps,
                            KEY_PROGRESS_TOTAL to progress.totalSteps
                        )
                    )
                }
            }

            val hasHardFailure = summaries.any { it.status == SyncStatus.ERROR }
            val totalUploaded = summaries.sumOf { it.uploaded }
            val totalDownloaded = summaries.sumOf { it.downloaded }

            if (hasHardFailure && runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.success(
                    workDataOf(
                        KEY_UPLOADED to totalUploaded,
                        KEY_DOWNLOADED to totalDownloaded
                    )
                )
            }
        } catch (ioe: IOException) {
            if (runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_ERROR to (ioe.localizedMessage ?: "Error de red")))
            }
        } catch (e: Exception) {
            Result.failure(workDataOf(KEY_ERROR to (e.localizedMessage ?: "Error de sincronización")))
        }
    }

    companion object {
        const val KEY_PAIR_ID = "pair_id"
        const val ALL_PAIRS_ID = -1L
        const val KEY_PROGRESS_FILE = "progress_file"
        const val KEY_PROGRESS_COMPLETED = "progress_completed"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_UPLOADED = "uploaded_count"
        const val KEY_DOWNLOADED = "downloaded_count"
        const val KEY_ERROR = "error_message"
        private const val MAX_RETRIES = 3
    }
}

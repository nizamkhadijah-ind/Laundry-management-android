package com.nizamkhadijah.laundrymanagement.data.export

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nizamkhadijah.laundrymanagement.ColdStartStartupGateState
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportExecutionOutcome
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportRepository
import kotlinx.coroutines.CancellationException

/**
 * Persistent WorkManager worker that executes a queued M6-04 export job.
 * Input contains only non-sensitive identifiers (businessId and jobId); the repository
 * re-validates live session, tenant, active user, and RBAC permission before reading data.
 */
class ExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    var exportRepositoryOverride: ExportRepository? = null

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID)?.trim().orEmpty()
        val businessId = inputData.getString(KEY_BUSINESS_ID)?.trim().orEmpty()
        if (jobId.isEmpty() || businessId.isEmpty()) {
            return Result.failure()
        }

        val isWakeUpAttempt = WorkManagerExportWorkScheduler.TAG_EXPORT_WAKEUP in tags
        val repository = exportRepositoryOverride ?: run {
            val app = applicationContext as? ZamiraWashApplication ?: return Result.failure()
            if (app.startupGateState.value !is ColdStartStartupGateState.Ready) {
                return if (isWakeUpAttempt) Result.success() else Result.retry()
            }
            app.appContainer.exportRepository
        }

        return try {
            when (repository.executeExportJob(jobId = jobId, targetBusinessId = businessId)) {
                is ExportExecutionOutcome.Completed,
                is ExportExecutionOutcome.AlreadyCompleted,
                ExportExecutionOutcome.AlreadyRunning -> Result.success()
                ExportExecutionOutcome.AwaitingAuthentication -> {
                    if (isWakeUpAttempt) Result.success() else Result.retry()
                }
                ExportExecutionOutcome.RetryLater -> Result.retry()
                ExportExecutionOutcome.AlreadyFailed,
                ExportExecutionOutcome.JobNotFound,
                is ExportExecutionOutcome.Failed -> Result.failure()
            }
        } catch (_: DatabaseMaintenanceInProgressException) {
            Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.failure()
        }
    }

    companion object {
        const val KEY_BUSINESS_ID = "export_business_id"
        const val KEY_JOB_ID = "export_job_id"
    }
}

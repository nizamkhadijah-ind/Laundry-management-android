package com.nizamkhadijah.laundrymanagement.data.export

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager

interface ExportWorkScheduler {
    fun enqueueExportJob(businessId: String, jobId: String)
    fun wakeUpQueuedExportJob(businessId: String, jobId: String)
    fun cancelExportJob(jobId: String)
    fun hasActiveScheduledWork(jobId: String): Boolean
}

/**
 * Persists background export jobs in WorkManager using unique per-job work names.
 * - Initial scheduling & startup reconciliation use ExistingWorkPolicy.KEEP so duplicate
 *   requests never execute the same job twice.
 * - Login wake-up uses targeted per-job inspection: if a specific job is ENQUEUED and
 *   waiting on retry backoff (runAttemptCount > 0 or future nextScheduleTimeMillis),
 *   it replaces ONLY that single unique job with an immediate zero-delay request;
 *   if it is RUNNING, it leaves it untouched; otherwise it uses ExistingWorkPolicy.KEEP.
 * WorkManager input stores only non-sensitive IDs (businessId, jobId); never credentials or tokens.
 */
class WorkManagerExportWorkScheduler(
    private val context: Context
) : ExportWorkScheduler {

    override fun enqueueExportJob(businessId: String, jobId: String) {
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            uniqueWorkName(jobId),
            ExistingWorkPolicy.KEEP,
            buildExportWorkRequest(businessId = businessId, jobId = jobId)
        )
    }

    override fun wakeUpQueuedExportJob(businessId: String, jobId: String) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val workName = uniqueWorkName(jobId)
        val infos = runCatching {
            workManager.getWorkInfosForUniqueWork(workName).get()
        }.getOrDefault(emptyList())

        // Never cancel or interrupt a job that is already validly RUNNING in WorkManager.
        if (infos.any { it.state == WorkInfo.State.RUNNING }) {
            return
        }

        val now = System.currentTimeMillis()
        val isWaitingOnRetryOrDelay = infos.any { info ->
            info.state == WorkInfo.State.ENQUEUED &&
                (info.runAttemptCount > 0 || info.nextScheduleTimeMillis > now + IMMEDIATE_SCHEDULE_TOLERANCE_MS)
        }
        val policy = if (isWaitingOnRetryOrDelay) {
            ExistingWorkPolicy.REPLACE
        } else {
            ExistingWorkPolicy.KEEP
        }

        workManager.enqueueUniqueWork(
            workName,
            policy,
            buildExportWorkRequest(businessId = businessId, jobId = jobId)
        )
    }

    override fun cancelExportJob(jobId: String) {
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(uniqueWorkName(jobId))
        }
    }

    override fun hasActiveScheduledWork(jobId: String): Boolean {
        return runCatching {
            val infos = WorkManager.getInstance(context.applicationContext)
                .getWorkInfosForUniqueWork(uniqueWorkName(jobId))
                .get()
            infos.any { info ->
                info.state == WorkInfo.State.ENQUEUED ||
                    info.state == WorkInfo.State.RUNNING ||
                    info.state == WorkInfo.State.BLOCKED
            }
        }.getOrDefault(false)
    }

    private fun buildExportWorkRequest(businessId: String, jobId: String) =
        OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(
                Data.Builder()
                    .putString(ExportWorker.KEY_BUSINESS_ID, businessId)
                    .putString(ExportWorker.KEY_JOB_ID, jobId)
                    .build()
            )
            .addTag(TAG_EXPORT_JOB)
            .addTag(businessTag(businessId))
            .build()

    companion object {
        const val TAG_EXPORT_JOB = "zamira_export_job"
        private const val IMMEDIATE_SCHEDULE_TOLERANCE_MS = 500L

        fun uniqueWorkName(jobId: String): String = "zamira_export_job_$jobId"

        fun businessTag(businessId: String): String = "zamira_export_biz_$businessId"
    }
}

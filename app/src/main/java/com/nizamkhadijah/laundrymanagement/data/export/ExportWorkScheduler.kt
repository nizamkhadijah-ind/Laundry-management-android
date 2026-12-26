package com.nizamkhadijah.laundrymanagement.data.export

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager

interface ExportWorkScheduler {
    fun enqueueExportJob(businessId: String, jobId: String)
    fun cancelExportJob(jobId: String)
    fun hasActiveScheduledWork(jobId: String): Boolean
}

/**
 * Persists background export jobs in WorkManager using unique per-job work names and
 * ExistingWorkPolicy.KEEP so duplicate requests never execute the same job twice.
 * WorkManager input stores only non-sensitive IDs (businessId, jobId); never credentials or tokens.
 */
class WorkManagerExportWorkScheduler(
    private val context: Context
) : ExportWorkScheduler {

    override fun enqueueExportJob(businessId: String, jobId: String) {
        val input = Data.Builder()
            .putString(ExportWorker.KEY_BUSINESS_ID, businessId)
            .putString(ExportWorker.KEY_JOB_ID, jobId)
            .build()

        val request = OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(input)
            .addTag(TAG_EXPORT_JOB)
            .addTag(businessTag(businessId))
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            uniqueWorkName(jobId),
            ExistingWorkPolicy.KEEP,
            request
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

    companion object {
        const val TAG_EXPORT_JOB = "zamira_export_job"

        fun uniqueWorkName(jobId: String): String = "zamira_export_job_$jobId"

        fun businessTag(businessId: String): String = "zamira_export_biz_$businessId"
    }
}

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
 * - Primary work (`zamira_export_job_<jobId>`) is ALWAYS scheduled with ExistingWorkPolicy.KEEP
 *   and is never replaced or cancelled by login wake-up, eliminating TOCTOU cancellation races
 *   against workers transitioning to RUNNING.
 * - Login wake-up uses a dedicated non-destructive unique wake-up work name
 *   (`zamira_export_wakeup_<jobId>`) with ExistingWorkPolicy.KEEP and TAG_EXPORT_WAKEUP.
 *   Both workers synchronize safely via in-process per-job mutex and atomic Room CAS
 *   (`QUEUED -> RUNNING`), so at most one worker ever writes the export file and G25 metadata.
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
        val primaryName = uniqueWorkName(jobId)
        val primaryInfos = runCatching {
            workManager.getWorkInfosForUniqueWork(primaryName).get()
        }.getOrDefault(emptyList())

        // Fast-path optimization only (not relied upon for safety, since we NEVER call REPLACE):
        // skip scheduling wake-up if primary work is already RUNNING or freshly ENQUEUED without delay.
        if (primaryInfos.any { it.state == WorkInfo.State.RUNNING }) {
            return
        }
        val now = System.currentTimeMillis()
        val hasImmediatePrimary = primaryInfos.any { info ->
            info.state == WorkInfo.State.ENQUEUED &&
                info.runAttemptCount == 0 &&
                info.nextScheduleTimeMillis <= now + IMMEDIATE_SCHEDULE_TOLERANCE_MS
        }
        if (hasImmediatePrimary) {
            return
        }

        val hasActivePrimary = primaryInfos.any { info ->
            info.state == WorkInfo.State.ENQUEUED ||
                info.state == WorkInfo.State.RUNNING ||
                info.state == WorkInfo.State.BLOCKED
        }
        if (!hasActivePrimary) {
            // Primary work is absent or finished while DB is still QUEUED: restore primary work with KEEP.
            workManager.enqueueUniqueWork(
                primaryName,
                ExistingWorkPolicy.KEEP,
                buildExportWorkRequest(businessId = businessId, jobId = jobId)
            )
            return
        }

        // Primary work is ENQUEUED in retry backoff/delay. Never REPLACE/cancel primaryName (it might
        // concurrently transition to RUNNING). Instead enqueue an immediate non-destructive wake-up work
        // with ExistingWorkPolicy.KEEP so repeated logins never churn and RUNNING work is never cancelled.
        workManager.enqueueUniqueWork(
            wakeUpWorkName(jobId),
            ExistingWorkPolicy.KEEP,
            buildExportWorkRequest(
                businessId = businessId,
                jobId = jobId,
                isWakeUp = true
            )
        )
    }

    override fun cancelExportJob(jobId: String) {
        runCatching {
            val workManager = WorkManager.getInstance(context.applicationContext)
            workManager.cancelUniqueWork(uniqueWorkName(jobId))
            workManager.cancelUniqueWork(wakeUpWorkName(jobId))
        }
    }

    override fun hasActiveScheduledWork(jobId: String): Boolean {
        return runCatching {
            val workManager = WorkManager.getInstance(context.applicationContext)
            val primaryActive = workManager.getWorkInfosForUniqueWork(uniqueWorkName(jobId)).get().any { info ->
                info.state == WorkInfo.State.ENQUEUED ||
                    info.state == WorkInfo.State.RUNNING ||
                    info.state == WorkInfo.State.BLOCKED
            }
            if (primaryActive) return@runCatching true
            workManager.getWorkInfosForUniqueWork(wakeUpWorkName(jobId)).get().any { info ->
                info.state == WorkInfo.State.ENQUEUED ||
                    info.state == WorkInfo.State.RUNNING ||
                    info.state == WorkInfo.State.BLOCKED
            }
        }.getOrDefault(false)
    }

    private fun buildExportWorkRequest(
        businessId: String,
        jobId: String,
        isWakeUp: Boolean = false
    ) = OneTimeWorkRequestBuilder<ExportWorker>()
        .setInputData(
            Data.Builder()
                .putString(ExportWorker.KEY_BUSINESS_ID, businessId)
                .putString(ExportWorker.KEY_JOB_ID, jobId)
                .build()
        )
        .addTag(TAG_EXPORT_JOB)
        .addTag(businessTag(businessId))
        .apply {
            if (isWakeUp) {
                addTag(TAG_EXPORT_WAKEUP)
            }
        }
        .build()

    companion object {
        const val TAG_EXPORT_JOB = "zamira_export_job"
        const val TAG_EXPORT_WAKEUP = "zamira_export_wakeup"
        private const val IMMEDIATE_SCHEDULE_TOLERANCE_MS = 500L

        fun uniqueWorkName(jobId: String): String = "zamira_export_job_$jobId"

        fun wakeUpWorkName(jobId: String): String = "zamira_export_wakeup_$jobId"

        fun businessTag(businessId: String): String = "zamira_export_biz_$businessId"
    }
}

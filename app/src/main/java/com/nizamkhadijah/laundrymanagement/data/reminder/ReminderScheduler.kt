package com.nizamkhadijah.laundrymanagement.data.reminder

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Coordinates offline WorkManager reminder evaluation without exact alarms.
 * Safe across app restarts because WorkManager persists periodic requests in its own DB.
 */
class ReminderScheduler(
    private val context: Context
) {
    fun schedulePeriodicEvaluation(businessId: String? = null) {
        val input = Data.Builder().apply {
            if (!businessId.isNullOrBlank()) {
                putString(ReminderEvaluationWorker.KEY_BUSINESS_ID, businessId)
            }
        }.build()

        val request = PeriodicWorkRequestBuilder<ReminderEvaluationWorker>(
            PERIODIC_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5L, TimeUnit.MINUTES)
            .addTag(TAG_REMINDER_EVAL)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerImmediateEvaluation(businessId: String? = null) {
        val input = Data.Builder().apply {
            if (!businessId.isNullOrBlank()) {
                putString(ReminderEvaluationWorker.KEY_BUSINESS_ID, businessId)
            }
        }.build()

        val request = OneTimeWorkRequestBuilder<ReminderEvaluationWorker>()
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 2L, TimeUnit.MINUTES)
            .addTag(TAG_REMINDER_EVAL)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelAll() {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(UNIQUE_IMMEDIATE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK_NAME = "zamira_reminder_periodic_eval"
        const val UNIQUE_IMMEDIATE_WORK_NAME = "zamira_reminder_immediate_eval"
        const val TAG_REMINDER_EVAL = "zamira_reminder_eval"
        const val PERIODIC_INTERVAL_MINUTES = 15L
    }
}

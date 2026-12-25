package com.nizamkhadijah.laundrymanagement.data.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nizamkhadijah.laundrymanagement.ColdStartStartupGateState
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import kotlinx.coroutines.CancellationException

/**
 * Offline-first periodic worker that evaluates M6-03 reminders against Room without
 * requiring exact alarms or network access.
 *
 * Defers cleanly via [Result.retry] when M6-01/M6-02 database maintenance is active.
 */
class ReminderEvaluationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ZamiraWashApplication ?: return Result.success()

        // Never run reminder evaluation while cold-start restore / upgrade gate is active.
        if (app.startupGateState.value !is ColdStartStartupGateState.Ready) {
            return Result.retry()
        }
        val container = app.appContainer

        val businessId = inputData.getString(KEY_BUSINESS_ID)?.takeIf { it.isNotBlank() }
            ?: try {
                container.databaseOperationCoordinator.withDatabaseOperation {
                    container.database.businessDao().getPrimaryBusiness()
                        ?.takeIf { it.businessStatus == BusinessStatus.ACTIVE.name }
                        ?.id
                }
            } catch (_: DatabaseMaintenanceInProgressException) {
                return Result.retry()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return Result.retry()
            }
            ?: return Result.success()

        return try {
            container.reminderEvaluationEngine.evaluateBusiness(
                businessId = businessId,
                dispatchLocalNotifications = true
            )
            Result.success()
        } catch (_: DatabaseMaintenanceInProgressException) {
            Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_BUSINESS_ID = "business_id"
    }
}

package com.nizamkhadijah.laundrymanagement.domain.dashboard

/**
 * Half-open UTC epoch millisecond range `[startUtcMillis, endUtcMillis)` representing one local
 * calendar day in the active business's configured timezone.
 */
data class LocalDayUtcRange(
    val startUtcMillis: Long,
    val endUtcMillis: Long,
    val businessTimezoneId: String
)

sealed interface HomeDashboardReadResult<out T> {
    data class Success<T>(val data: T) : HomeDashboardReadResult<T>
    data class AuthorizationFailure(val message: String) : HomeDashboardReadResult<Nothing>
    data class DatabaseFailure(val message: String) : HomeDashboardReadResult<Nothing>
}

/**
 * Domain repository boundary for Home Dashboard summary metrics (M5-HOME-01).
 *
 * Each metric is read independently so a failure in one query never hides or fails the other.
 */
interface HomeDashboardRepository {
    suspend fun getConfirmedCashInToday(): HomeDashboardReadResult<Long>
    suspend fun getOrdersCreatedTodayCount(): HomeDashboardReadResult<Int>
}

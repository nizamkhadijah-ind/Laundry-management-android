package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardReadResult
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardRepository
import com.nizamkhadijah.laundrymanagement.domain.dashboard.LocalDayUtcRange
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Room-backed implementation of [HomeDashboardRepository] (M5-HOME-01 / M6-01B-13).
 *
 * Enforces active business/user/session scoping via [ProcessAuthSessionStore] lease checks,
 * protects all Room access through [DatabaseOperationCoordinator] in `executeScopedRead`,
 * allows both active OWNER and EMPLOYEE sessions to read today's summary numbers, and computes
 * half-open day boundaries `[startUtcMillis, endUtcMillis)` using `businesses.business_timezone`.
 *
 * Lock ordering contract in [executeScopedRead]:
 * `sessionStore.acquireMutationLease() -> in-memory session check -> ioDispatcher ->`
 * `ensureActive -> databaseOperationCoordinator.withDatabaseOperation ->`
 * `ensureActive -> sessionStore.executeWithVerifiedLease -> single AppDatabase.runInTransaction`
 * (`lease.close()` in `finally`).
 */
class HomeDashboardRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : HomeDashboardRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val paymentDao = database.paymentDao()
    private val orderDao = database.orderDao()

    override suspend fun getConfirmedCashInToday(): HomeDashboardReadResult<Long> {
        return executeScopedRead(
            databaseErrorMessage = "Gagal membaca uang masuk hari ini dari database lokal."
        ) { businessId, dayRange ->
            paymentDao.sumConfirmedNetReceivedInRangeSync(
                businessId = businessId,
                startUtcMillis = dayRange.startUtcMillis,
                endUtcMillis = dayRange.endUtcMillis
            )
        }
    }

    override suspend fun getOrdersCreatedTodayCount(): HomeDashboardReadResult<Int> {
        return executeScopedRead(
            databaseErrorMessage = "Gagal membaca jumlah pesanan hari ini dari database lokal."
        ) { businessId, dayRange ->
            orderDao.countCreatedInRangeSync(
                businessId = businessId,
                startUtcMillis = dayRange.startUtcMillis,
                endUtcMillis = dayRange.endUtcMillis
            )
        }
    }

    private suspend fun <T> executeScopedRead(
        databaseErrorMessage: String,
        query: (businessId: String, dayRange: LocalDayUtcRange) -> T
    ): HomeDashboardReadResult<T> {
        val lease = sessionStore.acquireMutationLease()
            ?: return HomeDashboardReadResult.AuthorizationFailure(
                message = "Sesi pengguna tidak aktif."
            )

        return try {
            val session = lease.session
            val businessId = session.businessId.trim()
            val actorId = session.ownerId.trim()
            if (businessId.isEmpty() || actorId.isEmpty()) {
                return HomeDashboardReadResult.AuthorizationFailure(
                    message = "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable<HomeDashboardReadResult<T>> {
                                        val validBusiness = validateSessionAndResolveBusiness(
                                            session = session,
                                            businessId = businessId,
                                            actorId = actorId
                                        ) ?: return@Callable HomeDashboardReadResult.AuthorizationFailure(
                                            message = "Sesi pengguna tidak sah untuk membaca ringkasan."
                                        )

                                        val dayRange = resolveBusinessDayUtcRange(
                                            rawTimezone = validBusiness.businessTimezone,
                                            nowUtcMillis = utcTimeProvider()
                                        ) ?: return@Callable HomeDashboardReadResult.DatabaseFailure(
                                            message = "Zona waktu bisnis tidak valid."
                                        )

                                        HomeDashboardReadResult.Success(
                                            query(validBusiness.id, dayRange)
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED ->
                                    HomeDashboardReadResult.AuthorizationFailure("Sesi pengguna telah berakhir.")
                                SessionInvalidationReason.REPLACED ->
                                    HomeDashboardReadResult.AuthorizationFailure("Sesi pengguna telah berubah.")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: SQLiteException) {
                        HomeDashboardReadResult.DatabaseFailure(message = databaseErrorMessage)
                    } catch (_: Exception) {
                        HomeDashboardReadResult.DatabaseFailure(message = databaseErrorMessage)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun validateSessionAndResolveBusiness(
        session: AuthenticatedOwnerSession,
        businessId: String,
        actorId: String
    ): ValidatedBusinessContext? {
        val business = businessDao.getBusinessByIdSync(businessId) ?: return null
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return null
        }

        val actor = userDao.getUserByIdSync(actorId) ?: return null
        if (actor.businessId != business.id) {
            return null
        }
        val actorStatus = runCatching {
            UserStatus.fromStorage(actor.status)
        }.getOrNull()
        val actorRole = runCatching {
            UserRole.fromStorage(actor.role)
        }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE || actorRole == null) {
            return null
        }

        val boundSessionId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
        if (boundSessionId != null) {
            val storedSession = userSessionDao.getSessionByIdSync(boundSessionId) ?: return null
            val storedStatus = runCatching {
                UserSessionStatus.fromStorage(storedSession.status)
            }.getOrNull()
            if (storedSession.businessId != business.id ||
                storedSession.userId != actor.id ||
                storedStatus != UserSessionStatus.ACTIVE
            ) {
                return null
            }
        }

        return ValidatedBusinessContext(
            id = business.id,
            businessTimezone = business.businessTimezone
        )
    }

    private data class ValidatedBusinessContext(
        val id: String,
        val businessTimezone: String
    )

    companion object {
        internal fun resolveBusinessDayUtcRange(
            rawTimezone: String,
            nowUtcMillis: Long
        ): LocalDayUtcRange? {
            val timezoneId = rawTimezone.trim().ifEmpty { DEFAULT_BUSINESS_TIMEZONE }
            val businessZone = try {
                ZoneId.of(timezoneId)
            } catch (_: DateTimeException) {
                return null
            }
            return computeBusinessDayUtcRange(
                nowUtcMillis = nowUtcMillis,
                businessZone = businessZone
            )
        }

        internal fun computeBusinessDayUtcRange(
            nowUtcMillis: Long,
            businessZone: ZoneId
        ): LocalDayUtcRange {
            val localDate = Instant.ofEpochMilli(nowUtcMillis).atZone(businessZone).toLocalDate()
            val startUtcMillis = localDate.atStartOfDay(businessZone).toInstant().toEpochMilli()
            val endUtcMillis = localDate.plusDays(1).atStartOfDay(businessZone).toInstant().toEpochMilli()
            return LocalDayUtcRange(
                startUtcMillis = startUtcMillis,
                endUtcMillis = endUtcMillis,
                businessTimezoneId = businessZone.id
            )
        }
    }
}

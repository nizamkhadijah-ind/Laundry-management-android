package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessReportSummary
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerReportData
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.FinancialReportData
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalReportData
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReportDateRangeCalculator
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.repository.BusinessReportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.ReportRepository
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class ReportRepositoryImpl(
    private val database: AppDatabase,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : ReportRepository {

    private val authHelper = M603RepositoryAuthHelper(database)
    private val businessDao = database.businessDao()
    private val userPermissionDao = database.userPermissionDao()
    private val paymentDao = database.paymentDao()
    private val financialAccountDao = database.financialAccountDao()
    private val reportReadDao = database.reportReadDao()

    override suspend fun getBusinessReport(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        period: ReportPeriod,
        customRange: DateRange?
    ): BusinessReportResult = withContext(ioDispatcher) {
        coroutineContext.ensureActive()

        val trimmedTargetBusinessId = targetBusinessId.trim()
        if (trimmedTargetBusinessId.isEmpty()) {
            return@withContext BusinessReportResult.InvalidSession
        }

        if (period == ReportPeriod.CUSTOM && (customRange == null || !customRange.isValid())) {
            return@withContext BusinessReportResult.InvalidInput("Rentang tanggal kustom tidak valid.")
        }

        val block: () -> BusinessReportResult = {
            try {
                database.runInTransaction(
                    Callable {
                        val authResult = authHelper.authorizeActiveUserSync(
                            session = session,
                            targetBusinessId = trimmedTargetBusinessId,
                            requireOwner = false
                        )
                        val auth = when (authResult) {
                            is M603AuthSyncResult.Authorized -> authResult
                            is M603AuthSyncResult.Denied -> {
                                return@Callable when (authResult.reason) {
                                    M603AuthFailureReason.InvalidSession -> BusinessReportResult.InvalidSession
                                    M603AuthFailureReason.TenantMismatch -> BusinessReportResult.TenantMismatch
                                    M603AuthFailureReason.ActorNotAuthorized -> BusinessReportResult.PermissionDenied
                                }
                            }
                        }

                        if (auth.actorRole == UserRole.EMPLOYEE) {
                            val perm = userPermissionDao.getPermissionSync(
                                businessId = auth.businessId,
                                userId = auth.actorId,
                                permissionCode = PermissionCode.REPORT_VIEW.name
                            )
                            if (perm == null || perm.isAllowed != 1) {
                                return@Callable BusinessReportResult.PermissionDenied
                            }
                        }

                        val business = businessDao.getBusinessByIdSync(auth.businessId)
                            ?: return@Callable BusinessReportResult.InvalidSession
                        val zoneId = ReportDateRangeCalculator.resolveZoneIdOrNull(business.businessTimezone)
                            ?: return@Callable BusinessReportResult.DatabaseError("Zona waktu bisnis tidak valid.")

                        val nowMillis = utcTimeProvider()
                        val dateRange = ReportDateRangeCalculator.computeDateRange(
                            period = period,
                            customRange = customRange,
                            zoneId = zoneId,
                            nowMillis = nowMillis
                        ) ?: return@Callable BusinessReportResult.InvalidInput("Rentang tanggal laporan tidak valid.")

                        val start = dateRange.startUtcMillis
                        val end = dateRange.endUtcMillis

                        // Operational Report (Domain B/C)
                        val totalOrdersCount = reportReadDao.countOrdersInRangeSync(auth.businessId, start, end)
                        val orderStatusDistribution = reportReadDao
                            .getOrderStatusDistributionInRangeSync(auth.businessId, start, end)
                            .associate { it.status to it.count }
                        val totalOrderValue = reportReadDao.sumActiveOrderGrandTotalInRangeSync(auth.businessId, start, end)
                        val productionSummary = reportReadDao
                            .getProductionStageSummaryInRangeSync(auth.businessId, start, end)
                            .associate { it.status to it.count }
                        val handoverSummary = reportReadDao
                            .getHandoverSummaryInRangeSync(auth.businessId, start, end)
                            .associate { it.status to it.count }

                        val operational = OperationalReportData(
                            totalOrdersCount = totalOrdersCount,
                            orderStatusDistribution = orderStatusDistribution,
                            totalOrderValue = totalOrderValue,
                            productionSummary = productionSummary,
                            handoverSummary = handoverSummary
                        )

                        // Financial Report (Domain D — strictly 8 separated metrics)
                        val actualReceiptsConfirmed = paymentDao.sumConfirmedNetReceivedInRangeSync(
                            businessId = auth.businessId,
                            startUtcMillis = start,
                            endUtcMillis = end
                        )
                        val pendingPayments = reportReadDao.sumPendingPaymentsInRangeSync(auth.businessId, start, end)
                        val depositUsage = reportReadDao.sumDepositUsageInRangeSync(auth.businessId, start, end)
                        val creditUsage = reportReadDao.sumCreditUsageInRangeSync(auth.businessId, start, end)
                        val openReceivables = reportReadDao.sumOpenReceivablesSync(auth.businessId)
                        val realizedRefunds = reportReadDao.sumRealizedRefundsInRangeSync(auth.businessId, start, end)
                        val activeCashBalance = financialAccountDao
                            .listActiveByBusinessSync(auth.businessId)
                            .filter {
                                it.accountType == FinancialAccountType.CASH.name &&
                                    it.status == FinancialAccountStatus.ACTIVE.name
                            }
                            .sumOf { account ->
                                account.openingBalance + financialAccountDao.computePostedLedgerDeltaSync(
                                    businessId = auth.businessId,
                                    accountId = account.id
                                )
                            }

                        val financial = FinancialReportData(
                            orderValue = totalOrderValue,
                            actualReceiptsConfirmed = actualReceiptsConfirmed,
                            pendingPayments = pendingPayments,
                            depositUsage = depositUsage,
                            creditUsage = creditUsage,
                            openReceivables = openReceivables,
                            realizedRefunds = realizedRefunds,
                            activeCashBalance = activeCashBalance
                        )

                        // Customer Report (Domain B)
                        val newCustomersCount = reportReadDao.countNewCustomersInRangeSync(auth.businessId, start, end)
                        val customersWithOrdersCount = reportReadDao.countCustomersWithOrdersInRangeSync(auth.businessId, start, end)
                        val repeatTransactionCustomersCount = reportReadDao.countRepeatCustomersInRangeSync(auth.businessId, start, end)
                        val activeCustomersCount = reportReadDao.countActiveCustomersSync(auth.businessId)

                        val customerReport = CustomerReportData(
                            newCustomersCount = newCustomersCount,
                            customersWithOrdersCount = customersWithOrdersCount,
                            repeatTransactionCustomersCount = repeatTransactionCustomersCount,
                            activeCustomersCount = activeCustomersCount
                        )

                        val summary = BusinessReportSummary(
                            period = period,
                            dateRange = dateRange,
                            operational = operational,
                            financial = financial,
                            customer = customerReport,
                            snapshotTimestamp = nowMillis,
                            businessTimezone = zoneId.id,
                            actorRole = auth.actorRole
                        )

                        BusinessReportResult.Success(summary)
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SQLiteException) {
                BusinessReportResult.DatabaseError("Gagal menghasilkan laporan bisnis dari database lokal.", e)
            } catch (e: Exception) {
                BusinessReportResult.DatabaseError("Gagal menghasilkan laporan bisnis.", e)
            }
        }

        if (databaseOperationCoordinator != null) {
            databaseOperationCoordinator.withDatabaseOperation {
                coroutineContext.ensureActive()
                block()
            }
        } else {
            block()
        }
    }
}

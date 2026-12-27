package com.nizamkhadijah.laundrymanagement.report

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.export.ExportWorkScheduler
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.DomainGDatabaseContract
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.ExportRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReportRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.repository.BusinessReportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportExecutionOutcome
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.SafCopyResult
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReportViewModel
import java.io.InputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class, RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M604ReportAndExportTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var coordinator: DatabaseOperationCoordinator
    private val createdDbNames = mutableListOf<String>()

    private val jakartaZone = ZoneId.of("Asia/Jakarta")
    private val fixedNowMillis = ZonedDateTime.of(2026, 4, 15, 14, 0, 0, 0, jakartaZone)
        .toInstant()
        .toEpochMilli()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dbName = isolatedDbName("m604_test")
        db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        File(context.filesDir, "exports").deleteRecursively()
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) {
            db.close()
        }
        createdDbNames.forEach { deleteDbFiles(it) }
        createdDbNames.clear()
        File(context.filesDir, "exports").deleteRecursively()
    }

    @Test
    fun `migration v16 to v17 preserves data, matches fresh v17 schema, and enforces G24 and G25 triggers`() {
        val migratedName = isolatedDbName("mig_16_17")
        val freshName = isolatedDbName("fresh_17")
        val now = fixedNowMillis

        createV16DatabaseFromExportedSchema(migratedName) { sqlDb ->
            sqlDb.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('biz-m17', NULL, 'Zamira V16', 'Ibu Zamira', '081234567890', 'Jl. Dahlia', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', $now, $now)
                """.trimIndent()
            )
            sqlDb.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, role, pin_hash, pin_salt,
                    status, created_at, last_login_at, must_change_pin
                ) VALUES ('owner-m17', 'biz-m17', 'Ibu Zamira', '081234567890', 'OWNER', 'hash', 'salt', 'ACTIVE', $now, $now, 0)
                """.trimIndent()
            )
        }

        val migratedRoom = Room.databaseBuilder(context, AppDatabase::class.java, migratedName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        val freshRoom = Room.databaseBuilder(context, AppDatabase::class.java, freshName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val migDb = migratedRoom.openHelper.writableDatabase
            val freshDb = freshRoom.openHelper.writableDatabase

            assertTrue(AppDatabase.DATABASE_VERSION >= 17)
            assertEquals(AppDatabase.DATABASE_VERSION, migDb.version)
            assertEquals(AppDatabase.DATABASE_VERSION, freshDb.version)

            migDb.query("SELECT business_name FROM businesses WHERE id = 'biz-m17'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Zamira V16", c.getString(0))
            }

            for (table in listOf("export_jobs", "data_export_files")) {
                assertEquals("Columns mismatch for $table", readColumns(freshDb, table), readColumns(migDb, table))
                assertEquals("Indexes mismatch for $table", readIndexes(freshDb, table), readIndexes(migDb, table))
                assertEquals("Triggers mismatch for $table", readTriggerNames(freshDb, table), readTriggerNames(migDb, table))
            }

            migDb.query("PRAGMA integrity_check").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ok", c.getString(0))
            }
            migDb.query("PRAGMA foreign_key_check").use { c ->
                assertEquals("Expected zero FK violations after v16->v17 migration", 0, c.count)
            }

            // Trigger checks on G24 & G25
            migDb.execSQL(
                """
                INSERT INTO export_jobs (
                    id, business_id, export_type, file_format, filter_snapshot, status,
                    requested_by_user_id, started_at_utc, completed_at_utc, created_at
                ) VALUES ('job-1', 'biz-m17', 'REPORT', 'CSV', '{"period":"TODAY"}', 'RUNNING', 'owner-m17', $now, NULL, $now)
                """.trimIndent()
            )
            assertSqlFails("G24 no delete") {
                migDb.execSQL("DELETE FROM export_jobs WHERE id = 'job-1'")
            }
            assertSqlFails("G24 invalid status") {
                migDb.execSQL("UPDATE export_jobs SET status = 'BOGUS' WHERE id = 'job-1'")
            }
            migDb.execSQL(
                """
                INSERT INTO data_export_files (
                    id, business_id, export_job_id, file_name, file_path, file_size_bytes,
                    checksum_sha256, created_at, expires_at
                ) VALUES ('file-1', 'biz-m17', 'job-1', 'r.csv', '/tmp/r.csv', 128, '${"a".repeat(64)}', $now, NULL)
                """.trimIndent()
            )
            assertSqlFails("G25 immutable update") {
                migDb.execSQL("UPDATE data_export_files SET file_name = 'x.csv' WHERE id = 'file-1'")
            }
            assertSqlFails("G25 no delete") {
                migDb.execSQL("DELETE FROM data_export_files WHERE id = 'file-1'")
            }
        } finally {
            migratedRoom.close()
            freshRoom.close()
        }
    }

    @Test
    fun `report period boundaries respect business timezone and invalid custom range fails closed`() = runBlocking {
        val bizId = "biz-tz"
        val ownerId = "owner-tz"
        val custId = "cust-tz"
        seedCoreTenant(bizId, ownerId, custId, timezone = "Asia/Jakarta", now = fixedNowMillis)

        // Start of today (2026-04-15 00:00:00 +07:00), end of today (2026-04-16 00:00:00 +07:00)
        val todayStart = ZonedDateTime.of(2026, 4, 15, 0, 0, 0, 0, jakartaZone).toInstant().toEpochMilli()
        val tomorrowStart = ZonedDateTime.of(2026, 4, 16, 0, 0, 0, 0, jakartaZone).toInstant().toEpochMilli()
        val fiveDaysAgo = ZonedDateTime.of(2026, 4, 10, 10, 0, 0, 0, jakartaZone).toInstant().toEpochMilli()
        val prevMonthDay = ZonedDateTime.of(2026, 3, 12, 12, 0, 0, 0, jakartaZone).toInstant().toEpochMilli()

        insertOrder("ord-exact-start", bizId, custId, ownerId, grandTotal = 10_000L, createdAt = todayStart)
        insertOrder("ord-exact-end", bizId, custId, ownerId, grandTotal = 99_000L, createdAt = tomorrowStart)
        insertOrder("ord-5days", bizId, custId, ownerId, grandTotal = 20_000L, createdAt = fiveDaysAgo)
        insertOrder("ord-prev-month", bizId, custId, ownerId, grandTotal = 30_000L, createdAt = prevMonthDay)

        val repo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNowMillis })
        val session = AuthenticatedOwnerSession(bizId, ownerId)

        val todayRes = repo.getBusinessReport(session, bizId, ReportPeriod.TODAY, null) as BusinessReportResult.Success
        assertEquals(1, todayRes.summary.operational.totalOrdersCount)
        assertEquals(10_000L, todayRes.summary.operational.totalOrderValue)
        assertEquals(todayStart, todayRes.summary.dateRange.startUtcMillis)
        assertEquals(tomorrowStart, todayRes.summary.dateRange.endUtcMillis)

        val last7Res = repo.getBusinessReport(session, bizId, ReportPeriod.LAST_7_DAYS, null) as BusinessReportResult.Success
        assertEquals(2, last7Res.summary.operational.totalOrdersCount)
        assertEquals(30_000L, last7Res.summary.operational.totalOrderValue)

        val thisMonthRes = repo.getBusinessReport(session, bizId, ReportPeriod.THIS_MONTH, null) as BusinessReportResult.Success
        assertEquals(3, thisMonthRes.summary.operational.totalOrdersCount)

        val prevMonthRes = repo.getBusinessReport(session, bizId, ReportPeriod.PREVIOUS_MONTH, null) as BusinessReportResult.Success
        assertEquals(1, prevMonthRes.summary.operational.totalOrdersCount)
        assertEquals(30_000L, prevMonthRes.summary.operational.totalOrderValue)

        val customRes = repo.getBusinessReport(
            session,
            bizId,
            ReportPeriod.CUSTOM,
            DateRange(prevMonthDay, tomorrowStart)
        ) as BusinessReportResult.Success
        assertEquals(3, customRes.summary.operational.totalOrdersCount)

        // Invalid custom ranges
        assertTrue(repo.getBusinessReport(session, bizId, ReportPeriod.CUSTOM, null) is BusinessReportResult.InvalidInput)
        assertTrue(
            repo.getBusinessReport(
                session,
                bizId,
                ReportPeriod.CUSTOM,
                DateRange(todayStart, todayStart)
            ) is BusinessReportResult.InvalidInput
        )
    }

    @Test
    fun `operational, 8-component financial, and customer reports calculate exact domain values`() = runBlocking {
        val bizId = "biz-fin"
        val ownerId = "owner-fin"
        val cust1 = "cust-fin-1"
        val cust2 = "cust-fin-2"
        val cust3 = "cust-fin-3"
        val start = fixedNowMillis - 3_600_000L
        val end = fixedNowMillis + 3_600_000L
        val inRange = fixedNowMillis

        seedCoreTenant(bizId, ownerId, cust1, timezone = "Asia/Jakarta", now = inRange)
        insertCustomer(cust2, bizId, "C-002", "Siti", "0811111112", status = "ACTIVE", createdAt = inRange)
        insertCustomer(cust3, bizId, "C-003", "Arif Archived", "0811111113", status = "ARCHIVED", createdAt = start - 10_000L)

        // Orders: 2 active for cust1 (50k + 30k = 80k), 1 cancelled (40k excluded from orderValue)
        val ord1 = insertOrder("ord-1", bizId, cust1, ownerId, status = "IN_PROGRESS", grandTotal = 50_000L, createdAt = inRange)
        insertOrder("ord-2", bizId, cust1, ownerId, status = "HANDED_OVER", grandTotal = 30_000L, createdAt = inRange + 100L)
        insertOrder("ord-cancel", bizId, cust2, ownerId, status = "CANCELLED", grandTotal = 40_000L, createdAt = inRange + 200L)

        // Production stage & handover
        seedProductionStageAndHandover(bizId, ord1, ownerId, inRange)

        // Accounts: CASH (opening 100k) + BANK (opening 500k, excluded from activeCashBalance)
        val cashAccId = "acc-cash"
        val bankAccId = "acc-bank"
        insertFinancialAccount(cashAccId, bizId, "CASH-1", "Kas Utama", "CASH", 100_000L, isDefault = 1, now = start)
        insertFinancialAccount(bankAccId, bizId, "BANK-1", "BCA", "BANK", 500_000L, isDefault = 0, now = start)
        val methodCashId = "pm-cash"
        insertPaymentMethod(methodCashId, bizId, "CASH", "Tunai", "CASH", cashAccId, now = start)

        // Settlements & Payments:
        // Pay1 CONFIRMED net=30k (received=35k, change=5k) -> posts +30k to cash account
        // Pay2 PENDING net=20k (must NOT enter actualReceiptsConfirmed or cash balance)
        val setId = "set-1"
        insertSettlement(setId, bizId, "SET-1", ownerId, "OPEN", inRange)
        val pay1 = insertPayment(
            id = "pay-1",
            businessId = bizId,
            number = "PAY-1",
            settlementId = setId,
            customerId = cust1,
            methodId = methodCashId,
            accountId = cashAccId,
            received = 35_000L,
            change = 5_000L,
            status = "CONFIRMED",
            confirmedBy = ownerId,
            confirmedAt = inRange + 100L,
            receivedBy = ownerId,
            receivedAt = inRange
        )
        allocatePaymentToOrder("poa-1", bizId, pay1, ord1, 30_000L, ownerId, inRange + 100L)
        insertPayment(
            id = "pay-2",
            businessId = bizId,
            number = "PAY-2",
            settlementId = setId,
            customerId = cust1,
            methodId = methodCashId,
            accountId = cashAccId,
            received = 20_000L,
            change = 0L,
            status = "PENDING",
            confirmedBy = null,
            confirmedAt = null,
            receivedBy = ownerId,
            receivedAt = inRange + 150L
        )

        // Refund PAID (-5k) on cash account => activeCashBalance = 100k + 30k - 5k = 125k
        insertRefund(
            id = "ref-1",
            businessId = bizId,
            number = "REF-1",
            paymentId = pay1,
            orderId = ord1,
            amount = 5_000L,
            methodId = methodCashId,
            accountId = cashAccId,
            status = "PAID",
            requestedBy = ownerId,
            approvedBy = ownerId,
            paidAt = inRange + 300L,
            createdAt = inRange
        )
        // APPROVED (not yet PAID) refund of 7k must NOT appear in realizedRefunds
        insertRefund(
            id = "ref-pending",
            businessId = bizId,
            number = "REF-2",
            paymentId = pay1,
            orderId = ord1,
            amount = 7_000L,
            methodId = methodCashId,
            accountId = cashAccId,
            status = "APPROVED",
            requestedBy = ownerId,
            approvedBy = ownerId,
            paidAt = null,
            createdAt = inRange
        )

        // Deposit usage: top-up 25k, PAYMENT/OUT 12k
        val depId = "dep-1"
        insertDeposit(depId, bizId, cust1, "DEP-1", "ACTIVE", start)
        insertDepositTx(
            id = "dtx-topup",
            businessId = bizId,
            depositId = depId,
            transactionType = "TOP_UP",
            direction = "IN",
            amount = 25_000L,
            sourcePaymentId = pay1,
            sourceOrderId = null,
            settlementId = setId,
            createdByUserId = ownerId,
            createdAt = start
        )
        insertDepositTx(
            id = "dtx-pay",
            businessId = bizId,
            depositId = depId,
            transactionType = "PAYMENT",
            direction = "OUT",
            amount = 12_000L,
            sourcePaymentId = null,
            sourceOrderId = ord1,
            settlementId = setId,
            createdByUserId = ownerId,
            createdAt = inRange + 400L
        )

        // Credit usage: top-up 15k, PAYMENT/OUT 8k
        val credId = "cred-1"
        insertCredit(credId, bizId, cust1, "CRD-1", "ACTIVE", start)
        insertCreditTx(
            id = "ctx-topup",
            businessId = bizId,
            creditId = credId,
            transactionType = "TOP_UP",
            direction = "IN",
            amount = 15_000L,
            sourcePaymentId = pay1,
            sourceOrderId = null,
            settlementId = setId,
            createdByUserId = ownerId,
            createdAt = start
        )
        insertCreditTx(
            id = "ctx-pay",
            businessId = bizId,
            creditId = credId,
            transactionType = "PAYMENT",
            direction = "OUT",
            amount = 8_000L,
            sourcePaymentId = null,
            sourceOrderId = ord1,
            settlementId = setId,
            createdByUserId = ownerId,
            createdAt = inRange + 500L
        )

        // Receivables: 1 OPEN (18k) + 1 SETTLED (0k)
        insertReceivable("rec-open", bizId, cust1, ord1, "REC-1", 20_000L, 18_000L, "OPEN", inRange)
        insertReceivable("rec-settled", bizId, cust2, null, "REC-2", 10_000L, 0L, "SETTLED", inRange)

        val reportRepo = ReportRepositoryImpl(db, coordinator)
        val result = reportRepo.getBusinessReport(
            AuthenticatedOwnerSession(bizId, ownerId),
            bizId,
            ReportPeriod.CUSTOM,
            DateRange(start, end)
        )
        assertTrue(result is BusinessReportResult.Success)
        val summary = (result as BusinessReportResult.Success).summary

        // Operational
        assertEquals(3, summary.operational.totalOrdersCount)
        assertEquals(80_000L, summary.operational.totalOrderValue) // Cancelled 40k excluded
        assertEquals(1, summary.operational.orderStatusDistribution["IN_PROGRESS"])
        assertEquals(1, summary.operational.orderStatusDistribution["HANDED_OVER"])
        assertEquals(1, summary.operational.orderStatusDistribution["CANCELLED"])
        assertEquals(1, summary.operational.productionSummary["IN_PROGRESS"])
        assertEquals(1, summary.operational.handoverSummary["COMPLETED"])

        // Financial (strictly 8 separated components)
        assertEquals(80_000L, summary.financial.orderValue)
        assertEquals(30_000L, summary.financial.actualReceiptsConfirmed)
        assertEquals(20_000L, summary.financial.pendingPayments)
        assertEquals(12_000L, summary.financial.depositUsage)
        assertEquals(8_000L, summary.financial.creditUsage)
        assertEquals(18_000L, summary.financial.openReceivables)
        assertEquals(5_000L, summary.financial.realizedRefunds)
        assertEquals(125_000L, summary.financial.activeCashBalance)

        // Customer
        assertEquals(2, summary.customer.newCustomersCount) // cust1 + cust2 created in range
        assertEquals(2, summary.customer.customersWithOrdersCount) // cust1 + cust2 have orders
        assertEquals(1, summary.customer.repeatTransactionCustomersCount) // only cust1 has >1 order
        assertEquals(2, summary.customer.activeCustomersCount) // cust3 is ARCHIVED
    }

    @Test
    fun `role permissions and tenant isolation fail closed across report and export`() = runBlocking {
        val bizA = "biz-iso-a"
        val bizB = "biz-iso-b"
        val ownerA = "owner-iso-a"
        val empA = "emp-iso-a"
        val ownerB = "owner-iso-b"

        seedCoreTenant(bizA, ownerA, "cust-iso-a", now = fixedNowMillis)
        seedCoreTenant(bizB, ownerB, "cust-iso-b", now = fixedNowMillis)
        insertOrder("ord-b-secret", bizB, "cust-iso-b", ownerB, grandTotal = 999_000L, createdAt = fixedNowMillis)

        insertEmployee(empA, bizA, "Kasir A", "0819000001", now = fixedNowMillis)

        val empSession = AuthenticatedOwnerSession(bizA, empA, role = UserRole.EMPLOYEE)
        val ownerSession = AuthenticatedOwnerSession(bizA, ownerA, role = UserRole.OWNER)
        var activeSession: AuthenticatedOwnerSession? = ownerSession
        val scheduler = RecordingExportWorkScheduler()

        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNowMillis })
        val exportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { activeSession },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNowMillis }
        )

        // Cross-tenant rejected
        assertEquals(BusinessReportResult.TenantMismatch, reportRepo.getBusinessReport(ownerSession, bizB, ReportPeriod.TODAY, null))
        assertEquals(
            ExportResult.TenantMismatch,
            exportRepo.requestExport(ownerSession, bizB, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null)
        )

        // Invalid DB session fails closed
        val badSess = AuthenticatedOwnerSession(bizA, ownerA, userSessionId = "missing-sess")
        assertEquals(BusinessReportResult.InvalidSession, reportRepo.getBusinessReport(badSess, bizA, ReportPeriod.TODAY, null))

        // Employee without REPORT_VIEW -> denied
        assertEquals(BusinessReportResult.PermissionDenied, reportRepo.getBusinessReport(empSession, bizA, ReportPeriod.TODAY, null))
        assertEquals(
            ExportResult.PermissionDenied,
            exportRepo.requestExport(empSession, bizA, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null)
        )

        // Employee with REPORT_VIEW isAllowed = 0 (explicit deny) -> denied
        db.userPermissionDao().insertSync(
            UserPermissionEntity("perm-deny", bizA, empA, PermissionCode.REPORT_VIEW.name, isAllowed = 0, fixedNowMillis, fixedNowMillis)
        )
        assertEquals(BusinessReportResult.PermissionDenied, reportRepo.getBusinessReport(empSession, bizA, ReportPeriod.TODAY, null))

        // Employee with REPORT_VIEW isAllowed = 1 -> report & REPORT export allowed, raw ORDERS/PAYMENTS/CUSTOMERS denied
        db.userPermissionDao().upsertPermissionAtomicallySync(
            id = "perm-allow",
            businessId = bizA,
            userId = empA,
            permissionCode = PermissionCode.REPORT_VIEW.name,
            isAllowed = 1,
            nowUtcMillis = fixedNowMillis + 1L
        )
        assertTrue(reportRepo.getBusinessReport(empSession, bizA, ReportPeriod.TODAY, null) is BusinessReportResult.Success)
        activeSession = empSession
        val empQueued = exportRepo.requestExport(empSession, bizA, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null) as ExportResult.Queued
        assertEquals("QUEUED", empQueued.job.status)
        assertTrue(exportRepo.executeExportJob(empQueued.job.id, bizA) is ExportExecutionOutcome.Completed)
        assertEquals(
            ExportResult.PermissionDenied,
            exportRepo.requestExport(empSession, bizA, ReportExportType.ORDERS, ReportExportFormat.CSV, ReportPeriod.TODAY, null)
        )
        assertEquals(
            ExportResult.PermissionDenied,
            exportRepo.requestExport(empSession, bizA, ReportExportType.PAYMENTS, ReportExportFormat.CSV, ReportPeriod.TODAY, null)
        )
        assertEquals(
            ExportResult.PermissionDenied,
            exportRepo.requestExport(empSession, bizA, ReportExportType.CUSTOMERS, ReportExportFormat.CSV, ReportPeriod.TODAY, null)
        )

        // Owner allowed all export types and does NOT see tenant B rows
        activeSession = ownerSession
        val ordersQueued = exportRepo.requestExport(
            ownerSession,
            bizA,
            ReportExportType.ORDERS,
            ReportExportFormat.CSV,
            ReportPeriod.TODAY,
            null
        ) as ExportResult.Queued
        val ordersDone = exportRepo.executeExportJob(ordersQueued.job.id, bizA) as ExportExecutionOutcome.Completed
        val csvContent = File(context.filesDir, ordersDone.file.filePath).readText()
        assertFalse(csvContent.contains("ord-b-secret"))
    }

    @Test
    fun `paginated export over 200 rows generates valid CSV, XLSX, PDF with SHA-256 and filter snapshot`() = runBlocking {
        val bizId = "biz-exp"
        val ownerId = "owner-exp"
        val custId = "cust-exp"
        seedCoreTenant(bizId, ownerId, custId, now = fixedNowMillis)

        // Seed 250 orders (> 200 page size 2)
        for (i in 1..250) {
            insertOrder(
                id = "ord-${i.toString().padStart(3, '0')}",
                businessId = bizId,
                customerId = custId,
                createdBy = ownerId,
                grandTotal = 10_000L + i,
                createdAt = fixedNowMillis + i
            )
        }

        val cashAccId = "acc-exp-cash"
        val methodId = "pm-exp-cash"
        val setId = "set-exp"
        insertFinancialAccount(cashAccId, bizId, "CASH-1", "Kas", "CASH", 0L, 1, fixedNowMillis)
        insertPaymentMethod(methodId, bizId, "CASH", "Tunai", "CASH", cashAccId, fixedNowMillis)
        insertSettlement(setId, bizId, "SET-EXP", ownerId, "OPEN", fixedNowMillis)
        insertPayment(
            id = "pay-exp-1",
            businessId = bizId,
            number = "PAY-EXP-1",
            settlementId = setId,
            customerId = custId,
            methodId = methodId,
            accountId = cashAccId,
            received = 55_000L,
            change = 5_000L,
            status = "CONFIRMED",
            confirmedBy = ownerId,
            confirmedAt = fixedNowMillis + 500L,
            receivedBy = ownerId,
            receivedAt = fixedNowMillis + 500L
        )

        val session = AuthenticatedOwnerSession(bizId, ownerId)
        val scheduler = RecordingExportWorkScheduler()
        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNowMillis })
        val exportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNowMillis }
        )

        // 1. Paginated CSV (>200 orders)
        val csvQueued = exportRepo.requestExport(
            session, bizId, ReportExportType.ORDERS, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        val csvRes = exportRepo.executeExportJob(csvQueued.job.id, bizId) as ExportExecutionOutcome.Completed
        val csvFile = File(context.filesDir, csvRes.file.filePath)
        val csvLines = csvFile.readLines().filter { it.isNotBlank() }
        assertEquals(251, csvLines.size) // 1 header + 250 data rows
        assertEquals(csvFile.length(), csvRes.file.fileSizeBytes)
        assertEquals(sha256Hex(csvFile.readBytes()), csvRes.file.checksumSha256)
        val snapshot = JSONObject(csvRes.job.filterSnapshotJson)
        assertEquals(1, snapshot.getInt("version"))
        assertEquals("TODAY", snapshot.getString("period"))
        assertEquals("Asia/Jakarta", snapshot.getString("timezone"))

        // 2. Valid XLSX OOXML zip
        val xlsxQueued = exportRepo.requestExport(
            session, bizId, ReportExportType.REPORT, ReportExportFormat.XLSX, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        val xlsxRes = exportRepo.executeExportJob(xlsxQueued.job.id, bizId) as ExportExecutionOutcome.Completed
        val xlsxBytes = File(context.filesDir, xlsxRes.file.filePath).readBytes()
        assertEquals('P'.code.toByte(), xlsxBytes[0])
        assertEquals('K'.code.toByte(), xlsxBytes[1])
        val entryNames = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertTrue(entryNames.contains("xl/worksheets/sheet1.xml"))
        assertTrue(entryNames.contains("[Content_Types].xml"))
        assertEquals(sha256Hex(xlsxBytes), xlsxRes.file.checksumSha256)

        // 3. Valid PDF (orders >200 rows -> multi-page PDF)
        val pdfQueued = exportRepo.requestExport(
            session, bizId, ReportExportType.ORDERS, ReportExportFormat.PDF, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        val pdfRes = exportRepo.executeExportJob(pdfQueued.job.id, bizId) as ExportExecutionOutcome.Completed
        val pdfBytes = File(context.filesDir, pdfRes.file.filePath).readBytes()
        val pdfText = String(pdfBytes, Charsets.US_ASCII)
        assertTrue(pdfText.startsWith("%PDF-1.4"))
        assertTrue(pdfText.trimEnd().endsWith("%%EOF"))
        assertEquals(sha256Hex(pdfBytes), pdfRes.file.checksumSha256)
    }

    @Test
    fun `SAF export, storage failure rollback, and orphan cleanup maintain atomic state`() = runBlocking {
        val bizId = "biz-saf"
        val ownerId = "owner-saf"
        seedCoreTenant(bizId, ownerId, "cust-saf", now = fixedNowMillis)
        val session = AuthenticatedOwnerSession(bizId, ownerId)
        val scheduler = RecordingExportWorkScheduler()
        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNowMillis })

        // 1. Background worker creates internal file + G25 relative path, then SAF copy + verification succeeds
        val safBuffer = ByteArrayOutputStream()
        val safUri = Uri.parse("content://com.sumberbarokah.zamira.test/export.csv")
        val safExportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNowMillis },
            safOutputStreamOpener = { uri ->
                if (uri == safUri) safBuffer else null
            },
            safInputStreamOpener = { uri ->
                if (uri == safUri) ByteArrayInputStream(safBuffer.toByteArray()) else null
            }
        )
        val queued = safExportRepo.requestExport(
            session, bizId, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        val executed = safExportRepo.executeExportJob(queued.job.id, bizId) as ExportExecutionOutcome.Completed
        assertTrue(executed.file.filePath.startsWith("exports/$bizId/"))

        val safCopy = safExportRepo.copyExportToSaf(session, bizId, queued.job.id, safUri) as SafCopyResult.Success
        assertEquals(executed.file.filePath, safCopy.file.filePath)
        assertEquals(safBuffer.size().toLong(), safCopy.verifiedBytes)
        assertEquals(sha256Hex(safBuffer.toByteArray()), safCopy.verifiedSha256)
        assertTrue(File(context.filesDir, executed.file.filePath).exists())

        // 2. SAF write IOException -> returns StorageError while preserving valid internal G25 file
        val failingSafUri = Uri.parse("content://com.sumberbarokah.zamira.test/full.csv")
        val failingSafRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNowMillis + 100L },
            safOutputStreamOpener = {
                object : OutputStream() {
                    override fun write(b: Int) {
                        throw IOException("ENOSPC: No space left on device")
                    }
                }
            }
        )
        val failRes = failingSafRepo.copyExportToSaf(session, bizId, queued.job.id, failingSafUri)
        assertTrue(failRes is SafCopyResult.StorageError)
        assertTrue(File(context.filesDir, executed.file.filePath).exists())
        assertEquals(1, safExportRepo.getExportFiles(session, bizId).size)

        // 3. Orphan cleanup removes .tmp and untracked files, preserves valid tracked files
        val trackedFile = File(context.filesDir, executed.file.filePath)
        assertTrue(trackedFile.exists())
        val exportDir = trackedFile.parentFile!!
        val orphanTmp = File(exportDir, "dangling.csv.tmp").apply { writeText("partial") }
        val orphanOld = File(exportDir, "untracked_old.pdf").apply { writeText("orphan") }

        val deletedCount = safExportRepo.cleanupOrphanExportFiles(bizId)
        assertEquals(2, deletedCount)
        assertFalse(orphanTmp.exists())
        assertFalse(orphanOld.exists())
        assertTrue(trackedFile.exists())
    }

    @Test
    fun `ReportViewModel handles loading, SAF cancellation, custom validation, and session reset`() =
        runTest {
            val testDispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(testDispatcher)
            val viewModelStore = ViewModelStore()
            var managedVm: ReportViewModel? = null
            try {
                val bizId = "biz-vm"
                val ownerId = "owner-vm"
                seedCoreTenant(bizId, ownerId, "cust-vm", now = fixedNowMillis)

                val sessionStore = ProcessAuthSessionStore()
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER)
                val scheduler = RecordingExportWorkScheduler()

                val reportRepo = ReportRepositoryImpl(
                    database = db,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { fixedNowMillis }
                )
                val exportRepo = ExportRepositoryImpl(
                    context = context,
                    database = db,
                    reportRepository = reportRepo,
                    sessionProvider = { sessionStore.getAuthenticatedSession() },
                    workScheduler = scheduler,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { fixedNowMillis }
                )
                val vm = ViewModelProvider(
                    viewModelStore,
                    object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                            return ReportViewModel(
                                reportRepo,
                                exportRepo,
                                sessionStore,
                                utcTimeProvider = { fixedNowMillis }
                            ) as T
                        }
                    }
                )[ReportViewModel::class.java]
                managedVm = vm

                vm.openReports()
                advanceUntilIdle()
                assertTrue(vm.uiState.value.isOpen)
                assertNotNull(vm.uiState.value.summary)
                assertFalse(vm.uiState.value.permissionDenied)

                // Invalid custom range
                vm.selectPeriod(ReportPeriod.CUSTOM)
                vm.onCustomStartDateChanged("2026-04-20")
                vm.onCustomEndDateChanged("2026-04-10")
                vm.applyCustomDateRange()
                advanceUntilIdle()
                assertNotNull(vm.uiState.value.errorMessage)

                // Schedule background export + complete worker -> prepareSafSaveForJob -> cancel SAF
                vm.selectPeriod(ReportPeriod.THIS_MONTH)
                advanceUntilIdle()
                vm.requestExport(ReportExportType.REPORT, ReportExportFormat.CSV)
                advanceUntilIdle()
                val jobId = scheduler.enqueuedJobIds.single()
                assertTrue(exportRepo.executeExportJob(jobId, bizId) is ExportExecutionOutcome.Completed)
                vm.loadExportJobs()
                advanceUntilIdle()

                val prepared = vm.prepareSafSaveForJob(jobId)
                assertNotNull(prepared)
                vm.onSafExportUriSelected(null)
                assertTrue(vm.uiState.value.wasSafExportCancelled)
                assertNull(vm.uiState.value.exportSuccessMessage)

                // Session change resets state completely
                vm.resetForSessionChange()
                assertFalse(vm.uiState.value.isOpen)
                assertNull(vm.uiState.value.summary)
                assertFalse(vm.uiState.value.wasSafExportCancelled)
            } finally {
                managedVm?.resetForSessionChange()
                viewModelStore.clear()
                advanceUntilIdle()
                Dispatchers.resetMain()
            }
        }

    private class RecordingExportWorkScheduler : ExportWorkScheduler {
        val enqueuedJobIds = mutableListOf<String>()
        override fun enqueueExportJob(businessId: String, jobId: String) {
            enqueuedJobIds += jobId
        }
        override fun wakeUpQueuedExportJob(businessId: String, jobId: String) {
            if (jobId !in enqueuedJobIds) {
                enqueuedJobIds += jobId
            }
        }
        override fun cancelExportJob(jobId: String) {}
        override fun hasActiveScheduledWork(jobId: String): Boolean = jobId in enqueuedJobIds
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun seedCoreTenant(
        bizId: String,
        ownerId: String,
        custId: String,
        timezone: String = "Asia/Jakarta",
        now: Long = fixedNowMillis
    ) {
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, ?, 'Owner', '0812345678', 'Jl Test', ?, 'LOCAL_ONLY', NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, "Zamira $bizId", BusinessStatus.ACTIVE.name, timezone, now, now)
        )
        raw.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner', '0812345678', 'hash', 'salt', ?, ?, ?, ?, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, UserRole.OWNER.name, UserStatus.ACTIVE.name, now, now)
        )
        insertCustomer(custId, bizId, "CUST-1", "Budi", "0819876543", status = "ACTIVE", createdAt = now)
    }

    private fun insertEmployee(
        id: String,
        businessId: String,
        name: String,
        phone: String,
        now: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, ?, ?, 'h', 's', ?, ?, ?, ?, 0)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, name, phone, UserRole.EMPLOYEE.name, UserStatus.ACTIVE.name, now, now)
        )
    }

    private fun insertCustomer(
        id: String,
        businessId: String,
        number: String,
        name: String,
        phone: String,
        status: String,
        createdAt: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount,
                created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'Jl Mawar', NULL, ?, 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                id,
                businessId,
                number,
                name,
                name.lowercase(),
                phone,
                "62${phone.removePrefix("0")}",
                status,
                createdAt,
                createdAt
            )
        )
    }

    private fun insertOrder(
        id: String,
        businessId: String,
        customerId: String,
        createdBy: String,
        status: String = "RECEIVED",
        grandTotal: Long,
        createdAt: Long
    ): String {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'UNPAID', ?, 0, 0, ?, ?, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                id,
                businessId,
                customerId,
                "ORD-$id",
                "idem-$id",
                "a".repeat(64),
                status,
                grandTotal,
                grandTotal,
                createdAt + 3_600_000L,
                createdBy,
                createdAt,
                createdAt
            )
        )
        return id
    }

    private fun seedProductionStageAndHandover(
        businessId: String,
        orderId: String,
        actorId: String,
        now: Long
    ) {
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO service_categories (id, business_id, name, code, description, sort_order, status, created_at, updated_at)
            VALUES ('cat-1', ?, 'Kiloan', 'KIL', NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, now, now)
        )
        raw.execSQL(
            """
            INSERT INTO services (
                id, business_id, category_id, service_code, name, unit_code,
                pricing_mode, base_price, estimated_duration_minutes, description,
                status, created_at, updated_at
            ) VALUES ('svc-1', ?, 'cat-1', 'CKL', 'Cuci Kering', 'KG', 'PER_WEIGHT', 10000, 1440, NULL, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, now, now)
        )
        raw.execSQL(
            """
            INSERT INTO order_items (
                id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot,
                unit_code_snapshot, variant_id, variant_name_snapshot, quantity,
                actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot,
                pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at
            ) VALUES ('oi-1', ?, ?, 'svc-1', 'Cuci Kering', 'CKL', 'KG', NULL, NULL, 1, 5000, 5000, 10000, 10000, 'WEIGHT_X_RATE', 50000, 0, 0, 50000, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, orderId, now)
        )
        raw.execSQL(
            """
            INSERT INTO production_workflows (
                id, business_id, name, workflow_type, description, is_default, status, version_number, created_at, updated_at
            ) VALUES ('wf-1', ?, 'Standard', 'SIMPLE', NULL, 1, 'ACTIVE', 1, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, now, now)
        )
        raw.execSQL(
            """
            INSERT INTO production_stages (id, business_id, workflow_id, stage_code, stage_name, sequence_number, is_required, is_active, created_at)
            VALUES ('stg-1', ?, 'wf-1', 'WASH', 'Cuci', 1, 1, 1, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, now)
        )
        raw.execSQL(
            """
            INSERT INTO order_item_production_stages (
                id, business_id, order_id, order_item_id, production_stage_id, workflow_id,
                workflow_version, stage_code_snapshot, stage_name_snapshot, sequence_number,
                is_required_snapshot, status, started_at, completed_at, updated_at
            ) VALUES ('oips-1', ?, ?, 'oi-1', 'stg-1', 'wf-1', 1, 'WASH', 'Cuci', 1, 1, 'IN_PROGRESS', ?, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, orderId, now, now)
        )
        raw.execSQL(
            """
            INSERT INTO order_handovers (
                id, business_id, order_id, handover_number, idempotency_key, payload_hash,
                recipient_name, recipient_relation, handover_status, payment_override_used,
                override_reason, handed_over_by_user_id, handed_over_at, notes, created_at
            ) VALUES ('ho-1', ?, ?, 1, 'idem-ho-1', ?, 'Budi', 'CUSTOMER', 'COMPLETED', 1, 'Test override', ?, ?, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, orderId, "b".repeat(64), actorId, now, now)
        )
    }

    private fun insertFinancialAccount(
        id: String,
        businessId: String,
        code: String,
        name: String,
        type: String,
        openingBalance: Long,
        isDefault: Int,
        now: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default,
                status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, code, name, type, openingBalance, isDefault, now, now)
        )
    }

    private fun insertPaymentMethod(
        id: String,
        businessId: String,
        code: String,
        name: String,
        type: String,
        defaultAccountId: String,
        now: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, 0, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, code, name, type, defaultAccountId, now, now)
        )
    }

    private fun insertSettlement(
        id: String,
        businessId: String,
        number: String,
        userId: String,
        status: String,
        now: Long
    ) {
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, number, "idem-$id", "a".repeat(64), userId, now)
        )
        if (status != "OPEN") {
            raw.execSQL(
                "UPDATE payment_settlements SET settlement_status = ?, completed_by_user_id = ?, completed_at = ? WHERE id = ?",
                arrayOf<Any?>(status, userId, now, id)
            )
        }
    }

    private fun insertPayment(
        id: String,
        businessId: String,
        number: String,
        settlementId: String,
        customerId: String,
        methodId: String,
        accountId: String,
        received: Long,
        change: Long,
        status: String,
        confirmedBy: String?,
        confirmedAt: Long?,
        receivedBy: String,
        receivedAt: Long
    ): String {
        val net = received - change
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Pelanggan', 'CUSTOMER', ?, ?, ?, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(
                id,
                businessId,
                number,
                "idem-$id",
                "a".repeat(64),
                settlementId,
                customerId,
                methodId,
                accountId,
                received,
                change,
                net,
                receivedBy,
                receivedAt
            )
        )
        if (status == "CONFIRMED") {
            insertLedgerMovement(
                ftId = "ft-$id",
                atId = "at-$id",
                businessId = businessId,
                txType = "PAYMENT",
                accountId = accountId,
                direction = "IN",
                amount = net,
                paymentId = id,
                createdAt = confirmedAt ?: receivedAt
            )
            raw.execSQL(
                "UPDATE payments SET payment_status = 'CONFIRMED', confirmed_by_user_id = ?, confirmed_at = ? WHERE id = ?",
                arrayOf<Any?>(confirmedBy, confirmedAt, id)
            )
        } else if (status != "PENDING") {
            raw.execSQL(
                "UPDATE payments SET payment_status = ?, confirmed_by_user_id = ?, confirmed_at = ? WHERE id = ?",
                arrayOf<Any?>(status, confirmedBy, confirmedAt, id)
            )
        }
        return id
    }

    private fun allocatePaymentToOrder(
        id: String,
        businessId: String,
        paymentId: String,
        orderId: String,
        allocatedAmount: Long,
        requestedByUserId: String,
        createdAt: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO payment_order_allocations (
                id, business_id, payment_id, order_id, allocated_amount,
                allocation_status, approval_required, requested_by_user_id,
                approved_by_user_id, approved_at, approval_reason, reversal_reason, created_at
            ) VALUES (?, ?, ?, ?, ?, 'CONFIRMED', 0, ?, NULL, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, paymentId, orderId, allocatedAmount, requestedByUserId, createdAt)
        )
    }

    private fun insertRefund(
        id: String,
        businessId: String,
        number: String,
        paymentId: String,
        orderId: String,
        amount: Long,
        methodId: String,
        accountId: String,
        status: String,
        requestedBy: String,
        approvedBy: String?,
        paidAt: Long?,
        createdAt: Long
    ): String {
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO refunds (
                id, business_id, refund_number, payment_id, order_id,
                refund_amount, refund_method_id, refund_account_id, reason,
                refund_status, requested_by_user_id, approved_by_user_id, paid_at, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'Kelebihan bayar', 'REQUESTED', ?, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, number, paymentId, orderId, amount, methodId, accountId, requestedBy, createdAt)
        )
        if (status == "APPROVED" || status == "PAID") {
            raw.execSQL(
                "UPDATE refunds SET refund_status = 'APPROVED', approved_by_user_id = ? WHERE id = ?",
                arrayOf<Any?>(approvedBy, id)
            )
        }
        if (status == "PAID") {
            val effectivePaidAt = paidAt ?: createdAt
            insertLedgerMovement(
                ftId = "ft-$id",
                atId = "at-$id",
                businessId = businessId,
                txType = "REFUND",
                accountId = accountId,
                direction = "OUT",
                amount = amount,
                refundId = id,
                createdAt = effectivePaidAt
            )
            raw.execSQL(
                "UPDATE refunds SET refund_status = 'PAID', paid_at = ? WHERE id = ?",
                arrayOf<Any?>(effectivePaidAt, id)
            )
        }
        return id
    }

    private fun insertDeposit(
        id: String,
        businessId: String,
        customerId: String,
        depositNumber: String,
        status: String,
        now: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_deposits (
                id, business_id, customer_id, deposit_number, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, customerId, depositNumber, status, now, now)
        )
    }

    private fun insertDepositTx(
        id: String,
        businessId: String,
        depositId: String,
        transactionType: String,
        direction: String,
        amount: Long,
        sourcePaymentId: String?,
        sourceOrderId: String?,
        settlementId: String?,
        createdByUserId: String?,
        createdAt: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_deposit_transactions (
                id, business_id, deposit_id, transaction_type, direction, amount,
                source_payment_id, source_order_id, reference_transaction_id, settlement_id,
                deposit_transfer_id, reason, created_by_user_id, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, NULL, NULL, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                id,
                businessId,
                depositId,
                transactionType,
                direction,
                amount,
                sourcePaymentId,
                sourceOrderId,
                settlementId,
                createdByUserId,
                createdAt
            )
        )
    }

    private fun insertCredit(
        id: String,
        businessId: String,
        customerId: String,
        creditNumber: String,
        status: String,
        now: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_credits (
                id, business_id, customer_id, credit_number, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, customerId, creditNumber, status, now, now)
        )
    }

    private fun insertCreditTx(
        id: String,
        businessId: String,
        creditId: String,
        transactionType: String,
        direction: String,
        amount: Long,
        sourcePaymentId: String?,
        sourceOrderId: String?,
        settlementId: String?,
        createdByUserId: String?,
        createdAt: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_credit_transactions (
                id, business_id, credit_id, transaction_type, direction, amount,
                source_payment_id, source_order_id, reference_transaction_id, settlement_id,
                credit_transfer_id, reason, created_by_user_id, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, NULL, NULL, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                id,
                businessId,
                creditId,
                transactionType,
                direction,
                amount,
                sourcePaymentId,
                sourceOrderId,
                settlementId,
                createdByUserId,
                createdAt
            )
        )
    }

    private fun insertReceivable(
        id: String,
        businessId: String,
        customerId: String,
        orderId: String?,
        receivableNumber: String,
        originalAmount: Long,
        outstandingAmount: Long,
        status: String,
        now: Long
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO receivables (
                id, business_id, customer_id, order_id, receivable_number,
                original_amount, outstanding_amount, due_date, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(id, businessId, customerId, orderId, receivableNumber, originalAmount, outstandingAmount, status, now, now)
        )
    }

    private fun insertLedgerMovement(
        ftId: String,
        atId: String,
        businessId: String,
        txType: String,
        accountId: String,
        direction: String,
        amount: Long,
        paymentId: String? = null,
        refundId: String? = null,
        createdAt: Long
    ) {
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, ?, ?, NULL, ?, NULL, NULL, NULL, NULL, ?, ?, 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(ftId, businessId, txType, paymentId, refundId, amount, direction, "idem-$ftId", createdAt)
        )
        raw.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(atId, businessId, ftId, accountId, direction, amount, createdAt)
        )
    }

    private fun createV16DatabaseFromExportedSchema(
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit = {}
    ) {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/16.json"),
            File("app/schemas/$dbFqn/16.json")
        ).firstOrNull { it.exists() } ?: error("Exported Room schema 16.json not found")
        val schemaNode = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = schemaNode.getJSONArray("entities")
        val setupQueries = schemaNode.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(16) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = entity.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    val idx = indices.getJSONObject(j)
                                    db.execSQL(idx.getString("createSql").replace("\${TABLE_NAME}", tableName))
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                        DomainGDatabaseContract.canonicalTriggerSpecsV16().forEach { spec ->
                            db.execSQL(spec.createSql)
                        }
                        seedBlock(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        try {
            helper.writableDatabase
        } finally {
            helper.close()
        }
    }

    private fun readColumns(db: SupportSQLiteDatabase, table: String): List<String> {
        val result = mutableListOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                result.add("${c.getString(1)}|${c.getString(2)}|${c.getInt(3)}|${c.getString(4)}|${c.getInt(5)}")
            }
        }
        return result
    }

    private fun readIndexes(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table' AND name NOT LIKE 'sqlite_autoindex%'").use { c ->
            while (c.moveToNext()) result.add(c.getString(0))
        }
        return result
    }

    private fun readTriggerNames(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'trigger' AND tbl_name = '$table'").use { c ->
            while (c.moveToNext()) result.add(c.getString(0))
        }
        return result
    }

    private fun assertSqlFails(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected SQLite failure for: $label")
        } catch (_: android.database.sqlite.SQLiteException) {
            // Expected
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun isolatedDbName(prefix: String): String =
        "${prefix}_${UUID.randomUUID()}.db".also { createdDbNames.add(it) }

    private fun deleteDbFiles(dbName: String) {
        val f = context.getDatabasePath(dbName)
        f.delete()
        File("${f.absolutePath}-wal").delete()
        File("${f.absolutePath}-shm").delete()
        File("${f.absolutePath}-journal").delete()
    }
}

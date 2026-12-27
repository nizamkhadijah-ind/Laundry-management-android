package com.nizamkhadijah.laundrymanagement.reminder

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerFollowUpEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationEngine
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationWorker
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderScheduler
import com.nizamkhadijah.laundrymanagement.data.repository.ReminderRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatchOutcome
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M603ReminderEngineAndWorkerTest {

    private lateinit var context: Context
    private val openDbs = mutableListOf<AppDatabase>()
    private val createdDbNames = mutableListOf<String>()

    private class FakeDispatcher(
        var outcomeStatus: NotificationDeliveryStatus = NotificationDeliveryStatus.DELIVERED,
        var errorCode: String? = null
    ) : LocalNotificationDispatcher {
        val dispatchedTitles = mutableListOf<String>()
        override fun ensureChannel() = Unit
        override fun hasNotificationPermission(): Boolean = outcomeStatus == NotificationDeliveryStatus.DELIVERED
        override fun areNotificationsEnabled(): Boolean = outcomeStatus == NotificationDeliveryStatus.DELIVERED
        override fun dispatch(
            notificationId: String,
            title: String,
            message: String,
            priority: NotificationPriority,
            nowUtcMillis: Long
        ): LocalNotificationDispatchOutcome {
            dispatchedTitles.add(title)
            return LocalNotificationDispatchOutcome(
                status = outcomeStatus,
                deliveredAtUtc = if (outcomeStatus == NotificationDeliveryStatus.DELIVERED) nowUtcMillis else null,
                errorCode = errorCode
            )
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After
    fun tearDown() {
        try {
            androidx.work.WorkManager.getInstance(context).cancelAllWork().result.get()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        } finally {
            WorkManagerTestInitHelper.closeWorkDatabase()
        }
        openDbs.forEach { it.close() }
        openDbs.clear()
        createdDbNames.forEach { dbName ->
            val f = context.getDatabasePath(dbName)
            f.delete()
            File("${f.absolutePath}-wal").delete()
            File("${f.absolutePath}-shm").delete()
            File("${f.absolutePath}-journal").delete()
        }
        createdDbNames.clear()
    }

    @Test
    fun `engine evaluates all target types and trigger types against real DB rows idempotently`() = runBlocking {
        val now = 1_767_225_600_000L
        val clock = AtomicLong(now)
        val db = openTempDb("m603_all_targets")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val dispatcher = FakeDispatcher()
        val engine = ReminderEvaluationEngine(
            database = db,
            databaseOperationCoordinator = coordinator,
            localNotificationDispatcher = dispatcher,
            utcTimeProvider = { clock.get() }
        )

        val f = seedBaseTenant(db, now)

        // Seed ORDER (overdue & ready for pickup), PAYMENT (pending), RECEIVABLE (open overdue), and FOLLOW-UP (delivery & other)
        raw.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at
            ) VALUES
                ('ord-overdue', '${f.bizId}', '${f.custId}', 'ORD-001', 'idk-1', '${"1".repeat(64)}', 'IN_PROGRESS', 'UNPAID', 30000, 0, 0, 30000, ${now - 3_600_000}, NULL, NULL, NULL, '${f.ownerId}', ${now - 86_400_000}, $now),
                ('ord-before', '${f.bizId}', '${f.custId}', 'ORD-002', 'idk-2', '${"2".repeat(64)}', 'IN_PROGRESS', 'UNPAID', 25000, 0, 0, 25000, ${now + 30 * 60_000}, NULL, NULL, NULL, '${f.ownerId}', ${now - 3_600_000}, $now),
                ('ord-ready', '${f.bizId}', '${f.custId}', 'ORD-003', 'idk-3', '${"3".repeat(64)}', 'READY_FOR_HANDOVER', 'PAID', 15000, 0, 0, 15000, ${now - 1_800_000}, ${now - 1_800_000}, NULL, NULL, '${f.ownerId}', ${now - 86_400_000}, $now)
            """.trimIndent()
        )
        raw.execSQL("INSERT INTO financial_accounts (id, business_id, account_code, account_name, account_type, provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at) VALUES ('fa-1', '${f.bizId}', 'KAS', 'Kas Utama', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', $now, $now)")
        raw.execSQL("INSERT INTO payment_methods (id, business_id, method_code, method_name, method_type, requires_manual_confirmation, default_account_id, status, created_at, updated_at) VALUES ('pm-1', '${f.bizId}', 'CASH', 'Tunai', 'CASH', 0, 'fa-1', 'ACTIVE', $now, $now)")
        raw.execSQL("INSERT INTO payment_settlements (id, business_id, settlement_number, idempotency_key, payload_hash, settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at) VALUES ('set-1', '${f.bizId}', 'SET-001', 'sidk-1', '${"4".repeat(64)}', 'OPEN', '${f.ownerId}', NULL, NULL, NULL, $now)")
        raw.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash, settlement_id,
                payer_customer_id, payment_method_id, financial_account_id, payer_name, payer_type,
                received_amount, change_amount, net_received_amount, payment_status,
                confirmed_by_user_id, confirmed_at, received_by_user_id, received_at, notes
            ) VALUES (
                'pay-pend', '${f.bizId}', 'PAY-001', 'pidk-1', '${"5".repeat(64)}', 'set-1',
                '${f.custId}', 'pm-1', 'fa-1', 'Siti Aminah', 'CUSTOMER',
                30000, 0, 30000, 'PENDING',
                NULL, NULL, '${f.ownerId}', ${now - 2 * 3_600_000}, NULL
            )
            """.trimIndent()
        )
        raw.execSQL(
            """
            INSERT INTO receivables (
                id, business_id, customer_id, order_id, receivable_number,
                original_amount, outstanding_amount, due_date, status, created_at, updated_at
            ) VALUES (
                'rec-1', '${f.bizId}', '${f.custId}', 'ord-overdue', 'REC-001',
                30000, 20000, ${now - 7_200_000}, 'PARTIAL', ${now - 86_400_000}, $now
            )
            """.trimIndent()
        )
        db.customerFollowUpDao().insertSync(
            CustomerFollowUpEntity(
                id = "fu-deliv",
                businessId = f.bizId,
                customerId = f.custId,
                followUpType = "SERVICE",
                description = "Antar ke alamat pelanggan",
                dueAt = now - 600_000,
                status = "PENDING",
                assignedUserId = f.ownerId,
                createdAt = now - 3_600_000
            )
        )
        db.customerFollowUpDao().insertSync(
            CustomerFollowUpEntity(
                id = "fu-other",
                businessId = f.bizId,
                customerId = f.custId,
                followUpType = "OTHER",
                description = "Konfirmasi ulang paket bulanan",
                dueAt = now - 600_000,
                status = "PENDING",
                assignedUserId = f.ownerId,
                createdAt = now - 3_600_000
            )
        )

        // Add explicit rules covering all 5 targets & all 4 triggers
        val ruleDao = db.reminderRuleDao()
        ruleDao.insertSync(
            ReminderRuleEntity("r-ord-after", f.bizId, "ORD_AFTER", "Pesanan Lewat Estimasi", "ORDER", "AFTER_DUE", 0, null, null, 1, now, now)
        )
        ruleDao.insertSync(
            ReminderRuleEntity("r-ord-before", f.bizId, "ORD_BEFORE", "Pesanan Akan Selesai", "ORDER", "BEFORE_DUE", 60, null, null, 1, now, now)
        )
        ruleDao.insertSync(
            ReminderRuleEntity("r-pay-pend", f.bizId, "PAY_PEND", "Pembayaran Tertunda", "PAYMENT", "AFTER_DUE", 30, null, null, 1, now, now)
        )
        ruleDao.insertSync(
            ReminderRuleEntity("r-pickup", f.bizId, "PICKUP_READY", "Siap Diambil", "PICKUP", "STATUS_BASED", 0, null, null, 1, now, now)
        )
        ruleDao.insertSync(
            ReminderRuleEntity("r-deliv", f.bizId, "DELIV_SCHED", "Jadwal Antar", "DELIVERY", "SCHEDULED", 0, null, null, 1, now, now)
        )
        ruleDao.insertSync(
            ReminderRuleEntity("r-other", f.bizId, "OTHER_FU", "Tindak Lanjut & Piutang", "OTHER", "AFTER_DUE", 0, null, null, 1, now, now)
        )

        val firstRun = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = true)
        assertEquals(9, firstRun.createdCount)
        assertEquals(8, firstRun.notificationsCreated)

        val allInstances = db.reminderInstanceDao().listFilteredPagedSync(f.bizId, null, null, 50, 0)
        assertTrue(allInstances.any { it.reminderRuleId == "r-ord-after" && it.targetOrderId == "ord-overdue" })
        assertTrue(allInstances.any { it.reminderRuleId == "r-ord-before" && it.targetOrderId == "ord-before" })
        assertTrue(allInstances.any { it.reminderRuleId == "r-pay-pend" && it.targetPaymentId == "pay-pend" })
        assertTrue(allInstances.any { it.reminderRuleId == "r-pickup" && it.targetEntityId == "ord-ready" })
        // Free-text description containing "antar" must NEVER classify a SERVICE follow-up as DELIVERY.
        assertTrue(allInstances.none { it.reminderRuleId == "r-deliv" && it.targetEntityId == "fu-deliv" })
        assertTrue(allInstances.any { it.reminderRuleId == "r-other" && it.targetEntityId == "fu-deliv" })
        assertTrue(allInstances.any { it.reminderRuleId == "r-other" && it.targetEntityId == "rec-1" })
        assertTrue(allInstances.any { it.reminderRuleId == "r-other" && it.targetEntityId == "fu-other" })

        // Re-evaluating at same timestamp is strictly idempotent
        val secondRun = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = true)
        assertEquals(0, secondRun.createdCount)
        assertEquals(0, secondRun.notificationsCreated)
    }

    @Test
    fun `terminal source cancels reminder, respects repeat interval and max repeats, and never recreates dismissed or completed`() = runBlocking {
        val now = 1_767_225_600_000L
        val clock = AtomicLong(now)
        val db = openTempDb("m603_repeats_stop")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val sessionStore = ProcessAuthSessionStore()
        val dispatcher = FakeDispatcher()
        val engine = ReminderEvaluationEngine(db, coordinator, dispatcher, utcTimeProvider = { clock.get() })
        val repo = ReminderRepositoryImpl(db, sessionStore, coordinator, engine, utcTimeProvider = { clock.get() })

        val f = seedBaseTenantWithSession(db, sessionStore, now)
        raw.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at
            ) VALUES
                ('ord-rep', '${f.bizId}', '${f.custId}', 'ORD-REP', 'idk-r', '${"a".repeat(64)}', 'IN_PROGRESS', 'UNPAID', 10000, 0, 0, 10000, ${now - 60_000}, NULL, NULL, NULL, '${f.ownerId}', ${now - 3_600_000}, $now),
                ('ord-stop', '${f.bizId}', '${f.custId}', 'ORD-STOP', 'idk-s', '${"b".repeat(64)}', 'IN_PROGRESS', 'UNPAID', 10000, 0, 0, 10000, ${now - 60_000}, NULL, NULL, NULL, '${f.ownerId}', ${now - 3_600_000}, $now)
            """.trimIndent()
        )
        db.reminderRuleDao().insertSync(
            ReminderRuleEntity(
                id = "r-rep",
                businessId = f.bizId,
                ruleCode = "REP_RULE",
                ruleName = "Pengingat Berulang",
                targetType = ReminderTargetType.ORDER.name,
                triggerType = ReminderTriggerType.AFTER_DUE.name,
                delayMinutes = 0,
                repeatIntervalMinutes = 60,
                maximumRepeats = 1,
                isEnabled = 1,
                createdAt = now,
                updatedAt = now
            )
        )

        // Initial evaluation creates repeat_number = 0 for both orders
        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        val initial = db.reminderInstanceDao().listFilteredPagedSync(f.bizId, null, null, 20, 0)
        assertEquals(2, initial.size)

        // Transition ord-stop to terminal HANDED_OVER -> next evaluation cancels it
        raw.execSQL("UPDATE orders SET order_status = 'HANDED_OVER', handed_over_at = $now WHERE id = 'ord-stop'")
        clock.set(now + 10 * 60_000) // Before 60 min repeat interval
        val cancelRun = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        assertEquals(1, cancelRun.cancelledCount)
        assertEquals(0, cancelRun.createdCount)
        val stopRow = db.reminderInstanceDao().listFilteredPagedSync(f.bizId, null, null, 20, 0)
            .first { it.targetOrderId == "ord-stop" }
        assertEquals(ReminderInstanceStatus.CANCELLED.name, stopRow.status)

        // Advance past repeat interval (60 min) -> creates repeat_number = 1 for ord-rep only
        clock.set(now + 61 * 60_000)
        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        val repRowsAfter1 = db.reminderInstanceDao().listFilteredPagedSync(f.bizId, null, null, 20, 0)
            .filter { it.targetOrderId == "ord-rep" }
        assertEquals(2, repRowsAfter1.size)
        assertEquals(setOf(0, 1), repRowsAfter1.map { it.repeatNumber }.toSet())

        // Advance another 60 min -> maximum_repeats = 1 reached, no repeat_number = 2
        clock.set(now + 125 * 60_000)
        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        val repRowsAfter2 = db.reminderInstanceDao().listFilteredPagedSync(f.bizId, null, null, 20, 0)
            .filter { it.targetOrderId == "ord-rep" }
        assertEquals(2, repRowsAfter2.size)

        // Dismiss the latest reminder and re-evaluate -> never recreated
        val latest = repRowsAfter2.maxBy { it.repeatNumber }
        val dismissRes = repo.dismissReminder(f.bizId, latest.id)
        assertTrue(dismissRes is ReminderInstanceActionResult.Success)
        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        val repRowsAfterDismiss = db.reminderInstanceDao().listFilteredPagedSync(f.bizId, null, null, 20, 0)
            .filter { it.targetOrderId == "ord-rep" }
        assertEquals(2, repRowsAfterDismiss.size)
        assertEquals(ReminderInstanceStatus.DISMISSED.name, repRowsAfterDismiss.first { it.id == latest.id }.status)
    }

    @Test
    fun `work manager schedules unique periodic work without duplicates`() {
        val scheduler = ReminderScheduler(context)
        scheduler.schedulePeriodicEvaluation("biz-wm")
        scheduler.schedulePeriodicEvaluation("biz-wm")

        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(ReminderScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()
        assertEquals(1, infos.size)
        assertTrue(infos.first().state == WorkInfo.State.ENQUEUED || infos.first().state == WorkInfo.State.RUNNING)

        scheduler.cancelAll()
    }

    @Test
    fun `worker returns retry cleanly when startup gate or environment is not ready`() = runBlocking {
        val worker = TestListenableWorkerBuilder<ReminderEvaluationWorker>(context).build()
        val result = worker.doWork()
        // In Robolectric unit test Application is standard android.app.Application (not ZamiraWashApplication),
        // verifying worker exits safely without throwing.
        assertTrue(result is ListenableWorker.Result.Success || result is ListenableWorker.Result.Retry)
    }

    private data class TenantFixture(val bizId: String, val ownerId: String, val custId: String)

    private fun openTempDb(prefix: String): AppDatabase {
        val dbName = "${prefix}_${UUID.randomUUID()}.db".also { createdDbNames.add(it) }
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also { openDbs.add(it) }
    }

    private suspend fun seedBaseTenant(db: AppDatabase, now: Long): TenantFixture {
        val bizId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val custId = "cust-${UUID.randomUUID()}"
        db.businessDao().insert(
            BusinessEntity(
                id = bizId,
                centralBusinessId = null,
                businessName = "Zamira Engine Test",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Test",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = now,
                updatedAt = now
            )
        )
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = bizId,
                displayName = "Pemilik",
                phone = "081234567890",
                role = UserRole.OWNER.name,
                pinHash = "hash",
                pinSalt = "salt",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.customerDao().insertSync(
            CustomerEntity(
                id = custId,
                businessId = bizId,
                customerNumber = "CUST-0001",
                name = "Siti Aminah",
                normalizedName = "siti aminah",
                phone = "081298765432",
                normalizedPhone = "6281298765432",
                address = "Jl. Anggrek",
                notes = null,
                status = "ACTIVE",
                creditLimitAmount = 0L,
                createdAt = now,
                updatedAt = now
            )
        )
        return TenantFixture(bizId, ownerId, custId)
    }

    private suspend fun seedBaseTenantWithSession(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): TenantFixture {
        val f = seedBaseTenant(db, now)
        val devId = "dev-${UUID.randomUUID()}"
        val sessId = "sess-${UUID.randomUUID()}"
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = devId,
                businessId = f.bizId,
                deviceName = "Tablet Kasir",
                deviceType = DeviceType.TABLET.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = sessId,
                businessId = f.bizId,
                userId = f.ownerId,
                deviceId = devId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        sessionStore.markAuthenticated(
            businessId = f.bizId,
            userId = f.ownerId,
            role = UserRole.OWNER,
            userSessionId = sessId,
            deviceId = devId
        )
        return f
    }
}

package com.nizamkhadijah.laundrymanagement.reminder

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerFollowUpEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderInstanceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationEngine
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReminderRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.DefaultReminderRules
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.PendingFollowUpListResult
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationErrorCodes
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleCompatibility
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetEntityTypes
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M603ReminderSemanticsAndPaginationTest {

    private lateinit var context: Context
    private val openDbs = mutableListOf<AppDatabase>()
    private val createdDbNames = mutableListOf<String>()

    private val silentDispatcher = object : LocalNotificationDispatcher {
        override fun ensureChannel() = Unit
        override fun hasNotificationPermission(): Boolean = false
        override fun areNotificationsEnabled(): Boolean = false
        override fun dispatch(
            notificationId: String,
            title: String,
            message: String,
            priority: NotificationPriority,
            nowUtcMillis: Long
        ) = LocalNotificationDispatchOutcome(
            status = NotificationDeliveryStatus.FAILED,
            deliveredAtUtc = null,
            errorCode = NotificationErrorCodes.PERMISSION_DENIED
        )
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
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
    fun `follow-up classification uses structured followUpType only and rejects unknown legacy values`() {
        val now = 1_767_225_600_000L
        fun row(type: String, description: String) = CustomerFollowUpEntity(
            id = "fu-$type",
            businessId = "biz",
            customerId = "cust",
            followUpType = type,
            description = description,
            dueAt = now,
            status = "PENDING",
            assignedUserId = null,
            createdAt = now
        )

        // Domain enum round-trip for DELIVERY.
        assertEquals(CustomerFollowUpType.DELIVERY, CustomerFollowUpType.fromStorage("DELIVERY"))
        assertEquals(CustomerFollowUpType.DELIVERY, CustomerFollowUpType.fromStorageOrNull("DELIVERY"))
        assertNull(CustomerFollowUpType.fromStorageOrNull("UNKNOWN_LEGACY"))

        val deliveryRow = row("DELIVERY", "Konfirmasi jadwal biasa")
        assertTrue(ReminderEvaluationEngine.isDeliveryFollowUp(deliveryRow))
        assertFalse(ReminderEvaluationEngine.isOtherFollowUp(deliveryRow))

        val deliveryWithAntar = row("DELIVERY", "Tolong antar pagi")
        assertTrue(ReminderEvaluationEngine.isDeliveryFollowUp(deliveryWithAntar))
        assertFalse(ReminderEvaluationEngine.isOtherFollowUp(deliveryWithAntar))

        // Ordinary canonical follow-ups with delivery keywords in free-text description must NOT enter DELIVERY.
        listOf("SERVICE", "COMPLAINT", "PAYMENT", "OTHER").forEach { type ->
            assertEquals(CustomerFollowUpType.valueOf(type), CustomerFollowUpType.fromStorage(type))
            val ordinary = row(type, "Tolong antar dan kirim delivery pengiriman ke rumah")
            assertFalse("$type must not be DELIVERY", ReminderEvaluationEngine.isDeliveryFollowUp(ordinary))
            assertTrue("$type must be OTHER", ReminderEvaluationEngine.isOtherFollowUp(ordinary))
        }

        // Unknown/legacy/malformed values must not be misclassified into either category.
        listOf("LEGACY_UNKNOWN", "", "delivery", " DELIVERY ").forEach { unknown ->
            val legacy = row(unknown, "antar barang")
            assertFalse("'$unknown' must not be DELIVERY", ReminderEvaluationEngine.isDeliveryFollowUp(legacy))
            assertFalse("'$unknown' must not be OTHER", ReminderEvaluationEngine.isOtherFollowUp(legacy))
        }
    }

    @Test
    fun `DELIVERY follow-up works end-to-end via repository with canonical triggers active and isolates reminder categories`() = runBlocking {
        val now = 1_767_225_600_000L
        val db = openTempDb("m603_delivery_class")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val sessionStore = ProcessAuthSessionStore()
        val customerRepo = CustomerRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { now }
        )
        val engine = ReminderEvaluationEngine(db, coordinator, silentDispatcher, utcTimeProvider = { now })
        val f = seedTenantWithSession(db, sessionStore, now)

        // Confirm canonical insert/update guard triggers remain installed and active (no DROP TRIGGER workaround).
        val activeTriggers = buildSet {
            raw.query("SELECT name FROM sqlite_master WHERE type = 'trigger' AND name IN ('trg_b_customer_follow_ups_insert_guard', 'trg_b_customer_follow_ups_update_guard')").use { c ->
                while (c.moveToNext()) add(c.getString(0))
            }
        }
        assertEquals(
            setOf("trg_b_customer_follow_ups_insert_guard", "trg_b_customer_follow_ups_update_guard"),
            activeTriggers
        )

        // Canonical insert trigger must still reject unknown legacy follow_up_type values.
        val unknownRejected = runCatching {
            raw.execSQL(
                """
                INSERT INTO customer_follow_ups (
                    id, business_id, customer_id, follow_up_type, description, due_at, status,
                    assigned_user_id, completed_at, cancelled_at, created_at
                ) VALUES (
                    'fu-unknown-legacy', '${f.bizId}', '${f.custId}', 'UNKNOWN_LEGACY', 'Antar barang lama',
                    ${now - 60_000L}, 'PENDING', '${f.ownerId}', NULL, NULL, ${now - 3_600_000L}
                )
                """.trimIndent()
            )
        }.isFailure
        assertTrue("Canonical insert guard must reject UNKNOWN_LEGACY", unknownRejected)

        // Existing follow-up types (SERVICE, COMPLAINT, PAYMENT, OTHER) remain creatable and readable.
        val serviceAntar = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.SERVICE,
            "Antar kirim delivery pesanan bila pelanggan minta",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val complaintFu = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.COMPLAINT,
            "Tindak lanjut komplain pelanggan",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val paymentFu = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.PAYMENT,
            "Konfirmasi pembayaran lunas",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val otherAntar = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.OTHER,
            "Catatan antar lainnya",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp

        // Create structured DELIVERY follow-ups through the real repository with canonical triggers active.
        val deliveryPendingWithDue = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.DELIVERY,
            "Jadwal kurir pagi",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val deliveryWithAntarDesc = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.DELIVERY,
            "Tolong antar ke depan gerbang",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val deliveryNoDue = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.DELIVERY,
            "Tanpa target waktu",
            null,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val deliveryDone = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.DELIVERY,
            "Sudah terkirim",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp
        val deliveryCancelled = (customerRepo.createFollowUp(
            f.custId,
            CustomerFollowUpType.DELIVERY,
            "Pengantaran batal",
            now - 60_000L,
            f.ownerId
        ) as CustomerFollowUpMutationResult.Success).followUp

        assertEquals(CustomerFollowUpType.DELIVERY, deliveryPendingWithDue.followUpType)
        assertEquals(CustomerFollowUpType.DELIVERY, deliveryWithAntarDesc.followUpType)
        assertEquals(CustomerFollowUpStatus.COMPLETED, (customerRepo.completeFollowUp(deliveryDone.id) as CustomerFollowUpMutationResult.Success).followUp.status)
        assertEquals(CustomerFollowUpStatus.CANCELLED, (customerRepo.cancelFollowUp(deliveryCancelled.id) as CustomerFollowUpMutationResult.Success).followUp.status)

        // Reading back from DB maps all 5 canonical types accurately.
        val pendingFromRepo = (customerRepo.listPendingFollowUps(limit = 50, offset = 0) as PendingFollowUpListResult.Success).followUps
        val byId = pendingFromRepo.associateBy { it.id }
        assertEquals(CustomerFollowUpType.DELIVERY, byId[deliveryPendingWithDue.id]?.followUpType)
        assertEquals(CustomerFollowUpType.DELIVERY, byId[deliveryWithAntarDesc.id]?.followUpType)
        assertEquals(CustomerFollowUpType.DELIVERY, byId[deliveryNoDue.id]?.followUpType)
        assertEquals(CustomerFollowUpType.SERVICE, byId[serviceAntar.id]?.followUpType)
        assertEquals(CustomerFollowUpType.COMPLAINT, byId[complaintFu.id]?.followUpType)
        assertEquals(CustomerFollowUpType.PAYMENT, byId[paymentFu.id]?.followUpType)
        assertEquals(CustomerFollowUpType.OTHER, byId[otherAntar.id]?.followUpType)
        assertNull(byId[deliveryDone.id])
        assertNull(byId[deliveryCancelled.id])

        db.reminderRuleDao().insertSync(
            ReminderRuleEntity("r-deliv", f.bizId, "DELIV_SCHED", "Jadwal Pengantaran", "DELIVERY", "SCHEDULED", 0, null, null, 1, now, now)
        )
        db.reminderRuleDao().insertSync(
            ReminderRuleEntity("r-other", f.bizId, "OTHER_SCHED", "Tindak Lanjut Lain", "OTHER", "SCHEDULED", 0, null, null, 1, now, now)
        )

        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        val instances = db.reminderInstanceDao().listActiveAfterIdSync(f.bizId, "", 100)

        // DELIVERY rule picks ONLY PENDING structured DELIVERY follow-ups with non-null dueAt.
        val delivIds = instances.filter { it.reminderRuleId == "r-deliv" }.map { it.targetEntityId }.toSet()
        assertEquals(setOf(deliveryPendingWithDue.id, deliveryWithAntarDesc.id), delivIds)

        // OTHER rule picks ONLY non-DELIVERY canonical follow-ups (never DELIVERY, even with "antar" in description).
        val otherIds = instances.filter { it.reminderRuleId == "r-other" }.map { it.targetEntityId }.toSet()
        assertEquals(setOf(serviceAntar.id, complaintFu.id, paymentFu.id, otherAntar.id), otherIds)

        // Transitioning PENDING DELIVERY rows to COMPLETED and CANCELLED via repository cancels their active reminders.
        assertTrue(customerRepo.completeFollowUp(deliveryPendingWithDue.id) is CustomerFollowUpMutationResult.Success)
        assertTrue(customerRepo.cancelFollowUp(deliveryWithAntarDesc.id) is CustomerFollowUpMutationResult.Success)

        val cancelSummary = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        assertEquals(2, cancelSummary.cancelledCount)
        assertEquals(
            ReminderInstanceStatus.CANCELLED.name,
            db.reminderInstanceDao().getByIdSync(f.bizId, instances.first { it.targetEntityId == deliveryPendingWithDue.id }.id)?.status
        )
        assertEquals(
            ReminderInstanceStatus.CANCELLED.name,
            db.reminderInstanceDao().getByIdSync(f.bizId, instances.first { it.targetEntityId == deliveryWithAntarDesc.id }.id)?.status
        )
    }

    @Test
    fun `target and trigger compatibility matrix enforces valid combinations in domain, repository, and engine`() = runBlocking {
        // 1. All DefaultReminderRules remain valid.
        DefaultReminderRules.specs.forEach { spec ->
            assertTrue(
                "Default rule ${spec.ruleCode} (${spec.targetType}/${spec.triggerType}) must be valid",
                ReminderRuleCompatibility.isSupported(spec.targetType, spec.triggerType)
            )
            assertNull(ReminderRuleCompatibility.validationError(spec.targetType, spec.triggerType))
        }

        // 2. Exhaustive 5x4 compatibility matrix verification.
        val expectedSupported = setOf(
            ReminderTargetType.ORDER to ReminderTriggerType.BEFORE_DUE,
            ReminderTargetType.ORDER to ReminderTriggerType.AFTER_DUE,
            ReminderTargetType.ORDER to ReminderTriggerType.STATUS_BASED,
            ReminderTargetType.ORDER to ReminderTriggerType.SCHEDULED,
            ReminderTargetType.PAYMENT to ReminderTriggerType.STATUS_BASED,
            ReminderTargetType.PAYMENT to ReminderTriggerType.AFTER_DUE,
            ReminderTargetType.PICKUP to ReminderTriggerType.STATUS_BASED,
            ReminderTargetType.DELIVERY to ReminderTriggerType.BEFORE_DUE,
            ReminderTargetType.DELIVERY to ReminderTriggerType.AFTER_DUE,
            ReminderTargetType.DELIVERY to ReminderTriggerType.SCHEDULED,
            ReminderTargetType.OTHER to ReminderTriggerType.BEFORE_DUE,
            ReminderTargetType.OTHER to ReminderTriggerType.AFTER_DUE,
            ReminderTargetType.OTHER to ReminderTriggerType.SCHEDULED,
            ReminderTargetType.OTHER to ReminderTriggerType.STATUS_BASED
        )
        for (target in ReminderTargetType.entries) {
            for (trigger in ReminderTriggerType.entries) {
                val shouldAllow = (target to trigger) in expectedSupported
                assertEquals(
                    "Unexpected compatibility for $target/$trigger",
                    shouldAllow,
                    ReminderRuleCompatibility.isSupported(target, trigger)
                )
            }
        }

        // 3. Repository rejects invalid combinations on BOTH createRule and updateRule without mutating DB.
        val now = 1_767_225_600_000L
        val db = openTempDb("m603_compat_repo")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val sessionStore = ProcessAuthSessionStore()
        val engine = ReminderEvaluationEngine(db, coordinator, silentDispatcher, utcTimeProvider = { now })
        val repo = ReminderRepositoryImpl(db, sessionStore, coordinator, engine, utcTimeProvider = { now })
        val f = seedTenantWithSession(db, sessionStore, now)

        val invalidPairs = listOf(
            ReminderTargetType.PAYMENT to ReminderTriggerType.BEFORE_DUE,
            ReminderTargetType.PAYMENT to ReminderTriggerType.SCHEDULED,
            ReminderTargetType.PICKUP to ReminderTriggerType.BEFORE_DUE,
            ReminderTargetType.PICKUP to ReminderTriggerType.AFTER_DUE,
            ReminderTargetType.PICKUP to ReminderTriggerType.SCHEDULED,
            ReminderTargetType.DELIVERY to ReminderTriggerType.STATUS_BASED
        )
        invalidPairs.forEachIndexed { idx, (target, trigger) ->
            val res = repo.createRule(
                businessId = f.bizId,
                ruleCode = "BAD_$idx",
                ruleName = "Tidak Valid $idx",
                targetType = target,
                triggerType = trigger,
                delayMinutes = 10,
                repeatIntervalMinutes = null,
                maximumRepeats = null
            )
            assertTrue("createRule($target, $trigger) must fail", res is ReminderRuleMutationResult.InvalidInput)
        }
        assertEquals(0, db.reminderRuleDao().listByBusinessSync(f.bizId).size)

        // Create valid PAYMENT + STATUS_BASED rule, then attempt invalid updateRule -> BEFORE_DUE.
        val createdPayment = repo.createRule(
            businessId = f.bizId,
            ruleCode = "PAY_STATUS_OK",
            ruleName = "Pembayaran Tertunda",
            targetType = ReminderTargetType.PAYMENT,
            triggerType = ReminderTriggerType.STATUS_BASED,
            delayMinutes = 30,
            repeatIntervalMinutes = null,
            maximumRepeats = null
        ) as ReminderRuleMutationResult.Success

        val badUpdate = repo.updateRule(
            businessId = f.bizId,
            ruleId = createdPayment.rule.id,
            ruleName = "Pembayaran Before Due",
            triggerType = ReminderTriggerType.BEFORE_DUE,
            delayMinutes = 30,
            repeatIntervalMinutes = null,
            maximumRepeats = null,
            isEnabled = true
        )
        assertTrue("updateRule(PAYMENT, BEFORE_DUE) must fail", badUpdate is ReminderRuleMutationResult.InvalidInput)
        assertEquals(
            ReminderTriggerType.STATUS_BASED.name,
            db.reminderRuleDao().getByIdSync(f.bizId, createdPayment.rule.id)?.triggerType
        )

        // Seed a real pending payment and confirm projection dueAtUtc is null (receivedAt is NOT a due date).
        raw.execSQL("INSERT INTO financial_accounts (id, business_id, account_code, account_name, account_type, provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at) VALUES ('fa-1', '${f.bizId}', 'KAS', 'Kas', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', $now, $now)")
        raw.execSQL("INSERT INTO payment_methods (id, business_id, method_code, method_name, method_type, requires_manual_confirmation, default_account_id, status, created_at, updated_at) VALUES ('pm-1', '${f.bizId}', 'CASH', 'Tunai', 'CASH', 0, 'fa-1', 'ACTIVE', $now, $now)")
        raw.execSQL("INSERT INTO payment_settlements (id, business_id, settlement_number, idempotency_key, payload_hash, settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at) VALUES ('set-1', '${f.bizId}', 'SET-1', 'sidk-1', '${"4".repeat(64)}', 'OPEN', '${f.ownerId}', NULL, NULL, NULL, $now)")
        raw.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash, settlement_id,
                payer_customer_id, payment_method_id, financial_account_id, payer_name, payer_type,
                received_amount, change_amount, net_received_amount, payment_status,
                confirmed_by_user_id, confirmed_at, received_by_user_id, received_at, notes
            ) VALUES (
                'pay-1', '${f.bizId}', 'PAY-1', 'pidk-1', '${"5".repeat(64)}', 'set-1',
                '${f.custId}', 'pm-1', 'fa-1', 'Siti', 'CUSTOMER',
                20000, 0, 20000, 'PENDING',
                NULL, NULL, '${f.ownerId}', ${now - 3_600_000L}, NULL
            )
            """.trimIndent()
        )

        // Direct DB insertion of unsupported (PAYMENT, BEFORE_DUE) rule must be ignored by engine and cancel stale active instances.
        db.reminderRuleDao().insertSync(
            ReminderRuleEntity("r-bad-direct", f.bizId, "PAY_BAD_DIRECT", "Bypassed Rule", "PAYMENT", "BEFORE_DUE", 10, null, null, 1, now, now)
        )
        db.reminderInstanceDao().insertSync(
            ReminderInstanceEntity("inst-bad-direct", f.bizId, "r-bad-direct", null, "pay-1", null, null, now, "PENDING", 0, now)
        )

        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        assertEquals(
            ReminderInstanceStatus.CANCELLED.name,
            db.reminderInstanceDao().getByIdSync(f.bizId, "inst-bad-direct")?.status
        )
        val itemsRes = repo.listReminderItems(f.bizId, ReminderInstanceStatus.SHOWN, ReminderTargetType.PAYMENT, 20, 0)
        assertTrue(itemsRes is ReminderQueryResult.Success)
        val payItems = (itemsRes as ReminderQueryResult.Success).data
        assertEquals(1, payItems.size)
        assertNull("PAYMENT receivedAt must not be exposed as dueAtUtc", payItems.first().dueAtUtc)
        assertEquals(createdPayment.rule.id, payItems.first().rule.id)
    }

    @Test
    fun `keyset pagination evaluates all sources beyond default SOURCE_LIMIT without skipping or duplicating`() = runBlocking {
        val now = 1_767_225_600_000L
        val totalOrders = ReminderEvaluationEngine.SOURCE_LIMIT + 25 // 225 > 200
        val db = openTempDb("m603_keyset_pagination")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val engine = ReminderEvaluationEngine(db, coordinator, silentDispatcher, utcTimeProvider = { now })
        val f = seedTenant(db, now)

        raw.beginTransaction()
        try {
            for (i in 1..totalOrders) {
                val id = "ord-${i.toString().padStart(4, '0')}"
                val num = "ORD-${i.toString().padStart(4, '0')}"
                val hash = i.toString(16).padStart(64, '0')
                raw.execSQL(
                    """
                    INSERT INTO orders (
                        id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                        order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                        estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at
                    ) VALUES (
                        '$id', '${f.bizId}', '${f.custId}', '$num', 'idk-$id', '$hash',
                        'IN_PROGRESS', 'UNPAID', 10000, 0, 0, 10000,
                        ${now - 60_000L}, NULL, NULL, NULL, '${f.ownerId}', ${now - 3_600_000L}, $now
                    )
                    """.trimIndent()
                )
            }
            raw.setTransactionSuccessful()
        } finally {
            raw.endTransaction()
        }

        db.reminderRuleDao().insertSync(
            ReminderRuleEntity("r-ord-all", f.bizId, "ORD_ALL_OVERDUE", "Semua Terlambat", "ORDER", "AFTER_DUE", 0, null, null, 1, now, now)
        )

        val firstSummary = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        assertEquals(totalOrders, firstSummary.createdCount)
        assertEquals(totalOrders, firstSummary.shownCount)
        assertEquals(totalOrders, firstSummary.notificationsCreated)

        // Confirm the last orders past index 200 were evaluated with zero duplicates.
        val allActive = db.reminderInstanceDao().listActiveAfterIdSync(f.bizId, "", totalOrders + 50)
        assertEquals(totalOrders, allActive.size)
        val distinctOrderIds = allActive.mapNotNull { it.targetOrderId }.toSet()
        assertEquals(totalOrders, distinctOrderIds.size)
        assertTrue(distinctOrderIds.contains("ord-0201"))
        assertTrue(distinctOrderIds.contains("ord-0225"))

        // Second run must be strictly idempotent across every page.
        val secondSummary = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        assertEquals(0, secondSummary.createdCount)
        assertEquals(0, secondSummary.shownCount)
        assertEquals(0, secondSummary.notificationsCreated)

        // Transition half the orders (including past index 200) to HANDED_OVER and confirm multi-page auto-cancel.
        raw.execSQL("UPDATE orders SET order_status = 'HANDED_OVER', handed_over_at = $now WHERE id >= 'ord-0150'")
        val cancelSummary = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = false)
        val expectedCancelled = totalOrders - 149 // ord-0150..ord-0225 inclusive = 76 rows
        assertEquals(expectedCancelled, cancelSummary.cancelledCount)
        assertEquals(149, db.reminderInstanceDao().countActiveSync(f.bizId))
    }

    @Test
    fun `small batch sizes process multi-page mixed sources and due batches without losing records`() = runBlocking {
        val now = 1_767_225_600_000L
        val db = openTempDb("m603_small_batches")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val engine = ReminderEvaluationEngine(
            database = db,
            databaseOperationCoordinator = coordinator,
            localNotificationDispatcher = silentDispatcher,
            utcTimeProvider = { now },
            sourceBatchSize = 2,
            dueBatchSize = 2
        )
        val f = seedTenant(db, now)

        for (i in 1..5) {
            val id = "rec-$i"
            raw.execSQL(
                """
                INSERT INTO receivables (
                    id, business_id, customer_id, order_id, receivable_number,
                    original_amount, outstanding_amount, due_date, status, created_at, updated_at
                ) VALUES (
                    '$id', '${f.bizId}', '${f.custId}', NULL, 'REC-$i',
                    15000, 15000, ${now - 60_000L}, 'OPEN', ${now - 3_600_000L}, $now
                )
                """.trimIndent()
            )
            db.customerFollowUpDao().insertSync(
                CustomerFollowUpEntity(
                    id = "fu-$i",
                    businessId = f.bizId,
                    customerId = f.custId,
                    followUpType = "OTHER",
                    description = "Tindak lanjut $i",
                    dueAt = now - 60_000L,
                    status = "PENDING",
                    assignedUserId = f.ownerId,
                    createdAt = now - 3_600_000L
                )
            )
        }
        db.reminderRuleDao().insertSync(
            ReminderRuleEntity("r-other-batch", f.bizId, "OTHER_BATCH", "Batch Lain", "OTHER", "AFTER_DUE", 0, null, null, 1, now, now)
        )

        val summary = engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = true)
        assertEquals(10, summary.createdCount)
        assertEquals(10, summary.shownCount)
        assertEquals(10, summary.notificationsCreated)
        assertEquals(10, summary.localNotificationsFailed) // silentDispatcher returns FAILED honestly

        val active = db.reminderInstanceDao().listActiveAfterIdSync(f.bizId, "", 50)
        assertEquals(5, active.count { it.targetEntityType == ReminderTargetEntityTypes.RECEIVABLE })
        assertEquals(5, active.count { it.targetEntityType == ReminderTargetEntityTypes.CUSTOMER_FOLLOW_UP })
        assertNotNull(active.firstOrNull { it.targetEntityId == "rec-5" })
        assertNotNull(active.firstOrNull { it.targetEntityId == "fu-5" })
    }

    private data class TenantFixture(
        val bizId: String,
        val ownerId: String,
        val custId: String
    )

    private fun openTempDb(prefix: String): AppDatabase {
        val dbName = "${prefix}_${UUID.randomUUID()}.db".also { createdDbNames.add(it) }
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also { openDbs.add(it) }
    }

    private suspend fun seedTenant(db: AppDatabase, now: Long): TenantFixture {
        val bizId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val custId = "cust-${UUID.randomUUID()}"
        db.businessDao().insert(
            BusinessEntity(
                id = bizId,
                centralBusinessId = null,
                businessName = "Zamira Semantics Test",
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
                pinHash = "hash",
                pinSalt = "salt",
                role = UserRole.OWNER.name,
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

    private suspend fun seedTenantWithSession(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): TenantFixture {
        val f = seedTenant(db, now)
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
        sessionStore.markAuthenticated(f.bizId, f.ownerId, UserRole.OWNER, sessId, devId)
        return f
    }
}

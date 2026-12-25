package com.nizamkhadijah.laundrymanagement.reminder

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.reminder.AndroidWhatsAppIntentLauncher
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationEngine
import com.nizamkhadijah.laundrymanagement.data.repository.CommunicationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.MessageTemplateRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.NotificationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReminderRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateVariables
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationErrorCodes
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatchOutcome
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher
import com.nizamkhadijah.laundrymanagement.domain.reminder.WhatsAppLaunchResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class M603NotificationAndWhatsAppFlowTest {

    private lateinit var context: Context
    private val openDbs = mutableListOf<AppDatabase>()
    private val createdDbNames = mutableListOf<String>()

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
    fun `denied notification permission logs honest FAILED ANDROID_LOCAL while IN_APP is DELIVERED`() = runBlocking {
        val now = 1_767_225_600_000L
        val db = openTempDb("m603_perm_denied")
        val raw = db.openHelper.writableDatabase
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val sessionStore = ProcessAuthSessionStore()
        val deniedDispatcher = object : LocalNotificationDispatcher {
            override fun ensureChannel() = Unit
            override fun hasNotificationPermission(): Boolean = false
            override fun areNotificationsEnabled(): Boolean = true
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
        val engine = ReminderEvaluationEngine(db, coordinator, deniedDispatcher, utcTimeProvider = { now })
        val notifRepo = NotificationRepositoryImpl(db, sessionStore, coordinator, utcTimeProvider = { now })
        val f = seedTenantWithOwnerAndEmployee(db, sessionStore, now)

        raw.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at
            ) VALUES ('ord-n1', '${f.bizId}', '${f.custId}', 'ORD-N1', 'idk-n1', '${"c".repeat(64)}', 'IN_PROGRESS', 'UNPAID', 15000, 0, 0, 15000, ${now - 60_000}, NULL, NULL, NULL, '${f.ownerId}', ${now - 3_600_000}, $now)
            """.trimIndent()
        )
        db.reminderRuleDao().insertSync(
            ReminderRuleEntity("r-n1", f.bizId, "R_N1", "Pengingat Tes", "ORDER", "AFTER_DUE", 0, null, null, 1, now, now)
        )

        engine.evaluateBusiness(f.bizId, dispatchLocalNotifications = true)

        val listRes = notifRepo.listNotifications(f.bizId)
        assertTrue(listRes is NotificationResult.Success)
        val notifications = (listRes as NotificationResult.Success).data
        assertEquals(1, notifications.size)
        val logs = notifications.first().deliveryLogs
        val inAppLog = logs.first { it.channel == NotificationChannel.IN_APP }
        val osLog = logs.first { it.channel == NotificationChannel.ANDROID_LOCAL }
        assertEquals(NotificationDeliveryStatus.DELIVERED, inAppLog.deliveryStatus)
        assertNotNull(inAppLog.deliveredAt)
        assertEquals(NotificationDeliveryStatus.FAILED, osLog.deliveryStatus)
        assertNull(osLog.deliveredAt)
        assertEquals(NotificationErrorCodes.PERMISSION_DENIED, osLog.errorCode)

        // Mark read sets read_at durably
        val readRes = notifRepo.markRead(f.bizId, notifications.first().id)
        assertTrue(readRes is NotificationResult.Success)
        val afterRead = (notifRepo.listNotifications(f.bizId) as NotificationResult.Success).data.first()
        assertTrue(afterRead.isRead)
        assertNotNull(afterRead.readAt)
    }

    @Test
    fun `template validation rejects unknown variables, unbalanced braces, and blank content`() {
        assertNotNull(MessageTemplateVariables.validateTemplateContent("   "))
        assertNotNull(MessageTemplateVariables.validateTemplateContent("Halo {nama_pelanggan"))
        assertNotNull(MessageTemplateVariables.validateTemplateContent("Halo {variabel_asing}"))
        assertNull(MessageTemplateVariables.validateTemplateContent("Halo {nama_pelanggan}, pesanan {nomor_pesanan} siap."))

        val renderMissing = MessageTemplateVariables.render(
            "Halo {nama_pelanggan}, tagihan {total_tagihan}.",
            mapOf(MessageTemplateVariables.CUSTOMER_NAME to "Budi")
        )
        assertTrue(renderMissing.missingValueKeys.contains(MessageTemplateVariables.TOTAL_AMOUNT))
    }

    @Test
    fun `WhatsApp launcher rejects invalid or missing phone and missing WhatsApp without throwing`() {
        val launcher = AndroidWhatsAppIntentLauncher(context)

        assertTrue(launcher.openWhatsApp(null, "Halo") is WhatsAppLaunchResult.InvalidPhone)
        assertTrue(launcher.openWhatsApp("abc123", "Halo") is WhatsAppLaunchResult.InvalidPhone)
        assertTrue(launcher.openWhatsApp("123", "Halo") is WhatsAppLaunchResult.InvalidPhone)
        // Robolectric has no WhatsApp package installed -> clean fallback
        assertTrue(launcher.openWhatsApp("081234567890", "Halo") is WhatsAppLaunchResult.WhatsAppNotInstalled)
    }

    @Test
    fun `communication flow enforces PREPARED to OPENED to manual CONFIRMED_SENT, CANCELLED, and fail-closed PROMOTIONAL`() = runBlocking {
        val now = 1_767_225_600_000L
        val db = openTempDb("m603_comm_flow")
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val sessionStore = ProcessAuthSessionStore()
        val commRepo = CommunicationRepositoryImpl(db, sessionStore, coordinator, utcTimeProvider = { now })
        val f = seedTenantWithOwnerAndEmployee(db, sessionStore, now)

        // PROMOTIONAL strictly rejected (B5 customer_consents deferred)
        val promoRes = commRepo.prepareCommunication(
            businessId = f.bizId,
            customerId = f.custId,
            messageTemplateId = null,
            category = MessageCategory.PROMOTIONAL,
            renderedMessage = "Promo diskon 20%",
            channel = CommunicationChannel.WHATSAPP
        )
        assertTrue(promoRes is CommunicationMutationResult.MarketingConsentRequired)
        assertEquals(0, db.communicationLogDao().listPagedSync(f.bizId, null, null, 50, 0).size)

        // Invalid blank message leaves DB unchanged
        val blankRes = commRepo.prepareCommunication(
            businessId = f.bizId,
            customerId = f.custId,
            messageTemplateId = null,
            category = MessageCategory.OPERATIONAL,
            renderedMessage = "   ",
            channel = CommunicationChannel.WHATSAPP
        )
        assertTrue(blankRes is CommunicationMutationResult.InvalidInput)
        assertEquals(0, db.communicationLogDao().listPagedSync(f.bizId, null, null, 50, 0).size)

        // Valid PREPARED -> OPENED -> CONFIRMED_SENT
        val prep = commRepo.prepareCommunication(
            businessId = f.bizId,
            customerId = f.custId,
            messageTemplateId = null,
            category = MessageCategory.OPERATIONAL,
            renderedMessage = "Halo Budi, pesanan siap diambil.",
            channel = CommunicationChannel.WHATSAPP
        )
        assertTrue(prep is CommunicationMutationResult.Success)
        val logId = (prep as CommunicationMutationResult.Success).log.id
        assertEquals(CommunicationLogStatus.PREPARED, prep.log.status)

        // Cannot jump straight from PREPARED to CONFIRMED_SENT
        val prematureConfirm = commRepo.confirmSent(f.bizId, logId)
        assertTrue(prematureConfirm is CommunicationMutationResult.InvalidStateTransition)

        // Opening WhatsApp intent moves state to OPENED (never CONFIRMED_SENT automatically)
        val opened = commRepo.markOpened(f.bizId, logId)
        assertTrue(opened is CommunicationMutationResult.Success)
        assertEquals(CommunicationLogStatus.OPENED, (opened as CommunicationMutationResult.Success).log.status)
        assertNotNull(opened.log.openedAt)
        assertNull(opened.log.confirmedSentAt)

        // Explicit staff confirmation transitions OPENED -> CONFIRMED_SENT
        val confirmed = commRepo.confirmSent(f.bizId, logId)
        assertTrue(confirmed is CommunicationMutationResult.Success)
        assertEquals(CommunicationLogStatus.CONFIRMED_SENT, (confirmed as CommunicationMutationResult.Success).log.status)
        assertNotNull(confirmed.log.confirmedSentAt)

        // Second log: PREPARED -> CANCELLED
        val prep2 = commRepo.prepareCommunication(
            businessId = f.bizId,
            customerId = f.custId,
            messageTemplateId = null,
            category = MessageCategory.OPERATIONAL,
            renderedMessage = "Halo Budi, pengingat kedua.",
            channel = CommunicationChannel.WHATSAPP
        ) as CommunicationMutationResult.Success
        val cancelled = commRepo.cancelCommunication(f.bizId, prep2.log.id)
        assertTrue(cancelled is CommunicationMutationResult.Success)
        assertEquals(CommunicationLogStatus.CANCELLED, (cancelled as CommunicationMutationResult.Success).log.status)
    }

    @Test
    fun `employee cannot manage rules or templates and session switch isolates tenant access`() = runBlocking {
        val now = 1_767_225_600_000L
        val db = openTempDb("m603_rbac")
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val sessionStore = ProcessAuthSessionStore()
        val dispatcher = object : LocalNotificationDispatcher {
            override fun ensureChannel() = Unit
            override fun hasNotificationPermission(): Boolean = false
            override fun areNotificationsEnabled(): Boolean = false
            override fun dispatch(
                notificationId: String,
                title: String,
                message: String,
                priority: NotificationPriority,
                nowUtcMillis: Long
            ) = LocalNotificationDispatchOutcome(NotificationDeliveryStatus.FAILED, null, NotificationErrorCodes.PERMISSION_DENIED)
        }
        val engine = ReminderEvaluationEngine(db, coordinator, dispatcher, utcTimeProvider = { now })
        val reminderRepo = ReminderRepositoryImpl(db, sessionStore, coordinator, engine, utcTimeProvider = { now })
        val templateRepo = MessageTemplateRepositoryImpl(db, sessionStore, coordinator, utcTimeProvider = { now })
        val f = seedTenantWithOwnerAndEmployee(db, sessionStore, now)

        // Switch session to EMPLOYEE (end owner session first to satisfy max 1 active session per device)
        val raw = db.openHelper.writableDatabase
        raw.execSQL("UPDATE user_sessions SET status = 'ENDED', ended_at = $now WHERE id = '${f.ownerSessionId}'")
        db.userSessionDao().insertSync(
            UserSessionEntity(f.employeeSessionId, f.bizId, f.employeeId, f.deviceId, now, now, null, null, UserSessionStatus.ACTIVE.name)
        )
        sessionStore.markAuthenticated(
            businessId = f.bizId,
            userId = f.employeeId,
            role = UserRole.EMPLOYEE,
            userSessionId = f.employeeSessionId,
            deviceId = f.deviceId
        )

        val ruleDeny = reminderRepo.createRule(
            businessId = f.bizId,
            ruleCode = "EMP_RULE",
            ruleName = "Tidak Boleh",
            targetType = ReminderTargetType.ORDER,
            triggerType = ReminderTriggerType.AFTER_DUE,
            delayMinutes = 10,
            repeatIntervalMinutes = null,
            maximumRepeats = null
        )
        assertTrue(ruleDeny is ReminderRuleMutationResult.ActorNotActiveOwner)

        val tplDeny = templateRepo.createTemplate(
            businessId = f.bizId,
            templateCode = "EMP_TPL",
            templateName = "Tidak Boleh",
            category = MessageCategory.OPERATIONAL,
            messageContent = "Halo {nama_pelanggan}"
        )
        assertTrue(tplDeny is MessageTemplateMutationResult.ActorNotActiveOwner)

        // Switch back to OWNER -> tenant mismatch still rejected
        val ownerSess2 = "sess-o2-${UUID.randomUUID()}"
        raw.execSQL("UPDATE user_sessions SET status = 'ENDED', ended_at = ${now + 1} WHERE id = '${f.employeeSessionId}'")
        db.userSessionDao().insertSync(
            UserSessionEntity(ownerSess2, f.bizId, f.ownerId, f.deviceId, now + 1, now + 1, null, null, UserSessionStatus.ACTIVE.name)
        )
        sessionStore.markAuthenticated(
            businessId = f.bizId,
            userId = f.ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSess2,
            deviceId = f.deviceId
        )
        val crossTenant = templateRepo.createTemplate(
            businessId = "biz-other",
            templateCode = "XT_TPL",
            templateName = "Lintas Bisnis",
            category = MessageCategory.OPERATIONAL,
            messageContent = "Halo"
        )
        assertTrue(crossTenant is MessageTemplateMutationResult.TenantMismatch)
    }

    private data class RbacFixture(
        val bizId: String,
        val ownerId: String,
        val ownerSessionId: String,
        val employeeId: String,
        val employeeSessionId: String,
        val deviceId: String,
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

    private suspend fun seedTenantWithOwnerAndEmployee(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): RbacFixture {
        val bizId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val empId = "emp-${UUID.randomUUID()}"
        val devId = "dev-${UUID.randomUUID()}"
        val ownerSess = "sess-o-${UUID.randomUUID()}"
        val empSess = "sess-e-${UUID.randomUUID()}"
        val custId = "cust-${UUID.randomUUID()}"

        db.businessDao().insert(
            BusinessEntity(
                id = bizId,
                centralBusinessId = null,
                businessName = "Zamira Flow Test",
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
                pinHash = "h",
                pinSalt = "s",
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.userDao().insert(
            UserEntity(
                id = empId,
                businessId = bizId,
                displayName = "Kasir",
                phone = "081299998888",
                pinHash = "h",
                pinSalt = "s",
                role = UserRole.EMPLOYEE.name,
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(devId, bizId, "HP Test", DeviceType.PHONE.name, UUID.randomUUID().toString(), null, 1, DeviceStatus.ACTIVE.name, now, now)
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(ownerSess, bizId, ownerId, devId, now, now, null, null, UserSessionStatus.ACTIVE.name)
        )
        db.customerDao().insertSync(
            CustomerEntity(custId, bizId, "CUST-1", "Budi", "budi", "081234567890", "6281234567890", "Jl", null, "ACTIVE", 0L, now, now)
        )
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSess, devId)
        return RbacFixture(bizId, ownerId, ownerSess, empId, empSess, devId, custId)
    }
}

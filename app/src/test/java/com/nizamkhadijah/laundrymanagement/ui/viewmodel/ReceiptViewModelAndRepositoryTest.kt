package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptTemplateRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputHandler
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputResult
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiptViewModelAndRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()
    private val validSha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private data class ReceiptTestFixture(
        val dbName: String,
        val db: AppDatabase,
        val sessionStore: ProcessAuthSessionStore,
        val docRepo: ReceiptDocumentRepositoryImpl,
        val templateRepo: ReceiptTemplateRepositoryImpl,
        val clock: AtomicLong,
        val businessId: String,
        val ownerUser: User,
        val ownerSessionId: String,
        val ownerDeviceId: String,
        val employeeUser: User,
        val employeeSessionId: String,
        val employeeDeviceId: String,
        val orderId: String,
        val orderNumber: String,
        val confirmedPaymentId: String,
        val pendingPaymentId: String,
        val otherBusinessId: String,
        val otherOrderId: String
    ) {
        fun loginOwner() {
            sessionStore.markAuthenticated(
                businessId = businessId,
                userId = ownerUser.id,
                role = UserRole.OWNER,
                userSessionId = ownerSessionId,
                deviceId = ownerDeviceId
            )
        }

        fun loginEmployee() {
            sessionStore.markAuthenticated(
                businessId = businessId,
                userId = employeeUser.id,
                role = UserRole.EMPLOYEE,
                userSessionId = employeeSessionId,
                deviceId = employeeDeviceId
            )
        }

        fun closeAndDelete(context: Context) {
            db.close()
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            File("${dbFile.absolutePath}-journal").delete()
        }
    }

    private suspend fun createFixture(): ReceiptTestFixture {
        val dbName = "m5_ui_03c_${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        val clock = AtomicLong(1_760_950_000_000L)
        val now = clock.get()
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val onboardingRepo = OnboardingRepositoryImpl(
            database = db,
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val setup = onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Awal",
                businessAddress = "Jl. Melati No. 1",
                ownerName = "Ibu Zamira",
                ownerPhone = "08123456789",
                pin = "123456",
                confirmPin = "123456"
            )
        ) as InitialSetupResult.Success

        val bizId = setup.outcome.business.id
        val ownerId = setup.outcome.owner.id
        val empId = "emp-${UUID.randomUUID()}"
        val ownerDevId = "dev-o-${UUID.randomUUID()}"
        val empDevId = "dev-e-${UUID.randomUUID()}"
        val ownerSessId = "sess-o-${UUID.randomUUID()}"
        val empSessId = "sess-e-${UUID.randomUUID()}"
        val empHash = hasher.hashPin("654321")

        db.withTransaction {
            db.userDao().insertSync(
                UserEntity(
                    id = empId,
                    businessId = bizId,
                    displayName = "Kasir Sari",
                    phone = "0812000111",
                    pinHash = empHash.pinHash,
                    pinSalt = empHash.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = ownerDevId,
                    businessId = bizId,
                    deviceName = "Owner Tablet",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = "inst-$ownerDevId",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = empDevId,
                    businessId = bizId,
                    deviceName = "Kasir Phone",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = "inst-$empDevId",
                    centralDeviceId = null,
                    isPrimary = 0,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = ownerDevId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = empSessId,
                    businessId = bizId,
                    userId = empId,
                    deviceId = empDevId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
        }

        val custId = "cust-${UUID.randomUUID()}"
        val ordId = "ord-${UUID.randomUUID()}"
        val ordNum = "ORD-202612-000101"
        val accId = "acc-${UUID.randomUUID()}"
        val pmId = "pm-${UUID.randomUUID()}"
        val stlId = "stl-${UUID.randomUUID()}"
        val confirmedPayId = "pay-ok-${UUID.randomUUID()}"
        val pendingPayId = "pay-wait-${UUID.randomUUID()}"
        val otherBizId = "biz-other-${UUID.randomUUID()}"
        val otherOrdId = "ord-other-${UUID.randomUUID()}"

        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-00001', 'Budi Awal', 'budi awal', '081999111', '081999111', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PARTIAL', 50000, 5000, 2000, 47000, NULL, NULL, NULL, 'Catatan awal', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(ordId, bizId, custId, ordNum, "idem-$ordId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Kas Utama', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(accId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Tunai Kasir', 'CASH', 0, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(pmId, bizId, accId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, 'STL-000001', ?, ?, 'OPEN', ?, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(stlId, bizId, "idem-$stlId", validSha, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, 'PAY-OK-001', ?, ?, ?, ?, ?, ?, 'Budi Awal', 'CUSTOMER', 50000, 3000, 47000, 'PENDING', 'REF-1', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(confirmedPayId, bizId, "idem-$confirmedPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, 47000, 'IN', 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>("ft-$confirmedPayId", bizId, confirmedPayId, "idem-ft-$confirmedPayId", now)
        )
        sqlite.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', 47000, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>("at-$confirmedPayId", bizId, "ft-$confirmedPayId", accId, now)
        )
        sqlite.execSQL(
            """
            UPDATE payments
            SET payment_status = 'CONFIRMED', confirmed_by_user_id = ?, confirmed_at = ?
            WHERE id = ?
            """.trimIndent(),
            arrayOf<Any?>(ownerId, now, confirmedPayId)
        )
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, 'PAY-WAIT-001', ?, ?, ?, ?, ?, ?, 'Budi Awal', 'CUSTOMER', 20000, 0, 20000, 'PENDING', 'REF-2', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(pendingPayId, bizId, "idem-$pendingPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )

        val sessionStore = ProcessAuthSessionStore()
        val allocator = DocumentNumberSequenceAllocator(db)
        val docRepo = ReceiptDocumentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.Unconfined,
            utcTimeProvider = { clock.get() }
        )
        val templateRepo = ReceiptTemplateRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            ioDispatcher = Dispatchers.Unconfined,
            utcTimeProvider = { clock.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        val ownerUser = User(
            id = ownerId,
            businessId = bizId,
            displayName = "Ibu Zamira",
            phone = "08123456789",
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = now,
            lastLoginAt = now,
            mustChangePin = false
        )
        val employeeUser = User(
            id = empId,
            businessId = bizId,
            displayName = "Kasir Sari",
            phone = "0812000111",
            role = UserRole.EMPLOYEE,
            status = UserStatus.ACTIVE,
            createdAt = now,
            lastLoginAt = now,
            mustChangePin = false
        )

        return ReceiptTestFixture(
            dbName = dbName,
            db = db,
            sessionStore = sessionStore,
            docRepo = docRepo,
            templateRepo = templateRepo,
            clock = clock,
            businessId = bizId,
            ownerUser = ownerUser,
            ownerSessionId = ownerSessId,
            ownerDeviceId = ownerDevId,
            employeeUser = employeeUser,
            employeeSessionId = empSessId,
            employeeDeviceId = empDevId,
            orderId = ordId,
            orderNumber = ordNum,
            confirmedPaymentId = confirmedPayId,
            pendingPaymentId = pendingPayId,
            otherBusinessId = otherBizId,
            otherOrderId = otherOrdId
        )
    }

    private suspend fun grantEmployeePermission(fixture: ReceiptTestFixture, code: PermissionCode) {
        val now = fixture.clock.get()
        val existing = fixture.db.userPermissionDao().getPermissionSync(
            fixture.businessId,
            fixture.employeeUser.id,
            code.name
        )
        if (existing == null) {
            fixture.db.userPermissionDao().insertSync(
                UserPermissionEntity(
                    id = "perm-${UUID.randomUUID()}",
                    businessId = fixture.businessId,
                    userId = fixture.employeeUser.id,
                    permissionCode = code.name,
                    isAllowed = 1,
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            fixture.db.userPermissionDao().updatePermissionStatusSync(
                businessId = fixture.businessId,
                userId = fixture.employeeUser.id,
                permissionCode = code.name,
                isAllowed = 1,
                updatedAt = now
            )
        }
    }

    @Test
    fun `owner issues order and payment receipts reads history and keeps historical snapshot immutable`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginOwner()
            val vm = ReceiptViewModel(receiptDocumentRepository = fixture.docRepo)
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.orderId)
            advanceUntilIdle()

            assertEquals(ReceiptHistoryUiState.Empty, vm.uiState.value.orderReceiptHistoryState)

            // 1. Issue ORDER_RECEIPT
            vm.issueOrderReceipt(fixture.orderId)
            advanceUntilIdle()

            val orderDoc = vm.uiState.value.previewDocument
            assertNotNull(orderDoc)
            assertEquals(ReceiptDocumentType.ORDER_RECEIPT, orderDoc!!.documentType)
            assertTrue(vm.uiState.value.isPreviewVisible)
            assertFalse(vm.uiState.value.isHistoricalPreview)
            assertEquals("Zamira Awal", orderDoc.parsedSnapshot.businessName)
            assertEquals("Budi Awal", orderDoc.parsedSnapshot.customerName)
            assertEquals(50_000L, orderDoc.parsedSnapshot.subtotalAmount)
            assertEquals(5_000L, orderDoc.parsedSnapshot.discountAmount)
            assertEquals(2_000L, orderDoc.parsedSnapshot.additionalFeeAmount)
            assertEquals(47_000L, orderDoc.parsedSnapshot.grandTotalAmount)
            val originalOrderDocId = orderDoc.id

            // 2. Issue PAYMENT_RECEIPT for CONFIRMED payment
            vm.dismissPreview()
            vm.issuePaymentReceipt(fixture.confirmedPaymentId)
            advanceUntilIdle()

            val payDoc = vm.uiState.value.previewDocument
            assertNotNull(payDoc)
            assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, payDoc!!.documentType)
            assertEquals(50_000L, payDoc.parsedSnapshot.receivedAmount)
            assertEquals(3_000L, payDoc.parsedSnapshot.changeAmount)
            assertEquals(47_000L, payDoc.parsedSnapshot.netReceivedAmount)
            assertEquals("Tunai Kasir", payDoc.parsedSnapshot.paymentMethodName)

            // 3. Mutate live business name, customer name, and publish new active template version
            val sqlite = fixture.db.openHelper.writableDatabase
            sqlite.execSQL("UPDATE businesses SET business_name = 'Zamira Baru' WHERE id = ?", arrayOf<Any?>(fixture.businessId))
            sqlite.execSQL("UPDATE customers SET name = 'Budi Berubah' WHERE business_id = ?", arrayOf<Any?>(fixture.businessId))
            val templates = fixture.templateRepo.listTemplates(fixture.businessId, ReceiptDocumentType.ORDER_RECEIPT)
                as ReceiptTemplateListResult.Success
            val orderTemplateId = templates.templates.first().template.id
            fixture.clock.addAndGet(5_000L)
            val newCfgJson = """
                {"schema_version":1,"paper_width_mm":80,"layout":{"show_business_name":true,"show_business_address":false,"show_business_phone":false,"show_customer_name":true,"show_customer_phone":false,"show_cashier_name":true,"show_item_details":false,"show_price_breakdown":true,"show_payment_summary":true,"show_payment_method":true,"show_notes":false},"header_text":"HEADER BARU","footer_text":"FOOTER BARU"}
            """.trimIndent()
            val pub = fixture.templateRepo.publishNewVersion(fixture.businessId, orderTemplateId, newCfgJson)
            assertTrue(pub is ReceiptTemplateMutationResult.Success)

            // 4. Open historical ORDER_RECEIPT — snapshot must stay immutable!
            vm.dismissPreview()
            vm.openHistoricalReceiptForPreview(originalOrderDocId)
            advanceUntilIdle()

            val reprinted = vm.uiState.value.previewDocument!!
            assertTrue(vm.uiState.value.isHistoricalPreview)
            assertEquals("Zamira Awal", reprinted.parsedSnapshot.businessName)
            assertEquals("Budi Awal", reprinted.parsedSnapshot.customerName)
            assertEquals("NOTA PESANAN", reprinted.parsedSnapshot.templateConfig.headerText)
            assertEquals(1L, reprinted.parsedSnapshot.templateVersionNumber)
            assertEquals(58, reprinted.parsedSnapshot.templateConfig.paperWidth.widthMm)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `employee permissions enforced for order receipt payment receipt first issue only and history blocked`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginEmployee()
            val vm = ReceiptViewModel(receiptDocumentRepository = fixture.docRepo)
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.orderId)
            advanceUntilIdle()

            // Without ORDER_CREATE -> denied
            vm.issueOrderReceipt(fixture.orderId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isIssuePermissionDenied)
            assertNull(vm.uiState.value.previewDocument)

            // Grant ORDER_CREATE -> allowed
            grantEmployeePermission(fixture, PermissionCode.ORDER_CREATE)
            vm.issueOrderReceipt(fixture.orderId)
            advanceUntilIdle()
            val orderDoc = vm.uiState.value.previewDocument
            assertNotNull(orderDoc)
            assertFalse(vm.uiState.value.isIssuePermissionDenied)

            // Without PAYMENT_RECEIVE -> denied
            vm.dismissPreview()
            vm.issuePaymentReceipt(fixture.confirmedPaymentId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isIssuePermissionDenied)

            // Grant PAYMENT_RECEIVE -> FIRST payment receipt allowed
            grantEmployeePermission(fixture, PermissionCode.PAYMENT_RECEIVE)
            vm.issuePaymentReceipt(fixture.confirmedPaymentId)
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.previewDocument)
            assertFalse(vm.uiState.value.isIssuePermissionDenied)

            // Second payment receipt by employee -> denied by repository!
            vm.dismissPreview()
            vm.issuePaymentReceipt(fixture.confirmedPaymentId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isIssuePermissionDenied)
            assertNull(vm.uiState.value.previewDocument)

            // Grant REPORT_VIEW too -> employee STILL blocked from history & reprint!
            grantEmployeePermission(fixture, PermissionCode.REPORT_VIEW)
            vm.loadOrderReceiptHistory(fixture.orderId)
            vm.loadPaymentReceiptHistory(fixture.confirmedPaymentId)
            vm.openHistoricalReceiptForPreview(orderDoc!!.id)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.orderReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied)
            assertTrue(vm.uiState.value.paymentReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied)
            assertTrue(vm.uiState.value.isPreviewPermissionDenied)
            assertNull(vm.uiState.value.previewDocument)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `pending payment rejected both via repo and when target known in viewmodel`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginOwner()
            val vm = ReceiptViewModel(receiptDocumentRepository = fixture.docRepo)
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.orderId)
            advanceUntilIdle()

            // Direct repository attempt for PENDING payment
            vm.issuePaymentReceipt(fixture.pendingPaymentId)
            advanceUntilIdle()
            assertNull(vm.uiState.value.previewDocument)
            assertNotNull(vm.uiState.value.issueErrorMessage)
            assertTrue(vm.uiState.value.issueErrorMessage!!.contains("CONFIRMED"))

            // With known PENDING target in state
            vm.dismissIssueFeedback()
            vm.syncSessionAndOrderContext(
                activeUser = fixture.ownerUser,
                orderId = fixture.orderId,
                createdPaymentsForOrder = listOf(
                    CreatedOrderPaymentRef(
                        orderId = fixture.orderId,
                        paymentId = fixture.pendingPaymentId,
                        paymentNumber = "PAY-WAIT-001",
                        paymentStatus = PaymentRecordStatus.PENDING,
                        netReceivedAmount = 20_000L
                    )
                )
            )
            vm.issuePaymentReceipt(fixture.pendingPaymentId)
            advanceUntilIdle()
            assertNull(vm.uiState.value.previewDocument)
            assertTrue(vm.uiState.value.pendingPaymentTargets.size == 1)
            assertTrue(vm.uiState.value.confirmedPaymentTargets.isEmpty())
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `tenant mismatch unauthenticated invalid session and reset clear receipt state cleanly`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginOwner()
            val vm = ReceiptViewModel(receiptDocumentRepository = fixture.docRepo)
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.orderId)
            advanceUntilIdle()

            vm.issueOrderReceipt(fixture.orderId)
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.previewDocument)

            // Logout / session change clears everything
            fixture.sessionStore.clear()
            vm.resetForSessionChange()
            assertNull(vm.uiState.value.previewDocument)
            assertFalse(vm.uiState.value.isPreviewVisible)
            assertEquals("", vm.uiState.value.activeBusinessId)
            assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.orderReceiptHistoryState)

            // Unauthenticated call returns explicit error
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.orderId)
            advanceUntilIdle()
            vm.issueOrderReceipt(fixture.orderId)
            advanceUntilIdle()
            assertNull(vm.uiState.value.previewDocument)
            assertNotNull(vm.uiState.value.issueErrorMessage)

            // Tenant mismatch
            fixture.loginOwner()
            val mismatchedOwner = fixture.ownerUser.copy(businessId = fixture.otherBusinessId)
            vm.syncSessionAndOrderContext(mismatchedOwner, fixture.otherOrderId)
            advanceUntilIdle()
            vm.issueOrderReceipt(fixture.otherOrderId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isIssuePermissionDenied)
            assertNull(vm.uiState.value.previewDocument)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `double tap guard prevents duplicate issuance while in flight`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val fakeRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(
                businessId: String,
                orderId: String,
                templateId: String?,
                fileAttachmentId: String?
            ): IssueReceiptResult {
                calls.incrementAndGet()
                gate.await()
                return IssueReceiptResult.SourceNotFound
            }

            override suspend fun issuePaymentReceipt(
                businessId: String,
                paymentId: String,
                templateId: String?,
                fileAttachmentId: String?
            ): IssueReceiptResult = IssueReceiptResult.PaymentNotConfirmed

            override suspend fun getReceiptForReprint(
                businessId: String,
                documentId: String
            ): ReceiptDocumentReadResult = ReceiptDocumentReadResult.NotFound

            override suspend fun listOrderReceipts(
                businessId: String,
                orderId: String
            ): ReceiptDocumentListResult = ReceiptDocumentListResult.Success(emptyList())

            override suspend fun listPaymentReceipts(
                businessId: String,
                paymentId: String
            ): ReceiptDocumentListResult = ReceiptDocumentListResult.Success(emptyList())
        }
        val vm = ReceiptViewModel(receiptDocumentRepository = fakeRepo)
        val owner = User(
            id = "u1",
            businessId = "b1",
            displayName = "Owner",
            phone = null,
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = 1L,
            lastLoginAt = 1L,
            mustChangePin = false
        )
        vm.syncSessionAndOrderContext(owner, "o1")
        advanceUntilIdle()

        vm.issueOrderReceipt("o1")
        vm.issueOrderReceipt("o1")
        vm.issueOrderReceipt("o1")
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, calls.get())
        assertFalse(vm.uiState.value.isIssuingOrderReceipt)
        assertNotNull(vm.uiState.value.issueErrorMessage)
    }

    @Test
    fun `output failure and unavailable adapter never alter persisted receipt document`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginOwner()
            val failingOutput = object : ReceiptOutputHandler {
                override suspend fun dispatch(
                    channel: ReceiptOutputChannel,
                    document: com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
                ): ReceiptOutputResult = when (channel) {
                    ReceiptOutputChannel.PDF -> ReceiptOutputResult.Unavailable(channel, "Belum tersedia")
                    ReceiptOutputChannel.WHATSAPP_SHARE -> ReceiptOutputResult.Failed(channel, "Gagal membuka share")
                    ReceiptOutputChannel.THERMAL_PRINTER -> throw IllegalStateException("Printer offline")
                }
            }
            val vm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                receiptOutputHandler = failingOutput
            )
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.orderId)
            advanceUntilIdle()

            vm.issueOrderReceipt(fixture.orderId)
            advanceUntilIdle()
            val issuedDoc = vm.uiState.value.previewDocument!!

            // PDF unavailable
            vm.requestOutput(ReceiptOutputChannel.PDF)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.outputFeedback!!.isUnavailable)
            assertFalse(vm.uiState.value.outputFeedback!!.isError)

            // WhatsApp failed
            vm.requestOutput(ReceiptOutputChannel.WHATSAPP_SHARE)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.outputFeedback!!.isError)

            // Printer throws
            vm.requestOutput(ReceiptOutputChannel.THERMAL_PRINTER)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.outputFeedback!!.isError)

            // Document unchanged in DB
            val stored = fixture.docRepo.getReceiptForReprint(fixture.businessId, issuedDoc.id)
                as ReceiptDocumentReadResult.Found
            assertEquals(issuedDoc.documentNumber, stored.document.documentNumber)
            assertEquals(issuedDoc.documentSnapshotJson, stored.document.documentSnapshotJson)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `error states active template not found validation error and corrupt snapshot never map to empty or zero`() = runTest {
        val errorMode = AtomicInteger(0)
        val fakeRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(
                businessId: String,
                orderId: String,
                templateId: String?,
                fileAttachmentId: String?
            ): IssueReceiptResult = when (errorMode.get()) {
                0 -> IssueReceiptResult.ActiveTemplateNotFound
                1 -> IssueReceiptResult.ValidationError("Input tidak valid.")
                else -> IssueReceiptResult.DatabaseError("SQLite error code 19")
            }

            override suspend fun issuePaymentReceipt(
                businessId: String,
                paymentId: String,
                templateId: String?,
                fileAttachmentId: String?
            ): IssueReceiptResult = IssueReceiptResult.AttachmentNotActiveOrNotFound

            override suspend fun getReceiptForReprint(
                businessId: String,
                documentId: String
            ): ReceiptDocumentReadResult = ReceiptDocumentReadResult.DatabaseError("Snapshot dokumen nota 'doc-1' korup.")

            override suspend fun listOrderReceipts(
                businessId: String,
                orderId: String
            ): ReceiptDocumentListResult = ReceiptDocumentListResult.DatabaseError("Snapshot korup.")

            override suspend fun listPaymentReceipts(
                businessId: String,
                paymentId: String
            ): ReceiptDocumentListResult = ReceiptDocumentListResult.PermissionDenied
        }
        val vm = ReceiptViewModel(receiptDocumentRepository = fakeRepo)
        val owner = User(
            id = "u1",
            businessId = "b1",
            displayName = "Owner",
            phone = null,
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = 1L,
            lastLoginAt = 1L,
            mustChangePin = false
        )
        vm.syncSessionAndOrderContext(owner, "o1")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.orderReceiptHistoryState is ReceiptHistoryUiState.Error)

        errorMode.set(0)
        vm.issueOrderReceipt("o1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.issueErrorMessage!!.contains("Template"))
        assertNull(vm.uiState.value.previewDocument)

        errorMode.set(1)
        vm.issueOrderReceipt("o1")
        advanceUntilIdle()
        assertEquals("Input tidak valid.", vm.uiState.value.issueErrorMessage)

        errorMode.set(2)
        vm.issueOrderReceipt("o1")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.issueErrorMessage!!.contains("SQLite"))

        vm.openHistoricalReceiptForPreview("doc-1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isPreviewVisible)
        assertNull(vm.uiState.value.previewDocument)
        assertTrue(vm.uiState.value.previewErrorMessage!!.contains("korup"))
    }
}

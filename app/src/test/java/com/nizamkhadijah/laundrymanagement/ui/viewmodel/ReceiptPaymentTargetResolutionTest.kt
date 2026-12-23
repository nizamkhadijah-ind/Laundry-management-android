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
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptTemplateRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserPermission
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.AddPaymentToSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ApproveOrRejectOrderAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CancelSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderPaymentSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryPage
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentOrderAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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

/**
 * Targeted tests for M5-UI-03C-FIX-01:
 * Verifies order-scoped confirmed payment target resolution via `PaymentRepository.listPaymentsForOrder`
 * without scanning the entire business payment history.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiptPaymentTargetResolutionTest {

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

    private data class Fixture(
        val dbName: String,
        val db: AppDatabase,
        val sessionStore: ProcessAuthSessionStore,
        val paymentRepo: PaymentRepositoryImpl,
        val docRepo: ReceiptDocumentRepositoryImpl,
        val templateRepo: ReceiptTemplateRepositoryImpl,
        val permissionRepo: UserPermissionRepositoryImpl,
        val clock: AtomicLong,
        val businessId: String,
        val ownerUser: User,
        val ownerSessionId: String,
        val ownerDeviceId: String,
        val employeeUser: User,
        val employeeSessionId: String,
        val employeeDeviceId: String,
        val otherBusinessId: String,
        val otherOrderId: String,
        val customerId: String,
        val targetOrderId: String,
        val secondOrderId: String,
        val accountId: String,
        val methodId: String,
        val settlementId: String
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

        fun closeAndDelete(ctx: Context) {
            db.close()
            val dbFile = ctx.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            File("${dbFile.absolutePath}-journal").delete()
        }
    }

    private suspend fun createFixture(): Fixture {
        val dbName = "m5_ui_03c_fix01_${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        val clock = AtomicLong(1_760_900_000_000L)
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

        val otherBizId = "biz-other-${UUID.randomUUID()}"
        val otherOwnerId = "owner-other-${UUID.randomUUID()}"
        val otherCustId = "cust-other-${UUID.randomUUID()}"
        val otherOrdId = "ord-other-${UUID.randomUUID()}"

        val custId = "cust-${UUID.randomUUID()}"
        val targetOrderId = "ord-target-${UUID.randomUUID()}"
        val secondOrderId = "ord-second-${UUID.randomUUID()}"
        val accId = "acc-${UUID.randomUUID()}"
        val pmId = "pm-${UUID.randomUUID()}"
        val stlId = "stl-${UUID.randomUUID()}"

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

        val sqlite = db.openHelper.writableDatabase
        // Other tenant business & order for cross-tenant checks
        sqlite.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, 'Laundry Lain', 'Owner Lain', '0819000000', 'Jl. Lain', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(otherBizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner Lain', '0819000000', ?, ?, 'OWNER', 'ACTIVE', ?, ?, 0)
            """.trimIndent(),
            arrayOf<Any?>(otherOwnerId, otherBizId, empHash.pinHash, empHash.pinSalt, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-90001', 'Pelanggan Lain', 'pelanggan lain', '0819111222', '0819111222', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(otherCustId, otherBizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, 'ORD-OTHER-001', ?, ?, 'RECEIVED', 'UNPAID', 30000, 0, 0, 30000, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(otherOrdId, otherBizId, otherCustId, "idem-$otherOrdId", validSha, otherOwnerId, now, now)
        )

        // Primary tenant entities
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
            ) VALUES (?, ?, ?, 'ORD-TARGET-001', ?, ?, ?, 'PARTIAL', 100000, 10000, 5000, 95000, NULL, NULL, NULL, 'Catatan target', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(targetOrderId, bizId, custId, "idem-$targetOrderId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, 'ORD-SECOND-002', ?, ?, ?, 'PARTIAL', 5000000, 0, 0, 5000000, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(secondOrderId, bizId, custId, "idem-$secondOrderId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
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

        val sessionStore = ProcessAuthSessionStore()
        val allocator = DocumentNumberSequenceAllocator(db)
        val paymentRepo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.Unconfined,
            utcTimeProvider = { clock.get() }
        )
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
        val permissionRepo = UserPermissionRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.Unconfined,
            utcTimeProvider = { clock.get() }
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

        return Fixture(
            dbName = dbName,
            db = db,
            sessionStore = sessionStore,
            paymentRepo = paymentRepo,
            docRepo = docRepo,
            templateRepo = templateRepo,
            permissionRepo = permissionRepo,
            clock = clock,
            businessId = bizId,
            ownerUser = ownerUser,
            ownerSessionId = ownerSessId,
            ownerDeviceId = ownerDevId,
            employeeUser = employeeUser,
            employeeSessionId = empSessId,
            employeeDeviceId = empDevId,
            otherBusinessId = otherBizId,
            otherOrderId = otherOrdId,
            customerId = custId,
            targetOrderId = targetOrderId,
            secondOrderId = secondOrderId,
            accountId = accId,
            methodId = pmId,
            settlementId = stlId
        )
    }

    private fun seedPaymentWithAllocations(
        fixture: Fixture,
        paymentId: String,
        paymentNumber: String,
        status: PaymentRecordStatus,
        amount: Long,
        receivedAt: Long,
        allocations: List<Pair<String, Long>>
    ) {
        val sqlite = fixture.db.openHelper.writableDatabase
        val ownerId = fixture.ownerUser.id
        val isPendingAllocation = status == PaymentRecordStatus.PENDING || status == PaymentRecordStatus.REJECTED
        val payerType = if (isPendingAllocation) "THIRD_PARTY" else "CUSTOMER"
        val payerCustomerId: String? = if (isPendingAllocation) null else fixture.customerId
        val payerName = if (isPendingAllocation) "Pembayar Pihak Ketiga" else "Budi Awal"
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(
                paymentId,
                fixture.businessId,
                paymentNumber,
                "idem-$paymentId",
                validSha,
                fixture.settlementId,
                payerCustomerId,
                fixture.methodId,
                fixture.accountId,
                payerName,
                payerType,
                amount,
                amount,
                ownerId,
                receivedAt
            )
        )

        val ftId = "ft-$paymentId"
        val atId = "at-$paymentId"
        sqlite.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, ?, 'IN', 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(ftId, fixture.businessId, paymentId, amount, "idem-$ftId", receivedAt)
        )
        sqlite.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', ?, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(atId, fixture.businessId, ftId, fixture.accountId, amount, receivedAt)
        )
        if (status == PaymentRecordStatus.CONFIRMED || status == PaymentRecordStatus.REVERSED) {
            sqlite.execSQL(
                """
                UPDATE payments
                SET payment_status = 'CONFIRMED', confirmed_by_user_id = ?, confirmed_at = ?
                WHERE id = ?
                """.trimIndent(),
                arrayOf<Any?>(ownerId, receivedAt, paymentId)
            )
        }

        val allocStatus = when (status) {
            PaymentRecordStatus.CONFIRMED, PaymentRecordStatus.REVERSED -> "CONFIRMED"
            PaymentRecordStatus.PENDING, PaymentRecordStatus.REJECTED -> "PENDING"
        }
        val approvalRequired = if (allocStatus == "PENDING") 1 else 0
        allocations.forEachIndexed { idx, (ordId, allocAmt) ->
            sqlite.execSQL(
                """
                INSERT INTO payment_order_allocations (
                    id, business_id, payment_id, order_id, allocated_amount,
                    allocation_status, approval_required, requested_by_user_id,
                    approved_by_user_id, approved_at, approval_reason, reversal_reason, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    "alloc-$paymentId-$idx",
                    fixture.businessId,
                    paymentId,
                    ordId,
                    allocAmt,
                    allocStatus,
                    approvalRequired,
                    ownerId,
                    receivedAt
                )
            )
        }

        if (status == PaymentRecordStatus.REJECTED) {
            sqlite.execSQL(
                "UPDATE payments SET payment_status = 'REJECTED' WHERE id = ?",
                arrayOf<Any?>(paymentId)
            )
        } else if (status == PaymentRecordStatus.REVERSED) {
            sqlite.execSQL(
                "UPDATE financial_transactions SET status = 'REVERSED' WHERE business_id = ? AND payment_id = ?",
                arrayOf<Any?>(fixture.businessId, paymentId)
            )
            sqlite.execSQL(
                """
                UPDATE payment_order_allocations
                SET allocation_status = 'REVERSED', reversal_reason = 'Koreksi uji'
                WHERE business_id = ? AND payment_id = ?
                """.trimIndent(),
                arrayOf<Any?>(fixture.businessId, paymentId)
            )
            sqlite.execSQL(
                "UPDATE payments SET payment_status = 'REVERSED' WHERE id = ?",
                arrayOf<Any?>(paymentId)
            )
        }
    }

    private suspend fun grantEmployeePermission(fixture: Fixture, code: PermissionCode) {
        val now = fixture.clock.get()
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
    }

    @Test
    fun `old confirmed payment beyond 200 recent history rows is still found and snapshot stays immutable`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginOwner()
            val baseTime = fixture.clock.get()

            // Seed target order's OLD confirmed payment (oldest timestamp)
            val oldPaymentId = "pay-old-target"
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = oldPaymentId,
                paymentNumber = "PAY-OLD-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 50_000L,
                receivedAt = baseTime,
                allocations = listOf(fixture.targetOrderId to 50_000L)
            )

            // Seed 205 NEWER confirmed payments for secondOrderId to push oldPaymentId outside top 200
            fixture.db.runInTransaction {
                for (i in 1..205) {
                    seedPaymentWithAllocations(
                        fixture = fixture,
                        paymentId = "pay-newer-$i",
                        paymentNumber = "PAY-NEW-${i.toString().padStart(3, '0')}",
                        status = PaymentRecordStatus.CONFIRMED,
                        amount = 10_000L,
                        receivedAt = baseTime + (i * 1_000L),
                        allocations = listOf(fixture.secondOrderId to 10_000L)
                    )
                }
            }

            // Confirm baseline bug condition: top-200 business history does NOT contain oldPaymentId
            val historyPage = fixture.paymentRepo.getPaymentHistory(
                PaymentHistoryQuery(
                    businessId = fixture.businessId,
                    statusFilter = PaymentRecordStatus.CONFIRMED,
                    limit = PaymentHistoryQuery.MAX_HISTORY_PAGE_SIZE,
                    offset = 0
                )
            ) as PaymentReadResult.Success
            assertEquals(200, historyPage.data.items.size)
            assertFalse(historyPage.data.items.any { it.id == oldPaymentId })

            // Verify targeted repository query finds oldPaymentId and ignores secondOrderId's 205 payments
            val targeted = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            ) as PaymentReadResult.Success
            assertEquals(listOf(oldPaymentId), targeted.data.map { it.id })

            // Verify ReceiptViewModel loads oldPaymentId as confirmed target
            val vm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo
            )
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.targetOrderId)
            advanceUntilIdle()

            assertNull(vm.uiState.value.paymentTargetsError)
            assertFalse(vm.uiState.value.isLoadingPaymentTargets)
            assertEquals(listOf(oldPaymentId), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

            // Verify ORDER_RECEIPT issuance still works without regression
            vm.issueOrderReceipt(fixture.targetOrderId)
            advanceUntilIdle()
            val orderDoc = vm.uiState.value.previewDocument
            assertNotNull(orderDoc)
            assertEquals(ReceiptDocumentType.ORDER_RECEIPT, orderDoc!!.documentType)
            assertEquals(95_000L, orderDoc.parsedSnapshot.grandTotalAmount)

            // Verify PAYMENT_RECEIPT issuance for oldPaymentId uses immutable G6 snapshot
            vm.dismissPreview()
            vm.issuePaymentReceipt(oldPaymentId)
            advanceUntilIdle()
            val payDoc = vm.uiState.value.previewDocument
            assertNotNull(payDoc)
            assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, payDoc!!.documentType)
            assertEquals("Zamira Awal", payDoc.parsedSnapshot.businessName)
            assertEquals("Budi Awal", payDoc.parsedSnapshot.customerName)
            assertEquals(50_000L, payDoc.parsedSnapshot.netReceivedAmount)

            // Mutate live business/customer/template
            val sqlite = fixture.db.openHelper.writableDatabase
            sqlite.execSQL("UPDATE businesses SET business_name = 'Zamira Baru' WHERE id = ?", arrayOf<Any?>(fixture.businessId))
            sqlite.execSQL("UPDATE customers SET name = 'Budi Berubah' WHERE business_id = ?", arrayOf<Any?>(fixture.businessId))
            val templates = fixture.templateRepo.listTemplates(fixture.businessId, ReceiptDocumentType.PAYMENT_RECEIPT)
                as ReceiptTemplateListResult.Success
            val payTplId = templates.templates.first().template.id
            fixture.clock.addAndGet(5_000L)
            val newCfgJson = """
                {"schema_version":1,"paper_width_mm":80,"layout":{"show_business_name":true,"show_business_address":false,"show_business_phone":false,"show_customer_name":true,"show_customer_phone":false,"show_cashier_name":true,"show_item_details":false,"show_price_breakdown":true,"show_payment_summary":true,"show_payment_method":true,"show_notes":false},"header_text":"HEADER BARU","footer_text":"FOOTER BARU"}
            """.trimIndent()
            val pub = fixture.templateRepo.publishNewVersion(fixture.businessId, payTplId, newCfgJson)
            assertTrue(pub is ReceiptTemplateMutationResult.Success)

            // Historical G6 snapshot must remain immutable
            vm.dismissPreview()
            vm.openHistoricalReceiptForPreview(payDoc.id)
            advanceUntilIdle()
            val reprinted = vm.uiState.value.previewDocument!!
            assertTrue(vm.uiState.value.isHistoricalPreview)
            assertEquals("Zamira Awal", reprinted.parsedSnapshot.businessName)
            assertEquals("Budi Awal", reprinted.parsedSnapshot.customerName)
            assertEquals(1L, reprinted.parsedSnapshot.templateVersionNumber)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `filters out pending rejected reversed and other order payments without duplicating multi allocation payment`() = runTest {
        val fixture = createFixture()
        try {
            fixture.loginOwner()
            val t = fixture.clock.get()

            // One CONFIRMED payment allocated to BOTH targetOrderId and secondOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-confirmed-multi",
                paymentNumber = "PAY-CONF-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 60_000L,
                receivedAt = t + 1_000L,
                allocations = listOf(
                    fixture.targetOrderId to 40_000L,
                    fixture.secondOrderId to 20_000L
                )
            )
            // PENDING payment allocated to targetOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-pending",
                paymentNumber = "PAY-PEND-001",
                status = PaymentRecordStatus.PENDING,
                amount = 15_000L,
                receivedAt = t + 2_000L,
                allocations = listOf(fixture.targetOrderId to 15_000L)
            )
            // REJECTED payment allocated to targetOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-rejected",
                paymentNumber = "PAY-REJ-001",
                status = PaymentRecordStatus.REJECTED,
                amount = 12_000L,
                receivedAt = t + 3_000L,
                allocations = listOf(fixture.targetOrderId to 12_000L)
            )
            // REVERSED payment allocated to targetOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-reversed",
                paymentNumber = "PAY-REV-001",
                status = PaymentRecordStatus.REVERSED,
                amount = 18_000L,
                receivedAt = t + 4_000L,
                allocations = listOf(fixture.targetOrderId to 18_000L)
            )
            // CONFIRMED payment ONLY for secondOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-other-order",
                paymentNumber = "PAY-OTH-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 30_000L,
                receivedAt = t + 5_000L,
                allocations = listOf(fixture.secondOrderId to 30_000L)
            )

            // Unfiltered list returns all 4 payments tied to targetOrderId, excluding pay-other-order
            val allForTarget = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = null
            ) as PaymentReadResult.Success
            assertEquals(
                setOf("pay-confirmed-multi", "pay-pending", "pay-rejected", "pay-reversed"),
                allForTarget.data.map { it.id }.toSet()
            )

            // CONFIRMED filter returns ONLY pay-confirmed-multi (once!)
            val confirmedOnly = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            ) as PaymentReadResult.Success
            assertEquals(listOf("pay-confirmed-multi"), confirmedOnly.data.map { it.id })
            assertEquals(2, confirmedOnly.data.single().orderAllocations.size)

            // ReceiptViewModel shows only pay-confirmed-multi and rejects PENDING receipt issuance
            val vm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo
            )
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertEquals(listOf("pay-confirmed-multi"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

            vm.issuePaymentReceipt("pay-pending")
            advanceUntilIdle()
            assertNull(vm.uiState.value.previewDocument)
            assertNotNull(vm.uiState.value.issueErrorMessage)
            assertTrue(vm.uiState.value.issueErrorMessage!!.contains("CONFIRMED"))
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `viewmodel deduplicates duplicate payment entries and never calls getPaymentHistory`() = runTest {
        val historyCalls = AtomicInteger(0)
        val targetedCalls = AtomicInteger(0)
        val duplicateDetail = PaymentComponentDetail(
            id = "pay-dup-1",
            businessId = "b1",
            paymentNumber = "PAY-DUP-001",
            idempotencyKey = "idem-1",
            payloadHash = validSha,
            settlementId = "stl-1",
            payerCustomerId = "c1",
            paymentMethodId = "pm-1",
            paymentMethodLabel = "Tunai",
            financialAccountId = "acc-1",
            payerName = "Budi",
            payerType = PaymentPayerType.CUSTOMER,
            receivedAmount = 25_000L,
            changeAmount = 0L,
            netReceivedAmount = 25_000L,
            paymentStatus = PaymentRecordStatus.CONFIRMED,
            referenceNumber = null,
            confirmedByUserId = "u1",
            confirmedAt = 100L,
            receivedByUserId = "u1",
            receivedAt = 100L,
            notes = null,
            orderAllocations = listOf(
                PaymentOrderAllocationModel(
                    id = "a1",
                    businessId = "b1",
                    paymentId = "pay-dup-1",
                    orderId = "o1",
                    allocatedAmount = 15_000L,
                    allocationStatus = OrderAllocationStatus.CONFIRMED,
                    approvalRequired = false,
                    requestedByUserId = "u1",
                    approvedByUserId = null,
                    approvedAt = null,
                    approvalReason = null,
                    reversalReason = null,
                    createdAt = 100L
                ),
                PaymentOrderAllocationModel(
                    id = "a2",
                    businessId = "b1",
                    paymentId = "pay-dup-1",
                    orderId = "o1",
                    allocatedAmount = 10_000L,
                    allocationStatus = OrderAllocationStatus.CONFIRMED,
                    approvalRequired = false,
                    requestedByUserId = "u1",
                    approvedByUserId = null,
                    approvedAt = null,
                    approvalReason = null,
                    reversalReason = null,
                    createdAt = 101L
                )
            ),
            depositAllocations = emptyList(),
            creditAllocations = emptyList(),
            financialTransaction = null,
            accountTransaction = null
        )
        val fakePayRepo = object : PaymentRepository {
            override suspend fun getPaymentHistory(query: PaymentHistoryQuery): PaymentReadResult<PaymentHistoryPage> {
                historyCalls.incrementAndGet()
                error("getPaymentHistory must not be called by loadOwnerConfirmedPaymentTargets")
            }

            override suspend fun listPaymentsForOrder(
                orderId: String,
                requestedBusinessId: String?,
                statusFilter: PaymentRecordStatus?
            ): PaymentReadResult<List<PaymentComponentDetail>> {
                targetedCalls.incrementAndGet()
                assertEquals("o1", orderId)
                assertEquals("b1", requestedBusinessId)
                assertEquals(PaymentRecordStatus.CONFIRMED, statusFilter)
                return PaymentReadResult.Success(listOf(duplicateDetail, duplicateDetail))
            }

            override fun observeActivePaymentMethods(requestedBusinessId: String?): Flow<PaymentReadResult<List<PaymentMethodSummary>>> = emptyFlow()
            override suspend fun listActivePaymentMethods(requestedBusinessId: String?): PaymentReadResult<List<PaymentMethodSummary>> = error("Unused")
            override fun observeActivePaymentAccounts(requestedBusinessId: String?): Flow<PaymentReadResult<List<FinancialAccountSummary>>> = emptyFlow()
            override suspend fun listActivePaymentAccounts(requestedBusinessId: String?): PaymentReadResult<List<FinancialAccountSummary>> = error("Unused")
            override suspend fun listFinancialAccountsWithBalances(requestedBusinessId: String?): PaymentReadResult<List<FinancialAccountBalance>> = error("Unused")
            override suspend fun getOrderPaymentSummary(orderId: String, requestedBusinessId: String?): PaymentReadResult<OrderPaymentSummary> = error("Unused")
            override suspend fun createSettlementWithPayments(request: CreateSettlementWithPaymentsRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
            override suspend fun addPaymentToSettlement(request: AddPaymentToSettlementRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
            override suspend fun confirmNonCashPayment(request: ConfirmNonCashPaymentRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
            override suspend fun rejectPendingPayment(request: RejectPendingPaymentRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
            override suspend fun cancelSettlement(request: CancelSettlementRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
            override suspend fun approveOrRejectOrderAllocation(request: ApproveOrRejectOrderAllocationRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
            override suspend fun getSettlementDetail(settlementId: String, requestedBusinessId: String?): PaymentReadResult<PaymentSettlementDetail> = error("Unused")
        }
        val fakeDocRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.SourceNotFound
            override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PaymentNotConfirmed
            override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
                ReceiptDocumentReadResult.NotFound
            override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
            override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
        }

        val vm = ReceiptViewModel(
            receiptDocumentRepository = fakeDocRepo,
            paymentRepository = fakePayRepo
        )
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

        assertEquals(0, historyCalls.get())
        assertEquals(1, targetedCalls.get())
        assertEquals(listOf("pay-dup-1"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })
    }

    @Test
    fun `rejects business mismatch invalid session missing order and employee access without payment receive`() = runTest {
        val fixture = createFixture()
        try {
            val t = fixture.clock.get()
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-emp-conf",
                paymentNumber = "PAY-EMP-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 45_000L,
                receivedAt = t + 1_000L,
                allocations = listOf(fixture.targetOrderId to 45_000L)
            )
            // Unauthenticated session rejected
            val unauthRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(unauthRes is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                (unauthRes as PaymentReadResult.AuthorizationFailure).reason
            )

            // Employee WITHOUT PAYMENT_RECEIVE (even with REPORT_VIEW) denied targeted read
            grantEmployeePermission(fixture, PermissionCode.REPORT_VIEW)
            fixture.loginEmployee()
            val empNoPermRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(empNoPermRes is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.PERMISSION_DENIED,
                (empNoPermRes as PaymentReadResult.AuthorizationFailure).reason
            )

            val empVm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo
            )
            empVm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertTrue(empVm.uiState.value.confirmedPaymentTargets.isEmpty())
            assertFalse(empVm.uiState.value.isReceiptHistoryAvailable)
            assertEquals(ReceiptHistoryUiState.Idle, empVm.uiState.value.orderReceiptHistoryState)
            assertEquals(ReceiptHistoryUiState.Idle, empVm.uiState.value.paymentReceiptHistoryState)
            empVm.loadOrderReceiptHistory(fixture.targetOrderId)
            advanceUntilIdle()
            assertTrue(empVm.uiState.value.orderReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied)

            // Owner checks: blank orderId, business mismatch, cross-tenant orderId, ended DB session
            fixture.loginOwner()
            val blankRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = "   ",
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(blankRes is PaymentReadResult.ValidationFailure)

            val mismatchRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.otherBusinessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(mismatchRes is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.TENANT_MISMATCH,
                (mismatchRes as PaymentReadResult.AuthorizationFailure).reason
            )

            val foreignOrderRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.otherOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(foreignOrderRes is PaymentReadResult.NotFound)

            // Invalidate owner session in DB
            fixture.db.openHelper.writableDatabase.execSQL(
                "UPDATE user_sessions SET status = 'ENDED', ended_at = ? WHERE id = ?",
                arrayOf<Any?>(fixture.clock.get(), fixture.ownerSessionId)
            )
            val invalidSessionRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(invalidSessionRes is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.INVALID_SESSION,
                (invalidSessionRes as PaymentReadResult.AuthorizationFailure).reason
            )
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `employee with payment receive loads only confirmed targets for active order including old payments and keeps history owner only`() = runTest {
        val fixture = createFixture()
        try {
            val baseTime = fixture.clock.get()
            val oldTargetPayId = "pay-emp-old-target"

            // Seed old CONFIRMED payment allocated to BOTH targetOrderId and secondOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = oldTargetPayId,
                paymentNumber = "PAY-EMP-OLD-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 60_000L,
                receivedAt = baseTime,
                allocations = listOf(
                    fixture.targetOrderId to 40_000L,
                    fixture.secondOrderId to 20_000L
                )
            )
            // Seed PENDING, REJECTED, REVERSED payments for targetOrderId
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-emp-pending",
                paymentNumber = "PAY-EMP-PEND-001",
                status = PaymentRecordStatus.PENDING,
                amount = 15_000L,
                receivedAt = baseTime + 500L,
                allocations = listOf(fixture.targetOrderId to 15_000L)
            )
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-emp-rejected",
                paymentNumber = "PAY-EMP-REJ-001",
                status = PaymentRecordStatus.REJECTED,
                amount = 12_000L,
                receivedAt = baseTime + 600L,
                allocations = listOf(fixture.targetOrderId to 12_000L)
            )
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-emp-reversed",
                paymentNumber = "PAY-EMP-REV-001",
                status = PaymentRecordStatus.REVERSED,
                amount = 18_000L,
                receivedAt = baseTime + 700L,
                allocations = listOf(fixture.targetOrderId to 18_000L)
            )
            // Seed 205 newer CONFIRMED payments for secondOrderId so oldTargetPayId is beyond top 200
            fixture.db.runInTransaction {
                for (i in 1..205) {
                    seedPaymentWithAllocations(
                        fixture = fixture,
                        paymentId = "pay-emp-newer-$i",
                        paymentNumber = "PAY-EMP-NEW-${i.toString().padStart(3, '0')}",
                        status = PaymentRecordStatus.CONFIRMED,
                        amount = 5_000L,
                        receivedAt = baseTime + (i * 1_000L),
                        allocations = listOf(fixture.secondOrderId to 5_000L)
                    )
                }
            }

            // Grant PAYMENT_RECEIVE and REPORT_VIEW to employee
            grantEmployeePermission(fixture, PermissionCode.PAYMENT_RECEIVE)
            grantEmployeePermission(fixture, PermissionCode.REPORT_VIEW)
            fixture.loginEmployee()

            // Even with statusFilter = null, EMPLOYEE only receives CONFIRMED payments allocated to targetOrderId (no dupes, no other order)
            val empUnfiltered = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = null
            ) as PaymentReadResult.Success
            assertEquals(listOf(oldTargetPayId), empUnfiltered.data.map { it.id })

            // Requesting PENDING explicitly as EMPLOYEE returns empty list (never leaks PENDING)
            val empPendingReq = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.PENDING
            ) as PaymentReadResult.Success
            assertTrue(empPendingReq.data.isEmpty())

            // Foreign tenant order still rejected as NotFound
            val foreignOrderRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.otherOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(foreignOrderRes is PaymentReadResult.NotFound)

            // General business payment history remains OWNER-only even with PAYMENT_RECEIVE & REPORT_VIEW
            val historyRes = fixture.paymentRepo.getPaymentHistory(
                PaymentHistoryQuery(businessId = fixture.businessId)
            )
            assertTrue(historyRes is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                (historyRes as PaymentReadResult.AuthorizationFailure).reason
            )

            // ReceiptViewModel loads old confirmed target for EMPLOYEE without triggering receipt history calls
            val vm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo
            )
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertEquals(listOf(oldTargetPayId), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })
            assertTrue(vm.uiState.value.pendingPaymentTargets.isEmpty())
            assertNull(vm.uiState.value.selectedPaymentIdForHistory)
            assertFalse(vm.uiState.value.isReceiptHistoryAvailable)
            assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.orderReceiptHistoryState)
            assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

            // Refresh keeps targets valid and still does not load history
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertEquals(listOf(oldTargetPayId), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })
            assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.orderReceiptHistoryState)
            assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

            // First PAYMENT_RECEIPT issuance succeeds for EMPLOYEE on reopened old payment
            vm.issuePaymentReceipt(oldTargetPayId)
            advanceUntilIdle()
            val firstReceipt = vm.uiState.value.previewDocument
            assertNotNull(firstReceipt)
            assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, firstReceipt!!.documentType)
            assertFalse(vm.uiState.value.isIssuePermissionDenied)

            // Second PAYMENT_RECEIPT issuance by EMPLOYEE is still blocked by repository
            vm.dismissPreview()
            vm.issuePaymentReceipt(oldTargetPayId)
            advanceUntilIdle()
            assertNull(vm.uiState.value.previewDocument)
            assertTrue(vm.uiState.value.isIssuePermissionDenied)

            // Receipt history & reprint remain blocked for EMPLOYEE (even with REPORT_VIEW)
            vm.loadOrderReceiptHistory(fixture.targetOrderId)
            vm.loadPaymentReceiptHistory(oldTargetPayId)
            vm.openHistoricalReceiptForPreview(firstReceipt.id)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.orderReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied)
            assertTrue(vm.uiState.value.paymentReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied)
            assertTrue(vm.uiState.value.isPreviewPermissionDenied)
            assertNull(vm.uiState.value.previewDocument)

            // Revoking PAYMENT_RECEIVE mid-session blocks new reads and clears stale targets
            fixture.db.openHelper.writableDatabase.execSQL(
                "UPDATE user_permissions SET is_allowed = 0, updated_at = ? WHERE business_id = ? AND user_id = ? AND permission_code = ?",
                arrayOf<Any?>(baseTime + 9_999L, fixture.businessId, fixture.employeeUser.id, PermissionCode.PAYMENT_RECEIVE.name)
            )
            val revokedRes = fixture.paymentRepo.listPaymentsForOrder(
                orderId = fixture.targetOrderId,
                requestedBusinessId = fixture.businessId,
                statusFilter = PaymentRecordStatus.CONFIRMED
            )
            assertTrue(revokedRes is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.PERMISSION_REVOKED,
                (revokedRes as PaymentReadResult.AuthorizationFailure).reason
            )
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.paymentTargets.isEmpty())
            assertTrue(vm.uiState.value.confirmedPaymentTargets.isEmpty())
            assertNull(vm.uiState.value.selectedPaymentIdForHistory)
            assertNull(vm.uiState.value.paymentTargetsError)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `employee switching order business logout or invalid session clears stale payment targets`() = runTest {
        val fixture = createFixture()
        try {
            val baseTime = fixture.clock.get()
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-ord1-conf",
                paymentNumber = "PAY-ORD1-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 40_000L,
                receivedAt = baseTime,
                allocations = listOf(fixture.targetOrderId to 40_000L)
            )
            grantEmployeePermission(fixture, PermissionCode.PAYMENT_RECEIVE)
            fixture.loginEmployee()

            val vm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo
            )
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertEquals(listOf("pay-ord1-conf"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

            // Switch to another order with zero payments -> clears old target cleanly
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.secondOrderId)
            advanceUntilIdle()
            assertEquals(fixture.secondOrderId, vm.uiState.value.currentOrderId)
            assertTrue(vm.uiState.value.confirmedPaymentTargets.isEmpty())

            // Re-open targetOrderId -> reloads target
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertEquals(listOf("pay-ord1-conf"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

            // Switch business -> clears target and rejects cross-tenant read
            vm.syncSessionAndOrderContext(
                fixture.employeeUser.copy(businessId = fixture.otherBusinessId),
                fixture.otherOrderId
            )
            advanceUntilIdle()
            assertEquals(fixture.otherBusinessId, vm.uiState.value.activeBusinessId)
            assertTrue(vm.uiState.value.confirmedPaymentTargets.isEmpty())

            // Reload targetOrderId then invalidate DB session -> refresh clears targets
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertEquals(listOf("pay-ord1-conf"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })
            fixture.db.openHelper.writableDatabase.execSQL(
                "UPDATE user_sessions SET status = 'ENDED', ended_at = ? WHERE id = ?",
                arrayOf<Any?>(baseTime + 2_000L, fixture.employeeSessionId)
            )
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.confirmedPaymentTargets.isEmpty())

            // Logout clears all session/order state
            fixture.sessionStore.clear()
            vm.resetForSessionChange()
            assertEquals("", vm.uiState.value.activeBusinessId)
            assertNull(vm.uiState.value.currentOrderId)
            assertTrue(vm.uiState.value.paymentTargets.isEmpty())
            assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `order receipt UI permission mirrors ORDER_CREATE fail-closed and repository remains authoritative`() = runTest {
        val fixture = createFixture()
        try {
            val baseTime = fixture.clock.get()
            seedPaymentWithAllocations(
                fixture = fixture,
                paymentId = "pay-03db-conf",
                paymentNumber = "PAY-03DB-001",
                status = PaymentRecordStatus.CONFIRMED,
                amount = 35_000L,
                receivedAt = baseTime,
                allocations = listOf(fixture.targetOrderId to 35_000L)
            )

            val vm = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo,
                userPermissionRepository = fixture.permissionRepo
            )

            // 1. Active OWNER -> canIssueOrderReceipt == true
            fixture.loginOwner()
            vm.syncSessionAndOrderContext(fixture.ownerUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.canIssueOrderReceipt)

            // 2. Switching to EMPLOYEE without ORDER_CREATE clears permission immediately and stays false
            fixture.loginEmployee()
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            assertFalse(vm.uiState.value.canIssueOrderReceipt)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.canIssueOrderReceipt)

            // Repository MUST still reject order receipt issuance even if triggered directly
            vm.issueOrderReceipt(fixture.targetOrderId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isIssuePermissionDenied)
            assertNull(vm.uiState.value.previewDocument)

            // 3. EMPLOYEE with PAYMENT_RECEIVE only (no ORDER_CREATE): no regression on payment receipt issuance
            grantEmployeePermission(fixture, PermissionCode.PAYMENT_RECEIVE)
            vm.dismissIssueFeedback()
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.canIssueOrderReceipt)
            assertEquals(listOf("pay-03db-conf"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

            vm.issuePaymentReceipt("pay-03db-conf")
            advanceUntilIdle()
            val payDoc = vm.uiState.value.previewDocument
            assertNotNull(payDoc)
            assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, payDoc!!.documentType)
            assertFalse(vm.uiState.value.isIssuePermissionDenied)

            // 4. Granting ORDER_CREATE enables order receipt UI flag after refresh
            vm.dismissPreview()
            grantEmployeePermission(fixture, PermissionCode.ORDER_CREATE)
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.canIssueOrderReceipt)

            // 5. Switching to another business clears permission and fails closed
            vm.syncSessionAndOrderContext(
                fixture.employeeUser.copy(businessId = fixture.otherBusinessId),
                fixture.otherOrderId
            )
            assertFalse(vm.uiState.value.canIssueOrderReceipt)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.canIssueOrderReceipt)

            // 6. Returning to active business/employee then revoking ORDER_CREATE updates UI flag and repo rejects
            vm.syncSessionAndOrderContext(fixture.employeeUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.canIssueOrderReceipt)
            fixture.db.openHelper.writableDatabase.execSQL(
                "UPDATE user_permissions SET is_allowed = 0, updated_at = ? WHERE business_id = ? AND user_id = ? AND permission_code = ?",
                arrayOf<Any?>(baseTime + 5_000L, fixture.businessId, fixture.employeeUser.id, PermissionCode.ORDER_CREATE.name)
            )
            // Calling issueOrderReceipt before refresh hits repo PermissionDenied and refreshes UI flag to false
            vm.issueOrderReceipt(fixture.targetOrderId)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isIssuePermissionDenied)
            assertFalse(vm.uiState.value.canIssueOrderReceipt)

            // 7. Missing permission repository fails closed even for active OWNER
            val vmWithoutPermRepo = ReceiptViewModel(
                receiptDocumentRepository = fixture.docRepo,
                paymentRepository = fixture.paymentRepo,
                userPermissionRepository = null
            )
            fixture.loginOwner()
            vmWithoutPermRepo.syncSessionAndOrderContext(fixture.ownerUser, fixture.targetOrderId)
            advanceUntilIdle()
            assertFalse(vmWithoutPermRepo.uiState.value.canIssueOrderReceipt)
        } finally {
            fixture.closeAndDelete(context)
        }
    }

    @Test
    fun `stale async ORDER_CREATE permission result and errors fail closed without leaking across accounts`() = runTest {
        val gate = CompletableDeferred<PermissionCheckResult>()
        val mode = java.util.concurrent.atomic.AtomicReference("SUSPEND")
        val fakePermRepo = object : UserPermissionRepository {
            override suspend fun checkPermission(
                businessId: String,
                userId: String,
                permissionCode: PermissionCode
            ): PermissionCheckResult {
                assertEquals(PermissionCode.ORDER_CREATE, permissionCode)
                return when (mode.get()) {
                    "SUSPEND" -> gate.await()
                    "DB_ERROR" -> PermissionCheckResult.DatabaseError("sqlite error")
                    "THROW" -> throw RuntimeException("unexpected failure")
                    else -> PermissionCheckResult.Allowed(permissionCode, UserRole.EMPLOYEE)
                }
            }

            override suspend fun checkPermission(businessId: String, userId: String, rawPermissionCode: String): PermissionCheckResult = error("Unused")
            override suspend fun setPermission(businessId: String, targetUserId: String, permissionCode: PermissionCode, isAllowed: Boolean): PermissionMutationResult = error("Unused")
            override suspend fun setPermission(businessId: String, targetUserId: String, rawPermissionCode: String, isAllowed: Boolean): PermissionMutationResult = error("Unused")
            override suspend fun revokePermission(businessId: String, targetUserId: String, permissionCode: PermissionCode): PermissionMutationResult = error("Unused")
            override suspend fun revokePermission(businessId: String, targetUserId: String, rawPermissionCode: String): PermissionMutationResult = error("Unused")
            override suspend fun getPermissionsForUser(businessId: String, userId: String): PermissionListResult = error("Unused")
            override fun observePermissionsForUser(businessId: String, userId: String): Flow<List<UserPermission>> = emptyFlow()
        }
        val fakeDocRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PermissionDenied
            override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PermissionDenied
            override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
                ReceiptDocumentReadResult.NotFound
            override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
            override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
        }

        val empA = User(
            id = "emp-a",
            businessId = "biz-1",
            displayName = "Emp A",
            phone = null,
            role = UserRole.EMPLOYEE,
            status = UserStatus.ACTIVE,
            createdAt = 1L,
            lastLoginAt = 1L,
            mustChangePin = false
        )
        val empB = empA.copy(id = "emp-b", displayName = "Emp B")

        val vm = ReceiptViewModel(
            receiptDocumentRepository = fakeDocRepo,
            userPermissionRepository = fakePermRepo
        )

        // Start check for empA suspended on gate
        vm.syncSessionAndOrderContext(empA, "ord-1")
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.canIssueOrderReceipt)

        // Switch to empB whose check fails with DatabaseError
        mode.set("DB_ERROR")
        vm.syncSessionAndOrderContext(empB, "ord-1")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canIssueOrderReceipt)

        // Completing stale gate for empA with Allowed MUST NOT grant empB access
        gate.complete(PermissionCheckResult.Allowed(PermissionCode.ORDER_CREATE, UserRole.EMPLOYEE))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canIssueOrderReceipt)

        // Thrown exception also fails closed
        mode.set("THROW")
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canIssueOrderReceipt)

        // Logout clears flag after an Allowed state
        mode.set("ALLOW")
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canIssueOrderReceipt)

        vm.resetForSessionChange()
        assertFalse(vm.uiState.value.canIssueOrderReceipt)
    }
}

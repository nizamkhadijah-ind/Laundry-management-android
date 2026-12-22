package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiptAndFinanceAuthorizationTest {

    private val baseClock = 1_760_900_000_000L
    private val validSha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"

    private data class TenantFixture(
        val businessId: String,
        val ownerId: String,
        val ownerSessionId: String,
        val ownerDeviceId: String,
        val employeeId: String,
        val employeeSessionId: String,
        val employeeDeviceId: String,
        val inactiveOwnerId: String,
        val inactiveOwnerSessionId: String,
        val orderId: String,
        val settlementId: String,
        val confirmedPaymentId: String,
        val pendingPaymentId: String
    )

    private fun isolatedDbName(): String = "m5_ui_03a_fix_${UUID.randomUUID()}.db"

    private fun openDb(context: Context, name: String): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

    private fun deleteDbFiles(context: Context, name: String) {
        val dbFile = context.getDatabasePath(name)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File("${dbFile.absolutePath}-journal").delete()
    }

    private suspend fun setupTenant(
        db: AppDatabase,
        clock: AtomicLong,
        businessName: String,
        phone: String,
        useInitialSetup: Boolean = true
    ): TenantFixture {
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val now = clock.get()
        val bizId: String
        val ownerId: String
        if (useInitialSetup) {
            val onboardingRepo = OnboardingRepositoryImpl(
                database = db,
                pinHasher = hasher,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.get() },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val setup = onboardingRepo.submitInitialSetup(
                InitialSetupInput(
                    businessName = businessName,
                    businessAddress = "Jl. Uji Otorisasi No. 1",
                    ownerName = "Owner $businessName",
                    ownerPhone = phone,
                    pin = "123456",
                    confirmPin = "123456"
                )
            ) as InitialSetupResult.Success
            bizId = setup.outcome.business.id
            ownerId = setup.outcome.owner.id
        } else {
            bizId = "biz-${UUID.randomUUID()}"
            ownerId = "own-${UUID.randomUUID()}"
            val ownerHash = hasher.hashPin("123456")
            db.withTransaction {
                db.businessDao().insert(
                    BusinessEntity(
                        id = bizId,
                        businessName = businessName,
                        businessAddress = "Jl. Uji Otorisasi No. 2",
                        businessTimezone = "Asia/Jakarta",
                        ownerName = "Owner $businessName",
                        ownerPhone = phone,
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                db.userDao().insertSync(
                    UserEntity(
                        id = ownerId,
                        businessId = bizId,
                        displayName = "Owner $businessName",
                        phone = phone,
                        pinHash = ownerHash.pinHash,
                        pinSalt = ownerHash.pinSalt,
                        role = UserRole.OWNER.name,
                        status = UserStatus.ACTIVE.name,
                        createdAt = now,
                        lastLoginAt = now,
                        mustChangePin = 0
                    )
                )
            }
        }

        val empId = "emp-${UUID.randomUUID()}"
        val inactiveId = "inact-${UUID.randomUUID()}"
        val ownerDevId = "dev-o-${UUID.randomUUID()}"
        val empDevId = "dev-e-${UUID.randomUUID()}"
        val inactiveDevId = "dev-i-${UUID.randomUUID()}"
        val ownerSessId = "sess-o-${UUID.randomUUID()}"
        val empSessId = "sess-e-${UUID.randomUUID()}"
        val inactiveSessId = "sess-i-${UUID.randomUUID()}"
        val hash = hasher.hashPin("654321")

        db.withTransaction {
            db.userDao().insertSync(
                UserEntity(
                    id = empId,
                    businessId = bizId,
                    displayName = "Pegawai $businessName",
                    phone = null,
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = null,
                    mustChangePin = 0
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = inactiveId,
                    businessId = bizId,
                    displayName = "Nonaktif $businessName",
                    phone = null,
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.INACTIVE.name,
                    createdAt = now,
                    lastLoginAt = null,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = ownerDevId,
                    businessId = bizId,
                    deviceName = "Owner Device",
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
                    deviceName = "Employee Device",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = "inst-$empDevId",
                    centralDeviceId = null,
                    isPrimary = 0,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = inactiveDevId,
                    businessId = bizId,
                    deviceName = "Inactive Owner Device",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = "inst-$inactiveDevId",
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
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = inactiveSessId,
                    businessId = bizId,
                    userId = inactiveId,
                    deviceId = inactiveDevId,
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
        val accId = "acc-${UUID.randomUUID()}"
        val pmId = "pm-${UUID.randomUUID()}"
        val stlId = "stl-${UUID.randomUUID()}"
        val confirmedPayId = "pay-ok-${UUID.randomUUID()}"
        val pendingPayId = "pay-wait-${UUID.randomUUID()}"
        val sqlite = db.openHelper.writableDatabase

        sqlite.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, ?, 'Pelanggan Uji', 'pelanggan uji', '0819000222', '0819000222', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, "PEL-${custId.takeLast(6)}", now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'UNPAID', 30000, 0, 0, 30000, NULL, NULL, NULL, 'Uji', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(ordId, bizId, custId, "ORD-${ordId.takeLast(6)}", "idem-$ordId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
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
            ) VALUES (?, ?, 'QRIS', 'QRIS Utama', 'QRIS', 1, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(pmId, bizId, accId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(stlId, bizId, "STL-${stlId.takeLast(6)}", "idem-$stlId", validSha, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Pelanggan Uji', 'CUSTOMER', 30000, 0, 30000, 'PENDING', 'REF-OK', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(confirmedPayId, bizId, "PAY-OK-${confirmedPayId.takeLast(6)}", "idem-$confirmedPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, 30000, 'IN', 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>("ft-$confirmedPayId", bizId, confirmedPayId, "idem-ft-$confirmedPayId", now)
        )
        sqlite.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', 30000, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>("at-$confirmedPayId", bizId, "ft-$confirmedPayId", accId, now)
        )
        sqlite.execSQL(
            """
            UPDATE payments
            SET payment_status = 'CONFIRMED',
                confirmed_by_user_id = ?,
                confirmed_at = ?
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
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Pelanggan Uji', 'CUSTOMER', 15000, 0, 15000, 'PENDING', 'REF-PD', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(pendingPayId, bizId, "PAY-PD-${pendingPayId.takeLast(6)}", "idem-$pendingPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )

        return TenantFixture(
            businessId = bizId,
            ownerId = ownerId,
            ownerSessionId = ownerSessId,
            ownerDeviceId = ownerDevId,
            employeeId = empId,
            employeeSessionId = empSessId,
            employeeDeviceId = empDevId,
            inactiveOwnerId = inactiveId,
            inactiveOwnerSessionId = inactiveSessId,
            orderId = ordId,
            settlementId = stlId,
            confirmedPaymentId = confirmedPayId,
            pendingPaymentId = pendingPayId
        )
    }

    private suspend fun setPermission(
        db: AppDatabase,
        businessId: String,
        userId: String,
        code: PermissionCode,
        allowed: Boolean,
        now: Long
    ) {
        db.withTransaction {
            val existing = db.userPermissionDao().getPermissionSync(businessId, userId, code.name)
            if (existing == null) {
                db.userPermissionDao().insertSync(
                    UserPermissionEntity(
                        id = "perm-${UUID.randomUUID()}",
                        businessId = businessId,
                        userId = userId,
                        permissionCode = code.name,
                        isAllowed = if (allowed) 1 else 0,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            } else {
                db.userPermissionDao().updatePermissionStatusSync(
                    businessId = businessId,
                    userId = userId,
                    permissionCode = code.name,
                    isAllowed = if (allowed) 1 else 0,
                    updatedAt = now
                )
            }
        }
    }

    private fun countTable(db: AppDatabase, tableName: String): Int {
        return db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $tableName").use { c ->
            if (c.moveToFirst()) c.getInt(0) else -1
        }
    }

    @Test
    fun `owner_employee_permission_history_tenant_session_reprint_and_confirmed_guards`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName()
        try {
            val db = openDb(context, dbName)
            try {
                val clock = AtomicLong(baseClock)
                val sessionStore = ProcessAuthSessionStore()
                val tenantA = setupTenant(db, clock, "Zamira A", "081200000001", useInitialSetup = true)
                val tenantB = setupTenant(db, clock, "Zamira B", "081200000002", useInitialSetup = false)
                val templateRepo = ReceiptTemplateRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.incrementAndGet() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )

                val docRepo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.incrementAndGet() }
                )
                val paymentRepo = PaymentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.incrementAndGet() }
                )

                // 1. OWNER succeeds issuing ORDER_RECEIPT & PAYMENT_RECEIPT (CONFIRMED)
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantA.ownerSessionId,
                    deviceId = tenantA.ownerDeviceId
                )
                val ownerOrderReceipt = docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId)
                assertTrue(ownerOrderReceipt is IssueReceiptResult.Success)
                val ownerOrderDoc = (ownerOrderReceipt as IssueReceiptResult.Success).document
                assertEquals(ReceiptDocumentType.ORDER_RECEIPT, ownerOrderDoc.documentType)

                // 10. PAYMENT_RECEIPT for PENDING payment MUST be rejected
                assertEquals(
                    IssueReceiptResult.PaymentNotConfirmed,
                    docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.pendingPaymentId)
                )

                val ownerPayReceipt = docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId)
                assertTrue(ownerPayReceipt is IssueReceiptResult.Success)
                val ownerPayDoc = (ownerPayReceipt as IssueReceiptResult.Success).document
                assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, ownerPayDoc.documentType)

                // 9. Reprint creates zero new payments, settlements, financial_transactions, or receipt_documents
                val payCountBefore = countTable(db, "payments")
                val stlCountBefore = countTable(db, "payment_settlements")
                val txCountBefore = countTable(db, "financial_transactions")
                val docCountBefore = countTable(db, "receipt_documents")
                val reprint = docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id)
                assertTrue(reprint is ReceiptDocumentReadResult.Found)
                assertEquals(ownerPayDoc.documentSnapshotJson, (reprint as ReceiptDocumentReadResult.Found).document.documentSnapshotJson)
                assertEquals(payCountBefore, countTable(db, "payments"))
                assertEquals(stlCountBefore, countTable(db, "payment_settlements"))
                assertEquals(txCountBefore, countTable(db, "financial_transactions"))
                assertEquals(docCountBefore, countTable(db, "receipt_documents"))

                // 6. Tenant A cannot read/list/reprint Tenant B receipt
                sessionStore.markAuthenticated(
                    businessId = tenantB.businessId,
                    userId = tenantB.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantB.ownerSessionId,
                    deviceId = tenantB.ownerDeviceId
                )
                val orderTplJson = """
                    {
                      "schema_version": 1,
                      "paper_width_mm": 58,
                      "layout": {
                        "show_business_name": true,
                        "show_business_address": true,
                        "show_business_phone": true,
                        "show_customer_name": true,
                        "show_customer_phone": false,
                        "show_cashier_name": true,
                        "show_item_details": true,
                        "show_price_breakdown": true,
                        "show_payment_summary": false,
                        "show_payment_method": false,
                        "show_notes": true
                      },
                      "header_text": "NOTA PESANAN B",
                      "footer_text": "Terima kasih"
                    }
                """.trimIndent()
                val tplB = templateRepo.createTemplate(
                    businessId = tenantB.businessId,
                    templateName = "Default Tenant B",
                    documentType = ReceiptDocumentType.ORDER_RECEIPT,
                    rawTemplateConfigJson = orderTplJson,
                    setAsDefault = true
                )
                assertTrue(tplB is ReceiptTemplateMutationResult.Success)
                val tenantBDoc = (docRepo.issueOrderReceipt(tenantB.businessId, tenantB.orderId) as IssueReceiptResult.Success).document

                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantA.ownerSessionId,
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(
                    ReceiptDocumentReadResult.TenantMismatch,
                    docRepo.getReceiptForReprint(tenantB.businessId, tenantBDoc.id)
                )
                assertEquals(
                    ReceiptDocumentReadResult.NotFound,
                    docRepo.getReceiptForReprint(tenantA.businessId, tenantBDoc.id)
                )
                assertEquals(
                    ReceiptDocumentListResult.TenantMismatch,
                    docRepo.listOrderReceipts(tenantB.businessId, tenantB.orderId)
                )
                assertEquals(
                    ReceiptDocumentListResult.TenantMismatch,
                    docRepo.listPaymentReceipts(tenantB.businessId, tenantB.confirmedPaymentId)
                )

                // 2. EMPLOYEE without permission is denied issuing receipts (0 rows added)
                val docsBeforeEmp = countTable(db, "receipt_documents")
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = tenantA.employeeSessionId,
                    deviceId = tenantA.employeeDeviceId
                )
                assertEquals(IssueReceiptResult.PermissionDenied, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(IssueReceiptResult.PermissionDenied, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))
                assertEquals(docsBeforeEmp, countTable(db, "receipt_documents"))

                // 3. EMPLOYEE without permission cannot read payment history or receipt history / reprint
                assertEquals(ReceiptDocumentReadResult.PermissionDenied, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))
                val empHistoryRes = paymentRepo.getPaymentHistory(PaymentHistoryQuery(businessId = tenantA.businessId))
                assertTrue(empHistoryRes is PaymentReadResult.AuthorizationFailure)
                assertEquals(
                    PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                    (empHistoryRes as PaymentReadResult.AuthorizationFailure).reason
                )

                // 4. PAYMENT_RECEIVE does NOT grant payment history, receipt history/reprint, or second payment receipt
                setPermission(db, tenantA.businessId, tenantA.employeeId, PermissionCode.PAYMENT_RECEIVE, allowed = true, now = clock.incrementAndGet())
                assertEquals(ReceiptDocumentReadResult.PermissionDenied, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))
                assertEquals(IssueReceiptResult.PermissionDenied, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))
                assertTrue(paymentRepo.getPaymentHistory(PaymentHistoryQuery(businessId = tenantA.businessId)) is PaymentReadResult.AuthorizationFailure)
                assertTrue(paymentRepo.getSettlementDetail(tenantA.settlementId, tenantA.businessId) is PaymentReadResult.AuthorizationFailure)
                assertTrue(paymentRepo.listFinancialAccountsWithBalances(tenantA.businessId) is PaymentReadResult.AuthorizationFailure)

                // Revoking PAYMENT_RECEIVE (is_allowed = 0) denies issuance immediately
                setPermission(db, tenantA.businessId, tenantA.employeeId, PermissionCode.PAYMENT_RECEIVE, allowed = false, now = clock.incrementAndGet())
                assertEquals(IssueReceiptResult.PermissionDenied, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))

                // 5. REPORT_VIEW does NOT grant ledger, settlement, payment history, or receipt history/reprint
                setPermission(db, tenantA.businessId, tenantA.employeeId, PermissionCode.REPORT_VIEW, allowed = true, now = clock.incrementAndGet())
                assertTrue(paymentRepo.getPaymentHistory(PaymentHistoryQuery(businessId = tenantA.businessId)) is PaymentReadResult.AuthorizationFailure)
                assertTrue(paymentRepo.getSettlementDetail(tenantA.settlementId, tenantA.businessId) is PaymentReadResult.AuthorizationFailure)
                assertTrue(paymentRepo.listFinancialAccountsWithBalances(tenantA.businessId) is PaymentReadResult.AuthorizationFailure)
                assertEquals(ReceiptDocumentListResult.PermissionDenied, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentReadResult.PermissionDenied, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))

                // 7. Inactive user is denied
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.inactiveOwnerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantA.inactiveOwnerSessionId,
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.ActorNotActiveUser, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentReadResult.ActorNotActiveUser, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.ActorNotActiveUser, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))

                // 8. Invalid / cleared / ended session is denied
                sessionStore.clear()
                assertEquals(IssueReceiptResult.UnauthenticatedSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentReadResult.UnauthenticatedSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.UnauthenticatedSession, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))

                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = 'ENDED', ended_at = ? WHERE id = ?",
                    arrayOf<Any?>(clock.incrementAndGet(), tenantA.ownerSessionId)
                )
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantA.ownerSessionId,
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))

                // Restore tenant A owner DB session to ACTIVE for strict session-ID checks below
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = 'ACTIVE', ended_at = NULL, locked_at = NULL WHERE id = ?",
                    arrayOf<Any?>(tenantA.ownerSessionId)
                )

                val docsBeforeStrictChecks = countTable(db, "receipt_documents")

                // S1: userSessionId = null => DENY on issuance, read, and list
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = null,
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))

                // S2: userSessionId blank => DENY
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = "   ",
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))

                // S3: userSessionId not found in user_sessions => DENY
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = "sess-does-not-exist",
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))

                // S4: userSessionId LOCKED => DENY
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = 'LOCKED', locked_at = ? WHERE id = ?",
                    arrayOf<Any?>(clock.incrementAndGet(), tenantA.ownerSessionId)
                )
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantA.ownerSessionId,
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listPaymentReceipts(tenantA.businessId, tenantA.confirmedPaymentId))

                // Restore owner session to ACTIVE and test session user/tenant mismatch
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = 'ACTIVE', locked_at = NULL WHERE id = ?",
                    arrayOf<Any?>(tenantA.ownerSessionId)
                )
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantA.employeeSessionId, // belongs to employee, not owner
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, docRepo.getReceiptForReprint(tenantA.businessId, ownerPayDoc.id))
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = tenantB.ownerSessionId, // belongs to tenant B, not tenant A
                    deviceId = tenantA.ownerDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(ReceiptDocumentListResult.InvalidSession, docRepo.listOrderReceipts(tenantA.businessId, tenantA.orderId))

                // S5: EMPLOYEE with valid ORDER_CREATE and PAYMENT_RECEIVE but invalid session => DENY
                setPermission(db, tenantA.businessId, tenantA.employeeId, PermissionCode.ORDER_CREATE, allowed = true, now = clock.incrementAndGet())
                setPermission(db, tenantA.businessId, tenantA.employeeId, PermissionCode.PAYMENT_RECEIVE, allowed = true, now = clock.incrementAndGet())

                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = null,
                    deviceId = tenantA.employeeDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))

                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = "sess-missing-emp",
                    deviceId = tenantA.employeeDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))

                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = 'ENDED', ended_at = ? WHERE id = ?",
                    arrayOf<Any?>(clock.incrementAndGet(), tenantA.employeeSessionId)
                )
                sessionStore.markAuthenticated(
                    businessId = tenantA.businessId,
                    userId = tenantA.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = tenantA.employeeSessionId,
                    deviceId = tenantA.employeeDeviceId
                )
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issueOrderReceipt(tenantA.businessId, tenantA.orderId))
                assertEquals(IssueReceiptResult.InvalidSession, docRepo.issuePaymentReceipt(tenantA.businessId, tenantA.confirmedPaymentId))

                assertEquals(docsBeforeStrictChecks, countTable(db, "receipt_documents"))
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }
}

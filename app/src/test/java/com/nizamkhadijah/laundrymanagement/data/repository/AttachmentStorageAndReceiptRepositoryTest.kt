package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentAccessResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentImportResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatusMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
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
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AttachmentStorageAndReceiptRepositoryTest {

    private val baseClock = 1_760_800_000_000L
    private val validSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File("${dbFile.absolutePath}-journal").delete()
    }

    private fun openFreshDb(context: Context, dbName: String): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    private fun listAllFilesRecursively(dir: File): List<File> {
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown().filter { it.isFile }.toList()
    }

    private data class TenantSessionFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val ownerDeviceId: String,
        val ownerSessionId: String,
        val employeeDeviceId: String,
        val employeeSessionId: String
    )

    private suspend fun setupBusinessWithOwnerAndEmployee(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        clock: AtomicLong,
        name: String = "Zamira Repo"
    ): TenantSessionFixture {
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
                businessName = name,
                businessAddress = "Jl. Anggrek No. 12",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                pin = "123456",
                confirmPin = "123456"
            )
        ) as InitialSetupResult.Success

        val bizId = setup.outcome.business.id
        val ownerId = setup.outcome.owner.id
        val empId = "usr-emp-${UUID.randomUUID()}"
        val ownerDevId = "dev-owner-${UUID.randomUUID()}"
        val empDevId = "dev-emp-${UUID.randomUUID()}"
        val ownerSessId = "sess-owner-${UUID.randomUUID()}"
        val empSessId = "sess-emp-${UUID.randomUUID()}"
        val hash = hasher.hashPin("654321")

        db.withTransaction {
            db.userDao().insertSync(
                UserEntity(
                    id = empId,
                    businessId = bizId,
                    displayName = "Kasir Pagi",
                    phone = null,
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = clock.get(),
                    lastLoginAt = null,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = ownerDevId,
                    businessId = bizId,
                    deviceName = "Tablet Owner",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = "inst-$ownerDevId",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = clock.get(),
                    lastSeenAt = clock.get()
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = empDevId,
                    businessId = bizId,
                    deviceName = "HP Kasir",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = "inst-$empDevId",
                    centralDeviceId = null,
                    isPrimary = 0,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = clock.get(),
                    lastSeenAt = clock.get()
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = ownerDevId,
                    startedAt = clock.get(),
                    lastActivityAt = clock.get(),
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
                    startedAt = clock.get(),
                    lastActivityAt = clock.get(),
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
        }

        sessionStore.markAuthenticated(
            businessId = bizId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessId,
            deviceId = ownerDevId
        )

        return TenantSessionFixture(
            businessId = bizId,
            ownerId = ownerId,
            employeeId = empId,
            ownerDeviceId = ownerDevId,
            ownerSessionId = ownerSessId,
            employeeDeviceId = empDevId,
            employeeSessionId = empSessId
        )
    }

    private fun seedCustomerOrderAndPayments(
        db: AppDatabase,
        bizId: String,
        ownerId: String,
        now: Long
    ): Triple<String, String, String> {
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
            ) VALUES (?, ?, ?, 'Siti Rahma', 'siti rahma', '0819000111', '0819000111', NULL, NULL, 'ACTIVE', 0, ?, ?)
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
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'UNPAID', 50000, 5000, 2000, 47000, NULL, NULL, NULL, 'Cuci lipat', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(ordId, bizId, custId, "ORD-${ordId.takeLast(6)}", "idem-$ordId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Kas Laci', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(accId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, 'QRIS', 'QRIS Zamira', 'QRIS', 0, ?, 'ACTIVE', ?, ?)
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
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Siti Rahma', 'CUSTOMER', 47000, 0, 47000, 'PENDING', 'REF-001', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(confirmedPayId, bizId, "PAY-${confirmedPayId.takeLast(6)}", "idem-$confirmedPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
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
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Siti Rahma', 'CUSTOMER', 20000, 0, 20000, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(pendingPayId, bizId, "PAY-P-${pendingPayId.takeLast(6)}", "idem-$pendingPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )
        return Triple(ordId, confirmedPayId, pendingPayId)
    }

    @Test
    fun `onboarding_and_business_repo_atomically_seed_default_ORDER_and_PAYMENT_receipt_templates`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db1Name = isolatedDbName("seed_onboard_v14")
        val db2Name = isolatedDbName("seed_bizrepo_v14")

        try {
            val clock = AtomicLong(baseClock)

            // 1. OnboardingRepositoryImpl
            val db1 = openFreshDb(context, db1Name)
            try {
                val onboarding = OnboardingRepositoryImpl(
                    database = db1,
                    pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val res = onboarding.submitInitialSetup(
                    InitialSetupInput(
                        businessName = "Zamira Onboarding V14",
                        ownerName = "Nizam",
                        pin = "123456",
                        confirmPin = "123456"
                    )
                ) as InitialSetupResult.Success
                val bizId = res.outcome.business.id

                // G1/G2 seeded AND G4/G5 defaults for ORDER_RECEIPT & PAYMENT_RECEIPT seeded in same tx
                assertNotNull(db1.businessSettingDao().getByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                val templates = db1.receiptTemplateDao().listByBusinessSync(bizId)
                assertEquals(2, templates.size)
                assertEquals(
                    setOf(ReceiptDocumentType.ORDER_RECEIPT.name, ReceiptDocumentType.PAYMENT_RECEIPT.name),
                    templates.map { it.documentType }.toSet()
                )
                templates.forEach { tpl ->
                    assertEquals(1, tpl.isDefault)
                    assertEquals(ReceiptTemplateStatus.ACTIVE.name, tpl.status)
                    val ver = db1.receiptTemplateVersionDao().getLatestByBusinessAndTemplateSync(bizId, tpl.id)!!
                    assertEquals(1L, ver.versionNumber)
                    assertNull(ver.effectiveUntil)
                }
            } finally {
                db1.close()
            }

            // 2. BusinessRepositoryImpl with database
            val db2 = openFreshDb(context, db2Name)
            try {
                val bizRepo = BusinessRepositoryImpl(
                    businessDao = db2.businessDao(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    database = db2,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val created = (bizRepo.createPrimaryBusiness(
                    CreateBusinessInput(
                        businessName = "Zamira BizRepo V14",
                        ownerName = "Khadijah"
                    )
                ) as BusinessResult.Success).data

                assertNotNull(db2.businessSettingDao().getByBusinessAndKeySync(created.id, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                val templates = db2.receiptTemplateDao().listByBusinessSync(created.id)
                assertEquals(2, templates.size)
                templates.forEach { tpl ->
                    assertEquals(1, tpl.isDefault)
                    assertNotNull(db2.receiptTemplateVersionDao().getLatestByBusinessAndTemplateSync(created.id, tpl.id))
                }
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(context, db1Name)
            deleteDbFiles(context, db2Name)
        }
    }

    @Test
    fun `G14_import_copies_file_to_app_private_storage_verifies_sha256_detects_missing_tampered_without_placeholder`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g14_storage_repo")
        val managedRoot = File(context.filesDir, "zamira_att_test_${UUID.randomUUID()}")
        val externalSourceFile = File(context.cacheDir, "saf_source_${UUID.randomUUID()}.pdf")

        try {
            val db = openFreshDb(context, dbName)
            try {
                val clock = AtomicLong(baseClock)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = setupBusinessWithOwnerAndEmployee(db, sessionStore, clock)
                val storageManager = AttachmentStorageManager(managedRoot)

                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() }
                )

                val payloadBytes = "Zamira PDF proof content #1".toByteArray(Charsets.UTF_8)
                val expectedDigest = sha256Hex(payloadBytes)
                externalSourceFile.writeBytes(payloadBytes)

                // Import via Uri + ContentResolver (employee allowed)
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = fixture.employeeSessionId,
                    deviceId = fixture.employeeDeviceId
                )
                val uriResult = repo.importFromUri(
                    businessId = fixture.businessId,
                    uri = Uri.fromFile(externalSourceFile),
                    fileName = "Bukti Bayar.PDF",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.PAYMENT_PROOF,
                    expectedSha256 = expectedDigest.uppercase() // normalized to lowercase
                )
                assertTrue("Expected Success, got $uriResult", uriResult is AttachmentImportResult.Success)
                val imported = (uriResult as AttachmentImportResult.Success).attachment
                assertEquals(fixture.businessId, imported.businessId)
                assertEquals(payloadBytes.size.toLong(), imported.fileSizeBytes)
                assertEquals(expectedDigest, imported.checksumSha256)
                assertEquals(AttachmentStatus.ACTIVE, imported.status)
                assertFalse(imported.storagePath.startsWith("/"))
                assertFalse(imported.storagePath.startsWith("content://"))
                assertFalse(imported.storagePath.startsWith("file://"))
                assertTrue(imported.storagePath.endsWith(".pdf"))

                // Open verified file returns ValidFile inside managedRoot
                val opened = repo.openVerifiedAttachment(fixture.businessId, imported.id)
                assertTrue(opened is AttachmentAccessResult.ValidFile)
                val validFile = (opened as AttachmentAccessResult.ValidFile).file
                assertTrue(validFile.canonicalPath.startsWith(managedRoot.canonicalPath))
                assertEquals(payloadBytes.toList(), validFile.readBytes().toList())

                // Tampering bytes on disk triggers MISSING transition & returns MissingOrCorruptedFile (no placeholder!)
                validFile.writeBytes("TAMPERED BYTES!".toByteArray())
                val tamperedRead = repo.openVerifiedAttachment(fixture.businessId, imported.id)
                assertTrue(tamperedRead is AttachmentAccessResult.MissingOrCorruptedFile)
                assertEquals(
                    AttachmentStatus.MISSING,
                    (tamperedRead as AttachmentAccessResult.MissingOrCorruptedFile).attachment.status
                )
                assertEquals(
                    AttachmentStatus.MISSING.name,
                    db.attachmentDao().getByBusinessAndIdSync(fixture.businessId, imported.id)!!.status
                )
                val logsForAtt = db.auditLogDao().getByEntity(
                    businessId = fixture.businessId,
                    entityType = AuditEntityType.ATTACHMENT,
                    entityId = imported.id
                )
                assertTrue(logsForAtt.any { it.action == AuditAction.ATTACHMENT_IMPORTED })
                assertTrue(logsForAtt.any { it.action == AuditAction.ATTACHMENT_STATUS_CHANGED })

                // Second attachment deleted directly on disk also transitions ACTIVE -> MISSING
                val second = (repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "foto.jpg",
                    mimeType = "image/jpeg",
                    attachmentType = AttachmentType.PHOTO,
                    expectedSha256 = null,
                    openStream = { ByteArrayInputStream("JPEG_BYTES".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment
                val secondFile = storageManager.resolveManagedFileOrNull(second.storagePath)!!
                assertTrue(secondFile.delete())

                val missingRead = repo.openVerifiedAttachment(fixture.businessId, second.id)
                assertTrue(missingRead is AttachmentAccessResult.MissingOrCorruptedFile)
                assertFalse("No placeholder file may be fabricated", secondFile.exists())
                assertEquals(
                    AttachmentStatus.MISSING.name,
                    db.attachmentDao().getByBusinessAndIdSync(fixture.businessId, second.id)!!.status
                )

                // markAttachmentDeleted requires OWNER; employee rejected, owner succeeds & cleans up file
                val empDelete = repo.markAttachmentDeleted(fixture.businessId, imported.id)
                assertEquals(AttachmentStatusMutationResult.ActorNotActiveOwner, empDelete)

                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = fixture.ownerSessionId,
                    deviceId = fixture.ownerDeviceId
                )
                val ownerDelete = repo.markAttachmentDeleted(fixture.businessId, imported.id)
                assertTrue(ownerDelete is AttachmentStatusMutationResult.Success)
                assertEquals(AttachmentStatus.DELETED, (ownerDelete as AttachmentStatusMutationResult.Success).attachment.status)
                assertFalse("Physical file must be removed when marked DELETED", validFile.exists())

                val afterDeletedRead = repo.openVerifiedAttachment(fixture.businessId, imported.id)
                assertTrue(afterDeletedRead is AttachmentAccessResult.Deleted)

                // Cross-tenant isolation rejected cleanly
                val crossRead = repo.openVerifiedAttachment("other-business", second.id)
                assertEquals(AttachmentAccessResult.TenantMismatch, crossRead)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
            managedRoot.deleteRecursively()
            externalSourceFile.delete()
        }
    }

    @Test
    fun `G14_SAF_permission_IO_checksum_and_DB_failure_leave_zero_orphan_metadata_and_zero_leaked_files`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g14_failures")
        val managedRoot = File(context.filesDir, "zamira_att_fail_${UUID.randomUUID()}")

        try {
            val db = openFreshDb(context, dbName)
            try {
                val clock = AtomicLong(baseClock)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = setupBusinessWithOwnerAndEmployee(db, sessionStore, clock)
                val storageManager = AttachmentStorageManager(managedRoot)

                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() }
                )

                // 1. SAF SecurityException
                val secRes = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "secret.jpg",
                    mimeType = "image/jpeg",
                    attachmentType = AttachmentType.PHOTO,
                    expectedSha256 = null,
                    openStream = { throw SecurityException("SAF read permission revoked") }
                )
                assertTrue(secRes is AttachmentImportResult.PermissionDenied)

                // 2. Mid-stream / disk-full IOException after writing initial chunk
                val ioRes = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "full.jpg",
                    mimeType = "image/jpeg",
                    attachmentType = AttachmentType.PHOTO,
                    expectedSha256 = null,
                    openStream = {
                        object : InputStream() {
                            private var sent = false
                            override fun read(): Int = -1
                            override fun read(b: ByteArray, off: Int, len: Int): Int {
                                if (!sent) {
                                    sent = true
                                    val chunk = "partial-chunk".toByteArray()
                                    System.arraycopy(chunk, 0, b, off, chunk.size)
                                    return chunk.size
                                }
                                throw IOException("ENOSPC: No space left on device")
                            }
                        }
                    }
                )
                assertTrue(ioRes is AttachmentImportResult.StorageWriteFailed)

                // 3. SHA-256 checksum mismatch
                val mismatchRes = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "corrupt.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    expectedSha256 = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
                    openStream = { ByteArrayInputStream("real-bytes".toByteArray()) }
                )
                assertTrue(mismatchRes is AttachmentImportResult.ChecksumMismatch)

                // 4. DB failure after staged copy must roll back tx AND clean up managed target file!
                val failingDbRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    insertAttachmentAction = {
                        throw IllegalStateException("Injected DB write failure after file stage")
                    }
                )
                val dbFailRes = failingDbRepo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "txfail.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    expectedSha256 = null,
                    openStream = { ByteArrayInputStream("must-not-leak".toByteArray()) }
                )
                assertTrue(dbFailRes is AttachmentImportResult.DatabaseError)

                // Strict invariant: 0 rows in attachments, 0 audit logs for attachments, 0 files under managedRoot
                val sqlite = db.openHelper.writableDatabase
                val attCount = sqlite.query("SELECT COUNT(*) FROM attachments").use { c ->
                    if (c.moveToFirst()) c.getInt(0) else -1
                }
                assertEquals("Zero orphan rows allowed in attachments", 0, attCount)
                assertEquals(emptyList<File>(), listAllFilesRecursively(managedRoot))
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
            managedRoot.deleteRecursively()
        }
    }

    @Test
    fun `G4_G5_G6_repositories_enforce_roles_version_windows_confirmed_payments_and_immutable_reprint_snapshots`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g456_repo_e2e")
        val managedRoot = File(context.filesDir, "zamira_att_e2e_${UUID.randomUUID()}")

        try {
            val db = openFreshDb(context, dbName)
            try {
                val clock = AtomicLong(baseClock)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = setupBusinessWithOwnerAndEmployee(db, sessionStore, clock)
                val (orderId, confirmedPayId, pendingPayId) = seedCustomerOrderAndPayments(
                    db = db,
                    bizId = fixture.businessId,
                    ownerId = fixture.ownerId,
                    now = clock.get()
                )

                val templateRepo = ReceiptTemplateRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val docRepo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() }
                )
                val attachmentRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = AttachmentStorageManager(managedRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() }
                )

                // Upload active PDF attachment for order receipt
                val att = (attachmentRepo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "nota-ord.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    expectedSha256 = null,
                    openStream = { ByteArrayInputStream("PDF-SNAPSHOT".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment

                // List seeded templates
                val listed = templateRepo.listTemplates(fixture.businessId) as ReceiptTemplateListResult.Success
                assertEquals(2, listed.templates.size)
                val defaultOrderTpl = listed.templates.first { it.template.documentType == ReceiptDocumentType.ORDER_RECEIPT }
                val defaultPaymentTpl = listed.templates.first { it.template.documentType == ReceiptDocumentType.PAYMENT_RECEIPT }
                assertTrue(defaultOrderTpl.template.isDefault)
                assertEquals(1L, defaultOrderTpl.currentVersion.versionNumber)

                // Employee blocked from template mutations (create / publish / setDefault / setStatus / rename)
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = fixture.employeeSessionId,
                    deviceId = fixture.employeeDeviceId
                )
                assertEquals(
                    ReceiptTemplateMutationResult.ActorNotActiveOwner,
                    templateRepo.updateTemplateName(fixture.businessId, defaultOrderTpl.template.id, "Kasir Hack")
                )
                assertEquals(
                    ReceiptTemplateMutationResult.ActorNotActiveOwner,
                    templateRepo.setTemplateStatus(fixture.businessId, defaultOrderTpl.template.id, ReceiptTemplateStatus.INACTIVE)
                )

                // Employee WITHOUT explicit ORDER_CREATE / PAYMENT_RECEIVE MUST be denied
                assertEquals(
                    IssueReceiptResult.PermissionDenied,
                    docRepo.issueOrderReceipt(
                        businessId = fixture.businessId,
                        orderId = orderId,
                        templateId = null,
                        fileAttachmentId = att.id
                    )
                )
                assertEquals(
                    IssueReceiptResult.PermissionDenied,
                    docRepo.issuePaymentReceipt(
                        businessId = fixture.businessId,
                        paymentId = confirmedPayId
                    )
                )

                // Grant ORDER_CREATE and PAYMENT_RECEIVE explicitly (matching contract baseline)
                db.withTransaction {
                    val nowGrant = clock.get()
                    db.userPermissionDao().insertSync(
                        UserPermissionEntity(
                            id = "perm-ord-${UUID.randomUUID()}",
                            businessId = fixture.businessId,
                            userId = fixture.employeeId,
                            permissionCode = PermissionCode.ORDER_CREATE.name,
                            isAllowed = 1,
                            createdAt = nowGrant,
                            updatedAt = nowGrant
                        )
                    )
                    db.userPermissionDao().insertSync(
                        UserPermissionEntity(
                            id = "perm-pay-${UUID.randomUUID()}",
                            businessId = fixture.businessId,
                            userId = fixture.employeeId,
                            permissionCode = PermissionCode.PAYMENT_RECEIVE.name,
                            isAllowed = 1,
                            createdAt = nowGrant,
                            updatedAt = nowGrant
                        )
                    )
                }

                // Employee WITH explicit ORDER_CREATE CAN issue ORDER_RECEIPT at t1 (using default template v1)
                val t1 = clock.addAndGet(5_000L)
                val orderIssue = docRepo.issueOrderReceipt(
                    businessId = fixture.businessId,
                    orderId = orderId,
                    templateId = null,
                    fileAttachmentId = att.id
                )
                assertTrue("Expected Success, got $orderIssue", orderIssue is IssueReceiptResult.Success)
                val docOrder1 = (orderIssue as IssueReceiptResult.Success).document
                assertEquals(ReceiptDocumentType.ORDER_RECEIPT, docOrder1.documentType)
                assertEquals(defaultOrderTpl.currentVersion.id, docOrder1.templateVersionId)
                assertEquals(1L, docOrder1.parsedSnapshot.templateVersionNumber)
                assertEquals(att.id, docOrder1.fileAttachmentId)
                assertEquals("Zamira Repo", docOrder1.parsedSnapshot.businessName)
                assertEquals("Siti Rahma", docOrder1.parsedSnapshot.customerName)
                assertEquals(47_000L, docOrder1.parsedSnapshot.grandTotalAmount)
                assertTrue(docOrder1.documentNumber.startsWith("RCP-"))

                // Pending D3 payment receipt MUST be rejected
                val pendingRes = docRepo.issuePaymentReceipt(
                    businessId = fixture.businessId,
                    paymentId = pendingPayId
                )
                assertEquals(IssueReceiptResult.PaymentNotConfirmed, pendingRes)

                // Confirmed D3 payment receipt succeeds
                val paymentRes = docRepo.issuePaymentReceipt(
                    businessId = fixture.businessId,
                    paymentId = confirmedPayId
                )
                assertTrue(paymentRes is IssueReceiptResult.Success)
                val docPay1 = (paymentRes as IssueReceiptResult.Success).document
                assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, docPay1.documentType)
                assertEquals(defaultPaymentTpl.currentVersion.id, docPay1.templateVersionId)
                assertEquals("QRIS Zamira", docPay1.parsedSnapshot.paymentMethodName)
                assertEquals(47_000L, docPay1.parsedSnapshot.receivedAmount)
                assertEquals(0L, docPay1.parsedSnapshot.changeAmount)
                assertEquals(47_000L, docPay1.parsedSnapshot.netReceivedAmount)
                assertNotEquals(docOrder1.documentNumber, docPay1.documentNumber)

                // Owner logs back in and publishes v2 of defaultOrderTpl with 80mm paper & new header/footer
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = fixture.ownerSessionId,
                    deviceId = fixture.ownerDeviceId
                )
                // Cannot deactivate last active template
                assertEquals(
                    ReceiptTemplateMutationResult.LastActiveTemplateCannotBeDeactivated,
                    templateRepo.setTemplateStatus(fixture.businessId, defaultOrderTpl.template.id, ReceiptTemplateStatus.INACTIVE)
                )

                val t2 = clock.addAndGet(10_000L)
                val v2ConfigJson = """
                    {
                      "schema_version": 1,
                      "paper_width_mm": 80,
                      "layout": {
                        "show_business_name": true,
                        "show_business_address": true,
                        "show_business_phone": false,
                        "show_customer_name": true,
                        "show_customer_phone": false,
                        "show_cashier_name": true,
                        "show_item_details": true,
                        "show_price_breakdown": true,
                        "show_payment_summary": true,
                        "show_payment_method": true,
                        "show_notes": false
                      },
                      "header_text": "ZAMIRA EXPRESS V2",
                      "footer_text": "Footer Baru V2"
                    }
                """.trimIndent()
                val publishedV2 = templateRepo.publishNewVersion(
                    businessId = fixture.businessId,
                    templateId = defaultOrderTpl.template.id,
                    rawTemplateConfigJson = v2ConfigJson
                ) as ReceiptTemplateMutationResult.Success
                assertEquals(2L, publishedV2.version.versionNumber)
                assertEquals(t2, publishedV2.version.effectiveFrom)

                // Verify effective version resolution at t1 (< t2) vs t2
                val verAtT1 = (templateRepo.getEffectiveTemplateVersionAt(fixture.businessId, defaultOrderTpl.template.id, t1) as ReceiptTemplateVersionAtResult.Found).version
                val verAtT2 = (templateRepo.getEffectiveTemplateVersionAt(fixture.businessId, defaultOrderTpl.template.id, t2) as ReceiptTemplateVersionAtResult.Found).version
                assertEquals(1L, verAtT1.versionNumber)
                assertEquals(t2, verAtT1.effectiveUntil)
                assertEquals(2L, verAtT2.versionNumber)
                assertNull(verAtT2.effectiveUntil)

                // Also mutate business name, customer name, and order grand_total AFTER issuance
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL("UPDATE businesses SET business_name = 'Zamira Renamed' WHERE id = ?", arrayOf(fixture.businessId))
                sqlite.execSQL("UPDATE customers SET name = 'Customer Renamed' WHERE business_id = ?", arrayOf(fixture.businessId))
                sqlite.execSQL("UPDATE orders SET subtotal = 999999, discount_total = 0, additional_fee_total = 0, grand_total = 999999 WHERE id = ?", arrayOf(orderId))

                // Reprint of docOrder1 MUST remain completely immutable (original v1 config, old business/customer names & amount!)
                val reprint = (docRepo.getReceiptForReprint(fixture.businessId, docOrder1.id) as ReceiptDocumentReadResult.Found).document
                assertEquals(docOrder1.documentSnapshotJson, reprint.documentSnapshotJson)
                assertEquals(1L, reprint.parsedSnapshot.templateVersionNumber)
                assertEquals(58, reprint.parsedSnapshot.templateConfig.paperWidth.widthMm)
                assertEquals("NOTA PESANAN", reprint.parsedSnapshot.templateConfig.headerText)
                assertEquals("Zamira Repo", reprint.parsedSnapshot.businessName)
                assertEquals("Siti Rahma", reprint.parsedSnapshot.customerName)
                assertEquals(47_000L, reprint.parsedSnapshot.grandTotalAmount)

                // Create a 2nd custom template, switch default, and deactivate the old template cleanly
                clock.addAndGet(5_000L)
                val secondTpl = (templateRepo.createTemplate(
                    businessId = fixture.businessId,
                    templateName = "Nota Custom 80mm",
                    documentType = ReceiptDocumentType.ORDER_RECEIPT,
                    rawTemplateConfigJson = v2ConfigJson,
                    setAsDefault = true
                ) as ReceiptTemplateMutationResult.Success).template
                assertTrue(secondTpl.isDefault)
                assertFalse(db.receiptTemplateDao().getByBusinessAndIdSync(fixture.businessId, defaultOrderTpl.template.id)!!.isDefault == 1)

                clock.addAndGet(1_000L)
                val deactivated = templateRepo.setTemplateStatus(
                    fixture.businessId,
                    defaultOrderTpl.template.id,
                    ReceiptTemplateStatus.INACTIVE
                ) as ReceiptTemplateMutationResult.Success
                assertEquals(ReceiptTemplateStatus.INACTIVE, deactivated.template.status)

                // Switch default back is rejected while INACTIVE, succeeds after reactivating
                assertTrue(
                    templateRepo.setDefaultTemplate(fixture.businessId, defaultOrderTpl.template.id) is ReceiptTemplateMutationResult.ValidationError
                )
                clock.addAndGet(1_000L)
                assertTrue(
                    templateRepo.setTemplateStatus(fixture.businessId, defaultOrderTpl.template.id, ReceiptTemplateStatus.ACTIVE) is ReceiptTemplateMutationResult.Success
                )
                assertTrue(
                    templateRepo.setDefaultTemplate(fixture.businessId, defaultOrderTpl.template.id) is ReceiptTemplateMutationResult.Success
                )

                // List order & payment receipts + tenant mismatch guard
                val orderDocs = docRepo.listOrderReceipts(fixture.businessId, orderId) as ReceiptDocumentListResult.Success
                assertEquals(1, orderDocs.documents.size)
                val payDocs = docRepo.listPaymentReceipts(fixture.businessId, confirmedPayId) as ReceiptDocumentListResult.Success
                assertEquals(1, payDocs.documents.size)
                assertEquals(ReceiptDocumentListResult.TenantMismatch, docRepo.listOrderReceipts("other-biz", orderId))
                assertEquals(ReceiptDocumentReadResult.TenantMismatch, docRepo.getReceiptForReprint("other-biz", docOrder1.id))
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
            managedRoot.deleteRecursively()
        }
    }
}

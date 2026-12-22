package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedBusiness
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedCustomer
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedCustomerDeposit
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedSession
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedStandardTenant
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedUser
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferRequest
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferResult
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferStatus
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.TransactionRequiredException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerDepositTransferRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var allocator: DocumentNumberSequenceAllocator
    private lateinit var clockMillis: AtomicLong
    private lateinit var repo: CustomerDepositTransferRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        allocator = DocumentNumberSequenceAllocator(db)
        clockMillis = AtomicLong(Instant.parse("2026-06-15T10:00:00Z").toEpochMilli())
        repo = CustomerDepositTransferRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            utcTimeProvider = { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `X20-01 atomic G3 allocation and D17 insert produces DTR-000001 and sequential DTR-000002`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        val first = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 50_000L,
                reason = "Pindah saldo keluarga",
                idempotencyKey = "idem-x20-01-a"
            )
        )
        assertTrue(first is CreateCustomerDepositTransferResult.Created)
        val firstCreated = first as CreateCustomerDepositTransferResult.Created
        assertEquals("DTR-000001", firstCreated.transfer.transferNumber)
        assertEquals(firstCreated.allocatedNumber.formattedNumber, firstCreated.transfer.transferNumber)
        assertEquals(CustomerDepositTransferStatus.PENDING, firstCreated.transfer.transferStatus)
        assertEquals(seed.ownerId, firstCreated.transfer.approvedByUserId)
        assertEquals(50_000L, firstCreated.transfer.amount)

        val second = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 25_000L,
                reason = "Transfer lanjutan",
                idempotencyKey = "idem-x20-01-b"
            )
        )
        assertTrue(second is CreateCustomerDepositTransferResult.Created)
        val secondCreated = second as CreateCustomerDepositTransferResult.Created
        assertEquals("DTR-000002", secondCreated.transfer.transferNumber)

        val seqRow = db.documentNumberSequenceDao().getByKeySync(
            businessId = seed.businessId,
            documentType = DocumentType.DEPOSIT_TRANSFER.name,
            periodKey = ""
        )
        assertNotNull(seqRow)
        assertEquals(3L, seqRow!!.nextNumber)
        assertEquals(2, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
        val storedFirst = db.customerDepositTransferDao().getByIdInBusinessSync(seed.businessId, firstCreated.transfer.id)
        assertEquals("DTR-000001", storedFirst?.transferNumber)
    }

    @Test
    fun `X20-02 idempotent replay returns existing transfer without incrementing G3 sequence`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        val request = CreateCustomerDepositTransferRequest(
            businessId = seed.businessId,
            sourceDepositId = seed.sourceDepositId,
            destinationDepositId = seed.destinationDepositId,
            amount = 75_000L,
            reason = "Pemindahan deposit anggota",
            idempotencyKey = "idem-x20-02"
        )
        val first = repo.createTransferHeader(request) as CreateCustomerDepositTransferResult.Created

        clockMillis.addAndGet(86_400_000L) // Next day retry
        val replay = repo.createTransferHeader(request.copy(reason = "  Pemindahan deposit anggota  "))
        assertTrue(replay is CreateCustomerDepositTransferResult.IdempotentReplay)
        val replayed = (replay as CreateCustomerDepositTransferResult.IdempotentReplay).transfer
        assertEquals(first.transfer.id, replayed.id)
        assertEquals("DTR-000001", replayed.transferNumber)

        val seqRow = db.documentNumberSequenceDao().getByKeySync(
            businessId = seed.businessId,
            documentType = DocumentType.DEPOSIT_TRANSFER.name,
            periodKey = ""
        )!!
        assertEquals(2L, seqRow.nextNumber)
        assertEquals(1, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
    }

    @Test
    fun `X20-02b idempotent replay succeeds and mismatched payload returns conflict even after deposit becomes CLOSED`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        val request = CreateCustomerDepositTransferRequest(
            businessId = seed.businessId,
            sourceDepositId = seed.sourceDepositId,
            destinationDepositId = seed.destinationDepositId,
            amount = 65_000L,
            reason = "Transfer sebelum deposit ditutup",
            idempotencyKey = "idem-x20-02b"
        )
        val created = repo.createTransferHeader(request) as CreateCustomerDepositTransferResult.Created
        assertEquals("DTR-000001", created.transfer.transferNumber)

        // Close source deposit in database after transfer committed
        db.openHelper.writableDatabase.execSQL(
            "UPDATE customer_deposits SET status = 'CLOSED', updated_at = ? WHERE business_id = ? AND id = ?",
            arrayOf(clockMillis.get() + 1000L, seed.businessId, seed.sourceDepositId)
        )

        // Same payload + idempotency key must replay without allocating G3 or checking ACTIVE on committed transfer
        val replay = repo.createTransferHeader(request)
        assertTrue("Expected IdempotentReplay, got $replay", replay is CreateCustomerDepositTransferResult.IdempotentReplay)
        val replayed = (replay as CreateCustomerDepositTransferResult.IdempotentReplay).transfer
        assertEquals(created.transfer.id, replayed.id)
        assertEquals("DTR-000001", replayed.transferNumber)

        // Same idempotency key + different payload must still return IdempotencyConflict (not replay or DepositInactive)
        val conflict = repo.createTransferHeader(request.copy(amount = 99_000L))
        assertTrue("Expected IdempotencyConflict, got $conflict", conflict is CreateCustomerDepositTransferResult.IdempotencyConflict)
        assertEquals(
            created.transfer.id,
            (conflict as CreateCustomerDepositTransferResult.IdempotencyConflict).existingTransferId
        )

        val seqRow = db.documentNumberSequenceDao().getByKeySync(
            businessId = seed.businessId,
            documentType = DocumentType.DEPOSIT_TRANSFER.name,
            periodKey = ""
        )!!
        assertEquals(2L, seqRow.nextNumber)
        assertEquals(1, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
    }

    @Test
    fun `X20-03 same idempotency key with different payload returns conflict and touches neither D17 nor G3`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        val original = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 100_000L,
                reason = "Transfer awal",
                idempotencyKey = "idem-x20-03"
            )
        ) as CreateCustomerDepositTransferResult.Created

        val conflictAmount = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 120_000L,
                reason = "Transfer awal",
                idempotencyKey = "idem-x20-03"
            )
        )
        assertTrue(conflictAmount is CreateCustomerDepositTransferResult.IdempotencyConflict)
        assertEquals(
            original.transfer.id,
            (conflictAmount as CreateCustomerDepositTransferResult.IdempotencyConflict).existingTransferId
        )

        val conflictDirection = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.destinationDepositId,
                destinationDepositId = seed.sourceDepositId,
                amount = 100_000L,
                reason = "Transfer awal",
                idempotencyKey = "idem-x20-03"
            )
        )
        assertTrue(conflictDirection is CreateCustomerDepositTransferResult.IdempotencyConflict)

        val seqRow = db.documentNumberSequenceDao().getByKeySync(
            businessId = seed.businessId,
            documentType = DocumentType.DEPOSIT_TRANSFER.name,
            periodKey = ""
        )!!
        assertEquals(2L, seqRow.nextNumber)
        assertEquals(1, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
    }

    @Test
    fun `X20-07 enforces tenant isolation, OWNER role, active actor, and valid session`() = runBlocking {
        val seedA = seedStandardTenant(db)
        val seedB = seedStandardTenant(db)

        // 1. Unauthenticated session
        val unauth = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedA.sourceDepositId,
                destinationDepositId = seedA.destinationDepositId,
                amount = 10_000L,
                reason = "Unauthenticated",
                idempotencyKey = "idem-unauth"
            )
        )
        assertEquals(
            CustomerDepositTransferAuthFailureReason.UNAUTHENTICATED_SESSION,
            (unauth as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
        )

        // 2. Session belongs to bizB while targeting bizA
        sessionStore.markAuthenticated(seedB.businessId, seedB.ownerId, UserRole.OWNER, seedB.sessionId)
        val tenantMismatch = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedA.sourceDepositId,
                destinationDepositId = seedA.destinationDepositId,
                amount = 10_000L,
                reason = "Cross tenant",
                idempotencyKey = "idem-tenant-mismatch"
            )
        )
        assertEquals(
            CustomerDepositTransferAuthFailureReason.TENANT_MISMATCH,
            (tenantMismatch as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
        )

        // 3. Cross-tenant deposit IDs rejected under authenticated bizA session
        sessionStore.markAuthenticated(seedA.businessId, seedA.ownerId, UserRole.OWNER, seedA.sessionId)
        val crossSrc = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedB.sourceDepositId,
                destinationDepositId = seedA.destinationDepositId,
                amount = 10_000L,
                reason = "Cross source deposit",
                idempotencyKey = "idem-cross-src"
            )
        )
        assertTrue(crossSrc is CreateCustomerDepositTransferResult.DepositNotFound)

        val crossDst = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedA.sourceDepositId,
                destinationDepositId = seedB.destinationDepositId,
                amount = 10_000L,
                reason = "Cross dest deposit",
                idempotencyKey = "idem-cross-dst"
            )
        )
        assertTrue(crossDst is CreateCustomerDepositTransferResult.DepositNotFound)

        // 4. EMPLOYEE actor rejected (OWNER required)
        val empId = "usr-emp-${UUID.randomUUID()}"
        val empSess = "sess-emp-${UUID.randomUUID()}"
        seedUser(db, empId, seedA.businessId, UserRole.EMPLOYEE, UserStatus.ACTIVE)
        seedSession(db, empSess, seedA.businessId, empId, UserSessionStatus.ACTIVE)
        sessionStore.markAuthenticated(seedA.businessId, empId, UserRole.EMPLOYEE, empSess)
        val empAttempt = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedA.sourceDepositId,
                destinationDepositId = seedA.destinationDepositId,
                amount = 10_000L,
                reason = "Employee attempt",
                idempotencyKey = "idem-emp"
            )
        )
        assertEquals(
            CustomerDepositTransferAuthFailureReason.OWNER_ROLE_REQUIRED,
            (empAttempt as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
        )

        // 5. INACTIVE OWNER rejected
        val inactiveOwnerId = "usr-inactive-${UUID.randomUUID()}"
        val inactiveSess = "sess-inactive-${UUID.randomUUID()}"
        seedUser(db, inactiveOwnerId, seedA.businessId, UserRole.OWNER, UserStatus.INACTIVE)
        seedSession(db, inactiveSess, seedA.businessId, inactiveOwnerId, UserSessionStatus.ACTIVE)
        sessionStore.markAuthenticated(seedA.businessId, inactiveOwnerId, UserRole.OWNER, inactiveSess)
        val inactiveAttempt = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedA.sourceDepositId,
                destinationDepositId = seedA.destinationDepositId,
                amount = 10_000L,
                reason = "Inactive owner",
                idempotencyKey = "idem-inactive"
            )
        )
        assertEquals(
            CustomerDepositTransferAuthFailureReason.ACTOR_INACTIVE,
            (inactiveAttempt as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
        )

        // 6. LOCKED / invalid user_sessions row rejected
        val lockedSess = "sess-locked-${UUID.randomUUID()}"
        seedSession(db, lockedSess, seedA.businessId, seedA.ownerId, UserSessionStatus.LOCKED)
        sessionStore.markAuthenticated(seedA.businessId, seedA.ownerId, UserRole.OWNER, lockedSess)
        val lockedAttempt = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seedA.businessId,
                sourceDepositId = seedA.sourceDepositId,
                destinationDepositId = seedA.destinationDepositId,
                amount = 10_000L,
                reason = "Locked session",
                idempotencyKey = "idem-locked"
            )
        )
        assertEquals(
            CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
            (lockedAttempt as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
        )

        assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seedA.businessId))
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(seedA.businessId))
    }

    @Test
    fun `X20-08 rejects invalid amount, identical deposits, blank fields, missing or closed deposits`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        val closedCust = "cust-closed-${UUID.randomUUID()}"
        val closedDeposit = "dep-closed-${UUID.randomUUID()}"
        seedCustomer(db, closedCust, seed.businessId, "Closed Cust")
        seedCustomerDeposit(db, closedDeposit, seed.businessId, closedCust, "DEP-CLOSED-01", status = "CLOSED")

        val zeroAmount = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, seed.sourceDepositId, seed.destinationDepositId, 0L, "Reason", "k1")
        )
        assertTrue(zeroAmount is CreateCustomerDepositTransferResult.ValidationFailure)

        val negativeAmount = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, seed.sourceDepositId, seed.destinationDepositId, -500L, "Reason", "k2")
        )
        assertTrue(negativeAmount is CreateCustomerDepositTransferResult.ValidationFailure)

        val sameDeposit = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, seed.sourceDepositId, seed.sourceDepositId, 1000L, "Reason", "k3")
        )
        assertTrue(sameDeposit is CreateCustomerDepositTransferResult.ValidationFailure)

        val blankReason = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, seed.sourceDepositId, seed.destinationDepositId, 1000L, "   ", "k4")
        )
        assertTrue(blankReason is CreateCustomerDepositTransferResult.ValidationFailure)

        val blankKey = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, seed.sourceDepositId, seed.destinationDepositId, 1000L, "Reason", "  ")
        )
        assertTrue(blankKey is CreateCustomerDepositTransferResult.ValidationFailure)

        val missingDeposit = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, seed.sourceDepositId, "dep-nonexistent", 1000L, "Reason", "k5")
        )
        assertTrue(missingDeposit is CreateCustomerDepositTransferResult.DepositNotFound)

        val inactiveDeposit = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(seed.businessId, closedDeposit, seed.destinationDepositId, 1000L, "Reason", "k6")
        )
        assertTrue(inactiveDeposit is CreateCustomerDepositTransferResult.DepositInactive)

        assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(seed.businessId))
    }

    @Test
    fun `X20-09 G3 allocator failure (exhausted sentinel or invalid timezone) leaves zero D17 headers`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        // 1. Exhausted sequence sentinel in G3
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO document_number_sequences (
                id, business_id, document_type, period_key, prefix,
                next_number, padding_length, reset_policy, updated_at
            ) VALUES (?, ?, 'DEPOSIT_TRANSFER', '', 'DTR', ?, 6, 'NEVER', ?)
            """.trimIndent(),
            arrayOf("seq-exhausted", seed.businessId, Long.MAX_VALUE, DepositTransferTestFixture.DEFAULT_CREATED_AT)
        )

        val exhausted = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 15_000L,
                reason = "Exhausted sequence",
                idempotencyKey = "idem-exhausted"
            )
        )
        assertEquals(
            CustomerDepositTransferTransactionFailureReason.G3_ALLOCATION_FAILED,
            (exhausted as CreateCustomerDepositTransferResult.TransactionFailure).reason
        )
        assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

        // 2. Invalid business timezone on a fresh tenant
        val badTzSeed = seedStandardTenant(db)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE businesses SET business_timezone = 'Invalid/Timezone' WHERE id = ?",
            arrayOf(badTzSeed.businessId)
        )
        sessionStore.markAuthenticated(badTzSeed.businessId, badTzSeed.ownerId, UserRole.OWNER, badTzSeed.sessionId)
        val badTzResult = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = badTzSeed.businessId,
                sourceDepositId = badTzSeed.sourceDepositId,
                destinationDepositId = badTzSeed.destinationDepositId,
                amount = 15_000L,
                reason = "Bad timezone",
                idempotencyKey = "idem-bad-tz"
            )
        )
        assertEquals(
            CustomerDepositTransferTransactionFailureReason.G3_ALLOCATION_FAILED,
            (badTzResult as CreateCustomerDepositTransferResult.TransactionFailure).reason
        )
        assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(badTzSeed.businessId))
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(badTzSeed.businessId))

        // 3. Pre-existing mismatched G3 config row for DEPOSIT_TRANSFER (must not fall back or override)
        val mismatchSeed = seedStandardTenant(db)
        sessionStore.markAuthenticated(mismatchSeed.businessId, mismatchSeed.ownerId, UserRole.OWNER, mismatchSeed.sessionId)
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO document_number_sequences (
                id, business_id, document_type, period_key, prefix,
                next_number, padding_length, reset_policy, updated_at
            ) VALUES (?, ?, 'DEPOSIT_TRANSFER', '', 'ORD', 1, 6, 'NEVER', ?)
            """.trimIndent(),
            arrayOf("seq-mismatch-prefix", mismatchSeed.businessId, DepositTransferTestFixture.DEFAULT_CREATED_AT)
        )
        val mismatchResult = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = mismatchSeed.businessId,
                sourceDepositId = mismatchSeed.sourceDepositId,
                destinationDepositId = mismatchSeed.destinationDepositId,
                amount = 15_000L,
                reason = "Mismatched G3 prefix",
                idempotencyKey = "idem-mismatch-prefix"
            )
        )
        assertEquals(
            CustomerDepositTransferTransactionFailureReason.G3_ALLOCATION_FAILED,
            (mismatchResult as CreateCustomerDepositTransferResult.TransactionFailure).reason
        )
        assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(mismatchSeed.businessId))
    }

    @Test
    fun `X20-11 direct allocator call outside Room tx fails and repository runs G3 + D17 inside active Room tx`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        var outsideThrew = false
        try {
            allocator.allocateNextDepositTransferNumber(seed.businessId, clockMillis.get())
        } catch (_: TransactionRequiredException) {
            outsideThrew = true
        }
        assertTrue("Direct G3 allocation outside transaction must throw TransactionRequiredException", outsideThrew)

        val afterG3InTx = AtomicBoolean(false)
        val afterInsertInTx = AtomicBoolean(false)
        val inspectedRepo = CustomerDepositTransferRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            utcTimeProvider = { clockMillis.get() },
            failureInjectionHook = { checkpoint ->
                when (checkpoint) {
                    DepositTransferWriteCheckpoint.BEFORE_VERIFIED_LEASE -> Unit
                    DepositTransferWriteCheckpoint.AFTER_G3_ALLOCATION -> afterG3InTx.set(db.inTransaction())
                    DepositTransferWriteCheckpoint.AFTER_TRANSFER_INSERT -> afterInsertInTx.set(db.inTransaction())
                }
            }
        )

        val result = inspectedRepo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 20_000L,
                reason = "Verify active transaction",
                idempotencyKey = "idem-x20-11"
            )
        )
        assertTrue(result is CreateCustomerDepositTransferResult.Created)
        assertTrue(afterG3InTx.get())
        assertTrue(afterInsertInTx.get())
        assertFalse(db.inTransaction())
    }

    @Test
    fun `DEC-163 config 1-5 enforces DTR prefix, 6 padding, NEVER policy, non-overridable request, and separation from ORDER defaults`() = runBlocking {
        val seed = seedStandardTenant(db)
        sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

        // 1-3: Create first transfer in Dec 2026 and second transfer in Jan 2027 (crosses month & year boundary)
        clockMillis.set(Instant.parse("2026-12-31T16:59:59Z").toEpochMilli()) // 2026-12-31 23:59:59+07:00
        val decTransfer = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 10_000L,
                reason = "End of year",
                idempotencyKey = "idem-cfg-dec"
            )
        ) as CreateCustomerDepositTransferResult.Created

        clockMillis.set(Instant.parse("2026-12-31T17:00:00Z").toEpochMilli()) // 2027-01-01 00:00:00+07:00
        val janTransfer = repo.createTransferHeader(
            CreateCustomerDepositTransferRequest(
                businessId = seed.businessId,
                sourceDepositId = seed.sourceDepositId,
                destinationDepositId = seed.destinationDepositId,
                amount = 10_000L,
                reason = "New year",
                idempotencyKey = "idem-cfg-jan"
            )
        ) as CreateCustomerDepositTransferResult.Created

        assertEquals("DTR", decTransfer.allocatedNumber.effectivePrefix)
        assertEquals(6, decTransfer.allocatedNumber.paddingLength)
        assertEquals(SequenceResetPolicy.NEVER, decTransfer.allocatedNumber.resetPolicy)
        assertEquals("", decTransfer.allocatedNumber.periodKey)
        assertEquals("DTR-000001", decTransfer.transfer.transferNumber)
        // NEVER does not reset across month/year boundaries
        assertEquals("DTR-000002", janTransfer.transfer.transferNumber)

        val dtrRows = db.documentNumberSequenceDao().getByBusinessAndTypeSync(
            businessId = seed.businessId,
            documentType = DocumentType.DEPOSIT_TRANSFER.name
        )
        assertEquals(1, dtrRows.size)
        assertEquals("DTR", dtrRows.single().prefix)
        assertEquals(6, dtrRows.single().paddingLength)
        assertEquals("NEVER", dtrRows.single().resetPolicy)
        assertEquals("", dtrRows.single().periodKey)
        assertEquals(3L, dtrRows.single().nextNumber)

        // 4: Request model exposes no numbering override fields (prefix, padding, resetPolicy)
        val requestProps = CreateCustomerDepositTransferRequest::class.java.declaredFields
            .filter { !it.isSynthetic && !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()
        assertEquals(
            setOf("businessId", "sourceDepositId", "destinationDepositId", "amount", "reason", "idempotencyKey"),
            requestProps
        )
        assertEquals("DTR", DocumentNumberDefaults.DEPOSIT_TRANSFER_PREFIX)
        assertEquals(6, DocumentNumberDefaults.DEPOSIT_TRANSFER_PADDING_LENGTH)
        assertEquals(SequenceResetPolicy.NEVER, DocumentNumberDefaults.DEPOSIT_TRANSFER_RESET_POLICY)

        // 5: DEPOSIT_TRANSFER does NOT use ORDER defaults (ORD / MONTHLY / YYYY-MM)
        val orderAllocated = db.runInTransaction<com.nizamkhadijah.laundrymanagement.domain.model.AllocatedDocumentNumber> {
            allocator.allocateNextOrderNumber(seed.businessId, clockMillis.get())
        }
        assertEquals("ORD-202701-000001", orderAllocated.formattedNumber)
        assertEquals("ORD", orderAllocated.effectivePrefix)
        assertEquals(SequenceResetPolicy.MONTHLY, orderAllocated.resetPolicy)
        assertEquals("2027-01", orderAllocated.periodKey)
    }
}

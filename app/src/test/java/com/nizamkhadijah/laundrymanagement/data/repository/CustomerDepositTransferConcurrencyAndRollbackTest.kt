package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.deleteDbFiles
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.isolatedDbName
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.openFileBackedDb
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedStandardTenant
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferRequest
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferResult
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferStatus
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerDepositTransferConcurrencyAndRollbackTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `X20-04 failure after G3 allocation and failure after D17 insert roll back both G3 counter and D17 header`() = runBlocking {
        val db = openInMemoryDb(context)
        try {
            val seed = seedStandardTenant(db)
            val sessionStore = ProcessAuthSessionStore().apply {
                markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)
            }
            val allocator = DocumentNumberSequenceAllocator(db)
            val fixedTime = Instant.parse("2026-06-15T10:00:00Z").toEpochMilli()

            // Case A: Failure AFTER_G3_ALLOCATION (before D17 insert)
            val failAfterG3Repo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime },
                failureInjectionHook = { cp ->
                    if (cp == DepositTransferWriteCheckpoint.AFTER_G3_ALLOCATION) {
                        throw IllegalStateException("Injected failure after G3 allocation")
                    }
                }
            )
            val resA = failAfterG3Repo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 30_000L,
                    reason = "Fail after G3",
                    idempotencyKey = "idem-fail-g3"
                )
            )
            assertEquals(
                CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                (resA as CreateCustomerDepositTransferResult.TransactionFailure).reason
            )
            assertNull(
                db.documentNumberSequenceDao().getByKeySync(seed.businessId, DocumentType.DEPOSIT_TRANSFER.name, "")
            )
            assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

            // Case B: Failure AFTER_TRANSFER_INSERT (before commit)
            val failAfterInsertRepo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime },
                failureInjectionHook = { cp ->
                    if (cp == DepositTransferWriteCheckpoint.AFTER_TRANSFER_INSERT) {
                        throw IllegalStateException("Injected failure after D17 insert")
                    }
                }
            )
            val resB = failAfterInsertRepo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 30_000L,
                    reason = "Fail after insert",
                    idempotencyKey = "idem-fail-insert"
                )
            )
            assertEquals(
                CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                (resB as CreateCustomerDepositTransferResult.TransactionFailure).reason
            )
            assertNull(
                db.documentNumberSequenceDao().getByKeySync(seed.businessId, DocumentType.DEPOSIT_TRANSFER.name, "")
            )
            assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

            // Case C: Session cleared right before commit rolls back both G3 and D17
            val failOnClearedSessionRepo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime },
                failureInjectionHook = { cp ->
                    if (cp == DepositTransferWriteCheckpoint.AFTER_TRANSFER_INSERT) {
                        sessionStore.clear()
                    }
                }
            )
            val resC = failOnClearedSessionRepo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 30_000L,
                    reason = "Session invalidated pre-commit",
                    idempotencyKey = "idem-fail-lease"
                )
            )
            assertEquals(
                CustomerDepositTransferAuthFailureReason.UNAUTHENTICATED_SESSION,
                (resC as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
            )
            assertNull(
                db.documentNumberSequenceDao().getByKeySync(seed.businessId, DocumentType.DEPOSIT_TRANSFER.name, "")
            )
            assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

            // Subsequent valid commit STILL starts cleanly at DTR-000001
            sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)
            val cleanRepo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime }
            )
            val clean = cleanRepo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 30_000L,
                    reason = "Clean commit after rollbacks",
                    idempotencyKey = "idem-clean-after-rollback"
                )
            ) as CreateCustomerDepositTransferResult.Created
            assertEquals("DTR-000001", clean.transfer.transferNumber)
        } finally {
            db.close()
        }
    }

    @Test
    fun `X20-04b rollback on pre-existing G3 sequence preserves next_number 7 across pre-insert and pre-commit failures`() = runBlocking {
        val db = openInMemoryDb(context)
        try {
            val seed = seedStandardTenant(db)
            val sessionStore = ProcessAuthSessionStore().apply {
                markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)
            }
            val allocator = DocumentNumberSequenceAllocator(db)
            val fixedTime = Instant.parse("2026-06-15T10:00:00Z").toEpochMilli()

            // Seed pre-existing G3 DEPOSIT_TRANSFER sequence with next_number = 7
            db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO document_number_sequences (
                    id, business_id, document_type, period_key, prefix,
                    next_number, padding_length, reset_policy, updated_at
                ) VALUES (?, ?, 'DEPOSIT_TRANSFER', '', 'DTR', 7, 6, 'NEVER', ?)
                """.trimIndent(),
                arrayOf("seq-existing-7", seed.businessId, fixedTime)
            )

            // 1. Inject failure AFTER_G3_ALLOCATION (before D17 insert)
            val failAfterG3Repo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime },
                failureInjectionHook = { cp ->
                    if (cp == DepositTransferWriteCheckpoint.AFTER_G3_ALLOCATION) {
                        throw IllegalStateException("Injected failure after G3 allocation on existing sequence")
                    }
                }
            )
            val resAfterG3 = failAfterG3Repo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 40_000L,
                    reason = "Rollback existing sequence after G3",
                    idempotencyKey = "idem-existing-seq-fail-g3"
                )
            )
            assertEquals(
                CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                (resAfterG3 as CreateCustomerDepositTransferResult.TransactionFailure).reason
            )
            val seqAfterG3Fail = db.documentNumberSequenceDao().getByKeySync(
                seed.businessId,
                DocumentType.DEPOSIT_TRANSFER.name,
                ""
            )
            assertNotNull(seqAfterG3Fail)
            assertEquals(7L, seqAfterG3Fail!!.nextNumber)
            assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

            // 2. Inject failure AFTER_TRANSFER_INSERT (after D17 insert, before commit)
            val failAfterInsertRepo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime },
                failureInjectionHook = { cp ->
                    if (cp == DepositTransferWriteCheckpoint.AFTER_TRANSFER_INSERT) {
                        throw IllegalStateException("Injected failure after D17 insert on existing sequence")
                    }
                }
            )
            val resAfterInsert = failAfterInsertRepo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 40_000L,
                    reason = "Rollback existing sequence after D17 insert",
                    idempotencyKey = "idem-existing-seq-fail-insert"
                )
            )
            assertEquals(
                CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                (resAfterInsert as CreateCustomerDepositTransferResult.TransactionFailure).reason
            )
            val seqAfterInsertFail = db.documentNumberSequenceDao().getByKeySync(
                seed.businessId,
                DocumentType.DEPOSIT_TRANSFER.name,
                ""
            )
            assertNotNull(seqAfterInsertFail)
            assertEquals(7L, seqAfterInsertFail!!.nextNumber)
            assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

            // 3. Subsequent clean commit consumes 7 -> DTR-000007 and advances next_number to 8
            val cleanRepo = CustomerDepositTransferRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = allocator,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                utcTimeProvider = { fixedTime }
            )
            val clean = cleanRepo.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 40_000L,
                    reason = "Clean commit after existing sequence rollbacks",
                    idempotencyKey = "idem-existing-seq-clean"
                )
            ) as CreateCustomerDepositTransferResult.Created
            assertEquals("DTR-000007", clean.transfer.transferNumber)
            val seqAfterClean = db.documentNumberSequenceDao().getByKeySync(
                seed.businessId,
                DocumentType.DEPOSIT_TRANSFER.name,
                ""
            )!!
            assertEquals(8L, seqAfterClean.nextNumber)
            assertEquals(1, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
        } finally {
            db.close()
        }
    }

    @Test
    fun `X20-05 concurrent distinct requests allocate strictly unique sequential numbers with no lost writes`() = runBlocking {
        val dbName = isolatedDbName("x20_conc_distinct")
        try {
            val db = openFileBackedDb(context, dbName)
            try {
                val seed = seedStandardTenant(db)
                val sessionStore = ProcessAuthSessionStore().apply {
                    markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)
                }
                val repo = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { 1767225600000L }
                )

                val totalRequests = 12
                val startGate = CountDownLatch(1)
                val readyLatch = CountDownLatch(totalRequests)

                val jobs = (1..totalRequests).map { idx ->
                    async(Dispatchers.IO) {
                        readyLatch.countDown()
                        assertTrue(startGate.await(10, TimeUnit.SECONDS))
                        repo.createTransferHeader(
                            CreateCustomerDepositTransferRequest(
                                businessId = seed.businessId,
                                sourceDepositId = seed.sourceDepositId,
                                destinationDepositId = seed.destinationDepositId,
                                amount = 10_000L + idx,
                                reason = "Concurrent transfer #$idx",
                                idempotencyKey = "idem-conc-$idx"
                            )
                        )
                    }
                }

                assertTrue(readyLatch.await(10, TimeUnit.SECONDS))
                startGate.countDown()
                val results = jobs.awaitAll()

                val createdNumbers = results.map { res ->
                    assertTrue("Expected Created, got $res", res is CreateCustomerDepositTransferResult.Created)
                    (res as CreateCustomerDepositTransferResult.Created).transfer.transferNumber
                }.toSet()

                val expectedNumbers = (1..totalRequests).map { i ->
                    "DTR-${i.toString().padStart(6, '0')}"
                }.toSet()
                assertEquals(expectedNumbers, createdNumbers)
                assertEquals(totalRequests, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

                val seq = db.documentNumberSequenceDao().getByKeySync(seed.businessId, DocumentType.DEPOSIT_TRANSFER.name, "")!!
                assertEquals((totalRequests + 1).toLong(), seq.nextNumber)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `X20-06 concurrent same idempotencyKey requests produce exactly one header and one G3 number`() = runBlocking {
        val dbName = isolatedDbName("x20_conc_idem")
        try {
            val db = openFileBackedDb(context, dbName)
            try {
                val seed = seedStandardTenant(db)
                val sessionStore = ProcessAuthSessionStore().apply {
                    markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)
                }
                val allocator = DocumentNumberSequenceAllocator(db)
                // Use two separate repository instances sharing the same Room DB to exercise both
                // repository mutex serialization and SQLite-level uniqueness handling.
                val repoA = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = allocator,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { 1767225600000L }
                )
                val repoB = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = allocator,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { 1767225600000L }
                )

                val request = CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 88_000L,
                    reason = "Concurrent same idempotency key",
                    idempotencyKey = "idem-shared-key"
                )

                val totalRequests = 10
                val startGate = CountDownLatch(1)
                val readyLatch = CountDownLatch(totalRequests)

                val jobs = (0 until totalRequests).map { idx ->
                    async(Dispatchers.IO) {
                        readyLatch.countDown()
                        assertTrue(startGate.await(10, TimeUnit.SECONDS))
                        val targetRepo = if (idx % 2 == 0) repoA else repoB
                        targetRepo.createTransferHeader(request)
                    }
                }

                assertTrue(readyLatch.await(10, TimeUnit.SECONDS))
                startGate.countDown()
                val results = jobs.awaitAll()

                val createdCount = results.count { it is CreateCustomerDepositTransferResult.Created }
                val replayCount = results.count { it is CreateCustomerDepositTransferResult.IdempotentReplay }
                assertEquals(1, createdCount)
                assertEquals(totalRequests - 1, replayCount)

                val transferNumbers = results.map { res ->
                    when (res) {
                        is CreateCustomerDepositTransferResult.Created -> res.transfer.transferNumber
                        is CreateCustomerDepositTransferResult.IdempotentReplay -> res.transfer.transferNumber
                        else -> error("Unexpected result: $res")
                    }
                }.toSet()
                assertEquals(setOf("DTR-000001"), transferNumbers)

                assertEquals(1, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
                val seq = db.documentNumberSequenceDao().getByKeySync(seed.businessId, DocumentType.DEPOSIT_TRANSFER.name, "")!!
                assertEquals(2L, seq.nextNumber)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `X20-10 committed D17 header and G3 sequence persist across database close and reopen`() = runBlocking {
        val dbName = isolatedDbName("x20_reopen")
        try {
            var createdTransferId: String
            val seedBusinessId: String
            val seedOwnerId: String
            val seedSessionId: String
            val seedSrcDep: String
            val seedDstDep: String

            // First open: commit DTR-000001
            val db1 = openFileBackedDb(context, dbName)
            try {
                val seed = seedStandardTenant(db1)
                seedBusinessId = seed.businessId
                seedOwnerId = seed.ownerId
                seedSessionId = seed.sessionId
                seedSrcDep = seed.sourceDepositId
                seedDstDep = seed.destinationDepositId

                val sessionStore1 = ProcessAuthSessionStore().apply {
                    markAuthenticated(seedBusinessId, seedOwnerId, UserRole.OWNER, seedSessionId)
                }
                val repo1 = CustomerDepositTransferRepositoryImpl(
                    database = db1,
                    sessionStore = sessionStore1,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db1),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { 1767225600000L }
                )
                val first = repo1.createTransferHeader(
                    CreateCustomerDepositTransferRequest(
                        businessId = seedBusinessId,
                        sourceDepositId = seedSrcDep,
                        destinationDepositId = seedDstDep,
                        amount = 45_000L,
                        reason = "Persisted before close",
                        idempotencyKey = "idem-reopen-1"
                    )
                ) as CreateCustomerDepositTransferResult.Created
                createdTransferId = first.transfer.id
                assertEquals("DTR-000001", first.transfer.transferNumber)
            } finally {
                db1.close()
            }

            // Reopen database from disk
            val db2 = openFileBackedDb(context, dbName)
            try {
                val sessionStore2 = ProcessAuthSessionStore().apply {
                    markAuthenticated(seedBusinessId, seedOwnerId, UserRole.OWNER, seedSessionId)
                }
                val repo2 = CustomerDepositTransferRepositoryImpl(
                    database = db2,
                    sessionStore = sessionStore2,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db2),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { 1767225700000L }
                )

                val persisted = repo2.getTransferById(seedBusinessId, createdTransferId)
                assertNotNull(persisted)
                assertEquals("DTR-000001", persisted!!.transferNumber)
                assertEquals(CustomerDepositTransferStatus.PENDING, persisted.transferStatus)
                assertEquals(45_000L, persisted.amount)

                val seqBefore = db2.documentNumberSequenceDao().getByKeySync(
                    seedBusinessId,
                    DocumentType.DEPOSIT_TRANSFER.name,
                    ""
                )!!
                assertEquals(2L, seqBefore.nextNumber)

                // Replay after reopen must return old header without incrementing G3
                val replayAfterReopen = repo2.createTransferHeader(
                    CreateCustomerDepositTransferRequest(
                        businessId = seedBusinessId,
                        sourceDepositId = seedSrcDep,
                        destinationDepositId = seedDstDep,
                        amount = 45_000L,
                        reason = "Persisted before close",
                        idempotencyKey = "idem-reopen-1"
                    )
                )
                assertTrue(replayAfterReopen is CreateCustomerDepositTransferResult.IdempotentReplay)
                assertEquals(
                    "DTR-000001",
                    (replayAfterReopen as CreateCustomerDepositTransferResult.IdempotentReplay).transfer.transferNumber
                )

                // New request after reopen gets DTR-000002
                val second = repo2.createTransferHeader(
                    CreateCustomerDepositTransferRequest(
                        businessId = seedBusinessId,
                        sourceDepositId = seedSrcDep,
                        destinationDepositId = seedDstDep,
                        amount = 15_000L,
                        reason = "Second after reopen",
                        idempotencyKey = "idem-reopen-2"
                    )
                ) as CreateCustomerDepositTransferResult.Created
                assertEquals("DTR-000002", second.transfer.transferNumber)

                val seqAfter = db2.documentNumberSequenceDao().getByKeySync(
                    seedBusinessId,
                    DocumentType.DEPOSIT_TRANSFER.name,
                    ""
                )!!
                assertEquals(3L, seqAfter.nextNumber)
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `AppContainer wires customerDepositTransferRepository with shared database and sessionStore`() = runBlocking {
        val container = com.nizamkhadijah.laundrymanagement.di.AppContainer(context)
        try {
            val seed = seedStandardTenant(container.database)
            container.processAuthSessionStore.markAuthenticated(
                businessId = seed.businessId,
                userId = seed.ownerId,
                role = UserRole.OWNER,
                userSessionId = seed.sessionId
            )
            val result = container.customerDepositTransferRepository.createTransferHeader(
                CreateCustomerDepositTransferRequest(
                    businessId = seed.businessId,
                    sourceDepositId = seed.sourceDepositId,
                    destinationDepositId = seed.destinationDepositId,
                    amount = 12_000L,
                    reason = "AppContainer DI test",
                    idempotencyKey = "idem-appcontainer-${seed.businessId}"
                )
            )
            assertTrue(result is CreateCustomerDepositTransferResult.Created)
            assertEquals("DTR-000001", (result as CreateCustomerDepositTransferResult.Created).transfer.transferNumber)
        } finally {
            container.processAuthSessionStore.clear()
        }
    }
}

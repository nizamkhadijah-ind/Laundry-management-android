package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Mandatory M3-B5 test suite for E14 `partner_credit_transactions` (DEC-144) and
 * E15 `partner_credit_usage_allocations` (DEC-145).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E14E15CreditLedgerRepositoryTest {

    private val jcs = Rfc8785JcsCanonicalizer()

    private data class Harness(
        val db: AppDatabase,
        val lotRepo: RoomPartnerCreditLotRepository,
        val ledgerRepo: RoomPartnerCreditLedgerRepository,
        val keyId: String,
        val keyPair: KeyPair,
        val bizA: String,
        val bizB: String,
        val partnerA1: String,
        val partnerA2: String,
        val partnerB1: String,
        val orderA1: String,
        val orderA2: String,
        val orderA3: String,
        val orderB1: String,
        val grantNowUtcMillis: Long
    )

    private fun createHarness(dbName: String? = null): Harness {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = if (dbName == null) {
            PartnerTestSigningFixture.openInMemoryDb(context)
        } else {
            PartnerTestSigningFixture.openMigratedV8ToV9FileDb(context, dbName)
        }
        val writable = db.openHelper.writableDatabase
        writable.setForeignKeyConstraintsEnabled(true)

        val bizA = "biz-e14-a"
        val bizB = "biz-e14-b"
        val grantNow = E13TestSigningFixture.utcMillis(2025, 4, 1, 10, 0, 0)

        PartnerTestSigningFixture.seedBusiness(db, bizA, grantNow)
        PartnerTestSigningFixture.seedBusiness(db, bizB, grantNow)

        seedOrderChain(writable, bizA, "owner-a", "cust-a", listOf("order-a1", "order-a2", "order-a3"))
        seedOrderChain(writable, bizB, "owner-b", "cust-b", listOf("order-b1"))

        val h2KeyId = "h2-key-e14-test"
        val h2KeyPair = PartnerTestSigningFixture.generateKeyPair()
        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair)),
            clock = PartnerClock { grantNow }
        )
        val partnerA1 = (profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(bizA, "MITRA-A1", rowIdForInsert = "partner-a1")
        ) as PartnerProfileResult.Verified).value.id
        val partnerA2 = (profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(bizA, "MITRA-A2", rowIdForInsert = "partner-a2")
        ) as PartnerProfileResult.Verified).value.id
        val partnerB1 = (profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(bizB, "MITRA-B1", rowIdForInsert = "partner-b1")
        ) as PartnerProfileResult.Verified).value.id

        val grantKeyId = "e13-key-e14-test"
        val grantKeyPair = E13TestSigningFixture.generateKeyPair()
        val grantVerifier = E13TestSigningFixture.createGrantVerifier(
            pinnedKeys = mapOf(grantKeyId to grantKeyPair),
            jcs = jcs
        )
        val lotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = grantVerifier,
            clock = PartnerClock { grantNow }
        )
        val ledgerRepo = RoomPartnerCreditLedgerRepository(
            database = db,
            grantVerifier = grantVerifier
        )
        return Harness(
            db = db,
            lotRepo = lotRepo,
            ledgerRepo = ledgerRepo,
            keyId = grantKeyId,
            keyPair = grantKeyPair,
            bizA = bizA,
            bizB = bizB,
            partnerA1 = partnerA1,
            partnerA2 = partnerA2,
            partnerB1 = partnerB1,
            orderA1 = "order-a1",
            orderA2 = "order-a2",
            orderA3 = "order-a3",
            orderB1 = "order-b1",
            grantNowUtcMillis = grantNow
        )
    }

    private fun seedOrderChain(
        db: SupportSQLiteDatabase,
        bizId: String,
        ownerId: String,
        customerId: String,
        orderIds: List<String>
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")
        val payloadHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner', NULL, ?, ?, 'OWNER', 'ACTIVE', 1000, NULL, 0)
            """.trimIndent(),
            arrayOf(ownerId, bizId, hash.pinHash, hash.pinSalt)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, ?, 'Pelanggan', 'pelanggan', NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1000, 1000)
            """.trimIndent(),
            arrayOf(customerId, bizId, "PEL-$bizId")
        )
        orderIds.forEachIndexed { idx, orderId ->
            val seq = idx + 1
            db.execSQL(
                """
                INSERT INTO orders (
                    id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                    order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                    estimated_completion_at, actual_completed_at, handed_over_at, notes,
                    created_by_user_id, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, 'RECEIVED', 'UNPAID', 10000, 0, 0, 10000, NULL, NULL, NULL, NULL, ?, 1000, 1000)
                """.trimIndent(),
                arrayOf(orderId, bizId, customerId, "ORD-202504-00000$seq", "idem-$orderId", payloadHex, ownerId)
            )
        }
    }

    private fun ingestSignedLot(
        h: Harness,
        lotId: String = "lot-${UUID.randomUUID()}",
        businessId: String = h.bizA,
        partnerProfileId: String = h.partnerA1,
        grantReferenceId: String = "grant-$lotId",
        creditsGranted: Long = 3L,
        grantedAt: Long = h.grantNowUtcMillis
    ): PartnerCreditLot {
        val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)
        val rawPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = grantReferenceId,
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            creditsGranted = creditsGranted,
            grantedAt = grantedAt,
            expiresAt = expiresAt
        )
        val envelope = E13TestSigningFixture.buildSignedGrantEnvelope(
            expectedBusinessId = businessId,
            expectedPartnerProfileId = partnerProfileId,
            rawGrantPayloadJson = rawPayload,
            keyId = h.keyId,
            keyPair = h.keyPair,
            expectedColumns = E13ExpectedLotColumns(
                businessId = businessId,
                partnerProfileId = partnerProfileId,
                grantReferenceId = grantReferenceId,
                creditsGranted = creditsGranted,
                grantedAt = grantedAt,
                expiresAt = expiresAt
            ),
            rowIdForInsert = lotId
        )
        return (h.lotRepo.ingestSignedGrant(envelope) as E13CreditLotResult.Verified).value.lot
    }

    private inline fun assertConstraintRejected(label: String, block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue("Expected SQLiteConstraintException for [$label]", rejected)
    }

    private fun cleanupDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    // ==================== A. E14 Positif ====================

    @Test
    fun `A E14 positive USE OUT 1 credit tied to valid lot and order succeeds inside active tx`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-a1", creditsGranted = 2L)
            val txTime = lot.grantedAt + 60_000L

            val outcome = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest(
                        transactionId = "tx-a1",
                        businessId = h.bizA,
                        partnerProfileId = h.partnerA1,
                        creditLotId = lot.id,
                        sourceOrderId = h.orderA1,
                        createdAtUtcMillis = txTime
                    )
                )
            })

            assertTrue("Expected Verified outcome, got $outcome", outcome is E14E15LedgerResult.Verified)
            val recorded = (outcome as E14E15LedgerResult.Verified).value
            assertTrue(recorded is E14UseOutcome.Recorded)
            assertEquals("tx-a1", recorded.transaction.id)
            assertEquals(E14CreditTransactionType.USE, recorded.transaction.transactionType)
            assertEquals(E14CreditDirection.OUT, recorded.transaction.direction)
            assertEquals(1L, recorded.transaction.credits)
            assertEquals(lot.id, recorded.transaction.creditLotId)
            assertEquals(h.orderA1, recorded.transaction.sourceOrderId)
            assertNull(recorded.transaction.referenceTransactionId)
            assertNull(recorded.transaction.centralApprovalId)

            val readByOrder = (h.ledgerRepo.getUseTransactionByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value
            assertEquals(recorded.transaction, readByOrder)
            val readById = (h.ledgerRepo.getTransactionById(h.bizA, "tx-a1") as E14E15LedgerResult.Verified).value
            assertEquals(recorded.transaction, readById)
            val partnerList = (h.ledgerRepo.listTransactionsForPartner(h.bizA, h.partnerA1) as E14E15LedgerResult.Verified).value
            assertEquals(listOf(recorded.transaction), partnerList)

            // Cross-business read returns null (tenant isolated)
            val crossRead = (h.ledgerRepo.getTransactionById(h.bizB, "tx-a1") as E14E15LedgerResult.Verified).value
            assertNull(crossRead)
        } finally {
            h.db.close()
        }
    }

    // ==================== B. E14 Negatif ====================

    @Test
    fun `B E14 rejects non-USE types, wrong direction, non-1 credits, null lot or order, non-null ref or approval, and tenant or lot violations`() {
        val h = createHarness()
        try {
            val lotA1 = ingestSignedLot(h, lotId = "lot-a1", creditsGranted = 2L)
            val lotA2Partner2 = ingestSignedLot(h, lotId = "lot-a2-p2", partnerProfileId = h.partnerA2, creditsGranted = 2L)
            val lotB1 = ingestSignedLot(h, lotId = "lot-b1", businessId = h.bizB, partnerProfileId = h.partnerB1, creditsGranted = 2L)
            val validTime = lotA1.grantedAt + 1_000L

            val base = RecordPartnerCreditUseRequest(
                transactionId = "tx-neg",
                businessId = h.bizA,
                partnerProfileId = h.partnerA1,
                creditLotId = lotA1.id,
                sourceOrderId = h.orderA1,
                createdAtUtcMillis = validTime
            )

            // Non-USE transaction types
            listOf("GRANT", "EXPIRE", "RESTORE", "EXCHANGE", "REVERSAL", "BOGUS", "").forEach { badType ->
                val res = h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseTransactionInActiveTx(
                        base.copy(transactionId = "tx-type-$badType", transactionTypeRaw = badType)
                    )
                })
                assertTrue(
                    "Type '$badType' must be rejected",
                    res is E14E15LedgerResult.Rejected && res.failure is E14E15LedgerFailure.UnsupportedTransactionType
                )
            }

            // Direction != OUT
            listOf("IN", "SIDEWAYS", "").forEach { badDir ->
                val res = h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseTransactionInActiveTx(
                        base.copy(transactionId = "tx-dir-$badDir", directionRaw = badDir)
                    )
                })
                assertTrue(
                    "Direction '$badDir' must be rejected",
                    res is E14E15LedgerResult.Rejected && res.failure is E14E15LedgerFailure.InvalidDirection
                )
            }

            // Credits != 1
            listOf(0L, -1L, 2L).forEach { badCredits ->
                val res = h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseTransactionInActiveTx(
                        base.copy(transactionId = "tx-cred-$badCredits", credits = badCredits)
                    )
                })
                assertTrue(
                    "Credits $badCredits must be rejected",
                    res is E14E15LedgerResult.Rejected && res.failure is E14E15LedgerFailure.InvalidCreditsAmount
                )
            }

            // Null / blank credit_lot_id or source_order_id
            listOf(null, "", "   ").forEach { blank ->
                val resLot = h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(creditLotId = blank))
                })
                assertTrue(resLot is E14E15LedgerResult.Rejected && resLot.failure is E14E15LedgerFailure.InvalidInput)

                val resOrder = h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(sourceOrderId = blank))
                })
                assertTrue(resOrder is E14E15LedgerResult.Rejected && resOrder.failure is E14E15LedgerFailure.InvalidInput)
            }

            // Non-null reference_transaction_id or central_approval_id (normal USE needs no central approval)
            val resRef = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(referenceTransactionId = "tx-prev"))
            })
            assertTrue(resRef is E14E15LedgerResult.Rejected && resRef.failure is E14E15LedgerFailure.UnexpectedReferenceTransaction)

            val resApproval = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(centralApprovalId = "appr-1"))
            })
            assertTrue(resApproval is E14E15LedgerResult.Rejected && resApproval.failure is E14E15LedgerFailure.UnexpectedCentralApprovalId)

            // Cross-business isolation: business missing, lot from bizB, order from bizB, partner from bizB
            val resMissingBiz = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(businessId = "biz-unknown"))
            })
            assertTrue(resMissingBiz is E14E15LedgerResult.Rejected && resMissingBiz.failure is E14E15LedgerFailure.BusinessNotFound)

            val resCrossLot = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(creditLotId = lotB1.id))
            })
            assertTrue(resCrossLot is E14E15LedgerResult.Rejected && resCrossLot.failure is E14E15LedgerFailure.CreditLotNotFound)

            val resCrossOrder = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(sourceOrderId = h.orderB1))
            })
            assertTrue(resCrossOrder is E14E15LedgerResult.Rejected && resCrossOrder.failure is E14E15LedgerFailure.OrderNotFound)

            val resWrongPartner = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(creditLotId = lotA2Partner2.id))
            })
            assertTrue(resWrongPartner is E14E15LedgerResult.Rejected && resWrongPartner.failure is E14E15LedgerFailure.PartnerMismatch)

            // Expired at createdAt
            val resExpiredAtTime = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(base.copy(createdAtUtcMillis = lotA1.expiresAt))
            })
            assertTrue(
                resExpiredAtTime is E14E15LedgerResult.Rejected &&
                    resExpiredAtTime.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resExpiredAtTime.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotExpired
            )

            // Zero rows persisted after all negative checks
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizB))
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `B2 E14 rejects EXPIRED, DEPLETED, and signature-tampered E13 credit lots`() {
        val h = createHarness()
        try {
            val lotDepleted = ingestSignedLot(h, lotId = "lot-dep", creditsGranted = 1L)
            val lotExpired = ingestSignedLot(h, lotId = "lot-exp", creditsGranted = 2L)
            val lotTampered = ingestSignedLot(h, lotId = "lot-tamp", creditsGranted = 2L)

            val writable = h.db.openHelper.writableDatabase
            // Deplete lotDepleted via repository active-tx E13 credit consumption
            val depletedRes = h.db.runInTransaction(Callable {
                h.lotRepo.consumeOneCreditInActiveTx(h.bizA, h.partnerA1, lotDepleted.id, lotDepleted.grantedAt + 10L)
            })
            assertTrue(depletedRes is E13CreditLotResult.Verified)
            // Mark lotExpired as EXPIRED
            writable.execSQL("UPDATE partner_credit_lots SET status = 'EXPIRED' WHERE id = ?", arrayOf(lotExpired.id))
            // Tamper with grant_signature on lotTampered (E13 lots disallow update on claims/credits, wait: signature trigger? Let's test via SQL insert with bad signature)
            val badSigEntity = h.db.partnerCreditLotDao().getByIdInBusinessSync(h.bizA, lotTampered.id)!!
                .copy(
                    id = "lot-forged-sig",
                    grantReferenceId = "grant-forged-sig",
                    grantSignature = "Zm9yZ2VkLXNpZ25hdHVyZQ=="
                )
            E13TestSigningFixture.insertCreditLotSql(writable, badSigEntity)

            val resDep = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-dep", h.bizA, h.partnerA1, lotDepleted.id, h.orderA1, createdAtUtcMillis = lotDepleted.grantedAt + 100L)
                )
            })
            assertTrue(
                resDep is E14E15LedgerResult.Rejected &&
                    resDep.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resDep.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotDepleted
            )

            val resExp = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-exp", h.bizA, h.partnerA1, lotExpired.id, h.orderA1, createdAtUtcMillis = lotExpired.grantedAt + 100L)
                )
            })
            assertTrue(resExp is E14E15LedgerResult.Rejected && resExp.failure is E14E15LedgerFailure.CreditLotIneligible)

            val resForged = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-forged", h.bizA, h.partnerA1, "lot-forged-sig", h.orderA1, createdAtUtcMillis = lotTampered.grantedAt + 100L)
                )
            })
            assertTrue(resForged is E14E15LedgerResult.Rejected && resForged.failure is E14E15LedgerFailure.CreditLotIntegrityInvalid)
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
        } finally {
            h.db.close()
        }
    }

    // ==================== C. E14 Duplikasi & Immutability ====================

    @Test
    fun `C E14 rejects duplicate USE for same order and DB triggers block UPDATE and DELETE`() {
        val h = createHarness()
        try {
            val lot1 = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 3L)
            val lot2 = ingestSignedLot(h, lotId = "lot-2", creditsGranted = 3L)
            val t = lot1.grantedAt + 100L

            val first = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest(
                        transactionId = "tx-1",
                        allocationId = "alloc-1",
                        businessId = h.bizA,
                        partnerProfileId = h.partnerA1,
                        creditLotId = lot1.id,
                        sourceOrderId = h.orderA1,
                        createdAtUtcMillis = t
                    )
                )
            })
            assertTrue(first is E14E15LedgerResult.Verified)

            // Conflicting second USE for same order
            val second = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest(
                        transactionId = "tx-2",
                        businessId = h.bizA,
                        partnerProfileId = h.partnerA1,
                        creditLotId = lot2.id,
                        sourceOrderId = h.orderA1,
                        createdAtUtcMillis = t + 10L
                    )
                )
            })
            assertTrue(second is E14E15LedgerResult.Rejected && second.failure is E14E15LedgerFailure.DuplicateOrderCreditUse)

            // Append-only triggers
            val writable = h.db.openHelper.writableDatabase
            assertConstraintRejected("E14 UPDATE forbidden") {
                writable.execSQL("UPDATE partner_credit_transactions SET credits = 2 WHERE id = ?", arrayOf("tx-1"))
            }
            assertConstraintRejected("E14 DELETE forbidden") {
                writable.execSQL("DELETE FROM partner_credit_transactions WHERE id = ?", arrayOf("tx-1"))
            }
        } finally {
            h.db.close()
        }
    }

    // ==================== D. E15 Positif ====================

    @Test
    fun `D E15 positive allocation links tx, lot, and order with 1 credit and updates lot allocation sum`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 2L)
            val t = lot.grantedAt + 500L

            val res = h.db.runInTransaction(Callable {
                val u = h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-1", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                )
                assertTrue(u is E14E15LedgerResult.Verified)
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-1", h.bizA, "tx-1", lot.id, h.orderA1, creditsUsed = 1L, createdAtUtcMillis = t)
                )
            })
            assertTrue(res is E14E15LedgerResult.Verified && res.value is E15AllocationOutcome.Recorded)
            val alloc = (res as E14E15LedgerResult.Verified).value.allocation
            assertEquals("alloc-1", alloc.id)
            assertEquals(1L, alloc.creditsUsed)
            assertEquals("tx-1", alloc.creditTransactionId)
            assertEquals(lot.id, alloc.creditLotId)
            assertEquals(h.orderA1, alloc.orderId)

            assertEquals(alloc, (h.ledgerRepo.getAllocationByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value)
            assertEquals(alloc, (h.ledgerRepo.getAllocationByTransaction(h.bizA, "tx-1") as E14E15LedgerResult.Verified).value)
            assertEquals(alloc, (h.ledgerRepo.getAllocationById(h.bizA, "alloc-1") as E14E15LedgerResult.Verified).value)
            assertEquals(1L, (h.ledgerRepo.sumAllocatedCreditsForLot(h.bizA, lot.id) as E14E15LedgerResult.Verified).value)

            // Cross-business read returns null
            assertNull((h.ledgerRepo.getAllocationById(h.bizB, "alloc-1") as E14E15LedgerResult.Verified).value)
        } finally {
            h.db.close()
        }
    }

    // ==================== E. E15 Negatif ====================

    @Test
    fun `E E15 rejects credits != 1, wrong tx, wrong lot, wrong order, wrong business, orphan allocations, and over-allocation`() {
        val h = createHarness()
        try {
            val lot1 = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 1L)
            val lot2 = ingestSignedLot(h, lotId = "lot-2", creditsGranted = 2L)
            val lotB = ingestSignedLot(h, lotId = "lot-b", businessId = h.bizB, partnerProfileId = h.partnerB1, creditsGranted = 2L)
            val t = lot1.grantedAt + 500L

            // Record complete pair on lot1 (capacity 1) and orderA1
            val ok = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-1", "alloc-1", h.bizA, h.partnerA1, lot1.id, h.orderA1, createdAtUtcMillis = t)
                )
            })
            assertTrue(ok is E14E15LedgerResult.Verified)

            // Insert valid E14 USE on orderA2 with lot2 so we can test mismatched E15 against tx-2
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-2", h.bizA, h.partnerA1, lot2.id, h.orderA2, createdAtUtcMillis = t)
                )
            })

            // credits_used != 1
            listOf(0L, -1L, 2L).forEach { badCredits ->
                val res = h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUsageAllocationInActiveTx(
                        RecordPartnerCreditAllocationRequest("alloc-bad-c-$badCredits", h.bizA, "tx-2", lot2.id, h.orderA2, creditsUsed = badCredits, createdAtUtcMillis = t)
                    )
                })
                assertTrue(res is E14E15LedgerResult.Rejected && res.failure is E14E15LedgerFailure.InvalidCreditsAmount)
            }

            // Orphan (tx missing)
            val orphanRes = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-orphan", h.bizA, "tx-nonexistent", lot2.id, h.orderA2, createdAtUtcMillis = t)
                )
            })
            assertTrue(orphanRes is E14E15LedgerResult.Rejected && orphanRes.failure is E14E15LedgerFailure.OrphanAllocationDetected)

            // Mismatched lot (pointing to lot1 instead of lot2)
            val wrongLot = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-wlot", h.bizA, "tx-2", lot1.id, h.orderA2, createdAtUtcMillis = t)
                )
            })
            assertTrue(wrongLot is E14E15LedgerResult.Rejected && wrongLot.failure is E14E15LedgerFailure.LotMismatch)

            // Mismatched order (orderA3 instead of orderA2)
            val wrongOrder = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-word", h.bizA, "tx-2", lot2.id, h.orderA3, createdAtUtcMillis = t)
                )
            })
            assertTrue(wrongOrder is E14E15LedgerResult.Rejected && wrongOrder.failure is E14E15LedgerFailure.OrderMismatch)

            // Cross-business isolation (bizB trying to allocate tx-2 from bizA)
            val wrongBiz = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-wbiz", h.bizB, "tx-2", lotB.id, h.orderB1, createdAtUtcMillis = t)
                )
            })
            assertTrue(wrongBiz is E14E15LedgerResult.Rejected && wrongBiz.failure is E14E15LedgerFailure.OrphanAllocationDetected)

            // Raw SQLite FK/trigger check for orphan & over-allocation on lot1
            val writable = h.db.openHelper.writableDatabase
            assertConstraintRejected("SQLite rejects orphan E15 allocation") {
                E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                    writable,
                    PartnerCreditUsageAllocationEntity("sql-orphan", h.bizA, "tx-missing", lot2.id, h.orderA2, 1L, t)
                )
            }
            // Insert E14 tx-3 on orderA3 pointing to lot1 (already allocated 1/1!) -> E15 must reject over-allocation
            E14E15TestSqlFixture.insertCreditTransactionSql(
                writable,
                PartnerCreditTransactionEntity("tx-3-sql", h.bizA, h.partnerA1, lot1.id, "USE", "OUT", 1L, h.orderA3, null, null, t)
            )
            assertConstraintRejected("SQLite trigger rejects E15 over-allocation beyond credits_granted") {
                E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                    writable,
                    PartnerCreditUsageAllocationEntity("alloc-over", h.bizA, "tx-3-sql", lot1.id, h.orderA3, 1L, t)
                )
            }
        } finally {
            h.db.close()
        }
    }

    // ==================== F. E15 Duplikasi & Immutability ====================

    @Test
    fun `F E15 rejects duplicate allocation per order or per tx and DB triggers block UPDATE and DELETE`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 3L)
            val t = lot.grantedAt + 100L

            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-1", "alloc-1", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                )
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-2", h.bizA, h.partnerA1, lot.id, h.orderA2, createdAtUtcMillis = t)
                )
            })

            // Second allocation targeting orderA1 even with tx-2 -> rejected
            val dupOrder = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-dup-ord", h.bizA, "tx-1", lot.id, h.orderA1, createdAtUtcMillis = t + 1)
                )
            })
            assertTrue(dupOrder is E14E15LedgerResult.Rejected && dupOrder.failure is E14E15LedgerFailure.DuplicateOrderAllocation)

            // Valid allocation on tx-2 + orderA2 first, then duplicate tx-2 allocation on another order rejected
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-2", h.bizA, "tx-2", lot.id, h.orderA2, createdAtUtcMillis = t)
                )
            })
            val dupTx = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-3", h.bizA, h.partnerA1, lot.id, h.orderA3, createdAtUtcMillis = t)
                )
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-dup-tx", h.bizA, "tx-2", lot.id, h.orderA2, createdAtUtcMillis = t + 5)
                )
            })
            assertTrue(dupTx is E14E15LedgerResult.Rejected && dupTx.failure is E14E15LedgerFailure.DuplicateOrderAllocation)

            // Append-only triggers
            val writable = h.db.openHelper.writableDatabase
            assertConstraintRejected("E15 UPDATE forbidden") {
                writable.execSQL("UPDATE partner_credit_usage_allocations SET credits_used = 2 WHERE id = ?", arrayOf("alloc-1"))
            }
            assertConstraintRejected("E15 DELETE forbidden") {
                writable.execSQL("DELETE FROM partner_credit_usage_allocations WHERE id = ?", arrayOf("alloc-1"))
            }
        } finally {
            h.db.close()
        }
    }

    // ==================== G. Pre-commit Cardinality ====================

    @Test
    fun `G pre-commit cardinality fails on E14 without E15, fails outside tx, passes on 1-to-1 pair, and rolls back caller tx`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 3L)
            val t = lot.grantedAt + 100L

            // Calling outside active tx is rejected
            val outsideTx = h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1)
            assertTrue(outsideTx is E14E15LedgerResult.Rejected && outsideTx.failure is E14E15LedgerFailure.MissingActiveTransaction)

            val outsideWrite = h.ledgerRepo.recordUseAndAllocationInActiveTx(
                RecordPartnerCreditUseAndAllocationRequest("tx-out", "alloc-out", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
            )
            assertTrue(outsideWrite is E14E15LedgerResult.Rejected && outsideWrite.failure is E14E15LedgerFailure.MissingActiveTransaction)

            // Insert E14 without E15 inside caller tx -> cardinality fails -> caller throws -> entire tx rolls back!
            val rollbackException = try {
                h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseTransactionInActiveTx(
                        RecordPartnerCreditUseRequest("tx-1", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                    ).getOrThrow()
                    h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1).getOrThrow()
                })
                null
            } catch (e: E14E15LedgerException) {
                e
            }
            assertNotNull(rollbackException)
            assertTrue(rollbackException!!.failure is E14E15LedgerFailure.IncompleteCreditLedgerPair)
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))

            // Now E14 + 1 valid E15 + pre-commit cardinality check succeeds
            val pair = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-1", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-1", h.bizA, "tx-1", lot.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(
                    businessId = h.bizA,
                    orderId = h.orderA1,
                    expectedTransactionId = "tx-1",
                    expectedCreditLotId = lot.id,
                    expectedPartnerProfileId = h.partnerA1
                ).getOrThrow()
            })
            assertEquals("tx-1", pair.transaction.id)
            assertEquals("alloc-1", pair.allocation.id)

            // Mismatch expected lot triggers cardinality/lot failure and rolls back if inside tx
            val mismatch = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(
                    businessId = h.bizA,
                    orderId = h.orderA1,
                    expectedCreditLotId = "other-lot"
                )
            })
            assertTrue(mismatch is E14E15LedgerResult.Rejected && mismatch.failure is E14E15LedgerFailure.LotMismatch)
        } finally {
            h.db.close()
        }
    }

    // ==================== H. Idempotency & Conflict ====================

    @Test
    fun `H identical retry is idempotent no-op, conflicting retry fails, and dangling E14 without E15 is never treated as success`() {
        val h = createHarness()
        try {
            val lot1 = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 1L)
            val lot2 = ingestSignedLot(h, lotId = "lot-2", creditsGranted = 2L)
            val t = lot1.grantedAt + 200L
            val req = RecordPartnerCreditUseAndAllocationRequest(
                transactionId = "tx-1",
                allocationId = "alloc-1",
                businessId = h.bizA,
                partnerProfileId = h.partnerA1,
                creditLotId = lot1.id,
                sourceOrderId = h.orderA1,
                createdAtUtcMillis = t
            )

            val first = h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req) })
            assertTrue(first is E14E15LedgerResult.Verified && first.value is E14E15PairedOutcome.Recorded)

            // Simulate lot1 already depleted by B6 after first commit -> exact same idempotent retry still returns IdempotentNoOp!
            val depletedRes = h.db.runInTransaction(Callable {
                h.lotRepo.consumeOneCreditInActiveTx(h.bizA, h.partnerA1, lot1.id, t)
            })
            assertTrue(depletedRes is E13CreditLotResult.Verified)
            val retry = h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req) })
            assertTrue("Expected IdempotentNoOp, got $retry", retry is E14E15LedgerResult.Verified && retry.value is E14E15PairedOutcome.IdempotentNoOp)
            assertEquals(1, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(1, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))

            // Conflicting retries for orderA1 (different lot, txId, allocId, createdAt)
            val conflictLot = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(req.copy(creditLotId = lot2.id))
            })
            assertTrue(conflictLot is E14E15LedgerResult.Rejected && conflictLot.failure is E14E15LedgerFailure.DuplicateOrderCreditUse)

            val conflictAlloc = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(req.copy(allocationId = "alloc-other"))
            })
            assertTrue(conflictAlloc is E14E15LedgerResult.Rejected && conflictAlloc.failure is E14E15LedgerFailure.DuplicateOrderAllocation)

            // Partial state: dangling E14 on orderA2 without E15 -> retry MUST fail, never IdempotentNoOp!
            E14E15TestSqlFixture.insertCreditTransactionSql(
                h.db.openHelper.writableDatabase,
                PartnerCreditTransactionEntity("tx-dangling", h.bizA, h.partnerA1, lot2.id, "USE", "OUT", 1L, h.orderA2, null, null, t)
            )
            val partialRetryPaired = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-dangling", "alloc-new", h.bizA, h.partnerA1, lot2.id, h.orderA2, createdAtUtcMillis = t)
                )
            })
            assertTrue(
                "Partial E14 without E15 must NOT be treated as success ($partialRetryPaired)",
                partialRetryPaired is E14E15LedgerResult.Rejected &&
                    partialRetryPaired.failure is E14E15LedgerFailure.IncompleteCreditLedgerPair
            )
            val partialRetryTxOnly = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-dangling", h.bizA, h.partnerA1, lot2.id, h.orderA2, createdAtUtcMillis = t)
                )
            })
            assertTrue(
                partialRetryTxOnly is E14E15LedgerResult.Rejected &&
                    partialRetryTxOnly.failure is E14E15LedgerFailure.IncompleteCreditLedgerPair
            )
        } finally {
            h.db.close()
        }
    }

    // ==================== I. Concurrency ====================

    @Test
    fun `I concurrent transactions racing on the same order yield at most 1 E14 USE and 1 E15 allocation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "m3b5_concurrency_${UUID.randomUUID()}.db"
        val db = androidx.room.Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        try {
            val writable = db.openHelper.writableDatabase
            writable.setForeignKeyConstraintsEnabled(true)
            val now = E13TestSigningFixture.utcMillis(2025, 4, 1, 10, 0, 0)
            PartnerTestSigningFixture.seedBusiness(db, "biz-conc", now)
            seedOrderChain(writable, "biz-conc", "owner-c", "cust-c", listOf("order-conc"))

            val h2KeyPair = PartnerTestSigningFixture.generateKeyPair()
            val profileRepo = RoomPerfumePartnerProfileRepository(
                database = db,
                syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf("h2" to h2KeyPair)),
                clock = PartnerClock { now }
            )
            val partnerId = (profileRepo.createPendingProfile(
                CreatePendingPartnerProfileRequest("biz-conc", "MITRA-CONC", rowIdForInsert = "partner-c")
            ) as PartnerProfileResult.Verified).value.id

            val grantKeyPair = E13TestSigningFixture.generateKeyPair()
            val grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf("g1" to grantKeyPair), jcs)
            val lotRepo = RoomPartnerCreditLotRepository(db, jcs, grantVerifier, clock = PartnerClock { now })
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(now)
            val payload = E13TestSigningFixture.buildE13GrantClaimsJson(
                grantReferenceId = "grant-conc",
                businessId = "biz-conc",
                partnerProfileId = partnerId,
                creditsGranted = 5L,
                grantedAt = now,
                expiresAt = expiresAt
            )
            val env = E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = "biz-conc",
                expectedPartnerProfileId = partnerId,
                rawGrantPayloadJson = payload,
                keyId = "g1",
                keyPair = grantKeyPair,
                rowIdForInsert = "lot-conc"
            )
            (lotRepo.ingestSignedGrant(env) as E13CreditLotResult.Verified)
            val ledgerRepo = RoomPartnerCreditLedgerRepository(db, grantVerifier)

            val workers = 4
            val startGate = CountDownLatch(1)
            val executor = Executors.newFixedThreadPool(workers)
            try {
                val futures = (1..workers).map { idx ->
                    executor.submit(Callable {
                        startGate.await(5, TimeUnit.SECONDS)
                        db.runInTransaction(Callable {
                            ledgerRepo.recordUseAndAllocationInActiveTx(
                                RecordPartnerCreditUseAndAllocationRequest(
                                    transactionId = "tx-conc-$idx",
                                    allocationId = "alloc-conc-$idx",
                                    businessId = "biz-conc",
                                    partnerProfileId = partnerId,
                                    creditLotId = "lot-conc",
                                    sourceOrderId = "order-conc",
                                    createdAtUtcMillis = now + idx
                                )
                            )
                        })
                    })
                }
                startGate.countDown()
                val results = futures.map { it.get(15, TimeUnit.SECONDS) }
                val successes = results.count { it is E14E15LedgerResult.Verified }
                val failures = results.count { it is E14E15LedgerResult.Rejected }

                assertEquals("Exactly 1 concurrent tx may succeed ($results)", 1, successes)
                assertEquals(workers - 1, failures)
                assertEquals(1, db.partnerCreditTransactionDao().countByBusinessSync("biz-conc"))
                assertEquals(1, db.partnerCreditUsageAllocationDao().countByBusinessSync("biz-conc"))
            } finally {
                executor.shutdownNow()
            }
        } finally {
            db.close()
            cleanupDbFiles(context, dbName)
        }
    }

    // ==================== J. Rollback, Fail-Closed Correction, & Migrated v8->v9 Parity ====================

    @Test
    fun `J failure between E14 and E15 rolls back caller tx completely leaving zero orphan or dangling rows`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 2L)
            val t = lot.grantedAt + 100L

            val error = try {
                h.db.runInTransaction {
                    h.ledgerRepo.recordUseTransactionInActiveTx(
                        RecordPartnerCreditUseRequest("tx-rb", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                    ).getOrThrow()
                    // Simulated B6 failure before E15
                    throw IllegalStateException("Simulated downstream order persistence failure")
                }
                null
            } catch (e: IllegalStateException) {
                e
            }
            assertNotNull(error)
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))

            // Even a subsequent retry for the same order succeeds cleanly because nothing leaked
            val afterRollback = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-rb", "alloc-rb", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                )
            })
            assertTrue(afterRollback is E14E15LedgerResult.Verified && afterRollback.value is E14E15PairedOutcome.Recorded)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `correction and reversal fail closed without central_approval_request_queue table or E14 E15 mutations`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-1", creditsGranted = 2L)
            val t = lot.grantedAt + 100L
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-1", "alloc-1", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                )
            })

            listOf(E14CreditTransactionType.RESTORE, E14CreditTransactionType.REVERSAL, E14CreditTransactionType.EXCHANGE).forEach { action ->
                val res = h.ledgerRepo.requestCreditCorrectionApproval(
                    CreditCorrectionApprovalRequest(
                        businessId = h.bizA,
                        partnerProfileId = h.partnerA1,
                        referenceTransactionId = "tx-1",
                        requestedAction = action,
                        reason = "Kasir salah input",
                        requestedAtUtcMillis = t + 1_000L
                    )
                )
                assertTrue(
                    "Correction action $action must fail closed",
                    res is E14E15LedgerResult.Rejected &&
                        res.failure is E14E15LedgerFailure.ApprovalQueueContractUnavailable
                )
            }
            assertEquals(1, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(1, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `migrated v8-to-v9 database preserves E14 E15 repository parity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "m3b5_migrated_parity_${UUID.randomUUID()}.db"
        val h = createHarness(dbName = dbName)
        try {
            val lot = ingestSignedLot(h, lotId = "lot-mig", creditsGranted = 2L)
            val t = lot.grantedAt + 500L

            val res = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-mig", "alloc-mig", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                )
            })
            assertTrue(res is E14E15LedgerResult.Verified && res.value is E14E15PairedOutcome.Recorded)
            val pair = (res as E14E15LedgerResult.Verified).value.pair
            assertEquals("tx-mig", pair.transaction.id)
            assertEquals("alloc-mig", pair.allocation.id)
            assertEquals(1L, (h.ledgerRepo.sumAllocatedCreditsForLot(h.bizA, lot.id) as E14E15LedgerResult.Verified).value)
            assertFalse(h.db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.moveToNext() })
        } finally {
            h.db.close()
            cleanupDbFiles(context, dbName)
        }
    }
}

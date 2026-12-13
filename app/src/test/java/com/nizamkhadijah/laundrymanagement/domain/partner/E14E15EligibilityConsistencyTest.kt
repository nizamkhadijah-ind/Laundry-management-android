package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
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
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.Callable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Targeted M3-B5 regression and consistency tests verifying that E14 (`recordUseTransactionInActiveTx`),
 * E15 (`recordUsageAllocationInActiveTx`), and pre-commit (`verifyPreCommitCardinalityInternal`)
 * share a single source of truth via [PartnerCreditLotEligibilityEvaluator.evaluateEligibility],
 * enforce full E13 rules (including DEPLETED, EXPIRED, expiry timestamp, tenant/partner matching),
 * preserve DEC-144/145 idempotency, and roll back cleanly on caller-owned transaction abort.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E14E15EligibilityConsistencyTest {

    private val jcs = Rfc8785JcsCanonicalizer()

    private data class Harness(
        val db: AppDatabase,
        val lotRepo: RoomPartnerCreditLotRepository,
        val ledgerRepo: RoomPartnerCreditLedgerRepository,
        val grantVerifier: PartnerCreditGrantVerifier,
        val keyId: String,
        val keyPair: KeyPair,
        val bizA: String,
        val bizB: String,
        val partnerA1: String,
        val partnerA2: String,
        val partnerB1: String,
        val orderA1: String,
        val orderA2: String,
        val orderB1: String,
        val grantNowUtcMillis: Long
    )

    private fun createHarness(
        eligibilityEvaluator: PartnerCreditLotEligibilityEvaluator = DefaultPartnerCreditLotEligibilityEvaluator()
    ): Harness {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        val writable = db.openHelper.writableDatabase
        writable.setForeignKeyConstraintsEnabled(true)

        val bizA = "biz-cons-a"
        val bizB = "biz-cons-b"
        val grantNow = E13TestSigningFixture.utcMillis(2025, 4, 1, 10, 0, 0)

        PartnerTestSigningFixture.seedBusiness(db, bizA, grantNow)
        PartnerTestSigningFixture.seedBusiness(db, bizB, grantNow)

        seedOrderChain(writable, bizA, "owner-a", "cust-a", listOf("order-a1", "order-a2"))
        seedOrderChain(writable, bizB, "owner-b", "cust-b", listOf("order-b1"))

        val h2KeyId = "h2-key-cons"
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

        val grantKeyId = "e13-key-cons"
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
            grantVerifier = grantVerifier,
            eligibilityEvaluator = eligibilityEvaluator
        )
        return Harness(
            db = db,
            lotRepo = lotRepo,
            ledgerRepo = ledgerRepo,
            grantVerifier = grantVerifier,
            keyId = grantKeyId,
            keyPair = grantKeyPair,
            bizA = bizA,
            bizB = bizB,
            partnerA1 = partnerA1,
            partnerA2 = partnerA2,
            partnerB1 = partnerB1,
            orderA1 = "order-a1",
            orderA2 = "order-a2",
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
        creditsGranted: Long = 2L,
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

    // ==================== A. E15 Eligibility ====================

    @Test
    fun `A1 E15 accepts lot that satisfies full E13 eligibility including historical transaction time`() {
        val h = createHarness()
        try {
            // Historical 2020 lot + 2020 tx timestamp must evaluate against stored tx.createdAt, NOT wall clock (2026)
            val historicalGrantAt = E13TestSigningFixture.utcMillis(2020, 1, 15, 8, 0, 0)
            val lot = ingestSignedLot(h, lotId = "lot-hist", creditsGranted = 2L, grantedAt = historicalGrantAt)
            val txTime = historicalGrantAt + 3_600_000L

            val result = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-hist", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = txTime)
                ).getOrThrow()
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-hist", h.bizA, "tx-hist", lot.id, h.orderA1, createdAtUtcMillis = txTime)
                )
            })

            assertTrue("Expected Verified allocation, got $result", result is E14E15LedgerResult.Verified)
            assertTrue((result as E14E15LedgerResult.Verified).value is E15AllocationOutcome.Recorded)
            assertEquals(1, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(1, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
            assertEquals(1L, (h.ledgerRepo.sumAllocatedCreditsForLot(h.bizA, lot.id) as E14E15LedgerResult.Verified).value)
            val persisted = (h.ledgerRepo.getAllocationByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value
            assertNotNull(persisted)
            assertEquals("alloc-hist", persisted!!.id)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `A2 E15 rejects EXPIRED lot, DEPLETED lot, other-business lot, other-partner lot, and ineligible tx time`() {
        val h = createHarness()
        try {
            val lotExpired = ingestSignedLot(h, lotId = "lot-exp", creditsGranted = 2L)
            val lotDepleted = ingestSignedLot(h, lotId = "lot-dep", creditsGranted = 1L)
            val lotPartner2 = ingestSignedLot(h, lotId = "lot-p2", partnerProfileId = h.partnerA2, creditsGranted = 2L)
            val lotBizB = ingestSignedLot(h, lotId = "lot-b1", businessId = h.bizB, partnerProfileId = h.partnerB1, creditsGranted = 2L)
            val tValid = h.grantNowUtcMillis + 1_000L
            val writable = h.db.openHelper.writableDatabase

            // 1. E15 against EXPIRED lot (E14 inserted before lot became EXPIRED)
            E14E15TestSqlFixture.insertCreditTransactionSql(
                writable,
                PartnerCreditTransactionEntity("tx-exp", h.bizA, h.partnerA1, lotExpired.id, "USE", "OUT", 1L, h.orderA1, null, null, tValid)
            )
            writable.execSQL("UPDATE partner_credit_lots SET status = 'EXPIRED' WHERE id = ?", arrayOf(lotExpired.id))
            val resExpired = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-exp", h.bizA, "tx-exp", lotExpired.id, h.orderA1, createdAtUtcMillis = tValid)
                )
            })
            assertTrue(
                "E15 must reject EXPIRED lot ($resExpired)",
                resExpired is E14E15LedgerResult.Rejected &&
                    resExpired.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resExpired.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotStatusIneligible
            )

            // 2. E15 against DEPLETED lot (status=DEPLETED, credits_remaining=0)
            E14E15TestSqlFixture.insertCreditTransactionSql(
                writable,
                PartnerCreditTransactionEntity("tx-dep", h.bizA, h.partnerA1, lotDepleted.id, "USE", "OUT", 1L, h.orderA2, null, null, tValid)
            )
            val depRes = h.db.runInTransaction(Callable {
                h.lotRepo.consumeOneCreditInActiveTx(h.bizA, h.partnerA1, lotDepleted.id, tValid)
            })
            assertTrue(depRes is E13CreditLotResult.Verified)
            val resDepleted = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-dep", h.bizA, "tx-dep", lotDepleted.id, h.orderA2, createdAtUtcMillis = tValid)
                )
            })
            assertTrue(
                "E15 must reject DEPLETED lot via E13 evaluator ($resDepleted)",
                resDepleted is E14E15LedgerResult.Rejected &&
                    resDepleted.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resDepleted.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotDepleted
            )

            // 3. E15 against lot from another business (bizB lot passed for bizA request)
            val resOtherBiz = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-xbiz", h.bizA, "tx-exp", lotBizB.id, h.orderA1, createdAtUtcMillis = tValid)
                )
            })
            assertTrue(resOtherBiz is E14E15LedgerResult.Rejected && resOtherBiz.failure is E14E15LedgerFailure.CreditLotNotFound)

            // 4. E15 against lot owned by another partner in same business
            val resOtherPartner = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-xpart", h.bizA, "tx-exp", lotPartner2.id, h.orderA1, createdAtUtcMillis = tValid)
                )
            })
            assertTrue(
                "E15 must reject mismatched lot/partner ($resOtherPartner)",
                resOtherPartner is E14E15LedgerResult.Rejected &&
                    (resOtherPartner.failure is E14E15LedgerFailure.LotMismatch || resOtherPartner.failure is E14E15LedgerFailure.PartnerMismatch)
            )

            // Clean up orderA1/orderA2 E14? We cannot delete E14 due to append-only trigger, so use fresh harness for time-boundary test
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizB))

            // 5. E15 against lot whose tx.createdAt == lotTime.expiresAt (and > expiresAt)
            val h2 = createHarness()
            try {
                val lt = ingestSignedLot(h2, lotId = "lot-time2", creditsGranted = 2L)
                val w2 = h2.db.openHelper.writableDatabase
                E14E15TestSqlFixture.insertCreditTransactionSql(
                    w2,
                    PartnerCreditTransactionEntity("tx-at-exp", h2.bizA, h2.partnerA1, lt.id, "USE", "OUT", 1L, h2.orderA1, null, null, lt.expiresAt)
                )
                E14E15TestSqlFixture.insertCreditTransactionSql(
                    w2,
                    PartnerCreditTransactionEntity("tx-after-exp", h2.bizA, h2.partnerA1, lt.id, "USE", "OUT", 1L, h2.orderA2, null, null, lt.expiresAt + 1_000L)
                )

                val resAtExp = h2.db.runInTransaction(Callable {
                    h2.ledgerRepo.recordUsageAllocationInActiveTx(
                        RecordPartnerCreditAllocationRequest("alloc-at-exp", h2.bizA, "tx-at-exp", lt.id, h2.orderA1, createdAtUtcMillis = lt.expiresAt)
                    )
                })
                assertTrue(
                    "E15 must reject tx.createdAt == lot.expiresAt ($resAtExp)",
                    resAtExp is E14E15LedgerResult.Rejected &&
                        resAtExp.failure is E14E15LedgerFailure.CreditLotIneligible &&
                        (resAtExp.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotExpired
                )

                val resAfterExp = h2.db.runInTransaction(Callable {
                    h2.ledgerRepo.recordUsageAllocationInActiveTx(
                        RecordPartnerCreditAllocationRequest("alloc-after-exp", h2.bizA, "tx-after-exp", lt.id, h2.orderA2, createdAtUtcMillis = lt.expiresAt + 1_000L)
                    )
                })
                assertTrue(
                    "E15 must reject tx.createdAt > lot.expiresAt ($resAfterExp)",
                    resAfterExp is E14E15LedgerResult.Rejected &&
                        resAfterExp.failure is E14E15LedgerFailure.CreditLotIneligible &&
                        (resAfterExp.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotExpired
                )

                assertEquals(0, h2.db.partnerCreditUsageAllocationDao().countByBusinessSync(h2.bizA))
            } finally {
                h2.db.close()
            }
        } finally {
            h.db.close()
        }
    }

    // ==================== B. Pre-commit Eligibility ====================

    @Test
    fun `B1 pre-commit accepts valid E14-E15 pair with E13-eligible lot including historical tx timestamp`() {
        val h = createHarness()
        try {
            val histGrant = E13TestSigningFixture.utcMillis(2020, 6, 1, 9, 0, 0)
            val lot = ingestSignedLot(h, lotId = "lot-pre-ok", creditsGranted = 2L, grantedAt = histGrant)
            val t = histGrant + 5_000L

            val pair = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-ok", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-ok", h.bizA, "tx-ok", lot.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(
                    businessId = h.bizA,
                    orderId = h.orderA1,
                    expectedTransactionId = "tx-ok",
                    expectedCreditLotId = lot.id,
                    expectedPartnerProfileId = h.partnerA1
                ).getOrThrow()
            })

            assertEquals("tx-ok", pair.transaction.id)
            assertEquals("alloc-ok", pair.allocation.id)
            assertEquals(1, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(1, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `B2 pre-commit rejects existing E14-E15 pair when lot is EXPIRED, DEPLETED, or expired at stored E14 createdAt`() {
        val h = createHarness()
        try {
            val lotExp = ingestSignedLot(h, lotId = "lot-pre-exp", creditsGranted = 2L)
            val lotDep = ingestSignedLot(h, lotId = "lot-pre-dep", creditsGranted = 1L)
            val t = h.grantNowUtcMillis + 500L
            val writable = h.db.openHelper.writableDatabase

            // Pair 1 on lotExp -> then mark lotExp EXPIRED -> pre-commit MUST reject (never override E13 failure!)
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-p1", "alloc-p1", h.bizA, h.partnerA1, lotExp.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
            })
            writable.execSQL("UPDATE partner_credit_lots SET status = 'EXPIRED' WHERE id = ?", arrayOf(lotExp.id))

            val resExp = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1)
            })
            assertTrue(
                "Pre-commit must reject EXPIRED lot even when E14/E15 pair exists ($resExp)",
                resExp is E14E15LedgerResult.Rejected &&
                    resExp.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resExp.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotStatusIneligible
            )

            // Pair 2 on lotDep -> then deplete lotDep -> pre-commit MUST reject with LotDepleted
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(
                    RecordPartnerCreditUseAndAllocationRequest("tx-p2", "alloc-p2", h.bizA, h.partnerA1, lotDep.id, h.orderA2, createdAtUtcMillis = t)
                ).getOrThrow()
            })
            val depRes = h.db.runInTransaction(Callable {
                h.lotRepo.consumeOneCreditInActiveTx(h.bizA, h.partnerA1, lotDep.id, t)
            })
            assertTrue(depRes is E13CreditLotResult.Verified)

            val resDep = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA2)
            })
            assertTrue(
                "Pre-commit must reject DEPLETED lot via E13 evaluator ($resDep)",
                resDep is E14E15LedgerResult.Rejected &&
                    resDep.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resDep.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotDepleted
            )
        } finally {
            h.db.close()
        }

        // Pair 3: E14/E15 seeded via SQL with E14.createdAt == lot.expiresAt -> pre-commit MUST reject with LotExpired
        val h2 = createHarness()
        try {
            val lot = ingestSignedLot(h2, lotId = "lot-pre-time", creditsGranted = 2L)
            val w2 = h2.db.openHelper.writableDatabase
            E14E15TestSqlFixture.insertCreditTransactionSql(
                w2,
                PartnerCreditTransactionEntity("tx-pt", h2.bizA, h2.partnerA1, lot.id, "USE", "OUT", 1L, h2.orderA1, null, null, lot.expiresAt)
            )
            E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                w2,
                PartnerCreditUsageAllocationEntity("alloc-pt", h2.bizA, "tx-pt", lot.id, h2.orderA1, 1L, lot.expiresAt)
            )

            val resTime = h2.db.runInTransaction(Callable {
                h2.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h2.bizA, h2.orderA1)
            })
            assertTrue(
                "Pre-commit must reject E14.createdAt >= lot.expiresAt ($resTime)",
                resTime is E14E15LedgerResult.Rejected &&
                    resTime.failure is E14E15LedgerFailure.CreditLotIneligible &&
                    (resTime.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotExpired
            )
        } finally {
            h2.db.close()
        }
    }

    @Test
    fun `B3 pre-commit rejects mismatched business, partner, lot, and incomplete E14-E15 pairs`() {
        val h = createHarness()
        try {
            val lot = ingestSignedLot(h, lotId = "lot-m1", creditsGranted = 2L)
            val t = lot.grantedAt + 100L

            // 0 rows -> CardinalityViolation
            val resEmpty = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1)
            })
            assertTrue(resEmpty is E14E15LedgerResult.Rejected && resEmpty.failure is E14E15LedgerFailure.CardinalityViolation)

            // E14 without E15 -> IncompleteCreditLedgerPair
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseTransactionInActiveTx(
                    RecordPartnerCreditUseRequest("tx-inc", h.bizA, h.partnerA1, lot.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
            })
            val resInc = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1)
            })
            assertTrue(resInc is E14E15LedgerResult.Rejected && resInc.failure is E14E15LedgerFailure.IncompleteCreditLedgerPair)

            // Complete the pair on orderA1, then test cross-business, wrong partner, wrong lot
            h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUsageAllocationInActiveTx(
                    RecordPartnerCreditAllocationRequest("alloc-inc", h.bizA, "tx-inc", lot.id, h.orderA1, createdAtUtcMillis = t)
                ).getOrThrow()
            })

            val resWrongBiz = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizB, h.orderA1)
            })
            assertTrue(resWrongBiz is E14E15LedgerResult.Rejected && resWrongBiz.failure is E14E15LedgerFailure.OrderNotFound)

            val resWrongPartner = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1, expectedPartnerProfileId = h.partnerA2)
            })
            assertTrue(resWrongPartner is E14E15LedgerResult.Rejected && resWrongPartner.failure is E14E15LedgerFailure.PartnerMismatch)

            val resWrongLot = h.db.runInTransaction(Callable {
                h.ledgerRepo.verifyPreCommitCardinalityInActiveTx(h.bizA, h.orderA1, expectedCreditLotId = "other-lot")
            })
            assertTrue(resWrongLot is E14E15LedgerResult.Rejected && resWrongLot.failure is E14E15LedgerFailure.LotMismatch)
        } finally {
            h.db.close()
        }
    }

    // ==================== C. Idempotency ====================

    @Test
    fun `C idempotent retry is no-op without extra ledger rows, conflicting retry fails, and EXPIRED lot pair is not treated as eligible`() {
        val h = createHarness()
        try {
            val lot1 = ingestSignedLot(h, lotId = "lot-idem-1", creditsGranted = 1L)
            val lot2 = ingestSignedLot(h, lotId = "lot-idem-2", creditsGranted = 2L)
            val t = lot1.grantedAt + 300L
            val req = RecordPartnerCreditUseAndAllocationRequest(
                transactionId = "tx-idem",
                allocationId = "alloc-idem",
                businessId = h.bizA,
                partnerProfileId = h.partnerA1,
                creditLotId = lot1.id,
                sourceOrderId = h.orderA1,
                createdAtUtcMillis = t
            )

            val first = h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req) })
            assertTrue(first is E14E15LedgerResult.Verified && first.value is E14E15PairedOutcome.Recorded)

            // Identical retry while lot still ACTIVE -> IdempotentNoOp, zero extra rows
            val retryActive = h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req) })
            assertTrue(retryActive is E14E15LedgerResult.Verified && retryActive.value is E14E15PairedOutcome.IdempotentNoOp)

            // Deplete lot1 (simulating committed credit consumption) -> identical retry still IdempotentNoOp
            val depRes = h.db.runInTransaction(Callable {
                h.lotRepo.consumeOneCreditInActiveTx(h.bizA, h.partnerA1, lot1.id, t)
            })
            assertTrue(depRes is E13CreditLotResult.Verified)
            val retryDepleted = h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req) })
            assertTrue(retryDepleted is E14E15LedgerResult.Verified && retryDepleted.value is E14E15PairedOutcome.IdempotentNoOp)

            // Conflicting retries (different lot, different alloc id, different tx id, different timestamp) -> Rejected
            val conflictLot = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(req.copy(creditLotId = lot2.id))
            })
            assertTrue(conflictLot is E14E15LedgerResult.Rejected && conflictLot.failure is E14E15LedgerFailure.DuplicateOrderCreditUse)

            val conflictTime = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(req.copy(createdAtUtcMillis = t + 1L))
            })
            assertTrue(conflictTime is E14E15LedgerResult.Rejected && conflictTime.failure is E14E15LedgerFailure.DuplicateOrderCreditUse)

            val conflictAlloc = h.db.runInTransaction(Callable {
                h.ledgerRepo.recordUseAndAllocationInActiveTx(req.copy(allocationId = "alloc-diff"))
            })
            assertTrue(conflictAlloc is E14E15LedgerResult.Rejected && conflictAlloc.failure is E14E15LedgerFailure.DuplicateOrderAllocation)

            // Exact DB state: still 1 E14 and 1 E15
            assertEquals(1, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(1, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
            assertEquals("tx-idem", (h.ledgerRepo.getUseTransactionByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value!!.id)
            assertEquals("alloc-idem", (h.ledgerRepo.getAllocationByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value!!.id)

            // If a pair points to an EXPIRED lot, retrying must NOT return success
            val req2 = RecordPartnerCreditUseAndAllocationRequest(
                transactionId = "tx-exp-retry",
                allocationId = "alloc-exp-retry",
                businessId = h.bizA,
                partnerProfileId = h.partnerA1,
                creditLotId = lot2.id,
                sourceOrderId = h.orderA2,
                createdAtUtcMillis = t
            )
            assertTrue(h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req2) }) is E14E15LedgerResult.Verified)
            h.db.openHelper.writableDatabase.execSQL("UPDATE partner_credit_lots SET status = 'EXPIRED' WHERE id = ?", arrayOf(lot2.id))
            val retryExpired = h.db.runInTransaction(Callable { h.ledgerRepo.recordUseAndAllocationInActiveTx(req2) })
            assertTrue(retryExpired is E14E15LedgerResult.Rejected && retryExpired.failure is E14E15LedgerFailure.CreditLotIneligible)
            assertEquals(2, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(2, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
        } finally {
            h.db.close()
        }
    }

    // ==================== D. Rollback & Atomicity ====================

    @Test
    fun `D1 E15 E13 eligibility failure inside caller tx rolls back E14 completely leaving zero dangling or orphan rows`() {
        val delegate = DefaultPartnerCreditLotEligibilityEvaluator()
        var evalCallCount = 0
        val failOnE15Evaluator = object : PartnerCreditLotEligibilityEvaluator {
            override fun evaluateEligibility(lot: PartnerCreditLot, atUtcMillis: Long): E13CreditLotResult<PartnerCreditLot> {
                evalCallCount += 1
                // Call 1 = E14 (succeeds); Call 2 = E15 (fails E13 eligibility!)
                return if (evalCallCount == 2) {
                    E13CreditLotResult.Rejected(E13CreditLotFailure.LotDepleted(lot.id))
                } else {
                    delegate.evaluateEligibility(lot, atUtcMillis)
                }
            }

            override fun selectNextEligibleFefoLot(
                businessId: String,
                partnerProfileId: String,
                lots: List<PartnerCreditLot>,
                atUtcMillis: Long
            ): E13CreditLotResult<PartnerCreditLot> =
                delegate.selectNextEligibleFefoLot(businessId, partnerProfileId, lots, atUtcMillis)
        }

        val h = createHarness(eligibilityEvaluator = failOnE15Evaluator)
        try {
            val lot = ingestSignedLot(h, lotId = "lot-rb-e15", creditsGranted = 2L)
            val t = lot.grantedAt + 200L

            val thrown = try {
                h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseAndAllocationInActiveTx(
                        RecordPartnerCreditUseAndAllocationRequest(
                            transactionId = "tx-rb-e15",
                            allocationId = "alloc-rb-e15",
                            businessId = h.bizA,
                            partnerProfileId = h.partnerA1,
                            creditLotId = lot.id,
                            sourceOrderId = h.orderA1,
                            createdAtUtcMillis = t
                        )
                    ).getOrThrow()
                })
                null
            } catch (e: E14E15LedgerException) {
                e
            }

            assertNotNull("Expected caller tx rollback exception on E15 rejection", thrown)
            assertTrue(thrown!!.failure is E14E15LedgerFailure.CreditLotIneligible)
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
            assertNull((h.ledgerRepo.getUseTransactionByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value)
            assertNull((h.ledgerRepo.getAllocationByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value)
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countOrphanAllocationsForOrderSync(h.bizA, h.orderA1))
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `D2 pre-commit E13 eligibility failure inside caller tx rolls back both E14 and E15 completely`() {
        val delegate = DefaultPartnerCreditLotEligibilityEvaluator()
        var evalCallCount = 0
        val failOnPreCommitEvaluator = object : PartnerCreditLotEligibilityEvaluator {
            override fun evaluateEligibility(lot: PartnerCreditLot, atUtcMillis: Long): E13CreditLotResult<PartnerCreditLot> {
                evalCallCount += 1
                // Call 1 = E14 (succeeds); Call 2 = E15 (succeeds); Call 3 = Pre-commit (fails!)
                return if (evalCallCount == 3) {
                    E13CreditLotResult.Rejected(
                        E13CreditLotFailure.LotStatusIneligible(lot.id, PartnerCreditLotStatus.EXPIRED)
                    )
                } else {
                    delegate.evaluateEligibility(lot, atUtcMillis)
                }
            }

            override fun selectNextEligibleFefoLot(
                businessId: String,
                partnerProfileId: String,
                lots: List<PartnerCreditLot>,
                atUtcMillis: Long
            ): E13CreditLotResult<PartnerCreditLot> =
                delegate.selectNextEligibleFefoLot(businessId, partnerProfileId, lots, atUtcMillis)
        }

        val h = createHarness(eligibilityEvaluator = failOnPreCommitEvaluator)
        try {
            val lot = ingestSignedLot(h, lotId = "lot-rb-pre", creditsGranted = 2L)
            val t = lot.grantedAt + 200L

            val thrown = try {
                h.db.runInTransaction(Callable {
                    h.ledgerRepo.recordUseAndAllocationInActiveTx(
                        RecordPartnerCreditUseAndAllocationRequest(
                            transactionId = "tx-rb-pre",
                            allocationId = "alloc-rb-pre",
                            businessId = h.bizA,
                            partnerProfileId = h.partnerA1,
                            creditLotId = lot.id,
                            sourceOrderId = h.orderA1,
                            createdAtUtcMillis = t
                        )
                    ).getOrThrow()
                })
                null
            } catch (e: E14E15LedgerException) {
                e
            }

            assertNotNull("Expected caller tx rollback exception on pre-commit rejection", thrown)
            assertTrue(thrown!!.failure is E14E15LedgerFailure.CreditLotIneligible)
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizA))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizA))
            assertNull((h.ledgerRepo.getUseTransactionByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value)
            assertNull((h.ledgerRepo.getAllocationByOrder(h.bizA, h.orderA1) as E14E15LedgerResult.Verified).value)
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countOrphanAllocationsForOrderSync(h.bizA, h.orderA1))
        } finally {
            h.db.close()
        }
    }
}

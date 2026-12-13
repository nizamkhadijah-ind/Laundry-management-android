package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.di.AppContainer
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.security.KeyPair
import java.util.Base64
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Mandatory M3-B4 test suite for E13 `partner_credit_lots` grant verification,
 * immutable lot persistence, idempotency, 12-calendar-month UTC expiry calculation,
 * lot eligibility evaluation, and deterministic FEFO lot selection (DEC-143).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E13CreditLotRepositoryAndVerificationTest {

    private val jcs = Rfc8785JcsCanonicalizer()
    private val evaluator = DefaultPartnerCreditLotEligibilityEvaluator()

    private data class Harness(
        val db: AppDatabase,
        val repo: RoomPartnerCreditLotRepository,
        val grantVerifier: EcdsaPartnerCreditGrantVerifier,
        val keyId: String,
        val keyPair: KeyPair,
        val h2OnlyKeyId: String,
        val h2OnlyKeyPair: KeyPair,
        val businessId: String,
        val partnerProfileId: String,
        val secondPartnerProfileId: String
    )

    private fun createHarness(
        dbName: String? = null,
        businessId: String = "biz-e13-main",
        clockUtcMillis: Long = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
    ): Harness {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = if (dbName == null) {
            PartnerTestSigningFixture.openInMemoryDb(context)
        } else {
            PartnerTestSigningFixture.openMigratedV8ToV9FileDb(context, dbName)
        }

        val e13KeyId = "e13-grant-key-2025"
        val e13KeyPair = E13TestSigningFixture.generateKeyPair()
        val h2KeyId = "h2-license-key-2025"
        val h2KeyPair = PartnerTestSigningFixture.generateKeyPair()

        PartnerTestSigningFixture.seedBusiness(db, businessId, clockUtcMillis)

        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair)),
            clock = PartnerClock { clockUtcMillis }
        )
        val partnerA = (profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = businessId,
                partnerCode = "MITRA-E13-A",
                rowIdForInsert = "partner-e13-a"
            )
        ) as PartnerProfileResult.Verified).value
        val partnerB = (profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = businessId,
                partnerCode = "MITRA-E13-B",
                rowIdForInsert = "partner-e13-b"
            )
        ) as PartnerProfileResult.Verified).value

        val grantVerifier = E13TestSigningFixture.createGrantVerifier(
            pinnedKeys = mapOf(e13KeyId to e13KeyPair),
            jcs = jcs
        )
        val lotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = grantVerifier,
            eligibilityEvaluator = evaluator,
            clock = PartnerClock { clockUtcMillis }
        )
        return Harness(
            db = db,
            repo = lotRepo,
            grantVerifier = grantVerifier,
            keyId = e13KeyId,
            keyPair = e13KeyPair,
            h2OnlyKeyId = h2KeyId,
            h2OnlyKeyPair = h2KeyPair,
            businessId = businessId,
            partnerProfileId = partnerA.id,
            secondPartnerProfileId = partnerB.id
        )
    }

    private fun buildValidSignedEnvelope(
        h: Harness,
        grantReferenceId: String = "grant-ref-001",
        businessId: String = h.businessId,
        partnerProfileId: String = h.partnerProfileId,
        creditsGranted: Long = 10L,
        grantedAt: Long = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 20, 30, 456),
        expiresAt: Long = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt),
        expectedPartnerProfileId: String? = partnerProfileId,
        expectedColumns: E13ExpectedLotColumns? = E13ExpectedLotColumns(
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            grantReferenceId = grantReferenceId,
            creditsGranted = creditsGranted,
            grantedAt = grantedAt,
            expiresAt = expiresAt
        ),
        rowIdForInsert: String? = null
    ): SignedPartnerCreditGrantEnvelope {
        val rawPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = grantReferenceId,
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            creditsGranted = creditsGranted,
            grantedAt = grantedAt,
            expiresAt = expiresAt
        )
        return E13TestSigningFixture.buildSignedGrantEnvelope(
            expectedBusinessId = businessId,
            expectedPartnerProfileId = expectedPartnerProfileId,
            rawGrantPayloadJson = rawPayload,
            keyId = h.keyId,
            keyPair = h.keyPair,
            expectedColumns = expectedColumns,
            rowIdForInsert = rowIdForInsert,
            jcs = jcs
        )
    }

    @Test
    fun `test 01 valid signed grant is accepted and persisted immutably with full active balance`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 20, 30, 456)
            val expectedExpiresAt = E13TestSigningFixture.utcMillis(2026, 3, 15, 10, 20, 30, 456)
            val envelope = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-valid-01",
                creditsGranted = 25L,
                grantedAt = grantedAt,
                expiresAt = expectedExpiresAt,
                rowIdForInsert = "lot-valid-01"
            )

            val result = h.repo.ingestSignedGrant(envelope)
            assertTrue("Expected Verified(Persisted), got $result", result is E13CreditLotResult.Verified)
            val outcome = (result as E13CreditLotResult.Verified).value
            assertTrue(outcome is E13GrantIngestionOutcome.Persisted)
            val lot = outcome.lot

            assertEquals("lot-valid-01", lot.id)
            assertEquals(h.businessId, lot.businessId)
            assertEquals(h.partnerProfileId, lot.partnerProfileId)
            assertEquals("grant-valid-01", lot.grantReferenceId)
            assertEquals(25L, lot.creditsGranted)
            assertEquals(25L, lot.creditsRemaining)
            assertEquals(grantedAt, lot.grantedAt)
            assertEquals(expectedExpiresAt, lot.expiresAt)
            assertEquals(PartnerCreditLotStatus.ACTIVE, lot.status)
            assertEquals(h.keyId, lot.grantSigningKeyId)
            assertTrue(lot.grantPayloadJson.startsWith("{") && lot.grantPayloadJson.endsWith("}"))

            val loaded = (h.repo.getLotById(h.businessId, lot.id) as E13CreditLotResult.Verified).value
            assertEquals(lot, loaded)
            assertEquals(1, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 02 invalid signature is rejected fail-closed without DB mutation`() {
        val h = createHarness()
        try {
            val valid = buildValidSignedEnvelope(h, grantReferenceId = "grant-bad-sig")
            val derBytes = Base64.getDecoder().decode(valid.grantSignature)
            derBytes[derBytes.lastIndex] = (derBytes.last().toInt() xor 0xFF).toByte()
            val mutatedSig = Base64.getEncoder().encodeToString(derBytes)

            val cases = listOf(
                valid.copy(grantSignature = mutatedSig),
                valid.copy(grantSignature = "!!!not-base64!!!"),
                valid.copy(grantSignature = ""),
                valid.copy(signatureAlgorithm = "RS256")
            )

            for (badEnvelope in cases) {
                val res = h.repo.ingestSignedGrant(badEnvelope)
                assertTrue("Expected Rejected for invalid signature case, got $res", res is E13CreditLotResult.Rejected)
                val failure = (res as E13CreditLotResult.Rejected).failure
                assertTrue(
                    "Unexpected failure type: $failure",
                    failure is E13CreditLotFailure.InvalidGrantSignature ||
                        failure is E13CreditLotFailure.MalformedGrantSignature ||
                        failure is E13CreditLotFailure.UnsupportedSignatureAlgorithm
                )
            }
            assertEquals(0, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 03 modified grant payload after signing is rejected with zero DB mutation`() {
        val h = createHarness()
        try {
            val valid = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-tamper-01",
                creditsGranted = 5L
            )
            val tamperedPayload = valid.rawGrantPayloadJson.replace(
                "\"credits_granted\":5",
                "\"credits_granted\":500"
            )
            assertFalse(tamperedPayload == valid.rawGrantPayloadJson)

            val result = h.repo.ingestSignedGrant(
                valid.copy(
                    rawGrantPayloadJson = tamperedPayload,
                    expectedColumns = null
                )
            )
            assertTrue(result is E13CreditLotResult.Rejected)
            assertTrue(
                "Expected InvalidGrantSignature, got $result",
                (result as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.InvalidGrantSignature
            )
            assertEquals(0, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 04 unknown signing key H2-only key cross-domain separation and wrong purpose are rejected`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val valid = buildValidSignedEnvelope(h, grantReferenceId = "grant-key-check", grantedAt = grantedAt)

            // 1. Unknown key_id
            val unknownKeyRes = h.repo.ingestSignedGrant(valid.copy(grantSigningKeyId = "unknown-key-999"))
            assertTrue(unknownKeyRes is E13CreditLotResult.Rejected)
            assertTrue((unknownKeyRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.UnknownGrantSigningKey)

            // 2. Signed with an H2-only key that is NOT registered in E13 PartnerGrantPinnedPublicKeyRegistry
            val h2Registry = AppPinnedPublicKeyRegistry(
                listOf(P256PublicKeyValidator.validatePublicKey(h.h2OnlyKeyId, h.h2OnlyKeyPair.public))
            )
            assertNotNull(h2Registry.findPublicKey(h.h2OnlyKeyId))
            val h2SignedPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
                grantReferenceId = "grant-h2-key",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                creditsGranted = 3L,
                grantedAt = grantedAt
            )
            val h2SignedEnvelope = E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = h.businessId,
                expectedPartnerProfileId = h.partnerProfileId,
                rawGrantPayloadJson = h2SignedPayload,
                keyId = h.h2OnlyKeyId,
                keyPair = h.h2OnlyKeyPair
            )
            val h2Res = h.repo.ingestSignedGrant(h2SignedEnvelope)
            assertTrue(h2Res is E13CreditLotResult.Rejected)
            assertTrue((h2Res as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.UnknownGrantSigningKey)

            // 3. Valid E13 key signing wrong domain purpose (e.g., E11 sync purpose)
            val wrongPurposePayload = E13TestSigningFixture.buildE13GrantClaimsJson(
                purpose = EcdsaPartnerProfileSyncAuthenticator.PURPOSE_E11_PARTNER_SYNC_V1,
                grantReferenceId = "grant-wrong-purpose",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                creditsGranted = 3L,
                grantedAt = grantedAt
            )
            val wrongPurposeEnvelope = E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = h.businessId,
                expectedPartnerProfileId = h.partnerProfileId,
                rawGrantPayloadJson = wrongPurposePayload,
                keyId = h.keyId,
                keyPair = h.keyPair
            )
            val purposeRes = h.repo.ingestSignedGrant(wrongPurposeEnvelope)
            assertTrue(purposeRes is E13CreditLotResult.Rejected)
            assertTrue((purposeRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.InvalidGrantPurpose)

            // 4. Default AppContainer fails closed with empty E13 key registry
            val context = ApplicationProvider.getApplicationContext<Context>()
            val container = AppContainer(context)
            val containerRes = container.partnerCreditLotRepository.ingestSignedGrant(valid)
            assertTrue(containerRes is E13CreditLotResult.Rejected)
            assertTrue(
                "Default AppContainer must fail closed with UnknownGrantSigningKey, got $containerRes",
                (containerRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.UnknownGrantSigningKey
            )

            assertEquals(0, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 05 claim mismatch malformed json duplicate keys unknown fields and bad expiry rejected`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)
            val valid = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-mismatch-01",
                creditsGranted = 4L,
                grantedAt = grantedAt,
                expiresAt = expiresAt
            )

            // 1. Business context mismatch
            val wrongBiz = h.repo.ingestSignedGrant(valid.copy(expectedBusinessId = "other-biz"))
            assertTrue((wrongBiz as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.ClaimMismatch)

            // 2. Partner profile context mismatch
            val wrongPartner = h.repo.ingestSignedGrant(valid.copy(expectedPartnerProfileId = h.secondPartnerProfileId))
            assertTrue((wrongPartner as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.ClaimMismatch)

            // 3. Expected lot column mismatch (e.g. credits_granted differs from signed claim)
            val wrongCol = h.repo.ingestSignedGrant(
                valid.copy(
                    expectedColumns = valid.expectedColumns!!.copy(creditsGranted = 99L)
                )
            )
            assertTrue((wrongCol as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.ClaimMismatch)

            // 4. Signed expires_at uses 365 days instead of 12 calendar months UTC (e.g. 2024 leap year)
            val leapGrant = E13TestSigningFixture.utcMillis(2024, 1, 15, 0, 0, 0)
            val bad365Expiry = leapGrant + 365L * 86_400_000L
            val badExpiryPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
                grantReferenceId = "grant-365d",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                creditsGranted = 4L,
                grantedAt = leapGrant,
                expiresAt = bad365Expiry
            )
            val badExpiryRes = h.repo.ingestSignedGrant(
                E13TestSigningFixture.buildSignedGrantEnvelope(
                    expectedBusinessId = h.businessId,
                    expectedPartnerProfileId = h.partnerProfileId,
                    rawGrantPayloadJson = badExpiryPayload,
                    keyId = h.keyId,
                    keyPair = h.keyPair
                )
            )
            assertTrue((badExpiryRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.InvalidExpiryInvariant)

            // 5. Unknown claim field in signed JSON
            val extraFieldPayload = """
                {
                  "schema_version":1,
                  "purpose":"E13_PARTNER_CREDIT_GRANT_V1",
                  "grant_reference_id":"grant-extra",
                  "business_id":"${h.businessId}",
                  "partner_profile_id":"${h.partnerProfileId}",
                  "credits_granted":4,
                  "granted_at":$grantedAt,
                  "expires_at":$expiresAt,
                  "unexpected_claim":"nope"
                }
            """.trimIndent()
            val extraRes = h.repo.ingestSignedGrant(
                E13TestSigningFixture.buildSignedGrantEnvelope(
                    expectedBusinessId = h.businessId,
                    rawGrantPayloadJson = extraFieldPayload,
                    keyId = h.keyId,
                    keyPair = h.keyPair
                )
            )
            assertTrue((extraRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.UnknownGrantClaimField)

            // 6. Duplicate JSON key & malformed JSON
            val dupKeyJson = """{"schema_version":1,"schema_version":1,"purpose":"E13_PARTNER_CREDIT_GRANT_V1"}"""
            val dupRes = h.grantVerifier.verifySignedGrant(valid.copy(rawGrantPayloadJson = dupKeyJson))
            assertTrue((dupRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.DuplicateGrantJsonKey)

            val missingFieldJson = """{"schema_version":1,"purpose":"E13_PARTNER_CREDIT_GRANT_V1"}"""
            val missingRes = h.grantVerifier.verifySignedGrant(
                E13TestSigningFixture.buildSignedGrantEnvelope(
                    expectedBusinessId = h.businessId,
                    rawGrantPayloadJson = missingFieldJson,
                    keyId = h.keyId,
                    keyPair = h.keyPair
                )
            )
            assertTrue((missingRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.MissingRequiredGrantClaim)

            // 7. Unknown business / partner FK fail-closed cleanly
            val missingBizPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
                grantReferenceId = "grant-no-biz",
                businessId = "non-existent-biz",
                partnerProfileId = h.partnerProfileId,
                creditsGranted = 2L,
                grantedAt = grantedAt
            )
            val missingBizRes = h.repo.ingestSignedGrant(
                E13TestSigningFixture.buildSignedGrantEnvelope(
                    expectedBusinessId = "non-existent-biz",
                    rawGrantPayloadJson = missingBizPayload,
                    keyId = h.keyId,
                    keyPair = h.keyPair
                )
            )
            assertTrue((missingBizRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.BusinessNotFound)

            val missingPartnerPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
                grantReferenceId = "grant-no-partner",
                businessId = h.businessId,
                partnerProfileId = "non-existent-partner",
                creditsGranted = 2L,
                grantedAt = grantedAt
            )
            val missingPartnerRes = h.repo.ingestSignedGrant(
                E13TestSigningFixture.buildSignedGrantEnvelope(
                    expectedBusinessId = h.businessId,
                    rawGrantPayloadJson = missingPartnerPayload,
                    keyId = h.keyId,
                    keyPair = h.keyPair
                )
            )
            assertTrue((missingPartnerRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.PartnerProfileNotFound)

            assertEquals(0, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 06 duplicate grant_reference_id never doubles credit balance`() {
        val h = createHarness()
        try {
            val env = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-no-double-01",
                creditsGranted = 12L,
                rowIdForInsert = "lot-no-double-1"
            )
            val first = (h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
            assertTrue(first is E13GrantIngestionOutcome.Persisted)

            val second = (h.repo.ingestSignedGrant(env.copy(rowIdForInsert = "lot-no-double-2")) as E13CreditLotResult.Verified).value
            assertTrue(second is E13GrantIngestionOutcome.IdempotentNoOp)

            val lots = (h.repo.listLotsForPartner(h.businessId, h.partnerProfileId) as E13CreditLotResult.Verified).value
            assertEquals(1, lots.size)
            assertEquals(12L, lots.sumOf { it.creditsGranted })
            assertEquals(12L, lots.sumOf { it.creditsRemaining })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 07 identical grant retry including reordered JSON keys is idempotent no-op preserving current balance and cross-business isolation`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)
            val env1 = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "shared-ref-07",
                creditsGranted = 7L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                rowIdForInsert = "lot-idempotent-07"
            )
            val persisted = ((h.repo.ingestSignedGrant(env1) as E13CreditLotResult.Verified).value
                as E13GrantIngestionOutcome.Persisted).lot

            // Simulate prior partial usage via direct test SQLite helper to ensure idempotent retry preserves existing credits_remaining
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE partner_credit_lots SET credits_remaining = 4 WHERE id = ?",
                arrayOf(persisted.id)
            )

            // Retry with whitespace & reversed JSON key order (same JCS canonical payload & claims)
            val reorderedPayload = """
                {
                  "expires_at": $expiresAt,
                  "granted_at": $grantedAt,
                  "credits_granted": 7,
                  "partner_profile_id": "${h.partnerProfileId}",
                  "business_id": "${h.businessId}",
                  "grant_reference_id": "shared-ref-07",
                  "purpose": "E13_PARTNER_CREDIT_GRANT_V1",
                  "schema_version": 1
                }
            """.trimIndent()
            val retryEnv = E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = h.businessId,
                expectedPartnerProfileId = h.partnerProfileId,
                rawGrantPayloadJson = reorderedPayload,
                keyId = h.keyId,
                keyPair = h.keyPair,
                rowIdForInsert = "lot-should-not-create"
            )

            val retryOutcome = (h.repo.ingestSignedGrant(retryEnv) as E13CreditLotResult.Verified).value
            assertTrue(retryOutcome is E13GrantIngestionOutcome.IdempotentNoOp)
            assertEquals("lot-idempotent-07", retryOutcome.lot.id)
            assertEquals(7L, retryOutcome.lot.creditsGranted)
            assertEquals(4L, retryOutcome.lot.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.ACTIVE, retryOutcome.lot.status)

            // Different business MAY receive its own grant with same grant_reference_id ("shared-ref-07")
            val bizB = "biz-e13-second"
            PartnerTestSigningFixture.seedBusiness(h.db, bizB, grantedAt)
            val profileRepo = RoomPerfumePartnerProfileRepository(
                database = h.db,
                syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h.h2OnlyKeyId to h.h2OnlyKeyPair)),
                clock = PartnerClock { grantedAt }
            )
            val partnerBizB = (profileRepo.createPendingProfile(
                CreatePendingPartnerProfileRequest(
                    businessId = bizB,
                    partnerCode = "MITRA-B",
                    rowIdForInsert = "partner-biz-b"
                )
            ) as PartnerProfileResult.Verified).value
            val bizBEnv = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "shared-ref-07",
                businessId = bizB,
                partnerProfileId = partnerBizB.id,
                creditsGranted = 9L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                rowIdForInsert = "lot-biz-b-07"
            )
            val bizBRes = (h.repo.ingestSignedGrant(bizBEnv) as E13CreditLotResult.Verified).value
            assertTrue(bizBRes is E13GrantIngestionOutcome.Persisted)
            assertEquals(1, h.db.partnerCreditLotDao().countByBusinessSync(h.businessId))
            assertEquals(1, h.db.partnerCreditLotDao().countByBusinessSync(bizB))
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 08 same grant_reference_id with different claims or payload is rejected as conflict leaving existing lot untouched`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val originalEnv = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-conflict-ref",
                creditsGranted = 6L,
                grantedAt = grantedAt,
                rowIdForInsert = "lot-original-08"
            )
            val original = (h.repo.ingestSignedGrant(originalEnv) as E13CreditLotResult.Verified).value.lot

            // Variant 1: different credits_granted
            val diffCredits = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-conflict-ref",
                creditsGranted = 12L,
                grantedAt = grantedAt
            )
            val res1 = h.repo.ingestSignedGrant(diffCredits)
            assertTrue(res1 is E13CreditLotResult.Rejected)
            assertTrue((res1 as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.GrantReferenceConflict)

            // Variant 2: different partner_profile_id
            val diffPartner = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-conflict-ref",
                partnerProfileId = h.secondPartnerProfileId,
                creditsGranted = 6L,
                grantedAt = grantedAt
            )
            val res2 = h.repo.ingestSignedGrant(diffPartner)
            assertTrue(res2 is E13CreditLotResult.Rejected)
            assertTrue((res2 as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.GrantReferenceConflict)

            // Variant 3: different granted_at
            val diffTime = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-conflict-ref",
                creditsGranted = 6L,
                grantedAt = grantedAt + 60_000L
            )
            val res3 = h.repo.ingestSignedGrant(diffTime)
            assertTrue(res3 is E13CreditLotResult.Rejected)
            assertTrue((res3 as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.GrantReferenceConflict)

            val loaded = (h.repo.getLotById(h.businessId, original.id) as E13CreditLotResult.Verified).value
            assertEquals(original, loaded)
            assertEquals(1, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 09 credit lot immutable grant columns and delete are rejected by database triggers`() {
        val h = createHarness()
        try {
            val env = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-immutable-09",
                creditsGranted = 8L,
                rowIdForInsert = "lot-immutable-09"
            )
            val lot = (h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value.lot
            val sqlDb = h.db.openHelper.writableDatabase

            val forbiddenSqlMutations = listOf(
                "UPDATE partner_credit_lots SET id = 'lot-hacked' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET business_id = 'other-biz' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET partner_profile_id = '${h.secondPartnerProfileId}' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET grant_reference_id = 'other-ref' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET grant_payload_json = '{\"hacked\":true}' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET grant_signature = 'tampered' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET grant_signing_key_id = 'other-key' WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET credits_granted = 99 WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET granted_at = ${lot.grantedAt + 1000L} WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET expires_at = ${lot.expiresAt + 1000L} WHERE id = ?" to arrayOf<Any?>(lot.id),
                "UPDATE partner_credit_lots SET credits_remaining = 9 WHERE id = ?" to arrayOf<Any?>(lot.id),
                "DELETE FROM partner_credit_lots WHERE id = ?" to arrayOf<Any?>(lot.id)
            )

            for ((sql, args) in forbiddenSqlMutations) {
                try {
                    sqlDb.execSQL(sql, args)
                    fail("Expected SQLite trigger to reject mutation: $sql")
                } catch (_: SQLiteException) {
                    // Expected trigger/FK abort
                }
            }

            val reloaded = (h.repo.getLotById(h.businessId, lot.id) as E13CreditLotResult.Verified).value
            assertEquals(lot, reloaded)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 10 integer-only credits reject fractional exponent zero negative and unsafe integers`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)

            fun rawWithCreditsToken(token: String): String = """
                {
                  "schema_version":1,
                  "purpose":"E13_PARTNER_CREDIT_GRANT_V1",
                  "grant_reference_id":"grant-int-check",
                  "business_id":"${h.businessId}",
                  "partner_profile_id":"${h.partnerProfileId}",
                  "credits_granted":$token,
                  "granted_at":$grantedAt,
                  "expires_at":$expiresAt
                }
            """.trimIndent()

            val badTokens = listOf("2.5", "2.0", "1e2", "\"5\"", "0", "-3", "9007199254740992")
            for (token in badTokens) {
                val raw = rawWithCreditsToken(token)
                val parsed = VerifiedPartnerCreditGrant.parseStrictGrantClaims(raw)
                assertTrue("Expected non-integer/invalid token '$token' to be rejected, got $parsed", parsed is E13CreditLotResult.Rejected)
            }

            // Confirm domain and entity credit fields are strictly primitive 64-bit integer Long (no Float/Double)
            val domainCreditFields = PartnerCreditLot::class.java.declaredFields
                .filter { it.name in setOf("creditsGranted", "creditsRemaining") }
            assertEquals(2, domainCreditFields.size)
            domainCreditFields.forEach { field ->
                assertEquals(java.lang.Long.TYPE, field.type)
            }
            val entityCreditFields = PartnerCreditLotEntity::class.java.declaredFields
                .filter { it.name in setOf("creditsGranted", "creditsRemaining") }
            assertEquals(2, entityCreditFields.size)
            entityCreditFields.forEach { field ->
                assertEquals(java.lang.Long.TYPE, field.type)
            }
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 11 expiry calculation adds 12 calendar months in UTC for normal and 366-day leap-span dates`() {
        val grantedNormal = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 20, 30, 456)
        val expectedNormal = E13TestSigningFixture.utcMillis(2026, 3, 15, 10, 20, 30, 456)
        val resNormal = UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(grantedNormal)
        assertEquals(E13CreditLotResult.Verified(expectedNormal), resNormal)

        // Spans Feb 29, 2024 (366 days, not fixed 365 * 86400s)
        val grantedBeforeLeapDay = E13TestSigningFixture.utcMillis(2024, 1, 15, 0, 0, 0, 0)
        val expectedAfterLeapDay = E13TestSigningFixture.utcMillis(2025, 1, 15, 0, 0, 0, 0)
        val resLeapSpan = UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(grantedBeforeLeapDay)
        assertEquals(E13CreditLotResult.Verified(expectedAfterLeapDay), resLeapSpan)
        assertEquals(366L * 86_400_000L, (resLeapSpan as E13CreditLotResult.Verified).value - grantedBeforeLeapDay)
    }

    @Test
    fun `test 12 expiry calculation supports UTC calendar month-end clamp`() {
        // 12-month calendar preservation for 31-day & 30-day month ends
        val jan31 = E13TestSigningFixture.utcMillis(2025, 1, 31, 23, 59, 59, 999)
        val jan31NextYear = E13TestSigningFixture.utcMillis(2026, 1, 31, 23, 59, 59, 999)
        assertEquals(
            E13CreditLotResult.Verified(jan31NextYear),
            UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(jan31)
        )

        val apr30 = E13TestSigningFixture.utcMillis(2025, 4, 30, 18, 0, 0, 0)
        val apr30NextYear = E13TestSigningFixture.utcMillis(2026, 4, 30, 18, 0, 0, 0)
        assertEquals(
            E13CreditLotResult.Verified(apr30NextYear),
            UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(apr30)
        )

        // Direct month-end clamping verification via addCalendarMonthsUtcWithMonthEndClamp
        assertEquals(
            E13CreditLotResult.Verified(E13TestSigningFixture.utcMillis(2025, 2, 28, 23, 59, 59, 999)),
            UtcCalendarCreditExpiryCalculator.addCalendarMonthsUtcWithMonthEndClamp(jan31, 1L)
        )
        val jan31Leap = E13TestSigningFixture.utcMillis(2024, 1, 31, 12, 0, 0, 0)
        assertEquals(
            E13CreditLotResult.Verified(E13TestSigningFixture.utcMillis(2024, 2, 29, 12, 0, 0, 0)),
            UtcCalendarCreditExpiryCalculator.addCalendarMonthsUtcWithMonthEndClamp(jan31Leap, 1L)
        )
    }

    @Test
    fun `test 13 leap year grant on 2024-02-29 clamps cleanly to 2025-02-28 UTC preserving time of day`() {
        val leapGrant = E13TestSigningFixture.utcMillis(2024, 2, 29, 12, 34, 56, 789)
        val clampedExpiry = E13TestSigningFixture.utcMillis(2025, 2, 28, 12, 34, 56, 789)
        assertEquals(
            E13CreditLotResult.Verified(clampedExpiry),
            UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(leapGrant)
        )
    }

    @Test
    fun `test 14 expiry calculation is invariant across local timezones and DST boundaries`() {
        val originalTz = TimeZone.getDefault()
        try {
            // 2024-02-28T20:00:00Z is 2024-02-29T03:00:00+07:00 in Asia/Jakarta!
            // UTC rules must NOT treat it as Feb 29.
            val utcFeb28Evening = E13TestSigningFixture.utcMillis(2024, 2, 28, 20, 0, 0, 0)
            val expectedUtc = E13TestSigningFixture.utcMillis(2025, 2, 28, 20, 0, 0, 0)

            // US DST spring-forward boundary: 2024-03-10T06:30:00Z
            val dstUtc = E13TestSigningFixture.utcMillis(2024, 3, 10, 6, 30, 0, 0)
            val expectedDstUtc = E13TestSigningFixture.utcMillis(2025, 3, 10, 6, 30, 0, 0)

            for (tzId in listOf("UTC", "Asia/Jakarta", "America/New_York", "Pacific/Honolulu")) {
                TimeZone.setDefault(TimeZone.getTimeZone(tzId))
                assertEquals(
                    "Mismatch under timezone $tzId",
                    E13CreditLotResult.Verified(expectedUtc),
                    UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(utcFeb28Evening)
                )
                assertEquals(
                    "DST mismatch under timezone $tzId",
                    E13CreditLotResult.Verified(expectedDstUtc),
                    UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(dstUtc)
                )
            }
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun `test 15 expired lot and exact expires_at equality boundary are ineligible and skipped`() {
        val h = createHarness()
        try {
            val granted1 = E13TestSigningFixture.utcMillis(2024, 1, 1, 0, 0, 0)
            val lot1 = ((h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-exp-soon",
                    creditsGranted = 5L,
                    grantedAt = granted1,
                    rowIdForInsert = "lot-exp-soon"
                )
            ) as E13CreditLotResult.Verified).value as E13GrantIngestionOutcome.Persisted).lot

            val granted2 = E13TestSigningFixture.utcMillis(2024, 6, 1, 0, 0, 0)
            val lot2 = ((h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-exp-later",
                    creditsGranted = 5L,
                    grantedAt = granted2,
                    rowIdForInsert = "lot-exp-later"
                )
            ) as E13CreditLotResult.Verified).value as E13GrantIngestionOutcome.Persisted).lot

            // At 1ms before lot1.expiresAt -> lot1 IS eligible and selected first
            val beforeBoundary = h.repo.evaluateLotEligibility(h.businessId, lot1.id, lot1.expiresAt - 1L)
            assertTrue(beforeBoundary is E13CreditLotResult.Verified)
            assertEquals(
                lot1.id,
                (h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, lot1.expiresAt - 1L)
                    as E13CreditLotResult.Verified).value.id
            )

            // At exact lot1.expiresAt -> lot1 expires (`expires_at > atUtcMillis` fails); FEFO skips to lot2
            val atBoundary = h.repo.evaluateLotEligibility(h.businessId, lot1.id, lot1.expiresAt)
            assertTrue(atBoundary is E13CreditLotResult.Rejected)
            assertTrue((atBoundary as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.LotExpired)
            assertEquals(
                lot2.id,
                (h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, lot1.expiresAt)
                    as E13CreditLotResult.Verified).value.id
            )

            // Explicit EXPIRED status row in DB is also skipped / rejected
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE partner_credit_lots SET status = 'EXPIRED' WHERE id = ?",
                arrayOf(lot1.id)
            )
            val expiredStatusEval = h.repo.evaluateLotEligibility(h.businessId, lot1.id, granted1 + 1000L)
            assertTrue((expiredStatusEval as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.LotStatusIneligible)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 16 exhausted lot with zero remaining credits and DEPLETED status is ineligible`() {
        val h = createHarness()
        try {
            val granted1 = E13TestSigningFixture.utcMillis(2025, 1, 1, 0, 0, 0)
            val lot1 = ((h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-depleted-1",
                    creditsGranted = 2L,
                    grantedAt = granted1,
                    rowIdForInsert = "lot-depleted-1"
                )
            ) as E13CreditLotResult.Verified).value as E13GrantIngestionOutcome.Persisted).lot

            val granted2 = E13TestSigningFixture.utcMillis(2025, 2, 1, 0, 0, 0)
            val lot2 = ((h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-active-2",
                    creditsGranted = 4L,
                    grantedAt = granted2,
                    rowIdForInsert = "lot-active-2"
                )
            ) as E13CreditLotResult.Verified).value as E13GrantIngestionOutcome.Persisted).lot

            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE partner_credit_lots SET credits_remaining = 0, status = 'DEPLETED' WHERE id = ?",
                arrayOf(lot1.id)
            )

            val evalDepleted = h.repo.evaluateLotEligibility(h.businessId, lot1.id, granted2 + 1000L)
            assertTrue((evalDepleted as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.LotDepleted)

            val selected = (h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, granted2 + 1000L)
                as E13CreditLotResult.Verified).value
            assertEquals(lot2.id, selected.id)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 17 ineligible statuses corrupted lot invariants and contracted status-only behavior`() {
        val h = createHarness()
        try {
            // Confirm PartnerCreditLotStatus strictly matches DEC-143 & DDL ('ACTIVE', 'EXPIRED', 'DEPLETED')
            assertEquals(
                setOf("ACTIVE", "EXPIRED", "DEPLETED"),
                PartnerCreditLotStatus.entries.map { it.name }.toSet()
            )
            assertEquals(null, PartnerCreditLotStatus.fromWireValueOrNull("REVOKED"))
            assertEquals(null, PartnerCreditLotStatus.fromWireValueOrNull("SUSPENDED"))
            assertEquals(null, PartnerCreditLotStatus.fromWireValueOrNull("RESTORED"))

            val granted = E13TestSigningFixture.utcMillis(2025, 3, 15, 0, 0, 0)
            val lot = ((h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-corrupt-check",
                    creditsGranted = 3L,
                    grantedAt = granted,
                    rowIdForInsert = "lot-corrupt-check"
                )
            ) as E13CreditLotResult.Verified).value as E13GrantIngestionOutcome.Persisted).lot

            // Negative evaluation timestamp fails closed cleanly
            val negEval = h.repo.evaluateLotEligibility(h.businessId, lot.id, -1L)
            assertTrue((negEval as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.InvalidInput)

            // Domain evaluator rejects corrupted lot invariants (e.g. forged expiresAt not equal to 12-month UTC)
            val forgedDomainLot = lot.copy(expiresAt = lot.expiresAt + 1_000L)
            val corruptEval = evaluator.evaluateEligibility(forgedDomainLot, granted + 1_000L)
            assertTrue((corruptEval as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.CorruptedLotRecord)

            // EXPIRED domain lot fails even if creditsRemaining > 0
            val expiredDomainLot = lot.copy(status = PartnerCreditLotStatus.EXPIRED)
            val expEval = evaluator.evaluateEligibility(expiredDomainLot, granted + 1_000L)
            assertTrue((expEval as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.LotStatusIneligible)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 18 FEFO selects earliest expires_at lot regardless of ingestion order`() {
        val h = createHarness()
        try {
            val gLater = E13TestSigningFixture.utcMillis(2025, 6, 1, 9, 0, 0)
            val gEarlier = E13TestSigningFixture.utcMillis(2025, 2, 1, 9, 0, 0)
            val gMiddle = E13TestSigningFixture.utcMillis(2025, 4, 1, 9, 0, 0)

            // Ingest out of chronological order: June -> Feb -> April
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(h, grantReferenceId = "ref-jun", creditsGranted = 5L, grantedAt = gLater, rowIdForInsert = "lot-jun")
            )
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(h, grantReferenceId = "ref-feb", creditsGranted = 5L, grantedAt = gEarlier, rowIdForInsert = "lot-feb")
            )
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(h, grantReferenceId = "ref-apr", creditsGranted = 5L, grantedAt = gMiddle, rowIdForInsert = "lot-apr")
            )

            val evalTime = E13TestSigningFixture.utcMillis(2025, 7, 1, 0, 0, 0)
            val selectedDb = (h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, evalTime)
                as E13CreditLotResult.Verified).value
            assertEquals("lot-feb", selectedDb.id)

            // Verify pure domain evaluator produces identical FEFO order
            val allLots = (h.repo.listLotsForPartner(h.businessId, h.partnerProfileId) as E13CreditLotResult.Verified).value
            val selectedDomain = (evaluator.selectNextEligibleFefoLot(
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                lots = allLots.reversed(),
                atUtcMillis = evalTime
            ) as E13CreditLotResult.Verified).value
            assertEquals("lot-feb", selectedDomain.id)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 19 deterministic FEFO tie-breakers use granted_at ASC then id ASC`() {
        val h = createHarness()
        try {
            // 1. Tie-breaker on granted_at ASC when expires_at is identical:
            // 2024-02-29T10:00:00Z and 2024-02-28T10:00:00Z do NOT match, EXCEPT:
            // Notice 2025-02-28T10:00:00Z is BOTH the clamped expiry of 2024-02-29T10:00:00Z
            // AND the exact expiry of 2024-02-28T10:00:00Z!
            val granted28 = E13TestSigningFixture.utcMillis(2024, 2, 28, 10, 0, 0)
            val granted29 = E13TestSigningFixture.utcMillis(2024, 2, 29, 10, 0, 0)
            val sharedExpiry = E13TestSigningFixture.utcMillis(2025, 2, 28, 10, 0, 0)
            assertEquals(sharedExpiry, E13TestSigningFixture.expectedExpiryUtcMillis(granted28))
            assertEquals(sharedExpiry, E13TestSigningFixture.expectedExpiryUtcMillis(granted29))

            // Ingest granted29 FIRST with lexicographically smaller id ("lot-a-29")
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "ref-tie-29",
                    creditsGranted = 3L,
                    grantedAt = granted29,
                    expiresAt = sharedExpiry,
                    rowIdForInsert = "lot-a-29"
                )
            )
            // Ingest granted28 SECOND with larger id ("lot-z-28")
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "ref-tie-28",
                    creditsGranted = 3L,
                    grantedAt = granted28,
                    expiresAt = sharedExpiry,
                    rowIdForInsert = "lot-z-28"
                )
            )

            val evalTime = E13TestSigningFixture.utcMillis(2024, 6, 1, 0, 0, 0)
            val winnerByGrantedAt = (h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, evalTime)
                as E13CreditLotResult.Verified).value
            assertEquals("lot-z-28", winnerByGrantedAt.id)

            // 2. Tie-breaker on id ASC when BOTH expires_at AND granted_at are identical (partner B)
            val sameGrant = E13TestSigningFixture.utcMillis(2025, 5, 10, 8, 0, 0)
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "ref-id-tie-b",
                    partnerProfileId = h.secondPartnerProfileId,
                    creditsGranted = 2L,
                    grantedAt = sameGrant,
                    rowIdForInsert = "lot-id-002"
                )
            )
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "ref-id-tie-a",
                    partnerProfileId = h.secondPartnerProfileId,
                    creditsGranted = 2L,
                    grantedAt = sameGrant,
                    rowIdForInsert = "lot-id-001"
                )
            )
            val winnerById = (h.repo.selectNextEligibleFefoLot(
                h.businessId,
                h.secondPartnerProfileId,
                sameGrant + 1000L
            ) as E13CreditLotResult.Verified).value
            assertEquals("lot-id-001", winnerById.id)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 20 no eligible lot returns controlled failure with zero DB mutation and migrated v8-to-v9 DB matches parity`() {
        val h = createHarness(dbName = "e13_v8_to_v9_parity.db")
        try {
            val evalTime = E13TestSigningFixture.utcMillis(2026, 12, 1, 0, 0, 0)

            // 1. Empty table -> controlled NoEligibleCreditLot, 0 rows
            val emptyRes = h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, evalTime)
            assertTrue(emptyRes is E13CreditLotResult.Rejected)
            assertTrue((emptyRes as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.NoEligibleCreditLot)
            assertEquals(0, runBlocking { h.db.partnerCreditLotDao().countAll() })

            // 2. Seed one expired lot for partner A and one active lot ONLY for partner B
            val oldGrant = E13TestSigningFixture.utcMillis(2024, 1, 1, 0, 0, 0)
            val activeGrantB = E13TestSigningFixture.utcMillis(2026, 5, 1, 0, 0, 0)
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "ref-migrated-a-exp",
                    partnerProfileId = h.partnerProfileId,
                    creditsGranted = 4L,
                    grantedAt = oldGrant,
                    rowIdForInsert = "lot-migrated-a-exp"
                )
            )
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "ref-migrated-b-act",
                    partnerProfileId = h.secondPartnerProfileId,
                    creditsGranted = 6L,
                    grantedAt = activeGrantB,
                    rowIdForInsert = "lot-migrated-b-act"
                )
            )

            val beforeSnapshot = (h.repo.listLotsForBusiness(h.businessId) as E13CreditLotResult.Verified).value

            // Partner A has no eligible lot at evalTime (lot expired and partner B's lot cannot leak across partners)
            val noLotForPartnerA = h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, evalTime)
            assertTrue(noLotForPartnerA is E13CreditLotResult.Rejected)
            assertTrue((noLotForPartnerA as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.NoEligibleCreditLot)

            // Zero DB mutation on no-eligible failure
            val afterSnapshot = (h.repo.listLotsForBusiness(h.businessId) as E13CreditLotResult.Verified).value
            assertEquals(beforeSnapshot, afterSnapshot)

            // Partner B succeeds cleanly on migrated v8->v9 schema + triggers
            val selectedB = (h.repo.selectNextEligibleFefoLot(h.businessId, h.secondPartnerProfileId, evalTime)
                as E13CreditLotResult.Verified).value
            assertEquals("lot-migrated-b-act", selectedB.id)
        } finally {
            h.db.close()
        }
    }

    private fun assertAllSixReadApisReject(
        h: Harness,
        lotId: String,
        grantReferenceId: String,
        partnerProfileId: String,
        evalTime: Long,
        expectedFailureCheck: (E13CreditLotFailure) -> Boolean
    ) {
        val byId = h.repo.getLotById(h.businessId, lotId)
        assertTrue("getLotById must reject invalid persisted grant, got $byId", byId is E13CreditLotResult.Rejected)
        assertTrue(expectedFailureCheck((byId as E13CreditLotResult.Rejected).failure))

        val byRef = h.repo.getLotByGrantReference(h.businessId, grantReferenceId)
        assertTrue("getLotByGrantReference must reject invalid persisted grant, got $byRef", byRef is E13CreditLotResult.Rejected)
        assertTrue(expectedFailureCheck((byRef as E13CreditLotResult.Rejected).failure))

        val eval = h.repo.evaluateLotEligibility(h.businessId, lotId, evalTime)
        assertTrue("evaluateLotEligibility must reject invalid persisted grant, got $eval", eval is E13CreditLotResult.Rejected)
        assertTrue(expectedFailureCheck((eval as E13CreditLotResult.Rejected).failure))

        val fefo = h.repo.selectNextEligibleFefoLot(h.businessId, partnerProfileId, evalTime)
        assertTrue("selectNextEligibleFefoLot must reject invalid persisted grant, got $fefo", fefo is E13CreditLotResult.Rejected)
        assertTrue(expectedFailureCheck((fefo as E13CreditLotResult.Rejected).failure))

        val listPartner = h.repo.listLotsForPartner(h.businessId, partnerProfileId)
        assertTrue("listLotsForPartner must reject invalid persisted grant, got $listPartner", listPartner is E13CreditLotResult.Rejected)
        assertTrue(expectedFailureCheck((listPartner as E13CreditLotResult.Rejected).failure))

        val listBusiness = h.repo.listLotsForBusiness(h.businessId)
        assertTrue("listLotsForBusiness must reject invalid persisted grant, got $listBusiness", listBusiness is E13CreditLotResult.Rejected)
        assertTrue(expectedFailureCheck((listBusiness as E13CreditLotResult.Rejected).failure))
    }

    @Test
    fun `test 21 audit remediation persisted payload modified with matching columns still rejected by signature verification`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)
            val originalEnv = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-tamper-col-sync",
                creditsGranted = 10L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                rowIdForInsert = "lot-tamper-col-sync"
            )

            // Craft a persisted row whose payload claims AND table columns were BOTH altered to 999 credits,
            // while keeping the original ECDSA signature generated for 10 credits.
            val tamperedPayload = E13TestSigningFixture.buildE13GrantClaimsJson(
                grantReferenceId = "grant-tamper-col-sync",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                creditsGranted = 999L,
                grantedAt = grantedAt,
                expiresAt = expiresAt
            )
            val tamperedEntity = PartnerCreditLotEntity(
                id = "lot-tamper-col-sync",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                grantReferenceId = "grant-tamper-col-sync",
                grantPayloadJson = jcs.canonicalizeToString(tamperedPayload).let {
                    (it as com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult.Verified).value
                },
                grantSignature = originalEnv.grantSignature,
                grantSigningKeyId = h.keyId,
                creditsGranted = 999L,
                creditsRemaining = 999L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                status = PartnerCreditLotStatus.ACTIVE.name
            )
            E13TestSigningFixture.insertCreditLotSql(h.db.openHelper.writableDatabase, tamperedEntity)

            val directVerify = h.grantVerifier.verifyPersistedGrant(tamperedEntity)
            assertTrue(directVerify is E13CreditLotResult.Rejected)
            assertTrue((directVerify as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.InvalidGrantSignature)

            assertAllSixReadApisReject(
                h = h,
                lotId = tamperedEntity.id,
                grantReferenceId = tamperedEntity.grantReferenceId,
                partnerProfileId = h.partnerProfileId,
                evalTime = grantedAt + 1_000L
            ) { it is E13CreditLotFailure.InvalidGrantSignature }
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 22 audit remediation persisted signature modified is rejected`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)
            val validEnv = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-bad-stored-sig",
                creditsGranted = 8L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                rowIdForInsert = "lot-bad-stored-sig"
            )
            val sigBytes = Base64.getDecoder().decode(validEnv.grantSignature)
            sigBytes[sigBytes.lastIndex] = (sigBytes.last().toInt() xor 0xFF).toByte()
            val corruptedSig = Base64.getEncoder().encodeToString(sigBytes)

            val entity = PartnerCreditLotEntity(
                id = "lot-bad-stored-sig",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                grantReferenceId = "grant-bad-stored-sig",
                grantPayloadJson = validEnv.rawGrantPayloadJson,
                grantSignature = corruptedSig,
                grantSigningKeyId = h.keyId,
                creditsGranted = 8L,
                creditsRemaining = 8L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                status = PartnerCreditLotStatus.ACTIVE.name
            )
            E13TestSigningFixture.insertCreditLotSql(h.db.openHelper.writableDatabase, entity)

            val directVerify = h.grantVerifier.verifyPersistedGrant(entity)
            assertTrue(directVerify is E13CreditLotResult.Rejected)
            assertTrue(
                (directVerify as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.InvalidGrantSignature ||
                    directVerify.failure is E13CreditLotFailure.MalformedGrantSignature
            )

            assertAllSixReadApisReject(
                h = h,
                lotId = entity.id,
                grantReferenceId = entity.grantReferenceId,
                partnerProfileId = h.partnerProfileId,
                evalTime = grantedAt + 1_000L
            ) {
                it is E13CreditLotFailure.InvalidGrantSignature ||
                    it is E13CreditLotFailure.MalformedGrantSignature
            }

            // Even retrying the identical grant must fail closed rather than returning IdempotentNoOp for a tampered stored row
            val retryRes = h.repo.ingestSignedGrant(validEnv)
            assertTrue(retryRes is E13CreditLotResult.Rejected)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 23 audit remediation persisted unknown signing key id is rejected`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(grantedAt)
            val validEnv = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-unknown-stored-key",
                creditsGranted = 6L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                rowIdForInsert = "lot-unknown-stored-key"
            )
            val entity = PartnerCreditLotEntity(
                id = "lot-unknown-stored-key",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                grantReferenceId = "grant-unknown-stored-key",
                grantPayloadJson = validEnv.rawGrantPayloadJson,
                grantSignature = validEnv.grantSignature,
                grantSigningKeyId = "untrusted-or-rotated-unknown-key",
                creditsGranted = 6L,
                creditsRemaining = 6L,
                grantedAt = grantedAt,
                expiresAt = expiresAt,
                status = PartnerCreditLotStatus.ACTIVE.name
            )
            E13TestSigningFixture.insertCreditLotSql(h.db.openHelper.writableDatabase, entity)

            val directVerify = h.grantVerifier.verifyPersistedGrant(entity)
            assertTrue(directVerify is E13CreditLotResult.Rejected)
            assertTrue((directVerify as E13CreditLotResult.Rejected).failure is E13CreditLotFailure.UnknownGrantSigningKey)

            assertAllSixReadApisReject(
                h = h,
                lotId = entity.id,
                grantReferenceId = entity.grantReferenceId,
                partnerProfileId = h.partnerProfileId,
                evalTime = grantedAt + 1_000L
            ) { it is E13CreditLotFailure.UnknownGrantSigningKey }
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 24 audit remediation persisted valid payload and valid signature are accepted across verifier and all read APIs`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val env = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-valid-read-all",
                creditsGranted = 15L,
                grantedAt = grantedAt,
                rowIdForInsert = "lot-valid-read-all"
            )
            val persisted = ((h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
                as E13GrantIngestionOutcome.Persisted).lot

            val entity = h.db.partnerCreditLotDao().getByIdSync(persisted.id)!!
            assertTrue(h.grantVerifier.verifyPersistedGrant(entity) is E13CreditLotResult.Verified)

            assertEquals(persisted, (h.repo.getLotById(h.businessId, persisted.id) as E13CreditLotResult.Verified).value)
            assertEquals(
                persisted,
                (h.repo.getLotByGrantReference(h.businessId, persisted.grantReferenceId) as E13CreditLotResult.Verified).value
            )
            assertEquals(
                persisted,
                (h.repo.evaluateLotEligibility(h.businessId, persisted.id, grantedAt + 1_000L) as E13CreditLotResult.Verified).value
            )
            assertEquals(
                persisted,
                (h.repo.selectNextEligibleFefoLot(h.businessId, h.partnerProfileId, grantedAt + 1_000L) as E13CreditLotResult.Verified).value
            )
            assertEquals(
                listOf(persisted),
                (h.repo.listLotsForPartner(h.businessId, h.partnerProfileId) as E13CreditLotResult.Verified).value
            )
            assertEquals(
                listOf(persisted),
                (h.repo.listLotsForBusiness(h.businessId) as E13CreditLotResult.Verified).value
            )
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 25 audit remediation all read APIs reject invalid persisted grant including list APIs when valid lots coexist`() {
        val h = createHarness()
        try {
            val grantedValid = E13TestSigningFixture.utcMillis(2025, 4, 1, 9, 0, 0)
            val validLot = ((h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-valid-sibling",
                    partnerProfileId = h.partnerProfileId,
                    creditsGranted = 5L,
                    grantedAt = grantedValid,
                    rowIdForInsert = "lot-valid-sibling"
                )
            ) as E13CreditLotResult.Verified).value as E13GrantIngestionOutcome.Persisted).lot

            // Insert a second lot for partner B whose payload has wrong purpose (E11 instead of E13),
            // even though it was signed with the known key and matches every column.
            val grantedBad = E13TestSigningFixture.utcMillis(2025, 2, 1, 9, 0, 0)
            val expiresBad = E13TestSigningFixture.expectedExpiryUtcMillis(grantedBad)
            val wrongPurposeJson = E13TestSigningFixture.buildE13GrantClaimsJson(
                purpose = EcdsaPartnerProfileSyncAuthenticator.PURPOSE_E11_PARTNER_SYNC_V1,
                grantReferenceId = "grant-wrong-purpose-persisted",
                businessId = h.businessId,
                partnerProfileId = h.secondPartnerProfileId,
                creditsGranted = 4L,
                grantedAt = grantedBad,
                expiresAt = expiresBad
            )
            val wrongPurposeEnv = E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = h.businessId,
                expectedPartnerProfileId = h.secondPartnerProfileId,
                rawGrantPayloadJson = wrongPurposeJson,
                keyId = h.keyId,
                keyPair = h.keyPair
            )
            val badEntity = PartnerCreditLotEntity(
                id = "lot-wrong-purpose-persisted",
                businessId = h.businessId,
                partnerProfileId = h.secondPartnerProfileId,
                grantReferenceId = "grant-wrong-purpose-persisted",
                grantPayloadJson = wrongPurposeJson,
                grantSignature = wrongPurposeEnv.grantSignature,
                grantSigningKeyId = h.keyId,
                creditsGranted = 4L,
                creditsRemaining = 4L,
                grantedAt = grantedBad,
                expiresAt = expiresBad,
                status = PartnerCreditLotStatus.ACTIVE.name
            )
            E13TestSigningFixture.insertCreditLotSql(h.db.openHelper.writableDatabase, badEntity)

            assertAllSixReadApisReject(
                h = h,
                lotId = badEntity.id,
                grantReferenceId = badEntity.grantReferenceId,
                partnerProfileId = h.secondPartnerProfileId,
                evalTime = grantedValid + 1_000L
            ) { it is E13CreditLotFailure.InvalidGrantPurpose }

            // Partner A reads still work cleanly when Partner A has no corrupted lots
            assertEquals(
                listOf(validLot),
                (h.repo.listLotsForPartner(h.businessId, h.partnerProfileId) as E13CreditLotResult.Verified).value
            )
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 26 audit remediation FEFO fails closed when earliest candidate is invalid and never falls through to next lot`() {
        val h = createHarness()
        try {
            // Later valid lot (expires later -> 2026-06-01)
            val laterGrant = E13TestSigningFixture.utcMillis(2025, 6, 1, 9, 0, 0)
            h.repo.ingestSignedGrant(
                buildValidSignedEnvelope(
                    h = h,
                    grantReferenceId = "grant-fefo-valid-later",
                    creditsGranted = 10L,
                    grantedAt = laterGrant,
                    rowIdForInsert = "lot-fefo-valid-later"
                )
            )

            // Earlier corrupted candidate (expires earlier -> 2026-02-01), with altered signature
            val earlierGrant = E13TestSigningFixture.utcMillis(2025, 2, 1, 9, 0, 0)
            val earlierExpiry = E13TestSigningFixture.expectedExpiryUtcMillis(earlierGrant)
            val earlierEnv = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-fefo-corrupt-earliest",
                creditsGranted = 5L,
                grantedAt = earlierGrant,
                expiresAt = earlierExpiry,
                rowIdForInsert = "lot-fefo-corrupt-earliest"
            )
            val sigBytes = Base64.getDecoder().decode(earlierEnv.grantSignature)
            sigBytes[sigBytes.lastIndex] = (sigBytes.last().toInt() xor 0xFF).toByte()
            val corruptedEarliest = PartnerCreditLotEntity(
                id = "lot-fefo-corrupt-earliest",
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                grantReferenceId = "grant-fefo-corrupt-earliest",
                grantPayloadJson = earlierEnv.rawGrantPayloadJson,
                grantSignature = Base64.getEncoder().encodeToString(sigBytes),
                grantSigningKeyId = h.keyId,
                creditsGranted = 5L,
                creditsRemaining = 5L,
                grantedAt = earlierGrant,
                expiresAt = earlierExpiry,
                status = PartnerCreditLotStatus.ACTIVE.name
            )
            E13TestSigningFixture.insertCreditLotSql(h.db.openHelper.writableDatabase, corruptedEarliest)

            // FEFO candidate #1 is corruptedEarliest -> MUST fail closed and NEVER select lot-fefo-valid-later
            val fefoResult = h.repo.selectNextEligibleFefoLot(
                businessId = h.businessId,
                partnerProfileId = h.partnerProfileId,
                atUtcMillis = laterGrant + 1_000L
            )
            assertTrue("Expected FEFO fail-closed Rejected, got $fefoResult", fefoResult is E13CreditLotResult.Rejected)
            val failure = (fefoResult as E13CreditLotResult.Rejected).failure
            assertTrue(
                "Expected signature failure from corrupted FEFO candidate, got $failure",
                failure is E13CreditLotFailure.InvalidGrantSignature ||
                    failure is E13CreditLotFailure.MalformedGrantSignature
            )
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 27 audit remediation existing idempotency works across repeated grant ingestion`() {
        val h = createHarness()
        try {
            val env = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-remediation-idempotent",
                creditsGranted = 14L,
                rowIdForInsert = "lot-remediation-idempotent"
            )
            val first = (h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
            assertTrue(first is E13GrantIngestionOutcome.Persisted)

            val second = (h.repo.ingestSignedGrant(env.copy(rowIdForInsert = "lot-should-ignore"))
                as E13CreditLotResult.Verified).value
            assertTrue(second is E13GrantIngestionOutcome.IdempotentNoOp)
            assertEquals(first.lot, second.lot)
            assertEquals(1, runBlocking { h.db.partnerCreditLotDao().countAll() })
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 28 audit remediation consumed credits_remaining and DEPLETED status are preserved when identical grant is re-ingested`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val env = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-preserve-consumed",
                creditsGranted = 10L,
                grantedAt = grantedAt,
                rowIdForInsert = "lot-preserve-consumed"
            )
            val initial = ((h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
                as E13GrantIngestionOutcome.Persisted).lot
            assertEquals(10L, initial.creditsRemaining)

            // Partial consumption (10 -> 3 remaining, still ACTIVE)
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE partner_credit_lots SET credits_remaining = 3 WHERE id = ?",
                arrayOf(initial.id)
            )
            val retryPartial = (h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
            assertTrue(retryPartial is E13GrantIngestionOutcome.IdempotentNoOp)
            assertEquals(10L, retryPartial.lot.creditsGranted)
            assertEquals(3L, retryPartial.lot.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.ACTIVE, retryPartial.lot.status)

            // Full depletion (3 -> 0 remaining, DEPLETED)
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE partner_credit_lots SET credits_remaining = 0, status = 'DEPLETED' WHERE id = ?",
                arrayOf(initial.id)
            )
            val retryDepleted = (h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
            assertTrue(retryDepleted is E13GrantIngestionOutcome.IdempotentNoOp)
            assertEquals(10L, retryDepleted.lot.creditsGranted)
            assertEquals(0L, retryDepleted.lot.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.DEPLETED, retryDepleted.lot.status)

            val reloaded = (h.repo.getLotById(h.businessId, initial.id) as E13CreditLotResult.Verified).value!!
            assertEquals(0L, reloaded.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.DEPLETED, reloaded.status)
        } finally {
            h.db.close()
        }
    }

    @Test
    fun `test 29 consumeOneCreditInActiveTx enforces active tx, tenant, partner, eligibility, and DEPLETED transition`() {
        val h = createHarness()
        try {
            val grantedAt = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
            val env = buildValidSignedEnvelope(
                h = h,
                grantReferenceId = "grant-consume-tx-01",
                creditsGranted = 2L,
                grantedAt = grantedAt,
                rowIdForInsert = "lot-consume-tx-01"
            )
            val lot = ((h.repo.ingestSignedGrant(env) as E13CreditLotResult.Verified).value
                as E13GrantIngestionOutcome.Persisted).lot
            val atUtc = grantedAt + 5_000L

            // 1. Outside active transaction -> MissingActiveTransaction
            val noTx = h.repo.consumeOneCreditInActiveTx(h.businessId, h.partnerProfileId, lot.id, atUtc)
            assertTrue(noTx is E13CreditLotResult.Rejected && noTx.failure is E13CreditLotFailure.MissingActiveTransaction)

            // 2. Partner mismatch -> PartnerMismatch
            val wrongPartner = h.db.runInTransaction(java.util.concurrent.Callable {
                h.repo.consumeOneCreditInActiveTx(h.businessId, h.secondPartnerProfileId, lot.id, atUtc)
            })
            assertTrue(wrongPartner is E13CreditLotResult.Rejected && wrongPartner.failure is E13CreditLotFailure.PartnerMismatch)

            // 3. Expired boundary -> LotExpired
            val expiredBoundary = h.db.runInTransaction(java.util.concurrent.Callable {
                h.repo.consumeOneCreditInActiveTx(h.businessId, h.partnerProfileId, lot.id, lot.expiresAt)
            })
            assertTrue(expiredBoundary is E13CreditLotResult.Rejected && expiredBoundary.failure is E13CreditLotFailure.LotExpired)

            // 4. First valid credit consumption (2 -> 1, ACTIVE)
            val first = h.db.runInTransaction(java.util.concurrent.Callable {
                h.repo.consumeOneCreditInActiveTx(h.businessId, h.partnerProfileId, lot.id, atUtc)
            })
            assertTrue(first is E13CreditLotResult.Verified)
            assertEquals(1L, (first as E13CreditLotResult.Verified).value.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.ACTIVE, first.value.status)

            // 5. Second valid credit consumption (1 -> 0, DEPLETED)
            val second = h.db.runInTransaction(java.util.concurrent.Callable {
                h.repo.consumeOneCreditInActiveTx(h.businessId, h.partnerProfileId, lot.id, atUtc + 1_000L)
            })
            assertTrue(second is E13CreditLotResult.Verified)
            assertEquals(0L, (second as E13CreditLotResult.Verified).value.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.DEPLETED, second.value.status)

            // 6. Third attempt on depleted lot -> LotDepleted
            val third = h.db.runInTransaction(java.util.concurrent.Callable {
                h.repo.consumeOneCreditInActiveTx(h.businessId, h.partnerProfileId, lot.id, atUtc + 2_000L)
            })
            assertTrue(third is E13CreditLotResult.Rejected && third.failure is E13CreditLotFailure.LotDepleted)
        } finally {
            h.db.close()
        }
    }
}

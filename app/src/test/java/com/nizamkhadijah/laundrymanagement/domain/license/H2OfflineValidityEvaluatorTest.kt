package com.nizamkhadijah.laundrymanagement.domain.license

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class H2OfflineValidityEvaluatorTest {

    private val jcs = Rfc8785JcsCanonicalizer()
    private val parser = StrictJsonH2ClaimsParser(jcs)
    private val evaluator = DefaultH2OfflineValidityEvaluator()

    private fun parseClaims(
        status: String = "ACTIVE",
        issuedAt: Long = 1_700_000_000_000L,
        validUntil: Long? = null,
        lastValidatedAt: Long = 1_700_000_000_000L,
        mode: String = "PARTNER_CREDIT",
        enabled: Boolean = true
    ): H2LicenseClaims {
        val json = H2TestSigningFixture.buildClaimsJson(
            licenseStatus = status,
            issuedAt = issuedAt,
            validUntil = validUntil,
            lastValidatedAt = lastValidatedAt,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":$enabled,"mode":"$mode"}}"""
        )
        return (parser.parseClaims(json) as H2VerificationResult.Verified).value
    }

    @Test
    fun `offline 30-day boundary tested before, at, and after deadline with deterministic clock`() {
        val t0 = 1_700_000_000_000L
        val thirtyDays = 30L * 24L * 60L * 60L * 1000L
        val claims = parseClaims(issuedAt = t0, validUntil = null, lastValidatedAt = t0)

        var clockNow = t0 + thirtyDays - 1L
        val clock = H2Clock { clockNow }

        val before = evaluator.evaluate(claims, clock.nowUtcMillis())
        assertTrue(before is H2VerificationResult.Verified)
        assertEquals(t0 + thirtyDays, (before as H2VerificationResult.Verified).value.effectiveOfflineExpiresAt)

        clockNow = t0 + thirtyDays
        val atBoundary = evaluator.evaluate(claims, clock.nowUtcMillis())
        assertTrue("Exact 30-day boundary (<=) should remain valid", atBoundary is H2VerificationResult.Verified)

        clockNow = t0 + thirtyDays + 1L
        val after = evaluator.evaluate(claims, clock.nowUtcMillis())
        assertTrue((after as H2VerificationResult.Rejected).failure is H2VerificationFailure.OfflineValidationWindowExpired)
    }

    @Test
    fun `valid_until earlier than last_validated_at plus 30 days takes precedence`() {
        val t0 = 1_700_000_000_000L
        val tenDays = 10L * 24L * 60L * 60L * 1000L
        val claims = parseClaims(
            issuedAt = t0,
            validUntil = t0 + tenDays,
            lastValidatedAt = t0
        )

        val valid = evaluator.evaluate(claims, nowUtcMillis = t0 + tenDays)
        assertTrue(valid is H2VerificationResult.Verified)
        assertEquals(t0 + tenDays, (valid as H2VerificationResult.Verified).value.effectiveOfflineExpiresAt)

        val expired = evaluator.evaluate(claims, nowUtcMillis = t0 + tenDays + 1L)
        assertTrue((expired as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseExpiredValidUntil)
    }

    @Test
    fun `non-ACTIVE statuses EXPIRED, SUSPENDED, and REVOKED rejected fail-closed`() {
        val t0 = 1_700_000_000_000L
        listOf("EXPIRED", "SUSPENDED", "REVOKED").forEach { badStatus ->
            val claims = parseClaims(status = badStatus, issuedAt = t0, lastValidatedAt = t0)
            val result = evaluator.evaluate(claims, nowUtcMillis = t0 + 1_000L)
            assertTrue(result is H2VerificationResult.Rejected)
            assertTrue((result as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseStatusNotActive)
        }
    }

    @Test
    fun `detectable clock rollback and timestamp anomalies rejected`() {
        val t0 = 1_700_000_000_000L
        val claims = parseClaims(issuedAt = t0, lastValidatedAt = t0 + 5_000L)

        // Negative device clock
        assertTrue(
            (evaluator.evaluate(claims, nowUtcMillis = -1L) as H2VerificationResult.Rejected).failure
                is H2VerificationFailure.ClockRollbackDetected
        )
        // Device clock before issued_at
        assertTrue(
            (evaluator.evaluate(claims, nowUtcMillis = t0 - 1L) as H2VerificationResult.Rejected).failure
                is H2VerificationFailure.ClockRollbackDetected
        )
        // Device clock before last_validated_at
        assertTrue(
            (evaluator.evaluate(claims, nowUtcMillis = t0 + 4_999L) as H2VerificationResult.Rejected).failure
                is H2VerificationFailure.ClockRollbackDetected
        )
        // Device clock rolled back before cached row updated_at
        assertTrue(
            (evaluator.evaluate(
                claims = claims,
                nowUtcMillis = t0 + 10_000L,
                cachedRowUpdatedAtMillis = t0 + 20_000L
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.ClockRollbackDetected
        )
    }
}

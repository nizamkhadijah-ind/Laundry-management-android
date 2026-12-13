package com.nizamkhadijah.laundrymanagement.domain.partner

import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.security.KeyPair
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.json.JSONObject

/**
 * Test-only ECDSA P-256 grant signing & SQLite seeding fixture for M3-B4 (E13).
 * Never ship test private keys or SQL bypass helpers in `app/src/main`.
 */
object E13TestSigningFixture {

    fun generateKeyPair(): KeyPair = H2TestSigningFixture.generateP256KeyPair()

    fun utcMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 0,
        minute: Int = 0,
        second: Int = 0,
        millis: Int = 0
    ): Long {
        return ZonedDateTime.of(
            year,
            month,
            day,
            hour,
            minute,
            second,
            millis * 1_000_000,
            ZoneOffset.UTC
        ).toInstant().toEpochMilli()
    }

    fun expectedExpiryUtcMillis(grantedAtUtcMillis: Long): Long {
        return (UtcCalendarCreditExpiryCalculator.calculateExpiryUtcMillis(grantedAtUtcMillis)
            as E13CreditLotResult.Verified).value
    }

    fun buildE13GrantClaimsJson(
        schemaVersion: Int = E13CreditLotContract.GRANT_SCHEMA_VERSION_V1,
        purpose: String = E13CreditLotContract.PURPOSE_E13_CREDIT_GRANT_V1,
        grantReferenceId: String,
        businessId: String,
        partnerProfileId: String,
        creditsGranted: Long,
        grantedAt: Long,
        expiresAt: Long = expectedExpiryUtcMillis(grantedAt)
    ): String {
        return JSONObject().apply {
            put("schema_version", schemaVersion)
            put("purpose", purpose)
            put("grant_reference_id", grantReferenceId)
            put("business_id", businessId)
            put("partner_profile_id", partnerProfileId)
            put("credits_granted", creditsGranted)
            put("granted_at", grantedAt)
            put("expires_at", expiresAt)
        }.toString()
    }

    fun buildSignedGrantEnvelope(
        expectedBusinessId: String,
        expectedPartnerProfileId: String? = null,
        rawGrantPayloadJson: String,
        keyId: String,
        keyPair: KeyPair,
        signatureAlgorithm: String = E13CreditLotContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
        expectedColumns: E13ExpectedLotColumns? = null,
        rowIdForInsert: String? = null,
        jcs: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
    ): SignedPartnerCreditGrantEnvelope {
        val canonicalBytes = (jcs.canonicalize(rawGrantPayloadJson) as H2VerificationResult.Verified).value
        val signatureBase64Der = H2TestSigningFixture.signCanonicalBytes(keyPair.private, canonicalBytes)
        return SignedPartnerCreditGrantEnvelope(
            expectedBusinessId = expectedBusinessId,
            expectedPartnerProfileId = expectedPartnerProfileId,
            rawGrantPayloadJson = rawGrantPayloadJson,
            grantSignature = signatureBase64Der,
            signatureAlgorithm = signatureAlgorithm,
            grantSigningKeyId = keyId,
            expectedColumns = expectedColumns,
            rowIdForInsert = rowIdForInsert
        )
    }

    fun createGrantVerifier(
        pinnedKeys: Map<String, KeyPair>,
        jcs: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
    ): EcdsaPartnerCreditGrantVerifier {
        val registry = AppPartnerGrantPinnedPublicKeyRegistry(
            pinnedKeys.map { (keyId, kp) ->
                P256PublicKeyValidator.validatePublicKey(keyId, kp.public)
            }
        )
        return EcdsaPartnerCreditGrantVerifier(
            jcsCanonicalizer = jcs,
            keyRegistry = registry,
            expiryCalculator = UtcCalendarCreditExpiryCalculator
        )
    }

    fun insertCreditLotSql(db: SupportSQLiteDatabase, entity: PartnerCreditLotEntity) {
        db.execSQL(
            """
            INSERT INTO partner_credit_lots (
                id, business_id, partner_profile_id, grant_reference_id,
                grant_payload_json, grant_signature, grant_signing_key_id,
                credits_granted, credits_remaining, granted_at, expires_at, status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                entity.id,
                entity.businessId,
                entity.partnerProfileId,
                entity.grantReferenceId,
                entity.grantPayloadJson,
                entity.grantSignature,
                entity.grantSigningKeyId,
                entity.creditsGranted,
                entity.creditsRemaining,
                entity.grantedAt,
                entity.expiresAt,
                entity.status
            )
        )
    }

    fun consumeOneCreditSql(
        db: SupportSQLiteDatabase,
        businessId: String,
        lotId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): Int {
        val stmt = db.compileStatement(
            """
            UPDATE partner_credit_lots
            SET credits_remaining = credits_remaining - 1,
                status = CASE WHEN credits_remaining - 1 = 0 THEN 'DEPLETED' ELSE status END
            WHERE business_id = ?
              AND id = ?
              AND partner_profile_id = ?
              AND status = 'ACTIVE'
              AND expires_at > ?
              AND credits_remaining >= 1
            """.trimIndent()
        )
        stmt.bindString(1, businessId)
        stmt.bindString(2, lotId)
        stmt.bindString(3, partnerProfileId)
        stmt.bindLong(4, atUtcMillis)
        return stmt.executeUpdateDelete()
    }
}

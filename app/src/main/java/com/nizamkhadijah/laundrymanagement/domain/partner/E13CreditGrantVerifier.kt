package com.nizamkhadijah.laundrymanagement.domain.partner

import android.util.JsonReader
import android.util.JsonToken
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.PinnedECPublicKey
import java.io.IOException
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Dedicated trust-anchor registry for E13 grant signing public keys (`grant_signing_key_id`).
 *
 * Intentionally a separate type from [H2PinnedPublicKeyRegistry] so H2 license verification keys
 * and E13 grant verification keys cannot be conflated (DEC-143).
 */
interface PartnerGrantPinnedPublicKeyRegistry {
    fun findGrantPublicKey(grantSigningKeyId: String): PinnedECPublicKey?
}

/**
 * Application E13 pinned grant-key registry.
 *
 * Production server grant verification keys and key lifecycle remain server integration blockers
 * (DEC-143); therefore [AppPartnerGrantPinnedPublicKeyRegistry] defaults to an empty keyset and
 * fails closed by returning `null` for all unknown keys until production keys are provisioned.
 */
class AppPartnerGrantPinnedPublicKeyRegistry(
    keys: Collection<PinnedECPublicKey> = emptyList()
) : PartnerGrantPinnedPublicKeyRegistry {

    private val pinnedKeysById: Map<String, PinnedECPublicKey> = keys.associate { key ->
        val validated = P256PublicKeyValidator.validatePublicKey(key.keyId, key.publicKey)
        validated.keyId to validated
    }

    override fun findGrantPublicKey(grantSigningKeyId: String): PinnedECPublicKey? {
        if (grantSigningKeyId.isBlank()) return null
        return pinnedKeysById[grantSigningKeyId]
    }
}

/**
 * Unforgeable token proving that an E13 credit grant payload passed:
 * 1. Strict RFC 8259 / I-JSON structural and type parsing (no duplicate keys, integer-only credits),
 * 2. RFC 8785 JCS canonicalization,
 * 3. Domain-separated purpose (`"E13_PARTNER_CREDIT_GRANT_V1"`) and schema (`1`) validation,
 * 4. ECDSA P-256 / SHA-256 Base64 DER signature verification against [PartnerGrantPinnedPublicKeyRegistry],
 * 5. Claim-to-context and claim-to-column matching, and
 * 6. Exact 12-calendar-month UTC expiry calculation with month-end clamp (DEC-143).
 *
 * Its single concrete [Impl] class is `private` to this file and there is no raw `mint` method.
 */
sealed interface VerifiedPartnerCreditGrant {
    val claims: PartnerCreditGrantClaims
    val canonicalGrantPayloadJson: String
    val grantSignature: String
    val grantSigningKeyId: String
    val claimsSha256Hex: String

    val businessId: String get() = claims.businessId
    val partnerProfileId: String get() = claims.partnerProfileId
    val grantReferenceId: String get() = claims.grantReferenceId
    val creditsGranted: Long get() = claims.creditsGranted
    val grantedAt: Long get() = claims.grantedAt
    val expiresAt: Long get() = claims.expiresAt

    private class Impl(
        override val claims: PartnerCreditGrantClaims,
        override val canonicalGrantPayloadJson: String,
        override val grantSignature: String,
        override val grantSigningKeyId: String,
        override val claimsSha256Hex: String
    ) : VerifiedPartnerCreditGrant

    companion object {
        internal fun verifyAndCreate(
            jcsCanonicalizer: H2JcsCanonicalizer,
            keyRegistry: PartnerGrantPinnedPublicKeyRegistry,
            expiryCalculator: PartnerCreditExpiryCalculator,
            envelope: SignedPartnerCreditGrantEnvelope
        ): E13CreditLotResult<VerifiedPartnerCreditGrant> {
            if (envelope.expectedBusinessId.isBlank()) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.InvalidInput("expectedBusinessId", "expectedBusinessId must not be blank.")
                )
            }
            if (envelope.expectedPartnerProfileId != null && envelope.expectedPartnerProfileId.isBlank()) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.InvalidInput(
                        "expectedPartnerProfileId",
                        "expectedPartnerProfileId must not be blank when provided."
                    )
                )
            }
            if (envelope.rowIdForInsert != null && envelope.rowIdForInsert.isBlank()) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.InvalidInput("id", "Lot id must not be blank when provided.")
                )
            }
            if (envelope.signatureAlgorithm != E13CreditLotContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.UnsupportedSignatureAlgorithm(
                        algorithm = envelope.signatureAlgorithm,
                        reason = "Unsupported signature algorithm '${envelope.signatureAlgorithm}'; expected '${E13CreditLotContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256}'."
                    )
                )
            }
            if (envelope.grantSigningKeyId.isBlank()) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.UnknownGrantSigningKey(
                        signingKeyId = envelope.grantSigningKeyId,
                        reason = "grant_signing_key_id must not be blank."
                    )
                )
            }

            val canonicalBytes = when (val jcs = jcsCanonicalizer.canonicalize(envelope.rawGrantPayloadJson)) {
                is H2VerificationResult.Verified -> jcs.value
                is H2VerificationResult.Rejected -> {
                    return E13CreditLotResult.Rejected(mapJcsFailure(jcs.failure))
                }
            }

            val claims = when (val parsed = parseStrictGrantClaims(envelope.rawGrantPayloadJson)) {
                is E13CreditLotResult.Verified -> parsed.value
                is E13CreditLotResult.Rejected -> return parsed
            }

            val grantOnlyRegistryAdapter = object : H2PinnedPublicKeyRegistry {
                override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? =
                    keyRegistry.findGrantPublicKey(signingKeyId)
            }
            val signatureVerifier = EcdsaP256Sha256SignatureVerifier(grantOnlyRegistryAdapter)
            val sigResult = signatureVerifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalBytes,
                signaturePayloadBase64Der = envelope.grantSignature,
                signatureAlgorithm = envelope.signatureAlgorithm,
                signingKeyId = envelope.grantSigningKeyId
            )
            if (sigResult is H2VerificationResult.Rejected) {
                return E13CreditLotResult.Rejected(mapSignatureFailure(sigResult.failure))
            }

            if (claims.businessId != envelope.expectedBusinessId) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.ClaimMismatch(
                        field = "business_id",
                        reason = "Signed grant business_id '${claims.businessId}' does not match expected '${envelope.expectedBusinessId}'."
                    )
                )
            }
            if (envelope.expectedPartnerProfileId != null &&
                claims.partnerProfileId != envelope.expectedPartnerProfileId
            ) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.ClaimMismatch(
                        field = "partner_profile_id",
                        reason = "Signed grant partner_profile_id '${claims.partnerProfileId}' does not match expected '${envelope.expectedPartnerProfileId}'."
                    )
                )
            }

            envelope.expectedColumns?.let { expected ->
                val columnMismatch = validateClaimsAgainstColumns(claims, expected)
                if (columnMismatch != null) {
                    return E13CreditLotResult.Rejected(columnMismatch)
                }
            }

            val expectedExpiry = when (val exp = expiryCalculator.calculateExpiryUtcMillis(claims.grantedAt)) {
                is E13CreditLotResult.Verified -> exp.value
                is E13CreditLotResult.Rejected -> return exp
            }
            if (claims.expiresAt != expectedExpiry) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.InvalidExpiryInvariant(
                        grantedAt = claims.grantedAt,
                        actualExpiresAt = claims.expiresAt,
                        expectedExpiresAt = expectedExpiry,
                        reason = "Signed grant expires_at (${claims.expiresAt}) does not match 12-calendar-month UTC expiry ($expectedExpiry) for granted_at=${claims.grantedAt}."
                    )
                )
            }

            val canonicalJson = String(canonicalBytes, StandardCharsets.UTF_8)
            val digestHex = sha256Hex(canonicalBytes)
            return E13CreditLotResult.Verified(
                Impl(
                    claims = claims,
                    canonicalGrantPayloadJson = canonicalJson,
                    grantSignature = envelope.grantSignature,
                    grantSigningKeyId = envelope.grantSigningKeyId,
                    claimsSha256Hex = digestHex
                )
            )
        }

        internal fun verifyPersistedEntityGrant(
            entity: PartnerCreditLotEntity,
            jcsCanonicalizer: H2JcsCanonicalizer,
            keyRegistry: PartnerGrantPinnedPublicKeyRegistry,
            expiryCalculator: PartnerCreditExpiryCalculator
        ): E13CreditLotResult<VerifiedPartnerCreditGrant> {
            if (entity.id.isBlank() ||
                entity.businessId.isBlank() ||
                entity.partnerProfileId.isBlank() ||
                entity.grantReferenceId.isBlank()
            ) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.CorruptedLotRecord(
                        lotId = entity.id,
                        reason = "Persisted lot '${entity.id}' is missing required identity columns."
                    )
                )
            }
            if (entity.grantSignature.isBlank()) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.MalformedGrantSignature(
                        "Persisted lot '${entity.id}' has blank grant_signature."
                    )
                )
            }
            return verifyAndCreate(
                jcsCanonicalizer = jcsCanonicalizer,
                keyRegistry = keyRegistry,
                expiryCalculator = expiryCalculator,
                envelope = SignedPartnerCreditGrantEnvelope(
                    expectedBusinessId = entity.businessId,
                    expectedPartnerProfileId = entity.partnerProfileId,
                    rawGrantPayloadJson = entity.grantPayloadJson,
                    grantSignature = entity.grantSignature,
                    signatureAlgorithm = E13CreditLotContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    grantSigningKeyId = entity.grantSigningKeyId,
                    expectedColumns = E13ExpectedLotColumns(
                        businessId = entity.businessId,
                        partnerProfileId = entity.partnerProfileId,
                        grantReferenceId = entity.grantReferenceId,
                        creditsGranted = entity.creditsGranted,
                        grantedAt = entity.grantedAt,
                        expiresAt = entity.expiresAt
                    ),
                    rowIdForInsert = null
                )
            )
        }

        private fun validateClaimsAgainstColumns(
            claims: PartnerCreditGrantClaims,
            expected: E13ExpectedLotColumns
        ): E13CreditLotFailure.ClaimMismatch? {
            return when {
                claims.businessId != expected.businessId -> E13CreditLotFailure.ClaimMismatch(
                    field = "business_id",
                    reason = "Claim business_id '${claims.businessId}' does not match lot column '${expected.businessId}'."
                )
                claims.partnerProfileId != expected.partnerProfileId -> E13CreditLotFailure.ClaimMismatch(
                    field = "partner_profile_id",
                    reason = "Claim partner_profile_id '${claims.partnerProfileId}' does not match lot column '${expected.partnerProfileId}'."
                )
                claims.grantReferenceId != expected.grantReferenceId -> E13CreditLotFailure.ClaimMismatch(
                    field = "grant_reference_id",
                    reason = "Claim grant_reference_id '${claims.grantReferenceId}' does not match lot column '${expected.grantReferenceId}'."
                )
                claims.creditsGranted != expected.creditsGranted -> E13CreditLotFailure.ClaimMismatch(
                    field = "credits_granted",
                    reason = "Claim credits_granted (${claims.creditsGranted}) does not match lot column (${expected.creditsGranted})."
                )
                claims.grantedAt != expected.grantedAt -> E13CreditLotFailure.ClaimMismatch(
                    field = "granted_at",
                    reason = "Claim granted_at (${claims.grantedAt}) does not match lot column (${expected.grantedAt})."
                )
                claims.expiresAt != expected.expiresAt -> E13CreditLotFailure.ClaimMismatch(
                    field = "expires_at",
                    reason = "Claim expires_at (${claims.expiresAt}) does not match lot column (${expected.expiresAt})."
                )
                else -> null
            }
        }

        internal fun parseStrictGrantClaims(rawJson: String): E13CreditLotResult<PartnerCreditGrantClaims> {
            if (rawJson.isBlank()) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.EmptyGrantPayload("E13 grant payload JSON must not be blank.")
                )
            }
            if (rawJson[0] == '\uFEFF') {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.MalformedGrantJson("UTF-8 BOM is not permitted in strict JSON.")
                )
            }
            val utf8Size = rawJson.toByteArray(StandardCharsets.UTF_8).size
            if (utf8Size > E13CreditLotContract.MAX_GRANT_PAYLOAD_BYTES) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.GrantPayloadTooLarge(
                        "E13 grant payload ($utf8Size bytes) exceeds limit of ${E13CreditLotContract.MAX_GRANT_PAYLOAD_BYTES} bytes."
                    )
                )
            }

            return try {
                JsonReader(StringReader(rawJson)).use { reader ->
                    reader.isLenient = false
                    if (!peekRootIsObject(reader, rawJson)) {
                        return E13CreditLotResult.Rejected(
                            E13CreditLotFailure.MalformedGrantJson("E13 grant claims root must be a JSON object.")
                        )
                    }

                    reader.beginObject()
                    val seenKeys = HashSet<String>()
                    var schemaVersion: Int? = null
                    var purpose: String? = null
                    var grantReferenceId: String? = null
                    var businessId: String? = null
                    var partnerProfileId: String? = null
                    var creditsGranted: Long? = null
                    var grantedAt: Long? = null
                    var expiresAt: Long? = null

                    while (reader.hasNext()) {
                        val key = reader.nextName()
                        if (!seenKeys.add(key)) {
                            throw GrantParseRejectionException(
                                E13CreditLotFailure.DuplicateGrantJsonKey(
                                    key = key,
                                    reason = "Duplicate object key '$key' in E13 grant claims."
                                )
                            )
                        }
                        when (key) {
                            "schema_version" -> {
                                val v = readStrictLong(reader, field = "schema_version")
                                if (v != E13CreditLotContract.GRANT_SCHEMA_VERSION_V1.toLong()) {
                                    throw GrantParseRejectionException(
                                        E13CreditLotFailure.UnsupportedGrantSchemaVersion(
                                            schemaVersion = v,
                                            reason = "Unsupported E13 grant schema_version=$v."
                                        )
                                    )
                                }
                                schemaVersion = v.toInt()
                            }
                            "purpose" -> {
                                val p = readNonBlankString(reader, field = "purpose")
                                if (p != E13CreditLotContract.PURPOSE_E13_CREDIT_GRANT_V1) {
                                    throw GrantParseRejectionException(
                                        E13CreditLotFailure.InvalidGrantPurpose(
                                            purpose = p,
                                            reason = "Invalid E13 grant purpose '$p'; expected '${E13CreditLotContract.PURPOSE_E13_CREDIT_GRANT_V1}'."
                                        )
                                    )
                                }
                                purpose = p
                            }
                            "grant_reference_id" -> {
                                grantReferenceId = readNonBlankString(reader, field = "grant_reference_id")
                            }
                            "business_id" -> {
                                businessId = readNonBlankString(reader, field = "business_id")
                            }
                            "partner_profile_id" -> {
                                partnerProfileId = readNonBlankString(reader, field = "partner_profile_id")
                            }
                            "credits_granted" -> {
                                val cg = readStrictLong(reader, field = "credits_granted")
                                if (cg <= 0L) {
                                    throw GrantParseRejectionException(
                                        E13CreditLotFailure.InvalidGrantClaimValue(
                                            field = "credits_granted",
                                            reason = "credits_granted must be a positive integer (> 0), got $cg."
                                        )
                                    )
                                }
                                creditsGranted = cg
                            }
                            "granted_at" -> {
                                val ts = readStrictLong(reader, field = "granted_at")
                                if (ts < 0L) {
                                    throw GrantParseRejectionException(
                                        E13CreditLotFailure.InvalidGrantClaimValue(
                                            field = "granted_at",
                                            reason = "granted_at must be >= 0, got $ts."
                                        )
                                    )
                                }
                                grantedAt = ts
                            }
                            "expires_at" -> {
                                val ts = readStrictLong(reader, field = "expires_at")
                                if (ts <= 0L) {
                                    throw GrantParseRejectionException(
                                        E13CreditLotFailure.InvalidGrantClaimValue(
                                            field = "expires_at",
                                            reason = "expires_at must be > 0, got $ts."
                                        )
                                    )
                                }
                                expiresAt = ts
                            }
                            else -> {
                                throw GrantParseRejectionException(
                                    E13CreditLotFailure.UnknownGrantClaimField(
                                        field = key,
                                        reason = "Unknown field '$key' is not permitted in E13 grant claims."
                                    )
                                )
                            }
                        }
                    }
                    reader.endObject()

                    if (reader.peek() != JsonToken.END_DOCUMENT) {
                        return E13CreditLotResult.Rejected(
                            E13CreditLotFailure.MalformedGrantJson(
                                "Trailing tokens found after E13 grant claims JSON object."
                            )
                        )
                    }

                    val resolvedSchemaVersion = schemaVersion ?: return missingClaim("schema_version")
                    val resolvedPurpose = purpose ?: return missingClaim("purpose")
                    val resolvedGrantReferenceId = grantReferenceId ?: return missingClaim("grant_reference_id")
                    val resolvedBusinessId = businessId ?: return missingClaim("business_id")
                    val resolvedPartnerProfileId = partnerProfileId ?: return missingClaim("partner_profile_id")
                    val resolvedCreditsGranted = creditsGranted ?: return missingClaim("credits_granted")
                    val resolvedGrantedAt = grantedAt ?: return missingClaim("granted_at")
                    val resolvedExpiresAt = expiresAt ?: return missingClaim("expires_at")

                    if (resolvedExpiresAt <= resolvedGrantedAt) {
                        return E13CreditLotResult.Rejected(
                            E13CreditLotFailure.InvalidExpiryInvariant(
                                grantedAt = resolvedGrantedAt,
                                actualExpiresAt = resolvedExpiresAt,
                                expectedExpiresAt = null,
                                reason = "expires_at ($resolvedExpiresAt) must be strictly greater than granted_at ($resolvedGrantedAt)."
                            )
                        )
                    }

                    E13CreditLotResult.Verified(
                        PartnerCreditGrantClaims(
                            schemaVersion = resolvedSchemaVersion,
                            purpose = resolvedPurpose,
                            grantReferenceId = resolvedGrantReferenceId,
                            businessId = resolvedBusinessId,
                            partnerProfileId = resolvedPartnerProfileId,
                            creditsGranted = resolvedCreditsGranted,
                            grantedAt = resolvedGrantedAt,
                            expiresAt = resolvedExpiresAt
                        )
                    )
                }
            } catch (e: GrantParseRejectionException) {
                E13CreditLotResult.Rejected(e.failure)
            } catch (e: IOException) {
                E13CreditLotResult.Rejected(
                    E13CreditLotFailure.MalformedGrantJson(
                        "Malformed JSON in E13 grant claims: ${e.message ?: "syntax error"}"
                    )
                )
            } catch (e: IllegalStateException) {
                E13CreditLotResult.Rejected(
                    E13CreditLotFailure.MalformedGrantJson(
                        "Invalid JSON state in E13 grant claims: ${e.message ?: "state error"}"
                    )
                )
            }
        }

        private fun peekRootIsObject(reader: JsonReader, rawJson: String): Boolean {
            return try {
                reader.peek() == JsonToken.BEGIN_OBJECT
            } catch (e: IOException) {
                if (isSingleStrictJsonScalar(rawJson)) {
                    throw GrantParseRejectionException(
                        E13CreditLotFailure.MalformedGrantJson("E13 grant claims root must be a JSON object.")
                    )
                }
                throw e
            }
        }

        private fun isSingleStrictJsonScalar(rawJson: String): Boolean {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{") || trimmed.startsWith("[")) {
                return false
            }
            return try {
                JsonReader(StringReader("[$trimmed]")).use { probe ->
                    probe.isLenient = false
                    probe.beginArray()
                    when (probe.peek()) {
                        JsonToken.STRING, JsonToken.NUMBER -> probe.nextString()
                        JsonToken.BOOLEAN -> probe.nextBoolean()
                        JsonToken.NULL -> probe.nextNull()
                        else -> return false
                    }
                    if (probe.peek() != JsonToken.END_ARRAY) return false
                    probe.endArray()
                    probe.peek() == JsonToken.END_DOCUMENT
                }
            } catch (_: Exception) {
                false
            }
        }

        private fun readNonBlankString(reader: JsonReader, field: String): String {
            if (reader.peek() != JsonToken.STRING) {
                throw GrantParseRejectionException(
                    E13CreditLotFailure.InvalidGrantClaimType(
                        field = field,
                        reason = "Field '$field' must be a non-blank string."
                    )
                )
            }
            val value = reader.nextString()
            if (value.isBlank()) {
                throw GrantParseRejectionException(
                    E13CreditLotFailure.InvalidGrantClaimValue(
                        field = field,
                        reason = "Field '$field' must not be blank."
                    )
                )
            }
            return value
        }

        private fun readStrictLong(reader: JsonReader, field: String): Long {
            if (reader.peek() != JsonToken.NUMBER) {
                throw GrantParseRejectionException(
                    E13CreditLotFailure.InvalidGrantClaimType(
                        field = field,
                        reason = "Field '$field' must be a JSON integer."
                    )
                )
            }
            val raw = reader.nextString()
            if (!STRICT_INTEGER_REGEX.matches(raw)) {
                throw GrantParseRejectionException(
                    E13CreditLotFailure.InvalidGrantClaimType(
                        field = field,
                        reason = "Field '$field' must be an exact whole integer without decimals or exponent, got '$raw'."
                    )
                )
            }
            val parsed = raw.toLongOrNull() ?: throw GrantParseRejectionException(
                E13CreditLotFailure.InvalidGrantClaimValue(
                    field = field,
                    reason = "Field '$field' integer '$raw' overflows 64-bit integer."
                )
            )
            if (parsed > E13CreditLotContract.MAX_SAFE_JCS_INTEGER ||
                parsed < -E13CreditLotContract.MAX_SAFE_JCS_INTEGER
            ) {
                throw GrantParseRejectionException(
                    E13CreditLotFailure.InvalidGrantClaimValue(
                        field = field,
                        reason = "Field '$field' integer '$raw' exceeds IEEE 754 safe JCS integer range."
                    )
                )
            }
            return parsed
        }

        private fun missingClaim(field: String): E13CreditLotResult.Rejected =
            E13CreditLotResult.Rejected(
                E13CreditLotFailure.MissingRequiredGrantClaim(
                    field = field,
                    reason = "Missing required E13 grant claim '$field'."
                )
            )

        private fun mapJcsFailure(failure: H2VerificationFailure): E13CreditLotFailure = when (failure) {
            is H2VerificationFailure.EmptyPayload -> E13CreditLotFailure.EmptyGrantPayload(failure.reason)
            is H2VerificationFailure.PayloadTooLarge -> E13CreditLotFailure.GrantPayloadTooLarge(failure.reason)
            is H2VerificationFailure.DuplicateJsonKey ->
                E13CreditLotFailure.DuplicateGrantJsonKey(failure.key, failure.reason)
            else -> E13CreditLotFailure.MalformedGrantJson(failure.reason)
        }

        private fun mapSignatureFailure(failure: H2VerificationFailure): E13CreditLotFailure = when (failure) {
            is H2VerificationFailure.UnsupportedSignatureAlgorithm ->
                E13CreditLotFailure.UnsupportedSignatureAlgorithm(failure.algorithm, failure.reason)
            is H2VerificationFailure.UnknownSigningKey ->
                E13CreditLotFailure.UnknownGrantSigningKey(failure.signingKeyId, failure.reason)
            is H2VerificationFailure.MalformedBase64Signature,
            is H2VerificationFailure.MalformedDerSignature ->
                E13CreditLotFailure.MalformedGrantSignature(failure.reason)
            else -> E13CreditLotFailure.InvalidGrantSignature(failure.reason)
        }

        private fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(((b.toInt() ushr 4) and 0xF).toString(16))
                sb.append((b.toInt() and 0xF).toString(16))
            }
            return sb.toString()
        }

        private class GrantParseRejectionException(val failure: E13CreditLotFailure) :
            RuntimeException(failure.reason)

        private val STRICT_INTEGER_REGEX = Regex("^-?(?:0|[1-9]\\d*)$")
    }
}

/**
 * Narrow interface for verifying signed E13 partner credit grant envelopes (DEC-143).
 */
interface PartnerCreditGrantVerifier {
    fun verifySignedGrant(envelope: SignedPartnerCreditGrantEnvelope): E13CreditLotResult<VerifiedPartnerCreditGrant>

    fun verifyPersistedGrant(entity: PartnerCreditLotEntity): E13CreditLotResult<VerifiedPartnerCreditGrant>
}

class EcdsaPartnerCreditGrantVerifier(
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val keyRegistry: PartnerGrantPinnedPublicKeyRegistry,
    private val expiryCalculator: PartnerCreditExpiryCalculator = UtcCalendarCreditExpiryCalculator
) : PartnerCreditGrantVerifier {

    override fun verifySignedGrant(
        envelope: SignedPartnerCreditGrantEnvelope
    ): E13CreditLotResult<VerifiedPartnerCreditGrant> {
        return VerifiedPartnerCreditGrant.verifyAndCreate(
            jcsCanonicalizer = jcsCanonicalizer,
            keyRegistry = keyRegistry,
            expiryCalculator = expiryCalculator,
            envelope = envelope
        )
    }

    override fun verifyPersistedGrant(
        entity: PartnerCreditLotEntity
    ): E13CreditLotResult<VerifiedPartnerCreditGrant> {
        return VerifiedPartnerCreditGrant.verifyPersistedEntityGrant(
            entity = entity,
            jcsCanonicalizer = jcsCanonicalizer,
            keyRegistry = keyRegistry,
            expiryCalculator = expiryCalculator
        )
    }
}

package com.nizamkhadijah.laundrymanagement.domain.partner

import android.util.JsonReader
import android.util.JsonToken
import com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseContract
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import java.io.IOException
import java.io.StringReader
import java.security.MessageDigest

/**
 * Unforgeable token proving that an E11 partner activation to `ACTIVE` passed RFC 8785 JCS
 * canonicalization, strict claims schema validation, and ECDSA P-256 / SHA-256 verification
 * against a pinned key in [H2PinnedPublicKeyRegistry].
 *
 * Its single concrete [Impl] class is `private` to this file and there is NO raw `mint` method:
 * even internal callers in `:app` cannot obtain a [VerifiedPartnerActivation] without passing
 * cryptographic verification in [verifyAndCreate].
 */
sealed interface VerifiedPartnerActivation {
    val businessId: String
    val partnerCode: String
    val profileId: String?
    val syncId: String
    val issuedAtUtcMillis: Long
    val signingKeyId: String
    val claimsSha256Hex: String

    private class Impl(
        override val businessId: String,
        override val partnerCode: String,
        override val profileId: String?,
        override val syncId: String,
        override val issuedAtUtcMillis: Long,
        override val signingKeyId: String,
        override val claimsSha256Hex: String
    ) : VerifiedPartnerActivation

    companion object {
        internal fun verifyAndCreate(
            jcsCanonicalizer: H2JcsCanonicalizer,
            keyRegistry: H2PinnedPublicKeyRegistry,
            request: AuthenticatedPartnerActivationRequest,
            nowUtcMillis: Long
        ): PartnerProfileResult<VerifiedPartnerActivation> {
            if (nowUtcMillis < 0L) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.InvalidTimestampInvariant("Clock UTC timestamp must be non-negative.")
                )
            }
            val normalizedPartnerCode = request.partnerCode.trim()
            if (request.businessId.isBlank()) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
                )
            }
            if (normalizedPartnerCode.isBlank()) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.InvalidInput("partner_code", "partner_code must not be blank.")
                )
            }
            if (request.profileId != null && request.profileId.isBlank()) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.InvalidInput("id", "profileId must not be blank when provided.")
                )
            }

            val proof = request.syncProof
            val rawJson = proof.rawSyncClaimsJson
            if (rawJson.isBlank() || rawJson[0] == '\uFEFF') {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation("Server sync claims JSON is empty or contains BOM.")
                )
            }

            val canonicalBytes = when (val jcs = jcsCanonicalizer.canonicalize(rawJson)) {
                is H2VerificationResult.Verified -> jcs.value
                is H2VerificationResult.Rejected -> {
                    return PartnerProfileResult.Rejected(
                        PartnerProfileFailure.UnauthorizedActivation(
                            "Server sync claims rejected: ${jcs.failure.reason}"
                        )
                    )
                }
            }

            val claims = parseStrictClaims(rawJson)
                ?: return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Server sync claims JSON failed strict E11 claims schema validation."
                    )
                )

            val signatureVerifier = EcdsaP256Sha256SignatureVerifier(keyRegistry)
            val sigVerification = signatureVerifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalBytes,
                signaturePayloadBase64Der = proof.signaturePayload,
                signatureAlgorithm = proof.signatureAlgorithm,
                signingKeyId = proof.signingKeyId
            )
            if (sigVerification is H2VerificationResult.Rejected) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Server sync activation signature rejected: ${sigVerification.failure.reason}"
                    )
                )
            }

            if (claims.purpose != EcdsaPartnerProfileSyncAuthenticator.PURPOSE_E11_PARTNER_SYNC_V1) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Invalid sync proof purpose '${claims.purpose}'."
                    )
                )
            }
            if (claims.schemaVersion != EcdsaPartnerProfileSyncAuthenticator.SCHEMA_VERSION_V1) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Unsupported sync proof schema_version ${claims.schemaVersion}."
                    )
                )
            }
            if (claims.targetStatus != PartnerProfileStatus.ACTIVE.name) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Sync proof target_status '${claims.targetStatus}' does not authorize ACTIVE activation."
                    )
                )
            }
            if (claims.businessId != request.businessId) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Sync proof business_id '${claims.businessId}' does not match target '${request.businessId}'."
                    )
                )
            }
            if (claims.partnerCode != normalizedPartnerCode) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Sync proof partner_code '${claims.partnerCode}' does not match target '$normalizedPartnerCode'."
                    )
                )
            }
            if (claims.profileId != null && request.profileId != null && claims.profileId != request.profileId) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.UnauthorizedActivation(
                        "Sync proof profile_id '${claims.profileId}' does not match target '${request.profileId}'."
                    )
                )
            }
            if (nowUtcMillis < claims.issuedAt) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.InvalidTimestampInvariant(
                        "Current timestamp ($nowUtcMillis) precedes signed sync issued_at (${claims.issuedAt})."
                    )
                )
            }

            val claimsDigestHex = sha256Hex(canonicalBytes)
            return PartnerProfileResult.Verified(
                Impl(
                    businessId = claims.businessId,
                    partnerCode = claims.partnerCode,
                    profileId = claims.profileId,
                    syncId = claims.syncId,
                    issuedAtUtcMillis = claims.issuedAt,
                    signingKeyId = proof.signingKeyId,
                    claimsSha256Hex = claimsDigestHex
                )
            )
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

        private data class ParsedSyncClaims(
            val schemaVersion: Int,
            val purpose: String,
            val syncId: String,
            val businessId: String,
            val partnerCode: String,
            val profileId: String?,
            val targetStatus: String,
            val issuedAt: Long
        )

        private fun parseStrictClaims(rawJson: String): ParsedSyncClaims? {
            return try {
                var schemaVersion: Int? = null
                var purpose: String? = null
                var syncId: String? = null
                var businessId: String? = null
                var partnerCode: String? = null
                var profileId: String? = null
                var targetStatus: String? = null
                var issuedAt: Long? = null

                JsonReader(StringReader(rawJson)).use { reader ->
                    reader.isLenient = false
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) return null
                    reader.beginObject()
                    val seen = HashSet<String>()
                    while (reader.hasNext()) {
                        val key = reader.nextName()
                        if (!seen.add(key)) return null
                        when (key) {
                            "schema_version" -> {
                                val raw = readExactLong(reader) ?: return null
                                if (raw != EcdsaPartnerProfileSyncAuthenticator.SCHEMA_VERSION_V1.toLong()) return null
                                schemaVersion = raw.toInt()
                            }
                            "purpose" -> {
                                purpose = readNonBlankString(reader) ?: return null
                            }
                            "sync_id" -> {
                                syncId = readNonBlankString(reader) ?: return null
                            }
                            "business_id" -> {
                                businessId = readNonBlankString(reader) ?: return null
                            }
                            "partner_code" -> {
                                partnerCode = readNonBlankString(reader) ?: return null
                            }
                            "profile_id" -> {
                                if (reader.peek() == JsonToken.NULL) {
                                    reader.nextNull()
                                    profileId = null
                                } else {
                                    profileId = readNonBlankString(reader) ?: return null
                                }
                            }
                            "target_status" -> {
                                targetStatus = readNonBlankString(reader) ?: return null
                            }
                            "issued_at" -> {
                                val v = readExactLong(reader) ?: return null
                                if (v < 0L || v > H2LicenseContract.MAX_SAFE_JCS_INTEGER) return null
                                issuedAt = v
                            }
                            else -> return null
                        }
                    }
                    reader.endObject()
                    if (reader.peek() != JsonToken.END_DOCUMENT) return null
                }

                if (schemaVersion == null ||
                    purpose == null ||
                    syncId == null ||
                    businessId == null ||
                    partnerCode == null ||
                    targetStatus == null ||
                    issuedAt == null
                ) {
                    return null
                }

                ParsedSyncClaims(
                    schemaVersion = schemaVersion!!,
                    purpose = purpose!!,
                    syncId = syncId!!,
                    businessId = businessId!!,
                    partnerCode = partnerCode!!,
                    profileId = profileId,
                    targetStatus = targetStatus!!,
                    issuedAt = issuedAt!!
                )
            } catch (_: IOException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
        }

        private fun readNonBlankString(reader: JsonReader): String? {
            if (reader.peek() != JsonToken.STRING) return null
            val s = reader.nextString()
            return if (s.isBlank()) null else s
        }

        private fun readExactLong(reader: JsonReader): Long? {
            if (reader.peek() != JsonToken.NUMBER) return null
            val raw = reader.nextString()
            if (!EXACT_INT_REGEX.matches(raw)) return null
            return raw.toLongOrNull()
        }

        private val EXACT_INT_REGEX = Regex("^(?:0|[1-9]\\d*)$")
    }
}

interface PartnerProfileSyncAuthenticator {
    fun verifyActivationSync(
        request: AuthenticatedPartnerActivationRequest,
        nowUtcMillis: Long
    ): PartnerProfileResult<VerifiedPartnerActivation>
}

/**
 * Fail-closed cryptographic authenticator for server-authorized E11 partner activations.
 *
 * Requires RFC 8785 JCS canonicalization, strict JSON claim validation, domain-separated
 * purpose (`"E11_PARTNER_PROFILE_SYNC_V1"`), and ECDSA P-256 / SHA-256 verification against
 * a pinned public key in [keyRegistry]. If [keyRegistry] has no keys (e.g. before production key
 * provisioning), all activation attempts fail closed with [PartnerProfileFailure.UnauthorizedActivation].
 */
class EcdsaPartnerProfileSyncAuthenticator(
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val keyRegistry: H2PinnedPublicKeyRegistry
) : PartnerProfileSyncAuthenticator {

    override fun verifyActivationSync(
        request: AuthenticatedPartnerActivationRequest,
        nowUtcMillis: Long
    ): PartnerProfileResult<VerifiedPartnerActivation> {
        return VerifiedPartnerActivation.verifyAndCreate(
            jcsCanonicalizer = jcsCanonicalizer,
            keyRegistry = keyRegistry,
            request = request,
            nowUtcMillis = nowUtcMillis
        )
    }

    companion object {
        const val SCHEMA_VERSION_V1: Int = 1
        const val PURPOSE_E11_PARTNER_SYNC_V1: String = "E11_PARTNER_PROFILE_SYNC_V1"
    }
}

package com.nizamkhadijah.laundrymanagement.domain.registration

/**
 * Official envelope contract constants for M7-05A Laundry QR Response
 * (docs/QR_RESPONSE_CONTRACT_LAUNDRY.md).
 *
 * Wire format:
 * `SBQR-RES|v1|<base64url-claims-no-padding>|<base64-signature-der>`
 *
 * Scope boundary:
 * - This layer only decodes and validates the transport envelope.
 * - Claims schema validation, JCS canonicalization, ECDSA signature verification,
 *   key trust checks, tenant/device/request/challenge binding, replay protection,
 *   and license persistence belong to subsequent M7-05 milestones.
 */
object TenantQrResponseContract {
    const val ENVELOPE_PREFIX = "SBQR-RES"
    const val PROTOCOL_VERSION = "v1"
    const val ENVELOPE_PREFIX_WITH_VERSION = "$ENVELOPE_PREFIX|$PROTOCOL_VERSION|"
    const val SEGMENT_DELIMITER = '|'
    const val EXPECTED_SEGMENT_COUNT = 4

    const val MAX_WIRE_BYTES = 2_200
    const val MAX_CLAIMS_BYTES = 1_500
    const val MAX_CLAIMS_BASE64URL_LENGTH = 2_000
    const val MIN_SIGNATURE_DER_BYTES = 8
    const val MAX_SIGNATURE_DER_BYTES = 72
    const val MAX_SIGNATURE_BASE64_LENGTH = 96
}

/**
 * Decoded Laundry QR Response envelope preserving exact raw claims JSON and raw decoded bytes.
 *
 * Never normalize, re-serialize, or reorder [rawClaimsJson].
 */
data class TenantQrResponseEnvelope(
    val rawClaimsJson: String,
    val claimsBytes: ByteArray,
    val signatureBytes: ByteArray,
    val protocolVersion: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TenantQrResponseEnvelope) return false
        return rawClaimsJson == other.rawClaimsJson &&
            claimsBytes.contentEquals(other.claimsBytes) &&
            signatureBytes.contentEquals(other.signatureBytes) &&
            protocolVersion == other.protocolVersion
    }

    override fun hashCode(): Int {
        var result = rawClaimsJson.hashCode()
        result = 31 * result + claimsBytes.contentHashCode()
        result = 31 * result + signatureBytes.contentHashCode()
        result = 31 * result + protocolVersion.hashCode()
        return result
    }
}

/**
 * Explicit error codes for M7-05A QR Response envelope decoding.
 */
enum class TenantQrResponseError {
    WRONG_PREFIX,
    UNSUPPORTED_VERSION,
    INVALID_SEGMENT_COUNT,
    EMPTY_SEGMENT,
    WIRE_TOO_LARGE,
    CLAIMS_TOO_LARGE,
    SIGNATURE_TOO_SHORT,
    SIGNATURE_TOO_LARGE,
    INVALID_BASE64URL,
    INVALID_BASE64,
    NON_CANONICAL_ENCODING,
    INVALID_UTF8,
    UTF8_BOM_NOT_ALLOWED,
    EMPTY_CLAIMS
}

/**
 * Explicit result of decoding a Laundry QR Response wire string.
 * Never returns partial data on failure.
 */
sealed interface TenantQrResponseDecodeResult {
    data class Success(val envelope: TenantQrResponseEnvelope) : TenantQrResponseDecodeResult
    data class Failure(
        val error: TenantQrResponseError,
        val message: String
    ) : TenantQrResponseDecodeResult
}

package com.nizamkhadijah.laundrymanagement.domain.license

import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.Signature
import java.util.Base64

/**
 * Narrow interface for verifying detached ECDSA P-256 / SHA-256 Base64 DER signatures.
 */
interface H2SignatureVerifier {
    fun verifyDetachedSignature(
        canonicalClaimsBytes: ByteArray,
        signaturePayloadBase64Der: String,
        signatureAlgorithm: String,
        signingKeyId: String
    ): H2VerificationResult<Unit>
}

class EcdsaP256Sha256SignatureVerifier(
    private val keyRegistry: H2PinnedPublicKeyRegistry
) : H2SignatureVerifier {

    override fun verifyDetachedSignature(
        canonicalClaimsBytes: ByteArray,
        signaturePayloadBase64Der: String,
        signatureAlgorithm: String,
        signingKeyId: String
    ): H2VerificationResult<Unit> {
        if (signatureAlgorithm != H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.UnsupportedSignatureAlgorithm(
                    algorithm = signatureAlgorithm,
                    reason = "Unsupported signature_algorithm '$signatureAlgorithm'; expected '${H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256}'."
                )
            )
        }

        if (signingKeyId.isBlank()) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.UnknownSigningKey(
                    signingKeyId = signingKeyId,
                    reason = "signing_key_id must not be blank."
                )
            )
        }

        val pinnedKey = keyRegistry.findPublicKey(signingKeyId)
            ?: return H2VerificationResult.Rejected(
                H2VerificationFailure.UnknownSigningKey(
                    signingKeyId = signingKeyId,
                    reason = "Unknown or untrusted signing_key_id '$signingKeyId'."
                )
            )

        val derBytes = decodeStrictBase64(signaturePayloadBase64Der)
            ?: return H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedBase64Signature(
                    "signature_payload is not valid canonical RFC 4648 Base64."
                )
            )

        if (!isValidStrictDerEcdsaP256Signature(derBytes)) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedDerSignature(
                    "signature_payload is not a valid strict ASN.1 DER ECDSA P-256 signature."
                )
            )
        }

        return try {
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(pinnedKey.publicKey)
            verifier.update(canonicalClaimsBytes)
            if (verifier.verify(derBytes)) {
                H2VerificationResult.Verified(Unit)
            } else {
                H2VerificationResult.Rejected(
                    H2VerificationFailure.InvalidSignature(
                        "ECDSA P-256/SHA-256 signature verification failed for signing_key_id '$signingKeyId'."
                    )
                )
            }
        } catch (e: GeneralSecurityException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidSignature(
                    "Signature verification error: ${e.message ?: "security exception"}"
                )
            )
        }
    }

    private fun decodeStrictBase64(encoded: String): ByteArray? {
        if (encoded.isBlank() || encoded.length > H2LicenseContract.MAX_SIGNATURE_BASE64_LENGTH) {
            return null
        }
        if (encoded.any { it.isWhitespace() }) {
            return null
        }
        return try {
            val decoded = Base64.getDecoder().decode(encoded)
            if (decoded.isEmpty()) return null
            // Reject non-canonical padding / unused trailing bits
            if (Base64.getEncoder().encodeToString(decoded) != encoded) {
                return null
            }
            decoded
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Validates canonical ASN.1 DER encoding of ECDSA-Sig-Value ::= SEQUENCE { r INTEGER, s INTEGER }
     * for NIST P-256 (`0 < r < n`, `0 < s < n`, minimal integer encoding, no trailing bytes).
     */
    private fun isValidStrictDerEcdsaP256Signature(der: ByteArray): Boolean {
        if (der.size < 8 || der.size > 72) return false
        if (der[0] != 0x30.toByte()) return false

        val seqLen = der[1].toInt() and 0xFF
        // Short-form DER length required (< 128) since max ECDSA P-256 DER size is 72 bytes
        if (seqLen >= 0x80 || seqLen < 6) return false
        if (2 + seqLen != der.size) return false

        var offset = 2
        val rEnd = readStrictDerPositiveInteger(der, offset) ?: return false
        offset = rEnd
        val sEnd = readStrictDerPositiveInteger(der, offset) ?: return false
        return sEnd == der.size
    }

    private fun readStrictDerPositiveInteger(der: ByteArray, start: Int): Int? {
        if (start + 2 >= der.size) return null
        if (der[start] != 0x02.toByte()) return null
        val len = der[start + 1].toInt() and 0xFF
        if (len <= 0 || len > 33 || len >= 0x80) return null
        val valueStart = start + 2
        val valueEnd = valueStart + len
        if (valueEnd > der.size) return null

        val firstByte = der[valueStart].toInt() and 0xFF
        // Negative integer in DER (MSB set without leading 0x00)
        if ((firstByte and 0x80) != 0) return null
        // Redundant leading zero byte when next byte does not have MSB set
        if (firstByte == 0x00) {
            if (len == 1) return null // value is 0, invalid for ECDSA r/s
            val secondByte = der[valueStart + 1].toInt() and 0xFF
            if ((secondByte and 0x80) == 0) return null
        }

        val scalar = BigInteger(1, der.copyOfRange(valueStart, valueEnd))
        if (scalar <= BigInteger.ZERO || scalar >= P256PublicKeyValidator.ORDER_N) {
            return null
        }
        return valueEnd
    }
}

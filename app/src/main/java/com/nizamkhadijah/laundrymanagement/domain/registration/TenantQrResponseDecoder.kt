package com.nizamkhadijah.laundrymanagement.domain.registration

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Strict transport envelope decoder for M7-05A Laundry QR Response.
 *
 * Official envelope:
 * `SBQR-RES|v1|<base64url-claims-no-padding>|<base64-signature-der>`
 *
 * Responsibilities (strictly scoped to M7-05A):
 * 1. Enforce maximum wire byte length (2,200 bytes) before parsing.
 * 2. Validate exact prefix (`SBQR-RES`), exact version (`v1`), exact segment count (4),
 *    and reject empty segments or hidden delimiters.
 * 3. Strictly decode Base64URL claims without padding and verify canonical encoding.
 * 4. Strictly decode standard RFC 4648 Base64 signature with canonical padding.
 * 5. Enforce decoded claims size (<= 1,500 bytes) and DER signature size (8..72 bytes).
 * 6. Perform strict UTF-8 decoding, reject UTF-8 BOM, and reject empty/blank claims.
 * 7. Preserve exact [TenantQrResponseEnvelope.rawClaimsJson] without re-serialization or reordering.
 *
 * Does NOT perform claims schema parsing, JCS canonicalization, ECDSA verification,
 * key trust lookup, tenant/device/request/challenge binding, replay protection, or persistence.
 */
object TenantQrResponseDecoder {

    private val BASE64URL_NO_PADDING_REGEX = Regex("^[A-Za-z0-9_-]+$")
    private val BASE64_STANDARD_REGEX = Regex("^[A-Za-z0-9+/=]+$")

    private const val UTF8_BOM_BYTE_0: Byte = 0xEF.toByte()
    private const val UTF8_BOM_BYTE_1: Byte = 0xBB.toByte()
    private const val UTF8_BOM_BYTE_2: Byte = 0xBF.toByte()

    fun decode(wire: String): TenantQrResponseDecodeResult {
        val wireByteSize = wire.toByteArray(StandardCharsets.UTF_8).size
        if (wireByteSize > TenantQrResponseContract.MAX_WIRE_BYTES) {
            return failure(
                TenantQrResponseError.WIRE_TOO_LARGE,
                "Ukuran wire QR response ($wireByteSize byte) melebihi batas maksimum ${TenantQrResponseContract.MAX_WIRE_BYTES} byte."
            )
        }

        val segments = wire.split(TenantQrResponseContract.SEGMENT_DELIMITER)

        val prefixSegment = segments[0]
        if (prefixSegment.isNotEmpty() && prefixSegment != TenantQrResponseContract.ENVELOPE_PREFIX) {
            return failure(
                TenantQrResponseError.WRONG_PREFIX,
                "Prefix QR response harus '${TenantQrResponseContract.ENVELOPE_PREFIX}'."
            )
        }

        if (segments.size != TenantQrResponseContract.EXPECTED_SEGMENT_COUNT) {
            return failure(
                TenantQrResponseError.INVALID_SEGMENT_COUNT,
                "QR response harus memiliki tepat ${TenantQrResponseContract.EXPECTED_SEGMENT_COUNT} segmen, ditemukan ${segments.size}."
            )
        }

        if (segments.any { it.isEmpty() }) {
            return failure(
                TenantQrResponseError.EMPTY_SEGMENT,
                "QR response tidak boleh memiliki segmen kosong."
            )
        }

        val versionSegment = segments[1]
        if (versionSegment != TenantQrResponseContract.PROTOCOL_VERSION) {
            return failure(
                TenantQrResponseError.UNSUPPORTED_VERSION,
                "Versi protokol QR response '$versionSegment' tidak didukung; harus '${TenantQrResponseContract.PROTOCOL_VERSION}'."
            )
        }

        val encodedClaims = segments[2]
        val encodedSignature = segments[3]

        val claimsBytes = when (val result = decodeCanonicalBase64UrlNoPadding(encodedClaims)) {
            is DecodeBytesResult.Success -> result.bytes
            is DecodeBytesResult.Error -> return failure(result.error, result.message)
        }

        if (claimsBytes.isEmpty()) {
            return failure(
                TenantQrResponseError.EMPTY_CLAIMS,
                "Payload claims QR response kosong."
            )
        }

        if (claimsBytes.size > TenantQrResponseContract.MAX_CLAIMS_BYTES) {
            return failure(
                TenantQrResponseError.CLAIMS_TOO_LARGE,
                "Ukuran decoded claims (${claimsBytes.size} byte) melebihi batas maksimum ${TenantQrResponseContract.MAX_CLAIMS_BYTES} byte."
            )
        }

        val rawClaimsJson = decodeStrictUtf8(claimsBytes)
            ?: return failure(
                TenantQrResponseError.INVALID_UTF8,
                "Encoding UTF-8 pada claims QR response tidak valid."
            )

        if (hasUtf8Bom(claimsBytes) || rawClaimsJson.startsWith('\uFEFF')) {
            return failure(
                TenantQrResponseError.UTF8_BOM_NOT_ALLOWED,
                "UTF-8 BOM tidak diizinkan pada claims QR response."
            )
        }

        if (rawClaimsJson.isBlank()) {
            return failure(
                TenantQrResponseError.EMPTY_CLAIMS,
                "Claims JSON QR response tidak boleh kosong."
            )
        }

        val signatureBytes = when (val result = decodeCanonicalStandardBase64(encodedSignature)) {
            is DecodeBytesResult.Success -> result.bytes
            is DecodeBytesResult.Error -> return failure(result.error, result.message)
        }

        if (signatureBytes.isEmpty()) {
            return failure(
                TenantQrResponseError.INVALID_BASE64,
                "Signature QR response kosong."
            )
        }

        if (signatureBytes.size < TenantQrResponseContract.MIN_SIGNATURE_DER_BYTES) {
            return failure(
                TenantQrResponseError.SIGNATURE_TOO_SHORT,
                "Ukuran signature DER (${signatureBytes.size} byte) kurang dari batas minimum ${TenantQrResponseContract.MIN_SIGNATURE_DER_BYTES} byte."
            )
        }

        if (signatureBytes.size > TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES) {
            return failure(
                TenantQrResponseError.SIGNATURE_TOO_LARGE,
                "Ukuran signature DER (${signatureBytes.size} byte) melebihi batas maksimum ${TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES} byte."
            )
        }

        return TenantQrResponseDecodeResult.Success(
            TenantQrResponseEnvelope(
                rawClaimsJson = rawClaimsJson,
                claimsBytes = claimsBytes,
                signatureBytes = signatureBytes,
                protocolVersion = versionSegment
            )
        )
    }

    private fun decodeCanonicalBase64UrlNoPadding(encoded: String): DecodeBytesResult {
        if (encoded.contains('=')) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.INVALID_BASE64URL,
                "Base64URL claims tidak boleh menggunakan padding '='."
            )
        }
        if (!BASE64URL_NO_PADDING_REGEX.matches(encoded)) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.INVALID_BASE64URL,
                "Base64URL claims mengandung karakter tidak valid."
            )
        }
        if (encoded.length % 4 == 1) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.INVALID_BASE64URL,
                "Panjang Base64URL claims tidak valid."
            )
        }
        if (encoded.length > TenantQrResponseContract.MAX_CLAIMS_BASE64URL_LENGTH) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.CLAIMS_TOO_LARGE,
                "Panjang segmen Base64URL claims (${encoded.length} karakter) melebihi batas maksimum ${TenantQrResponseContract.MAX_CLAIMS_BASE64URL_LENGTH} karakter."
            )
        }

        val decoded = try {
            Base64.getUrlDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.INVALID_BASE64URL,
                "Base64URL claims gagal didekode."
            )
        }

        val canonical = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded)
        if (canonical != encoded) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.NON_CANONICAL_ENCODING,
                "Encoding Base64URL claims tidak kanonik."
            )
        }

        return DecodeBytesResult.Success(decoded)
    }

    private fun decodeCanonicalStandardBase64(encoded: String): DecodeBytesResult {
        if (!BASE64_STANDARD_REGEX.matches(encoded)) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.INVALID_BASE64,
                "Base64 signature mengandung karakter tidak valid."
            )
        }
        if (encoded.length % 4 != 0) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.NON_CANONICAL_ENCODING,
                "Base64 signature wajib menggunakan padding kanonis (kelipatan 4 karakter)."
            )
        }
        if (encoded.length > TenantQrResponseContract.MAX_SIGNATURE_BASE64_LENGTH) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.SIGNATURE_TOO_LARGE,
                "Panjang segmen Base64 signature (${encoded.length} karakter) melebihi batas maksimum ${TenantQrResponseContract.MAX_SIGNATURE_BASE64_LENGTH} karakter."
            )
        }

        val decoded = try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.INVALID_BASE64,
                "Base64 signature gagal didekode."
            )
        }

        val canonical = Base64.getEncoder().encodeToString(decoded)
        if (canonical != encoded) {
            return DecodeBytesResult.Error(
                TenantQrResponseError.NON_CANONICAL_ENCODING,
                "Encoding Base64 signature tidak kanonik."
            )
        }

        return DecodeBytesResult.Success(decoded)
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String? {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun hasUtf8Bom(bytes: ByteArray): Boolean =
        bytes.size >= 3 &&
            bytes[0] == UTF8_BOM_BYTE_0 &&
            bytes[1] == UTF8_BOM_BYTE_1 &&
            bytes[2] == UTF8_BOM_BYTE_2

    private fun failure(error: TenantQrResponseError, message: String) =
        TenantQrResponseDecodeResult.Failure(error = error, message = message)

    private sealed interface DecodeBytesResult {
        data class Success(val bytes: ByteArray) : DecodeBytesResult
        data class Error(val error: TenantQrResponseError, val message: String) : DecodeBytesResult
    }
}

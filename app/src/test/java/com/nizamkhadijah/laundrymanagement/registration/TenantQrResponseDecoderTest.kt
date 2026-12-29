package com.nizamkhadijah.laundrymanagement.registration

import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrResponseContract
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrResponseDecodeResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrResponseDecoder
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrResponseError
import java.nio.charset.StandardCharsets
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract verification tests for M7-05A Laundry QR Response envelope decoder.
 *
 * Official envelope:
 * `SBQR-RES|v1|<base64url-claims-no-padding>|<base64-signature-der>`
 */
class TenantQrResponseDecoderTest {

    private val sampleRawClaims =
        """{"activation_binding":{"central_business_id":"33333333-4444-4555-8666-777777777777","challenge_id":"AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA","current_sequence":0,"customer_model":"STANDARD_SUBSCRIPTION","device_fingerprint":"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef","device_id":"dev-0123456789abcdef","product_id":"LAUNDRY_MANAGEMENT","request_expires_at":1767226200000,"request_id":"aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee","request_issued_at":1767225600000,"request_type":"REGISTER_TENANT","response_expires_at":1767226200000,"response_id":"99999999-8888-4777-8666-555555555555","sequence_number":1,"signature_algorithm":"ECDSA_P256_SHA256","signing_key_id":"laundry-key-2026-01","tenant_id":"11111111-2222-4333-8444-555555555555"},"business_id":"11111111-2222-4333-8444-555555555555","central_license_id":"22222222-3333-4444-8555-666666666666","feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}},"issued_at":1767225700000,"last_validated_at":1767225700000,"license_status":"ACTIVE","license_version":1,"package_code":null,"schema_version":2,"valid_until":null}"""

    private val sampleDerLikeSignatureBytes = ByteArray(70) { i ->
        when (i) {
            0 -> 0x30
            1 -> 68
            else -> (i + 1).toByte()
        }
    }

    private fun encodeClaims(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun encodeClaims(json: String): String =
        encodeClaims(json.toByteArray(StandardCharsets.UTF_8))

    private fun encodeSig(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun buildWire(
        prefix: String = TenantQrResponseContract.ENVELOPE_PREFIX,
        version: String = TenantQrResponseContract.PROTOCOL_VERSION,
        encodedClaims: String = encodeClaims(sampleRawClaims),
        encodedSignature: String = encodeSig(sampleDerLikeSignatureBytes)
    ): String = "$prefix|$version|$encodedClaims|$encodedSignature"

    private fun buildJsonOfExactUtf8Bytes(targetBytes: Int): String {
        val templatePrefix = """{"data":""""
        val templateSuffix = """"}"""
        val paddingLength = targetBytes - (templatePrefix.length + templateSuffix.length)
        require(paddingLength >= 0) { "targetBytes too small: $targetBytes" }
        val json = templatePrefix + "a".repeat(paddingLength) + templateSuffix
        assertEquals(targetBytes, json.toByteArray(StandardCharsets.UTF_8).size)
        return json
    }

    private fun assertFailure(
        wire: String,
        expectedError: TenantQrResponseError
    ): TenantQrResponseDecodeResult.Failure {
        val result = TenantQrResponseDecoder.decode(wire)
        assertTrue(
            "Expected Failure($expectedError) but got $result",
            result is TenantQrResponseDecodeResult.Failure
        )
        val failure = result as TenantQrResponseDecodeResult.Failure
        assertEquals(expectedError, failure.error)
        assertTrue("Failure message must not be blank", failure.message.isNotBlank())
        return failure
    }

    // 1. Response valid sesuai kontrak
    @Test
    fun `01 valid response decodes envelope accurately`() {
        val wire = buildWire()
        val result = TenantQrResponseDecoder.decode(wire)

        assertTrue("Expected Success but got $result", result is TenantQrResponseDecodeResult.Success)
        val envelope = (result as TenantQrResponseDecodeResult.Success).envelope
        assertEquals(sampleRawClaims, envelope.rawClaimsJson)
        assertArrayEquals(sampleRawClaims.toByteArray(StandardCharsets.UTF_8), envelope.claimsBytes)
        assertArrayEquals(sampleDerLikeSignatureBytes, envelope.signatureBytes)
        assertEquals("v1", envelope.protocolVersion)
    }

    // 2. Prefix salah
    @Test
    fun `02 wrong prefix is rejected with WRONG_PREFIX`() {
        assertFailure(buildWire(prefix = "POSQR-RES"), TenantQrResponseError.WRONG_PREFIX)
        assertFailure(buildWire(prefix = "SBQR-REQ"), TenantQrResponseError.WRONG_PREFIX)
        assertFailure(buildWire(prefix = "sbqr-res"), TenantQrResponseError.WRONG_PREFIX)
        assertFailure(buildWire(prefix = " SBQR-RES"), TenantQrResponseError.WRONG_PREFIX)
    }

    // 3. Versi salah
    @Test
    fun `03 unsupported version is rejected with UNSUPPORTED_VERSION`() {
        assertFailure(buildWire(version = "v2"), TenantQrResponseError.UNSUPPORTED_VERSION)
        assertFailure(buildWire(version = "1"), TenantQrResponseError.UNSUPPORTED_VERSION)
        assertFailure(buildWire(version = "V1"), TenantQrResponseError.UNSUPPORTED_VERSION)
    }

    // 4. Segmen kurang
    @Test
    fun `04 fewer than four segments is rejected with INVALID_SEGMENT_COUNT`() {
        val encodedClaims = encodeClaims(sampleRawClaims)
        assertFailure("SBQR-RES|v1|$encodedClaims", TenantQrResponseError.INVALID_SEGMENT_COUNT)
        assertFailure("SBQR-RES|v1", TenantQrResponseError.INVALID_SEGMENT_COUNT)
        assertFailure("SBQR-RES", TenantQrResponseError.INVALID_SEGMENT_COUNT)
        assertFailure("", TenantQrResponseError.INVALID_SEGMENT_COUNT)
    }

    // 5. Segmen berlebih
    @Test
    fun `05 more than four segments is rejected with INVALID_SEGMENT_COUNT`() {
        val wire = buildWire()
        assertFailure("$wire|extra", TenantQrResponseError.INVALID_SEGMENT_COUNT)
        assertFailure("$wire|", TenantQrResponseError.INVALID_SEGMENT_COUNT)
    }

    // 6. Segmen kosong
    @Test
    fun `06 empty segment is rejected with EMPTY_SEGMENT`() {
        assertFailure(buildWire(prefix = ""), TenantQrResponseError.EMPTY_SEGMENT)
        assertFailure(buildWire(version = ""), TenantQrResponseError.EMPTY_SEGMENT)
        assertFailure(buildWire(encodedClaims = ""), TenantQrResponseError.EMPTY_SEGMENT)
        assertFailure(buildWire(encodedSignature = ""), TenantQrResponseError.EMPTY_SEGMENT)
    }

    // 7. Base64URL malformed
    @Test
    fun `07 malformed Base64URL claims is rejected with INVALID_BASE64URL`() {
        // '+' and '/' belong to standard Base64, not Base64URL
        assertFailure(buildWire(encodedClaims = "ab+c"), TenantQrResponseError.INVALID_BASE64URL)
        assertFailure(buildWire(encodedClaims = "ab/c"), TenantQrResponseError.INVALID_BASE64URL)
        // Whitespace and illegal chars
        assertFailure(buildWire(encodedClaims = "abc def"), TenantQrResponseError.INVALID_BASE64URL)
        assertFailure(buildWire(encodedClaims = "abc*"), TenantQrResponseError.INVALID_BASE64URL)
        // Invalid quantum length (len % 4 == 1)
        assertFailure(buildWire(encodedClaims = "a"), TenantQrResponseError.INVALID_BASE64URL)
        assertFailure(buildWire(encodedClaims = "abcde"), TenantQrResponseError.INVALID_BASE64URL)
    }

    // 8. Base64URL menggunakan padding
    @Test
    fun `08 Base64URL claims with padding is rejected with INVALID_BASE64URL`() {
        val paddedClaims = Base64.getUrlEncoder().encodeToString("{\"a\":1}".toByteArray(StandardCharsets.UTF_8))
        assertTrue(paddedClaims.contains('='))
        assertFailure(buildWire(encodedClaims = paddedClaims), TenantQrResponseError.INVALID_BASE64URL)
    }

    // 9. Base64 signature malformed
    @Test
    fun `09 malformed standard Base64 signature is rejected with INVALID_BASE64`() {
        // URL-safe chars '-' and '_' are invalid in standard Base64
        assertFailure(buildWire(encodedSignature = "ab-c"), TenantQrResponseError.INVALID_BASE64)
        assertFailure(buildWire(encodedSignature = "ab_c"), TenantQrResponseError.INVALID_BASE64)
        // Illegal characters / whitespace / invalid padding position
        assertFailure(buildWire(encodedSignature = "ab c"), TenantQrResponseError.INVALID_BASE64)
        assertFailure(buildWire(encodedSignature = "ab\$c"), TenantQrResponseError.INVALID_BASE64)
        assertFailure(buildWire(encodedSignature = "A=AA"), TenantQrResponseError.INVALID_BASE64)
        assertFailure(buildWire(encodedSignature = "===="), TenantQrResponseError.INVALID_BASE64)
    }

    // 10. Base64 signature non-kanonis (dan Base64URL non-kanonis)
    @Test
    fun `10 non-canonical Base64 signature and missing padding are rejected with NON_CANONICAL_ENCODING`() {
        // Canonical for [0x30] is "MA=="; "MB==" flips unused trailing bit
        assertEquals("MA==", encodeSig(byteArrayOf(0x30)))
        assertFailure(buildWire(encodedSignature = "MB=="), TenantQrResponseError.NON_CANONICAL_ENCODING)
        // Missing required standard Base64 padding
        assertFailure(buildWire(encodedSignature = "MA"), TenantQrResponseError.NON_CANONICAL_ENCODING)

        // Canonical Base64URL for [0x7B] ('{') is "ew"; "ex" flips unused trailing bit
        assertEquals("ew", encodeClaims(byteArrayOf(0x7B)))
        assertFailure(buildWire(encodedClaims = "ex"), TenantQrResponseError.NON_CANONICAL_ENCODING)
    }

    // 11. UTF-8 malformed
    @Test
    fun `11 malformed UTF-8 in claims is rejected with INVALID_UTF8`() {
        // Invalid lone continuation/leading bytes
        assertFailure(
            buildWire(encodedClaims = encodeClaims(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0xFD.toByte()))),
            TenantQrResponseError.INVALID_UTF8
        )
        // Overlong 2-byte encoding of '/'
        assertFailure(
            buildWire(encodedClaims = encodeClaims(byteArrayOf(0xC0.toByte(), 0xAF.toByte()))),
            TenantQrResponseError.INVALID_UTF8
        )
        // Truncated 3-byte UTF-8 sequence
        assertFailure(
            buildWire(encodedClaims = encodeClaims(byteArrayOf(0xE2.toByte(), 0x82.toByte()))),
            TenantQrResponseError.INVALID_UTF8
        )
    }

    // 12. BOM
    @Test
    fun `12 UTF-8 BOM in claims is rejected with UTF8_BOM_NOT_ALLOWED`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val bomWithJson = bom + """{"k":"v"}""".toByteArray(StandardCharsets.UTF_8)
        assertFailure(
            buildWire(encodedClaims = encodeClaims(bomWithJson)),
            TenantQrResponseError.UTF8_BOM_NOT_ALLOWED
        )
    }

    // 13. Wire tepat pada batas maksimum (2.200 byte)
    @Test
    fun `13 wire at exact max 2200 bytes passes wire size check`() {
        // 12 ("SBQR-RES|v1|") + 2091 (claims base64url) + 1 ("|") + 96 (72-byte sig base64) = 2200 bytes.
        // Because decoded claims for 2091 Base64URL chars is 1568 bytes (> 1500), it must pass wire check
        // and fail specifically with CLAIMS_TOO_LARGE rather than WIRE_TOO_LARGE.
        val sig72 = encodeSig(ByteArray(TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES) { 0x30 })
        assertEquals(96, sig72.length)
        val rawClaims1568 = buildJsonOfExactUtf8Bytes(1_568)
        val claimsEncoded = encodeClaims(rawClaims1568)
        assertEquals(2_091, claimsEncoded.length)

        val wire = buildWire(encodedClaims = claimsEncoded, encodedSignature = sig72)
        assertEquals(TenantQrResponseContract.MAX_WIRE_BYTES, wire.toByteArray(StandardCharsets.UTF_8).size)

        assertFailure(wire, TenantQrResponseError.CLAIMS_TOO_LARGE)
    }

    // 14. Wire melebihi batas maksimum (2.201 byte)
    @Test
    fun `14 wire exceeding max 2200 bytes is rejected with WIRE_TOO_LARGE`() {
        val sig72 = encodeSig(ByteArray(TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES) { 0x30 })
        val rawClaims1569 = buildJsonOfExactUtf8Bytes(1_569)
        val wire = buildWire(encodedClaims = encodeClaims(rawClaims1569), encodedSignature = sig72)
        assertTrue(wire.toByteArray(StandardCharsets.UTF_8).size > TenantQrResponseContract.MAX_WIRE_BYTES)

        assertFailure(wire, TenantQrResponseError.WIRE_TOO_LARGE)

        // Exact 2201 bytes (single extra trailing character)
        val rawClaims1568 = buildJsonOfExactUtf8Bytes(1_568)
        val wire2201 = buildWire(encodedClaims = encodeClaims(rawClaims1568), encodedSignature = sig72) + "x"
        assertEquals(TenantQrResponseContract.MAX_WIRE_BYTES + 1, wire2201.toByteArray(StandardCharsets.UTF_8).size)
        assertFailure(wire2201, TenantQrResponseError.WIRE_TOO_LARGE)
    }

    // 15. Claims tepat pada batas maksimum (1.500 byte)
    @Test
    fun `15 claims at exact max 1500 bytes and signature at exact max 72 bytes succeed`() {
        val claims1500 = buildJsonOfExactUtf8Bytes(TenantQrResponseContract.MAX_CLAIMS_BYTES)
        val sig72Bytes = ByteArray(TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES) { i -> (i and 0x7F).toByte() }
        val wire = buildWire(encodedClaims = encodeClaims(claims1500), encodedSignature = encodeSig(sig72Bytes))
        assertTrue(wire.toByteArray(StandardCharsets.UTF_8).size <= TenantQrResponseContract.MAX_WIRE_BYTES)

        val result = TenantQrResponseDecoder.decode(wire)
        assertTrue("Expected Success but got $result", result is TenantQrResponseDecodeResult.Success)
        val envelope = (result as TenantQrResponseDecodeResult.Success).envelope
        assertEquals(TenantQrResponseContract.MAX_CLAIMS_BYTES, envelope.claimsBytes.size)
        assertEquals(claims1500, envelope.rawClaimsJson)
        assertArrayEquals(sig72Bytes, envelope.signatureBytes)
    }

    // 16. Claims melebihi batas maksimum (1.501 byte)
    @Test
    fun `16 claims exceeding max 1500 bytes is rejected with CLAIMS_TOO_LARGE`() {
        val claims1501 = buildJsonOfExactUtf8Bytes(TenantQrResponseContract.MAX_CLAIMS_BYTES + 1)
        val wire = buildWire(encodedClaims = encodeClaims(claims1501))
        assertTrue(wire.toByteArray(StandardCharsets.UTF_8).size <= TenantQrResponseContract.MAX_WIRE_BYTES)

        assertFailure(wire, TenantQrResponseError.CLAIMS_TOO_LARGE)
    }

    // 17. Signature melebihi batas maksimum (73 byte)
    @Test
    fun `17 signature exceeding max 72 bytes is rejected with SIGNATURE_TOO_LARGE`() {
        val sig73Bytes = ByteArray(TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES + 1) { 0x30 }
        val wire = buildWire(encodedSignature = encodeSig(sig73Bytes))
        assertTrue(wire.toByteArray(StandardCharsets.UTF_8).size <= TenantQrResponseContract.MAX_WIRE_BYTES)

        assertFailure(wire, TenantQrResponseError.SIGNATURE_TOO_LARGE)
    }

    // 18. Raw claims JSON dipertahankan identik tanpa re-serialisasi atau perubahan urutan
    @Test
    fun `18 raw claims JSON preserves exact whitespace key order and unicode escapes`() {
        val unnormalizedClaims =
            "{\n  \"z_field\": 2,   \"a_field\": \"Halo \\u0020Zamira — é\",\n\t\"tenant_id\":\"t-1\",\"central_business_id\":\"cb-2\"  \n}"
        val expectedBytes = unnormalizedClaims.toByteArray(StandardCharsets.UTF_8)
        val wire = buildWire(encodedClaims = encodeClaims(expectedBytes))

        val result = TenantQrResponseDecoder.decode(wire)
        assertTrue("Expected Success but got $result", result is TenantQrResponseDecodeResult.Success)
        val envelope = (result as TenantQrResponseDecodeResult.Success).envelope
        assertEquals(unnormalizedClaims, envelope.rawClaimsJson)
        assertArrayEquals(expectedBytes, envelope.claimsBytes)
    }

    // 19. Payload tambahan atau delimiter tersembunyi ditolak
    @Test
    fun `19 trailing payload whitespace newlines and hidden delimiters are rejected`() {
        val wire = buildWire()
        assertFailure("$wire\n", TenantQrResponseError.INVALID_BASE64)
        assertFailure("$wire\r\n", TenantQrResponseError.INVALID_BASE64)
        assertFailure("$wire ", TenantQrResponseError.INVALID_BASE64)
        assertFailure("$wire|hidden", TenantQrResponseError.INVALID_SEGMENT_COUNT)
        assertFailure(
            "SBQR-RES|v1|${encodeClaims(sampleRawClaims)}|part1|${encodeSig(sampleDerLikeSignatureBytes)}",
            TenantQrResponseError.INVALID_SEGMENT_COUNT
        )
        assertFailure("\n$wire", TenantQrResponseError.WRONG_PREFIX)

        // Exact 96-char valid Base64 signature followed by newline/space must still fail as INVALID_BASE64
        val sig72 = encodeSig(ByteArray(TenantQrResponseContract.MAX_SIGNATURE_DER_BYTES) { 0x30 })
        assertEquals(TenantQrResponseContract.MAX_SIGNATURE_BASE64_LENGTH, sig72.length)
        val wireMaxSig = buildWire(encodedSignature = sig72)
        assertFailure("$wireMaxSig\n", TenantQrResponseError.INVALID_BASE64)
        assertFailure("$wireMaxSig ", TenantQrResponseError.INVALID_BASE64)
    }

    // Tambahan: blank claims ditolak sebagai EMPTY_CLAIMS
    @Test
    fun `20 whitespace-only claims JSON is rejected with EMPTY_CLAIMS`() {
        assertFailure(buildWire(encodedClaims = encodeClaims("   \n\t  ")), TenantQrResponseError.EMPTY_CLAIMS)
    }

    // 21. Signature kurang dari batas minimum 8 byte (1..7 byte) ditolak
    @Test
    fun `21 signature shorter than min 8 bytes is rejected with SIGNATURE_TOO_SHORT`() {
        for (size in 1 until TenantQrResponseContract.MIN_SIGNATURE_DER_BYTES) {
            val shortSig = ByteArray(size) { 0x30 }
            val wire = buildWire(encodedSignature = encodeSig(shortSig))
            assertFailure(wire, TenantQrResponseError.SIGNATURE_TOO_SHORT)
        }

        // Explicit 7-byte boundary check (just below minimum 8 bytes)
        val sig7Bytes = ByteArray(TenantQrResponseContract.MIN_SIGNATURE_DER_BYTES - 1) { i -> (i + 1).toByte() }
        assertFailure(buildWire(encodedSignature = encodeSig(sig7Bytes)), TenantQrResponseError.SIGNATURE_TOO_SHORT)
    }

    // 22. Signature tepat pada batas minimum 8 byte lolos pemeriksaan ukuran
    @Test
    fun `22 signature at exact min 8 bytes passes size validation`() {
        val sig8Bytes = ByteArray(TenantQrResponseContract.MIN_SIGNATURE_DER_BYTES) { i ->
            when (i) {
                0 -> 0x30
                1 -> 6
                else -> (i + 1).toByte()
            }
        }
        val wire = buildWire(encodedSignature = encodeSig(sig8Bytes))

        val result = TenantQrResponseDecoder.decode(wire)
        assertTrue("Expected Success but got $result", result is TenantQrResponseDecodeResult.Success)
        val envelope = (result as TenantQrResponseDecodeResult.Success).envelope
        assertEquals(TenantQrResponseContract.MIN_SIGNATURE_DER_BYTES, envelope.signatureBytes.size)
        assertArrayEquals(sig8Bytes, envelope.signatureBytes)
    }
}

package com.nizamkhadijah.laundrymanagement.registration

import android.graphics.Bitmap
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.WriterException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.nizamkhadijah.laundrymanagement.data.registration.QrBitmapEncodeResult
import com.nizamkhadijah.laundrymanagement.data.registration.QrBitmapEncoder
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDerivationResult
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDeriver
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrProtocolError
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrProtocolResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestCodec
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestContract
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestPayload
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TenantQrRequestProtocolAndEncoderTest {

    private val fixedInstallationUuid = "11111111-2222-4333-8444-555555555555"
    private val fixedRequestId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val fixedChallengeBytes = ByteArray(32) { i -> (i + 1).toByte() }
    private val fixedChallengeId = Base64.getUrlEncoder().withoutPadding().encodeToString(fixedChallengeBytes)
    private val fixedIssuedAt = 1_767_225_600_000L
    private val fixedExpiresAt = fixedIssuedAt + TenantQrRequestContract.MAX_TTL_MILLIS

    private fun deriveFixed(): DeviceIdentityDerivationResult.Success {
        val result = DeviceIdentityDeriver.deriveFromInstallationId(fixedInstallationUuid)
        assertTrue(result is DeviceIdentityDerivationResult.Success)
        return result as DeviceIdentityDerivationResult.Success
    }

    private fun validPayload(
        tenantId: String = "biz-local-001",
        issuedAt: Long = fixedIssuedAt,
        expiresAt: Long = fixedExpiresAt,
        challengeId: String = fixedChallengeId,
        currentSequence: Long = 0L
    ): TenantQrRequestPayload {
        val derived = deriveFixed()
        return TenantQrRequestPayload(
            schemaVersion = "v1",
            requestId = fixedRequestId,
            challengeId = challengeId,
            issuedAt = issuedAt,
            expiresAt = expiresAt,
            productId = TenantQrRequestContract.PRODUCT_ID,
            tenantId = tenantId,
            deviceId = derived.deviceId,
            deviceFingerprint = derived.deviceFingerprint,
            requestType = TenantQrRequestContract.REQUEST_TYPE_REGISTER_TENANT,
            currentSequence = currentSequence
        )
    }

    @Test
    fun `test 1 - serializer preserves exact 11-field order`() {
        val payload = validPayload()
        val encoded = TenantQrRequestCodec.encodePayloadBytes(payload)
        assertTrue(encoded is TenantQrProtocolResult.Success)
        val text = (encoded as TenantQrProtocolResult.Success).value.toString(Charsets.UTF_8)

        val keys = text.trimEnd('\n').split('\n').map { line ->
            val colonIdx = line.indexOf(':')
            val keyLen = line.substring(0, colonIdx).toInt()
            line.substring(colonIdx + 1, colonIdx + 1 + keyLen)
        }
        assertEquals(
            listOf(
                "schema_version",
                "request_id",
                "challenge_id",
                "issued_at",
                "expires_at",
                "product_id",
                "tenant_id",
                "device_id",
                "device_fingerprint",
                "request_type",
                "current_sequence"
            ),
            keys
        )
    }

    @Test
    fun `test 2 - fixed golden byte vector matches contract byte-for-byte`() {
        val derived = deriveFixed()
        val expectedFingerprint = MessageDigest.getInstance("SHA-256")
            .digest(fixedInstallationUuid.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val expectedDeviceId = "dev-${expectedFingerprint.take(16)}"

        val goldenText = buildString {
            append("14:schema_version=2:v1\n")
            append("10:request_id=36:$fixedRequestId\n")
            append("12:challenge_id=43:$fixedChallengeId\n")
            append("9:issued_at=13:$fixedIssuedAt\n")
            append("10:expires_at=13:$fixedExpiresAt\n")
            append("10:product_id=18:LAUNDRY_MANAGEMENT\n")
            append("9:tenant_id=13:biz-local-001\n")
            append("9:device_id=20:$expectedDeviceId\n")
            append("18:device_fingerprint=64:$expectedFingerprint\n")
            append("12:request_type=15:REGISTER_TENANT\n")
            append("16:current_sequence=1:0\n")
        }
        val expectedBytes = goldenText.toByteArray(Charsets.UTF_8)

        val actualResult = TenantQrRequestCodec.encodePayloadBytes(validPayload())
        assertTrue(actualResult is TenantQrProtocolResult.Success)
        assertArrayEquals(expectedBytes, (actualResult as TenantQrProtocolResult.Success).value)

        val expectedWire = "SBQR-REQ|v1|" + Base64.getUrlEncoder().withoutPadding().encodeToString(expectedBytes)
        val wireResult = TenantQrRequestCodec.encodeWire(validPayload())
        assertTrue(wireResult is TenantQrProtocolResult.Success)
        assertEquals(expectedWire, (wireResult as TenantQrProtocolResult.Success).value)
        assertEquals(derived.deviceFingerprint, expectedFingerprint)
        assertEquals(derived.deviceId, expectedDeviceId)
    }

    @Test
    fun `test 3 - serializer uses UTF-8 byte length for non-ASCII tenant_id values`() {
        val nonAsciiTenantId = "Zamira-Café-é-🧺"
        val utf8ByteLen = nonAsciiTenantId.toByteArray(Charsets.UTF_8).size
        assertTrue("Expected UTF-8 bytes > char length", utf8ByteLen > nonAsciiTenantId.length)

        val payload = validPayload(tenantId = nonAsciiTenantId)
        val encoded = TenantQrRequestCodec.encodePayloadBytes(payload)
        assertTrue(encoded is TenantQrProtocolResult.Success)
        val encodedText = (encoded as TenantQrProtocolResult.Success).value.toString(Charsets.UTF_8)
        assertTrue(
            "Expected length-prefixed UTF-8 byte count $utf8ByteLen",
            encodedText.contains("9:tenant_id=$utf8ByteLen:$nonAsciiTenantId\n")
        )

        val wire = (TenantQrRequestCodec.encodeWire(payload) as TenantQrProtocolResult.Success).value
        val decoded = TenantQrRequestCodec.decodeWire(
            wire = wire,
            nowEpochMillis = fixedIssuedAt + 1_000L,
            expectedTenantId = nonAsciiTenantId
        )
        assertTrue(decoded is TenantQrProtocolResult.Success)
        assertEquals(nonAsciiTenantId, (decoded as TenantQrProtocolResult.Success).value.tenantId)
    }

    @Test
    fun `test 4 - SHA-256 device fingerprint is lowercase 64 hex chars and matches digest`() {
        val expected = MessageDigest.getInstance("SHA-256")
            .digest(fixedInstallationUuid.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val derived = deriveFixed()

        assertEquals(64, derived.deviceFingerprint.length)
        assertEquals(expected, derived.deviceFingerprint)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(derived.deviceFingerprint))
    }

    @Test
    fun `test 5 - device_id is dev- plus first 16 chars of device_fingerprint`() {
        val derived = deriveFixed()
        assertEquals("dev-${derived.deviceFingerprint.substring(0, 16)}", derived.deviceId)
        assertEquals(20, derived.deviceId.length)
        assertEquals(derived.deviceId, DeviceIdentityDeriver.deriveDeviceId(derived.deviceFingerprint))
    }

    @Test
    fun `test 6 - challenge_id encodes exactly 32 random bytes as unpadded Base64URL`() {
        val challengeId = DeviceIdentityDeriver.generateChallengeId(SecureRandom())
        assertFalse(challengeId.contains('='))
        assertTrue(TenantQrRequestCodec.isValidChallengeId(challengeId))
        val decoded = Base64.getUrlDecoder().decode(challengeId)
        assertEquals(32, decoded.size)
        assertEquals(43, challengeId.length)

        val shortChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16) { 7 })
        assertFalse(TenantQrRequestCodec.isValidChallengeId(shortChallenge))
        val paddedChallenge = Base64.getUrlEncoder().encodeToString(ByteArray(32) { 7 })
        assertFalse(TenantQrRequestCodec.isValidChallengeId(paddedChallenge))
    }

    @Test
    fun `test 7 - enforces 10-minute TTL max and expiry boundary`() {
        val payload10Min = validPayload(issuedAt = fixedIssuedAt, expiresAt = fixedIssuedAt + 600_000L)
        val wire10Min = (TenantQrRequestCodec.encodeWire(payload10Min) as TenantQrProtocolResult.Success).value

        assertTrue(
            TenantQrRequestCodec.decodeWire(wire10Min, nowEpochMillis = fixedIssuedAt + 599_999L)
                is TenantQrProtocolResult.Success
        )
        val atExpiry = TenantQrRequestCodec.decodeWire(wire10Min, nowEpochMillis = fixedIssuedAt + 600_000L)
        assertTrue(atExpiry is TenantQrProtocolResult.Failure && atExpiry.error is TenantQrProtocolError.ExpiredRequest)

        val overTtl = validPayload(issuedAt = fixedIssuedAt, expiresAt = fixedIssuedAt + 600_001L)
        val overTtlRes = TenantQrRequestCodec.encodeWire(overTtl)
        assertTrue(overTtlRes is TenantQrProtocolResult.Failure && overTtlRes.error is TenantQrProtocolError.InvalidFieldValue)

        val futureRes = TenantQrRequestCodec.decodeWire(
            wire10Min,
            nowEpochMillis = fixedIssuedAt - TenantQrRequestContract.MAX_FUTURE_CLOCK_SKEW_MILLIS - 1L
        )
        assertTrue(futureRes is TenantQrProtocolResult.Failure && futureRes.error is TenantQrProtocolError.FutureTimestamp)
    }

    @Test
    fun `decoder rejects POSQR prefix, padding, wrong order, duplicates, missing fields, invalid UTF-8, oversize, and binding mismatch`() {
        val wire = (TenantQrRequestCodec.encodeWire(validPayload()) as TenantQrProtocolResult.Success).value

        val posPrefix = wire.replaceFirst("SBQR-REQ|v1|", "POSQR-REQ|v1|")
        assertTrue(
            (TenantQrRequestCodec.decodeWire(posPrefix) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.InvalidEnvelope
        )

        val withPadding = "$wire="
        assertTrue(
            (TenantQrRequestCodec.decodeWire(withPadding) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.InvalidBase64Url
        )

        val withWhitespace = "$wire "
        assertTrue(
            (TenantQrRequestCodec.decodeWire(withWhitespace) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.InvalidBase64Url
        )

        // Wrong field order
        val wrongOrderBytes = ("10:request_id=36:$fixedRequestId\n14:schema_version=2:v1\n").toByteArray(Charsets.UTF_8)
        assertTrue(
            (TenantQrRequestCodec.decodePayloadBytes(wrongOrderBytes) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.WrongFieldOrder
        )

        // Duplicate field
        val duplicateBytes = ("14:schema_version=2:v1\n14:schema_version=2:v1\n").toByteArray(Charsets.UTF_8)
        assertTrue(
            (TenantQrRequestCodec.decodePayloadBytes(duplicateBytes) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.DuplicateField
        )

        // Missing trailing fields
        val missingBytes = ("14:schema_version=2:v1\n").toByteArray(Charsets.UTF_8)
        assertTrue(
            (TenantQrRequestCodec.decodePayloadBytes(missingBytes) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.MissingField
        )

        // Unexpected field
        val unexpectedBytes = ("7:foo_bar=3:baz\n").toByteArray(Charsets.UTF_8)
        assertTrue(
            (TenantQrRequestCodec.decodePayloadBytes(unexpectedBytes) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.UnexpectedField
        )

        // Invalid UTF-8 bytes inside value
        val badUtf8 = "14:schema_version=2:".toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "\n".toByteArray(Charsets.UTF_8)
        assertTrue(
            (TenantQrRequestCodec.decodePayloadBytes(badUtf8) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.InvalidUtf8
        )

        // Oversized tenant_id
        val oversized = validPayload(tenantId = "a".repeat(TenantQrRequestContract.MAX_PAYLOAD_BYTES))
        assertTrue(
            (TenantQrRequestCodec.encodePayloadBytes(oversized) as TenantQrProtocolResult.Failure).error
                is TenantQrProtocolError.PayloadTooLarge
        )

        // Binding mismatch
        val mismatch = TenantQrRequestCodec.decodeWire(
            wire = wire,
            nowEpochMillis = fixedIssuedAt + 1_000L,
            expectedTenantId = "other-tenant"
        )
        assertTrue(
            mismatch is TenantQrProtocolResult.Failure && mismatch.error is TenantQrProtocolError.BindingMismatch
        )
    }

    @Test
    fun `identity deriver rejects blank or invalid UUID and reports missing SHA-256`() {
        assertTrue(DeviceIdentityDeriver.deriveFromInstallationId("") is DeviceIdentityDerivationResult.InvalidInstallationId)
        assertTrue(DeviceIdentityDeriver.deriveFromInstallationId("   ") is DeviceIdentityDerivationResult.InvalidInstallationId)
        assertTrue(DeviceIdentityDeriver.deriveFromInstallationId("not-a-uuid") is DeviceIdentityDerivationResult.InvalidInstallationId)

        val cryptoMissing = DeviceIdentityDeriver.deriveFromInstallationId(
            rawInstallationUuid = fixedInstallationUuid,
            digestProvider = { throw NoSuchAlgorithmException("SHA-256 missing") }
        )
        assertTrue(cryptoMissing is DeviceIdentityDerivationResult.CryptoUnavailable)
    }

    @Test
    fun `test 14 - generated QR bitmap decodes back via ZXing to identical wire string`() {
        val wire = (TenantQrRequestCodec.encodeWire(validPayload()) as TenantQrProtocolResult.Success).value
        val encodeResult = QrBitmapEncoder.encodeToBitmap(wirePayload = wire, sizePx = 512)
        assertTrue("Expected QR encode success, got $encodeResult", encodeResult is QrBitmapEncodeResult.Success)
        val bitmap: Bitmap = (encodeResult as QrBitmapEncodeResult.Success).bitmap

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val decoded = QRCodeReader().decode(
            binaryBitmap,
            mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")
        )

        assertEquals(wire, decoded.text)
    }

    @Test
    fun `QR bitmap encoder reports typed failure for blank, oversize, invalid size, and WriterException`() {
        assertTrue(QrBitmapEncoder.encodeToBitmap("") is QrBitmapEncodeResult.Failure)
        assertTrue(QrBitmapEncoder.encodeToBitmap("a".repeat(TenantQrRequestContract.MAX_WIRE_BYTES + 1)) is QrBitmapEncodeResult.Failure)
        assertTrue(QrBitmapEncoder.encodeToBitmap("SBQR-REQ|v1|abc", sizePx = 32) is QrBitmapEncodeResult.Failure)

        val failure = QrBitmapEncoder.encodeToBitmap(
            wirePayload = "SBQR-REQ|v1|abc",
            matrixEncoder = { _, _, _, _, _ -> throw WriterException("forced failure") }
        )
        assertTrue(failure is QrBitmapEncodeResult.Failure)
    }
}

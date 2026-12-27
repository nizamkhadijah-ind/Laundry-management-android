package com.nizamkhadijah.laundrymanagement.domain.registration

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64

/**
 * Deterministic serializer and strict parser for M7-03 QR Tenant Registration Request:
 *
 * Envelope: `SBQR-REQ|v1|<base64url-payload-no-padding>`
 * Payload:  ordered `<keyByteLength>:<key>=<valueByteLength>:<value>\n` (UTF-8 byte lengths).
 *
 * Security notes:
 * - Requests are unsigned and must always be treated as untrusted input.
 * - Parser rejects padding, whitespace, invalid UTF-8, missing/duplicate/extra/out-of-order
 *   fields, non-canonical Base64URL, oversized payloads, invalid timestamps, and binding mismatches.
 */
object TenantQrRequestCodec {

    private val BASE64URL_NO_PADDING_REGEX = Regex("^[A-Za-z0-9_-]+$")
    private val DECIMAL_NON_NEGATIVE_REGEX = Regex("^(0|[1-9][0-9]*)$")

    private const val COLON_BYTE: Byte = ':'.code.toByte()
    private const val EQUALS_BYTE: Byte = '='.code.toByte()
    private const val NEWLINE_BYTE: Byte = '\n'.code.toByte()

    fun encodePayloadBytes(payload: TenantQrRequestPayload): TenantQrProtocolResult<ByteArray> {
        validatePayload(
            payload = payload,
            nowEpochMillis = null,
            expectedTenantId = null,
            expectedDeviceId = null,
            expectedProductId = TenantQrRequestContract.PRODUCT_ID
        )?.let { return TenantQrProtocolResult.Failure(it) }

        val entries = listOf(
            "schema_version" to payload.schemaVersion,
            "request_id" to payload.requestId,
            "challenge_id" to payload.challengeId,
            "issued_at" to payload.issuedAt.toString(),
            "expires_at" to payload.expiresAt.toString(),
            "product_id" to payload.productId,
            "tenant_id" to payload.tenantId,
            "device_id" to payload.deviceId,
            "device_fingerprint" to payload.deviceFingerprint,
            "request_type" to payload.requestType,
            "current_sequence" to payload.currentSequence.toString()
        )

        val out = ByteArrayOutputStream()
        for ((key, value) in entries) {
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            val valueBytes = value.toByteArray(Charsets.UTF_8)
            out.write(keyBytes.size.toString().toByteArray(Charsets.UTF_8))
            out.write(COLON_BYTE.toInt())
            out.write(keyBytes)
            out.write(EQUALS_BYTE.toInt())
            out.write(valueBytes.size.toString().toByteArray(Charsets.UTF_8))
            out.write(COLON_BYTE.toInt())
            out.write(valueBytes)
            out.write(NEWLINE_BYTE.toInt())
        }

        val bytes = out.toByteArray()
        if (bytes.size > TenantQrRequestContract.MAX_PAYLOAD_BYTES) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.PayloadTooLarge(
                    actualBytes = bytes.size,
                    maxBytes = TenantQrRequestContract.MAX_PAYLOAD_BYTES
                )
            )
        }
        return TenantQrProtocolResult.Success(bytes)
    }

    fun encodeWire(payload: TenantQrRequestPayload): TenantQrProtocolResult<String> {
        val payloadBytes = when (val res = encodePayloadBytes(payload)) {
            is TenantQrProtocolResult.Success -> res.value
            is TenantQrProtocolResult.Failure -> return res
        }
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes)
        val wire = TenantQrRequestContract.ENVELOPE_PREFIX + encoded
        val wireByteSize = wire.toByteArray(Charsets.UTF_8).size
        if (wireByteSize > TenantQrRequestContract.MAX_WIRE_BYTES) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.PayloadTooLarge(
                    actualBytes = wireByteSize,
                    maxBytes = TenantQrRequestContract.MAX_WIRE_BYTES
                )
            )
        }
        return TenantQrProtocolResult.Success(wire)
    }

    fun decodeWire(
        wire: String,
        nowEpochMillis: Long? = null,
        expectedTenantId: String? = null,
        expectedDeviceId: String? = null,
        expectedProductId: String? = TenantQrRequestContract.PRODUCT_ID
    ): TenantQrProtocolResult<TenantQrRequestPayload> {
        if (wire.isEmpty()) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidEnvelope("Wire payload QR request kosong.")
            )
        }
        val wireBytes = wire.toByteArray(Charsets.UTF_8)
        if (wireBytes.size > TenantQrRequestContract.MAX_WIRE_BYTES) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.PayloadTooLarge(
                    actualBytes = wireBytes.size,
                    maxBytes = TenantQrRequestContract.MAX_WIRE_BYTES
                )
            )
        }
        if (!wire.startsWith(TenantQrRequestContract.ENVELOPE_PREFIX)) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidEnvelope(
                    "Prefix QR request harus ${TenantQrRequestContract.ENVELOPE_PREFIX}"
                )
            )
        }
        val encodedPayload = wire.substring(TenantQrRequestContract.ENVELOPE_PREFIX.length)
        if (encodedPayload.isEmpty()) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidBase64Url("Bagian payload Base64URL kosong.")
            )
        }
        if (encodedPayload.contains('=')) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidBase64Url("Base64URL payload tidak boleh memakai padding '='.")
            )
        }
        if (!BASE64URL_NO_PADDING_REGEX.matches(encodedPayload)) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidBase64Url("Base64URL payload mengandung karakter tidak valid.")
            )
        }

        val payloadBytes = try {
            Base64.getUrlDecoder().decode(encodedPayload)
        } catch (_: IllegalArgumentException) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidBase64Url("Base64URL payload gagal didekode.")
            )
        }

        val canonicalReencoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes)
        if (canonicalReencoded != encodedPayload) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidBase64Url("Encoding Base64URL tidak kanonik.")
            )
        }

        if (payloadBytes.size > TenantQrRequestContract.MAX_PAYLOAD_BYTES) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.PayloadTooLarge(
                    actualBytes = payloadBytes.size,
                    maxBytes = TenantQrRequestContract.MAX_PAYLOAD_BYTES
                )
            )
        }

        return decodePayloadBytes(
            payloadBytes = payloadBytes,
            nowEpochMillis = nowEpochMillis,
            expectedTenantId = expectedTenantId,
            expectedDeviceId = expectedDeviceId,
            expectedProductId = expectedProductId
        )
    }

    fun decodePayloadBytes(
        payloadBytes: ByteArray,
        nowEpochMillis: Long? = null,
        expectedTenantId: String? = null,
        expectedDeviceId: String? = null,
        expectedProductId: String? = TenantQrRequestContract.PRODUCT_ID
    ): TenantQrProtocolResult<TenantQrRequestPayload> {
        if (payloadBytes.isEmpty()) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.MalformedPayload("Payload byte kosong.")
            )
        }
        if (payloadBytes.size > TenantQrRequestContract.MAX_PAYLOAD_BYTES) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.PayloadTooLarge(
                    actualBytes = payloadBytes.size,
                    maxBytes = TenantQrRequestContract.MAX_PAYLOAD_BYTES
                )
            )
        }

        val parsed = LinkedHashMap<String, String>(TenantQrRequestContract.ORDERED_FIELD_NAMES.size)
        var offset = 0
        val expectedOrder = TenantQrRequestContract.ORDERED_FIELD_NAMES

        while (offset < payloadBytes.size) {
            val keyLenResult = readLengthPrefix(payloadBytes, offset, COLON_BYTE, "key")
            val (keyLen, keyStart) = when (keyLenResult) {
                is TenantQrProtocolResult.Success -> keyLenResult.value
                is TenantQrProtocolResult.Failure -> return keyLenResult
            }
            val keyEnd = safeAddLength(keyStart, keyLen, payloadBytes.size)
                ?: return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.MalformedPayload("Panjang key melebihi batas payload.")
                )
            val key = decodeStrictUtf8(payloadBytes, keyStart, keyLen)
                ?: return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.InvalidUtf8("Encoding UTF-8 tidak valid pada nama field.")
                )

            if (keyEnd >= payloadBytes.size || payloadBytes[keyEnd] != EQUALS_BYTE) {
                return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.MalformedPayload("Pemisah '=' tidak ditemukan setelah field '$key'.")
                )
            }

            val valLenResult = readLengthPrefix(payloadBytes, keyEnd + 1, COLON_BYTE, "value")
            val (valLen, valStart) = when (valLenResult) {
                is TenantQrProtocolResult.Success -> valLenResult.value
                is TenantQrProtocolResult.Failure -> return valLenResult
            }
            val valEnd = safeAddLength(valStart, valLen, payloadBytes.size)
                ?: return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.MalformedPayload("Panjang value melebihi batas payload untuk field '$key'.")
                )
            val value = decodeStrictUtf8(payloadBytes, valStart, valLen)
                ?: return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.InvalidUtf8("Encoding UTF-8 tidak valid pada nilai field '$key'.")
                )

            if (valEnd >= payloadBytes.size || payloadBytes[valEnd] != NEWLINE_BYTE) {
                return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.MalformedPayload("Terminator newline '\\n' tidak ditemukan setelah field '$key'.")
                )
            }

            if (parsed.containsKey(key)) {
                return TenantQrProtocolResult.Failure(TenantQrProtocolError.DuplicateField(key))
            }
            if (key !in expectedOrder) {
                return TenantQrProtocolResult.Failure(TenantQrProtocolError.UnexpectedField(key))
            }
            val expectedIndex = parsed.size
            val expectedKey = expectedOrder[expectedIndex]
            if (key != expectedKey) {
                // Distinguish missing earlier field vs out-of-order field cleanly:
                // If expectedKey is simply absent later, report WrongFieldOrder when both exist;
                // at parse time we report WrongFieldOrder so order violation is explicit.
                return TenantQrProtocolResult.Failure(
                    TenantQrProtocolError.WrongFieldOrder(
                        expectedField = expectedKey,
                        actualField = key
                    )
                )
            }

            parsed[key] = value
            offset = valEnd + 1
        }

        if (parsed.size < expectedOrder.size) {
            val missing = expectedOrder.first { !parsed.containsKey(it) }
            return TenantQrProtocolResult.Failure(TenantQrProtocolError.MissingField(missing))
        }

        val issuedAt = parseStrictLong(parsed.getValue("issued_at"))
            ?: return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidFieldValue("issued_at", "Harus berupa integer UTC epoch millis.")
            )
        val expiresAt = parseStrictLong(parsed.getValue("expires_at"))
            ?: return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidFieldValue("expires_at", "Harus berupa integer UTC epoch millis.")
            )
        val currentSequence = parseStrictLong(parsed.getValue("current_sequence"))
            ?: return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidFieldValue("current_sequence", "Harus berupa integer non-negatif.")
            )

        val payload = TenantQrRequestPayload(
            schemaVersion = parsed.getValue("schema_version"),
            requestId = parsed.getValue("request_id"),
            challengeId = parsed.getValue("challenge_id"),
            issuedAt = issuedAt,
            expiresAt = expiresAt,
            productId = parsed.getValue("product_id"),
            tenantId = parsed.getValue("tenant_id"),
            deviceId = parsed.getValue("device_id"),
            deviceFingerprint = parsed.getValue("device_fingerprint"),
            requestType = parsed.getValue("request_type"),
            currentSequence = currentSequence
        )

        validatePayload(
            payload = payload,
            nowEpochMillis = nowEpochMillis,
            expectedTenantId = expectedTenantId,
            expectedDeviceId = expectedDeviceId,
            expectedProductId = expectedProductId
        )?.let { return TenantQrProtocolResult.Failure(it) }

        return TenantQrProtocolResult.Success(payload)
    }

    fun validatePayload(
        payload: TenantQrRequestPayload,
        nowEpochMillis: Long? = null,
        expectedTenantId: String? = null,
        expectedDeviceId: String? = null,
        expectedProductId: String? = TenantQrRequestContract.PRODUCT_ID
    ): TenantQrProtocolError? {
        if (payload.schemaVersion != TenantQrRequestContract.SCHEMA_VERSION) {
            return TenantQrProtocolError.InvalidFieldValue(
                "schema_version",
                "Harus '${TenantQrRequestContract.SCHEMA_VERSION}'."
            )
        }
        if (!DeviceIdentityDeriver.isStrictUuid(payload.requestId)) {
            return TenantQrProtocolError.InvalidFieldValue(
                "request_id",
                "Harus berupa UUID yang valid."
            )
        }
        if (!isValidChallengeId(payload.challengeId)) {
            return TenantQrProtocolError.InvalidFieldValue(
                "challenge_id",
                "Harus berupa Base64URL tanpa padding dari tepat 32 byte."
            )
        }
        if (payload.issuedAt <= 0L) {
            return TenantQrProtocolError.InvalidFieldValue(
                "issued_at",
                "Harus lebih besar dari 0."
            )
        }
        if (payload.expiresAt <= payload.issuedAt) {
            return TenantQrProtocolError.InvalidFieldValue(
                "expires_at",
                "Harus lebih besar dari issued_at."
            )
        }
        val ttl = try {
            Math.subtractExact(payload.expiresAt, payload.issuedAt)
        } catch (_: ArithmeticException) {
            return TenantQrProtocolError.InvalidFieldValue(
                "expires_at",
                "Selisih expires_at - issued_at melebihi batas Long."
            )
        }
        if (ttl > TenantQrRequestContract.MAX_TTL_MILLIS) {
            return TenantQrProtocolError.InvalidFieldValue(
                "expires_at",
                "TTL maksimum adalah ${TenantQrRequestContract.MAX_TTL_MILLIS} ms."
            )
        }
        if (payload.productId != TenantQrRequestContract.PRODUCT_ID) {
            return TenantQrProtocolError.InvalidFieldValue(
                "product_id",
                "Harus '${TenantQrRequestContract.PRODUCT_ID}'."
            )
        }
        if (expectedProductId != null && payload.productId != expectedProductId) {
            return TenantQrProtocolError.BindingMismatch(
                field = "product_id",
                expected = expectedProductId,
                actual = payload.productId
            )
        }
        if (payload.tenantId.isBlank()) {
            return TenantQrProtocolError.InvalidFieldValue("tenant_id", "Tidak boleh kosong.")
        }
        if (expectedTenantId != null && payload.tenantId != expectedTenantId) {
            return TenantQrProtocolError.BindingMismatch(
                field = "tenant_id",
                expected = expectedTenantId,
                actual = payload.tenantId
            )
        }
        if (!DeviceIdentityDeriver.isValidFingerprint(payload.deviceFingerprint)) {
            return TenantQrProtocolError.InvalidFieldValue(
                "device_fingerprint",
                "Harus berupa 64 karakter heksadesimal huruf kecil SHA-256."
            )
        }
        val expectedDerivedDeviceId = DeviceIdentityDeriver.deriveDeviceId(payload.deviceFingerprint)
        if (payload.deviceId != expectedDerivedDeviceId) {
            return TenantQrProtocolError.InvalidFieldValue(
                "device_id",
                "Harus sama dengan '$expectedDerivedDeviceId'."
            )
        }
        if (expectedDeviceId != null && payload.deviceId != expectedDeviceId) {
            return TenantQrProtocolError.BindingMismatch(
                field = "device_id",
                expected = expectedDeviceId,
                actual = payload.deviceId
            )
        }
        if (payload.requestType != TenantQrRequestContract.REQUEST_TYPE_REGISTER_TENANT) {
            return TenantQrProtocolError.InvalidFieldValue(
                "request_type",
                "Harus '${TenantQrRequestContract.REQUEST_TYPE_REGISTER_TENANT}'."
            )
        }
        if (payload.currentSequence < 0L) {
            return TenantQrProtocolError.InvalidFieldValue(
                "current_sequence",
                "Harus >= 0."
            )
        }
        if (nowEpochMillis != null) {
            if (payload.issuedAt > nowEpochMillis + TenantQrRequestContract.MAX_FUTURE_CLOCK_SKEW_MILLIS) {
                return TenantQrProtocolError.FutureTimestamp(
                    issuedAt = payload.issuedAt,
                    nowEpochMillis = nowEpochMillis
                )
            }
            if (payload.expiresAt <= nowEpochMillis) {
                return TenantQrProtocolError.ExpiredRequest(
                    expiresAt = payload.expiresAt,
                    nowEpochMillis = nowEpochMillis
                )
            }
        }
        return null
    }

    fun isValidChallengeId(challengeId: String): Boolean {
        if (challengeId.isEmpty() || challengeId.contains('=')) return false
        if (!BASE64URL_NO_PADDING_REGEX.matches(challengeId)) return false
        val decoded = try {
            Base64.getUrlDecoder().decode(challengeId)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (decoded.size != TenantQrRequestContract.CHALLENGE_BYTE_LENGTH) return false
        return Base64.getUrlEncoder().withoutPadding().encodeToString(decoded) == challengeId
    }

    private fun readLengthPrefix(
        bytes: ByteArray,
        start: Int,
        terminator: Byte,
        label: String
    ): TenantQrProtocolResult<Pair<Int, Int>> {
        var idx = start
        while (idx < bytes.size && bytes[idx] != terminator) {
            idx++
        }
        if (idx == start || idx >= bytes.size) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.MalformedPayload("Prefix panjang $label tidak valid.")
            )
        }
        val lengthStr = decodeStrictUtf8(bytes, start, idx - start)
            ?: return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.InvalidUtf8("Encoding UTF-8 tidak valid pada panjang $label.")
            )
        if (!DECIMAL_NON_NEGATIVE_REGEX.matches(lengthStr)) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.MalformedPayload("Prefix panjang $label bukan angka desimal kanonik: '$lengthStr'.")
            )
        }
        val length = lengthStr.toIntOrNull()
            ?: return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.MalformedPayload("Prefix panjang $label melebihi batas Int.")
            )
        if (length > TenantQrRequestContract.MAX_PAYLOAD_BYTES) {
            return TenantQrProtocolResult.Failure(
                TenantQrProtocolError.PayloadTooLarge(
                    actualBytes = length,
                    maxBytes = TenantQrRequestContract.MAX_PAYLOAD_BYTES
                )
            )
        }
        return TenantQrProtocolResult.Success(length to (idx + 1))
    }

    private fun safeAddLength(start: Int, length: Int, totalSize: Int): Int? {
        if (length < 0 || start < 0 || start > totalSize) return null
        val remaining = totalSize - start
        if (length > remaining) return null
        return start + length
    }

    private fun decodeStrictUtf8(bytes: ByteArray, offset: Int, length: Int): String? {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, offset, length)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun parseStrictLong(value: String): Long? {
        if (!DECIMAL_NON_NEGATIVE_REGEX.matches(value)) return null
        return value.toLongOrNull()
    }
}

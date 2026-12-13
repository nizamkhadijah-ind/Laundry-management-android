package com.nizamkhadijah.laundrymanagement.domain.license

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.StringReader
import java.nio.charset.StandardCharsets
import org.erdtman.jcs.JsonCanonicalizer

/**
 * Narrow interface for RFC 8785 JSON Canonicalization Scheme (JCS).
 */
interface H2JcsCanonicalizer {
    fun canonicalize(rawJson: String): H2VerificationResult<ByteArray>
    fun canonicalizeToString(rawJson: String): H2VerificationResult<String>
}

/**
 * RFC 8785 JCS canonicalizer backed by `io.github.erdtman:java-json-canonicalization`
 * after a strict RFC 8259 / duplicate-key / depth / payload-size pre-validation pass.
 */
class Rfc8785JcsCanonicalizer(
    private val maxPayloadBytes: Int = H2LicenseContract.MAX_CLAIMS_PAYLOAD_BYTES,
    private val maxDepth: Int = H2LicenseContract.MAX_JSON_NESTING_DEPTH
) : H2JcsCanonicalizer {

    override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> {
        val precheck = validateStrictJsonStructure(rawJson)
        if (precheck is H2VerificationResult.Rejected) {
            return precheck
        }
        return try {
            val canonicalBytes = JsonCanonicalizer(rawJson).encodedUTF8
            H2VerificationResult.Verified(canonicalBytes)
        } catch (e: IOException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.CanonicalizationFailed(
                    "JCS canonicalization failed: ${e.message ?: "invalid JSON"}"
                )
            )
        } catch (e: IllegalArgumentException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.CanonicalizationFailed(
                    "JCS canonicalization rejected input: ${e.message ?: "invalid value"}"
                )
            )
        }
    }

    override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
        return when (val bytesResult = canonicalize(rawJson)) {
            is H2VerificationResult.Verified -> H2VerificationResult.Verified(
                String(bytesResult.value, StandardCharsets.UTF_8)
            )
            is H2VerificationResult.Rejected -> bytesResult
        }
    }

    private fun validateStrictJsonStructure(rawJson: String): H2VerificationResult<Unit> {
        if (rawJson.isBlank()) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.EmptyPayload("JSON payload must not be blank.")
            )
        }
        if (rawJson[0] == '\uFEFF') {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson("UTF-8 BOM is not permitted in strict JSON.")
            )
        }
        val utf8Bytes = rawJson.toByteArray(StandardCharsets.UTF_8)
        if (utf8Bytes.size > maxPayloadBytes) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.PayloadTooLarge(
                    "JSON payload (${utf8Bytes.size} bytes) exceeds limit of $maxPayloadBytes bytes."
                )
            )
        }

        return try {
            JsonReader(StringReader(rawJson)).use { reader ->
                reader.isLenient = false
                consumeStrictValue(reader, depth = 0)
                if (reader.peek() != JsonToken.END_DOCUMENT) {
                    return H2VerificationResult.Rejected(
                        H2VerificationFailure.TrailingContent("Trailing JSON tokens found after root value.")
                    )
                }
            }
            H2VerificationResult.Verified(Unit)
        } catch (e: DuplicateKeyException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.DuplicateJsonKey(
                    key = e.key,
                    reason = "Duplicate JSON object key '${e.key}' is prohibited."
                )
            )
        } catch (e: DepthExceededException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.NestingDepthExceeded(
                    "JSON nesting depth exceeds limit of $maxDepth."
                )
            )
        } catch (e: TrailingContentException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.TrailingContent(e.message ?: "Trailing content after JSON root.")
            )
        } catch (e: IOException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson("Malformed JSON: ${e.message ?: "syntax error"}")
            )
        } catch (e: IllegalStateException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson("Invalid JSON state: ${e.message ?: "state error"}")
            )
        }
    }

    private fun consumeStrictValue(reader: JsonReader, depth: Int) {
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                if (depth >= maxDepth) {
                    throw DepthExceededException()
                }
                reader.beginObject()
                val seenKeys = HashSet<String>()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    if (!seenKeys.add(key)) {
                        throw DuplicateKeyException(key)
                    }
                    consumeStrictValue(reader, depth + 1)
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                if (depth >= maxDepth) {
                    throw DepthExceededException()
                }
                reader.beginArray()
                while (reader.hasNext()) {
                    consumeStrictValue(reader, depth + 1)
                }
                reader.endArray()
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.NUMBER -> {
                val rawNumber = reader.nextString()
                if (!RFC8259_NUMBER_REGEX.matches(rawNumber)) {
                    throw IOException("Invalid RFC 8259 number literal '$rawNumber'")
                }
            }
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> reader.nextNull()
            else -> throw IOException("Unexpected JSON token: ${reader.peek()}")
        }
    }

    private class DuplicateKeyException(val key: String) : RuntimeException()
    private class DepthExceededException : RuntimeException()
    private class TrailingContentException(message: String) : RuntimeException(message)

    companion object {
        private val RFC8259_NUMBER_REGEX =
            Regex("^-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?$")
    }
}

/**
 * Deterministically reconstructs versioned H2 claims JSON from typed fields / persisted H2 columns
 * and canonicalizes the result via RFC 8785 JCS.
 */
object H2ClaimsCanonicalEncoder {

    fun encodeClaimsToJson(
        schemaVersion: Int,
        businessId: String,
        centralLicenseId: String,
        licenseStatus: String,
        packageCode: String?,
        licenseVersion: Long,
        issuedAt: Long,
        validUntil: Long?,
        lastValidatedAt: Long,
        canonicalSnapshotObjectJson: String
    ): String {
        val sb = StringBuilder(256)
        sb.append('{')
        sb.append("\"schema_version\":").append(schemaVersion)
        sb.append(",\"business_id\":").append(escapeJsonString(businessId))
        sb.append(",\"central_license_id\":").append(escapeJsonString(centralLicenseId))
        sb.append(",\"license_status\":").append(escapeJsonString(licenseStatus))
        sb.append(",\"package_code\":").append(
            if (packageCode == null) "null" else escapeJsonString(packageCode)
        )
        sb.append(",\"license_version\":").append(licenseVersion)
        sb.append(",\"issued_at\":").append(issuedAt)
        sb.append(",\"valid_until\":").append(validUntil?.toString() ?: "null")
        sb.append(",\"last_validated_at\":").append(lastValidatedAt)
        sb.append(",\"feature_entitlements_snapshot\":").append(canonicalSnapshotObjectJson)
        sb.append('}')
        return sb.toString()
    }

    fun encodeSnapshotToJson(
        schemaVersion: Int?,
        orderCreateEnabled: Boolean,
        orderCreateMode: String
    ): String {
        val sb = StringBuilder(128)
        sb.append('{')
        if (schemaVersion != null) {
            sb.append("\"schema_version\":").append(schemaVersion).append(',')
        }
        sb.append("\"order_create\":{")
        sb.append("\"enabled\":").append(orderCreateEnabled)
        sb.append(",\"mode\":").append(escapeJsonString(orderCreateMode))
        sb.append("}}")
        return sb.toString()
    }

    fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

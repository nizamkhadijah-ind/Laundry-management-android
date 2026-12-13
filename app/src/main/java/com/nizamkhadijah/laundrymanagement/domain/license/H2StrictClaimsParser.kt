package com.nizamkhadijah.laundrymanagement.domain.license

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.StringReader
import java.nio.charset.StandardCharsets

/**
 * Narrow interface for strict H2 claims and entitlement snapshot parsing (DEC-140).
 */
interface H2StrictClaimsParser {
    fun parseClaims(rawClaimsJson: String): H2VerificationResult<H2LicenseClaims>
    fun parseEntitlementSnapshot(rawSnapshotJson: String): H2VerificationResult<H2FeatureEntitlementsSnapshot>
}

/**
 * Strict RFC 8259 / I-JSON parser for H2 versioned claims (schema v1) and entitlement snapshots.
 *
 * Rejects:
 * - Blank payloads and UTF-8 BOM
 * - Payloads exceeding configured byte limits
 * - Nesting depth exceeding configured depth limit
 * - Malformed JSON, lenient syntax (comments, trailing commas, unquoted keys, single quotes)
 * - Duplicate object keys at any nesting level
 * - Non-object roots
 * - Trailing tokens/garbage after root object
 * - Missing required fields, unknown fields, wrong JSON types, non-integer numbers on integer fields
 * - Unsupported schema versions
 * - Disabled or unknown `order_create` entitlements or prohibited M3 features (`POINT`, `EXCHANGE`, `REWARD`)
 */
class StrictJsonH2ClaimsParser(
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val maxClaimsPayloadBytes: Int = H2LicenseContract.MAX_CLAIMS_PAYLOAD_BYTES,
    private val maxSnapshotPayloadBytes: Int = H2LicenseContract.MAX_SNAPSHOT_PAYLOAD_BYTES,
    private val maxDepth: Int = H2LicenseContract.MAX_JSON_NESTING_DEPTH
) : H2StrictClaimsParser {

    override fun parseClaims(rawClaimsJson: String): H2VerificationResult<H2LicenseClaims> {
        val precheck = precheckRawJson(rawClaimsJson, maxClaimsPayloadBytes)
        if (precheck is H2VerificationResult.Rejected) {
            return precheck
        }

        return try {
            JsonReader(StringReader(rawClaimsJson)).use { reader ->
                reader.isLenient = false
                if (!peekRootIsObjectOrThrowNonObjectRoot(reader, rawClaimsJson, "H2 claims root must be a JSON object.")) {
                    return H2VerificationResult.Rejected(
                        H2VerificationFailure.NonObjectRoot("H2 claims root must be a JSON object.")
                    )
                }

                val parsed = parseClaimsObject(reader, depth = 0)
                if (reader.peek() != JsonToken.END_DOCUMENT) {
                    return H2VerificationResult.Rejected(
                        H2VerificationFailure.TrailingContent("Trailing tokens found after H2 claims root object.")
                    )
                }
                parsed
            }
        } catch (e: ParseRejectionException) {
            H2VerificationResult.Rejected(e.failure)
        } catch (e: IOException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson("Malformed JSON in H2 claims: ${e.message ?: "syntax error"}")
            )
        } catch (e: IllegalStateException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson("Invalid JSON state in H2 claims: ${e.message ?: "state error"}")
            )
        }
    }

    override fun parseEntitlementSnapshot(rawSnapshotJson: String): H2VerificationResult<H2FeatureEntitlementsSnapshot> {
        val precheck = precheckRawJson(rawSnapshotJson, maxSnapshotPayloadBytes)
        if (precheck is H2VerificationResult.Rejected) {
            return precheck
        }

        return try {
            JsonReader(StringReader(rawSnapshotJson)).use { reader ->
                reader.isLenient = false
                if (!peekRootIsObjectOrThrowNonObjectRoot(
                        reader,
                        rawSnapshotJson,
                        "feature_entitlements_snapshot root must be a JSON object."
                    )
                ) {
                    return H2VerificationResult.Rejected(
                        H2VerificationFailure.NonObjectRoot(
                            "feature_entitlements_snapshot root must be a JSON object."
                        )
                    )
                }
                val parsed = parseSnapshotObject(reader, depth = 0)
                if (reader.peek() != JsonToken.END_DOCUMENT) {
                    return H2VerificationResult.Rejected(
                        H2VerificationFailure.TrailingContent(
                            "Trailing tokens found after feature_entitlements_snapshot object."
                        )
                    )
                }
                parsed
            }
        } catch (e: ParseRejectionException) {
            H2VerificationResult.Rejected(e.failure)
        } catch (e: IOException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson(
                    "Malformed JSON in feature_entitlements_snapshot: ${e.message ?: "syntax error"}"
                )
            )
        } catch (e: IllegalStateException) {
            H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson(
                    "Invalid JSON state in feature_entitlements_snapshot: ${e.message ?: "state error"}"
                )
            )
        }
    }

    /**
     * `android.util.JsonReader(isLenient = false)` enforces RFC 4627 and throws
     * `MalformedJsonException` on top-level JSON scalars (`"hello"`, `123`, `true`, `null`).
     * This helper preserves RFC 8259 distinction between valid non-object JSON roots
     * ([H2VerificationFailure.NonObjectRoot]) and genuinely malformed JSON ([H2VerificationFailure.MalformedJson]).
     */
    private fun peekRootIsObjectOrThrowNonObjectRoot(
        reader: JsonReader,
        rawJson: String,
        nonObjectMessage: String
    ): Boolean {
        return try {
            reader.peek() == JsonToken.BEGIN_OBJECT
        } catch (e: IOException) {
            if (isSingleStrictJsonScalar(rawJson)) {
                throw ParseRejectionException(H2VerificationFailure.NonObjectRoot(nonObjectMessage))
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
                    JsonToken.STRING, JsonToken.NUMBER -> {
                        probe.nextString()
                    }
                    JsonToken.BOOLEAN -> {
                        probe.nextBoolean()
                    }
                    JsonToken.NULL -> {
                        probe.nextNull()
                    }
                    else -> return false
                }
                if (probe.peek() != JsonToken.END_ARRAY) {
                    return false
                }
                probe.endArray()
                probe.peek() == JsonToken.END_DOCUMENT
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun precheckRawJson(rawJson: String, maxBytes: Int): H2VerificationResult<Unit> {
        if (rawJson.isBlank()) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.EmptyPayload("JSON payload must not be empty or blank.")
            )
        }
        if (rawJson[0] == '\uFEFF') {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.MalformedJson("UTF-8 BOM is not permitted in strict JSON.")
            )
        }
        val size = rawJson.toByteArray(StandardCharsets.UTF_8).size
        if (size > maxBytes) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.PayloadTooLarge(
                    "JSON payload ($size bytes) exceeds maximum allowed $maxBytes bytes."
                )
            )
        }
        return H2VerificationResult.Verified(Unit)
    }

    private fun parseClaimsObject(reader: JsonReader, depth: Int): H2VerificationResult<H2LicenseClaims> {
        checkDepth(depth)
        reader.beginObject()

        val seenKeys = HashSet<String>()
        var schemaVersion: Int? = null
        var businessId: String? = null
        var centralLicenseId: String? = null
        var licenseStatus: H2LicenseStatus? = null
        var hasPackageCode = false
        var packageCode: String? = null
        var licenseVersion: Long? = null
        var issuedAt: Long? = null
        var hasValidUntil = false
        var validUntil: Long? = null
        var lastValidatedAt: Long? = null
        var snapshot: H2FeatureEntitlementsSnapshot? = null

        while (reader.hasNext()) {
            val key = reader.nextName()
            if (!seenKeys.add(key)) {
                throw ParseRejectionException(
                    H2VerificationFailure.DuplicateJsonKey(
                        key = key,
                        reason = "Duplicate object key '$key' in H2 claims."
                    )
                )
            }
            when (key) {
                "schema_version" -> {
                    val value = readStrictLong(reader, field = "schema_version", allowNegative = true)
                    if (value != H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1.toLong()) {
                        throw ParseRejectionException(
                            H2VerificationFailure.UnsupportedSchemaVersion(
                                schemaVersion = value,
                                reason = "Unsupported H2 claims schema_version=$value."
                            )
                        )
                    }
                    schemaVersion = value.toInt()
                }
                "business_id" -> {
                    businessId = readNonBlankString(reader, field = "business_id")
                }
                "central_license_id" -> {
                    centralLicenseId = readNonBlankString(reader, field = "central_license_id")
                }
                "license_status" -> {
                    val statusRaw = readNonBlankString(reader, field = "license_status")
                    licenseStatus = H2LicenseStatus.fromWireValueOrNull(statusRaw)
                        ?: throw ParseRejectionException(
                            H2VerificationFailure.InvalidFieldValue(
                                field = "license_status",
                                reason = "Unknown license_status '$statusRaw'."
                            )
                        )
                }
                "package_code" -> {
                    hasPackageCode = true
                    packageCode = readNullableNonBlankString(reader, field = "package_code")
                }
                "license_version" -> {
                    val v = readStrictLong(reader, field = "license_version", allowNegative = true)
                    if (v <= 0L) {
                        throw ParseRejectionException(
                            H2VerificationFailure.InvalidLicenseVersion(
                                "license_version must be positive, got $v."
                            )
                        )
                    }
                    licenseVersion = v
                }
                "issued_at" -> {
                    val ts = readStrictLong(reader, field = "issued_at", allowNegative = true)
                    if (ts < 0L) {
                        throw ParseRejectionException(
                            H2VerificationFailure.InvalidTimestampInvariant(
                                "issued_at must be >= 0, got $ts."
                            )
                        )
                    }
                    issuedAt = ts
                }
                "valid_until" -> {
                    hasValidUntil = true
                    validUntil = if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                        null
                    } else {
                        val ts = readStrictLong(reader, field = "valid_until", allowNegative = true)
                        if (ts < 0L) {
                            throw ParseRejectionException(
                                H2VerificationFailure.InvalidTimestampInvariant(
                                    "valid_until must be >= 0 when present, got $ts."
                                )
                            )
                        }
                        ts
                    }
                }
                "last_validated_at" -> {
                    val ts = readStrictLong(reader, field = "last_validated_at", allowNegative = true)
                    if (ts < 0L) {
                        throw ParseRejectionException(
                            H2VerificationFailure.InvalidTimestampInvariant(
                                "last_validated_at must be >= 0, got $ts."
                            )
                        )
                    }
                    lastValidatedAt = ts
                }
                "feature_entitlements_snapshot" -> {
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        throw ParseRejectionException(
                            H2VerificationFailure.InvalidFieldType(
                                field = "feature_entitlements_snapshot",
                                reason = "feature_entitlements_snapshot must be a JSON object."
                            )
                        )
                    }
                    snapshot = when (val result = parseSnapshotObject(reader, depth = depth + 1)) {
                        is H2VerificationResult.Verified -> result.value
                        is H2VerificationResult.Rejected -> throw ParseRejectionException(result.failure)
                    }
                }
                else -> {
                    throw ParseRejectionException(
                        H2VerificationFailure.UnknownField(
                            field = key,
                            reason = "Unknown field '$key' is not allowed in H2 claims."
                        )
                    )
                }
            }
        }
        reader.endObject()

        val resolvedSchemaVersion = schemaVersion ?: return missingField("schema_version")
        val resolvedBusinessId = businessId ?: return missingField("business_id")
        val resolvedCentralLicenseId = centralLicenseId ?: return missingField("central_license_id")
        val resolvedLicenseStatus = licenseStatus ?: return missingField("license_status")
        if (!hasPackageCode) return missingField("package_code")
        val resolvedLicenseVersion = licenseVersion ?: return missingField("license_version")
        val resolvedIssuedAt = issuedAt ?: return missingField("issued_at")
        if (!hasValidUntil) return missingField("valid_until")
        val resolvedLastValidatedAt = lastValidatedAt ?: return missingField("last_validated_at")
        val resolvedSnapshot = snapshot ?: return missingField("feature_entitlements_snapshot")

        if (validUntil != null && validUntil <= resolvedIssuedAt) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidTimestampInvariant(
                    "valid_until ($validUntil) must be strictly greater than issued_at ($resolvedIssuedAt)."
                )
            )
        }
        if (resolvedLastValidatedAt < resolvedIssuedAt) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidTimestampInvariant(
                    "last_validated_at ($resolvedLastValidatedAt) cannot precede issued_at ($resolvedIssuedAt)."
                )
            )
        }

        return H2VerificationResult.Verified(
            H2LicenseClaims(
                schemaVersion = resolvedSchemaVersion,
                businessId = resolvedBusinessId,
                centralLicenseId = resolvedCentralLicenseId,
                licenseStatus = resolvedLicenseStatus,
                packageCode = packageCode,
                licenseVersion = resolvedLicenseVersion,
                issuedAt = resolvedIssuedAt,
                validUntil = validUntil,
                lastValidatedAt = resolvedLastValidatedAt,
                featureEntitlementsSnapshot = resolvedSnapshot
            )
        )
    }

    private fun parseSnapshotObject(
        reader: JsonReader,
        depth: Int
    ): H2VerificationResult<H2FeatureEntitlementsSnapshot> {
        checkDepth(depth)
        reader.beginObject()

        val seenKeys = HashSet<String>()
        var snapshotSchemaVersion: Int? = null
        var orderCreate: H2OrderCreateEntitlement? = null

        while (reader.hasNext()) {
            val key = reader.nextName()
            if (!seenKeys.add(key)) {
                throw ParseRejectionException(
                    H2VerificationFailure.DuplicateJsonKey(
                        key = key,
                        reason = "Duplicate object key '$key' in feature_entitlements_snapshot."
                    )
                )
            }
            when (key) {
                "schema_version" -> {
                    val v = readStrictLong(reader, field = "feature_entitlements_snapshot.schema_version", allowNegative = true)
                    if (v != H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1.toLong()) {
                        throw ParseRejectionException(
                            H2VerificationFailure.UnsupportedSchemaVersion(
                                schemaVersion = v,
                                reason = "Unsupported feature_entitlements_snapshot schema_version=$v."
                            )
                        )
                    }
                    snapshotSchemaVersion = v.toInt()
                }
                "order_create" -> {
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        throw ParseRejectionException(
                            H2VerificationFailure.InvalidFieldType(
                                field = "feature_entitlements_snapshot.order_create",
                                reason = "order_create must be a JSON object."
                            )
                        )
                    }
                    orderCreate = parseOrderCreateObject(reader, depth = depth + 1)
                }
                else -> {
                    if (PROHIBITED_FEATURES.contains(key.uppercase())) {
                        throw ParseRejectionException(
                            H2VerificationFailure.ProhibitedFeatureEnabled(
                                feature = key,
                                reason = "Feature '$key' is prohibited in M3 entitlement snapshot."
                            )
                        )
                    }
                    throw ParseRejectionException(
                        H2VerificationFailure.UnknownField(
                            field = "feature_entitlements_snapshot.$key",
                            reason = "Unknown field '$key' in feature_entitlements_snapshot."
                        )
                    )
                }
            }
        }
        reader.endObject()

        val resolvedOrderCreate = orderCreate
            ?: return missingField("feature_entitlements_snapshot.order_create")

        val rawSnapshotEncoded = H2ClaimsCanonicalEncoder.encodeSnapshotToJson(
            schemaVersion = snapshotSchemaVersion,
            orderCreateEnabled = resolvedOrderCreate.enabled,
            orderCreateMode = resolvedOrderCreate.mode.name
        )
        val canonicalSnapshot = when (val jcs = jcsCanonicalizer.canonicalizeToString(rawSnapshotEncoded)) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected -> return jcs
        }

        return H2VerificationResult.Verified(
            H2FeatureEntitlementsSnapshot(
                schemaVersion = snapshotSchemaVersion,
                orderCreate = resolvedOrderCreate,
                canonicalJson = canonicalSnapshot
            )
        )
    }

    private fun parseOrderCreateObject(reader: JsonReader, depth: Int): H2OrderCreateEntitlement {
        checkDepth(depth)
        reader.beginObject()

        val seenKeys = HashSet<String>()
        var enabled: Boolean? = null
        var mode: H2OrderCreateMode? = null

        while (reader.hasNext()) {
            val key = reader.nextName()
            if (!seenKeys.add(key)) {
                throw ParseRejectionException(
                    H2VerificationFailure.DuplicateJsonKey(
                        key = key,
                        reason = "Duplicate object key '$key' in order_create."
                    )
                )
            }
            when (key) {
                "enabled" -> {
                    if (reader.peek() != JsonToken.BOOLEAN) {
                        throw ParseRejectionException(
                            H2VerificationFailure.InvalidFieldType(
                                field = "order_create.enabled",
                                reason = "order_create.enabled must be a boolean."
                            )
                        )
                    }
                    enabled = reader.nextBoolean()
                }
                "mode" -> {
                    val modeRaw = readNonBlankString(reader, field = "order_create.mode")
                    if (PROHIBITED_FEATURES.contains(modeRaw.uppercase())) {
                        throw ParseRejectionException(
                            H2VerificationFailure.ProhibitedFeatureEnabled(
                                feature = modeRaw,
                                reason = "order_create.mode='$modeRaw' is prohibited in M3."
                            )
                        )
                    }
                    mode = H2OrderCreateMode.fromWireValueOrNull(modeRaw)
                        ?: throw ParseRejectionException(
                            H2VerificationFailure.UnknownOrderCreateMode(
                                mode = modeRaw,
                                reason = "Unknown order_create.mode '$modeRaw'."
                            )
                        )
                }
                else -> {
                    throw ParseRejectionException(
                        H2VerificationFailure.UnknownField(
                            field = "order_create.$key",
                            reason = "Unknown field '$key' in order_create."
                        )
                    )
                }
            }
        }
        reader.endObject()

        val resolvedEnabled = enabled ?: throw ParseRejectionException(
            H2VerificationFailure.MissingRequiredField(
                field = "order_create.enabled",
                reason = "Missing required field 'order_create.enabled'."
            )
        )
        val resolvedMode = mode ?: throw ParseRejectionException(
            H2VerificationFailure.MissingRequiredField(
                field = "order_create.mode",
                reason = "Missing required field 'order_create.mode'."
            )
        )
        return H2OrderCreateEntitlement(enabled = resolvedEnabled, mode = resolvedMode)
    }

    private fun readNonBlankString(reader: JsonReader, field: String): String {
        if (reader.peek() != JsonToken.STRING) {
            throw ParseRejectionException(
                H2VerificationFailure.InvalidFieldType(
                    field = field,
                    reason = "Field '$field' must be a non-blank string."
                )
            )
        }
        val value = reader.nextString()
        if (value.isBlank()) {
            throw ParseRejectionException(
                H2VerificationFailure.InvalidFieldValue(
                    field = field,
                    reason = "Field '$field' must not be blank."
                )
            )
        }
        return value
    }

    private fun readNullableNonBlankString(reader: JsonReader, field: String): String? {
        return if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            null
        } else {
            readNonBlankString(reader, field)
        }
    }

    private fun readStrictLong(reader: JsonReader, field: String, allowNegative: Boolean): Long {
        if (reader.peek() != JsonToken.NUMBER) {
            throw ParseRejectionException(
                H2VerificationFailure.InvalidFieldType(
                    field = field,
                    reason = "Field '$field' must be a JSON integer."
                )
            )
        }
        val raw = reader.nextString()
        val regex = if (allowNegative) STRICT_INTEGER_REGEX else STRICT_NON_NEGATIVE_INTEGER_REGEX
        if (!regex.matches(raw)) {
            throw ParseRejectionException(
                H2VerificationFailure.InvalidFieldType(
                    field = field,
                    reason = "Field '$field' must be a canonical integer without decimals or exponent, got '$raw'."
                )
            )
        }
        val parsed = raw.toLongOrNull() ?: throw ParseRejectionException(
            H2VerificationFailure.InvalidFieldValue(
                field = field,
                reason = "Field '$field' integer '$raw' overflows 64-bit integer."
            )
        )
        if (parsed > H2LicenseContract.MAX_SAFE_JCS_INTEGER || parsed < -H2LicenseContract.MAX_SAFE_JCS_INTEGER) {
            throw ParseRejectionException(
                H2VerificationFailure.InvalidFieldValue(
                    field = field,
                    reason = "Field '$field' integer '$raw' exceeds IEEE 754 safe JCS integer range."
                )
            )
        }
        return parsed
    }

    private fun checkDepth(depth: Int) {
        if (depth >= maxDepth) {
            throw ParseRejectionException(
                H2VerificationFailure.NestingDepthExceeded(
                    "JSON nesting depth exceeds maximum allowed $maxDepth."
                )
            )
        }
    }

    private fun missingField(field: String): H2VerificationResult.Rejected =
        H2VerificationResult.Rejected(
            H2VerificationFailure.MissingRequiredField(
                field = field,
                reason = "Missing required field '$field'."
            )
        )

    private class ParseRejectionException(val failure: H2VerificationFailure) : RuntimeException(failure.reason)

    companion object {
        private val STRICT_INTEGER_REGEX = Regex("^-?(?:0|[1-9]\\d*)$")
        private val STRICT_NON_NEGATIVE_INTEGER_REGEX = Regex("^(?:0|[1-9]\\d*)$")
        private val PROHIBITED_FEATURES = setOf("POINT", "EXCHANGE", "REWARD")
    }
}

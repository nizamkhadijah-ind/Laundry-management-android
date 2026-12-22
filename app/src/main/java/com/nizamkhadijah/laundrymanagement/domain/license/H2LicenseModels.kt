package com.nizamkhadijah.laundrymanagement.domain.license

/**
 * Normative constants and domain models for H2 `license_cache` verification (DEC-140, H-L02).
 */
object H2LicenseContract {
    const val CLAIMS_SCHEMA_VERSION_V1: Int = 1
    const val SIGNATURE_ALGORITHM_ECDSA_P256_SHA256: String = "ECDSA_P256_SHA256"
    const val OFFLINE_VALIDATION_WINDOW_DAYS: Long = 30L
    const val OFFLINE_VALIDATION_WINDOW_MILLIS: Long =
        OFFLINE_VALIDATION_WINDOW_DAYS * 24L * 60L * 60L * 1000L

    /** Maximum IEEE 754 exact safe integer (2^53 - 1) for lossless RFC 8785 JCS representation. */
    const val MAX_SAFE_JCS_INTEGER: Long = 9_007_199_254_740_991L

    const val MAX_CLAIMS_PAYLOAD_BYTES: Int = 64 * 1024
    const val MAX_SNAPSHOT_PAYLOAD_BYTES: Int = 16 * 1024
    const val MAX_SIGNATURE_BASE64_LENGTH: Int = 1024
    const val MAX_JSON_NESTING_DEPTH: Int = 32
}

enum class H2LicenseStatus {
    ACTIVE,
    EXPIRED,
    SUSPENDED,
    REVOKED;

    companion object {
        fun fromWireValueOrNull(value: String): H2LicenseStatus? =
            entries.firstOrNull { it.name == value }
    }
}

enum class H2OrderCreateMode {
    UNLIMITED,
    PARTNER_CREDIT;

    companion object {
        fun fromWireValueOrNull(value: String): H2OrderCreateMode? =
            entries.firstOrNull { it.name == value }
    }
}

data class H2OrderCreateEntitlement(
    val enabled: Boolean,
    val mode: H2OrderCreateMode
)

/**
 * Parsed `feature_entitlements_snapshot` (H-L02 JSON schema v1).
 *
 * Contract note (H-L02 / DEC-140 reconciliation): H-L02 specifies that
 * `feature_entitlements_snapshot` uses JSON schema v1 and requires `order_create.enabled` (boolean)
 * and `order_create.mode` (`UNLIMITED` or `PARTNER_CREDIT`), without explicitly mandating an
 * internal `"schema_version"` JSON field inside the snapshot object. Therefore [schemaVersion] is
 * preserved as optional (`null` when omitted, or `1` when explicitly present) to remain backward
 * compatible with both forms and preserve exact JCS canonical equivalence until a server contract
 * decision freezes the internal field.
 */
data class H2FeatureEntitlementsSnapshot(
    val schemaVersion: Int?,
    val orderCreate: H2OrderCreateEntitlement,
    val canonicalJson: String
)

data class H2LicenseClaims(
    val schemaVersion: Int,
    val businessId: String,
    val centralLicenseId: String,
    val licenseStatus: H2LicenseStatus,
    val packageCode: String?,
    val licenseVersion: Long,
    val issuedAt: Long,
    val validUntil: Long?,
    val lastValidatedAt: Long,
    val featureEntitlementsSnapshot: H2FeatureEntitlementsSnapshot
)

data class H2ExpectedRowValues(
    val businessId: String,
    val centralLicenseId: String,
    val licenseStatus: String,
    val packageCode: String?,
    val licenseVersion: Long,
    val issuedAt: Long,
    val validUntil: Long?,
    val lastValidatedAt: Long,
    val featureEntitlementsSnapshotJson: String
)

data class H2ClaimsBindingExpectation(
    val businessId: String,
    val centralLicenseId: String? = null,
    val expectedRow: H2ExpectedRowValues? = null
)

data class H2BusinessEligibilityExpectation(
    val businessId: String,
    val expectedCentralBusinessId: String?
)

data class H2LicenseWriteRequest(
    val businessId: String,
    val centralLicenseId: String? = null,
    val rawClaimsJson: String,
    val signaturePayload: String,
    val signatureAlgorithm: String,
    val signingKeyId: String,
    val expectedRow: H2ExpectedRowValues? = null,
    val rowIdForInsert: String? = null,
    val businessEligibilityExpectation: H2BusinessEligibilityExpectation? = null
)

data class VerifiedOrderEntitlement(
    val businessId: String,
    val centralLicenseId: String,
    val licenseVersion: Long,
    val packageCode: String?,
    val orderCreateMode: H2OrderCreateMode,
    val lastValidatedAt: Long,
    val validUntil: Long?,
    val effectiveOfflineExpiresAt: Long
)

sealed interface H2VerificationFailure {
    val reason: String

    // Parsing & strict JSON
    data class EmptyPayload(override val reason: String) : H2VerificationFailure
    data class PayloadTooLarge(override val reason: String) : H2VerificationFailure
    data class NestingDepthExceeded(override val reason: String) : H2VerificationFailure
    data class MalformedJson(override val reason: String) : H2VerificationFailure
    data class DuplicateJsonKey(val key: String, override val reason: String) : H2VerificationFailure
    data class NonObjectRoot(override val reason: String) : H2VerificationFailure
    data class TrailingContent(override val reason: String) : H2VerificationFailure
    data class InvalidFieldType(val field: String, override val reason: String) : H2VerificationFailure
    data class MissingRequiredField(val field: String, override val reason: String) : H2VerificationFailure
    data class UnknownField(val field: String, override val reason: String) : H2VerificationFailure
    data class UnsupportedSchemaVersion(val schemaVersion: Long, override val reason: String) : H2VerificationFailure
    data class InvalidFieldValue(val field: String, override val reason: String) : H2VerificationFailure

    // JCS canonicalization
    data class CanonicalizationFailed(override val reason: String) : H2VerificationFailure

    // Cryptographic signature & key registry
    data class UnsupportedSignatureAlgorithm(val algorithm: String, override val reason: String) : H2VerificationFailure
    data class UnknownSigningKey(val signingKeyId: String, override val reason: String) : H2VerificationFailure
    data class MalformedBase64Signature(override val reason: String) : H2VerificationFailure
    data class MalformedDerSignature(override val reason: String) : H2VerificationFailure
    data class InvalidSignature(override val reason: String) : H2VerificationFailure

    // Claims binding & entitlement semantics
    data class BusinessIdMismatch(override val reason: String) : H2VerificationFailure
    data class CentralLicenseIdMismatch(override val reason: String) : H2VerificationFailure
    data class LicenseStatusMismatch(override val reason: String) : H2VerificationFailure
    data class LicenseStatusNotActive(val status: H2LicenseStatus, override val reason: String) : H2VerificationFailure
    data class PackageCodeMismatch(override val reason: String) : H2VerificationFailure
    data class LicenseVersionMismatch(override val reason: String) : H2VerificationFailure
    data class InvalidLicenseVersion(override val reason: String) : H2VerificationFailure
    data class IssuedAtMismatch(override val reason: String) : H2VerificationFailure
    data class ValidUntilMismatch(override val reason: String) : H2VerificationFailure
    data class LastValidatedAtMismatch(override val reason: String) : H2VerificationFailure
    data class SnapshotMismatch(override val reason: String) : H2VerificationFailure
    data class OrderCreateDisabled(override val reason: String) : H2VerificationFailure
    data class UnknownOrderCreateMode(val mode: String, override val reason: String) : H2VerificationFailure
    data class ProhibitedFeatureEnabled(val feature: String, override val reason: String) : H2VerificationFailure

    // Monotonic version & persistence
    data class LicenseCacheMissing(override val reason: String) : H2VerificationFailure
    data class AmbiguousLicenseIdentity(
        val businessId: String,
        val identityCount: Int,
        override val reason: String =
            "Multiple cached license identities ($identityCount) exist for business '$businessId'; explicit central_license_id is required."
    ) : H2VerificationFailure

    data class VersionRollback(
        val incomingVersion: Long,
        val storedVersion: Long,
        override val reason: String = "Version rollback rejected: incoming=$incomingVersion < stored=$storedVersion"
    ) : H2VerificationFailure

    data class SameVersionPayloadMutation(
        val version: Long,
        override val reason: String = "Same-version ($version) refresh cannot mutate license status, identity, or entitlements"
    ) : H2VerificationFailure

    data class ValidationTimestampRollback(
        val incomingLastValidatedAt: Long,
        val storedLastValidatedAt: Long,
        override val reason: String = "Same-version last_validated_at rollback rejected: incoming=$incomingLastValidatedAt < stored=$storedLastValidatedAt"
    ) : H2VerificationFailure

    data class BusinessNotEligible(override val reason: String) : H2VerificationFailure

    data class PersistenceRejected(override val reason: String) : H2VerificationFailure

    // Offline validity & clock
    data class InvalidTimestampInvariant(override val reason: String) : H2VerificationFailure
    data class ClockRollbackDetected(override val reason: String) : H2VerificationFailure
    data class LicenseExpiredValidUntil(
        val validUntil: Long,
        val nowUtcMillis: Long,
        override val reason: String = "License expired at valid_until=$validUntil (now=$nowUtcMillis)"
    ) : H2VerificationFailure

    data class OfflineValidationWindowExpired(
        val offlineDeadlineMillis: Long,
        val nowUtcMillis: Long,
        override val reason: String = "Offline 30-day validation window expired at $offlineDeadlineMillis (now=$nowUtcMillis)"
    ) : H2VerificationFailure
}

sealed interface H2VerificationResult<out T> {
    data class Verified<out T>(val value: T) : H2VerificationResult<T>
    data class Rejected(val failure: H2VerificationFailure) : H2VerificationResult<Nothing>
}

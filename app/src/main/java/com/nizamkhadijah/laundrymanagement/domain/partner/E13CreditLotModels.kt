package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseContract

/**
 * Normative constants for E13 `partner_credit_lots` grant verification and lot eligibility (DEC-143).
 */
object E13CreditLotContract {
    const val GRANT_SCHEMA_VERSION_V1: Int = 1
    const val PURPOSE_E13_CREDIT_GRANT_V1: String = "E13_PARTNER_CREDIT_GRANT_V1"
    const val SIGNATURE_ALGORITHM_ECDSA_P256_SHA256: String =
        H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256

    const val CREDIT_VALIDITY_CALENDAR_MONTHS: Long = 12L

    /** Maximum IEEE 754 exact safe integer (2^53 - 1) for lossless RFC 8785 JCS representation. */
    const val MAX_SAFE_JCS_INTEGER: Long = H2LicenseContract.MAX_SAFE_JCS_INTEGER
    const val MAX_GRANT_PAYLOAD_BYTES: Int = H2LicenseContract.MAX_CLAIMS_PAYLOAD_BYTES
    const val MAX_JSON_NESTING_DEPTH: Int = H2LicenseContract.MAX_JSON_NESTING_DEPTH
}

/**
 * Physical and normative statuses for E13 `partner_credit_lots` (DEC-143, DDL triggers).
 *
 * Intentionally excludes uncontracted states such as `REVOKED`, `SUSPENDED`, or `RESTORED`.
 */
enum class PartnerCreditLotStatus {
    ACTIVE,
    EXPIRED,
    DEPLETED;

    companion object {
        fun fromWireValueOrNull(value: String): PartnerCreditLotStatus? =
            entries.firstOrNull { it.name == value }
    }
}

/**
 * Domain model for an immutable E13 credit lot (`partner_credit_lots`).
 *
 * Whole credit units are strictly integer (`Long`); floating-point balances are prohibited.
 */
data class PartnerCreditLot(
    val id: String,
    val businessId: String,
    val partnerProfileId: String,
    val grantReferenceId: String,
    val grantPayloadJson: String,
    val grantSignature: String,
    val grantSigningKeyId: String,
    val creditsGranted: Long,
    val creditsRemaining: Long,
    val grantedAt: Long,
    val expiresAt: Long,
    val status: PartnerCreditLotStatus
)

internal fun PartnerCreditLotEntity.toDomainOrNull(): PartnerCreditLot? {
    val parsedStatus = PartnerCreditLotStatus.fromWireValueOrNull(status) ?: return null
    if (id.isBlank() ||
        businessId.isBlank() ||
        partnerProfileId.isBlank() ||
        grantReferenceId.isBlank() ||
        grantPayloadJson.isBlank() ||
        grantSignature.isBlank() ||
        grantSigningKeyId.isBlank()
    ) {
        return null
    }
    if (creditsGranted <= 0L ||
        creditsRemaining < 0L ||
        creditsRemaining > creditsGranted ||
        grantedAt < 0L ||
        expiresAt <= grantedAt
    ) {
        return null
    }
    if ((creditsRemaining == 0L && parsedStatus == PartnerCreditLotStatus.ACTIVE) ||
        (creditsRemaining > 0L && parsedStatus == PartnerCreditLotStatus.DEPLETED)
    ) {
        return null
    }
    return PartnerCreditLot(
        id = id,
        businessId = businessId,
        partnerProfileId = partnerProfileId,
        grantReferenceId = grantReferenceId,
        grantPayloadJson = grantPayloadJson,
        grantSignature = grantSignature,
        grantSigningKeyId = grantSigningKeyId,
        creditsGranted = creditsGranted,
        creditsRemaining = creditsRemaining,
        grantedAt = grantedAt,
        expiresAt = expiresAt,
        status = parsedStatus
    )
}

/**
 * Verified, strictly-typed claims extracted from an E13 signed server credit grant payload.
 */
data class PartnerCreditGrantClaims(
    val schemaVersion: Int,
    val purpose: String,
    val grantReferenceId: String,
    val businessId: String,
    val partnerProfileId: String,
    val creditsGranted: Long,
    val grantedAt: Long,
    val expiresAt: Long
)

/**
 * Optional expected lot-column binding used when verifying that signed grant claims match
 * target/persisted `partner_credit_lots` columns.
 */
data class E13ExpectedLotColumns(
    val businessId: String,
    val partnerProfileId: String,
    val grantReferenceId: String,
    val creditsGranted: Long,
    val grantedAt: Long,
    val expiresAt: Long
)

/**
 * Untrusted signed grant envelope received from central server sync (never manually authored in UI).
 */
data class SignedPartnerCreditGrantEnvelope(
    val expectedBusinessId: String,
    val expectedPartnerProfileId: String? = null,
    val rawGrantPayloadJson: String,
    val grantSignature: String,
    val signatureAlgorithm: String = E13CreditLotContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
    val grantSigningKeyId: String,
    val expectedColumns: E13ExpectedLotColumns? = null,
    val rowIdForInsert: String? = null
)

sealed interface E13GrantIngestionOutcome {
    val lot: PartnerCreditLot

    data class Persisted(override val lot: PartnerCreditLot) : E13GrantIngestionOutcome
    data class IdempotentNoOp(override val lot: PartnerCreditLot) : E13GrantIngestionOutcome
}

sealed interface E13CreditLotFailure {
    val reason: String

    data class InvalidInput(
        val field: String,
        override val reason: String
    ) : E13CreditLotFailure

    // Strict JSON parsing & canonicalization
    data class EmptyGrantPayload(override val reason: String) : E13CreditLotFailure
    data class GrantPayloadTooLarge(override val reason: String) : E13CreditLotFailure
    data class MalformedGrantJson(override val reason: String) : E13CreditLotFailure
    data class DuplicateGrantJsonKey(val key: String, override val reason: String) : E13CreditLotFailure
    data class InvalidGrantClaimType(val field: String, override val reason: String) : E13CreditLotFailure
    data class MissingRequiredGrantClaim(val field: String, override val reason: String) : E13CreditLotFailure
    data class UnknownGrantClaimField(val field: String, override val reason: String) : E13CreditLotFailure
    data class UnsupportedGrantSchemaVersion(val schemaVersion: Long, override val reason: String) : E13CreditLotFailure
    data class InvalidGrantPurpose(val purpose: String, override val reason: String) : E13CreditLotFailure
    data class InvalidGrantClaimValue(val field: String, override val reason: String) : E13CreditLotFailure

    // Cryptographic verification & trust anchor
    data class UnsupportedSignatureAlgorithm(val algorithm: String, override val reason: String) : E13CreditLotFailure
    data class UnknownGrantSigningKey(val signingKeyId: String, override val reason: String) : E13CreditLotFailure
    data class MalformedGrantSignature(override val reason: String) : E13CreditLotFailure
    data class InvalidGrantSignature(override val reason: String) : E13CreditLotFailure

    // Claim-to-context / claim-to-column & expiry invariant checks
    data class ClaimMismatch(
        val field: String,
        override val reason: String
    ) : E13CreditLotFailure

    data class InvalidExpiryInvariant(
        val grantedAt: Long,
        val actualExpiresAt: Long,
        val expectedExpiresAt: Long?,
        override val reason: String
    ) : E13CreditLotFailure

    // Persistence, tenant, idempotency & conflict
    data class BusinessNotFound(
        val businessId: String,
        override val reason: String = "Business '$businessId' not found."
    ) : E13CreditLotFailure

    data class PartnerProfileNotFound(
        val businessId: String,
        val partnerProfileId: String,
        override val reason: String =
            "Partner profile '$partnerProfileId' not found in business '$businessId'."
    ) : E13CreditLotFailure

    data class GrantReferenceConflict(
        val businessId: String,
        val grantReferenceId: String,
        override val reason: String =
            "Conflict for grant_reference_id '$grantReferenceId' in business '$businessId': payload or claims differ from existing lot."
    ) : E13CreditLotFailure

    data class LotNotFound(
        val businessId: String,
        val lotId: String,
        override val reason: String =
            "Credit lot '$lotId' not found in business '$businessId'."
    ) : E13CreditLotFailure

    data class CorruptedLotRecord(
        val lotId: String,
        override val reason: String
    ) : E13CreditLotFailure

    data class PersistenceRejected(
        override val reason: String
    ) : E13CreditLotFailure

    // Eligibility & FEFO selection
    data class LotExpired(
        val lotId: String,
        val expiresAt: Long,
        val evaluatedAtUtcMillis: Long,
        override val reason: String =
            "Credit lot '$lotId' expired at $expiresAt (evaluated at $evaluatedAtUtcMillis)."
    ) : E13CreditLotFailure

    data class LotDepleted(
        val lotId: String,
        override val reason: String = "Credit lot '$lotId' has zero remaining credits."
    ) : E13CreditLotFailure

    data class LotStatusIneligible(
        val lotId: String,
        val status: PartnerCreditLotStatus,
        override val reason: String =
            "Credit lot '$lotId' has ineligible status '${status.name}'."
    ) : E13CreditLotFailure

    data class NoEligibleCreditLot(
        val businessId: String,
        val partnerProfileId: String,
        val evaluatedAtUtcMillis: Long,
        override val reason: String =
            "No eligible E13 credit lot available for business '$businessId' and partner '$partnerProfileId' at $evaluatedAtUtcMillis."
    ) : E13CreditLotFailure

    // Active-transaction consumption contract (M3-B6.1)
    data class MissingActiveTransaction(
        override val reason: String =
            "E13 credit consumption requires an active caller Room transaction."
    ) : E13CreditLotFailure

    data class PartnerMismatch(
        val lotId: String,
        val expectedPartnerProfileId: String,
        val actualPartnerProfileId: String,
        override val reason: String =
            "Credit lot '$lotId' belongs to partner '$actualPartnerProfileId', not '$expectedPartnerProfileId'."
    ) : E13CreditLotFailure
}

sealed interface E13CreditLotResult<out T> {
    data class Verified<out T>(val value: T) : E13CreditLotResult<T>
    data class Rejected(val failure: E13CreditLotFailure) : E13CreditLotResult<Nothing>
}

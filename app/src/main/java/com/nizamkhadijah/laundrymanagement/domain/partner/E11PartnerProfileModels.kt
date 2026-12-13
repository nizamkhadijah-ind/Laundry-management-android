package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity

/**
 * Normative lifecycle statuses for E11 `perfume_partner_profiles` (DEC-141).
 */
enum class PartnerProfileStatus {
    PENDING,
    ACTIVE,
    SUSPENDED,
    TERMINATED;

    fun canTransitionTo(target: PartnerProfileStatus): Boolean = when (this) {
        PENDING -> target == ACTIVE || target == TERMINATED
        ACTIVE -> target == SUSPENDED || target == TERMINATED
        SUSPENDED -> target == ACTIVE || target == TERMINATED
        TERMINATED -> false
    }

    companion object {
        fun fromWireValueOrNull(value: String): PartnerProfileStatus? =
            entries.firstOrNull { it.name == value }
    }
}

data class PerfumePartnerProfile(
    val id: String,
    val businessId: String,
    val partnerCode: String,
    val partnerStatus: PartnerProfileStatus,
    val joinedAt: Long?,
    val activatedAt: Long?,
    val terminatedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

internal fun PerfumePartnerProfileEntity.toDomainOrNull(): PerfumePartnerProfile? {
    val parsedStatus = PartnerProfileStatus.fromWireValueOrNull(partnerStatus) ?: return null
    return PerfumePartnerProfile(
        id = id,
        businessId = businessId,
        partnerCode = partnerCode,
        partnerStatus = parsedStatus,
        joinedAt = joinedAt,
        activatedAt = activatedAt,
        terminatedAt = terminatedAt,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

data class CreatePendingPartnerProfileRequest(
    val businessId: String,
    val partnerCode: String,
    val joinedAtUtcMillis: Long? = null,
    val rowIdForInsert: String? = null
)

data class RejoinPartnerProfileRequest(
    val businessId: String,
    val previousTerminatedProfileId: String,
    val newPartnerCode: String,
    val joinedAtUtcMillis: Long? = null,
    val rowIdForInsert: String? = null
)

/**
 * Detached cryptographic proof from central server sync authorizing E11 activation to `ACTIVE`.
 *
 * Purpose-separated (`"E11_PARTNER_PROFILE_SYNC_V1"`) from H2 license signatures (`DEC-140`).
 */
data class PartnerServerSyncProof(
    val rawSyncClaimsJson: String,
    val signaturePayload: String,
    val signatureAlgorithm: String,
    val signingKeyId: String
)

data class AuthenticatedPartnerActivationRequest(
    val businessId: String,
    val partnerCode: String,
    val profileId: String? = null,
    val joinedAtUtcMillis: Long? = null,
    val syncProof: PartnerServerSyncProof
)

sealed interface PartnerProfileFailure {
    val reason: String

    data class InvalidInput(
        val field: String,
        override val reason: String
    ) : PartnerProfileFailure

    data class InvalidStatus(
        val status: String,
        override val reason: String
    ) : PartnerProfileFailure

    data class BusinessNotFound(
        val businessId: String,
        override val reason: String = "Business '$businessId' not found."
    ) : PartnerProfileFailure

    data class ProfileNotFound(
        val businessId: String,
        override val reason: String
    ) : PartnerProfileFailure

    data class UnauthorizedActivation(
        override val reason: String
    ) : PartnerProfileFailure

    data class ForbiddenStatusTransition(
        val fromStatus: PartnerProfileStatus,
        val toStatus: PartnerProfileStatus,
        override val reason: String =
            "Forbidden partner_status transition from ${fromStatus.name} to ${toStatus.name}."
    ) : PartnerProfileFailure

    data class TerminatedProfileImmutable(
        val profileId: String,
        override val reason: String =
            "Partner profile '$profileId' is TERMINATED and cannot transition or be reactivated; create a new profile for rejoin."
    ) : PartnerProfileFailure

    data class ImmutableIdentityViolation(
        val field: String,
        override val reason: String
    ) : PartnerProfileFailure

    data class ActiveProfileAlreadyExists(
        val businessId: String,
        val existingActiveProfileId: String?,
        override val reason: String =
            "Business '$businessId' already has an ACTIVE partner profile${existingActiveProfileId?.let { " ($it)" } ?: ""}."
    ) : PartnerProfileFailure

    data class DuplicatePartnerCode(
        val businessId: String,
        val partnerCode: String,
        override val reason: String =
            "partner_code '$partnerCode' is already registered for business '$businessId'."
    ) : PartnerProfileFailure

    data class InvalidTimestampInvariant(
        override val reason: String
    ) : PartnerProfileFailure

    data class ReplayDetected(
        val syncId: String,
        override val reason: String
    ) : PartnerProfileFailure

    data class StaleActivationProof(
        val syncId: String,
        val issuedAtUtcMillis: Long,
        override val reason: String
    ) : PartnerProfileFailure

    data class CorruptedReplayState(
        override val reason: String
    ) : PartnerProfileFailure

    data class PersistenceRejected(
        override val reason: String
    ) : PartnerProfileFailure
}

sealed interface PartnerProfileResult<out T> {
    data class Verified<out T>(val value: T) : PartnerProfileResult<T>
    data class Rejected(val failure: PartnerProfileFailure) : PartnerProfileResult<Nothing>
}

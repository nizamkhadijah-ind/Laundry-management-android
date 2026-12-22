package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess

/**
 * Domain repository boundary for E11 `perfume_partner_profiles` (DEC-141).
 *
 * Enforces:
 * - Strict lifecycle transition matrix (`PENDING -> ACTIVE|TERMINATED`, `ACTIVE -> SUSPENDED|TERMINATED`,
 *   `SUSPENDED -> ACTIVE|TERMINATED`, `TERMINATED` terminal; rejoin requires a new profile).
 * - Immutable `business_id` and `partner_code`.
 * - Maximum one `ACTIVE` partner profile per `business_id`.
 * - Activation authorization boundary: local/UI operations cannot transition any profile to `ACTIVE`.
 * - Tenant-scoped reads (`business_id`).
 */
interface PerfumePartnerProfileRepository {

    fun createPendingProfile(
        request: CreatePendingPartnerProfileRequest
    ): PartnerProfileResult<PerfumePartnerProfile>

    /**
     * Explicit local/UI activation boundary guard. Always rejects with
     * [PartnerProfileFailure.UnauthorizedActivation] per DEC-141.
     */
    fun attemptLocalActivation(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile>

    fun activateProfileFromServerSync(
        request: AuthenticatedPartnerActivationRequest
    ): PartnerProfileResult<PerfumePartnerProfile>

    fun suspendProfile(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile>

    fun terminateProfile(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile>

    fun rejoinAsNewProfile(
        request: RejoinPartnerProfileRequest
    ): PartnerProfileResult<PerfumePartnerProfile>

    fun getActiveProfile(businessId: String): PartnerProfileResult<PerfumePartnerProfile?>

    fun getActiveProfile(
        businessId: String,
        operationAccess: DatabaseOperationAccess
    ): PartnerProfileResult<PerfumePartnerProfile?> = getActiveProfile(businessId)

    fun getProfileById(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile?>

    fun getProfileByPartnerCode(
        businessId: String,
        partnerCode: String
    ): PartnerProfileResult<PerfumePartnerProfile?>

    fun listProfiles(businessId: String): PartnerProfileResult<List<PerfumePartnerProfile>>
}

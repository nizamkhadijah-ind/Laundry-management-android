package com.nizamkhadijah.laundrymanagement.domain.license

import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity

/**
 * Request envelope sent to an authenticated H2 central license issuance/sync gateway once
 * server endpoints & auth contracts (`DEC-OPEN-06` / `DEC-OPEN-07`) are finalized.
 */
data class H2LicenseProvisioningRequest(
    val businessId: String,
    val centralBusinessId: String?,
    val centralLicenseId: String?,
    val installationId: String
)

/**
 * Signed detached payload delivered by the authoritative central license server (H24/H17).
 * Never trusted on arrival; must pass [H2LicenseVerificationService.verifyAndPersist].
 */
data class H2LicenseSignedPayload(
    val rawClaimsJson: String,
    val signaturePayload: String,
    val signatureAlgorithm: String,
    val signingKeyId: String,
    val centralLicenseId: String? = null
)

sealed interface H2LicenseRemoteFetchResult {
    data class Available(val payload: H2LicenseSignedPayload) : H2LicenseRemoteFetchResult
    data class NotProvisioned(val reason: String) : H2LicenseRemoteFetchResult
    data class ServerContractUnavailable(val reason: String) : H2LicenseRemoteFetchResult
    data class TransportFailure(val reason: String) : H2LicenseRemoteFetchResult
}

/**
 * Remote issuance/sync boundary for H2 signed business licenses.
 *
 * Implementations MUST perform network calls strictly outside Room transactions.
 */
interface H2LicenseRemoteSource {
    val isEndpointConfigured: Boolean

    suspend fun fetchSignedBusinessLicense(
        request: H2LicenseProvisioningRequest
    ): H2LicenseRemoteFetchResult
}

/**
 * Fail-closed adapter used while central server hosting (`DEC-OPEN-06`) and H2 sync API
 * contracts (`DEC-OPEN-07`, `R-M3-SERVER-01`) are not yet available.
 */
class UnprovisionedH2LicenseRemoteSource(
    private val reason: String =
        "Endpoint dan kontrak API sinkronisasi lisensi H2 pusat belum tersedia (DEC-OPEN-06 / DEC-OPEN-07)."
) : H2LicenseRemoteSource {
    override val isEndpointConfigured: Boolean = false

    override suspend fun fetchSignedBusinessLicense(
        request: H2LicenseProvisioningRequest
    ): H2LicenseRemoteFetchResult = H2LicenseRemoteFetchResult.ServerContractUnavailable(reason)
}

enum class H2LocalLicenseStatusCategory {
    NOT_AVAILABLE,
    VALID,
    EXPIRED,
    REVOKED_OR_SUSPENDED,
    INVALID
}

data class H2LocalLicenseStatusSnapshot(
    val businessId: String,
    val statusCategory: H2LocalLicenseStatusCategory,
    val orderCreateMode: H2OrderCreateMode? = null,
    val packageCode: String? = null,
    val centralLicenseId: String? = null,
    val licenseVersion: Long? = null,
    val lastValidatedAtMillis: Long? = null,
    val validUntilMillis: Long? = null,
    val effectiveOfflineExpiresAtMillis: Long? = null,
    val failure: H2VerificationFailure? = null,
    val isSigningKeyTrustConfigured: Boolean = false,
    val isSyncEndpointConfigured: Boolean = false
)

sealed interface H2LicenseProvisioningResult {
    data class Provisioned(
        val persisted: LicenseCacheEntity,
        val verifiedEntitlement: VerifiedOrderEntitlement
    ) : H2LicenseProvisioningResult

    data class PersistedNonOrderActive(
        val persisted: LicenseCacheEntity,
        val failure: H2VerificationFailure
    ) : H2LicenseProvisioningResult

    data class ServerIntegrationUnavailable(val reason: String) : H2LicenseProvisioningResult
    data class RemoteUnavailable(val reason: String) : H2LicenseProvisioningResult
    data class BusinessNotEligible(val reason: String) : H2LicenseProvisioningResult
    data class Rejected(val failure: H2VerificationFailure) : H2LicenseProvisioningResult
}

/**
 * Orchestrates H2 local license provisioning (calling [H2LicenseRemoteSource] outside Room
 * transactions and persisting solely through [H2LicenseVerificationService.verifyAndPersist])
 * and read-only verification status inspection for UI visibility.
 */
interface H2LicenseProvisioningService {
    suspend fun syncLocalBusinessLicense(
        businessId: String,
        centralLicenseId: String? = null
    ): H2LicenseProvisioningResult

    suspend fun inspectLocalLicenseStatus(
        businessId: String,
        centralLicenseId: String? = null
    ): H2LocalLicenseStatusSnapshot
}

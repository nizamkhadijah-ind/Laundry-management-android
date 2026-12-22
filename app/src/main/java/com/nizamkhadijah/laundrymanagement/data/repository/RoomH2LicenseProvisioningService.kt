package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningResult
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseRemoteFetchResult
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseRemoteSource
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseStatus
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusSnapshot
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Production implementation of [H2LicenseProvisioningService].
 *
 * Security invariants:
 * - Never writes directly to `license_cache`; all persistence goes through
 *   [H2LicenseVerificationService.verifyAndPersist].
 * - Never holds a [DatabaseOperationCoordinator] lease or Room transaction across
 *   DataStore reads, network/remote source calls, or H2 cryptographic verification.
 * - Revalidates business identity and `ACTIVE` status under a short DB lease after remote fetch
 *   before invoking verification/persistence.
 * - Fails closed on missing/invalid/expired/revoked licenses and unconfigured server/key trust.
 */
class RoomH2LicenseProvisioningService(
    private val database: AppDatabase,
    private val h2LicenseVerificationService: H2LicenseVerificationService,
    private val remoteSource: H2LicenseRemoteSource,
    private val installationIdentityStore: InstallationIdentityStore,
    private val isSigningKeyTrustConfigured: () -> Boolean,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : H2LicenseProvisioningService {

    override suspend fun syncLocalBusinessLicense(
        businessId: String,
        centralLicenseId: String?
    ): H2LicenseProvisioningResult {
        val normalizedBusinessId = businessId.trim()
        if (normalizedBusinessId.isEmpty()) {
            return H2LicenseProvisioningResult.BusinessNotEligible(
                "Identitas usaha lokal tidak valid."
            )
        }
        val normalizedCentralLicenseId = centralLicenseId?.trim()?.takeIf { it.isNotEmpty() }

        // Phase 1: short DB lease to verify business existence and ACTIVE status.
        val business = withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    database.businessDao().getBusinessByIdSync(normalizedBusinessId)
                } catch (_: SQLiteException) {
                    null
                }
            }
        } ?: return H2LicenseProvisioningResult.BusinessNotEligible(
            "Usaha lokal '$normalizedBusinessId' belum tersedia di database perangkat."
        )

        if (business.businessStatus != BusinessStatus.ACTIVE.name) {
            return H2LicenseProvisioningResult.BusinessNotEligible(
                "Usaha '${business.businessName}' tidak berstatus ACTIVE."
            )
        }

        // Phase 2: non-DB work (DataStore identity + remote/network fetch) strictly outside DB leases.
        val installationId = installationIdentityStore.getOrCreateInstallationId()
        val remoteResult = remoteSource.fetchSignedBusinessLicense(
            H2LicenseProvisioningRequest(
                businessId = business.id,
                centralBusinessId = business.centralBusinessId,
                centralLicenseId = normalizedCentralLicenseId,
                installationId = installationId
            )
        )

        val signedPayload = when (remoteResult) {
            is H2LicenseRemoteFetchResult.Available -> remoteResult.payload
            is H2LicenseRemoteFetchResult.ServerContractUnavailable ->
                return H2LicenseProvisioningResult.ServerIntegrationUnavailable(remoteResult.reason)
            is H2LicenseRemoteFetchResult.NotProvisioned,
            is H2LicenseRemoteFetchResult.TransportFailure -> {
                val reason = when (remoteResult) {
                    is H2LicenseRemoteFetchResult.NotProvisioned -> remoteResult.reason
                    is H2LicenseRemoteFetchResult.TransportFailure -> remoteResult.reason
                    else -> ""
                }
                return H2LicenseProvisioningResult.RemoteUnavailable(reason)
            }
        }

        // Phase 3a: revalidate business identity and ACTIVE status under a short DB lease
        // before running crypto verification and committing persistence.
        val revalidatedBusiness = withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    database.businessDao().getBusinessByIdSync(normalizedBusinessId)
                } catch (_: SQLiteException) {
                    null
                }
            }
        } ?: return H2LicenseProvisioningResult.BusinessNotEligible(
            "Usaha lokal '$normalizedBusinessId' tidak lagi tersedia di database perangkat."
        )

        if (revalidatedBusiness.id != business.id ||
            revalidatedBusiness.centralBusinessId != business.centralBusinessId
        ) {
            return H2LicenseProvisioningResult.BusinessNotEligible(
                "Identitas usaha lokal berubah selama sinkronisasi lisensi."
            )
        }

        if (revalidatedBusiness.businessStatus != BusinessStatus.ACTIVE.name) {
            return H2LicenseProvisioningResult.BusinessNotEligible(
                "Usaha '${revalidatedBusiness.businessName}' tidak lagi berstatus ACTIVE."
            )
        }

        val writeRequest = H2LicenseWriteRequest(
            businessId = revalidatedBusiness.id,
            centralLicenseId = signedPayload.centralLicenseId ?: normalizedCentralLicenseId,
            rawClaimsJson = signedPayload.rawClaimsJson,
            signaturePayload = signedPayload.signaturePayload,
            signatureAlgorithm = signedPayload.signatureAlgorithm,
            signingKeyId = signedPayload.signingKeyId
        )

        // Phase 3b & 3c: verification service runs parsing/JCS/ECDSA outside DB leases and
        // acquires DB leases solely inside persistenceBoundary for atomic write & row lookup.
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            val persisted = when (val writeResult = h2LicenseVerificationService.verifyAndPersist(writeRequest)) {
                is H2VerificationResult.Verified -> writeResult.value
                is H2VerificationResult.Rejected -> {
                    return@withContext H2LicenseProvisioningResult.Rejected(writeResult.failure)
                }
            }

            coroutineContext.ensureActive()
            when (
                val entitlementResult = h2LicenseVerificationService.getVerifiedEntitlement(
                    businessId = revalidatedBusiness.id,
                    centralLicenseId = persisted.centralLicenseId
                )
            ) {
                is H2VerificationResult.Verified -> H2LicenseProvisioningResult.Provisioned(
                    persisted = persisted,
                    verifiedEntitlement = entitlementResult.value
                )
                is H2VerificationResult.Rejected -> H2LicenseProvisioningResult.PersistedNonOrderActive(
                    persisted = persisted,
                    failure = entitlementResult.failure
                )
            }
        }
    }

    override suspend fun inspectLocalLicenseStatus(
        businessId: String,
        centralLicenseId: String?
    ): H2LocalLicenseStatusSnapshot {
        val trustConfigured = isSigningKeyTrustConfigured()
        val endpointConfigured = remoteSource.isEndpointConfigured
        val normalizedBusinessId = businessId.trim()
        if (normalizedBusinessId.isEmpty()) {
            return H2LocalLicenseStatusSnapshot(
                businessId = businessId,
                statusCategory = H2LocalLicenseStatusCategory.NOT_AVAILABLE,
                isSigningKeyTrustConfigured = trustConfigured,
                isSyncEndpointConfigured = endpointConfigured
            )
        }
        val normalizedCentralLicenseId = centralLicenseId?.trim()?.takeIf { it.isNotEmpty() }

        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            try {
                // DB lease is acquired solely inside persistenceBoundary.readLatestForVerification;
                // signature/claims/offline validity evaluation executes outside the lease.
                when (
                    val result = h2LicenseVerificationService.getVerifiedEntitlement(
                        businessId = normalizedBusinessId,
                        centralLicenseId = normalizedCentralLicenseId
                    )
                ) {
                    is H2VerificationResult.Verified -> {
                        val ent = result.value
                        H2LocalLicenseStatusSnapshot(
                            businessId = normalizedBusinessId,
                            statusCategory = H2LocalLicenseStatusCategory.VALID,
                            orderCreateMode = ent.orderCreateMode,
                            packageCode = ent.packageCode,
                            centralLicenseId = ent.centralLicenseId,
                            licenseVersion = ent.licenseVersion,
                            lastValidatedAtMillis = ent.lastValidatedAt,
                            validUntilMillis = ent.validUntil,
                            effectiveOfflineExpiresAtMillis = ent.effectiveOfflineExpiresAt,
                            isSigningKeyTrustConfigured = trustConfigured,
                            isSyncEndpointConfigured = endpointConfigured
                        )
                    }
                    is H2VerificationResult.Rejected -> {
                        val failure = result.failure
                        val category = mapFailureToCategory(failure)
                        H2LocalLicenseStatusSnapshot(
                            businessId = normalizedBusinessId,
                            statusCategory = category,
                            failure = failure,
                            isSigningKeyTrustConfigured = trustConfigured,
                            isSyncEndpointConfigured = endpointConfigured
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DatabaseMaintenanceInProgressException) {
                throw e
            } catch (e: SQLiteException) {
                H2LocalLicenseStatusSnapshot(
                    businessId = normalizedBusinessId,
                    statusCategory = H2LocalLicenseStatusCategory.INVALID,
                    failure = H2VerificationFailure.PersistenceRejected(
                        e.message ?: "Gagal membaca status cache lisensi lokal."
                    ),
                    isSigningKeyTrustConfigured = trustConfigured,
                    isSyncEndpointConfigured = endpointConfigured
                )
            }
        }
    }

    private fun mapFailureToCategory(failure: H2VerificationFailure): H2LocalLicenseStatusCategory {
        return when (failure) {
            is H2VerificationFailure.LicenseCacheMissing -> H2LocalLicenseStatusCategory.NOT_AVAILABLE
            is H2VerificationFailure.LicenseExpiredValidUntil,
            is H2VerificationFailure.OfflineValidationWindowExpired -> H2LocalLicenseStatusCategory.EXPIRED
            is H2VerificationFailure.LicenseStatusNotActive -> when (failure.status) {
                H2LicenseStatus.EXPIRED -> H2LocalLicenseStatusCategory.EXPIRED
                H2LicenseStatus.REVOKED,
                H2LicenseStatus.SUSPENDED -> H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED
                H2LicenseStatus.ACTIVE -> H2LocalLicenseStatusCategory.INVALID
            }
            else -> H2LocalLicenseStatusCategory.INVALID
        }
    }
}

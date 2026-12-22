package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.LicenseCachePersistOutcome
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2BusinessEligibilityExpectation
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.VerifiedLicenseWrite
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus

/**
 * Room-backed persistence boundary for verified H2 `license_cache` writes and reads.
 *
 * Serializes concurrent writes via [DatabaseOperationCoordinator] lease -> in-process lock ->
 * single Room write transaction so business eligibility revalidation and monotonic `license_cache`
 * updates commit atomically without nested transactions or leases, while any JCS canonicalization
 * of existing non-canonical snapshots runs strictly outside DB leases and Room transactions.
 */
class RoomH2LicensePersistenceBoundary(
    private val database: AppDatabase,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : H2LicensePersistenceBoundary {

    private val writeLock = Any()
    private val businessDao = database.businessDao()
    private val licenseCacheDao = database.licenseCacheDao()

    override fun persistVerifiedCache(
        verifiedWrite: VerifiedLicenseWrite,
        nowUtcMillis: Long
    ): H2VerificationResult<LicenseCacheEntity> =
        persistVerifiedCache(
            verifiedWrite = verifiedWrite,
            nowUtcMillis = nowUtcMillis,
            businessEligibilityExpectation = null
        )

    override fun persistVerifiedCache(
        verifiedWrite: VerifiedLicenseWrite,
        nowUtcMillis: Long,
        businessEligibilityExpectation: H2BusinessEligibilityExpectation?
    ): H2VerificationResult<LicenseCacheEntity> {
        if (businessEligibilityExpectation != null &&
            businessEligibilityExpectation.businessId != verifiedWrite.entity.businessId
        ) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.BusinessIdMismatch(
                    "Business eligibility expectation '${businessEligibilityExpectation.businessId}' " +
                        "does not match verified business '${verifiedWrite.entity.businessId}'."
                )
            )
        }

        val prevalidatedSnapshots = HashMap<String, String?>()
        for (attempt in 0 until MAX_SNAPSHOT_CANONICALIZATION_ATTEMPTS) {
            val outcome = databaseOperationCoordinator.withDatabaseOperationBlocking {
                synchronized(writeLock) {
                    try {
                        database.runInTransaction<LicenseCachePersistOutcome> {
                            if (businessEligibilityExpectation != null) {
                                val eligibilityFailure = revalidateBusinessInActiveTx(businessEligibilityExpectation)
                                if (eligibilityFailure != null) {
                                    return@runInTransaction LicenseCachePersistOutcome.Completed(
                                        H2VerificationResult.Rejected(eligibilityFailure)
                                    )
                                }
                            }
                            licenseCacheDao.persistVerifiedWriteInActiveTxSync(
                                verified = verifiedWrite,
                                updatedAtMillis = nowUtcMillis,
                                prevalidatedCanonicalSnapshots = prevalidatedSnapshots
                            )
                        }
                    } catch (e: SQLiteException) {
                        LicenseCachePersistOutcome.Completed(
                            H2VerificationResult.Rejected(
                                H2VerificationFailure.PersistenceRejected(
                                    "SQLite rejected H2 license_cache write: ${e.message ?: "database error"}"
                                )
                            )
                        )
                    }
                }
            }

            when (outcome) {
                is LicenseCachePersistOutcome.Completed -> return outcome.result
                is LicenseCachePersistOutcome.NeedsSnapshotCanonicalization -> {
                    // DB lease and Room transaction are already closed before JCS runs.
                    val canonicalSnapshot = when (
                        val jcsResult = jcsCanonicalizer.canonicalizeToString(outcome.rawSnapshotJson)
                    ) {
                        is H2VerificationResult.Verified -> jcsResult.value
                        is H2VerificationResult.Rejected -> null
                    }
                    prevalidatedSnapshots[outcome.rawSnapshotJson] = canonicalSnapshot
                }
            }
        }

        return H2VerificationResult.Rejected(
            H2VerificationFailure.PersistenceRejected(
                "Concurrent license_cache snapshot updates exceeded canonicalization retry limit."
            )
        )
    }

    private fun revalidateBusinessInActiveTx(
        expectation: H2BusinessEligibilityExpectation
    ): H2VerificationFailure? {
        val revalidatedBusiness = businessDao.getBusinessByIdSync(expectation.businessId)
            ?: return H2VerificationFailure.BusinessNotEligible(
                "Usaha lokal '${expectation.businessId}' tidak lagi tersedia di database perangkat."
            )
        if (revalidatedBusiness.id != expectation.businessId) {
            return H2VerificationFailure.BusinessNotEligible(
                "Identitas usaha lokal berubah selama sinkronisasi lisensi."
            )
        }
        if (revalidatedBusiness.centralBusinessId != expectation.expectedCentralBusinessId) {
            return H2VerificationFailure.BusinessNotEligible(
                "Identitas usaha lokal berubah selama sinkronisasi lisensi."
            )
        }
        if (revalidatedBusiness.businessStatus != BusinessStatus.ACTIVE.name) {
            return H2VerificationFailure.BusinessNotEligible(
                "Usaha '${revalidatedBusiness.businessName}' tidak lagi berstatus ACTIVE."
            )
        }
        return null
    }

    override fun readLatestForVerification(
        businessId: String,
        centralLicenseId: String?
    ): H2VerificationResult<LicenseCacheEntity> {
        validateCentralLicenseId(centralLicenseId)?.let { return it }
        return databaseOperationCoordinator.withDatabaseOperationBlocking {
            readLatestForVerificationUnlocked(businessId, centralLicenseId)
        }
    }

    override fun readLatestForVerification(
        businessId: String,
        centralLicenseId: String?,
        operationAccess: DatabaseOperationAccess
    ): H2VerificationResult<LicenseCacheEntity> {
        validateCentralLicenseId(centralLicenseId)?.let { return it }
        return databaseOperationCoordinator.withDatabaseOperationBlocking(operationAccess) {
            readLatestForVerificationUnlocked(businessId, centralLicenseId)
        }
    }

    private fun validateCentralLicenseId(centralLicenseId: String?): H2VerificationResult.Rejected? {
        if (centralLicenseId != null && centralLicenseId.isBlank()) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidFieldValue(
                    field = "central_license_id",
                    reason = "central_license_id must not be blank when provided."
                )
            )
        }
        return null
    }

    private fun readLatestForVerificationUnlocked(
        businessId: String,
        centralLicenseId: String?
    ): H2VerificationResult<LicenseCacheEntity> {
        if (centralLicenseId != null) {
            val row = licenseCacheDao.getByCentralLicenseIdSync(businessId, centralLicenseId)
                ?: return H2VerificationResult.Rejected(
                    H2VerificationFailure.LicenseCacheMissing(
                        "No cached H2 license found for business '$businessId' and central_license_id '$centralLicenseId'."
                    )
                )
            return H2VerificationResult.Verified(row)
        }

        val rows = licenseCacheDao.getAllByBusinessSync(businessId)
        return when (rows.size) {
            0 -> H2VerificationResult.Rejected(
                H2VerificationFailure.LicenseCacheMissing(
                    "No cached H2 license found for business '$businessId'."
                )
            )
            1 -> H2VerificationResult.Verified(rows[0])
            else -> H2VerificationResult.Rejected(
                H2VerificationFailure.AmbiguousLicenseIdentity(
                    businessId = businessId,
                    identityCount = rows.size
                )
            )
        }
    }

    companion object {
        private const val MAX_SNAPSHOT_CANONICALIZATION_ATTEMPTS = 5
    }
}

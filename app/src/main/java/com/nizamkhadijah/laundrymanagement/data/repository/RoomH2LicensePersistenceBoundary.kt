package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.VerifiedLicenseWrite

/**
 * Room-backed persistence boundary for verified H2 `license_cache` writes and reads.
 *
 * Serializes concurrent writes via [DatabaseOperationCoordinator] lease -> in-process lock ->
 * Room write transaction so two competing updates cannot cause a `license_version` rollback
 * or leave partial state, while preventing overlap with database maintenance snapshots.
 */
class RoomH2LicensePersistenceBoundary(
    private val database: AppDatabase,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : H2LicensePersistenceBoundary {

    private val writeLock = Any()
    private val licenseCacheDao = database.licenseCacheDao()

    override fun persistVerifiedCache(
        verifiedWrite: VerifiedLicenseWrite,
        nowUtcMillis: Long
    ): H2VerificationResult<LicenseCacheEntity> {
        return databaseOperationCoordinator.withDatabaseOperationBlocking {
            synchronized(writeLock) {
                try {
                    database.runInTransaction<H2VerificationResult<LicenseCacheEntity>> {
                        licenseCacheDao.persistVerifiedWriteSync(
                            verified = verifiedWrite,
                            updatedAtMillis = nowUtcMillis,
                            jcsCanonicalizer = jcsCanonicalizer
                        )
                    }
                } catch (e: SQLiteException) {
                    H2VerificationResult.Rejected(
                        H2VerificationFailure.PersistenceRejected(
                            "SQLite rejected H2 license_cache write: ${e.message ?: "database error"}"
                        )
                    )
                }
            }
        }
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
}

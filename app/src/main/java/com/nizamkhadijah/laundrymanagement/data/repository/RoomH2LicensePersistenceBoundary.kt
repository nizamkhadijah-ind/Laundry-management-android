package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.VerifiedLicenseWrite

/**
 * Room-backed persistence boundary for verified H2 `license_cache` writes and reads.
 *
 * Serializes concurrent writes via an in-process lock AND Room's write transaction so two
 * competing updates cannot cause a `license_version` rollback or leave partial state.
 */
class RoomH2LicensePersistenceBoundary(
    private val database: AppDatabase,
    private val jcsCanonicalizer: H2JcsCanonicalizer
) : H2LicensePersistenceBoundary {

    private val writeLock = Any()
    private val licenseCacheDao = database.licenseCacheDao()

    override fun persistVerifiedCache(
        verifiedWrite: VerifiedLicenseWrite,
        nowUtcMillis: Long
    ): H2VerificationResult<LicenseCacheEntity> {
        return synchronized(writeLock) {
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

    override fun readLatestForVerification(
        businessId: String,
        centralLicenseId: String?
    ): LicenseCacheEntity? {
        return if (centralLicenseId != null) {
            licenseCacheDao.getByCentralLicenseIdSync(businessId, centralLicenseId)
        } else {
            licenseCacheDao.getLatestByBusinessSync(businessId)
        }
    }
}

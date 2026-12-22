package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.VerifiedLicenseWrite

internal sealed interface LicenseCachePersistOutcome {
    data class Completed(val result: H2VerificationResult<LicenseCacheEntity>) : LicenseCachePersistOutcome
    data class NeedsSnapshotCanonicalization(val rawSnapshotJson: String) : LicenseCachePersistOutcome
}

/**
 * Write-protected Room DAO for H2 `license_cache`.
 *
 * Raw `@Insert` ([insertRawSync]) and `@Update` ([updateRawSync]) are `protected abstract` and
 * CANNOT be called directly by external layers, ViewModels, or repositories. All persistence MUST
 * pass through [persistVerifiedWriteInActiveTxSync] or [persistVerifiedWriteSync] with a
 * [VerifiedLicenseWrite] whose constructor is private to the verification boundary, and
 * monotonic-version checks are enforced atomically inside the database transaction without running
 * JCS canonicalization, JSON parsing, or cryptography inside the transaction.
 */
@Dao
abstract class LicenseCacheDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: LicenseCacheEntity)

    @Update
    protected abstract fun updateRawSync(entity: LicenseCacheEntity): Int

    @Transaction
    open fun persistVerifiedWriteSync(
        verified: VerifiedLicenseWrite,
        updatedAtMillis: Long,
        prevalidatedCanonicalSnapshots: Map<String, String?> = emptyMap()
    ): H2VerificationResult<LicenseCacheEntity> {
        return when (
            val outcome = persistVerifiedWriteInActiveTxSync(
                verified = verified,
                updatedAtMillis = updatedAtMillis,
                prevalidatedCanonicalSnapshots = prevalidatedCanonicalSnapshots
            )
        ) {
            is LicenseCachePersistOutcome.Completed -> outcome.result
            is LicenseCachePersistOutcome.NeedsSnapshotCanonicalization ->
                H2VerificationResult.Rejected(
                    H2VerificationFailure.SameVersionPayloadMutation(
                        version = verified.entity.licenseVersion
                    )
                )
        }
    }

    internal fun persistVerifiedWriteInActiveTxSync(
        verified: VerifiedLicenseWrite,
        updatedAtMillis: Long,
        prevalidatedCanonicalSnapshots: Map<String, String?> = emptyMap()
    ): LicenseCachePersistOutcome {
        val candidate = verified.entity
        val existing = getByCentralLicenseIdSync(candidate.businessId, candidate.centralLicenseId)
        if (existing == null) {
            val toInsert = candidate.copy(
                createdAt = updatedAtMillis,
                updatedAt = updatedAtMillis
            )
            insertRawSync(toInsert)
            return LicenseCachePersistOutcome.Completed(H2VerificationResult.Verified(toInsert))
        }

        if (candidate.licenseVersion < existing.licenseVersion) {
            return LicenseCachePersistOutcome.Completed(
                H2VerificationResult.Rejected(
                    H2VerificationFailure.VersionRollback(
                        incomingVersion = candidate.licenseVersion,
                        storedVersion = existing.licenseVersion
                    )
                )
            )
        }

        if (candidate.licenseVersion == existing.licenseVersion) {
            val sameScalarIdentity =
                existing.licenseStatus == candidate.licenseStatus &&
                existing.packageCode == candidate.packageCode &&
                existing.issuedAt == candidate.issuedAt &&
                existing.validUntil == candidate.validUntil

            if (!sameScalarIdentity) {
                return LicenseCachePersistOutcome.Completed(
                    H2VerificationResult.Rejected(
                        H2VerificationFailure.SameVersionPayloadMutation(
                            version = candidate.licenseVersion
                        )
                    )
                )
            }

            val snapshotEquivalent = when {
                existing.featureEntitlementsSnapshot == verified.canonicalSnapshotJson -> true
                prevalidatedCanonicalSnapshots.containsKey(existing.featureEntitlementsSnapshot) -> {
                    val existingCanonical = prevalidatedCanonicalSnapshots[existing.featureEntitlementsSnapshot]
                    existingCanonical != null && existingCanonical == verified.canonicalSnapshotJson
                }
                else -> {
                    return LicenseCachePersistOutcome.NeedsSnapshotCanonicalization(
                        rawSnapshotJson = existing.featureEntitlementsSnapshot
                    )
                }
            }

            if (!snapshotEquivalent) {
                return LicenseCachePersistOutcome.Completed(
                    H2VerificationResult.Rejected(
                        H2VerificationFailure.SameVersionPayloadMutation(
                            version = candidate.licenseVersion
                        )
                    )
                )
            }

            if (candidate.lastValidatedAt < existing.lastValidatedAt) {
                return LicenseCachePersistOutcome.Completed(
                    H2VerificationResult.Rejected(
                        H2VerificationFailure.ValidationTimestampRollback(
                            incomingLastValidatedAt = candidate.lastValidatedAt,
                            storedLastValidatedAt = existing.lastValidatedAt
                        )
                    )
                )
            }

            if (updatedAtMillis < existing.updatedAt) {
                return LicenseCachePersistOutcome.Completed(
                    H2VerificationResult.Rejected(
                        H2VerificationFailure.ClockRollbackDetected(
                            "Update timestamp ($updatedAtMillis) precedes cached row updated_at (${existing.updatedAt})."
                        )
                    )
                )
            }

            val refreshed = existing.copy(
                lastValidatedAt = candidate.lastValidatedAt,
                signaturePayload = candidate.signaturePayload,
                signatureAlgorithm = candidate.signatureAlgorithm,
                signingKeyId = candidate.signingKeyId,
                updatedAt = updatedAtMillis
            )
            val updatedCount = updateRawSync(refreshed)
            if (updatedCount != 1) {
                return LicenseCachePersistOutcome.Completed(
                    H2VerificationResult.Rejected(
                        H2VerificationFailure.PersistenceRejected("Expected 1 updated row, got $updatedCount")
                    )
                )
            }
            return LicenseCachePersistOutcome.Completed(H2VerificationResult.Verified(refreshed))
        }

        if (updatedAtMillis < existing.updatedAt) {
            return LicenseCachePersistOutcome.Completed(
                H2VerificationResult.Rejected(
                    H2VerificationFailure.ClockRollbackDetected(
                        "Update timestamp ($updatedAtMillis) precedes cached row updated_at (${existing.updatedAt})."
                    )
                )
            )
        }

        val upgraded = existing.copy(
            licenseStatus = candidate.licenseStatus,
            packageCode = candidate.packageCode,
            featureEntitlementsSnapshot = verified.canonicalSnapshotJson,
            licenseVersion = candidate.licenseVersion,
            issuedAt = candidate.issuedAt,
            validUntil = candidate.validUntil,
            lastValidatedAt = candidate.lastValidatedAt,
            signaturePayload = candidate.signaturePayload,
            signatureAlgorithm = candidate.signatureAlgorithm,
            signingKeyId = candidate.signingKeyId,
            updatedAt = updatedAtMillis
        )
        val updatedCount = updateRawSync(upgraded)
        if (updatedCount != 1) {
            return LicenseCachePersistOutcome.Completed(
                H2VerificationResult.Rejected(
                    H2VerificationFailure.PersistenceRejected("Expected 1 updated row, got $updatedCount")
                )
            )
        }
        return LicenseCachePersistOutcome.Completed(H2VerificationResult.Verified(upgraded))
    }

    @Query("SELECT * FROM license_cache WHERE id = :id LIMIT 1")
    abstract fun getByIdSync(id: String): LicenseCacheEntity?

    @Query(
        """
        SELECT * FROM license_cache
        WHERE business_id = :businessId
          AND central_license_id = :centralLicenseId
        LIMIT 1
        """
    )
    abstract fun getByCentralLicenseIdSync(
        businessId: String,
        centralLicenseId: String
    ): LicenseCacheEntity?

    @Query(
        """
        SELECT * FROM license_cache
        WHERE business_id = :businessId
        ORDER BY id ASC
        """
    )
    abstract fun getAllByBusinessSync(businessId: String): List<LicenseCacheEntity>

    @Query("SELECT COUNT(*) FROM license_cache")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM license_cache WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}

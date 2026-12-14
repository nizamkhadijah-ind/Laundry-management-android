package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckFindingEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class QualityCheckFindingDao {
    @Query("SELECT * FROM quality_check_findings WHERE business_id = :businessId AND quality_check_id = :qualityCheckId")
    abstract fun listByQualityCheckSync(businessId: String, qualityCheckId: String): List<QualityCheckFindingEntity>

    @Query("SELECT * FROM quality_check_findings WHERE business_id = :businessId AND id = :findingId LIMIT 1")
    abstract fun getByIdSync(businessId: String, findingId: String): QualityCheckFindingEntity?

    @Query(
        """
        SELECT COUNT(*) FROM quality_check_findings
        WHERE business_id = :businessId
          AND quality_check_id IN (
              SELECT id FROM quality_checks
              WHERE business_id = :businessId AND order_id = :orderId
          )
          AND resolution_status = 'OPEN'
        """
    )
    abstract fun countOpenByOrderSync(businessId: String, orderId: String): Int

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertAllSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        findings: List<QualityCheckFindingEntity>
    ) {
        internalInsertAllSync(findings)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertAllSync(findings: List<QualityCheckFindingEntity>)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateResolutionSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        findingId: String,
        resolutionStatus: String,
        resolutionNotes: String,
        resolvedByUserId: String,
        resolvedAt: Long
    ): Int {
        return internalUpdateResolutionSync(businessId, findingId, resolutionStatus, resolutionNotes, resolvedByUserId, resolvedAt)
    }

    @Query(
        """
        UPDATE quality_check_findings
        SET resolution_status = :resolutionStatus, resolution_notes = :resolutionNotes,
            resolved_by_user_id = :resolvedByUserId, resolved_at = :resolvedAt
        WHERE business_id = :businessId AND id = :findingId
        """
    )
    protected abstract fun internalUpdateResolutionSync(
        businessId: String,
        findingId: String,
        resolutionStatus: String,
        resolutionNotes: String,
        resolvedByUserId: String,
        resolvedAt: Long
    ): Int
}

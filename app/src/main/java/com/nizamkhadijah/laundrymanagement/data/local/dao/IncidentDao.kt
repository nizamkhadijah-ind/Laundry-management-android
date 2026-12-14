package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class IncidentDao {
    @Query("SELECT * FROM incidents WHERE business_id = :businessId AND idempotency_key = :idempotencyKey LIMIT 1")
    abstract fun getByIdempotencyKeySync(businessId: String, idempotencyKey: String): IncidentEntity?

    @Query("SELECT incident_number FROM incidents WHERE business_id = :businessId")
    abstract fun listIncidentNumbersByBusinessSync(businessId: String): List<String>

    @Query("SELECT * FROM incidents WHERE business_id = :businessId AND id = :incidentId LIMIT 1")
    abstract fun getByIdSync(businessId: String, incidentId: String): IncidentEntity?

    @Query("SELECT * FROM incidents WHERE business_id = :businessId AND order_id = :orderId ORDER BY created_at DESC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<IncidentEntity>

    @Query(
        """
        SELECT * FROM incidents
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        statusFilter: String?,
        limit: Int,
        offset: Int
    ): List<IncidentEntity>

    @Query("SELECT COUNT(*) FROM incidents WHERE business_id = :businessId AND order_id = :orderId AND status IN ('OPEN', 'INVESTIGATING')")
    abstract fun countBlockingOpenByOrderSync(businessId: String, orderId: String): Int

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        incident: IncidentEntity
    ) {
        internalInsertSync(incident)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(incident: IncidentEntity)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateIncidentSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        incidentId: String,
        incidentType: String,
        severity: String,
        description: String,
        assignedToUserId: String?,
        status: String,
        resolutionSummary: String?,
        resolvedByUserId: String?,
        resolvedAt: Long?,
        updatedAt: Long
    ): Int {
        return internalUpdateIncidentSync(
            businessId,
            incidentId,
            incidentType,
            severity,
            description,
            assignedToUserId,
            status,
            resolutionSummary,
            resolvedByUserId,
            resolvedAt,
            updatedAt
        )
    }

    @Query(
        """
        UPDATE incidents
        SET incident_type = :incidentType, severity = :severity, description = :description,
            assigned_to_user_id = :assignedToUserId, status = :status, resolution_summary = :resolutionSummary,
            resolved_by_user_id = :resolvedByUserId, resolved_at = :resolvedAt, updated_at = :updatedAt
        WHERE business_id = :businessId AND id = :incidentId
        """
    )
    protected abstract fun internalUpdateIncidentSync(
        businessId: String,
        incidentId: String,
        incidentType: String,
        severity: String,
        description: String,
        assignedToUserId: String?,
        status: String,
        resolutionSummary: String?,
        resolvedByUserId: String?,
        resolvedAt: Long?,
        updatedAt: Long
    ): Int
}

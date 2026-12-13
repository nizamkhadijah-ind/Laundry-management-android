package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import kotlinx.coroutines.flow.Flow

/**
 * Append-only DAO for A6 `audit_logs`.
 * Intentionally provides insert and read queries only (no update or delete methods).
 */
@Dao
interface AuditLogDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AuditLogEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: AuditLogEntity)

    @Query(
        """
        SELECT * FROM audit_logs
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getByBusinessId(
        businessId: String,
        limit: Int = DEFAULT_QUERY_LIMIT
    ): List<AuditLogEntity>

    @Query(
        """
        SELECT * FROM audit_logs
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    fun observeByBusinessId(
        businessId: String,
        limit: Int = DEFAULT_QUERY_LIMIT
    ): Flow<List<AuditLogEntity>>

    @Query(
        """
        SELECT * FROM audit_logs
        WHERE business_id = :businessId
          AND entity_type = :entityType
          AND entity_id = :entityId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getByEntity(
        businessId: String,
        entityType: String,
        entityId: String,
        limit: Int = DEFAULT_QUERY_LIMIT
    ): List<AuditLogEntity>

    @Query(
        """
        SELECT * FROM audit_logs
        WHERE business_id = :businessId
          AND actor_user_id = :actorUserId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getByActor(
        businessId: String,
        actorUserId: String,
        limit: Int = DEFAULT_QUERY_LIMIT
    ): List<AuditLogEntity>

    @Query("SELECT COUNT(*) FROM audit_logs WHERE business_id = :businessId")
    fun countByBusinessIdSync(businessId: String): Int

    @Query("SELECT COUNT(*) FROM audit_logs")
    suspend fun countAll(): Int

    @Query(
        """
        SELECT * FROM audit_logs
        WHERE business_id = :businessId
          AND action = :action
          AND entity_type = :entityType
          AND correlation_id = :correlationId
        ORDER BY created_at DESC, id DESC
        """
    )
    fun listByCorrelationSync(
        businessId: String,
        action: String,
        entityType: String,
        correlationId: String
    ): List<AuditLogEntity>

    @Query(
        """
        SELECT * FROM audit_logs
        WHERE business_id = :businessId
          AND action = :action
          AND entity_type = :entityType
          AND entity_id = :entityId
        ORDER BY created_at DESC, id DESC
        """
    )
    fun listByEntitySync(
        businessId: String,
        action: String,
        entityType: String,
        entityId: String
    ): List<AuditLogEntity>

    companion object {
        const val DEFAULT_QUERY_LIMIT = 100
    }
}

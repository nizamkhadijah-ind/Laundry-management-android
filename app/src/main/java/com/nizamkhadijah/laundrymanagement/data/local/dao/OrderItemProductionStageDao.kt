package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class OrderItemProductionStageDao {
    @Query(
        """
        SELECT * FROM order_item_production_stages
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
          AND (:stageCodeFilter IS NULL OR stage_code_snapshot = :stageCodeFilter)
        ORDER BY sequence_number ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listQueueSync(
        businessId: String,
        statusFilter: String?,
        stageCodeFilter: String?,
        limit: Int,
        offset: Int
    ): List<OrderItemProductionStageEntity>

    @Query(
        """
        SELECT * FROM order_item_production_stages
        WHERE business_id = :businessId
        ORDER BY sequence_number ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<OrderItemProductionStageEntity>

    @Query("SELECT * FROM order_item_production_stages WHERE business_id = :businessId AND order_id = :orderId ORDER BY sequence_number ASC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<OrderItemProductionStageEntity>

    @Query("SELECT * FROM order_item_production_stages WHERE business_id = :businessId AND order_item_id = :orderItemId ORDER BY sequence_number ASC")
    abstract fun listByOrderItemSync(businessId: String, orderItemId: String): List<OrderItemProductionStageEntity>

    @Query("SELECT * FROM order_item_production_stages WHERE business_id = :businessId AND id = :stageId LIMIT 1")
    abstract fun getByIdSync(businessId: String, stageId: String): OrderItemProductionStageEntity?

    @Query("SELECT * FROM order_item_production_stages WHERE business_id = :businessId AND order_item_id = :orderItemId AND stage_code_snapshot = :stageCode LIMIT 1")
    abstract fun getByItemAndCodeSync(businessId: String, orderItemId: String, stageCode: String): OrderItemProductionStageEntity?

    @Query("SELECT * FROM order_item_production_stages WHERE business_id = :businessId AND order_id = :orderId AND order_item_id = :orderItemId AND stage_code_snapshot = 'HANDED_OVER' LIMIT 1")
    abstract fun getHandedOverStageForItemSync(businessId: String, orderId: String, orderItemId: String): OrderItemProductionStageEntity?

    @Query("SELECT COUNT(*) FROM order_item_production_stages WHERE business_id = :businessId AND order_id = :orderId AND stage_code_snapshot != 'HANDED_OVER' AND is_required_snapshot = 1 AND status != 'COMPLETED'")
    abstract fun countIncompleteRequiredPreHandoverStagesSync(businessId: String, orderId: String): Int

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertAllSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        stages: List<OrderItemProductionStageEntity>
    ) {
        internalInsertAllSync(stages)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertAllSync(stages: List<OrderItemProductionStageEntity>)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateStageLifecycleSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        stageId: String,
        status: String,
        startedAt: Long?,
        completedAt: Long?,
        updatedAt: Long
    ): Int {
        return internalUpdateStageLifecycleSync(businessId, stageId, status, startedAt, completedAt, updatedAt)
    }

    @Query("UPDATE order_item_production_stages SET status = :status, started_at = :startedAt, completed_at = :completedAt, updated_at = :updatedAt WHERE business_id = :businessId AND id = :stageId")
    protected abstract fun internalUpdateStageLifecycleSync(
        businessId: String,
        stageId: String,
        status: String,
        startedAt: Long?,
        completedAt: Long?,
        updatedAt: Long
    ): Int
}

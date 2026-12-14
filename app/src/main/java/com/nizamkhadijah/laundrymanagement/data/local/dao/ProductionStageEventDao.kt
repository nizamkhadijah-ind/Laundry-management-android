package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEventEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class ProductionStageEventDao {
    @Query("SELECT * FROM production_stage_events WHERE business_id = :businessId AND order_id = :orderId ORDER BY created_at ASC, rowid ASC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<ProductionStageEventEntity>

    @Query("SELECT * FROM production_stage_events WHERE business_id = :businessId AND order_item_production_stage_id = :stageId ORDER BY created_at ASC, rowid ASC")
    abstract fun listByStageSync(businessId: String, stageId: String): List<ProductionStageEventEntity>

    fun listByOrderItemStageSync(businessId: String, stageId: String): List<ProductionStageEventEntity> =
        listByStageSync(businessId, stageId)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        event: ProductionStageEventEntity
    ) {
        internalInsertSync(event)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(event: ProductionStageEventEntity)
}

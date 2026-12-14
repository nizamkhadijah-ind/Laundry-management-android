package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class ProductionStageDao {
    @Query("SELECT * FROM production_stages WHERE business_id = :businessId AND workflow_id = :workflowId ORDER BY sequence_number ASC")
    abstract fun listByWorkflowSync(businessId: String, workflowId: String): List<ProductionStageEntity>

    @Query("SELECT * FROM production_stages WHERE business_id = :businessId AND workflow_id = :workflowId AND is_active = 1 ORDER BY sequence_number ASC")
    abstract fun listActiveByWorkflowSync(businessId: String, workflowId: String): List<ProductionStageEntity>

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertAllSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        stages: List<ProductionStageEntity>
    ) {
        internalInsertAllSync(stages)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertAllSync(stages: List<ProductionStageEntity>)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateIsActiveSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        workflowId: String,
        stageId: String,
        isActive: Int
    ): Int {
        return internalUpdateIsActiveSync(businessId, workflowId, stageId, isActive)
    }

    @Query("UPDATE production_stages SET is_active = :isActive WHERE business_id = :businessId AND workflow_id = :workflowId AND id = :stageId")
    protected abstract fun internalUpdateIsActiveSync(
        businessId: String,
        workflowId: String,
        stageId: String,
        isActive: Int
    ): Int
}

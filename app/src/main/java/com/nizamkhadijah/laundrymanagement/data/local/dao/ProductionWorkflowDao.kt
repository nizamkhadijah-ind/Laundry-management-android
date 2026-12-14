package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionWorkflowEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class ProductionWorkflowDao {
    @Query("SELECT * FROM production_workflows WHERE business_id = :businessId AND is_default = 1 AND status = 'ACTIVE' LIMIT 1")
    abstract fun getActiveDefaultSync(businessId: String): ProductionWorkflowEntity?

    @Query("SELECT COUNT(*) FROM order_item_production_stages WHERE business_id = :businessId AND workflow_id = :workflowId")
    abstract fun countSnapshotReferencesSync(businessId: String, workflowId: String): Int

    @Query("SELECT MAX(version_number) FROM production_workflows WHERE business_id = :businessId")
    abstract fun getMaxVersionNumberSync(businessId: String): Long?

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        workflow: ProductionWorkflowEntity
    ) {
        internalInsertSync(workflow)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(workflow: ProductionWorkflowEntity)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        workflow: ProductionWorkflowEntity
    ): Int {
        return internalUpdateSync(workflow)
    }

    @Update
    protected abstract fun internalUpdateSync(workflow: ProductionWorkflowEntity): Int
}

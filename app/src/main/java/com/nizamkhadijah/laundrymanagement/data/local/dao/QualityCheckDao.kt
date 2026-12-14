package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class QualityCheckDao {
    @Query("SELECT * FROM quality_checks WHERE business_id = :businessId AND idempotency_key = :idempotencyKey LIMIT 1")
    abstract fun getByIdempotencyKeySync(businessId: String, idempotencyKey: String): QualityCheckEntity?

    @Query("SELECT MAX(attempt_number) FROM quality_checks WHERE business_id = :businessId AND order_item_id = :orderItemId")
    abstract fun getMaxAttemptNumberSync(businessId: String, orderItemId: String): Long?

    @Query("SELECT * FROM quality_checks WHERE business_id = :businessId AND id = :checkId LIMIT 1")
    abstract fun getByIdSync(businessId: String, checkId: String): QualityCheckEntity?

    @Query("SELECT * FROM quality_checks WHERE business_id = :businessId AND order_id = :orderId ORDER BY attempt_number ASC, checked_at ASC, id ASC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<QualityCheckEntity>

    @Query("SELECT * FROM quality_checks WHERE business_id = :businessId AND order_item_id = :orderItemId ORDER BY attempt_number ASC, checked_at ASC, id ASC")
    abstract fun listByOrderItemSync(businessId: String, orderItemId: String): List<QualityCheckEntity>

    @Query("SELECT * FROM quality_checks WHERE business_id = :businessId AND order_item_id = :orderItemId ORDER BY attempt_number DESC LIMIT 1")
    abstract fun getLatestByOrderItemSync(businessId: String, orderItemId: String): QualityCheckEntity?

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        qc: QualityCheckEntity
    ) {
        internalInsertSync(qc)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(qc: QualityCheckEntity)
}

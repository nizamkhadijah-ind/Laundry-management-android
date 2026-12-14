package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverCancellationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class OrderHandoverCancellationDao {
    @Query(
        """
        SELECT * FROM order_handover_cancellations
        WHERE business_id = :businessId AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): OrderHandoverCancellationEntity?

    @Query(
        """
        SELECT * FROM order_handover_cancellations
        WHERE business_id = :businessId AND handover_id = :handoverId
        LIMIT 1
        """
    )
    abstract fun getByHandoverIdSync(
        businessId: String,
        handoverId: String
    ): OrderHandoverCancellationEntity?

    @Query("SELECT COUNT(*) FROM order_handover_cancellations WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        cancellation: OrderHandoverCancellationEntity
    ) {
        internalInsertSync(cancellation)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(cancellation: OrderHandoverCancellationEntity)
}

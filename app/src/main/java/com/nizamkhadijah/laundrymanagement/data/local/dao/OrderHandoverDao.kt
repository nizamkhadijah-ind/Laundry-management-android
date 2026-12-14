package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class OrderHandoverDao {
    @Query("SELECT * FROM order_handovers WHERE business_id = :businessId AND idempotency_key = :idempotencyKey LIMIT 1")
    abstract fun getByIdempotencyKeySync(businessId: String, idempotencyKey: String): OrderHandoverEntity?

    @Query("SELECT MAX(handover_number) FROM order_handovers WHERE business_id = :businessId AND order_id = :orderId")
    abstract fun getMaxHandoverNumberSync(businessId: String, orderId: String): Long?

    @Query("SELECT * FROM order_handovers WHERE business_id = :businessId AND id = :handoverId LIMIT 1")
    abstract fun getByIdSync(businessId: String, handoverId: String): OrderHandoverEntity?

    @Query("SELECT * FROM order_handovers WHERE business_id = :businessId AND order_id = :orderId ORDER BY handover_number ASC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<OrderHandoverEntity>

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        handover: OrderHandoverEntity
    ) {
        internalInsertSync(handover)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(handover: OrderHandoverEntity)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateHandoverStatusSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        handoverId: String,
        handoverStatus: String
    ): Int {
        return internalUpdateHandoverStatusSync(businessId, handoverId, handoverStatus)
    }

    @Query("UPDATE order_handovers SET handover_status = :handoverStatus WHERE business_id = :businessId AND id = :handoverId")
    protected abstract fun internalUpdateHandoverStatusSync(
        businessId: String,
        handoverId: String,
        handoverStatus: String
    ): Int
}

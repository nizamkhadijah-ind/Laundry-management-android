package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverItemEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

data class ItemHandoverTotal(
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String,
    @ColumnInfo(name = "total_handed_over")
    val totalHandedOver: Long
) {
    val totalQuantity: Long
        get() = totalHandedOver
}

@Dao
abstract class OrderHandoverItemDao {
    @Query("SELECT * FROM order_handover_items WHERE business_id = :businessId AND handover_id = :handoverId")
    abstract fun listByHandoverSync(businessId: String, handoverId: String): List<OrderHandoverItemEntity>

    @Query(
        """
        SELECT hi.order_item_id, SUM(hi.quantity_handed_over) as total_handed_over
        FROM order_handover_items hi
        INNER JOIN order_handovers h ON hi.handover_id = h.id AND hi.business_id = h.business_id
        WHERE hi.business_id = :businessId AND hi.order_id = :orderId AND h.handover_status != 'CANCELLED'
        GROUP BY hi.order_item_id
        """
    )
    abstract fun listActiveHandedOverTotalsByOrderSync(businessId: String, orderId: String): List<ItemHandoverTotal>

    fun sumActiveHandedOverByOrderSync(businessId: String, orderId: String): List<ItemHandoverTotal> =
        listActiveHandedOverTotalsByOrderSync(businessId, orderId)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertAllSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        items: List<OrderHandoverItemEntity>
    ) {
        internalInsertAllSync(items)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertAllSync(items: List<OrderHandoverItemEntity>)
}

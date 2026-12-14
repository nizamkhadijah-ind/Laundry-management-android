package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_handover_items",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderHandoverEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "handover_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c12_handover_items_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c12_handover_items_unique_item_per_handover",
            value = ["business_id", "order_id", "handover_id", "order_item_id"],
            unique = true
        ),
        Index(
            name = "idx_c12_handover_items_order_item",
            value = ["business_id", "order_id", "order_item_id"]
        ),
        Index(
            name = "idx_c12_handover_items_item",
            value = ["business_id", "order_item_id"]
        )
    ]
)
data class OrderHandoverItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "handover_id")
    val handoverId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String,
    @ColumnInfo(name = "quantity_handed_over")
    val quantityHandedOver: Long,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "production_stage_events",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemProductionStageEntity::class,
            parentColumns = ["business_id", "order_id", "order_item_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id", "order_item_production_stage_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "performed_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c4_stage_events_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_c4_stage_events_stage_created",
            value = ["business_id", "order_item_production_stage_id", "created_at", "id"]
        ),
        Index(
            name = "idx_c4_stage_events_order_item_stage_created",
            value = ["business_id", "order_id", "order_item_id", "order_item_production_stage_id", "created_at"]
        ),
        Index(
            name = "idx_c4_stage_events_performed_by",
            value = ["business_id", "performed_by_user_id"]
        )
    ]
)
data class ProductionStageEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String,
    @ColumnInfo(name = "order_item_production_stage_id")
    val orderItemProductionStageId: String,
    @ColumnInfo(name = "event_type")
    val eventType: String,
    @ColumnInfo(name = "previous_status")
    val previousStatus: String? = null,
    @ColumnInfo(name = "new_status")
    val newStatus: String,
    @ColumnInfo(name = "performed_by_user_id")
    val performedByUserId: String? = null,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

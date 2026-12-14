package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_handover_cancellations",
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
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "handover_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "cancelled_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c16_order_handover_cancellations_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c16_order_handover_cancellations_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "ux_c16_order_handover_cancellations_handover",
            value = ["business_id", "handover_id"],
            unique = true
        ),
        Index(
            name = "idx_c16_order_handover_cancellations_cancelled_by",
            value = ["business_id", "cancelled_by_user_id"]
        )
    ]
)
data class OrderHandoverCancellationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "handover_id")
    val handoverId: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "cancelled_by_user_id")
    val cancelledByUserId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

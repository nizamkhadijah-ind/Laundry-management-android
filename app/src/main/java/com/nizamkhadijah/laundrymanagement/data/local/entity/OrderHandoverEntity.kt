package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_handovers",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "handed_over_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c11_order_handovers_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c11_order_handovers_order_id_id",
            value = ["business_id", "order_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c11_order_handovers_order_number",
            value = ["business_id", "order_id", "handover_number"],
            unique = true
        ),
        Index(
            name = "ux_c11_order_handovers_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_c11_order_handovers_order_status_at",
            value = ["business_id", "order_id", "handover_status", "handed_over_at"]
        ),
        Index(
            name = "idx_c11_order_handovers_handed_over_by",
            value = ["business_id", "handed_over_by_user_id"]
        )
    ]
)
data class OrderHandoverEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "handover_number")
    val handoverNumber: Long,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "recipient_name")
    val recipientName: String? = null,
    @ColumnInfo(name = "recipient_relation")
    val recipientRelation: String? = null,
    @ColumnInfo(name = "handover_status")
    val handoverStatus: String,
    @ColumnInfo(name = "payment_override_used")
    val paymentOverrideUsed: Int,
    @ColumnInfo(name = "override_reason")
    val overrideReason: String? = null,
    @ColumnInfo(name = "handed_over_by_user_id")
    val handedOverByUserId: String,
    @ColumnInfo(name = "handed_over_at")
    val handedOverAt: Long,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

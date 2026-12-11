package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "orders",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "created_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(name = "ux_b_orders_business_id_id", value = ["business_id", "id"], unique = true),
        Index(name = "ux_b_orders_order_number", value = ["business_id", "order_number"], unique = true),
        Index(name = "ux_b_orders_idempotency_key", value = ["business_id", "idempotency_key"], unique = true),
        Index(
            name = "idx_b_orders_customer_created",
            value = ["business_id", "customer_id", "created_at", "id"],
            orders = [Index.Order.ASC, Index.Order.ASC, Index.Order.DESC, Index.Order.ASC]
        ),
        Index(
            name = "idx_b_orders_status_created",
            value = ["business_id", "order_status", "created_at", "id"],
            orders = [Index.Order.ASC, Index.Order.ASC, Index.Order.DESC, Index.Order.ASC]
        )
    ]
)
data class OrderEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "customer_id")
    val customerId: String,
    @ColumnInfo(name = "order_number")
    val orderNumber: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "order_status")
    val orderStatus: String,
    @ColumnInfo(name = "payment_status")
    val paymentStatus: String,
    @ColumnInfo(name = "subtotal")
    val subtotal: Long,
    @ColumnInfo(name = "discount_total")
    val discountTotal: Long,
    @ColumnInfo(name = "additional_fee_total")
    val additionalFeeTotal: Long,
    @ColumnInfo(name = "grand_total")
    val grandTotal: Long,
    @ColumnInfo(name = "estimated_completion_at")
    val estimatedCompletionAt: Long? = null,
    @ColumnInfo(name = "actual_completed_at")
    val actualCompletedAt: Long? = null,
    @ColumnInfo(name = "handed_over_at")
    val handedOverAt: Long? = null,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

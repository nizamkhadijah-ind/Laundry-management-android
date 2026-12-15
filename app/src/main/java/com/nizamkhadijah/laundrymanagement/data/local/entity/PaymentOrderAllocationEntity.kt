package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment_order_allocations",
    foreignKeys = [
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "payment_id"],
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
            childColumns = ["business_id", "requested_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "approved_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d4_payment_order_allocations_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d4_payment_order_allocations_payment_order",
            value = ["business_id", "payment_id", "order_id"],
            unique = true
        ),
        Index(
            name = "ix_payment_allocations_payment",
            value = ["business_id", "payment_id"]
        ),
        Index(
            name = "idx_d4_payment_order_allocations_order",
            value = ["business_id", "order_id"]
        ),
        Index(
            name = "idx_d4_payment_order_allocations_requested_by",
            value = ["business_id", "requested_by_user_id"]
        ),
        Index(
            name = "idx_d4_payment_order_allocations_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class PaymentOrderAllocationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "payment_id")
    val paymentId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "allocated_amount")
    val allocatedAmount: Long,
    @ColumnInfo(name = "allocation_status", defaultValue = "'CONFIRMED'")
    val allocationStatus: String = "CONFIRMED",
    @ColumnInfo(name = "approval_required", defaultValue = "0")
    val approvalRequired: Int = 0,
    @ColumnInfo(name = "requested_by_user_id")
    val requestedByUserId: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "approved_at")
    val approvedAt: Long? = null,
    @ColumnInfo(name = "approval_reason")
    val approvalReason: String? = null,
    @ColumnInfo(name = "reversal_reason")
    val reversalReason: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

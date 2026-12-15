package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "refunds",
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
            entity = PaymentMethodEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "refund_method_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "refund_account_id"],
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
            name = "ux_d12_refunds_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d12_refunds_refund_number",
            value = ["business_id", "refund_number"],
            unique = true
        ),
        Index(
            name = "idx_d12_refunds_payment",
            value = ["business_id", "payment_id"]
        ),
        Index(
            name = "idx_d12_refunds_order",
            value = ["business_id", "order_id"]
        ),
        Index(
            name = "idx_d12_refunds_method",
            value = ["business_id", "refund_method_id"]
        ),
        Index(
            name = "idx_d12_refunds_account",
            value = ["business_id", "refund_account_id"]
        ),
        Index(
            name = "idx_d12_refunds_requested_by",
            value = ["business_id", "requested_by_user_id"]
        ),
        Index(
            name = "idx_d12_refunds_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class RefundEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "refund_number")
    val refundNumber: String,
    @ColumnInfo(name = "payment_id")
    val paymentId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String? = null,
    @ColumnInfo(name = "refund_amount")
    val refundAmount: Long,
    @ColumnInfo(name = "refund_method_id")
    val refundMethodId: String,
    @ColumnInfo(name = "refund_account_id")
    val refundAccountId: String,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "refund_status")
    val refundStatus: String,
    @ColumnInfo(name = "requested_by_user_id")
    val requestedByUserId: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "paid_at")
    val paidAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

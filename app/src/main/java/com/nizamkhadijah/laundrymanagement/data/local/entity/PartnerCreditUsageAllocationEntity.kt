package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "partner_credit_usage_allocations",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PartnerCreditTransactionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "credit_transaction_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PartnerCreditLotEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "credit_lot_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_e15_credit_allocations_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_e15_credit_allocations_business_order",
            value = ["business_id", "order_id"],
            unique = true
        ),
        Index(
            name = "ux_e15_credit_allocations_business_transaction",
            value = ["business_id", "credit_transaction_id"],
            unique = true
        ),
        Index(
            name = "idx_e15_credit_allocations_credit_lot",
            value = ["business_id", "credit_lot_id"]
        )
    ]
)
data class PartnerCreditUsageAllocationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "credit_transaction_id")
    val creditTransactionId: String,
    @ColumnInfo(name = "credit_lot_id")
    val creditLotId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "credits_used")
    val creditsUsed: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

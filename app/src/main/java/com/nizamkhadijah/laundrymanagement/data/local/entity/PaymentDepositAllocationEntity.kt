package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment_deposit_allocations",
    foreignKeys = [
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "payment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerDepositTransactionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "deposit_transaction_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION,
            deferred = true
        )
    ],
    indices = [
        Index(
            name = "ux_d5_payment_deposit_allocations_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d5_payment_deposit_allocations_payment_deposit_tx",
            value = ["business_id", "payment_id", "deposit_transaction_id"],
            unique = true
        ),
        Index(
            name = "ux_d5_deposit_transaction_once",
            value = ["business_id", "deposit_transaction_id"],
            unique = true
        ),
        Index(
            name = "idx_d5_payment_deposit_allocations_payment",
            value = ["business_id", "payment_id"]
        )
    ]
)
data class PaymentDepositAllocationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "payment_id")
    val paymentId: String,
    @ColumnInfo(name = "deposit_transaction_id")
    val depositTransactionId: String,
    @ColumnInfo(name = "allocated_amount")
    val allocatedAmount: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

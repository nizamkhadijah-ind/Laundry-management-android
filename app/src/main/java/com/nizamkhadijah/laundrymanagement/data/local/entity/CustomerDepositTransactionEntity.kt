package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customer_deposit_transactions",
    foreignKeys = [
        ForeignKey(
            entity = CustomerDepositEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "deposit_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "source_payment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "source_order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerDepositTransactionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "reference_transaction_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PaymentSettlementEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "settlement_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerDepositTransferEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "deposit_transfer_id"],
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
        Index(
            name = "ux_d16_customer_deposit_transactions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ix_deposit_ledger_time",
            value = ["business_id", "deposit_id", "created_at"]
        ),
        Index(
            name = "ux_d16_topup_payment_deposit",
            value = ["business_id", "source_payment_id", "deposit_id"],
            unique = true
        ),
        Index(
            name = "ux_d16_reversal_once",
            value = ["business_id", "reference_transaction_id"],
            unique = true
        ),
        Index(
            name = "idx_d16_source_order",
            value = ["business_id", "source_order_id"]
        ),
        Index(
            name = "idx_d16_settlement",
            value = ["business_id", "settlement_id"]
        ),
        Index(
            name = "idx_d16_deposit_transfer",
            value = ["business_id", "deposit_transfer_id"]
        ),
        Index(
            name = "idx_d16_created_by",
            value = ["business_id", "created_by_user_id"]
        )
    ]
)
data class CustomerDepositTransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "deposit_id")
    val depositId: String,
    @ColumnInfo(name = "transaction_type")
    val transactionType: String,
    @ColumnInfo(name = "direction")
    val direction: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "source_payment_id")
    val sourcePaymentId: String? = null,
    @ColumnInfo(name = "source_order_id")
    val sourceOrderId: String? = null,
    @ColumnInfo(name = "reference_transaction_id")
    val referenceTransactionId: String? = null,
    @ColumnInfo(name = "settlement_id")
    val settlementId: String? = null,
    @ColumnInfo(name = "deposit_transfer_id")
    val depositTransferId: String? = null,
    @ColumnInfo(name = "reason")
    val reason: String? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

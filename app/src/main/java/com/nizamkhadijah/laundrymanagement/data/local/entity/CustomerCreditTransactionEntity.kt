package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customer_credit_transactions",
    foreignKeys = [
        ForeignKey(
            entity = CustomerCreditEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "credit_id"],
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
            entity = CustomerCreditTransactionEntity::class,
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
            entity = CustomerCreditTransferEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "credit_transfer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "created_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d19_customer_credit_transactions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ix_credit_ledger_time",
            value = ["business_id", "credit_id", "created_at"]
        ),
        Index(
            name = "ux_d19_topup_payment_credit",
            value = ["business_id", "source_payment_id", "credit_id"],
            unique = true
        ),
        Index(
            name = "ux_d19_reversal_once",
            value = ["business_id", "reference_transaction_id"],
            unique = true
        ),
        Index(
            name = "idx_d19_source_order",
            value = ["business_id", "source_order_id"]
        ),
        Index(
            name = "idx_d19_settlement",
            value = ["business_id", "settlement_id"]
        ),
        Index(
            name = "idx_d19_credit_transfer",
            value = ["business_id", "credit_transfer_id"]
        ),
        Index(
            name = "idx_d19_created_by",
            value = ["business_id", "created_by_user_id"]
        )
    ]
)
data class CustomerCreditTransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "credit_id")
    val creditId: String,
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
    @ColumnInfo(name = "credit_transfer_id")
    val creditTransferId: String? = null,
    @ColumnInfo(name = "reason")
    val reason: String? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "financial_transactions",
    foreignKeys = [
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "payment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = ExpensePaymentAllocationEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "expense_payment_allocation_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = RefundEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "refund_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = AccountTransferEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "account_transfer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = AccountAdjustmentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "account_adjustment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OwnerFundingTransactionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "owner_funding_transaction_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d7_financial_transactions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d7_financial_transactions_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "ux_financial_transactions_payment",
            value = ["business_id", "payment_id"],
            unique = true
        ),
        Index(
            name = "ux_financial_transactions_expense_allocation",
            value = ["business_id", "expense_payment_allocation_id"],
            unique = true
        ),
        Index(
            name = "ux_financial_transactions_refund",
            value = ["business_id", "refund_id"],
            unique = true
        ),
        Index(
            name = "ux_financial_transactions_transfer",
            value = ["business_id", "account_transfer_id"],
            unique = true
        ),
        Index(
            name = "ux_financial_transactions_adjustment",
            value = ["business_id", "account_adjustment_id"],
            unique = true
        ),
        Index(
            name = "ux_financial_transactions_owner_funding",
            value = ["business_id", "owner_funding_transaction_id"],
            unique = true
        )
    ]
)
data class FinancialTransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "transaction_type")
    val transactionType: String,
    @ColumnInfo(name = "payment_id")
    val paymentId: String? = null,
    @ColumnInfo(name = "expense_payment_allocation_id")
    val expensePaymentAllocationId: String? = null,
    @ColumnInfo(name = "refund_id")
    val refundId: String? = null,
    @ColumnInfo(name = "supplier_payment_id")
    val supplierPaymentId: String? = null,
    @ColumnInfo(name = "account_transfer_id")
    val accountTransferId: String? = null,
    @ColumnInfo(name = "account_adjustment_id")
    val accountAdjustmentId: String? = null,
    @ColumnInfo(name = "owner_funding_transaction_id")
    val ownerFundingTransactionId: String? = null,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "direction")
    val direction: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

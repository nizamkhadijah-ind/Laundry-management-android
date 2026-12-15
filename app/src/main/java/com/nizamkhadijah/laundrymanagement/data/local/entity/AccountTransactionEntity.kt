package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "account_transactions",
    foreignKeys = [
        ForeignKey(
            entity = FinancialTransactionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "financial_transaction_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "financial_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d8_account_transactions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d8_account_transactions_ft_account",
            value = ["business_id", "financial_transaction_id", "financial_account_id"],
            unique = true
        ),
        Index(
            name = "ix_account_transactions_account_time",
            value = ["business_id", "financial_account_id", "created_at"]
        )
    ]
)
data class AccountTransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "financial_transaction_id")
    val financialTransactionId: String,
    @ColumnInfo(name = "financial_account_id")
    val financialAccountId: String,
    @ColumnInfo(name = "direction")
    val direction: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "balance_after")
    val balanceAfter: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

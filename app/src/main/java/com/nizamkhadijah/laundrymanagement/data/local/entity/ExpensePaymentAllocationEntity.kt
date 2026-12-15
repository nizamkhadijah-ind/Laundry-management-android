package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "expense_payment_allocations",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "expense_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "financial_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PaymentMethodEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "payment_method_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "paid_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d11_expense_payment_allocations_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_d11_expense_payment_allocations_expense",
            value = ["business_id", "expense_id"]
        ),
        Index(
            name = "idx_d11_expense_payment_allocations_account",
            value = ["business_id", "financial_account_id"]
        ),
        Index(
            name = "idx_d11_expense_payment_allocations_method",
            value = ["business_id", "payment_method_id"]
        ),
        Index(
            name = "idx_d11_expense_payment_allocations_paid_by",
            value = ["business_id", "paid_by_user_id"]
        )
    ]
)
data class ExpensePaymentAllocationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "expense_id")
    val expenseId: String,
    @ColumnInfo(name = "financial_account_id")
    val financialAccountId: String,
    @ColumnInfo(name = "payment_method_id")
    val paymentMethodId: String,
    @ColumnInfo(name = "paid_amount")
    val paidAmount: Long,
    @ColumnInfo(name = "payment_reference")
    val paymentReference: String? = null,
    @ColumnInfo(name = "paid_by_user_id")
    val paidByUserId: String,
    @ColumnInfo(name = "paid_at")
    val paidAt: Long,
    @ColumnInfo(name = "payment_status")
    val paymentStatus: String
)

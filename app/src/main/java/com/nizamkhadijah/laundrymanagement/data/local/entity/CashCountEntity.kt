package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cash_counts",
    foreignKeys = [
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "financial_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "counted_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "approved_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = AccountAdjustmentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "account_adjustment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d23_cash_counts_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d23_cash_counts_cash_count_number",
            value = ["business_id", "cash_count_number"],
            unique = true
        ),
        Index(
            name = "ux_cash_counts_adjustment",
            value = ["business_id", "account_adjustment_id"],
            unique = true
        ),
        Index(
            name = "idx_d23_cash_counts_financial_account",
            value = ["business_id", "financial_account_id"]
        ),
        Index(
            name = "idx_d23_cash_counts_counted_by",
            value = ["business_id", "counted_by_user_id"]
        ),
        Index(
            name = "idx_d23_cash_counts_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class CashCountEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "cash_count_number")
    val cashCountNumber: String,
    @ColumnInfo(name = "financial_account_id")
    val financialAccountId: String,
    @ColumnInfo(name = "ledger_balance_snapshot")
    val ledgerBalanceSnapshot: Long,
    @ColumnInfo(name = "physical_amount")
    val physicalAmount: Long,
    @ColumnInfo(name = "variance_amount")
    val varianceAmount: Long,
    @ColumnInfo(name = "counted_by_user_id")
    val countedByUserId: String,
    @ColumnInfo(name = "counted_at")
    val countedAt: Long,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "evidence_reference")
    val evidenceReference: String? = null,
    @ColumnInfo(name = "count_status")
    val countStatus: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "approved_at")
    val approvedAt: Long? = null,
    @ColumnInfo(name = "account_adjustment_id")
    val accountAdjustmentId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

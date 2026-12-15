package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "account_adjustments",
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
            name = "ux_d8a_account_adjustments_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d8a_account_adjustments_adjustment_number",
            value = ["business_id", "adjustment_number"],
            unique = true
        ),
        Index(
            name = "idx_d8a_account_adjustments_account",
            value = ["business_id", "financial_account_id"]
        ),
        Index(
            name = "idx_d8a_account_adjustments_requested_by",
            value = ["business_id", "requested_by_user_id"]
        ),
        Index(
            name = "idx_d8a_account_adjustments_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class AccountAdjustmentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "adjustment_number")
    val adjustmentNumber: String,
    @ColumnInfo(name = "financial_account_id")
    val financialAccountId: String,
    @ColumnInfo(name = "direction")
    val direction: String,
    @ColumnInfo(name = "adjustment_category")
    val adjustmentCategory: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "evidence_reference")
    val evidenceReference: String? = null,
    @ColumnInfo(name = "adjustment_status")
    val adjustmentStatus: String,
    @ColumnInfo(name = "requested_by_user_id")
    val requestedByUserId: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "approved_at")
    val approvedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

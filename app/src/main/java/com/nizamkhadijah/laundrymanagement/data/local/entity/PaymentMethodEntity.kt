package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment_methods",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "default_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d2_payment_methods_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d2_payment_methods_method_code",
            value = ["business_id", "method_code"],
            unique = true
        ),
        Index(
            name = "idx_d2_payment_methods_default_account",
            value = ["business_id", "default_account_id"]
        )
    ]
)
data class PaymentMethodEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "method_code")
    val methodCode: String,
    @ColumnInfo(name = "method_name")
    val methodName: String,
    @ColumnInfo(name = "method_type")
    val methodType: String,
    @ColumnInfo(name = "requires_manual_confirmation")
    val requiresManualConfirmation: Int,
    @ColumnInfo(name = "default_account_id")
    val defaultAccountId: String? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

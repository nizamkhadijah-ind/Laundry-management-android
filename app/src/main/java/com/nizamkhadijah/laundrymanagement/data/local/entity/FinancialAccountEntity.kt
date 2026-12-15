package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "financial_accounts",
    foreignKeys = [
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
            name = "ux_d1_financial_accounts_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d1_financial_accounts_account_code",
            value = ["business_id", "account_code"],
            unique = true
        ),
        Index(
            name = "ux_financial_accounts_default_active",
            value = ["business_id"],
            unique = true
        )
    ]
)
data class FinancialAccountEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "account_code")
    val accountCode: String,
    @ColumnInfo(name = "account_name")
    val accountName: String,
    @ColumnInfo(name = "account_type")
    val accountType: String,
    @ColumnInfo(name = "provider_name")
    val providerName: String? = null,
    @ColumnInfo(name = "account_number_masked")
    val accountNumberMasked: String? = null,
    @ColumnInfo(name = "opening_balance")
    val openingBalance: Long,
    @ColumnInfo(name = "is_default")
    val isDefault: Int,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "account_transfers",
    foreignKeys = [
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "from_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "to_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "transferred_by"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d21_account_transfers_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d21_account_transfers_transfer_number",
            value = ["business_id", "transfer_number"],
            unique = true
        ),
        Index(
            name = "ux_d21_account_transfers_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_d21_account_transfers_from_account",
            value = ["business_id", "from_account_id"]
        ),
        Index(
            name = "idx_d21_account_transfers_to_account",
            value = ["business_id", "to_account_id"]
        ),
        Index(
            name = "idx_d21_account_transfers_transferred_by",
            value = ["business_id", "transferred_by"]
        )
    ]
)
data class AccountTransferEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "transfer_number")
    val transferNumber: String,
    @ColumnInfo(name = "from_account_id")
    val fromAccountId: String,
    @ColumnInfo(name = "to_account_id")
    val toAccountId: String,
    @ColumnInfo(name = "transfer_amount")
    val transferAmount: Long,
    @ColumnInfo(name = "transfer_fee", defaultValue = "0")
    val transferFee: Long = 0L,
    @ColumnInfo(name = "transfer_status")
    val transferStatus: String,
    @ColumnInfo(name = "transfer_reference")
    val transferReference: String? = null,
    @ColumnInfo(name = "transfer_reason")
    val transferReason: String? = null,
    @ColumnInfo(name = "transferred_by")
    val transferredBy: String,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

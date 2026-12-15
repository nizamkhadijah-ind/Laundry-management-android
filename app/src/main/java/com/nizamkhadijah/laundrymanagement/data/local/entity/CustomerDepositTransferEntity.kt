package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customer_deposit_transfers",
    foreignKeys = [
        ForeignKey(
            entity = CustomerDepositEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "source_deposit_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerDepositEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "destination_deposit_id"],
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
            name = "ux_d17_customer_deposit_transfers_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d17_customer_deposit_transfers_transfer_number",
            value = ["business_id", "transfer_number"],
            unique = true
        ),
        Index(
            name = "ux_d17_customer_deposit_transfers_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_d17_customer_deposit_transfers_source",
            value = ["business_id", "source_deposit_id"]
        ),
        Index(
            name = "idx_d17_customer_deposit_transfers_destination",
            value = ["business_id", "destination_deposit_id"]
        ),
        Index(
            name = "idx_d17_customer_deposit_transfers_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class CustomerDepositTransferEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "transfer_number")
    val transferNumber: String,
    @ColumnInfo(name = "source_deposit_id")
    val sourceDepositId: String,
    @ColumnInfo(name = "destination_deposit_id")
    val destinationDepositId: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "transfer_status")
    val transferStatus: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customer_credit_transfers",
    foreignKeys = [
        ForeignKey(
            entity = CustomerCreditEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "source_credit_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerCreditEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "destination_credit_id"],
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
            name = "ux_d19a_customer_credit_transfers_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d19a_customer_credit_transfers_transfer_number",
            value = ["business_id", "transfer_number"],
            unique = true
        ),
        Index(
            name = "ux_d19a_customer_credit_transfers_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_d19a_customer_credit_transfers_source",
            value = ["business_id", "source_credit_id"]
        ),
        Index(
            name = "idx_d19a_customer_credit_transfers_destination",
            value = ["business_id", "destination_credit_id"]
        ),
        Index(
            name = "idx_d19a_customer_credit_transfers_requested_by",
            value = ["business_id", "requested_by_user_id"]
        ),
        Index(
            name = "idx_d19a_customer_credit_transfers_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class CustomerCreditTransferEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "transfer_number")
    val transferNumber: String,
    @ColumnInfo(name = "source_credit_id")
    val sourceCreditId: String,
    @ColumnInfo(name = "destination_credit_id")
    val destinationCreditId: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "transfer_status")
    val transferStatus: String,
    @ColumnInfo(name = "requested_by_user_id")
    val requestedByUserId: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

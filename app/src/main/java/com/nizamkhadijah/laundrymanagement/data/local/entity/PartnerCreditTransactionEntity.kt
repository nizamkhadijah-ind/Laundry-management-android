package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "partner_credit_transactions",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PerfumePartnerProfileEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "partner_profile_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PartnerCreditLotEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "credit_lot_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "source_order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PartnerCreditTransactionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "reference_transaction_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_e14_credit_transactions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_e14_credit_transactions_use_source_order",
            value = ["business_id", "source_order_id"],
            unique = true
        ),
        Index(
            name = "idx_e14_credit_transactions_partner_created",
            value = ["business_id", "partner_profile_id", "created_at", "id"]
        ),
        Index(
            name = "idx_e14_credit_transactions_credit_lot",
            value = ["business_id", "credit_lot_id"]
        ),
        Index(
            name = "idx_e14_credit_transactions_reference",
            value = ["business_id", "reference_transaction_id"]
        )
    ]
)
data class PartnerCreditTransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "partner_profile_id")
    val partnerProfileId: String,
    @ColumnInfo(name = "credit_lot_id")
    val creditLotId: String? = null,
    @ColumnInfo(name = "transaction_type")
    val transactionType: String,
    @ColumnInfo(name = "direction")
    val direction: String,
    @ColumnInfo(name = "credits")
    val credits: Long,
    @ColumnInfo(name = "source_order_id")
    val sourceOrderId: String? = null,
    @ColumnInfo(name = "reference_transaction_id")
    val referenceTransactionId: String? = null,
    @ColumnInfo(name = "central_approval_id")
    val centralApprovalId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

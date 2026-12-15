package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payments",
    foreignKeys = [
        ForeignKey(
            entity = PaymentSettlementEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "settlement_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "payer_customer_id"],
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
            entity = FinancialAccountEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "financial_account_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "confirmed_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "received_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d3_payments_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d3_payments_payment_number",
            value = ["business_id", "payment_number"],
            unique = true
        ),
        Index(
            name = "ux_d3_payments_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_d3_payments_settlement",
            value = ["business_id", "settlement_id"]
        ),
        Index(
            name = "idx_d3_payments_payer_customer",
            value = ["business_id", "payer_customer_id"]
        ),
        Index(
            name = "idx_d3_payments_payment_method",
            value = ["business_id", "payment_method_id"]
        ),
        Index(
            name = "idx_d3_payments_financial_account",
            value = ["business_id", "financial_account_id"]
        ),
        Index(
            name = "idx_d3_payments_confirmed_by",
            value = ["business_id", "confirmed_by_user_id"]
        ),
        Index(
            name = "idx_d3_payments_received_by",
            value = ["business_id", "received_by_user_id"]
        )
    ]
)
data class PaymentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "payment_number")
    val paymentNumber: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "settlement_id")
    val settlementId: String,
    @ColumnInfo(name = "payer_customer_id")
    val payerCustomerId: String? = null,
    @ColumnInfo(name = "payment_method_id")
    val paymentMethodId: String,
    @ColumnInfo(name = "financial_account_id")
    val financialAccountId: String,
    @ColumnInfo(name = "payer_name")
    val payerName: String? = null,
    @ColumnInfo(name = "payer_type")
    val payerType: String,
    @ColumnInfo(name = "received_amount")
    val receivedAmount: Long,
    @ColumnInfo(name = "change_amount")
    val changeAmount: Long,
    @ColumnInfo(name = "net_received_amount")
    val netReceivedAmount: Long,
    @ColumnInfo(name = "payment_status")
    val paymentStatus: String,
    @ColumnInfo(name = "reference_number")
    val referenceNumber: String? = null,
    @ColumnInfo(name = "confirmed_by_user_id")
    val confirmedByUserId: String? = null,
    @ColumnInfo(name = "confirmed_at")
    val confirmedAt: Long? = null,
    @ColumnInfo(name = "received_by_user_id")
    val receivedByUserId: String,
    @ColumnInfo(name = "received_at")
    val receivedAt: Long,
    @ColumnInfo(name = "notes")
    val notes: String? = null
)

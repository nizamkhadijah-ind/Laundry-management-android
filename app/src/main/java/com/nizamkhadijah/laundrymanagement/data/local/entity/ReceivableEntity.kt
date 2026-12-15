package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receivables",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_d13_receivables_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_d13_receivables_receivable_number",
            value = ["business_id", "receivable_number"],
            unique = true
        ),
        Index(
            name = "idx_d13_receivables_customer",
            value = ["business_id", "customer_id"]
        ),
        Index(
            name = "idx_d13_receivables_order",
            value = ["business_id", "order_id"]
        )
    ]
)
data class ReceivableEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "customer_id")
    val customerId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String? = null,
    @ColumnInfo(name = "receivable_number")
    val receivableNumber: String,
    @ColumnInfo(name = "original_amount")
    val originalAmount: Long,
    @ColumnInfo(name = "outstanding_amount")
    val outstandingAmount: Long,
    @ColumnInfo(name = "due_date")
    val dueDate: Long? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

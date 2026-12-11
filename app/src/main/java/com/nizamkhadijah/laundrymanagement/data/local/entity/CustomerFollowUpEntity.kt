package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customer_follow_ups",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "assigned_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(name = "ux_b_customer_follow_ups_business_id_id", value = ["business_id", "id"], unique = true),
        Index(
            name = "idx_b_customer_follow_ups_customer_created",
            value = ["business_id", "customer_id", "created_at", "id"],
            orders = [Index.Order.ASC, Index.Order.ASC, Index.Order.DESC, Index.Order.ASC]
        ),
        Index(name = "idx_b_customer_follow_ups_pending_due", value = ["business_id", "status", "due_at", "id"]),
        Index(name = "idx_b_customer_follow_ups_assigned_due", value = ["business_id", "assigned_user_id", "status", "due_at"])
    ]
)
data class CustomerFollowUpEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "customer_id")
    val customerId: String,
    @ColumnInfo(name = "follow_up_type")
    val followUpType: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "due_at")
    val dueAt: Long? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "assigned_user_id")
    val assignedUserId: String? = null,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "cancelled_at")
    val cancelledAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

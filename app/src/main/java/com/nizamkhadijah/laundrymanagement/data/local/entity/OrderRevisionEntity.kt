package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_revisions",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "created_by_user_id"],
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
        Index(name = "ux_b_order_revisions_business_id_id", value = ["business_id", "id"], unique = true),
        Index(
            name = "ux_b_order_revisions_order_revision",
            value = ["business_id", "order_id", "revision_number"],
            unique = true
        )
    ]
)
data class OrderRevisionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "revision_number")
    val revisionNumber: Int,
    @ColumnInfo(name = "revision_type")
    val revisionType: String,
    @ColumnInfo(name = "before_snapshot")
    val beforeSnapshot: String,
    @ColumnInfo(name = "after_snapshot")
    val afterSnapshot: String,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

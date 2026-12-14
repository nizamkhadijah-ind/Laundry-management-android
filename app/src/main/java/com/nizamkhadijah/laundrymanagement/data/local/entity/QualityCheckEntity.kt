package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "quality_checks",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "checked_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c7_quality_checks_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c7_quality_checks_order_item_id_id",
            value = ["business_id", "order_id", "order_item_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c7_quality_checks_item_attempt",
            value = ["business_id", "order_item_id", "attempt_number"],
            unique = true
        ),
        Index(
            name = "ux_c7_quality_checks_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_c7_quality_checks_item_checked_at",
            value = ["business_id", "order_item_id", "checked_at"]
        ),
        Index(
            name = "idx_c7_quality_checks_checked_by",
            value = ["business_id", "checked_by_user_id"]
        )
    ]
)
data class QualityCheckEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String,
    @ColumnInfo(name = "attempt_number")
    val attemptNumber: Long,
    @ColumnInfo(name = "check_status")
    val checkStatus: String,
    @ColumnInfo(name = "checked_by_user_id")
    val checkedByUserId: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "checked_at")
    val checkedAt: Long,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

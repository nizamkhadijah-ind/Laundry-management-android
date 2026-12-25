package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Canonical G13 `communication_logs`.
 * Note: `promotion_communication_id` remains nullable and MUST stay NULL until E26
 * (`promotion_communications`) is implemented in a future milestone (no FK declared yet).
 */
@Entity(
    tableName = "communication_logs",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = MessageTemplateEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "message_template_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "prepared_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g13_communication_logs_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ix_communication_customer_time",
            value = ["business_id", "customer_id", "prepared_at"]
        ),
        Index(
            name = "idx_g13_communication_logs_template",
            value = ["business_id", "message_template_id"]
        ),
        Index(
            name = "idx_g13_communication_logs_prepared_by",
            value = ["business_id", "prepared_by_user_id"]
        ),
        Index(
            name = "idx_g13_communication_logs_status_time",
            value = ["business_id", "status", "prepared_at"]
        )
    ]
)
data class CommunicationLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "customer_id")
    val customerId: String? = null,
    @ColumnInfo(name = "message_template_id")
    val messageTemplateId: String? = null,
    @ColumnInfo(name = "promotion_communication_id")
    val promotionCommunicationId: String? = null,
    @ColumnInfo(name = "channel")
    val channel: String,
    @ColumnInfo(name = "message_category")
    val messageCategory: String,
    @ColumnInfo(name = "message_snapshot")
    val messageSnapshot: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "prepared_by_user_id")
    val preparedByUserId: String? = null,
    @ColumnInfo(name = "prepared_at")
    val preparedAt: Long,
    @ColumnInfo(name = "opened_at")
    val openedAt: Long? = null,
    @ColumnInfo(name = "confirmed_sent_at")
    val confirmedSentAt: Long? = null
)

package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reminder_instances",
    foreignKeys = [
        ForeignKey(
            entity = ReminderRuleEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "reminder_rule_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "target_order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "target_payment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g8_reminder_instances_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ix_reminder_instances_due",
            value = ["business_id", "status", "scheduled_at"]
        ),
        Index(
            name = "idx_g8_reminder_instances_rule",
            value = ["business_id", "reminder_rule_id"]
        ),
        Index(
            name = "idx_g8_reminder_instances_order",
            value = ["business_id", "target_order_id"]
        ),
        Index(
            name = "idx_g8_reminder_instances_payment",
            value = ["business_id", "target_payment_id"]
        ),
        Index(
            name = "idx_g8_reminder_instances_entity",
            value = ["business_id", "target_entity_type", "target_entity_id"]
        ),
        Index(
            name = "ux_g8_reminder_order_repeat",
            value = ["business_id", "reminder_rule_id", "target_order_id", "repeat_number"],
            unique = true
        ),
        Index(
            name = "ux_g8_reminder_payment_repeat",
            value = ["business_id", "reminder_rule_id", "target_payment_id", "repeat_number"],
            unique = true
        ),
        Index(
            name = "ux_g8_reminder_entity_repeat",
            value = ["business_id", "reminder_rule_id", "target_entity_type", "target_entity_id", "repeat_number"],
            unique = true
        )
    ]
)
data class ReminderInstanceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "reminder_rule_id")
    val reminderRuleId: String,
    @ColumnInfo(name = "target_order_id")
    val targetOrderId: String? = null,
    @ColumnInfo(name = "target_payment_id")
    val targetPaymentId: String? = null,
    @ColumnInfo(name = "target_entity_type")
    val targetEntityType: String? = null,
    @ColumnInfo(name = "target_entity_id")
    val targetEntityId: String? = null,
    @ColumnInfo(name = "scheduled_at")
    val scheduledAt: Long,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "repeat_number")
    val repeatNumber: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

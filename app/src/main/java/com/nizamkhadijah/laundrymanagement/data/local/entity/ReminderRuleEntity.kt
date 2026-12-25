package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reminder_rules",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g7_reminder_rules_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g7_reminder_rules_business_code",
            value = ["business_id", "rule_code"],
            unique = true
        ),
        Index(
            name = "idx_g7_reminder_rules_business_enabled",
            value = ["business_id", "is_enabled", "target_type"]
        )
    ]
)
data class ReminderRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "rule_code")
    val ruleCode: String,
    @ColumnInfo(name = "rule_name")
    val ruleName: String,
    @ColumnInfo(name = "target_type")
    val targetType: String,
    @ColumnInfo(name = "trigger_type")
    val triggerType: String,
    @ColumnInfo(name = "delay_minutes")
    val delayMinutes: Long,
    @ColumnInfo(name = "repeat_interval_minutes")
    val repeatIntervalMinutes: Long? = null,
    @ColumnInfo(name = "maximum_repeats")
    val maximumRepeats: Int? = null,
    @ColumnInfo(name = "is_enabled")
    val isEnabled: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

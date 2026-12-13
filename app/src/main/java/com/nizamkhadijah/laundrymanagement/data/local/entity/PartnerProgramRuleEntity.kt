package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "partner_program_rules",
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
            name = "ux_e12_program_rules_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_e12_program_rules_business_central_version",
            value = ["business_id", "central_rule_id", "rule_version"],
            unique = true
        ),
        Index(
            name = "idx_e12_program_rules_lookup",
            value = ["business_id", "rule_type", "effective_from", "effective_until"]
        )
    ]
)
data class PartnerProgramRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "central_rule_id")
    val centralRuleId: String,
    @ColumnInfo(name = "rule_version")
    val ruleVersion: Long,
    @ColumnInfo(name = "rule_type")
    val ruleType: String,
    @ColumnInfo(name = "rule_config")
    val ruleConfig: String,
    @ColumnInfo(name = "effective_from")
    val effectiveFrom: Long,
    @ColumnInfo(name = "effective_until")
    val effectiveUntil: Long? = null,
    @ColumnInfo(name = "synced_at")
    val syncedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "message_templates",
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
            name = "ux_g12_message_templates_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g12_message_templates_business_code",
            value = ["business_id", "template_code"],
            unique = true
        ),
        Index(
            name = "idx_g12_message_templates_category_status",
            value = ["business_id", "message_category", "status"]
        )
    ]
)
data class MessageTemplateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "template_code")
    val templateCode: String,
    @ColumnInfo(name = "template_name")
    val templateName: String,
    @ColumnInfo(name = "message_category")
    val messageCategory: String,
    @ColumnInfo(name = "message_content")
    val messageContent: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

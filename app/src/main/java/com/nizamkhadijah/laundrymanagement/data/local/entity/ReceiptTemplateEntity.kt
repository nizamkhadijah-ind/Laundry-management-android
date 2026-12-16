package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receipt_templates",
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
            name = "ux_g4_receipt_templates_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_g4_receipt_templates_business_type_status",
            value = ["business_id", "document_type", "status"],
            unique = false
        ),
        Index(
            name = "ux_receipt_template_default_active",
            value = ["business_id", "document_type"],
            unique = true
        )
    ]
)
data class ReceiptTemplateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "template_name")
    val templateName: String,
    @ColumnInfo(name = "document_type")
    val documentType: String,
    @ColumnInfo(name = "is_default")
    val isDefault: Int,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

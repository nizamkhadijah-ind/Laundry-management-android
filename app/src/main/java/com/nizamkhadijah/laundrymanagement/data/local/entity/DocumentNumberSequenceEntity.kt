package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "document_number_sequences",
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
            name = "ux_g3_sequences_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g3_sequences_business_type_period",
            value = ["business_id", "document_type", "period_key"],
            unique = true
        )
    ]
)
data class DocumentNumberSequenceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "document_type")
    val documentType: String,
    @ColumnInfo(name = "period_key")
    val periodKey: String,
    @ColumnInfo(name = "prefix")
    val prefix: String? = null,
    @ColumnInfo(name = "next_number", defaultValue = "1")
    val nextNumber: Long = 1L,
    @ColumnInfo(name = "padding_length")
    val paddingLength: Int,
    @ColumnInfo(name = "reset_policy")
    val resetPolicy: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

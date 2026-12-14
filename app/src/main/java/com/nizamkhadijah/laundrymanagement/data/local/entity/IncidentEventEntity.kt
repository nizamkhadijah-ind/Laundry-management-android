package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "incident_events",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = IncidentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "incident_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "performed_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c14_incident_events_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_c14_incident_events_incident_created",
            value = ["business_id", "incident_id", "created_at", "id"]
        ),
        Index(
            name = "idx_c14_incident_events_performed_by",
            value = ["business_id", "performed_by_user_id"]
        )
    ]
)
data class IncidentEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "incident_id")
    val incidentId: String,
    @ColumnInfo(name = "event_type")
    val eventType: String,
    @ColumnInfo(name = "previous_status")
    val previousStatus: String? = null,
    @ColumnInfo(name = "new_status")
    val newStatus: String? = null,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "decision_type")
    val decisionType: String? = null,
    @ColumnInfo(name = "performed_by_user_id")
    val performedByUserId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

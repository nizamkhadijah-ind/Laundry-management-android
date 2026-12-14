package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "task_assignees",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "task_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "assigned_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c6_task_assignees_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c6_task_assignees_active",
            value = ["business_id", "task_id", "user_id"],
            unique = true
        ),
        Index(
            name = "idx_c6_task_assignees_user_status",
            value = ["business_id", "user_id", "status"]
        ),
        Index(
            name = "idx_c6_task_assignees_assigned_by",
            value = ["business_id", "assigned_by_user_id"]
        )
    ]
)
data class TaskAssigneeEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "task_id")
    val taskId: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "assigned_by_user_id")
    val assignedByUserId: String? = null,
    @ColumnInfo(name = "assigned_at")
    val assignedAt: Long,
    @ColumnInfo(name = "unassigned_at")
    val unassignedAt: Long? = null,
    @ColumnInfo(name = "status")
    val status: String
)

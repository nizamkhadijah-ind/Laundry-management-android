package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskAssigneeEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class TaskAssigneeDao {
    @Query("SELECT * FROM task_assignees WHERE business_id = :businessId AND task_id = :taskId")
    abstract fun listByTaskSync(businessId: String, taskId: String): List<TaskAssigneeEntity>

    @Query("SELECT * FROM task_assignees WHERE business_id = :businessId AND user_id = :userId AND status = 'ACTIVE'")
    abstract fun listActiveByUserSync(businessId: String, userId: String): List<TaskAssigneeEntity>

    @Query("SELECT * FROM task_assignees WHERE business_id = :businessId AND task_id = :taskId AND status = 'ACTIVE'")
    abstract fun listActiveByTaskSync(businessId: String, taskId: String): List<TaskAssigneeEntity>

    @Query("SELECT * FROM task_assignees WHERE business_id = :businessId AND task_id = :taskId AND user_id = :userId AND status = 'ACTIVE' LIMIT 1")
    abstract fun getActiveAssignmentSync(businessId: String, taskId: String, userId: String): TaskAssigneeEntity?

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        assignee: TaskAssigneeEntity
    ) {
        internalInsertSync(assignee)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(assignee: TaskAssigneeEntity)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateStatusSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        assigneeId: String,
        status: String,
        unassignedAt: Long?
    ): Int {
        return internalUpdateStatusSync(businessId, assigneeId, status, unassignedAt)
    }

    @Query("UPDATE task_assignees SET status = :status, unassigned_at = :unassignedAt WHERE business_id = :businessId AND id = :assigneeId")
    protected abstract fun internalUpdateStatusSync(
        businessId: String,
        assigneeId: String,
        status: String,
        unassignedAt: Long?
    ): Int
}

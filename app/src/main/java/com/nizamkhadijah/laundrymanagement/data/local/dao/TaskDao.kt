package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class TaskDao {
    @Query("SELECT * FROM tasks WHERE business_id = :businessId AND idempotency_key = :idempotencyKey LIMIT 1")
    abstract fun getByIdempotencyKeySync(businessId: String, idempotencyKey: String): TaskEntity?

    @Query("SELECT task_code FROM tasks WHERE business_id = :businessId")
    abstract fun listTaskCodesByBusinessSync(businessId: String): List<String>

    @Query("SELECT * FROM tasks WHERE business_id = :businessId AND id = :taskId LIMIT 1")
    abstract fun getByIdSync(businessId: String, taskId: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE business_id = :businessId AND order_id = :orderId ORDER BY created_at DESC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<TaskEntity>

    @Query(
        """
        SELECT * FROM tasks
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
          AND (:scopeFilter IS NULL OR task_scope = :scopeFilter)
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        statusFilter: String?,
        scopeFilter: String?,
        limit: Int,
        offset: Int
    ): List<TaskEntity>

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        task: TaskEntity
    ) {
        internalInsertSync(task)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(task: TaskEntity)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateTaskSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        taskId: String,
        title: String,
        description: String?,
        priority: String,
        status: String,
        dueAt: Long?,
        completedAt: Long?,
        updatedAt: Long
    ): Int {
        return internalUpdateTaskSync(businessId, taskId, title, description, priority, status, dueAt, completedAt, updatedAt)
    }

    @Query(
        """
        UPDATE tasks
        SET title = :title, description = :description, priority = :priority, status = :status,
            due_at = :dueAt, completed_at = :completedAt, updated_at = :updatedAt
        WHERE business_id = :businessId AND id = :taskId
        """
    )
    protected abstract fun internalUpdateTaskSync(
        businessId: String,
        taskId: String,
        title: String,
        description: String?,
        priority: String,
        status: String,
        dueAt: Long?,
        completedAt: Long?,
        updatedAt: Long
    ): Int
}

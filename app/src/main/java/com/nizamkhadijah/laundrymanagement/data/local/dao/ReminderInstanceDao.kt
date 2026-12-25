package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderInstanceEntity

@Dao
interface ReminderInstanceDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ReminderInstanceEntity)

    @Query("SELECT * FROM reminder_instances WHERE business_id = :businessId AND id = :instanceId LIMIT 1")
    fun getByIdSync(businessId: String, instanceId: String): ReminderInstanceEntity?

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND (:status IS NULL OR status = :status)
        ORDER BY
          CASE status
            WHEN 'PENDING' THEN 0
            WHEN 'SHOWN' THEN 1
            WHEN 'DISMISSED' THEN 2
            WHEN 'COMPLETED' THEN 3
            ELSE 4
          END ASC,
          scheduled_at ASC,
          id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listByBusinessPagedSync(
        businessId: String,
        status: String?,
        limit: Int,
        offset: Int
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT ri.* FROM reminder_instances ri
        JOIN reminder_rules rr
          ON rr.business_id = ri.business_id AND rr.id = ri.reminder_rule_id
        WHERE ri.business_id = :businessId
          AND (:status IS NULL OR ri.status = :status)
          AND (:targetType IS NULL OR rr.target_type = :targetType)
        ORDER BY
          CASE ri.status
            WHEN 'PENDING' THEN 0
            WHEN 'SHOWN' THEN 1
            WHEN 'DISMISSED' THEN 2
            WHEN 'COMPLETED' THEN 3
            ELSE 4
          END ASC,
          ri.scheduled_at ASC,
          ri.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listFilteredPagedSync(
        businessId: String,
        status: String?,
        targetType: String?,
        limit: Int,
        offset: Int
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND status IN ('PENDING', 'SHOWN')
        ORDER BY scheduled_at ASC, id ASC
        """
    )
    fun listActiveSync(businessId: String): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND status IN ('PENDING', 'SHOWN')
          AND (:afterId = '' OR id > :afterId)
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    fun listActiveAfterIdSync(
        businessId: String,
        afterId: String,
        limit: Int
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND status = 'PENDING'
          AND scheduled_at <= :nowUtc
        ORDER BY scheduled_at ASC, id ASC
        LIMIT :limit
        """
    )
    fun listDuePendingSync(
        businessId: String,
        nowUtc: Long,
        limit: Int = 50
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND status = 'PENDING'
          AND scheduled_at <= :nowUtc
          AND (:afterId = '' OR id > :afterId)
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    fun listDuePendingAfterIdSync(
        businessId: String,
        nowUtc: Long,
        afterId: String,
        limit: Int
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND reminder_rule_id = :ruleId
          AND target_order_id = :orderId
        ORDER BY repeat_number DESC, created_at DESC, id DESC
        """
    )
    fun listByRuleAndOrderSync(
        businessId: String,
        ruleId: String,
        orderId: String
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND reminder_rule_id = :ruleId
          AND target_payment_id = :paymentId
        ORDER BY repeat_number DESC, created_at DESC, id DESC
        """
    )
    fun listByRuleAndPaymentSync(
        businessId: String,
        ruleId: String,
        paymentId: String
    ): List<ReminderInstanceEntity>

    @Query(
        """
        SELECT * FROM reminder_instances
        WHERE business_id = :businessId
          AND reminder_rule_id = :ruleId
          AND target_entity_type = :entityType
          AND target_entity_id = :entityId
        ORDER BY repeat_number DESC, created_at DESC, id DESC
        """
    )
    fun listByRuleAndEntitySync(
        businessId: String,
        ruleId: String,
        entityType: String,
        entityId: String
    ): List<ReminderInstanceEntity>

    @Query(
        """
        UPDATE reminder_instances
        SET status = :newStatus
        WHERE business_id = :businessId
          AND id = :instanceId
          AND status = :expectedCurrentStatus
        """
    )
    fun updateStatusIfMatchesSync(
        businessId: String,
        instanceId: String,
        expectedCurrentStatus: String,
        newStatus: String
    ): Int

    @Query(
        """
        UPDATE reminder_instances
        SET status = 'CANCELLED'
        WHERE business_id = :businessId
          AND id = :instanceId
          AND status IN ('PENDING', 'SHOWN')
        """
    )
    fun cancelIfActiveSync(businessId: String, instanceId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM reminder_instances
        WHERE business_id = :businessId
          AND status IN ('PENDING', 'SHOWN')
        """
    )
    fun countActiveSync(businessId: String): Int

    @Query("SELECT MIN(scheduled_at) FROM reminder_instances WHERE status = 'PENDING'")
    fun getNextPendingScheduledAtGlobalSync(): Long?
}

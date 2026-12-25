package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderRuleDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ReminderRuleEntity)

    @Update
    fun updateSync(entity: ReminderRuleEntity): Int

    @Query("SELECT * FROM reminder_rules WHERE business_id = :businessId AND id = :ruleId LIMIT 1")
    fun getByIdSync(businessId: String, ruleId: String): ReminderRuleEntity?

    @Query("SELECT * FROM reminder_rules WHERE business_id = :businessId AND rule_code = :ruleCode LIMIT 1")
    fun getByCodeSync(businessId: String, ruleCode: String): ReminderRuleEntity?

    @Query(
        """
        SELECT * FROM reminder_rules
        WHERE business_id = :businessId
        ORDER BY target_type ASC, rule_name ASC, id ASC
        """
    )
    fun listByBusinessSync(businessId: String): List<ReminderRuleEntity>

    @Query(
        """
        SELECT * FROM reminder_rules
        WHERE business_id = :businessId AND is_enabled = 1
        ORDER BY target_type ASC, rule_name ASC, id ASC
        """
    )
    fun listEnabledByBusinessSync(businessId: String): List<ReminderRuleEntity>

    @Query(
        """
        SELECT * FROM reminder_rules
        WHERE business_id = :businessId
        ORDER BY target_type ASC, rule_name ASC, id ASC
        """
    )
    fun observeByBusiness(businessId: String): Flow<List<ReminderRuleEntity>>

    @Query("SELECT COUNT(*) FROM reminder_rules WHERE business_id = :businessId AND rule_code = :ruleCode")
    fun countByCodeSync(businessId: String, ruleCode: String): Int
}

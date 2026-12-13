package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity

@Dao
interface PartnerProgramRuleDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: PartnerProgramRuleEntity)

    @Query("SELECT * FROM partner_program_rules WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): PartnerProgramRuleEntity?

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND central_rule_id = :centralRuleId
        ORDER BY rule_version DESC
        LIMIT 1
        """
    )
    fun getLatestByCentralRuleSync(
        businessId: String,
        centralRuleId: String
    ): PartnerProgramRuleEntity?

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND rule_type = :ruleType
          AND effective_from <= :atUtcMillis
          AND (effective_until IS NULL OR effective_until > :atUtcMillis)
        ORDER BY effective_from DESC, rule_version DESC, id ASC
        LIMIT 1
        """
    )
    fun getEffectiveRuleAtSync(
        businessId: String,
        ruleType: String,
        atUtcMillis: Long
    ): PartnerProgramRuleEntity?

    @Query(
        """
        UPDATE partner_program_rules
        SET effective_until = :effectiveUntil,
            synced_at = :syncedAt
        WHERE business_id = :businessId
          AND id = :id
        """
    )
    fun updateEffectiveUntilSync(
        businessId: String,
        id: String,
        effectiveUntil: Long?,
        syncedAt: Long?
    ): Int

    @Query("SELECT COUNT(*) FROM partner_program_rules")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_program_rules WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}

package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleConfigValidator

@Dao
abstract class PartnerProgramRuleDao {

    /**
     * Guarded entry point for inserting E12 `partner_program_rules` rows.
     *
     * Runs strict `rule_config` JSON object validation via [PartnerProgramRuleConfigValidator]
     * BEFORE Room starts the database write transaction in [insertRawSync]. Because [insertRawSync]
     * is `protected`, no application caller, sync path, or test helper can bypass validation via an
     * unguarded generated `@Insert`.
     */
    open fun insertSync(entity: PartnerProgramRuleEntity) {
        PartnerProgramRuleConfigValidator.requireValidRuleConfigObject(entity.ruleConfig)
        insertRawSync(entity)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PartnerProgramRuleEntity)

    @Query("SELECT * FROM partner_program_rules WHERE id = :id LIMIT 1")
    abstract fun getByIdSync(id: String): PartnerProgramRuleEntity?

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        id: String
    ): PartnerProgramRuleEntity?

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
        ORDER BY central_rule_id ASC, rule_version ASC, id ASC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<PartnerProgramRuleEntity>

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND central_rule_id = :centralRuleId
        ORDER BY rule_version ASC, id ASC
        """
    )
    abstract fun listByCentralRuleSync(
        businessId: String,
        centralRuleId: String
    ): List<PartnerProgramRuleEntity>

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND central_rule_id = :centralRuleId
        ORDER BY rule_version DESC
        LIMIT 1
        """
    )
    abstract fun getLatestByCentralRuleSync(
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
        ORDER BY id ASC
        """
    )
    abstract fun listEffectiveRulesAtSync(
        businessId: String,
        ruleType: String,
        atUtcMillis: Long
    ): List<PartnerProgramRuleEntity>

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND rule_type = :ruleType
          AND synced_at IS NOT NULL
          AND effective_from <= :atUtcMillis
          AND (effective_until IS NULL OR effective_until > :atUtcMillis)
        ORDER BY id ASC
        """
    )
    abstract fun listSyncedEffectiveRulesAtSync(
        businessId: String,
        ruleType: String,
        atUtcMillis: Long
    ): List<PartnerProgramRuleEntity>

    @Query(
        """
        SELECT * FROM partner_program_rules
        WHERE business_id = :businessId
          AND rule_type = :ruleType
          AND synced_at IS NULL
          AND effective_from <= :atUtcMillis
          AND (effective_until IS NULL OR effective_until > :atUtcMillis)
        ORDER BY id ASC
        """
    )
    abstract fun listUnsyncedEffectiveRulesAtSync(
        businessId: String,
        ruleType: String,
        atUtcMillis: Long
    ): List<PartnerProgramRuleEntity>

    @Query(
        """
        UPDATE partner_program_rules
        SET effective_until = :effectiveUntil,
            synced_at = :syncedAt
        WHERE business_id = :businessId
          AND id = :id
        """
    )
    abstract fun updateEffectiveUntilSync(
        businessId: String,
        id: String,
        effectiveUntil: Long?,
        syncedAt: Long?
    ): Int

    @Query("SELECT COUNT(*) FROM partner_program_rules")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_program_rules WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}

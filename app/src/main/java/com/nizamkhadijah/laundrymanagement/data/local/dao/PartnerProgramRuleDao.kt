package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.repository.E12PartnerRuleDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleConfigValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleSyncOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleType
import com.nizamkhadijah.laundrymanagement.domain.partner.VerifiedPartnerProgramRuleSync
import com.nizamkhadijah.laundrymanagement.domain.partner.toDomainOrNull

/**
 * Write-protected Room DAO for E12 `partner_program_rules`.
 *
 * Raw `@Insert` ([insertRawSync]), `@Query("UPDATE ...")` ([updateEffectiveUntilAndSyncedAtRawSync]),
 * and internal `@Transaction` execution primitives are `protected` so external callers cannot
 * invoke them or bypass trust boundaries. All production write entrypoints require BOTH:
 * 1. Explicit `@OptIn(RepositoryOnlyPartnerDaoWrite::class)` (compile error otherwise), and
 * 2. The package-sealed [E12PartnerRuleDaoWriteAccess] witness owned privately by
 *    [RoomPartnerProgramRuleRepository] (verified at runtime by object identity `===`).
 */
@Dao
abstract class PartnerProgramRuleDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PartnerProgramRuleEntity)

    @Query(
        """
        UPDATE partner_program_rules
        SET effective_until = :effectiveUntil,
            synced_at = :syncedAt
        WHERE business_id = :businessId
          AND id = :id
          AND synced_at IS NULL
        """
    )
    protected abstract fun updateEffectiveUntilAndSyncedAtRawSync(
        businessId: String,
        id: String,
        effectiveUntil: Long?,
        syncedAt: Long?
    ): Int

    @Transaction
    protected open fun executeStageUnverifiedRuleRawSync(entity: PartnerProgramRuleEntity) {
        insertRawSync(entity)
    }

    @Transaction
    protected open fun executeVerifiedCentralRuleSyncRawSync(
        verified: VerifiedPartnerProgramRuleSync,
        createdAtUtcMillis: Long,
        jcsCanonicalizer: H2JcsCanonicalizer,
        rowIdGenerator: () -> String
    ): PartnerRuleResult<PartnerRuleSyncOutcome> {
        val existingRules = listByCentralRuleSync(verified.businessId, verified.centralRuleId)
        val sameVersionExisting = existingRules.firstOrNull { it.ruleVersion == verified.ruleVersion }

        if (sameVersionExisting != null) {
            val storedCanonicalConfig = if (
                PartnerProgramRuleConfigValidator.validate(sameVersionExisting.ruleConfig)
                    == PartnerProgramRuleConfigValidator.ValidationResult.Valid
            ) {
                when (val jcs = jcsCanonicalizer.canonicalizeToString(sameVersionExisting.ruleConfig)) {
                    is H2VerificationResult.Verified -> jcs.value
                    is H2VerificationResult.Rejected -> null
                }
            } else {
                null
            }

            val matchesPayload = storedCanonicalConfig != null &&
                storedCanonicalConfig == verified.canonicalRuleConfig &&
                sameVersionExisting.ruleType == verified.ruleType.name &&
                sameVersionExisting.effectiveFrom == verified.effectiveFrom &&
                sameVersionExisting.effectiveUntil == verified.effectiveUntil

            if (!matchesPayload) {
                return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.SameVersionConflict(
                        centralRuleId = verified.centralRuleId,
                        ruleVersion = verified.ruleVersion
                    )
                )
            }

            if (sameVersionExisting.syncedAt != null) {
                val domain = sameVersionExisting.toDomainOrNull(storedCanonicalConfig!!)
                    ?: return PartnerRuleResult.Rejected(
                        PartnerRuleFailure.CorruptedCachedRule(
                            sameVersionExisting.id,
                            "Stored rule '${sameVersionExisting.id}' failed domain mapping."
                        )
                    )
                return PartnerRuleResult.Verified(PartnerRuleSyncOutcome.IdempotentNoOp(domain))
            }

            val updatedRows = updateEffectiveUntilAndSyncedAtRawSync(
                businessId = verified.businessId,
                id = sameVersionExisting.id,
                effectiveUntil = sameVersionExisting.effectiveUntil,
                syncedAt = verified.serverSyncedAtUtcMillis
            )
            if (updatedRows != 1) {
                return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.PersistenceRejected(
                        "Expected 1 updated row when promoting staged rule to synced, got $updatedRows."
                    )
                )
            }
            val promoted = getByIdInBusinessSync(verified.businessId, sameVersionExisting.id)!!
            return PartnerRuleResult.Verified(
                PartnerRuleSyncOutcome.Persisted(promoted.toDomainOrNull(storedCanonicalConfig!!)!!)
            )
        }

        val maxStoredVersion = existingRules.maxOfOrNull { it.ruleVersion }
        if (maxStoredVersion != null && verified.ruleVersion < maxStoredVersion) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.VersionRollback(
                    centralRuleId = verified.centralRuleId,
                    incomingVersion = verified.ruleVersion,
                    storedMaxVersion = maxStoredVersion
                )
            )
        }

        val verifiedEffectiveUntil = verified.effectiveUntil
        val overlappingRule = existingRules.firstOrNull { existing ->
            val existingEffectiveUntil = existing.effectiveUntil
            val bStartsBeforeAEnds = existingEffectiveUntil == null || verified.effectiveFrom < existingEffectiveUntil
            val aStartsBeforeBEnds = verifiedEffectiveUntil == null || existing.effectiveFrom < verifiedEffectiveUntil
            bStartsBeforeAEnds && aStartsBeforeBEnds
        }
        if (overlappingRule != null) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.OverlappingEffectiveInterval(
                    centralRuleId = verified.centralRuleId,
                    conflictingRuleId = overlappingRule.id
                )
            )
        }

        val rowId = verified.rowIdForInsert ?: rowIdGenerator()
        if (rowId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("id", "Generated rule id must not be blank.")
            )
        }
        if (getByIdSync(rowId) != null) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.PersistenceRejected("Rule row id '$rowId' already exists.")
            )
        }

        val entity = PartnerProgramRuleEntity(
            id = rowId,
            businessId = verified.businessId,
            centralRuleId = verified.centralRuleId,
            ruleVersion = verified.ruleVersion,
            ruleType = verified.ruleType.name,
            ruleConfig = verified.canonicalRuleConfig,
            effectiveFrom = verified.effectiveFrom,
            effectiveUntil = verified.effectiveUntil,
            syncedAt = verified.serverSyncedAtUtcMillis,
            createdAt = createdAtUtcMillis
        )
        insertRawSync(entity)
        return PartnerRuleResult.Verified(
            PartnerRuleSyncOutcome.Persisted(entity.toDomainOrNull(verified.canonicalRuleConfig)!!)
        )
    }

    @RepositoryOnlyPartnerDaoWrite
    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    internal fun stageUnverifiedRuleSync(
        access: E12PartnerRuleDaoWriteAccess,
        entity: PartnerProgramRuleEntity
    ) {
        check(RoomPartnerProgramRuleRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PartnerProgramRuleDao.stageUnverifiedRuleSync."
        }
        require(entity.syncedAt == null) {
            "Local/unverified E12 rule staging requires synced_at = NULL."
        }
        require(entity.id.isNotBlank()) { "Staged E12 rule id must not be blank." }
        require(entity.businessId.isNotBlank()) { "Staged E12 rule business_id must not be blank." }
        require(entity.centralRuleId.isNotBlank()) { "Staged E12 rule central_rule_id must not be blank." }
        require(entity.ruleVersion > 0L) { "Staged E12 rule_version must be positive." }
        require(PartnerRuleType.fromWireValueOrNull(entity.ruleType) != null) {
            "Staged E12 rule_type '${entity.ruleType}' is invalid."
        }
        require(entity.effectiveFrom >= 0L) { "Staged E12 effective_from must be non-negative." }
        require(entity.effectiveUntil == null || entity.effectiveUntil > entity.effectiveFrom) {
            "Staged E12 effective_until must exceed effective_from."
        }
        require(entity.createdAt >= 0L) { "Staged E12 created_at must be non-negative." }
        PartnerProgramRuleConfigValidator.requireValidRuleConfigObject(entity.ruleConfig)
        executeStageUnverifiedRuleRawSync(entity)
    }

    @RepositoryOnlyPartnerDaoWrite
    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    internal fun persistVerifiedCentralRuleSync(
        access: E12PartnerRuleDaoWriteAccess,
        verified: VerifiedPartnerProgramRuleSync,
        createdAtUtcMillis: Long,
        jcsCanonicalizer: H2JcsCanonicalizer,
        rowIdGenerator: () -> String
    ): PartnerRuleResult<PartnerRuleSyncOutcome> {
        check(RoomPartnerProgramRuleRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PartnerProgramRuleDao.persistVerifiedCentralRuleSync."
        }
        require(createdAtUtcMillis >= 0L) { "E12 rule created_at must be non-negative." }
        require(verified.serverSyncedAtUtcMillis >= 0L) { "E12 rule synced_at must be non-negative." }
        return executeVerifiedCentralRuleSyncRawSync(
            verified = verified,
            createdAtUtcMillis = createdAtUtcMillis,
            jcsCanonicalizer = jcsCanonicalizer,
            rowIdGenerator = rowIdGenerator
        )
    }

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

    @Query("SELECT COUNT(*) FROM partner_program_rules")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_program_rules WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}

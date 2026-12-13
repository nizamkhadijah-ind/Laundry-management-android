package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleConfigValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleSyncOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleType
import com.nizamkhadijah.laundrymanagement.domain.partner.SyncPartnerProgramRuleRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.SystemPartnerClock
import java.util.UUID

/**
 * Room-backed repository enforcing E12 `partner_program_rules` contracts (DEC-142).
 */
class RoomPartnerProgramRuleRepository(
    private val database: AppDatabase,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val clock: PartnerClock = SystemPartnerClock,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : PartnerProgramRuleRepository {

    private val writeLock = Any()
    private val businessDao = database.businessDao()
    private val ruleDao = database.partnerProgramRuleDao()

    override fun syncRule(
        request: SyncPartnerProgramRuleRequest
    ): PartnerRuleResult<PartnerRuleSyncOutcome> {
        val businessId = request.businessId
        val centralRuleId = request.centralRuleId.trim()
        if (businessId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (centralRuleId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("central_rule_id", "central_rule_id must not be blank.")
            )
        }
        if (request.rowIdForInsert != null && request.rowIdForInsert.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("id", "Rule row id must not be blank when provided.")
            )
        }
        if (request.ruleVersion <= 0L) {
            return PartnerRuleResult.Rejected(PartnerRuleFailure.InvalidRuleVersion(request.ruleVersion))
        }
        val parsedRuleType = PartnerRuleType.fromWireValueOrNull(request.ruleType)
            ?: return PartnerRuleResult.Rejected(PartnerRuleFailure.InvalidRuleType(request.ruleType))

        if (request.effectiveFrom < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidEffectiveInterval(
                    effectiveFrom = request.effectiveFrom,
                    effectiveUntil = request.effectiveUntil,
                    reason = "effective_from must be non-negative (received ${request.effectiveFrom})."
                )
            )
        }
        if (request.effectiveUntil != null && request.effectiveUntil <= request.effectiveFrom) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidEffectiveInterval(
                    effectiveFrom = request.effectiveFrom,
                    effectiveUntil = request.effectiveUntil,
                    reason = "effective_until (${request.effectiveUntil}) must be strictly greater than effective_from (${request.effectiveFrom})."
                )
            )
        }

        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidTimestamp("clock", "Current UTC time must be non-negative.")
            )
        }
        val effectiveSyncedAt = request.syncedAt ?: nowUtcMillis
        if (effectiveSyncedAt < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidTimestamp("synced_at", "synced_at must be non-negative.")
            )
        }

        val canonicalConfig = when (val configValidation = validateAndCanonicalizeConfig(request.ruleConfig)) {
            is PartnerRuleResult.Verified -> configValidation.value
            is PartnerRuleResult.Rejected -> return configValidation
        }

        return synchronized(writeLock) {
            try {
                database.runInTransaction<PartnerRuleResult<PartnerRuleSyncOutcome>> {
                    if (businessDao.getBusinessByIdSync(businessId) == null) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.BusinessNotFound(businessId)
                        )
                    }

                    val existingRules = ruleDao.listByCentralRuleSync(businessId, centralRuleId)
                    val sameVersionExisting = existingRules.firstOrNull { it.ruleVersion == request.ruleVersion }

                    if (sameVersionExisting != null) {
                        val storedCanonicalConfig = when (
                            val storedJcs = validateAndCanonicalizeConfig(sameVersionExisting.ruleConfig)
                        ) {
                            is PartnerRuleResult.Verified -> storedJcs.value
                            is PartnerRuleResult.Rejected -> null
                        }
                        val matchesPayload = storedCanonicalConfig != null &&
                            storedCanonicalConfig == canonicalConfig &&
                            sameVersionExisting.ruleType == parsedRuleType.name &&
                            sameVersionExisting.effectiveFrom == request.effectiveFrom &&
                            sameVersionExisting.effectiveUntil == request.effectiveUntil

                        if (!matchesPayload) {
                            return@runInTransaction PartnerRuleResult.Rejected(
                                PartnerRuleFailure.SameVersionConflict(
                                    centralRuleId = centralRuleId,
                                    ruleVersion = request.ruleVersion
                                )
                            )
                        }

                        if (sameVersionExisting.syncedAt != null) {
                            val domain = sameVersionExisting.toDomainOrNull(storedCanonicalConfig!!)
                                ?: return@runInTransaction PartnerRuleResult.Rejected(
                                    PartnerRuleFailure.CorruptedCachedRule(
                                        sameVersionExisting.id,
                                        "Stored rule '${sameVersionExisting.id}' failed domain mapping."
                                    )
                                )
                            return@runInTransaction PartnerRuleResult.Verified(
                                PartnerRuleSyncOutcome.IdempotentNoOp(domain)
                            )
                        }

                        // Identical payload previously stored with synced_at = NULL -> promote to synced atomically
                        val updatedRows = ruleDao.updateEffectiveUntilSync(
                            businessId = businessId,
                            id = sameVersionExisting.id,
                            effectiveUntil = sameVersionExisting.effectiveUntil,
                            syncedAt = effectiveSyncedAt
                        )
                        if (updatedRows != 1) {
                            return@runInTransaction PartnerRuleResult.Rejected(
                                PartnerRuleFailure.PersistenceRejected(
                                    "Expected 1 updated row when marking synced_at, got $updatedRows."
                                )
                            )
                        }
                        val syncedEntity = ruleDao.getByIdInBusinessSync(businessId, sameVersionExisting.id)!!
                        val domain = syncedEntity.toDomainOrNull(storedCanonicalConfig!!)!!
                        return@runInTransaction PartnerRuleResult.Verified(
                            PartnerRuleSyncOutcome.Persisted(domain)
                        )
                    }

                    val maxStoredVersion = existingRules.maxOfOrNull { it.ruleVersion }
                    if (maxStoredVersion != null && request.ruleVersion < maxStoredVersion) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.VersionRollback(
                                centralRuleId = centralRuleId,
                                incomingVersion = request.ruleVersion,
                                storedMaxVersion = maxStoredVersion
                            )
                        )
                    }

                    val overlappingRule = existingRules.firstOrNull { existing ->
                        intervalsOverlap(
                            aFrom = existing.effectiveFrom,
                            aUntil = existing.effectiveUntil,
                            bFrom = request.effectiveFrom,
                            bUntil = request.effectiveUntil
                        )
                    }
                    if (overlappingRule != null) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.OverlappingEffectiveInterval(
                                centralRuleId = centralRuleId,
                                conflictingRuleId = overlappingRule.id
                            )
                        )
                    }

                    val rowId = request.rowIdForInsert ?: uuidGenerator()
                    if (rowId.isBlank()) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.InvalidInput("id", "Generated rule id must not be blank.")
                        )
                    }
                    if (ruleDao.getByIdSync(rowId) != null) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.PersistenceRejected("Rule row id '$rowId' already exists.")
                        )
                    }

                    val entity = PartnerProgramRuleEntity(
                        id = rowId,
                        businessId = businessId,
                        centralRuleId = centralRuleId,
                        ruleVersion = request.ruleVersion,
                        ruleType = parsedRuleType.name,
                        ruleConfig = canonicalConfig,
                        effectiveFrom = request.effectiveFrom,
                        effectiveUntil = request.effectiveUntil,
                        syncedAt = effectiveSyncedAt,
                        createdAt = nowUtcMillis
                    )
                    ruleDao.insertSync(entity)
                    PartnerRuleResult.Verified(
                        PartnerRuleSyncOutcome.Persisted(entity.toDomainOrNull(canonicalConfig)!!)
                    )
                }
            } catch (e: SQLiteConstraintException) {
                PartnerRuleResult.Rejected(
                    PartnerRuleFailure.PersistenceRejected(
                        "SQLite constraint rejected E12 rule sync: ${e.message ?: "constraint violation"}"
                    )
                )
            } catch (e: SQLiteException) {
                PartnerRuleResult.Rejected(
                    PartnerRuleFailure.PersistenceRejected(
                        "SQLite rejected E12 rule sync: ${e.message ?: "database error"}"
                    )
                )
            }
        }
    }

    override fun selectEffectiveRule(
        businessId: String,
        ruleType: PartnerRuleType,
        atUtcMillis: Long
    ): PartnerRuleResult<PartnerProgramRule> {
        if (businessId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (atUtcMillis < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidTimestamp("at_utc_millis", "atUtcMillis must be non-negative.")
            )
        }
        if (!ruleType.isActiveForM3()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InactiveRuleTypeForM3(ruleType)
            )
        }

        return try {
            val candidates = ruleDao.listSyncedEffectiveRulesAtSync(
                businessId = businessId,
                ruleType = ruleType.name,
                atUtcMillis = atUtcMillis
            )

            when {
                candidates.isEmpty() -> {
                    val unsynced = ruleDao.listUnsyncedEffectiveRulesAtSync(
                        businessId = businessId,
                        ruleType = ruleType.name,
                        atUtcMillis = atUtcMillis
                    )
                    if (unsynced.isNotEmpty()) {
                        PartnerRuleResult.Rejected(
                            PartnerRuleFailure.UnsyncedEffectiveRuleFound(
                                businessId = businessId,
                                ruleType = ruleType,
                                atUtcMillis = atUtcMillis,
                                unsyncedRuleIds = unsynced.map { it.id }
                            )
                        )
                    } else {
                        PartnerRuleResult.Rejected(
                            PartnerRuleFailure.NoEffectiveRuleFound(
                                businessId = businessId,
                                ruleType = ruleType,
                                atUtcMillis = atUtcMillis
                            )
                        )
                    }
                }
                candidates.size > 1 -> {
                    PartnerRuleResult.Rejected(
                        PartnerRuleFailure.AmbiguousEffectiveRules(
                            businessId = businessId,
                            ruleType = ruleType,
                            atUtcMillis = atUtcMillis,
                            candidateIds = candidates.map { it.id }
                        )
                    )
                }
                else -> {
                    val chosen = candidates.single()
                    verifyStoredRuleIntegrity(
                        row = chosen,
                        expectedBusinessId = businessId,
                        expectedRuleType = ruleType,
                        atUtcMillis = atUtcMillis
                    )
                }
            }
        } catch (e: SQLiteException) {
            PartnerRuleResult.Rejected(
                PartnerRuleFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
            )
        }
    }

    override fun getRuleById(
        businessId: String,
        ruleId: String
    ): PartnerRuleResult<PartnerProgramRule?> {
        if (businessId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (ruleId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("id", "rule_id must not be blank.")
            )
        }
        return try {
            val row = ruleDao.getByIdInBusinessSync(businessId, ruleId)
                ?: return PartnerRuleResult.Verified(null)
            val canonicalConfig = when (val res = validateAndCanonicalizeConfig(row.ruleConfig)) {
                is PartnerRuleResult.Verified -> res.value
                is PartnerRuleResult.Rejected -> {
                    return PartnerRuleResult.Rejected(
                        PartnerRuleFailure.CorruptedCachedRule(row.id, res.failure.reason)
                    )
                }
            }
            val mapped = row.toDomainOrNull(canonicalConfig)
                ?: return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.CorruptedCachedRule(
                        row.id,
                        "Corrupted stored rule_type '${row.ruleType}'."
                    )
                )
            PartnerRuleResult.Verified(mapped)
        } catch (e: SQLiteException) {
            PartnerRuleResult.Rejected(
                PartnerRuleFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
            )
        }
    }

    override fun listRules(businessId: String): PartnerRuleResult<List<PartnerProgramRule>> {
        if (businessId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        return try {
            val rows = ruleDao.listByBusinessSync(businessId)
            val result = mutableListOf<PartnerProgramRule>()
            for (row in rows) {
                val canonicalConfig = when (val res = validateAndCanonicalizeConfig(row.ruleConfig)) {
                    is PartnerRuleResult.Verified -> res.value
                    is PartnerRuleResult.Rejected -> {
                        return PartnerRuleResult.Rejected(
                            PartnerRuleFailure.CorruptedCachedRule(row.id, res.failure.reason)
                        )
                    }
                }
                val mapped = row.toDomainOrNull(canonicalConfig)
                    ?: return PartnerRuleResult.Rejected(
                        PartnerRuleFailure.CorruptedCachedRule(
                            row.id,
                            "Corrupted stored rule_type '${row.ruleType}'."
                        )
                    )
                result.add(mapped)
            }
            PartnerRuleResult.Verified(result)
        } catch (e: SQLiteException) {
            PartnerRuleResult.Rejected(
                PartnerRuleFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
            )
        }
    }

    private fun verifyStoredRuleIntegrity(
        row: PartnerProgramRuleEntity,
        expectedBusinessId: String,
        expectedRuleType: PartnerRuleType,
        atUtcMillis: Long
    ): PartnerRuleResult<PartnerProgramRule> {
        if (row.businessId != expectedBusinessId) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.CorruptedCachedRule(
                    row.id,
                    "Cached rule business_id '${row.businessId}' does not match '$expectedBusinessId'."
                )
            )
        }
        if (row.syncedAt == null || row.syncedAt < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.CorruptedCachedRule(row.id, "Cached rule is missing valid synced_at.")
            )
        }
        if (row.ruleVersion <= 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.CorruptedCachedRule(row.id, "Cached rule has non-positive rule_version=${row.ruleVersion}.")
            )
        }
        if (row.effectiveFrom < 0L || (row.effectiveUntil != null && row.effectiveUntil <= row.effectiveFrom)) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.CorruptedCachedRule(row.id, "Cached rule has invalid effective interval.")
            )
        }
        if (atUtcMillis < row.effectiveFrom || (row.effectiveUntil != null && atUtcMillis >= row.effectiveUntil)) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.CorruptedCachedRule(row.id, "Cached rule is outside effective interval at $atUtcMillis.")
            )
        }
        val storedType = PartnerRuleType.fromWireValueOrNull(row.ruleType)
        if (storedType != expectedRuleType || !storedType.isActiveForM3()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.CorruptedCachedRule(row.id, "Cached rule_type '${row.ruleType}' invalid for M3 selection.")
            )
        }
        val canonicalConfig = when (val res = validateAndCanonicalizeConfig(row.ruleConfig)) {
            is PartnerRuleResult.Verified -> res.value
            is PartnerRuleResult.Rejected -> {
                return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.CorruptedCachedRule(row.id, res.failure.reason)
                )
            }
        }
        return PartnerRuleResult.Verified(row.toDomainOrNull(canonicalConfig)!!)
    }

    private fun validateAndCanonicalizeConfig(rawRuleConfig: String): PartnerRuleResult<String> {
        when (val validation = PartnerProgramRuleConfigValidator.validate(rawRuleConfig)) {
            PartnerProgramRuleConfigValidator.ValidationResult.Valid -> Unit
            is PartnerProgramRuleConfigValidator.ValidationResult.Invalid -> {
                return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.InvalidRuleConfigJson(validation.reason)
                )
            }
        }
        return when (val jcs = jcsCanonicalizer.canonicalizeToString(rawRuleConfig)) {
            is H2VerificationResult.Verified -> PartnerRuleResult.Verified(jcs.value)
            is H2VerificationResult.Rejected -> PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidRuleConfigJson(jcs.failure.reason)
            )
        }
    }

    private fun intervalsOverlap(
        aFrom: Long,
        aUntil: Long?,
        bFrom: Long,
        bUntil: Long?
    ): Boolean {
        val bStartsBeforeAEnds = aUntil == null || bFrom < aUntil
        val aStartsBeforeBEnds = bUntil == null || aFrom < bUntil
        return bStartsBeforeAEnds && aStartsBeforeBEnds
    }

    private fun PartnerProgramRuleEntity.toDomainOrNull(canonicalConfig: String): PartnerProgramRule? {
        val parsedType = PartnerRuleType.fromWireValueOrNull(ruleType) ?: return null
        return PartnerProgramRule(
            id = id,
            businessId = businessId,
            centralRuleId = centralRuleId,
            ruleVersion = ruleVersion,
            ruleType = parsedType,
            ruleConfig = ruleConfig,
            canonicalRuleConfig = canonicalConfig,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            syncedAt = syncedAt,
            createdAt = createdAt
        )
    }
}

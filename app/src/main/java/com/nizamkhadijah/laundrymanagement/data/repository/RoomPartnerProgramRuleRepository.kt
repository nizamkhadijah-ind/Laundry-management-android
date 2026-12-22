package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPartnerDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.partner.CentralPartnerRuleSyncEnvelope
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleConfigValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleSyncOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleType
import com.nizamkhadijah.laundrymanagement.domain.partner.SystemPartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.UnprovisionedPartnerProgramRuleSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.UntrustedPartnerProgramRuleDraft
import com.nizamkhadijah.laundrymanagement.domain.partner.toDomainOrNull
import java.util.UUID

/**
 * Package-sealed write capability token required by `PartnerProgramRuleDao` write entrypoints.
 *
 * Cannot be referenced without `@OptIn(RepositoryOnlyPartnerDaoWrite::class)`, cannot be
 * implemented outside `data.repository` (`sealed interface`), and its sole runtime instance
 * is `private` inside [RoomPartnerProgramRuleRepository].
 */
@RepositoryOnlyPartnerDaoWrite
sealed interface E12PartnerRuleDaoWriteAccess

/**
 * Room-backed repository enforcing E12 `partner_program_rules` contracts (DEC-142).
 */
class RoomPartnerProgramRuleRepository(
    private val database: AppDatabase,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val centralSyncAuthenticator: PartnerProgramRuleSyncAuthenticator =
        UnprovisionedPartnerProgramRuleSyncAuthenticator(),
    private val creditBusinessValidator: PartnerCreditRuleBusinessValidator =
        UncontractedCreditRuleBusinessValidator,
    private val clock: PartnerClock = SystemPartnerClock,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null
) : PartnerProgramRuleRepository {

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    private object RepoWriteAccess : E12PartnerRuleDaoWriteAccess

    private val writeLock = Any()
    private val businessDao = database.businessDao()
    private val ruleDao = database.partnerProgramRuleDao()

    private inline fun <T> withDbLease(
        operationAccess: DatabaseOperationAccess? = null,
        crossinline block: () -> T
    ): T {
        val coordinator = databaseOperationCoordinator ?: return block()
        return if (operationAccess != null) {
            coordinator.withDatabaseOperationBlocking(operationAccess) { block() }
        } else {
            coordinator.withDatabaseOperationBlocking { block() }
        }
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    override fun stageUnverifiedRule(
        draft: UntrustedPartnerProgramRuleDraft
    ): PartnerRuleResult<PartnerProgramRule> {
        val businessId = draft.businessId
        val centralRuleId = draft.centralRuleId.trim()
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
        if (draft.rowIdForInsert != null && draft.rowIdForInsert.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("id", "Rule row id must not be blank when provided.")
            )
        }
        if (draft.ruleVersion <= 0L) {
            return PartnerRuleResult.Rejected(PartnerRuleFailure.InvalidRuleVersion(draft.ruleVersion))
        }
        val parsedRuleType = PartnerRuleType.fromWireValueOrNull(draft.ruleType)
            ?: return PartnerRuleResult.Rejected(PartnerRuleFailure.InvalidRuleType(draft.ruleType))

        if (draft.effectiveFrom < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidEffectiveInterval(
                    effectiveFrom = draft.effectiveFrom,
                    effectiveUntil = draft.effectiveUntil,
                    reason = "effective_from must be non-negative (received ${draft.effectiveFrom})."
                )
            )
        }
        if (draft.effectiveUntil != null && draft.effectiveUntil <= draft.effectiveFrom) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidEffectiveInterval(
                    effectiveFrom = draft.effectiveFrom,
                    effectiveUntil = draft.effectiveUntil,
                    reason = "effective_until (${draft.effectiveUntil}) must be strictly greater than effective_from (${draft.effectiveFrom})."
                )
            )
        }

        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidTimestamp("clock", "Current UTC time must be non-negative.")
            )
        }

        val canonicalConfig = when (val configValidation = validateAndCanonicalizeConfig(draft.ruleConfig)) {
            is PartnerRuleResult.Verified -> configValidation.value
            is PartnerRuleResult.Rejected -> return configValidation
        }

        return withDbLease {
            synchronized(writeLock) {
                try {
                    database.runInTransaction<PartnerRuleResult<PartnerProgramRule>> {
                    if (businessDao.getBusinessByIdSync(businessId) == null) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.BusinessNotFound(businessId)
                        )
                    }

                    val existingRules = ruleDao.listByCentralRuleSync(businessId, centralRuleId)
                    val sameVersionExisting = existingRules.firstOrNull { it.ruleVersion == draft.ruleVersion }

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
                            sameVersionExisting.effectiveFrom == draft.effectiveFrom &&
                            sameVersionExisting.effectiveUntil == draft.effectiveUntil

                        if (!matchesPayload) {
                            return@runInTransaction PartnerRuleResult.Rejected(
                                PartnerRuleFailure.SameVersionConflict(
                                    centralRuleId = centralRuleId,
                                    ruleVersion = draft.ruleVersion
                                )
                            )
                        }

                        val domain = sameVersionExisting.toDomainOrNull(storedCanonicalConfig!!)
                            ?: return@runInTransaction PartnerRuleResult.Rejected(
                                PartnerRuleFailure.CorruptedCachedRule(
                                    sameVersionExisting.id,
                                    "Stored rule '${sameVersionExisting.id}' failed domain mapping."
                                )
                            )
                        return@runInTransaction PartnerRuleResult.Verified(domain)
                    }

                    val maxStoredVersion = existingRules.maxOfOrNull { it.ruleVersion }
                    if (maxStoredVersion != null && draft.ruleVersion < maxStoredVersion) {
                        return@runInTransaction PartnerRuleResult.Rejected(
                            PartnerRuleFailure.VersionRollback(
                                centralRuleId = centralRuleId,
                                incomingVersion = draft.ruleVersion,
                                storedMaxVersion = maxStoredVersion
                            )
                        )
                    }

                    val overlappingRule = existingRules.firstOrNull { existing ->
                        intervalsOverlap(
                            aFrom = existing.effectiveFrom,
                            aUntil = existing.effectiveUntil,
                            bFrom = draft.effectiveFrom,
                            bUntil = draft.effectiveUntil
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

                    val rowId = draft.rowIdForInsert ?: uuidGenerator()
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
                        ruleVersion = draft.ruleVersion,
                        ruleType = parsedRuleType.name,
                        ruleConfig = canonicalConfig,
                        effectiveFrom = draft.effectiveFrom,
                        effectiveUntil = draft.effectiveUntil,
                        syncedAt = null,
                        createdAt = nowUtcMillis
                    )
                    ruleDao.stageUnverifiedRuleSync(RepoWriteAccess, entity)
                    PartnerRuleResult.Verified(entity.toDomainOrNull(canonicalConfig)!!)
                }
            } catch (e: SQLiteConstraintException) {
                PartnerRuleResult.Rejected(
                    PartnerRuleFailure.PersistenceRejected(
                        "SQLite constraint rejected E12 unverified staging: ${e.message ?: "constraint violation"}"
                    )
                )
            } catch (e: SQLiteException) {
                PartnerRuleResult.Rejected(
                    PartnerRuleFailure.PersistenceRejected(
                        "SQLite rejected E12 unverified staging: ${e.message ?: "database error"}"
                    )
                )
            }
            }
        }
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    override fun syncCentralRule(
        envelope: CentralPartnerRuleSyncEnvelope
    ): PartnerRuleResult<PartnerRuleSyncOutcome> {
        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidTimestamp("clock", "Current UTC time must be non-negative.")
            )
        }
        val verified = when (
            val auth = centralSyncAuthenticator.authenticateCentralSync(envelope, nowUtcMillis)
        ) {
            is PartnerRuleResult.Verified -> auth.value
            is PartnerRuleResult.Rejected -> return auth
        }

        return withDbLease {
            synchronized(writeLock) {
                try {
                    database.runInTransaction<PartnerRuleResult<PartnerRuleSyncOutcome>> {
                        if (businessDao.getBusinessByIdSync(verified.businessId) == null) {
                            return@runInTransaction PartnerRuleResult.Rejected(
                                PartnerRuleFailure.BusinessNotFound(verified.businessId)
                            )
                        }
                        ruleDao.persistVerifiedCentralRuleSync(
                            access = RepoWriteAccess,
                            verified = verified,
                            createdAtUtcMillis = nowUtcMillis,
                            jcsCanonicalizer = jcsCanonicalizer,
                            rowIdGenerator = uuidGenerator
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
    }

    override fun selectEffectiveRule(
        businessId: String,
        ruleType: PartnerRuleType,
        atUtcMillis: Long
    ): PartnerRuleResult<PartnerProgramRule> =
        selectEffectiveRuleInternal(
            businessId = businessId,
            ruleType = ruleType,
            atUtcMillis = atUtcMillis,
            operationAccess = null
        )

    override fun selectEffectiveRule(
        businessId: String,
        ruleType: PartnerRuleType,
        atUtcMillis: Long,
        operationAccess: DatabaseOperationAccess
    ): PartnerRuleResult<PartnerProgramRule> =
        selectEffectiveRuleInternal(
            businessId = businessId,
            ruleType = ruleType,
            atUtcMillis = atUtcMillis,
            operationAccess = operationAccess
        )

    private fun selectEffectiveRuleInternal(
        businessId: String,
        ruleType: PartnerRuleType,
        atUtcMillis: Long,
        operationAccess: DatabaseOperationAccess?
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

        return withDbLease(operationAccess) {
            try {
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
    }

    override fun selectOperationalCreditRule(
        businessId: String,
        atUtcMillis: Long
    ): PartnerRuleResult<PartnerProgramRule> {
        val effective = when (val selection = selectEffectiveCreditRule(businessId, atUtcMillis)) {
            is PartnerRuleResult.Verified -> selection.value
            is PartnerRuleResult.Rejected -> return selection
        }
        return creditBusinessValidator.validateCreditRuleForOperation(effective)
    }

    override fun selectOperationalCreditRule(
        businessId: String,
        atUtcMillis: Long,
        operationAccess: DatabaseOperationAccess
    ): PartnerRuleResult<PartnerProgramRule> {
        val effective = when (
            val selection = selectEffectiveCreditRule(businessId, atUtcMillis, operationAccess)
        ) {
            is PartnerRuleResult.Verified -> selection.value
            is PartnerRuleResult.Rejected -> return selection
        }
        return creditBusinessValidator.validateCreditRuleForOperation(effective)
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
        return withDbLease {
            try {
                val row = ruleDao.getByIdInBusinessSync(businessId, ruleId)
                    ?: return@withDbLease PartnerRuleResult.Verified(null)
                val canonicalConfig = when (val res = validateAndCanonicalizeConfig(row.ruleConfig)) {
                    is PartnerRuleResult.Verified -> res.value
                    is PartnerRuleResult.Rejected -> {
                        return@withDbLease PartnerRuleResult.Rejected(
                            PartnerRuleFailure.CorruptedCachedRule(row.id, res.failure.reason)
                        )
                    }
                }
                val mapped = row.toDomainOrNull(canonicalConfig)
                    ?: return@withDbLease PartnerRuleResult.Rejected(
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
    }

    override fun listRules(businessId: String): PartnerRuleResult<List<PartnerProgramRule>> {
        if (businessId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        return withDbLease {
            try {
                val rows = ruleDao.listByBusinessSync(businessId)
                val result = mutableListOf<PartnerProgramRule>()
                for (row in rows) {
                    val canonicalConfig = when (val res = validateAndCanonicalizeConfig(row.ruleConfig)) {
                        is PartnerRuleResult.Verified -> res.value
                        is PartnerRuleResult.Rejected -> {
                            return@withDbLease PartnerRuleResult.Rejected(
                                PartnerRuleFailure.CorruptedCachedRule(row.id, res.failure.reason)
                            )
                        }
                    }
                    val mapped = row.toDomainOrNull(canonicalConfig)
                        ?: return@withDbLease PartnerRuleResult.Rejected(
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

    companion object {
        @OptIn(RepositoryOnlyPartnerDaoWrite::class)
        internal fun isAuthorizedWriteAccess(access: E12PartnerRuleDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}

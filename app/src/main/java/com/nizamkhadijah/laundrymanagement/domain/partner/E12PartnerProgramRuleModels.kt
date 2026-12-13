package com.nizamkhadijah.laundrymanagement.domain.partner

/**
 * Rule types supported in E12 `partner_program_rules` schema.
 *
 * Per DEC-142, only [CREDIT] is active for M3 order/entitlement decisions;
 * [POINT], [EXCHANGE], and [REWARD] are explicitly inactive/rejected for M3 usage.
 */
enum class PartnerRuleType {
    CREDIT,
    POINT,
    EXCHANGE,
    REWARD;

    fun isActiveForM3(): Boolean = this == CREDIT

    companion object {
        fun fromWireValueOrNull(value: String): PartnerRuleType? =
            entries.firstOrNull { it.name == value }
    }
}

/**
 * Validated E12 `partner_program_rules` domain record.
 *
 * Contract note (DEC-142 / DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION.md):
 * No internal business field schema for `rule_type = CREDIT` inside `rule_config` is normatively
 * frozen yet; therefore [ruleConfig] / [canonicalRuleConfig] guarantees strict RFC 8259 / RFC 8785
 * JSON object syntax without assuming uncontracted `CREDIT` business fields.
 */
data class PartnerProgramRule(
    val id: String,
    val businessId: String,
    val centralRuleId: String,
    val ruleVersion: Long,
    val ruleType: PartnerRuleType,
    val ruleConfig: String,
    val canonicalRuleConfig: String,
    val effectiveFrom: Long,
    val effectiveUntil: Long?,
    val syncedAt: Long?,
    val createdAt: Long
)

data class SyncPartnerProgramRuleRequest(
    val businessId: String,
    val centralRuleId: String,
    val ruleVersion: Long,
    val ruleType: String,
    val ruleConfig: String,
    val effectiveFrom: Long,
    val effectiveUntil: Long? = null,
    val syncedAt: Long? = null,
    val rowIdForInsert: String? = null
)

sealed interface PartnerRuleSyncOutcome {
    data class Persisted(val rule: PartnerProgramRule) : PartnerRuleSyncOutcome
    data class IdempotentNoOp(val existingRule: PartnerProgramRule) : PartnerRuleSyncOutcome
}

sealed interface PartnerRuleFailure {
    val reason: String

    data class InvalidInput(
        val field: String,
        override val reason: String
    ) : PartnerRuleFailure

    data class InvalidRuleVersion(
        val ruleVersion: Long,
        override val reason: String = "rule_version must be positive (> 0); received $ruleVersion."
    ) : PartnerRuleFailure

    data class InvalidRuleType(
        val ruleType: String,
        override val reason: String = "Unsupported E12 rule_type '$ruleType'."
    ) : PartnerRuleFailure

    data class InactiveRuleTypeForM3(
        val ruleType: PartnerRuleType,
        override val reason: String =
            "rule_type '${ruleType.name}' is inactive and rejected for M3 decisions; only CREDIT is enabled (DEC-142)."
    ) : PartnerRuleFailure

    data class InvalidRuleConfigJson(
        override val reason: String
    ) : PartnerRuleFailure

    data class InvalidEffectiveInterval(
        val effectiveFrom: Long,
        val effectiveUntil: Long?,
        override val reason: String
    ) : PartnerRuleFailure

    data class InvalidTimestamp(
        val field: String,
        override val reason: String
    ) : PartnerRuleFailure

    data class BusinessNotFound(
        val businessId: String,
        override val reason: String = "Business '$businessId' not found."
    ) : PartnerRuleFailure

    data class VersionRollback(
        val centralRuleId: String,
        val incomingVersion: Long,
        val storedMaxVersion: Long,
        override val reason: String =
            "Version rollback rejected for central_rule_id '$centralRuleId': incoming=$incomingVersion < stored=$storedMaxVersion."
    ) : PartnerRuleFailure

    data class SameVersionConflict(
        val centralRuleId: String,
        val ruleVersion: Long,
        override val reason: String =
            "Sync conflict for ($centralRuleId, version=$ruleVersion): payload differs from cached rule."
    ) : PartnerRuleFailure

    data class OverlappingEffectiveInterval(
        val centralRuleId: String,
        val conflictingRuleId: String,
        override val reason: String =
            "Effective interval overlaps with existing version '$conflictingRuleId' of central_rule_id '$centralRuleId'."
    ) : PartnerRuleFailure

    data class NoEffectiveRuleFound(
        val businessId: String,
        val ruleType: PartnerRuleType,
        val atUtcMillis: Long,
        override val reason: String =
            "No synced effective ${ruleType.name} rule found for business '$businessId' at $atUtcMillis."
    ) : PartnerRuleFailure

    data class UnsyncedEffectiveRuleFound(
        val businessId: String,
        val ruleType: PartnerRuleType,
        val atUtcMillis: Long,
        val unsyncedRuleIds: List<String>,
        override val reason: String =
            "Only unsynced ${ruleType.name} rule(s) $unsyncedRuleIds exist for business '$businessId' at $atUtcMillis; fail-closed."
    ) : PartnerRuleFailure

    data class AmbiguousEffectiveRules(
        val businessId: String,
        val ruleType: PartnerRuleType,
        val atUtcMillis: Long,
        val candidateIds: List<String>,
        override val reason: String =
            "Ambiguous effective ${ruleType.name} rules (${candidateIds.size} candidates: $candidateIds) for business '$businessId' at $atUtcMillis; fail-closed."
    ) : PartnerRuleFailure

    data class CorruptedCachedRule(
        val ruleId: String,
        override val reason: String
    ) : PartnerRuleFailure

    data class PersistenceRejected(
        override val reason: String
    ) : PartnerRuleFailure
}

sealed interface PartnerRuleResult<out T> {
    data class Verified<out T>(val value: T) : PartnerRuleResult<T>
    data class Rejected(val failure: PartnerRuleFailure) : PartnerRuleResult<Nothing>
}

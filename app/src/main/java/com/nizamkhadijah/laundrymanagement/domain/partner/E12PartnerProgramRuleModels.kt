package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity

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
 * Distinguishes JSON object syntax validation from contracted business-field validation for
 * E12 `rule_config` (DEC-142).
 *
 * Currently only [SYNTAX_ONLY_UNVALIDATED] is emitted because the internal business field schema
 * of `rule_config` for `CREDIT` has not yet been frozen in normative docs.
 */
enum class PartnerRuleBusinessConfigStatus {
    SYNTAX_ONLY_UNVALIDATED,
    BUSINESS_VALIDATED
}

/**
 * Validated E12 `partner_program_rules` domain record.
 *
 * Contract note (DEC-142 / DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION.md):
 * No internal business field schema for `rule_type = CREDIT` inside `rule_config` is normatively
 * frozen yet; therefore [ruleConfig] / [canonicalRuleConfig] guarantees strict RFC 8259 / RFC 8785
 * JSON object syntax without assuming uncontracted `CREDIT` business fields. Callers MUST check
 * [isOperationalForCreditExecution] (or call `selectOperationalCreditRule`) before operational use.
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
    val createdAt: Long,
    val businessConfigStatus: PartnerRuleBusinessConfigStatus =
        PartnerRuleBusinessConfigStatus.SYNTAX_ONLY_UNVALIDATED
) {
    val isBusinessSchemaValidated: Boolean
        get() = businessConfigStatus == PartnerRuleBusinessConfigStatus.BUSINESS_VALIDATED

    val isOperationalForCreditExecution: Boolean
        get() = syncedAt != null && ruleType == PartnerRuleType.CREDIT && isBusinessSchemaValidated
}

internal fun PartnerProgramRuleEntity.toDomainOrNull(
    canonicalConfig: String,
    businessConfigStatus: PartnerRuleBusinessConfigStatus =
        PartnerRuleBusinessConfigStatus.SYNTAX_ONLY_UNVALIDATED
): PartnerProgramRule? {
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
        createdAt = createdAt,
        businessConfigStatus = businessConfigStatus
    )
}

/**
 * Local/unverified staging input for E12 rules.
 *
 * Intentionally exposes NO `syncedAt` field: rules staged through `stageUnverifiedRule` are
 * ALWAYS stored with `synced_at = NULL` and can NEVER become operationally selectable.
 */
data class UntrustedPartnerProgramRuleDraft(
    val businessId: String,
    val centralRuleId: String,
    val ruleVersion: Long,
    val ruleType: String,
    val ruleConfig: String,
    val effectiveFrom: Long,
    val effectiveUntil: Long? = null,
    val rowIdForInsert: String? = null
)

/**
 * Raw central-server sync envelope for E12 `partner_program_rules`.
 *
 * Must be authenticated by [PartnerProgramRuleSyncAuthenticator] before any row may be written
 * with `synced_at != NULL`. While the central E12 payload/signature protocol remains uncontracted,
 * the default production authenticator fails closed with [PartnerRuleFailure.UntrustedSyncChannel].
 */
data class CentralPartnerRuleSyncEnvelope(
    val businessId: String,
    val rawSyncPayloadJson: String,
    val signaturePayload: String,
    val signatureAlgorithm: String,
    val signingKeyId: String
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

    data class UntrustedSyncChannel(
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

    data class CreditBusinessSchemaUncontracted(
        val ruleId: String,
        val centralRuleId: String,
        val ruleVersion: Long,
        override val reason: String =
            "Rule '$ruleId' ($centralRuleId v$ruleVersion) passed JSON syntax validation only; CREDIT operational business schema is not yet contracted (DEC-142)."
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

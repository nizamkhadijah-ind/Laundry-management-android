package com.nizamkhadijah.laundrymanagement.domain.partner

/**
 * Domain repository boundary for E12 `partner_program_rules` (DEC-142).
 *
 * Enforces:
 * - Positive `rule_version` and strict monotonic versioning per `(business_id, central_rule_id)`.
 * - Idempotent no-op for identical same-version sync; conflict rejection for differing payload (no LWW).
 * - Half-open `[effective_from, effective_until)` interval validation (`effective_until > effective_from`,
 *   adjacent intervals allowed, overlapping intervals on the same `(business_id, central_rule_id)` rejected).
 * - Strict JSON object validation for `rule_config` without inventing uncontracted `CREDIT` fields.
 * - Deterministic, fail-closed effective rule selection requiring `synced_at != null` and exactly 1
 *   effective `CREDIT` rule (`0` or `>1` rejected; `POINT`/`EXCHANGE`/`REWARD` rejected for M3).
 * - Offline validity strictly bounded by `[effective_from, effective_until)` with no arbitrary cache TTL.
 */
interface PartnerProgramRuleRepository {

    fun syncRule(
        request: SyncPartnerProgramRuleRequest
    ): PartnerRuleResult<PartnerRuleSyncOutcome>

    fun selectEffectiveRule(
        businessId: String,
        ruleType: PartnerRuleType,
        atUtcMillis: Long
    ): PartnerRuleResult<PartnerProgramRule>

    fun selectEffectiveCreditRule(
        businessId: String,
        atUtcMillis: Long
    ): PartnerRuleResult<PartnerProgramRule> =
        selectEffectiveRule(
            businessId = businessId,
            ruleType = PartnerRuleType.CREDIT,
            atUtcMillis = atUtcMillis
        )

    fun getRuleById(
        businessId: String,
        ruleId: String
    ): PartnerRuleResult<PartnerProgramRule?>

    fun listRules(businessId: String): PartnerRuleResult<List<PartnerProgramRule>>
}

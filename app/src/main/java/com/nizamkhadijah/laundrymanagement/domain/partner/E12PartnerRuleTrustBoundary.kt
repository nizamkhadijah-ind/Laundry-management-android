package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult

/**
 * Unforgeable token proving that an E12 `partner_program_rules` sync passed an authenticated
 * central-server verification channel ([PartnerProgramRuleSyncAuthenticator]).
 *
 * Its single concrete implementation ([VerifiedPartnerProgramRuleSyncImpl]) is `private` to this
 * file and cannot be instantiated directly by repositories, UI layers, or `src/main` callers.
 */
sealed interface VerifiedPartnerProgramRuleSync {
    val businessId: String
    val centralRuleId: String
    val ruleVersion: Long
    val ruleType: PartnerRuleType
    val canonicalRuleConfig: String
    val effectiveFrom: Long
    val effectiveUntil: Long?
    val serverSyncedAtUtcMillis: Long
    val rowIdForInsert: String?
}

private class VerifiedPartnerProgramRuleSyncImpl(
    override val businessId: String,
    override val centralRuleId: String,
    override val ruleVersion: Long,
    override val ruleType: PartnerRuleType,
    override val canonicalRuleConfig: String,
    override val effectiveFrom: Long,
    override val effectiveUntil: Long?,
    override val serverSyncedAtUtcMillis: Long,
    override val rowIdForInsert: String?
) : VerifiedPartnerProgramRuleSync

/**
 * Trust boundary between untrusted local callers and centrally authenticated E12 rule sync.
 *
 * Only subclasses of this authenticator can invoke [verifyStructureAndCreateToken] to mint a
 * [VerifiedPartnerProgramRuleSync] token capable of writing `synced_at != NULL` rows.
 */
abstract class PartnerProgramRuleSyncAuthenticator {

    abstract fun authenticateCentralSync(
        envelope: CentralPartnerRuleSyncEnvelope,
        nowUtcMillis: Long
    ): PartnerRuleResult<VerifiedPartnerProgramRuleSync>

    protected fun verifyStructureAndCreateToken(
        jcsCanonicalizer: H2JcsCanonicalizer,
        businessId: String,
        centralRuleId: String,
        ruleVersion: Long,
        ruleTypeWire: String,
        rawRuleConfig: String,
        effectiveFrom: Long,
        effectiveUntil: Long?,
        serverSyncedAtUtcMillis: Long,
        rowIdForInsert: String? = null
    ): PartnerRuleResult<VerifiedPartnerProgramRuleSync> {
        val normalizedCentralRuleId = centralRuleId.trim()
        if (businessId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (normalizedCentralRuleId.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("central_rule_id", "central_rule_id must not be blank.")
            )
        }
        if (rowIdForInsert != null && rowIdForInsert.isBlank()) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidInput("id", "Rule row id must not be blank when provided.")
            )
        }
        if (ruleVersion <= 0L) {
            return PartnerRuleResult.Rejected(PartnerRuleFailure.InvalidRuleVersion(ruleVersion))
        }
        val parsedRuleType = PartnerRuleType.fromWireValueOrNull(ruleTypeWire)
            ?: return PartnerRuleResult.Rejected(PartnerRuleFailure.InvalidRuleType(ruleTypeWire))

        if (effectiveFrom < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidEffectiveInterval(
                    effectiveFrom = effectiveFrom,
                    effectiveUntil = effectiveUntil,
                    reason = "effective_from must be non-negative (received $effectiveFrom)."
                )
            )
        }
        if (effectiveUntil != null && effectiveUntil <= effectiveFrom) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidEffectiveInterval(
                    effectiveFrom = effectiveFrom,
                    effectiveUntil = effectiveUntil,
                    reason = "effective_until ($effectiveUntil) must be strictly greater than effective_from ($effectiveFrom)."
                )
            )
        }
        if (serverSyncedAtUtcMillis < 0L) {
            return PartnerRuleResult.Rejected(
                PartnerRuleFailure.InvalidTimestamp(
                    field = "synced_at",
                    reason = "server synced_at must be non-negative (received $serverSyncedAtUtcMillis)."
                )
            )
        }

        when (val syntaxCheck = PartnerProgramRuleConfigValidator.validate(rawRuleConfig)) {
            PartnerProgramRuleConfigValidator.ValidationResult.Valid -> Unit
            is PartnerProgramRuleConfigValidator.ValidationResult.Invalid -> {
                return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.InvalidRuleConfigJson(syntaxCheck.reason)
                )
            }
        }
        val canonicalConfig = when (val jcs = jcsCanonicalizer.canonicalizeToString(rawRuleConfig)) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected -> {
                return PartnerRuleResult.Rejected(
                    PartnerRuleFailure.InvalidRuleConfigJson(jcs.failure.reason)
                )
            }
        }

        return PartnerRuleResult.Verified(
            VerifiedPartnerProgramRuleSyncImpl(
                businessId = businessId,
                centralRuleId = normalizedCentralRuleId,
                ruleVersion = ruleVersion,
                ruleType = parsedRuleType,
                canonicalRuleConfig = canonicalConfig,
                effectiveFrom = effectiveFrom,
                effectiveUntil = effectiveUntil,
                serverSyncedAtUtcMillis = serverSyncedAtUtcMillis,
                rowIdForInsert = rowIdForInsert
            )
        )
    }
}

/**
 * Default production fail-closed authenticator for E12 central rule sync.
 *
 * Because the normative signed payload schema and purpose string for central E12 rule sync have
 * not yet been frozen in `API_SYNC_CONTRACT.md` / `DECISION_REGISTER.md`, this authenticator
 * invents no ad-hoc auth protocol and rejects all sync envelopes so no caller can mark an E12
 * rule `synced_at IS NOT NULL`.
 */
class UnprovisionedPartnerProgramRuleSyncAuthenticator : PartnerProgramRuleSyncAuthenticator() {
    override fun authenticateCentralSync(
        envelope: CentralPartnerRuleSyncEnvelope,
        nowUtcMillis: Long
    ): PartnerRuleResult<VerifiedPartnerProgramRuleSync> {
        return PartnerRuleResult.Rejected(
            PartnerRuleFailure.UntrustedSyncChannel(
                "E12 central rule sync authentication contract is not yet provisioned; refusing to mark synced_at as trusted."
            )
        )
    }
}

/**
 * Operational business-schema validator for `CREDIT` `rule_config` payloads (DEC-142).
 *
 * Distinct from [PartnerProgramRuleConfigValidator], which only validates RFC 8259 JSON object syntax.
 */
interface PartnerCreditRuleBusinessValidator {
    fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule>
}

/**
 * Fail-closed validator enforcing the contract gap for `CREDIT` business fields:
 * `rule_config` can be syntax-validated and stored, but MUST NOT be treated as operationally
 * business-validated until the normative `CREDIT` JSON field contract is frozen.
 */
object UncontractedCreditRuleBusinessValidator : PartnerCreditRuleBusinessValidator {
    override fun validateCreditRuleForOperation(
        rule: PartnerProgramRule
    ): PartnerRuleResult<PartnerProgramRule> {
        return PartnerRuleResult.Rejected(
            PartnerRuleFailure.CreditBusinessSchemaUncontracted(
                ruleId = rule.id,
                centralRuleId = rule.centralRuleId,
                ruleVersion = rule.ruleVersion
            )
        )
    }
}

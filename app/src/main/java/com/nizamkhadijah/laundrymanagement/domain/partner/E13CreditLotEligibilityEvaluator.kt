package com.nizamkhadijah.laundrymanagement.domain.partner

/**
 * Evaluates E13 `partner_credit_lots` eligibility at a supplied UTC instant and performs
 * deterministic FEFO selection (`expires_at ASC, granted_at ASC, id ASC`) per DEC-143.
 */
interface PartnerCreditLotEligibilityEvaluator {
    fun evaluateEligibility(
        lot: PartnerCreditLot,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot>

    fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        lots: List<PartnerCreditLot>,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot>
}

class DefaultPartnerCreditLotEligibilityEvaluator(
    private val expiryCalculator: PartnerCreditExpiryCalculator = UtcCalendarCreditExpiryCalculator
) : PartnerCreditLotEligibilityEvaluator {

    override fun evaluateEligibility(
        lot: PartnerCreditLot,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot> {
        if (atUtcMillis < 0L) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput(
                    field = "atUtcMillis",
                    reason = "Evaluation UTC timestamp must be non-negative (received $atUtcMillis)."
                )
            )
        }
        if (lot.creditsGranted <= 0L ||
            lot.creditsRemaining < 0L ||
            lot.creditsRemaining > lot.creditsGranted ||
            lot.grantedAt < 0L ||
            lot.expiresAt <= lot.grantedAt
        ) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = lot.id,
                    reason = "Credit lot '${lot.id}' violates core balance or timestamp invariants."
                )
            )
        }
        val expectedExpiry = when (val exp = expiryCalculator.calculateExpiryUtcMillis(lot.grantedAt)) {
            is E13CreditLotResult.Verified -> exp.value
            is E13CreditLotResult.Rejected -> {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.CorruptedLotRecord(
                        lotId = lot.id,
                        reason = exp.failure.reason
                    )
                )
            }
        }
        if (lot.expiresAt != expectedExpiry) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = lot.id,
                    reason = "Credit lot '${lot.id}' expires_at (${lot.expiresAt}) does not match 12-month UTC invariant ($expectedExpiry)."
                )
            )
        }

        when (lot.status) {
            PartnerCreditLotStatus.EXPIRED -> {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.LotStatusIneligible(
                        lotId = lot.id,
                        status = lot.status,
                        reason = "Credit lot '${lot.id}' has status EXPIRED."
                    )
                )
            }
            PartnerCreditLotStatus.DEPLETED -> {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.LotDepleted(
                        lotId = lot.id,
                        reason = "Credit lot '${lot.id}' has status DEPLETED."
                    )
                )
            }
            PartnerCreditLotStatus.ACTIVE -> Unit
        }

        if (lot.creditsRemaining < 1L) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.LotDepleted(lotId = lot.id)
            )
        }

        if (lot.expiresAt <= atUtcMillis) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.LotExpired(
                    lotId = lot.id,
                    expiresAt = lot.expiresAt,
                    evaluatedAtUtcMillis = atUtcMillis
                )
            )
        }

        return E13CreditLotResult.Verified(lot)
    }

    override fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        lots: List<PartnerCreditLot>,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (partnerProfileId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("partner_profile_id", "partner_profile_id must not be blank.")
            )
        }
        if (atUtcMillis < 0L) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput(
                    field = "atUtcMillis",
                    reason = "Evaluation UTC timestamp must be non-negative (received $atUtcMillis)."
                )
            )
        }

        val eligibleLots = ArrayList<PartnerCreditLot>()
        for (lot in lots) {
            if (lot.businessId != businessId || lot.partnerProfileId != partnerProfileId) {
                continue
            }
            when (val eval = evaluateEligibility(lot, atUtcMillis)) {
                is E13CreditLotResult.Verified -> eligibleLots.add(eval.value)
                is E13CreditLotResult.Rejected -> {
                    if (eval.failure is E13CreditLotFailure.CorruptedLotRecord) {
                        return E13CreditLotResult.Rejected(eval.failure)
                    }
                }
            }
        }
        eligibleLots.sortWith(FEFO_COMPARATOR)

        val selected = eligibleLots.firstOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.NoEligibleCreditLot(
                    businessId = businessId,
                    partnerProfileId = partnerProfileId,
                    evaluatedAtUtcMillis = atUtcMillis
                )
            )

        return E13CreditLotResult.Verified(selected)
    }

    companion object {
        val FEFO_COMPARATOR: Comparator<PartnerCreditLot> = compareBy<PartnerCreditLot>(
            { it.expiresAt },
            { it.grantedAt },
            { it.id }
        )
    }
}

package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess

/**
 * Domain repository boundary for E13 `partner_credit_lots` (DEC-143).
 *
 * Scope:
 * - Cryptographically verified, idempotent server grant ingestion (`ingestSignedGrant`).
 * - Immutable lot persistence (no local manual lot creation, update, or deletion).
 * - Lot eligibility evaluation at a supplied UTC instant.
 * - Deterministic FEFO lot selection (`expires_at ASC, granted_at ASC, id ASC`).
 * - Atomic single-credit consumption inside a caller's active Room transaction
 *   (`consumeOneCreditInActiveTx`) for M3-B6 order integration.
 */
interface PartnerCreditLotRepository {

    fun ingestSignedGrant(
        envelope: SignedPartnerCreditGrantEnvelope
    ): E13CreditLotResult<E13GrantIngestionOutcome>

    fun evaluateLotEligibility(
        businessId: String,
        lotId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot>

    fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot>

    fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long,
        operationAccess: DatabaseOperationAccess
    ): E13CreditLotResult<PartnerCreditLot> =
        selectNextEligibleFefoLot(
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            atUtcMillis = atUtcMillis
        )

    fun consumeOneCreditInActiveTx(
        businessId: String,
        partnerProfileId: String,
        lotId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot>

    fun getLotById(
        businessId: String,
        lotId: String
    ): E13CreditLotResult<PartnerCreditLot?>

    fun getLotById(
        businessId: String,
        lotId: String,
        operationAccess: DatabaseOperationAccess
    ): E13CreditLotResult<PartnerCreditLot?> =
        getLotById(businessId = businessId, lotId = lotId)

    fun getLotByGrantReference(
        businessId: String,
        grantReferenceId: String
    ): E13CreditLotResult<PartnerCreditLot?>

    fun listLotsForPartner(
        businessId: String,
        partnerProfileId: String
    ): E13CreditLotResult<List<PartnerCreditLot>>

    fun listLotsForBusiness(
        businessId: String
    ): E13CreditLotResult<List<PartnerCreditLot>>
}

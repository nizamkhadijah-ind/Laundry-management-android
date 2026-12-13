package com.nizamkhadijah.laundrymanagement.domain.partner

/**
 * Domain repository boundary for E14 `partner_credit_transactions` (DEC-144) and
 * E15 `partner_credit_usage_allocations` (DEC-145).
 *
 * All write and pre-commit cardinality primitives (`*InActiveTx`) MUST run inside an active
 * caller-owned Room transaction (for M3-B6 atomic order placement) and never start their own
 * independent transaction.
 */
interface PartnerCreditLedgerRepository {

    fun recordUseTransactionInActiveTx(
        request: RecordPartnerCreditUseRequest
    ): E14E15LedgerResult<E14UseOutcome>

    fun recordUsageAllocationInActiveTx(
        request: RecordPartnerCreditAllocationRequest
    ): E14E15LedgerResult<E15AllocationOutcome>

    fun recordUseAndAllocationInActiveTx(
        request: RecordPartnerCreditUseAndAllocationRequest
    ): E14E15LedgerResult<E14E15PairedOutcome>

    fun verifyPreCommitCardinalityInActiveTx(
        businessId: String,
        orderId: String,
        expectedTransactionId: String? = null,
        expectedCreditLotId: String? = null,
        expectedPartnerProfileId: String? = null
    ): E14E15LedgerResult<PartnerCreditUseAndAllocationPair>

    /**
     * Fail-closed DEC-144 correction/reversal request boundary.
     * Does not edit or delete E14/E15 rows and does not invent an uncontracted approval table.
     */
    fun requestCreditCorrectionApproval(
        request: CreditCorrectionApprovalRequest
    ): E14E15LedgerResult<Nothing>

    fun getUseTransactionByOrder(
        businessId: String,
        orderId: String
    ): E14E15LedgerResult<PartnerCreditTransaction?>

    fun getTransactionById(
        businessId: String,
        transactionId: String
    ): E14E15LedgerResult<PartnerCreditTransaction?>

    fun listTransactionsForPartner(
        businessId: String,
        partnerProfileId: String
    ): E14E15LedgerResult<List<PartnerCreditTransaction>>

    fun getAllocationByOrder(
        businessId: String,
        orderId: String
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?>

    fun getAllocationByTransaction(
        businessId: String,
        creditTransactionId: String
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?>

    fun getAllocationById(
        businessId: String,
        allocationId: String
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?>

    fun sumAllocatedCreditsForLot(
        businessId: String,
        creditLotId: String
    ): E14E15LedgerResult<Long>
}

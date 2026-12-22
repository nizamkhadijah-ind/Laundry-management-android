package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess

/**
 * Domain repository boundary for E14 `partner_credit_transactions` (DEC-144) and
 * E15 `partner_credit_usage_allocations` (DEC-145).
 *
 * **Caller-owned transaction & atomicity contract (for M3-B6):**
 * - All write and pre-commit cardinality primitives (`*InActiveTx`) MUST run inside an active
 *   caller-owned Room transaction (e.g., `database.runInTransaction { ... }`).
 * - This repository never opens an independent or nested Room transaction.
 * - Returning [E14E15LedgerResult.Rejected] does **not** automatically roll back the caller's Room
 *   transaction. Every caller MUST convert any `Rejected` outcome from ANY stage (E14 write,
 *   E15 allocation, paired write, or pre-commit verification) into an exception / rollback (for
 *   example via [E14E15LedgerResult.getOrThrow]) before the transaction block returns. Swallowing a
 *   `Rejected` result and letting the transaction commit violates DEC-144/DEC-145 atomicity.
 */
interface PartnerCreditLedgerRepository {

    /**
     * Records an E14 `USE` / `OUT` / `1`-credit transaction inside the caller's active transaction,
     * validating E13 lot eligibility via [PartnerCreditLotEligibilityEvaluator.evaluateEligibility].
     *
     * Caller MUST abort/roll back the active transaction (e.g., via `.getOrThrow()`) if this
     * returns [E14E15LedgerResult.Rejected].
     */
    fun recordUseTransactionInActiveTx(
        request: RecordPartnerCreditUseRequest
    ): E14E15LedgerResult<E14UseOutcome>

    /**
     * Records an E15 usage allocation (`credits_used = 1`) linked to an E14 `USE` transaction,
     * E13 lot, and B10 order inside the caller's active transaction, validating full E13 lot
     * eligibility via [PartnerCreditLotEligibilityEvaluator.evaluateEligibility] at the E14
     * transaction's stored timestamp (`createdAt`).
     *
     * Caller MUST abort/roll back the active transaction (e.g., via `.getOrThrow()`) if this
     * returns [E14E15LedgerResult.Rejected]; otherwise an earlier uncommitted E14 row in the same
     * transaction would risk committing without a matching E15 allocation.
     */
    fun recordUsageAllocationInActiveTx(
        request: RecordPartnerCreditAllocationRequest
    ): E14E15LedgerResult<E15AllocationOutcome>

    /**
     * Atomically composes E14 `USE` recording, E15 allocation recording, and pre-commit
     * cardinality/eligibility verification inside the caller's active transaction.
     *
     * Note: If the E14 insert succeeds and a subsequent E15 or pre-commit check returns
     * [E14E15LedgerResult.Rejected], the E14 row remains in the caller's uncommitted transaction
     * buffer until the caller throws/rolls back (e.g., via `.getOrThrow()`). Never swallow a
     * `Rejected` return value.
     */
    fun recordUseAndAllocationInActiveTx(
        request: RecordPartnerCreditUseAndAllocationRequest
    ): E14E15LedgerResult<E14E15PairedOutcome>

    /**
     * Pre-commit verification that the order's E14/E15 pair is 1-to-1 aligned, tenant-consistent,
     * within lot capacity, and references an E13 lot that satisfies
     * [PartnerCreditLotEligibilityEvaluator.evaluateEligibility] at the stored E14 `createdAt`.
     *
     * Caller MUST abort/roll back the active transaction (e.g., via `.getOrThrow()`) if this
     * returns [E14E15LedgerResult.Rejected].
     */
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

    fun getUseTransactionByOrder(
        businessId: String,
        orderId: String,
        operationAccess: DatabaseOperationAccess
    ): E14E15LedgerResult<PartnerCreditTransaction?> =
        getUseTransactionByOrder(businessId = businessId, orderId = orderId)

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

    fun getAllocationByOrder(
        businessId: String,
        orderId: String,
        operationAccess: DatabaseOperationAccess
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?> =
        getAllocationByOrder(businessId = businessId, orderId = orderId)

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

    fun sumAllocatedCreditsForLot(
        businessId: String,
        creditLotId: String,
        operationAccess: DatabaseOperationAccess
    ): E14E15LedgerResult<Long> =
        sumAllocatedCreditsForLot(businessId = businessId, creditLotId = creditLotId)
}

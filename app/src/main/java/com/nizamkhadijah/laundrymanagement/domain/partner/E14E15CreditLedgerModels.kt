package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity

/**
 * Normative constants for E14 `partner_credit_transactions` (DEC-144) and
 * E15 `partner_credit_usage_allocations` (DEC-145) in M3.
 */
object E14E15CreditLedgerContract {
    const val REQUIRED_CREDITS_PER_USE: Long = 1L
    const val REQUIRED_M3_TRANSACTION_TYPE: String = "USE"
    const val REQUIRED_M3_DIRECTION: String = "OUT"
}

/**
 * Schema transaction types for E14 `partner_credit_transactions`.
 *
 * In M3-B5, only [USE] is active for local persistence; all other types are rejected by both
 * application validation and DB trigger `trg_e14_credit_transactions_validate_insert`.
 */
enum class E14CreditTransactionType {
    GRANT,
    USE,
    EXPIRE,
    RESTORE,
    EXCHANGE,
    REVERSAL;

    companion object {
        fun fromWireValueOrNull(value: String): E14CreditTransactionType? =
            entries.firstOrNull { it.name == value }
    }
}

enum class E14CreditDirection {
    IN,
    OUT;

    companion object {
        fun fromWireValueOrNull(value: String): E14CreditDirection? =
            entries.firstOrNull { it.name == value }
    }
}

/**
 * Domain model for an immutable, append-only E14 `partner_credit_transactions` row.
 */
data class PartnerCreditTransaction(
    val id: String,
    val businessId: String,
    val partnerProfileId: String,
    val creditLotId: String,
    val transactionType: E14CreditTransactionType,
    val direction: E14CreditDirection,
    val credits: Long,
    val sourceOrderId: String,
    val referenceTransactionId: String?,
    val centralApprovalId: String?,
    val createdAt: Long
)

internal fun PartnerCreditTransactionEntity.toM3UseDomainOrNull(): PartnerCreditTransaction? {
    val parsedType = E14CreditTransactionType.fromWireValueOrNull(transactionType) ?: return null
    val parsedDirection = E14CreditDirection.fromWireValueOrNull(direction) ?: return null
    if (id.isBlank() ||
        businessId.isBlank() ||
        partnerProfileId.isBlank() ||
        creditLotId.isNullOrBlank() ||
        sourceOrderId.isNullOrBlank() ||
        referenceTransactionId != null ||
        centralApprovalId != null ||
        createdAt < 0L
    ) {
        return null
    }
    if (parsedType != E14CreditTransactionType.USE ||
        parsedDirection != E14CreditDirection.OUT ||
        credits != E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE
    ) {
        return null
    }
    return PartnerCreditTransaction(
        id = id,
        businessId = businessId,
        partnerProfileId = partnerProfileId,
        creditLotId = creditLotId,
        transactionType = parsedType,
        direction = parsedDirection,
        credits = credits,
        sourceOrderId = sourceOrderId,
        referenceTransactionId = referenceTransactionId,
        centralApprovalId = centralApprovalId,
        createdAt = createdAt
    )
}

/**
 * Domain model for an immutable, append-only E15 `partner_credit_usage_allocations` row.
 */
data class PartnerCreditUsageAllocation(
    val id: String,
    val businessId: String,
    val creditTransactionId: String,
    val creditLotId: String,
    val orderId: String,
    val creditsUsed: Long,
    val createdAt: Long
)

internal fun PartnerCreditUsageAllocationEntity.toDomainOrNull(): PartnerCreditUsageAllocation? {
    if (id.isBlank() ||
        businessId.isBlank() ||
        creditTransactionId.isBlank() ||
        creditLotId.isBlank() ||
        orderId.isBlank() ||
        creditsUsed != E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE ||
        createdAt < 0L
    ) {
        return null
    }
    return PartnerCreditUsageAllocation(
        id = id,
        businessId = businessId,
        creditTransactionId = creditTransactionId,
        creditLotId = creditLotId,
        orderId = orderId,
        creditsUsed = creditsUsed,
        createdAt = createdAt
    )
}

data class PartnerCreditUseAndAllocationPair(
    val transaction: PartnerCreditTransaction,
    val allocation: PartnerCreditUsageAllocation
)

data class RecordPartnerCreditUseRequest(
    val transactionId: String,
    val businessId: String,
    val partnerProfileId: String,
    val creditLotId: String?,
    val sourceOrderId: String?,
    val transactionTypeRaw: String = E14CreditTransactionType.USE.name,
    val directionRaw: String = E14CreditDirection.OUT.name,
    val credits: Long = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE,
    val referenceTransactionId: String? = null,
    val centralApprovalId: String? = null,
    val createdAtUtcMillis: Long
)

data class RecordPartnerCreditAllocationRequest(
    val allocationId: String,
    val businessId: String,
    val creditTransactionId: String,
    val creditLotId: String,
    val orderId: String,
    val creditsUsed: Long = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE,
    val createdAtUtcMillis: Long
)

data class RecordPartnerCreditUseAndAllocationRequest(
    val transactionId: String,
    val allocationId: String,
    val businessId: String,
    val partnerProfileId: String,
    val creditLotId: String?,
    val sourceOrderId: String?,
    val transactionTypeRaw: String = E14CreditTransactionType.USE.name,
    val directionRaw: String = E14CreditDirection.OUT.name,
    val credits: Long = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE,
    val referenceTransactionId: String? = null,
    val centralApprovalId: String? = null,
    val createdAtUtcMillis: Long
) {
    fun toUseRequest(): RecordPartnerCreditUseRequest = RecordPartnerCreditUseRequest(
        transactionId = transactionId,
        businessId = businessId,
        partnerProfileId = partnerProfileId,
        creditLotId = creditLotId,
        sourceOrderId = sourceOrderId,
        transactionTypeRaw = transactionTypeRaw,
        directionRaw = directionRaw,
        credits = credits,
        referenceTransactionId = referenceTransactionId,
        centralApprovalId = centralApprovalId,
        createdAtUtcMillis = createdAtUtcMillis
    )
}

/**
 * Request boundary for DEC-144 central-approval correction/reversal workflows.
 *
 * Fail-closed in M3-B5 because `central_approval_request_queue` (`H-L03`) is deferred to MVP
 * Lanjutan and is not part of the Room v9 schema contract.
 */
data class CreditCorrectionApprovalRequest(
    val businessId: String,
    val partnerProfileId: String,
    val referenceTransactionId: String,
    val requestedAction: E14CreditTransactionType,
    val reason: String,
    val requestedAtUtcMillis: Long
)

sealed interface E14UseOutcome {
    val transaction: PartnerCreditTransaction

    data class Recorded(override val transaction: PartnerCreditTransaction) : E14UseOutcome
    data class IdempotentExisting(override val transaction: PartnerCreditTransaction) : E14UseOutcome
}

sealed interface E15AllocationOutcome {
    val allocation: PartnerCreditUsageAllocation

    data class Recorded(override val allocation: PartnerCreditUsageAllocation) : E15AllocationOutcome
    data class IdempotentExisting(override val allocation: PartnerCreditUsageAllocation) : E15AllocationOutcome
}

sealed interface E14E15PairedOutcome {
    val pair: PartnerCreditUseAndAllocationPair

    data class Recorded(override val pair: PartnerCreditUseAndAllocationPair) : E14E15PairedOutcome
    data class IdempotentNoOp(override val pair: PartnerCreditUseAndAllocationPair) : E14E15PairedOutcome
}

sealed interface E14E15LedgerFailure {
    val reason: String

    data class InvalidInput(
        val field: String,
        override val reason: String
    ) : E14E15LedgerFailure

    data class MissingActiveTransaction(
        override val reason: String =
            "E14/E15 credit ledger write/pre-commit operations require an active caller-owned Room transaction."
    ) : E14E15LedgerFailure

    data class UnsupportedTransactionType(
        val transactionType: String,
        override val reason: String =
            "Transaction type '$transactionType' is rejected in M3; only USE is permitted."
    ) : E14E15LedgerFailure

    data class InvalidDirection(
        val direction: String,
        override val reason: String =
            "Direction '$direction' is rejected for M3 credit USE; expected OUT."
    ) : E14E15LedgerFailure

    data class InvalidCreditsAmount(
        val credits: Long,
        override val reason: String =
            "Credits amount $credits is rejected; M3 USE and allocation require exactly 1 credit."
    ) : E14E15LedgerFailure

    data class UnexpectedReferenceTransaction(
        val referenceTransactionId: String,
        override val reason: String =
            "E14 USE must have null reference_transaction_id (received '$referenceTransactionId')."
    ) : E14E15LedgerFailure

    data class UnexpectedCentralApprovalId(
        val centralApprovalId: String,
        override val reason: String =
            "Normal E14 USE must not supply central_approval_id (received '$centralApprovalId')."
    ) : E14E15LedgerFailure

    data class BusinessNotFound(
        val businessId: String,
        override val reason: String = "Business '$businessId' not found."
    ) : E14E15LedgerFailure

    data class PartnerProfileNotFound(
        val businessId: String,
        val partnerProfileId: String,
        override val reason: String =
            "Partner profile '$partnerProfileId' not found in business '$businessId'."
    ) : E14E15LedgerFailure

    data class OrderNotFound(
        val businessId: String,
        val orderId: String,
        override val reason: String = "Order '$orderId' not found in business '$businessId'."
    ) : E14E15LedgerFailure

    data class CreditLotNotFound(
        val businessId: String,
        val lotId: String,
        override val reason: String = "Credit lot '$lotId' not found in business '$businessId'."
    ) : E14E15LedgerFailure

    data class CreditLotIntegrityInvalid(
        val lotId: String,
        val underlyingFailure: E13CreditLotFailure,
        override val reason: String =
            "Credit lot '$lotId' failed persisted E13 integrity check: ${underlyingFailure.reason}"
    ) : E14E15LedgerFailure

    data class CreditLotIneligible(
        val lotId: String,
        val underlyingFailure: E13CreditLotFailure,
        override val reason: String =
            "Credit lot '$lotId' is ineligible for USE: ${underlyingFailure.reason}"
    ) : E14E15LedgerFailure

    data class PartnerMismatch(
        val expectedPartnerProfileId: String,
        val actualPartnerProfileId: String,
        override val reason: String =
            "Partner profile mismatch: expected '$expectedPartnerProfileId', got '$actualPartnerProfileId'."
    ) : E14E15LedgerFailure

    data class LotMismatch(
        val expectedLotId: String,
        val actualLotId: String,
        override val reason: String =
            "Credit lot mismatch: expected '$expectedLotId', got '$actualLotId'."
    ) : E14E15LedgerFailure

    data class OrderMismatch(
        val expectedOrderId: String,
        val actualOrderId: String,
        override val reason: String =
            "Order mismatch: expected '$expectedOrderId', got '$actualOrderId'."
    ) : E14E15LedgerFailure

    data class TransactionNotFound(
        val businessId: String,
        val transactionId: String,
        override val reason: String =
            "Credit transaction '$transactionId' not found in business '$businessId'."
    ) : E14E15LedgerFailure

    data class LotCapacityExceeded(
        val lotId: String,
        val creditsGranted: Long,
        val currentlyAllocated: Long,
        val requestedCredits: Long,
        override val reason: String =
            "Lot '$lotId' allocation capacity exceeded: allocated=$currentlyAllocated + requested=$requestedCredits > granted=$creditsGranted."
    ) : E14E15LedgerFailure

    data class DuplicateOrderCreditUse(
        val businessId: String,
        val orderId: String,
        val existingTransactionId: String,
        override val reason: String =
            "Conflicting E14 USE already exists for order '$orderId' in business '$businessId' (tx='$existingTransactionId')."
    ) : E14E15LedgerFailure

    data class DuplicateOrderAllocation(
        val businessId: String,
        val orderId: String,
        val existingAllocationId: String,
        override val reason: String =
            "Conflicting E15 allocation already exists for order '$orderId' in business '$businessId' (alloc='$existingAllocationId')."
    ) : E14E15LedgerFailure

    data class DuplicateTransactionAllocation(
        val businessId: String,
        val creditTransactionId: String,
        val existingAllocationId: String,
        override val reason: String =
            "Conflicting E15 allocation already exists for transaction '$creditTransactionId' in business '$businessId' (alloc='$existingAllocationId')."
    ) : E14E15LedgerFailure

    data class TransactionIdConflict(
        val businessId: String,
        val transactionId: String,
        override val reason: String =
            "E14 transaction id '$transactionId' conflicts with an existing record in business '$businessId'."
    ) : E14E15LedgerFailure

    data class AllocationIdConflict(
        val businessId: String,
        val allocationId: String,
        override val reason: String =
            "E15 allocation id '$allocationId' conflicts with an existing record in business '$businessId'."
    ) : E14E15LedgerFailure

    data class IncompleteCreditLedgerPair(
        val businessId: String,
        val orderId: String,
        val transactionId: String,
        override val reason: String =
            "Incomplete E14/E15 pair for order '$orderId' in business '$businessId': E14 tx '$transactionId' has no matching E15 allocation."
    ) : E14E15LedgerFailure

    data class OrphanAllocationDetected(
        val businessId: String,
        val allocationId: String?,
        val creditTransactionId: String,
        val orderId: String,
        override val reason: String =
            "Orphan E15 allocation '${allocationId ?: "<none>"}' detected for tx='$creditTransactionId', order='$orderId' in business '$businessId'."
    ) : E14E15LedgerFailure

    data class CardinalityViolation(
        val businessId: String,
        val orderId: String,
        override val reason: String
    ) : E14E15LedgerFailure

    data class CorruptedLedgerRecord(
        val recordId: String,
        override val reason: String
    ) : E14E15LedgerFailure

    data class PersistenceRejected(
        override val reason: String
    ) : E14E15LedgerFailure

    data class ApprovalQueueContractUnavailable(
        val requestedAction: E14CreditTransactionType,
        override val reason: String =
            "Correction/reversal action '${requestedAction.name}' cannot be queued locally because 'central_approval_request_queue' is outside Room v9 schema and central approval contract is not yet defined."
    ) : E14E15LedgerFailure
}

class E14E15LedgerException(
    val failure: E14E15LedgerFailure
) : IllegalStateException(failure.reason)

sealed interface E14E15LedgerResult<out T> {
    data class Verified<out T>(val value: T) : E14E15LedgerResult<T>
    data class Rejected(val failure: E14E15LedgerFailure) : E14E15LedgerResult<Nothing>

    fun getOrThrow(): T = when (this) {
        is Verified -> value
        is Rejected -> throw E14E15LedgerException(failure)
    }
}

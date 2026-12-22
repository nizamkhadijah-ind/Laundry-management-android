package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyCreditLedgerDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity
import com.nizamkhadijah.laundrymanagement.domain.partner.CreditCorrectionApprovalRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.DefaultPartnerCreditLotEligibilityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditDirection
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditTransactionType
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15CreditLedgerContract
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15PairedOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E14UseOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E15AllocationOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditGrantVerifier
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLot
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotEligibilityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditTransaction
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditUsageAllocation
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditUseAndAllocationPair
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditUseAndAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditUseRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.toDomainOrNull
import com.nizamkhadijah.laundrymanagement.domain.partner.toM3UseDomainOrNull

/**
 * Package-sealed write capability token required by `PartnerCreditTransactionDao` and
 * `PartnerCreditUsageAllocationDao`.
 *
 * Cannot be referenced without `@OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)`, cannot be
 * implemented outside `data.repository`, and its sole runtime instance is `private` inside
 * [RoomPartnerCreditLedgerRepository].
 */
@RepositoryOnlyCreditLedgerDaoWrite
sealed interface E14E15CreditLedgerDaoWriteAccess

/**
 * Room-backed repository enforcing E14 `partner_credit_transactions` (DEC-144) and
 * E15 `partner_credit_usage_allocations` (DEC-145).
 *
 * All `*InActiveTx` operations run strictly inside an active caller-owned Room transaction
 * (for M3-B6 atomic order composition) and never initiate nested or independent transactions.
 * Callers MUST convert any [E14E15LedgerResult.Rejected] result into an exception / transaction
 * rollback (e.g., via [E14E15LedgerResult.getOrThrow]) and never commit after a `Rejected` stage.
 */
class RoomPartnerCreditLedgerRepository(
    private val database: AppDatabase,
    private val grantVerifier: PartnerCreditGrantVerifier,
    private val eligibilityEvaluator: PartnerCreditLotEligibilityEvaluator =
        DefaultPartnerCreditLotEligibilityEvaluator(),
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null
) : PartnerCreditLedgerRepository {

    @OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)
    private object RepoWriteAccess : E14E15CreditLedgerDaoWriteAccess

    private val businessDao = database.businessDao()
    private val partnerProfileDao = database.perfumePartnerProfileDao()
    private val creditLotDao = database.partnerCreditLotDao()
    private val orderReferenceDao = database.orderReferenceDao()
    private val txDao = database.partnerCreditTransactionDao()
    private val allocDao = database.partnerCreditUsageAllocationDao()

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

    @OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)
    override fun recordUseTransactionInActiveTx(
        request: RecordPartnerCreditUseRequest
    ): E14E15LedgerResult<E14UseOutcome> {
        if (!database.inTransaction()) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.MissingActiveTransaction())
        }
        val validated = when (val v = validateUseRequestFields(request)) {
            is E14E15LedgerResult.Verified -> v.value
            is E14E15LedgerResult.Rejected -> return v
        }

        val tenantCheck = verifyBusinessPartnerOrderAndLot(
            businessId = validated.businessId,
            partnerProfileId = validated.partnerProfileId,
            orderId = validated.sourceOrderId,
            lotId = validated.creditLotId
        )
        val (lotEntity, lotDomain) = when (tenantCheck) {
            is E14E15LedgerResult.Verified -> tenantCheck.value
            is E14E15LedgerResult.Rejected -> return tenantCheck
        }

        val existingByTxId = txDao.getByIdInBusinessSync(validated.businessId, validated.transactionId)
        val existingByOrder = txDao.listBySourceOrderSync(validated.businessId, validated.sourceOrderId)

        if (existingByTxId != null && existingByTxId.sourceOrderId != validated.sourceOrderId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.TransactionIdConflict(
                    businessId = validated.businessId,
                    transactionId = validated.transactionId
                )
            )
        }

        if (existingByOrder.isNotEmpty()) {
            if (existingByOrder.size > 1) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CardinalityViolation(
                        businessId = validated.businessId,
                        orderId = validated.sourceOrderId,
                        reason = "Multiple E14 rows found for order '${validated.sourceOrderId}' in business '${validated.businessId}'."
                    )
                )
            }
            val existingTx = existingByOrder.single()
            if (!matchesUseRequest(existingTx, validated)) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.DuplicateOrderCreditUse(
                        businessId = validated.businessId,
                        orderId = validated.sourceOrderId,
                        existingTransactionId = existingTx.id
                    )
                )
            }
            val existingDomain = existingTx.toM3UseDomainOrNull()
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CorruptedLedgerRecord(
                        recordId = existingTx.id,
                        reason = "Existing E14 transaction '${existingTx.id}' violates M3 USE invariants."
                    )
                )

            // Fail-closed: a dangling E14 without matching E15 allocation must NEVER be treated as idempotent success.
            val pairCheck = verifyPreCommitCardinalityInternal(
                businessId = validated.businessId,
                orderId = validated.sourceOrderId,
                expectedTransactionId = existingDomain.id,
                expectedCreditLotId = existingDomain.creditLotId,
                expectedPartnerProfileId = existingDomain.partnerProfileId,
                preloadedLot = lotEntity to lotDomain
            )
            return when (pairCheck) {
                is E14E15LedgerResult.Verified ->
                    E14E15LedgerResult.Verified(E14UseOutcome.IdempotentExisting(pairCheck.value.transaction))
                is E14E15LedgerResult.Rejected -> pairCheck
            }
        }

        if (existingByTxId != null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.TransactionIdConflict(
                    businessId = validated.businessId,
                    transactionId = validated.transactionId
                )
            )
        }

        // Guard against pre-existing orphan E15 rows before inserting a fresh E14 row.
        val orphanByOrder = allocDao.listByOrderSync(validated.businessId, validated.sourceOrderId)
        if (orphanByOrder.isNotEmpty()) {
            val orphan = orphanByOrder.first()
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.OrphanAllocationDetected(
                    businessId = validated.businessId,
                    allocationId = orphan.id,
                    creditTransactionId = orphan.creditTransactionId,
                    orderId = orphan.orderId
                )
            )
        }
        val orphanByTx = allocDao.listByTransactionSync(validated.businessId, validated.transactionId)
        if (orphanByTx.isNotEmpty()) {
            val orphan = orphanByTx.first()
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.OrphanAllocationDetected(
                    businessId = validated.businessId,
                    allocationId = orphan.id,
                    creditTransactionId = orphan.creditTransactionId,
                    orderId = orphan.orderId
                )
            )
        }

        when (val eligibility = eligibilityEvaluator.evaluateEligibility(lotDomain, validated.createdAtUtcMillis)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CreditLotIneligible(
                        lotId = lotDomain.id,
                        underlyingFailure = eligibility.failure
                    )
                )
            }
        }

        val allocatedCredits = allocDao.sumAllocatedCreditsForLotSync(validated.businessId, lotDomain.id)
        if (allocatedCredits + E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE > lotDomain.creditsGranted) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotCapacityExceeded(
                    lotId = lotDomain.id,
                    creditsGranted = lotDomain.creditsGranted,
                    currentlyAllocated = allocatedCredits,
                    requestedCredits = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE
                )
            )
        }

        val entity = PartnerCreditTransactionEntity(
            id = validated.transactionId,
            businessId = validated.businessId,
            partnerProfileId = validated.partnerProfileId,
            creditLotId = validated.creditLotId,
            transactionType = E14CreditTransactionType.USE.name,
            direction = E14CreditDirection.OUT.name,
            credits = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE,
            sourceOrderId = validated.sourceOrderId,
            referenceTransactionId = null,
            centralApprovalId = null,
            createdAt = validated.createdAtUtcMillis
        )

        return try {
            txDao.insertUseTransactionSync(RepoWriteAccess, entity)
            val persistedDomain = entity.toM3UseDomainOrNull()
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CorruptedLedgerRecord(
                        recordId = entity.id,
                        reason = "Persisted E14 transaction '${entity.id}' failed invariant validation."
                    )
                )
            E14E15LedgerResult.Verified(E14UseOutcome.Recorded(persistedDomain))
        } catch (e: SQLiteConstraintException) {
            E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PersistenceRejected(
                    "SQLite constraint rejected E14 USE transaction '${entity.id}': ${e.message ?: "constraint violation"}"
                )
            )
        } catch (e: SQLiteException) {
            E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PersistenceRejected(
                    "SQLite rejected E14 USE transaction '${entity.id}': ${e.message ?: "database error"}"
                )
            )
        }
    }

    @OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)
    override fun recordUsageAllocationInActiveTx(
        request: RecordPartnerCreditAllocationRequest
    ): E14E15LedgerResult<E15AllocationOutcome> {
        if (!database.inTransaction()) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.MissingActiveTransaction())
        }
        val validationFailure = validateAllocationRequestFields(request)
        if (validationFailure != null) {
            return E14E15LedgerResult.Rejected(validationFailure)
        }

        if (businessDao.getBusinessByIdSync(request.businessId) == null) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.BusinessNotFound(request.businessId))
        }
        if (!orderReferenceDao.orderExistsInBusinessSync(request.businessId, request.orderId)) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.OrderNotFound(request.businessId, request.orderId)
            )
        }

        val lotEntity = creditLotDao.getByIdInBusinessSync(request.businessId, request.creditLotId)
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CreditLotNotFound(request.businessId, request.creditLotId)
            )
        val lotDomain = lotEntity.toDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = lotEntity.id,
                    reason = "Stored E13 lot '${lotEntity.id}' violates physical invariants."
                )
            )
        when (val grantIntegrity = grantVerifier.verifyPersistedGrant(lotEntity)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CreditLotIntegrityInvalid(
                        lotId = lotDomain.id,
                        underlyingFailure = grantIntegrity.failure
                    )
                )
            }
        }

        val txEntity = txDao.getByIdInBusinessSync(request.businessId, request.creditTransactionId)
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.OrphanAllocationDetected(
                    businessId = request.businessId,
                    allocationId = request.allocationId,
                    creditTransactionId = request.creditTransactionId,
                    orderId = request.orderId,
                    reason = "Orphan E15 allocation rejected: E14 transaction '${request.creditTransactionId}' does not exist in business '${request.businessId}'."
                )
            )
        val txDomain = txEntity.toM3UseDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = txEntity.id,
                    reason = "Referenced E14 transaction '${txEntity.id}' violates M3 USE invariants."
                )
            )
        if (partnerProfileDao.getByIdInBusinessSync(request.businessId, txDomain.partnerProfileId) == null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerProfileNotFound(
                    businessId = request.businessId,
                    partnerProfileId = txDomain.partnerProfileId
                )
            )
        }
        if (txDomain.creditLotId != request.creditLotId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotMismatch(
                    expectedLotId = txDomain.creditLotId,
                    actualLotId = request.creditLotId
                )
            )
        }
        if (txDomain.sourceOrderId != request.orderId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.OrderMismatch(
                    expectedOrderId = txDomain.sourceOrderId,
                    actualOrderId = request.orderId
                )
            )
        }
        if (lotDomain.partnerProfileId != txDomain.partnerProfileId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerMismatch(
                    expectedPartnerProfileId = lotDomain.partnerProfileId,
                    actualPartnerProfileId = txDomain.partnerProfileId
                )
            )
        }
        val txsForOrder = txDao.listBySourceOrderSync(request.businessId, request.orderId)
        if (txsForOrder.size != 1 || txsForOrder.single().id != txDomain.id) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = request.businessId,
                    orderId = request.orderId,
                    reason = "E14 order '${request.orderId}' cardinality anomaly (count=${txsForOrder.size})."
                )
            )
        }
        when (val eligibility = eligibilityEvaluator.evaluateEligibility(lotDomain, txDomain.createdAt)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CreditLotIneligible(
                        lotId = lotDomain.id,
                        underlyingFailure = eligibility.failure
                    )
                )
            }
        }

        val existingById = allocDao.getByIdInBusinessSync(request.businessId, request.allocationId)
        val existingByOrder = allocDao.listByOrderSync(request.businessId, request.orderId)
        val existingByTx = allocDao.listByTransactionSync(request.businessId, request.creditTransactionId)

        if (existingById != null && !matchesAllocationRequest(existingById, request)) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.AllocationIdConflict(
                    businessId = request.businessId,
                    allocationId = request.allocationId
                )
            )
        }
        if (existingByOrder.size > 1 || existingByTx.size > 1) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = request.businessId,
                    orderId = request.orderId,
                    reason = "Multiple E15 allocations detected (byOrder=${existingByOrder.size}, byTx=${existingByTx.size})."
                )
            )
        }
        val orderAlloc = existingByOrder.singleOrNull()
        val txAlloc = existingByTx.singleOrNull()
        if (orderAlloc != null && !matchesAllocationRequest(orderAlloc, request)) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.DuplicateOrderAllocation(
                    businessId = request.businessId,
                    orderId = request.orderId,
                    existingAllocationId = orderAlloc.id
                )
            )
        }
        if (txAlloc != null && !matchesAllocationRequest(txAlloc, request)) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.DuplicateTransactionAllocation(
                    businessId = request.businessId,
                    creditTransactionId = request.creditTransactionId,
                    existingAllocationId = txAlloc.id
                )
            )
        }
        if (orderAlloc != null && txAlloc != null) {
            if (orderAlloc.id != txAlloc.id) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CardinalityViolation(
                        businessId = request.businessId,
                        orderId = request.orderId,
                        reason = "Split-brain E15 allocations for order '${request.orderId}' and tx '${request.creditTransactionId}'."
                    )
                )
            }
            val existingDomain = orderAlloc.toDomainOrNull()
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CorruptedLedgerRecord(
                        recordId = orderAlloc.id,
                        reason = "Existing E15 allocation '${orderAlloc.id}' violates physical invariants."
                    )
                )
            return E14E15LedgerResult.Verified(E15AllocationOutcome.IdempotentExisting(existingDomain))
        }
        if (existingById != null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.AllocationIdConflict(
                    businessId = request.businessId,
                    allocationId = request.allocationId
                )
            )
        }

        val allocatedCredits = allocDao.sumAllocatedCreditsForLotSync(request.businessId, request.creditLotId)
        if (allocatedCredits + request.creditsUsed > lotDomain.creditsGranted) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotCapacityExceeded(
                    lotId = lotDomain.id,
                    creditsGranted = lotDomain.creditsGranted,
                    currentlyAllocated = allocatedCredits,
                    requestedCredits = request.creditsUsed
                )
            )
        }

        val entity = PartnerCreditUsageAllocationEntity(
            id = request.allocationId,
            businessId = request.businessId,
            creditTransactionId = request.creditTransactionId,
            creditLotId = request.creditLotId,
            orderId = request.orderId,
            creditsUsed = request.creditsUsed,
            createdAt = request.createdAtUtcMillis
        )

        return try {
            allocDao.insertUsageAllocationSync(RepoWriteAccess, entity)
            val persistedDomain = entity.toDomainOrNull()
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CorruptedLedgerRecord(
                        recordId = entity.id,
                        reason = "Persisted E15 allocation '${entity.id}' failed invariant validation."
                    )
                )
            E14E15LedgerResult.Verified(E15AllocationOutcome.Recorded(persistedDomain))
        } catch (e: SQLiteConstraintException) {
            E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PersistenceRejected(
                    "SQLite constraint rejected E15 allocation '${entity.id}': ${e.message ?: "constraint violation"}"
                )
            )
        } catch (e: SQLiteException) {
            E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PersistenceRejected(
                    "SQLite rejected E15 allocation '${entity.id}': ${e.message ?: "database error"}"
                )
            )
        }
    }

    override fun recordUseAndAllocationInActiveTx(
        request: RecordPartnerCreditUseAndAllocationRequest
    ): E14E15LedgerResult<E14E15PairedOutcome> {
        if (!database.inTransaction()) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.MissingActiveTransaction())
        }
        if (request.allocationId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("allocation_id", "E15 allocation id must not be blank.")
            )
        }
        val validatedUse = when (val v = validateUseRequestFields(request.toUseRequest())) {
            is E14E15LedgerResult.Verified -> v.value
            is E14E15LedgerResult.Rejected -> return v
        }

        // Check existing state for idempotency / conflict / partial state BEFORE executing fresh writes.
        val existingByOrder = txDao.listBySourceOrderSync(validatedUse.businessId, validatedUse.sourceOrderId)
        val existingByTxId = txDao.getByIdInBusinessSync(validatedUse.businessId, validatedUse.transactionId)
        val existingAllocById = allocDao.getByIdInBusinessSync(validatedUse.businessId, request.allocationId)
        val existingAllocsByOrder = allocDao.listByOrderSync(validatedUse.businessId, validatedUse.sourceOrderId)

        if (existingByOrder.isNotEmpty() || existingByTxId != null || existingAllocById != null || existingAllocsByOrder.isNotEmpty()) {
            if (existingByOrder.isEmpty()) {
                val orphan = existingAllocsByOrder.firstOrNull() ?: existingAllocById
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.OrphanAllocationDetected(
                        businessId = validatedUse.businessId,
                        allocationId = orphan?.id,
                        creditTransactionId = orphan?.creditTransactionId ?: validatedUse.transactionId,
                        orderId = orphan?.orderId ?: validatedUse.sourceOrderId
                    )
                )
            }
            if (existingByOrder.size > 1) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CardinalityViolation(
                        businessId = validatedUse.businessId,
                        orderId = validatedUse.sourceOrderId,
                        reason = "Multiple E14 transactions found for order '${validatedUse.sourceOrderId}'."
                    )
                )
            }
            val existingTx = existingByOrder.single()
            if (!matchesUseRequest(existingTx, validatedUse)) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.DuplicateOrderCreditUse(
                        businessId = validatedUse.businessId,
                        orderId = validatedUse.sourceOrderId,
                        existingTransactionId = existingTx.id
                    )
                )
            }
            if (existingAllocsByOrder.isEmpty()) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.IncompleteCreditLedgerPair(
                        businessId = validatedUse.businessId,
                        orderId = validatedUse.sourceOrderId,
                        transactionId = existingTx.id
                    )
                )
            }
            if (existingAllocsByOrder.size > 1) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CardinalityViolation(
                        businessId = validatedUse.businessId,
                        orderId = validatedUse.sourceOrderId,
                        reason = "Multiple E15 allocations found for order '${validatedUse.sourceOrderId}'."
                    )
                )
            }
            val allocRequest = RecordPartnerCreditAllocationRequest(
                allocationId = request.allocationId,
                businessId = validatedUse.businessId,
                creditTransactionId = validatedUse.transactionId,
                creditLotId = validatedUse.creditLotId,
                orderId = validatedUse.sourceOrderId,
                creditsUsed = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE,
                createdAtUtcMillis = validatedUse.createdAtUtcMillis
            )
            val existingAlloc = existingAllocsByOrder.single()
            if (!matchesAllocationRequest(existingAlloc, allocRequest)) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.DuplicateOrderAllocation(
                        businessId = validatedUse.businessId,
                        orderId = validatedUse.sourceOrderId,
                        existingAllocationId = existingAlloc.id
                    )
                )
            }
            if (existingAllocById != null && !matchesAllocationRequest(existingAllocById, allocRequest)) {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.AllocationIdConflict(
                        businessId = validatedUse.businessId,
                        allocationId = request.allocationId
                    )
                )
            }

            return when (
                val verifiedPair = verifyIdempotentPairInternal(
                    businessId = validatedUse.businessId,
                    orderId = validatedUse.sourceOrderId,
                    expectedTransactionId = validatedUse.transactionId,
                    expectedCreditLotId = validatedUse.creditLotId,
                    expectedPartnerProfileId = validatedUse.partnerProfileId
                )
            ) {
                is E14E15LedgerResult.Verified ->
                    E14E15LedgerResult.Verified(E14E15PairedOutcome.IdempotentNoOp(verifiedPair.value))
                is E14E15LedgerResult.Rejected -> verifiedPair
            }
        }

        val useResult = recordUseTransactionInActiveTx(request.toUseRequest())
        if (useResult is E14E15LedgerResult.Rejected) {
            return useResult
        }

        val allocResult = recordUsageAllocationInActiveTx(
            RecordPartnerCreditAllocationRequest(
                allocationId = request.allocationId,
                businessId = validatedUse.businessId,
                creditTransactionId = validatedUse.transactionId,
                creditLotId = validatedUse.creditLotId,
                orderId = validatedUse.sourceOrderId,
                creditsUsed = E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE,
                createdAtUtcMillis = validatedUse.createdAtUtcMillis
            )
        )
        if (allocResult is E14E15LedgerResult.Rejected) {
            return allocResult
        }

        return when (
            val cardinality = verifyPreCommitCardinalityInActiveTx(
                businessId = validatedUse.businessId,
                orderId = validatedUse.sourceOrderId,
                expectedTransactionId = validatedUse.transactionId,
                expectedCreditLotId = validatedUse.creditLotId,
                expectedPartnerProfileId = validatedUse.partnerProfileId
            )
        ) {
            is E14E15LedgerResult.Verified ->
                E14E15LedgerResult.Verified(E14E15PairedOutcome.Recorded(cardinality.value))
            is E14E15LedgerResult.Rejected -> cardinality
        }
    }

    override fun verifyPreCommitCardinalityInActiveTx(
        businessId: String,
        orderId: String,
        expectedTransactionId: String?,
        expectedCreditLotId: String?,
        expectedPartnerProfileId: String?
    ): E14E15LedgerResult<PartnerCreditUseAndAllocationPair> {
        if (!database.inTransaction()) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.MissingActiveTransaction())
        }
        return verifyPreCommitCardinalityInternal(
            businessId = businessId,
            orderId = orderId,
            expectedTransactionId = expectedTransactionId,
            expectedCreditLotId = expectedCreditLotId,
            expectedPartnerProfileId = expectedPartnerProfileId,
            preloadedLot = null
        )
    }

    override fun requestCreditCorrectionApproval(
        request: CreditCorrectionApprovalRequest
    ): E14E15LedgerResult<Nothing> {
        if (request.businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (request.partnerProfileId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("partner_profile_id", "partner_profile_id must not be blank.")
            )
        }
        if (request.referenceTransactionId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("reference_transaction_id", "reference_transaction_id must not be blank.")
            )
        }
        if (request.requestedAtUtcMillis < 0L) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("requested_at", "requested_at must be non-negative.")
            )
        }
        return E14E15LedgerResult.Rejected(
            E14E15LedgerFailure.ApprovalQueueContractUnavailable(request.requestedAction)
        )
    }

    override fun getUseTransactionByOrder(
        businessId: String,
        orderId: String
    ): E14E15LedgerResult<PartnerCreditTransaction?> =
        getUseTransactionByOrderInternal(businessId = businessId, orderId = orderId, operationAccess = null)

    override fun getUseTransactionByOrder(
        businessId: String,
        orderId: String,
        operationAccess: DatabaseOperationAccess
    ): E14E15LedgerResult<PartnerCreditTransaction?> =
        getUseTransactionByOrderInternal(businessId = businessId, orderId = orderId, operationAccess = operationAccess)

    private fun getUseTransactionByOrderInternal(
        businessId: String,
        orderId: String,
        operationAccess: DatabaseOperationAccess?
    ): E14E15LedgerResult<PartnerCreditTransaction?> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (orderId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("order_id", "order_id must not be blank.")
            )
        }
        val entity = withDbLease(operationAccess) {
            txDao.getUseByOrderSync(businessId, orderId)
        } ?: return E14E15LedgerResult.Verified(null)
        val domain = entity.toM3UseDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = entity.id,
                    reason = "Stored E14 transaction '${entity.id}' violates M3 USE invariants."
                )
            )
        return E14E15LedgerResult.Verified(domain)
    }

    override fun getTransactionById(
        businessId: String,
        transactionId: String
    ): E14E15LedgerResult<PartnerCreditTransaction?> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (transactionId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("transaction_id", "transaction_id must not be blank.")
            )
        }
        val entity = withDbLease {
            txDao.getByIdInBusinessSync(businessId, transactionId)
        } ?: return E14E15LedgerResult.Verified(null)
        val domain = entity.toM3UseDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = entity.id,
                    reason = "Stored E14 transaction '${entity.id}' violates M3 USE invariants."
                )
            )
        return E14E15LedgerResult.Verified(domain)
    }

    override fun listTransactionsForPartner(
        businessId: String,
        partnerProfileId: String
    ): E14E15LedgerResult<List<PartnerCreditTransaction>> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (partnerProfileId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("partner_profile_id", "partner_profile_id must not be blank.")
            )
        }
        val rows = withDbLease {
            txDao.listByPartnerSync(businessId, partnerProfileId)
        }
        val mapped = ArrayList<PartnerCreditTransaction>(rows.size)
        for (row in rows) {
            val domain = row.toM3UseDomainOrNull()
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CorruptedLedgerRecord(
                        recordId = row.id,
                        reason = "Stored E14 transaction '${row.id}' violates M3 USE invariants."
                    )
                )
            mapped.add(domain)
        }
        return E14E15LedgerResult.Verified(mapped)
    }

    override fun getAllocationByOrder(
        businessId: String,
        orderId: String
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?> =
        getAllocationByOrderInternal(businessId = businessId, orderId = orderId, operationAccess = null)

    override fun getAllocationByOrder(
        businessId: String,
        orderId: String,
        operationAccess: DatabaseOperationAccess
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?> =
        getAllocationByOrderInternal(businessId = businessId, orderId = orderId, operationAccess = operationAccess)

    private fun getAllocationByOrderInternal(
        businessId: String,
        orderId: String,
        operationAccess: DatabaseOperationAccess?
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (orderId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("order_id", "order_id must not be blank.")
            )
        }
        val entity = withDbLease(operationAccess) {
            allocDao.getByOrderSync(businessId, orderId)
        } ?: return E14E15LedgerResult.Verified(null)
        val domain = entity.toDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = entity.id,
                    reason = "Stored E15 allocation '${entity.id}' violates physical invariants."
                )
            )
        return E14E15LedgerResult.Verified(domain)
    }

    override fun getAllocationByTransaction(
        businessId: String,
        creditTransactionId: String
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (creditTransactionId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("credit_transaction_id", "credit_transaction_id must not be blank.")
            )
        }
        val entity = withDbLease {
            allocDao.getByTransactionSync(businessId, creditTransactionId)
        } ?: return E14E15LedgerResult.Verified(null)
        val domain = entity.toDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = entity.id,
                    reason = "Stored E15 allocation '${entity.id}' violates physical invariants."
                )
            )
        return E14E15LedgerResult.Verified(domain)
    }

    override fun getAllocationById(
        businessId: String,
        allocationId: String
    ): E14E15LedgerResult<PartnerCreditUsageAllocation?> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (allocationId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("allocation_id", "allocation_id must not be blank.")
            )
        }
        val entity = withDbLease {
            allocDao.getByIdInBusinessSync(businessId, allocationId)
        } ?: return E14E15LedgerResult.Verified(null)
        val domain = entity.toDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = entity.id,
                    reason = "Stored E15 allocation '${entity.id}' violates physical invariants."
                )
            )
        return E14E15LedgerResult.Verified(domain)
    }

    override fun sumAllocatedCreditsForLot(
        businessId: String,
        creditLotId: String
    ): E14E15LedgerResult<Long> =
        sumAllocatedCreditsForLotInternal(businessId = businessId, creditLotId = creditLotId, operationAccess = null)

    override fun sumAllocatedCreditsForLot(
        businessId: String,
        creditLotId: String,
        operationAccess: DatabaseOperationAccess
    ): E14E15LedgerResult<Long> =
        sumAllocatedCreditsForLotInternal(
            businessId = businessId,
            creditLotId = creditLotId,
            operationAccess = operationAccess
        )

    private fun sumAllocatedCreditsForLotInternal(
        businessId: String,
        creditLotId: String,
        operationAccess: DatabaseOperationAccess?
    ): E14E15LedgerResult<Long> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (creditLotId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("credit_lot_id", "credit_lot_id must not be blank.")
            )
        }
        val sum = withDbLease(operationAccess) {
            allocDao.sumAllocatedCreditsForLotSync(businessId, creditLotId)
        }
        return E14E15LedgerResult.Verified(sum)
    }

    private fun verifyPreCommitCardinalityInternal(
        businessId: String,
        orderId: String,
        expectedTransactionId: String?,
        expectedCreditLotId: String?,
        expectedPartnerProfileId: String?,
        preloadedLot: Pair<PartnerCreditLotEntity, PartnerCreditLot>?
    ): E14E15LedgerResult<PartnerCreditUseAndAllocationPair> {
        val (pair, lotDomain) = when (
            val structural = verifyPairStructuralAndLotIntegrityInternal(
                businessId = businessId,
                orderId = orderId,
                expectedTransactionId = expectedTransactionId,
                expectedCreditLotId = expectedCreditLotId,
                expectedPartnerProfileId = expectedPartnerProfileId,
                preloadedLot = preloadedLot
            )
        ) {
            is E14E15LedgerResult.Verified -> structural.value
            is E14E15LedgerResult.Rejected -> return structural
        }

        when (val eligibility = eligibilityEvaluator.evaluateEligibility(lotDomain, pair.transaction.createdAt)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CreditLotIneligible(
                        lotId = lotDomain.id,
                        underlyingFailure = eligibility.failure
                    )
                )
            }
        }

        val totalAllocatedForLot = allocDao.sumAllocatedCreditsForLotSync(businessId, lotDomain.id)
        if (totalAllocatedForLot > lotDomain.creditsGranted) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotCapacityExceeded(
                    lotId = lotDomain.id,
                    creditsGranted = lotDomain.creditsGranted,
                    currentlyAllocated = totalAllocatedForLot,
                    requestedCredits = 0L
                )
            )
        }

        return E14E15LedgerResult.Verified(pair)
    }

    private fun verifyIdempotentPairInternal(
        businessId: String,
        orderId: String,
        expectedTransactionId: String,
        expectedCreditLotId: String,
        expectedPartnerProfileId: String
    ): E14E15LedgerResult<PartnerCreditUseAndAllocationPair> {
        val (pair, lotDomain) = when (
            val structural = verifyPairStructuralAndLotIntegrityInternal(
                businessId = businessId,
                orderId = orderId,
                expectedTransactionId = expectedTransactionId,
                expectedCreditLotId = expectedCreditLotId,
                expectedPartnerProfileId = expectedPartnerProfileId,
                preloadedLot = null
            )
        ) {
            is E14E15LedgerResult.Verified -> structural.value
            is E14E15LedgerResult.Rejected -> return structural
        }

        when (val eligibility = eligibilityEvaluator.evaluateEligibility(lotDomain, pair.transaction.createdAt)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> {
                val failure = eligibility.failure
                if (failure is E13CreditLotFailure.LotDepleted &&
                    lotDomain.status == PartnerCreditLotStatus.DEPLETED
                ) {
                    // An idempotent replay of an already-committed order may legitimately find the
                    // lot DEPLETED because the original commit consumed its last remaining credit.
                    // Still reject if the lot was already expired at the stored transaction time.
                    if (lotDomain.expiresAt <= pair.transaction.createdAt) {
                        return E14E15LedgerResult.Rejected(
                            E14E15LedgerFailure.CreditLotIneligible(
                                lotId = lotDomain.id,
                                underlyingFailure = E13CreditLotFailure.LotExpired(
                                    lotId = lotDomain.id,
                                    expiresAt = lotDomain.expiresAt,
                                    evaluatedAtUtcMillis = pair.transaction.createdAt
                                )
                            )
                        )
                    }
                } else {
                    return E14E15LedgerResult.Rejected(
                        E14E15LedgerFailure.CreditLotIneligible(
                            lotId = lotDomain.id,
                            underlyingFailure = failure
                        )
                    )
                }
            }
        }

        val totalAllocatedForLot = allocDao.sumAllocatedCreditsForLotSync(businessId, lotDomain.id)
        if (totalAllocatedForLot > lotDomain.creditsGranted) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotCapacityExceeded(
                    lotId = lotDomain.id,
                    creditsGranted = lotDomain.creditsGranted,
                    currentlyAllocated = totalAllocatedForLot,
                    requestedCredits = 0L
                )
            )
        }

        return E14E15LedgerResult.Verified(pair)
    }

    private fun verifyPairStructuralAndLotIntegrityInternal(
        businessId: String,
        orderId: String,
        expectedTransactionId: String?,
        expectedCreditLotId: String?,
        expectedPartnerProfileId: String?,
        preloadedLot: Pair<PartnerCreditLotEntity, PartnerCreditLot>?
    ): E14E15LedgerResult<Pair<PartnerCreditUseAndAllocationPair, PartnerCreditLot>> {
        if (businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (orderId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("order_id", "order_id must not be blank.")
            )
        }
        if (businessDao.getBusinessByIdSync(businessId) == null) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.BusinessNotFound(businessId))
        }
        if (!orderReferenceDao.orderExistsInBusinessSync(businessId, orderId)) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.OrderNotFound(businessId, orderId))
        }

        if (allocDao.countOrphanAllocationsForOrderSync(businessId, orderId) > 0) {
            val orphan = allocDao.listByOrderSync(businessId, orderId).firstOrNull()
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.OrphanAllocationDetected(
                    businessId = businessId,
                    allocationId = orphan?.id,
                    creditTransactionId = orphan?.creditTransactionId.orEmpty(),
                    orderId = orderId
                )
            )
        }

        val txs = txDao.listBySourceOrderSync(businessId, orderId)
        val allocsByOrder = allocDao.listByOrderSync(businessId, orderId)
        if (txs.isEmpty()) {
            if (allocsByOrder.isNotEmpty()) {
                val orphan = allocsByOrder.first()
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.OrphanAllocationDetected(
                        businessId = businessId,
                        allocationId = orphan.id,
                        creditTransactionId = orphan.creditTransactionId,
                        orderId = orderId
                    )
                )
            }
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = businessId,
                    orderId = orderId,
                    reason = "Pre-commit check failed: expected 1 E14 USE transaction for order '$orderId', found 0."
                )
            )
        }
        if (txs.size != 1) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = businessId,
                    orderId = orderId,
                    reason = "Pre-commit check failed: expected 1 E14 USE transaction for order '$orderId', found ${txs.size}."
                )
            )
        }

        val txEntity = txs.single()
        val txDomain = txEntity.toM3UseDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = txEntity.id,
                    reason = "E14 transaction '${txEntity.id}' violates M3 USE invariants."
                )
            )

        if (expectedTransactionId != null && txDomain.id != expectedTransactionId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.TransactionIdConflict(
                    businessId = businessId,
                    transactionId = expectedTransactionId
                )
            )
        }
        if (expectedCreditLotId != null && txDomain.creditLotId != expectedCreditLotId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotMismatch(
                    expectedLotId = expectedCreditLotId,
                    actualLotId = txDomain.creditLotId
                )
            )
        }
        if (expectedPartnerProfileId != null && txDomain.partnerProfileId != expectedPartnerProfileId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerMismatch(
                    expectedPartnerProfileId = expectedPartnerProfileId,
                    actualPartnerProfileId = txDomain.partnerProfileId
                )
            )
        }

        val allocsByTx = allocDao.listByTransactionSync(businessId, txDomain.id)
        if (allocsByOrder.isEmpty() || allocsByTx.isEmpty()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.IncompleteCreditLedgerPair(
                    businessId = businessId,
                    orderId = orderId,
                    transactionId = txDomain.id
                )
            )
        }
        if (allocsByOrder.size != 1 || allocsByTx.size != 1) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = businessId,
                    orderId = orderId,
                    reason = "Pre-commit check failed: expected 1 E15 allocation for order '$orderId' and tx '${txDomain.id}' (byOrder=${allocsByOrder.size}, byTx=${allocsByTx.size})."
                )
            )
        }

        val allocByOrder = allocsByOrder.single()
        val allocByTx = allocsByTx.single()
        if (allocByOrder.id != allocByTx.id) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = businessId,
                    orderId = orderId,
                    reason = "Pre-commit check failed: order allocation '${allocByOrder.id}' differs from tx allocation '${allocByTx.id}'."
                )
            )
        }
        val allocDomain = allocByOrder.toDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = allocByOrder.id,
                    reason = "E15 allocation '${allocByOrder.id}' violates physical invariants."
                )
            )

        if (allocDomain.businessId != txDomain.businessId ||
            allocDomain.creditTransactionId != txDomain.id ||
            allocDomain.orderId != txDomain.sourceOrderId
        ) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CardinalityViolation(
                    businessId = businessId,
                    orderId = orderId,
                    reason = "Pre-commit check failed: E15 allocation '${allocDomain.id}' is not aligned with E14 tx '${txDomain.id}'."
                )
            )
        }
        if (allocDomain.creditLotId != txDomain.creditLotId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.LotMismatch(
                    expectedLotId = txDomain.creditLotId,
                    actualLotId = allocDomain.creditLotId
                )
            )
        }

        if (partnerProfileDao.getByIdInBusinessSync(businessId, txDomain.partnerProfileId) == null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerProfileNotFound(businessId, txDomain.partnerProfileId)
            )
        }

        val (lotEntity, lotDomain) = if (preloadedLot != null && preloadedLot.second.id == txDomain.creditLotId) {
            preloadedLot
        } else {
            val loaded = creditLotDao.getByIdInBusinessSync(businessId, txDomain.creditLotId)
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CreditLotNotFound(businessId, txDomain.creditLotId)
                )
            val domain = loaded.toDomainOrNull()
                ?: return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CorruptedLedgerRecord(
                        recordId = loaded.id,
                        reason = "E13 lot '${loaded.id}' violates physical invariants."
                    )
                )
            when (val grantCheck = grantVerifier.verifyPersistedGrant(loaded)) {
                is E13CreditLotResult.Verified -> Unit
                is E13CreditLotResult.Rejected -> {
                    return E14E15LedgerResult.Rejected(
                        E14E15LedgerFailure.CreditLotIntegrityInvalid(
                            lotId = domain.id,
                            underlyingFailure = grantCheck.failure
                        )
                    )
                }
            }
            loaded to domain
        }

        if (lotEntity.partnerProfileId != txDomain.partnerProfileId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerMismatch(
                    expectedPartnerProfileId = lotDomain.partnerProfileId,
                    actualPartnerProfileId = txDomain.partnerProfileId
                )
            )
        }

        return E14E15LedgerResult.Verified(PartnerCreditUseAndAllocationPair(txDomain, allocDomain) to lotDomain)
    }

    private fun verifyBusinessPartnerOrderAndLot(
        businessId: String,
        partnerProfileId: String,
        orderId: String,
        lotId: String
    ): E14E15LedgerResult<Pair<PartnerCreditLotEntity, PartnerCreditLot>> {
        if (businessDao.getBusinessByIdSync(businessId) == null) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.BusinessNotFound(businessId))
        }
        if (partnerProfileDao.getByIdInBusinessSync(businessId, partnerProfileId) == null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerProfileNotFound(businessId, partnerProfileId)
            )
        }
        if (!orderReferenceDao.orderExistsInBusinessSync(businessId, orderId)) {
            return E14E15LedgerResult.Rejected(E14E15LedgerFailure.OrderNotFound(businessId, orderId))
        }
        val lotEntity = creditLotDao.getByIdInBusinessSync(businessId, lotId)
            ?: return E14E15LedgerResult.Rejected(E14E15LedgerFailure.CreditLotNotFound(businessId, lotId))
        val lotDomain = lotEntity.toDomainOrNull()
            ?: return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.CorruptedLedgerRecord(
                    recordId = lotEntity.id,
                    reason = "Stored E13 lot '${lotEntity.id}' violates physical invariants."
                )
            )
        if (lotDomain.partnerProfileId != partnerProfileId) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.PartnerMismatch(
                    expectedPartnerProfileId = lotDomain.partnerProfileId,
                    actualPartnerProfileId = partnerProfileId
                )
            )
        }
        when (val grantCheck = grantVerifier.verifyPersistedGrant(lotEntity)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> {
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CreditLotIntegrityInvalid(
                        lotId = lotDomain.id,
                        underlyingFailure = grantCheck.failure
                    )
                )
            }
        }
        return E14E15LedgerResult.Verified(lotEntity to lotDomain)
    }

    private data class ValidatedUseRequest(
        val transactionId: String,
        val businessId: String,
        val partnerProfileId: String,
        val creditLotId: String,
        val sourceOrderId: String,
        val createdAtUtcMillis: Long
    )

    private fun validateUseRequestFields(
        request: RecordPartnerCreditUseRequest
    ): E14E15LedgerResult<ValidatedUseRequest> {
        if (request.transactionId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("id", "E14 transaction id must not be blank.")
            )
        }
        if (request.businessId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (request.partnerProfileId.isBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("partner_profile_id", "partner_profile_id must not be blank.")
            )
        }
        if (request.creditLotId.isNullOrBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("credit_lot_id", "E14 USE requires non-blank credit_lot_id.")
            )
        }
        if (request.sourceOrderId.isNullOrBlank()) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput("source_order_id", "E14 USE requires non-blank source_order_id.")
            )
        }
        if (request.transactionTypeRaw != E14CreditTransactionType.USE.name) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.UnsupportedTransactionType(request.transactionTypeRaw)
            )
        }
        if (request.directionRaw != E14CreditDirection.OUT.name) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidDirection(request.directionRaw)
            )
        }
        if (request.credits != E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidCreditsAmount(request.credits)
            )
        }
        if (request.referenceTransactionId != null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.UnexpectedReferenceTransaction(request.referenceTransactionId)
            )
        }
        if (request.centralApprovalId != null) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.UnexpectedCentralApprovalId(request.centralApprovalId)
            )
        }
        if (request.createdAtUtcMillis < 0L) {
            return E14E15LedgerResult.Rejected(
                E14E15LedgerFailure.InvalidInput(
                    "created_at",
                    "E14 created_at must be non-negative (received ${request.createdAtUtcMillis})."
                )
            )
        }
        return E14E15LedgerResult.Verified(
            ValidatedUseRequest(
                transactionId = request.transactionId,
                businessId = request.businessId,
                partnerProfileId = request.partnerProfileId,
                creditLotId = request.creditLotId,
                sourceOrderId = request.sourceOrderId,
                createdAtUtcMillis = request.createdAtUtcMillis
            )
        )
    }

    private fun validateAllocationRequestFields(
        request: RecordPartnerCreditAllocationRequest
    ): E14E15LedgerFailure? {
        if (request.allocationId.isBlank()) {
            return E14E15LedgerFailure.InvalidInput("id", "E15 allocation id must not be blank.")
        }
        if (request.businessId.isBlank()) {
            return E14E15LedgerFailure.InvalidInput("business_id", "business_id must not be blank.")
        }
        if (request.creditTransactionId.isBlank()) {
            return E14E15LedgerFailure.InvalidInput(
                "credit_transaction_id",
                "credit_transaction_id must not be blank."
            )
        }
        if (request.creditLotId.isBlank()) {
            return E14E15LedgerFailure.InvalidInput("credit_lot_id", "credit_lot_id must not be blank.")
        }
        if (request.orderId.isBlank()) {
            return E14E15LedgerFailure.InvalidInput("order_id", "order_id must not be blank.")
        }
        if (request.creditsUsed != E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE) {
            return E14E15LedgerFailure.InvalidCreditsAmount(request.creditsUsed)
        }
        if (request.createdAtUtcMillis < 0L) {
            return E14E15LedgerFailure.InvalidInput(
                "created_at",
                "E15 created_at must be non-negative (received ${request.createdAtUtcMillis})."
            )
        }
        return null
    }

    private fun matchesUseRequest(
        entity: PartnerCreditTransactionEntity,
        validated: ValidatedUseRequest
    ): Boolean {
        return entity.id == validated.transactionId &&
            entity.businessId == validated.businessId &&
            entity.partnerProfileId == validated.partnerProfileId &&
            entity.creditLotId == validated.creditLotId &&
            entity.transactionType == E14CreditTransactionType.USE.name &&
            entity.direction == E14CreditDirection.OUT.name &&
            entity.credits == E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE &&
            entity.sourceOrderId == validated.sourceOrderId &&
            entity.referenceTransactionId == null &&
            entity.centralApprovalId == null &&
            entity.createdAt == validated.createdAtUtcMillis
    }

    private fun matchesAllocationRequest(
        entity: PartnerCreditUsageAllocationEntity,
        request: RecordPartnerCreditAllocationRequest
    ): Boolean {
        return entity.id == request.allocationId &&
            entity.businessId == request.businessId &&
            entity.creditTransactionId == request.creditTransactionId &&
            entity.creditLotId == request.creditLotId &&
            entity.orderId == request.orderId &&
            entity.creditsUsed == request.creditsUsed &&
            entity.createdAt == request.createdAtUtcMillis
    }

    companion object {
        @RepositoryOnlyCreditLedgerDaoWrite
        internal fun isAuthorizedWriteAccess(access: E14E15CreditLedgerDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}

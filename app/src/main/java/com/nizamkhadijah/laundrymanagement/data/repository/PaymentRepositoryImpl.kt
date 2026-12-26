package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainDOrderPaymentStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPaymentDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentSettlementEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import com.nizamkhadijah.laundrymanagement.domain.payment.AddPaymentToSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ApproveOrRejectOrderAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CancelSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.EmployeeCreditAllocationProjection
import com.nizamkhadijah.laundrymanagement.domain.payment.EmployeeDepositAllocationProjection
import com.nizamkhadijah.laundrymanagement.domain.payment.EmployeeOrderAllocationProjection
import com.nizamkhadijah.laundrymanagement.domain.payment.EmployeePaymentComponentProjection
import com.nizamkhadijah.laundrymanagement.domain.payment.EmployeePaymentSettlementProjection
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderPaymentSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthorizationActor
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentCreditAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentDepositAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryPage
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentOrderAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.PendingApprovalAllocationSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ReverseConfirmedPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.SettlementStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import com.nizamkhadijah.laundrymanagement.domain.security.SessionMutationLease
import java.util.UUID
import java.util.concurrent.Callable
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.annotations.VisibleForTesting

/**
 * Atomic M5-PAY-02 Payment Data Layer repository implementation.
 *
 * All mutations run inside ONE Room `runInTransaction` protected by [ProcessAuthSessionStore]
 * lease verification and serialize through [writeMutex] + post-rollback idempotency resolution.
 */
@OptIn(RepositoryOnlyPaymentDaoWrite::class, RepositoryOnlyDomainDOrderPaymentStatusWrite::class)
class PaymentRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val failureInjectionHook: PaymentWriteFailureInjectionHook = PaymentWriteFailureInjectionHook {},
    private val observationCheckpointHook: PaymentObservationCheckpointHook = PaymentObservationCheckpointHook {}
) : PaymentRepository {

    constructor(
        database: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
        databaseOperationCoordinator: DatabaseOperationCoordinator,
        jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        utcTimeProvider: () -> Long = { System.currentTimeMillis() },
        uuidGenerator: () -> String = { UUID.randomUUID().toString() }
    ) : this(
        database = database,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = documentNumberSequenceAllocator,
        databaseOperationCoordinator = databaseOperationCoordinator,
        jcsCanonicalizer = jcsCanonicalizer,
        ioDispatcher = ioDispatcher,
        utcTimeProvider = utcTimeProvider,
        uuidGenerator = uuidGenerator,
        failureInjectionHook = PaymentWriteFailureInjectionHook {},
        observationCheckpointHook = PaymentObservationCheckpointHook {}
    )

    private object RepoWriteAccess : DomainDPaymentDaoWriteAccess
    private object OrderPaymentStatusWriteAccess : DomainDOrderPaymentStatusWriteAccess

    private val orderDao = database.orderDao()
    private val financialAccountDao = database.financialAccountDao()
    private val paymentMethodDao = database.paymentMethodDao()
    private val paymentSettlementDao = database.paymentSettlementDao()
    private val paymentDao = database.paymentDao()
    private val paymentOrderAllocationDao = database.paymentOrderAllocationDao()
    private val paymentDepositAllocationDao = database.paymentDepositAllocationDao()
    private val paymentCreditAllocationDao = database.paymentCreditAllocationDao()
    private val financialTransactionDao = database.financialTransactionDao()
    private val accountTransactionDao = database.accountTransactionDao()
    private val auditLogDao = database.auditLogDao()

    private val authSupport = PaymentAuthorizationSupport(
        businessDao = database.businessDao(),
        userDao = database.userDao(),
        userPermissionDao = database.userPermissionDao(),
        userSessionDao = database.userSessionDao()
    )
    private val payloadHasher = PaymentCanonicalPayloadHasher(jcsCanonicalizer)
    private val assembler = PaymentDomainAssembler(
        settlementDao = paymentSettlementDao,
        paymentDao = paymentDao,
        paymentMethodDao = paymentMethodDao,
        orderAllocationDao = paymentOrderAllocationDao,
        depositAllocationDao = paymentDepositAllocationDao,
        creditAllocationDao = paymentCreditAllocationDao,
        financialTransactionDao = financialTransactionDao,
        accountTransactionDao = accountTransactionDao
    )
    private val coordinator = PaymentPostingCoordinator(
        writeAccess = RepoWriteAccess,
        orderPaymentStatusWriteAccess = OrderPaymentStatusWriteAccess,
        orderDao = orderDao,
        financialAccountDao = financialAccountDao,
        paymentSettlementDao = paymentSettlementDao,
        paymentDao = paymentDao,
        paymentOrderAllocationDao = paymentOrderAllocationDao,
        paymentDepositAllocationDao = paymentDepositAllocationDao,
        paymentCreditAllocationDao = paymentCreditAllocationDao,
        financialTransactionDao = financialTransactionDao,
        accountTransactionDao = accountTransactionDao,
        uuidGenerator = uuidGenerator,
        failureInjectionHook = failureInjectionHook,
        additionalOrderPaidAmount = { businessId, orderId ->
            database.customerDepositDao().sumOrderPaymentsSync(businessId, orderId) +
                database.customerCreditDao().sumOrderPaymentsSync(businessId, orderId)
        },
        onOrderReceivableSync = { businessId, orderId, nowUtc ->
            ReceivableRepositoryImpl.syncOrderReceivableInternalSync(database, businessId, orderId, nowUtc)
        }
    )
    private val reversalCoordinator = PaymentReversalCoordinator(
        paymentWriteAccess = RepoWriteAccess,
        paymentDao = paymentDao,
        paymentOrderAllocationDao = paymentOrderAllocationDao,
        paymentDepositAllocationDao = paymentDepositAllocationDao,
        paymentCreditAllocationDao = paymentCreditAllocationDao,
        financialTransactionDao = financialTransactionDao,
        refundDao = database.refundDao(),
        customerDepositDao = database.customerDepositDao(),
        customerCreditDao = database.customerCreditDao(),
        postingCoordinator = coordinator,
        onOrderReceivableSync = { businessId, orderId, nowUtc ->
            ReceivableRepositoryImpl.syncOrderReceivableInternalSync(database, businessId, orderId, nowUtc)
        },
        uuidGenerator = uuidGenerator
    )

    private val writeMutex = Mutex()

    override fun observeActivePaymentMethods(
        requestedBusinessId: String?
    ): Flow<PaymentReadResult<List<PaymentMethodSummary>>> = observeTenantScopedActiveList(
        requestedBusinessId = requestedBusinessId,
        daoFlowFactory = { businessId -> paymentMethodDao.observeActiveByBusiness(businessId) },
        mapper = { it.toSummary() }
    )

    override suspend fun listActivePaymentMethods(
        requestedBusinessId: String?
    ): PaymentReadResult<List<PaymentMethodSummary>> = executeAuthorizedRead(
        requestedBusinessId = requestedBusinessId,
        policy = PaymentAccessPolicy.RECEIVE_PAYMENT
    ) { actor ->
        PaymentReadResult.Success(
            paymentMethodDao.listActiveByBusinessSync(actor.businessId).map { it.toSummary() }
        )
    }

    override fun observeActivePaymentAccounts(
        requestedBusinessId: String?
    ): Flow<PaymentReadResult<List<FinancialAccountSummary>>> = observeTenantScopedActiveList(
        requestedBusinessId = requestedBusinessId,
        daoFlowFactory = { businessId -> financialAccountDao.observeActiveByBusiness(businessId) },
        mapper = { it.toSummary() }
    )

    override suspend fun listActivePaymentAccounts(
        requestedBusinessId: String?
    ): PaymentReadResult<List<FinancialAccountSummary>> = executeAuthorizedRead(
        requestedBusinessId = requestedBusinessId,
        policy = PaymentAccessPolicy.RECEIVE_PAYMENT
    ) { actor ->
        PaymentReadResult.Success(
            financialAccountDao.listActiveByBusinessSync(actor.businessId).map { it.toSummary() }
        )
    }

    override suspend fun listFinancialAccountsWithBalances(
        requestedBusinessId: String?
    ): PaymentReadResult<List<FinancialAccountBalance>> = executeAuthorizedRead(
        requestedBusinessId = requestedBusinessId,
        policy = PaymentAccessPolicy.OWNER_ONLY
    ) { actor ->
        val accounts = financialAccountDao.listActiveByBusinessSync(actor.businessId)
        val balances = accounts.map { account ->
            val delta = financialAccountDao.computePostedLedgerDeltaSync(actor.businessId, account.id)
            FinancialAccountBalance(
                account = account.toSummary(),
                openingBalance = account.openingBalance,
                postedLedgerDelta = delta,
                currentBalance = account.openingBalance + delta
            )
        }
        PaymentReadResult.Success(balances)
    }

    override suspend fun getOrderPaymentSummary(
        orderId: String,
        requestedBusinessId: String?
    ): PaymentReadResult<OrderPaymentSummary> {
        val normalizedOrderId = orderId.trim()
        if (normalizedOrderId.isEmpty()) {
            return PaymentReadResult.ValidationFailure(
                field = "order_id",
                message = "ID pesanan wajib diisi."
            )
        }
        return executeAuthorizedRead(
            requestedBusinessId = requestedBusinessId,
            policy = PaymentAccessPolicy.RECEIVE_PAYMENT
        ) { actor ->
            val order = paymentDao.getOrderByIdInBusinessSync(actor.businessId, normalizedOrderId)
                ?: return@executeAuthorizedRead PaymentReadResult.NotFound(
                    entityType = "order",
                    entityId = normalizedOrderId,
                    message = "Pesanan tidak ditemukan pada bisnis ini."
                )
            val orderStatus = runCatching { OrderStatus.fromStorage(order.orderStatus) }.getOrElse {
                return@executeAuthorizedRead PaymentReadResult.DatabaseFailure(
                    message = "Status pesanan tidak valid."
                )
            }
            val paymentStatus = runCatching { PaymentStatus.fromStorage(order.paymentStatus) }.getOrElse {
                return@executeAuthorizedRead PaymentReadResult.DatabaseFailure(
                    message = "Status pembayaran pesanan tidak valid."
                )
            }
            val balancePaid = database.customerDepositDao().sumOrderPaymentsSync(
                businessId = actor.businessId,
                orderId = order.id
            ) + database.customerCreditDao().sumOrderPaymentsSync(
                businessId = actor.businessId,
                orderId = order.id
            )
            val activeReserved = paymentOrderAllocationDao.sumActiveReservedForOrderSync(
                businessId = actor.businessId,
                orderId = order.id
            ) + balancePaid
            val paidRefunds = paymentOrderAllocationDao.sumPaidRefundsForOrderSync(
                businessId = actor.businessId,
                orderId = order.id
            )
            val netPaid = paymentOrderAllocationDao.computeNetPaidForOrderSync(
                businessId = actor.businessId,
                orderId = order.id
            ) + balancePaid
            val collectibleCeiling = order.grandTotal + paidRefunds
            val outstanding = if (orderStatus == OrderStatus.CANCELLED) {
                0L
            } else {
                (collectibleCeiling - activeReserved).coerceAtLeast(0L)
            }
            PaymentReadResult.Success(
                OrderPaymentSummary(
                    orderId = order.id,
                    businessId = actor.businessId,
                    orderStatus = orderStatus,
                    paymentStatus = paymentStatus,
                    grandTotal = order.grandTotal,
                    netPaidAmount = netPaid,
                    activeReservedAmount = activeReserved,
                    paidRefundsAmount = paidRefunds,
                    collectibleCeilingAmount = collectibleCeiling,
                    outstandingAmount = outstanding
                )
            )
        }
    }

    override suspend fun createSettlementWithPayments(
        request: CreateSettlementWithPaymentsRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val settlementKey = request.settlementIdempotencyKey.trim()
        if (settlementKey.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "settlement_idempotency_key",
                message = "Idempotency key settlement wajib diisi."
            )
        }
        if (request.components.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "components",
                message = "Settlement wajib memiliki minimal satu komponen pembayaran."
            )
        }

        val validatedComponents = mutableListOf<ValidatedComponentInput>()
        val seenComponentKeys = mutableSetOf<String>()
        request.components.forEachIndexed { idx, rawComponent ->
            val (validated, errorPair) = PaymentInputValidator.validateComponent(rawComponent, idx)
            if (errorPair != null || validated == null) {
                val (field, msg) = errorPair ?: ("components[$idx]" to "Komponen pembayaran tidak valid.")
                return PaymentMutationResult.ValidationFailure(field = field, message = msg)
            }
            if (!seenComponentKeys.add(validated.idempotencyKey)) {
                return PaymentMutationResult.ValidationFailure(
                    field = "components[$idx].idempotency_key",
                    message = "Idempotency key komponen pembayaran tidak boleh duplikat dalam satu settlement."
                )
            }
            validatedComponents += validated
        }

        val trimmedNotes = request.notes?.trim()?.takeIf { it.isNotEmpty() }
        val nowUtcMillis = utcTimeProvider()
        if (nowUtcMillis < 0L) {
            return PaymentMutationResult.ValidationFailure(
                field = "created_at",
                message = "Waktu perangkat tidak valid."
            )
        }

        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
            resultSanitizer = { actor, result -> result.sanitizeForActor(actor) },
            prepareBeforeDbLease = { sessionBusinessId ->
                val settlementHash = payloadHasher.hashCreateSettlement(
                    businessId = sessionBusinessId,
                    notes = trimmedNotes,
                    components = validatedComponents.map { it.toCanonical() }
                )
                val componentHashes = validatedComponents.map { component ->
                    payloadHasher.hashPaymentComponent(
                        businessId = sessionBusinessId,
                        settlementId = null,
                        component = component.toCanonical()
                    )
                }
                settlementHash to componentHashes
            },
            onConstraintRace = { actor, _ ->
                resolveCreateSettlementConstraintRaceSync(
                    actor = actor,
                    settlementKey = settlementKey,
                    trimmedNotes = trimmedNotes,
                    validatedComponents = validatedComponents
                )
            }
        ) { actor, (settlementHash, componentHashes), leaseInvalidationCheck ->

            val existingSettlement = paymentSettlementDao.getByIdempotencyKeySync(actor.businessId, settlementKey)
            if (existingSettlement != null) {
                return@executeAuthorizedMutation evaluateSettlementIdempotency(
                    businessId = actor.businessId,
                    existing = existingSettlement,
                    incomingHash = settlementHash,
                    idempotencyKey = settlementKey
                ).sanitizeForActor(actor)
            }

            validatedComponents.forEach { component ->
                val existingPayment = paymentDao.getByIdempotencyKeySync(actor.businessId, component.idempotencyKey)
                if (existingPayment != null) {
                    return@executeAuthorizedMutation PaymentMutationResult.IdempotencyConflict(
                        businessId = actor.businessId,
                        idempotencyKey = component.idempotencyKey,
                        existingResourceId = existingPayment.id,
                        message = "Idempotency key komponen pembayaran sudah dipakai pada transaksi lain."
                    ).sanitizeForActor(actor)
                }
            }

            val resolvedMethods = validateComponentReferencesSync(actor, validatedComponents)
            val settlementId = requireUuid("payment_settlement")
            val settlementNumber = allocateDocumentNumberSync(
                businessId = actor.businessId,
                documentType = DocumentType.SETTLEMENT,
                prefix = PREFIX_SETTLEMENT,
                timestampUtcMillis = nowUtcMillis
            )

            paymentSettlementDao.insertSync(
                RepoWriteAccess,
                PaymentSettlementEntity(
                    id = settlementId,
                    businessId = actor.businessId,
                    settlementNumber = settlementNumber,
                    idempotencyKey = settlementKey,
                    payloadHash = settlementHash,
                    settlementStatus = SETTLEMENT_OPEN,
                    createdByUserId = actor.userId,
                    completedByUserId = null,
                    completedAt = null,
                    notes = trimmedNotes,
                    createdAt = nowUtcMillis
                )
            )
            failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.AFTER_SETTLEMENT_INSERT)

            validatedComponents.forEachIndexed { idx, component ->
                val method = resolvedMethods.getValue(idx)
                val componentPayloadHash = componentHashes[idx]
                insertAndProcessComponentSync(
                    actor = actor,
                    settlementId = settlementId,
                    component = component,
                    componentPayloadHash = componentPayloadHash,
                    method = method,
                    nowUtcMillis = nowUtcMillis
                )
            }

            coordinator.tryCompleteSettlementIfEligibleSync(
                businessId = actor.businessId,
                settlementId = settlementId,
                completedByUserId = actor.userId,
                completedAtUtcMillis = nowUtcMillis
            )

            leaseInvalidationCheck()?.let { reason ->
                throw PaymentPostingAbortException(reason.toPaymentMutationAuthFailure())
            }

            val detail = assembler.loadSettlementDetailSync(actor.businessId, settlementId)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat ulang settlement setelah penyimpanan.")
                )
            PaymentMutationResult.Success(data = detail.sanitizeForActor(actor), replayed = false)
        }
    }

    override suspend fun addPaymentToSettlement(
        request: AddPaymentToSettlementRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val settlementId = request.settlementId.trim()
        if (settlementId.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "settlement_id",
                message = "ID settlement wajib diisi."
            )
        }
        val (validatedComponent, errorPair) = PaymentInputValidator.validateComponent(request.component, 0)
        if (errorPair != null || validatedComponent == null) {
            val (field, msg) = errorPair ?: ("component" to "Komponen pembayaran tidak valid.")
            return PaymentMutationResult.ValidationFailure(field = field, message = msg)
        }
        val nowUtcMillis = utcTimeProvider()
        if (nowUtcMillis < 0L) {
            return PaymentMutationResult.ValidationFailure(
                field = "received_at",
                message = "Waktu perangkat tidak valid."
            )
        }

        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
            resultSanitizer = { actor, result -> result.sanitizeForActor(actor) },
            prepareBeforeDbLease = { sessionBusinessId ->
                payloadHasher.hashPaymentComponent(
                    businessId = sessionBusinessId,
                    settlementId = settlementId,
                    component = validatedComponent.toCanonical()
                )
            },
            onConstraintRace = { actor, _ ->
                resolveAddPaymentConstraintRaceSync(
                    actor = actor,
                    targetSettlementId = settlementId,
                    validatedComponent = validatedComponent
                )
            }
        ) { actor, componentHash, leaseInvalidationCheck ->
            val existingPayment = paymentDao.getByIdempotencyKeySync(
                actor.businessId,
                validatedComponent.idempotencyKey
            )
            if (existingPayment != null) {
                return@executeAuthorizedMutation evaluatePaymentComponentIdempotency(
                    businessId = actor.businessId,
                    targetSettlementId = settlementId,
                    existing = existingPayment,
                    incomingHash = componentHash
                ).sanitizeForActor(actor)
            }

            val settlement = paymentSettlementDao.getByIdInBusinessSync(actor.businessId, settlementId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment_settlement",
                    entityId = settlementId,
                    message = "Settlement pembayaran tidak ditemukan pada bisnis ini."
                )
            if (settlement.settlementStatus != SETTLEMENT_OPEN) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "SETTLEMENT_NOT_OPEN",
                    message = "Komponen baru hanya dapat ditambahkan pada settlement berstatus OPEN."
                )
            }

            val resolvedMethods = validateComponentReferencesSync(actor, listOf(validatedComponent))
            insertAndProcessComponentSync(
                actor = actor,
                settlementId = settlement.id,
                component = validatedComponent,
                componentPayloadHash = componentHash,
                method = resolvedMethods.getValue(0),
                nowUtcMillis = nowUtcMillis
            )

            coordinator.tryCompleteSettlementIfEligibleSync(
                businessId = actor.businessId,
                settlementId = settlement.id,
                completedByUserId = actor.userId,
                completedAtUtcMillis = nowUtcMillis
            )

            leaseInvalidationCheck()?.let { reason ->
                throw PaymentPostingAbortException(reason.toPaymentMutationAuthFailure())
            }

            val detail = assembler.loadSettlementDetailSync(actor.businessId, settlement.id)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat settlement setelah penambahan pembayaran.")
                )
            PaymentMutationResult.Success(data = detail.sanitizeForActor(actor), replayed = false)
        }
    }

    override suspend fun confirmNonCashPayment(
        request: ConfirmNonCashPaymentRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val paymentId = request.paymentId.trim()
        if (paymentId.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "payment_id",
                message = "ID pembayaran wajib diisi."
            )
        }
        val confirmKey = request.idempotencyKey.trim()
        if (confirmKey.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "idempotency_key",
                message = "Idempotency key konfirmasi wajib diisi."
            )
        }
        val (validatedAllocations, allocError) = PaymentInputValidator.validateAllocations(request.allocations)
        if (allocError != null || validatedAllocations == null) {
            val (field, msg) = allocError ?: ("allocations" to "Alokasi konfirmasi tidak valid.")
            return PaymentMutationResult.ValidationFailure(field = field, message = msg)
        }
        if (validatedAllocations.isEmpty) {
            return PaymentMutationResult.ValidationFailure(
                field = "allocations",
                message = "Konfirmasi pembayaran wajib menyertakan minimal satu alokasi."
            )
        }
        val approvalReason = request.ownerApprovalReasonForCrossPayer?.trim()?.takeIf { it.isNotEmpty() }
        val nowUtcMillis = utcTimeProvider()
        if (nowUtcMillis < 0L) {
            return PaymentMutationResult.ValidationFailure(
                field = "confirmed_at",
                message = "Waktu perangkat tidak valid."
            )
        }

        val scopedFtKey = confirmFtIdempotencyKey(confirmKey)

        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.OWNER_ONLY,
            prepareBeforeDbLease = { sessionBusinessId ->
                payloadHasher.hashConfirmNonCash(
                    businessId = sessionBusinessId,
                    paymentId = paymentId,
                    allocations = validatedAllocations.toCanonical(),
                    ownerApprovalReasonForCrossPayer = approvalReason
                )
            },
            onConstraintRace = { actor, incomingConfirmHash ->
                resolveConfirmRaceSync(
                    businessId = actor.businessId,
                    paymentId = paymentId,
                    confirmKey = confirmKey,
                    scopedFtKey = scopedFtKey,
                    incomingConfirmHash = incomingConfirmHash
                )
            }
        ) { actor, incomingConfirmHash, leaseInvalidationCheck ->

            val existingFt = financialTransactionDao.getByIdempotencyKeySync(actor.businessId, scopedFtKey)
            if (existingFt != null) {
                return@executeAuthorizedMutation evaluateConfirmIdempotency(
                    businessId = actor.businessId,
                    existingPaymentId = existingFt.paymentId,
                    requestedPaymentId = paymentId,
                    confirmKey = confirmKey,
                    scopedFtKey = scopedFtKey,
                    incomingConfirmHash = incomingConfirmHash
                )
            }

            val payment = paymentDao.getByIdInBusinessSync(actor.businessId, paymentId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment",
                    entityId = paymentId,
                    message = "Data pembayaran tidak ditemukan pada bisnis ini."
                )

            if (payment.paymentStatus != PAYMENT_PENDING) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "PAYMENT_STATUS_${payment.paymentStatus}",
                    message = "Hanya pembayaran berstatus PENDING yang dapat dikonfirmasi."
                )
            }

            val settlement = paymentSettlementDao.getByIdInBusinessSync(actor.businessId, payment.settlementId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment_settlement",
                    entityId = payment.settlementId,
                    message = "Settlement induk tidak ditemukan."
                )
            if (settlement.settlementStatus != SETTLEMENT_OPEN) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "SETTLEMENT_NOT_OPEN",
                    message = "Settlement sudah berstatus ${settlement.settlementStatus}."
                )
            }

            val method = paymentMethodDao.getByIdInBusinessSync(actor.businessId, payment.paymentMethodId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment_method",
                    entityId = payment.paymentMethodId,
                    message = "Metode pembayaran tidak ditemukan."
                )
            if (method.status != ACTIVE_STATUS) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "PAYMENT_METHOD_INACTIVE",
                    message = "Metode pembayaran sudah tidak aktif."
                )
            }
            val account = financialAccountDao.getByIdInBusinessSync(actor.businessId, payment.financialAccountId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "financial_account",
                    entityId = payment.financialAccountId,
                    message = "Akun keuangan tidak ditemukan."
                )
            if (account.status != ACTIVE_STATUS) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "FINANCIAL_ACCOUNT_INACTIVE",
                    message = "Akun keuangan sudah tidak aktif."
                )
            }

            coordinator.postAndConfirmPaymentSync(
                actor = actor,
                payment = payment,
                allocations = validatedAllocations,
                financialTransactionIdempotencyKey = scopedFtKey,
                ownerApprovalReasonForCrossPayer = approvalReason,
                nowUtcMillis = nowUtcMillis
            )

            val confirmAuditPayload = AuditPayloadSerializer.serializeForAction(
                action = AuditAction.PAYMENT_CONFIRMED,
                fields = mapOf(
                    "payment_id" to payment.id,
                    "settlement_id" to settlement.id,
                    "idempotency_key" to confirmKey,
                    "payload_hash" to incomingConfirmHash
                )
            )
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = requireUuid("audit_log"),
                    businessId = actor.businessId,
                    actorUserId = actor.userId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.PAYMENT_CONFIRMED,
                    entityType = AuditEntityType.PAYMENT,
                    entityId = payment.id,
                    beforeData = null,
                    afterData = confirmAuditPayload,
                    reason = null,
                    deviceId = null,
                    correlationId = scopedFtKey,
                    createdAt = nowUtcMillis
                )
            )

            coordinator.tryCompleteSettlementIfEligibleSync(
                businessId = actor.businessId,
                settlementId = settlement.id,
                completedByUserId = actor.userId,
                completedAtUtcMillis = nowUtcMillis
            )

            leaseInvalidationCheck()?.let { reason ->
                throw PaymentPostingAbortException(reason.toPaymentMutationAuthFailure())
            }

            val detail = assembler.loadSettlementDetailSync(actor.businessId, settlement.id)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat ulang settlement setelah konfirmasi.")
                )
            PaymentMutationResult.Success(data = detail, replayed = false)
        }
    }

    override suspend fun rejectPendingPayment(
        request: RejectPendingPaymentRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val paymentId = request.paymentId.trim()
        if (paymentId.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "payment_id",
                message = "ID pembayaran wajib diisi."
            )
        }
        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.OWNER_ONLY,
            prepareBeforeDbLease = { Unit }
        ) { actor, _, leaseInvalidationCheck ->
            val payment = paymentDao.getByIdInBusinessSync(actor.businessId, paymentId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment",
                    entityId = paymentId,
                    message = "Data pembayaran tidak ditemukan pada bisnis ini."
                )
            if (payment.paymentStatus == PAYMENT_REJECTED) {
                val detail = assembler.loadSettlementDetailSync(actor.businessId, payment.settlementId)
                    ?: return@executeAuthorizedMutation PaymentMutationResult.DatabaseFailure("Gagal memuat settlement.")
                return@executeAuthorizedMutation PaymentMutationResult.Success(data = detail, replayed = true)
            }
            if (payment.paymentStatus != PAYMENT_PENDING) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "PAYMENT_STATUS_${payment.paymentStatus}",
                    message = "Hanya pembayaran berstatus PENDING yang dapat ditolak."
                )
            }

            val rejectedRows = paymentDao.markRejectedSync(RepoWriteAccess, actor.businessId, payment.id)
            if (rejectedRows != 1) {
                return@executeAuthorizedMutation PaymentMutationResult.LifecycleRejected(
                    message = "Gagal menolak pembayaran PENDING."
                )
            }
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = requireUuid("audit_log"),
                    businessId = actor.businessId,
                    actorUserId = actor.userId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.PAYMENT_REJECTED,
                    entityType = AuditEntityType.PAYMENT,
                    entityId = payment.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        AuditAction.PAYMENT_REJECTED,
                        mapOf(
                            "payment_id" to payment.id,
                            "settlement_id" to payment.settlementId,
                            "payment_status" to PAYMENT_REJECTED
                        )
                    ),
                    reason = null,
                    deviceId = null,
                    correlationId = payment.settlementId,
                    createdAt = utcTimeProvider().coerceAtLeast(0L)
                )
            )

            leaseInvalidationCheck()?.let { reason ->
                throw PaymentPostingAbortException(reason.toPaymentMutationAuthFailure())
            }

            val detail = assembler.loadSettlementDetailSync(actor.businessId, payment.settlementId)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat settlement setelah penolakan.")
                )
            PaymentMutationResult.Success(data = detail, replayed = false)
        }
    }

    override suspend fun cancelSettlement(
        request: CancelSettlementRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val settlementId = request.settlementId.trim()
        if (settlementId.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "settlement_id",
                message = "ID settlement wajib diisi."
            )
        }
        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.OWNER_ONLY,
            prepareBeforeDbLease = { Unit }
        ) { actor, _, leaseInvalidationCheck ->
            val settlement = paymentSettlementDao.getByIdInBusinessSync(actor.businessId, settlementId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment_settlement",
                    entityId = settlementId,
                    message = "Settlement pembayaran tidak ditemukan."
                )
            if (settlement.settlementStatus == SETTLEMENT_CANCELLED) {
                val detail = assembler.loadSettlementDetailSync(actor.businessId, settlement.id)
                    ?: return@executeAuthorizedMutation PaymentMutationResult.DatabaseFailure("Gagal memuat settlement.")
                return@executeAuthorizedMutation PaymentMutationResult.Success(data = detail, replayed = true)
            }
            if (settlement.settlementStatus != SETTLEMENT_OPEN) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "SETTLEMENT_STATUS_${settlement.settlementStatus}",
                    message = "Hanya settlement berstatus OPEN yang dapat dibatalkan."
                )
            }

            val cancelledRows = paymentSettlementDao.markCancelledSync(RepoWriteAccess, actor.businessId, settlement.id)
            if (cancelledRows != 1) {
                return@executeAuthorizedMutation PaymentMutationResult.LifecycleRejected(
                    message = "Settlement tidak dapat dibatalkan pada status saat ini."
                )
            }
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = requireUuid("audit_log"),
                    businessId = actor.businessId,
                    actorUserId = actor.userId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.PAYMENT_SETTLEMENT_CANCELLED,
                    entityType = AuditEntityType.PAYMENT_SETTLEMENT,
                    entityId = settlement.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        AuditAction.PAYMENT_SETTLEMENT_CANCELLED,
                        mapOf(
                            "settlement_id" to settlement.id,
                            "settlement_number" to settlement.settlementNumber,
                            "settlement_status" to SETTLEMENT_CANCELLED
                        )
                    ),
                    reason = null,
                    deviceId = null,
                    correlationId = settlement.id,
                    createdAt = utcTimeProvider().coerceAtLeast(0L)
                )
            )

            leaseInvalidationCheck()?.let { reason ->
                throw PaymentPostingAbortException(reason.toPaymentMutationAuthFailure())
            }

            val detail = assembler.loadSettlementDetailSync(actor.businessId, settlement.id)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat ulang settlement setelah pembatalan.")
                )
            PaymentMutationResult.Success(data = detail, replayed = false)
        }
    }

    override suspend fun approveOrRejectOrderAllocation(
        request: ApproveOrRejectOrderAllocationRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val allocationId = request.allocationId.trim()
        if (allocationId.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "allocation_id",
                message = "ID alokasi pesanan wajib diisi."
            )
        }
        val reason = request.reason.trim()
        if (reason.isEmpty()) {
            return PaymentMutationResult.ValidationFailure(
                field = "reason",
                message = "Alasan persetujuan/penolakan alokasi lintas pembayar wajib diisi."
            )
        }
        val nowUtcMillis = utcTimeProvider()
        if (nowUtcMillis < 0L) {
            return PaymentMutationResult.ValidationFailure(
                field = "approved_at",
                message = "Waktu perangkat tidak valid."
            )
        }

        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.OWNER_ONLY,
            prepareBeforeDbLease = { Unit }
        ) { actor, _, leaseInvalidationCheck ->
            val allocation = paymentOrderAllocationDao.getByIdInBusinessSync(actor.businessId, allocationId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment_order_allocation",
                    entityId = allocationId,
                    message = "Alokasi pesanan tidak ditemukan pada bisnis ini."
                )
            val payment = paymentDao.getByIdInBusinessSync(actor.businessId, allocation.paymentId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment",
                    entityId = allocation.paymentId,
                    message = "Pembayaran induk alokasi tidak ditemukan."
                )

            val targetStatus = if (request.approve) {
                OrderAllocationStatus.CONFIRMED.name
            } else {
                OrderAllocationStatus.REJECTED.name
            }
            if (allocation.allocationStatus == targetStatus &&
                allocation.approvalReason?.trim() == reason
            ) {
                val detail = assembler.loadSettlementDetailSync(actor.businessId, payment.settlementId)
                    ?: return@executeAuthorizedMutation PaymentMutationResult.DatabaseFailure("Gagal memuat settlement.")
                return@executeAuthorizedMutation PaymentMutationResult.Success(data = detail, replayed = true)
            }
            if (allocation.allocationStatus != OrderAllocationStatus.PENDING.name) {
                return@executeAuthorizedMutation PaymentMutationResult.NotEligible(
                    reason = "ALLOCATION_STATUS_${allocation.allocationStatus}",
                    message = "Hanya alokasi berstatus PENDING yang dapat diproses."
                )
            }

            val updatedRows = paymentOrderAllocationDao.approveOrRejectPendingSync(
                access = RepoWriteAccess,
                businessId = actor.businessId,
                allocationId = allocation.id,
                newStatus = targetStatus,
                approvedByUserId = actor.userId,
                approvedAt = nowUtcMillis,
                approvalReason = reason
            )
            if (updatedRows != 1) {
                return@executeAuthorizedMutation PaymentMutationResult.LifecycleRejected(
                    message = "Gagal memperbarui status persetujuan alokasi pesanan."
                )
            }

            if (request.approve) {
                recalculateOrderPaymentStatusAndReceivableSync(
                    database = database,
                    businessId = actor.businessId,
                    orderId = allocation.orderId,
                    updatedAtUtc = nowUtcMillis
                )
                coordinator.tryCompleteSettlementIfEligibleSync(
                    businessId = actor.businessId,
                    settlementId = payment.settlementId,
                    completedByUserId = actor.userId,
                    completedAtUtcMillis = nowUtcMillis
                )
            }
            val auditAction = if (request.approve) {
                AuditAction.PAYMENT_ALLOCATION_APPROVED
            } else {
                AuditAction.PAYMENT_ALLOCATION_REJECTED
            }
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = requireUuid("audit_log"),
                    businessId = actor.businessId,
                    actorUserId = actor.userId,
                    actorType = AuditActorType.USER.name,
                    action = auditAction,
                    entityType = AuditEntityType.PAYMENT_ORDER_ALLOCATION,
                    entityId = allocation.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        auditAction,
                        mapOf(
                            "allocation_id" to allocation.id,
                            "payment_id" to payment.id,
                            "order_id" to allocation.orderId,
                            "allocation_status" to targetStatus
                        )
                    ),
                    reason = reason,
                    deviceId = null,
                    correlationId = payment.settlementId,
                    createdAt = nowUtcMillis
                )
            )

            leaseInvalidationCheck()?.let { invalidReason ->
                throw PaymentPostingAbortException(invalidReason.toPaymentMutationAuthFailure())
            }

            val detail = assembler.loadSettlementDetailSync(actor.businessId, payment.settlementId)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat settlement setelah persetujuan alokasi.")
                )
            PaymentMutationResult.Success(data = detail, replayed = false)
        }
    }

    override suspend fun reverseConfirmedPayment(
        request: ReverseConfirmedPaymentRequest
    ): PaymentMutationResult<PaymentSettlementDetail> {
        val paymentId = request.paymentId.trim()
        val reason = request.reason.trim()
        if (paymentId.isEmpty()) {
            return PaymentMutationResult.ValidationFailure("payment_id", "ID pembayaran wajib diisi.")
        }
        if (reason.isEmpty()) {
            return PaymentMutationResult.ValidationFailure("reason", "Alasan pembatalan (reversal) wajib diisi.")
        }
        val nowUtcMillis = utcTimeProvider()
        if (nowUtcMillis < 0L) {
            return PaymentMutationResult.ValidationFailure("reversed_at", "Waktu perangkat tidak valid.")
        }
        return executeAuthorizedMutation(
            requestedBusinessId = request.businessId,
            policy = PaymentAccessPolicy.OWNER_ONLY,
            prepareBeforeDbLease = { Unit }
        ) { actor, _, leaseInvalidationCheck ->
            val owner = actor as PaymentAuthorizationActor.Owner
            val payment = paymentDao.getByIdInBusinessSync(owner.businessId, paymentId)
                ?: return@executeAuthorizedMutation PaymentMutationResult.NotFound(
                    entityType = "payment",
                    entityId = paymentId,
                    message = "Pembayaran tidak ditemukan."
                )
            if (payment.paymentStatus == PAYMENT_REVERSED) {
                val detail = assembler.loadSettlementDetailSync(owner.businessId, payment.settlementId)
                    ?: return@executeAuthorizedMutation PaymentMutationResult.DatabaseFailure("Gagal memuat settlement.")
                return@executeAuthorizedMutation PaymentMutationResult.Success(data = detail, replayed = true)
            }
            val outcome = reversalCoordinator.reverseConfirmedPaymentSync(
                actor = owner,
                paymentId = payment.id,
                reversalReason = reason,
                nowUtcMillis = nowUtcMillis
            )
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = requireUuid("audit_log"),
                    businessId = owner.businessId,
                    actorUserId = owner.userId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.PAYMENT_REVERSED,
                    entityType = AuditEntityType.PAYMENT,
                    entityId = payment.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        AuditAction.PAYMENT_REVERSED,
                        mapOf(
                            "payment_id" to payment.id,
                            "settlement_id" to payment.settlementId,
                            "payment_status" to PAYMENT_REVERSED,
                            "net_received_amount" to payment.netReceivedAmount,
                            "reversed_order_count" to outcome.affectedOrderIds.size,
                            "reversed_deposit_count" to outcome.reversedDepositCount,
                            "reversed_credit_count" to outcome.reversedCreditCount
                        )
                    ),
                    reason = reason,
                    deviceId = null,
                    correlationId = payment.settlementId,
                    createdAt = nowUtcMillis
                )
            )
            leaseInvalidationCheck()?.let { invalidReason ->
                throw PaymentPostingAbortException(invalidReason.toPaymentMutationAuthFailure())
            }
            val detail = assembler.loadSettlementDetailSync(owner.businessId, payment.settlementId)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.DatabaseFailure("Gagal memuat settlement setelah reversal.")
                )
            PaymentMutationResult.Success(data = detail, replayed = false)
        }
    }

    override suspend fun listPendingApprovalAllocations(
        requestedBusinessId: String?
    ): PaymentReadResult<List<PendingApprovalAllocationSummary>> = executeAuthorizedRead(
        requestedBusinessId = requestedBusinessId,
        policy = PaymentAccessPolicy.OWNER_ONLY
    ) { actor ->
        val pending = paymentOrderAllocationDao.listPendingApprovalByBusinessSync(actor.businessId)
        val items = pending.mapNotNull { alloc ->
            val payment = paymentDao.getByIdInBusinessSync(actor.businessId, alloc.paymentId) ?: return@mapNotNull null
            val order = paymentDao.getOrderByIdInBusinessSync(actor.businessId, alloc.orderId) ?: return@mapNotNull null
            PendingApprovalAllocationSummary(
                allocationId = alloc.id,
                paymentId = payment.id,
                paymentNumber = payment.paymentNumber,
                settlementId = payment.settlementId,
                orderId = order.id,
                orderNumber = order.orderNumber,
                payerName = payment.payerName,
                allocatedAmount = alloc.allocatedAmount,
                createdAt = alloc.createdAt
            )
        }
        PaymentReadResult.Success(items)
    }

    override suspend fun getSettlementDetail(
        settlementId: String,
        requestedBusinessId: String?
    ): PaymentReadResult<PaymentSettlementDetail> {
        val trimmedSettlementId = settlementId.trim()
        if (trimmedSettlementId.isEmpty()) {
            return PaymentReadResult.ValidationFailure(
                field = "settlement_id",
                message = "ID settlement wajib diisi."
            )
        }
        return executeAuthorizedRead(
            requestedBusinessId = requestedBusinessId,
            policy = PaymentAccessPolicy.OWNER_ONLY
        ) { actor ->
            val detail = assembler.loadSettlementDetailSync(actor.businessId, trimmedSettlementId)
                ?: return@executeAuthorizedRead PaymentReadResult.NotFound(
                    entityType = "payment_settlement",
                    entityId = trimmedSettlementId,
                    message = "Settlement pembayaran tidak ditemukan pada bisnis ini."
                )
            PaymentReadResult.Success(detail)
        }
    }

    override suspend fun getPaymentHistory(
        query: PaymentHistoryQuery
    ): PaymentReadResult<PaymentHistoryPage> {
        if (query.limit <= 0 || query.limit > PaymentHistoryQuery.MAX_HISTORY_PAGE_SIZE) {
            return PaymentReadResult.ValidationFailure(
                field = "limit",
                message = "Batas halaman riwayat harus antara 1 dan ${PaymentHistoryQuery.MAX_HISTORY_PAGE_SIZE}."
            )
        }
        if (query.offset < 0) {
            return PaymentReadResult.ValidationFailure(
                field = "offset",
                message = "Offset halaman riwayat tidak boleh negatif."
            )
        }
        return executeAuthorizedRead(
            requestedBusinessId = query.businessId,
            policy = PaymentAccessPolicy.OWNER_ONLY
        ) { actor ->
            val statusFilter = query.statusFilter?.name
            val totalCount = if (statusFilter == null) {
                paymentDao.countByBusinessSync(actor.businessId)
            } else {
                paymentDao.countByBusinessAndStatusSync(actor.businessId, statusFilter)
            }
            val entities = if (statusFilter == null) {
                paymentDao.listPaginatedHistorySync(actor.businessId, query.limit, query.offset)
            } else {
                paymentDao.listPaginatedHistoryByStatusSync(
                    actor.businessId,
                    statusFilter,
                    query.limit,
                    query.offset
                )
            }
            val items: List<PaymentComponentDetail> = entities.map { entity ->
                assembler.loadPaymentComponentDetailSync(actor.businessId, entity)
            }
            PaymentReadResult.Success(
                PaymentHistoryPage(
                    businessId = actor.businessId,
                    limit = query.limit,
                    offset = query.offset,
                    totalCount = totalCount,
                    items = items
                )
            )
        }
    }

    override suspend fun listPaymentsForOrder(
        orderId: String,
        requestedBusinessId: String?,
        statusFilter: PaymentRecordStatus?
    ): PaymentReadResult<List<PaymentComponentDetail>> {
        val normalizedOrderId = orderId.trim()
        if (normalizedOrderId.isEmpty()) {
            return PaymentReadResult.ValidationFailure(
                field = "order_id",
                message = "ID pesanan wajib diisi."
            )
        }
        return executeAuthorizedRead(
            requestedBusinessId = requestedBusinessId,
            policy = PaymentAccessPolicy.RECEIVE_PAYMENT
        ) { actor ->
            val order = paymentDao.getOrderByIdInBusinessSync(actor.businessId, normalizedOrderId)
                ?: return@executeAuthorizedRead PaymentReadResult.NotFound(
                    entityType = "order",
                    entityId = normalizedOrderId,
                    message = "Pesanan tidak ditemukan pada bisnis ini."
                )
            val distinctPaymentIds = paymentOrderAllocationDao
                .listByOrderSync(actor.businessId, order.id)
                .map { it.paymentId }
                .distinct()
            if (distinctPaymentIds.isEmpty()) {
                return@executeAuthorizedRead PaymentReadResult.Success(emptyList())
            }
            val entities = distinctPaymentIds
                .mapNotNull { paymentId ->
                    paymentDao.getByIdInBusinessSync(actor.businessId, paymentId)
                }
                .filter { entity ->
                    val matchesRequestedStatus = statusFilter == null || entity.paymentStatus == statusFilter.name
                    val matchesActorStatus = actor !is PaymentAuthorizationActor.Employee ||
                        entity.paymentStatus == PaymentRecordStatus.CONFIRMED.name
                    matchesRequestedStatus && matchesActorStatus
                }
                .sortedWith(
                    compareByDescending<PaymentEntity> { it.receivedAt }
                        .thenByDescending { it.id }
                )
            val items: List<PaymentComponentDetail> = entities.map { entity ->
                assembler.loadPaymentComponentDetailSync(actor.businessId, entity)
            }
            PaymentReadResult.Success(items)
        }
    }

    @VisibleForTesting
    internal suspend fun verifyPermissionBoundaryForTesting(
        rawPermissionCode: String,
        requestedBusinessId: String? = null
    ): PaymentReadResult<Unit> {
        val lease = sessionStore.acquireMutationLease()
            ?: return PaymentReadResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                message = "Sesi pengguna belum aktif."
            )
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPaymentReadAuthFailure()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    when (
                                        val auth = authSupport.authorizeSync(
                                            session = lease.session,
                                            requestedBusinessId = requestedBusinessId,
                                            policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                                            requiredPermissionRaw = rawPermissionCode
                                        )
                                    ) {
                                        is PaymentAuthOutcome.Authorized -> PaymentReadResult.Success(Unit)
                                        is PaymentAuthOutcome.Denied -> PaymentReadResult.AuthorizationFailure(
                                            reason = auth.reason,
                                            message = auth.message
                                        )
                                    }
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toPaymentReadAuthFailure()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (_: SQLiteException) {
                        PaymentReadResult.DatabaseFailure("Gagal memverifikasi otorisasi pada basis data.")
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun <T> executeAuthorizedRead(
        requestedBusinessId: String?,
        policy: PaymentAccessPolicy,
        block: (PaymentAuthorizationActor) -> PaymentReadResult<T>
    ): PaymentReadResult<T> {
        val lease = sessionStore.acquireMutationLease()
            ?: return PaymentReadResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                message = "Sesi pengguna belum aktif. Silakan masuk kembali."
            )
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPaymentReadAuthFailure()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    when (
                                        val auth = authSupport.authorizeSync(
                                            session = lease.session,
                                            requestedBusinessId = requestedBusinessId,
                                            policy = policy
                                        )
                                    ) {
                                        is PaymentAuthOutcome.Denied -> PaymentReadResult.AuthorizationFailure(
                                            reason = auth.reason,
                                            message = auth.message
                                        )
                                        is PaymentAuthOutcome.Authorized -> {
                                            lease.invalidationReasonOrNull()?.let { reason ->
                                                return@Callable reason.toPaymentReadAuthFailure()
                                            }
                                            block(auth.actor)
                                        }
                                    }
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toPaymentReadAuthFailure()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (_: SQLiteException) {
                        PaymentReadResult.DatabaseFailure("Gagal membaca data pembayaran dari basis data.")
                    } catch (_: Exception) {
                        PaymentReadResult.DatabaseFailure("Terjadi kesalahan saat membaca data pembayaran.")
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun <T, P> executeAuthorizedMutation(
        requestedBusinessId: String?,
        policy: PaymentAccessPolicy,
        resultSanitizer: (PaymentAuthorizationActor, PaymentMutationResult<T>) -> PaymentMutationResult<T> = { _, res -> res },
        prepareBeforeDbLease: (sessionBusinessId: String) -> P,
        onConstraintRace: ((PaymentAuthorizationActor, P) -> PaymentMutationResult<T>?)? = null,
        block: (
            actor: PaymentAuthorizationActor,
            prepared: P,
            leaseInvalidationCheck: () -> SessionInvalidationReason?
        ) -> PaymentMutationResult<T>
    ): PaymentMutationResult<T> {
        val lease = sessionStore.acquireMutationLease()
            ?: return PaymentMutationResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                message = "Sesi pengguna belum aktif. Silakan masuk kembali."
            )
        return try {
            val session = lease.session
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPaymentMutationAuthFailure()
                }
                val prepared = try {
                    prepareBeforeDbLease(session.businessId.trim())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (_: Exception) {
                    return@withContext PaymentMutationResult.DatabaseFailure(
                        message = "Terjadi kesalahan saat memproses pembayaran. Seluruh perubahan dibatalkan."
                    )
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toPaymentMutationAuthFailure()
                        }

                        try {
                            failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.BEFORE_VERIFIED_LEASE)
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        when (
                                            val auth = authSupport.authorizeSync(
                                                session = session,
                                                requestedBusinessId = requestedBusinessId,
                                                policy = policy
                                            )
                                        ) {
                                            is PaymentAuthOutcome.Denied -> PaymentMutationResult.AuthorizationFailure(
                                                reason = auth.reason,
                                                message = auth.message
                                            )
                                            is PaymentAuthOutcome.Authorized -> {
                                                val rawResult = block(auth.actor, prepared) {
                                                    lease.invalidationReasonOrNull()
                                                }
                                                resultSanitizer(auth.actor, rawResult)
                                            }
                                        }
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toPaymentMutationAuthFailure()
                            }
                        } catch (abort: PaymentPostingAbortException) {
                            abort.failureResult
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: DatabaseMaintenanceInProgressException) {
                            throw e
                        } catch (_: SQLiteConstraintException) {
                            coroutineContext.ensureActive()
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock reason.toPaymentMutationAuthFailure()
                            }
                            val raced = onConstraintRace?.let { handler ->
                                resolvePostConstraintRace(
                                    lease = lease,
                                    requestedBusinessId = requestedBusinessId,
                                    policy = policy,
                                    handler = { actor ->
                                        handler(actor, prepared)?.let { res -> resultSanitizer(actor, res) }
                                    }
                                )
                            }
                            raced ?: PaymentMutationResult.LifecycleRejected(
                                message = "Operasi pembayaran ditolak oleh aturan integritas basis data."
                            )
                        } catch (_: SQLiteException) {
                            PaymentMutationResult.DatabaseFailure(
                                message = "Gagal memproses transaksi pembayaran pada basis data."
                            )
                        } catch (_: Exception) {
                            PaymentMutationResult.DatabaseFailure(
                                message = "Terjadi kesalahan saat memproses pembayaran. Seluruh perubahan dibatalkan."
                            )
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    @VisibleForTesting
    internal fun <T> resolvePostConstraintRace(
        lease: SessionMutationLease,
        requestedBusinessId: String?,
        policy: PaymentAccessPolicy,
        handler: (PaymentAuthorizationActor) -> PaymentMutationResult<T>?
    ): PaymentMutationResult<T>? {
        lease.invalidationReasonOrNull()?.let { reason ->
            return reason.toPaymentMutationAuthFailure()
        }
        return try {
            val execution = sessionStore.executeWithVerifiedLease(lease) {
                database.runInTransaction(
                    Callable {
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@Callable reason.toPaymentMutationAuthFailure()
                        }
                        when (
                            val auth = authSupport.authorizeSync(
                                session = lease.session,
                                requestedBusinessId = requestedBusinessId,
                                policy = policy
                            )
                        ) {
                            is PaymentAuthOutcome.Denied -> PaymentMutationResult.AuthorizationFailure(
                                reason = auth.reason,
                                message = auth.message
                            )
                            is PaymentAuthOutcome.Authorized -> {
                                lease.invalidationReasonOrNull()?.let { reason ->
                                    return@Callable reason.toPaymentMutationAuthFailure()
                                }
                                val resolved = handler(auth.actor)
                                lease.invalidationReasonOrNull()?.let { reason ->
                                    return@Callable reason.toPaymentMutationAuthFailure()
                                }
                                resolved
                            }
                        }
                    }
                )
            }
            when (execution) {
                is LeaseExecutionResult.Executed -> execution.value
                is LeaseExecutionResult.Invalidated -> execution.reason.toPaymentMutationAuthFailure()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            lease.invalidationReasonOrNull()?.toPaymentMutationAuthFailure()
        }
    }

    private fun validateComponentReferencesSync(
        actor: PaymentAuthorizationActor,
        components: List<ValidatedComponentInput>
    ): Map<Int, PaymentMethodSummary> {
        val resolvedMethods = mutableMapOf<Int, PaymentMethodSummary>()
        components.forEachIndexed { idx, component ->
            val methodEntity = paymentMethodDao.getByIdInBusinessSync(actor.businessId, component.paymentMethodId)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.NotFound(
                        entityType = "payment_method",
                        entityId = component.paymentMethodId,
                        message = "Metode pembayaran tidak ditemukan pada bisnis ini."
                    )
                )
            val method = methodEntity.toSummary()
            if (methodEntity.status != ACTIVE_STATUS) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.NotEligible(
                        reason = "PAYMENT_METHOD_INACTIVE",
                        message = "Metode pembayaran sudah tidak aktif."
                    )
                )
            }
            if (method.methodType != PaymentMethodType.CASH && component.changeAmount != 0L) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.ValidationFailure(
                        field = "components[$idx].change_amount",
                        message = "Pembayaran non-tunai tidak boleh memiliki nominal kembalian."
                    )
                )
            }
            val accountEntity = financialAccountDao.getByIdInBusinessSync(
                actor.businessId,
                component.financialAccountId
            ) ?: throw PaymentPostingAbortException(
                PaymentMutationResult.NotFound(
                    entityType = "financial_account",
                    entityId = component.financialAccountId,
                    message = "Akun keuangan tidak ditemukan pada bisnis ini."
                )
            )
            if (accountEntity.status != ACTIVE_STATUS) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.NotEligible(
                        reason = "FINANCIAL_ACCOUNT_INACTIVE",
                        message = "Akun keuangan tidak berstatus ACTIVE."
                    )
                )
            }
            if (method.defaultAccountId != null && method.defaultAccountId != accountEntity.id) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.ValidationFailure(
                        field = "components[$idx].financial_account_id",
                        message = "Akun keuangan harus sesuai dengan akun bawaan metode pembayaran."
                    )
                )
            }
            if (component.payerType == PaymentPayerType.CUSTOMER && component.payerCustomerId != null) {
                val customer = paymentDao.getCustomerByIdInBusinessSync(
                    actor.businessId,
                    component.payerCustomerId
                ) ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.NotFound(
                        entityType = "customer",
                        entityId = component.payerCustomerId,
                        message = "Pelanggan pembayar tidak ditemukan pada bisnis ini."
                    )
                )
                if (customer.status != ACTIVE_STATUS) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.NotEligible(
                            reason = "CUSTOMER_INACTIVE",
                            message = "Pelanggan pembayar tidak berstatus ACTIVE."
                        )
                    )
                }
            }

            if (method.isImmediateCash) {
                val accountType = runCatching {
                    FinancialAccountType.fromStorage(accountEntity.accountType)
                }.getOrNull()
                if (accountType != FinancialAccountType.CASH) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.ValidationFailure(
                            field = "components[$idx].financial_account_id",
                            message = "Pembayaran tunai hanya dapat menggunakan akun keuangan bertipe CASH."
                        )
                    )
                }
                if (component.allocations.isEmpty) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.ValidationFailure(
                            field = "components[$idx].allocations",
                            message = "Pembayaran tunai langsung wajib memiliki alokasi senilai nominal bersih."
                        )
                    )
                }
                if (component.allocations.totalAmount != component.netReceivedAmount) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.ValidationFailure(
                            field = "components[$idx].allocations",
                            message = "Total alokasi harus sama dengan nominal bersih pembayaran."
                        )
                    )
                }
                if (component.ownerApprovalReasonForCrossPayer != null &&
                    actor !is PaymentAuthorizationActor.Owner
                ) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.AuthorizationFailure(
                            reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                            message = "Persetujuan alokasi lintas pembayar hanya diizinkan untuk Owner aktif."
                        )
                    )
                }
                val allocValidation = coordinator.validateAllocationTargetsSync(
                    businessId = actor.businessId,
                    allocations = component.allocations
                )
                if (allocValidation != null) {
                    throw PaymentPostingAbortException(allocValidation)
                }
            } else {
                if (!component.allocations.isEmpty) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.ValidationFailure(
                            field = "components[$idx].allocations",
                            message = "Pembayaran non-tunai dicatat sebagai PENDING tanpa posting/alokasi final; alokasi ditetapkan saat konfirmasi OWNER."
                        )
                    )
                }
                if (component.ownerApprovalReasonForCrossPayer != null) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.ValidationFailure(
                            field = "components[$idx].owner_approval_reason_for_cross_payer",
                            message = "Alasan persetujuan alokasi tidak berlaku sebelum konfirmasi non-tunai."
                        )
                    )
                }
            }
            resolvedMethods[idx] = method
        }
        return resolvedMethods
    }

    private fun insertAndProcessComponentSync(
        actor: PaymentAuthorizationActor,
        settlementId: String,
        component: ValidatedComponentInput,
        componentPayloadHash: String,
        method: PaymentMethodSummary,
        nowUtcMillis: Long
    ) {
        val paymentId = requireUuid("payment")
        val paymentNumber = allocateDocumentNumberSync(
            businessId = actor.businessId,
            documentType = DocumentType.PAYMENT,
            prefix = PREFIX_PAYMENT,
            timestampUtcMillis = nowUtcMillis
        )
        val paymentEntity = PaymentEntity(
            id = paymentId,
            businessId = actor.businessId,
            paymentNumber = paymentNumber,
            idempotencyKey = component.idempotencyKey,
            payloadHash = componentPayloadHash,
            settlementId = settlementId,
            payerCustomerId = component.payerCustomerId,
            paymentMethodId = component.paymentMethodId,
            financialAccountId = component.financialAccountId,
            payerName = component.payerName,
            payerType = component.payerType.name,
            receivedAmount = component.receivedAmount,
            changeAmount = component.changeAmount,
            netReceivedAmount = component.netReceivedAmount,
            paymentStatus = PAYMENT_PENDING,
            referenceNumber = component.referenceNumber,
            confirmedByUserId = null,
            confirmedAt = null,
            receivedByUserId = actor.userId,
            receivedAt = nowUtcMillis,
            notes = component.notes
        )
        paymentDao.insertSync(RepoWriteAccess, paymentEntity)
        failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.AFTER_PAYMENT_INSERT)

        if (method.isImmediateCash) {
            coordinator.postAndConfirmPaymentSync(
                actor = actor,
                payment = paymentEntity,
                allocations = component.allocations,
                financialTransactionIdempotencyKey = paymentFtIdempotencyKey(component.idempotencyKey),
                ownerApprovalReasonForCrossPayer = component.ownerApprovalReasonForCrossPayer,
                nowUtcMillis = nowUtcMillis
            )
        }
    }

    private fun evaluateSettlementIdempotency(
        businessId: String,
        existing: PaymentSettlementEntity,
        incomingHash: String,
        idempotencyKey: String
    ): PaymentMutationResult<PaymentSettlementDetail> {
        return if (existing.payloadHash == incomingHash) {
            val detail = assembler.loadSettlementDetailSync(businessId, existing.id)
                ?: return PaymentMutationResult.DatabaseFailure("Gagal memuat settlement idempotent.")
            PaymentMutationResult.Success(data = detail, replayed = true)
        } else {
            PaymentMutationResult.IdempotencyConflict(
                businessId = businessId,
                idempotencyKey = idempotencyKey,
                existingResourceId = existing.id,
                message = "Idempotency key settlement sudah digunakan dengan data pembayaran berbeda."
            )
        }
    }

    @VisibleForTesting
    internal fun resolveCreateSettlementConstraintRaceSync(
        actor: PaymentAuthorizationActor,
        settlementKey: String,
        trimmedNotes: String?,
        validatedComponents: List<ValidatedComponentInput>
    ): PaymentMutationResult<PaymentSettlementDetail>? {
        val expectedHash = payloadHasher.hashCreateSettlement(
            businessId = actor.businessId,
            notes = trimmedNotes,
            components = validatedComponents.map { it.toCanonical() }
        )
        val result = resolveSettlementRaceSync(actor.businessId, settlementKey, expectedHash)
            ?: resolveAnyComponentConflictRaceSync(actor.businessId, validatedComponents)
        return result?.sanitizeForActor(actor)
    }

    @VisibleForTesting
    internal fun resolveAddPaymentConstraintRaceSync(
        actor: PaymentAuthorizationActor,
        targetSettlementId: String,
        validatedComponent: ValidatedComponentInput
    ): PaymentMutationResult<PaymentSettlementDetail>? {
        val expectedHash = payloadHasher.hashPaymentComponent(
            businessId = actor.businessId,
            settlementId = targetSettlementId,
            component = validatedComponent.toCanonical()
        )
        val result = resolvePaymentComponentRaceSync(
            businessId = actor.businessId,
            targetSettlementId = targetSettlementId,
            componentKey = validatedComponent.idempotencyKey,
            expectedHash = expectedHash
        )
        return result?.sanitizeForActor(actor)
    }

    private fun resolveSettlementRaceSync(
        businessId: String,
        settlementKey: String,
        expectedHash: String
    ): PaymentMutationResult<PaymentSettlementDetail>? {
        val existing = paymentSettlementDao.getByIdempotencyKeySync(businessId, settlementKey)
            ?: return null
        return evaluateSettlementIdempotency(businessId, existing, expectedHash, settlementKey)
    }

    private fun resolveAnyComponentConflictRaceSync(
        businessId: String,
        components: List<ValidatedComponentInput>
    ): PaymentMutationResult<PaymentSettlementDetail>? {
        components.forEach { component ->
            val existingPayment = paymentDao.getByIdempotencyKeySync(businessId, component.idempotencyKey)
            if (existingPayment != null) {
                return PaymentMutationResult.IdempotencyConflict(
                    businessId = businessId,
                    idempotencyKey = component.idempotencyKey,
                    existingResourceId = existingPayment.id,
                    message = "Idempotency key komponen pembayaran sudah dipakai pada transaksi lain."
                )
            }
        }
        return null
    }

    private fun evaluatePaymentComponentIdempotency(
        businessId: String,
        targetSettlementId: String,
        existing: PaymentEntity,
        incomingHash: String
    ): PaymentMutationResult<PaymentSettlementDetail> {
        return if (existing.settlementId == targetSettlementId && existing.payloadHash == incomingHash) {
            val detail = assembler.loadSettlementDetailSync(businessId, existing.settlementId)
                ?: return PaymentMutationResult.DatabaseFailure("Gagal memuat settlement idempotent.")
            PaymentMutationResult.Success(data = detail, replayed = true)
        } else {
            PaymentMutationResult.IdempotencyConflict(
                businessId = businessId,
                idempotencyKey = existing.idempotencyKey,
                existingResourceId = existing.id,
                message = "Idempotency key komponen pembayaran sudah digunakan dengan data berbeda."
            )
        }
    }

    private fun resolvePaymentComponentRaceSync(
        businessId: String,
        targetSettlementId: String,
        componentKey: String,
        expectedHash: String
    ): PaymentMutationResult<PaymentSettlementDetail>? {
        val existing = paymentDao.getByIdempotencyKeySync(businessId, componentKey) ?: return null
        return evaluatePaymentComponentIdempotency(
            businessId = businessId,
            targetSettlementId = targetSettlementId,
            existing = existing,
            incomingHash = expectedHash
        )
    }

    private fun evaluateConfirmIdempotency(
        businessId: String,
        existingPaymentId: String?,
        requestedPaymentId: String,
        confirmKey: String,
        scopedFtKey: String,
        incomingConfirmHash: String
    ): PaymentMutationResult<PaymentSettlementDetail> {
        if (existingPaymentId == null || existingPaymentId != requestedPaymentId) {
            return PaymentMutationResult.IdempotencyConflict(
                businessId = businessId,
                idempotencyKey = confirmKey,
                existingResourceId = existingPaymentId.orEmpty(),
                message = "Idempotency key konfirmasi sudah digunakan untuk pembayaran lain."
            )
        }
        val payment = paymentDao.getByIdInBusinessSync(businessId, requestedPaymentId)
            ?: return PaymentMutationResult.DatabaseFailure("Pembayaran tidak ditemukan saat evaluasi idempotency.")

        val auditRecord = auditLogDao.listByCorrelationSync(
            businessId = businessId,
            action = AuditAction.PAYMENT_CONFIRMED,
            entityType = AuditEntityType.PAYMENT,
            correlationId = scopedFtKey
        ).firstOrNull { it.entityId == payment.id }
            ?: return PaymentMutationResult.DatabaseFailure(
                "Fingerprint idempotency konfirmasi tidak ditemukan pada log audit."
            )

        val committedHash = try {
            val afterData = auditRecord.afterData
                ?: return PaymentMutationResult.DatabaseFailure(
                    "Fingerprint idempotency konfirmasi kosong pada log audit."
                )
            val envelope = AuditPayloadSerializer.parseEnvelope(afterData)
            val recordedPaymentId = envelope.data["payment_id"] as? String
            val recordedKey = envelope.data["idempotency_key"] as? String
            val recordedHash = (envelope.data["payload_hash"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            if (recordedPaymentId != payment.id || recordedKey != confirmKey || recordedHash == null) {
                return PaymentMutationResult.DatabaseFailure(
                    "Metadata fingerprint idempotency konfirmasi tidak valid."
                )
            }
            recordedHash
        } catch (_: Exception) {
            return PaymentMutationResult.DatabaseFailure(
                "Gagal membaca fingerprint idempotency konfirmasi."
            )
        }

        return if (committedHash == incomingConfirmHash) {
            val detail = assembler.loadSettlementDetailSync(businessId, payment.settlementId)
                ?: return PaymentMutationResult.DatabaseFailure("Gagal memuat settlement idempotent.")
            PaymentMutationResult.Success(data = detail, replayed = true)
        } else {
            PaymentMutationResult.IdempotencyConflict(
                businessId = businessId,
                idempotencyKey = confirmKey,
                existingResourceId = payment.id,
                message = "Idempotency key konfirmasi sudah digunakan dengan rincian alokasi berbeda."
            )
        }
    }

    @VisibleForTesting
    internal fun resolveConfirmRaceSync(
        businessId: String,
        paymentId: String,
        confirmKey: String,
        scopedFtKey: String,
        incomingConfirmHash: String
    ): PaymentMutationResult<PaymentSettlementDetail>? {
        val existingFt = financialTransactionDao.getByIdempotencyKeySync(businessId, scopedFtKey)
            ?: return null
        return evaluateConfirmIdempotency(
            businessId = businessId,
            existingPaymentId = existingFt.paymentId,
            requestedPaymentId = paymentId,
            confirmKey = confirmKey,
            scopedFtKey = scopedFtKey,
            incomingConfirmHash = incomingConfirmHash
        )
    }

    private fun allocateDocumentNumberSync(
        businessId: String,
        documentType: DocumentType,
        prefix: String,
        timestampUtcMillis: Long
    ): String {
        val allocated = try {
            documentNumberSequenceAllocator.allocateNext(
                DocumentNumberAllocationRequest(
                    businessId = businessId,
                    documentType = documentType,
                    documentCreatedAtUtcMillis = timestampUtcMillis,
                    prefix = prefix,
                    paddingLength = DOC_NUMBER_PADDING_LENGTH,
                    resetPolicy = SequenceResetPolicy.MONTHLY,
                    updatedAtUtcMillis = timestampUtcMillis
                )
            )
        } catch (_: DocumentNumberAllocationException) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.DatabaseFailure(
                    "Gagal mengalokasikan nomor dokumen ${documentType.name}."
                )
            )
        }
        return allocated.formattedNumber
    }

    private fun requireUuid(label: String): String {
        val id = uuidGenerator()
        if (id.isBlank()) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.DatabaseFailure("Gagal menghasilkan identitas unik untuk $label.")
            )
        }
        return id
    }

    /**
     * Observes active tenant-scoped payment data while re-checking session lease validity,
     * tenant match, active user status, DB session status, and `PAYMENT_RECEIVE` permission
     * both during mapping and immediately before emitting each [PaymentReadResult.Success].
     *
     * Note: re-checking immediately before `emit()` shrinks the stale-emission window to the
     * emission boundary, though Kotlin Flow emissions across dispatchers are not globally atomic
     * against out-of-band DB mutations occurring after the final check returns.
     */
    private fun <E, D> observeTenantScopedActiveList(
        requestedBusinessId: String?,
        daoFlowFactory: (businessId: String) -> Flow<List<E>>,
        mapper: (E) -> D
    ): Flow<PaymentReadResult<List<D>>> = flow {
        val lease = sessionStore.acquireMutationLease()
        if (lease == null) {
            emit(
                PaymentReadResult.AuthorizationFailure(
                    reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                    message = "Sesi pengguna belum aktif."
                )
            )
            return@flow
        }
        val pinnedBusinessId = lease.session.businessId.trim()
        try {
            emitAll(
                databaseOperationCoordinator.observeDatabaseFlow {
                    flow {
                        val initialFailure = withContext(ioDispatcher) {
                            coroutineContext.ensureActive()
                            authorizeObservationStepSync(
                                lease = lease,
                                pinnedBusinessId = pinnedBusinessId,
                                requestedBusinessId = requestedBusinessId
                            )
                        }
                        if (initialFailure != null) {
                            emit(initialFailure)
                            return@flow
                        }

                        emitAll(
                            daoFlowFactory(pinnedBusinessId)
                                .map { entities ->
                                    withContext(ioDispatcher) {
                                        coroutineContext.ensureActive()
                                        val failure = authorizeObservationStepSync(
                                            lease = lease,
                                            pinnedBusinessId = pinnedBusinessId,
                                            requestedBusinessId = requestedBusinessId
                                        )
                                        if (failure != null) {
                                            failure
                                        } else {
                                            val mapped = entities.map(mapper)
                                            observationCheckpointHook.onCheckpoint(
                                                PaymentObservationCheckpoint.AFTER_MAP_AUTH_CHECK
                                            )
                                            PaymentReadResult.Success(mapped)
                                        }
                                    }
                                }
                                .catch { throwable ->
                                    if (throwable is CancellationException) throw throwable
                                    if (throwable is DatabaseMaintenanceInProgressException) throw throwable
                                    emit(
                                        when (throwable) {
                                            is SQLiteException -> PaymentReadResult.DatabaseFailure(
                                                "Gagal membaca data pembayaran dari basis data."
                                            )
                                            else -> PaymentReadResult.DatabaseFailure(
                                                "Terjadi kesalahan saat mengamati data pembayaran."
                                            )
                                        }
                                    )
                                }
                                .transformWhile { candidate ->
                                    coroutineContext.ensureActive()
                                    val finalResult = if (candidate is PaymentReadResult.Success) {
                                        val preEmitFailure = withContext(ioDispatcher) {
                                            coroutineContext.ensureActive()
                                            authorizeObservationStepSync(
                                                lease = lease,
                                                pinnedBusinessId = pinnedBusinessId,
                                                requestedBusinessId = requestedBusinessId
                                            )
                                        }
                                        if (preEmitFailure != null) {
                                            preEmitFailure
                                        } else {
                                            lease.invalidationReasonOrNull()?.toFlowAuthFailure(pinnedBusinessId)
                                                ?: candidate
                                        }
                                    } else {
                                        candidate
                                    }
                                    emit(finalResult)
                                    finalResult is PaymentReadResult.Success
                                }
                        )
                    }
                }.flowOn(ioDispatcher)
            )
        } catch (e: CancellationException) {
            throw e
        } finally {
            lease.close()
        }
    }

    private fun authorizeObservationStepSync(
        lease: SessionMutationLease,
        pinnedBusinessId: String,
        requestedBusinessId: String?
    ): PaymentReadResult<Nothing>? {
        lease.invalidationReasonOrNull()?.let { reason ->
            return reason.toFlowAuthFailure(pinnedBusinessId)
        }
        if (lease.session.businessId.trim() != pinnedBusinessId) {
            return PaymentReadResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.TENANT_MISMATCH,
                message = "Tenant sesi telah berpindah."
            )
        }
        return try {
            val execution = sessionStore.executeWithVerifiedLease(lease) {
                database.runInTransaction(
                    Callable {
                        when (
                            val auth = authSupport.authorizeSync(
                                session = lease.session,
                                requestedBusinessId = requestedBusinessId,
                                policy = PaymentAccessPolicy.RECEIVE_PAYMENT
                            )
                        ) {
                            is PaymentAuthOutcome.Denied -> PaymentReadResult.AuthorizationFailure(
                                reason = auth.reason,
                                message = auth.message
                            )
                            is PaymentAuthOutcome.Authorized -> null
                        }
                    }
                )
            }
            when (execution) {
                is LeaseExecutionResult.Executed -> execution.value
                is LeaseExecutionResult.Invalidated -> execution.reason.toFlowAuthFailure(pinnedBusinessId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DatabaseMaintenanceInProgressException) {
            throw e
        } catch (_: SQLiteException) {
            PaymentReadResult.DatabaseFailure("Gagal membaca data pembayaran dari basis data.")
        } catch (_: Exception) {
            PaymentReadResult.DatabaseFailure("Terjadi kesalahan saat memvalidasi sesi pengamatan pembayaran.")
        }
    }

    private fun SessionInvalidationReason.toFlowAuthFailure(
        pinnedBusinessId: String
    ): PaymentReadResult.AuthorizationFailure {
        return when (this) {
            SessionInvalidationReason.CLEARED -> PaymentReadResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                message = "Sesi pengguna telah berakhir. Silakan masuk kembali."
            )
            SessionInvalidationReason.REPLACED -> {
                val current = sessionStore.getAuthenticatedSession()
                when {
                    current == null -> PaymentReadResult.AuthorizationFailure(
                        reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
                        message = "Sesi pengguna telah berakhir. Silakan masuk kembali."
                    )
                    current.businessId.trim() != pinnedBusinessId -> PaymentReadResult.AuthorizationFailure(
                        reason = PaymentAuthFailureReason.TENANT_MISMATCH,
                        message = "Tenant sesi telah berpindah."
                    )
                    else -> PaymentReadResult.AuthorizationFailure(
                        reason = PaymentAuthFailureReason.INVALID_SESSION,
                        message = "Sesi pengguna telah digantikan."
                    )
                }
            }
        }
    }

    private fun PaymentSettlementDetail.sanitizeForActor(actor: PaymentAuthorizationActor): PaymentSettlementDetail {
        return when (actor) {
            is PaymentAuthorizationActor.Owner -> this
            is PaymentAuthorizationActor.Employee -> toEmployeeAllowlistProjection()
        }
    }

    private fun PaymentSettlementDetail.toEmployeeSettlementProjection(): EmployeePaymentSettlementProjection {
        return EmployeePaymentSettlementProjection(
            id = id,
            settlementNumber = settlementNumber,
            settlementStatus = settlementStatus,
            notes = notes,
            payments = payments.map { payment ->
                EmployeePaymentComponentProjection(
                    id = payment.id,
                    paymentNumber = payment.paymentNumber,
                    paymentMethodLabel = payment.paymentMethodLabel,
                    payerName = payment.payerName,
                    payerType = payment.payerType,
                    receivedAmount = payment.receivedAmount,
                    changeAmount = payment.changeAmount,
                    netReceivedAmount = payment.netReceivedAmount,
                    paymentStatus = payment.paymentStatus,
                    referenceNumber = payment.referenceNumber,
                    receivedAt = payment.receivedAt,
                    notes = payment.notes,
                    orderAllocations = payment.orderAllocations.map { alloc ->
                        EmployeeOrderAllocationProjection(
                            orderNumber = alloc.orderNumber,
                            allocatedAmount = alloc.allocatedAmount,
                            allocationStatus = alloc.allocationStatus,
                            approvalRequired = alloc.approvalRequired
                        )
                    },
                    depositAllocations = payment.depositAllocations.map { alloc ->
                        EmployeeDepositAllocationProjection(
                            depositNumber = alloc.depositNumber,
                            allocatedAmount = alloc.allocatedAmount
                        )
                    },
                    creditAllocations = payment.creditAllocations.map { alloc ->
                        EmployeeCreditAllocationProjection(
                            creditNumber = alloc.creditNumber,
                            allocatedAmount = alloc.allocatedAmount
                        )
                    }
                )
            }
        )
    }

    private fun PaymentSettlementDetail.toEmployeeAllowlistProjection(): PaymentSettlementDetail {
        val employeeDto = toEmployeeSettlementProjection()
        return PaymentSettlementDetail(
            id = employeeDto.id ?: id,
            businessId = null,
            settlementNumber = employeeDto.settlementNumber,
            idempotencyKey = null,
            payloadHash = null,
            settlementStatus = employeeDto.settlementStatus,
            createdByUserId = null,
            completedByUserId = null,
            completedAt = null,
            notes = employeeDto.notes,
            createdAt = null,
            payments = employeeDto.payments.map { comp ->
                PaymentComponentDetail(
                    id = comp.id ?: "",
                    businessId = null,
                    paymentNumber = comp.paymentNumber,
                    idempotencyKey = null,
                    payloadHash = null,
                    settlementId = null,
                    payerCustomerId = null,
                    paymentMethodId = null,
                    paymentMethodLabel = comp.paymentMethodLabel,
                    financialAccountId = null,
                    payerName = comp.payerName,
                    payerType = comp.payerType,
                    receivedAmount = comp.receivedAmount,
                    changeAmount = comp.changeAmount,
                    netReceivedAmount = comp.netReceivedAmount,
                    paymentStatus = comp.paymentStatus,
                    referenceNumber = comp.referenceNumber,
                    confirmedByUserId = null,
                    confirmedAt = null,
                    receivedByUserId = null,
                    receivedAt = comp.receivedAt,
                    notes = comp.notes,
                    orderAllocations = comp.orderAllocations.map { alloc ->
                        PaymentOrderAllocationModel(
                            id = null,
                            businessId = null,
                            paymentId = null,
                            orderId = null,
                            orderNumber = alloc.orderNumber,
                            allocatedAmount = alloc.allocatedAmount,
                            allocationStatus = alloc.allocationStatus,
                            approvalRequired = alloc.approvalRequired,
                            requestedByUserId = null,
                            approvedByUserId = null,
                            approvedAt = null,
                            approvalReason = null,
                            reversalReason = null,
                            createdAt = null
                        )
                    },
                    depositAllocations = comp.depositAllocations.map { alloc ->
                        PaymentDepositAllocationModel(
                            id = null,
                            businessId = null,
                            paymentId = null,
                            depositTransactionId = null,
                            depositId = null,
                            depositNumber = alloc.depositNumber,
                            allocatedAmount = alloc.allocatedAmount,
                            createdAt = null
                        )
                    },
                    creditAllocations = comp.creditAllocations.map { alloc ->
                        PaymentCreditAllocationModel(
                            id = null,
                            businessId = null,
                            paymentId = null,
                            creditTransactionId = null,
                            creditId = null,
                            creditNumber = alloc.creditNumber,
                            allocatedAmount = alloc.allocatedAmount,
                            createdAt = null
                        )
                    },
                    financialTransaction = null,
                    accountTransaction = null
                )
            },
            employeeProjection = employeeDto
        )
    }

    private fun PaymentMutationResult<PaymentSettlementDetail>.sanitizeForActor(actor: PaymentAuthorizationActor): PaymentMutationResult<PaymentSettlementDetail> {
        if (actor is PaymentAuthorizationActor.Owner) return this
        return when (this) {
            is PaymentMutationResult.Success -> copy(data = data.toEmployeeAllowlistProjection())
            is PaymentMutationResult.IdempotencyConflict -> copy(
                businessId = null,
                idempotencyKey = null,
                existingResourceId = null
            )
            else -> this
        }
    }

    companion object {
        private const val ACTIVE_STATUS = "ACTIVE"
        private const val SETTLEMENT_OPEN = "OPEN"
        private const val SETTLEMENT_CANCELLED = "CANCELLED"
        private const val PAYMENT_PENDING = "PENDING"
        private const val PAYMENT_REJECTED = "REJECTED"
        private const val PAYMENT_REVERSED = "REVERSED"
        private const val PREFIX_SETTLEMENT = "STL"
        private const val PREFIX_PAYMENT = "PAY"
        private const val DOC_NUMBER_PADDING_LENGTH = 6

        private fun paymentFtIdempotencyKey(componentKey: String): String =
            "ft-pay:$componentKey"

        private fun confirmFtIdempotencyKey(confirmKey: String): String =
            "ft-confirm:$confirmKey"

        @OptIn(RepositoryOnlyDomainDOrderPaymentStatusWrite::class)
        internal fun recalculateOrderPaymentStatusAndReceivableSync(
            database: AppDatabase,
            businessId: String,
            orderId: String,
            updatedAtUtc: Long
        ) {
            val orderDao = database.orderDao()
            val order = orderDao.getByIdInBusinessSync(businessId, orderId) ?: return
            val d4NetPaid = database.paymentOrderAllocationDao().computeNetPaidForOrderSync(businessId, orderId)
            val depositPaid = database.customerDepositDao().sumOrderPaymentsSync(businessId, orderId)
            val creditPaid = database.customerCreditDao().sumOrderPaymentsSync(businessId, orderId)
            val totalPaid = d4NetPaid + depositPaid + creditPaid
            val newStatus = when {
                totalPaid <= 0L -> PaymentStatus.UNPAID
                totalPaid >= order.grandTotal -> PaymentStatus.PAID
                else -> PaymentStatus.PARTIAL
            }
            if (order.paymentStatus != newStatus.name || order.updatedAt < updatedAtUtc) {
                orderDao.updateOrderPaymentStatusSync(
                    access = OrderPaymentStatusWriteAccess,
                    businessId = businessId,
                    orderId = orderId,
                    paymentStatus = newStatus,
                    updatedAt = maxOf(order.updatedAt, updatedAtUtc)
                )
            }
            ReceivableRepositoryImpl.syncOrderReceivableInternalSync(database, businessId, orderId, updatedAtUtc)
        }

        @OptIn(RepositoryOnlyPaymentDaoWrite::class)
        internal fun openSettlementForBalancePaymentSync(
            database: AppDatabase,
            businessId: String,
            settlementId: String,
            settlementNumber: String,
            idempotencyKey: String,
            payloadHash: String,
            createdByUserId: String,
            notes: String?,
            createdAt: Long
        ) {
            val normalizedHash = if (payloadHash.length == 64 && payloadHash.all { it in '0'..'9' || it in 'a'..'f' }) {
                payloadHash
            } else {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(payloadHash.toByteArray(Charsets.UTF_8))
                digest.joinToString("") { "%02x".format(it) }
            }
            database.paymentSettlementDao().insertSync(
                access = RepoWriteAccess,
                entity = PaymentSettlementEntity(
                    id = settlementId,
                    businessId = businessId,
                    settlementNumber = settlementNumber,
                    idempotencyKey = idempotencyKey,
                    payloadHash = normalizedHash,
                    settlementStatus = SETTLEMENT_OPEN,
                    createdByUserId = createdByUserId,
                    completedByUserId = null,
                    completedAt = null,
                    notes = notes,
                    createdAt = createdAt
                )
            )
        }

        @OptIn(RepositoryOnlyPaymentDaoWrite::class)
        internal fun completeSettlementForBalancePaymentSync(
            database: AppDatabase,
            businessId: String,
            settlementId: String,
            completedByUserId: String,
            completedAt: Long
        ): Int {
            return database.paymentSettlementDao().markCompletedSync(
                access = RepoWriteAccess,
                businessId = businessId,
                settlementId = settlementId,
                completedByUserId = completedByUserId,
                completedAt = completedAt
            )
        }

        @RepositoryOnlyPaymentDaoWrite
        internal fun isAuthorizedWriteAccess(access: DomainDPaymentDaoWriteAccess): Boolean =
            access === RepoWriteAccess

        @RepositoryOnlyDomainDOrderPaymentStatusWrite
        internal fun isAuthorizedOrderPaymentStatusWriteAccess(
            access: DomainDOrderPaymentStatusWriteAccess
        ): Boolean = access === OrderPaymentStatusWriteAccess

        @RepositoryOnlyPaymentDaoWrite
        @VisibleForTesting
        internal fun acquireWriteAccessForTesting(): DomainDPaymentDaoWriteAccess = RepoWriteAccess
    }
}

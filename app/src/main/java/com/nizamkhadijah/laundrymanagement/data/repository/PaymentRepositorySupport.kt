package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialAccountDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentMethodDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentSettlementDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainDOrderPaymentStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPaymentDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserSessionDao
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialAccountEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentCreditAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentDepositAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentMethodEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentOrderAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentSettlementEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.AccountTransactionDirection
import com.nizamkhadijah.laundrymanagement.domain.payment.AccountTransactionSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.CreditAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.DepositAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialTransactionDirection
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialTransactionStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialTransactionSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialTransactionType
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthorizationActor
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentCreditAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentDepositAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentOrderAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.SettlementStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason

/**
 * Package-sealed capability witness required by Domain D payment DAO write methods.
 */
@RepositoryOnlyPaymentDaoWrite
sealed interface DomainDPaymentDaoWriteAccess

/**
 * Narrow package-sealed capability witness restricting `OrderDao.updateOrderPaymentStatusSync`
 * strictly to `PaymentRepositoryImpl` / `PaymentPostingCoordinator`.
 * Grants zero access to `B10OrderDaoWriteAccess` or any general order/item/adjustment mutation.
 */
@RepositoryOnlyDomainDOrderPaymentStatusWrite
sealed interface DomainDOrderPaymentStatusWriteAccess

internal enum class PaymentWriteCheckpoint {
    BEFORE_VERIFIED_LEASE,
    AFTER_SETTLEMENT_INSERT,
    AFTER_PAYMENT_INSERT,
    AFTER_D7_INSERT,
    AFTER_D8_INSERT,
    AFTER_ALLOCATION_INSERT,
    AFTER_PAYMENT_CONFIRM,
    BEFORE_SETTLEMENT_COMPLETE
}

internal fun interface PaymentWriteFailureInjectionHook {
    fun onCheckpoint(checkpoint: PaymentWriteCheckpoint)
}

internal enum class PaymentObservationCheckpoint {
    AFTER_MAP_AUTH_CHECK
}

internal fun interface PaymentObservationCheckpointHook {
    fun onCheckpoint(checkpoint: PaymentObservationCheckpoint)
}

internal enum class PaymentAccessPolicy {
    OWNER_ONLY,
    RECEIVE_PAYMENT
}

internal sealed interface PaymentAuthOutcome {
    data class Authorized(
        val actor: PaymentAuthorizationActor
    ) : PaymentAuthOutcome

    data class Denied(
        val reason: PaymentAuthFailureReason,
        val message: String
    ) : PaymentAuthOutcome
}

internal data class ValidatedOrderAllocation(
    val orderId: String,
    val allocatedAmount: Long
)

internal data class ValidatedDepositAllocation(
    val depositId: String,
    val allocatedAmount: Long
)

internal data class ValidatedCreditAllocation(
    val creditId: String,
    val allocatedAmount: Long
)

internal data class ValidatedAllocations(
    val orderAllocations: List<ValidatedOrderAllocation>,
    val depositAllocations: List<ValidatedDepositAllocation>,
    val creditAllocations: List<ValidatedCreditAllocation>
) {
    val isEmpty: Boolean
        get() = orderAllocations.isEmpty() && depositAllocations.isEmpty() && creditAllocations.isEmpty()

    val totalAmount: Long
        get() = orderAllocations.sumOf { it.allocatedAmount } +
            depositAllocations.sumOf { it.allocatedAmount } +
            creditAllocations.sumOf { it.allocatedAmount }

    fun toCanonical(): PaymentCanonicalPayloadHasher.CanonicalAllocations {
        return PaymentCanonicalPayloadHasher.CanonicalAllocations(
            orderAllocations = orderAllocations.map {
                PaymentCanonicalPayloadHasher.CanonicalOrderAllocation(
                    orderId = it.orderId,
                    allocatedAmount = it.allocatedAmount
                )
            },
            depositAllocations = depositAllocations.map {
                PaymentCanonicalPayloadHasher.CanonicalDepositAllocation(
                    depositId = it.depositId,
                    allocatedAmount = it.allocatedAmount
                )
            },
            creditAllocations = creditAllocations.map {
                PaymentCanonicalPayloadHasher.CanonicalCreditAllocation(
                    creditId = it.creditId,
                    allocatedAmount = it.allocatedAmount
                )
            }
        )
    }
}

internal data class ValidatedComponentInput(
    val idempotencyKey: String,
    val paymentMethodId: String,
    val financialAccountId: String,
    val payerType: PaymentPayerType,
    val payerCustomerId: String?,
    val payerName: String?,
    val receivedAmount: Long,
    val changeAmount: Long,
    val netReceivedAmount: Long,
    val referenceNumber: String?,
    val notes: String?,
    val allocations: ValidatedAllocations,
    val ownerApprovalReasonForCrossPayer: String?
) {
    fun toCanonical(): PaymentCanonicalPayloadHasher.CanonicalPaymentComponent {
        return PaymentCanonicalPayloadHasher.CanonicalPaymentComponent(
            componentIdempotencyKey = idempotencyKey,
            paymentMethodId = paymentMethodId,
            financialAccountId = financialAccountId,
            payerType = payerType,
            payerCustomerId = payerCustomerId,
            payerName = payerName,
            receivedAmount = receivedAmount,
            changeAmount = changeAmount,
            netReceivedAmount = netReceivedAmount,
            referenceNumber = referenceNumber,
            notes = notes,
            allocations = allocations.toCanonical(),
            ownerApprovalReasonForCrossPayer = ownerApprovalReasonForCrossPayer
        )
    }
}

internal class PaymentAuthorizationSupport(
    private val businessDao: BusinessDao,
    private val userDao: UserDao,
    private val userPermissionDao: UserPermissionDao,
    private val userSessionDao: UserSessionDao
) {
    fun authorizeSync(
        session: AuthenticatedOwnerSession,
        requestedBusinessId: String?,
        policy: PaymentAccessPolicy,
        requiredPermissionRaw: String? = null
    ): PaymentAuthOutcome {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.INVALID_SESSION,
                message = "Sesi pengguna tidak valid."
            )
        }

        val requested = requestedBusinessId?.trim()
        if (requested != null && requested.isNotEmpty() && requested != sessionBusinessId) {
            return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.TENANT_MISMATCH,
                message = "Bisnis pada permintaan tidak sesuai dengan bisnis pada sesi."
            )
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.INVALID_SESSION,
                message = "Data bisnis pada sesi tidak ditemukan."
            )
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.INVALID_SESSION,
                message = "Status bisnis tidak aktif."
            )
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.INVALID_SESSION,
                message = "Akun pengguna pada sesi tidak ditemukan."
            )
        if (actor.businessId != business.id) {
            return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.TENANT_MISMATCH,
                message = "Akun pengguna tidak terdaftar pada bisnis ini."
            )
        }

        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE) {
            return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.INACTIVE_USER,
                message = "Akun pengguna tidak berstatus ACTIVE."
            )
        }

        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
            ?: return PaymentAuthOutcome.Denied(
                reason = PaymentAuthFailureReason.INVALID_SESSION,
                message = "Peran pengguna tidak dikenali."
            )

        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return PaymentAuthOutcome.Denied(
                    reason = PaymentAuthFailureReason.INVALID_SESSION,
                    message = "Identitas sesi login tidak valid."
                )
            }
            val storedSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return PaymentAuthOutcome.Denied(
                    reason = PaymentAuthFailureReason.INVALID_SESSION,
                    message = "Sesi login tidak ditemukan."
                )
            val storedSessionStatus = runCatching { UserSessionStatus.fromStorage(storedSession.status) }.getOrNull()
            if (storedSession.businessId != business.id ||
                storedSession.userId != actor.id ||
                storedSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return PaymentAuthOutcome.Denied(
                    reason = PaymentAuthFailureReason.INVALID_SESSION,
                    message = "Sesi login sudah tidak aktif."
                )
            }
        }

        if (requiredPermissionRaw != null) {
            val parsedCode = PermissionCode.fromCodeOrNull(requiredPermissionRaw)
                ?: return PaymentAuthOutcome.Denied(
                    reason = PaymentAuthFailureReason.UNKNOWN_PERMISSION,
                    message = "Kode izin tidak dikenali."
                )
            if (parsedCode != PermissionCode.PAYMENT_RECEIVE && actorRole != UserRole.OWNER) {
                return PaymentAuthOutcome.Denied(
                    reason = PaymentAuthFailureReason.PERMISSION_DENIED,
                    message = "Izin tidak memenuhi akses operasi pembayaran."
                )
            }
        }

        return when (policy) {
            PaymentAccessPolicy.OWNER_ONLY -> {
                if (actorRole != UserRole.OWNER) {
                    PaymentAuthOutcome.Denied(
                        reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                        message = "Operasi ini hanya diizinkan untuk Owner aktif."
                    )
                } else {
                    PaymentAuthOutcome.Authorized(
                        PaymentAuthorizationActor.Owner(
                            businessId = business.id,
                            userId = actor.id
                        )
                    )
                }
            }
            PaymentAccessPolicy.RECEIVE_PAYMENT -> {
                when (actorRole) {
                    UserRole.OWNER -> PaymentAuthOutcome.Authorized(
                        PaymentAuthorizationActor.Owner(
                            businessId = business.id,
                            userId = actor.id
                        )
                    )
                    UserRole.EMPLOYEE -> {
                        val permissionRow = userPermissionDao.getPermissionSync(
                            businessId = business.id,
                            userId = actor.id,
                            permissionCode = PermissionCode.PAYMENT_RECEIVE.name
                        )
                        when {
                            permissionRow == null -> PaymentAuthOutcome.Denied(
                                reason = PaymentAuthFailureReason.PERMISSION_DENIED,
                                message = "Pegawai tidak memiliki izin PAYMENT_RECEIVE."
                            )
                            permissionRow.isAllowed == 1 -> PaymentAuthOutcome.Authorized(
                                PaymentAuthorizationActor.Employee(
                                    businessId = business.id,
                                    userId = actor.id
                                )
                            )
                            permissionRow.isAllowed == 0 -> PaymentAuthOutcome.Denied(
                                reason = PaymentAuthFailureReason.PERMISSION_REVOKED,
                                message = "Izin PAYMENT_RECEIVE pegawai sedang dinonaktifkan atau dicabut."
                            )
                            else -> PaymentAuthOutcome.Denied(
                                reason = PaymentAuthFailureReason.UNKNOWN_PERMISSION,
                                message = "Status izin tidak valid."
                            )
                        }
                    }
                }
            }
        }
    }
}

internal object PaymentInputValidator {
    fun validateAllocations(
        input: PaymentAllocationsInput,
        fieldPrefix: String = "allocations"
    ): Pair<ValidatedAllocations?, Pair<String, String>?> {
        val orders = mutableListOf<ValidatedOrderAllocation>()
        val seenOrderIds = mutableSetOf<String>()
        input.orderAllocations.forEachIndexed { idx, item ->
            val orderId = item.orderId.trim()
            if (orderId.isEmpty()) {
                return null to ("$fieldPrefix.order_allocations[$idx].order_id" to "ID pesanan wajib diisi.")
            }
            if (item.allocatedAmount <= 0L) {
                return null to ("$fieldPrefix.order_allocations[$idx].allocated_amount" to "Nominal alokasi pesanan harus lebih besar dari nol.")
            }
            if (!seenOrderIds.add(orderId)) {
                return null to ("$fieldPrefix.order_allocations[$idx].order_id" to "Terdapat duplikasi pesanan dalam satu pembayaran.")
            }
            orders += ValidatedOrderAllocation(orderId = orderId, allocatedAmount = item.allocatedAmount)
        }

        val deposits = mutableListOf<ValidatedDepositAllocation>()
        val seenDepositIds = mutableSetOf<String>()
        input.depositAllocations.forEachIndexed { idx, item ->
            val depositId = item.depositId.trim()
            if (depositId.isEmpty()) {
                return null to ("$fieldPrefix.deposit_allocations[$idx].deposit_id" to "ID deposit wajib diisi.")
            }
            if (item.allocatedAmount <= 0L) {
                return null to ("$fieldPrefix.deposit_allocations[$idx].allocated_amount" to "Nominal alokasi deposit harus lebih besar dari nol.")
            }
            if (!seenDepositIds.add(depositId)) {
                return null to ("$fieldPrefix.deposit_allocations[$idx].deposit_id" to "Terdapat duplikasi akun deposit dalam satu pembayaran.")
            }
            deposits += ValidatedDepositAllocation(depositId = depositId, allocatedAmount = item.allocatedAmount)
        }

        val credits = mutableListOf<ValidatedCreditAllocation>()
        val seenCreditIds = mutableSetOf<String>()
        input.creditAllocations.forEachIndexed { idx, item ->
            val creditId = item.creditId.trim()
            if (creditId.isEmpty()) {
                return null to ("$fieldPrefix.credit_allocations[$idx].credit_id" to "ID kredit pelanggan wajib diisi.")
            }
            if (item.allocatedAmount <= 0L) {
                return null to ("$fieldPrefix.credit_allocations[$idx].allocated_amount" to "Nominal alokasi kredit harus lebih besar dari nol.")
            }
            if (!seenCreditIds.add(creditId)) {
                return null to ("$fieldPrefix.credit_allocations[$idx].credit_id" to "Terdapat duplikasi akun kredit dalam satu pembayaran.")
            }
            credits += ValidatedCreditAllocation(creditId = creditId, allocatedAmount = item.allocatedAmount)
        }

        return ValidatedAllocations(
            orderAllocations = orders,
            depositAllocations = deposits,
            creditAllocations = credits
        ) to null
    }

    fun validateComponent(
        input: CreatePaymentComponentInput,
        index: Int
    ): Pair<ValidatedComponentInput?, Pair<String, String>?> {
        val prefix = "components[$index]"
        val key = input.idempotencyKey.trim()
        if (key.isEmpty()) {
            return null to ("$prefix.idempotency_key" to "Idempotency key komponen pembayaran wajib diisi.")
        }
        val methodId = input.paymentMethodId.trim()
        if (methodId.isEmpty()) {
            return null to ("$prefix.payment_method_id" to "Metode pembayaran wajib dipilih.")
        }
        val accountId = input.financialAccountId.trim()
        if (accountId.isEmpty()) {
            return null to ("$prefix.financial_account_id" to "Akun keuangan wajib dipilih.")
        }
        if (input.receivedAmount <= 0L) {
            return null to ("$prefix.received_amount" to "Nominal diterima harus lebih besar dari nol.")
        }
        if (input.changeAmount < 0L || input.changeAmount >= input.receivedAmount) {
            return null to ("$prefix.change_amount" to "Nominal kembalian tidak valid terhadap nominal diterima.")
        }
        val netReceived = input.receivedAmount - input.changeAmount
        val payerCustomerId = input.payerCustomerId?.trim()?.takeIf { it.isNotEmpty() }
        val payerName = input.payerName?.trim()?.takeIf { it.isNotEmpty() }
        if (input.payerType == PaymentPayerType.CUSTOMER && payerCustomerId == null) {
            return null to ("$prefix.payer_customer_id" to "ID pelanggan pembayar wajib diisi untuk tipe pembayar CUSTOMER.")
        }
        if (input.payerType != PaymentPayerType.CUSTOMER && payerCustomerId != null) {
            return null to ("$prefix.payer_customer_id" to "ID pelanggan tidak boleh diisi jika pembayar bukan CUSTOMER.")
        }

        val (validatedAllocations, allocError) = validateAllocations(input.allocations, "$prefix.allocations")
        if (allocError != null || validatedAllocations == null) {
            return null to (allocError ?: ("$prefix.allocations" to "Alokasi pembayaran tidak valid."))
        }

        val approvalReason = input.ownerApprovalReasonForCrossPayer?.trim()?.takeIf { it.isNotEmpty() }

        return ValidatedComponentInput(
            idempotencyKey = key,
            paymentMethodId = methodId,
            financialAccountId = accountId,
            payerType = input.payerType,
            payerCustomerId = payerCustomerId,
            payerName = payerName,
            receivedAmount = input.receivedAmount,
            changeAmount = input.changeAmount,
            netReceivedAmount = netReceived,
            referenceNumber = input.referenceNumber?.trim()?.takeIf { it.isNotEmpty() },
            notes = input.notes?.trim()?.takeIf { it.isNotEmpty() },
            allocations = validatedAllocations,
            ownerApprovalReasonForCrossPayer = approvalReason
        ) to null
    }
}

internal class PaymentDomainAssembler(
    private val settlementDao: PaymentSettlementDao,
    private val paymentDao: PaymentDao,
    private val paymentMethodDao: PaymentMethodDao,
    private val orderAllocationDao: PaymentOrderAllocationDao,
    private val depositAllocationDao: PaymentDepositAllocationDao,
    private val creditAllocationDao: PaymentCreditAllocationDao,
    private val financialTransactionDao: FinancialTransactionDao,
    private val accountTransactionDao: AccountTransactionDao
) {
    fun loadSettlementDetailSync(
        businessId: String,
        settlementId: String
    ): PaymentSettlementDetail? {
        val settlement = settlementDao.getByIdInBusinessSync(businessId, settlementId) ?: return null
        val payments = paymentDao.listBySettlementSync(businessId, settlement.id).map { entity ->
            loadPaymentComponentDetailSync(businessId, entity)
        }
        return PaymentSettlementDetail(
            id = settlement.id,
            businessId = settlement.businessId,
            settlementNumber = settlement.settlementNumber,
            idempotencyKey = settlement.idempotencyKey,
            payloadHash = settlement.payloadHash,
            settlementStatus = SettlementStatus.fromStorage(settlement.settlementStatus),
            createdByUserId = settlement.createdByUserId,
            completedByUserId = settlement.completedByUserId,
            completedAt = settlement.completedAt,
            notes = settlement.notes,
            createdAt = settlement.createdAt,
            payments = payments
        )
    }

    fun loadPaymentComponentDetailSync(
        businessId: String,
        entity: PaymentEntity
    ): PaymentComponentDetail {
        val methodLabel = paymentMethodDao.getByIdInBusinessSync(businessId, entity.paymentMethodId)?.methodName.orEmpty()
        val rawOrderAllocations = orderAllocationDao.listByPaymentSync(businessId, entity.id)
        val orderNumberById = mutableMapOf<String, String?>()
        val orderAllocations = rawOrderAllocations.map { alloc ->
            val orderNumber = orderNumberById.getOrPut(alloc.orderId) {
                paymentDao.getOrderByIdInBusinessSync(businessId, alloc.orderId)?.orderNumber
            }
            alloc.toDomain(orderNumber = orderNumber)
        }
        val depositTxById = depositAllocationDao.listTopUpTransactionsByPaymentSync(businessId, entity.id)
            .associateBy { it.id }
        val depositNumberById = mutableMapOf<String, String?>()
        val depositAllocations = depositAllocationDao.listByPaymentSync(businessId, entity.id).map { alloc ->
            val tx = depositTxById[alloc.depositTransactionId]
                ?: depositAllocationDao.getDepositTransactionByIdInBusinessSync(businessId, alloc.depositTransactionId)
                ?: error("D16 ledger transaction missing for deposit allocation ${alloc.id}")
            val depositNumber = depositNumberById.getOrPut(tx.depositId) {
                depositAllocationDao.getDepositByIdInBusinessSync(businessId, tx.depositId)?.depositNumber
            }
            PaymentDepositAllocationModel(
                id = alloc.id,
                businessId = alloc.businessId,
                paymentId = alloc.paymentId,
                depositTransactionId = alloc.depositTransactionId,
                depositId = tx.depositId,
                depositNumber = depositNumber,
                allocatedAmount = alloc.allocatedAmount,
                createdAt = alloc.createdAt
            )
        }

        val creditTxById = creditAllocationDao.listTopUpTransactionsByPaymentSync(businessId, entity.id)
            .associateBy { it.id }
        val creditNumberById = mutableMapOf<String, String?>()
        val creditAllocations = creditAllocationDao.listByPaymentSync(businessId, entity.id).map { alloc ->
            val tx = creditTxById[alloc.creditTransactionId]
                ?: creditAllocationDao.getCreditTransactionByIdInBusinessSync(businessId, alloc.creditTransactionId)
                ?: error("D19 ledger transaction missing for credit allocation ${alloc.id}")
            val creditNumber = creditNumberById.getOrPut(tx.creditId) {
                creditAllocationDao.getCreditByIdInBusinessSync(businessId, tx.creditId)?.creditNumber
            }
            PaymentCreditAllocationModel(
                id = alloc.id,
                businessId = alloc.businessId,
                paymentId = alloc.paymentId,
                creditTransactionId = alloc.creditTransactionId,
                creditId = tx.creditId,
                creditNumber = creditNumber,
                allocatedAmount = alloc.allocatedAmount,
                createdAt = alloc.createdAt
            )
        }

        val ftEntity = financialTransactionDao.getByPaymentIdSync(businessId, entity.id)
        val atEntity = ftEntity?.let { ft ->
            accountTransactionDao.listByFinancialTransactionSync(businessId, ft.id).firstOrNull()
        }

        return PaymentComponentDetail(
            id = entity.id,
            businessId = entity.businessId,
            paymentNumber = entity.paymentNumber,
            idempotencyKey = entity.idempotencyKey,
            payloadHash = entity.payloadHash,
            settlementId = entity.settlementId,
            payerCustomerId = entity.payerCustomerId,
            paymentMethodId = entity.paymentMethodId,
            paymentMethodLabel = methodLabel,
            financialAccountId = entity.financialAccountId,
            payerName = entity.payerName,
            payerType = PaymentPayerType.fromStorage(entity.payerType),
            receivedAmount = entity.receivedAmount,
            changeAmount = entity.changeAmount,
            netReceivedAmount = entity.netReceivedAmount,
            paymentStatus = PaymentRecordStatus.fromStorage(entity.paymentStatus),
            referenceNumber = entity.referenceNumber,
            confirmedByUserId = entity.confirmedByUserId,
            confirmedAt = entity.confirmedAt,
            receivedByUserId = entity.receivedByUserId,
            receivedAt = entity.receivedAt,
            notes = entity.notes,
            orderAllocations = orderAllocations,
            depositAllocations = depositAllocations,
            creditAllocations = creditAllocations,
            financialTransaction = ftEntity?.toDomain(),
            accountTransaction = atEntity?.toDomain()
        )
    }
}

internal fun FinancialAccountEntity.toSummary(): FinancialAccountSummary {
    return FinancialAccountSummary(
        id = id,
        businessId = businessId,
        accountCode = accountCode,
        accountName = accountName,
        accountType = FinancialAccountType.fromStorage(accountType),
        providerName = providerName,
        accountNumberMasked = accountNumberMasked,
        isDefault = isDefault == 1,
        status = FinancialAccountStatus.fromStorage(status)
    )
}

internal fun PaymentMethodEntity.toSummary(): PaymentMethodSummary {
    return PaymentMethodSummary(
        id = id,
        businessId = businessId,
        methodCode = methodCode,
        methodName = methodName,
        methodType = PaymentMethodType.fromStorage(methodType),
        requiresManualConfirmation = requiresManualConfirmation == 1,
        defaultAccountId = defaultAccountId,
        status = PaymentMethodStatus.fromStorage(status)
    )
}

internal fun PaymentOrderAllocationEntity.toDomain(orderNumber: String? = null): PaymentOrderAllocationModel {
    return PaymentOrderAllocationModel(
        id = id,
        businessId = businessId,
        paymentId = paymentId,
        orderId = orderId,
        orderNumber = orderNumber,
        allocatedAmount = allocatedAmount,
        allocationStatus = OrderAllocationStatus.fromStorage(allocationStatus),
        approvalRequired = approvalRequired == 1,
        requestedByUserId = requestedByUserId,
        approvedByUserId = approvedByUserId,
        approvedAt = approvedAt,
        approvalReason = approvalReason,
        reversalReason = reversalReason,
        createdAt = createdAt
    )
}

internal fun FinancialTransactionEntity.toDomain(): FinancialTransactionSummary {
    return FinancialTransactionSummary(
        id = id,
        businessId = businessId,
        transactionType = FinancialTransactionType.fromStorage(transactionType),
        paymentId = paymentId,
        amount = amount,
        direction = FinancialTransactionDirection.fromStorage(direction),
        status = FinancialTransactionStatus.fromStorage(status),
        idempotencyKey = idempotencyKey,
        createdAt = createdAt
    )
}

internal fun AccountTransactionEntity.toDomain(): AccountTransactionSummary {
    return AccountTransactionSummary(
        id = id,
        businessId = businessId,
        financialTransactionId = financialTransactionId,
        financialAccountId = financialAccountId,
        direction = AccountTransactionDirection.fromStorage(direction),
        amount = amount,
        balanceAfter = balanceAfter,
        createdAt = createdAt
    )
}

internal fun SessionInvalidationReason.toPaymentMutationAuthFailure():
    PaymentMutationResult.AuthorizationFailure {
    return when (this) {
        SessionInvalidationReason.CLEARED -> PaymentMutationResult.AuthorizationFailure(
            reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
            message = "Sesi pengguna telah berakhir. Silakan masuk kembali."
        )
        SessionInvalidationReason.REPLACED -> PaymentMutationResult.AuthorizationFailure(
            reason = PaymentAuthFailureReason.INVALID_SESSION,
            message = "Sesi pengguna telah digantikan. Silakan ulangi operasi."
        )
    }
}

internal fun SessionInvalidationReason.toPaymentReadAuthFailure():
    PaymentReadResult.AuthorizationFailure {
    return when (this) {
        SessionInvalidationReason.CLEARED -> PaymentReadResult.AuthorizationFailure(
            reason = PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
            message = "Sesi pengguna telah berakhir. Silakan masuk kembali."
        )
        SessionInvalidationReason.REPLACED -> PaymentReadResult.AuthorizationFailure(
            reason = PaymentAuthFailureReason.INVALID_SESSION,
            message = "Sesi pengguna telah digantikan."
        )
    }
}

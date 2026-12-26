package com.nizamkhadijah.laundrymanagement.domain.payment

import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus

enum class FinancialAccountType {
    CASH,
    BANK,
    EWALLET,
    PETTY_CASH,
    OTHER;

    companion object {
        fun fromStorage(value: String): FinancialAccountType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe akun keuangan tidak dikenali: $value")
    }
}

enum class FinancialAccountStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): FinancialAccountStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status akun keuangan tidak dikenali: $value")
    }
}

enum class PaymentMethodType {
    CASH,
    TRANSFER,
    QRIS,
    EWALLET,
    CARD,
    OTHER;

    companion object {
        fun fromStorage(value: String): PaymentMethodType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe metode pembayaran tidak dikenali: $value")
    }
}

enum class PaymentMethodStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): PaymentMethodStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status metode pembayaran tidak dikenali: $value")
    }
}

enum class SettlementStatus {
    OPEN,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): SettlementStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status settlement tidak dikenali: $value")
    }
}

enum class PaymentRecordStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    REVERSED;

    companion object {
        fun fromStorage(value: String): PaymentRecordStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pembayaran tidak dikenali: $value")
    }
}

enum class PaymentPayerType {
    CUSTOMER,
    THIRD_PARTY,
    OTHER;

    companion object {
        fun fromStorage(value: String): PaymentPayerType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe pembayar tidak dikenali: $value")
    }
}

enum class OrderAllocationStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    REVERSED;

    companion object {
        fun fromStorage(value: String): OrderAllocationStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status alokasi pesanan tidak dikenali: $value")
    }
}

enum class FinancialTransactionType {
    PAYMENT,
    EXPENSE,
    REFUND,
    ACCOUNT_TRANSFER,
    ACCOUNT_ADJUSTMENT,
    OWNER_FUNDING;

    companion object {
        fun fromStorage(value: String): FinancialTransactionType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe transaksi keuangan tidak dikenali: $value")
    }
}

enum class FinancialTransactionDirection {
    IN,
    OUT,
    TRANSFER;

    companion object {
        fun fromStorage(value: String): FinancialTransactionDirection =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Arah transaksi keuangan tidak dikenali: $value")
    }
}

enum class FinancialTransactionStatus {
    POSTED,
    REVERSED;

    companion object {
        fun fromStorage(value: String): FinancialTransactionStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status transaksi keuangan tidak dikenali: $value")
    }
}

enum class AccountTransactionDirection {
    IN,
    OUT;

    companion object {
        fun fromStorage(value: String): AccountTransactionDirection =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Arah mutasi akun tidak dikenali: $value")
    }
}

data class FinancialAccountSummary(
    val id: String,
    val businessId: String,
    val accountCode: String,
    val accountName: String,
    val accountType: FinancialAccountType,
    val providerName: String?,
    val accountNumberMasked: String?,
    val isDefault: Boolean,
    val status: FinancialAccountStatus
)

data class FinancialAccountBalance(
    val account: FinancialAccountSummary,
    val openingBalance: Long,
    val postedLedgerDelta: Long,
    val currentBalance: Long
)

data class PaymentMethodSummary(
    val id: String,
    val businessId: String,
    val methodCode: String,
    val methodName: String,
    val methodType: PaymentMethodType,
    val requiresManualConfirmation: Boolean,
    val defaultAccountId: String?,
    val status: PaymentMethodStatus
) {
    val isImmediateCash: Boolean
        get() = methodType == PaymentMethodType.CASH && !requiresManualConfirmation
}

data class PaymentOrderAllocationModel(
    val id: String?,
    val businessId: String?,
    val paymentId: String?,
    val orderId: String?,
    val orderNumber: String? = null,
    val allocatedAmount: Long,
    val allocationStatus: OrderAllocationStatus,
    val approvalRequired: Boolean,
    val requestedByUserId: String?,
    val approvedByUserId: String?,
    val approvedAt: Long?,
    val approvalReason: String?,
    val reversalReason: String?,
    val createdAt: Long?
)

data class PaymentDepositAllocationModel(
    val id: String?,
    val businessId: String?,
    val paymentId: String?,
    val depositTransactionId: String?,
    val depositId: String?,
    val depositNumber: String? = null,
    val allocatedAmount: Long,
    val createdAt: Long?
)

data class PaymentCreditAllocationModel(
    val id: String?,
    val businessId: String?,
    val paymentId: String?,
    val creditTransactionId: String?,
    val creditId: String?,
    val creditNumber: String? = null,
    val allocatedAmount: Long,
    val createdAt: Long?
)

data class FinancialTransactionSummary(
    val id: String,
    val businessId: String,
    val transactionType: FinancialTransactionType,
    val paymentId: String?,
    val amount: Long,
    val direction: FinancialTransactionDirection,
    val status: FinancialTransactionStatus,
    val idempotencyKey: String,
    val createdAt: Long
)

data class AccountTransactionSummary(
    val id: String,
    val businessId: String,
    val financialTransactionId: String,
    val financialAccountId: String,
    val direction: AccountTransactionDirection,
    val amount: Long,
    val balanceAfter: Long?,
    val createdAt: Long
)

data class EmployeeOrderAllocationProjection(
    val orderNumber: String?,
    val allocatedAmount: Long,
    val allocationStatus: OrderAllocationStatus,
    val approvalRequired: Boolean
)

data class EmployeeDepositAllocationProjection(
    val depositNumber: String?,
    val allocatedAmount: Long
)

data class EmployeeCreditAllocationProjection(
    val creditNumber: String?,
    val allocatedAmount: Long
)

data class EmployeePaymentComponentProjection(
    val id: String?,
    val paymentNumber: String,
    val paymentMethodLabel: String,
    val payerName: String?,
    val payerType: PaymentPayerType,
    val receivedAmount: Long,
    val changeAmount: Long,
    val netReceivedAmount: Long,
    val paymentStatus: PaymentRecordStatus,
    val referenceNumber: String?,
    val receivedAt: Long,
    val notes: String?,
    val orderAllocations: List<EmployeeOrderAllocationProjection>,
    val depositAllocations: List<EmployeeDepositAllocationProjection>,
    val creditAllocations: List<EmployeeCreditAllocationProjection>
)

data class EmployeePaymentSettlementProjection(
    val id: String?,
    val settlementNumber: String,
    val settlementStatus: SettlementStatus,
    val notes: String?,
    val payments: List<EmployeePaymentComponentProjection>
)

data class PaymentComponentDetail(
    val id: String,
    val businessId: String?,
    val paymentNumber: String,
    val idempotencyKey: String?,
    val payloadHash: String?,
    val settlementId: String?,
    val payerCustomerId: String?,
    val paymentMethodId: String?,
    val paymentMethodLabel: String = "",
    val financialAccountId: String?,
    val payerName: String?,
    val payerType: PaymentPayerType,
    val receivedAmount: Long,
    val changeAmount: Long,
    val netReceivedAmount: Long,
    val paymentStatus: PaymentRecordStatus,
    val referenceNumber: String?,
    val confirmedByUserId: String?,
    val confirmedAt: Long?,
    val receivedByUserId: String?,
    val receivedAt: Long,
    val notes: String?,
    val orderAllocations: List<PaymentOrderAllocationModel>,
    val depositAllocations: List<PaymentDepositAllocationModel>,
    val creditAllocations: List<PaymentCreditAllocationModel>,
    val financialTransaction: FinancialTransactionSummary?,
    val accountTransaction: AccountTransactionSummary?
)

data class PaymentSettlementDetail(
    val id: String,
    val businessId: String?,
    val settlementNumber: String,
    val idempotencyKey: String?,
    val payloadHash: String?,
    val settlementStatus: SettlementStatus,
    val createdByUserId: String?,
    val completedByUserId: String?,
    val completedAt: Long?,
    val notes: String?,
    val createdAt: Long?,
    val payments: List<PaymentComponentDetail>,
    val employeeProjection: EmployeePaymentSettlementProjection? = null
)

data class PaymentHistoryPage(
    val businessId: String,
    val limit: Int,
    val offset: Int,
    val totalCount: Int,
    val items: List<PaymentComponentDetail>
)

data class OrderAllocationInput(
    val orderId: String,
    val allocatedAmount: Long
)

data class DepositAllocationInput(
    val depositId: String,
    val allocatedAmount: Long
)

data class CreditAllocationInput(
    val creditId: String,
    val allocatedAmount: Long
)

data class PaymentAllocationsInput(
    val orderAllocations: List<OrderAllocationInput> = emptyList(),
    val depositAllocations: List<DepositAllocationInput> = emptyList(),
    val creditAllocations: List<CreditAllocationInput> = emptyList()
) {
    val isEmpty: Boolean
        get() = orderAllocations.isEmpty() && depositAllocations.isEmpty() && creditAllocations.isEmpty()

    val totalAmount: Long
        get() = orderAllocations.sumOf { it.allocatedAmount } +
            depositAllocations.sumOf { it.allocatedAmount } +
            creditAllocations.sumOf { it.allocatedAmount }
}

data class CreatePaymentComponentInput(
    val idempotencyKey: String,
    val paymentMethodId: String,
    val financialAccountId: String,
    val payerType: PaymentPayerType,
    val payerCustomerId: String? = null,
    val payerName: String? = null,
    val receivedAmount: Long,
    val changeAmount: Long = 0L,
    val referenceNumber: String? = null,
    val notes: String? = null,
    val allocations: PaymentAllocationsInput = PaymentAllocationsInput(),
    val ownerApprovalReasonForCrossPayer: String? = null
)

data class CreateSettlementWithPaymentsRequest(
    val businessId: String? = null,
    val settlementIdempotencyKey: String,
    val notes: String? = null,
    val components: List<CreatePaymentComponentInput>
)

data class AddPaymentToSettlementRequest(
    val businessId: String? = null,
    val settlementId: String,
    val component: CreatePaymentComponentInput
)

data class ConfirmNonCashPaymentRequest(
    val businessId: String? = null,
    val paymentId: String,
    val idempotencyKey: String,
    val allocations: PaymentAllocationsInput,
    val ownerApprovalReasonForCrossPayer: String? = null
)

data class RejectPendingPaymentRequest(
    val businessId: String? = null,
    val paymentId: String
)

data class CancelSettlementRequest(
    val businessId: String? = null,
    val settlementId: String
)

data class ApproveOrRejectOrderAllocationRequest(
    val businessId: String? = null,
    val allocationId: String,
    val approve: Boolean,
    val reason: String
)

data class ReverseConfirmedPaymentRequest(
    val businessId: String? = null,
    val paymentId: String,
    val reason: String
)

data class PendingApprovalAllocationSummary(
    val allocationId: String,
    val paymentId: String,
    val paymentNumber: String,
    val settlementId: String,
    val orderId: String,
    val orderNumber: String,
    val payerName: String?,
    val allocatedAmount: Long,
    val createdAt: Long
)

data class PaymentHistoryQuery(
    val businessId: String? = null,
    val statusFilter: PaymentRecordStatus? = null,
    val limit: Int = DEFAULT_HISTORY_PAGE_SIZE,
    val offset: Int = 0
) {
    companion object {
        const val DEFAULT_HISTORY_PAGE_SIZE = 50
        const val MAX_HISTORY_PAGE_SIZE = 200
    }
}

/**
 * Authoritative per-order payment summary resolved inside an authorized Room transaction.
 *
 * Formulas match `PaymentPostingCoordinator` and `PaymentOrderAllocationDao`:
 * - [netPaidAmount]: `computeNetPaidForOrderSync` (`CONFIRMED` allocations on `CONFIRMED` payments
 *   minus `PAID` refunds linked to allocations).
 * - [activeReservedAmount]: `sumActiveReservedForOrderSync` (`PENDING` + `CONFIRMED` allocations
 *   on `PENDING` + `CONFIRMED` payments).
 * - [paidRefundsAmount]: `sumPaidRefundsForOrderSync` (all `PAID` refunds for the order).
 * - [collectibleCeilingAmount]: `grandTotal + paidRefundsAmount` (ceiling enforced in
 *   `PaymentPostingCoordinator.validateAllocationTargetsSync`).
 * - [outstandingAmount]: `0L` when [orderStatus] is `CANCELLED`; otherwise
 *   `(collectibleCeilingAmount - activeReservedAmount).coerceAtLeast(0L)`.
 */
data class OrderPaymentSummary(
    val orderId: String,
    val businessId: String,
    val orderStatus: OrderStatus,
    val paymentStatus: PaymentStatus,
    val grandTotal: Long,
    val netPaidAmount: Long,
    val activeReservedAmount: Long,
    val paidRefundsAmount: Long,
    val collectibleCeilingAmount: Long,
    val outstandingAmount: Long
) {
    val canReceivePayment: Boolean
        get() = orderStatus != OrderStatus.CANCELLED &&
            paymentStatus != PaymentStatus.PAID &&
            outstandingAmount > 0L
}

enum class PaymentAuthFailureReason {
    UNAUTHENTICATED_SESSION,
    INVALID_SESSION,
    TENANT_MISMATCH,
    INACTIVE_USER,
    OWNER_ONLY_REQUIRED,
    PERMISSION_DENIED,
    PERMISSION_REVOKED,
    UNKNOWN_PERMISSION
}

enum class PaymentOperationFailureReason {
    NOT_FOUND,
    NOT_ELIGIBLE,
    LIFECYCLE_OR_TRIGGER_REJECTED,
    PERSISTENCE_ERROR
}

sealed interface PaymentAuthorizationActor {
    val businessId: String
    val userId: String
    val role: UserRole

    data class Owner(
        override val businessId: String,
        override val userId: String
    ) : PaymentAuthorizationActor {
        override val role: UserRole = UserRole.OWNER
    }

    data class Employee(
        override val businessId: String,
        override val userId: String
    ) : PaymentAuthorizationActor {
        override val role: UserRole = UserRole.EMPLOYEE
    }
}

sealed interface PaymentReadResult<out T> {
    data class Success<T>(val data: T) : PaymentReadResult<T>

    data class ValidationFailure(
        val field: String,
        val message: String
    ) : PaymentReadResult<Nothing>

    data class AuthorizationFailure(
        val reason: PaymentAuthFailureReason,
        val message: String
    ) : PaymentReadResult<Nothing>

    data class NotFound(
        val entityType: String,
        val entityId: String,
        val message: String
    ) : PaymentReadResult<Nothing>

    data class DatabaseFailure(
        val message: String
    ) : PaymentReadResult<Nothing>
}

sealed interface PaymentMutationResult<out T> {
    data class Success<T>(
        val data: T,
        val replayed: Boolean = false
    ) : PaymentMutationResult<T>

    data class ValidationFailure(
        val field: String,
        val message: String
    ) : PaymentMutationResult<Nothing>

    data class AuthorizationFailure(
        val reason: PaymentAuthFailureReason,
        val message: String
    ) : PaymentMutationResult<Nothing>

    data class NotFound(
        val entityType: String,
        val entityId: String,
        val message: String
    ) : PaymentMutationResult<Nothing>

    data class NotEligible(
        val reason: String,
        val message: String
    ) : PaymentMutationResult<Nothing>

    data class IdempotencyConflict(
        val businessId: String?,
        val idempotencyKey: String?,
        val existingResourceId: String?,
        val message: String
    ) : PaymentMutationResult<Nothing>

    data class LifecycleRejected(
        val message: String
    ) : PaymentMutationResult<Nothing>

    data class DatabaseFailure(
        val message: String
    ) : PaymentMutationResult<Nothing>
}

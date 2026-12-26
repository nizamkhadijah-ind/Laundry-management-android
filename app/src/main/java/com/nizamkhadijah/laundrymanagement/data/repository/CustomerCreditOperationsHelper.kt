package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransferEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.AdjustCustomerBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.BalanceOrderPaymentResult
import com.nizamkhadijah.laundrymanagement.domain.finance.BalanceTransferSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCreditTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCustomerBalanceAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTransferStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerCreditAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerCreditLedgerEntry
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceActor
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.PayOrderWithBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ReverseCustomerBalanceTxInput
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus

/**
 * Helper handling D18 `customer_credits`, D19 `customer_credit_transactions`, and
 * D19A `customer_credit_transfers` inside `CustomerBalanceRepositoryImpl` transactions.
 */
@OptIn(RepositoryOnlyFinanceDaoWrite::class)
internal class CustomerCreditOperationsHelper(
    private val database: AppDatabase,
    private val exec: FinanceExecutionHelper
) {
    private val creditDao = database.customerCreditDao()
    private val customerDao = database.customerDao()
    private val orderDao = database.orderDao()
    private val access = FinanceDaoWriteGuard.access

    fun listAccountsSync(businessId: String, customerId: String?): List<CustomerCreditAccountSummary> {
        val entities = if (customerId.isNullOrBlank()) {
            creditDao.listAccountsByBusinessSync(businessId)
        } else {
            creditDao.listAccountsByCustomerSync(businessId, customerId.trim())
        }
        return entities.map { it.toSummarySync(businessId) }
    }

    fun listLedgerSync(businessId: String, creditId: String): List<CustomerCreditLedgerEntry> {
        return creditDao.listTransactionsByCreditSync(businessId, creditId).map { it.toEntry() }
    }

    fun listTransfersSync(businessId: String): List<BalanceTransferSummary> {
        return creditDao.listTransfersByBusinessSync(businessId).map { it.toSummarySync(businessId) }
    }

    fun createAccountSync(
        actor: FinanceActor,
        input: CreateCustomerBalanceAccountInput,
        nowUtc: Long
    ): FinanceMutationResult<CustomerCreditAccountSummary> {
        val customerId = input.customerId.trim()
        if (customerId.isEmpty()) return FinanceMutationResult.ValidationFailure("customer_id", "Pelanggan wajib dipilih.")
        customerDao.getByIdSync(actor.businessId, customerId)
            ?: return FinanceMutationResult.NotFound("customer", customerId, "Pelanggan tidak ditemukan.")
        val shortCode = exec.nextId().replace("-", "").take(8).uppercase()
        val entity = CustomerCreditEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            customerId = customerId,
            creditNumber = "CRD-$shortCode",
            status = CustomerBalanceAccountStatus.ACTIVE.name,
            createdAt = nowUtc,
            updatedAt = nowUtc
        )
        creditDao.insertAccountSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_ACCOUNT_CREATED,
            entityType = AuditEntityType.CUSTOMER_CREDIT,
            entityId = entity.id,
            afterFields = mapOf(
                "customer_id" to entity.customerId,
                "credit_number" to entity.creditNumber,
                "status" to entity.status
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
    }

    fun setAccountStatusSync(
        actor: FinanceActor,
        creditId: String,
        status: CustomerBalanceAccountStatus,
        nowUtc: Long
    ): FinanceMutationResult<CustomerCreditAccountSummary> {
        val existing = creditDao.getAccountByIdSync(actor.businessId, creditId.trim())
            ?: return FinanceMutationResult.NotFound("customer_credit", creditId, "Akun kredit tidak ditemukan.")
        if (existing.status == status.name) {
            return FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
        }
        creditDao.updateAccountStatusSync(access, actor.businessId, existing.id, status.name, nowUtc)
        val reloaded = creditDao.getAccountByIdSync(actor.businessId, existing.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_ACCOUNT_STATUS_CHANGED,
            entityType = AuditEntityType.CUSTOMER_CREDIT,
            entityId = reloaded.id,
            afterFields = mapOf(
                "credit_number" to reloaded.creditNumber,
                "previous_status" to existing.status,
                "new_status" to reloaded.status
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun payOrderWithCreditSync(
        actor: FinanceActor,
        input: PayOrderWithBalanceInput,
        nowUtc: Long
    ): FinanceMutationResult<BalanceOrderPaymentResult> {
        if (input.amount <= 0L) return FinanceMutationResult.ValidationFailure("amount", "Nominal harus lebih dari nol.")
        val credit = creditDao.getAccountByIdSync(actor.businessId, input.accountId.trim())
            ?: return FinanceMutationResult.NotFound("customer_credit", input.accountId, "Akun kredit tidak ditemukan.")
        if (credit.status != CustomerBalanceAccountStatus.ACTIVE.name) {
            return FinanceMutationResult.NotEligible("CREDIT_INACTIVE", "Akun kredit tidak aktif.")
        }
        val order = orderDao.getByIdInBusinessSync(actor.businessId, input.orderId.trim())
            ?: return FinanceMutationResult.NotFound("order", input.orderId, "Pesanan tidak ditemukan.")
        if (order.orderStatus == OrderStatus.CANCELLED.name) {
            return FinanceMutationResult.NotEligible("ORDER_CANCELLED", "Pesanan sudah dibatalkan.")
        }
        if (credit.customerId != order.customerId) {
            return FinanceMutationResult.NotEligible("CUSTOMER_MISMATCH", "Akun kredit bukan milik pelanggan pesanan ini.")
        }
        val balance = creditDao.computeBalanceSync(actor.businessId, credit.id)
        if (balance < input.amount) {
            return FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo kredit tidak mencukupi (tersedia: $balance).")
        }
        val alreadyPaid = database.paymentOrderAllocationDao().computeNetPaidForOrderSync(actor.businessId, order.id) +
            database.customerDepositDao().sumOrderPaymentsSync(actor.businessId, order.id) +
            creditDao.sumOrderPaymentsSync(actor.businessId, order.id)
        val remaining = (order.grandTotal - alreadyPaid).coerceAtLeast(0L)
        if (input.amount > remaining) {
            return FinanceMutationResult.ValidationFailure("amount", "Nominal melebihi sisa tagihan pesanan (sisa: $remaining).")
        }

        val settlementId = exec.nextId()
        val settlementNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.SETTLEMENT, "STL", nowUtc)
        PaymentRepositoryImpl.openSettlementForBalancePaymentSync(
            database = database,
            businessId = actor.businessId,
            settlementId = settlementId,
            settlementNumber = settlementNumber,
            idempotencyKey = "crd-pay:${input.settlementIdempotencyKey.trim()}",
            payloadHash = "crd:${credit.id}:${order.id}:${input.amount}",
            createdByUserId = actor.userId,
            notes = input.notes?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = nowUtc
        )
        val txId = exec.nextId()
        creditDao.insertTransactionSync(
            access = access,
            entity = CustomerCreditTransactionEntity(
                id = txId,
                businessId = actor.businessId,
                creditId = credit.id,
                transactionType = "PAYMENT",
                direction = "OUT",
                amount = input.amount,
                sourcePaymentId = null,
                sourceOrderId = order.id,
                referenceTransactionId = null,
                settlementId = settlementId,
                creditTransferId = null,
                reason = null,
                createdByUserId = actor.userId,
                createdAt = nowUtc
            )
        )
        PaymentRepositoryImpl.completeSettlementForBalancePaymentSync(
            database = database,
            businessId = actor.businessId,
            settlementId = settlementId,
            completedByUserId = actor.userId,
            completedAt = nowUtc
        )
        PaymentRepositoryImpl.recalculateOrderPaymentStatusAndReceivableSync(database, actor.businessId, order.id, nowUtc)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_USED,
            entityType = AuditEntityType.CUSTOMER_CREDIT,
            entityId = credit.id,
            afterFields = mapOf(
                "credit_id" to credit.id,
                "order_id" to order.id,
                "settlement_id" to settlementId,
                "amount" to input.amount
            ),
            correlationId = settlementId,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(
            BalanceOrderPaymentResult(
                ledgerEntryId = txId,
                settlementId = settlementId,
                orderId = order.id,
                amountApplied = input.amount,
                newBalance = creditDao.computeBalanceSync(actor.businessId, credit.id)
            )
        )
    }

    fun adjustCreditSync(
        actor: FinanceActor,
        input: AdjustCustomerBalanceInput,
        nowUtc: Long
    ): FinanceMutationResult<CustomerCreditLedgerEntry> {
        val reason = input.reason.trim()
        if (input.amount <= 0L) return FinanceMutationResult.ValidationFailure("amount", "Nominal penyesuaian harus lebih dari nol.")
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Alasan penyesuaian wajib diisi.")
        val credit = creditDao.getAccountByIdSync(actor.businessId, input.accountId.trim())
            ?: return FinanceMutationResult.NotFound("customer_credit", input.accountId, "Akun kredit tidak ditemukan.")
        if (input.direction == CustomerBalanceTxDirection.OUT) {
            val bal = creditDao.computeBalanceSync(actor.businessId, credit.id)
            if (bal < input.amount) {
                return FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo kredit tidak mencukupi (tersedia: $bal).")
            }
        }
        val entity = CustomerCreditTransactionEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            creditId = credit.id,
            transactionType = "ADJUSTMENT",
            direction = input.direction.name,
            amount = input.amount,
            sourcePaymentId = null,
            sourceOrderId = null,
            referenceTransactionId = null,
            settlementId = null,
            creditTransferId = null,
            reason = reason,
            createdByUserId = actor.userId,
            createdAt = nowUtc
        )
        creditDao.insertTransactionSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_ADJUSTED,
            entityType = AuditEntityType.CUSTOMER_CREDIT,
            entityId = credit.id,
            afterFields = mapOf(
                "credit_id" to credit.id,
                "direction" to entity.direction,
                "amount" to entity.amount
            ),
            reason = reason,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(entity.toEntry())
    }

    fun reverseCreditTxSync(
        actor: FinanceActor,
        input: ReverseCustomerBalanceTxInput,
        nowUtc: Long
    ): FinanceMutationResult<CustomerCreditLedgerEntry> {
        val reason = input.reason.trim()
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Alasan reversal wajib diisi.")
        val original = creditDao.getTransactionByIdSync(actor.businessId, input.transactionId.trim())
            ?: return FinanceMutationResult.NotFound("customer_credit_transaction", input.transactionId, "Transaksi kredit tidak ditemukan.")
        if (original.transactionType == "REVERSAL") {
            return FinanceMutationResult.NotEligible("CANNOT_REVERSE_REVERSAL", "Transaksi reversal tidak dapat di-reversal ulang.")
        }
        if (creditDao.countReversalForTransactionSync(actor.businessId, original.id) > 0) {
            return FinanceMutationResult.NotEligible("ALREADY_REVERSED", "Transaksi ini sudah pernah di-reversal.")
        }
        val reverseDir = if (original.direction == "IN") "OUT" else "IN"
        if (reverseDir == "OUT") {
            val bal = creditDao.computeBalanceSync(actor.businessId, original.creditId)
            if (bal < original.amount) {
                return FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo kredit tidak mencukupi untuk reversal.")
            }
        }
        val entity = CustomerCreditTransactionEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            creditId = original.creditId,
            transactionType = "REVERSAL",
            direction = reverseDir,
            amount = original.amount,
            sourcePaymentId = null,
            sourceOrderId = null,
            referenceTransactionId = original.id,
            settlementId = null,
            creditTransferId = null,
            reason = reason,
            createdByUserId = actor.userId,
            createdAt = nowUtc
        )
        creditDao.insertTransactionSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_REVERSED,
            entityType = AuditEntityType.CUSTOMER_CREDIT,
            entityId = original.creditId,
            afterFields = mapOf(
                "credit_id" to original.creditId,
                "reference_transaction_id" to original.id,
                "direction" to entity.direction,
                "amount" to entity.amount
            ),
            reason = reason,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(entity.toEntry())
    }

    fun createTransferSync(
        actor: FinanceActor,
        input: CreateCreditTransferInput,
        nowUtc: Long
    ): FinanceMutationResult<BalanceTransferSummary> {
        val sourceId = input.sourceCreditId.trim()
        val destId = input.destinationCreditId.trim()
        val reason = input.reason.trim()
        val idemKey = input.idempotencyKey.trim()
        if (sourceId.isEmpty() || destId.isEmpty()) return FinanceMutationResult.ValidationFailure("account_id", "Akun asal dan tujuan wajib dipilih.")
        if (sourceId == destId) return FinanceMutationResult.ValidationFailure("destination_credit_id", "Akun tujuan harus berbeda dari akun asal.")
        if (input.amount <= 0L) return FinanceMutationResult.ValidationFailure("amount", "Nominal transfer harus lebih dari nol.")
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Alasan transfer wajib diisi.")
        if (idemKey.isEmpty()) return FinanceMutationResult.ValidationFailure("idempotency_key", "Idempotency key wajib diisi.")

        creditDao.getTransferByIdempotencyKeySync(actor.businessId, idemKey)?.let { existing ->
            return FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
        }
        val source = creditDao.getAccountByIdSync(actor.businessId, sourceId)
            ?: return FinanceMutationResult.NotFound("customer_credit", sourceId, "Akun kredit asal tidak ditemukan.")
        val dest = creditDao.getAccountByIdSync(actor.businessId, destId)
            ?: return FinanceMutationResult.NotFound("customer_credit", destId, "Akun kredit tujuan tidak ditemukan.")
        if (source.status != CustomerBalanceAccountStatus.ACTIVE.name || dest.status != CustomerBalanceAccountStatus.ACTIVE.name) {
            return FinanceMutationResult.NotEligible("ACCOUNT_INACTIVE", "Akun kredit asal dan tujuan harus berstatus ACTIVE.")
        }
        val transferNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.CREDIT_TRANSFER, "CTR", nowUtc)
        val entity = CustomerCreditTransferEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            transferNumber = transferNumber,
            sourceCreditId = source.id,
            destinationCreditId = dest.id,
            amount = input.amount,
            reason = reason,
            transferStatus = CustomerBalanceTransferStatus.PENDING.name,
            requestedByUserId = actor.userId,
            approvedByUserId = null,
            completedAt = null,
            idempotencyKey = idemKey,
            createdAt = nowUtc
        )
        creditDao.insertTransferSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_TRANSFER_CREATED,
            entityType = AuditEntityType.CUSTOMER_CREDIT_TRANSFER,
            entityId = entity.id,
            afterFields = mapOf(
                "transfer_number" to entity.transferNumber,
                "source_credit_id" to entity.sourceCreditId,
                "destination_credit_id" to entity.destinationCreditId,
                "amount" to entity.amount,
                "transfer_status" to entity.transferStatus
            ),
            reason = reason,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
    }

    fun completeTransferSync(
        actor: FinanceActor,
        transferId: String,
        nowUtc: Long
    ): FinanceMutationResult<BalanceTransferSummary> {
        val transfer = creditDao.getTransferByIdSync(actor.businessId, transferId.trim())
            ?: return FinanceMutationResult.NotFound("customer_credit_transfer", transferId, "Transfer kredit tidak ditemukan.")
        if (transfer.transferStatus == CustomerBalanceTransferStatus.COMPLETED.name) {
            return FinanceMutationResult.Success(transfer.toSummarySync(actor.businessId), replayed = true)
        }
        if (transfer.transferStatus != CustomerBalanceTransferStatus.PENDING.name) {
            return FinanceMutationResult.NotEligible("INVALID_STATUS", "Hanya transfer PENDING yang dapat diselesaikan.")
        }
        val sourceBalance = creditDao.computeBalanceSync(actor.businessId, transfer.sourceCreditId)
        if (sourceBalance < transfer.amount) {
            return FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo kredit sumber tidak mencukupi.")
        }
        // Trigger order: insert paired D19 OUT/IN rows BEFORE updating D19A -> COMPLETED.
        creditDao.insertTransactionSync(
            access,
            CustomerCreditTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                creditId = transfer.sourceCreditId,
                transactionType = "TRANSFER",
                direction = "OUT",
                amount = transfer.amount,
                creditTransferId = transfer.id,
                reason = null,
                createdByUserId = actor.userId,
                createdAt = nowUtc
            )
        )
        creditDao.insertTransactionSync(
            access,
            CustomerCreditTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                creditId = transfer.destinationCreditId,
                transactionType = "TRANSFER",
                direction = "IN",
                amount = transfer.amount,
                creditTransferId = transfer.id,
                reason = null,
                createdByUserId = actor.userId,
                createdAt = nowUtc
            )
        )
        val updated = creditDao.markTransferCompletedSync(access, actor.businessId, transfer.id, actor.userId, nowUtc)
        if (updated != 1) throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal menyelesaikan transfer kredit."))
        val reloaded = creditDao.getTransferByIdSync(actor.businessId, transfer.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_TRANSFER_COMPLETED,
            entityType = AuditEntityType.CUSTOMER_CREDIT_TRANSFER,
            entityId = reloaded.id,
            afterFields = mapOf(
                "transfer_number" to reloaded.transferNumber,
                "source_credit_id" to reloaded.sourceCreditId,
                "destination_credit_id" to reloaded.destinationCreditId,
                "amount" to reloaded.amount,
                "transfer_status" to reloaded.transferStatus
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun cancelTransferSync(
        actor: FinanceActor,
        transferId: String,
        nowUtc: Long
    ): FinanceMutationResult<BalanceTransferSummary> {
        val transfer = creditDao.getTransferByIdSync(actor.businessId, transferId.trim())
            ?: return FinanceMutationResult.NotFound("customer_credit_transfer", transferId, "Transfer kredit tidak ditemukan.")
        if (transfer.transferStatus == CustomerBalanceTransferStatus.CANCELLED.name) {
            return FinanceMutationResult.Success(transfer.toSummarySync(actor.businessId), replayed = true)
        }
        val updated = creditDao.markTransferCancelledSync(access, actor.businessId, transfer.id, actor.userId)
        if (updated != 1) return FinanceMutationResult.NotEligible("INVALID_STATUS", "Hanya transfer PENDING yang dapat dibatalkan.")
        val reloaded = creditDao.getTransferByIdSync(actor.businessId, transfer.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_CREDIT_TRANSFER_CANCELLED,
            entityType = AuditEntityType.CUSTOMER_CREDIT_TRANSFER,
            entityId = reloaded.id,
            afterFields = mapOf(
                "transfer_number" to reloaded.transferNumber,
                "transfer_status" to reloaded.transferStatus
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    private fun CustomerCreditEntity.toSummarySync(businessId: String): CustomerCreditAccountSummary {
        val customerName = customerDao.getByIdSync(businessId, customerId)?.name.orEmpty()
        return CustomerCreditAccountSummary(
            id = id,
            customerId = customerId,
            customerName = customerName,
            creditNumber = creditNumber,
            status = CustomerBalanceAccountStatus.fromStorage(status),
            balance = creditDao.computeBalanceSync(businessId, id),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun CustomerCreditTransactionEntity.toEntry(): CustomerCreditLedgerEntry = CustomerCreditLedgerEntry(
        id = id,
        creditId = creditId,
        transactionType = transactionType,
        direction = CustomerBalanceTxDirection.fromStorage(direction),
        amount = amount,
        sourcePaymentId = sourcePaymentId,
        sourceOrderId = sourceOrderId,
        settlementId = settlementId,
        creditTransferId = creditTransferId,
        referenceTransactionId = referenceTransactionId,
        reason = reason,
        createdByUserId = createdByUserId,
        createdAt = createdAt
    )

    private fun CustomerCreditTransferEntity.toSummarySync(businessId: String): BalanceTransferSummary {
        val srcNum = creditDao.getAccountByIdSync(businessId, sourceCreditId)?.creditNumber.orEmpty()
        val dstNum = creditDao.getAccountByIdSync(businessId, destinationCreditId)?.creditNumber.orEmpty()
        return BalanceTransferSummary(
            id = id,
            transferNumber = transferNumber,
            sourceAccountId = sourceCreditId,
            sourceAccountNumber = srcNum,
            destinationAccountId = destinationCreditId,
            destinationAccountNumber = dstNum,
            amount = amount,
            reason = reason,
            status = CustomerBalanceTransferStatus.fromStorage(transferStatus),
            requestedByUserId = requestedByUserId,
            approvedByUserId = approvedByUserId,
            completedAt = completedAt,
            createdAt = createdAt
        )
    }
}

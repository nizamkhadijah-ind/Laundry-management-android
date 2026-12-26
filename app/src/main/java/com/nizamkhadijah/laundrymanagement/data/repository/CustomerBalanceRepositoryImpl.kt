package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransferEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.AdjustCustomerBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.BalanceOrderPaymentResult
import com.nizamkhadijah.laundrymanagement.domain.finance.BalanceTransferSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCreditTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCustomerBalanceAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTransferStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerCreditAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerCreditLedgerEntry
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerDepositAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerDepositLedgerEntry
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.PayOrderWithBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundToDepositInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ReverseCustomerBalanceTxInput
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Room-backed repository for D15-D17 customer deposits and D18-D19A customer credits.
 */
@OptIn(RepositoryOnlyFinanceDaoWrite::class)
class CustomerBalanceRepositoryImpl(
    private val database: AppDatabase,
    sessionStore: ProcessAuthSessionStore,
    documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    databaseOperationCoordinator: DatabaseOperationCoordinator,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : CustomerBalanceRepository {

    private val depositDao = database.customerDepositDao()
    private val customerDao = database.customerDao()
    private val orderDao = database.orderDao()
    private val access = FinanceDaoWriteGuard.access

    private val exec = FinanceExecutionHelper(
        database = database,
        sessionStore = sessionStore,
        coordinator = databaseOperationCoordinator,
        authSupport = FinanceAuthorizationSupport(
            businessDao = database.businessDao(),
            userDao = database.userDao(),
            userPermissionDao = database.userPermissionDao(),
            userSessionDao = database.userSessionDao()
        ),
        auditLogDao = database.auditLogDao(),
        allocator = documentNumberSequenceAllocator,
        ioDispatcher = ioDispatcher,
        clock = utcTimeProvider
    )
    private val creditHelper = CustomerCreditOperationsHelper(database, exec)

    override suspend fun listDepositAccounts(customerId: String?, requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            val entities = if (customerId.isNullOrBlank()) {
                depositDao.listAccountsByBusinessSync(actor.businessId)
            } else {
                depositDao.listAccountsByCustomerSync(actor.businessId, customerId.trim())
            }
            FinanceReadResult.Success(entities.map { it.toSummarySync(actor.businessId) })
        }

    override suspend fun listDepositLedger(depositId: String, requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(depositDao.listTransactionsByDepositSync(actor.businessId, depositId.trim()).map { it.toEntry() })
        }

    override suspend fun listDepositTransfers(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(depositDao.listTransfersByBusinessSync(actor.businessId).map { it.toSummarySync(actor.businessId) })
        }

    override suspend fun createDepositAccount(input: CreateCustomerBalanceAccountInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val customerId = input.customerId.trim()
            if (customerId.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("customer_id", "Pelanggan wajib dipilih.")
            customerDao.getByIdSync(actor.businessId, customerId)
                ?: return@executeMutation FinanceMutationResult.NotFound("customer", customerId, "Pelanggan tidak ditemukan.")
            val shortCode = exec.nextId().replace("-", "").take(8).uppercase()
            val entity = CustomerDepositEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                customerId = customerId,
                depositNumber = "DEP-$shortCode",
                status = CustomerBalanceAccountStatus.ACTIVE.name,
                createdAt = nowUtc,
                updatedAt = nowUtc
            )
            depositDao.insertAccountSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.CUSTOMER_DEPOSIT_ACCOUNT_CREATED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT,
                entityId = entity.id,
                afterFields = mapOf(
                    "customer_id" to entity.customerId,
                    "deposit_number" to entity.depositNumber,
                    "status" to entity.status
                ),
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
        }

    override suspend fun setDepositAccountStatus(
        depositId: String,
        status: CustomerBalanceAccountStatus,
        requestedBusinessId: String?
    ) = exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
        val existing = depositDao.getAccountByIdSync(actor.businessId, depositId.trim())
            ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit", depositId, "Akun deposit tidak ditemukan.")
        if (existing.status == status.name) {
            return@executeMutation FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
        }
        depositDao.updateAccountStatusSync(access, actor.businessId, existing.id, status.name, nowUtc)
        val reloaded = depositDao.getAccountByIdSync(actor.businessId, existing.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CUSTOMER_DEPOSIT_ACCOUNT_STATUS_CHANGED,
            entityType = AuditEntityType.CUSTOMER_DEPOSIT,
            entityId = reloaded.id,
            afterFields = mapOf(
                "deposit_number" to reloaded.depositNumber,
                "previous_status" to existing.status,
                "new_status" to reloaded.status
            ),
            nowUtc = nowUtc
        )
        FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    override suspend fun payOrderWithDeposit(input: PayOrderWithBalanceInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.RECEIVE_PAYMENT_OR_OWNER) { actor, nowUtc, _ ->
            if (input.amount <= 0L) return@executeMutation FinanceMutationResult.ValidationFailure("amount", "Nominal harus lebih dari nol.")
            val deposit = depositDao.getAccountByIdSync(actor.businessId, input.accountId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit", input.accountId, "Akun deposit tidak ditemukan.")
            if (deposit.status != CustomerBalanceAccountStatus.ACTIVE.name) {
                return@executeMutation FinanceMutationResult.NotEligible("DEPOSIT_INACTIVE", "Akun deposit tidak aktif.")
            }
            val order = orderDao.getByIdInBusinessSync(actor.businessId, input.orderId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("order", input.orderId, "Pesanan tidak ditemukan.")
            if (order.orderStatus == OrderStatus.CANCELLED.name) {
                return@executeMutation FinanceMutationResult.NotEligible("ORDER_CANCELLED", "Pesanan sudah dibatalkan.")
            }
            if (deposit.customerId != order.customerId) {
                return@executeMutation FinanceMutationResult.NotEligible("CUSTOMER_MISMATCH", "Akun deposit bukan milik pelanggan pesanan ini.")
            }
            val balance = depositDao.computeBalanceSync(actor.businessId, deposit.id)
            if (balance < input.amount) {
                return@executeMutation FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo deposit tidak mencukupi (tersedia: $balance).")
            }
            val alreadyPaid = database.paymentOrderAllocationDao().computeNetPaidForOrderSync(actor.businessId, order.id) +
                depositDao.sumOrderPaymentsSync(actor.businessId, order.id) +
                database.customerCreditDao().sumOrderPaymentsSync(actor.businessId, order.id)
            val remaining = (order.grandTotal - alreadyPaid).coerceAtLeast(0L)
            if (input.amount > remaining) {
                return@executeMutation FinanceMutationResult.ValidationFailure("amount", "Nominal melebihi sisa tagihan pesanan (sisa: $remaining).")
            }

            val settlementId = exec.nextId()
            val settlementNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.SETTLEMENT, "STL", nowUtc)
            PaymentRepositoryImpl.openSettlementForBalancePaymentSync(
                database = database,
                businessId = actor.businessId,
                settlementId = settlementId,
                settlementNumber = settlementNumber,
                idempotencyKey = "dep-pay:${input.settlementIdempotencyKey.trim()}",
                payloadHash = "dep:${deposit.id}:${order.id}:${input.amount}",
                createdByUserId = actor.userId,
                notes = input.notes?.trim()?.takeIf { it.isNotEmpty() },
                createdAt = nowUtc
            )
            val txId = exec.nextId()
            depositDao.insertTransactionSync(
                access,
                CustomerDepositTransactionEntity(
                    id = txId,
                    businessId = actor.businessId,
                    depositId = deposit.id,
                    transactionType = "PAYMENT",
                    direction = "OUT",
                    amount = input.amount,
                    sourceOrderId = order.id,
                    settlementId = settlementId,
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
                action = AuditAction.CUSTOMER_DEPOSIT_USED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT,
                entityId = deposit.id,
                afterFields = mapOf(
                    "deposit_id" to deposit.id,
                    "order_id" to order.id,
                    "settlement_id" to settlementId,
                    "amount" to input.amount
                ),
                correlationId = settlementId,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(
                BalanceOrderPaymentResult(
                    ledgerEntryId = txId,
                    settlementId = settlementId,
                    orderId = order.id,
                    amountApplied = input.amount,
                    newBalance = depositDao.computeBalanceSync(actor.businessId, deposit.id)
                )
            )
        }

    override suspend fun refundOrderToDeposit(input: RefundToDepositInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val reason = input.reason.trim()
            if (input.amount <= 0L) return@executeMutation FinanceMutationResult.ValidationFailure("amount", "Nominal harus lebih dari nol.")
            if (reason.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("reason", "Alasan pengembalian ke deposit wajib diisi.")
            val deposit = depositDao.getAccountByIdSync(actor.businessId, input.depositId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit", input.depositId, "Akun deposit tidak ditemukan.")
            val order = orderDao.getByIdInBusinessSync(actor.businessId, input.orderId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("order", input.orderId, "Pesanan tidak ditemukan.")
            if (deposit.customerId != order.customerId) {
                return@executeMutation FinanceMutationResult.NotEligible("CUSTOMER_MISMATCH", "Deposit bukan milik pelanggan pesanan.")
            }
            val entity = CustomerDepositTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                depositId = deposit.id,
                transactionType = "REFUND",
                direction = "IN",
                amount = input.amount,
                sourceOrderId = order.id,
                reason = reason,
                createdByUserId = actor.userId,
                createdAt = nowUtc
            )
            depositDao.insertTransactionSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.CUSTOMER_DEPOSIT_REFUNDED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT,
                entityId = deposit.id,
                afterFields = mapOf(
                    "deposit_id" to deposit.id,
                    "order_id" to order.id,
                    "amount" to input.amount
                ),
                reason = reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(entity.toEntry())
        }

    override suspend fun adjustDeposit(input: AdjustCustomerBalanceInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val reason = input.reason.trim()
            if (input.amount <= 0L) return@executeMutation FinanceMutationResult.ValidationFailure("amount", "Nominal penyesuaian harus lebih dari nol.")
            if (reason.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("reason", "Alasan penyesuaian wajib diisi.")
            val deposit = depositDao.getAccountByIdSync(actor.businessId, input.accountId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit", input.accountId, "Akun deposit tidak ditemukan.")
            if (input.direction == CustomerBalanceTxDirection.OUT) {
                val bal = depositDao.computeBalanceSync(actor.businessId, deposit.id)
                if (bal < input.amount) {
                    return@executeMutation FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo deposit tidak mencukupi.")
                }
            }
            val entity = CustomerDepositTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                depositId = deposit.id,
                transactionType = "ADJUSTMENT",
                direction = input.direction.name,
                amount = input.amount,
                reason = reason,
                createdByUserId = actor.userId,
                createdAt = nowUtc
            )
            depositDao.insertTransactionSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.CUSTOMER_DEPOSIT_ADJUSTED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT,
                entityId = deposit.id,
                afterFields = mapOf(
                    "deposit_id" to deposit.id,
                    "direction" to entity.direction,
                    "amount" to entity.amount
                ),
                reason = reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(entity.toEntry())
        }

    override suspend fun reverseDepositTransaction(input: ReverseCustomerBalanceTxInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val reason = input.reason.trim()
            if (reason.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("reason", "Alasan reversal wajib diisi.")
            val original = depositDao.getTransactionByIdSync(actor.businessId, input.transactionId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit_transaction", input.transactionId, "Transaksi deposit tidak ditemukan.")
            if (original.transactionType == "REVERSAL") {
                return@executeMutation FinanceMutationResult.NotEligible("CANNOT_REVERSE_REVERSAL", "Transaksi reversal tidak dapat di-reversal ulang.")
            }
            if (depositDao.countReversalForTransactionSync(actor.businessId, original.id) > 0) {
                return@executeMutation FinanceMutationResult.NotEligible("ALREADY_REVERSED", "Transaksi sudah pernah di-reversal.")
            }
            val reverseDir = if (original.direction == "IN") "OUT" else "IN"
            if (reverseDir == "OUT" && depositDao.computeBalanceSync(actor.businessId, original.depositId) < original.amount) {
                return@executeMutation FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo deposit tidak mencukupi untuk reversal.")
            }
            val entity = CustomerDepositTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                depositId = original.depositId,
                transactionType = "REVERSAL",
                direction = reverseDir,
                amount = original.amount,
                referenceTransactionId = original.id,
                reason = reason,
                createdByUserId = actor.userId,
                createdAt = nowUtc
            )
            depositDao.insertTransactionSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.CUSTOMER_DEPOSIT_REVERSED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT,
                entityId = original.depositId,
                afterFields = mapOf(
                    "deposit_id" to original.depositId,
                    "reference_transaction_id" to original.id,
                    "direction" to entity.direction,
                    "amount" to entity.amount
                ),
                reason = reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(entity.toEntry())
        }

    override suspend fun completeDepositTransfer(transferId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val transfer = depositDao.getTransferByIdSync(actor.businessId, transferId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit_transfer", transferId, "Transfer deposit tidak ditemukan.")
            if (transfer.transferStatus == CustomerBalanceTransferStatus.COMPLETED.name) {
                return@executeMutation FinanceMutationResult.Success(transfer.toSummarySync(actor.businessId), replayed = true)
            }
            if (transfer.transferStatus != CustomerBalanceTransferStatus.PENDING.name) {
                return@executeMutation FinanceMutationResult.NotEligible("INVALID_STATUS", "Hanya transfer PENDING yang dapat diselesaikan.")
            }
            if (depositDao.computeBalanceSync(actor.businessId, transfer.sourceDepositId) < transfer.amount) {
                return@executeMutation FinanceMutationResult.NotEligible("INSUFFICIENT_BALANCE", "Saldo deposit sumber tidak mencukupi.")
            }
            // Trigger order: insert paired D16 OUT/IN rows BEFORE updating D17 -> COMPLETED.
            depositDao.insertTransactionSync(
                access,
                CustomerDepositTransactionEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    depositId = transfer.sourceDepositId,
                    transactionType = "TRANSFER",
                    direction = "OUT",
                    amount = transfer.amount,
                    depositTransferId = transfer.id,
                    reason = null,
                    createdByUserId = actor.userId,
                    createdAt = nowUtc
                )
            )
            depositDao.insertTransactionSync(
                access,
                CustomerDepositTransactionEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    depositId = transfer.destinationDepositId,
                    transactionType = "TRANSFER",
                    direction = "IN",
                    amount = transfer.amount,
                    depositTransferId = transfer.id,
                    reason = null,
                    createdByUserId = actor.userId,
                    createdAt = nowUtc
                )
            )
            val updated = depositDao.updateTransferStatusSync(access, actor.businessId, transfer.id, "COMPLETED")
            if (updated != 1) throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal menyelesaikan transfer deposit."))
            val reloaded = depositDao.getTransferByIdSync(actor.businessId, transfer.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.CUSTOMER_DEPOSIT_TRANSFER_COMPLETED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT_TRANSFER,
                entityId = reloaded.id,
                afterFields = mapOf(
                    "transfer_number" to reloaded.transferNumber,
                    "source_deposit_id" to reloaded.sourceDepositId,
                    "destination_deposit_id" to reloaded.destinationDepositId,
                    "amount" to reloaded.amount,
                    "transfer_status" to reloaded.transferStatus
                ),
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }

    override suspend fun cancelDepositTransfer(transferId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val transfer = depositDao.getTransferByIdSync(actor.businessId, transferId.trim())
                ?: return@executeMutation FinanceMutationResult.NotFound("customer_deposit_transfer", transferId, "Transfer deposit tidak ditemukan.")
            if (transfer.transferStatus == CustomerBalanceTransferStatus.CANCELLED.name) {
                return@executeMutation FinanceMutationResult.Success(transfer.toSummarySync(actor.businessId), replayed = true)
            }
            val updated = depositDao.updateTransferStatusSync(access, actor.businessId, transfer.id, "CANCELLED")
            if (updated != 1) return@executeMutation FinanceMutationResult.NotEligible("INVALID_STATUS", "Hanya transfer PENDING yang dapat dibatalkan.")
            val reloaded = depositDao.getTransferByIdSync(actor.businessId, transfer.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.CUSTOMER_DEPOSIT_TRANSFER_CANCELLED,
                entityType = AuditEntityType.CUSTOMER_DEPOSIT_TRANSFER,
                entityId = reloaded.id,
                afterFields = mapOf(
                    "transfer_number" to reloaded.transferNumber,
                    "transfer_status" to reloaded.transferStatus
                ),
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }

    override suspend fun listCreditAccounts(customerId: String?, requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(creditHelper.listAccountsSync(actor.businessId, customerId))
        }

    override suspend fun listCreditLedger(creditId: String, requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(creditHelper.listLedgerSync(actor.businessId, creditId.trim()))
        }

    override suspend fun listCreditTransfers(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(creditHelper.listTransfersSync(actor.businessId))
        }

    override suspend fun createCreditAccount(input: CreateCustomerBalanceAccountInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.createAccountSync(actor, input, nowUtc)
        }

    override suspend fun setCreditAccountStatus(creditId: String, status: CustomerBalanceAccountStatus, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.setAccountStatusSync(actor, creditId, status, nowUtc)
        }

    override suspend fun payOrderWithCredit(input: PayOrderWithBalanceInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.RECEIVE_PAYMENT_OR_OWNER) { actor, nowUtc, _ ->
            creditHelper.payOrderWithCreditSync(actor, input, nowUtc)
        }

    override suspend fun adjustCredit(input: AdjustCustomerBalanceInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.adjustCreditSync(actor, input, nowUtc)
        }

    override suspend fun reverseCreditTransaction(input: ReverseCustomerBalanceTxInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.reverseCreditTxSync(actor, input, nowUtc)
        }

    override suspend fun createCreditTransfer(input: CreateCreditTransferInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.createTransferSync(actor, input, nowUtc)
        }

    override suspend fun completeCreditTransfer(transferId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.completeTransferSync(actor, transferId, nowUtc)
        }

    override suspend fun cancelCreditTransfer(transferId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            creditHelper.cancelTransferSync(actor, transferId, nowUtc)
        }

    private fun CustomerDepositEntity.toSummarySync(businessId: String): CustomerDepositAccountSummary {
        val customerName = customerDao.getByIdSync(businessId, customerId)?.name.orEmpty()
        return CustomerDepositAccountSummary(
            id = id,
            customerId = customerId,
            customerName = customerName,
            depositNumber = depositNumber,
            status = CustomerBalanceAccountStatus.fromStorage(status),
            balance = depositDao.computeBalanceSync(businessId, id),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun CustomerDepositTransactionEntity.toEntry(): CustomerDepositLedgerEntry = CustomerDepositLedgerEntry(
        id = id,
        depositId = depositId,
        transactionType = transactionType,
        direction = CustomerBalanceTxDirection.fromStorage(direction),
        amount = amount,
        sourcePaymentId = sourcePaymentId,
        sourceOrderId = sourceOrderId,
        settlementId = settlementId,
        depositTransferId = depositTransferId,
        referenceTransactionId = referenceTransactionId,
        reason = reason,
        createdByUserId = createdByUserId,
        createdAt = createdAt
    )

    private fun CustomerDepositTransferEntity.toSummarySync(businessId: String): BalanceTransferSummary {
        val srcNum = depositDao.getAccountByIdSync(businessId, sourceDepositId)?.depositNumber.orEmpty()
        val dstNum = depositDao.getAccountByIdSync(businessId, destinationDepositId)?.depositNumber.orEmpty()
        return BalanceTransferSummary(
            id = id,
            transferNumber = transferNumber,
            sourceAccountId = sourceDepositId,
            sourceAccountNumber = srcNum,
            destinationAccountId = destinationDepositId,
            destinationAccountNumber = dstNum,
            amount = amount,
            reason = reason,
            status = CustomerBalanceTransferStatus.fromStorage(transferStatus),
            requestedByUserId = approvedByUserId,
            approvedByUserId = approvedByUserId,
            completedAt = null,
            createdAt = createdAt
        )
    }
}

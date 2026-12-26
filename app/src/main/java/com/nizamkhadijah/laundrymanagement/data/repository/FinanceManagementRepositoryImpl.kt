package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransferEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpenseCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpenseEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpensePaymentAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialAccountEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentMethodEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountTransferStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountTransferSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateOwnerFundingInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpenseCategorySummary
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpensePaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpensePaymentSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpenseSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceActor
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceManagementRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.LedgerEntrySummary
import com.nizamkhadijah.laundrymanagement.domain.finance.LedgerReconciliationSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.PayExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RecordCashCountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveExpenseCategoryInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveFinancialAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SavePaymentMethodInput
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Room-backed repository for D1 accounts, D2 payment methods, D7/D8 ledger & reconciliation,
 * D9-D11 expenses, D21 account transfers, and delegates D8A/D22/D23 to [FinanceControlOperationsHelper].
 */
@OptIn(RepositoryOnlyFinanceDaoWrite::class)
class FinanceManagementRepositoryImpl(
    private val database: AppDatabase,
    sessionStore: ProcessAuthSessionStore,
    documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    databaseOperationCoordinator: DatabaseOperationCoordinator,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : FinanceManagementRepository {

    private val ledgerDao = database.financeLedgerDao()
    private val accountDao = database.financialAccountDao()
    private val methodDao = database.paymentMethodDao()
    private val expenseDao = database.expenseDao()
    private val transferDao = database.accountTransferDao()
    private val accountTxDao = database.accountTransactionDao()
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
    private val controlHelper = FinanceControlOperationsHelper(database, exec)

    override suspend fun listAllFinancialAccounts(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            val items = ledgerDao.listAllAccountsByBusinessSync(actor.businessId).map { it.toBalanceSync() }
            FinanceReadResult.Success(items)
        }

    override suspend fun saveFinancialAccount(input: SaveFinancialAccountInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val code = input.accountCode.trim().uppercase()
            val name = input.accountName.trim()
            if (code.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("account_code", "Kode akun wajib diisi.")
            if (name.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("account_name", "Nama akun wajib diisi.")
            if (input.openingBalance < 0L) return@executeMutation FinanceMutationResult.ValidationFailure("opening_balance", "Saldo awal tidak boleh negatif.")

            val editId = input.accountId?.trim()?.takeIf { it.isNotEmpty() }
            if (editId == null) {
                if (ledgerDao.getAccountByCodeSync(actor.businessId, code) != null) {
                    return@executeMutation FinanceMutationResult.NotEligible("DUPLICATE_CODE", "Kode akun $code sudah digunakan.")
                }
                if (input.isDefault && input.status == FinancialAccountStatus.ACTIVE) {
                    ledgerDao.clearDefaultActiveAccountSync(access, actor.businessId, nowUtc)
                }
                val entity = FinancialAccountEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    accountCode = code,
                    accountName = name,
                    accountType = input.accountType.name,
                    providerName = input.providerName?.trim()?.takeIf { it.isNotEmpty() },
                    accountNumberMasked = input.accountNumberMasked?.trim()?.takeIf { it.isNotEmpty() },
                    openingBalance = input.openingBalance,
                    isDefault = if (input.isDefault && input.status == FinancialAccountStatus.ACTIVE) 1 else 0,
                    status = input.status.name,
                    createdAt = nowUtc,
                    updatedAt = nowUtc
                )
                ledgerDao.insertAccountSync(access, entity)
                exec.writeAuditSync(
                    actor = actor,
                    action = AuditAction.FINANCIAL_ACCOUNT_CREATED,
                    entityType = AuditEntityType.FINANCIAL_ACCOUNT,
                    entityId = entity.id,
                    afterFields = mapOf(
                        "account_code" to entity.accountCode,
                        "account_name" to entity.accountName,
                        "account_type" to entity.accountType,
                        "opening_balance" to entity.openingBalance,
                        "is_default" to (entity.isDefault == 1),
                        "status" to entity.status
                    ),
                    nowUtc = nowUtc
                )
                FinanceMutationResult.Success(entity.toBalanceSync())
            } else {
                val existing = accountDao.getByIdInBusinessSync(actor.businessId, editId)
                    ?: return@executeMutation FinanceMutationResult.NotFound("financial_account", editId, "Akun keuangan tidak ditemukan.")
                if (input.isDefault && input.status == FinancialAccountStatus.ACTIVE) {
                    ledgerDao.clearDefaultActiveAccountSync(access, actor.businessId, nowUtc)
                }
                ledgerDao.updateAccountSync(
                    access = access,
                    businessId = actor.businessId,
                    accountId = existing.id,
                    accountName = name,
                    accountType = input.accountType.name,
                    providerName = input.providerName?.trim()?.takeIf { it.isNotEmpty() },
                    accountNumberMasked = input.accountNumberMasked?.trim()?.takeIf { it.isNotEmpty() },
                    isDefault = if (input.isDefault && input.status == FinancialAccountStatus.ACTIVE) 1 else 0,
                    status = input.status.name,
                    updatedAt = nowUtc
                )
                val reloaded = accountDao.getByIdInBusinessSync(actor.businessId, existing.id)!!
                val auditAction = if (existing.status != reloaded.status) {
                    AuditAction.FINANCIAL_ACCOUNT_STATUS_CHANGED
                } else {
                    AuditAction.FINANCIAL_ACCOUNT_UPDATED
                }
                val fields = if (auditAction == AuditAction.FINANCIAL_ACCOUNT_STATUS_CHANGED) {
                    mapOf("account_code" to reloaded.accountCode, "previous_status" to existing.status, "new_status" to reloaded.status)
                } else {
                    mapOf("account_code" to reloaded.accountCode, "account_name" to reloaded.accountName, "account_type" to reloaded.accountType, "is_default" to (reloaded.isDefault == 1))
                }
                exec.writeAuditSync(actor, auditAction, AuditEntityType.FINANCIAL_ACCOUNT, reloaded.id, afterFields = fields, nowUtc = nowUtc)
                FinanceMutationResult.Success(reloaded.toBalanceSync())
            }
        }

    override suspend fun listAllPaymentMethods(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(ledgerDao.listAllPaymentMethodsByBusinessSync(actor.businessId).map { it.toSummary() })
        }

    override suspend fun savePaymentMethod(input: SavePaymentMethodInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val code = input.methodCode.trim().uppercase()
            val name = input.methodName.trim()
            if (code.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("method_code", "Kode metode wajib diisi.")
            if (name.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("method_name", "Nama metode wajib diisi.")
            val defaultAccountId = input.defaultAccountId?.trim()?.takeIf { it.isNotEmpty() }
            if (defaultAccountId != null && accountDao.getByIdInBusinessSync(actor.businessId, defaultAccountId) == null) {
                return@executeMutation FinanceMutationResult.NotFound("financial_account", defaultAccountId, "Akun default tidak ditemukan.")
            }

            val editId = input.methodId?.trim()?.takeIf { it.isNotEmpty() }
            if (editId == null) {
                if (ledgerDao.getPaymentMethodByCodeSync(actor.businessId, code) != null) {
                    return@executeMutation FinanceMutationResult.NotEligible("DUPLICATE_CODE", "Kode metode $code sudah digunakan.")
                }
                val entity = PaymentMethodEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    methodCode = code,
                    methodName = name,
                    methodType = input.methodType.name,
                    requiresManualConfirmation = if (input.requiresManualConfirmation) 1 else 0,
                    defaultAccountId = defaultAccountId,
                    status = input.status.name,
                    createdAt = nowUtc,
                    updatedAt = nowUtc
                )
                ledgerDao.insertPaymentMethodSync(access, entity)
                exec.writeAuditSync(
                    actor = actor,
                    action = AuditAction.PAYMENT_METHOD_CREATED,
                    entityType = AuditEntityType.PAYMENT_METHOD,
                    entityId = entity.id,
                    afterFields = mapOf(
                        "method_code" to entity.methodCode,
                        "method_name" to entity.methodName,
                        "method_type" to entity.methodType,
                        "requires_manual_confirmation" to (entity.requiresManualConfirmation == 1),
                        "default_account_id" to entity.defaultAccountId,
                        "status" to entity.status
                    ),
                    nowUtc = nowUtc
                )
                FinanceMutationResult.Success(entity.toSummary())
            } else {
                val existing = methodDao.getByIdInBusinessSync(actor.businessId, editId)
                    ?: return@executeMutation FinanceMutationResult.NotFound("payment_method", editId, "Metode pembayaran tidak ditemukan.")
                ledgerDao.updatePaymentMethodSync(
                    access = access,
                    businessId = actor.businessId,
                    paymentMethodId = existing.id,
                    methodName = name,
                    methodType = input.methodType.name,
                    requiresManualConfirmation = if (input.requiresManualConfirmation) 1 else 0,
                    defaultAccountId = defaultAccountId,
                    status = input.status.name,
                    updatedAt = nowUtc
                )
                val reloaded = methodDao.getByIdInBusinessSync(actor.businessId, existing.id)!!
                val auditAction = if (existing.status != reloaded.status) AuditAction.PAYMENT_METHOD_STATUS_CHANGED else AuditAction.PAYMENT_METHOD_UPDATED
                val fields = if (auditAction == AuditAction.PAYMENT_METHOD_STATUS_CHANGED) {
                    mapOf("method_code" to reloaded.methodCode, "previous_status" to existing.status, "new_status" to reloaded.status)
                } else {
                    mapOf("method_code" to reloaded.methodCode, "method_name" to reloaded.methodName, "method_type" to reloaded.methodType, "requires_manual_confirmation" to (reloaded.requiresManualConfirmation == 1), "default_account_id" to reloaded.defaultAccountId)
                }
                exec.writeAuditSync(actor, auditAction, AuditEntityType.PAYMENT_METHOD, reloaded.id, afterFields = fields, nowUtc = nowUtc)
                FinanceMutationResult.Success(reloaded.toSummary())
            }
        }

    override suspend fun listExpenseCategories(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor ->
            val items = expenseDao.listCategoriesByBusinessSync(actor.businessId).map {
                ExpenseCategorySummary(it.id, it.categoryCode, it.categoryName, it.description, it.status)
            }
            FinanceReadResult.Success(items)
        }

    override suspend fun saveExpenseCategory(input: SaveExpenseCategoryInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val code = input.categoryCode.trim().uppercase()
            val name = input.categoryName.trim()
            if (code.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("category_code", "Kode kategori wajib diisi.")
            if (name.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("category_name", "Nama kategori wajib diisi.")
            val editId = input.categoryId?.trim()?.takeIf { it.isNotEmpty() }
            if (editId == null) {
                if (expenseDao.getCategoryByCodeSync(actor.businessId, code) != null) {
                    return@executeMutation FinanceMutationResult.NotEligible("DUPLICATE_CODE", "Kode kategori $code sudah digunakan.")
                }
                val entity = ExpenseCategoryEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    categoryCode = code,
                    categoryName = name,
                    description = input.description?.trim()?.takeIf { it.isNotEmpty() },
                    status = input.status,
                    createdAt = nowUtc
                )
                expenseDao.insertCategorySync(access, entity)
                exec.writeAuditSync(
                    actor = actor,
                    action = AuditAction.EXPENSE_CATEGORY_CREATED,
                    entityType = AuditEntityType.EXPENSE_CATEGORY,
                    entityId = entity.id,
                    afterFields = mapOf("category_code" to entity.categoryCode, "category_name" to entity.categoryName, "status" to entity.status),
                    nowUtc = nowUtc
                )
                FinanceMutationResult.Success(ExpenseCategorySummary(entity.id, entity.categoryCode, entity.categoryName, entity.description, entity.status))
            } else {
                val existing = expenseDao.getCategoryByIdSync(actor.businessId, editId)
                    ?: return@executeMutation FinanceMutationResult.NotFound("expense_category", editId, "Kategori pengeluaran tidak ditemukan.")
                expenseDao.updateCategorySync(access, actor.businessId, existing.id, code, name, input.description?.trim()?.takeIf { it.isNotEmpty() }, input.status)
                val reloaded = expenseDao.getCategoryByIdSync(actor.businessId, existing.id)!!
                val auditAction = if (existing.status != reloaded.status) AuditAction.EXPENSE_CATEGORY_STATUS_CHANGED else AuditAction.EXPENSE_CATEGORY_UPDATED
                val fields = if (auditAction == AuditAction.EXPENSE_CATEGORY_STATUS_CHANGED) {
                    mapOf("category_code" to reloaded.categoryCode, "previous_status" to existing.status, "new_status" to reloaded.status)
                } else {
                    mapOf("category_code" to reloaded.categoryCode, "category_name" to reloaded.categoryName)
                }
                exec.writeAuditSync(actor, auditAction, AuditEntityType.EXPENSE_CATEGORY, reloaded.id, afterFields = fields, nowUtc = nowUtc)
                FinanceMutationResult.Success(ExpenseCategorySummary(reloaded.id, reloaded.categoryCode, reloaded.categoryName, reloaded.description, reloaded.status))
            }
        }

    override suspend fun listExpenses(statusFilter: ExpensePaymentStatus?, requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor ->
            FinanceReadResult.Success(expenseDao.listExpensesByBusinessSync(actor.businessId, statusFilter?.name).map { it.toSummarySync(actor.businessId) })
        }

    override suspend fun createExpense(input: CreateExpenseInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val categoryId = input.categoryId.trim()
            val description = input.description.trim()
            if (categoryId.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("category_id", "Kategori wajib dipilih.")
            if (description.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("description", "Deskripsi pengeluaran wajib diisi.")
            if (input.totalAmount <= 0L) return@executeMutation FinanceMutationResult.ValidationFailure("total_amount", "Nominal pengeluaran harus lebih dari nol.")
            expenseDao.getCategoryByIdSync(actor.businessId, categoryId)
                ?: return@executeMutation FinanceMutationResult.NotFound("expense_category", categoryId, "Kategori pengeluaran tidak ditemukan.")

            val expenseNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.EXPENSE, "EXP", nowUtc)
            val entity = ExpenseEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                expenseNumber = expenseNumber,
                categoryId = categoryId,
                description = description,
                totalAmount = input.totalAmount,
                expenseDate = input.expenseDate ?: nowUtc,
                dueDate = input.dueDate,
                paymentStatus = ExpensePaymentStatus.UNPAID.name,
                createdByUserId = actor.userId,
                createdAt = nowUtc,
                updatedAt = nowUtc
            )
            expenseDao.insertExpenseSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.EXPENSE_CREATED,
                entityType = AuditEntityType.EXPENSE,
                entityId = entity.id,
                afterFields = mapOf("expense_number" to entity.expenseNumber, "category_id" to entity.categoryId, "total_amount" to entity.totalAmount, "payment_status" to entity.paymentStatus),
                nowUtc = nowUtc
            )
            if (input.payImmediately) {
                val accId = input.paymentAccountId?.trim().orEmpty()
                val methId = input.paymentMethodId?.trim().orEmpty()
                val payRes = payExpenseInternalSync(actor, entity.id, accId, methId, input.totalAmount, input.paymentReference, nowUtc)
                if (payRes !is FinanceMutationResult.Success) {
                    throw FinanceMutationAbortException(payRes as FinanceMutationResult<Nothing>)
                }
                return@executeMutation payRes
            }
            FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
        }

    override suspend fun payExpense(input: PayExpenseInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            payExpenseInternalSync(actor, input.expenseId, input.financialAccountId, input.paymentMethodId, input.paidAmount, input.paymentReference, nowUtc)
        }

    private fun payExpenseInternalSync(
        actor: FinanceActor,
        expenseIdRaw: String,
        accountIdRaw: String,
        methodIdRaw: String,
        paidAmount: Long,
        paymentReference: String?,
        nowUtc: Long
    ): FinanceMutationResult<ExpenseSummary> {
        val expenseId = expenseIdRaw.trim()
        val accountId = accountIdRaw.trim()
        val methodId = methodIdRaw.trim()
        if (paidAmount <= 0L) return FinanceMutationResult.ValidationFailure("paid_amount", "Nominal bayar harus lebih dari nol.")
        val expense = expenseDao.getExpenseByIdSync(actor.businessId, expenseId)
            ?: return FinanceMutationResult.NotFound("expense", expenseId, "Pengeluaran tidak ditemukan.")
        val account = accountDao.getByIdInBusinessSync(actor.businessId, accountId)
            ?: return FinanceMutationResult.NotFound("financial_account", accountId, "Akun keuangan tidak ditemukan.")
        methodDao.getByIdInBusinessSync(actor.businessId, methodId)
            ?: return FinanceMutationResult.NotFound("payment_method", methodId, "Metode pembayaran tidak ditemukan.")

        val alreadyPaid = expenseDao.sumConfirmedPaidByExpenseSync(actor.businessId, expense.id)
        if (alreadyPaid + paidAmount > expense.totalAmount) {
            return FinanceMutationResult.ValidationFailure("paid_amount", "Pembayaran melebihi sisa tagihan pengeluaran (sisa: ${expense.totalAmount - alreadyPaid}).")
        }

        // Trigger order: insert D11 PENDING -> D7 (EXPENSE, OUT) -> D8 (OUT) -> D11 CONFIRMED -> update D10 payment_status.
        val allocId = exec.nextId()
        expenseDao.insertAllocationSync(
            access,
            ExpensePaymentAllocationEntity(
                id = allocId,
                businessId = actor.businessId,
                expenseId = expense.id,
                financialAccountId = account.id,
                paymentMethodId = methodId,
                paidAmount = paidAmount,
                paymentReference = paymentReference?.trim()?.takeIf { it.isNotEmpty() },
                paidByUserId = actor.userId,
                paidAt = nowUtc,
                paymentStatus = "PENDING"
            )
        )
        val ftId = exec.nextId()
        ledgerDao.insertFinancialTransactionSync(
            access,
            FinancialTransactionEntity(
                id = ftId,
                businessId = actor.businessId,
                transactionType = "EXPENSE",
                expensePaymentAllocationId = allocId,
                amount = paidAmount,
                direction = "OUT",
                status = "POSTED",
                idempotencyKey = "ft-exp:$allocId",
                createdAt = nowUtc
            )
        )
        val deltaBefore = ledgerDao.computePostedDeltaForAccountSync(actor.businessId, account.id)
        ledgerDao.insertAccountTransactionSync(
            access,
            AccountTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                financialTransactionId = ftId,
                financialAccountId = account.id,
                direction = "OUT",
                amount = paidAmount,
                balanceAfter = account.openingBalance + deltaBefore - paidAmount,
                createdAt = nowUtc
            )
        )
        expenseDao.markAllocationConfirmedSync(access, actor.businessId, allocId)
        val totalConfirmed = expenseDao.sumConfirmedPaidByExpenseSync(actor.businessId, expense.id)
        val newStatus = when {
            totalConfirmed >= expense.totalAmount -> ExpensePaymentStatus.PAID.name
            totalConfirmed > 0L -> ExpensePaymentStatus.PARTIAL.name
            else -> ExpensePaymentStatus.UNPAID.name
        }
        expenseDao.updateExpensePaymentStatusSync(access, actor.businessId, expense.id, newStatus, nowUtc)
        val reloaded = expenseDao.getExpenseByIdSync(actor.businessId, expense.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.EXPENSE_PAYMENT_CONFIRMED,
            entityType = AuditEntityType.EXPENSE_PAYMENT_ALLOCATION,
            entityId = allocId,
            afterFields = mapOf(
                "expense_id" to expense.id,
                "financial_account_id" to account.id,
                "payment_method_id" to methodId,
                "paid_amount" to paidAmount,
                "payment_status" to newStatus,
                "financial_transaction_id" to ftId
            ),
            correlationId = ftId,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    override suspend fun listAccountTransfers(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(transferDao.listByBusinessSync(actor.businessId).map { it.toSummarySync(actor.businessId) })
        }

    override suspend fun createAndCompleteAccountTransfer(input: CreateAccountTransferInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val fromId = input.fromAccountId.trim()
            val toId = input.toAccountId.trim()
            val idemKey = input.idempotencyKey.trim()
            if (fromId.isEmpty() || toId.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("account_id", "Akun asal dan tujuan wajib dipilih.")
            if (fromId == toId) return@executeMutation FinanceMutationResult.ValidationFailure("to_account_id", "Akun tujuan harus berbeda dari akun asal.")
            if (input.transferAmount <= 0L) return@executeMutation FinanceMutationResult.ValidationFailure("transfer_amount", "Nominal transfer harus lebih dari nol.")
            if (input.transferFee < 0L) return@executeMutation FinanceMutationResult.ValidationFailure("transfer_fee", "Biaya transfer tidak boleh negatif.")
            if (idemKey.isEmpty()) return@executeMutation FinanceMutationResult.ValidationFailure("idempotency_key", "Idempotency key wajib diisi.")

            transferDao.getByIdempotencyKeySync(actor.businessId, idemKey)?.let { existing ->
                return@executeMutation FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
            }
            val fromAcc = accountDao.getByIdInBusinessSync(actor.businessId, fromId)
                ?: return@executeMutation FinanceMutationResult.NotFound("financial_account", fromId, "Akun asal tidak ditemukan.")
            val toAcc = accountDao.getByIdInBusinessSync(actor.businessId, toId)
                ?: return@executeMutation FinanceMutationResult.NotFound("financial_account", toId, "Akun tujuan tidak ditemukan.")

            // If transferFee > 0, require fee expense category & payment method so the fee posts cleanly as D10/D11.
            if (input.transferFee > 0L) {
                val catId = input.feeExpenseCategoryId?.trim()?.takeIf { it.isNotEmpty() }
                val methId = input.feePaymentMethodId?.trim()?.takeIf { it.isNotEmpty() }
                if (catId == null || methId == null) {
                    return@executeMutation FinanceMutationResult.ValidationFailure(
                        "fee_expense_category_id",
                        "Kategori pengeluaran & metode pembayaran wajib dipilih jika biaya transfer > 0."
                    )
                }
            }

            // Trigger order: insert D21 PENDING -> D7 (ACCOUNT_TRANSFER, TRANSFER) -> D8 OUT & D8 IN -> D21 COMPLETED.
            val transferNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.ACCOUNT_TRANSFER, "TRF", nowUtc)
            val entity = AccountTransferEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                transferNumber = transferNumber,
                fromAccountId = fromAcc.id,
                toAccountId = toAcc.id,
                transferAmount = input.transferAmount,
                transferFee = input.transferFee,
                transferStatus = AccountTransferStatus.PENDING.name,
                transferReference = input.transferReference?.trim()?.takeIf { it.isNotEmpty() },
                transferReason = input.transferReason?.trim()?.takeIf { it.isNotEmpty() },
                transferredBy = actor.userId,
                completedAt = null,
                idempotencyKey = idemKey,
                createdAt = nowUtc
            )
            transferDao.insertSync(access, entity)
            val ftId = exec.nextId()
            ledgerDao.insertFinancialTransactionSync(
                access,
                FinancialTransactionEntity(
                    id = ftId,
                    businessId = actor.businessId,
                    transactionType = "ACCOUNT_TRANSFER",
                    accountTransferId = entity.id,
                    amount = input.transferAmount,
                    direction = "TRANSFER",
                    status = "POSTED",
                    idempotencyKey = "ft-trf:${entity.id}",
                    createdAt = nowUtc
                )
            )
            val fromDelta = ledgerDao.computePostedDeltaForAccountSync(actor.businessId, fromAcc.id)
            ledgerDao.insertAccountTransactionSync(
                access,
                AccountTransactionEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    financialTransactionId = ftId,
                    financialAccountId = fromAcc.id,
                    direction = "OUT",
                    amount = input.transferAmount,
                    balanceAfter = fromAcc.openingBalance + fromDelta - input.transferAmount,
                    createdAt = nowUtc
                )
            )
            val toDelta = ledgerDao.computePostedDeltaForAccountSync(actor.businessId, toAcc.id)
            ledgerDao.insertAccountTransactionSync(
                access,
                AccountTransactionEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    financialTransactionId = ftId,
                    financialAccountId = toAcc.id,
                    direction = "IN",
                    amount = input.transferAmount,
                    balanceAfter = toAcc.openingBalance + toDelta + input.transferAmount,
                    createdAt = nowUtc
                )
            )
            val updated = transferDao.markCompletedSync(access, actor.businessId, entity.id, nowUtc)
            if (updated != 1) throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal menyelesaikan transfer antar akun."))

            if (input.transferFee > 0L) {
                val feeExpNum = exec.allocateDocNumberSync(actor.businessId, DocumentType.EXPENSE, "EXP", nowUtc)
                val feeExp = ExpenseEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    expenseNumber = feeExpNum,
                    categoryId = input.feeExpenseCategoryId!!.trim(),
                    description = "Biaya transfer ${entity.transferNumber}",
                    totalAmount = input.transferFee,
                    expenseDate = nowUtc,
                    paymentStatus = ExpensePaymentStatus.UNPAID.name,
                    createdByUserId = actor.userId,
                    createdAt = nowUtc,
                    updatedAt = nowUtc
                )
                expenseDao.insertExpenseSync(access, feeExp)
                val feePayRes = payExpenseInternalSync(
                    actor = actor,
                    expenseIdRaw = feeExp.id,
                    accountIdRaw = fromAcc.id,
                    methodIdRaw = input.feePaymentMethodId!!.trim(),
                    paidAmount = input.transferFee,
                    paymentReference = entity.transferNumber,
                    nowUtc = nowUtc
                )
                if (feePayRes !is FinanceMutationResult.Success) {
                    throw FinanceMutationAbortException(feePayRes as FinanceMutationResult<Nothing>)
                }
            }

            val reloaded = transferDao.getByIdSync(actor.businessId, entity.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.ACCOUNT_TRANSFER_COMPLETED,
                entityType = AuditEntityType.ACCOUNT_TRANSFER,
                entityId = reloaded.id,
                afterFields = mapOf(
                    "transfer_number" to reloaded.transferNumber,
                    "from_account_id" to reloaded.fromAccountId,
                    "to_account_id" to reloaded.toAccountId,
                    "transfer_amount" to reloaded.transferAmount,
                    "transfer_fee" to reloaded.transferFee,
                    "transfer_status" to reloaded.transferStatus,
                    "financial_transaction_id" to ftId
                ),
                correlationId = ftId,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }

    override suspend fun listAccountAdjustments(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.AUTHENTICATED_MEMBER) { actor ->
            FinanceReadResult.Success(controlHelper.listAdjustmentsSync(actor.businessId))
        }

    override suspend fun createAccountAdjustment(input: CreateAccountAdjustmentInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.createAdjustmentSync(actor, input, nowUtc)
        }

    override suspend fun postAccountAdjustment(adjustmentId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.postAdjustmentSync(actor, adjustmentId, nowUtc)
        }

    override suspend fun rejectAccountAdjustment(adjustmentId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.rejectAdjustmentSync(actor, adjustmentId, nowUtc)
        }

    override suspend fun listOwnerFunding(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor ->
            FinanceReadResult.Success(controlHelper.listOwnerFundingSync(actor.businessId))
        }

    override suspend fun createOwnerFunding(input: CreateOwnerFundingInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.createOwnerFundingSync(actor, input, nowUtc)
        }

    override suspend fun postOwnerFunding(transactionId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.postOwnerFundingSync(actor, transactionId, nowUtc)
        }

    override suspend fun rejectOwnerFunding(transactionId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.rejectOwnerFundingSync(actor, transactionId, nowUtc)
        }

    override suspend fun listCashCounts(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor ->
            FinanceReadResult.Success(controlHelper.listCashCountsSync(actor.businessId))
        }

    override suspend fun recordCashCount(input: RecordCashCountInput) =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.recordCashCountSync(actor, input, nowUtc)
        }

    override suspend fun approveAndAdjustCashCount(cashCountId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.approveAndAdjustCashCountSync(actor, cashCountId, nowUtc)
        }

    override suspend fun rejectCashCount(cashCountId: String, requestedBusinessId: String?) =
        exec.executeMutation(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            controlHelper.rejectCashCountSync(actor, cashCountId, nowUtc)
        }

    override suspend fun listLedgerEntries(
        typeFilter: String?,
        statusFilter: String?,
        requestedBusinessId: String?,
        limit: Int,
        offset: Int
    ) = exec.executeRead(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor ->
        val entries = ledgerDao.listFinancialTransactionsByBusinessSync(
            businessId = actor.businessId,
            typeFilter = typeFilter?.trim()?.takeIf { it.isNotEmpty() },
            statusFilter = statusFilter?.trim()?.takeIf { it.isNotEmpty() },
            limit = limit.coerceIn(1, 200),
            offset = offset.coerceAtLeast(0)
        ).map { ft ->
            val legs = accountTxDao.listByFinancialTransactionSync(actor.businessId, ft.id).joinToString(" • ") { leg ->
                val accName = accountDao.getByIdInBusinessSync(actor.businessId, leg.financialAccountId)?.accountName ?: leg.financialAccountId
                "$accName (${leg.direction} ${leg.amount})"
            }
            val refId = ft.paymentId ?: ft.expensePaymentAllocationId ?: ft.refundId ?: ft.accountTransferId ?: ft.accountAdjustmentId ?: ft.ownerFundingTransactionId
            LedgerEntrySummary(ft.id, ft.transactionType, ft.direction, ft.amount, ft.status, refId, legs, ft.createdAt)
        }
        FinanceReadResult.Success(entries)
    }

    override suspend fun getReconciliationSummary(requestedBusinessId: String?) =
        exec.executeRead(requestedBusinessId, FinanceAccessPolicy.OWNER_ONLY) { actor ->
            val balances = ledgerDao.listAllAccountsByBusinessSync(actor.businessId).map { it.toBalanceSync() }
            val orphans = ledgerDao.countPostedWithoutAccountLegsSync(actor.businessId)
            val reversedCount = ledgerDao.countReversedTransactionsSync(actor.businessId)
            FinanceReadResult.Success(
                LedgerReconciliationSummary(
                    accountBalances = balances,
                    totalCashAndBankBalance = balances.sumOf { it.currentBalance },
                    postedTransactionsWithoutAccountLegs = orphans,
                    reversedTransactionsCount = reversedCount,
                    isConsistent = orphans == 0
                )
            )
        }

    private fun FinancialAccountEntity.toBalanceSync(): FinancialAccountBalance {
        val delta = ledgerDao.computePostedDeltaForAccountSync(businessId, id)
        return FinancialAccountBalance(
            account = toSummary(),
            openingBalance = openingBalance,
            postedLedgerDelta = delta,
            currentBalance = openingBalance + delta
        )
    }

    private fun ExpenseEntity.toSummarySync(businessId: String): ExpenseSummary {
        val catName = expenseDao.getCategoryByIdSync(businessId, categoryId)?.categoryName.orEmpty()
        val allocs = expenseDao.listAllocationsByExpenseSync(businessId, id).map { alloc ->
            ExpensePaymentSummary(
                id = alloc.id,
                financialAccountId = alloc.financialAccountId,
                financialAccountName = accountDao.getByIdInBusinessSync(businessId, alloc.financialAccountId)?.accountName.orEmpty(),
                paymentMethodId = alloc.paymentMethodId,
                paymentMethodName = methodDao.getByIdInBusinessSync(businessId, alloc.paymentMethodId)?.methodName.orEmpty(),
                paidAmount = alloc.paidAmount,
                paymentReference = alloc.paymentReference,
                paidAt = alloc.paidAt,
                paymentStatus = alloc.paymentStatus
            )
        }
        val paidSum = allocs.filter { it.paymentStatus == "CONFIRMED" }.sumOf { it.paidAmount }
        return ExpenseSummary(
            id = id,
            expenseNumber = expenseNumber,
            categoryId = categoryId,
            categoryName = catName,
            description = description,
            totalAmount = totalAmount,
            paidAmount = paidSum,
            expenseDate = expenseDate,
            dueDate = dueDate,
            paymentStatus = ExpensePaymentStatus.fromStorage(paymentStatus),
            allocations = allocs,
            createdAt = createdAt
        )
    }

    private fun AccountTransferEntity.toSummarySync(businessId: String) = AccountTransferSummary(
        id = id,
        transferNumber = transferNumber,
        fromAccountId = fromAccountId,
        fromAccountName = accountDao.getByIdInBusinessSync(businessId, fromAccountId)?.accountName.orEmpty(),
        toAccountId = toAccountId,
        toAccountName = accountDao.getByIdInBusinessSync(businessId, toAccountId)?.accountName.orEmpty(),
        transferAmount = transferAmount,
        transferFee = transferFee,
        status = AccountTransferStatus.fromStorage(transferStatus),
        transferReference = transferReference,
        transferReason = transferReason,
        completedAt = completedAt,
        createdAt = createdAt
    )
}

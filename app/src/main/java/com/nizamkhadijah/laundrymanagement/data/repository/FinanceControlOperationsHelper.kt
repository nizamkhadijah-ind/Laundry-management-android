package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountAdjustmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CashCountEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OwnerFundingTransactionEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentCategory
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CashCountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CashCountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateOwnerFundingInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceActor
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingType
import com.nizamkhadijah.laundrymanagement.domain.finance.RecordCashCountInput
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType

/**
 * Helper handling D8A `account_adjustments`, D22 `owner_funding_transactions`, and
 * D23 `cash_counts` inside `FinanceManagementRepositoryImpl` transactions.
 */
@OptIn(RepositoryOnlyFinanceDaoWrite::class)
internal class FinanceControlOperationsHelper(
    private val database: AppDatabase,
    private val exec: FinanceExecutionHelper
) {
    private val adjustmentDao = database.accountAdjustmentDao()
    private val ownerFundingDao = database.ownerFundingDao()
    private val cashCountDao = database.cashCountDao()
    private val accountDao = database.financialAccountDao()
    private val ledgerDao = database.financeLedgerDao()
    private val userDao = database.userDao()
    private val access = FinanceDaoWriteGuard.access

    fun listAdjustmentsSync(businessId: String): List<AccountAdjustmentSummary> =
        adjustmentDao.listByBusinessSync(businessId).map { it.toSummarySync(businessId) }

    fun createAdjustmentSync(
        actor: FinanceActor,
        input: CreateAccountAdjustmentInput,
        nowUtc: Long
    ): FinanceMutationResult<AccountAdjustmentSummary> {
        val accountId = input.financialAccountId.trim()
        val reason = input.reason.trim()
        if (accountId.isEmpty()) return FinanceMutationResult.ValidationFailure("financial_account_id", "Akun wajib dipilih.")
        if (input.amount <= 0L) return FinanceMutationResult.ValidationFailure("amount", "Nominal penyesuaian harus lebih dari nol.")
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Alasan penyesuaian wajib diisi.")
        accountDao.getByIdInBusinessSync(actor.businessId, accountId)
            ?: return FinanceMutationResult.NotFound("financial_account", accountId, "Akun keuangan tidak ditemukan.")

        val adjNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.ACCOUNT_ADJUSTMENT, "ADJ", nowUtc)
        val entity = AccountAdjustmentEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            adjustmentNumber = adjNumber,
            financialAccountId = accountId,
            direction = input.direction.name,
            adjustmentCategory = input.category.name,
            amount = input.amount,
            reason = reason,
            evidenceReference = input.evidenceReference?.trim()?.takeIf { it.isNotEmpty() },
            adjustmentStatus = AccountAdjustmentStatus.PENDING.name,
            requestedByUserId = actor.userId,
            createdAt = nowUtc
        )
        adjustmentDao.insertSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.ACCOUNT_ADJUSTMENT_CREATED,
            entityType = AuditEntityType.ACCOUNT_ADJUSTMENT,
            entityId = entity.id,
            afterFields = mapOf(
                "adjustment_number" to entity.adjustmentNumber,
                "financial_account_id" to entity.financialAccountId,
                "direction" to entity.direction,
                "adjustment_category" to entity.adjustmentCategory,
                "amount" to entity.amount,
                "adjustment_status" to entity.adjustmentStatus
            ),
            reason = reason,
            nowUtc = nowUtc
        )
        if (input.postImmediately && actor is FinanceActor.Owner) {
            return postAdjustmentSync(actor, entity.id, nowUtc)
        }
        return FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
    }

    fun postAdjustmentSync(
        actor: FinanceActor,
        adjustmentId: String,
        nowUtc: Long
    ): FinanceMutationResult<AccountAdjustmentSummary> {
        val adj = adjustmentDao.getByIdSync(actor.businessId, adjustmentId.trim())
            ?: return FinanceMutationResult.NotFound("account_adjustment", adjustmentId, "Penyesuaian akun tidak ditemukan.")
        if (adj.adjustmentStatus == AccountAdjustmentStatus.POSTED.name) {
            return FinanceMutationResult.Success(adj.toSummarySync(actor.businessId), replayed = true)
        }
        if (adj.adjustmentStatus != AccountAdjustmentStatus.PENDING.name && adj.adjustmentStatus != AccountAdjustmentStatus.APPROVED.name) {
            return FinanceMutationResult.NotEligible("INVALID_STATUS", "Penyesuaian berstatus ${adj.adjustmentStatus} tidak dapat diposting.")
        }
        val account = accountDao.getByIdInBusinessSync(actor.businessId, adj.financialAccountId)
            ?: return FinanceMutationResult.NotFound("financial_account", adj.financialAccountId, "Akun keuangan tidak ditemukan.")

        val ftId = exec.nextId()
        ledgerDao.insertFinancialTransactionSync(
            access,
            FinancialTransactionEntity(
                id = ftId,
                businessId = actor.businessId,
                transactionType = "ACCOUNT_ADJUSTMENT",
                accountAdjustmentId = adj.id,
                amount = adj.amount,
                direction = adj.direction,
                status = "POSTED",
                idempotencyKey = "ft-adj:${adj.id}",
                createdAt = nowUtc
            )
        )
        val deltaBefore = ledgerDao.computePostedDeltaForAccountSync(actor.businessId, account.id)
        val signed = if (adj.direction == "IN") adj.amount else -adj.amount
        ledgerDao.insertAccountTransactionSync(
            access,
            AccountTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                financialTransactionId = ftId,
                financialAccountId = account.id,
                direction = adj.direction,
                amount = adj.amount,
                balanceAfter = account.openingBalance + deltaBefore + signed,
                createdAt = nowUtc
            )
        )
        val updated = adjustmentDao.markPostedSync(access, actor.businessId, adj.id, actor.userId, nowUtc)
        if (updated != 1) throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal memposting penyesuaian akun."))
        val reloaded = adjustmentDao.getByIdSync(actor.businessId, adj.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.ACCOUNT_ADJUSTMENT_POSTED,
            entityType = AuditEntityType.ACCOUNT_ADJUSTMENT,
            entityId = reloaded.id,
            afterFields = mapOf(
                "adjustment_number" to reloaded.adjustmentNumber,
                "financial_account_id" to reloaded.financialAccountId,
                "direction" to reloaded.direction,
                "adjustment_category" to reloaded.adjustmentCategory,
                "amount" to reloaded.amount,
                "adjustment_status" to reloaded.adjustmentStatus,
                "financial_transaction_id" to ftId
            ),
            correlationId = ftId,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun rejectAdjustmentSync(
        actor: FinanceActor,
        adjustmentId: String,
        nowUtc: Long
    ): FinanceMutationResult<AccountAdjustmentSummary> {
        val adj = adjustmentDao.getByIdSync(actor.businessId, adjustmentId.trim())
            ?: return FinanceMutationResult.NotFound("account_adjustment", adjustmentId, "Penyesuaian akun tidak ditemukan.")
        if (adj.adjustmentStatus == AccountAdjustmentStatus.REJECTED.name) {
            return FinanceMutationResult.Success(adj.toSummarySync(actor.businessId), replayed = true)
        }
        val updated = adjustmentDao.markRejectedSync(access, actor.businessId, adj.id, actor.userId, nowUtc)
        if (updated != 1) return FinanceMutationResult.NotEligible("INVALID_STATUS", "Penyesuaian berstatus ${adj.adjustmentStatus} tidak dapat ditolak.")
        val reloaded = adjustmentDao.getByIdSync(actor.businessId, adj.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.ACCOUNT_ADJUSTMENT_REJECTED,
            entityType = AuditEntityType.ACCOUNT_ADJUSTMENT,
            entityId = reloaded.id,
            afterFields = mapOf(
                "adjustment_number" to reloaded.adjustmentNumber,
                "adjustment_status" to reloaded.adjustmentStatus
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun listOwnerFundingSync(businessId: String): List<OwnerFundingSummary> =
        ownerFundingDao.listByBusinessSync(businessId).map { it.toSummarySync(businessId) }

    fun createOwnerFundingSync(
        actor: FinanceActor,
        input: CreateOwnerFundingInput,
        nowUtc: Long
    ): FinanceMutationResult<OwnerFundingSummary> {
        val ownerId = input.ownerUserId?.trim()?.takeIf { it.isNotEmpty() } ?: actor.userId
        val accountId = input.financialAccountId.trim()
        val description = input.description.trim()
        val idemKey = input.idempotencyKey.trim()
        if (accountId.isEmpty()) return FinanceMutationResult.ValidationFailure("financial_account_id", "Akun keuangan wajib dipilih.")
        if (input.amount <= 0L) return FinanceMutationResult.ValidationFailure("amount", "Nominal harus lebih dari nol.")
        if (description.isEmpty()) return FinanceMutationResult.ValidationFailure("description", "Deskripsi wajib diisi.")
        if (idemKey.isEmpty()) return FinanceMutationResult.ValidationFailure("idempotency_key", "Idempotency key wajib diisi.")

        ownerFundingDao.getByIdempotencyKeySync(actor.businessId, idemKey)?.let { existing ->
            return FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
        }
        val ownerUser = userDao.getUserByIdSync(ownerId)
            ?: return FinanceMutationResult.NotFound("user", ownerId, "Akun Owner tidak ditemukan.")
        if (ownerUser.businessId != actor.businessId || ownerUser.role != UserRole.OWNER.name || ownerUser.status != UserStatus.ACTIVE.name) {
            return FinanceMutationResult.NotEligible("OWNER_USER_INVALID", "Pemilik dana harus merupakan Owner aktif bisnis ini.")
        }
        accountDao.getByIdInBusinessSync(actor.businessId, accountId)
            ?: return FinanceMutationResult.NotFound("financial_account", accountId, "Akun keuangan tidak ditemukan.")

        val capError = checkOwnerFundingCapSync(actor.businessId, ownerId, input.type, input.amount)
        if (capError != null) return capError

        val txNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.OWNER_FUNDING, "OWN", nowUtc)
        val entity = OwnerFundingTransactionEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            transactionNumber = txNumber,
            ownerUserId = ownerId,
            financialAccountId = accountId,
            ownerTransactionType = input.type.name,
            amount = input.amount,
            transactionDate = nowUtc,
            description = description,
            evidenceReference = input.evidenceReference?.trim()?.takeIf { it.isNotEmpty() },
            transactionStatus = OwnerFundingStatus.PENDING.name,
            requestedByUserId = actor.userId,
            idempotencyKey = idemKey,
            createdAt = nowUtc
        )
        ownerFundingDao.insertSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.OWNER_FUNDING_CREATED,
            entityType = AuditEntityType.OWNER_FUNDING_TRANSACTION,
            entityId = entity.id,
            afterFields = mapOf(
                "transaction_number" to entity.transactionNumber,
                "owner_user_id" to entity.ownerUserId,
                "financial_account_id" to entity.financialAccountId,
                "owner_transaction_type" to entity.ownerTransactionType,
                "amount" to entity.amount,
                "transaction_status" to entity.transactionStatus
            ),
            nowUtc = nowUtc
        )
        if (input.postImmediately && actor is FinanceActor.Owner) {
            return postOwnerFundingSync(actor, entity.id, nowUtc)
        }
        return FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
    }

    fun postOwnerFundingSync(
        actor: FinanceActor,
        transactionId: String,
        nowUtc: Long
    ): FinanceMutationResult<OwnerFundingSummary> {
        val tx = ownerFundingDao.getByIdSync(actor.businessId, transactionId.trim())
            ?: return FinanceMutationResult.NotFound("owner_funding_transaction", transactionId, "Transaksi modal/owner tidak ditemukan.")
        if (tx.transactionStatus == OwnerFundingStatus.POSTED.name) {
            return FinanceMutationResult.Success(tx.toSummarySync(actor.businessId), replayed = true)
        }
        if (tx.transactionStatus != OwnerFundingStatus.PENDING.name && tx.transactionStatus != OwnerFundingStatus.APPROVED.name) {
            return FinanceMutationResult.NotEligible("INVALID_STATUS", "Transaksi berstatus ${tx.transactionStatus} tidak dapat diposting.")
        }
        val type = OwnerFundingType.fromStorage(tx.ownerTransactionType)
        val capError = checkOwnerFundingCapSync(actor.businessId, tx.ownerUserId, type, tx.amount)
        if (capError != null) return capError

        val account = accountDao.getByIdInBusinessSync(actor.businessId, tx.financialAccountId)
            ?: return FinanceMutationResult.NotFound("financial_account", tx.financialAccountId, "Akun keuangan tidak ditemukan.")
        val direction = if (type.isInflow) "IN" else "OUT"
        val ftId = exec.nextId()
        ledgerDao.insertFinancialTransactionSync(
            access,
            FinancialTransactionEntity(
                id = ftId,
                businessId = actor.businessId,
                transactionType = "OWNER_FUNDING",
                ownerFundingTransactionId = tx.id,
                amount = tx.amount,
                direction = direction,
                status = "POSTED",
                idempotencyKey = "ft-own:${tx.id}",
                createdAt = nowUtc
            )
        )
        val deltaBefore = ledgerDao.computePostedDeltaForAccountSync(actor.businessId, account.id)
        val signed = if (direction == "IN") tx.amount else -tx.amount
        ledgerDao.insertAccountTransactionSync(
            access,
            AccountTransactionEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                financialTransactionId = ftId,
                financialAccountId = account.id,
                direction = direction,
                amount = tx.amount,
                balanceAfter = account.openingBalance + deltaBefore + signed,
                createdAt = nowUtc
            )
        )
        val updated = ownerFundingDao.markPostedSync(access, actor.businessId, tx.id, actor.userId, nowUtc)
        if (updated != 1) throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal memposting transaksi owner."))
        val reloaded = ownerFundingDao.getByIdSync(actor.businessId, tx.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.OWNER_FUNDING_POSTED,
            entityType = AuditEntityType.OWNER_FUNDING_TRANSACTION,
            entityId = reloaded.id,
            afterFields = mapOf(
                "transaction_number" to reloaded.transactionNumber,
                "owner_user_id" to reloaded.ownerUserId,
                "financial_account_id" to reloaded.financialAccountId,
                "owner_transaction_type" to reloaded.ownerTransactionType,
                "amount" to reloaded.amount,
                "transaction_status" to reloaded.transactionStatus,
                "financial_transaction_id" to ftId
            ),
            correlationId = ftId,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun rejectOwnerFundingSync(
        actor: FinanceActor,
        transactionId: String,
        nowUtc: Long
    ): FinanceMutationResult<OwnerFundingSummary> {
        val tx = ownerFundingDao.getByIdSync(actor.businessId, transactionId.trim())
            ?: return FinanceMutationResult.NotFound("owner_funding_transaction", transactionId, "Transaksi modal/owner tidak ditemukan.")
        if (tx.transactionStatus == OwnerFundingStatus.REJECTED.name) {
            return FinanceMutationResult.Success(tx.toSummarySync(actor.businessId), replayed = true)
        }
        val updated = ownerFundingDao.markRejectedSync(access, actor.businessId, tx.id, actor.userId, nowUtc)
        if (updated != 1) return FinanceMutationResult.NotEligible("INVALID_STATUS", "Transaksi berstatus ${tx.transactionStatus} tidak dapat ditolak.")
        val reloaded = ownerFundingDao.getByIdSync(actor.businessId, tx.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.OWNER_FUNDING_REJECTED,
            entityType = AuditEntityType.OWNER_FUNDING_TRANSACTION,
            entityId = reloaded.id,
            afterFields = mapOf(
                "transaction_number" to reloaded.transactionNumber,
                "transaction_status" to reloaded.transactionStatus
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun listCashCountsSync(businessId: String): List<CashCountSummary> =
        cashCountDao.listByBusinessSync(businessId).map { it.toSummarySync(businessId) }

    fun recordCashCountSync(
        actor: FinanceActor,
        input: RecordCashCountInput,
        nowUtc: Long
    ): FinanceMutationResult<CashCountSummary> {
        val accountId = input.financialAccountId.trim()
        val reason = input.reason.trim()
        if (accountId.isEmpty()) return FinanceMutationResult.ValidationFailure("financial_account_id", "Akun kas kecil wajib dipilih.")
        if (input.physicalAmount < 0L) return FinanceMutationResult.ValidationFailure("physical_amount", "Nominal fisik tidak boleh negatif.")
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Catatan hitung kas wajib diisi.")
        val account = accountDao.getByIdInBusinessSync(actor.businessId, accountId)
            ?: return FinanceMutationResult.NotFound("financial_account", accountId, "Akun kas kecil tidak ditemukan.")
        if (account.accountType != FinancialAccountType.PETTY_CASH.name) {
            return FinanceMutationResult.NotEligible("NOT_PETTY_CASH", "Opname kas (D23) hanya berlaku untuk akun bertipe PETTY_CASH.")
        }
        val ledgerSnapshot = account.openingBalance + ledgerDao.computePostedDeltaForAccountSync(actor.businessId, account.id)
        val variance = input.physicalAmount - ledgerSnapshot
        val status = if (variance == 0L) CashCountStatus.RECORDED.name else CashCountStatus.PENDING_APPROVAL.name
        val countNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.CASH_COUNT, "CSH", nowUtc)
        val entity = CashCountEntity(
            id = exec.nextId(),
            businessId = actor.businessId,
            cashCountNumber = countNumber,
            financialAccountId = account.id,
            ledgerBalanceSnapshot = ledgerSnapshot,
            physicalAmount = input.physicalAmount,
            varianceAmount = variance,
            countedByUserId = actor.userId,
            countedAt = nowUtc,
            reason = reason,
            evidenceReference = input.evidenceReference?.trim()?.takeIf { it.isNotEmpty() },
            countStatus = status,
            createdAt = nowUtc
        )
        cashCountDao.insertSync(access, entity)
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CASH_COUNT_RECORDED,
            entityType = AuditEntityType.CASH_COUNT,
            entityId = entity.id,
            afterFields = mapOf(
                "cash_count_number" to entity.cashCountNumber,
                "financial_account_id" to entity.financialAccountId,
                "ledger_balance_snapshot" to entity.ledgerBalanceSnapshot,
                "physical_amount" to entity.physicalAmount,
                "variance_amount" to entity.varianceAmount,
                "count_status" to entity.countStatus
            ),
            reason = reason,
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
    }

    fun approveAndAdjustCashCountSync(
        actor: FinanceActor,
        cashCountId: String,
        nowUtc: Long
    ): FinanceMutationResult<CashCountSummary> {
        val count = cashCountDao.getByIdSync(actor.businessId, cashCountId.trim())
            ?: return FinanceMutationResult.NotFound("cash_count", cashCountId, "Catatan opname kas tidak ditemukan.")
        if (count.countStatus == CashCountStatus.ADJUSTED.name) {
            return FinanceMutationResult.Success(count.toSummarySync(actor.businessId), replayed = true)
        }
        if (count.countStatus != CashCountStatus.PENDING_APPROVAL.name || count.varianceAmount == 0L) {
            return FinanceMutationResult.NotEligible("INVALID_STATUS", "Hanya opname kas berselisih PENDING_APPROVAL yang dapat disesuaikan.")
        }
        val adjDir = if (count.varianceAmount > 0L) CustomerBalanceTxDirection.IN else CustomerBalanceTxDirection.OUT
        val absVariance = kotlin.math.abs(count.varianceAmount)
        val adjRes = createAdjustmentSync(
            actor = actor,
            input = CreateAccountAdjustmentInput(
                businessId = actor.businessId,
                financialAccountId = count.financialAccountId,
                direction = adjDir,
                category = AccountAdjustmentCategory.CASH_VARIANCE,
                amount = absVariance,
                reason = "Penyesuaian selisih opname kas ${count.cashCountNumber}",
                evidenceReference = count.evidenceReference,
                postImmediately = true
            ),
            nowUtc = nowUtc
        )
        if (adjRes !is FinanceMutationResult.Success) {
            throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal membuat penyesuaian CASH_VARIANCE."))
        }
        val updated = cashCountDao.markAdjustedSync(access, actor.businessId, count.id, actor.userId, nowUtc, adjRes.data.id)
        if (updated != 1) throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal menandai opname kas sebagai ADJUSTED."))
        val reloaded = cashCountDao.getByIdSync(actor.businessId, count.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CASH_COUNT_ADJUSTED,
            entityType = AuditEntityType.CASH_COUNT,
            entityId = reloaded.id,
            afterFields = mapOf(
                "cash_count_number" to reloaded.cashCountNumber,
                "financial_account_id" to reloaded.financialAccountId,
                "variance_amount" to reloaded.varianceAmount,
                "account_adjustment_id" to adjRes.data.id,
                "count_status" to reloaded.countStatus
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    fun rejectCashCountSync(
        actor: FinanceActor,
        cashCountId: String,
        nowUtc: Long
    ): FinanceMutationResult<CashCountSummary> {
        val count = cashCountDao.getByIdSync(actor.businessId, cashCountId.trim())
            ?: return FinanceMutationResult.NotFound("cash_count", cashCountId, "Catatan opname kas tidak ditemukan.")
        if (count.countStatus == CashCountStatus.REJECTED.name) {
            return FinanceMutationResult.Success(count.toSummarySync(actor.businessId), replayed = true)
        }
        val updated = cashCountDao.markRejectedSync(access, actor.businessId, count.id, actor.userId, nowUtc)
        if (updated != 1) return FinanceMutationResult.NotEligible("INVALID_STATUS", "Hanya opname PENDING_APPROVAL yang dapat ditolak.")
        val reloaded = cashCountDao.getByIdSync(actor.businessId, count.id)!!
        exec.writeAuditSync(
            actor = actor,
            action = AuditAction.CASH_COUNT_REJECTED,
            entityType = AuditEntityType.CASH_COUNT,
            entityId = reloaded.id,
            afterFields = mapOf(
                "cash_count_number" to reloaded.cashCountNumber,
                "variance_amount" to reloaded.varianceAmount,
                "count_status" to reloaded.countStatus
            ),
            nowUtc = nowUtc
        )
        return FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
    }

    private fun checkOwnerFundingCapSync(
        businessId: String,
        ownerUserId: String,
        type: OwnerFundingType,
        amount: Long
    ): FinanceMutationResult.NotEligible? {
        if (type == OwnerFundingType.CAPITAL_RETURN) {
            val net = ownerFundingDao.sumPostedByOwnerAndTypeSync(businessId, ownerUserId, "CAPITAL_CONTRIBUTION") -
                ownerFundingDao.sumPostedByOwnerAndTypeSync(businessId, ownerUserId, "CAPITAL_RETURN")
            if (amount > net) {
                return FinanceMutationResult.NotEligible("CAPITAL_RETURN_EXCEEDS_NET", "Pengembalian modal ($amount) melebihi saldo modal disetor bersih ($net).")
            }
        } else if (type == OwnerFundingType.OWNER_LOAN_REPAYMENT) {
            val net = ownerFundingDao.sumPostedByOwnerAndTypeSync(businessId, ownerUserId, "OWNER_LOAN_RECEIVED") -
                ownerFundingDao.sumPostedByOwnerAndTypeSync(businessId, ownerUserId, "OWNER_LOAN_REPAYMENT")
            if (amount > net) {
                return FinanceMutationResult.NotEligible("LOAN_REPAYMENT_EXCEEDS_NET", "Pelunasan pinjaman owner ($amount) melebihi sisa pinjaman ($net).")
            }
        }
        return null
    }

    private fun AccountAdjustmentEntity.toSummarySync(businessId: String) = AccountAdjustmentSummary(
        id = id,
        adjustmentNumber = adjustmentNumber,
        financialAccountId = financialAccountId,
        financialAccountName = accountDao.getByIdInBusinessSync(businessId, financialAccountId)?.accountName.orEmpty(),
        direction = CustomerBalanceTxDirection.fromStorage(direction),
        category = AccountAdjustmentCategory.fromStorage(adjustmentCategory),
        amount = amount,
        reason = reason,
        evidenceReference = evidenceReference,
        status = AccountAdjustmentStatus.fromStorage(adjustmentStatus),
        requestedByUserId = requestedByUserId,
        approvedByUserId = approvedByUserId,
        approvedAt = approvedAt,
        createdAt = createdAt
    )

    private fun OwnerFundingTransactionEntity.toSummarySync(businessId: String) = OwnerFundingSummary(
        id = id,
        transactionNumber = transactionNumber,
        ownerUserId = ownerUserId,
        ownerName = userDao.getUserByIdSync(ownerUserId)?.displayName.orEmpty(),
        financialAccountId = financialAccountId,
        financialAccountName = accountDao.getByIdInBusinessSync(businessId, financialAccountId)?.accountName.orEmpty(),
        type = OwnerFundingType.fromStorage(ownerTransactionType),
        amount = amount,
        transactionDate = transactionDate,
        description = description,
        evidenceReference = evidenceReference,
        status = OwnerFundingStatus.fromStorage(transactionStatus),
        approvedByUserId = approvedByUserId,
        approvedAt = approvedAt,
        createdAt = createdAt
    )

    private fun CashCountEntity.toSummarySync(businessId: String) = CashCountSummary(
        id = id,
        cashCountNumber = cashCountNumber,
        financialAccountId = financialAccountId,
        financialAccountName = accountDao.getByIdInBusinessSync(businessId, financialAccountId)?.accountName.orEmpty(),
        ledgerBalanceSnapshot = ledgerBalanceSnapshot,
        physicalAmount = physicalAmount,
        varianceAmount = varianceAmount,
        countedByUserId = countedByUserId,
        countedAt = countedAt,
        reason = reason,
        evidenceReference = evidenceReference,
        status = CashCountStatus.fromStorage(countStatus),
        accountAdjustmentId = accountAdjustmentId,
        approvedByUserId = approvedByUserId,
        approvedAt = approvedAt,
        createdAt = createdAt
    )
}

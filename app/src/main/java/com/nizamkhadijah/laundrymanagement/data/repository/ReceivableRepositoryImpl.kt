package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableWriteOffEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateReceivableInput
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableOverview
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableWriteOffSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.WriteOffReceivableInput
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Room-backed D13 `receivables` & D14 `receivable_write_offs` repository enforcing:
 * - DEC-082 credit limit semantics: `null` = UNLIMITED, `0L` = NO_FACILITY, `>0L` = CUSTOM_LIMIT.
 * - D14 insert BEFORE reducing D13 `outstanding_amount` / status.
 * - D14 write-off strictly requires ACTIVE `OWNER`.
 */
@OptIn(RepositoryOnlyFinanceDaoWrite::class)
class ReceivableRepositoryImpl(
    private val database: AppDatabase,
    sessionStore: ProcessAuthSessionStore,
    documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    databaseOperationCoordinator: DatabaseOperationCoordinator,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : ReceivableRepository {

    private val receivableDao = database.receivableDao()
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

    override suspend fun getReceivableOverview(
        statusFilter: ReceivableStatus?,
        customerId: String?,
        requestedBusinessId: String?,
        limit: Int,
        offset: Int
    ): FinanceReadResult<ReceivableOverview> = exec.executeRead(
        requestedBusinessId = requestedBusinessId,
        policy = FinanceAccessPolicy.AUTHENTICATED_MEMBER
    ) { actor ->
        val now = exec.nowUtc()
        val entities = receivableDao.listByBusinessSync(
            businessId = actor.businessId,
            statusFilter = statusFilter?.name,
            customerId = customerId?.trim()?.takeIf { it.isNotEmpty() },
            limit = limit.coerceIn(1, 200),
            offset = offset.coerceAtLeast(0)
        )
        val items = entities.map { it.toSummarySync(actor.businessId) }
        val totalOpen = receivableDao.sumOpenOutstandingByBusinessSync(actor.businessId)
        val openCount = items.count { it.status == ReceivableStatus.OPEN || it.status == ReceivableStatus.PARTIAL }
        val overdueCount = items.count {
            (it.status == ReceivableStatus.OPEN || it.status == ReceivableStatus.PARTIAL) &&
                it.dueDate != null && it.dueDate < now
        }
        FinanceReadResult.Success(
            ReceivableOverview(
                totalOpenOutstanding = totalOpen,
                openCount = openCount,
                overdueCount = overdueCount,
                items = items
            )
        )
    }

    override suspend fun createReceivable(input: CreateReceivableInput): FinanceMutationResult<ReceivableSummary> {
        val customerId = input.customerId.trim()
        val orderId = input.orderId?.trim()?.takeIf { it.isNotEmpty() }
        if (customerId.isEmpty()) return FinanceMutationResult.ValidationFailure("customer_id", "Pelanggan wajib dipilih.")
        if (input.originalAmount <= 0L) return FinanceMutationResult.ValidationFailure("original_amount", "Nominal piutang harus lebih dari nol.")

        return exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val customer = customerDao.getByIdSync(actor.businessId, customerId)
                ?: return@executeMutation FinanceMutationResult.NotFound("customer", customerId, "Pelanggan tidak ditemukan.")
            if (orderId != null) {
                val order = orderDao.getByIdInBusinessSync(actor.businessId, orderId)
                    ?: return@executeMutation FinanceMutationResult.NotFound("order", orderId, "Pesanan tidak ditemukan.")
                if (order.customerId != customerId) {
                    return@executeMutation FinanceMutationResult.ValidationFailure("order_id", "Pesanan tidak dimiliki oleh pelanggan yang dipilih.")
                }
                if (receivableDao.getLatestByOrderSync(actor.businessId, orderId) != null) {
                    return@executeMutation FinanceMutationResult.NotEligible(
                        "RECEIVABLE_ALREADY_EXISTS",
                        "Pesanan ini sudah memiliki catatan piutang."
                    )
                }
            }

            // DEC-082 credit limit check: null = UNLIMITED, 0L = NO_FACILITY, > 0L = CUSTOM_LIMIT.
            val currentOpen = receivableDao.sumOpenOutstandingByCustomerSync(actor.businessId, customerId)
            val limit = customer.creditLimitAmount
            if (limit != null) {
                if (limit == 0L) {
                    return@executeMutation FinanceMutationResult.NotEligible(
                        "CREDIT_FACILITY_DISABLED",
                        "Pelanggan tidak memiliki fasilitas piutang (batas kredit Rp 0)."
                    )
                }
                if (currentOpen + input.originalAmount > limit) {
                    return@executeMutation FinanceMutationResult.NotEligible(
                        "CREDIT_LIMIT_EXCEEDED",
                        "Total piutang baru (${currentOpen + input.originalAmount}) melebihi batas kredit pelanggan ($limit)."
                    )
                }
            }

            val recNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.RECEIVABLE, "RCV", nowUtc)
            val entity = ReceivableEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                customerId = customerId,
                orderId = orderId,
                receivableNumber = recNumber,
                originalAmount = input.originalAmount,
                outstandingAmount = input.originalAmount,
                dueDate = input.dueDate,
                status = ReceivableStatus.OPEN.name,
                createdAt = nowUtc,
                updatedAt = nowUtc
            )
            receivableDao.insertReceivableSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.RECEIVABLE_CREATED,
                entityType = AuditEntityType.RECEIVABLE,
                entityId = entity.id,
                afterFields = mapOf(
                    "receivable_number" to entity.receivableNumber,
                    "customer_id" to entity.customerId,
                    "order_id" to entity.orderId,
                    "original_amount" to entity.originalAmount,
                    "outstanding_amount" to entity.outstandingAmount,
                    "due_date" to entity.dueDate,
                    "status" to entity.status
                ),
                reason = input.reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
        }
    }

    override suspend fun writeOffReceivable(input: WriteOffReceivableInput): FinanceMutationResult<ReceivableSummary> {
        val recId = input.receivableId.trim()
        val reason = input.reason.trim()
        if (recId.isEmpty()) return FinanceMutationResult.ValidationFailure("receivable_id", "ID piutang wajib diisi.")
        if (input.amount <= 0L) return FinanceMutationResult.ValidationFailure("amount", "Nominal penghapusan harus lebih dari nol.")
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Alasan penghapusan piutang wajib diisi.")

        return exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val rec = receivableDao.getByIdInBusinessSync(actor.businessId, recId)
                ?: return@executeMutation FinanceMutationResult.NotFound("receivable", recId, "Piutang tidak ditemukan.")
            if (rec.status == ReceivableStatus.PAID.name || rec.status == ReceivableStatus.WRITTEN_OFF.name) {
                return@executeMutation FinanceMutationResult.NotEligible(
                    "RECEIVABLE_CLOSED",
                    "Piutang berstatus ${rec.status} tidak dapat dihapuskan."
                )
            }
            if (input.amount > rec.outstandingAmount) {
                return@executeMutation FinanceMutationResult.ValidationFailure(
                    "amount",
                    "Nominal penghapusan (${input.amount}) melebihi sisa piutang (${rec.outstandingAmount})."
                )
            }
            val writtenOffSoFar = receivableDao.sumWriteOffsByReceivableSync(actor.businessId, rec.id)
            if (writtenOffSoFar + input.amount > rec.outstandingAmount) {
                return@executeMutation FinanceMutationResult.ValidationFailure(
                    "amount",
                    "Akumulasi penghapusan melebihi sisa piutang yang tersedia."
                )
            }

            // Trigger order: insert D14 BEFORE reducing D13 outstanding_amount / status.
            val writeOff = ReceivableWriteOffEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                receivableId = rec.id,
                amount = input.amount,
                reason = reason,
                approvedByUserId = actor.userId,
                createdAt = nowUtc
            )
            receivableDao.insertWriteOffSync(access, writeOff)

            val newOutstanding = (rec.outstandingAmount - input.amount).coerceAtLeast(0L)
            val newStatus = if (newOutstanding == 0L) ReceivableStatus.WRITTEN_OFF.name else ReceivableStatus.PARTIAL.name
            val updatedRows = receivableDao.updateReceivableStateSync(
                access = access,
                businessId = actor.businessId,
                receivableId = rec.id,
                outstandingAmount = newOutstanding,
                dueDate = rec.dueDate,
                status = newStatus,
                updatedAt = nowUtc
            )
            if (updatedRows != 1) {
                throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal memperbarui saldo piutang."))
            }
            val reloaded = receivableDao.getByIdInBusinessSync(actor.businessId, rec.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.RECEIVABLE_WRITTEN_OFF,
                entityType = AuditEntityType.RECEIVABLE_WRITE_OFF,
                entityId = writeOff.id,
                afterFields = mapOf(
                    "receivable_id" to rec.id,
                    "receivable_number" to rec.receivableNumber,
                    "write_off_amount" to input.amount,
                    "new_outstanding_amount" to newOutstanding,
                    "status" to newStatus
                ),
                reason = reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }
    }

    override suspend fun syncOrderReceivable(
        orderId: String,
        requestedBusinessId: String?
    ): FinanceMutationResult<ReceivableSummary?> = exec.executeMutation(
        requestedBusinessId = requestedBusinessId,
        policy = FinanceAccessPolicy.AUTHENTICATED_MEMBER
    ) { actor, nowUtc, _ ->
        val trimmedOrderId = orderId.trim()
        val updated = syncOrderReceivableInternalSync(database, actor.businessId, trimmedOrderId, nowUtc)
        FinanceMutationResult.Success(updated?.toSummarySync(actor.businessId))
    }

    private fun ReceivableEntity.toSummarySync(businessId: String): ReceivableSummary {
        val customer = customerDao.getByIdSync(businessId, customerId)
        val orderNumber = orderId?.let { orderDao.getByIdInBusinessSync(businessId, it)?.orderNumber }
        val writeOffs = receivableDao.listWriteOffsByReceivableSync(businessId, id).map {
            ReceivableWriteOffSummary(
                id = it.id,
                receivableId = it.receivableId,
                amount = it.amount,
                reason = it.reason,
                approvedByUserId = it.approvedByUserId,
                createdAt = it.createdAt
            )
        }
        return ReceivableSummary(
            id = id,
            businessId = businessId,
            customerId = customerId,
            customerName = customer?.name.orEmpty(),
            orderId = orderId,
            orderNumber = orderNumber,
            receivableNumber = receivableNumber,
            originalAmount = originalAmount,
            outstandingAmount = outstandingAmount,
            writtenOffTotal = writeOffs.sumOf { it.amount },
            dueDate = dueDate,
            status = ReceivableStatus.fromStorage(status),
            customerCreditLimitAmount = customer?.creditLimitAmount,
            writeOffs = writeOffs,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        @OptIn(RepositoryOnlyFinanceDaoWrite::class)
        internal fun syncOrderReceivableInternalSync(
            database: AppDatabase,
            businessId: String,
            orderId: String,
            nowUtc: Long
        ): ReceivableEntity? {
            val receivableDao = database.receivableDao()
            val rec = receivableDao.getLatestByOrderSync(businessId, orderId) ?: return null
            if (rec.status == ReceivableStatus.WRITTEN_OFF.name) return rec
            val order = database.orderDao().getByIdInBusinessSync(businessId, orderId) ?: return rec
            val d4NetPaid = database.paymentOrderAllocationDao().computeNetPaidForOrderSync(businessId, orderId)
            val depositPaid = database.customerDepositDao().sumOrderPaymentsSync(businessId, orderId)
            val creditPaid = database.customerCreditDao().sumOrderPaymentsSync(businessId, orderId)
            val writtenOff = receivableDao.sumWriteOffsByReceivableSync(businessId, rec.id)
            val totalPaid = (d4NetPaid + depositPaid + creditPaid).coerceAtLeast(0L)
            val newOutstanding = (order.grandTotal - totalPaid - writtenOff).coerceAtLeast(0L).coerceAtMost(rec.originalAmount)
            val newStatus = when {
                newOutstanding == 0L && writtenOff >= rec.originalAmount -> ReceivableStatus.WRITTEN_OFF.name
                newOutstanding == 0L -> ReceivableStatus.PAID.name
                newOutstanding < rec.originalAmount -> ReceivableStatus.PARTIAL.name
                else -> ReceivableStatus.OPEN.name
            }
            if (newOutstanding != rec.outstandingAmount || newStatus != rec.status) {
                receivableDao.updateReceivableStateSync(
                    access = FinanceDaoWriteGuard.access,
                    businessId = businessId,
                    receivableId = rec.id,
                    outstandingAmount = newOutstanding,
                    dueDate = rec.dueDate,
                    status = newStatus,
                    updatedAt = maxOf(rec.updatedAt, nowUtc)
                )
            }
            return receivableDao.getByIdInBusinessSync(businessId, rec.id)
        }
    }
}

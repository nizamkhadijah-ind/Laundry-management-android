package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCOrderStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckFindingEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.AcceptQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingResolutionStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckListResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckRecordResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QualityControlRepository
import com.nizamkhadijah.laundrymanagement.domain.production.RecordQualityCheckRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ResolveQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(RepositoryOnlyDomainCDaoWrite::class, RepositoryOnlyDomainCOrderStatusWrite::class)
class QualityControlRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val payloadHasher: DomainCCanonicalPayloadHasher = DomainCCanonicalPayloadHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : QualityControlRepository {

    private val qcDao = database.qualityCheckDao()
    private val findingDao = database.qualityCheckFindingDao()
    private val orderDao = database.orderDao()
    private val writeMutex = Mutex()

    override suspend fun recordQualityCheck(request: RecordQualityCheckRequest): QualityCheckRecordResult {
        val orderId = request.orderId.trim()
        val orderItemId = request.orderItemId.trim()
        val idempotencyKey = request.idempotencyKey.trim()
        if (orderId.isEmpty()) {
            return QualityCheckRecordResult.ValidationFailure("order_id", "ID pesanan wajib diisi.")
        }
        if (orderItemId.isEmpty()) {
            return QualityCheckRecordResult.ValidationFailure("order_item_id", "ID item pesanan wajib diisi.")
        }
        if (idempotencyKey.isEmpty()) {
            return QualityCheckRecordResult.ValidationFailure("idempotency_key", "Idempotency key QC wajib diisi.")
        }
        if (request.checkStatus == QualityCheckStatus.PASS && request.findings.isNotEmpty()) {
            return QualityCheckRecordResult.ValidationFailure(
                "findings",
                "Hasil QC PASS tidak boleh memiliki temuan ketidaksesuaian."
            )
        }
        request.findings.forEachIndexed { idx, finding ->
            if (finding.findingCode.trim().isEmpty()) {
                return QualityCheckRecordResult.ValidationFailure(
                    "findings[$idx].finding_code",
                    "Kode temuan QC wajib diisi."
                )
            }
            if (finding.description.trim().isEmpty()) {
                return QualityCheckRecordResult.ValidationFailure(
                    "findings[$idx].description",
                    "Deskripsi temuan QC wajib diisi."
                )
            }
        }
        val notes = request.notes?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return QualityCheckRecordResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return QualityCheckRecordResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext QualityCheckRecordResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum QC disimpan."
                    )
                }

                val verifiedBusinessId = try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QC_RECORD)
                                        )
                                        when (auth) {
                                            is DomainCActorAuthResult.Denied ->
                                                QcPreCheckResult.Denied(auth.reason, auth.message)
                                            is DomainCActorAuthResult.Authorized ->
                                                QcPreCheckResult.Authorized(auth.business.id)
                                        }
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> QcPreCheckResult.Denied(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum QC disimpan."
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    return@withContext QualityCheckRecordResult.DatabaseError("Gagal menyimpan hasil quality check.", e)
                } catch (e: Exception) {
                    return@withContext QualityCheckRecordResult.DatabaseError("Terjadi kesalahan saat mencatat quality check.", e)
                }.let { outcome ->
                    when (outcome) {
                        is QcPreCheckResult.Authorized -> outcome.businessId
                        is QcPreCheckResult.Denied ->
                            return@withContext QualityCheckRecordResult.AuthorizationFailure(outcome.reason, outcome.message)
                    }
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext QualityCheckRecordResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum QC disimpan."
                    )
                }

                val payloadHash = try {
                    payloadHasher.hashQualityCheckPayload(
                        businessId = verifiedBusinessId,
                        orderId = orderId,
                        orderItemId = orderItemId,
                        checkStatus = request.checkStatus,
                        notes = notes,
                        findings = request.findings
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext QualityCheckRecordResult.DatabaseError("Terjadi kesalahan saat mencatat quality check.", e)
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext QualityCheckRecordResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum QC disimpan."
                    )
                }

                try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        writeMutex.withLock {
                            coroutineContext.ensureActive()
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock QualityCheckRecordResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(reason),
                                    message = "Sesi berakhir atau digantikan sebelum QC disimpan."
                                )
                            }
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QC_RECORD)
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable QualityCheckRecordResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val businessId = authorized.business.id
                                            if (businessId != verifiedBusinessId) {
                                                return@Callable QualityCheckRecordResult.AuthorizationFailure(
                                                    reason = ProductionAuthFailureReason.INVALID_SESSION,
                                                    message = "Konteks usaha berubah sebelum QC disimpan."
                                                )
                                            }

                                            val existing = qcDao.getByIdempotencyKeySync(businessId, idempotencyKey)
                                            if (existing != null) {
                                                return@Callable if (existing.payloadHash == payloadHash) {
                                                    val findings = findingDao.listByQualityCheckSync(businessId, existing.id)
                                                    QualityCheckRecordResult.IdempotentReplay(existing.toDomain(findings))
                                                } else {
                                                    QualityCheckRecordResult.IdempotencyConflict(
                                                        existingQualityCheckId = existing.id,
                                                        message = "Idempotency key QC sudah digunakan untuk payload berbeda."
                                                    )
                                                }
                                            }

                                            val order = orderDao.getByIdInBusinessSync(businessId, orderId)
                                                ?: return@Callable QualityCheckRecordResult.ValidationFailure(
                                                    "order_id",
                                                    "Pesanan tidak ditemukan pada usaha ini."
                                                )
                                            val currentOrderStatus = OrderStatus.fromStorage(order.orderStatus)
                                            if (currentOrderStatus == OrderStatus.CANCELLED ||
                                                currentOrderStatus == OrderStatus.HANDED_OVER
                                            ) {
                                                return@Callable QualityCheckRecordResult.StateConflict(
                                                    "Tidak dapat mencatat QC pada pesanan berstatus ${currentOrderStatus.name}."
                                                )
                                            }

                                            val item = orderDao.getItemByIdSync(businessId, orderItemId)
                                            if (item == null || item.orderId != order.id) {
                                                return@Callable QualityCheckRecordResult.ValidationFailure(
                                                    "order_item_id",
                                                    "Item pesanan tidak ditemukan atau tidak cocok dengan pesanan."
                                                )
                                            }

                                            val now = utcTimeProvider()
                                            val nextAttempt = (qcDao.getMaxAttemptNumberSync(businessId, item.id) ?: 0L) + 1L
                                            val qcEntity = QualityCheckEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                orderId = order.id,
                                                orderItemId = item.id,
                                                idempotencyKey = idempotencyKey,
                                                payloadHash = payloadHash,
                                                attemptNumber = nextAttempt,
                                                checkStatus = request.checkStatus.name,
                                                checkedByUserId = authorized.actor.id,
                                                checkedAt = now,
                                                notes = notes,
                                                createdAt = now
                                            )
                                            qcDao.insertSync(QualityControlWriteAccess, qcEntity)

                                            val findingEntities = request.findings.map { f ->
                                                QualityCheckFindingEntity(
                                                    id = uuidGenerator(),
                                                    businessId = businessId,
                                                    qualityCheckId = qcEntity.id,
                                                    findingCode = f.findingCode.trim(),
                                                    findingType = f.findingType.name,
                                                    description = f.description.trim(),
                                                    severity = f.severity.name,
                                                    resolutionStatus = QcFindingResolutionStatus.OPEN.name,
                                                    resolutionNotes = null,
                                                    resolvedByUserId = null,
                                                    resolvedAt = null,
                                                    createdAt = now
                                                )
                                            }
                                            if (findingEntities.isNotEmpty()) {
                                                findingDao.insertAllSync(QualityControlWriteAccess, findingEntities)
                                            }

                                            if (request.checkStatus == QualityCheckStatus.FAIL &&
                                                currentOrderStatus == OrderStatus.READY_FOR_HANDOVER
                                            ) {
                                                orderDao.updateOrderStatusAndCompletionSync(
                                                    access = QualityControlOrderStatusAccess,
                                                    businessId = businessId,
                                                    orderId = order.id,
                                                    orderStatus = OrderStatus.IN_PROGRESS.name,
                                                    actualCompletedAt = null,
                                                    handedOverAt = order.handedOverAt,
                                                    updatedAt = maxOf(now, order.updatedAt)
                                                )
                                            }

                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = businessId,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.QC_RECORDED,
                                                entityType = AuditEntityType.QUALITY_CHECK,
                                                entityId = qcEntity.id,
                                                afterFields = mapOf(
                                                    "order_id" to order.id,
                                                    "order_item_id" to item.id,
                                                    "attempt_number" to qcEntity.attemptNumber,
                                                    "check_status" to qcEntity.checkStatus,
                                                    "finding_count" to findingEntities.size,
                                                    "idempotency_key" to qcEntity.idempotencyKey,
                                                    "payload_hash" to qcEntity.payloadHash
                                                ),
                                                deviceId = authorized.deviceId,
                                                correlationId = idempotencyKey,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )

                                            QualityCheckRecordResult.Recorded(qcEntity.toDomain(findingEntities))
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> QualityCheckRecordResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi berakhir atau digantikan sebelum QC disimpan."
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    QualityCheckRecordResult.DatabaseError("Gagal menyimpan hasil quality check.", e)
                } catch (e: Exception) {
                    QualityCheckRecordResult.DatabaseError("Terjadi kesalahan saat mencatat quality check.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun listQualityChecksForOrder(orderId: String): QualityCheckListResult {
        val trimmedOrderId = orderId.trim()
        return listQualityChecks { businessId ->
            if (trimmedOrderId.isEmpty()) emptyList() else qcDao.listByOrderSync(businessId, trimmedOrderId)
        }
    }

    override suspend fun listQualityChecksForOrderItem(orderItemId: String): QualityCheckListResult {
        val trimmedItemId = orderItemId.trim()
        return listQualityChecks { businessId ->
            if (trimmedItemId.isEmpty()) emptyList() else qcDao.listByOrderItemSync(businessId, trimmedItemId)
        }
    }

    override suspend fun resolveFinding(request: ResolveQcFindingRequest): QcFindingMutationResult {
        val findingId = request.findingId.trim()
        val notes = request.resolutionNotes.trim()
        if (findingId.isEmpty()) return QcFindingMutationResult.NotFound
        if (notes.isEmpty()) {
            return QcFindingMutationResult.ValidationFailure(
                "resolution_notes",
                "Catatan penyelesaian temuan QC wajib diisi."
            )
        }
        return transitionFinding(
            findingId = findingId,
            targetStatus = QcFindingResolutionStatus.RESOLVED,
            notes = notes,
            requireActiveOwner = false,
            permissions = setOf(PermissionCode.PRODUCTION_QC_RECORD, PermissionCode.PRODUCTION_QC_ACCEPT_FINDING),
            auditAction = AuditAction.QC_FINDING_RESOLVED
        )
    }

    override suspend fun acceptFinding(request: AcceptQcFindingRequest): QcFindingMutationResult {
        val findingId = request.findingId.trim()
        val notes = request.acceptanceNotes.trim()
        if (findingId.isEmpty()) return QcFindingMutationResult.NotFound
        if (notes.isEmpty()) {
            return QcFindingMutationResult.ValidationFailure(
                "acceptance_notes",
                "Alasan penerimaan risiko temuan QC oleh Owner wajib diisi."
            )
        }
        return transitionFinding(
            findingId = findingId,
            targetStatus = QcFindingResolutionStatus.ACCEPTED,
            notes = notes,
            requireActiveOwner = true,
            permissions = setOf(PermissionCode.PRODUCTION_QC_ACCEPT_FINDING),
            auditAction = AuditAction.QC_FINDING_ACCEPTED
        )
    }

    override suspend fun confirmPackingReady(orderId: String): PackingConfirmationResult {
        val trimmedOrderId = orderId.trim()
        if (trimmedOrderId.isEmpty()) {
            return PackingConfirmationResult.GateRejected(
                blockers = emptyList(),
                message = "ID pesanan wajib diisi."
            )
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return PackingConfirmationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return PackingConfirmationResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        writeMutex.withLock {
                            coroutineContext.ensureActive()
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_PACKING_CONFIRM)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable PackingConfirmationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val businessId = authorized.business.id

                                        val order = orderDao.getByIdInBusinessSync(businessId, trimmedOrderId)
                                            ?: return@Callable PackingConfirmationResult.GateRejected(
                                                blockers = emptyList(),
                                                message = "Pesanan tidak ditemukan pada usaha ini."
                                            )
                                        val items = orderDao.listItemsByOrderSync(businessId, order.id)
                                        val blockers = DomainCRepositorySupport.evaluatePackingReadinessGateInActiveTx(
                                            database = database,
                                            businessId = businessId,
                                            order = order,
                                            items = items,
                                            allowPartiallyHandedOverOrderStatus = false
                                        )
                                        if (blockers.isNotEmpty()) {
                                            return@Callable PackingConfirmationResult.GateRejected(
                                                blockers = blockers,
                                                message = blockers.joinToString(separator = " ") { it.detail }
                                            )
                                        }

                                        val now = utcTimeProvider()
                                        val prevStatus = OrderStatus.fromStorage(order.orderStatus)
                                        val completedAt = order.actualCompletedAt ?: now
                                        orderDao.updateOrderStatusAndCompletionSync(
                                            access = QualityControlOrderStatusAccess,
                                            businessId = businessId,
                                            orderId = order.id,
                                            orderStatus = OrderStatus.READY_FOR_HANDOVER.name,
                                            actualCompletedAt = completedAt,
                                            handedOverAt = order.handedOverAt,
                                            updatedAt = maxOf(now, order.updatedAt)
                                        )

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = AuditAction.PRODUCTION_PACKING_CONFIRMED,
                                            entityType = AuditEntityType.ORDER,
                                            entityId = order.id,
                                            afterFields = mapOf(
                                                "order_id" to order.id,
                                                "previous_order_status" to prevStatus.name,
                                                "new_order_status" to OrderStatus.READY_FOR_HANDOVER.name,
                                                "item_count" to items.size
                                            ),
                                            deviceId = authorized.deviceId,
                                            createdAtUtcMillis = now,
                                            uuidGenerator = uuidGenerator
                                        )

                                        PackingConfirmationResult.Confirmed(
                                            orderId = order.id,
                                            previousOrderStatus = prevStatus,
                                            newOrderStatus = OrderStatus.READY_FOR_HANDOVER,
                                            confirmedAtUtcMillis = completedAt
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> PackingConfirmationResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum konfirmasi siap ambil."
                            )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    PackingConfirmationResult.DatabaseError("Gagal mengonfirmasi kesiapan packing pesanan.", e)
                } catch (e: Exception) {
                    PackingConfirmationResult.DatabaseError("Terjadi kesalahan saat konfirmasi kesiapan packing.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun listQualityChecks(
        loader: (String) -> List<QualityCheckEntity>
    ): QualityCheckListResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return QualityCheckListResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return QualityCheckListResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QUEUE_VIEW)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable QualityCheckListResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val checks = loader(businessId).map { qc ->
                                            val findings = findingDao.listByQualityCheckSync(businessId, qc.id)
                                            qc.toDomain(findings)
                                        }
                                        QualityCheckListResult.Success(checks)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> QualityCheckListResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    QualityCheckListResult.DatabaseError("Gagal memuat riwayat quality check.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun transitionFinding(
        findingId: String,
        targetStatus: QcFindingResolutionStatus,
        notes: String,
        requireActiveOwner: Boolean,
        permissions: Set<PermissionCode>,
        auditAction: String
    ): QcFindingMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return QcFindingMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return QcFindingMutationResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        writeMutex.withLock {
                            coroutineContext.ensureActive()
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = permissions,
                                            requireActiveOwner = requireActiveOwner
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable QcFindingMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val businessId = authorized.business.id

                                        val existing = findingDao.getByIdSync(businessId, findingId)
                                            ?: return@Callable QcFindingMutationResult.NotFound
                                        val currentStatus = QcFindingResolutionStatus.fromStorage(existing.resolutionStatus)
                                        if (currentStatus != QcFindingResolutionStatus.OPEN) {
                                            return@Callable QcFindingMutationResult.StateConflict(
                                                "Temuan QC sudah berstatus ${currentStatus.name} dan tidak dapat diubah."
                                            )
                                        }

                                        val resolvedAt = maxOf(utcTimeProvider(), existing.createdAt)
                                        findingDao.updateResolutionSync(
                                            access = QualityControlWriteAccess,
                                            businessId = businessId,
                                            findingId = existing.id,
                                            resolutionStatus = targetStatus.name,
                                            resolutionNotes = notes,
                                            resolvedByUserId = authorized.actor.id,
                                            resolvedAt = resolvedAt
                                        )

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = auditAction,
                                            entityType = AuditEntityType.QUALITY_CHECK_FINDING,
                                            entityId = existing.id,
                                            afterFields = mapOf(
                                                "quality_check_id" to existing.qualityCheckId,
                                                "finding_code" to existing.findingCode,
                                                "previous_status" to currentStatus.name,
                                                "new_status" to targetStatus.name,
                                                "resolution_notes" to notes
                                            ),
                                            reason = notes,
                                            deviceId = authorized.deviceId,
                                            createdAtUtcMillis = resolvedAt,
                                            uuidGenerator = uuidGenerator
                                        )

                                        val updated = findingDao.getByIdSync(businessId, existing.id)!!
                                        QcFindingMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> QcFindingMutationResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum menyimpan keputusan temuan QC."
                            )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    QcFindingMutationResult.DatabaseError("Gagal memperbarui temuan QC.", e)
                } catch (e: Exception) {
                    QcFindingMutationResult.DatabaseError("Terjadi kesalahan saat memperbarui temuan QC.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    private sealed interface QcPreCheckResult {
        data class Authorized(val businessId: String) : QcPreCheckResult
        data class Denied(
            val reason: ProductionAuthFailureReason,
            val message: String
        ) : QcPreCheckResult
    }

    private fun mapInvalidationReason(reason: SessionInvalidationReason): ProductionAuthFailureReason =
        when (reason) {
            SessionInvalidationReason.CLEARED -> ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
            SessionInvalidationReason.REPLACED -> ProductionAuthFailureReason.INVALID_SESSION
        }
}

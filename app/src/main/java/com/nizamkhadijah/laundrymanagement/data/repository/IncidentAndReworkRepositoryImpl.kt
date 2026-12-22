package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCOrderStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEventEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReworkJobEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ChangeReworkStatusRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CreateReworkJobRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentAndReworkRepository
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentEventType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentListResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentModel
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ReportIncidentRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkListResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkStatus
import com.nizamkhadijah.laundrymanagement.domain.production.TransitionIncidentRequest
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
class IncidentAndReworkRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val payloadHasher: DomainCCanonicalPayloadHasher = DomainCCanonicalPayloadHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : IncidentAndReworkRepository {

    private val incidentDao = database.incidentDao()
    private val incidentEventDao = database.incidentEventDao()
    private val reworkDao = database.reworkJobDao()
    private val qcDao = database.qualityCheckDao()
    private val orderDao = database.orderDao()
    private val userDao = database.userDao()
    private val writeMutex = Mutex()

    override suspend fun reportIncident(request: ReportIncidentRequest): IncidentCreateResult {
        val orderId = request.orderId.trim()
        val orderItemId = request.orderItemId?.trim()?.takeIf { it.isNotEmpty() }
        val idempotencyKey = request.idempotencyKey.trim()
        val description = request.description.trim()
        val assignedToUserId = request.assignedToUserId?.trim()?.takeIf { it.isNotEmpty() }

        if (orderId.isEmpty()) {
            return IncidentCreateResult.ValidationFailure("order_id", "ID pesanan wajib diisi.")
        }
        if (idempotencyKey.isEmpty()) {
            return IncidentCreateResult.ValidationFailure("idempotency_key", "Idempotency key insiden wajib diisi.")
        }
        if (description.isEmpty()) {
            return IncidentCreateResult.ValidationFailure("description", "Deskripsi insiden wajib diisi.")
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return IncidentCreateResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return IncidentCreateResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext IncidentCreateResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum laporan insiden disimpan."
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
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_INCIDENT_REPORT)
                                        )
                                        when (auth) {
                                            is DomainCActorAuthResult.Denied ->
                                                ProductionPreCheckResult.Denied(auth.reason, auth.message)
                                            is DomainCActorAuthResult.Authorized ->
                                                ProductionPreCheckResult.Authorized(auth.business.id)
                                        }
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> ProductionPreCheckResult.Denied(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum laporan insiden disimpan."
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    return@withContext IncidentCreateResult.DatabaseError("Gagal menyimpan laporan insiden.", e)
                } catch (e: Exception) {
                    return@withContext IncidentCreateResult.DatabaseError("Terjadi kesalahan saat melaporkan insiden.", e)
                }.let { outcome ->
                    when (outcome) {
                        is ProductionPreCheckResult.Authorized -> outcome.businessId
                        is ProductionPreCheckResult.Denied ->
                            return@withContext IncidentCreateResult.AuthorizationFailure(outcome.reason, outcome.message)
                    }
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext IncidentCreateResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum laporan insiden disimpan."
                    )
                }

                val payloadHash = try {
                    payloadHasher.hashIncidentPayload(
                        businessId = verifiedBusinessId,
                        orderId = orderId,
                        orderItemId = orderItemId,
                        incidentType = request.incidentType,
                        severity = request.severity,
                        description = description,
                        assignedToUserId = assignedToUserId
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext IncidentCreateResult.DatabaseError("Terjadi kesalahan saat melaporkan insiden.", e)
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext IncidentCreateResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum laporan insiden disimpan."
                    )
                }

                try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        writeMutex.withLock {
                            coroutineContext.ensureActive()
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock IncidentCreateResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(reason),
                                    message = "Sesi berakhir atau digantikan sebelum laporan insiden disimpan."
                                )
                            }
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_INCIDENT_REPORT)
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable IncidentCreateResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val businessId = authorized.business.id
                                            if (businessId != verifiedBusinessId) {
                                                return@Callable IncidentCreateResult.AuthorizationFailure(
                                                    reason = ProductionAuthFailureReason.INVALID_SESSION,
                                                    message = "Konteks usaha berubah sebelum laporan insiden disimpan."
                                                )
                                            }

                                            val existing = incidentDao.getByIdempotencyKeySync(businessId, idempotencyKey)
                                            if (existing != null) {
                                                return@Callable if (existing.payloadHash == payloadHash) {
                                                    IncidentCreateResult.IdempotentReplay(loadIncidentModelSync(businessId, existing))
                                                } else {
                                                    IncidentCreateResult.IdempotencyConflict(
                                                        existingIncidentId = existing.id,
                                                        message = "Idempotency key insiden sudah digunakan untuk payload berbeda."
                                                    )
                                                }
                                            }

                                            val order = orderDao.getByIdInBusinessSync(businessId, orderId)
                                                ?: return@Callable IncidentCreateResult.ValidationFailure(
                                                    "order_id",
                                                    "Pesanan tidak ditemukan pada usaha ini."
                                                )
                                            if (orderItemId != null) {
                                                val item = orderDao.getOrderItemByIdSync(businessId, orderItemId)
                                                if (item == null || item.orderId != order.id) {
                                                    return@Callable IncidentCreateResult.ValidationFailure(
                                                        "order_item_id",
                                                        "Item pesanan tidak ditemukan atau tidak cocok dengan pesanan."
                                                    )
                                                }
                                            }
                                            if (assignedToUserId != null) {
                                                val assignee = userDao.getUserByIdSync(assignedToUserId)
                                                if (assignee == null ||
                                                    assignee.businessId != businessId ||
                                                    assignee.status != UserStatus.ACTIVE.name
                                                ) {
                                                    return@Callable IncidentCreateResult.ValidationFailure(
                                                        "assigned_to_user_id",
                                                        "Penanggung jawab insiden harus staf ACTIVE pada usaha ini."
                                                    )
                                                }
                                            }

                                            val now = utcTimeProvider()
                                            val incidentNumber = DomainCRepositorySupport.allocateSequentialPrefixCode(
                                                existingCodes = incidentDao.listIncidentNumbersByBusinessSync(businessId),
                                                prefix = INCIDENT_NUMBER_PREFIX
                                            )
                                            val incidentEntity = IncidentEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                orderId = order.id,
                                                orderItemId = orderItemId,
                                                incidentNumber = incidentNumber,
                                                idempotencyKey = idempotencyKey,
                                                payloadHash = payloadHash,
                                                incidentType = request.incidentType.name,
                                                severity = request.severity.name,
                                                status = IncidentStatus.OPEN.name,
                                                description = description,
                                                resolutionSummary = null,
                                                reportedByUserId = authorized.actor.id,
                                                assignedToUserId = assignedToUserId,
                                                resolvedByUserId = null,
                                                resolvedAt = null,
                                                createdAt = now,
                                                updatedAt = now
                                            )
                                            incidentDao.insertSync(IncidentAndReworkWriteAccess, incidentEntity)

                                            val reportedEvent = IncidentEventEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                incidentId = incidentEntity.id,
                                                eventType = IncidentEventType.REPORTED.name,
                                                previousStatus = null,
                                                newStatus = IncidentStatus.OPEN.name,
                                                decisionType = null,
                                                performedByUserId = authorized.actor.id,
                                                description = description,
                                                createdAt = now
                                            )
                                            incidentEventDao.insertSync(IncidentAndReworkWriteAccess, reportedEvent)

                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = businessId,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.INCIDENT_REPORTED,
                                                entityType = AuditEntityType.INCIDENT,
                                                entityId = incidentEntity.id,
                                                afterFields = mapOf(
                                                    "incident_number" to incidentEntity.incidentNumber,
                                                    "order_id" to incidentEntity.orderId,
                                                    "order_item_id" to incidentEntity.orderItemId,
                                                    "incident_type" to incidentEntity.incidentType,
                                                    "severity" to incidentEntity.severity,
                                                    "status" to incidentEntity.status,
                                                    "idempotency_key" to incidentEntity.idempotencyKey,
                                                    "payload_hash" to incidentEntity.payloadHash
                                                ),
                                                deviceId = authorized.deviceId,
                                                correlationId = idempotencyKey,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )

                                            IncidentCreateResult.Created(incidentEntity.toDomain(listOf(reportedEvent)))
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> IncidentCreateResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi berakhir atau digantikan sebelum laporan insiden disimpan."
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    IncidentCreateResult.DatabaseError("Gagal menyimpan laporan insiden.", e)
                } catch (e: Exception) {
                    IncidentCreateResult.DatabaseError("Terjadi kesalahan saat melaporkan insiden.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getIncident(incidentId: String): IncidentMutationResult {
        val trimmedId = incidentId.trim()
        if (trimmedId.isEmpty()) return IncidentMutationResult.NotFound
        val lease = sessionStore.acquireMutationLease()
            ?: return IncidentMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return IncidentMutationResult.AuthorizationFailure(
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
                                            return@Callable IncidentMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val entity = incidentDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable IncidentMutationResult.NotFound
                                        IncidentMutationResult.Success(loadIncidentModelSync(businessId, entity))
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> IncidentMutationResult.AuthorizationFailure(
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
                    IncidentMutationResult.DatabaseError("Gagal memuat detail insiden.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun listIncidentsForOrder(orderId: String): IncidentListResult {
        val trimmedOrderId = orderId.trim()
        return listIncidents { businessId ->
            if (trimmedOrderId.isEmpty()) emptyList() else incidentDao.listByOrderSync(businessId, trimmedOrderId)
        }
    }

    override suspend fun listBlockingIncidents(limit: Int, offset: Int): IncidentListResult {
        val safeLimit = limit.coerceIn(1, 200)
        val safeOffset = offset.coerceAtLeast(0)
        return listIncidents { businessId ->
            val openRows = incidentDao.listByBusinessSync(
                businessId = businessId,
                statusFilter = IncidentStatus.OPEN.name,
                limit = safeLimit,
                offset = safeOffset
            )
            val investigatingRows = incidentDao.listByBusinessSync(
                businessId = businessId,
                statusFilter = IncidentStatus.INVESTIGATING.name,
                limit = safeLimit,
                offset = safeOffset
            )
            (openRows + investigatingRows)
                .sortedWith(compareByDescending<IncidentEntity> { it.createdAt }.thenBy { it.id })
                .take(safeLimit)
        }
    }

    override suspend fun transitionIncident(request: TransitionIncidentRequest): IncidentMutationResult {
        val incidentId = request.incidentId.trim()
        if (incidentId.isEmpty()) return IncidentMutationResult.NotFound
        val cleanSummary = request.resolutionSummary?.trim()?.takeIf { it.isNotEmpty() }
        val cleanNotes = request.notes?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAssignedTo = request.assignedToUserId?.trim()?.takeIf { it.isNotEmpty() }

        if ((request.newStatus == IncidentStatus.RESOLVED || request.newStatus == IncidentStatus.CLOSED) &&
            cleanSummary == null
        ) {
            return IncidentMutationResult.ValidationFailure(
                "resolution_summary",
                "Ringkasan penyelesaian insiden wajib diisi saat menyelesaikan atau menutup insiden."
            )
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return IncidentMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return IncidentMutationResult.AuthorizationFailure(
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
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_INCIDENT_MANAGE)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable IncidentMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val businessId = authorized.business.id

                                        val existing = incidentDao.getByIdSync(businessId, incidentId)
                                            ?: return@Callable IncidentMutationResult.NotFound

                                        val resolvedAssigneeId = cleanAssignedTo ?: existing.assignedToUserId
                                        if (cleanAssignedTo != null) {
                                            val assignee = userDao.getUserByIdSync(cleanAssignedTo)
                                            if (assignee == null ||
                                                assignee.businessId != businessId ||
                                                assignee.status != UserStatus.ACTIVE.name
                                            ) {
                                                return@Callable IncidentMutationResult.ValidationFailure(
                                                    "assigned_to_user_id",
                                                    "Staf penanggung jawab insiden harus berstatus ACTIVE pada usaha ini."
                                                )
                                            }
                                        }

                                        val currentStatus = IncidentStatus.fromStorage(existing.status)
                                        val isReopening = (currentStatus == IncidentStatus.RESOLVED ||
                                            currentStatus == IncidentStatus.CLOSED) &&
                                            (request.newStatus == IncidentStatus.OPEN ||
                                                request.newStatus == IncidentStatus.INVESTIGATING)

                                        val now = maxOf(utcTimeProvider(), existing.createdAt)
                                        val targetEventType = request.eventType ?: when {
                                            isReopening -> IncidentEventType.REOPENED
                                            request.decisionType != null -> IncidentEventType.DECISION
                                            request.newStatus == IncidentStatus.INVESTIGATING -> IncidentEventType.INVESTIGATED
                                            request.newStatus == IncidentStatus.RESOLVED -> IncidentEventType.RESOLVED
                                            request.newStatus == IncidentStatus.CLOSED -> IncidentEventType.CLOSED
                                            cleanAssignedTo != null && cleanAssignedTo != existing.assignedToUserId ->
                                                IncidentEventType.ASSIGNED
                                            else -> IncidentEventType.INVESTIGATED
                                        }

                                        val (finalSummary, finalResolvedBy, finalResolvedAt) = when (request.newStatus) {
                                            IncidentStatus.OPEN, IncidentStatus.INVESTIGATING ->
                                                Triple(null, null, null)
                                            IncidentStatus.RESOLVED, IncidentStatus.CLOSED ->
                                                Triple(cleanSummary, authorized.actor.id, now)
                                        }

                                        incidentDao.updateIncidentSync(
                                            access = IncidentAndReworkWriteAccess,
                                            businessId = businessId,
                                            incidentId = existing.id,
                                            incidentType = existing.incidentType,
                                            severity = existing.severity,
                                            description = existing.description,
                                            assignedToUserId = resolvedAssigneeId,
                                            status = request.newStatus.name,
                                            resolutionSummary = finalSummary,
                                            resolvedByUserId = finalResolvedBy,
                                            resolvedAt = finalResolvedAt,
                                            updatedAt = now
                                        )

                                        val eventEntity = IncidentEventEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            incidentId = existing.id,
                                            eventType = targetEventType.name,
                                            previousStatus = currentStatus.name,
                                            newStatus = request.newStatus.name,
                                            decisionType = request.decisionType?.name,
                                            performedByUserId = authorized.actor.id,
                                            description = cleanNotes ?: finalSummary,
                                            createdAt = now
                                        )
                                        incidentEventDao.insertSync(IncidentAndReworkWriteAccess, eventEntity)

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = AuditAction.INCIDENT_STATUS_CHANGED,
                                            entityType = AuditEntityType.INCIDENT,
                                            entityId = existing.id,
                                            afterFields = mapOf(
                                                "incident_number" to existing.incidentNumber,
                                                "event_type" to targetEventType.name,
                                                "previous_status" to currentStatus.name,
                                                "new_status" to request.newStatus.name,
                                                "assigned_to_user_id" to resolvedAssigneeId,
                                                "resolution_summary" to finalSummary
                                            ),
                                            reason = cleanNotes ?: finalSummary,
                                            deviceId = authorized.deviceId,
                                            createdAtUtcMillis = now,
                                            uuidGenerator = uuidGenerator
                                        )

                                        val updated = incidentDao.getByIdSync(businessId, existing.id)!!
                                        IncidentMutationResult.Success(loadIncidentModelSync(businessId, updated))
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> IncidentMutationResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum perubahan insiden disimpan."
                            )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    IncidentMutationResult.DatabaseError("Gagal memperbarui status insiden.", e)
                } catch (e: Exception) {
                    IncidentMutationResult.DatabaseError("Terjadi kesalahan saat mengubah status insiden.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun createReworkJob(request: CreateReworkJobRequest): ReworkCreateResult {
        val orderId = request.orderId.trim()
        val orderItemId = request.orderItemId.trim()
        val incidentId = request.incidentId?.trim()?.takeIf { it.isNotEmpty() }
        val sourceQcId = request.sourceQualityCheckId?.trim()?.takeIf { it.isNotEmpty() }
        val idempotencyKey = request.idempotencyKey.trim()
        val description = request.description.trim()
        val assignedToUserId = request.assignedToUserId?.trim()?.takeIf { it.isNotEmpty() }

        if (orderId.isEmpty()) {
            return ReworkCreateResult.ValidationFailure("order_id", "ID pesanan wajib diisi.")
        }
        if (orderItemId.isEmpty()) {
            return ReworkCreateResult.ValidationFailure("order_item_id", "ID item pesanan wajib diisi.")
        }
        if (idempotencyKey.isEmpty()) {
            return ReworkCreateResult.ValidationFailure("idempotency_key", "Idempotency key pengerjaan ulang wajib diisi.")
        }
        if (description.isEmpty()) {
            return ReworkCreateResult.ValidationFailure("description", "Deskripsi pengerjaan ulang wajib diisi.")
        }
        // DOC-037 strict XOR: either incident_id OR source_quality_check_id, never both, never neither.
        if ((incidentId == null) == (sourceQcId == null)) {
            return ReworkCreateResult.ValidationFailure(
                field = "source",
                message = "Pengerjaan ulang wajib berasal dari tepat satu sumber: insiden ATAU quality check (tidak boleh keduanya atau kosong)."
            )
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return ReworkCreateResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return ReworkCreateResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext ReworkCreateResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum pengerjaan ulang disimpan."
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
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_REWORK_MANAGE)
                                        )
                                        when (auth) {
                                            is DomainCActorAuthResult.Denied ->
                                                ProductionPreCheckResult.Denied(auth.reason, auth.message)
                                            is DomainCActorAuthResult.Authorized ->
                                                ProductionPreCheckResult.Authorized(auth.business.id)
                                        }
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> ProductionPreCheckResult.Denied(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum pengerjaan ulang disimpan."
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    return@withContext ReworkCreateResult.DatabaseError("Gagal membuat pengerjaan ulang.", e)
                } catch (e: Exception) {
                    return@withContext ReworkCreateResult.DatabaseError("Terjadi kesalahan saat membuat pengerjaan ulang.", e)
                }.let { outcome ->
                    when (outcome) {
                        is ProductionPreCheckResult.Authorized -> outcome.businessId
                        is ProductionPreCheckResult.Denied ->
                            return@withContext ReworkCreateResult.AuthorizationFailure(outcome.reason, outcome.message)
                    }
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext ReworkCreateResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum pengerjaan ulang disimpan."
                    )
                }

                val payloadHash = try {
                    payloadHasher.hashReworkPayload(
                        businessId = verifiedBusinessId,
                        orderId = orderId,
                        orderItemId = orderItemId,
                        incidentId = incidentId,
                        sourceQualityCheckId = sourceQcId,
                        reworkType = request.reworkType,
                        description = description,
                        assignedToUserId = assignedToUserId
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext ReworkCreateResult.DatabaseError("Terjadi kesalahan saat membuat pengerjaan ulang.", e)
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext ReworkCreateResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum pengerjaan ulang disimpan."
                    )
                }

                try {
                    databaseOperationCoordinator.withDatabaseOperation {
                        writeMutex.withLock {
                            coroutineContext.ensureActive()
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock ReworkCreateResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(reason),
                                    message = "Sesi berakhir atau digantikan sebelum pengerjaan ulang disimpan."
                                )
                            }
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_REWORK_MANAGE)
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable ReworkCreateResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val businessId = authorized.business.id
                                            if (businessId != verifiedBusinessId) {
                                                return@Callable ReworkCreateResult.AuthorizationFailure(
                                                    reason = ProductionAuthFailureReason.INVALID_SESSION,
                                                    message = "Konteks usaha berubah sebelum pengerjaan ulang disimpan."
                                                )
                                            }

                                            val existing = reworkDao.getByIdempotencyKeySync(businessId, idempotencyKey)
                                            if (existing != null) {
                                                return@Callable if (existing.payloadHash == payloadHash) {
                                                    ReworkCreateResult.IdempotentReplay(existing.toDomain())
                                                } else {
                                                    ReworkCreateResult.IdempotencyConflict(
                                                        existingReworkJobId = existing.id,
                                                        message = "Idempotency key pengerjaan ulang sudah digunakan untuk payload berbeda."
                                                    )
                                                }
                                            }

                                            val order = orderDao.getByIdInBusinessSync(businessId, orderId)
                                                ?: return@Callable ReworkCreateResult.ValidationFailure(
                                                    "order_id",
                                                    "Pesanan tidak ditemukan pada usaha ini."
                                                )
                                            val currentOrderStatus = OrderStatus.fromStorage(order.orderStatus)
                                            if (currentOrderStatus == OrderStatus.CANCELLED ||
                                                currentOrderStatus == OrderStatus.HANDED_OVER
                                            ) {
                                                return@Callable ReworkCreateResult.StateConflict(
                                                    "Tidak dapat membuat pengerjaan ulang untuk pesanan berstatus ${currentOrderStatus.name}."
                                                )
                                            }

                                            val item = orderDao.getOrderItemByIdSync(businessId, orderItemId)
                                            if (item == null || item.orderId != order.id) {
                                                return@Callable ReworkCreateResult.ValidationFailure(
                                                    "order_item_id",
                                                    "Item pesanan tidak ditemukan atau tidak cocok dengan pesanan."
                                                )
                                            }

                                            if (incidentId != null) {
                                                val inc = incidentDao.getByIdSync(businessId, incidentId)
                                                if (inc == null || inc.orderId != order.id) {
                                                    return@Callable ReworkCreateResult.ValidationFailure(
                                                        "incident_id",
                                                        "Insiden sumber tidak ditemukan atau bukan milik pesanan ini."
                                                    )
                                                }
                                                if (inc.orderItemId != null && inc.orderItemId != item.id) {
                                                    return@Callable ReworkCreateResult.ValidationFailure(
                                                        "incident_id",
                                                        "Insiden item-spesifik harus merujuk pada item pesanan yang sama."
                                                    )
                                                }
                                            }
                                            if (sourceQcId != null) {
                                                val qc = qcDao.getByIdSync(businessId, sourceQcId)
                                                if (qc == null || qc.orderId != order.id || qc.orderItemId != item.id) {
                                                    return@Callable ReworkCreateResult.ValidationFailure(
                                                        "source_quality_check_id",
                                                        "Quality check sumber tidak ditemukan atau bukan milik item pesanan ini."
                                                    )
                                                }
                                            }
                                            if (assignedToUserId != null) {
                                                val assignee = userDao.getUserByIdSync(assignedToUserId)
                                                if (assignee == null ||
                                                    assignee.businessId != businessId ||
                                                    assignee.status != UserStatus.ACTIVE.name
                                                ) {
                                                    return@Callable ReworkCreateResult.ValidationFailure(
                                                        "assigned_to_user_id",
                                                        "Staf pelaksana rework harus berstatus ACTIVE pada usaha ini."
                                                    )
                                                }
                                            }

                                            val now = utcTimeProvider()
                                            val reworkEntity = ReworkJobEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                orderId = order.id,
                                                orderItemId = item.id,
                                                incidentId = incidentId,
                                                sourceQualityCheckId = sourceQcId,
                                                idempotencyKey = idempotencyKey,
                                                payloadHash = payloadHash,
                                                reworkType = request.reworkType.name,
                                                description = description,
                                                status = ReworkStatus.PENDING.name,
                                                assignedToUserId = assignedToUserId,
                                                createdByUserId = authorized.actor.id,
                                                completedAt = null,
                                                createdAt = now
                                            )
                                            reworkDao.insertSync(IncidentAndReworkWriteAccess, reworkEntity)

                                            if (currentOrderStatus == OrderStatus.READY_FOR_HANDOVER) {
                                                orderDao.updateOrderStatusAndCompletionSync(
                                                    access = ProductionStageOrderStatusAccess,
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
                                                action = AuditAction.REWORK_CREATED,
                                                entityType = AuditEntityType.REWORK_JOB,
                                                entityId = reworkEntity.id,
                                                afterFields = mapOf(
                                                    "order_id" to reworkEntity.orderId,
                                                    "order_item_id" to reworkEntity.orderItemId,
                                                    "incident_id" to reworkEntity.incidentId,
                                                    "source_quality_check_id" to reworkEntity.sourceQualityCheckId,
                                                    "rework_type" to reworkEntity.reworkType,
                                                    "status" to reworkEntity.status,
                                                    "idempotency_key" to reworkEntity.idempotencyKey,
                                                    "payload_hash" to reworkEntity.payloadHash
                                                ),
                                                deviceId = authorized.deviceId,
                                                correlationId = idempotencyKey,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )

                                            ReworkCreateResult.Created(reworkEntity.toDomain())
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> ReworkCreateResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi berakhir atau digantikan sebelum pengerjaan ulang disimpan."
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    ReworkCreateResult.DatabaseError("Gagal membuat pengerjaan ulang.", e)
                } catch (e: Exception) {
                    ReworkCreateResult.DatabaseError("Terjadi kesalahan saat membuat pengerjaan ulang.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getReworkJob(reworkJobId: String): ReworkMutationResult {
        val trimmedId = reworkJobId.trim()
        if (trimmedId.isEmpty()) return ReworkMutationResult.NotFound
        val lease = sessionStore.acquireMutationLease()
            ?: return ReworkMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return ReworkMutationResult.AuthorizationFailure(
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
                                            return@Callable ReworkMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val entity = reworkDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable ReworkMutationResult.NotFound
                                        ReworkMutationResult.Success(entity.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> ReworkMutationResult.AuthorizationFailure(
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
                    ReworkMutationResult.DatabaseError("Gagal memuat detail pengerjaan ulang.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun listReworkJobsForOrder(orderId: String): ReworkListResult {
        val trimmedOrderId = orderId.trim()
        val lease = sessionStore.acquireMutationLease()
            ?: return ReworkListResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return ReworkListResult.AuthorizationFailure(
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
                                            return@Callable ReworkListResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val jobs = if (trimmedOrderId.isEmpty()) {
                                            emptyList()
                                        } else {
                                            reworkDao.listByOrderSync(businessId, trimmedOrderId).map { it.toDomain() }
                                        }
                                        ReworkListResult.Success(jobs)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> ReworkListResult.AuthorizationFailure(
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
                    ReworkListResult.DatabaseError("Gagal memuat daftar pengerjaan ulang.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun changeReworkStatus(request: ChangeReworkStatusRequest): ReworkMutationResult {
        val reworkId = request.reworkJobId.trim()
        if (reworkId.isEmpty()) return ReworkMutationResult.NotFound
        val cleanAssignedTo = request.assignedToUserId?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return ReworkMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return ReworkMutationResult.AuthorizationFailure(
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
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_REWORK_MANAGE)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable ReworkMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val businessId = authorized.business.id

                                        val existing = reworkDao.getByIdSync(businessId, reworkId)
                                            ?: return@Callable ReworkMutationResult.NotFound
                                        val currentStatus = ReworkStatus.fromStorage(existing.status)
                                        if (currentStatus.isTerminal && request.newStatus != currentStatus) {
                                            return@Callable ReworkMutationResult.StateConflict(
                                                "Pengerjaan ulang yang sudah ${currentStatus.name} tidak dapat dibuka kembali."
                                            )
                                        }

                                        val finalAssignee = cleanAssignedTo ?: existing.assignedToUserId
                                        if (cleanAssignedTo != null) {
                                            val assignee = userDao.getUserByIdSync(cleanAssignedTo)
                                            if (assignee == null ||
                                                assignee.businessId != businessId ||
                                                assignee.status != UserStatus.ACTIVE.name
                                            ) {
                                                return@Callable ReworkMutationResult.ValidationFailure(
                                                    "assigned_to_user_id",
                                                    "Staf pelaksana rework harus berstatus ACTIVE pada usaha ini."
                                                )
                                            }
                                        }

                                        if (request.newStatus == currentStatus && finalAssignee == existing.assignedToUserId) {
                                            return@Callable ReworkMutationResult.Success(existing.toDomain())
                                        }

                                        val now = maxOf(utcTimeProvider(), existing.createdAt)
                                        val completedAt = if (request.newStatus == ReworkStatus.COMPLETED) now else null
                                        reworkDao.updateReworkSync(
                                            access = IncidentAndReworkWriteAccess,
                                            businessId = businessId,
                                            reworkId = existing.id,
                                            description = existing.description,
                                            status = request.newStatus.name,
                                            assignedToUserId = finalAssignee,
                                            completedAt = completedAt
                                        )

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = AuditAction.REWORK_STATUS_CHANGED,
                                            entityType = AuditEntityType.REWORK_JOB,
                                            entityId = existing.id,
                                            afterFields = mapOf(
                                                "previous_status" to currentStatus.name,
                                                "new_status" to request.newStatus.name,
                                                "completed_at" to completedAt
                                            ),
                                            deviceId = authorized.deviceId,
                                            createdAtUtcMillis = now,
                                            uuidGenerator = uuidGenerator
                                        )

                                        val updated = reworkDao.getByIdSync(businessId, existing.id)!!
                                        ReworkMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> ReworkMutationResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum menyimpan perubahan pengerjaan ulang."
                            )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: SQLiteException) {
                    ReworkMutationResult.DatabaseError("Gagal memperbarui status pengerjaan ulang.", e)
                } catch (e: Exception) {
                    ReworkMutationResult.DatabaseError("Terjadi kesalahan saat mengubah status pengerjaan ulang.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun listIncidents(loader: (String) -> List<IncidentEntity>): IncidentListResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return IncidentListResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return IncidentListResult.AuthorizationFailure(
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
                                            return@Callable IncidentListResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val models = loader(businessId).map { loadIncidentModelSync(businessId, it) }
                                        IncidentListResult.Success(models)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> IncidentListResult.AuthorizationFailure(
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
                    IncidentListResult.DatabaseError("Gagal memuat daftar insiden.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun loadIncidentModelSync(businessId: String, entity: IncidentEntity): IncidentModel {
        val events = incidentEventDao.listByIncidentSync(businessId, entity.id)
        return entity.toDomain(events)
    }

    private sealed interface ProductionPreCheckResult {
        data class Authorized(val businessId: String) : ProductionPreCheckResult
        data class Denied(
            val reason: ProductionAuthFailureReason,
            val message: String
        ) : ProductionPreCheckResult
    }

    private fun mapInvalidationReason(reason: SessionInvalidationReason): ProductionAuthFailureReason =
        when (reason) {
            SessionInvalidationReason.CLEARED -> ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
            SessionInvalidationReason.REPLACED -> ProductionAuthFailureReason.INVALID_SESSION
        }

    companion object {
        private const val INCIDENT_NUMBER_PREFIX = "INC-"
    }
}

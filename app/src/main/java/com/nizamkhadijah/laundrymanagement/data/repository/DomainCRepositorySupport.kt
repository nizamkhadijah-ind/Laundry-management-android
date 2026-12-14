package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEventEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEventEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionWorkflowEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckFindingEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReworkJobEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskAssigneeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentDecisionType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentEventType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentModel
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentType
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverItemModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlocker
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlockerType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskPriority
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskScope
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingResolutionStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckFindingModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkJobModel
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkType
import com.nizamkhadijah.laundrymanagement.domain.production.TaskAssigneeModel
import com.nizamkhadijah.laundrymanagement.domain.production.TaskAssigneeStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession

internal sealed interface DomainCActorAuthResult {
    data class Authorized(
        val business: BusinessEntity,
        val actor: UserEntity,
        val actorRole: UserRole,
        val deviceId: String?
    ) : DomainCActorAuthResult

    data class Denied(
        val reason: ProductionAuthFailureReason,
        val message: String
    ) : DomainCActorAuthResult
}

internal object DomainCRepositorySupport {

    fun isInvalidSessionShape(session: AuthenticatedOwnerSession): Boolean {
        return session.businessId.trim().isEmpty() || session.ownerId.trim().isEmpty()
    }

    fun validateActorAndPermissionInTxSync(
        database: AppDatabase,
        session: AuthenticatedOwnerSession,
        requiredAnyOfPermissions: Set<PermissionCode> = emptySet(),
        requireActiveOwner: Boolean = false
    ): DomainCActorAuthResult {
        val businessId = session.businessId.trim()
        val actorId = session.ownerId.trim()
        if (businessId.isEmpty() || actorId.isEmpty()) {
            return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.INVALID_SESSION,
                message = "Sesi pengguna tidak lengkap atau tidak valid."
            )
        }

        val business = database.businessDao().getBusinessByIdSync(businessId)
            ?: return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.INVALID_SESSION,
                message = "Data usaha untuk sesi aktif tidak ditemukan."
            )
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.INVALID_SESSION,
                message = "Usaha tidak aktif untuk melakukan operasi produksi."
            )
        }

        val actor = database.userDao().getUserByIdSync(actorId)
            ?: return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.INVALID_SESSION,
                message = "Pengguna sesi aktif tidak ditemukan."
            )
        if (actor.businessId != business.id) {
            return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.INVALID_SESSION,
                message = "Pengguna sesi tidak terdaftar pada usaha aktif."
            )
        }
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE || actorRole == null) {
            return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.INVALID_SESSION,
                message = "Akun pengguna tidak aktif atau role tidak valid."
            )
        }

        val boundSessionId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
        var storedDeviceId: String? = null
        if (boundSessionId != null) {
            val storedSession = database.userSessionDao().getSessionByIdSync(boundSessionId)
                ?: return DomainCActorAuthResult.Denied(
                    reason = ProductionAuthFailureReason.INVALID_SESSION,
                    message = "Sesi autentikasi lokal tidak ditemukan."
                )
            val storedStatus = runCatching { UserSessionStatus.fromStorage(storedSession.status) }.getOrNull()
            if (storedSession.businessId != business.id ||
                storedSession.userId != actor.id ||
                storedStatus != UserSessionStatus.ACTIVE
            ) {
                return DomainCActorAuthResult.Denied(
                    reason = ProductionAuthFailureReason.INVALID_SESSION,
                    message = "Sesi autentikasi lokal sudah tidak aktif."
                )
            }
            storedDeviceId = storedSession.deviceId
        }

        val candidateDeviceId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() } ?: storedDeviceId
        val validatedDeviceId = candidateDeviceId?.let { devId ->
            database.registeredDeviceDao().getDeviceByIdSync(devId)
                ?.takeIf { it.businessId == business.id }
                ?.id
        }

        if (requireActiveOwner && actorRole != UserRole.OWNER) {
            return DomainCActorAuthResult.Denied(
                reason = ProductionAuthFailureReason.OWNER_ONLY_REQUIRED,
                message = "Aksi ini hanya dapat dilakukan oleh Owner aktif."
            )
        }

        if (requiredAnyOfPermissions.isNotEmpty() && actorRole != UserRole.OWNER) {
            val allOwnerOnly = requiredAnyOfPermissions.all { it.isOwnerOnly() }
            if (allOwnerOnly) {
                return DomainCActorAuthResult.Denied(
                    reason = ProductionAuthFailureReason.OWNER_ONLY_REQUIRED,
                    message = "Izin ini bersifat khusus Owner dan tidak dapat didelegasikan."
                )
            }
            val permissionDao = database.userPermissionDao()
            val hasAllowedPermission = requiredAnyOfPermissions.any { code ->
                !code.isOwnerOnly() &&
                    permissionDao.getPermissionSync(
                        businessId = business.id,
                        userId = actor.id,
                        permissionCode = code.name
                    )?.isAllowed == 1
            }
            if (!hasAllowedPermission) {
                return DomainCActorAuthResult.Denied(
                    reason = ProductionAuthFailureReason.PERMISSION_DENIED,
                    message = "Pengguna tidak memiliki izin untuk melakukan operasi ini."
                )
            }
        }

        return DomainCActorAuthResult.Authorized(
            business = business,
            actor = actor,
            actorRole = actorRole,
            deviceId = validatedDeviceId
        )
    }

    fun insertAuditLogSync(
        database: AppDatabase,
        businessId: String,
        actorUserId: String,
        action: String,
        entityType: String,
        entityId: String,
        beforeFields: Map<String, Any?>? = null,
        afterFields: Map<String, Any?>? = null,
        reason: String? = null,
        deviceId: String? = null,
        correlationId: String? = null,
        createdAtUtcMillis: Long,
        uuidGenerator: () -> String
    ) {
        val beforeJson = beforeFields?.let {
            AuditPayloadSerializer.serializeForAction(action = action, fields = it)
        }
        val afterJson = afterFields?.let {
            AuditPayloadSerializer.serializeForAction(action = action, fields = it)
        }
        database.auditLogDao().insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = businessId,
                actorUserId = actorUserId,
                actorType = AuditActorType.USER.name,
                action = action,
                entityType = entityType,
                entityId = entityId,
                beforeData = beforeJson,
                afterData = afterJson,
                reason = reason?.trim()?.takeIf { it.isNotEmpty() },
                deviceId = deviceId,
                correlationId = correlationId?.trim()?.takeIf { it.isNotEmpty() },
                createdAt = createdAtUtcMillis
            )
        )
    }

    fun allocateSequentialPrefixCode(
        existingCodes: List<String>,
        prefix: String
    ): String {
        val regex = Regex("^${Regex.escape(prefix)}(\\d+)$")
        val maxNum = existingCodes.mapNotNull { code ->
            regex.matchEntire(code.trim())?.groupValues?.getOrNull(1)?.toLongOrNull()
        }.maxOrNull() ?: 0L
        val nextNum = maxNum + 1L
        return "$prefix${nextNum.toString().padStart(6, '0')}"
    }

    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    fun seedDefaultMediumWorkflowIfMissingInActiveTx(
        database: AppDatabase,
        access: DomainCDaoWriteAccess,
        businessId: String,
        actorUserId: String?,
        nowUtcMillis: Long,
        uuidGenerator: () -> String,
        deviceId: String? = null,
        writeAudit: Boolean = true
    ): ProductionWorkflowEntity {
        val workflowDao = database.productionWorkflowDao()
        val stageDao = database.productionStageDao()
        val existing = workflowDao.getActiveDefaultSync(businessId)
        if (existing != null) {
            return existing
        }

        val nextVersion = (workflowDao.getMaxVersionNumberSync(businessId) ?: 0L) + 1L
        val workflowId = uuidGenerator()
        val workflow = ProductionWorkflowEntity(
            id = workflowId,
            businessId = businessId,
            name = CanonicalMediumStage.DEFAULT_MEDIUM_WORKFLOW_NAME,
            workflowType = ProductionWorkflowType.MEDIUM.name,
            versionNumber = nextVersion,
            isDefault = 1,
            status = ProductionWorkflowStatus.ACTIVE.name,
            createdAt = nowUtcMillis,
            updatedAt = nowUtcMillis
        )
        workflowDao.insertSync(access, workflow)

        val stageEntities = CanonicalMediumStage.entries.map { stage ->
            ProductionStageEntity(
                id = uuidGenerator(),
                businessId = businessId,
                workflowId = workflowId,
                stageCode = stage.name,
                stageName = stage.defaultIndonesianName,
                sequenceNumber = stage.sequenceNumber.toLong(),
                isRequired = 1,
                isActive = 1,
                createdAt = nowUtcMillis
            )
        }
        stageDao.insertAllSync(access, stageEntities)

        if (writeAudit) {
            insertAuditLogSync(
                database = database,
                businessId = businessId,
                actorUserId = actorUserId ?: businessId,
                action = AuditAction.PRODUCTION_WORKFLOW_SEEDED,
                entityType = AuditEntityType.PRODUCTION_WORKFLOW,
                entityId = workflowId,
                afterFields = mapOf(
                    "workflow_id" to workflowId,
                    "workflow_type" to workflow.workflowType,
                    "version_number" to workflow.versionNumber,
                    "stage_count" to stageEntities.size
                ),
                deviceId = deviceId,
                createdAtUtcMillis = nowUtcMillis,
                uuidGenerator = uuidGenerator
            )
        }
        return workflow
    }

    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    @androidx.annotation.VisibleForTesting
    fun seedDefaultMediumWorkflowForTesting(
        database: AppDatabase,
        businessId: String,
        actorUserId: String? = null,
        nowUtcMillis: Long = System.currentTimeMillis(),
        uuidGenerator: () -> String = { java.util.UUID.randomUUID().toString() }
    ) {
        if (database.openHelper.writableDatabase.version < 10) return
        database.runInTransaction(
            java.util.concurrent.Callable {
                seedDefaultMediumWorkflowIfMissingInActiveTx(
                    database = database,
                    access = ProductionWorkflowWriteAccess,
                    businessId = businessId,
                    actorUserId = actorUserId,
                    nowUtcMillis = nowUtcMillis,
                    uuidGenerator = uuidGenerator,
                    writeAudit = false
                )
            }
        )
    }

    fun evaluatePackingReadinessGateInActiveTx(
        database: AppDatabase,
        businessId: String,
        order: OrderEntity,
        items: List<OrderItemEntity>,
        allowPartiallyHandedOverOrderStatus: Boolean
    ): List<PackingGateBlocker> {
        val blockers = mutableListOf<PackingGateBlocker>()
        val orderStatus = runCatching { OrderStatus.fromStorage(order.orderStatus) }.getOrNull()
        val statusEligible = when {
            orderStatus == null -> false
            orderStatus == OrderStatus.CANCELLED -> false
            orderStatus == OrderStatus.HANDED_OVER -> false
            orderStatus == OrderStatus.PARTIALLY_HANDED_OVER -> allowPartiallyHandedOverOrderStatus
            else -> true
        }
        if (!statusEligible) {
            blockers += PackingGateBlocker(
                type = PackingGateBlockerType.ORDER_NOT_ACTIVE,
                count = 1,
                detail = "Status pesanan (${order.orderStatus}) tidak memenuhi syarat."
            )
            return blockers
        }

        val stageDao = database.orderItemProductionStageDao()
        val allStages = stageDao.listByOrderSync(businessId, order.id)
        if (allStages.isEmpty()) {
            blockers += PackingGateBlocker(
                type = PackingGateBlockerType.INCOMPLETE_REQUIRED_STAGES,
                count = items.size.coerceAtLeast(1),
                detail = "Pesanan belum memiliki snapshot tahapan produksi."
            )
        } else {
            val incompleteCount = stageDao.countIncompleteRequiredPreHandoverStagesSync(businessId, order.id)
            if (incompleteCount > 0) {
                blockers += PackingGateBlocker(
                    type = PackingGateBlockerType.INCOMPLETE_REQUIRED_STAGES,
                    count = incompleteCount,
                    detail = "$incompleteCount tahapan produksi wajib belum selesai."
                )
            }
        }

        val findingDao = database.qualityCheckFindingDao()
        val openFindingCount = findingDao.countOpenByOrderSync(businessId, order.id)
        if (openFindingCount > 0) {
            blockers += PackingGateBlocker(
                type = PackingGateBlockerType.OPEN_QC_FINDINGS,
                count = openFindingCount,
                detail = "$openFindingCount temuan QC masih berstatus OPEN."
            )
        }

        val qcDao = database.qualityCheckDao()
        val reworkDao = database.reworkJobDao()
        var unresolvedFailCount = 0
        for (item in items) {
            val latestQc = qcDao.getLatestByOrderItemSync(businessId, item.id) ?: continue
            if (latestQc.checkStatus == QualityCheckStatus.FAIL.name) {
                val hasCompletedRework = reworkDao.countCompletedByQualityCheckSync(businessId, latestQc.id) > 0
                val findings = findingDao.listByQualityCheckSync(businessId, latestQc.id)
                val allFindingsAccepted = findings.isNotEmpty() &&
                    findings.all { it.resolutionStatus == QcFindingResolutionStatus.ACCEPTED.name }
                if (!hasCompletedRework && !allFindingsAccepted) {
                    unresolvedFailCount++
                }
            }
        }
        if (unresolvedFailCount > 0) {
            blockers += PackingGateBlocker(
                type = PackingGateBlockerType.UNRESOLVED_QC_FAIL,
                count = unresolvedFailCount,
                detail = "$unresolvedFailCount item masih memiliki QC FAIL tanpa penyelesaian atau rework selesai."
            )
        }

        val activeReworkCount = reworkDao.countActiveByOrderSync(businessId, order.id)
        if (activeReworkCount > 0) {
            blockers += PackingGateBlocker(
                type = PackingGateBlockerType.ACTIVE_REWORK_JOBS,
                count = activeReworkCount,
                detail = "$activeReworkCount pengerjaan ulang (rework) masih aktif."
            )
        }

        val blockingIncidentCount = database.incidentDao().countBlockingOpenByOrderSync(businessId, order.id)
        if (blockingIncidentCount > 0) {
            blockers += PackingGateBlocker(
                type = PackingGateBlockerType.BLOCKING_INCIDENTS,
                count = blockingIncidentCount,
                detail = "$blockingIncidentCount insiden masih berstatus OPEN/INVESTIGATING."
            )
        }

        return blockers
    }

    fun totalOrderedMeasure(item: OrderItemEntity): Int {
        return if (item.unitCodeSnapshot == ServiceUnitCode.KG.name) {
            item.actualWeightGrams ?: 0
        } else {
            item.quantity
        }
    }
}

internal fun ProductionStageEntity.toDomain(): ProductionStageModel = ProductionStageModel(
    id = id,
    businessId = businessId,
    workflowId = workflowId,
    stageCode = stageCode,
    stageName = stageName,
    sequenceNumber = sequenceNumber.toInt(),
    isRequired = isRequired == 1,
    isActive = isActive == 1,
    createdAt = createdAt
)

internal fun ProductionWorkflowEntity.toDomain(stages: List<ProductionStageEntity>): ProductionWorkflowModel =
    ProductionWorkflowModel(
        id = id,
        businessId = businessId,
        name = name,
        workflowType = ProductionWorkflowType.fromStorage(workflowType),
        versionNumber = versionNumber,
        isDefault = isDefault == 1,
        status = ProductionWorkflowStatus.fromStorage(status),
        createdAt = createdAt,
        updatedAt = updatedAt,
        stages = stages.map { it.toDomain() }
    )

internal fun OrderItemProductionStageEntity.toDomain(): OrderItemProductionStageModel =
    OrderItemProductionStageModel(
        id = id,
        businessId = businessId,
        orderId = orderId,
        orderItemId = orderItemId,
        productionStageId = productionStageId,
        workflowId = workflowId,
        workflowVersion = workflowVersion,
        stageCodeSnapshot = stageCodeSnapshot,
        stageNameSnapshot = stageNameSnapshot,
        sequenceNumber = sequenceNumber.toInt(),
        isRequiredSnapshot = isRequiredSnapshot == 1,
        status = OrderItemStageStatus.fromStorage(status),
        startedAt = startedAt,
        completedAt = completedAt,
        updatedAt = updatedAt
    )

internal fun ProductionStageEventEntity.toDomain(): ProductionStageEventModel =
    ProductionStageEventModel(
        id = id,
        businessId = businessId,
        orderItemProductionStageId = orderItemProductionStageId,
        eventType = ProductionStageEventType.fromStorage(eventType),
        previousStatus = previousStatus?.let { OrderItemStageStatus.fromStorage(it) },
        newStatus = OrderItemStageStatus.fromStorage(newStatus),
        performedByUserId = performedByUserId,
        notes = notes,
        createdAt = createdAt
    )

internal fun TaskAssigneeEntity.toDomain(): TaskAssigneeModel = TaskAssigneeModel(
    id = id,
    businessId = businessId,
    taskId = taskId,
    userId = userId,
    assignedByUserId = assignedByUserId,
    assignedAt = assignedAt,
    unassignedAt = unassignedAt,
    status = TaskAssigneeStatus.fromStorage(status)
)

internal fun TaskEntity.toDomain(assignees: List<TaskAssigneeEntity>): ProductionTaskModel =
    ProductionTaskModel(
        id = id,
        businessId = businessId,
        taskCode = taskCode,
        idempotencyKey = idempotencyKey,
        payloadHash = payloadHash,
        taskType = ProductionTaskType.fromStorage(taskType),
        taskScope = ProductionTaskScope.fromStorage(taskScope),
        orderId = orderId,
        orderItemId = orderItemId,
        orderItemProductionStageId = orderItemProductionStageId,
        incidentId = incidentId,
        title = title,
        description = description,
        priority = ProductionTaskPriority.fromStorage(priority),
        status = ProductionTaskStatus.fromStorage(status),
        dueAt = dueAt,
        completedAt = completedAt,
        createdByUserId = createdByUserId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        assignees = assignees.map { it.toDomain() }
    )

internal fun QualityCheckFindingEntity.toDomain(): QualityCheckFindingModel =
    QualityCheckFindingModel(
        id = id,
        businessId = businessId,
        qualityCheckId = qualityCheckId,
        findingCode = findingCode,
        findingType = QcFindingType.fromStorage(findingType),
        description = description,
        severity = QcFindingSeverity.fromStorage(severity),
        resolutionStatus = QcFindingResolutionStatus.fromStorage(resolutionStatus),
        resolutionNotes = resolutionNotes,
        resolvedByUserId = resolvedByUserId,
        resolvedAt = resolvedAt,
        createdAt = createdAt
    )

internal fun QualityCheckEntity.toDomain(findings: List<QualityCheckFindingEntity>): QualityCheckModel =
    QualityCheckModel(
        id = id,
        businessId = businessId,
        orderId = orderId,
        orderItemId = orderItemId,
        idempotencyKey = idempotencyKey,
        payloadHash = payloadHash,
        attemptNumber = attemptNumber,
        checkStatus = QualityCheckStatus.fromStorage(checkStatus),
        checkedByUserId = checkedByUserId,
        checkedAt = checkedAt,
        notes = notes,
        createdAt = createdAt,
        findings = findings.map { it.toDomain() }
    )

internal fun IncidentEventEntity.toDomain(): IncidentEventModel = IncidentEventModel(
    id = id,
    businessId = businessId,
    incidentId = incidentId,
    eventType = IncidentEventType.fromStorage(eventType),
    previousStatus = previousStatus?.let { IncidentStatus.fromStorage(it) },
    newStatus = newStatus?.let { IncidentStatus.fromStorage(it) },
    decisionType = decisionType?.let { IncidentDecisionType.fromStorage(it) },
    performedByUserId = performedByUserId,
    notes = description,
    createdAt = createdAt
)

internal fun IncidentEntity.toDomain(events: List<IncidentEventEntity>): IncidentModel =
    IncidentModel(
        id = id,
        businessId = businessId,
        orderId = orderId,
        orderItemId = orderItemId,
        incidentNumber = incidentNumber,
        idempotencyKey = idempotencyKey,
        payloadHash = payloadHash,
        incidentType = IncidentType.fromStorage(incidentType),
        severity = IncidentSeverity.fromStorage(severity),
        status = IncidentStatus.fromStorage(status),
        description = description,
        resolutionSummary = resolutionSummary,
        reportedByUserId = reportedByUserId,
        assignedToUserId = assignedToUserId,
        resolvedByUserId = resolvedByUserId,
        resolvedAt = resolvedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        events = events.map { it.toDomain() }
    )

internal fun ReworkJobEntity.toDomain(): ReworkJobModel = ReworkJobModel(
    id = id,
    businessId = businessId,
    orderId = orderId,
    orderItemId = orderItemId,
    incidentId = incidentId,
    sourceQualityCheckId = sourceQualityCheckId,
    idempotencyKey = idempotencyKey,
    payloadHash = payloadHash,
    reworkType = ReworkType.fromStorage(reworkType),
    description = description,
    status = ReworkStatus.fromStorage(status),
    assignedToUserId = assignedToUserId,
    createdByUserId = createdByUserId,
    completedAt = completedAt,
    createdAt = createdAt
)

internal fun OrderHandoverItemEntity.toDomain(): OrderHandoverItemModel = OrderHandoverItemModel(
    id = id,
    businessId = businessId,
    orderId = orderId,
    handoverId = handoverId,
    orderItemId = orderItemId,
    quantityHandedOver = quantityHandedOver.toInt(),
    createdAt = createdAt
)

internal fun OrderHandoverEntity.toDomain(items: List<OrderHandoverItemEntity>): OrderHandoverModel =
    OrderHandoverModel(
        id = id,
        businessId = businessId,
        orderId = orderId,
        handoverNumber = handoverNumber,
        idempotencyKey = idempotencyKey,
        payloadHash = payloadHash,
        handoverStatus = OrderHandoverStatus.fromStorage(handoverStatus),
        recipientName = recipientName,
        recipientRelation = recipientRelation,
        paymentOverrideUsed = paymentOverrideUsed == 1,
        overrideReason = overrideReason,
        handedOverByUserId = handedOverByUserId,
        handedOverAt = handedOverAt,
        notes = notes,
        createdAt = createdAt,
        items = items.map { it.toDomain() }
    )

package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionWorkflowEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.ConfigureMediumWorkflowInput
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyResult
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import com.nizamkhadijah.laundrymanagement.domain.production.WorkflowConfigResult
import com.nizamkhadijah.laundrymanagement.domain.production.WorkflowQueryResult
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

/**
 * Room-backed [ProductionWorkflowRepository] coordinated via [DatabaseOperationCoordinator].
 *
 * Lock ordering contract:
 * - Read ([getActiveDefaultWorkflow]):
 *   session lease -> IO dispatcher -> DB lease -> session verification -> Room transaction.
 * - Mutation ([configureMediumWorkflow]):
 *   session lease -> IO dispatcher -> DB lease -> [writeMutex] -> session verification -> Room transaction.
 * - Policy read ([isPartialHandoverEnabled]):
 *   validate session/permission under DB lease, release DB lease, then read [handoverPolicyStore].
 * - Policy update ([setPartialHandoverEnabled]):
 *   1. Validate session/permission/owner under DB lease, then release DB lease.
 *   2. Update [handoverPolicyStore] outside any DB lease or [writeMutex].
 *   3. Acquire a new DB lease -> [writeMutex] -> session verification -> Room transaction to record audit.
 *
 * Consistency boundary for [setPartialHandoverEnabled]:
 * [handoverPolicyStore] is an external store (DataStore/preferences) separate from Room, so the policy
 * toggle and audit log insertion are not atomic across stores. If [handoverPolicyStore] fails, no audit
 * write is attempted and [HandoverPolicyResult.DatabaseError] is returned. If [handoverPolicyStore]
 * succeeds and the subsequent audit phase is rejected by maintenance (`DatabaseMaintenanceInProgressException`),
 * session invalidation, or a Room error, the policy change in [handoverPolicyStore] remains persisted
 * without an audit row (matching pre-existing cross-store semantics).
 */
@OptIn(RepositoryOnlyDomainCDaoWrite::class)
class ProductionWorkflowRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val handoverPolicyStore: HandoverPolicyStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : ProductionWorkflowRepository {

    private val workflowDao = database.productionWorkflowDao()
    private val stageDao = database.productionStageDao()
    private val writeMutex = Mutex()

    override suspend fun getActiveDefaultWorkflow(): WorkflowQueryResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return WorkflowQueryResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return WorkflowQueryResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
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
                                            return@Callable WorkflowQueryResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val wf = workflowDao.getActiveDefaultSync(authorized.business.id)
                                            ?: return@Callable WorkflowQueryResult.NotFound
                                        val stages = stageDao.listByWorkflowSync(authorized.business.id, wf.id)
                                        WorkflowQueryResult.Success(wf.toDomain(stages))
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> WorkflowQueryResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum membaca alur produksi."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SQLiteException) {
                        WorkflowQueryResult.DatabaseError("Gagal memuat konfigurasi alur produksi.", e)
                    } catch (e: Exception) {
                        WorkflowQueryResult.DatabaseError("Terjadi kesalahan saat membaca alur produksi.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun configureMediumWorkflow(input: ConfigureMediumWorkflowInput): WorkflowConfigResult {
        // DEC-153: Simple and Detailed are deferred; M4 exposes Medium only.
        if (input.requestedWorkflowType != ProductionWorkflowType.MEDIUM &&
            input.requestedWorkflowType != ProductionWorkflowType.CUSTOM
        ) {
            return WorkflowConfigResult.ValidationFailure(
                field = "requested_workflow_type",
                message = "Pada rilis M4 hanya preset alur produksi Medium yang didukung."
            )
        }

        if (input.stageSettings.isEmpty()) {
            return WorkflowConfigResult.ValidationFailure(
                field = "stage_settings",
                message = "Konfigurasi tahapan produksi tidak boleh kosong."
            )
        }

        val duplicateCodes = input.stageSettings.groupBy { it.stageCode.trim() }.filterValues { it.size > 1 }.keys
        if (duplicateCodes.isNotEmpty()) {
            return WorkflowConfigResult.ValidationFailure(
                field = "stage_settings",
                message = "Kode tahapan duplikat: ${duplicateCodes.joinToString()}"
            )
        }

        val settingsByCode = mutableMapOf<CanonicalMediumStage, Pair<Boolean, String>>()
        for (setting in input.stageSettings) {
            val code = CanonicalMediumStage.fromCodeOrNull(setting.stageCode.trim())
                ?: return WorkflowConfigResult.ValidationFailure(
                    field = "stage_settings",
                    message = "Kode tahapan '${setting.stageCode}' bukan tahapan Medium yang valid."
                )
            if (code == CanonicalMediumStage.HANDED_OVER && !setting.isActive) {
                return WorkflowConfigResult.ValidationFailure(
                    field = "stage_settings",
                    message = "Tahapan HANDED_OVER dikelola sistem dan tidak dapat dinonaktifkan."
                )
            }
            val label = setting.stageName?.trim()?.takeIf { it.isNotEmpty() } ?: code.defaultIndonesianName
            settingsByCode[code] = setting.isActive to label
        }

        val handedOverSetting = settingsByCode[CanonicalMediumStage.HANDED_OVER]
        if (handedOverSetting != null && !handedOverSetting.first) {
            return WorkflowConfigResult.ValidationFailure(
                field = "stage_settings",
                message = "Tahapan HANDED_OVER wajib selalu aktif."
            )
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return WorkflowConfigResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return WorkflowConfigResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_WORKFLOW_CONFIGURE),
                                                requireActiveOwner = true
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable WorkflowConfigResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val businessId = authorized.business.id
                                            val now = utcTimeProvider()

                                            val currentDefault = workflowDao.getActiveDefaultSync(businessId)
                                                ?: DomainCRepositorySupport.seedDefaultMediumWorkflowIfMissingInActiveTx(
                                                    database = database,
                                                    access = ProductionWorkflowWriteAccess,
                                                    businessId = businessId,
                                                    actorUserId = authorized.actor.id,
                                                    nowUtcMillis = now,
                                                    uuidGenerator = uuidGenerator,
                                                    deviceId = authorized.deviceId,
                                                    writeAudit = false
                                                )

                                            val currentStages = stageDao.listByWorkflowSync(businessId, currentDefault.id)
                                            val currentByCode = currentStages.associateBy { it.stageCode }
                                            val desiredName = input.workflowName?.trim()?.takeIf { it.isNotEmpty() }
                                                ?: currentDefault.name

                                            // Check if any pre-handover stage remains active; HANDED_OVER is always active.
                                            val resolvedStages = CanonicalMediumStage.entries.map { canonical ->
                                                val explicit = settingsByCode[canonical]
                                                val existingStage = currentByCode[canonical.name]
                                                val isActive = when {
                                                    canonical == CanonicalMediumStage.HANDED_OVER -> true
                                                    explicit != null -> explicit.first
                                                    existingStage != null -> existingStage.isActive == 1
                                                    else -> true
                                                }
                                                val stageName = when {
                                                    explicit != null -> explicit.second
                                                    existingStage != null -> existingStage.stageName
                                                    else -> canonical.defaultIndonesianName
                                                }
                                                Triple(canonical, isActive, stageName)
                                            }

                                            val hasPreHandoverActiveStage = resolvedStages.any {
                                                it.first != CanonicalMediumStage.HANDED_OVER && it.second
                                            }
                                            if (!hasPreHandoverActiveStage) {
                                                return@Callable WorkflowConfigResult.ValidationFailure(
                                                    field = "stage_settings",
                                                    message = "Minimal satu tahapan produksi sebelum serah terima harus aktif."
                                                )
                                            }

                                            val isReferencedBySnapshots =
                                                workflowDao.countSnapshotReferencesSync(businessId, currentDefault.id) > 0

                                            val nameChanged = desiredName != currentDefault.name
                                            val labelChanged = resolvedStages.any { (canonical, _, newLabel) ->
                                                val old = currentByCode[canonical.name]
                                                old != null && old.stageName != newLabel
                                            }

                                            // Always fork a clean new version if snapshots already reference currentDefault
                                            // or if immutable snapshot-referenced metadata changes; otherwise update in place safely.
                                            val (finalWorkflow, finalStages, forked) = if (isReferencedBySnapshots || nameChanged || labelChanged) {
                                                val deactivated = currentDefault.copy(
                                                    isDefault = 0,
                                                    status = ProductionWorkflowStatus.INACTIVE.name,
                                                    updatedAt = maxOf(now, currentDefault.createdAt)
                                                )
                                                workflowDao.updateSync(ProductionWorkflowWriteAccess, deactivated)

                                                val nextVersion = (workflowDao.getMaxVersionNumberSync(businessId) ?: currentDefault.versionNumber) + 1L
                                                val newWorkflowId = uuidGenerator()
                                                val newWorkflow = ProductionWorkflowEntity(
                                                    id = newWorkflowId,
                                                    businessId = businessId,
                                                    name = desiredName,
                                                    workflowType = ProductionWorkflowType.MEDIUM.name,
                                                    versionNumber = nextVersion,
                                                    isDefault = 1,
                                                    status = ProductionWorkflowStatus.ACTIVE.name,
                                                    createdAt = now,
                                                    updatedAt = now
                                                )
                                                workflowDao.insertSync(ProductionWorkflowWriteAccess, newWorkflow)

                                                val newStageEntities = resolvedStages.map { (canonical, isActive, stageName) ->
                                                    ProductionStageEntity(
                                                        id = uuidGenerator(),
                                                        businessId = businessId,
                                                        workflowId = newWorkflowId,
                                                        stageCode = canonical.name,
                                                        stageName = stageName,
                                                        sequenceNumber = canonical.sequenceNumber.toLong(),
                                                        isRequired = 1,
                                                        isActive = if (isActive) 1 else 0,
                                                        createdAt = now
                                                    )
                                                }
                                                stageDao.insertAllSync(ProductionWorkflowWriteAccess, newStageEntities)
                                                Triple(newWorkflow, newStageEntities, true)
                                            } else {
                                                for ((canonical, isActive, _) in resolvedStages) {
                                                    val existingStage = currentByCode[canonical.name] ?: continue
                                                    val targetFlag = if (isActive) 1 else 0
                                                    if (existingStage.isActive != targetFlag) {
                                                        stageDao.updateIsActiveSync(
                                                            access = ProductionWorkflowWriteAccess,
                                                            businessId = businessId,
                                                            workflowId = currentDefault.id,
                                                            stageId = existingStage.id,
                                                            isActive = targetFlag
                                                        )
                                                    }
                                                }
                                                val updatedWorkflow = currentDefault.copy(
                                                    updatedAt = maxOf(now, currentDefault.createdAt)
                                                )
                                                workflowDao.updateSync(ProductionWorkflowWriteAccess, updatedWorkflow)
                                                val reloadedStages = stageDao.listByWorkflowSync(businessId, currentDefault.id)
                                                Triple(updatedWorkflow, reloadedStages, false)
                                            }

                                            val activeCodes = finalStages.filter { it.isActive == 1 }.map { it.stageCode }
                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = businessId,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.PRODUCTION_WORKFLOW_CONFIGURED,
                                                entityType = AuditEntityType.PRODUCTION_WORKFLOW,
                                                entityId = finalWorkflow.id,
                                                afterFields = mapOf(
                                                    "workflow_id" to finalWorkflow.id,
                                                    "previous_workflow_id" to currentDefault.id,
                                                    "workflow_type" to finalWorkflow.workflowType,
                                                    "version_number" to finalWorkflow.versionNumber,
                                                    "active_stage_codes" to activeCodes,
                                                    "versioned_fork" to forked
                                                ),
                                                deviceId = authorized.deviceId,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )

                                            WorkflowConfigResult.Success(
                                                workflow = finalWorkflow.toDomain(finalStages),
                                                versionedForkCreated = forked
                                            )
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> WorkflowConfigResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi berakhir atau digantikan sebelum menyimpan konfigurasi alur produksi."
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SQLiteException) {
                            WorkflowConfigResult.DatabaseError("Gagal menyimpan konfigurasi alur produksi.", e)
                        } catch (e: Exception) {
                            WorkflowConfigResult.DatabaseError("Terjadi kesalahan saat mengonfigurasi alur produksi.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun isPartialHandoverEnabled(): HandoverPolicyResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return HandoverPolicyResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return HandoverPolicyResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val authCheck = databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QUEUE_VIEW)
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Invalidated -> HandoverPolicyAuthCheck.Failed(
                                HandoverPolicyResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi tidak valid."
                                )
                            )
                            is LeaseExecutionResult.Executed -> when (val auth = execution.value) {
                                is DomainCActorAuthResult.Denied -> HandoverPolicyAuthCheck.Failed(
                                    HandoverPolicyResult.AuthorizationFailure(auth.reason, auth.message)
                                )
                                is DomainCActorAuthResult.Authorized -> HandoverPolicyAuthCheck.Authorized(auth)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        HandoverPolicyAuthCheck.Failed(
                            HandoverPolicyResult.DatabaseError("Gagal membaca kebijakan serah terima parsial.", e)
                        )
                    }
                }

                when (authCheck) {
                    is HandoverPolicyAuthCheck.Failed -> authCheck.failure
                    is HandoverPolicyAuthCheck.Authorized -> {
                        coroutineContext.ensureActive()
                        try {
                            HandoverPolicyResult.Success(
                                handoverPolicyStore.isPartialHandoverEnabled(authCheck.authorized.business.id)
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            HandoverPolicyResult.DatabaseError("Gagal membaca kebijakan serah terima parsial.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun setPartialHandoverEnabled(enabled: Boolean): HandoverPolicyResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return HandoverPolicyResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return HandoverPolicyResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val authCheck = databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_WORKFLOW_CONFIGURE),
                                            requireActiveOwner = true
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Invalidated -> HandoverPolicyAuthCheck.Failed(
                                HandoverPolicyResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi tidak valid."
                                )
                            )
                            is LeaseExecutionResult.Executed -> when (val auth = execution.value) {
                                is DomainCActorAuthResult.Denied -> HandoverPolicyAuthCheck.Failed(
                                    HandoverPolicyResult.AuthorizationFailure(auth.reason, auth.message)
                                )
                                is DomainCActorAuthResult.Authorized -> HandoverPolicyAuthCheck.Authorized(auth)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        HandoverPolicyAuthCheck.Failed(
                            HandoverPolicyResult.DatabaseError("Gagal memperbarui kebijakan serah terima parsial.", e)
                        )
                    }
                }

                val authorized = when (authCheck) {
                    is HandoverPolicyAuthCheck.Failed -> return@withContext authCheck.failure
                    is HandoverPolicyAuthCheck.Authorized -> authCheck.authorized
                }

                coroutineContext.ensureActive()
                try {
                    handoverPolicyStore.setPartialHandoverEnabled(authorized.business.id, enabled)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext HandoverPolicyResult.DatabaseError(
                        "Gagal memperbarui kebijakan serah terima parsial.",
                        e
                    )
                }

                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            when (
                                val auditExec = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = authorized.business.id,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                                                entityType = AuditEntityType.PRODUCTION_WORKFLOW,
                                                entityId = authorized.business.id,
                                                afterFields = mapOf("partial_handover_enabled" to enabled),
                                                deviceId = authorized.deviceId,
                                                createdAtUtcMillis = utcTimeProvider(),
                                                uuidGenerator = uuidGenerator
                                            )
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Invalidated ->
                                    HandoverPolicyResult.AuthorizationFailure(
                                        reason = mapInvalidationReason(auditExec.reason),
                                        message = "Sesi berakhir saat menyimpan audit kebijakan serah terima."
                                    )
                                is LeaseExecutionResult.Executed ->
                                    HandoverPolicyResult.Success(enabled)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            HandoverPolicyResult.DatabaseError("Gagal memperbarui kebijakan serah terima parsial.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private sealed interface HandoverPolicyAuthCheck {
        data class Authorized(val authorized: DomainCActorAuthResult.Authorized) : HandoverPolicyAuthCheck
        data class Failed(val failure: HandoverPolicyResult) : HandoverPolicyAuthCheck
    }

    private fun mapInvalidationReason(reason: SessionInvalidationReason): ProductionAuthFailureReason =
        when (reason) {
            SessionInvalidationReason.CLEARED -> ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
            SessionInvalidationReason.REPLACED -> ProductionAuthFailureReason.INVALID_SESSION
        }
}

package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateVersionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplate
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateVersion
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateWithCurrentVersion
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigJsonCodec
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigParseResult
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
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
 * Implements [ReceiptTemplateRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control (M6-01B-05).
 *
 * All 7 public operations acquire a DB operation lease before touching Room:
 * - Reads: [listTemplates], [getEffectiveTemplateVersionAt]
 *   Order: input validation -> session lease -> ioDispatcher -> cancellation/session check ->
 *   DB lease -> session verification -> Room transaction.
 * - Mutations: [createTemplate], [publishNewVersion], [setDefaultTemplate],
 *   [updateTemplateName], [setTemplateStatus] (via [executeOwnerMutation])
 *   Order: input validation -> session lease -> ioDispatcher -> cancellation/session check ->
 *   DB lease -> writeMutex -> cancellation/session re-check -> session verification -> Room transaction.
 *
 * [withDatabaseOperation] sits outside Room `try/catch` blocks so
 * `DatabaseMaintenanceInProgressException` propagates to callers instead of being mapped to
 * `DatabaseError`.
 */
@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class ReceiptTemplateRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : ReceiptTemplateRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val templateDao = database.receiptTemplateDao()
    private val versionDao = database.receiptTemplateVersionDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun listTemplates(
        businessId: String,
        documentType: ReceiptDocumentType?
    ): ReceiptTemplateListResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return ReceiptTemplateListResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return ReceiptTemplateListResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> ReceiptTemplateListResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> ReceiptTemplateListResult.InvalidSession
                    }
                }

                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authorizeActiveUserSync(
                                            session = lease.session,
                                            targetBusinessId = trimmedBusinessId,
                                            requireOwner = false
                                        )
                                    ) {
                                        is UserAuthSyncResult.Authorized -> res
                                        is UserAuthSyncResult.Denied -> {
                                            return@Callable when (res.reason) {
                                                AuthFailureReason.INVALID_SESSION -> ReceiptTemplateListResult.InvalidSession
                                                AuthFailureReason.ACTOR_NOT_AUTHORIZED -> ReceiptTemplateListResult.ActorNotActiveUser
                                                AuthFailureReason.TENANT_MISMATCH -> ReceiptTemplateListResult.TenantMismatch
                                            }
                                        }
                                    }

                                    val templateEntities = if (documentType != null) {
                                        templateDao.listByBusinessAndTypeSync(auth.businessId, documentType.name)
                                    } else {
                                        templateDao.listByBusinessSync(auth.businessId)
                                    }

                                    val mapped = templateEntities.map { templateEntity ->
                                        val latestVersion = versionDao.getLatestByBusinessAndTemplateSync(
                                            businessId = auth.businessId,
                                            templateId = templateEntity.id
                                        ) ?: return@Callable ReceiptTemplateListResult.DatabaseError(
                                            message = "Template '${templateEntity.id}' tidak memiliki versi G5."
                                        )
                                        val parsedVersion = latestVersion.toDomainOrError()
                                            ?: return@Callable ReceiptTemplateListResult.DatabaseError(
                                                message = "Konfigurasi versi '${latestVersion.id}' tidak valid."
                                            )
                                        ReceiptTemplateWithCurrentVersion(
                                            template = templateEntity.toDomain(),
                                            currentVersion = parsedVersion
                                        )
                                    }
                                    ReceiptTemplateListResult.Success(mapped)
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> ReceiptTemplateListResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> ReceiptTemplateListResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ReceiptTemplateListResult.DatabaseError(
                            message = "Gagal memuat daftar template nota.",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getEffectiveTemplateVersionAt(
        businessId: String,
        templateId: String,
        atUtcMillis: Long
    ): ReceiptTemplateVersionAtResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedTemplateId = templateId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTemplateId.isEmpty() || atUtcMillis < 0L) {
            return ReceiptTemplateVersionAtResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return ReceiptTemplateVersionAtResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> ReceiptTemplateVersionAtResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> ReceiptTemplateVersionAtResult.InvalidSession
                    }
                }

                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authorizeActiveUserSync(
                                            session = lease.session,
                                            targetBusinessId = trimmedBusinessId,
                                            requireOwner = false
                                        )
                                    ) {
                                        is UserAuthSyncResult.Authorized -> res
                                        is UserAuthSyncResult.Denied -> {
                                            return@Callable when (res.reason) {
                                                AuthFailureReason.INVALID_SESSION -> ReceiptTemplateVersionAtResult.InvalidSession
                                                AuthFailureReason.ACTOR_NOT_AUTHORIZED -> ReceiptTemplateVersionAtResult.ActorNotActiveUser
                                                AuthFailureReason.TENANT_MISMATCH -> ReceiptTemplateVersionAtResult.TenantMismatch
                                            }
                                        }
                                    }

                                    templateDao.getByBusinessAndIdSync(auth.businessId, trimmedTemplateId)
                                        ?: return@Callable ReceiptTemplateVersionAtResult.TemplateNotFound

                                    val versionEntity = versionDao.getEffectiveAtTimestampSync(
                                        businessId = auth.businessId,
                                        templateId = trimmedTemplateId,
                                        atUtcMillis = atUtcMillis
                                    ) ?: return@Callable ReceiptTemplateVersionAtResult.NotEffectiveAtTimestamp

                                    val domain = versionEntity.toDomainOrError()
                                        ?: return@Callable ReceiptTemplateVersionAtResult.DatabaseError(
                                            message = "Snapshot konfigurasi versi template tidak valid."
                                        )
                                    ReceiptTemplateVersionAtResult.Found(domain)
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> ReceiptTemplateVersionAtResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> ReceiptTemplateVersionAtResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ReceiptTemplateVersionAtResult.DatabaseError(
                            message = "Gagal mencari versi template nota efektif pada timestamp target.",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun createTemplate(
        businessId: String,
        templateName: String,
        documentType: ReceiptDocumentType,
        rawTemplateConfigJson: String,
        setAsDefault: Boolean
    ): ReceiptTemplateMutationResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedName = templateName.trim()
        if (trimmedBusinessId.isEmpty()) {
            return ReceiptTemplateMutationResult.ValidationError("ID usaha wajib diisi.")
        }
        if (trimmedName.isEmpty()) {
            return ReceiptTemplateMutationResult.ValidationError("Nama template nota wajib diisi.")
        }

        val canonicalConfig = when (
            val parsed = ReceiptTemplateConfigJsonCodec.validateAndCanonicalize(rawTemplateConfigJson)
        ) {
            is ReceiptTemplateConfigParseResult.Valid -> parsed
            is ReceiptTemplateConfigParseResult.Invalid -> {
                return ReceiptTemplateMutationResult.ValidationError(parsed.message)
            }
        }

        return executeOwnerMutation(trimmedBusinessId) { auth ->
            val nowUtcMillis = utcTimeProvider()
            require(nowUtcMillis >= 0L) { "Timestamp pembuatan template tidak boleh negatif." }

            if (setAsDefault) {
                templateDao.clearDefaultActiveForTypeSync(
                    access = ReceiptTemplateRepositoryWriteAccess,
                    businessId = auth.businessId,
                    documentType = documentType.name,
                    updatedAt = nowUtcMillis
                )
            }

            val existingActiveDefault = templateDao.getDefaultActiveByBusinessAndTypeSync(
                businessId = auth.businessId,
                documentType = documentType.name
            )
            val effectiveDefault = setAsDefault || existingActiveDefault == null

            val templateEntity = ReceiptTemplateEntity(
                id = uuidGenerator(),
                businessId = auth.businessId,
                templateName = trimmedName,
                documentType = documentType.name,
                isDefault = if (effectiveDefault) 1 else 0,
                status = ReceiptTemplateStatus.ACTIVE.name,
                createdAt = nowUtcMillis,
                updatedAt = nowUtcMillis
            )
            templateDao.insertSync(ReceiptTemplateRepositoryWriteAccess, templateEntity)

            val versionEntity = ReceiptTemplateVersionEntity(
                id = uuidGenerator(),
                businessId = auth.businessId,
                templateId = templateEntity.id,
                versionNumber = 1L,
                templateConfig = canonicalConfig.canonicalJson,
                effectiveFrom = nowUtcMillis,
                effectiveUntil = null,
                createdByUserId = auth.actorId,
                createdAt = nowUtcMillis
            )
            versionDao.insertSync(ReceiptTemplateRepositoryWriteAccess, versionEntity)

            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.RECEIPT_TEMPLATE_CREATED,
                    entityType = AuditEntityType.RECEIPT_TEMPLATE,
                    entityId = templateEntity.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_CREATED,
                        fields = mapOf(
                            "template_name" to templateEntity.templateName,
                            "document_type" to templateEntity.documentType,
                            "is_default" to effectiveDefault,
                            "status" to templateEntity.status,
                            "version_id" to versionEntity.id,
                            "version_number" to versionEntity.versionNumber,
                            "effective_from" to versionEntity.effectiveFrom
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = nowUtcMillis
                )
            )

            ReceiptTemplateMutationResult.Success(
                template = templateEntity.toDomain(),
                version = versionEntity.toDomainWithConfig(canonicalConfig.config)
            )
        }
    }

    override suspend fun publishNewVersion(
        businessId: String,
        templateId: String,
        rawTemplateConfigJson: String
    ): ReceiptTemplateMutationResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedTemplateId = templateId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTemplateId.isEmpty()) {
            return ReceiptTemplateMutationResult.ValidationError("ID usaha dan ID template wajib diisi.")
        }

        val canonicalConfig = when (
            val parsed = ReceiptTemplateConfigJsonCodec.validateAndCanonicalize(rawTemplateConfigJson)
        ) {
            is ReceiptTemplateConfigParseResult.Valid -> parsed
            is ReceiptTemplateConfigParseResult.Invalid -> {
                return ReceiptTemplateMutationResult.ValidationError(parsed.message)
            }
        }

        return executeOwnerMutation(trimmedBusinessId) { auth ->
            val currentTemplate = templateDao.getByBusinessAndIdSync(
                businessId = auth.businessId,
                id = trimmedTemplateId
            ) ?: return@executeOwnerMutation ReceiptTemplateMutationResult.NotFound

            val latestVersion = versionDao.getLatestByBusinessAndTemplateSync(
                businessId = auth.businessId,
                templateId = currentTemplate.id
            ) ?: throw IllegalStateException(
                "Inconsistent G4/G5 state: template '${currentTemplate.id}' tidak memiliki versi."
            )

            val nowUtcMillis = utcTimeProvider()
            if (nowUtcMillis <= latestVersion.effectiveFrom) {
                return@executeOwnerMutation ReceiptTemplateMutationResult.ValidationError(
                    "Timestamp versi baru ($nowUtcMillis) harus lebih besar dari effective_from versi sebelumnya (${latestVersion.effectiveFrom})."
                )
            }

            check(latestVersion.versionNumber < Long.MAX_VALUE) {
                "Nomor versi G5 mencapai batas maksimum Long."
            }
            val nextVersionNumber = latestVersion.versionNumber + 1L

            val newVersionEntity = ReceiptTemplateVersionEntity(
                id = uuidGenerator(),
                businessId = auth.businessId,
                templateId = currentTemplate.id,
                versionNumber = nextVersionNumber,
                templateConfig = canonicalConfig.canonicalJson,
                effectiveFrom = nowUtcMillis,
                effectiveUntil = null,
                createdByUserId = auth.actorId,
                createdAt = nowUtcMillis
            )
            // Insert N+1 before closing previous effective_until so trg_g5_effective_until_once validates N+1 exists.
            versionDao.insertSync(ReceiptTemplateRepositoryWriteAccess, newVersionEntity)

            val closedCount = versionDao.closeVersionEffectiveUntilOnceSync(
                access = ReceiptTemplateRepositoryWriteAccess,
                businessId = auth.businessId,
                id = latestVersion.id,
                effectiveUntil = nowUtcMillis
            )
            check(closedCount == 1) {
                "Gagal menutup effective_until versi sebelumnya '${latestVersion.id}'."
            }

            val updatedAt = maxOf(nowUtcMillis, currentTemplate.updatedAt)
            val templateUpdatedCount = templateDao.updateMetadataSync(
                access = ReceiptTemplateRepositoryWriteAccess,
                businessId = auth.businessId,
                id = currentTemplate.id,
                templateName = currentTemplate.templateName,
                isDefault = currentTemplate.isDefault,
                status = currentTemplate.status,
                updatedAt = updatedAt
            )
            check(templateUpdatedCount == 1) {
                "Gagal memperbarui updated_at template '${currentTemplate.id}'."
            }

            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.RECEIPT_TEMPLATE_VERSION_PUBLISHED,
                    entityType = AuditEntityType.RECEIPT_TEMPLATE_VERSION,
                    entityId = newVersionEntity.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_VERSION_PUBLISHED,
                        fields = mapOf(
                            "template_id" to currentTemplate.id,
                            "document_type" to currentTemplate.documentType,
                            "previous_version_id" to latestVersion.id,
                            "previous_version_number" to latestVersion.versionNumber
                        )
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_VERSION_PUBLISHED,
                        fields = mapOf(
                            "template_id" to currentTemplate.id,
                            "document_type" to currentTemplate.documentType,
                            "version_id" to newVersionEntity.id,
                            "version_number" to newVersionEntity.versionNumber,
                            "effective_from" to newVersionEntity.effectiveFrom
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = nowUtcMillis
                )
            )

            ReceiptTemplateMutationResult.Success(
                template = currentTemplate.copy(updatedAt = updatedAt).toDomain(),
                version = newVersionEntity.toDomainWithConfig(canonicalConfig.config)
            )
        }
    }

    override suspend fun setDefaultTemplate(
        businessId: String,
        templateId: String
    ): ReceiptTemplateMutationResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedTemplateId = templateId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTemplateId.isEmpty()) {
            return ReceiptTemplateMutationResult.ValidationError("ID usaha dan ID template wajib diisi.")
        }

        return executeOwnerMutation(trimmedBusinessId) { auth ->
            val currentTemplate = templateDao.getByBusinessAndIdSync(
                businessId = auth.businessId,
                id = trimmedTemplateId
            ) ?: return@executeOwnerMutation ReceiptTemplateMutationResult.NotFound

            if (currentTemplate.status != ReceiptTemplateStatus.ACTIVE.name) {
                return@executeOwnerMutation ReceiptTemplateMutationResult.ValidationError(
                    "Template berstatus INACTIVE tidak dapat dijadikan template default."
                )
            }

            val latestVersion = versionDao.getLatestByBusinessAndTemplateSync(
                businessId = auth.businessId,
                templateId = currentTemplate.id
            ) ?: throw IllegalStateException("Template '${currentTemplate.id}' tidak memiliki versi.")
            val parsedLatestVersion = latestVersion.toDomainOrError()
                ?: throw IllegalStateException("Konfigurasi versi '${latestVersion.id}' tidak valid.")

            if (currentTemplate.isDefault == 1) {
                return@executeOwnerMutation ReceiptTemplateMutationResult.Success(
                    template = currentTemplate.toDomain(),
                    version = parsedLatestVersion
                )
            }

            val nowUtcMillis = maxOf(utcTimeProvider(), currentTemplate.createdAt)
            templateDao.clearDefaultActiveForTypeSync(
                access = ReceiptTemplateRepositoryWriteAccess,
                businessId = auth.businessId,
                documentType = currentTemplate.documentType,
                updatedAt = nowUtcMillis
            )

            val updatedCount = templateDao.updateMetadataSync(
                access = ReceiptTemplateRepositoryWriteAccess,
                businessId = auth.businessId,
                id = currentTemplate.id,
                templateName = currentTemplate.templateName,
                isDefault = 1,
                status = currentTemplate.status,
                updatedAt = nowUtcMillis
            )
            check(updatedCount == 1) { "Gagal menetapkan template default '${currentTemplate.id}'." }

            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.RECEIPT_TEMPLATE_UPDATED,
                    entityType = AuditEntityType.RECEIPT_TEMPLATE,
                    entityId = currentTemplate.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_UPDATED,
                        fields = mapOf(
                            "template_name" to currentTemplate.templateName,
                            "document_type" to currentTemplate.documentType,
                            "is_default" to false,
                            "status" to currentTemplate.status
                        )
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_UPDATED,
                        fields = mapOf(
                            "template_name" to currentTemplate.templateName,
                            "document_type" to currentTemplate.documentType,
                            "is_default" to true,
                            "status" to currentTemplate.status
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = nowUtcMillis
                )
            )

            ReceiptTemplateMutationResult.Success(
                template = currentTemplate.copy(isDefault = 1, updatedAt = nowUtcMillis).toDomain(),
                version = parsedLatestVersion
            )
        }
    }

    override suspend fun updateTemplateName(
        businessId: String,
        templateId: String,
        templateName: String
    ): ReceiptTemplateMutationResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedTemplateId = templateId.trim()
        val trimmedName = templateName.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTemplateId.isEmpty() || trimmedName.isEmpty()) {
            return ReceiptTemplateMutationResult.ValidationError("ID usaha, ID template, dan nama template wajib diisi.")
        }

        return executeOwnerMutation(trimmedBusinessId) { auth ->
            val currentTemplate = templateDao.getByBusinessAndIdSync(
                businessId = auth.businessId,
                id = trimmedTemplateId
            ) ?: return@executeOwnerMutation ReceiptTemplateMutationResult.NotFound

            val latestVersion = versionDao.getLatestByBusinessAndTemplateSync(
                businessId = auth.businessId,
                templateId = currentTemplate.id
            ) ?: throw IllegalStateException("Template '${currentTemplate.id}' tidak memiliki versi.")
            val parsedLatestVersion = latestVersion.toDomainOrError()
                ?: throw IllegalStateException("Konfigurasi versi '${latestVersion.id}' tidak valid.")

            if (currentTemplate.templateName == trimmedName) {
                return@executeOwnerMutation ReceiptTemplateMutationResult.Success(
                    template = currentTemplate.toDomain(),
                    version = parsedLatestVersion
                )
            }

            val nowUtcMillis = maxOf(utcTimeProvider(), currentTemplate.createdAt)
            val updatedCount = templateDao.updateMetadataSync(
                access = ReceiptTemplateRepositoryWriteAccess,
                businessId = auth.businessId,
                id = currentTemplate.id,
                templateName = trimmedName,
                isDefault = currentTemplate.isDefault,
                status = currentTemplate.status,
                updatedAt = nowUtcMillis
            )
            check(updatedCount == 1) { "Gagal memperbarui nama template '${currentTemplate.id}'." }

            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.RECEIPT_TEMPLATE_UPDATED,
                    entityType = AuditEntityType.RECEIPT_TEMPLATE,
                    entityId = currentTemplate.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_UPDATED,
                        fields = mapOf(
                            "template_name" to currentTemplate.templateName,
                            "document_type" to currentTemplate.documentType,
                            "is_default" to (currentTemplate.isDefault == 1),
                            "status" to currentTemplate.status
                        )
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_UPDATED,
                        fields = mapOf(
                            "template_name" to trimmedName,
                            "document_type" to currentTemplate.documentType,
                            "is_default" to (currentTemplate.isDefault == 1),
                            "status" to currentTemplate.status
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = nowUtcMillis
                )
            )

            ReceiptTemplateMutationResult.Success(
                template = currentTemplate.copy(templateName = trimmedName, updatedAt = nowUtcMillis).toDomain(),
                version = parsedLatestVersion
            )
        }
    }

    override suspend fun setTemplateStatus(
        businessId: String,
        templateId: String,
        newStatus: ReceiptTemplateStatus
    ): ReceiptTemplateMutationResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedTemplateId = templateId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTemplateId.isEmpty()) {
            return ReceiptTemplateMutationResult.ValidationError("ID usaha dan ID template wajib diisi.")
        }

        return executeOwnerMutation(trimmedBusinessId) { auth ->
            val currentTemplate = templateDao.getByBusinessAndIdSync(
                businessId = auth.businessId,
                id = trimmedTemplateId
            ) ?: return@executeOwnerMutation ReceiptTemplateMutationResult.NotFound

            val latestVersion = versionDao.getLatestByBusinessAndTemplateSync(
                businessId = auth.businessId,
                templateId = currentTemplate.id
            ) ?: throw IllegalStateException("Template '${currentTemplate.id}' tidak memiliki versi.")
            val parsedLatestVersion = latestVersion.toDomainOrError()
                ?: throw IllegalStateException("Konfigurasi versi '${latestVersion.id}' tidak valid.")

            if (currentTemplate.status == newStatus.name) {
                return@executeOwnerMutation ReceiptTemplateMutationResult.Success(
                    template = currentTemplate.toDomain(),
                    version = parsedLatestVersion
                )
            }

            if (newStatus == ReceiptTemplateStatus.INACTIVE) {
                val activeCount = templateDao.countActiveByBusinessAndTypeSync(
                    businessId = auth.businessId,
                    documentType = currentTemplate.documentType
                )
                if (activeCount <= 1) {
                    return@executeOwnerMutation ReceiptTemplateMutationResult.LastActiveTemplateCannotBeDeactivated
                }
            }

            val nowUtcMillis = maxOf(utcTimeProvider(), currentTemplate.createdAt)
            val newIsDefaultInt = when {
                newStatus == ReceiptTemplateStatus.INACTIVE -> 0
                currentTemplate.isDefault == 1 -> {
                    val activeDefault = templateDao.getDefaultActiveByBusinessAndTypeSync(
                        businessId = auth.businessId,
                        documentType = currentTemplate.documentType
                    )
                    if (activeDefault == null || activeDefault.id == currentTemplate.id) 1 else 0
                }
                else -> 0
            }

            if (newStatus == ReceiptTemplateStatus.INACTIVE && currentTemplate.isDefault == 1) {
                val fallbackActive = templateDao.listByBusinessAndTypeSync(
                    businessId = auth.businessId,
                    documentType = currentTemplate.documentType
                ).firstOrNull { it.id != currentTemplate.id && it.status == ReceiptTemplateStatus.ACTIVE.name }
                if (fallbackActive != null && fallbackActive.isDefault == 0) {
                    val promoted = templateDao.updateMetadataSync(
                        access = ReceiptTemplateRepositoryWriteAccess,
                        businessId = auth.businessId,
                        id = fallbackActive.id,
                        templateName = fallbackActive.templateName,
                        isDefault = 1,
                        status = fallbackActive.status,
                        updatedAt = maxOf(nowUtcMillis, fallbackActive.createdAt)
                    )
                    check(promoted == 1) {
                        "Gagal mempromosikan template aktif pengganti sebagai default."
                    }
                }
            }

            val updatedCount = templateDao.updateMetadataSync(
                access = ReceiptTemplateRepositoryWriteAccess,
                businessId = auth.businessId,
                id = currentTemplate.id,
                templateName = currentTemplate.templateName,
                isDefault = newIsDefaultInt,
                status = newStatus.name,
                updatedAt = nowUtcMillis
            )
            check(updatedCount == 1) { "Gagal mengubah status template '${currentTemplate.id}'." }

            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.RECEIPT_TEMPLATE_STATUS_CHANGED,
                    entityType = AuditEntityType.RECEIPT_TEMPLATE,
                    entityId = currentTemplate.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_STATUS_CHANGED,
                        fields = mapOf(
                            "document_type" to currentTemplate.documentType,
                            "previous_status" to currentTemplate.status,
                            "is_default" to (currentTemplate.isDefault == 1)
                        )
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.RECEIPT_TEMPLATE_STATUS_CHANGED,
                        fields = mapOf(
                            "document_type" to currentTemplate.documentType,
                            "new_status" to newStatus.name,
                            "is_default" to (newIsDefaultInt == 1)
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = nowUtcMillis
                )
            )

            ReceiptTemplateMutationResult.Success(
                template = currentTemplate.copy(
                    isDefault = newIsDefaultInt,
                    status = newStatus.name,
                    updatedAt = nowUtcMillis
                ).toDomain(),
                version = parsedLatestVersion
            )
        }
    }

    private suspend fun executeOwnerMutation(
        targetBusinessId: String,
        block: (UserAuthSyncResult.Authorized) -> ReceiptTemplateMutationResult
    ): ReceiptTemplateMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return ReceiptTemplateMutationResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toMutationRejection()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toMutationRejection()
                        }
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authorizeActiveUserSync(
                                                session = lease.session,
                                                targetBusinessId = targetBusinessId,
                                                requireOwner = true
                                            )
                                        ) {
                                            is UserAuthSyncResult.Authorized -> res
                                            is UserAuthSyncResult.Denied -> {
                                                return@Callable res.reason.toMutationRejection()
                                            }
                                        }
                                        block(auth)
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toMutationRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            ReceiptTemplateMutationResult.DatabaseError(
                                message = "Gagal menyimpan perubahan template nota.",
                                cause = e
                            )
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun authorizeActiveUserSync(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        requireOwner: Boolean
    ): UserAuthSyncResult {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        if (business.id != targetBusinessId) {
            return UserAuthSyncResult.Denied(AuthFailureReason.TENANT_MISMATCH)
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_AUTHORIZED)
        if (actor.businessId != business.id) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val roleAllowed = if (requireOwner) {
            role == UserRole.OWNER
        } else {
            role == UserRole.OWNER || role == UserRole.EMPLOYEE
        }
        if (!roleAllowed || status != UserStatus.ACTIVE) {
            return UserAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_AUTHORIZED)
        }

        var boundDeviceId: String? = null
        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            }
            val dbSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            val dbSessionStatus = runCatching {
                UserSessionStatus.fromStorage(dbSession.status)
            }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != actor.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            }
            boundDeviceId = dbSession.deviceId
        }

        val candidateDeviceId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() } ?: boundDeviceId
        val resolvedDeviceId = candidateDeviceId?.let { devId ->
            registeredDeviceDao.getDeviceByIdSync(devId)
                ?.takeIf { it.businessId == business.id }
                ?.id
        }

        return UserAuthSyncResult.Authorized(
            businessId = business.id,
            actorId = actor.id,
            deviceId = resolvedDeviceId
        )
    }

    private fun ReceiptTemplateEntity.toDomain(): ReceiptTemplate {
        return ReceiptTemplate(
            id = id,
            businessId = businessId,
            templateName = templateName,
            documentType = ReceiptDocumentType.fromStorage(documentType),
            isDefault = isDefault == 1,
            status = ReceiptTemplateStatus.fromStorage(status),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun ReceiptTemplateVersionEntity.toDomainOrError(): ReceiptTemplateVersion? {
        return when (val parsed = ReceiptTemplateConfigJsonCodec.validateAndCanonicalize(templateConfig)) {
            is ReceiptTemplateConfigParseResult.Valid -> toDomainWithConfig(parsed.config)
            is ReceiptTemplateConfigParseResult.Invalid -> null
        }
    }

    private fun ReceiptTemplateVersionEntity.toDomainWithConfig(
        parsedConfig: com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
    ): ReceiptTemplateVersion {
        return ReceiptTemplateVersion(
            id = id,
            businessId = businessId,
            templateId = templateId,
            versionNumber = versionNumber,
            templateConfigJson = templateConfig,
            parsedConfig = parsedConfig,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            createdByUserId = createdByUserId,
            createdAt = createdAt
        )
    }

    private fun SessionInvalidationReason.toMutationRejection(): ReceiptTemplateMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> ReceiptTemplateMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> ReceiptTemplateMutationResult.InvalidSession
        }
    }

    private fun AuthFailureReason.toMutationRejection(): ReceiptTemplateMutationResult {
        return when (this) {
            AuthFailureReason.INVALID_SESSION -> ReceiptTemplateMutationResult.InvalidSession
            AuthFailureReason.ACTOR_NOT_AUTHORIZED -> ReceiptTemplateMutationResult.ActorNotActiveOwner
            AuthFailureReason.TENANT_MISMATCH -> ReceiptTemplateMutationResult.TenantMismatch
        }
    }

    private enum class AuthFailureReason {
        INVALID_SESSION,
        ACTOR_NOT_AUTHORIZED,
        TENANT_MISMATCH
    }

    private sealed interface UserAuthSyncResult {
        data class Authorized(
            val businessId: String,
            val actorId: String,
            val deviceId: String?
        ) : UserAuthSyncResult

        data class Denied(val reason: AuthFailureReason) : UserAuthSyncResult
    }
}

package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.MessageTemplateEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplate
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateVariables
import com.nizamkhadijah.laundrymanagement.domain.reminder.MessageTemplateRepository
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MessageTemplateRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : MessageTemplateRepository {

    private val authHelper = M603RepositoryAuthHelper(database)
    private val templateDao = database.messageTemplateDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun listTemplates(
        businessId: String,
        onlyActive: Boolean,
        category: MessageCategory?
    ): CommunicationQueryResult<List<MessageTemplate>> {
        val targetBusinessId = businessId.trim()
        if (targetBusinessId.isEmpty()) return CommunicationQueryResult.TenantMismatch
        val lease = sessionStore.acquireMutationLease()
            ?: return CommunicationQueryResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> CommunicationQueryResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> CommunicationQueryResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authHelper.authorizeActiveUserSync(lease.session, targetBusinessId, requireOwner = false)
                                    ) {
                                        is M603AuthSyncResult.Authorized -> res
                                        is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                            M603AuthFailureReason.InvalidSession -> CommunicationQueryResult.InvalidSession
                                            M603AuthFailureReason.ActorNotAuthorized -> CommunicationQueryResult.ActorNotAuthorized
                                            M603AuthFailureReason.TenantMismatch -> CommunicationQueryResult.TenantMismatch
                                        }
                                    }
                                    val rows = templateDao.listByBusinessSync(
                                        businessId = auth.businessId,
                                        onlyActive = onlyActive,
                                        category = category?.name
                                    )
                                    CommunicationQueryResult.Success(rows.map { it.toDomain() })
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> CommunicationQueryResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> CommunicationQueryResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CommunicationQueryResult.DatabaseError("Gagal memuat template pesan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun createTemplate(
        businessId: String,
        templateCode: String,
        templateName: String,
        category: MessageCategory,
        messageContent: String
    ): MessageTemplateMutationResult {
        val targetBusinessId = businessId.trim()
        val normalizedCode = templateCode.trim().uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9_]+"), "_")
        val trimmedName = templateName.trim()
        val trimmedContent = messageContent.trim()

        if (targetBusinessId.isEmpty() || normalizedCode.isEmpty() || trimmedName.isEmpty()) {
            return MessageTemplateMutationResult.InvalidInput("Kode dan nama template pesan wajib diisi.")
        }
        MessageTemplateVariables.validateTemplateContent(trimmedContent)?.let { err ->
            return MessageTemplateMutationResult.InvalidInput(err)
        }

        return executeOwnerMutation(targetBusinessId) { auth ->
            if (templateDao.countByCodeSync(auth.businessId, normalizedCode) > 0) {
                return@executeOwnerMutation MessageTemplateMutationResult.DuplicateTemplateCode
            }
            val now = utcTimeProvider()
            val entity = MessageTemplateEntity(
                id = uuidGenerator(),
                businessId = auth.businessId,
                templateCode = normalizedCode,
                templateName = trimmedName,
                messageCategory = category.name,
                messageContent = trimmedContent,
                status = MessageTemplateStatus.ACTIVE.name,
                createdAt = now,
                updatedAt = now
            )
            templateDao.insertSync(entity)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.MESSAGE_TEMPLATE_CREATED,
                    entityType = AuditEntityType.MESSAGE_TEMPLATE,
                    entityId = entity.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.MESSAGE_TEMPLATE_CREATED,
                        fields = mapOf(
                            "template_code" to entity.templateCode,
                            "message_category" to entity.messageCategory,
                            "status" to entity.status
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            MessageTemplateMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun updateTemplate(
        businessId: String,
        templateId: String,
        templateName: String,
        category: MessageCategory,
        messageContent: String,
        status: MessageTemplateStatus
    ): MessageTemplateMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedId = templateId.trim()
        val trimmedName = templateName.trim()
        val trimmedContent = messageContent.trim()

        if (targetBusinessId.isEmpty() || trimmedId.isEmpty() || trimmedName.isEmpty()) {
            return MessageTemplateMutationResult.InvalidInput("ID dan nama template pesan wajib diisi.")
        }
        MessageTemplateVariables.validateTemplateContent(trimmedContent)?.let { err ->
            return MessageTemplateMutationResult.InvalidInput(err)
        }

        return executeOwnerMutation(targetBusinessId) { auth ->
            val existing = templateDao.getByIdSync(auth.businessId, trimmedId)
                ?: return@executeOwnerMutation MessageTemplateMutationResult.NotFound
            val now = maxOf(utcTimeProvider(), existing.createdAt)
            val updated = existing.copy(
                templateName = trimmedName,
                messageCategory = category.name,
                messageContent = trimmedContent,
                status = status.name,
                updatedAt = now
            )
            templateDao.updateSync(updated)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.MESSAGE_TEMPLATE_UPDATED,
                    entityType = AuditEntityType.MESSAGE_TEMPLATE,
                    entityId = updated.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.MESSAGE_TEMPLATE_UPDATED,
                        fields = mapOf(
                            "message_category" to existing.messageCategory,
                            "status" to existing.status
                        )
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.MESSAGE_TEMPLATE_UPDATED,
                        fields = mapOf(
                            "message_category" to updated.messageCategory,
                            "status" to updated.status
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            MessageTemplateMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun setTemplateStatus(
        businessId: String,
        templateId: String,
        status: MessageTemplateStatus
    ): MessageTemplateMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedId = templateId.trim()
        if (targetBusinessId.isEmpty() || trimmedId.isEmpty()) {
            return MessageTemplateMutationResult.InvalidInput("ID usaha dan template wajib diisi.")
        }
        return executeOwnerMutation(targetBusinessId) { auth ->
            val existing = templateDao.getByIdSync(auth.businessId, trimmedId)
                ?: return@executeOwnerMutation MessageTemplateMutationResult.NotFound
            if (existing.status == status.name) {
                return@executeOwnerMutation MessageTemplateMutationResult.Success(existing.toDomain())
            }
            val now = maxOf(utcTimeProvider(), existing.createdAt)
            val updated = existing.copy(status = status.name, updatedAt = now)
            templateDao.updateSync(updated)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.MESSAGE_TEMPLATE_STATUS_CHANGED,
                    entityType = AuditEntityType.MESSAGE_TEMPLATE,
                    entityId = updated.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.MESSAGE_TEMPLATE_STATUS_CHANGED,
                        fields = mapOf("status" to existing.status)
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.MESSAGE_TEMPLATE_STATUS_CHANGED,
                        fields = mapOf("status" to status.name)
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            MessageTemplateMutationResult.Success(updated.toDomain())
        }
    }

    private suspend fun executeOwnerMutation(
        targetBusinessId: String,
        block: (M603AuthSyncResult.Authorized) -> MessageTemplateMutationResult
    ): MessageTemplateMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return MessageTemplateMutationResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> MessageTemplateMutationResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> MessageTemplateMutationResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authHelper.authorizeActiveUserSync(lease.session, targetBusinessId, requireOwner = true)
                                        ) {
                                            is M603AuthSyncResult.Authorized -> res
                                            is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                                M603AuthFailureReason.InvalidSession -> MessageTemplateMutationResult.InvalidSession
                                                M603AuthFailureReason.ActorNotAuthorized -> MessageTemplateMutationResult.ActorNotActiveOwner
                                                M603AuthFailureReason.TenantMismatch -> MessageTemplateMutationResult.TenantMismatch
                                            }
                                        }
                                        block(auth)
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                    SessionInvalidationReason.CLEARED -> MessageTemplateMutationResult.UnauthenticatedSession
                                    SessionInvalidationReason.REPLACED -> MessageTemplateMutationResult.InvalidSession
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: SQLiteConstraintException) {
                            MessageTemplateMutationResult.DuplicateTemplateCode
                        } catch (e: Exception) {
                            MessageTemplateMutationResult.DatabaseError("Gagal menyimpan template pesan.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun MessageTemplateEntity.toDomain() = MessageTemplate(
        id = id,
        businessId = businessId,
        templateCode = templateCode,
        templateName = templateName,
        messageCategory = MessageCategory.fromStorage(messageCategory),
        messageContent = messageContent,
        status = MessageTemplateStatus.fromStorage(status),
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

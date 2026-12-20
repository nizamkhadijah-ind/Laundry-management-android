package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditLog
import com.nizamkhadijah.laundrymanagement.domain.model.AuditLogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Room-backed [AuditLogRepository] implementation.
 *
 * Maintenance coordination coverage (M6-01B-04):
 * - All three read operations ([getAuditLogsForCurrentBusiness], [getAuditLogsForEntity],
 *   and [getAuditLogsForActor]) route through [queryWithActiveOwnerGuard] and acquire a
 *   shared lease from [databaseOperationCoordinator].
 */
class AuditLogRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : AuditLogRepository {

    private val auditLogDao = database.auditLogDao()

    override suspend fun getAuditLogsForCurrentBusiness(
        businessId: String,
        limit: Int
    ): AuditLogQueryResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty() || limit <= 0) {
            return AuditLogQueryResult.InvalidInput
        }
        return queryWithActiveOwnerGuard(trimmedBusinessId) { validBusinessId ->
            auditLogDao.getByBusinessId(
                businessId = validBusinessId,
                limit = limit.coerceAtMost(MAX_QUERY_LIMIT)
            ).map { it.toDomain() }
        }
    }

    override suspend fun getAuditLogsForEntity(
        businessId: String,
        entityType: String,
        entityId: String,
        limit: Int
    ): AuditLogQueryResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedEntityType = entityType.trim()
        val trimmedEntityId = entityId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedEntityType.isEmpty() || trimmedEntityId.isEmpty() || limit <= 0) {
            return AuditLogQueryResult.InvalidInput
        }
        return queryWithActiveOwnerGuard(trimmedBusinessId) { validBusinessId ->
            auditLogDao.getByEntity(
                businessId = validBusinessId,
                entityType = trimmedEntityType,
                entityId = trimmedEntityId,
                limit = limit.coerceAtMost(MAX_QUERY_LIMIT)
            ).map { it.toDomain() }
        }
    }

    override suspend fun getAuditLogsForActor(
        businessId: String,
        actorUserId: String,
        limit: Int
    ): AuditLogQueryResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedActorUserId = actorUserId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedActorUserId.isEmpty() || limit <= 0) {
            return AuditLogQueryResult.InvalidInput
        }
        return queryWithActiveOwnerGuard(trimmedBusinessId) { validBusinessId ->
            auditLogDao.getByActor(
                businessId = validBusinessId,
                actorUserId = trimmedActorUserId,
                limit = limit.coerceAtMost(MAX_QUERY_LIMIT)
            ).map { it.toDomain() }
        }
    }

    private suspend fun queryWithActiveOwnerGuard(
        requestedBusinessId: String,
        fetcher: suspend (validBusinessId: String) -> List<AuditLog>
    ): AuditLogQueryResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return AuditLogQueryResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return AuditLogQueryResult.InvalidSession
            }

            // Lock order: session lease -> ioDispatcher -> DB lease -> session invalidation check -> Room validation/query.
            // withDatabaseOperation stays outside the Room error catch so DatabaseMaintenanceInProgressException propagates.
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withDatabaseOperation reason.toQueryRejection()
                    }

                    try {
                        val failure = database.runInTransaction(
                            Callable {
                                validateActiveOwnerSessionSync(
                                    session = session,
                                    requestedBusinessId = requestedBusinessId
                                )
                            }
                        )
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withDatabaseOperation reason.toQueryRejection()
                        }
                        if (failure != null) {
                            return@withDatabaseOperation failure
                        }

                        val logs = fetcher(requestedBusinessId)
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withDatabaseOperation reason.toQueryRejection()
                        }
                        AuditLogQueryResult.Success(logs)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AuditLogQueryResult.DatabaseError(
                            message = "Gagal membaca log audit lokal",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun validateActiveOwnerSessionSync(
        session: AuthenticatedOwnerSession,
        requestedBusinessId: String
    ): AuditLogQueryResult? {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()

        val business = database.businessDao().getBusinessByIdSync(sessionBusinessId)
            ?: return AuditLogQueryResult.InvalidSession
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return AuditLogQueryResult.InvalidSession
        }
        if (business.id != requestedBusinessId) {
            return AuditLogQueryResult.TenantMismatch
        }

        val actor = database.userDao().getUserByIdSync(sessionActorId)
            ?: return AuditLogQueryResult.ActorNotActiveOwner
        if (actor.businessId != business.id) {
            return AuditLogQueryResult.InvalidSession
        }
        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorRole != UserRole.OWNER || actorStatus != UserStatus.ACTIVE) {
            return AuditLogQueryResult.ActorNotActiveOwner
        }

        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return AuditLogQueryResult.InvalidSession
            }
            val dbSession = database.userSessionDao().getSessionByIdSync(boundSessionId)
                ?: return AuditLogQueryResult.InvalidSession
            val dbSessionStatus = runCatching { UserSessionStatus.fromStorage(dbSession.status) }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != actor.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return AuditLogQueryResult.InvalidSession
            }
        }

        return null
    }

    private fun AuditLogEntity.toDomain(): AuditLog {
        return AuditLog(
            id = id,
            businessId = businessId,
            actorUserId = actorUserId,
            actorType = AuditActorType.fromStorage(actorType),
            action = action,
            entityType = entityType,
            entityId = entityId,
            beforeData = beforeData,
            afterData = afterData,
            reason = reason,
            deviceId = deviceId,
            correlationId = correlationId,
            createdAt = createdAt
        )
    }

    private fun SessionInvalidationReason.toQueryRejection(): AuditLogQueryResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AuditLogQueryResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AuditLogQueryResult.InvalidSession
        }
    }

    companion object {
        private const val MAX_QUERY_LIMIT = 500
    }
}

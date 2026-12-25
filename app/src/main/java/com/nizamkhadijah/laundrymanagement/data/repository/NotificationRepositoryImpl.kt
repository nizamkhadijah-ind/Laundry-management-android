package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationDeliveryLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AppNotification
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryLog
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationType
import com.nizamkhadijah.laundrymanagement.domain.reminder.NotificationRepository
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class NotificationRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : NotificationRepository {

    private val authHelper = M603RepositoryAuthHelper(database)
    private val notificationDao = database.notificationDao()
    private val deliveryLogDao = database.notificationDeliveryLogDao()

    override fun observeUnreadCount(businessId: String, userId: String): Flow<Int> =
        notificationDao.observeUnreadCountForUser(businessId, userId)

    override suspend fun getUnreadCount(businessId: String): NotificationResult<Int> {
        return executeAuthorized(businessId) { auth ->
            NotificationResult.Success(
                notificationDao.countUnreadForUserSync(auth.businessId, auth.actorId)
            )
        }
    }

    override suspend fun listNotifications(
        businessId: String,
        onlyUnread: Boolean,
        limit: Int,
        offset: Int
    ): NotificationResult<List<AppNotification>> {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        return executeAuthorized(businessId) { auth ->
            val entities = notificationDao.listForUserPagedSync(
                businessId = auth.businessId,
                userId = auth.actorId,
                onlyUnread = onlyUnread,
                limit = safeLimit,
                offset = safeOffset
            )
            val logsByNotif = if (entities.isEmpty()) {
                emptyMap()
            } else {
                deliveryLogDao.listByNotificationsSync(auth.businessId, entities.map { it.id })
                    .groupBy { it.notificationId }
            }
            NotificationResult.Success(
                entities.map { entity ->
                    entity.toDomain(logsByNotif[entity.id].orEmpty().map { it.toDomain() })
                }
            )
        }
    }

    override suspend fun markRead(
        businessId: String,
        notificationId: String
    ): NotificationResult<Boolean> {
        val trimmedId = notificationId.trim()
        if (trimmedId.isEmpty()) return NotificationResult.NotFound
        return executeAuthorized(businessId) { auth ->
            val existing = notificationDao.getByIdSync(auth.businessId, trimmedId)
                ?: return@executeAuthorized NotificationResult.NotFound
            if (existing.userId != null && existing.userId != auth.actorId) {
                return@executeAuthorized NotificationResult.ActorNotAuthorized
            }
            if (existing.isRead == 1) {
                return@executeAuthorized NotificationResult.Success(false)
            }
            val now = maxOf(utcTimeProvider(), existing.createdAt)
            val updated = notificationDao.markReadSync(
                businessId = auth.businessId,
                notificationId = trimmedId,
                userId = auth.actorId,
                readAtUtc = now
            )
            NotificationResult.Success(updated > 0)
        }
    }

    override suspend fun markAllRead(businessId: String): NotificationResult<Int> {
        return executeAuthorized(businessId) { auth ->
            val now = utcTimeProvider()
            val updated = notificationDao.markAllReadForUserSync(
                businessId = auth.businessId,
                userId = auth.actorId,
                readAtUtc = now
            )
            NotificationResult.Success(updated)
        }
    }

    private suspend fun <T> executeAuthorized(
        businessId: String,
        block: (M603AuthSyncResult.Authorized) -> NotificationResult<T>
    ): NotificationResult<T> {
        val targetBusinessId = businessId.trim()
        if (targetBusinessId.isEmpty()) return NotificationResult.TenantMismatch
        val lease = sessionStore.acquireMutationLease()
            ?: return NotificationResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> NotificationResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> NotificationResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authHelper.authorizeActiveUserSync(
                                            session = lease.session,
                                            targetBusinessId = targetBusinessId,
                                            requireOwner = false
                                        )
                                    ) {
                                        is M603AuthSyncResult.Authorized -> res
                                        is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                            M603AuthFailureReason.InvalidSession -> NotificationResult.InvalidSession
                                            M603AuthFailureReason.ActorNotAuthorized -> NotificationResult.ActorNotAuthorized
                                            M603AuthFailureReason.TenantMismatch -> NotificationResult.TenantMismatch
                                        }
                                    }
                                    block(auth)
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> NotificationResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> NotificationResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        NotificationResult.DatabaseError("Gagal memproses notifikasi.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun NotificationEntity.toDomain(logs: List<NotificationDeliveryLog>) = AppNotification(
        id = id,
        businessId = businessId,
        userId = userId,
        notificationType = NotificationType.fromStorage(notificationType),
        title = title,
        message = message,
        referenceType = referenceType,
        referenceId = referenceId,
        priority = NotificationPriority.fromStorage(priority),
        isRead = isRead == 1,
        createdAt = createdAt,
        readAt = readAt,
        deliveryLogs = logs
    )

    private fun NotificationDeliveryLogEntity.toDomain() = NotificationDeliveryLog(
        id = id,
        businessId = businessId,
        notificationId = notificationId,
        channel = NotificationChannel.fromStorage(channel),
        deliveryStatus = NotificationDeliveryStatus.fromStorage(deliveryStatus),
        attemptedAt = attemptedAt,
        deliveredAt = deliveredAt,
        errorCode = errorCode
    )
}

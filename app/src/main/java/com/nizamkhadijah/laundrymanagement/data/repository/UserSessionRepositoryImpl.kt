package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.PinHashVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Implements [UserSessionRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control across all 15 suspending database operations (M6-01B-10).
 *
 * Lock orders:
 * - Simple read / activity operations (`recordUserActivity`, `validateCurrentSessionIntegrity`,
 *   `getSessionById`, `getActiveSessionOnDevice`, `getLatestNonEndedSession`,
 *   `getActiveUsersForBusiness`, `getSessionsForBusiness`):
 *   input validation -> `ioDispatcher -> ensureActive -> DB lease -> DAO / Room tx`.
 * - Single-phase session mutations (`startSessionAfterSetup`, `lockSession`,
 *   `lockActiveSessionOnDevice`, `logoutSession`, `reconcileColdStartSessions`):
 *   input validation -> `sessionMutex -> ioDispatcher -> ensureActive -> DB lease -> try/catch (sessionStore.executeSerializedCommit -> Room tx)`.
 * - Two-phase PIN authentication operations (`authenticateAndStartSession`,
 *   `resumeLockedSession`, `switchUser`):
 *   input validation -> `sessionMutex -> ioDispatcher -> ensureActive -> DB lease #1 (context/PIN snapshot)` ->
 *   release DB lease #1 -> `verifyPinOutsideTransaction` (outside DB lease) -> `ensureActive` ->
 *   `DB lease #2 -> try/catch (sessionStore.executeSerializedCommit -> Room tx repeating full validation)`.
 *
 * [withDatabaseOperation] is placed outside `try/catch` blocks so `DatabaseMaintenanceInProgressException`
 * propagates directly to callers. `observeActiveSessionOnDevice` and `observeSessionsForBusiness`
 * are wrapped with [DatabaseOperationCoordinator.observeDatabaseFlow] for maintenance-aware
 * draining and automatic resubscription (M6-01B-27).
 */
class UserSessionRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val pinHasher: PinHasher = PinHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : UserSessionRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val deviceDao = database.registeredDeviceDao()
    private val sessionDao = database.userSessionDao()
    private val auditLogDao = database.auditLogDao()
    private val sessionMutex = Mutex()

    override suspend fun startSessionAfterSetup(
        businessId: String,
        userId: String,
        deviceId: String
    ): SessionActionResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedUserId = userId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty() || trimmedDeviceId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        val newSessionId = uuidGenerator()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        activateNewSessionSync(
                                            businessId = trimmedBusinessId,
                                            userId = trimmedUserId,
                                            deviceId = trimmedDeviceId,
                                            newSessionId = newSessionId,
                                            nowUtcMillis = nowUtcMillis
                                        )
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                syncMemorySessionAfterActivation(this, committedResult)
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal memulai sesi pengguna lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun authenticateAndStartSession(
        businessId: String,
        userId: String,
        deviceId: String,
        pin: String
    ): SessionActionResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedUserId = userId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty() || trimmedDeviceId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }
        if (!pinHasher.isValidPinFormat(pin)) {
            return SessionActionResult.InvalidPinFormat
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val precheckFailureOrUser = databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        database.runInTransaction(
                            Callable {
                                validateTargetContextSync(
                                    businessId = trimmedBusinessId,
                                    userId = trimmedUserId,
                                    deviceId = trimmedDeviceId
                                )
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ContextValidation.Rejected(
                            SessionActionResult.DatabaseError(
                                message = "Gagal memverifikasi PIN dan membuat sesi pengguna",
                                cause = e
                            )
                        )
                    }
                }
                if (precheckFailureOrUser is ContextValidation.Rejected) {
                    return@withContext precheckFailureOrUser.result
                }
                val targetUserEntity = (precheckFailureOrUser as ContextValidation.Valid).user

                coroutineContext.ensureActive()
                val pinFailure = verifyPinOutsideTransaction(pin, targetUserEntity)
                if (pinFailure != null) {
                    return@withContext pinFailure
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        val newSessionId = uuidGenerator()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        activateNewSessionSync(
                                            businessId = trimmedBusinessId,
                                            userId = trimmedUserId,
                                            deviceId = trimmedDeviceId,
                                            newSessionId = newSessionId,
                                            nowUtcMillis = nowUtcMillis
                                        )
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                syncMemorySessionAfterActivation(this, committedResult)
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal memverifikasi PIN dan membuat sesi pengguna",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun lockSession(
        sessionId: String,
        businessId: String
    ): SessionActionResult {
        val trimmedSessionId = sessionId.trim()
        val trimmedBusinessId = businessId.trim()
        if (trimmedSessionId.isEmpty() || trimmedBusinessId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        val session = sessionDao.getSessionByIdSync(trimmedSessionId)
                                            ?: return@Callable SessionActionResult.SessionNotFound
                                        if (session.businessId != trimmedBusinessId) {
                                            return@Callable SessionActionResult.TenantOrDeviceMismatch
                                        }
                                        when (runCatching { UserSessionStatus.fromStorage(session.status) }.getOrNull()) {
                                            UserSessionStatus.ENDED -> SessionActionResult.SessionAlreadyEnded
                                            UserSessionStatus.LOCKED -> SessionActionResult.Locked(session.toDomain())
                                            UserSessionStatus.ACTIVE -> {
                                                val lockedRows = sessionDao.lockActiveSessionSync(
                                                    sessionId = session.id,
                                                    businessId = trimmedBusinessId,
                                                    lockedAt = nowUtcMillis
                                                )
                                                if (lockedRows > 0) {
                                                    recordSessionTransitionAuditSync(
                                                        businessId = trimmedBusinessId,
                                                        preferredActorUserId = session.userId,
                                                        action = AuditAction.SESSION_LOCKED,
                                                        sessionId = session.id,
                                                        deviceId = session.deviceId,
                                                        beforeStatus = UserSessionStatus.ACTIVE.name,
                                                        afterStatus = UserSessionStatus.LOCKED.name,
                                                        reason = null,
                                                        correlationId = null,
                                                        createdAt = nowUtcMillis
                                                    )
                                                }
                                                val updated = sessionDao.getSessionByIdSync(session.id)
                                                    ?: session.copy(
                                                        status = UserSessionStatus.LOCKED.name,
                                                        lockedAt = nowUtcMillis
                                                    )
                                                SessionActionResult.Locked(updated.toDomain())
                                            }
                                            null -> SessionActionResult.DatabaseError("Status sesi lokal tidak dikenali")
                                        }
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                if (committedResult is SessionActionResult.Locked ||
                                    committedResult is SessionActionResult.SessionAlreadyEnded
                                ) {
                                    clear()
                                }
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal mengunci sesi pengguna",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun lockActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): SessionActionResult? {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        val active = sessionDao.getActiveSessionOnDeviceSync(
                                            businessId = trimmedBusinessId,
                                            deviceId = trimmedDeviceId
                                        ) ?: return@Callable null

                                        val lockedRows = sessionDao.lockActiveSessionSync(
                                            sessionId = active.id,
                                            businessId = trimmedBusinessId,
                                            lockedAt = nowUtcMillis
                                        )
                                        if (lockedRows > 0) {
                                            recordSessionTransitionAuditSync(
                                                businessId = trimmedBusinessId,
                                                preferredActorUserId = active.userId,
                                                action = AuditAction.SESSION_LOCKED,
                                                sessionId = active.id,
                                                deviceId = active.deviceId,
                                                beforeStatus = UserSessionStatus.ACTIVE.name,
                                                afterStatus = UserSessionStatus.LOCKED.name,
                                                reason = null,
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        }
                                        val updated = sessionDao.getSessionByIdSync(active.id)
                                            ?: active.copy(
                                                status = UserSessionStatus.LOCKED.name,
                                                lockedAt = nowUtcMillis
                                            )
                                        SessionActionResult.Locked(updated.toDomain())
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                if (committedResult is SessionActionResult.Locked) {
                                    clear()
                                }
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal mengunci sesi aktif pada perangkat",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun resumeLockedSession(
        sessionId: String,
        businessId: String,
        deviceId: String,
        pin: String
    ): SessionActionResult {
        val trimmedSessionId = sessionId.trim()
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedSessionId.isEmpty() || trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }
        if (!pinHasher.isValidPinFormat(pin)) {
            return SessionActionResult.InvalidPinFormat
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val snapshot = databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        database.runInTransaction(
                            Callable {
                                val session = sessionDao.getSessionByIdSync(trimmedSessionId)
                                    ?: return@Callable ResumePrecheck.Rejected(SessionActionResult.SessionNotFound)
                                if (session.businessId != trimmedBusinessId || session.deviceId != trimmedDeviceId) {
                                    return@Callable ResumePrecheck.Rejected(SessionActionResult.TenantOrDeviceMismatch)
                                }
                                val status = runCatching { UserSessionStatus.fromStorage(session.status) }.getOrNull()
                                    ?: return@Callable ResumePrecheck.Rejected(
                                        SessionActionResult.DatabaseError("Status sesi tidak valid")
                                    )
                                if (status == UserSessionStatus.ENDED) {
                                    return@Callable ResumePrecheck.Rejected(SessionActionResult.SessionAlreadyEnded)
                                }
                                when (
                                    val ctx = validateTargetContextSync(
                                        businessId = trimmedBusinessId,
                                        userId = session.userId,
                                        deviceId = trimmedDeviceId
                                    )
                                ) {
                                    is ContextValidation.Rejected -> ResumePrecheck.Rejected(ctx.result)
                                    is ContextValidation.Valid -> ResumePrecheck.Valid(ctx.user)
                                }
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ResumePrecheck.Rejected(
                            SessionActionResult.DatabaseError(
                                message = "Gagal membuka kembali sesi yang terkunci",
                                cause = e
                            )
                        )
                    }
                }

                if (snapshot is ResumePrecheck.Rejected) {
                    return@withContext snapshot.result
                }
                val targetUserEntity = (snapshot as ResumePrecheck.Valid).user

                coroutineContext.ensureActive()
                val pinFailure = verifyPinOutsideTransaction(pin, targetUserEntity)
                if (pinFailure != null) {
                    return@withContext pinFailure
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        val session = sessionDao.getSessionByIdSync(trimmedSessionId)
                                            ?: return@Callable SessionActionResult.SessionNotFound
                                        if (session.businessId != trimmedBusinessId || session.deviceId != trimmedDeviceId) {
                                            return@Callable SessionActionResult.TenantOrDeviceMismatch
                                        }
                                        val currentStatus = runCatching { UserSessionStatus.fromStorage(session.status) }.getOrNull()
                                            ?: return@Callable SessionActionResult.DatabaseError("Status sesi tidak valid")
                                        if (currentStatus == UserSessionStatus.ENDED) {
                                            return@Callable SessionActionResult.SessionAlreadyEnded
                                        }

                                        val ctx = validateTargetContextSync(
                                            businessId = trimmedBusinessId,
                                            userId = session.userId,
                                            deviceId = trimmedDeviceId
                                        )
                                        if (ctx is ContextValidation.Rejected) {
                                            return@Callable ctx.result
                                        }
                                        val validCtx = ctx as ContextValidation.Valid

                                        if (currentStatus == UserSessionStatus.LOCKED) {
                                            // Ensure no stale ACTIVE session exists on this device before unlocking
                                            val conflictingActive = sessionDao.getActiveSessionsOnDeviceSync(
                                                businessId = trimmedBusinessId,
                                                deviceId = trimmedDeviceId
                                            ).filter { it.id != session.id }
                                            val correlationId = if (conflictingActive.isNotEmpty()) uuidGenerator() else null
                                            if (conflictingActive.isNotEmpty()) {
                                                sessionDao.lockAllActiveSessionsOnDeviceSync(
                                                    businessId = trimmedBusinessId,
                                                    deviceId = trimmedDeviceId,
                                                    lockedAt = nowUtcMillis
                                                )
                                                conflictingActive.forEach { priorSession ->
                                                    recordSessionTransitionAuditSync(
                                                        businessId = trimmedBusinessId,
                                                        preferredActorUserId = validCtx.user.id,
                                                        action = AuditAction.SESSION_LOCKED,
                                                        sessionId = priorSession.id,
                                                        deviceId = priorSession.deviceId,
                                                        beforeStatus = UserSessionStatus.ACTIVE.name,
                                                        afterStatus = UserSessionStatus.LOCKED.name,
                                                        reason = "AUTO_LOCKED_ON_SESSION_RESUME",
                                                        correlationId = correlationId,
                                                        createdAt = nowUtcMillis
                                                    )
                                                }
                                            }
                                            val resumedRows = sessionDao.resumeLockedSessionSync(
                                                sessionId = session.id,
                                                businessId = trimmedBusinessId,
                                                nowUtcMillis = nowUtcMillis
                                            )
                                            if (resumedRows == 0) {
                                                return@Callable SessionActionResult.SessionAlreadyEnded
                                            }
                                            recordSessionTransitionAuditSync(
                                                businessId = trimmedBusinessId,
                                                preferredActorUserId = validCtx.user.id,
                                                action = AuditAction.SESSION_UNLOCKED,
                                                sessionId = session.id,
                                                deviceId = validCtx.device.id,
                                                beforeStatus = UserSessionStatus.LOCKED.name,
                                                afterStatus = UserSessionStatus.ACTIVE.name,
                                                reason = null,
                                                correlationId = correlationId,
                                                createdAt = nowUtcMillis
                                            )
                                        } else {
                                            // Already ACTIVE; check no other session conflict
                                            val active = sessionDao.getActiveSessionOnDeviceSync(trimmedBusinessId, trimmedDeviceId)
                                            if (active != null && active.id != session.id) {
                                                return@Callable SessionActionResult.ActiveSessionConflict
                                            }
                                        }

                                        userDao.updateLastLoginAtSync(
                                            userId = validCtx.user.id,
                                            businessId = trimmedBusinessId,
                                            lastLoginAt = nowUtcMillis
                                        )
                                        deviceDao.updateLastSeenSync(
                                            deviceId = trimmedDeviceId,
                                            businessId = trimmedBusinessId,
                                            lastSeenAt = nowUtcMillis
                                        )

                                        val updatedSession = sessionDao.getSessionByIdSync(session.id)
                                            ?: session.copy(
                                                status = UserSessionStatus.ACTIVE.name,
                                                lockedAt = null,
                                                lastActivityAt = nowUtcMillis
                                            )
                                        val updatedDevice = deviceDao.getDeviceByIdSync(trimmedDeviceId) ?: validCtx.device
                                        val updatedUser = userDao.getUserByIdSync(validCtx.user.id) ?: validCtx.user

                                        SessionActionResult.Active(
                                            session = updatedSession.toDomain(),
                                            user = updatedUser.toDomain(),
                                            device = updatedDevice.toDomain()
                                        )
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                syncMemorySessionAfterActivation(this, committedResult)
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal membuka kembali sesi yang terkunci",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun logoutSession(
        sessionId: String,
        businessId: String
    ): SessionActionResult {
        val trimmedSessionId = sessionId.trim()
        val trimmedBusinessId = businessId.trim()
        if (trimmedSessionId.isEmpty() || trimmedBusinessId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        val session = sessionDao.getSessionByIdSync(trimmedSessionId)
                                            ?: return@Callable SessionActionResult.SessionNotFound
                                        if (session.businessId != trimmedBusinessId) {
                                            return@Callable SessionActionResult.TenantOrDeviceMismatch
                                        }
                                        val status = runCatching { UserSessionStatus.fromStorage(session.status) }.getOrNull()
                                            ?: return@Callable SessionActionResult.DatabaseError("Status sesi tidak valid")
                                        if (status == UserSessionStatus.ENDED) {
                                            return@Callable SessionActionResult.Ended(session.toDomain())
                                        }
                                        val endedRows = sessionDao.endSessionSync(
                                            sessionId = session.id,
                                            businessId = trimmedBusinessId,
                                            endedAt = nowUtcMillis
                                        )
                                        if (endedRows > 0) {
                                            recordSessionTransitionAuditSync(
                                                businessId = trimmedBusinessId,
                                                preferredActorUserId = session.userId,
                                                action = AuditAction.SESSION_ENDED,
                                                sessionId = session.id,
                                                deviceId = session.deviceId,
                                                beforeStatus = status.name,
                                                afterStatus = UserSessionStatus.ENDED.name,
                                                reason = null,
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        }
                                        val ended = sessionDao.getSessionByIdSync(session.id)
                                            ?: session.copy(
                                                status = UserSessionStatus.ENDED.name,
                                                endedAt = nowUtcMillis
                                            )
                                        SessionActionResult.Ended(ended.toDomain())
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                if (committedResult is SessionActionResult.Ended) {
                                    clear()
                                }
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal mengakhiri sesi pengguna",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun switchUser(
        businessId: String,
        deviceId: String,
        targetUserId: String,
        pin: String
    ): SessionActionResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        val trimmedTargetUserId = targetUserId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty() || trimmedTargetUserId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }
        if (!pinHasher.isValidPinFormat(pin)) {
            return SessionActionResult.InvalidPinFormat
        }

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val precheck = databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        database.runInTransaction(
                            Callable {
                                validateTargetContextSync(
                                    businessId = trimmedBusinessId,
                                    userId = trimmedTargetUserId,
                                    deviceId = trimmedDeviceId
                                )
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ContextValidation.Rejected(
                            SessionActionResult.DatabaseError(
                                message = "Gagal mengganti sesi pengguna",
                                cause = e
                            )
                        )
                    }
                }
                if (precheck is ContextValidation.Rejected) {
                    return@withContext precheck.result
                }
                val targetUserEntity = (precheck as ContextValidation.Valid).user

                coroutineContext.ensureActive()
                val pinFailure = verifyPinOutsideTransaction(pin, targetUserEntity)
                if (pinFailure != null) {
                    return@withContext pinFailure
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        val newSessionId = uuidGenerator()
                        coroutineContext.ensureActive()
                        sessionStore.executeSerializedCommit(
                            block = {
                                database.runInTransaction(
                                    Callable {
                                        switchOrResumeUserSessionSync(
                                            businessId = trimmedBusinessId,
                                            targetUserId = trimmedTargetUserId,
                                            deviceId = trimmedDeviceId,
                                            fallbackNewSessionId = newSessionId,
                                            nowUtcMillis = nowUtcMillis
                                        )
                                    }
                                )
                            },
                            onCommit = { committedResult ->
                                syncMemorySessionAfterActivation(this, committedResult)
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SessionActionResult.DatabaseError(
                            message = "Gagal mengganti sesi pengguna",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun reconcileColdStartSessions(businessId: String) {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return
        if (sessionStore.getAuthenticatedSession() != null) return

        sessionMutex.withLock {
            withContext(ioDispatcher) {
                if (sessionStore.getAuthenticatedSession() == null) {
                    coroutineContext.ensureActive()
                    databaseOperationCoordinator.withDatabaseOperation {
                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()
                            sessionStore.executeSerializedCommit(
                                block = {
                                    if (sessionStore.getAuthenticatedSession() != null) return@executeSerializedCommit
                                    database.runInTransaction(
                                        Callable {
                                            val activeSessions = sessionDao.getActiveSessionsForBusinessSync(trimmedBusinessId)
                                            if (activeSessions.isNotEmpty()) {
                                                sessionDao.lockAllActiveSessionsForBusinessSync(
                                                    businessId = trimmedBusinessId,
                                                    lockedAt = nowUtcMillis
                                                )
                                                activeSessions.forEach { activeSession ->
                                                    recordSessionTransitionAuditSync(
                                                        businessId = trimmedBusinessId,
                                                        preferredActorUserId = null,
                                                        action = AuditAction.SESSION_LOCKED,
                                                        sessionId = activeSession.id,
                                                        deviceId = activeSession.deviceId,
                                                        beforeStatus = UserSessionStatus.ACTIVE.name,
                                                        afterStatus = UserSessionStatus.LOCKED.name,
                                                        reason = "COLD_START_RECONCILIATION",
                                                        correlationId = null,
                                                        createdAt = nowUtcMillis
                                                    )
                                                }
                                            }
                                        }
                                    )
                                },
                                onCommit = { }
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Preserve non-fatal cold-start reconciliation behavior on ordinary DB errors.
                        }
                    }
                }
            }
        }
    }

    override suspend fun recordUserActivity(sessionId: String, businessId: String) {
        val trimmedSessionId = sessionId.trim()
        val trimmedBusinessId = businessId.trim()
        if (trimmedSessionId.isEmpty() || trimmedBusinessId.isEmpty()) return
        withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    sessionDao.updateLastActivity(
                        sessionId = trimmedSessionId,
                        businessId = trimmedBusinessId,
                        lastActivityAt = utcTimeProvider()
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Best-effort activity tracking; ordinary DB errors remain non-fatal.
                }
            }
        }
    }

    override suspend fun validateCurrentSessionIntegrity(
        businessId: String,
        userId: String,
        deviceId: String,
        sessionId: String
    ): Boolean {
        val trimmedBusinessId = businessId.trim()
        val trimmedUserId = userId.trim()
        val trimmedDeviceId = deviceId.trim()
        val trimmedSessionId = sessionId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty() || trimmedDeviceId.isEmpty() || trimmedSessionId.isEmpty()) {
            return false
        }
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    database.runInTransaction(
                        Callable {
                            val ctx = validateTargetContextSync(
                                businessId = trimmedBusinessId,
                                userId = trimmedUserId,
                                deviceId = trimmedDeviceId
                            )
                            if (ctx !is ContextValidation.Valid) return@Callable false
                            val session = sessionDao.getSessionByIdSync(trimmedSessionId) ?: return@Callable false
                            session.businessId == trimmedBusinessId &&
                                session.userId == trimmedUserId &&
                                session.deviceId == trimmedDeviceId &&
                                runCatching { UserSessionStatus.fromStorage(session.status) }.getOrNull() == UserSessionStatus.ACTIVE
                        }
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            }
        }
    }

    override suspend fun getSessionById(sessionId: String): UserSession? {
        val trimmed = sessionId.trim()
        if (trimmed.isEmpty()) return null
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                sessionDao.getSessionById(trimmed)?.toDomain()
            }
        }
    }

    override suspend fun getActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): UserSession? {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) return null
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                sessionDao.getActiveSessionOnDevice(trimmedBusinessId, trimmedDeviceId)?.toDomain()
            }
        }
    }

    override suspend fun getLatestNonEndedSession(
        businessId: String,
        deviceId: String
    ): UserSession? {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) return null
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                sessionDao.getLatestNonEndedSessionOnDevice(trimmedBusinessId, trimmedDeviceId)?.toDomain()
            }
        }
    }

    override suspend fun getActiveUsersForBusiness(businessId: String): List<User> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return emptyList()
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                userDao.getActiveUsersByBusiness(trimmedBusinessId).map { it.toDomain() }
            }
        }
    }

    override suspend fun getSessionsForBusiness(businessId: String): List<UserSession> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return emptyList()
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                sessionDao.getSessionsForBusiness(trimmedBusinessId).map { it.toDomain() }
            }
        }
    }

    override fun observeActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): Flow<UserSession?> {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) return flowOf(null)
        return databaseOperationCoordinator.observeDatabaseFlow {
            sessionDao.observeActiveSessionOnDevice(trimmedBusinessId, trimmedDeviceId)
                .map { it?.toDomain() }
        }.flowOn(ioDispatcher)
    }

    override fun observeSessionsForBusiness(businessId: String): Flow<List<UserSession>> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return flowOf(emptyList())
        return databaseOperationCoordinator.observeDatabaseFlow {
            sessionDao.observeSessionsForBusiness(trimmedBusinessId)
                .map { entities -> entities.map { it.toDomain() } }
        }.flowOn(ioDispatcher)
    }

    private fun activateNewSessionSync(
        businessId: String,
        userId: String,
        deviceId: String,
        newSessionId: String,
        nowUtcMillis: Long
    ): SessionActionResult {
        val ctx = validateTargetContextSync(
            businessId = businessId,
            userId = userId,
            deviceId = deviceId
        )
        if (ctx is ContextValidation.Rejected) {
            return ctx.result
        }
        val valid = ctx as ContextValidation.Valid

        // Lock any existing ACTIVE session on this device (ACTIVE -> LOCKED, never ENDED)
        val priorActiveSessions = sessionDao.getActiveSessionsOnDeviceSync(
            businessId = businessId,
            deviceId = deviceId
        )
        val correlationId = if (priorActiveSessions.isNotEmpty()) uuidGenerator() else null
        if (priorActiveSessions.isNotEmpty()) {
            sessionDao.lockAllActiveSessionsOnDeviceSync(
                businessId = businessId,
                deviceId = deviceId,
                lockedAt = nowUtcMillis
            )
            priorActiveSessions.forEach { priorSession ->
                recordSessionTransitionAuditSync(
                    businessId = businessId,
                    preferredActorUserId = valid.user.id,
                    action = AuditAction.SESSION_LOCKED,
                    sessionId = priorSession.id,
                    deviceId = priorSession.deviceId,
                    beforeStatus = UserSessionStatus.ACTIVE.name,
                    afterStatus = UserSessionStatus.LOCKED.name,
                    reason = "REPLACED_BY_NEW_SESSION",
                    correlationId = correlationId,
                    createdAt = nowUtcMillis
                )
            }
        }

        val newSessionEntity = UserSessionEntity(
            id = newSessionId,
            businessId = businessId,
            userId = valid.user.id,
            deviceId = valid.device.id,
            startedAt = nowUtcMillis,
            lastActivityAt = nowUtcMillis,
            lockedAt = null,
            endedAt = null,
            status = UserSessionStatus.ACTIVE.name
        )
        sessionDao.insertSync(newSessionEntity)

        auditLogDao.insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = businessId,
                actorUserId = valid.user.id,
                actorType = AuditActorType.USER.name,
                action = AuditAction.SESSION_STARTED,
                entityType = AuditEntityType.USER_SESSION,
                entityId = newSessionEntity.id,
                beforeData = null,
                afterData = AuditPayloadSerializer.serializeForAction(
                    action = AuditAction.SESSION_STARTED,
                    fields = mapOf(
                        "session_id" to newSessionEntity.id,
                        "user_id" to newSessionEntity.userId,
                        "device_id" to newSessionEntity.deviceId,
                        "status" to newSessionEntity.status
                    )
                ),
                reason = null,
                deviceId = valid.device.id,
                correlationId = correlationId,
                createdAt = nowUtcMillis
            )
        )

        userDao.updateLastLoginAtSync(
            userId = valid.user.id,
            businessId = businessId,
            lastLoginAt = nowUtcMillis
        )
        deviceDao.updateLastSeenSync(
            deviceId = valid.device.id,
            businessId = businessId,
            lastSeenAt = nowUtcMillis
        )

        val refreshedUser = userDao.getUserByIdSync(valid.user.id) ?: valid.user
        val refreshedDevice = deviceDao.getDeviceByIdSync(valid.device.id) ?: valid.device

        return SessionActionResult.Active(
            session = newSessionEntity.toDomain(),
            user = refreshedUser.toDomain(),
            device = refreshedDevice.toDomain()
        )
    }

    private fun switchOrResumeUserSessionSync(
        businessId: String,
        targetUserId: String,
        deviceId: String,
        fallbackNewSessionId: String,
        nowUtcMillis: Long
    ): SessionActionResult {
        val ctx = validateTargetContextSync(
            businessId = businessId,
            userId = targetUserId,
            deviceId = deviceId
        )
        if (ctx is ContextValidation.Rejected) {
            return ctx.result
        }
        val valid = ctx as ContextValidation.Valid
        val correlationId = uuidGenerator()

        // Lock any existing ACTIVE session on this device (ACTIVE -> LOCKED, never ENDED)
        val priorActiveSessions = sessionDao.getActiveSessionsOnDeviceSync(
            businessId = businessId,
            deviceId = deviceId
        )
        val primaryPriorSession = priorActiveSessions.firstOrNull()
        if (priorActiveSessions.isNotEmpty()) {
            sessionDao.lockAllActiveSessionsOnDeviceSync(
                businessId = businessId,
                deviceId = deviceId,
                lockedAt = nowUtcMillis
            )
            priorActiveSessions.forEach { priorSession ->
                recordSessionTransitionAuditSync(
                    businessId = businessId,
                    preferredActorUserId = valid.user.id,
                    action = AuditAction.SESSION_LOCKED,
                    sessionId = priorSession.id,
                    deviceId = priorSession.deviceId,
                    beforeStatus = UserSessionStatus.ACTIVE.name,
                    afterStatus = UserSessionStatus.LOCKED.name,
                    reason = "USER_SWITCH",
                    correlationId = correlationId,
                    createdAt = nowUtcMillis
                )
            }
        }

        val existingLocked = sessionDao.getLatestLockedSessionForUserOnDeviceSync(
            businessId = businessId,
            userId = valid.user.id,
            deviceId = valid.device.id
        )

        val resumedEntity = if (
            existingLocked != null &&
            existingLocked.status == UserSessionStatus.LOCKED.name &&
            existingLocked.endedAt == null
        ) {
            val resumedRows = sessionDao.resumeLockedSessionSync(
                sessionId = existingLocked.id,
                businessId = businessId,
                nowUtcMillis = nowUtcMillis
            )
            if (resumedRows > 0) {
                sessionDao.getSessionByIdSync(existingLocked.id) ?: existingLocked.copy(
                    status = UserSessionStatus.ACTIVE.name,
                    lockedAt = null,
                    lastActivityAt = nowUtcMillis
                )
            } else {
                null
            }
        } else {
            null
        }

        val activeSessionEntity = if (resumedEntity != null) {
            recordSessionTransitionAuditSync(
                businessId = businessId,
                preferredActorUserId = valid.user.id,
                action = AuditAction.SESSION_UNLOCKED,
                sessionId = resumedEntity.id,
                deviceId = valid.device.id,
                beforeStatus = UserSessionStatus.LOCKED.name,
                afterStatus = UserSessionStatus.ACTIVE.name,
                reason = "USER_SWITCH",
                correlationId = correlationId,
                createdAt = nowUtcMillis
            )
            resumedEntity
        } else {
            val newEntity = UserSessionEntity(
                id = fallbackNewSessionId,
                businessId = businessId,
                userId = valid.user.id,
                deviceId = valid.device.id,
                startedAt = nowUtcMillis,
                lastActivityAt = nowUtcMillis,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
            sessionDao.insertSync(newEntity)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = businessId,
                    actorUserId = valid.user.id,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.SESSION_STARTED,
                    entityType = AuditEntityType.USER_SESSION,
                    entityId = newEntity.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.SESSION_STARTED,
                        fields = mapOf(
                            "session_id" to newEntity.id,
                            "user_id" to newEntity.userId,
                            "device_id" to newEntity.deviceId,
                            "status" to newEntity.status
                        )
                    ),
                    reason = "USER_SWITCH",
                    deviceId = valid.device.id,
                    correlationId = correlationId,
                    createdAt = nowUtcMillis
                )
            )
            newEntity
        }

        auditLogDao.insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = businessId,
                actorUserId = valid.user.id,
                actorType = AuditActorType.USER.name,
                action = AuditAction.USER_SWITCHED,
                entityType = AuditEntityType.USER_SESSION,
                entityId = activeSessionEntity.id,
                beforeData = AuditPayloadSerializer.serializeForAction(
                    action = AuditAction.USER_SWITCHED,
                    fields = mapOf(
                        "previous_session_id" to primaryPriorSession?.id,
                        "previous_user_id" to primaryPriorSession?.userId,
                        "device_id" to valid.device.id
                    )
                ),
                afterData = AuditPayloadSerializer.serializeForAction(
                    action = AuditAction.USER_SWITCHED,
                    fields = mapOf(
                        "new_session_id" to activeSessionEntity.id,
                        "new_user_id" to valid.user.id,
                        "device_id" to valid.device.id
                    )
                ),
                reason = null,
                deviceId = valid.device.id,
                correlationId = correlationId,
                createdAt = nowUtcMillis
            )
        )

        userDao.updateLastLoginAtSync(
            userId = valid.user.id,
            businessId = businessId,
            lastLoginAt = nowUtcMillis
        )
        deviceDao.updateLastSeenSync(
            deviceId = valid.device.id,
            businessId = businessId,
            lastSeenAt = nowUtcMillis
        )

        val refreshedUser = userDao.getUserByIdSync(valid.user.id) ?: valid.user
        val refreshedDevice = deviceDao.getDeviceByIdSync(valid.device.id) ?: valid.device

        return SessionActionResult.Active(
            session = activeSessionEntity.toDomain(),
            user = refreshedUser.toDomain(),
            device = refreshedDevice.toDomain()
        )
    }

    private fun recordSessionTransitionAuditSync(
        businessId: String,
        preferredActorUserId: String?,
        action: String,
        sessionId: String,
        deviceId: String,
        beforeStatus: String,
        afterStatus: String,
        reason: String?,
        correlationId: String?,
        createdAt: Long
    ) {
        val (actorType, actorUserId) = resolveSessionActorSync(businessId, preferredActorUserId)
        auditLogDao.insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = businessId,
                actorUserId = actorUserId,
                actorType = actorType.name,
                action = action,
                entityType = AuditEntityType.USER_SESSION,
                entityId = sessionId,
                beforeData = AuditPayloadSerializer.serializeForAction(
                    action = action,
                    fields = mapOf("status" to beforeStatus)
                ),
                afterData = AuditPayloadSerializer.serializeForAction(
                    action = action,
                    fields = mapOf(
                        "status" to afterStatus,
                        "device_id" to deviceId
                    )
                ),
                reason = reason,
                deviceId = deviceId,
                correlationId = correlationId,
                createdAt = createdAt
            )
        )
    }

    private fun resolveSessionActorSync(
        businessId: String,
        preferredActorUserId: String?
    ): Pair<AuditActorType, String?> {
        val trimmedId = preferredActorUserId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return AuditActorType.SYSTEM to null
        val user = userDao.getUserByIdSync(trimmedId) ?: return AuditActorType.SYSTEM to null
        val userStatus = runCatching { UserStatus.fromStorage(user.status) }.getOrNull()
        return if (user.businessId == businessId && userStatus == UserStatus.ACTIVE) {
            AuditActorType.USER to user.id
        } else {
            AuditActorType.SYSTEM to null
        }
    }

    private fun validateTargetContextSync(
        businessId: String,
        userId: String,
        deviceId: String
    ): ContextValidation {
        val business = businessDao.getBusinessByIdSync(businessId)
            ?: return ContextValidation.Rejected(SessionActionResult.BusinessNotFound)
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return ContextValidation.Rejected(SessionActionResult.BusinessInactive)
        }

        val device = deviceDao.getDeviceByIdSync(deviceId)
            ?: return ContextValidation.Rejected(SessionActionResult.DeviceNotFound)
        if (device.businessId != business.id) {
            return ContextValidation.Rejected(SessionActionResult.TenantOrDeviceMismatch)
        }
        val deviceStatus = runCatching { DeviceStatus.fromStorage(device.status) }.getOrNull()
        if (deviceStatus != DeviceStatus.ACTIVE) {
            return ContextValidation.Rejected(SessionActionResult.DeviceNotActive)
        }

        val user = userDao.getUserByIdSync(userId)
            ?: return ContextValidation.Rejected(SessionActionResult.UserNotFound)
        if (user.businessId != business.id) {
            return ContextValidation.Rejected(SessionActionResult.TenantOrDeviceMismatch)
        }
        val userStatus = runCatching { UserStatus.fromStorage(user.status) }.getOrNull()
        if (userStatus != UserStatus.ACTIVE) {
            return ContextValidation.Rejected(SessionActionResult.UserInactive)
        }

        return ContextValidation.Valid(user = user, device = device)
    }

    private fun verifyPinOutsideTransaction(
        pin: String,
        userEntity: UserEntity
    ): SessionActionResult? {
        return when (
            pinHasher.verifyPin(
                pin = pin,
                storedPinHash = userEntity.pinHash,
                storedPinSalt = userEntity.pinSalt
            )
        ) {
            PinHashVerificationOutcome.Match -> null
            PinHashVerificationOutcome.Mismatch -> SessionActionResult.InvalidCredentials
            PinHashVerificationOutcome.ReauthenticationUpgradeRequired ->
                SessionActionResult.ReauthenticationUpgradeRequired
            PinHashVerificationOutcome.UnrecognizedFormat ->
                SessionActionResult.UnrecognizedHashFormat
        }
    }

    private fun syncMemorySessionAfterActivation(
        scope: ProcessAuthSessionStore.SessionTransitionScope,
        result: SessionActionResult
    ) {
        if (result is SessionActionResult.Active) {
            scope.markAuthenticated(
                businessId = result.session.businessId,
                userId = result.user.id,
                role = result.user.role,
                userSessionId = result.session.id,
                deviceId = result.device.id
            )
        }
    }

    private sealed interface ContextValidation {
        data class Valid(
            val user: UserEntity,
            val device: RegisteredDeviceEntity
        ) : ContextValidation

        data class Rejected(val result: SessionActionResult) : ContextValidation
    }

    private sealed interface ResumePrecheck {
        data class Valid(val user: UserEntity) : ResumePrecheck
        data class Rejected(val result: SessionActionResult) : ResumePrecheck
    }

    private fun UserSessionEntity.toDomain(): UserSession {
        return UserSession(
            id = id,
            businessId = businessId,
            userId = userId,
            deviceId = deviceId,
            startedAt = startedAt,
            lastActivityAt = lastActivityAt,
            lockedAt = lockedAt,
            endedAt = endedAt,
            status = UserSessionStatus.fromStorage(status)
        )
    }

    private fun UserEntity.toDomain(): User {
        return User(
            id = id,
            businessId = businessId,
            displayName = displayName,
            phone = phone,
            role = UserRole.fromStorage(role),
            status = UserStatus.fromStorage(status),
            createdAt = createdAt,
            lastLoginAt = lastLoginAt,
            mustChangePin = mustChangePin == 1
        )
    }

    private fun RegisteredDeviceEntity.toDomain(): RegisteredDevice {
        return RegisteredDevice(
            id = id,
            businessId = businessId,
            deviceName = deviceName,
            deviceType = DeviceType.fromStorage(deviceType),
            appInstallationId = appInstallationId,
            centralDeviceId = centralDeviceId,
            isPrimary = isPrimary == 1,
            status = DeviceStatus.fromStorage(status),
            registeredAt = registeredAt,
            lastSeenAt = lastSeenAt
        )
    }
}

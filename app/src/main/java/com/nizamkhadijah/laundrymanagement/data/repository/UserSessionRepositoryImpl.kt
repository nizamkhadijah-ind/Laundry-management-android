package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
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
import com.nizamkhadijah.laundrymanagement.domain.security.PinHashVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class UserSessionRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val pinHasher: PinHasher = PinHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : UserSessionRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val deviceDao = database.registeredDeviceDao()
    private val sessionDao = database.userSessionDao()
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
                try {
                    val nowUtcMillis = utcTimeProvider()
                    val newSessionId = uuidGenerator()
                    val result = database.runInTransaction(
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
                    syncMemorySessionAfterActivation(result)
                    result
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
                try {
                    val precheckFailureOrUser = database.runInTransaction(
                        Callable {
                            validateTargetContextSync(
                                businessId = trimmedBusinessId,
                                userId = trimmedUserId,
                                deviceId = trimmedDeviceId
                            )
                        }
                    )
                    if (precheckFailureOrUser is ContextValidation.Rejected) {
                        return@withContext precheckFailureOrUser.result
                    }
                    val targetUserEntity = (precheckFailureOrUser as ContextValidation.Valid).user

                    val pinFailure = verifyPinOutsideTransaction(pin, targetUserEntity)
                    if (pinFailure != null) {
                        return@withContext pinFailure
                    }

                    // Invalidate any prior in-memory lease before committing the new session.
                    sessionStore.clear()

                    val nowUtcMillis = utcTimeProvider()
                    val newSessionId = uuidGenerator()
                    val result = database.runInTransaction(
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
                    syncMemorySessionAfterActivation(result)
                    result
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

    override suspend fun lockSession(
        sessionId: String,
        businessId: String
    ): SessionActionResult {
        val trimmedSessionId = sessionId.trim()
        val trimmedBusinessId = businessId.trim()
        if (trimmedSessionId.isEmpty() || trimmedBusinessId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        // Immediately clear process auth store so no privileged mutations can commit under old session.
        sessionStore.clear()

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    val nowUtcMillis = utcTimeProvider()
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
                                    sessionDao.lockActiveSessionSync(
                                        sessionId = session.id,
                                        businessId = trimmedBusinessId,
                                        lockedAt = nowUtcMillis
                                    )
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

    override suspend fun lockActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): SessionActionResult? {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        sessionStore.clear()

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    val nowUtcMillis = utcTimeProvider()
                    database.runInTransaction(
                        Callable {
                            val active = sessionDao.getActiveSessionOnDeviceSync(
                                businessId = trimmedBusinessId,
                                deviceId = trimmedDeviceId
                            ) ?: return@Callable null

                            sessionDao.lockActiveSessionSync(
                                sessionId = active.id,
                                businessId = trimmedBusinessId,
                                lockedAt = nowUtcMillis
                            )
                            val updated = sessionDao.getSessionByIdSync(active.id)
                                ?: active.copy(
                                    status = UserSessionStatus.LOCKED.name,
                                    lockedAt = nowUtcMillis
                                )
                            SessionActionResult.Locked(updated.toDomain())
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
                try {
                    val snapshot = database.runInTransaction(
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

                    if (snapshot is ResumePrecheck.Rejected) {
                        return@withContext snapshot.result
                    }
                    val targetUserEntity = (snapshot as ResumePrecheck.Valid).user

                    val pinFailure = verifyPinOutsideTransaction(pin, targetUserEntity)
                    if (pinFailure != null) {
                        return@withContext pinFailure
                    }

                    val nowUtcMillis = utcTimeProvider()
                    val result = database.runInTransaction(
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
                                sessionDao.lockAllActiveSessionsOnDeviceSync(
                                    businessId = trimmedBusinessId,
                                    deviceId = trimmedDeviceId,
                                    lockedAt = nowUtcMillis
                                )
                                val resumedRows = sessionDao.resumeLockedSessionSync(
                                    sessionId = session.id,
                                    businessId = trimmedBusinessId,
                                    nowUtcMillis = nowUtcMillis
                                )
                                if (resumedRows == 0) {
                                    return@Callable SessionActionResult.SessionAlreadyEnded
                                }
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
                    syncMemorySessionAfterActivation(result)
                    result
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

    override suspend fun logoutSession(
        sessionId: String,
        businessId: String
    ): SessionActionResult {
        val trimmedSessionId = sessionId.trim()
        val trimmedBusinessId = businessId.trim()
        if (trimmedSessionId.isEmpty() || trimmedBusinessId.isEmpty()) {
            return SessionActionResult.InvalidInput
        }

        // Clear process auth immediately so no lease survives logout.
        sessionStore.clear()

        return sessionMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    val nowUtcMillis = utcTimeProvider()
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
                            sessionDao.endSessionSync(
                                sessionId = session.id,
                                businessId = trimmedBusinessId,
                                endedAt = nowUtcMillis
                            )
                            val ended = sessionDao.getSessionByIdSync(session.id)
                                ?: session.copy(
                                    status = UserSessionStatus.ENDED.name,
                                    endedAt = nowUtcMillis
                                )
                            SessionActionResult.Ended(ended.toDomain())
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
                try {
                    val precheck = database.runInTransaction(
                        Callable {
                            validateTargetContextSync(
                                businessId = trimmedBusinessId,
                                userId = trimmedTargetUserId,
                                deviceId = trimmedDeviceId
                            )
                        }
                    )
                    if (precheck is ContextValidation.Rejected) {
                        return@withContext precheck.result
                    }
                    val targetUserEntity = (precheck as ContextValidation.Valid).user

                    val pinFailure = verifyPinOutsideTransaction(pin, targetUserEntity)
                    if (pinFailure != null) {
                        return@withContext pinFailure
                    }

                    // Immediately invalidate prior user's in-memory session & leases before switch commit.
                    sessionStore.clear()

                    val nowUtcMillis = utcTimeProvider()
                    val newSessionId = uuidGenerator()
                    val result = database.runInTransaction(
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
                    syncMemorySessionAfterActivation(result)
                    result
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

    override suspend fun reconcileColdStartSessions(businessId: String) {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return
        if (sessionStore.getAuthenticatedSession() != null) return

        sessionMutex.withLock {
            withContext(ioDispatcher) {
                if (sessionStore.getAuthenticatedSession() == null) {
                    runCatching {
                        sessionDao.lockAllActiveSessionsForBusiness(
                            businessId = trimmedBusinessId,
                            lockedAt = utcTimeProvider()
                        )
                    }.onFailure { throwable ->
                        if (throwable is CancellationException) throw throwable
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
            runCatching {
                sessionDao.updateLastActivity(
                    sessionId = trimmedSessionId,
                    businessId = trimmedBusinessId,
                    lastActivityAt = utcTimeProvider()
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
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

    override suspend fun getSessionById(sessionId: String): UserSession? {
        val trimmed = sessionId.trim()
        if (trimmed.isEmpty()) return null
        return withContext(ioDispatcher) {
            sessionDao.getSessionById(trimmed)?.toDomain()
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
            sessionDao.getActiveSessionOnDevice(trimmedBusinessId, trimmedDeviceId)?.toDomain()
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
            sessionDao.getLatestNonEndedSessionOnDevice(trimmedBusinessId, trimmedDeviceId)?.toDomain()
        }
    }

    override suspend fun getActiveUsersForBusiness(businessId: String): List<User> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return emptyList()
        return withContext(ioDispatcher) {
            userDao.getActiveUsersByBusiness(trimmedBusinessId).map { it.toDomain() }
        }
    }

    override suspend fun getSessionsForBusiness(businessId: String): List<UserSession> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return emptyList()
        return withContext(ioDispatcher) {
            sessionDao.getSessionsForBusiness(trimmedBusinessId).map { it.toDomain() }
        }
    }

    override fun observeActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): Flow<UserSession?> {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) return flowOf(null)
        return sessionDao.observeActiveSessionOnDevice(trimmedBusinessId, trimmedDeviceId)
            .map { it?.toDomain() }
            .flowOn(ioDispatcher)
    }

    override fun observeSessionsForBusiness(businessId: String): Flow<List<UserSession>> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return flowOf(emptyList())
        return sessionDao.observeSessionsForBusiness(trimmedBusinessId)
            .map { entities -> entities.map { it.toDomain() } }
            .flowOn(ioDispatcher)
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
        sessionDao.lockAllActiveSessionsOnDeviceSync(
            businessId = businessId,
            deviceId = deviceId,
            lockedAt = nowUtcMillis
        )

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

        // Lock any existing ACTIVE session on this device (ACTIVE -> LOCKED, never ENDED)
        sessionDao.lockAllActiveSessionsOnDeviceSync(
            businessId = businessId,
            deviceId = deviceId,
            lockedAt = nowUtcMillis
        )

        val existingLocked = sessionDao.getLatestLockedSessionForUserOnDeviceSync(
            businessId = businessId,
            userId = valid.user.id,
            deviceId = valid.device.id
        )

        val activeSessionEntity = if (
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
        } ?: UserSessionEntity(
            id = fallbackNewSessionId,
            businessId = businessId,
            userId = valid.user.id,
            deviceId = valid.device.id,
            startedAt = nowUtcMillis,
            lastActivityAt = nowUtcMillis,
            lockedAt = null,
            endedAt = null,
            status = UserSessionStatus.ACTIVE.name
        ).also { newEntity ->
            sessionDao.insertSync(newEntity)
        }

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

    private fun syncMemorySessionAfterActivation(result: SessionActionResult) {
        if (result is SessionActionResult.Active) {
            sessionStore.markAuthenticated(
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

package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSecuritySettingsEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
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

class SecuritySettingsRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : SecuritySettingsRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val settingsDao = database.businessSecuritySettingsDao()
    private val writeMutex = Mutex()

    override suspend fun getAutoLockSettings(businessId: String): AutoLockSettings {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return AutoLockSettings()
        return withContext(ioDispatcher) {
            settingsDao.getByBusinessId(trimmed)?.toDomain() ?: AutoLockSettings()
        }
    }

    override fun observeAutoLockSettings(businessId: String): Flow<AutoLockSettings> {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return flowOf(AutoLockSettings())
        return settingsDao.observeByBusinessId(trimmed)
            .map { entity -> entity?.toDomain() ?: AutoLockSettings() }
            .flowOn(ioDispatcher)
    }

    override suspend fun updateIdleAutoLock(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettingsResult {
        return updateSetting(businessId) { existing, validBusinessId, nowUtcMillis ->
            BusinessSecuritySettingsEntity(
                businessId = validBusinessId,
                idleTimeout = option.name,
                backgroundTimeout = existing?.backgroundTimeout
                    ?: AutoLockDurationOption.FIVE_MINUTES.name,
                updatedAt = nowUtcMillis
            )
        }
    }

    override suspend fun updateBackgroundAutoLock(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettingsResult {
        return updateSetting(businessId) { existing, validBusinessId, nowUtcMillis ->
            BusinessSecuritySettingsEntity(
                businessId = validBusinessId,
                idleTimeout = existing?.idleTimeout
                    ?: AutoLockDurationOption.FIVE_MINUTES.name,
                backgroundTimeout = option.name,
                updatedAt = nowUtcMillis
            )
        }
    }

    private suspend fun updateSetting(
        businessId: String,
        buildUpdatedEntity: (
            existing: BusinessSecuritySettingsEntity?,
            validBusinessId: String,
            nowUtcMillis: Long
        ) -> BusinessSecuritySettingsEntity
    ): AutoLockSettingsResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return AutoLockSettingsResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return AutoLockSettingsResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return AutoLockSettingsResult.InvalidSession
            }

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withContext reason.toRejection()
                    }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()

                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
                                            ?: return@Callable AutoLockSettingsResult.InvalidSession
                                        val businessStatus = runCatching {
                                            BusinessStatus.fromStorage(business.businessStatus)
                                        }.getOrNull()
                                        if (businessStatus != BusinessStatus.ACTIVE) {
                                            return@Callable AutoLockSettingsResult.InvalidSession
                                        }
                                        if (business.id != trimmedBusinessId) {
                                            return@Callable AutoLockSettingsResult.TenantMismatch
                                        }

                                        val actor = userDao.getUserByIdSync(sessionActorId)
                                            ?: return@Callable AutoLockSettingsResult.ActorNotActiveOwner
                                        if (actor.businessId != business.id) {
                                            return@Callable AutoLockSettingsResult.InvalidSession
                                        }
                                        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
                                        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
                                        if (role != UserRole.OWNER || status != UserStatus.ACTIVE) {
                                            return@Callable AutoLockSettingsResult.ActorNotActiveOwner
                                        }

                                        val boundUserSessionId = session.userSessionId?.trim()
                                        if (boundUserSessionId != null) {
                                            if (boundUserSessionId.isEmpty()) {
                                                return@Callable AutoLockSettingsResult.InvalidSession
                                            }
                                            val dbSession = userSessionDao.getSessionByIdSync(boundUserSessionId)
                                                ?: return@Callable AutoLockSettingsResult.InvalidSession
                                            val dbSessionStatus = runCatching {
                                                UserSessionStatus.fromStorage(dbSession.status)
                                            }.getOrNull()
                                            if (dbSession.businessId != business.id ||
                                                dbSession.userId != actor.id ||
                                                dbSessionStatus != UserSessionStatus.ACTIVE
                                            ) {
                                                return@Callable AutoLockSettingsResult.InvalidSession
                                            }
                                        }

                                        val existing = settingsDao.getByBusinessIdSync(business.id)
                                        val updatedEntity = buildUpdatedEntity(existing, business.id, nowUtcMillis)
                                        if (existing == null) {
                                            settingsDao.insertSync(updatedEntity)
                                        } else {
                                            settingsDao.updateSync(updatedEntity)
                                        }
                                        AutoLockSettingsResult.Success(updatedEntity.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AutoLockSettingsResult.StorageError(
                            message = "Gagal menyimpan pengaturan auto-lock",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun BusinessSecuritySettingsEntity.toDomain(): AutoLockSettings {
        return AutoLockSettings(
            idleTimeout = AutoLockDurationOption.fromStorage(idleTimeout),
            backgroundTimeout = AutoLockDurationOption.fromStorage(backgroundTimeout)
        )
    }

    private fun SessionInvalidationReason.toRejection(): AutoLockSettingsResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AutoLockSettingsResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AutoLockSettingsResult.InvalidSession
        }
    }
}

package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SecurityLockSettingsStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SecuritySettingsRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val settingsStore: SecurityLockSettingsStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : SecuritySettingsRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val writeMutex = Mutex()

    override suspend fun getAutoLockSettings(businessId: String): AutoLockSettings {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return AutoLockSettings()
        return withContext(ioDispatcher) {
            settingsStore.getSettings(trimmed)
        }
    }

    override fun observeAutoLockSettings(businessId: String): Flow<AutoLockSettings> {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return flowOf(AutoLockSettings())
        return settingsStore.observeSettings(trimmed).flowOn(ioDispatcher)
    }

    override suspend fun updateIdleAutoLock(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettingsResult {
        return updateSetting(businessId) { validBusinessId ->
            settingsStore.updateIdleTimeout(validBusinessId, option)
        }
    }

    override suspend fun updateBackgroundAutoLock(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettingsResult {
        return updateSetting(businessId) { validBusinessId ->
            settingsStore.updateBackgroundTimeout(validBusinessId, option)
        }
    }

    private suspend fun updateSetting(
        businessId: String,
        persist: suspend (String) -> AutoLockSettings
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
                        val dbCheck = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val business = businessDao.getBusinessByIdSync(sessionBusinessId)
                                        ?: return@Callable AutoLockSettingsResult.InvalidSession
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
                                    null
                                }
                            )
                        }

                        when (dbCheck) {
                            is LeaseExecutionResult.Invalidated -> return@withContext dbCheck.reason.toRejection()
                            is LeaseExecutionResult.Executed -> {
                                dbCheck.value?.let { rejection -> return@withContext rejection }
                            }
                        }

                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withContext reason.toRejection()
                        }

                        val saved = persist(trimmedBusinessId)
                        AutoLockSettingsResult.Success(saved)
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

    private fun SessionInvalidationReason.toRejection(): AutoLockSettingsResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AutoLockSettingsResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AutoLockSettingsResult.InvalidSession
        }
    }
}

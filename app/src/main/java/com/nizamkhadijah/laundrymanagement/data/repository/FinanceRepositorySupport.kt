package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserSessionDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceActor
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Package-sealed capability witness restricting Domain D finance DAO writes
 * strictly to authorized finance repositories inside `data.repository`.
 */
@RepositoryOnlyFinanceDaoWrite
sealed interface DomainDFinanceDaoWriteAccess

@OptIn(RepositoryOnlyFinanceDaoWrite::class)
private object RepoFinanceWriteAccess : DomainDFinanceDaoWriteAccess

internal object FinanceDaoWriteGuard {
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal val access: DomainDFinanceDaoWriteAccess = RepoFinanceWriteAccess

    @RepositoryOnlyFinanceDaoWrite
    internal fun isAuthorized(candidate: DomainDFinanceDaoWriteAccess): Boolean =
        candidate === RepoFinanceWriteAccess
}

internal enum class FinanceAccessPolicy {
    OWNER_ONLY,
    AUTHENTICATED_MEMBER,
    RECEIVE_PAYMENT_OR_OWNER,
    REFUND_REQUEST_OR_OWNER
}

internal class FinanceMutationAbortException(
    val failure: FinanceMutationResult<Nothing>
) : RuntimeException("Finance mutation aborted")

internal sealed interface FinanceAuthOutcome {
    data class Authorized(val actor: FinanceActor) : FinanceAuthOutcome
    data class Denied(val reason: FinanceAuthFailureReason, val message: String) : FinanceAuthOutcome
}

/**
 * Strict fail-closed authorization check for all M5 finance repositories.
 * Unlike legacy payment test paths, this strictly requires a non-blank ACTIVE `user_sessions`
 * record matching both `business_id` and `user_id`.
 */
internal class FinanceAuthorizationSupport(
    private val businessDao: BusinessDao,
    private val userDao: UserDao,
    private val userPermissionDao: UserPermissionDao,
    private val userSessionDao: UserSessionDao
) {
    fun authorizeSync(
        session: AuthenticatedOwnerSession,
        requestedBusinessId: String?,
        policy: FinanceAccessPolicy
    ): FinanceAuthOutcome {
        val sessionBusinessId = session.businessId.trim()
        val sessionUserId = session.ownerId.trim()
        val sessionRecordId = session.userSessionId?.trim().orEmpty()
        if (sessionBusinessId.isEmpty() || sessionUserId.isEmpty() || sessionRecordId.isEmpty()) {
            return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Sesi login aktif tidak valid. Silakan masuk kembali."
            )
        }
        val reqBusiness = requestedBusinessId?.trim()
        if (!reqBusiness.isNullOrEmpty() && reqBusiness != sessionBusinessId) {
            return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.TENANT_MISMATCH,
                "Bisnis permintaan tidak sesuai dengan sesi aktif."
            )
        }
        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Data bisnis tidak ditemukan."
            )
        if (runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull() != BusinessStatus.ACTIVE) {
            return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Status bisnis tidak aktif."
            )
        }
        val user = userDao.getUserByIdSync(sessionUserId)
            ?: return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Akun pengguna tidak ditemukan."
            )
        if (user.businessId != business.id) {
            return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.TENANT_MISMATCH,
                "Akun pengguna tidak berada pada bisnis ini."
            )
        }
        if (runCatching { UserStatus.fromStorage(user.status) }.getOrNull() != UserStatus.ACTIVE) {
            return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INACTIVE_USER,
                "Akun pengguna tidak aktif."
            )
        }
        val storedSession = userSessionDao.getSessionByIdSync(sessionRecordId)
            ?: return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Sesi login tidak ditemukan pada perangkat."
            )
        val storedStatus = runCatching { UserSessionStatus.fromStorage(storedSession.status) }.getOrNull()
        if (storedSession.businessId != business.id ||
            storedSession.userId != user.id ||
            storedStatus != UserSessionStatus.ACTIVE
        ) {
            return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Sesi login sedang terkunci atau sudah berakhir."
            )
        }
        val role = runCatching { UserRole.fromStorage(user.role) }.getOrNull()
            ?: return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.INVALID_SESSION,
                "Peran pengguna tidak dikenali."
            )
        if (role == UserRole.OWNER) {
            return FinanceAuthOutcome.Authorized(FinanceActor.Owner(business.id, user.id))
        }
        val requiredPerm: PermissionCode? = when (policy) {
            FinanceAccessPolicy.OWNER_ONLY -> return FinanceAuthOutcome.Denied(
                FinanceAuthFailureReason.OWNER_ONLY_REQUIRED,
                "Operasi ini hanya diizinkan untuk Owner aktif."
            )
            FinanceAccessPolicy.AUTHENTICATED_MEMBER -> null
            FinanceAccessPolicy.RECEIVE_PAYMENT_OR_OWNER -> PermissionCode.PAYMENT_RECEIVE
            FinanceAccessPolicy.REFUND_REQUEST_OR_OWNER -> PermissionCode.PAYMENT_REFUND_REQUEST
        }
        if (requiredPerm != null) {
            val row = userPermissionDao.getPermissionSync(business.id, user.id, requiredPerm.name)
            when {
                row == null -> return FinanceAuthOutcome.Denied(
                    FinanceAuthFailureReason.PERMISSION_DENIED,
                    "Pegawai tidak memiliki izin ${requiredPerm.name}."
                )
                row.isAllowed == 0 -> return FinanceAuthOutcome.Denied(
                    FinanceAuthFailureReason.PERMISSION_REVOKED,
                    "Izin ${requiredPerm.name} pegawai sedang dicabut."
                )
                row.isAllowed != 1 -> return FinanceAuthOutcome.Denied(
                    FinanceAuthFailureReason.UNKNOWN_PERMISSION,
                    "Nilai izin ${requiredPerm.name} tidak valid."
                )
            }
        }
        return FinanceAuthOutcome.Authorized(FinanceActor.Employee(business.id, user.id))
    }
}

internal class FinanceExecutionHelper(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val coordinator: DatabaseOperationCoordinator,
    private val authSupport: FinanceAuthorizationSupport,
    private val auditLogDao: AuditLogDao,
    private val allocator: DocumentNumberSequenceAllocator,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val uuidGen: () -> String = { UUID.randomUUID().toString() }
) {
    fun nowUtc(): Long = clock()
    fun nextId(): String = uuidGen()

    suspend fun <T> executeRead(
        requestedBusinessId: String?,
        policy: FinanceAccessPolicy,
        block: (FinanceActor) -> FinanceReadResult<T>
    ): FinanceReadResult<T> {
        val lease = sessionStore.acquireMutationLease()
            ?: return FinanceReadResult.AuthorizationFailure(
                FinanceAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna belum aktif. Silakan masuk kembali."
            )
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { return@withContext it.toReadFailure() }
                coordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        val exec = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(Callable {
                                when (val auth = authSupport.authorizeSync(lease.session, requestedBusinessId, policy)) {
                                    is FinanceAuthOutcome.Denied ->
                                        FinanceReadResult.AuthorizationFailure(auth.reason, auth.message)
                                    is FinanceAuthOutcome.Authorized -> {
                                        lease.invalidationReasonOrNull()?.let { return@Callable it.toReadFailure() }
                                        block(auth.actor)
                                    }
                                }
                            })
                        }
                        when (exec) {
                            is LeaseExecutionResult.Executed -> exec.value
                            is LeaseExecutionResult.Invalidated -> exec.reason.toReadFailure()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (_: SQLiteException) {
                        FinanceReadResult.DatabaseFailure("Gagal membaca data keuangan dari basis data.")
                    } catch (_: Exception) {
                        FinanceReadResult.DatabaseFailure("Terjadi kesalahan saat membaca data keuangan.")
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    suspend fun <T> executeMutation(
        requestedBusinessId: String?,
        policy: FinanceAccessPolicy,
        block: (actor: FinanceActor, nowUtc: Long, checkLease: () -> SessionInvalidationReason?) -> FinanceMutationResult<T>
    ): FinanceMutationResult<T> {
        val lease = sessionStore.acquireMutationLease()
            ?: return FinanceMutationResult.AuthorizationFailure(
                FinanceAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna belum aktif. Silakan masuk kembali."
            )
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { return@withContext it.toMutationFailure() }
                coordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        val now = clock()
                        val exec = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(Callable {
                                when (val auth = authSupport.authorizeSync(lease.session, requestedBusinessId, policy)) {
                                    is FinanceAuthOutcome.Denied ->
                                        FinanceMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                    is FinanceAuthOutcome.Authorized -> {
                                        val res = block(auth.actor, now) { lease.invalidationReasonOrNull() }
                                        lease.invalidationReasonOrNull()?.let { reason ->
                                            throw FinanceMutationAbortException(reason.toMutationFailure())
                                        }
                                        res
                                    }
                                }
                            })
                        }
                        when (exec) {
                            is LeaseExecutionResult.Executed -> exec.value
                            is LeaseExecutionResult.Invalidated -> exec.reason.toMutationFailure()
                        }
                    } catch (abort: FinanceMutationAbortException) {
                        abort.failure
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (e: SQLiteConstraintException) {
                        FinanceMutationResult.LifecycleRejected(
                            e.message?.takeIf { it.isNotBlank() }
                                ?: "Operasi keuangan ditolak oleh aturan integritas basis data."
                        )
                    } catch (_: SQLiteException) {
                        FinanceMutationResult.DatabaseFailure("Gagal menyimpan transaksi keuangan pada basis data.")
                    } catch (_: Exception) {
                        FinanceMutationResult.DatabaseFailure("Terjadi kesalahan saat memproses transaksi keuangan.")
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    fun allocateDocNumberSync(
        businessId: String,
        documentType: DocumentType,
        prefix: String,
        nowUtc: Long,
        resetPolicy: SequenceResetPolicy = SequenceResetPolicy.MONTHLY,
        paddingLength: Int = 6
    ): String {
        return try {
            allocator.allocateNext(
                DocumentNumberAllocationRequest(
                    businessId = businessId,
                    documentType = documentType,
                    documentCreatedAtUtcMillis = nowUtc,
                    prefix = prefix,
                    paddingLength = paddingLength,
                    resetPolicy = resetPolicy,
                    updatedAtUtcMillis = nowUtc
                )
            ).formattedNumber
        } catch (_: DocumentNumberAllocationException) {
            throw FinanceMutationAbortException(
                FinanceMutationResult.DatabaseFailure("Gagal mengalokasikan nomor dokumen ${documentType.name}.")
            )
        }
    }

    fun writeAuditSync(
        actor: FinanceActor,
        action: String,
        entityType: String,
        entityId: String,
        beforeFields: Map<String, Any?>? = null,
        afterFields: Map<String, Any?>? = null,
        reason: String? = null,
        correlationId: String? = null,
        nowUtc: Long
    ) {
        val beforeJson = beforeFields?.let { AuditPayloadSerializer.serializeForAction(action, it) }
        val afterJson = afterFields?.let { AuditPayloadSerializer.serializeForAction(action, it) }
        auditLogDao.insertSync(
            AuditLogEntity(
                id = nextId(),
                businessId = actor.businessId,
                actorUserId = actor.userId,
                actorType = AuditActorType.USER.name,
                action = action,
                entityType = entityType,
                entityId = entityId,
                beforeData = beforeJson,
                afterData = afterJson,
                reason = reason?.trim()?.takeIf { it.isNotEmpty() },
                deviceId = null,
                correlationId = correlationId,
                createdAt = nowUtc
            )
        )
    }

    private fun SessionInvalidationReason.toReadFailure(): FinanceReadResult.AuthorizationFailure = when (this) {
        SessionInvalidationReason.CLEARED -> FinanceReadResult.AuthorizationFailure(
            FinanceAuthFailureReason.UNAUTHENTICATED_SESSION,
            "Sesi pengguna telah berakhir."
        )
        SessionInvalidationReason.REPLACED -> FinanceReadResult.AuthorizationFailure(
            FinanceAuthFailureReason.INVALID_SESSION,
            "Sesi pengguna telah digantikan."
        )
    }

    private fun SessionInvalidationReason.toMutationFailure(): FinanceMutationResult.AuthorizationFailure = when (this) {
        SessionInvalidationReason.CLEARED -> FinanceMutationResult.AuthorizationFailure(
            FinanceAuthFailureReason.UNAUTHENTICATED_SESSION,
            "Sesi pengguna telah berakhir."
        )
        SessionInvalidationReason.REPLACED -> FinanceMutationResult.AuthorizationFailure(
            FinanceAuthFailureReason.INVALID_SESSION,
            "Sesi pengguna telah digantikan."
        )
    }
}

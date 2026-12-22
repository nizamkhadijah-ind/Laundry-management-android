package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyCustomerDepositTransferDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransferEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferRequest
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferResult
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransfer
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferCanonicalPayloadDigest
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferRepository
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferStatus
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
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
 * Package-sealed write capability token required by `CustomerDepositTransferDao.insertSync`.
 */
@RepositoryOnlyCustomerDepositTransferDaoWrite
sealed interface D17CustomerDepositTransferDaoWriteAccess

internal enum class DepositTransferWriteCheckpoint {
    BEFORE_VERIFIED_LEASE,
    AFTER_G3_ALLOCATION,
    AFTER_TRANSFER_INSERT
}

internal fun interface DepositTransferWriteFailureInjectionHook {
    fun onCheckpoint(checkpoint: DepositTransferWriteCheckpoint)
}

/**
 * Atomic D17 (`customer_deposit_transfers`) + G3 (`DEPOSIT_TRANSFER`) orchestrator (X-20).
 *
 * Logical execution order:
 * 1. Validate trusted authenticated Owner session and tenant isolation.
 * 2. Validate transfer inputs (`source != destination`, `amount > 0`, non-blank `reason` and `idempotencyKey`).
 * 3. Check `(business_id, idempotency_key)` before validating D15 deposit state or allocating any G3 number.
 * 4. If no existing D17 record exists, validate source and destination D15 deposits belong to the same business and are `ACTIVE`.
 * 5. Allocate `DEPOSIT_TRANSFER` number (`DTR-000001` config per DEC-163) and insert D17 `PENDING`
 *    header inside ONE caller-owned Room transaction.
 * 6. Return result only after transaction commit succeeds.
 */
class CustomerDepositTransferRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val failureInjectionHook: DepositTransferWriteFailureInjectionHook = DepositTransferWriteFailureInjectionHook {}
) : CustomerDepositTransferRepository {

    constructor(
        database: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
        databaseOperationCoordinator: DatabaseOperationCoordinator,
        jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        utcTimeProvider: () -> Long = { System.currentTimeMillis() },
        uuidGenerator: () -> String = { UUID.randomUUID().toString() }
    ) : this(
        database = database,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = documentNumberSequenceAllocator,
        databaseOperationCoordinator = databaseOperationCoordinator,
        jcsCanonicalizer = jcsCanonicalizer,
        ioDispatcher = ioDispatcher,
        utcTimeProvider = utcTimeProvider,
        uuidGenerator = uuidGenerator,
        failureInjectionHook = DepositTransferWriteFailureInjectionHook {}
    )

    @OptIn(RepositoryOnlyCustomerDepositTransferDaoWrite::class)
    private object RepoWriteAccess : D17CustomerDepositTransferDaoWriteAccess

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val depositTransferDao = database.customerDepositTransferDao()
    private val canonicalPayloadDigest = CustomerDepositTransferCanonicalPayloadDigest(jcsCanonicalizer)
    private val writeMutex = Mutex()

    private class TransferTransactionAbortException(
        val failureResult: CreateCustomerDepositTransferResult
    ) : RuntimeException("Customer deposit transfer transaction aborted")

    private data class ValidatedTransferInput(
        val businessId: String,
        val sourceDepositId: String,
        val destinationDepositId: String,
        val amount: Long,
        val reason: String,
        val idempotencyKey: String
    )

    private sealed interface AuthCheckResult {
        data class Authorized(
            val business: BusinessEntity,
            val ownerActor: UserEntity
        ) : AuthCheckResult

        data class Denied(
            val failure: CreateCustomerDepositTransferResult.AuthorizationFailure
        ) : AuthCheckResult
    }

    @OptIn(RepositoryOnlyCustomerDepositTransferDaoWrite::class)
    override suspend fun createTransferHeader(
        request: CreateCustomerDepositTransferRequest
    ): CreateCustomerDepositTransferResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return CreateCustomerDepositTransferResult.AuthorizationFailure(
                reason = CustomerDepositTransferAuthFailureReason.UNAUTHENTICATED_SESSION,
                message = "Sesi pengguna belum aktif. Silakan masuk kembali."
            )

        return try {
            val session = lease.session
            if (session.businessId.isBlank() || session.ownerId.isBlank()) {
                return CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                    message = "Sesi pengguna tidak valid."
                )
            }

            val requestedBusinessId = request.businessId.trim()
            if (requestedBusinessId.isEmpty()) {
                return CreateCustomerDepositTransferResult.ValidationFailure(
                    field = "business_id",
                    message = "ID usaha wajib diisi."
                )
            }
            if (requestedBusinessId != session.businessId.trim()) {
                return CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.TENANT_MISMATCH,
                    message = "Akses ditolak karena bisnis pada sesi tidak cocok."
                )
            }

            val validated = validatePureInput(request, requestedBusinessId)
                ?: return buildPureInputValidationFailure(request)

            val nowUtcMillis = utcTimeProvider()
            if (nowUtcMillis < 0L) {
                return CreateCustomerDepositTransferResult.ValidationFailure(
                    field = "created_at",
                    message = "Waktu perangkat tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toAuthorizationFailure()
                }

                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toAuthorizationFailure()
                        }

                        try {
                            failureInjectionHook.onCheckpoint(DepositTransferWriteCheckpoint.BEFORE_VERIFIED_LEASE)
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        executeCreateInActiveTransaction(
                                            session = session,
                                            leaseInvalidationCheck = { lease.invalidationReasonOrNull() },
                                            validated = validated,
                                            nowUtcMillis = nowUtcMillis
                                        )
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toAuthorizationFailure()
                            }
                        } catch (abort: TransferTransactionAbortException) {
                            abort.failureResult
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: DatabaseMaintenanceInProgressException) {
                            throw e
                        } catch (_: SQLiteConstraintException) {
                            resolvePostRollbackIdempotencyRaceOrFail(
                                session = session,
                                validated = validated
                            )
                        } catch (_: SQLiteException) {
                            CreateCustomerDepositTransferResult.TransactionFailure(
                                reason = CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                                message = "Gagal menyimpan header transfer deposit. Seluruh perubahan telah dibatalkan."
                            )
                        } catch (_: Exception) {
                            CreateCustomerDepositTransferResult.TransactionFailure(
                                reason = CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                                message = "Terjadi kesalahan saat membuat transfer deposit. Seluruh perubahan telah dibatalkan."
                            )
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getTransferById(
        businessId: String,
        transferId: String
    ): CustomerDepositTransfer? {
        val trimmedBusinessId = businessId.trim()
        val trimmedTransferId = transferId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTransferId.isEmpty()) {
            return null
        }

        val lease = sessionStore.acquireMutationLease() ?: return null
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                if (lease.invalidationReasonOrNull() != null) return@withContext null
                if (lease.session.businessId.trim() != trimmedBusinessId) return@withContext null

                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    if (lease.invalidationReasonOrNull() != null) return@withDatabaseOperation null
                    val execution = sessionStore.executeWithVerifiedLease(lease) {
                        database.runInTransaction(
                            Callable {
                                when (authorizeOwnerSync(lease.session, trimmedBusinessId)) {
                                    is AuthCheckResult.Authorized ->
                                        depositTransferDao.getByIdInBusinessSync(
                                            businessId = trimmedBusinessId,
                                            transferId = trimmedTransferId
                                        )?.toDomain()
                                    is AuthCheckResult.Denied -> null
                                }
                            }
                        )
                    }
                    when (execution) {
                        is LeaseExecutionResult.Executed -> execution.value
                        is LeaseExecutionResult.Invalidated -> null
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    @OptIn(RepositoryOnlyCustomerDepositTransferDaoWrite::class)
    private fun executeCreateInActiveTransaction(
        session: AuthenticatedOwnerSession,
        leaseInvalidationCheck: () -> SessionInvalidationReason?,
        validated: ValidatedTransferInput,
        nowUtcMillis: Long
    ): CreateCustomerDepositTransferResult {
        val auth = when (val result = authorizeOwnerSync(session, validated.businessId)) {
            is AuthCheckResult.Authorized -> result
            is AuthCheckResult.Denied -> return result.failure
        }

        val existingByKey = depositTransferDao.getByIdempotencyKeySync(
            businessId = auth.business.id,
            idempotencyKey = validated.idempotencyKey
        )
        if (existingByKey != null) {
            return evaluateIdempotencyMatch(
                existing = existingByKey,
                businessId = auth.business.id,
                sourceDepositId = validated.sourceDepositId,
                destinationDepositId = validated.destinationDepositId,
                amount = validated.amount,
                reason = validated.reason,
                approvedByUserId = auth.ownerActor.id,
                idempotencyKey = validated.idempotencyKey
            )
        }

        val sourceDeposit = depositTransferDao.getCustomerDepositByIdSync(
            businessId = auth.business.id,
            depositId = validated.sourceDepositId
        ) ?: return CreateCustomerDepositTransferResult.DepositNotFound(
            field = "source_deposit_id",
            depositId = validated.sourceDepositId,
            message = "Akun deposit sumber tidak ditemukan pada bisnis ini."
        )
        if (sourceDeposit.status != ACTIVE_STATUS) {
            return CreateCustomerDepositTransferResult.DepositInactive(
                field = "source_deposit_id",
                depositId = sourceDeposit.id,
                message = "Akun deposit sumber tidak berstatus ACTIVE."
            )
        }

        val destinationDeposit = depositTransferDao.getCustomerDepositByIdSync(
            businessId = auth.business.id,
            depositId = validated.destinationDepositId
        ) ?: return CreateCustomerDepositTransferResult.DepositNotFound(
            field = "destination_deposit_id",
            depositId = validated.destinationDepositId,
            message = "Akun deposit tujuan tidak ditemukan pada bisnis ini."
        )
        if (destinationDeposit.status != ACTIVE_STATUS) {
            return CreateCustomerDepositTransferResult.DepositInactive(
                field = "destination_deposit_id",
                depositId = destinationDeposit.id,
                message = "Akun deposit tujuan tidak berstatus ACTIVE."
            )
        }

        val allocatedNumber = try {
            documentNumberSequenceAllocator.allocateNextDepositTransferNumber(
                businessId = auth.business.id,
                transferCreatedAtUtcMillis = nowUtcMillis,
                updatedAtUtcMillis = nowUtcMillis
            )
        } catch (_: DocumentNumberAllocationException) {
            throw TransferTransactionAbortException(
                CreateCustomerDepositTransferResult.TransactionFailure(
                    reason = CustomerDepositTransferTransactionFailureReason.G3_ALLOCATION_FAILED,
                    message = "Gagal mengalokasikan nomor transfer deposit. Seluruh perubahan dibatalkan."
                )
            )
        }

        if (allocatedNumber.documentType != DocumentType.DEPOSIT_TRANSFER ||
            allocatedNumber.effectivePrefix != DocumentNumberDefaults.DEPOSIT_TRANSFER_PREFIX ||
            allocatedNumber.paddingLength != DocumentNumberDefaults.DEPOSIT_TRANSFER_PADDING_LENGTH ||
            allocatedNumber.resetPolicy != DocumentNumberDefaults.DEPOSIT_TRANSFER_RESET_POLICY ||
            allocatedNumber.periodKey.isNotEmpty()
        ) {
            throw TransferTransactionAbortException(
                CreateCustomerDepositTransferResult.TransactionFailure(
                    reason = CustomerDepositTransferTransactionFailureReason.INVALID_STATE,
                    message = "Konfigurasi nomor DEPOSIT_TRANSFER tidak sesuai DEC-163."
                )
            )
        }

        failureInjectionHook.onCheckpoint(DepositTransferWriteCheckpoint.AFTER_G3_ALLOCATION)

        val transferId = uuidGenerator()
        if (transferId.isBlank()) {
            throw TransferTransactionAbortException(
                CreateCustomerDepositTransferResult.TransactionFailure(
                    reason = CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
                    message = "Gagal menghasilkan identitas transfer deposit baru."
                )
            )
        }

        val entity = CustomerDepositTransferEntity(
            id = transferId,
            businessId = auth.business.id,
            transferNumber = allocatedNumber.formattedNumber,
            sourceDepositId = sourceDeposit.id,
            destinationDepositId = destinationDeposit.id,
            amount = validated.amount,
            reason = validated.reason,
            transferStatus = CustomerDepositTransferStatus.PENDING.name,
            idempotencyKey = validated.idempotencyKey,
            approvedByUserId = auth.ownerActor.id,
            createdAt = nowUtcMillis
        )
        depositTransferDao.insertSync(RepoWriteAccess, entity)
        failureInjectionHook.onCheckpoint(DepositTransferWriteCheckpoint.AFTER_TRANSFER_INSERT)

        leaseInvalidationCheck()?.let { reason ->
            throw TransferTransactionAbortException(reason.toAuthorizationFailure())
        }

        return CreateCustomerDepositTransferResult.Created(
            transfer = entity.toDomain(),
            allocatedNumber = allocatedNumber
        )
    }

    private fun resolvePostRollbackIdempotencyRaceOrFail(
        session: AuthenticatedOwnerSession,
        validated: ValidatedTransferInput
    ): CreateCustomerDepositTransferResult {
        val racedResult = try {
            database.runInTransaction(
                Callable {
                    val auth = when (val res = authorizeOwnerSync(session, validated.businessId)) {
                        is AuthCheckResult.Authorized -> res
                        is AuthCheckResult.Denied -> return@Callable res.failure
                    }
                    val existing = depositTransferDao.getByIdempotencyKeySync(
                        businessId = auth.business.id,
                        idempotencyKey = validated.idempotencyKey
                    ) ?: return@Callable null
                    evaluateIdempotencyMatch(
                        existing = existing,
                        businessId = auth.business.id,
                        sourceDepositId = validated.sourceDepositId,
                        destinationDepositId = validated.destinationDepositId,
                        amount = validated.amount,
                        reason = validated.reason,
                        approvedByUserId = auth.ownerActor.id,
                        idempotencyKey = validated.idempotencyKey
                    )
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: DatabaseMaintenanceInProgressException) {
            throw e
        } catch (_: Exception) {
            null
        }

        return racedResult ?: CreateCustomerDepositTransferResult.TransactionFailure(
            reason = CustomerDepositTransferTransactionFailureReason.PERSISTENCE_FAILED,
            message = "Gagal menyimpan header transfer deposit karena konflik basis data."
        )
    }

    private fun evaluateIdempotencyMatch(
        existing: CustomerDepositTransferEntity,
        businessId: String,
        sourceDepositId: String,
        destinationDepositId: String,
        amount: Long,
        reason: String,
        approvedByUserId: String,
        idempotencyKey: String
    ): CreateCustomerDepositTransferResult {
        val existingDigest = canonicalPayloadDigest.digestHex(
            businessId = existing.businessId,
            sourceDepositId = existing.sourceDepositId,
            destinationDepositId = existing.destinationDepositId,
            amount = existing.amount,
            reason = existing.reason,
            approvedByUserId = existing.approvedByUserId
        )
        val incomingDigest = canonicalPayloadDigest.digestHex(
            businessId = businessId,
            sourceDepositId = sourceDepositId,
            destinationDepositId = destinationDepositId,
            amount = amount,
            reason = reason,
            approvedByUserId = approvedByUserId
        )
        val exactFieldsMatch = existing.businessId == businessId &&
            existing.sourceDepositId == sourceDepositId &&
            existing.destinationDepositId == destinationDepositId &&
            existing.amount == amount &&
            existing.reason.trim() == reason.trim() &&
            existing.approvedByUserId == approvedByUserId

        return if (existingDigest == incomingDigest && exactFieldsMatch) {
            CreateCustomerDepositTransferResult.IdempotentReplay(
                transfer = existing.toDomain()
            )
        } else {
            CreateCustomerDepositTransferResult.IdempotencyConflict(
                businessId = businessId,
                idempotencyKey = idempotencyKey,
                existingTransferId = existing.id,
                message = "Transfer deposit dengan idempotency key ini sudah ada dengan rincian berbeda."
            )
        }
    }

    private fun authorizeOwnerSync(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String
    ): AuthCheckResult {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                    message = "Sesi pengguna tidak valid."
                )
            )
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                    message = "Data bisnis pada sesi tidak ditemukan."
                )
            )
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                    message = "Status bisnis tidak aktif."
                )
            )
        }
        if (business.id != targetBusinessId) {
            return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.TENANT_MISMATCH,
                    message = "Bisnis pada permintaan tidak sesuai dengan bisnis pada sesi."
                )
            )
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                    message = "Akun pengguna pada sesi tidak ditemukan."
                )
            )
        if (actor.businessId != business.id) {
            return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.TENANT_MISMATCH,
                    message = "Akun pengguna tidak terdaftar pada bisnis ini."
                )
            )
        }

        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE) {
            return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.ACTOR_INACTIVE,
                    message = "Akun pengguna tidak berstatus ACTIVE."
                )
            )
        }

        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        if (actorRole != UserRole.OWNER) {
            return AuthCheckResult.Denied(
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.OWNER_ROLE_REQUIRED,
                    message = "Hanya Owner aktif yang berwenang menyetujui transfer deposit."
                )
            )
        }

        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return AuthCheckResult.Denied(
                    CreateCustomerDepositTransferResult.AuthorizationFailure(
                        reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                        message = "Identitas sesi login tidak valid."
                    )
                )
            }
            val storedSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return AuthCheckResult.Denied(
                    CreateCustomerDepositTransferResult.AuthorizationFailure(
                        reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                        message = "Sesi login tidak ditemukan."
                    )
                )
            val storedSessionStatus = runCatching { UserSessionStatus.fromStorage(storedSession.status) }.getOrNull()
            if (storedSession.businessId != business.id ||
                storedSession.userId != actor.id ||
                storedSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return AuthCheckResult.Denied(
                    CreateCustomerDepositTransferResult.AuthorizationFailure(
                        reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                        message = "Sesi login sudah tidak aktif."
                    )
                )
            }
        }

        return AuthCheckResult.Authorized(business = business, ownerActor = actor)
    }

    private fun validatePureInput(
        request: CreateCustomerDepositTransferRequest,
        trimmedBusinessId: String
    ): ValidatedTransferInput? {
        val sourceId = request.sourceDepositId.trim()
        val destinationId = request.destinationDepositId.trim()
        val reason = request.reason.trim()
        val idempotencyKey = request.idempotencyKey.trim()

        if (sourceId.isEmpty() ||
            destinationId.isEmpty() ||
            sourceId == destinationId ||
            request.amount <= 0L ||
            reason.isEmpty() ||
            idempotencyKey.isEmpty()
        ) {
            return null
        }

        return ValidatedTransferInput(
            businessId = trimmedBusinessId,
            sourceDepositId = sourceId,
            destinationDepositId = destinationId,
            amount = request.amount,
            reason = reason,
            idempotencyKey = idempotencyKey
        )
    }

    private fun buildPureInputValidationFailure(
        request: CreateCustomerDepositTransferRequest
    ): CreateCustomerDepositTransferResult.ValidationFailure {
        val sourceId = request.sourceDepositId.trim()
        val destinationId = request.destinationDepositId.trim()
        return when {
            sourceId.isEmpty() -> CreateCustomerDepositTransferResult.ValidationFailure(
                field = "source_deposit_id",
                message = "Akun deposit sumber wajib diisi."
            )
            destinationId.isEmpty() -> CreateCustomerDepositTransferResult.ValidationFailure(
                field = "destination_deposit_id",
                message = "Akun deposit tujuan wajib diisi."
            )
            sourceId == destinationId -> CreateCustomerDepositTransferResult.ValidationFailure(
                field = "destination_deposit_id",
                message = "Deposit sumber dan deposit tujuan harus berbeda."
            )
            request.amount <= 0L -> CreateCustomerDepositTransferResult.ValidationFailure(
                field = "amount",
                message = "Nominal transfer harus lebih besar dari nol."
            )
            request.reason.trim().isEmpty() -> CreateCustomerDepositTransferResult.ValidationFailure(
                field = "reason",
                message = "Alasan transfer wajib diisi."
            )
            else -> CreateCustomerDepositTransferResult.ValidationFailure(
                field = "idempotency_key",
                message = "Idempotency key wajib diisi."
            )
        }
    }

    private fun SessionInvalidationReason.toAuthorizationFailure():
        CreateCustomerDepositTransferResult.AuthorizationFailure {
        return when (this) {
            SessionInvalidationReason.CLEARED ->
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.UNAUTHENTICATED_SESSION,
                    message = "Sesi pengguna telah berakhir. Silakan masuk kembali."
                )
            SessionInvalidationReason.REPLACED ->
                CreateCustomerDepositTransferResult.AuthorizationFailure(
                    reason = CustomerDepositTransferAuthFailureReason.INVALID_SESSION,
                    message = "Sesi pengguna telah digantikan. Silakan ulangi transaksi."
                )
        }
    }

    private fun CustomerDepositTransferEntity.toDomain(): CustomerDepositTransfer {
        return CustomerDepositTransfer(
            id = id,
            businessId = businessId,
            transferNumber = transferNumber,
            sourceDepositId = sourceDepositId,
            destinationDepositId = destinationDepositId,
            amount = amount,
            reason = reason,
            transferStatus = CustomerDepositTransferStatus.fromStorage(transferStatus),
            idempotencyKey = idempotencyKey,
            approvedByUserId = approvedByUserId,
            createdAt = createdAt
        )
    }

    companion object {
        private const val ACTIVE_STATUS = "ACTIVE"

        @RepositoryOnlyCustomerDepositTransferDaoWrite
        internal fun isAuthorizedWriteAccess(access: D17CustomerDepositTransferDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}

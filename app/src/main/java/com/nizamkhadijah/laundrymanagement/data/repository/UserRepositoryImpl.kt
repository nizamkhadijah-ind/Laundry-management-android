package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.CreateInitialOwnerDaoOutcome
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CreatedEmployeeOutcome
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeFormField
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeListResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeePinResetOutcome
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeePinResetResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.PinHashVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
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
 * Implements [UserRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control for all 10 suspending database operations (M6-01B-09).
 *
 * Lock orders:
 * - [getUserById], [getPrimaryBusinessOwner]:
 *   `ioDispatcher -> ensureActive -> DB lease -> try/catch DAO read`.
 * - [verifyUserPin]:
 *   input validation -> `ioDispatcher -> ensureActive -> DB lease (DAO read only)` ->
 *   release DB lease -> PIN status & PBKDF2 verification outside DB lease.
 * - [createInitialOwner]:
 *   PIN validation -> `createOwnerMutex -> ioDispatcher -> ensureActive -> hashPin (outside DB lease) -> ensureActive -> DB lease -> try/catch createInitialOwnerIfAbsent`.
 * - [getEmployeesForCurrentBusiness]:
 *   `sessionStore.acquireMutationLease -> in-memory session check -> ioDispatcher -> ensureActive/invalidation -> DB lease -> try/catch (owner validation tx + DAO read)`.
 * - [updateEmployee], [updateEmployeeStatus]:
 *   input validation -> `sessionStore.acquireMutationLease -> in-memory session check -> ioDispatcher -> ensureActive/invalidation -> DB lease -> writeMutex -> ensureActive/invalidation -> try/catch (executeWithVerifiedLease -> Room tx)`.
 * - [createEmployee], [resetEmployeePin], [changeTemporaryPinOnFirstLogin]:
 *   input validation -> `sessionStore.acquireMutationLease -> in-memory session check -> ioDispatcher -> ensureActive/invalidation -> DB lease #1 (pre-check / old PIN hash read)` ->
 *   release DB lease #1 -> `PinHasher` (`generateTemporarySixDigitPin`/`verifyPin`/`hashPin`) outside DB lease & `writeMutex` -> `ensureActive/invalidation` ->
 *   `DB lease #2 -> writeMutex -> ensureActive/invalidation -> try/catch (executeWithVerifiedLease -> Room tx repeating all session, target, tenant, role, and old PIN hash/salt checks)`.
 *
 * [withDatabaseOperation] sits outside `try/catch` blocks so `DatabaseMaintenanceInProgressException`
 * propagates directly to callers instead of being mapped to domain `DatabaseError`.
 *
 * Protected reactive Flows (M6-01B-27): [observeUsers] and [observeEmployees] are wrapped in
 * [DatabaseOperationCoordinator.observeDatabaseFlow] for maintenance-aware draining and
 * automatic resubscription.
 */
class UserRepositoryImpl(
    private val userDao: UserDao,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val pinHasher: PinHasher = PinHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val database: AppDatabase? = null,
    private val sessionStore: ProcessAuthSessionStore? = null
) : UserRepository {

    private val createOwnerMutex = Mutex()
    private val writeMutex = Mutex()

    override suspend fun createInitialOwner(pin: String): UserResult<User> {
        if (!pinHasher.isValidPinFormat(pin)) {
            return UserResult.ValidationError(
                field = "pin",
                message = "PIN harus terdiri dari tepat 6 digit angka"
            )
        }

        return createOwnerMutex.withLock {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val hashedPin = pinHasher.hashPin(pin)
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        val outcome = userDao.createInitialOwnerIfAbsent(
                            userId = uuidGenerator(),
                            pinHash = hashedPin.pinHash,
                            pinSalt = hashedPin.pinSalt,
                            createdAtUtcMillis = nowUtcMillis
                        )
                        when (outcome) {
                            is CreateInitialOwnerDaoOutcome.Created -> {
                                UserResult.Success(outcome.user.toDomain())
                            }
                            CreateInitialOwnerDaoOutcome.PrimaryBusinessNotFound -> {
                                UserResult.PrimaryBusinessNotFound
                            }
                            CreateInitialOwnerDaoOutcome.OwnerAlreadyExists -> {
                                UserResult.OwnerAlreadyExists
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        UserResult.DatabaseError(
                            message = "Gagal membuat akun pemilik lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun verifyUserPin(userId: String, pin: String): PinVerificationResult {
        val trimmedUserId = userId.trim()
        if (trimmedUserId.isEmpty()) {
            return PinVerificationResult.UserNotFound
        }

        if (!pinHasher.isValidPinFormat(pin)) {
            return PinVerificationResult.InvalidPinFormat
        }

        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            val userRead = databaseOperationCoordinator.withDatabaseOperation {
                try {
                    Pair<UserEntity?, Exception?>(userDao.getUserById(trimmedUserId), null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Pair<UserEntity?, Exception?>(null, e)
                }
            }
            if (userRead.second != null) {
                return@withContext PinVerificationResult.DatabaseError(
                    message = "Gagal memverifikasi PIN pengguna",
                    cause = userRead.second!!
                )
            }

            val userEntity = userRead.first
                ?: return@withContext PinVerificationResult.UserNotFound

            try {
                val userStatus = UserStatus.fromStorage(userEntity.status)
                if (userStatus != UserStatus.ACTIVE) {
                    return@withContext PinVerificationResult.UserInactive
                }

                when (
                    pinHasher.verifyPin(
                        pin = pin,
                        storedPinHash = userEntity.pinHash,
                        storedPinSalt = userEntity.pinSalt
                    )
                ) {
                    PinHashVerificationOutcome.Match -> {
                        PinVerificationResult.Verified(userEntity.toDomain())
                    }
                    PinHashVerificationOutcome.Mismatch -> {
                        PinVerificationResult.InvalidCredentials
                    }
                    PinHashVerificationOutcome.ReauthenticationUpgradeRequired -> {
                        PinVerificationResult.ReauthenticationUpgradeRequired
                    }
                    PinHashVerificationOutcome.UnrecognizedFormat -> {
                        PinVerificationResult.UnrecognizedHashFormat
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PinVerificationResult.DatabaseError(
                    message = "Gagal memverifikasi PIN pengguna",
                    cause = e
                )
            }
        }
    }

    override suspend fun getUserById(userId: String): UserResult<User?> {
        val trimmedUserId = userId.trim()
        if (trimmedUserId.isEmpty()) {
            return UserResult.Success(null)
        }

        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    UserResult.Success(userDao.getUserById(trimmedUserId)?.toDomain())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    UserResult.DatabaseError(
                        message = "Gagal membaca data pengguna lokal",
                        cause = e
                    )
                }
            }
        }
    }

    override suspend fun getPrimaryBusinessOwner(): UserResult<User?> {
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    val business = userDao.getPrimaryBusinessForOwnerSetup()
                        ?: return@withDatabaseOperation UserResult.Success(null)
                    val owner = userDao.getUsersByRoleAndStatus(
                        businessId = business.id,
                        role = UserRole.OWNER.name,
                        status = UserStatus.ACTIVE.name
                    ).firstOrNull()
                    UserResult.Success(owner?.toDomain())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    UserResult.DatabaseError(
                        message = "Gagal membaca data pemilik usaha lokal",
                        cause = e
                    )
                }
            }
        }
    }

    override fun observeUsers(businessId: String): Flow<List<User>> {
        return databaseOperationCoordinator.observeDatabaseFlow {
            userDao.observeUsersByBusiness(businessId)
                .map { entities -> entities.map { it.toDomain() } }
        }.flowOn(ioDispatcher)
    }

    override suspend fun createEmployee(displayName: String, phone: String?): EmployeeCreationResult {
        val trimmedName = displayName.trim()
        if (trimmedName.isEmpty()) {
            return EmployeeCreationResult.ValidationError(
                field = EmployeeFormField.DISPLAY_NAME,
                message = "Nama karyawan wajib diisi"
            )
        }
        val normalizedPhone = phone?.trim()?.takeIf { it.isNotEmpty() }

        val db = database ?: return EmployeeCreationResult.UnauthenticatedSession
        val store = sessionStore ?: return EmployeeCreationResult.UnauthenticatedSession
        val lease = store.acquireMutationLease()
            ?: return EmployeeCreationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return EmployeeCreationResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toCreationRejection()
                }

                val preCheckRejection = databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withDatabaseOperation reason.toCreationRejection()
                    }
                    try {
                        val failure = db.runInTransaction(
                            Callable {
                                validateActiveOwnerSessionSync(db, session)
                            }
                        )
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withDatabaseOperation reason.toCreationRejection()
                        }
                        failure?.toCreationRejection()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        EmployeeCreationResult.DatabaseError(
                            message = "Gagal mendaftarkan akun karyawan ke database lokal",
                            cause = e
                        )
                    }
                }
                if (preCheckRejection != null) {
                    return@withContext preCheckRejection
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toCreationRejection()
                }
                val temporaryPin = pinHasher.generateTemporarySixDigitPin()
                val hashedPin = pinHasher.hashPin(temporaryPin)
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toCreationRejection()
                }

                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toCreationRejection()
                        }

                        try {
                            val employeeId = uuidGenerator()
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                            when (
                                val execution = store.executeWithVerifiedLease(lease) {
                                    db.runInTransaction(
                                        Callable {
                                            validateActiveOwnerSessionSync(db, session)?.let { failure ->
                                                return@Callable failure.toCreationRejection()
                                            }

                                            val employeeEntity = UserEntity(
                                                id = employeeId,
                                                businessId = sessionBusinessId,
                                                displayName = trimmedName,
                                                phone = normalizedPhone,
                                                pinHash = hashedPin.pinHash,
                                                pinSalt = hashedPin.pinSalt,
                                                role = UserRole.EMPLOYEE.name,
                                                status = UserStatus.ACTIVE.name,
                                                createdAt = nowUtcMillis,
                                                lastLoginAt = null,
                                                mustChangePin = 1
                                            )
                                            db.userDao().insertSync(employeeEntity)
                                            db.auditLogDao().insertSync(
                                                AuditLogEntity(
                                                    id = uuidGenerator(),
                                                    businessId = sessionBusinessId,
                                                    actorUserId = sessionActorId,
                                                    actorType = AuditActorType.USER.name,
                                                    action = AuditAction.EMPLOYEE_CREATED,
                                                    entityType = AuditEntityType.USER,
                                                    entityId = employeeEntity.id,
                                                    beforeData = null,
                                                    afterData = AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.EMPLOYEE_CREATED,
                                                        fields = mapOf(
                                                            "user_id" to employeeEntity.id,
                                                            "role" to employeeEntity.role,
                                                            "status" to employeeEntity.status,
                                                            "display_name" to employeeEntity.displayName,
                                                            "phone" to employeeEntity.phone,
                                                            "must_change_pin" to (employeeEntity.mustChangePin == 1)
                                                        )
                                                    ),
                                                    reason = null,
                                                    deviceId = resolveValidatedDeviceIdSync(db, sessionBusinessId, session),
                                                    correlationId = null,
                                                    createdAt = nowUtcMillis
                                                )
                                            )
                                            EmployeeCreationResult.Created(
                                                CreatedEmployeeOutcome(
                                                    user = employeeEntity.toDomain(),
                                                    temporaryPin = temporaryPin
                                                )
                                            )
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toCreationRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            EmployeeCreationResult.DatabaseError(
                                message = "Gagal mendaftarkan akun karyawan ke database lokal",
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

    override suspend fun updateEmployee(
        targetUserId: String,
        displayName: String,
        phone: String?
    ): EmployeeUpdateResult {
        val trimmedTargetId = targetUserId.trim()
        if (trimmedTargetId.isEmpty()) {
            return EmployeeUpdateResult.TargetUserNotFound
        }
        val trimmedName = displayName.trim()
        if (trimmedName.isEmpty()) {
            return EmployeeUpdateResult.ValidationError(
                field = EmployeeFormField.DISPLAY_NAME,
                message = "Nama karyawan wajib diisi"
            )
        }
        val normalizedPhone = phone?.trim()?.takeIf { it.isNotEmpty() }

        val db = database ?: return EmployeeUpdateResult.UnauthenticatedSession
        val store = sessionStore ?: return EmployeeUpdateResult.UnauthenticatedSession
        val lease = store.acquireMutationLease()
            ?: return EmployeeUpdateResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return EmployeeUpdateResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toUpdateRejection()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toUpdateRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                        when (
                            val execution = store.executeWithVerifiedLease(lease) {
                                db.runInTransaction(
                                    Callable {
                                        validateActiveOwnerSessionSync(db, session)?.let { failure ->
                                            return@Callable failure.toUpdateRejection()
                                        }

                                        val target = db.userDao().getUserByIdSync(trimmedTargetId)
                                            ?: return@Callable EmployeeUpdateResult.TargetUserNotFound
                                        if (target.businessId != sessionBusinessId) {
                                            return@Callable EmployeeUpdateResult.TenantMismatch
                                        }
                                        val targetRole = runCatching { UserRole.fromStorage(target.role) }.getOrNull()
                                        if (targetRole != UserRole.EMPLOYEE) {
                                            return@Callable EmployeeUpdateResult.TargetNotEmployee
                                        }

                                        if (target.displayName == trimmedName && target.phone == normalizedPhone) {
                                            return@Callable EmployeeUpdateResult.Updated(target.toDomain())
                                        }

                                        val updatedRows = db.userDao().updateEmployeeProfileSync(
                                            userId = target.id,
                                            businessId = sessionBusinessId,
                                            displayName = trimmedName,
                                            phone = normalizedPhone
                                        )
                                        if (updatedRows != 1) {
                                            return@Callable EmployeeUpdateResult.TargetUserNotFound
                                        }

                                        db.auditLogDao().insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = sessionBusinessId,
                                                actorUserId = sessionActorId,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.EMPLOYEE_UPDATED,
                                                entityType = AuditEntityType.USER,
                                                entityId = target.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.EMPLOYEE_UPDATED,
                                                    fields = mapOf(
                                                        "display_name" to target.displayName,
                                                        "phone" to target.phone
                                                    )
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.EMPLOYEE_UPDATED,
                                                    fields = mapOf(
                                                        "display_name" to trimmedName,
                                                        "phone" to normalizedPhone
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(db, sessionBusinessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        val refreshed = db.userDao().getUserByIdSync(target.id)
                                            ?: target.copy(displayName = trimmedName, phone = normalizedPhone)
                                        EmployeeUpdateResult.Updated(refreshed.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toUpdateRejection()
                        }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            EmployeeUpdateResult.DatabaseError(
                                message = "Gagal memperbarui profil karyawan",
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

    override suspend fun updateEmployeeStatus(
        targetUserId: String,
        newStatus: UserStatus
    ): EmployeeStatusUpdateResult {
        val trimmedTargetId = targetUserId.trim()
        if (trimmedTargetId.isEmpty()) {
            return EmployeeStatusUpdateResult.TargetUserNotFound
        }

        val db = database ?: return EmployeeStatusUpdateResult.UnauthenticatedSession
        val store = sessionStore ?: return EmployeeStatusUpdateResult.UnauthenticatedSession
        val lease = store.acquireMutationLease()
            ?: return EmployeeStatusUpdateResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return EmployeeStatusUpdateResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toStatusUpdateRejection()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toStatusUpdateRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                        when (
                            val execution = store.executeWithVerifiedLease(lease) {
                                db.runInTransaction(
                                    Callable {
                                        validateActiveOwnerSessionSync(db, session)?.let { failure ->
                                            return@Callable failure.toStatusUpdateRejection()
                                        }

                                        val target = db.userDao().getUserByIdSync(trimmedTargetId)
                                            ?: return@Callable EmployeeStatusUpdateResult.TargetUserNotFound
                                        if (target.businessId != sessionBusinessId) {
                                            return@Callable EmployeeStatusUpdateResult.TenantMismatch
                                        }
                                        val targetRole = runCatching { UserRole.fromStorage(target.role) }.getOrNull()
                                        if (targetRole != UserRole.EMPLOYEE) {
                                            return@Callable EmployeeStatusUpdateResult.TargetNotEmployee
                                        }

                                        val previousStatus = target.status
                                        val updatedRows = db.userDao().updateEmployeeStatusSync(
                                            userId = target.id,
                                            businessId = sessionBusinessId,
                                            status = newStatus.name
                                        )
                                        if (updatedRows != 1) {
                                            return@Callable EmployeeStatusUpdateResult.TargetUserNotFound
                                        }

                                        val revokedSessionsCount = if (newStatus == UserStatus.INACTIVE) {
                                            db.userSessionDao().endAllSessionsForUserSync(
                                                businessId = sessionBusinessId,
                                                userId = target.id,
                                                endedAt = nowUtcMillis
                                            )
                                        } else {
                                            0
                                        }

                                        val statusChanged = previousStatus != newStatus.name
                                        if (statusChanged || revokedSessionsCount > 0) {
                                            val action = if (newStatus == UserStatus.INACTIVE) {
                                                AuditAction.EMPLOYEE_DEACTIVATED
                                            } else {
                                                AuditAction.EMPLOYEE_ACTIVATED
                                            }
                                            val afterFields = buildMap<String, Any?> {
                                                put("status", newStatus.name)
                                                if (action == AuditAction.EMPLOYEE_DEACTIVATED) {
                                                    put("revoked_sessions_count", revokedSessionsCount)
                                                }
                                            }
                                            db.auditLogDao().insertSync(
                                                AuditLogEntity(
                                                    id = uuidGenerator(),
                                                    businessId = sessionBusinessId,
                                                    actorUserId = sessionActorId,
                                                    actorType = AuditActorType.USER.name,
                                                    action = action,
                                                    entityType = AuditEntityType.USER,
                                                    entityId = target.id,
                                                    beforeData = AuditPayloadSerializer.serializeForAction(
                                                        action = action,
                                                        fields = mapOf("status" to previousStatus)
                                                    ),
                                                    afterData = AuditPayloadSerializer.serializeForAction(
                                                        action = action,
                                                        fields = afterFields
                                                    ),
                                                    reason = null,
                                                    deviceId = resolveValidatedDeviceIdSync(db, sessionBusinessId, session),
                                                    correlationId = null,
                                                    createdAt = nowUtcMillis
                                                )
                                            )
                                        }

                                        val refreshed = db.userDao().getUserByIdSync(target.id)
                                            ?: target.copy(status = newStatus.name)
                                        EmployeeStatusUpdateResult.Updated(refreshed.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toStatusUpdateRejection()
                        }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            EmployeeStatusUpdateResult.DatabaseError(
                                message = "Gagal memperbarui status karyawan",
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

    override suspend fun resetEmployeePin(targetUserId: String): EmployeePinResetResult {
        val trimmedTargetId = targetUserId.trim()
        if (trimmedTargetId.isEmpty()) {
            return EmployeePinResetResult.TargetUserNotFound
        }

        val db = database ?: return EmployeePinResetResult.UnauthenticatedSession
        val store = sessionStore ?: return EmployeePinResetResult.UnauthenticatedSession
        val lease = store.acquireMutationLease()
            ?: return EmployeePinResetResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return EmployeePinResetResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinResetRejection()
                }

                val preCheckRejection = databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withDatabaseOperation reason.toPinResetRejection()
                    }
                    try {
                        val rejection = db.runInTransaction(
                            Callable {
                                validateActiveOwnerSessionSync(db, session)?.let { failure ->
                                    return@Callable failure.toPinResetRejection()
                                }
                                val target = db.userDao().getUserByIdSync(trimmedTargetId)
                                    ?: return@Callable EmployeePinResetResult.TargetUserNotFound
                                if (target.businessId != sessionBusinessId) {
                                    return@Callable EmployeePinResetResult.TenantMismatch
                                }
                                val targetRole = runCatching { UserRole.fromStorage(target.role) }.getOrNull()
                                if (targetRole != UserRole.EMPLOYEE) {
                                    return@Callable EmployeePinResetResult.TargetNotEmployee
                                }
                                null
                            }
                        )
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withDatabaseOperation reason.toPinResetRejection()
                        }
                        rejection
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        EmployeePinResetResult.DatabaseError(
                            message = "Gagal mereset PIN sementara karyawan",
                            cause = e
                        )
                    }
                }
                if (preCheckRejection != null) {
                    return@withContext preCheckRejection
                }

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinResetRejection()
                }
                val temporaryPin = pinHasher.generateTemporarySixDigitPin()
                val hashedPin = pinHasher.hashPin(temporaryPin)
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinResetRejection()
                }

                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toPinResetRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                            when (
                                val execution = store.executeWithVerifiedLease(lease) {
                                    db.runInTransaction(
                                        Callable {
                                            validateActiveOwnerSessionSync(db, session)?.let { failure ->
                                                return@Callable failure.toPinResetRejection()
                                            }

                                            val target = db.userDao().getUserByIdSync(trimmedTargetId)
                                                ?: return@Callable EmployeePinResetResult.TargetUserNotFound
                                            if (target.businessId != sessionBusinessId) {
                                                return@Callable EmployeePinResetResult.TenantMismatch
                                            }
                                            val targetRole = runCatching { UserRole.fromStorage(target.role) }.getOrNull()
                                            if (targetRole != UserRole.EMPLOYEE) {
                                                return@Callable EmployeePinResetResult.TargetNotEmployee
                                            }

                                            val beforeMustChangePin = target.mustChangePin == 1
                                            val updatedRows = db.userDao().resetEmployeePinSync(
                                                userId = target.id,
                                                businessId = sessionBusinessId,
                                                pinHash = hashedPin.pinHash,
                                                pinSalt = hashedPin.pinSalt
                                            )
                                            if (updatedRows != 1) {
                                                return@Callable EmployeePinResetResult.TargetUserNotFound
                                            }

                                            val revokedSessionsCount = db.userSessionDao().endAllSessionsForUserSync(
                                                businessId = sessionBusinessId,
                                                userId = target.id,
                                                endedAt = nowUtcMillis
                                            )

                                            db.auditLogDao().insertSync(
                                                AuditLogEntity(
                                                    id = uuidGenerator(),
                                                    businessId = sessionBusinessId,
                                                    actorUserId = sessionActorId,
                                                    actorType = AuditActorType.USER.name,
                                                    action = AuditAction.EMPLOYEE_PIN_RESET,
                                                    entityType = AuditEntityType.USER,
                                                    entityId = target.id,
                                                    beforeData = AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.EMPLOYEE_PIN_RESET,
                                                        fields = mapOf("must_change_pin" to beforeMustChangePin)
                                                    ),
                                                    afterData = AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.EMPLOYEE_PIN_RESET,
                                                        fields = mapOf(
                                                            "must_change_pin" to true,
                                                            "revoked_sessions_count" to revokedSessionsCount
                                                        )
                                                    ),
                                                    reason = null,
                                                    deviceId = resolveValidatedDeviceIdSync(db, sessionBusinessId, session),
                                                    correlationId = null,
                                                    createdAt = nowUtcMillis
                                                )
                                            )

                                            val refreshed = db.userDao().getUserByIdSync(target.id)
                                                ?: target.copy(
                                                    pinHash = hashedPin.pinHash,
                                                    pinSalt = hashedPin.pinSalt,
                                                    mustChangePin = 1
                                                )
                                            EmployeePinResetResult.Reset(
                                                EmployeePinResetOutcome(
                                                    user = refreshed.toDomain(),
                                                    temporaryPin = temporaryPin,
                                                    revokedSessionsCount = revokedSessionsCount
                                                )
                                            )
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toPinResetRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            EmployeePinResetResult.DatabaseError(
                                message = "Gagal mereset PIN sementara karyawan",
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

    override suspend fun getEmployeesForCurrentBusiness(): EmployeeListResult {
        val db = database ?: return EmployeeListResult.UnauthenticatedSession
        val store = sessionStore ?: return EmployeeListResult.UnauthenticatedSession
        val lease = store.acquireMutationLease()
            ?: return EmployeeListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return EmployeeListResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toListRejection()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val failure = db.runInTransaction(
                            Callable { validateActiveOwnerSessionSync(db, session) }
                        )
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withDatabaseOperation reason.toListRejection()
                        }
                        if (failure != null) {
                            return@withDatabaseOperation failure.toListRejection()
                        }
                        val employees = userDao.getEmployeesByBusiness(sessionBusinessId).map { it.toDomain() }
                        EmployeeListResult.Success(employees)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        EmployeeListResult.DatabaseError(
                            message = "Gagal membaca daftar karyawan",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override fun observeEmployees(businessId: String): Flow<List<User>> {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return flowOf(emptyList())
        return databaseOperationCoordinator.observeDatabaseFlow {
            userDao.observeEmployeesByBusiness(trimmed)
                .map { entities -> entities.map { it.toDomain() } }
        }.flowOn(ioDispatcher)
    }

    override suspend fun changeTemporaryPinOnFirstLogin(
        newPin: String,
        confirmPin: String
    ): FirstLoginPinChangeResult {
        if (!pinHasher.isValidPinFormat(newPin)) {
            return FirstLoginPinChangeResult.InvalidPinFormat
        }
        if (newPin != confirmPin) {
            return FirstLoginPinChangeResult.ConfirmPinMismatch
        }

        val db = database ?: return FirstLoginPinChangeResult.UnauthenticatedSession
        val store = sessionStore ?: return FirstLoginPinChangeResult.UnauthenticatedSession
        val lease = store.acquireMutationLease()
            ?: return FirstLoginPinChangeResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionUserId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionUserId.isEmpty()) {
                return FirstLoginPinChangeResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinChangeRejection()
                }

                val preCheck = databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withDatabaseOperation SelfPinValidation.Rejected(reason.toPinChangeRejection())
                    }
                    try {
                        val validation = db.runInTransaction(
                            Callable {
                                validateSelfPinChangeSessionSync(db, session)
                            }
                        )
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withDatabaseOperation SelfPinValidation.Rejected(reason.toPinChangeRejection())
                        }
                        validation
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SelfPinValidation.Rejected(
                            FirstLoginPinChangeResult.DatabaseError(
                                message = "Gagal memperbarui PIN baru pada login pertama",
                                cause = e
                            )
                        )
                    }
                }
                if (preCheck is SelfPinValidation.Rejected) {
                    return@withContext preCheck.result
                }
                val currentEntity = (preCheck as SelfPinValidation.Valid).user

                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinChangeRejection()
                }
                val tempPinOutcome = pinHasher.verifyPin(
                    pin = newPin,
                    storedPinHash = currentEntity.pinHash,
                    storedPinSalt = currentEntity.pinSalt
                )
                if (
                    tempPinOutcome == PinHashVerificationOutcome.Match ||
                    tempPinOutcome == PinHashVerificationOutcome.ReauthenticationUpgradeRequired
                ) {
                    return@withContext FirstLoginPinChangeResult.SameAsTemporaryPin
                }
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinChangeRejection()
                }
                val newHashed = pinHasher.hashPin(newPin)
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toPinChangeRejection()
                }

                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toPinChangeRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                            when (
                                val execution = store.executeWithVerifiedLease(lease) {
                                    db.runInTransaction(
                                        Callable {
                                            val commitCheck = validateSelfPinChangeSessionSync(db, session)
                                            if (commitCheck is SelfPinValidation.Rejected) {
                                                return@Callable commitCheck.result
                                            }
                                            val verifiedUser = (commitCheck as SelfPinValidation.Valid).user
                                            if (verifiedUser.pinHash != currentEntity.pinHash ||
                                                verifiedUser.pinSalt != currentEntity.pinSalt
                                            ) {
                                                return@Callable FirstLoginPinChangeResult.InvalidSession
                                            }

                                            val updatedRows = db.userDao().updatePinAndClearMustChangeSync(
                                                userId = verifiedUser.id,
                                                businessId = sessionBusinessId,
                                                pinHash = newHashed.pinHash,
                                                pinSalt = newHashed.pinSalt
                                            )
                                            if (updatedRows != 1) {
                                                throw IllegalStateException("Pembaruan PIN baru tidak memodifikasi baris pengguna secara atomik")
                                            }

                                            val updatedUser = db.userDao().getUserByIdSync(verifiedUser.id)
                                            if (updatedUser == null || updatedUser.mustChangePin != 0) {
                                                throw IllegalStateException("Status must_change_pin gagal dibersihkan setelah pembaruan PIN")
                                            }

                                            db.auditLogDao().insertSync(
                                                AuditLogEntity(
                                                    id = uuidGenerator(),
                                                    businessId = sessionBusinessId,
                                                    actorUserId = verifiedUser.id,
                                                    actorType = AuditActorType.USER.name,
                                                    action = AuditAction.USER_PIN_CHANGED,
                                                    entityType = AuditEntityType.USER,
                                                    entityId = verifiedUser.id,
                                                    beforeData = AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.USER_PIN_CHANGED,
                                                        fields = mapOf("must_change_pin" to true)
                                                    ),
                                                    afterData = AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.USER_PIN_CHANGED,
                                                        fields = mapOf("must_change_pin" to false)
                                                    ),
                                                    reason = null,
                                                    deviceId = resolveValidatedDeviceIdSync(db, sessionBusinessId, session),
                                                    correlationId = null,
                                                    createdAt = nowUtcMillis
                                                )
                                            )

                                            FirstLoginPinChangeResult.Success(updatedUser.toDomain())
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toPinChangeRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            FirstLoginPinChangeResult.DatabaseError(
                                message = "Gagal memperbarui PIN baru pada login pertama",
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

    private fun validateActiveOwnerSessionSync(
        db: AppDatabase,
        session: AuthenticatedOwnerSession
    ): OwnerSessionFailure? {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()

        val business = db.businessDao().getBusinessByIdSync(sessionBusinessId)
            ?: return OwnerSessionFailure.INVALID_SESSION
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return OwnerSessionFailure.INVALID_SESSION
        }

        val actor = db.userDao().getUserByIdSync(sessionActorId)
            ?: return OwnerSessionFailure.ACTOR_NOT_ACTIVE_OWNER
        if (actor.businessId != business.id) {
            return OwnerSessionFailure.INVALID_SESSION
        }

        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorRole != UserRole.OWNER || actorStatus != UserStatus.ACTIVE) {
            return OwnerSessionFailure.ACTOR_NOT_ACTIVE_OWNER
        }

        val boundUserSessionId = session.userSessionId?.trim()
        if (boundUserSessionId != null) {
            if (boundUserSessionId.isEmpty()) {
                return OwnerSessionFailure.INVALID_SESSION
            }
            val dbSession = db.userSessionDao().getSessionByIdSync(boundUserSessionId)
                ?: return OwnerSessionFailure.INVALID_SESSION
            val dbSessionStatus = runCatching { UserSessionStatus.fromStorage(dbSession.status) }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != actor.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return OwnerSessionFailure.INVALID_SESSION
            }
        }

        return null
    }

    private fun validateSelfPinChangeSessionSync(
        db: AppDatabase,
        session: AuthenticatedOwnerSession
    ): SelfPinValidation {
        val sessionBusinessId = session.businessId.trim()
        val sessionUserId = session.ownerId.trim()

        val business = db.businessDao().getBusinessByIdSync(sessionBusinessId)
            ?: return SelfPinValidation.Rejected(FirstLoginPinChangeResult.InvalidSession)
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return SelfPinValidation.Rejected(FirstLoginPinChangeResult.InvalidSession)
        }

        val user = db.userDao().getUserByIdSync(sessionUserId)
            ?: return SelfPinValidation.Rejected(FirstLoginPinChangeResult.UserNotFound)
        if (user.businessId != business.id) {
            return SelfPinValidation.Rejected(FirstLoginPinChangeResult.InvalidSession)
        }

        val userStatus = runCatching { UserStatus.fromStorage(user.status) }.getOrNull()
        if (userStatus != UserStatus.ACTIVE) {
            return SelfPinValidation.Rejected(FirstLoginPinChangeResult.UserInactive)
        }

        val boundUserSessionId = session.userSessionId?.trim()
        if (boundUserSessionId != null) {
            if (boundUserSessionId.isEmpty()) {
                return SelfPinValidation.Rejected(FirstLoginPinChangeResult.InvalidSession)
            }
            val dbSession = db.userSessionDao().getSessionByIdSync(boundUserSessionId)
                ?: return SelfPinValidation.Rejected(FirstLoginPinChangeResult.InvalidSession)
            val dbSessionStatus = runCatching { UserSessionStatus.fromStorage(dbSession.status) }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != user.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return SelfPinValidation.Rejected(FirstLoginPinChangeResult.InvalidSession)
            }
        }

        if (user.mustChangePin != 1) {
            return SelfPinValidation.Rejected(FirstLoginPinChangeResult.MustChangePinNotRequired)
        }

        return SelfPinValidation.Valid(user)
    }

    private fun resolveValidatedDeviceIdSync(
        db: AppDatabase,
        businessId: String,
        session: AuthenticatedOwnerSession
    ): String? {
        val boundSessionDeviceId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { sessionId -> db.userSessionDao().getSessionByIdSync(sessionId)?.deviceId }
        val candidateId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() }
            ?: boundSessionDeviceId
            ?: return null
        val device = db.registeredDeviceDao().getDeviceByIdSync(candidateId) ?: return null
        return if (device.businessId == businessId) device.id else null
    }

    private enum class OwnerSessionFailure {
        INVALID_SESSION,
        ACTOR_NOT_ACTIVE_OWNER;

        fun toCreationRejection(): EmployeeCreationResult {
            return when (this) {
                INVALID_SESSION -> EmployeeCreationResult.InvalidSession
                ACTOR_NOT_ACTIVE_OWNER -> EmployeeCreationResult.ActorNotActiveOwner
            }
        }

        fun toUpdateRejection(): EmployeeUpdateResult {
            return when (this) {
                INVALID_SESSION -> EmployeeUpdateResult.InvalidSession
                ACTOR_NOT_ACTIVE_OWNER -> EmployeeUpdateResult.ActorNotActiveOwner
            }
        }

        fun toStatusUpdateRejection(): EmployeeStatusUpdateResult {
            return when (this) {
                INVALID_SESSION -> EmployeeStatusUpdateResult.InvalidSession
                ACTOR_NOT_ACTIVE_OWNER -> EmployeeStatusUpdateResult.ActorNotActiveOwner
            }
        }

        fun toPinResetRejection(): EmployeePinResetResult {
            return when (this) {
                INVALID_SESSION -> EmployeePinResetResult.InvalidSession
                ACTOR_NOT_ACTIVE_OWNER -> EmployeePinResetResult.ActorNotActiveOwner
            }
        }

        fun toListRejection(): EmployeeListResult {
            return when (this) {
                INVALID_SESSION -> EmployeeListResult.InvalidSession
                ACTOR_NOT_ACTIVE_OWNER -> EmployeeListResult.ActorNotActiveOwner
            }
        }
    }

    private sealed interface SelfPinValidation {
        data class Valid(val user: UserEntity) : SelfPinValidation
        data class Rejected(val result: FirstLoginPinChangeResult) : SelfPinValidation
    }

    private fun SessionInvalidationReason.toCreationRejection(): EmployeeCreationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> EmployeeCreationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> EmployeeCreationResult.InvalidSession
        }
    }

    private fun SessionInvalidationReason.toUpdateRejection(): EmployeeUpdateResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> EmployeeUpdateResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> EmployeeUpdateResult.InvalidSession
        }
    }

    private fun SessionInvalidationReason.toStatusUpdateRejection(): EmployeeStatusUpdateResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> EmployeeStatusUpdateResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> EmployeeStatusUpdateResult.InvalidSession
        }
    }

    private fun SessionInvalidationReason.toPinResetRejection(): EmployeePinResetResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> EmployeePinResetResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> EmployeePinResetResult.InvalidSession
        }
    }

    private fun SessionInvalidationReason.toListRejection(): EmployeeListResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> EmployeeListResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> EmployeeListResult.InvalidSession
        }
    }

    private fun SessionInvalidationReason.toPinChangeRejection(): FirstLoginPinChangeResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> FirstLoginPinChangeResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> FirstLoginPinChangeResult.InvalidSession
        }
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
}

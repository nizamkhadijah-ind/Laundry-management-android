package com.nizamkhadijah.laundrymanagement.data.repository

import androidx.room.withTransaction
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseStartupDiagnostics
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupOutcome
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SetupValidationField
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHashVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class OnboardingRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val businessDao: BusinessDao,
    private val userDao: UserDao,
    private val pinHasher: PinHasher = PinHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val ownerEntityInserter: suspend (UserEntity) -> Unit = { entity -> userDao.insert(entity) },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : OnboardingRepository {

    constructor(
        database: AppDatabase,
        pinHasher: PinHasher = PinHasher(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        utcTimeProvider: () -> Long = { System.currentTimeMillis() },
        uuidGenerator: () -> String = { UUID.randomUUID().toString() },
        databaseOperationCoordinator: DatabaseOperationCoordinator
    ) : this(
        database = database,
        businessDao = database.businessDao(),
        userDao = database.userDao(),
        pinHasher = pinHasher,
        ioDispatcher = ioDispatcher,
        utcTimeProvider = utcTimeProvider,
        uuidGenerator = uuidGenerator,
        databaseOperationCoordinator = databaseOperationCoordinator
    )

    private val writeMutex = Mutex()
    private val authMutex = Mutex()

    override suspend fun checkStartupStatus(): StartupSetupStatus {
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            // Lock order: ioDispatcher -> DB lease -> Room transaction.
            // withDatabaseOperation stays outside the Room error catch so maintenance rejections propagate.
            databaseOperationCoordinator.withDatabaseOperation {
                coroutineContext.ensureActive()
                DatabaseStartupDiagnostics.beginStartupAttempt()
                try {
                    database.withTransaction {
                        DatabaseStartupDiagnostics.markStartupQueryStarted()
                        val openDbVersion = DatabaseStartupDiagnostics.resolveSafeDbVersion(database)
                        DatabaseStartupDiagnostics.logStartupQueryStart(openDbVersion)

                        val business = businessDao.getPrimaryBusiness()
                        if (business == null) {
                            DatabaseStartupDiagnostics.logStartupQueryResult(
                                outcome = "NeedsFullSetup",
                                hasPrimaryBusiness = false,
                                hasActiveOwner = false,
                                safeDbVersion = openDbVersion
                            )
                            return@withTransaction StartupSetupStatus.NeedsFullSetup
                        }
                        val activeOwner = userDao.getUsersByRoleAndStatus(
                            businessId = business.id,
                            role = UserRole.OWNER.name,
                            status = UserStatus.ACTIVE.name
                        ).firstOrNull()
                        if (activeOwner == null) {
                            DatabaseStartupDiagnostics.logStartupQueryResult(
                                outcome = "NeedsOwnerSetup",
                                hasPrimaryBusiness = true,
                                hasActiveOwner = false,
                                safeDbVersion = openDbVersion
                            )
                            StartupSetupStatus.NeedsOwnerSetup(business.toDomain())
                        } else {
                            DatabaseStartupDiagnostics.logStartupQueryResult(
                                outcome = "Completed",
                                hasPrimaryBusiness = true,
                                hasActiveOwner = true,
                                safeDbVersion = openDbVersion
                            )
                            StartupSetupStatus.Completed(
                                business = business.toDomain(),
                                owner = activeOwner.toDomain()
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    val failedStage = DatabaseStartupDiagnostics.classifyOpenOrQueryFailure(e)
                    val safeDbVersion = DatabaseStartupDiagnostics.resolveSafeDbVersion(database)
                    DatabaseStartupDiagnostics.logFailureIfNeeded(
                        stage = failedStage,
                        throwable = e,
                        safeDbVersion = safeDbVersion,
                        extraContext = "origin=OnboardingRepositoryImpl.checkStartupStatus"
                    )
                    StartupSetupStatus.DatabaseError(
                        message = buildSafeStartupErrorMessage(e),
                        cause = e
                    )
                }
            }
        }
    }

    private fun buildSafeStartupErrorMessage(throwable: Throwable): String {
        val causeSummary = DatabaseStartupDiagnostics.buildCauseChain(throwable)
        return when {
            causeSummary.contains("DEC-154:", ignoreCase = true) ->
                "Gagal membaca status setup awal dari database lokal. Masih terdapat pesanan aktif dari versi aplikasi sebelumnya yang harus diselesaikan atau dibatalkan sebelum pembaruan database."
            causeSummary.contains("Migrasi v5 -> v6 ditolak pada preflight", ignoreCase = true) ->
                "Gagal membaca status setup awal dari database lokal. Data keamanan atau sesi versi sebelumnya tidak memenuhi syarat migrasi."
            else ->
                "Gagal membaca status setup awal dari database lokal"
        }
    }

    override suspend fun submitInitialSetup(input: InitialSetupInput): InitialSetupResult {
        val validatedBusinessName = input.businessName.trim()
        if (validatedBusinessName.isEmpty()) {
            return InitialSetupResult.ValidationError(
                field = SetupValidationField.BUSINESS_NAME,
                message = "Nama usaha wajib diisi"
            )
        }

        val validatedOwnerName = input.ownerName.trim()
        if (validatedOwnerName.isEmpty()) {
            return InitialSetupResult.ValidationError(
                field = SetupValidationField.OWNER_NAME,
                message = "Nama pemilik wajib diisi"
            )
        }

        val validatedTimezone = resolveValidatedTimezone(input.businessTimezone)
            ?: return InitialSetupResult.ValidationError(
                field = SetupValidationField.BUSINESS_TIMEZONE,
                message = "Zona waktu usaha tidak valid"
            )

        if (!pinHasher.isValidPinFormat(input.pin)) {
            return InitialSetupResult.ValidationError(
                field = SetupValidationField.PIN,
                message = "PIN harus terdiri dari tepat 6 digit angka"
            )
        }

        if (input.pin != input.confirmPin) {
            return InitialSetupResult.ValidationError(
                field = SetupValidationField.CONFIRM_PIN,
                message = "Konfirmasi PIN tidak cocok"
            )
        }

        val normalizedAddress = input.businessAddress?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedPhone = input.ownerPhone?.trim()?.takeIf { it.isNotEmpty() }

        // Lock order: ioDispatcher -> DB lease #1 (pre-check) -> PBKDF2 hashing (no DB lease/mutex) -> DB lease #2 -> writeMutex -> Room transaction.
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            val preCheckRejection = databaseOperationCoordinator.withDatabaseOperation {
                coroutineContext.ensureActive()
                try {
                    if (businessDao.getPrimaryBusiness() != null) {
                        InitialSetupResult.BusinessAlreadyExists
                    } else {
                        null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    InitialSetupResult.DatabaseError(
                        message = "Gagal menyimpan data usaha dan akun pemilik secara lokal",
                        cause = e
                    )
                }
            }
            if (preCheckRejection != null) {
                return@withContext preCheckRejection
            }

            coroutineContext.ensureActive()
            // Hash PIN outside any DB lease, mutex, and SQLite write transaction.
            val hashedPin = try {
                pinHasher.hashPin(input.pin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DatabaseMaintenanceInProgressException) {
                throw e
            } catch (e: Exception) {
                return@withContext InitialSetupResult.DatabaseError(
                    message = "Gagal menyimpan data usaha dan akun pemilik secara lokal",
                    cause = e
                )
            }

            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    coroutineContext.ensureActive()
                    try {
                        database.withTransaction {
                            if (businessDao.getPrimaryBusiness() != null) {
                                return@withTransaction InitialSetupResult.BusinessAlreadyExists
                            }

                            val nowUtcMillis = utcTimeProvider()
                            val businessEntity = BusinessEntity(
                                id = uuidGenerator(),
                                centralBusinessId = null,
                                businessName = validatedBusinessName,
                                ownerName = validatedOwnerName,
                                ownerPhone = normalizedPhone,
                                businessAddress = normalizedAddress,
                                businessStatus = BusinessStatus.ACTIVE.name,
                                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                                identityVerifiedAt = null,
                                businessTimezone = validatedTimezone,
                                createdAt = nowUtcMillis,
                                updatedAt = nowUtcMillis
                            )
                            businessDao.insert(businessEntity)

                            val ownerEntity = UserEntity(
                                id = uuidGenerator(),
                                businessId = businessEntity.id,
                                displayName = businessEntity.ownerName,
                                phone = businessEntity.ownerPhone,
                                pinHash = hashedPin.pinHash,
                                pinSalt = hashedPin.pinSalt,
                                role = UserRole.OWNER.name,
                                status = UserStatus.ACTIVE.name,
                                createdAt = nowUtcMillis,
                                lastLoginAt = null
                            )
                            ownerEntityInserter(ownerEntity)

                            if (database.openHelper.writableDatabase.version >= 10) {
                                seedDefaultMediumWorkflowInTx(
                                    businessId = businessEntity.id,
                                    ownerId = ownerEntity.id,
                                    nowUtcMillis = nowUtcMillis
                                )
                            }

                            if (database.openHelper.writableDatabase.version >= 13) {
                                seedDefaultOperatingHoursInTx(
                                    businessId = businessEntity.id,
                                    nowUtcMillis = nowUtcMillis
                                )
                            }

                            if (database.openHelper.writableDatabase.version >= 14) {
                                seedDefaultReceiptTemplatesInTx(
                                    businessId = businessEntity.id,
                                    nowUtcMillis = nowUtcMillis
                                )
                            }

                            InitialSetupResult.Success(
                                InitialSetupOutcome(
                                    business = businessEntity.toDomain(),
                                    owner = ownerEntity.toDomain()
                                )
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (e: Exception) {
                        InitialSetupResult.DatabaseError(
                            message = "Gagal menyimpan data usaha dan akun pemilik secara lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun completeOwnerSetupForExistingBusiness(
        input: CompleteOwnerSetupInput
    ): InitialSetupResult {
        if (!pinHasher.isValidPinFormat(input.pin)) {
            return InitialSetupResult.ValidationError(
                field = SetupValidationField.PIN,
                message = "PIN harus terdiri dari tepat 6 digit angka"
            )
        }

        if (input.pin != input.confirmPin) {
            return InitialSetupResult.ValidationError(
                field = SetupValidationField.CONFIRM_PIN,
                message = "Konfirmasi PIN tidak cocok"
            )
        }

        // Lock order: ioDispatcher -> DB lease #1 (pre-check) -> PBKDF2 hashing (no DB lease/mutex) -> DB lease #2 -> writeMutex -> Room transaction.
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            val preCheckRejection = databaseOperationCoordinator.withDatabaseOperation {
                coroutineContext.ensureActive()
                try {
                    val precheckBusiness = businessDao.getPrimaryBusiness()
                        ?: return@withDatabaseOperation InitialSetupResult.PrimaryBusinessNotFound
                    if (
                        userDao.countUsersByRoleAndStatus(
                            businessId = precheckBusiness.id,
                            role = UserRole.OWNER.name,
                            status = UserStatus.ACTIVE.name
                        ) > 0
                    ) {
                        InitialSetupResult.OwnerAlreadyExists
                    } else {
                        null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DatabaseMaintenanceInProgressException) {
                    throw e
                } catch (e: Exception) {
                    InitialSetupResult.DatabaseError(
                        message = "Gagal menyimpan akun pemilik usaha lokal",
                        cause = e
                    )
                }
            }
            if (preCheckRejection != null) {
                return@withContext preCheckRejection
            }

            coroutineContext.ensureActive()
            val hashedPin = try {
                pinHasher.hashPin(input.pin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DatabaseMaintenanceInProgressException) {
                throw e
            } catch (e: Exception) {
                return@withContext InitialSetupResult.DatabaseError(
                    message = "Gagal menyimpan akun pemilik usaha lokal",
                    cause = e
                )
            }

            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    coroutineContext.ensureActive()
                    try {
                        database.withTransaction {
                            val existingBusiness = businessDao.getPrimaryBusiness()
                                ?: return@withTransaction InitialSetupResult.PrimaryBusinessNotFound

                            if (
                                userDao.countUsersByRoleAndStatus(
                                    businessId = existingBusiness.id,
                                    role = UserRole.OWNER.name,
                                    status = UserStatus.ACTIVE.name
                                ) > 0
                            ) {
                                return@withTransaction InitialSetupResult.OwnerAlreadyExists
                            }

                            val nowUtcMillis = utcTimeProvider()
                            val ownerEntity = UserEntity(
                                id = uuidGenerator(),
                                businessId = existingBusiness.id,
                                displayName = existingBusiness.ownerName,
                                phone = existingBusiness.ownerPhone,
                                pinHash = hashedPin.pinHash,
                                pinSalt = hashedPin.pinSalt,
                                role = UserRole.OWNER.name,
                                status = UserStatus.ACTIVE.name,
                                createdAt = nowUtcMillis,
                                lastLoginAt = null
                            )
                            ownerEntityInserter(ownerEntity)

                            if (database.openHelper.writableDatabase.version >= 10) {
                                seedDefaultMediumWorkflowInTx(
                                    businessId = existingBusiness.id,
                                    ownerId = ownerEntity.id,
                                    nowUtcMillis = nowUtcMillis
                                )
                            }

                            if (database.openHelper.writableDatabase.version >= 13) {
                                seedDefaultOperatingHoursInTx(
                                    businessId = existingBusiness.id,
                                    nowUtcMillis = nowUtcMillis
                                )
                            }

                            if (database.openHelper.writableDatabase.version >= 14) {
                                seedDefaultReceiptTemplatesInTx(
                                    businessId = existingBusiness.id,
                                    nowUtcMillis = nowUtcMillis
                                )
                            }

                            InitialSetupResult.Success(
                                InitialSetupOutcome(
                                    business = existingBusiness.toDomain(),
                                    owner = ownerEntity.toDomain()
                                )
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (e: Exception) {
                        InitialSetupResult.DatabaseError(
                            message = "Gagal menyimpan akun pemilik usaha lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun verifyActiveOwnerPin(pin: String): OwnerPinAuthResult {
        if (!pinHasher.isValidPinFormat(pin)) {
            return OwnerPinAuthResult.InvalidPinFormat
        }

        // Lock order: ioDispatcher -> DB lease -> authMutex -> Room transaction; PBKDF2 verify runs outside DB lease and mutex.
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            val snapshotResult = databaseOperationCoordinator.withDatabaseOperation {
                authMutex.withLock {
                    coroutineContext.ensureActive()
                    try {
                        val loaded = database.withTransaction {
                            val business = businessDao.getPrimaryBusiness()
                                ?: return@withTransaction null to null
                            val activeOwner = userDao.getUsersByRoleAndStatus(
                                businessId = business.id,
                                role = UserRole.OWNER.name,
                                status = UserStatus.ACTIVE.name
                            ).firstOrNull()
                            business to activeOwner
                        }
                        OwnerPinSnapshotResult.Loaded(loaded.first, loaded.second)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (e: Exception) {
                        OwnerPinSnapshotResult.Failed(e)
                    }
                }
            }

            val snapshot = when (snapshotResult) {
                is OwnerPinSnapshotResult.Loaded -> snapshotResult
                is OwnerPinSnapshotResult.Failed -> return@withContext OwnerPinAuthResult.DatabaseError(
                    message = "Gagal memverifikasi PIN pemilik dari database lokal",
                    cause = snapshotResult.cause
                )
            }

            val businessEntity = snapshot.business
                ?: return@withContext OwnerPinAuthResult.PrimaryBusinessNotFound
            val ownerEntity = snapshot.owner
                ?: return@withContext OwnerPinAuthResult.ActiveOwnerNotFound

            if (UserStatus.fromStorage(ownerEntity.status) != UserStatus.ACTIVE) {
                return@withContext OwnerPinAuthResult.UserInactive
            }

            coroutineContext.ensureActive()
            try {
                when (
                    pinHasher.verifyPin(
                        pin = pin,
                        storedPinHash = ownerEntity.pinHash,
                        storedPinSalt = ownerEntity.pinSalt
                    )
                ) {
                    PinHashVerificationOutcome.Match -> {
                        OwnerPinAuthResult.Verified(
                            business = businessEntity.toDomain(),
                            owner = ownerEntity.toDomain()
                        )
                    }
                    PinHashVerificationOutcome.Mismatch -> {
                        OwnerPinAuthResult.InvalidCredentials
                    }
                    PinHashVerificationOutcome.ReauthenticationUpgradeRequired -> {
                        OwnerPinAuthResult.ReauthenticationUpgradeRequired
                    }
                    PinHashVerificationOutcome.UnrecognizedFormat -> {
                        OwnerPinAuthResult.UnrecognizedHashFormat
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DatabaseMaintenanceInProgressException) {
                throw e
            } catch (e: Exception) {
                OwnerPinAuthResult.DatabaseError(
                    message = "Gagal memverifikasi PIN pemilik dari database lokal",
                    cause = e
                )
            }
        }
    }

    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    private fun seedDefaultMediumWorkflowInTx(
        businessId: String,
        ownerId: String,
        nowUtcMillis: Long
    ) {
        DomainCRepositorySupport.seedDefaultMediumWorkflowIfMissingInActiveTx(
            database = database,
            access = OnboardingWorkflowWriteAccess,
            businessId = businessId,
            actorUserId = ownerId,
            nowUtcMillis = nowUtcMillis,
            uuidGenerator = uuidGenerator,
            writeAudit = false
        )
    }

    private fun seedDefaultOperatingHoursInTx(
        businessId: String,
        nowUtcMillis: Long
    ) {
        DomainGRepositorySupport.seedDefaultOperatingHoursIfMissingInActiveTx(
            database = database,
            businessId = businessId,
            nowUtcMillis = nowUtcMillis,
            uuidGenerator = uuidGenerator
        )
    }

    private fun seedDefaultReceiptTemplatesInTx(
        businessId: String,
        nowUtcMillis: Long
    ) {
        DomainGRepositorySupport.seedDefaultReceiptTemplatesIfMissingInActiveTx(
            database = database,
            businessId = businessId,
            nowUtcMillis = nowUtcMillis,
            uuidGenerator = uuidGenerator
        )
    }

    private fun resolveValidatedTimezone(rawTimezone: String): String? {
        val trimmed = rawTimezone.trim()
        val candidate = trimmed.ifEmpty { DEFAULT_BUSINESS_TIMEZONE }
        return runCatching {
            ZoneId.of(candidate).id
        }.getOrNull()
    }

    private fun BusinessEntity.toDomain(): Business {
        return Business(
            id = id,
            centralBusinessId = centralBusinessId,
            businessName = businessName,
            ownerName = ownerName,
            ownerPhone = ownerPhone,
            businessAddress = businessAddress,
            businessStatus = BusinessStatus.fromStorage(businessStatus),
            registrationStatus = RegistrationStatus.fromStorage(registrationStatus),
            identityVerifiedAt = identityVerifiedAt,
            businessTimezone = businessTimezone,
            createdAt = createdAt,
            updatedAt = updatedAt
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

    private sealed interface OwnerPinSnapshotResult {
        data class Loaded(val business: BusinessEntity?, val owner: UserEntity?) : OwnerPinSnapshotResult
        data class Failed(val cause: Exception) : OwnerPinSnapshotResult
    }
}

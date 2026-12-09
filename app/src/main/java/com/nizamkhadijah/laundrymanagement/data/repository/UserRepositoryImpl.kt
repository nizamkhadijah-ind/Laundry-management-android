package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.CreateInitialOwnerDaoOutcome
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHashVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class UserRepositoryImpl(
    private val userDao: UserDao,
    private val pinHasher: PinHasher = PinHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : UserRepository {

    private val createOwnerMutex = Mutex()

    override suspend fun createInitialOwner(pin: String): UserResult<User> {
        if (!pinHasher.isValidPinFormat(pin)) {
            return UserResult.ValidationError(
                field = "pin",
                message = "PIN harus terdiri dari tepat 6 digit angka"
            )
        }

        return createOwnerMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    val hashedPin = pinHasher.hashPin(pin)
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

    override suspend fun verifyUserPin(userId: String, pin: String): PinVerificationResult {
        val trimmedUserId = userId.trim()
        if (trimmedUserId.isEmpty()) {
            return PinVerificationResult.UserNotFound
        }

        if (!pinHasher.isValidPinFormat(pin)) {
            return PinVerificationResult.InvalidPinFormat
        }

        return withContext(ioDispatcher) {
            try {
                val userEntity = userDao.getUserById(trimmedUserId)
                    ?: return@withContext PinVerificationResult.UserNotFound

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

    override suspend fun getPrimaryBusinessOwner(): UserResult<User?> {
        return withContext(ioDispatcher) {
            try {
                val business = userDao.getPrimaryBusinessForOwnerSetup()
                    ?: return@withContext UserResult.Success(null)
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

    override fun observeUsers(businessId: String): Flow<List<User>> {
        return userDao.observeUsersByBusiness(businessId)
            .map { entities -> entities.map { it.toDomain() } }
            .flowOn(ioDispatcher)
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
            lastLoginAt = lastLoginAt
        )
    }
}

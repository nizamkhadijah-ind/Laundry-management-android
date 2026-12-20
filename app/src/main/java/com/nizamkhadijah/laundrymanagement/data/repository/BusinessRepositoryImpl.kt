package com.nizamkhadijah.laundrymanagement.data.repository

import androidx.room.withTransaction
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.PrimaryBusinessCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UpdateBusinessProfileInput
import java.time.ZoneId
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

/**
 * Room-backed [BusinessRepository] implementation.
 *
 * Maintenance coordination coverage (M6-01B-01):
 * - Protected by [databaseOperationCoordinator]: [createPrimaryBusiness],
 *   [getPrimaryBusiness], [updatePrimaryBusinessProfile], and [hasPrimaryBusiness].
 * - NOT yet protected: [observePrimaryBusiness] (reactive Room [Flow] cannot hold an
 *   operation lease across its collection lifetime; deferred to a dedicated milestone).
 */
class BusinessRepositoryImpl(
    private val businessDao: BusinessDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val database: AppDatabase? = null,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator()
) : BusinessRepository {

    private val writeMutex = Mutex()

    override suspend fun createPrimaryBusiness(input: CreateBusinessInput): BusinessResult<Business> {
        val validatedName = input.businessName.trim()
        if (validatedName.isEmpty()) {
            return BusinessResult.ValidationError(
                field = "business_name",
                message = "Nama usaha wajib diisi"
            )
        }

        val validatedOwner = input.ownerName.trim()
        if (validatedOwner.isEmpty()) {
            return BusinessResult.ValidationError(
                field = "owner_name",
                message = "Nama pemilik wajib diisi"
            )
        }

        val validatedTimezone = resolveValidatedTimezone(input.businessTimezone)
            ?: return BusinessResult.ValidationError(
                field = "business_timezone",
                message = "Zona waktu usaha tidak valid"
            )

        val normalizedPhone = input.ownerPhone?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedAddress = input.businessAddress?.trim()?.takeIf { it.isNotEmpty() }

        // Lock order: databaseOperationCoordinator lease -> writeMutex -> Room transaction.
        // withDatabaseOperation stays outside the Room error catch so maintenance gate
        // rejections propagate as DatabaseMaintenanceInProgressException.
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        val entity = BusinessEntity(
                            id = uuidGenerator(),
                            centralBusinessId = null,
                            businessName = validatedName,
                            ownerName = validatedOwner,
                            ownerPhone = normalizedPhone,
                            businessAddress = normalizedAddress,
                            businessStatus = BusinessStatus.ACTIVE.name,
                            registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                            identityVerifiedAt = null,
                            businessTimezone = validatedTimezone,
                            createdAt = nowUtcMillis,
                            updatedAt = nowUtcMillis
                        )

                        val inserted = if (database != null) {
                            database.withTransaction {
                                val created = businessDao.insertIfEmpty(entity)
                                if (created && database.openHelper.writableDatabase.version >= 13) {
                                    DomainGRepositorySupport.seedDefaultOperatingHoursIfMissingInActiveTx(
                                        database = database,
                                        businessId = entity.id,
                                        nowUtcMillis = nowUtcMillis,
                                        uuidGenerator = uuidGenerator
                                    )
                                }
                                if (created && database.openHelper.writableDatabase.version >= 14) {
                                    DomainGRepositorySupport.seedDefaultReceiptTemplatesIfMissingInActiveTx(
                                        database = database,
                                        businessId = entity.id,
                                        nowUtcMillis = nowUtcMillis,
                                        uuidGenerator = uuidGenerator
                                    )
                                }
                                created
                            }
                        } else {
                            businessDao.insertIfEmpty(entity)
                        }
                        if (!inserted) {
                            BusinessResult.BusinessAlreadyExists
                        } else {
                            BusinessResult.Success(entity.toDomain())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        BusinessResult.DatabaseError(
                            message = "Gagal menyimpan data usaha lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun getPrimaryBusiness(): BusinessResult<Business?> {
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    BusinessResult.Success(businessDao.getPrimaryBusiness()?.toDomain())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    BusinessResult.DatabaseError(
                        message = "Gagal membaca data usaha lokal",
                        cause = e
                    )
                }
            }
        }
    }

    /**
     * Observes the primary business reactively from Room.
     *
     * NOTE (M6-01B-01): This [Flow] is intentionally NOT wrapped in
     * [DatabaseOperationCoordinator.withDatabaseOperation] because a lease must not
     * remain held across the Flow's collection lifetime. Reactive Flow protection is
     * deferred to a later milestone, so this path remains unprotected against maintenance.
     */
    override fun observePrimaryBusiness(): Flow<Business?> {
        return businessDao.observePrimaryBusiness()
            .map { entity -> entity?.toDomain() }
            .flowOn(ioDispatcher)
    }

    override suspend fun updatePrimaryBusinessProfile(
        input: UpdateBusinessProfileInput
    ): BusinessResult<Business> {
        val validatedName = input.businessName.trim()
        if (validatedName.isEmpty()) {
            return BusinessResult.ValidationError(
                field = "business_name",
                message = "Nama usaha wajib diisi"
            )
        }

        val validatedOwner = input.ownerName.trim()
        if (validatedOwner.isEmpty()) {
            return BusinessResult.ValidationError(
                field = "owner_name",
                message = "Nama pemilik wajib diisi"
            )
        }

        val validatedTimezone = resolveValidatedTimezone(input.businessTimezone)
            ?: return BusinessResult.ValidationError(
                field = "business_timezone",
                message = "Zona waktu usaha tidak valid"
            )

        val normalizedPhone = input.ownerPhone?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedAddress = input.businessAddress?.trim()?.takeIf { it.isNotEmpty() }

        // Lock order: databaseOperationCoordinator lease -> writeMutex -> Room transaction.
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    try {
                        val updatedEntity = businessDao.updatePrimaryBusinessProfileAtomically(
                            businessName = validatedName,
                            ownerName = validatedOwner,
                            ownerPhone = normalizedPhone,
                            businessAddress = normalizedAddress,
                            businessTimezone = validatedTimezone,
                            nowUtcMillisProvider = utcTimeProvider
                        )
                        if (updatedEntity == null) {
                            BusinessResult.BusinessNotFound
                        } else {
                            BusinessResult.Success(updatedEntity.toDomain())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        BusinessResult.DatabaseError(
                            message = "Gagal memperbarui profil usaha lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun hasPrimaryBusiness(): PrimaryBusinessCheckResult {
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                try {
                    if (businessDao.count() > 0) {
                        PrimaryBusinessCheckResult.Found
                    } else {
                        PrimaryBusinessCheckResult.NotFound
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PrimaryBusinessCheckResult.DatabaseError(
                        message = "Gagal memeriksa keberadaan data usaha lokal",
                        cause = e
                    )
                }
            }
        }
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
}

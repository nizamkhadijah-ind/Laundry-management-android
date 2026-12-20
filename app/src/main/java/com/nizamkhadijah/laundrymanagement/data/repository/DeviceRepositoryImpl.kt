package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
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

/**
 * Room-backed [DeviceRepository] implementation.
 *
 * Maintenance coordination coverage (M6-01B-02):
 * - Protected by [databaseOperationCoordinator]: [ensureCurrentDeviceRegistered],
 *   [getDeviceById], [getPrimaryActiveDevice], and [touchLastSeen].
 * - NOT yet protected: [observeDevices] (reactive Room [Flow] cannot hold an
 *   operation lease across its collection lifetime; deferred to a dedicated design).
 */
class DeviceRepositoryImpl(
    private val database: AppDatabase,
    private val installationIdentityStore: InstallationIdentityStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : DeviceRepository {

    private val businessDao = database.businessDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun ensureCurrentDeviceRegistered(
        businessId: String,
        deviceName: String,
        deviceType: DeviceType
    ): DeviceRegistrationResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return DeviceRegistrationResult.InvalidInput
        }
        val normalizedDeviceName = deviceName.trim().ifEmpty { DEFAULT_DEVICE_NAME }

        return withContext(ioDispatcher) {
            // Perform DataStore installation ID lookup BEFORE acquiring the DB lease or writeMutex
            // so non-Room I/O never blocks maintenance draining.
            val installationId = try {
                installationIdentityStore.getOrCreateInstallationId().trim()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext DeviceRegistrationResult.DatabaseError(
                    message = "Gagal mendaftarkan perangkat lokal",
                    cause = e
                )
            }
            if (installationId.isEmpty()) {
                return@withContext DeviceRegistrationResult.InvalidInput
            }

            // Lock order: databaseOperationCoordinator lease -> writeMutex -> Room transaction.
            // withDatabaseOperation stays outside the Room error catch so maintenance gate
            // rejections propagate as DatabaseMaintenanceInProgressException.
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        val candidateId = uuidGenerator()

                        database.runInTransaction(
                            Callable {
                                val business = businessDao.getBusinessByIdSync(trimmedBusinessId)
                                    ?: return@Callable DeviceRegistrationResult.BusinessNotFound

                                val businessStatus = runCatching {
                                    BusinessStatus.fromStorage(business.businessStatus)
                                }.getOrNull()
                                if (businessStatus != BusinessStatus.ACTIVE) {
                                    return@Callable DeviceRegistrationResult.BusinessInactive
                                }

                                val existingForInstallation = registeredDeviceDao.getDeviceByInstallationIdSync(
                                    businessId = business.id,
                                    appInstallationId = installationId
                                )
                                if (existingForInstallation != null) {
                                    return@Callable when (
                                        runCatching { DeviceStatus.fromStorage(existingForInstallation.status) }.getOrNull()
                                    ) {
                                        DeviceStatus.ACTIVE -> {
                                            registeredDeviceDao.updateActiveDeviceMetadataSync(
                                                deviceId = existingForInstallation.id,
                                                businessId = business.id,
                                                deviceName = normalizedDeviceName,
                                                deviceType = deviceType.name,
                                                lastSeenAt = nowUtcMillis
                                            )
                                            val refreshed = registeredDeviceDao.getDeviceByIdSync(existingForInstallation.id)
                                                ?: existingForInstallation.copy(
                                                    deviceName = normalizedDeviceName,
                                                    deviceType = deviceType.name,
                                                    lastSeenAt = nowUtcMillis
                                                )
                                            DeviceRegistrationResult.Success(refreshed.toDomain())
                                        }
                                        DeviceStatus.REVOKED -> DeviceRegistrationResult.DeviceRevoked
                                        DeviceStatus.REPLACED -> DeviceRegistrationResult.DeviceReplaced
                                        null -> DeviceRegistrationResult.DatabaseError(
                                            message = "Status perangkat lokal tidak dikenali"
                                        )
                                    }
                                }

                                val existingPrimary = registeredDeviceDao.getPrimaryActiveDeviceSync(business.id)
                                if (existingPrimary != null) {
                                    return@Callable DeviceRegistrationResult.PrimaryDeviceAlreadyExists
                                }

                                val newEntity = RegisteredDeviceEntity(
                                    id = candidateId,
                                    businessId = business.id,
                                    deviceName = normalizedDeviceName,
                                    deviceType = deviceType.name,
                                    appInstallationId = installationId,
                                    centralDeviceId = null,
                                    isPrimary = 1,
                                    status = DeviceStatus.ACTIVE.name,
                                    registeredAt = nowUtcMillis,
                                    lastSeenAt = nowUtcMillis
                                )
                                registeredDeviceDao.insertSync(newEntity)
                                auditLogDao.insertSync(
                                    AuditLogEntity(
                                        id = uuidGenerator(),
                                        businessId = business.id,
                                        actorUserId = null,
                                        actorType = AuditActorType.SYSTEM.name,
                                        action = AuditAction.DEVICE_REGISTERED,
                                        entityType = AuditEntityType.REGISTERED_DEVICE,
                                        entityId = newEntity.id,
                                        beforeData = null,
                                        afterData = AuditPayloadSerializer.serializeForAction(
                                            action = AuditAction.DEVICE_REGISTERED,
                                            fields = mapOf(
                                                "device_id" to newEntity.id,
                                                "device_type" to newEntity.deviceType,
                                                "status" to newEntity.status,
                                                "is_primary" to (newEntity.isPrimary == 1)
                                            )
                                        ),
                                        reason = null,
                                        deviceId = newEntity.id,
                                        correlationId = null,
                                        createdAt = nowUtcMillis
                                    )
                                )
                                DeviceRegistrationResult.Success(newEntity.toDomain())
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        DeviceRegistrationResult.DatabaseError(
                            message = "Gagal mendaftarkan perangkat lokal",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun getDeviceById(deviceId: String): RegisteredDevice? {
        val trimmedId = deviceId.trim()
        if (trimmedId.isEmpty()) return null
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                registeredDeviceDao.getDeviceById(trimmedId)?.toDomain()
            }
        }
    }

    override suspend fun getPrimaryActiveDevice(businessId: String): RegisteredDevice? {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return null
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                registeredDeviceDao.getPrimaryActiveDevice(trimmedBusinessId)?.toDomain()
            }
        }
    }

    override suspend fun touchLastSeen(businessId: String, deviceId: String): Boolean {
        val trimmedBusinessId = businessId.trim()
        val trimmedDeviceId = deviceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDeviceId.isEmpty()) return false
        // Lock order: databaseOperationCoordinator lease -> writeMutex -> Room transaction.
        // withDatabaseOperation stays outside the Room error catch so maintenance gate
        // rejections propagate as DatabaseMaintenanceInProgressException.
        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    try {
                        database.runInTransaction(
                            Callable {
                                val device = registeredDeviceDao.getDeviceByIdSync(trimmedDeviceId)
                                    ?: return@Callable false
                                if (device.businessId != trimmedBusinessId) return@Callable false
                                if (runCatching { DeviceStatus.fromStorage(device.status) }.getOrNull() != DeviceStatus.ACTIVE) {
                                    return@Callable false
                                }
                                registeredDeviceDao.updateLastSeenSync(
                                    deviceId = trimmedDeviceId,
                                    businessId = trimmedBusinessId,
                                    lastSeenAt = utcTimeProvider()
                                ) > 0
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
    }

    /**
     * Observes registered devices reactively from Room.
     *
     * NOTE (M6-01B-02): This [Flow] is intentionally NOT wrapped in
     * [DatabaseOperationCoordinator.withDatabaseOperation] because a lease must not
     * remain held across the Flow's collection lifetime. Reactive Flow protection
     * requires a dedicated maintenance design in a later milestone and currently
     * remains unprotected.
     */
    override fun observeDevices(businessId: String): Flow<List<RegisteredDevice>> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return flowOf(emptyList())
        return registeredDeviceDao.observeDevicesByBusiness(trimmedBusinessId)
            .map { entities -> entities.map { it.toDomain() } }
            .flowOn(ioDispatcher)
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

    companion object {
        const val DEFAULT_DEVICE_NAME = "Perangkat Android"
    }
}

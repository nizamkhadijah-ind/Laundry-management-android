package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RegisteredDeviceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.TenantRegistrationRequestDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.computeNextUpdatedAt
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TenantRegistrationRequestEntity
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDerivationResult
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDeriver
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrProtocolError
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrProtocolResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestCodec
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestContract
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestPayload
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestRecord
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationStateSnapshot
import com.nizamkhadijah.laundrymanagement.domain.repository.TenantRegistrationRepository
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Room-backed implementation of [TenantRegistrationRepository] for M7-03.
 *
 * Cross-device restore safety:
 * - Backup/restore archives SQLite `registered_devices` (source device's `app_installation_id`),
 *   while `InstallationIdentityStore` (Preferences DataStore) remains bound to the target device.
 * - If an active primary device row already exists with a different `app_installation_id`,
 *   this repository explicitly surfaces [TenantRegistrationRequestResult.DeviceConflict]
 *   (or populates `deviceConflictMessage` on read) instead of silently deleting the old device row
 *   or falsely verifying the new device.
 */
class TenantRegistrationRepositoryImpl(
    private val database: AppDatabase,
    private val businessDao: BusinessDao = database.businessDao(),
    private val registeredDeviceDao: RegisteredDeviceDao = database.registeredDeviceDao(),
    private val requestDao: TenantRegistrationRequestDao = database.tenantRegistrationRequestDao(),
    private val installationIdentityStore: InstallationIdentityStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val secureRandom: SecureRandom = SecureRandom(),
    private val challengeGenerator: () -> String = {
        DeviceIdentityDeriver.generateChallengeId(secureRandom)
    },
    private val digestProvider: () -> MessageDigest = { MessageDigest.getInstance("SHA-256") },
    private val ttlMillis: Long = TenantQrRequestContract.MAX_TTL_MILLIS
) : TenantRegistrationRepository {

    private val writeMutex = Mutex()

    init {
        require(ttlMillis in 1L..TenantQrRequestContract.MAX_TTL_MILLIS) {
            "TTL QR request harus berada di antara 1..${TenantQrRequestContract.MAX_TTL_MILLIS} ms"
        }
    }

    override suspend fun loadCurrentState(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> {
        val identity = readAndDeriveDeviceIdentity()
        val derived = when (identity) {
            is IdentityLoadOutcome.Ready -> identity.derived to identity.installationId
            is IdentityLoadOutcome.Failure -> return identity.result
        }
        val (deviceIdentity, installationId) = derived

        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        database.runInTransaction(
                            Callable {
                                val businessEntity = businessDao.getPrimaryBusinessSync()
                                    ?: return@Callable TenantRegistrationRequestResult.BusinessNotFound
                                val business = businessEntity.toDomain()

                                val existingPrimary = registeredDeviceDao.getPrimaryActiveDeviceSync(business.id)
                                val conflictMessage = if (
                                    existingPrimary != null &&
                                    existingPrimary.appInstallationId != installationId
                                ) {
                                    buildDeviceConflictMessage(existingPrimary.id)
                                } else {
                                    null
                                }

                                val latestEntity = requestDao.getLatestForTenantAndDeviceSync(
                                    tenantId = business.id,
                                    deviceId = deviceIdentity.deviceId
                                )
                                val effectiveLatest = latestEntity?.toDomainWithEffectiveExpiry(nowUtcMillis)

                                val activeWirePayload = if (
                                    business.registrationStatus != RegistrationStatus.VERIFIED &&
                                    conflictMessage == null &&
                                    effectiveLatest != null &&
                                    effectiveLatest.status == TenantRegistrationRequestStatus.ACTIVE
                                ) {
                                    when (val encoded = TenantQrRequestCodec.encodeWire(effectiveLatest.toWirePayload())) {
                                        is TenantQrProtocolResult.Success -> encoded.value
                                        is TenantQrProtocolResult.Failure -> {
                                            return@Callable TenantRegistrationRequestResult.PayloadValidationError(
                                                encoded.error.toIndonesianMessage()
                                            )
                                        }
                                    }
                                } else {
                                    null
                                }

                                TenantRegistrationRequestResult.Success(
                                    data = TenantRegistrationStateSnapshot(
                                        business = business,
                                        registrationStatus = business.registrationStatus,
                                        deviceId = deviceIdentity.deviceId,
                                        deviceFingerprint = deviceIdentity.deviceFingerprint,
                                        latestRequest = effectiveLatest,
                                        activeWirePayload = activeWirePayload,
                                        deviceConflictMessage = conflictMessage
                                    ),
                                    reusedExisting = effectiveLatest?.status == TenantRegistrationRequestStatus.ACTIVE
                                )
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        TenantRegistrationRequestResult.DatabaseError(
                            message = "Gagal memuat status registrasi tenant: ${e.message ?: "kesalahan database"}.",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    override suspend fun createOrReuseRequest(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> {
        return createOrReuseInternal()
    }

    override suspend fun regenerateExpiredRequest(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> {
        return createOrReuseInternal()
    }

    private suspend fun createOrReuseInternal(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> {
        val identity = readAndDeriveDeviceIdentity()
        val (deviceIdentity, installationId) = when (identity) {
            is IdentityLoadOutcome.Ready -> identity.derived to identity.installationId
            is IdentityLoadOutcome.Failure -> return identity.result
        }

        return withContext(ioDispatcher) {
            databaseOperationCoordinator.withDatabaseOperation {
                writeMutex.withLock {
                    try {
                        val nowUtcMillis = utcTimeProvider()
                        database.runInTransaction(
                            Callable {
                                val businessEntity = businessDao.getPrimaryBusinessSync()
                                    ?: return@Callable TenantRegistrationRequestResult.BusinessNotFound
                                val business = businessEntity.toDomain()

                                if (business.registrationStatus == RegistrationStatus.VERIFIED) {
                                    return@Callable TenantRegistrationRequestResult.AlreadyVerified(business)
                                }

                                val existingPrimary = registeredDeviceDao.getPrimaryActiveDeviceSync(business.id)
                                if (existingPrimary != null && existingPrimary.appInstallationId != installationId) {
                                    return@Callable TenantRegistrationRequestResult.DeviceConflict(
                                        existingPrimaryDeviceId = existingPrimary.id,
                                        message = buildDeviceConflictMessage(existingPrimary.id)
                                    )
                                }

                                val existingActive = requestDao.getActiveForTenantAndDeviceSync(
                                    tenantId = business.id,
                                    deviceId = deviceIdentity.deviceId
                                )

                                if (existingActive != null && existingActive.expiresAt > nowUtcMillis) {
                                    val domainRecord = existingActive.toDomain()
                                    val wire = when (val encoded = TenantQrRequestCodec.encodeWire(domainRecord.toWirePayload())) {
                                        is TenantQrProtocolResult.Success -> encoded.value
                                        is TenantQrProtocolResult.Failure -> {
                                            return@Callable TenantRegistrationRequestResult.PayloadValidationError(
                                                encoded.error.toIndonesianMessage()
                                            )
                                        }
                                    }

                                    if (business.registrationStatus != RegistrationStatus.PENDING) {
                                        val nextBusinessUpdatedAt = computeNextUpdatedAt(
                                            previousUpdatedAt = businessEntity.updatedAt,
                                            nowUtcMillis = nowUtcMillis
                                        )
                                        businessDao.updateRegistrationStatusToPendingSync(
                                            businessId = business.id,
                                            updatedAt = nextBusinessUpdatedAt
                                        )
                                    }
                                    val refreshedBusiness = businessDao.getBusinessByIdSync(business.id)?.toDomain()
                                        ?: business

                                    return@Callable TenantRegistrationRequestResult.Success(
                                        data = TenantRegistrationStateSnapshot(
                                            business = refreshedBusiness,
                                            registrationStatus = refreshedBusiness.registrationStatus,
                                            deviceId = deviceIdentity.deviceId,
                                            deviceFingerprint = deviceIdentity.deviceFingerprint,
                                            latestRequest = domainRecord,
                                            activeWirePayload = wire
                                        ),
                                        reusedExisting = true
                                    )
                                }

                                if (existingActive != null && existingActive.expiresAt <= nowUtcMillis) {
                                    val expiredUpdatedAt = computeNextUpdatedAt(
                                        previousUpdatedAt = existingActive.updatedAt,
                                        nowUtcMillis = nowUtcMillis
                                    )
                                    requestDao.updateStatusSync(
                                        requestId = existingActive.requestId,
                                        newStatus = TenantRegistrationRequestStatus.EXPIRED.name,
                                        updatedAt = expiredUpdatedAt
                                    )
                                }

                                val requestId = uuidGenerator().trim()
                                val challengeId = challengeGenerator().trim()
                                val issuedAt = nowUtcMillis
                                val expiresAt = Math.addExact(issuedAt, ttlMillis)

                                val payload = TenantQrRequestPayload(
                                    schemaVersion = TenantQrRequestContract.SCHEMA_VERSION,
                                    requestId = requestId,
                                    challengeId = challengeId,
                                    issuedAt = issuedAt,
                                    expiresAt = expiresAt,
                                    productId = TenantQrRequestContract.PRODUCT_ID,
                                    tenantId = business.id,
                                    deviceId = deviceIdentity.deviceId,
                                    deviceFingerprint = deviceIdentity.deviceFingerprint,
                                    requestType = TenantQrRequestContract.REQUEST_TYPE_REGISTER_TENANT,
                                    currentSequence = TenantQrRequestContract.INITIAL_SEQUENCE
                                )

                                val wire = when (val encoded = TenantQrRequestCodec.encodeWire(payload)) {
                                    is TenantQrProtocolResult.Success -> encoded.value
                                    is TenantQrProtocolResult.Failure -> {
                                        return@Callable TenantRegistrationRequestResult.PayloadValidationError(
                                            encoded.error.toIndonesianMessage()
                                        )
                                    }
                                }

                                val entity = TenantRegistrationRequestEntity(
                                    requestId = payload.requestId,
                                    businessId = business.id,
                                    tenantId = payload.tenantId,
                                    deviceId = payload.deviceId,
                                    deviceFingerprint = payload.deviceFingerprint,
                                    challengeId = payload.challengeId,
                                    issuedAt = payload.issuedAt,
                                    expiresAt = payload.expiresAt,
                                    requestType = payload.requestType,
                                    currentSequence = payload.currentSequence,
                                    status = TenantRegistrationRequestStatus.ACTIVE.name,
                                    createdAt = issuedAt,
                                    updatedAt = issuedAt
                                )

                                requestDao.insertSync(entity)

                                val nextBusinessUpdatedAt = computeNextUpdatedAt(
                                    previousUpdatedAt = businessEntity.updatedAt,
                                    nowUtcMillis = nowUtcMillis
                                )
                                businessDao.updateRegistrationStatusToPendingSync(
                                    businessId = business.id,
                                    updatedAt = nextBusinessUpdatedAt
                                )

                                val refreshedBusiness = businessDao.getBusinessByIdSync(business.id)?.toDomain()
                                    ?: error("Data bisnis utama tidak ditemukan setelah pembaruan status registrasi.")

                                TenantRegistrationRequestResult.Success(
                                    data = TenantRegistrationStateSnapshot(
                                        business = refreshedBusiness,
                                        registrationStatus = refreshedBusiness.registrationStatus,
                                        deviceId = deviceIdentity.deviceId,
                                        deviceFingerprint = deviceIdentity.deviceFingerprint,
                                        latestRequest = entity.toDomain(),
                                        activeWirePayload = wire
                                    ),
                                    reusedExisting = false
                                )
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        TenantRegistrationRequestResult.DatabaseError(
                            message = "Gagal menyimpan permintaan registrasi QR: ${e.message ?: "kesalahan database"}.",
                            cause = e
                        )
                    }
                }
            }
        }
    }

    private suspend fun readAndDeriveDeviceIdentity(): IdentityLoadOutcome {
        // Strictly outside the DB operation lease to avoid holding DB gate during DataStore I/O.
        val rawInstallationId = try {
            installationIdentityStore.getOrCreateInstallationId()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return IdentityLoadOutcome.Failure(
                TenantRegistrationRequestResult.IdentityStoreError(
                    message = "Gagal membaca identitas instalasi perangkat dari penyimpanan lokal.",
                    cause = e
                )
            )
        }

        return when (
            val derived = DeviceIdentityDeriver.deriveFromInstallationId(
                rawInstallationUuid = rawInstallationId,
                digestProvider = digestProvider
            )
        ) {
            is DeviceIdentityDerivationResult.Success -> {
                IdentityLoadOutcome.Ready(
                    installationId = rawInstallationId.trim(),
                    derived = derived
                )
            }
            is DeviceIdentityDerivationResult.InvalidInstallationId -> {
                IdentityLoadOutcome.Failure(
                    TenantRegistrationRequestResult.InvalidInstallationId(derived.message)
                )
            }
            is DeviceIdentityDerivationResult.CryptoUnavailable -> {
                IdentityLoadOutcome.Failure(
                    TenantRegistrationRequestResult.CryptoUnavailable(
                        message = derived.message,
                        cause = derived.cause
                    )
                )
            }
        }
    }

    private fun buildDeviceConflictMessage(existingPrimaryDeviceId: String): String {
        return "Konflik perangkat utama terdeteksi (perangkat terdaftar: $existingPrimaryDeviceId). " +
            "Kemungkinan database dipulihkan dari perangkat lain. Data perangkat lama tidak dihapus; " +
            "gunakan alur penggantian perangkat resmi saat tersedia."
    }

    private sealed interface IdentityLoadOutcome {
        data class Ready(
            val installationId: String,
            val derived: DeviceIdentityDerivationResult.Success
        ) : IdentityLoadOutcome

        data class Failure(
            val result: TenantRegistrationRequestResult<Nothing>
        ) : IdentityLoadOutcome
    }
}

private fun BusinessEntity.toDomain(): Business = Business(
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

private fun TenantRegistrationRequestEntity.toDomain(): TenantRegistrationRequestRecord =
    TenantRegistrationRequestRecord(
        requestId = requestId,
        businessId = businessId,
        tenantId = tenantId,
        deviceId = deviceId,
        deviceFingerprint = deviceFingerprint,
        challengeId = challengeId,
        issuedAt = issuedAt,
        expiresAt = expiresAt,
        requestType = requestType,
        currentSequence = currentSequence,
        status = TenantRegistrationRequestStatus.fromStorage(status),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

private fun TenantRegistrationRequestEntity.toDomainWithEffectiveExpiry(
    nowUtcMillis: Long
): TenantRegistrationRequestRecord {
    val base = toDomain()
    return if (base.status == TenantRegistrationRequestStatus.ACTIVE && base.expiresAt <= nowUtcMillis) {
        base.copy(status = TenantRegistrationRequestStatus.EXPIRED)
    } else {
        base
    }
}

internal fun TenantQrProtocolError.toIndonesianMessage(): String = when (this) {
    is TenantQrProtocolError.InvalidEnvelope -> message
    is TenantQrProtocolError.PayloadTooLarge ->
        "Ukuran payload QR ($actualBytes byte) melebihi batas maksimum ($maxBytes byte)."
    is TenantQrProtocolError.InvalidBase64Url -> message
    is TenantQrProtocolError.InvalidUtf8 -> message
    is TenantQrProtocolError.MalformedPayload -> message
    is TenantQrProtocolError.MissingField -> "Field wajib '$field' tidak ditemukan."
    is TenantQrProtocolError.DuplicateField -> "Field duplikat '$field' ditemukan."
    is TenantQrProtocolError.WrongFieldOrder ->
        "Urutan field tidak sesuai: diharapkan '$expectedField', ditemukan '$actualField'."
    is TenantQrProtocolError.UnexpectedField -> "Field tidak dikenal '$field' ditemukan."
    is TenantQrProtocolError.InvalidFieldValue -> "Nilai field '$field' tidak valid: $message"
    is TenantQrProtocolError.ExpiredRequest -> "Permintaan QR telah kedaluwarsa."
    is TenantQrProtocolError.FutureTimestamp -> "Waktu pembuatan permintaan QR berada di masa depan."
    is TenantQrProtocolError.BindingMismatch ->
        "Identitas '$field' tidak sesuai (diharapkan '$expected', ditemukan '$actual')."
}

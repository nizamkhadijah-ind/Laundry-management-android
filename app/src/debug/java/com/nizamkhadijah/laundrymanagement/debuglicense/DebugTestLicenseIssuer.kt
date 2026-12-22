package com.nizamkhadijah.laundrymanagement.debuglicense

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2ClaimsCanonicalEncoder
import com.nizamkhadijah.laundrymanagement.domain.license.H2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseContract
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseStatus
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.SystemH2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.VerifiedOrderEntitlement
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DebugTestLicenseSnapshot(
    val business: BusinessEntity? = null,
    val statusCategory: H2LocalLicenseStatusCategory = H2LocalLicenseStatusCategory.NOT_AVAILABLE,
    val verifiedEntitlement: VerifiedOrderEntitlement? = null,
    val cachedSigningKeyId: String? = null,
    val cachedLicenseVersion: Long? = null,
    val cachedValidUntilMillis: Long? = null,
    val failure: H2VerificationFailure? = null,
    val activeDebugKeyId: String = "",
    val keyAlias: String = DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS,
    val keystoreError: String? = null
)

internal sealed interface DebugTestLicenseIssueResult {
    data class IssuedAndVerified(
        val business: BusinessEntity,
        val persisted: LicenseCacheEntity,
        val verifiedEntitlement: VerifiedOrderEntitlement,
        val signingKeyId: String,
        val keyAlias: String
    ) : DebugTestLicenseIssueResult

    data class Rejected(
        val userSafeReason: String,
        val failure: H2VerificationFailure? = null
    ) : DebugTestLicenseIssueResult
}

/**
 * Debug-only local H2 test license issuer.
 *
 * Enforces every security step without bypassing H2:
 * 1. Resolves active local business directly from Room `BusinessDao` (never free-text ID input).
 * 2. Requires a usable ECDSA P-256 key from [DebugTestSigningProvider] (`AndroidKeyStore` on runtime).
 * 3. Verifies that the active H2 verifier public key matches the signing key before issuing.
 * 4. Builds canonical H2 claims with `ACTIVE` status, limited expiry, and `UNLIMITED` entitlement.
 * 5. Canonicalizes via RFC 8785 JCS and signs using [DebugTestSigningProvider].
 * 6. Persists strictly through [H2LicenseVerificationService.verifyAndPersist].
 * 7. Re-reads & re-verifies strictly through [H2LicenseVerificationService.getVerifiedEntitlement].
 * 8. Declares success ONLY when both step 6 and step 7 succeed.
 */
internal class DebugTestLicenseIssuer(
    private val database: AppDatabase,
    private val h2LicenseVerificationService: H2LicenseVerificationService,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val keyManager: DebugTestSigningProvider = DebugTestLicenseKeyManager.shared,
    private val verifierRegistry: H2PinnedPublicKeyRegistry = keyManager,
    private val clock: H2Clock = SystemH2Clock,
    private val validityDurationMillis: Long = DEFAULT_TEST_LICENSE_VALIDITY_MILLIS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null
) {

    private inline fun <T> withDbLease(crossinline block: () -> T): T {
        val coordinator = databaseOperationCoordinator ?: return block()
        return coordinator.withDatabaseOperationBlocking { block() }
    }

    suspend fun inspectCurrentState(targetBusinessId: String? = null): DebugTestLicenseSnapshot =
        withContext(ioDispatcher) {
            val keyInit = keyManager.ensureInitialized()
            val activeDebugKeyId = when (keyInit) {
                is DebugKeyInitResult.Ready -> keyInit.info.signingKeyId
                is DebugKeyInitResult.Unavailable -> ""
            }
            val keystoreError = (keyInit as? DebugKeyInitResult.Unavailable)?.userSafeReason

            val business = resolveBusinessFromDatabase(targetBusinessId)
                ?: return@withContext DebugTestLicenseSnapshot(
                    business = null,
                    statusCategory = H2LocalLicenseStatusCategory.NOT_AVAILABLE,
                    activeDebugKeyId = activeDebugKeyId,
                    keyAlias = keyManager.keyAlias,
                    keystoreError = keystoreError
                )

            val cachedRows = try {
                withDbLease {
                    database.licenseCacheDao().getAllByBusinessSync(business.id)
                }
            } catch (_: SQLiteException) {
                emptyList()
            }
            val singleCachedRow = cachedRows.singleOrNull()

            when (val verification = h2LicenseVerificationService.getVerifiedEntitlement(business.id)) {
                is H2VerificationResult.Verified -> {
                    val ent = verification.value
                    DebugTestLicenseSnapshot(
                        business = business,
                        statusCategory = H2LocalLicenseStatusCategory.VALID,
                        verifiedEntitlement = ent,
                        cachedSigningKeyId = singleCachedRow?.signingKeyId,
                        cachedLicenseVersion = ent.licenseVersion,
                        cachedValidUntilMillis = ent.validUntil,
                        failure = null,
                        activeDebugKeyId = activeDebugKeyId,
                        keyAlias = keyManager.keyAlias,
                        keystoreError = keystoreError
                    )
                }
                is H2VerificationResult.Rejected -> {
                    val failure = verification.failure
                    DebugTestLicenseSnapshot(
                        business = business,
                        statusCategory = mapFailureToCategory(failure),
                        verifiedEntitlement = null,
                        cachedSigningKeyId = singleCachedRow?.signingKeyId,
                        cachedLicenseVersion = singleCachedRow?.licenseVersion,
                        cachedValidUntilMillis = singleCachedRow?.validUntil,
                        failure = failure,
                        activeDebugKeyId = activeDebugKeyId,
                        keyAlias = keyManager.keyAlias,
                        keystoreError = keystoreError
                    )
                }
            }
        }

    suspend fun issueAndVerifyTestLicense(targetBusinessId: String? = null): DebugTestLicenseIssueResult =
        withContext(ioDispatcher) {
            val business = resolveBusinessFromDatabase(targetBusinessId)
                ?: return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Profil usaha lokal belum ditemukan di database. Selesaikan setup usaha terlebih dahulu."
                )

            if (business.businessStatus != BusinessStatus.ACTIVE.name) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Usaha '${business.businessName}' berstatus ${business.businessStatus}. Hanya usaha ACTIVE yang dapat diberi lisensi uji."
                )
            }

            if (validityDurationMillis <= 0L) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Durasi masa berlaku lisensi uji tidak valid."
                )
            }

            val debugCentralLicenseId = buildDebugCentralLicenseId(business.id)
            val existingRows = try {
                withDbLease {
                    database.licenseCacheDao().getAllByBusinessSync(business.id)
                }
            } catch (e: SQLiteException) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Gagal membaca cache lisensi lokal dari SQLite.",
                    failure = H2VerificationFailure.PersistenceRejected(e.message ?: "SQLite error")
                )
            }

            val nonDebugRow = existingRows.firstOrNull { it.centralLicenseId != debugCentralLicenseId }
            if (nonDebugRow != null) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Sudah terdapat cache lisensi dengan identitas lain pada usaha ini; penerbitan lisensi uji dibatalkan demi mencegah konflik identitas."
                )
            }

            val keyInfo = when (val keyInit = keyManager.ensureInitialized()) {
                is DebugKeyInitResult.Ready -> keyInit.info
                is DebugKeyInitResult.Unavailable -> {
                    return@withContext DebugTestLicenseIssueResult.Rejected(
                        userSafeReason = keyInit.userSafeReason
                    )
                }
            }

            val expectedPublicKeyBytes = try {
                Base64.getDecoder().decode(keyInfo.publicKeySpkiBase64)
            } catch (_: IllegalArgumentException) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Format public key perangkat Debug tidak valid."
                )
            }
            val verifierPublicKey = verifierRegistry.findPublicKey(keyInfo.signingKeyId)
            if (verifierPublicKey == null || !verifierPublicKey.publicKey.encoded.contentEquals(expectedPublicKeyBytes)) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Kunci penandatanganan (${keyInfo.signingKeyId}) tidak tersedia atau tidak cocok dengan public key verifier H2. Provisioning dihentikan."
                )
            }

            val existingDebugRow = existingRows.firstOrNull { it.centralLicenseId == debugCentralLicenseId }
            val nextVersion = (existingDebugRow?.licenseVersion ?: 0L) + 1L

            val nowUtcMillis = clock.nowUtcMillis()
            val validUntilMillis = try {
                Math.addExact(nowUtcMillis, validityDurationMillis)
            } catch (_: ArithmeticException) {
                return@withContext DebugTestLicenseIssueResult.Rejected(
                    userSafeReason = "Batas waktu masa berlaku lisensi melebihi kapasitas angka aman."
                )
            }

            val snapshotJson = H2ClaimsCanonicalEncoder.encodeSnapshotToJson(
                schemaVersion = H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1,
                orderCreateEnabled = true,
                orderCreateMode = H2OrderCreateMode.UNLIMITED.name
            )
            val rawClaimsJson = H2ClaimsCanonicalEncoder.encodeClaimsToJson(
                schemaVersion = H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1,
                businessId = business.id,
                centralLicenseId = debugCentralLicenseId,
                licenseStatus = H2LicenseStatus.ACTIVE.name,
                packageCode = DEBUG_TEST_PACKAGE_CODE,
                licenseVersion = nextVersion,
                issuedAt = nowUtcMillis,
                validUntil = validUntilMillis,
                lastValidatedAt = nowUtcMillis,
                canonicalSnapshotObjectJson = snapshotJson
            )

            val canonicalBytes = when (val canonicalRes = jcsCanonicalizer.canonicalize(rawClaimsJson)) {
                is H2VerificationResult.Verified -> canonicalRes.value
                is H2VerificationResult.Rejected -> {
                    return@withContext DebugTestLicenseIssueResult.Rejected(
                        userSafeReason = formatSafeFailureMessage(canonicalRes.failure),
                        failure = canonicalRes.failure
                    )
                }
            }

            val signatureBase64Der = when (val signResult = keyManager.signCanonicalClaims(canonicalBytes)) {
                is DebugClaimsSignResult.Signed -> signResult.signatureBase64Der
                is DebugClaimsSignResult.Failed -> {
                    return@withContext DebugTestLicenseIssueResult.Rejected(
                        userSafeReason = signResult.userSafeReason
                    )
                }
            }

            val writeRequest = H2LicenseWriteRequest(
                businessId = business.id,
                centralLicenseId = debugCentralLicenseId,
                rawClaimsJson = rawClaimsJson,
                signaturePayload = signatureBase64Der,
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyInfo.signingKeyId
            )

            val persisted = when (val writeResult = h2LicenseVerificationService.verifyAndPersist(writeRequest)) {
                is H2VerificationResult.Verified -> writeResult.value
                is H2VerificationResult.Rejected -> {
                    return@withContext DebugTestLicenseIssueResult.Rejected(
                        userSafeReason = formatSafeFailureMessage(writeResult.failure),
                        failure = writeResult.failure
                    )
                }
            }

            val verifiedEntitlement = when (
                val readBackResult = h2LicenseVerificationService.getVerifiedEntitlement(
                    businessId = business.id,
                    centralLicenseId = persisted.centralLicenseId
                )
            ) {
                is H2VerificationResult.Verified -> readBackResult.value
                is H2VerificationResult.Rejected -> {
                    return@withContext DebugTestLicenseIssueResult.Rejected(
                        userSafeReason = formatSafeFailureMessage(readBackResult.failure),
                        failure = readBackResult.failure
                    )
                }
            }

            DebugTestLicenseIssueResult.IssuedAndVerified(
                business = business,
                persisted = persisted,
                verifiedEntitlement = verifiedEntitlement,
                signingKeyId = keyInfo.signingKeyId,
                keyAlias = keyInfo.keyAlias
            )
        }

    private suspend fun resolveBusinessFromDatabase(targetBusinessId: String?): BusinessEntity? {
        return try {
            val normalizedId = targetBusinessId?.trim()?.takeIf { it.isNotEmpty() }
            val queryBlock: suspend () -> BusinessEntity? = {
                if (normalizedId != null) {
                    database.businessDao().getBusinessByIdSync(normalizedId)
                } else {
                    database.businessDao().getPrimaryBusiness()
                }
            }
            val coordinator = databaseOperationCoordinator
            if (coordinator != null) {
                coordinator.withDatabaseOperation { queryBlock() }
            } else {
                queryBlock()
            }
        } catch (_: SQLiteException) {
            null
        }
    }

    private fun mapFailureToCategory(failure: H2VerificationFailure): H2LocalLicenseStatusCategory {
        return when (failure) {
            is H2VerificationFailure.LicenseCacheMissing -> H2LocalLicenseStatusCategory.NOT_AVAILABLE
            is H2VerificationFailure.LicenseExpiredValidUntil,
            is H2VerificationFailure.OfflineValidationWindowExpired -> H2LocalLicenseStatusCategory.EXPIRED
            is H2VerificationFailure.LicenseStatusNotActive -> when (failure.status) {
                H2LicenseStatus.EXPIRED -> H2LocalLicenseStatusCategory.EXPIRED
                H2LicenseStatus.REVOKED,
                H2LicenseStatus.SUSPENDED -> H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED
                H2LicenseStatus.ACTIVE -> H2LocalLicenseStatusCategory.INVALID
            }
            else -> H2LocalLicenseStatusCategory.INVALID
        }
    }

    companion object {
        const val DEBUG_TEST_PACKAGE_CODE: String = "DEBUG_TEST_UNLIMITED"
        const val DEFAULT_TEST_LICENSE_VALIDITY_MILLIS: Long = 14L * 24L * 60L * 60L * 1000L

        fun buildDebugCentralLicenseId(businessId: String): String =
            "debug-test-license-$businessId"

        fun formatSafeFailureMessage(failure: H2VerificationFailure): String {
            return when (failure) {
                is H2VerificationFailure.UnknownSigningKey ->
                    "Verifikasi ditolak: signing key tidak dikenali oleh verifier aktif."
                is H2VerificationFailure.InvalidSignature,
                is H2VerificationFailure.MalformedBase64Signature,
                is H2VerificationFailure.MalformedDerSignature ->
                    "Verifikasi ditolak: tanda tangan kriptografis ECDSA P-256 tidak valid."
                is H2VerificationFailure.BusinessIdMismatch ->
                    "Verifikasi ditolak: identitas usaha pada klaim lisensi tidak cocok."
                is H2VerificationFailure.LicenseExpiredValidUntil,
                is H2VerificationFailure.OfflineValidationWindowExpired ->
                    "Verifikasi ditolak: masa berlaku atau batas offline 30 hari telah berakhir."
                is H2VerificationFailure.LicenseStatusNotActive ->
                    "Verifikasi ditolak: status lisensi ${failure.status.name} tidak aktif."
                is H2VerificationFailure.ClockRollbackDetected ->
                    "Verifikasi ditolak: waktu perangkat terdeteksi mundur dari pembaruan terakhir."
                is H2VerificationFailure.VersionRollback,
                is H2VerificationFailure.ValidationTimestampRollback,
                is H2VerificationFailure.SameVersionPayloadMutation ->
                    "Verifikasi ditolak: aturan monotonik versi/waktu lisensi tidak terpenuhi."
                is H2VerificationFailure.PersistenceRejected ->
                    "Gagal menyimpan lisensi terverifikasi ke database lokal."
                else -> "Verifikasi H2 gagal: validasi klaim atau entitas tidak lolos."
            }
        }
    }
}

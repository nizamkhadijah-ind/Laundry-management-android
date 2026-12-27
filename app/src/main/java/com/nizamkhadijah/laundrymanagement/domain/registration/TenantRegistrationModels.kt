package com.nizamkhadijah.laundrymanagement.domain.registration

import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus

/**
 * Contract constants and domain models for M7-03 QR Tenant Registration Request.
 *
 * Security invariants:
 * - Requests are unsigned and untrusted transport artifacts.
 * - Never treat a generated QR Request as verification or approval.
 * - Never store private keys or set centralBusinessId from a QR Request.
 */
object TenantQrRequestContract {
    const val ENVELOPE_PREFIX = "SBQR-REQ|v1|"
    const val SCHEMA_VERSION = "v1"
    const val PRODUCT_ID = "LAUNDRY_MANAGEMENT"
    const val REQUEST_TYPE_REGISTER_TENANT = "REGISTER_TENANT"
    const val INITIAL_SEQUENCE = 0L
    const val MAX_TTL_MILLIS = 600_000L
    const val CHALLENGE_BYTE_LENGTH = 32
    const val DEVICE_ID_PREFIX = "dev-"
    const val DEVICE_ID_HEX_LENGTH = 16
    const val DEVICE_FINGERPRINT_HEX_LENGTH = 64
    const val MAX_PAYLOAD_BYTES = 2_048
    const val MAX_WIRE_BYTES = 4_096
    const val MAX_FUTURE_CLOCK_SKEW_MILLIS = 60_000L

    val ORDERED_FIELD_NAMES: List<String> = listOf(
        "schema_version",
        "request_id",
        "challenge_id",
        "issued_at",
        "expires_at",
        "product_id",
        "tenant_id",
        "device_id",
        "device_fingerprint",
        "request_type",
        "current_sequence"
    )
}

enum class TenantRegistrationRequestStatus {
    ACTIVE,
    EXPIRED,
    CONSUMED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): TenantRegistrationRequestStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status QR request tidak dikenali: $value")
        }
    }
}

data class TenantQrRequestPayload(
    val schemaVersion: String,
    val requestId: String,
    val challengeId: String,
    val issuedAt: Long,
    val expiresAt: Long,
    val productId: String,
    val tenantId: String,
    val deviceId: String,
    val deviceFingerprint: String,
    val requestType: String,
    val currentSequence: Long
)

data class TenantRegistrationRequestRecord(
    val requestId: String,
    val businessId: String,
    val tenantId: String,
    val deviceId: String,
    val deviceFingerprint: String,
    val challengeId: String,
    val issuedAt: Long,
    val expiresAt: Long,
    val requestType: String,
    val currentSequence: Long,
    val status: TenantRegistrationRequestStatus,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toWirePayload(): TenantQrRequestPayload = TenantQrRequestPayload(
        schemaVersion = TenantQrRequestContract.SCHEMA_VERSION,
        requestId = requestId,
        challengeId = challengeId,
        issuedAt = issuedAt,
        expiresAt = expiresAt,
        productId = TenantQrRequestContract.PRODUCT_ID,
        tenantId = tenantId,
        deviceId = deviceId,
        deviceFingerprint = deviceFingerprint,
        requestType = requestType,
        currentSequence = currentSequence
    )
}

sealed interface TenantQrProtocolError {
    data class InvalidEnvelope(val message: String) : TenantQrProtocolError
    data class PayloadTooLarge(val actualBytes: Int, val maxBytes: Int) : TenantQrProtocolError
    data class InvalidBase64Url(val message: String) : TenantQrProtocolError
    data class InvalidUtf8(val message: String) : TenantQrProtocolError
    data class MalformedPayload(val message: String) : TenantQrProtocolError
    data class MissingField(val field: String) : TenantQrProtocolError
    data class DuplicateField(val field: String) : TenantQrProtocolError
    data class WrongFieldOrder(val expectedField: String, val actualField: String) : TenantQrProtocolError
    data class UnexpectedField(val field: String) : TenantQrProtocolError
    data class InvalidFieldValue(val field: String, val message: String) : TenantQrProtocolError
    data class ExpiredRequest(val expiresAt: Long, val nowEpochMillis: Long) : TenantQrProtocolError
    data class FutureTimestamp(val issuedAt: Long, val nowEpochMillis: Long) : TenantQrProtocolError
    data class BindingMismatch(val field: String, val expected: String, val actual: String) : TenantQrProtocolError
}

sealed interface TenantQrProtocolResult<out T> {
    data class Success<T>(val value: T) : TenantQrProtocolResult<T>
    data class Failure(val error: TenantQrProtocolError) : TenantQrProtocolResult<Nothing>
}

data class TenantRegistrationStateSnapshot(
    val business: Business,
    val registrationStatus: RegistrationStatus,
    val deviceId: String,
    val deviceFingerprint: String,
    val latestRequest: TenantRegistrationRequestRecord?,
    val activeWirePayload: String?,
    val deviceConflictMessage: String? = null
)

sealed interface TenantRegistrationRequestResult<out T> {
    data class Success<T>(
        val data: T,
        val reusedExisting: Boolean = false
    ) : TenantRegistrationRequestResult<T>

    data object BusinessNotFound : TenantRegistrationRequestResult<Nothing>
    data class AlreadyVerified(val business: Business) : TenantRegistrationRequestResult<Nothing>
    data class DeviceConflict(
        val existingPrimaryDeviceId: String,
        val message: String
    ) : TenantRegistrationRequestResult<Nothing>

    data class InvalidInstallationId(val message: String) : TenantRegistrationRequestResult<Nothing>
    data class IdentityStoreError(val message: String, val cause: Throwable? = null) : TenantRegistrationRequestResult<Nothing>
    data class CryptoUnavailable(val message: String, val cause: Throwable? = null) : TenantRegistrationRequestResult<Nothing>
    data class PayloadValidationError(val message: String) : TenantRegistrationRequestResult<Nothing>
    data class DatabaseError(val message: String, val cause: Throwable? = null) : TenantRegistrationRequestResult<Nothing>
}

package com.nizamkhadijah.laundrymanagement.domain.registration

import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

sealed interface DeviceIdentityDerivationResult {
    data class Success(
        val deviceFingerprint: String,
        val deviceId: String
    ) : DeviceIdentityDerivationResult

    data class InvalidInstallationId(val message: String) : DeviceIdentityDerivationResult
    data class CryptoUnavailable(val message: String, val cause: Throwable? = null) : DeviceIdentityDerivationResult
}

/**
 * Derives protocol-level `device_fingerprint` and `device_id` from the existing
 * installation UUID stored by [com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore].
 *
 * Does NOT generate a new installation UUID and does NOT replace `RegisteredDeviceEntity.id`.
 */
object DeviceIdentityDeriver {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val FINGERPRINT_REGEX = Regex("^[0-9a-f]{${TenantQrRequestContract.DEVICE_FINGERPRINT_HEX_LENGTH}}$")

    fun deriveFromInstallationId(
        rawInstallationUuid: String,
        digestProvider: () -> MessageDigest = { MessageDigest.getInstance("SHA-256") }
    ): DeviceIdentityDerivationResult {
        val normalized = rawInstallationUuid.trim()
        if (normalized.isEmpty()) {
            return DeviceIdentityDerivationResult.InvalidInstallationId(
                "Installation UUID kosong dan tidak dapat dipakai untuk identitas perangkat."
            )
        }
        if (!isStrictUuid(normalized)) {
            return DeviceIdentityDerivationResult.InvalidInstallationId(
                "Format installation UUID tidak valid."
            )
        }

        val digest = try {
            digestProvider()
        } catch (e: NoSuchAlgorithmException) {
            return DeviceIdentityDerivationResult.CryptoUnavailable(
                message = "Algoritma SHA-256 tidak tersedia pada perangkat ini.",
                cause = e
            )
        }

        val hashBytes = digest.digest(normalized.toByteArray(Charsets.UTF_8))
        val fingerprint = toLowercaseHex(hashBytes)
        if (!FINGERPRINT_REGEX.matches(fingerprint)) {
            return DeviceIdentityDerivationResult.CryptoUnavailable(
                message = "Hasil hash SHA-256 tidak sesuai panjang 64 karakter heksadesimal."
            )
        }
        val deviceId = deriveDeviceId(fingerprint)
        return DeviceIdentityDerivationResult.Success(
            deviceFingerprint = fingerprint,
            deviceId = deviceId
        )
    }

    fun deriveDeviceId(deviceFingerprint: String): String {
        require(FINGERPRINT_REGEX.matches(deviceFingerprint)) {
            "device_fingerprint harus berupa 64 karakter heksadesimal huruf kecil"
        }
        return TenantQrRequestContract.DEVICE_ID_PREFIX +
            deviceFingerprint.substring(0, TenantQrRequestContract.DEVICE_ID_HEX_LENGTH)
    }

    fun generateChallengeId(secureRandom: SecureRandom = SecureRandom()): String {
        val challengeBytes = ByteArray(TenantQrRequestContract.CHALLENGE_BYTE_LENGTH)
        secureRandom.nextBytes(challengeBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(challengeBytes)
    }

    fun isStrictUuid(value: String): Boolean {
        if (value.length != 36) return false
        return try {
            UUID.fromString(value).toString().equals(value, ignoreCase = true)
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun isValidFingerprint(value: String): Boolean = FINGERPRINT_REGEX.matches(value)

    private fun toLowercaseHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }
}

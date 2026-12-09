package com.nizamkhadijah.laundrymanagement.domain.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class HashedPin(
    val pinHash: String,
    val pinSalt: String
)

sealed interface PinHashVerificationOutcome {
    data object Match : PinHashVerificationOutcome
    data object Mismatch : PinHashVerificationOutcome
    data object UnrecognizedFormat : PinHashVerificationOutcome
}

class PinHasher(
    private val secureRandom: SecureRandom = SecureRandom(),
    private val defaultIterations: Int = DEFAULT_ITERATIONS
) {
    init {
        require(defaultIterations in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
            "Jumlah iterasi KDF berada di luar batas aman"
        }
    }

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }
    }

    fun hashPin(pin: String): HashedPin {
        require(isValidPinFormat(pin)) { "Format PIN harus tepat 6 digit angka ASCII" }

        val saltBytes = ByteArray(SALT_LENGTH_BYTES)
        secureRandom.nextBytes(saltBytes)

        val pinChars = pin.toCharArray()
        val derivedBytes = try {
            deriveKey(
                pinChars = pinChars,
                saltBytes = saltBytes,
                iterations = defaultIterations,
                keyLengthBits = KEY_LENGTH_BITS
            )
        } finally {
            pinChars.fill('\u0000')
        }

        return try {
            val encodedSalt = encoder.encodeToString(saltBytes)
            val encodedDerived = encoder.encodeToString(derivedBytes)
            val formattedHash = listOf(
                ALGORITHM_ID,
                FORMAT_VERSION,
                defaultIterations.toString(),
                encodedDerived
            ).joinToString(DELIMITER)
            HashedPin(
                pinHash = formattedHash,
                pinSalt = encodedSalt
            )
        } finally {
            saltBytes.fill(0)
            derivedBytes.fill(0)
        }
    }

    fun verifyPin(
        pin: String,
        storedPinHash: String,
        storedPinSalt: String
    ): PinHashVerificationOutcome {
        if (!isValidPinFormat(pin)) {
            return PinHashVerificationOutcome.Mismatch
        }

        val parsedHash = parseStoredHash(storedPinHash)
            ?: return PinHashVerificationOutcome.UnrecognizedFormat

        val saltBytes = decodeSalt(storedPinSalt)
            ?: return PinHashVerificationOutcome.UnrecognizedFormat

        val pinChars = pin.toCharArray()
        var candidateDerived: ByteArray? = null
        return try {
            candidateDerived = deriveKey(
                pinChars = pinChars,
                saltBytes = saltBytes,
                iterations = parsedHash.iterations,
                keyLengthBits = KEY_LENGTH_BITS
            )
            if (MessageDigest.isEqual(candidateDerived, parsedHash.expectedDerivedBytes)) {
                PinHashVerificationOutcome.Match
            } else {
                PinHashVerificationOutcome.Mismatch
            }
        } catch (_: Exception) {
            PinHashVerificationOutcome.UnrecognizedFormat
        } finally {
            pinChars.fill('\u0000')
            saltBytes.fill(0)
            parsedHash.expectedDerivedBytes.fill(0)
            candidateDerived?.fill(0)
        }
    }

    private fun parseStoredHash(storedPinHash: String): ParsedPinHash? {
        val parts = storedPinHash.split(DELIMITER)
        if (parts.size != EXPECTED_HASH_PARTS) {
            return null
        }

        val algorithm = parts[0]
        val version = parts[1]
        val iterationsRaw = parts[2]
        val encodedDerived = parts[3]

        if (algorithm != ALGORITHM_ID || version != FORMAT_VERSION) {
            return null
        }

        val iterations = iterationsRaw.toIntOrNull() ?: return null
        if (iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
            return null
        }

        if (encodedDerived.isEmpty()) {
            return null
        }

        val expectedBytes = try {
            decoder.decode(encodedDerived)
        } catch (_: IllegalArgumentException) {
            return null
        }

        if (expectedBytes.size != KEY_LENGTH_BYTES) {
            expectedBytes.fill(0)
            return null
        }

        return ParsedPinHash(
            iterations = iterations,
            expectedDerivedBytes = expectedBytes
        )
    }

    private fun decodeSalt(storedPinSalt: String): ByteArray? {
        if (storedPinSalt.isBlank()) {
            return null
        }
        val decoded = try {
            decoder.decode(storedPinSalt)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (decoded.size < SALT_LENGTH_BYTES) {
            decoded.fill(0)
            return null
        }
        return decoded
    }

    private fun deriveKey(
        pinChars: CharArray,
        saltBytes: ByteArray,
        iterations: Int,
        keyLengthBits: Int
    ): ByteArray {
        val spec = PBEKeySpec(pinChars, saltBytes, iterations, keyLengthBits)
        return try {
            val factory = SecretKeyFactory.getInstance(JCA_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private class ParsedPinHash(
        val iterations: Int,
        val expectedDerivedBytes: ByteArray
    )

    companion object {
        const val PIN_LENGTH = 6
        const val JCA_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val ALGORITHM_ID = "pbkdf2-sha256"
        const val FORMAT_VERSION = "v1"
        const val SALT_LENGTH_BYTES = 16
        const val KEY_LENGTH_BITS = 256
        const val KEY_LENGTH_BYTES = KEY_LENGTH_BITS / 8

        /**
         * 120,000 PBKDF2-HMAC-SHA256 iterations provides strong local KDF resistance
         * while keeping verification responsive (~150-300 ms) on 4 GB RAM Android devices.
         */
        const val DEFAULT_ITERATIONS = 120_000
        const val MIN_ALLOWED_ITERATIONS = 10_000
        const val MAX_ALLOWED_ITERATIONS = 2_000_000

        private const val DELIMITER = "$"
        private const val EXPECTED_HASH_PARTS = 4

        private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
        private val decoder: Base64.Decoder = Base64.getUrlDecoder()
    }
}

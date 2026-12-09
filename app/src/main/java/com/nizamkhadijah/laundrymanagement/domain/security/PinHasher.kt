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
    data object ReauthenticationUpgradeRequired : PinHashVerificationOutcome
    data object UnrecognizedFormat : PinHashVerificationOutcome
}

class PinHasher private constructor(
    private val secureRandom: SecureRandom,
    private val defaultIterations: Int,
    private val minAllowedIterations: Int,
    private val maxAllowedIterations: Int
) {
    constructor() : this(SecureRandom())

    constructor(secureRandom: SecureRandom) : this(
        secureRandom = secureRandom,
        defaultIterations = DEFAULT_ITERATIONS,
        minAllowedIterations = MIN_ALLOWED_ITERATIONS,
        maxAllowedIterations = MAX_ALLOWED_ITERATIONS
    )

    init {
        require(minAllowedIterations >= 1) {
            "Batas minimum iterasi KDF harus bernilai positif"
        }
        require(maxAllowedIterations >= minAllowedIterations) {
            "Batas maksimum iterasi KDF tidak valid"
        }
        require(defaultIterations in minAllowedIterations..maxAllowedIterations) {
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

        val parsedHash = when (val parseResult = parseStoredHash(storedPinHash)) {
            is HashParseResult.Valid -> parseResult.parsed
            HashParseResult.BelowPolicyMinimum -> {
                val saltBytes = decodeSalt(storedPinSalt)
                    ?: return PinHashVerificationOutcome.UnrecognizedFormat
                saltBytes.fill(0)
                return PinHashVerificationOutcome.ReauthenticationUpgradeRequired
            }
            HashParseResult.Invalid -> return PinHashVerificationOutcome.UnrecognizedFormat
        }

        val saltBytes = decodeSalt(storedPinSalt)
        if (saltBytes == null) {
            parsedHash.expectedDerivedBytes.fill(0)
            return PinHashVerificationOutcome.UnrecognizedFormat
        }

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

    private fun parseStoredHash(storedPinHash: String): HashParseResult {
        val parts = storedPinHash.split(DELIMITER)
        if (parts.size != EXPECTED_HASH_PARTS) {
            return HashParseResult.Invalid
        }

        val algorithm = parts[0]
        val version = parts[1]
        val iterationsRaw = parts[2]
        val encodedDerived = parts[3]

        if (algorithm != ALGORITHM_ID || version != FORMAT_VERSION) {
            return HashParseResult.Invalid
        }

        val iterations = iterationsRaw.toIntOrNull() ?: return HashParseResult.Invalid
        if (iterations <= 0 || iterations > maxAllowedIterations) {
            return HashParseResult.Invalid
        }

        if (encodedDerived.isEmpty()) {
            return HashParseResult.Invalid
        }

        val expectedBytes = try {
            decoder.decode(encodedDerived)
        } catch (_: IllegalArgumentException) {
            return HashParseResult.Invalid
        }

        if (expectedBytes.size != KEY_LENGTH_BYTES) {
            expectedBytes.fill(0)
            return HashParseResult.Invalid
        }

        if (iterations < minAllowedIterations) {
            expectedBytes.fill(0)
            return HashParseResult.BelowPolicyMinimum
        }

        return HashParseResult.Valid(
            ParsedPinHash(
                iterations = iterations,
                expectedDerivedBytes = expectedBytes
            )
        )
    }

    private sealed interface HashParseResult {
        data class Valid(val parsed: ParsedPinHash) : HashParseResult
        data object BelowPolicyMinimum : HashParseResult
        data object Invalid : HashParseResult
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
         * 600,000 PBKDF2-HMAC-SHA256 iterations aligns with OWASP PBKDF2 guidance and measured
         * ~143-149 ms average hash/verify latency on the development JVM host; physical target
         * Android device benchmarking remains required before final release lock.
         */
        const val DEFAULT_ITERATIONS = 600_000
        const val MIN_ALLOWED_ITERATIONS = 600_000
        const val MAX_ALLOWED_ITERATIONS = 2_000_000

        private const val DELIMITER = "$"
        private const val EXPECTED_HASH_PARTS = 4

        private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
        private val decoder: Base64.Decoder = Base64.getUrlDecoder()

        internal fun createForTesting(
            secureRandom: SecureRandom = SecureRandom(),
            defaultIterations: Int = DEFAULT_ITERATIONS,
            minAllowedIterations: Int = MIN_ALLOWED_ITERATIONS,
            maxAllowedIterations: Int = MAX_ALLOWED_ITERATIONS
        ): PinHasher {
            return PinHasher(
                secureRandom = secureRandom,
                defaultIterations = defaultIterations,
                minAllowedIterations = minAllowedIterations,
                maxAllowedIterations = maxAllowedIterations
            )
        }
    }
}

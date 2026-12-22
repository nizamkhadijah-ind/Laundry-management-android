package com.nizamkhadijah.laundrymanagement.domain.backup

import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.roundToLong

data class KdfBenchmarkSample(
    val iterations: Int,
    val durationMillis: Long
)

data class KdfCalibrationReport(
    val samples: List<KdfBenchmarkSample>,
    val recommendedIterations: Int,
    val targetMinDurationMillis: Long,
    val targetMaxDurationMillis: Long,
    val hardwareCalibrationOnMinSdk26Pending: Boolean
)

/**
 * Benchmarks PBKDF2-HMAC-SHA256 execution time on the current runtime and recommends an
 * iteration count within [BackupKdfParameters.MIN_PBKDF2_ITERATIONS]..[BackupKdfParameters.MAX_PBKDF2_ITERATIONS].
 */
object BackupKdfBenchmark {

    fun calibrate(
        candidateIterations: List<Int> = listOf(100_000, 150_000, 210_000, 310_000),
        targetMinMillis: Long = 150L,
        targetMaxMillis: Long = 600L,
        warmUpIterations: Int = 10_000
    ): KdfCalibrationReport {
        require(candidateIterations.isNotEmpty()) { "candidateIterations must not be empty" }
        val rng = SecureRandom()
        val salt = ByteArray(BackupKdfParameters.DEFAULT_SALT_BYTES).also(rng::nextBytes)
        val probePassword = "ZamiraKdfProbe#2026!".toCharArray()

        try {
            // Warm up JIT / JCA provider before measuring candidate counts.
            deriveRawKey(probePassword, salt, warmUpIterations).fill(0)

            val samples = candidateIterations.map { count ->
                val clamped = count.coerceIn(
                    BackupKdfParameters.MIN_PBKDF2_ITERATIONS,
                    BackupKdfParameters.MAX_PBKDF2_ITERATIONS
                )
                val startNs = System.nanoTime()
                val derived = deriveRawKey(probePassword, salt, clamped)
                derived.fill(0)
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()
                KdfBenchmarkSample(iterations = clamped, durationMillis = elapsedMs)
            }

            val recommended = samples
                .filter { it.durationMillis in targetMinMillis..targetMaxMillis }
                .maxByOrNull { it.iterations }
                ?.iterations
                ?: samples.firstOrNull { it.durationMillis >= targetMinMillis }?.iterations
                ?: samples.maxBy { it.iterations }.iterations

            return KdfCalibrationReport(
                samples = samples,
                recommendedIterations = recommended.coerceAtLeast(BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS),
                targetMinDurationMillis = targetMinMillis,
                targetMaxDurationMillis = targetMaxMillis,
                hardwareCalibrationOnMinSdk26Pending = BackupKdfParameters.HARDWARE_CALIBRATION_ON_MIN_SDK_26_PENDING
            )
        } finally {
            Arrays.fill(probePassword, '\u0000')
            Arrays.fill(salt, 0)
        }
    }

    internal fun deriveRawKey(
        passwordChars: CharArray,
        salt: ByteArray,
        iterations: Int
    ): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val cloned = passwordChars.copyOf()
        val spec = PBEKeySpec(cloned, salt, iterations, 256)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            Arrays.fill(cloned, '\u0000')
        }
    }
}

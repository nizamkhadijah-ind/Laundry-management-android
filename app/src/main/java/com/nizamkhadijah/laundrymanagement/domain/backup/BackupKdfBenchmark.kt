package com.nizamkhadijah.laundrymanagement.domain.backup

import android.os.Build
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
    val hardwareCalibrationOnMinSdk26Pending: Boolean,
    val totalElapsedMillis: Long = 0L,
    val budgetExhausted: Boolean = false,
    val abortedError: String? = null,
    val deviceSummary: String = "",
    val availableHeapBytes: Long = 0L
)

/**
 * Benchmarks PBKDF2-HMAC-SHA256 execution time on the current runtime and recommends an
 * iteration count within [BackupKdfParameters.MIN_PBKDF2_ITERATIONS]..[BackupKdfParameters.MAX_PBKDF2_ITERATIONS].
 *
 * Includes a time-budget guard for slower devices and an OOM guard so on-device diagnostics
 * never freeze the UI or crash the process. Physical minSdk 26 hardware calibration remains
 * explicitly flagged as pending (`HARDWARE_CALIBRATION_ON_MIN_SDK_26_PENDING = true`).
 */
object BackupKdfBenchmark {

    fun calibrate(
        candidateIterations: List<Int> = listOf(100_000, 150_000, 210_000, 310_000),
        targetMinMillis: Long = 150L,
        targetMaxMillis: Long = 600L,
        warmUpIterations: Int = 10_000,
        maxTotalDurationMillis: Long = DEFAULT_MAX_TOTAL_BUDGET_MILLIS
    ): KdfCalibrationReport {
        require(candidateIterations.isNotEmpty()) { "candidateIterations must not be empty" }
        require(maxTotalDurationMillis > 0L) { "maxTotalDurationMillis must be > 0" }

        val rng = SecureRandom()
        val salt = ByteArray(BackupKdfParameters.DEFAULT_SALT_BYTES).also(rng::nextBytes)
        val probePassword = "ZamiraKdfProbe#2026!".toCharArray()
        val overallStartNs = System.nanoTime()
        val samples = mutableListOf<KdfBenchmarkSample>()
        var budgetExhausted = false
        var abortedError: String? = null
        val deviceSummary = collectSafeDeviceSummary()
        val availableHeapBytes = computeAvailableHeapBytes()

        try {
            // Warm up JIT / JCA provider before measuring candidate counts.
            if (warmUpIterations > 0) {
                deriveRawKey(probePassword, salt, warmUpIterations).fill(0)
            }

            for (rawCount in candidateIterations) {
                val elapsedTotalMs = ((System.nanoTime() - overallStartNs) / 1_000_000.0).roundToLong()
                if (samples.isNotEmpty() && elapsedTotalMs >= maxTotalDurationMillis) {
                    budgetExhausted = true
                    break
                }

                val clamped = rawCount.coerceIn(
                    BackupKdfParameters.MIN_PBKDF2_ITERATIONS,
                    BackupKdfParameters.MAX_PBKDF2_ITERATIONS
                )
                val startNs = System.nanoTime()
                val derived = deriveRawKey(probePassword, salt, clamped)
                derived.fill(0)
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()
                samples.add(KdfBenchmarkSample(iterations = clamped, durationMillis = elapsedMs))

                if (elapsedMs >= maxTotalDurationMillis) {
                    budgetExhausted = true
                    break
                }
            }
        } catch (oom: OutOfMemoryError) {
            abortedError = "Memori tidak mencukupi saat menguji KDF (${oom.javaClass.simpleName})."
        } catch (t: Throwable) {
            abortedError = t.message ?: "Gagal menjalankan kalibrasi KDF (${t.javaClass.simpleName})."
        } finally {
            Arrays.fill(probePassword, '\u0000')
            Arrays.fill(salt, 0)
        }

        val totalElapsedMs = ((System.nanoTime() - overallStartNs) / 1_000_000.0).roundToLong()
        val recommendedRaw = if (samples.isEmpty()) {
            BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS
        } else if (budgetExhausted) {
            // On slow devices where the budget expired, prefer the highest tested sample within
            // targetMaxMillis (or the minimum safe floor if even 100k exceeded targetMaxMillis).
            samples.filter { it.durationMillis <= targetMaxMillis }
                .maxByOrNull { it.iterations }
                ?.iterations
                ?: samples.minBy { it.iterations }.iterations
        } else {
            samples.filter { it.durationMillis in targetMinMillis..targetMaxMillis }
                .maxByOrNull { it.iterations }
                ?.iterations
                ?: samples.firstOrNull { it.durationMillis >= targetMinMillis }?.iterations
                ?: samples.maxBy { it.iterations }.iterations
        }

        val enforcedRecommended = recommendedRaw.coerceIn(
            BackupKdfParameters.MIN_PBKDF2_ITERATIONS,
            BackupKdfParameters.MAX_PBKDF2_ITERATIONS
        )

        return KdfCalibrationReport(
            samples = samples,
            recommendedIterations = enforcedRecommended,
            targetMinDurationMillis = targetMinMillis,
            targetMaxDurationMillis = targetMaxMillis,
            hardwareCalibrationOnMinSdk26Pending = BackupKdfParameters.HARDWARE_CALIBRATION_ON_MIN_SDK_26_PENDING,
            totalElapsedMillis = totalElapsedMs,
            budgetExhausted = budgetExhausted,
            abortedError = abortedError,
            deviceSummary = deviceSummary,
            availableHeapBytes = availableHeapBytes
        )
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

    private fun collectSafeDeviceSummary(): String {
        return try {
            val manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: "Unknown"
            val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device"
            val sdk = Build.VERSION.SDK_INT
            "$manufacturer $model (API $sdk)"
        } catch (_: Throwable) {
            "JVM Runtime"
        }
    }

    private fun computeAvailableHeapBytes(): Long {
        val runtime = Runtime.getRuntime()
        val used = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        return (runtime.maxMemory() - used).coerceAtLeast(0L)
    }

    const val DEFAULT_MAX_TOTAL_BUDGET_MILLIS: Long = 2_500L
}

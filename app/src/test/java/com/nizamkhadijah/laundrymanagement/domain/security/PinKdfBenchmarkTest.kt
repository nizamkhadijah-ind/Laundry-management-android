package com.nizamkhadijah.laundrymanagement.domain.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import kotlin.system.measureNanoTime

class PinKdfBenchmarkTest {

    @Test
    fun `benchmark PBKDF2WithHmacSHA256 across candidate iteration counts`() {
        val samplePin = "246810"
        val candidateIterations = listOf(120_000, 310_000, 600_000)

        // Warmup JIT & JCA provider
        val warmupHasher = PinHasher.createForTesting(
            secureRandom = SecureRandom(),
            defaultIterations = 120_000,
            minAllowedIterations = 120_000
        )
        repeat(2) {
            val hashed = warmupHasher.hashPin(samplePin)
            assertEquals(
                PinHashVerificationOutcome.Match,
                warmupHasher.verifyPin(samplePin, hashed.pinHash, hashed.pinSalt)
            )
        }

        val reports = candidateIterations.map { iterations ->
            val hasher = PinHasher.createForTesting(
                secureRandom = SecureRandom(),
                defaultIterations = iterations,
                minAllowedIterations = iterations
            )

            val hashDurationsMs = mutableListOf<Double>()
            val verifyDurationsMs = mutableListOf<Double>()

            repeat(5) {
                lateinit var hashed: HashedPin
                val hashNs = measureNanoTime {
                    hashed = hasher.hashPin(samplePin)
                }
                hashDurationsMs += hashNs / 1_000_000.0

                lateinit var outcome: PinHashVerificationOutcome
                val verifyNs = measureNanoTime {
                    outcome = hasher.verifyPin(samplePin, hashed.pinHash, hashed.pinSalt)
                }
                verifyDurationsMs += verifyNs / 1_000_000.0
                assertEquals(PinHashVerificationOutcome.Match, outcome)
            }

            val avgHashMs = hashDurationsMs.average()
            val avgVerifyMs = verifyDurationsMs.average()
            assertTrue(avgHashMs > 0.0)
            assertTrue(avgVerifyMs > 0.0)
            "iterations=$iterations avgHashMs=${"%.2f".format(avgHashMs)} minHashMs=${"%.2f".format(hashDurationsMs.min())} maxHashMs=${"%.2f".format(hashDurationsMs.max())} avgVerifyMs=${"%.2f".format(avgVerifyMs)} minVerifyMs=${"%.2f".format(verifyDurationsMs.min())} maxVerifyMs=${"%.2f".format(verifyDurationsMs.max())}"
        }

        reports.forEach { line ->
            println("[KDF_BENCHMARK] $line")
        }
    }
}

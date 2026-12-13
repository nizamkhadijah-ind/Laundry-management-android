package com.nizamkhadijah.laundrymanagement.domain.license

/**
 * Deterministic UTC epoch-millisecond clock abstraction for H2 verification (DEC-140).
 *
 * Security boundary and residual risk:
 * Device wall-clock time is NOT trusted time. While [H2OfflineValidityEvaluator] rejects
 * safely detectable clock rollback anomalies (such as current device time preceding signed
 * `issued_at`, signed `last_validated_at`, or cached `updated_at`), local clock tampering
 * while offline remains a documented residual device risk. No pseudo anti-tamper heuristics
 * or arbitrary TTL overrides are permitted.
 */
fun interface H2Clock {
    fun nowUtcMillis(): Long
}

object SystemH2Clock : H2Clock {
    override fun nowUtcMillis(): Long = System.currentTimeMillis()
}

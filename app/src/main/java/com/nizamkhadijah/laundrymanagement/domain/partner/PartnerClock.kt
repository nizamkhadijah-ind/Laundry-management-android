package com.nizamkhadijah.laundrymanagement.domain.partner

/**
 * Deterministic UTC epoch-millisecond clock abstraction for E11 and E12 domain operations.
 */
fun interface PartnerClock {
    fun nowUtcMillis(): Long
}

object SystemPartnerClock : PartnerClock {
    override fun nowUtcMillis(): Long = System.currentTimeMillis()
}

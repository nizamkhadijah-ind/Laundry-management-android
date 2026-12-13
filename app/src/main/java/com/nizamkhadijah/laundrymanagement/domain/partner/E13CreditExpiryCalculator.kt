package com.nizamkhadijah.laundrymanagement.domain.partner

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneOffset

/**
 * Calculator for E13 `partner_credit_lots.expires_at` using 12 calendar months in UTC
 * with month-end clamping (DEC-143).
 */
interface PartnerCreditExpiryCalculator {
    fun calculateExpiryUtcMillis(grantedAtUtcMillis: Long): E13CreditLotResult<Long>

    fun addCalendarMonthsUtcWithMonthEndClamp(
        startUtcMillis: Long,
        months: Long
    ): E13CreditLotResult<Long>
}

/**
 * Normative UTC calendar expiry calculator:
 * - Always interprets [grantedAtUtcMillis] strictly in [ZoneOffset.UTC] regardless of device
 *   default timezone or DST transitions.
 * - Adds 12 calendar months using `ZonedDateTime.plusMonths(12)`, preserving exact UTC
 *   time-of-day (`HH:mm:ss.SSS`) and clamping to the target month's last day when needed
 *   (e.g. `2024-02-29T12:00:00Z` -> `2025-02-28T12:00:00Z`).
 * - Never approximates 12 calendar months as a fixed 365-day offset.
 */
object UtcCalendarCreditExpiryCalculator : PartnerCreditExpiryCalculator {

    override fun calculateExpiryUtcMillis(grantedAtUtcMillis: Long): E13CreditLotResult<Long> {
        return addCalendarMonthsUtcWithMonthEndClamp(
            startUtcMillis = grantedAtUtcMillis,
            months = E13CreditLotContract.CREDIT_VALIDITY_CALENDAR_MONTHS
        )
    }

    override fun addCalendarMonthsUtcWithMonthEndClamp(
        startUtcMillis: Long,
        months: Long
    ): E13CreditLotResult<Long> {
        if (startUtcMillis < 0L || startUtcMillis > E13CreditLotContract.MAX_SAFE_JCS_INTEGER) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidGrantClaimValue(
                    field = "granted_at",
                    reason = "granted_at ($startUtcMillis) must be within 0..${E13CreditLotContract.MAX_SAFE_JCS_INTEGER}."
                )
            )
        }
        if (months <= 0L) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput(
                    field = "months",
                    reason = "Calendar month span must be positive, got $months."
                )
            )
        }

        return try {
            val startZdt = Instant.ofEpochMilli(startUtcMillis).atZone(ZoneOffset.UTC)
            val expiresZdt = startZdt.plusMonths(months)
            val expiresUtcMillis = expiresZdt.toInstant().toEpochMilli()
            if (expiresUtcMillis <= startUtcMillis ||
                expiresUtcMillis > E13CreditLotContract.MAX_SAFE_JCS_INTEGER
            ) {
                E13CreditLotResult.Rejected(
                    E13CreditLotFailure.InvalidExpiryInvariant(
                        grantedAt = startUtcMillis,
                        actualExpiresAt = expiresUtcMillis,
                        expectedExpiresAt = null,
                        reason = "Computed expires_at ($expiresUtcMillis) violates UTC range or granted_at < expires_at invariant."
                    )
                )
            } else {
                E13CreditLotResult.Verified(expiresUtcMillis)
            }
        } catch (e: DateTimeException) {
            E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidExpiryInvariant(
                    grantedAt = startUtcMillis,
                    actualExpiresAt = -1L,
                    expectedExpiresAt = null,
                    reason = "Unable to compute UTC calendar expiry for granted_at=$startUtcMillis: ${e.message ?: "date error"}"
                )
            )
        } catch (e: ArithmeticException) {
            E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidExpiryInvariant(
                    grantedAt = startUtcMillis,
                    actualExpiresAt = -1L,
                    expectedExpiresAt = null,
                    reason = "Overflow computing UTC calendar expiry for granted_at=$startUtcMillis: ${e.message ?: "overflow"}"
                )
            )
        }
    }
}

package com.nizamkhadijah.laundrymanagement.domain.license

/**
 * Narrow interface for deterministic H2 offline validity and time-anomaly evaluation (DEC-140).
 */
interface H2OfflineValidityEvaluator {
    /**
     * Validates timestamp invariants and detectable clock rollbacks prior to persisting an
     * authentic cache update (including REVOKED/SUSPENDED/EXPIRED updates and updates arriving
     * after `valid_until` or the 30-day offline window).
     */
    fun validatePersistenceClockBounds(
        claims: H2LicenseClaims,
        nowUtcMillis: Long
    ): H2VerificationResult<Unit>

    fun evaluate(
        claims: H2LicenseClaims,
        nowUtcMillis: Long,
        cachedRowUpdatedAtMillis: Long? = null
    ): H2VerificationResult<VerifiedOrderEntitlement>
}

/**
 * Evaluates offline license validity under an injected [H2Clock] timestamp:
 * - `license_status` must be `ACTIVE`
 * - `order_create.enabled` must be `true`
 * - `order_create.mode` must be `UNLIMITED` or `PARTNER_CREDIT`
 * - Rejects safely detectable time anomalies (negative clock, `last_validated_at < issued_at`,
 *   `valid_until <= issued_at`, or device clock preceding signed `issued_at`, signed
 *   `last_validated_at`, or persisted `updated_at`)
 * - Offline window is bounded by `min(valid_until if present, last_validated_at + 30 days)`,
 *   inclusive at the exact boundary (`now <= deadline`) and failing closed for `now > deadline`.
 *
 * Residual risk: device wall-clock time is not trusted time; if a user manipulates the device
 * clock within `[max(last_validated_at, updated_at), deadline]`, offline tampering cannot be
 * prevented without a server round-trip.
 */
class DefaultH2OfflineValidityEvaluator : H2OfflineValidityEvaluator {

    override fun validatePersistenceClockBounds(
        claims: H2LicenseClaims,
        nowUtcMillis: Long
    ): H2VerificationResult<Unit> {
        if (claims.licenseVersion <= 0L) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidLicenseVersion(
                    "license_version must be positive, got ${claims.licenseVersion}."
                )
            )
        }

        if (claims.issuedAt < 0L || claims.lastValidatedAt < 0L) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidTimestampInvariant(
                    "License timestamps must be non-negative."
                )
            )
        }

        if (claims.lastValidatedAt < claims.issuedAt) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidTimestampInvariant(
                    "last_validated_at (${claims.lastValidatedAt}) cannot precede issued_at (${claims.issuedAt})."
                )
            )
        }

        if (claims.validUntil != null && claims.validUntil <= claims.issuedAt) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidTimestampInvariant(
                    "valid_until (${claims.validUntil}) must exceed issued_at (${claims.issuedAt})."
                )
            )
        }

        if (nowUtcMillis < 0L) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.ClockRollbackDetected(
                    "Device clock ($nowUtcMillis) is negative."
                )
            )
        }

        if (nowUtcMillis < claims.issuedAt) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.ClockRollbackDetected(
                    "Device clock ($nowUtcMillis) precedes signed issued_at (${claims.issuedAt})."
                )
            )
        }

        if (nowUtcMillis < claims.lastValidatedAt) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.ClockRollbackDetected(
                    "Device clock ($nowUtcMillis) precedes signed last_validated_at (${claims.lastValidatedAt})."
                )
            )
        }

        return H2VerificationResult.Verified(Unit)
    }

    override fun evaluate(
        claims: H2LicenseClaims,
        nowUtcMillis: Long,
        cachedRowUpdatedAtMillis: Long?
    ): H2VerificationResult<VerifiedOrderEntitlement> {
        if (claims.licenseStatus != H2LicenseStatus.ACTIVE) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.LicenseStatusNotActive(
                    status = claims.licenseStatus,
                    reason = "License status is ${claims.licenseStatus.name}; ACTIVE is required."
                )
            )
        }

        if (!claims.featureEntitlementsSnapshot.orderCreate.enabled) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.OrderCreateDisabled(
                    "order_create.enabled must be true."
                )
            )
        }

        val clockBounds = validatePersistenceClockBounds(claims, nowUtcMillis)
        if (clockBounds is H2VerificationResult.Rejected) {
            return clockBounds
        }

        if (cachedRowUpdatedAtMillis != null && nowUtcMillis < cachedRowUpdatedAtMillis) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.ClockRollbackDetected(
                    "Device clock ($nowUtcMillis) precedes cached row updated_at ($cachedRowUpdatedAtMillis)."
                )
            )
        }

        val thirtyDayDeadline = if (claims.lastValidatedAt > Long.MAX_VALUE - H2LicenseContract.OFFLINE_VALIDATION_WINDOW_MILLIS) {
            Long.MAX_VALUE
        } else {
            claims.lastValidatedAt + H2LicenseContract.OFFLINE_VALIDATION_WINDOW_MILLIS
        }

        val validUntil = claims.validUntil
        val effectiveDeadline = if (validUntil != null) {
            minOf(validUntil, thirtyDayDeadline)
        } else {
            thirtyDayDeadline
        }

        if (validUntil != null && nowUtcMillis > validUntil && validUntil <= thirtyDayDeadline) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.LicenseExpiredValidUntil(
                    validUntil = validUntil,
                    nowUtcMillis = nowUtcMillis
                )
            )
        }

        if (nowUtcMillis > thirtyDayDeadline) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.OfflineValidationWindowExpired(
                    offlineDeadlineMillis = thirtyDayDeadline,
                    nowUtcMillis = nowUtcMillis
                )
            )
        }

        if (validUntil != null && nowUtcMillis > validUntil) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.LicenseExpiredValidUntil(
                    validUntil = validUntil,
                    nowUtcMillis = nowUtcMillis
                )
            )
        }

        return H2VerificationResult.Verified(
            VerifiedOrderEntitlement(
                businessId = claims.businessId,
                centralLicenseId = claims.centralLicenseId,
                licenseVersion = claims.licenseVersion,
                packageCode = claims.packageCode,
                orderCreateMode = claims.featureEntitlementsSnapshot.orderCreate.mode,
                lastValidatedAt = claims.lastValidatedAt,
                validUntil = claims.validUntil,
                effectiveOfflineExpiresAt = effectiveDeadline
            )
        )
    }
}

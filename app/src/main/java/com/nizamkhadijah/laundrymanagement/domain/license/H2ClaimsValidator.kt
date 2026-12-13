package com.nizamkhadijah.laundrymanagement.domain.license

/**
 * Narrow interface for binding verified H2 claims to local business context, row attributes,
 * and M3 entitlement requirements (DEC-140, H-L02).
 */
interface H2ClaimsValidator {
    /**
     * Validates structural invariants, business/license identity binding, and optional persisted row
     * consistency for cache storage without requiring operational `ACTIVE` status.
     */
    fun validateClaimsForPersistence(
        claims: H2LicenseClaims,
        expectation: H2ClaimsBindingExpectation
    ): H2VerificationResult<Unit>

    /**
     * Full operational claims binding check: runs [validateClaimsForPersistence] and additionally
     * requires `license_status == ACTIVE` and `order_create.enabled == true`.
     */
    fun validateClaimsBinding(
        claims: H2LicenseClaims,
        expectation: H2ClaimsBindingExpectation
    ): H2VerificationResult<Unit>
}

class DefaultH2ClaimsValidator(
    private val strictClaimsParser: H2StrictClaimsParser
) : H2ClaimsValidator {

    override fun validateClaimsForPersistence(
        claims: H2LicenseClaims,
        expectation: H2ClaimsBindingExpectation
    ): H2VerificationResult<Unit> {
        if (claims.businessId != expectation.businessId) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.BusinessIdMismatch(
                    "Claim business_id '${claims.businessId}' does not match expected '${expectation.businessId}'."
                )
            )
        }

        val expectedCentralId = expectation.centralLicenseId
        if (expectedCentralId != null && claims.centralLicenseId != expectedCentralId) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.CentralLicenseIdMismatch(
                    "Claim central_license_id '${claims.centralLicenseId}' does not match expected '$expectedCentralId'."
                )
            )
        }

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
                    "Timestamps must be non-negative UTC millis."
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

        val row = expectation.expectedRow
        if (row != null) {
            if (row.businessId != claims.businessId) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.BusinessIdMismatch(
                        "Row business_id '${row.businessId}' does not match claim '${claims.businessId}'."
                    )
                )
            }
            if (row.centralLicenseId != claims.centralLicenseId) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.CentralLicenseIdMismatch(
                        "Row central_license_id '${row.centralLicenseId}' does not match claim '${claims.centralLicenseId}'."
                    )
                )
            }
            if (row.licenseStatus != claims.licenseStatus.name) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.LicenseStatusMismatch(
                        "Row license_status '${row.licenseStatus}' does not match claim '${claims.licenseStatus.name}'."
                    )
                )
            }
            if (row.packageCode != claims.packageCode) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.PackageCodeMismatch(
                        "Row package_code '${row.packageCode}' does not match claim '${claims.packageCode}'."
                    )
                )
            }
            if (row.licenseVersion != claims.licenseVersion) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.LicenseVersionMismatch(
                        "Row license_version ${row.licenseVersion} does not match claim ${claims.licenseVersion}."
                    )
                )
            }
            if (row.issuedAt != claims.issuedAt) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.IssuedAtMismatch(
                        "Row issued_at ${row.issuedAt} does not match claim ${claims.issuedAt}."
                    )
                )
            }
            if (row.validUntil != claims.validUntil) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.ValidUntilMismatch(
                        "Row valid_until ${row.validUntil} does not match claim ${claims.validUntil}."
                    )
                )
            }
            if (row.lastValidatedAt != claims.lastValidatedAt) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.LastValidatedAtMismatch(
                        "Row last_validated_at ${row.lastValidatedAt} does not match claim ${claims.lastValidatedAt}."
                    )
                )
            }

            val parsedRowSnapshot = when (
                val res = strictClaimsParser.parseEntitlementSnapshot(row.featureEntitlementsSnapshotJson)
            ) {
                is H2VerificationResult.Verified -> res.value
                is H2VerificationResult.Rejected -> return res
            }
            if (parsedRowSnapshot.canonicalJson != claims.featureEntitlementsSnapshot.canonicalJson) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.SnapshotMismatch(
                        "Row feature_entitlements_snapshot does not match signed claim snapshot."
                    )
                )
            }
        }

        return H2VerificationResult.Verified(Unit)
    }

    override fun validateClaimsBinding(
        claims: H2LicenseClaims,
        expectation: H2ClaimsBindingExpectation
    ): H2VerificationResult<Unit> {
        val persistenceCheck = validateClaimsForPersistence(claims, expectation)
        if (persistenceCheck is H2VerificationResult.Rejected) {
            return persistenceCheck
        }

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
                    "Entitlement snapshot has order_create.enabled = false."
                )
            )
        }

        return H2VerificationResult.Verified(Unit)
    }
}

package com.nizamkhadijah.laundrymanagement.domain.license

import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Unforgeable token representing an H2 `license_cache` payload that has passed
 * strict parsing, RFC 8785 JCS canonicalization, ECDSA P-256/SHA-256 signature verification
 * against a pinned key, claims binding, and offline validity checks.
 *
 * Implemented as a `sealed interface` whose only implementation is `private` to this file,
 * guaranteeing zero public or synthetic constructors can be called outside the verification boundary.
 */
sealed interface VerifiedLicenseWrite {
    val entity: LicenseCacheEntity
    val claims: H2LicenseClaims
    val canonicalClaimsJson: String
    val canonicalSnapshotJson: String

    private class Impl(
        override val entity: LicenseCacheEntity,
        override val claims: H2LicenseClaims,
        override val canonicalClaimsJson: String,
        override val canonicalSnapshotJson: String
    ) : VerifiedLicenseWrite

    companion object {
        internal fun verifyAndCreate(
            strictClaimsParser: H2StrictClaimsParser,
            jcsCanonicalizer: H2JcsCanonicalizer,
            signatureVerifier: H2SignatureVerifier,
            claimsValidator: H2ClaimsValidator,
            offlineValidityEvaluator: H2OfflineValidityEvaluator,
            nowUtcMillis: Long,
            request: H2LicenseWriteRequest
        ): H2VerificationResult<VerifiedLicenseWrite> {
            if (request.businessId.isBlank()) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.InvalidFieldValue(
                        field = "business_id",
                        reason = "Expected business_id must not be blank."
                    )
                )
            }

            if (request.rowIdForInsert != null && request.rowIdForInsert.isBlank()) {
                return H2VerificationResult.Rejected(
                    H2VerificationFailure.InvalidFieldValue(
                        field = "id",
                        reason = "License row id must not be blank when provided."
                    )
                )
            }

            val claims = when (val parsed = strictClaimsParser.parseClaims(request.rawClaimsJson)) {
                is H2VerificationResult.Verified -> parsed.value
                is H2VerificationResult.Rejected -> return parsed
            }

            val canonicalClaimsBytes = when (val jcs = jcsCanonicalizer.canonicalize(request.rawClaimsJson)) {
                is H2VerificationResult.Verified -> jcs.value
                is H2VerificationResult.Rejected -> return jcs
            }

            val sigResult = signatureVerifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalClaimsBytes,
                signaturePayloadBase64Der = request.signaturePayload,
                signatureAlgorithm = request.signatureAlgorithm,
                signingKeyId = request.signingKeyId
            )
            if (sigResult is H2VerificationResult.Rejected) {
                return sigResult
            }

            val bindingResult = claimsValidator.validateClaimsForPersistence(
                claims = claims,
                expectation = H2ClaimsBindingExpectation(
                    businessId = request.businessId,
                    centralLicenseId = request.centralLicenseId,
                    expectedRow = request.expectedRow
                )
            )
            if (bindingResult is H2VerificationResult.Rejected) {
                return bindingResult
            }

            val clockBoundsResult = offlineValidityEvaluator.validatePersistenceClockBounds(
                claims = claims,
                nowUtcMillis = nowUtcMillis
            )
            if (clockBoundsResult is H2VerificationResult.Rejected) {
                return clockBoundsResult
            }

            val canonicalClaimsJson = String(canonicalClaimsBytes, StandardCharsets.UTF_8)
            val canonicalSnapshotJson = claims.featureEntitlementsSnapshot.canonicalJson
            val candidateEntity = LicenseCacheEntity(
                id = request.rowIdForInsert ?: UUID.randomUUID().toString(),
                businessId = claims.businessId,
                centralLicenseId = claims.centralLicenseId,
                licenseStatus = claims.licenseStatus.name,
                packageCode = claims.packageCode,
                featureEntitlementsSnapshot = canonicalSnapshotJson,
                licenseVersion = claims.licenseVersion,
                issuedAt = claims.issuedAt,
                validUntil = claims.validUntil,
                lastValidatedAt = claims.lastValidatedAt,
                signaturePayload = request.signaturePayload,
                signatureAlgorithm = request.signatureAlgorithm,
                signingKeyId = request.signingKeyId,
                createdAt = nowUtcMillis,
                updatedAt = nowUtcMillis
            )

            return H2VerificationResult.Verified(
                Impl(
                    entity = candidateEntity,
                    claims = claims,
                    canonicalClaimsJson = canonicalClaimsJson,
                    canonicalSnapshotJson = canonicalSnapshotJson
                )
            )
        }
    }
}

/**
 * Persistence boundary separating H2 cryptographic/claims verification from Room transaction execution.
 */
interface H2LicensePersistenceBoundary {
    fun persistVerifiedCache(
        verifiedWrite: VerifiedLicenseWrite,
        nowUtcMillis: Long
    ): H2VerificationResult<LicenseCacheEntity>

    fun persistVerifiedCache(
        verifiedWrite: VerifiedLicenseWrite,
        nowUtcMillis: Long,
        businessEligibilityExpectation: H2BusinessEligibilityExpectation?
    ): H2VerificationResult<LicenseCacheEntity> =
        persistVerifiedCache(verifiedWrite = verifiedWrite, nowUtcMillis = nowUtcMillis)

    fun readLatestForVerification(
        businessId: String,
        centralLicenseId: String? = null
    ): H2VerificationResult<LicenseCacheEntity>

    /**
     * Reads the latest cached license row while explicitly inheriting a caller-held
     * [DatabaseOperationAccess] lease instead of acquiring a nested database lease.
     */
    fun readLatestForVerification(
        businessId: String,
        centralLicenseId: String? = null,
        operationAccess: DatabaseOperationAccess
    ): H2VerificationResult<LicenseCacheEntity>
}

/**
 * Narrow use-case/service interface representing the single H2 `license_cache` trust boundary
 * for both writes and verified entitlement reads (DEC-140, M3-B2).
 */
interface H2LicenseVerificationService {
    fun verifyAndPersist(request: H2LicenseWriteRequest): H2VerificationResult<LicenseCacheEntity>

    fun getVerifiedEntitlement(
        businessId: String,
        centralLicenseId: String? = null
    ): H2VerificationResult<VerifiedOrderEntitlement>

    /**
     * Verifies the cached license entitlement while explicitly inheriting a caller-held
     * [DatabaseOperationAccess] lease for the DAO lookup so no nested lease is acquired.
     */
    fun getVerifiedEntitlement(
        businessId: String,
        centralLicenseId: String? = null,
        operationAccess: DatabaseOperationAccess
    ): H2VerificationResult<VerifiedOrderEntitlement>

    fun verifyRowWithoutPersistence(
        row: LicenseCacheEntity,
        expectedBusinessId: String,
        expectedCentralLicenseId: String? = null
    ): H2VerificationResult<VerifiedOrderEntitlement>
}

class DefaultH2LicenseVerificationService(
    private val strictClaimsParser: H2StrictClaimsParser,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val signatureVerifier: H2SignatureVerifier,
    private val claimsValidator: H2ClaimsValidator,
    private val offlineValidityEvaluator: H2OfflineValidityEvaluator,
    private val persistenceBoundary: H2LicensePersistenceBoundary,
    private val clock: H2Clock
) : H2LicenseVerificationService {

    override fun verifyAndPersist(request: H2LicenseWriteRequest): H2VerificationResult<LicenseCacheEntity> {
        val expectation = request.businessEligibilityExpectation
        if (expectation != null && expectation.businessId != request.businessId) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.BusinessIdMismatch(
                    "Business eligibility expectation '${expectation.businessId}' does not match request '${request.businessId}'."
                )
            )
        }

        val nowUtcMillis = clock.nowUtcMillis()
        // All parsing, JCS canonicalization, ECDSA verification, claims binding, and offline
        // validity checks execute BEFORE any DB lease or Room write transaction is opened.
        val verifiedWrite = when (
            val result = VerifiedLicenseWrite.verifyAndCreate(
                strictClaimsParser = strictClaimsParser,
                jcsCanonicalizer = jcsCanonicalizer,
                signatureVerifier = signatureVerifier,
                claimsValidator = claimsValidator,
                offlineValidityEvaluator = offlineValidityEvaluator,
                nowUtcMillis = nowUtcMillis,
                request = request
            )
        ) {
            is H2VerificationResult.Verified -> result.value
            is H2VerificationResult.Rejected -> return result
        }

        return persistenceBoundary.persistVerifiedCache(
            verifiedWrite = verifiedWrite,
            nowUtcMillis = nowUtcMillis,
            businessEligibilityExpectation = expectation
        )
    }

    override fun getVerifiedEntitlement(
        businessId: String,
        centralLicenseId: String?
    ): H2VerificationResult<VerifiedOrderEntitlement> {
        validateLookupIdentifiers(businessId, centralLicenseId)?.let { return it }
        val row = when (
            val lookup = persistenceBoundary.readLatestForVerification(
                businessId = businessId,
                centralLicenseId = centralLicenseId
            )
        ) {
            is H2VerificationResult.Verified -> lookup.value
            is H2VerificationResult.Rejected -> return lookup
        }

        return verifyRowWithoutPersistence(
            row = row,
            expectedBusinessId = businessId,
            expectedCentralLicenseId = centralLicenseId
        )
    }

    override fun getVerifiedEntitlement(
        businessId: String,
        centralLicenseId: String?,
        operationAccess: DatabaseOperationAccess
    ): H2VerificationResult<VerifiedOrderEntitlement> {
        validateLookupIdentifiers(businessId, centralLicenseId)?.let { return it }
        val row = when (
            val lookup = persistenceBoundary.readLatestForVerification(
                businessId = businessId,
                centralLicenseId = centralLicenseId,
                operationAccess = operationAccess
            )
        ) {
            is H2VerificationResult.Verified -> lookup.value
            is H2VerificationResult.Rejected -> return lookup
        }

        return verifyRowWithoutPersistence(
            row = row,
            expectedBusinessId = businessId,
            expectedCentralLicenseId = centralLicenseId
        )
    }

    private fun validateLookupIdentifiers(
        businessId: String,
        centralLicenseId: String?
    ): H2VerificationResult.Rejected? {
        if (businessId.isBlank()) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidFieldValue(
                    field = "business_id",
                    reason = "business_id must not be blank."
                )
            )
        }
        if (centralLicenseId != null && centralLicenseId.isBlank()) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.InvalidFieldValue(
                    field = "central_license_id",
                    reason = "central_license_id must not be blank when provided."
                )
            )
        }
        return null
    }

    override fun verifyRowWithoutPersistence(
        row: LicenseCacheEntity,
        expectedBusinessId: String,
        expectedCentralLicenseId: String?
    ): H2VerificationResult<VerifiedOrderEntitlement> {
        if (row.businessId != expectedBusinessId) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.BusinessIdMismatch(
                    "Cached row business_id '${row.businessId}' does not match expected '$expectedBusinessId'."
                )
            )
        }
        if (expectedCentralLicenseId != null && row.centralLicenseId != expectedCentralLicenseId) {
            return H2VerificationResult.Rejected(
                H2VerificationFailure.CentralLicenseIdMismatch(
                    "Cached row central_license_id '${row.centralLicenseId}' does not match expected '$expectedCentralLicenseId'."
                )
            )
        }

        val parsedSnapshot = when (
            val snapResult = strictClaimsParser.parseEntitlementSnapshot(row.featureEntitlementsSnapshot)
        ) {
            is H2VerificationResult.Verified -> snapResult.value
            is H2VerificationResult.Rejected -> return snapResult
        }

        val reconstructedClaimsJson = H2ClaimsCanonicalEncoder.encodeClaimsToJson(
            schemaVersion = H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1,
            businessId = row.businessId,
            centralLicenseId = row.centralLicenseId,
            licenseStatus = row.licenseStatus,
            packageCode = row.packageCode,
            licenseVersion = row.licenseVersion,
            issuedAt = row.issuedAt,
            validUntil = row.validUntil,
            lastValidatedAt = row.lastValidatedAt,
            canonicalSnapshotObjectJson = parsedSnapshot.canonicalJson
        )

        val canonicalClaimsBytes = when (
            val jcs = jcsCanonicalizer.canonicalize(reconstructedClaimsJson)
        ) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected -> return jcs
        }

        val sigResult = signatureVerifier.verifyDetachedSignature(
            canonicalClaimsBytes = canonicalClaimsBytes,
            signaturePayloadBase64Der = row.signaturePayload,
            signatureAlgorithm = row.signatureAlgorithm,
            signingKeyId = row.signingKeyId
        )
        if (sigResult is H2VerificationResult.Rejected) {
            return sigResult
        }

        val claims = when (
            val parsedClaims = strictClaimsParser.parseClaims(reconstructedClaimsJson)
        ) {
            is H2VerificationResult.Verified -> parsedClaims.value
            is H2VerificationResult.Rejected -> return parsedClaims
        }

        val bindingResult = claimsValidator.validateClaimsBinding(
            claims = claims,
            expectation = H2ClaimsBindingExpectation(
                businessId = expectedBusinessId,
                centralLicenseId = expectedCentralLicenseId,
                expectedRow = H2ExpectedRowValues(
                    businessId = row.businessId,
                    centralLicenseId = row.centralLicenseId,
                    licenseStatus = row.licenseStatus,
                    packageCode = row.packageCode,
                    licenseVersion = row.licenseVersion,
                    issuedAt = row.issuedAt,
                    validUntil = row.validUntil,
                    lastValidatedAt = row.lastValidatedAt,
                    featureEntitlementsSnapshotJson = row.featureEntitlementsSnapshot
                )
            )
        )
        if (bindingResult is H2VerificationResult.Rejected) {
            return bindingResult
        }

        return offlineValidityEvaluator.evaluate(
            claims = claims,
            nowUtcMillis = clock.nowUtcMillis(),
            cachedRowUpdatedAtMillis = row.updatedAt
        )
    }
}

package com.nizamkhadijah.laundrymanagement.domain.license

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * Test-only ECDSA P-256 fixture helper for M3-B2 unit and Robolectric tests.
 * Never ship or reference test private keys in `src/main`.
 */
object H2TestSigningFixture {

    fun generateP256KeyPair(): KeyPair {
        return KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
    }

    fun signCanonicalBytes(privateKey: java.security.PrivateKey, canonicalBytes: ByteArray): String {
        val der = Signature.getInstance("SHA256withECDSA").apply {
            initSign(privateKey)
            update(canonicalBytes)
        }.sign()
        return Base64.getEncoder().encodeToString(der)
    }

    fun signRawJson(
        jcs: H2JcsCanonicalizer,
        privateKey: java.security.PrivateKey,
        rawClaimsJson: String
    ): String {
        val bytes = (jcs.canonicalize(rawClaimsJson) as H2VerificationResult.Verified).value
        return signCanonicalBytes(privateKey, bytes)
    }

    fun buildClaimsJson(
        schemaVersion: Int = 1,
        businessId: String = "biz-test-1",
        centralLicenseId: String = "cl-test-1",
        licenseStatus: String = "ACTIVE",
        packageCode: String? = "PARTNER_PRO",
        licenseVersion: Long = 1L,
        issuedAt: Long = 1_700_000_000_000L,
        validUntil: Long? = 1_705_000_000_000L,
        lastValidatedAt: Long = 1_700_000_000_000L,
        snapshotJson: String = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
    ): String {
        return H2ClaimsCanonicalEncoder.encodeClaimsToJson(
            schemaVersion = schemaVersion,
            businessId = businessId,
            centralLicenseId = centralLicenseId,
            licenseStatus = licenseStatus,
            packageCode = packageCode,
            licenseVersion = licenseVersion,
            issuedAt = issuedAt,
            validUntil = validUntil,
            lastValidatedAt = lastValidatedAt,
            canonicalSnapshotObjectJson = snapshotJson
        )
    }

    fun createVerificationService(
        database: AppDatabase,
        pinnedKeys: Map<String, KeyPair>,
        databaseOperationCoordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        clockMillis: () -> Long
    ): H2LicenseVerificationService {
        val jcs = Rfc8785JcsCanonicalizer()
        val parser = StrictJsonH2ClaimsParser(jcs)
        val registry = AppPinnedPublicKeyRegistry(
            pinnedKeys.map { (keyId, kp) ->
                P256PublicKeyValidator.validatePublicKey(keyId, kp.public)
            }
        )
        return DefaultH2LicenseVerificationService(
            strictClaimsParser = parser,
            jcsCanonicalizer = jcs,
            signatureVerifier = EcdsaP256Sha256SignatureVerifier(registry),
            claimsValidator = DefaultH2ClaimsValidator(parser),
            offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
            persistenceBoundary = RoomH2LicensePersistenceBoundary(
                database = database,
                jcsCanonicalizer = jcs,
                databaseOperationCoordinator = databaseOperationCoordinator
            ),
            clock = H2Clock { clockMillis() }
        )
    }
}

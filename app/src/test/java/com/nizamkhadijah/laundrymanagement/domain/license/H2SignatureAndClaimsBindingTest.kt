package com.nizamkhadijah.laundrymanagement.domain.license

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class H2SignatureAndClaimsBindingTest {

    private val jcs = Rfc8785JcsCanonicalizer()
    private val parser = StrictJsonH2ClaimsParser(jcs)
    private val claimsValidator = DefaultH2ClaimsValidator(parser)

    @Test
    fun `valid ECDSA P-256 signature accepted and invalid or tampered payloads rejected`() {
        val keyA = H2TestSigningFixture.generateP256KeyPair()
        val keyB = H2TestSigningFixture.generateP256KeyPair()
        val registry = AppPinnedPublicKeyRegistry(
            listOf(
                P256PublicKeyValidator.validatePublicKey("key-a", keyA.public),
                P256PublicKeyValidator.validatePublicKey("key-b", keyB.public)
            )
        )
        val verifier = EcdsaP256Sha256SignatureVerifier(registry)

        val claimsJson = H2TestSigningFixture.buildClaimsJson(packageCode = "PRO")
        val canonicalBytes = (jcs.canonicalize(claimsJson) as H2VerificationResult.Verified).value
        val validSig = H2TestSigningFixture.signCanonicalBytes(keyA.private, canonicalBytes)

        assertTrue(
            verifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalBytes,
                signaturePayloadBase64Der = validSig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = "key-a"
            ) is H2VerificationResult.Verified
        )

        // Tampered payload after signing
        val tamperedJson = H2TestSigningFixture.buildClaimsJson(packageCode = "ENTERPRISE")
        val tamperedBytes = (jcs.canonicalize(tamperedJson) as H2VerificationResult.Verified).value
        assertTrue(
            (verifier.verifyDetachedSignature(
                canonicalClaimsBytes = tamperedBytes,
                signaturePayloadBase64Der = validSig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = "key-a"
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidSignature
        )

        // Wrong key identifier (signed by keyA, claiming keyB)
        assertTrue(
            (verifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalBytes,
                signaturePayloadBase64Der = validSig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = "key-b"
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidSignature
        )

        // Unknown signing key
        assertTrue(
            (verifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalBytes,
                signaturePayloadBase64Der = validSig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = "key-unknown"
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownSigningKey
        )

        // Empty production registry rejects all keys
        val emptyVerifier = EcdsaP256Sha256SignatureVerifier(AppPinnedPublicKeyRegistry())
        assertTrue(
            (emptyVerifier.verifyDetachedSignature(
                canonicalClaimsBytes = canonicalBytes,
                signaturePayloadBase64Der = validSig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = "key-a"
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownSigningKey
        )

        // Wrong algorithm
        listOf("ES256", "HS256", "RS256", "ecdsa_p256_sha256", "").forEach { badAlg ->
            assertTrue(
                (verifier.verifyDetachedSignature(
                    canonicalClaimsBytes = canonicalBytes,
                    signaturePayloadBase64Der = validSig,
                    signatureAlgorithm = badAlg,
                    signingKeyId = "key-a"
                ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnsupportedSignatureAlgorithm
            )
        }

        // Malformed Base64
        listOf("", "   ", "not!valid!base64", "AAAA===", "A B C D").forEach { badB64 ->
            assertTrue(
                (verifier.verifyDetachedSignature(
                    canonicalClaimsBytes = canonicalBytes,
                    signaturePayloadBase64Der = badB64,
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = "key-a"
                ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.MalformedBase64Signature
            )
        }

        // Malformed DER (raw 64-byte P1363, trailing byte, non-minimal leading zero, zero scalar)
        val raw64Bytes = ByteArray(64) { 1 }
        val derBytes = Base64.getDecoder().decode(validSig)
        val derWithTrailing = derBytes + byteArrayOf(0x00)
        val nonMinimalDer = byteArrayOf(0x30, 0x08, 0x02, 0x02, 0x00, 0x01, 0x02, 0x02, 0x00, 0x01)
        val zeroRDer = byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x00, 0x02, 0x01, 0x01)
        listOf(raw64Bytes, derWithTrailing, nonMinimalDer, zeroRDer).forEach { badDer ->
            val badDerB64 = Base64.getEncoder().encodeToString(badDer)
            assertTrue(
                (verifier.verifyDetachedSignature(
                    canonicalClaimsBytes = canonicalBytes,
                    signaturePayloadBase64Der = badDerB64,
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = "key-a"
                ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.MalformedDerSignature
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pinned key registry rejects non-P256 curve key`() {
        val p384 = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp384r1"))
        }.generateKeyPair()
        P256PublicKeyValidator.validatePublicKey("wrong-curve", p384.public)
    }

    @Test
    fun `claims binding rejects individual mismatch for every bound field and entitlement constraint`() {
        val baseJson = H2TestSigningFixture.buildClaimsJson(
            businessId = "biz-1",
            centralLicenseId = "lic-1",
            licenseStatus = "ACTIVE",
            packageCode = "PRO",
            licenseVersion = 3L,
            issuedAt = 1_000_000L,
            validUntil = 5_000_000L,
            lastValidatedAt = 1_500_000L,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
        )
        val baseClaims = (parser.parseClaims(baseJson) as H2VerificationResult.Verified).value
        val matchingRow = H2ExpectedRowValues(
            businessId = "biz-1",
            centralLicenseId = "lic-1",
            licenseStatus = "ACTIVE",
            packageCode = "PRO",
            licenseVersion = 3L,
            issuedAt = 1_000_000L,
            validUntil = 5_000_000L,
            lastValidatedAt = 1_500_000L,
            featureEntitlementsSnapshotJson = """{"order_create":{"mode":"PARTNER_CREDIT","enabled":true},"schema_version":1}"""
        )

        // Exact match succeeds (including canonical snapshot equivalence with different key ordering/whitespace)
        assertTrue(
            claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow)
            ) is H2VerificationResult.Verified
        )

        // 1. business_id mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-other", "lic-1", matchingRow)
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.BusinessIdMismatch
        )

        // 2. central_license_id mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-other", matchingRow)
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.CentralLicenseIdMismatch
        )

        // 3. license_status mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow.copy(licenseStatus = "SUSPENDED"))
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseStatusMismatch
        )

        // 4. package_code mismatch (including null semantics)
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow.copy(packageCode = null))
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.PackageCodeMismatch
        )

        // 5. license_version mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow.copy(licenseVersion = 4L))
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseVersionMismatch
        )

        // 6. issued_at mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow.copy(issuedAt = 1_000_001L))
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.IssuedAtMismatch
        )

        // 7. valid_until mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow.copy(validUntil = null))
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.ValidUntilMismatch
        )

        // 8. last_validated_at mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1", matchingRow.copy(lastValidatedAt = 1_500_001L))
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.LastValidatedAtMismatch
        )

        // 9. feature_entitlements_snapshot mismatch
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                baseClaims,
                H2ClaimsBindingExpectation(
                    "biz-1",
                    "lic-1",
                    matchingRow.copy(
                        featureEntitlementsSnapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
                    )
                )
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.SnapshotMismatch
        )

        // 10. order_create.enabled = false rejected
        val disabledClaims = (parser.parseClaims(
            H2TestSigningFixture.buildClaimsJson(
                businessId = "biz-1",
                centralLicenseId = "lic-1",
                snapshotJson = """{"order_create":{"enabled":false,"mode":"UNLIMITED"}}"""
            )
        ) as H2VerificationResult.Verified).value
        assertTrue(
            (claimsValidator.validateClaimsBinding(
                disabledClaims,
                H2ClaimsBindingExpectation("biz-1", "lic-1")
            ) as H2VerificationResult.Rejected).failure is H2VerificationFailure.OrderCreateDisabled
        )

        // 11. order_create.mode unknown / prohibited rejected at strict parser level
        val unknownModeJson = H2TestSigningFixture.buildClaimsJson(
            snapshotJson = """{"order_create":{"enabled":true,"mode":"ENTERPRISE_BETA"}}"""
        )
        assertTrue((parser.parseClaims(unknownModeJson) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownOrderCreateMode)

        listOf("POINT", "EXCHANGE", "REWARD").forEach { prohibitedMode ->
            val json = H2TestSigningFixture.buildClaimsJson(
                snapshotJson = """{"order_create":{"enabled":true,"mode":"$prohibitedMode"}}"""
            )
            assertTrue((parser.parseClaims(json) as H2VerificationResult.Rejected).failure is H2VerificationFailure.ProhibitedFeatureEnabled)
        }
    }
}

package com.nizamkhadijah.laundrymanagement.domain.license

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class H2ParserAndJcsTest {

    private val jcs = Rfc8785JcsCanonicalizer()
    private val parser = StrictJsonH2ClaimsParser(jcs)

    @Test
    fun `valid claims accepted with nullable and non-nullable fields and both modes`() {
        val unlimitedJson = H2TestSigningFixture.buildClaimsJson(
            packageCode = null,
            validUntil = null,
            snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
        )
        val res1 = parser.parseClaims(unlimitedJson)
        assertTrue(res1 is H2VerificationResult.Verified)
        val c1 = (res1 as H2VerificationResult.Verified).value
        assertEquals(null, c1.packageCode)
        assertEquals(null, c1.validUntil)
        assertEquals(H2OrderCreateMode.UNLIMITED, c1.featureEntitlementsSnapshot.orderCreate.mode)

        val partnerJson = H2TestSigningFixture.buildClaimsJson(
            packageCode = "PRO_PLUS",
            validUntil = 1_710_000_000_000L,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
        )
        val res2 = parser.parseClaims(partnerJson)
        assertTrue(res2 is H2VerificationResult.Verified)
        val c2 = (res2 as H2VerificationResult.Verified).value
        assertEquals("PRO_PLUS", c2.packageCode)
        assertEquals(1_710_000_000_000L, c2.validUntil)
        assertEquals(1, c2.featureEntitlementsSnapshot.schemaVersion)
        assertEquals(H2OrderCreateMode.PARTNER_CREDIT, c2.featureEntitlementsSnapshot.orderCreate.mode)
    }

    @Test
    fun `malformed JSON rejected`() {
        val malformedInputs = listOf(
            "",
            "   ",
            "\uFEFF" + H2TestSigningFixture.buildClaimsJson(),
            "{",
            """{"schema_version":1,}""",
            """{'schema_version':1}""",
            """{schema_version:1}""",
            """{"schema_version":1 // comment\n}""",
            """{"schema_version":01}""",
            """{"schema_version":+1}""",
            """{"schema_version":1.}""",
            """{"schema_version":NaN}"""
        )
        malformedInputs.forEach { bad ->
            val res = parser.parseClaims(bad)
            assertTrue("Expected rejection for malformed input: $bad", res is H2VerificationResult.Rejected)
        }
    }

    @Test
    fun `duplicate object keys rejected at root, snapshot, order_create, and via unicode escape`() {
        val dupRoot = """{"schema_version":1,"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1,"issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(dupRoot) as H2VerificationResult.Rejected).failure is H2VerificationFailure.DuplicateJsonKey)

        val dupUnicodeEscape = """{"schema_version":1,"\u0062usiness_id":"b1","business_id":"b2","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1,"issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(dupUnicodeEscape) as H2VerificationResult.Rejected).failure is H2VerificationFailure.DuplicateJsonKey)

        val dupSnapshot = H2TestSigningFixture.buildClaimsJson(
            snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"},"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
        )
        assertTrue((parser.parseClaims(dupSnapshot) as H2VerificationResult.Rejected).failure is H2VerificationFailure.DuplicateJsonKey)

        val dupOrderCreate = H2TestSigningFixture.buildClaimsJson(
            snapshotJson = """{"order_create":{"enabled":true,"enabled":false,"mode":"UNLIMITED"}}"""
        )
        assertTrue((parser.parseClaims(dupOrderCreate) as H2VerificationResult.Rejected).failure is H2VerificationFailure.DuplicateJsonKey)
    }

    @Test
    fun `unknown and missing required fields rejected`() {
        val unknownRoot = """{"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1,"issued_at":1,"valid_until":null,"last_validated_at":1,"signature_payload":"evil","feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(unknownRoot) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownField)

        val missingPackageNullKey = """{"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","license_version":1,"issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(missingPackageNullKey) as H2VerificationResult.Rejected).failure is H2VerificationFailure.MissingRequiredField)

        val missingValidUntilKey = """{"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1,"issued_at":1,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(missingValidUntilKey) as H2VerificationResult.Rejected).failure is H2VerificationFailure.MissingRequiredField)

        val missingOrderCreate = H2TestSigningFixture.buildClaimsJson(snapshotJson = """{"schema_version":1}""")
        assertTrue((parser.parseClaims(missingOrderCreate) as H2VerificationResult.Rejected).failure is H2VerificationFailure.MissingRequiredField)

        val prohibitedPoint = H2TestSigningFixture.buildClaimsJson(
            snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"},"point":{"enabled":true}}"""
        )
        assertTrue((parser.parseClaims(prohibitedPoint) as H2VerificationResult.Rejected).failure is H2VerificationFailure.ProhibitedFeatureEnabled)
    }

    @Test
    fun `wrong data types rejected strictly without silent coercion`() {
        // String instead of integer for license_version
        val stringVersion = """{"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":"1","issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(stringVersion) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidFieldType)

        // Decimal 1.0 or 1.5 for integer license_version
        val floatVersion = """{"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1.0,"issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(floatVersion) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidFieldType)

        // String instead of boolean for order_create.enabled
        val stringEnabled = H2TestSigningFixture.buildClaimsJson(
            snapshotJson = """{"order_create":{"enabled":"true","mode":"UNLIMITED"}}"""
        )
        assertTrue((parser.parseClaims(stringEnabled) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidFieldType)

        // String instead of object for feature_entitlements_snapshot
        val stringSnapshot = """{"schema_version":1,"business_id":"b","central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1,"issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":"{\"order_create\":{\"enabled\":true,\"mode\":\"UNLIMITED\"}}"}"""
        assertTrue((parser.parseClaims(stringSnapshot) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidFieldType)

        // Null for non-nullable business_id
        val nullBiz = """{"schema_version":1,"business_id":null,"central_license_id":"c","license_status":"ACTIVE","package_code":null,"license_version":1,"issued_at":1,"valid_until":null,"last_validated_at":1,"feature_entitlements_snapshot":{"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        assertTrue((parser.parseClaims(nullBiz) as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidFieldType)
    }

    @Test
    fun `root array or scalar and trailing garbage rejected`() {
        listOf("[]", "[1,2]", "\"hello\"", "123", "true", "null").forEach { nonObj ->
            val res = parser.parseClaims(nonObj)
            assertTrue("Expected NonObjectRoot for $nonObj", (res as H2VerificationResult.Rejected).failure is H2VerificationFailure.NonObjectRoot)
        }

        val valid = H2TestSigningFixture.buildClaimsJson()
        listOf("$valid trailing", "$valid 123", "$valid{}").forEach { trailing ->
            val res = parser.parseClaims(trailing)
            assertTrue("Expected rejection for trailing content: $trailing", res is H2VerificationResult.Rejected)
        }
    }

    @Test
    fun `unsupported schema version rejected`() {
        val v2 = H2TestSigningFixture.buildClaimsJson(schemaVersion = 2)
        assertTrue((parser.parseClaims(v2) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnsupportedSchemaVersion)

        val v0 = H2TestSigningFixture.buildClaimsJson(schemaVersion = 0)
        assertTrue((parser.parseClaims(v0) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnsupportedSchemaVersion)

        val snapV2 = H2TestSigningFixture.buildClaimsJson(
            snapshotJson = """{"schema_version":2,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
        )
        assertTrue((parser.parseClaims(snapV2) as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnsupportedSchemaVersion)
    }

    @Test
    fun `oversized and overly deep payloads rejected safely`() {
        val oversized = H2TestSigningFixture.buildClaimsJson(
            packageCode = "A".repeat(70 * 1024)
        )
        assertTrue((parser.parseClaims(oversized) as H2VerificationResult.Rejected).failure is H2VerificationFailure.PayloadTooLarge)

        val deepStart = "{\"a\":".repeat(40) + "1" + "}".repeat(40)
        assertTrue((jcs.canonicalize(deepStart) as H2VerificationResult.Rejected).failure is H2VerificationFailure.NestingDepthExceeded)
    }

    @Test
    fun `JCS produces identical bytes regardless of property order and matches RFC 8785 test vectors`() {
        val aFirst = """{"a":1,"b":{"y":true,"x":[1,null,false,"ok"]}}"""
        val bFirst = """{"b": { "x": [ 1, null, false, "ok" ], "y": true }, "a": 1 }"""
        val bytesA = (jcs.canonicalize(aFirst) as H2VerificationResult.Verified).value
        val bytesB = (jcs.canonicalize(bFirst) as H2VerificationResult.Verified).value
        assertArrayEquals(bytesA, bytesB)
        assertEquals("""{"a":1,"b":{"x":[1,null,false,"ok"],"y":true}}""", String(bytesA, StandardCharsets.UTF_8))

        // RFC 8785 Appendix B / Section 3.2.2 test vector (numbers, strings, escapes, literals)
        val rfcInput = """
            {
              "numbers": [333333333.33333329, 1E30, 4.50, 2e-3, 0.000000000000000000000000001],
              "string": "\u20ac$\u000F\u000aA'\u0042\u0022\u005c\\/",
              "literals": [null, true, false]
            }
        """.trimIndent()
        val expectedRfcCanonical =
            """{"literals":[null,true,false],"numbers":[333333333.3333333,1e+30,4.5,0.002,1e-27],"string":"€$\u000f\nA'B\"\\\\/"}"""
        val actualRfcCanonical = (jcs.canonicalizeToString(rfcInput) as H2VerificationResult.Verified).value
        assertEquals(expectedRfcCanonical, actualRfcCanonical)

        // RFC 8785 Section 3.2.3 key sorting (UTF-16 code units: supplementary char \ud83d\ude00 sorts before \uffff)
        val keySortInput = """{"\uffff":1,"\ud83d\ude00":2,"b":3,"a":4,"-0":0,"negZero":-0}"""
        val keySortActual = (jcs.canonicalizeToString(keySortInput) as H2VerificationResult.Verified).value
        assertEquals(
            "{\"-0\":0,\"a\":4,\"b\":3,\"negZero\":0,\"\ud83d\ude00\":2,\"\uffff\":1}",
            keySortActual
        )
    }
}

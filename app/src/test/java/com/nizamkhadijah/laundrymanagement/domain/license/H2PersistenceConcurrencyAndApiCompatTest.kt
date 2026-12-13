package com.nizamkhadijah.laundrymanagement.domain.license

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.LicenseCacheDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 30, 33, 36])
class H2PersistenceConcurrencyAndApiCompatTest {

    private val jcs = Rfc8785JcsCanonicalizer()

    private fun isolatedDbName(prefix: String): String =
        "${prefix}_api${Build.VERSION.SDK_INT}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun seedBusiness(db: SupportSQLiteDatabase, businessId: String) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")
        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, 'Zamira Laundry', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
            """.trimIndent(),
            arrayOf<Any>(businessId)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner', NULL, ?, ?, 'OWNER', 'ACTIVE', 1000, NULL, 0)
            """.trimIndent(),
            arrayOf<Any>("owner-${UUID.randomUUID()}", businessId, hash.pinHash, hash.pinSalt)
        )
    }

    @Test
    fun `DAO write bypass is closed and invalid payload fails before opening DB`() {
        // Verify LicenseCacheDao has no public insertSync/updateSync and raw methods are protected
        val daoClass = LicenseCacheDao::class.java
        val publicMethodNames = daoClass.methods.map { it.name }.toSet()
        assertFalse("insertSync must not exist as public method", publicMethodNames.contains("insertSync"))
        assertFalse("updateSync must not exist as public method", publicMethodNames.contains("updateSync"))

        val insertRaw = daoClass.declaredMethods.first { it.name == "insertRawSync" }
        val updateRaw = daoClass.declaredMethods.first { it.name == "updateRawSync" }
        assertTrue("insertRawSync must be protected", Modifier.isProtected(insertRaw.modifiers))
        assertTrue("updateRawSync must be protected", Modifier.isProtected(updateRaw.modifiers))

        // Verify VerifiedLicenseWrite is a sealed interface with zero constructors and private implementation
        assertTrue(VerifiedLicenseWrite::class.java.isInterface)
        assertTrue(VerifiedLicenseWrite::class.java.declaredConstructors.isEmpty())
        val nestedImpls = VerifiedLicenseWrite::class.java.declaredClasses.filterNot { it.simpleName == "Companion" }
        assertTrue(nestedImpls.isNotEmpty())
        nestedImpls.forEach { impl ->
            assertTrue(Modifier.isPrivate(impl.modifiers))
        }

        // Verify pre-transaction rejection does not even open Room database
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("h2_unopened_guard")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        try {
            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val service = H2TestSigningFixture.createVerificationService(
                database = db,
                pinnedKeys = mapOf("key-1" to keyPair),
                clockMillis = { 1_700_000_000_000L }
            )
            assertFalse(db.isOpen)
            val rejected = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = "biz-1",
                    centralLicenseId = "cl-1",
                    rawClaimsJson = "{bad json}",
                    signaturePayload = "invalid",
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = "key-1"
                )
            )
            assertTrue(rejected is H2VerificationResult.Rejected)
            assertFalse("Invalid input must fail before opening DB transaction", db.isOpen)
        } finally {
            db.close()
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `monotonic version, same-version refresh, tamper detection, and concurrent updates across API 26-36`() {
        assertTrue(Build.VERSION.SDK_INT in setOf(26, 28, 30, 33, 36))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("h2_verify_compat")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val sqlite = db.openHelper.writableDatabase
            sqlite.setForeignKeyConstraintsEnabled(true)
            val bizId = "biz-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizId)

            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "pin-key-2026"
            val t0 = 1_700_000_000_000L
            val clockMillis = AtomicLong(t0)
            val service = H2TestSigningFixture.createVerificationService(
                database = db,
                pinnedKeys = mapOf(keyId to keyPair),
                clockMillis = { clockMillis.get() }
            )

            // Missing cache fails closed
            assertTrue(
                (service.getVerifiedEntitlement(bizId) as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseCacheMissing
            )

            // 1. Insert v1 (UNLIMITED)
            val claimsV1 = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-100",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = t0,
                validUntil = null,
                lastValidatedAt = t0,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val persistV1 = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-100",
                    rawClaimsJson = claimsV1,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claimsV1),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue(persistV1 is H2VerificationResult.Verified)
            val entV1 = (service.getVerifiedEntitlement(bizId) as H2VerificationResult.Verified).value
            assertEquals(H2OrderCreateMode.UNLIMITED, entV1.orderCreateMode)
            assertEquals(1L, entV1.licenseVersion)

            // 2. Same version refresh with updated last_validated_at and identical identity/entitlement succeeds
            val t1 = t0 + 5 * 24 * 60 * 60 * 1000L
            clockMillis.set(t1)
            val claimsV1Refresh = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-100",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = t0,
                validUntil = null,
                lastValidatedAt = t1,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val persistV1Refresh = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-100",
                    rawClaimsJson = claimsV1Refresh,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claimsV1Refresh),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue(persistV1Refresh is H2VerificationResult.Verified)
            assertEquals(t1, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-100")!!.lastValidatedAt)

            // 3. Same version with mutated entitlement (UNLIMITED -> PARTNER_CREDIT) rejected; v1 preserved
            clockMillis.set(t1 + 1000L)
            val claimsV1Mutated = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-100",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = t0,
                validUntil = null,
                lastValidatedAt = t1 + 1000L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            val mutatedRes = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-100",
                    rawClaimsJson = claimsV1Mutated,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claimsV1Mutated),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue((mutatedRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.SameVersionPayloadMutation)
            assertEquals(
                H2OrderCreateMode.UNLIMITED,
                (service.getVerifiedEntitlement(bizId) as H2VerificationResult.Verified).value.orderCreateMode
            )

            // 4. Higher version v2 (PARTNER_CREDIT) accepted
            val t2 = t1 + 10_000L
            clockMillis.set(t2)
            val claimsV2 = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-100",
                packageCode = "PARTNER_PRO",
                licenseVersion = 2L,
                issuedAt = t0,
                validUntil = t2 + 60L * 24 * 60 * 60 * 1000L,
                lastValidatedAt = t2,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            assertTrue(
                service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-100",
                        rawClaimsJson = claimsV2,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claimsV2),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = keyId
                    )
                ) is H2VerificationResult.Verified
            )
            val entV2 = (service.getVerifiedEntitlement(bizId) as H2VerificationResult.Verified).value
            assertEquals(2L, entV2.licenseVersion)
            assertEquals(H2OrderCreateMode.PARTNER_CREDIT, entV2.orderCreateMode)

            // 5. Version rollback (v2 -> v1) and invalid signature never overwrite valid v2
            val rollbackRes = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-100",
                    rawClaimsJson = claimsV1Refresh,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claimsV1Refresh),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue((rollbackRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.VersionRollback)
            assertEquals(2L, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-100")!!.licenseVersion)

            val badSigRes = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-100",
                    rawClaimsJson = claimsV2.replace("\"license_version\":2", "\"license_version\":99"),
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claimsV2),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue((badSigRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidSignature)
            assertEquals(2L, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-100")!!.licenseVersion)

            // 6. Concurrent updates racing versions 3..10 cannot cause version rollback
            val threadCount = 8
            val pool = Executors.newFixedThreadPool(threadCount)
            val startGate = CountDownLatch(1)
            val doneGate = CountDownLatch(threadCount)
            val versions = (3L..10L).toList().shuffled()
            try {
                versions.forEach { ver ->
                    pool.execute {
                        startGate.await()
                        val cJson = H2TestSigningFixture.buildClaimsJson(
                            businessId = bizId,
                            centralLicenseId = "cl-100",
                            packageCode = "PARTNER_PRO",
                            licenseVersion = ver,
                            issuedAt = t0,
                            validUntil = t2 + 60L * 24 * 60 * 60 * 1000L,
                            lastValidatedAt = t2,
                            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
                        )
                        service.verifyAndPersist(
                            H2LicenseWriteRequest(
                                businessId = bizId,
                                centralLicenseId = "cl-100",
                                rawClaimsJson = cJson,
                                signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, cJson),
                                signatureAlgorithm = "ECDSA_P256_SHA256",
                                signingKeyId = keyId
                            )
                        )
                        doneGate.countDown()
                    }
                }
                startGate.countDown()
                assertTrue(doneGate.await(15, TimeUnit.SECONDS))
            } finally {
                pool.shutdownNow()
            }
            val finalRow = db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-100")!!
            assertTrue("Final version (${finalRow.licenseVersion}) must be >= 3", finalRow.licenseVersion >= 3L)
            assertTrue(service.getVerifiedEntitlement(bizId) is H2VerificationResult.Verified)

            // 7. Read boundary detects raw SQL tampering & signed REVOKED row fails closed
            sqlite.execSQL(
                "UPDATE license_cache SET package_code = 'HACKED' WHERE business_id = ? AND central_license_id = 'cl-100'",
                arrayOf(bizId)
            )
            assertTrue(
                (service.getVerifiedEntitlement(bizId) as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.InvalidSignature
            )

            // Signed REVOKED higher version row in DB fails closed (does not fall back to older ACTIVE)
            val revokedVersion = finalRow.licenseVersion + 1L
            val revokedClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-revoked",
                licenseStatus = "REVOKED",
                packageCode = "PARTNER_PRO",
                licenseVersion = revokedVersion,
                issuedAt = t0,
                validUntil = t2 + 60L * 24 * 60 * 60 * 1000L,
                lastValidatedAt = t2,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            val revokedSig = H2TestSigningFixture.signRawJson(jcs, keyPair.private, revokedClaims)
            sqlite.execSQL(
                """
                INSERT INTO license_cache (
                    id, business_id, central_license_id, license_status, package_code,
                    feature_entitlements_snapshot, license_version, issued_at, valid_until,
                    last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                    created_at, updated_at
                ) VALUES (?, ?, 'cl-revoked', 'REVOKED', 'PARTNER_PRO', ?, ?, ?, ?, ?, ?, 'ECDSA_P256_SHA256', ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any>(
                    UUID.randomUUID().toString(),
                    bizId,
                    """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"},"schema_version":1}""",
                    revokedVersion,
                    t0,
                    t2 + 60L * 24 * 60 * 60 * 1000L,
                    t2,
                    revokedSig,
                    keyId,
                    t2,
                    t2
                )
            )
            val latestResult = service.getVerifiedEntitlement(bizId)
            assertTrue(latestResult is H2VerificationResult.Rejected)
            assertNotNull((latestResult as H2VerificationResult.Rejected).failure)

            // 8. Verified read respects offline 30-day boundary on fresh valid row
            val biz2 = "biz2-${UUID.randomUUID()}"
            seedBusiness(sqlite, biz2)
            val tGraceStart = t2 + 100_000L
            clockMillis.set(tGraceStart)
            val graceClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = biz2,
                centralLicenseId = "cl-grace",
                packageCode = null,
                licenseVersion = 1L,
                issuedAt = tGraceStart,
                validUntil = tGraceStart + 90L * 24 * 60 * 60 * 1000L,
                lastValidatedAt = tGraceStart,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            assertTrue(
                service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = biz2,
                        centralLicenseId = "cl-grace",
                        rawClaimsJson = graceClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, graceClaims),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = keyId
                    )
                ) is H2VerificationResult.Verified
            )
            clockMillis.set(tGraceStart + H2LicenseContract.OFFLINE_VALIDATION_WINDOW_MILLIS)
            assertTrue(service.getVerifiedEntitlement(biz2) is H2VerificationResult.Verified)
            clockMillis.set(tGraceStart + H2LicenseContract.OFFLINE_VALIDATION_WINDOW_MILLIS + 1L)
            assertTrue(
                (service.getVerifiedEntitlement(biz2) as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.OfflineValidationWindowExpired
            )
        } finally {
            db.close()
            deleteDbFiles(context, dbName)
        }
    }
}

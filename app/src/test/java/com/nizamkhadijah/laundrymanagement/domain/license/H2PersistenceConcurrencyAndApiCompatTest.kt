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
        assertFalse(
            "getActiveLatestByBusinessSync legacy query must be removed",
            daoClass.declaredMethods.any { it.name == "getActiveLatestByBusinessSync" }
        )
        assertFalse(
            "getLatestByBusinessSync cross-identity query must be removed",
            daoClass.declaredMethods.any { it.name == "getLatestByBusinessSync" }
        )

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
            // Two identities now exist for bizId (`cl-100` and `cl-revoked`):
            // - Omitting centralLicenseId fails closed as AmbiguousLicenseIdentity
            // - Explicitly requesting `cl-revoked` fails closed as LicenseStatusNotActive (never falls back)
            val ambiguousResult = service.getVerifiedEntitlement(bizId)
            assertTrue(
                (ambiguousResult as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.AmbiguousLicenseIdentity
            )
            val explicitRevokedResult = service.getVerifiedEntitlement(bizId, centralLicenseId = "cl-revoked")
            assertTrue(
                (explicitRevokedResult as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseStatusNotActive
            )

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
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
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

    @Test
    fun `P1-A multi-identity selection fails closed without comparing versions or falling back to ACTIVE`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("h2_p1a_identity")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val sqlite = db.openHelper.writableDatabase
            sqlite.setForeignKeyConstraintsEnabled(true)

            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "pin-key-p1a"
            val t0 = 1_700_000_000_000L
            val clock = AtomicLong(t0)
            val boundary = com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary(
                database = db,
                jcsCanonicalizer = jcs,
                databaseOperationCoordinator = com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator(isMainThread = { false })
            )
            val service = H2TestSigningFixture.createVerificationService(
                database = db,
                pinnedKeys = mapOf(keyId to keyPair),
                clockMillis = { clock.get() }
            )

            // 1. Empty cache -> LicenseCacheMissing
            val emptyBiz = "biz-empty-${UUID.randomUUID()}"
            seedBusiness(sqlite, emptyBiz)
            assertTrue(
                (service.getVerifiedEntitlement(emptyBiz) as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseCacheMissing
            )
            assertTrue(
                (service.getVerifiedEntitlement(emptyBiz, centralLicenseId = "cl-none") as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseCacheMissing
            )

            // 2. Single identity with single row -> succeeds without centralLicenseId
            val singleBiz = "biz-single-${UUID.randomUUID()}"
            seedBusiness(sqlite, singleBiz)
            val singleClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = singleBiz,
                centralLicenseId = "cl-single",
                licenseVersion = 1L,
                issuedAt = t0,
                validUntil = null,
                lastValidatedAt = t0,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            assertTrue(
                service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = singleBiz,
                        centralLicenseId = "cl-single",
                        rawClaimsJson = singleClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, singleClaims),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = keyId
                    )
                ) is H2VerificationResult.Verified
            )
            val singleVerified = service.getVerifiedEntitlement(singleBiz)
            assertTrue(singleVerified is H2VerificationResult.Verified)
            assertEquals("cl-single", (singleVerified as H2VerificationResult.Verified).value.centralLicenseId)

            // 3. Single REVOKED/SUSPENDED/EXPIRED identity -> fails closed (never LicenseCacheMissing)
            listOf("REVOKED", "SUSPENDED", "EXPIRED").forEach { badStatus ->
                val badBiz = "biz-$badStatus-${UUID.randomUUID()}"
                seedBusiness(sqlite, badBiz)
                val badClaims = H2TestSigningFixture.buildClaimsJson(
                    businessId = badBiz,
                    centralLicenseId = "cl-$badStatus",
                    licenseStatus = badStatus,
                    licenseVersion = 2L,
                    issuedAt = t0,
                    validUntil = t0 + 10_000_000L,
                    lastValidatedAt = t0,
                    snapshotJson = """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
                )
                val badSig = H2TestSigningFixture.signRawJson(jcs, keyPair.private, badClaims)
                sqlite.execSQL(
                    """
                    INSERT INTO license_cache (
                        id, business_id, central_license_id, license_status, package_code,
                        feature_entitlements_snapshot, license_version, issued_at, valid_until,
                        last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                        created_at, updated_at
                    ) VALUES (?, ?, ?, ?, 'PARTNER_PRO', ?, 2, ?, ?, ?, ?, 'ECDSA_P256_SHA256', ?, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any>(
                        UUID.randomUUID().toString(),
                        badBiz,
                        "cl-$badStatus",
                        badStatus,
                        """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}""",
                        t0,
                        t0 + 10_000_000L,
                        t0,
                        badSig,
                        keyId,
                        t0,
                        t0
                    )
                )
                val res = service.getVerifiedEntitlement(badBiz)
                assertTrue((res as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseStatusNotActive)
            }

            // 4. Same business with two different central_license_ids and different versions:
            //    - High-version ACTIVE (`cl-old-v10`) + lower-version REVOKED (`cl-new-v1`)
            //    - Omitting centralLicenseId rejects as AmbiguousLicenseIdentity (does NOT pick v10 or ACTIVE)
            //    - Explicit `cl-new-v1` rejects as LicenseStatusNotActive (does NOT fall back to `cl-old-v10`)
            //    - Explicit `cl-old-v10` inspects only `cl-old-v10`
            val multiBiz = "biz-multi-${UUID.randomUUID()}"
            seedBusiness(sqlite, multiBiz)

            val highActiveClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = multiBiz,
                centralLicenseId = "cl-old-v10",
                licenseStatus = "ACTIVE",
                licenseVersion = 10L,
                issuedAt = t0,
                validUntil = null,
                lastValidatedAt = t0,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            assertTrue(
                service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = multiBiz,
                        centralLicenseId = "cl-old-v10",
                        rawClaimsJson = highActiveClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, highActiveClaims),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = keyId
                    )
                ) is H2VerificationResult.Verified
            )

            val lowRevokedClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = multiBiz,
                centralLicenseId = "cl-new-v1",
                licenseStatus = "REVOKED",
                licenseVersion = 1L,
                issuedAt = t0,
                validUntil = t0 + 50_000_000L,
                lastValidatedAt = t0,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            val lowRevokedSig = H2TestSigningFixture.signRawJson(jcs, keyPair.private, lowRevokedClaims)
            sqlite.execSQL(
                """
                INSERT INTO license_cache (
                    id, business_id, central_license_id, license_status, package_code,
                    feature_entitlements_snapshot, license_version, issued_at, valid_until,
                    last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                    created_at, updated_at
                ) VALUES (?, ?, 'cl-new-v1', 'REVOKED', 'PARTNER_PRO', ?, 1, ?, ?, ?, ?, 'ECDSA_P256_SHA256', ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any>(
                    UUID.randomUUID().toString(),
                    multiBiz,
                    """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}""",
                    t0,
                    t0 + 50_000_000L,
                    t0,
                    lowRevokedSig,
                    keyId,
                    t0 + 5_000L,
                    t0 + 5_000L
                )
            )

            val omittedLookup = boundary.readLatestForVerification(multiBiz, null)
            assertTrue(
                (omittedLookup as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.AmbiguousLicenseIdentity
            )

            val omittedEntitlement = service.getVerifiedEntitlement(multiBiz)
            assertTrue(
                (omittedEntitlement as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.AmbiguousLicenseIdentity
            )

            val explicitRevoked = service.getVerifiedEntitlement(multiBiz, centralLicenseId = "cl-new-v1")
            assertTrue(
                (explicitRevoked as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseStatusNotActive
            )

            val explicitActive = service.getVerifiedEntitlement(multiBiz, centralLicenseId = "cl-old-v10")
            assertTrue(explicitActive is H2VerificationResult.Verified)
            assertEquals("cl-old-v10", (explicitActive as H2VerificationResult.Verified).value.centralLicenseId)
            assertEquals(10L, explicitActive.value.licenseVersion)
        } finally {
            db.close()
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `P1-B updated_at must be monotonic against prior updated_at on same-version and upgrades`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("h2_p1b_updated_at")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val sqlite = db.openHelper.writableDatabase
            sqlite.setForeignKeyConstraintsEnabled(true)
            val bizId = "biz-p1b-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizId)

            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "pin-key-p1b"
            val clock = AtomicLong(1_000L)
            val service = H2TestSigningFixture.createVerificationService(
                database = db,
                pinnedKeys = mapOf(keyId to keyPair),
                clockMillis = { clock.get() }
            )

            // Seed row at created_at = 1000, then refresh at updated_at = 3000 with last_validated_at = 1500
            val initialClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-mono",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = 1_000L,
                validUntil = null,
                lastValidatedAt = 1_000L,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            assertTrue(
                service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-mono",
                        rawClaimsJson = initialClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, initialClaims),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = keyId
                    )
                ) is H2VerificationResult.Verified
            )

            clock.set(3_000L)
            val refreshAt3000 = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-mono",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = 1_000L,
                validUntil = null,
                lastValidatedAt = 1_500L,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            assertTrue(
                service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-mono",
                        rawClaimsJson = refreshAt3000,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, refreshAt3000),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = keyId
                    )
                ) is H2VerificationResult.Verified
            )

            val baselineRow = db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-mono")!!
            assertEquals(1_000L, baselineRow.createdAt)
            assertEquals(3_000L, baselineRow.updatedAt)
            assertEquals(1_500L, baselineRow.lastValidatedAt)

            // 1. created_at=1000, updated_at=3000, incoming updatedAt=2000 on same-version refresh -> REJECTED
            clock.set(2_000L)
            val backwardSameVersion = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-mono",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = 1_000L,
                validUntil = null,
                lastValidatedAt = 1_600L,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val resBackwardSame = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-mono",
                    rawClaimsJson = backwardSameVersion,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, backwardSameVersion),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue((resBackwardSame as H2VerificationResult.Rejected).failure is H2VerificationFailure.ClockRollbackDetected)
            assertEquals(baselineRow, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-mono"))

            // 2. created_at=1000, updated_at=3000, incoming updatedAt=2000 on higher-version upgrade -> REJECTED
            val backwardUpgrade = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-mono",
                packageCode = "PARTNER_PRO",
                licenseVersion = 2L,
                issuedAt = 1_000L,
                validUntil = null,
                lastValidatedAt = 1_700L,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            val resBackwardUpgrade = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-mono",
                    rawClaimsJson = backwardUpgrade,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, backwardUpgrade),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue((resBackwardUpgrade as H2VerificationResult.Rejected).failure is H2VerificationFailure.ClockRollbackDetected)
            assertEquals(baselineRow, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-mono"))

            // 3. Equal timestamp updatedAt=3000 (created_at=1000, updated_at=3000) -> NOT rejected for equal timestamp
            clock.set(3_000L)
            val equalTimestampRefresh = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-mono",
                packageCode = "BASIC",
                licenseVersion = 1L,
                issuedAt = 1_000L,
                validUntil = null,
                lastValidatedAt = 1_800L,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val resEqualRefresh = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-mono",
                    rawClaimsJson = equalTimestampRefresh,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, equalTimestampRefresh),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue(resEqualRefresh is H2VerificationResult.Verified)
            val afterEqualRow = db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-mono")!!
            assertEquals(1_800L, afterEqualRow.lastValidatedAt)
            assertEquals(3_000L, afterEqualRow.updatedAt)
            assertEquals(1_000L, afterEqualRow.createdAt)

            // 4. Forward timestamp updatedAt=4000 on valid upgrade -> ACCEPTED
            clock.set(4_000L)
            val forwardUpgrade = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-mono",
                packageCode = "PARTNER_PRO",
                licenseVersion = 2L,
                issuedAt = 1_000L,
                validUntil = null,
                lastValidatedAt = 4_000L,
                snapshotJson = """{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            val resForward = service.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-mono",
                    rawClaimsJson = forwardUpgrade,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, forwardUpgrade),
                    signatureAlgorithm = "ECDSA_P256_SHA256",
                    signingKeyId = keyId
                )
            )
            assertTrue(resForward is H2VerificationResult.Verified)
            val upgradedRow = db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-mono")!!
            assertEquals(2L, upgradedRow.licenseVersion)
            assertEquals(4_000L, upgradedRow.updatedAt)
            assertEquals(1_000L, upgradedRow.createdAt)
            assertEquals(H2OrderCreateMode.PARTNER_CREDIT, (service.getVerifiedEntitlement(bizId) as H2VerificationResult.Verified).value.orderCreateMode)
        } finally {
            db.close()
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `FIX-M3-B2-03 authenticated non-ACTIVE status updates persist while entitlements remain fail-closed`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("h2_non_active_persist")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val sqlite = db.openHelper.writableDatabase
            sqlite.setForeignKeyConstraintsEnabled(true)

            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val rogueKeyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "pin-key-b2-03"
            val t0 = 1_700_000_000_000L
            val clock = AtomicLong(t0)
            val service = H2TestSigningFixture.createVerificationService(
                database = db,
                pinnedKeys = mapOf(keyId to keyPair),
                clockMillis = { clock.get() }
            )
            val dao = db.licenseCacheDao()

            fun persistSigned(
                businessId: String,
                centralLicenseId: String,
                status: String,
                version: Long,
                issuedAt: Long = t0,
                validUntil: Long? = t0 + 60L * 24 * 60 * 60 * 1000L,
                lastValidatedAt: Long = clock.get(),
                snapshotJson: String = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}""",
                signingKey: java.security.PrivateKey = keyPair.private,
                signingKeyIdentifier: String = keyId
            ): H2VerificationResult<com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity> {
                val claims = H2TestSigningFixture.buildClaimsJson(
                    businessId = businessId,
                    centralLicenseId = centralLicenseId,
                    licenseStatus = status,
                    packageCode = "PRO",
                    licenseVersion = version,
                    issuedAt = issuedAt,
                    validUntil = validUntil,
                    lastValidatedAt = lastValidatedAt,
                    snapshotJson = snapshotJson
                )
                return service.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = businessId,
                        centralLicenseId = centralLicenseId,
                        rawClaimsJson = claims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, signingKey, claims),
                        signatureAlgorithm = "ECDSA_P256_SHA256",
                        signingKeyId = signingKeyIdentifier
                    )
                )
            }

            // Test A — ACTIVE v10 -> REVOKED v11 (including arrival after >30 days offline)
            val bizA = "biz-a-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizA)
            assertTrue(persistSigned(bizA, "cl-a", "ACTIVE", 10L) is H2VerificationResult.Verified)
            val activeA = service.getVerifiedEntitlement(bizA, "cl-a")
            assertTrue(activeA is H2VerificationResult.Verified)
            assertEquals(10L, (activeA as H2VerificationResult.Verified).value.licenseVersion)

            clock.set(t0 + H2LicenseContract.OFFLINE_VALIDATION_WINDOW_MILLIS + 5_000L)
            val revokeARes = persistSigned(
                businessId = bizA,
                centralLicenseId = "cl-a",
                status = "REVOKED",
                version = 11L,
                lastValidatedAt = clock.get()
            )
            assertTrue(revokeARes is H2VerificationResult.Verified)
            val rowA = dao.getByCentralLicenseIdSync(bizA, "cl-a")!!
            assertEquals(11L, rowA.licenseVersion)
            assertEquals("REVOKED", rowA.licenseStatus)
            val entA = service.getVerifiedEntitlement(bizA, "cl-a")
            assertTrue((entA as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseStatusNotActive)
            assertEquals(
                H2LicenseStatus.REVOKED,
                (entA.failure as H2VerificationFailure.LicenseStatusNotActive).status
            )
            // Single row without centralLicenseId also fails closed (no fallback to v10 ACTIVE)
            assertTrue(
                (service.getVerifiedEntitlement(bizA) as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseStatusNotActive
            )

            // Test B — ACTIVE v10 -> SUSPENDED v11
            clock.set(t0)
            val bizB = "biz-b-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizB)
            assertTrue(persistSigned(bizB, "cl-b", "ACTIVE", 10L) is H2VerificationResult.Verified)
            assertTrue(service.getVerifiedEntitlement(bizB, "cl-b") is H2VerificationResult.Verified)

            clock.set(t0 + 10_000L)
            assertTrue(persistSigned(bizB, "cl-b", "SUSPENDED", 11L) is H2VerificationResult.Verified)
            val rowB = dao.getByCentralLicenseIdSync(bizB, "cl-b")!!
            assertEquals(11L, rowB.licenseVersion)
            assertEquals("SUSPENDED", rowB.licenseStatus)
            val entB = service.getVerifiedEntitlement(bizB, "cl-b")
            assertTrue((entB as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseStatusNotActive)
            assertEquals(
                H2LicenseStatus.SUSPENDED,
                (entB.failure as H2VerificationFailure.LicenseStatusNotActive).status
            )

            // Test C — ACTIVE v10 -> EXPIRED v11 (even when valid_until is already in the past)
            clock.set(t0)
            val bizC = "biz-c-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizC)
            val validUntilC = t0 + 10_000L
            assertTrue(
                persistSigned(
                    businessId = bizC,
                    centralLicenseId = "cl-c",
                    status = "ACTIVE",
                    version = 10L,
                    validUntil = validUntilC
                ) is H2VerificationResult.Verified
            )
            assertTrue(service.getVerifiedEntitlement(bizC, "cl-c") is H2VerificationResult.Verified)

            clock.set(t0 + 25_000L)
            assertTrue(
                persistSigned(
                    businessId = bizC,
                    centralLicenseId = "cl-c",
                    status = "EXPIRED",
                    version = 11L,
                    validUntil = validUntilC,
                    lastValidatedAt = clock.get()
                ) is H2VerificationResult.Verified
            )
            val rowC = dao.getByCentralLicenseIdSync(bizC, "cl-c")!!
            assertEquals(11L, rowC.licenseVersion)
            assertEquals("EXPIRED", rowC.licenseStatus)
            val entC = service.getVerifiedEntitlement(bizC, "cl-c")
            assertTrue((entC as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseStatusNotActive)
            assertEquals(
                H2LicenseStatus.EXPIRED,
                (entC.failure as H2VerificationFailure.LicenseStatusNotActive).status
            )

            // Test D — Invalid signature / unknown key on REVOKED v11 never overwrites ACTIVE v10
            clock.set(t0)
            val bizD = "biz-d-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizD)
            assertTrue(persistSigned(bizD, "cl-d", "ACTIVE", 10L) is H2VerificationResult.Verified)
            val beforeInvalidSig = dao.getByCentralLicenseIdSync(bizD, "cl-d")!!

            clock.set(t0 + 5_000L)
            val invalidSigRevoke = persistSigned(
                businessId = bizD,
                centralLicenseId = "cl-d",
                status = "REVOKED",
                version = 11L,
                signingKey = rogueKeyPair.private
            )
            assertTrue(
                (invalidSigRevoke as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.InvalidSignature
            )
            val unknownKeyRevoke = persistSigned(
                businessId = bizD,
                centralLicenseId = "cl-d",
                status = "REVOKED",
                version = 11L,
                signingKey = rogueKeyPair.private,
                signingKeyIdentifier = "unknown-key"
            )
            assertTrue(
                (unknownKeyRevoke as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.UnknownSigningKey
            )
            assertEquals(beforeInvalidSig, dao.getByCentralLicenseIdSync(bizD, "cl-d"))
            assertTrue(service.getVerifiedEntitlement(bizD, "cl-d") is H2VerificationResult.Verified)

            // Test E — Version rollback (ACTIVE v10 -> REVOKED v9) rejected cleanly
            val rollbackRevoke = persistSigned(bizD, "cl-d", "REVOKED", 9L)
            assertTrue(
                (rollbackRevoke as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.VersionRollback
            )
            assertEquals(beforeInvalidSig, dao.getByCentralLicenseIdSync(bizD, "cl-d"))
            assertTrue(service.getVerifiedEntitlement(bizD, "cl-d") is H2VerificationResult.Verified)

            // Test F — Same-version status mutation (ACTIVE v10 -> REVOKED v10) rejected;
            // same-version refresh of REVOKED v11 updating only last_validated_at succeeds while staying denied
            val sameVerMutation = persistSigned(bizD, "cl-d", "REVOKED", 10L)
            assertTrue(
                (sameVerMutation as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.SameVersionPayloadMutation
            )
            assertEquals(beforeInvalidSig, dao.getByCentralLicenseIdSync(bizD, "cl-d"))

            clock.set(t0 + 10_000L)
            assertTrue(persistSigned(bizD, "cl-d", "REVOKED", 11L) is H2VerificationResult.Verified)
            clock.set(t0 + 15_000L)
            assertTrue(persistSigned(bizD, "cl-d", "REVOKED", 11L) is H2VerificationResult.Verified)
            assertEquals(t0 + 15_000L, dao.getByCentralLicenseIdSync(bizD, "cl-d")!!.lastValidatedAt)
            assertTrue(
                (service.getVerifiedEntitlement(bizD, "cl-d") as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseStatusNotActive
            )

            // Test G — Identity isolation: revoking cl-iso-1 leaves cl-iso-2 ACTIVE untouched
            clock.set(t0)
            val bizG = "biz-g-${UUID.randomUUID()}"
            seedBusiness(sqlite, bizG)
            assertTrue(persistSigned(bizG, "cl-iso-1", "ACTIVE", 10L) is H2VerificationResult.Verified)
            assertTrue(persistSigned(bizG, "cl-iso-2", "ACTIVE", 5L) is H2VerificationResult.Verified)

            clock.set(t0 + 10_000L)
            assertTrue(persistSigned(bizG, "cl-iso-1", "REVOKED", 11L) is H2VerificationResult.Verified)

            assertEquals("REVOKED", dao.getByCentralLicenseIdSync(bizG, "cl-iso-1")!!.licenseStatus)
            assertEquals(11L, dao.getByCentralLicenseIdSync(bizG, "cl-iso-1")!!.licenseVersion)
            assertEquals("ACTIVE", dao.getByCentralLicenseIdSync(bizG, "cl-iso-2")!!.licenseStatus)
            assertEquals(5L, dao.getByCentralLicenseIdSync(bizG, "cl-iso-2")!!.licenseVersion)

            assertTrue(
                (service.getVerifiedEntitlement(bizG, "cl-iso-1") as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.LicenseStatusNotActive
            )
            val iso2Ent = service.getVerifiedEntitlement(bizG, "cl-iso-2")
            assertTrue(iso2Ent is H2VerificationResult.Verified)
            assertEquals(5L, (iso2Ent as H2VerificationResult.Verified).value.licenseVersion)
            assertTrue(
                (service.getVerifiedEntitlement(bizG) as H2VerificationResult.Rejected).failure
                    is H2VerificationFailure.AmbiguousLicenseIdentity
            )
        } finally {
            db.close()
            deleteDbFiles(context, dbName)
        }
    }
}

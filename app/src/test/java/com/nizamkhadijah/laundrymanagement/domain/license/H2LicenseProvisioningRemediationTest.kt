package com.nizamkhadijah.laundrymanagement.domain.license

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCRepositorySupport
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderEntitlementFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class H2LicenseProvisioningRemediationTest {

    private lateinit var context: Context
    private val jcs = Rfc8785JcsCanonicalizer()
    private val parser = StrictJsonH2ClaimsParser(jcs)
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private val bizId = "biz-h2-rem-1"
    private val ownerId = "user-owner-1"
    private val sessionId = "sess-owner-1"
    private val deviceId = "dev-owner-1"
    private val customerId = "cust-1"
    private val categoryId = "cat-1"
    private val serviceId = "svc-kg-1"
    private val baseUtcMillis = 1_742_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `key pinning config loader fails closed on blank or malformed config and supports multi-key rotation`() {
        val emptyRegistry = AppPinnedPublicKeyRegistry.fromConfiguration("")
        assertFalse(emptyRegistry.isConfigured)
        assertNull(emptyRegistry.configurationError)
        assertTrue(emptyRegistry.pinnedKeyIds.isEmpty())
        assertNull(emptyRegistry.findPublicKey("prod-key-1"))

        val malformedRegistry = AppPinnedPublicKeyRegistry.fromConfiguration("bad-entry-without-equals")
        assertFalse(malformedRegistry.isConfigured)
        assertNotNull(malformedRegistry.configurationError)
        assertNull(malformedRegistry.findPublicKey("bad-entry-without-equals"))

        val wrongCurvePair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp384r1"))
        }.generateKeyPair()
        val wrongCurveSpki = Base64.getEncoder().encodeToString(wrongCurvePair.public.encoded)
        val wrongCurveRegistry = AppPinnedPublicKeyRegistry.fromConfiguration("p384-key=$wrongCurveSpki")
        assertFalse(wrongCurveRegistry.isConfigured)
        assertNotNull(wrongCurveRegistry.configurationError)
        assertNull(wrongCurveRegistry.findPublicKey("p384-key"))

        val key1 = H2TestSigningFixture.generateP256KeyPair()
        val key2 = H2TestSigningFixture.generateP256KeyPair()
        val spki1 = Base64.getEncoder().encodeToString(key1.public.encoded)
        val spki2 = Base64.getEncoder().encodeToString(key2.public.encoded)

        val duplicateRegistry = AppPinnedPublicKeyRegistry.fromConfiguration("k1=$spki1;k1=$spki2")
        assertFalse(duplicateRegistry.isConfigured)
        assertNotNull(duplicateRegistry.configurationError)

        val rotationRegistry = AppPinnedPublicKeyRegistry.fromConfiguration("prod-v1=$spki1;prod-v2=$spki2")
        assertTrue(rotationRegistry.isConfigured)
        assertNull(rotationRegistry.configurationError)
        assertEquals(setOf("prod-v1", "prod-v2"), rotationRegistry.pinnedKeyIds)
        assertNotNull(rotationRegistry.findPublicKey("prod-v1"))
        assertNotNull(rotationRegistry.findPublicKey("prod-v2"))
        assertNull(rotationRegistry.findPublicKey("unknown-key"))
    }

    @Test
    fun `unconfigured registry and unprovisioned remote source keep LICENSE_MISSING intact`() = runBlocking {
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val emptyRegistry = AppPinnedPublicKeyRegistry.fromConfiguration("")
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val h2Service = buildVerificationService(db, emptyRegistry, coordinator) { clockMillis.get() }
            val remoteSource = UnprovisionedH2LicenseRemoteSource()
            val provisioningService = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = remoteSource,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-1" },
                isSigningKeyTrustConfigured = { emptyRegistry.isConfigured },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            val syncResult = provisioningService.syncLocalBusinessLicense(bizId)
            assertTrue(syncResult is H2LicenseProvisioningResult.ServerIntegrationUnavailable)
            assertEquals(0, db.licenseCacheDao().countAll())

            val status = provisioningService.inspectLocalLicenseStatus(bizId)
            assertEquals(H2LocalLicenseStatusCategory.NOT_AVAILABLE, status.statusCategory)
            assertFalse(status.isSigningKeyTrustConfigured)
            assertFalse(status.isSyncEndpointConfigured)

            val orderRepo = createOrderRepo(db, h2Service, coordinator) { clockMillis.get() }
            val orderResult = orderRepo.createOrder(defaultOrderRequest())
            assertTrue(orderResult is OrderCreationResult.EntitlementFailure)
            val failure = orderResult as OrderCreationResult.EntitlementFailure
            assertEquals(OrderEntitlementFailureReason.LICENSE_MISSING, failure.reason)
            assertEquals(
                "Lisensi bisnis lokal belum tersedia. Sinkronkan lisensi terlebih dahulu.",
                failure.message
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun `valid provisioning persists via verifyAndPersist and unblocks OrderCreation`() = runBlocking {
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "prod-key-2025"
            val spki = Base64.getEncoder().encodeToString(keyPair.public.encoded)
            val registry = AppPinnedPublicKeyRegistry.fromConfiguration("$keyId=$spki")
            assertTrue(registry.isConfigured)

            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val h2Service = buildVerificationService(db, registry, coordinator) { clockMillis.get() }
            val claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-prod-1",
                licenseStatus = "ACTIVE",
                packageCode = "ZAMIRA_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 60_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val signedPayload = H2LicenseSignedPayload(
                rawClaimsJson = claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyId,
                centralLicenseId = "cl-prod-1"
            )
            val fakeRemote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult {
                    assertEquals(bizId, request.businessId)
                    assertEquals("inst-device-1", request.installationId)
                    return H2LicenseRemoteFetchResult.Available(signedPayload)
                }
            }
            val provisioningService = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = fakeRemote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-device-1" },
                isSigningKeyTrustConfigured = { registry.isConfigured },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            val syncResult = provisioningService.syncLocalBusinessLicense(bizId)
            assertTrue("Expected Provisioned but got $syncResult", syncResult is H2LicenseProvisioningResult.Provisioned)
            assertEquals(1, db.licenseCacheDao().countByBusinessSync(bizId))

            val status = provisioningService.inspectLocalLicenseStatus(bizId)
            assertEquals(H2LocalLicenseStatusCategory.VALID, status.statusCategory)
            assertEquals(H2OrderCreateMode.UNLIMITED, status.orderCreateMode)
            assertEquals("ZAMIRA_UNLIMITED", status.packageCode)
            assertEquals(1L, status.licenseVersion)
            assertTrue(status.isSigningKeyTrustConfigured)
            assertTrue(status.isSyncEndpointConfigured)

            val orderRepo = createOrderRepo(db, h2Service, coordinator) { clockMillis.get() }
            val orderResult = orderRepo.createOrder(defaultOrderRequest("idem-valid-1"))
            assertTrue("Expected Created but got $orderResult", orderResult is OrderCreationResult.Created)

            // Non-existent or inactive business is rejected before touching license_cache
            val missingBiz = provisioningService.syncLocalBusinessLicense("biz-unknown")
            assertTrue(missingBiz is H2LicenseProvisioningResult.BusinessNotEligible)
        } finally {
            db.close()
        }
    }

    @Test
    fun `provisioned license persists across database close and reopen simulating app restart`() = runBlocking {
        val dbName = "h2_restart_${UUID.randomUUID()}.db"
        val keyPair = H2TestSigningFixture.generateP256KeyPair()
        val keyId = "prod-key-restart"
        val spki = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        val configString = "$keyId=$spki"
        val clockMillis = AtomicLong(baseUtcMillis)

        try {
            val db1 = openFileDb(dbName)
            try {
                seedBaseBusinessAndCatalog(db1)
                val registry1 = AppPinnedPublicKeyRegistry.fromConfiguration(configString)
                val h2_1 = buildVerificationService(db1, registry1) { clockMillis.get() }
                val claims = H2TestSigningFixture.buildClaimsJson(
                    businessId = bizId,
                    centralLicenseId = "cl-restart-1",
                    licenseStatus = "ACTIVE",
                    packageCode = "UNLIMITED_PRO",
                    licenseVersion = 1L,
                    issuedAt = baseUtcMillis - 60_000L,
                    validUntil = baseUtcMillis + 90L * 24L * 3600_000L,
                    lastValidatedAt = baseUtcMillis,
                    snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
                )
                val fakeRemote1 = singlePayloadRemoteSource(
                    H2LicenseSignedPayload(
                        rawClaimsJson = claims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claims),
                        signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                        signingKeyId = keyId,
                        centralLicenseId = "cl-restart-1"
                    )
                )
                val provisioning1 = RoomH2LicenseProvisioningService(
                    database = db1,
                    h2LicenseVerificationService = h2_1,
                    remoteSource = fakeRemote1,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "inst-restart" },
                    isSigningKeyTrustConfigured = { registry1.isConfigured },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO
                )
                val res = provisioning1.syncLocalBusinessLicense(bizId)
                assertTrue(res is H2LicenseProvisioningResult.Provisioned)
            } finally {
                db1.close()
            }

            // Advance clock by 2 hours simulating app cold restart later (still offline)
            clockMillis.addAndGet(2L * 3600_000L)

            val db2 = openFileDb(dbName)
            try {
                val registry2 = AppPinnedPublicKeyRegistry.fromConfiguration(configString)
                val coordinator2 = DatabaseOperationCoordinator(isMainThread = { false })
                val h2_2 = buildVerificationService(db2, registry2, coordinator2) { clockMillis.get() }
                val provisioning2 = RoomH2LicenseProvisioningService(
                    database = db2,
                    h2LicenseVerificationService = h2_2,
                    remoteSource = UnprovisionedH2LicenseRemoteSource(),
                    installationIdentityStore = InMemoryInstallationIdentityStore { "inst-restart" },
                    isSigningKeyTrustConfigured = { registry2.isConfigured },
                    databaseOperationCoordinator = coordinator2,
                    ioDispatcher = Dispatchers.IO
                )
                val statusAfterRestart = provisioning2.inspectLocalLicenseStatus(bizId)
                assertEquals(H2LocalLicenseStatusCategory.VALID, statusAfterRestart.statusCategory)
                assertEquals(H2OrderCreateMode.UNLIMITED, statusAfterRestart.orderCreateMode)
                assertEquals(1L, statusAfterRestart.licenseVersion)

                val orderRepo2 = createOrderRepo(db2, h2_2, coordinator2) { clockMillis.get() }
                val orderResult = orderRepo2.createOrder(defaultOrderRequest("idem-after-restart"))
                assertTrue(
                    "Expected order creation to succeed after DB reopen, got $orderResult",
                    orderResult is OrderCreationResult.Created
                )
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(dbName)
        }
    }

    @Test
    fun `repeated sync is idempotent and upgrades version without duplicate rows`() = runBlocking {
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val key1 = H2TestSigningFixture.generateP256KeyPair()
            val key2 = H2TestSigningFixture.generateP256KeyPair()
            val config = "key-1=${Base64.getEncoder().encodeToString(key1.public.encoded)};" +
                "key-2=${Base64.getEncoder().encodeToString(key2.public.encoded)}"
            val registry = AppPinnedPublicKeyRegistry.fromConfiguration(config)
            val h2Service = buildVerificationService(db, registry) { clockMillis.get() }

            val v1Claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-idem-1",
                licenseStatus = "ACTIVE",
                packageCode = "PKG_BASIC",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 60_000L,
                validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val v1Payload = H2LicenseSignedPayload(
                rawClaimsJson = v1Claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, key1.private, v1Claims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "key-1",
                centralLicenseId = "cl-idem-1"
            )

            clockMillis.addAndGet(1_000L)
            val v1RefreshedClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-idem-1",
                licenseStatus = "ACTIVE",
                packageCode = "PKG_BASIC",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 60_000L,
                validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis + 1_000L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val v1RefreshPayload = H2LicenseSignedPayload(
                rawClaimsJson = v1RefreshedClaims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, key1.private, v1RefreshedClaims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "key-1",
                centralLicenseId = "cl-idem-1"
            )

            val v2Claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-idem-1",
                licenseStatus = "ACTIVE",
                packageCode = "PKG_PRO",
                licenseVersion = 2L,
                issuedAt = baseUtcMillis + 1_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis + 2_000L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            // Signed with rotated key-2!
            val v2Payload = H2LicenseSignedPayload(
                rawClaimsJson = v2Claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, key2.private, v2Claims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "key-2",
                centralLicenseId = "cl-idem-1"
            )

            var nextPayload = v1Payload
            val remote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult = H2LicenseRemoteFetchResult.Available(nextPayload)
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = remote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-1" },
                isSigningKeyTrustConfigured = { registry.isConfigured },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO
            )

            clockMillis.set(baseUtcMillis)
            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)
            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)
            assertEquals(1, db.licenseCacheDao().countByBusinessSync(bizId))

            clockMillis.set(baseUtcMillis + 1_000L)
            nextPayload = v1RefreshPayload
            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)
            assertEquals(1, db.licenseCacheDao().countByBusinessSync(bizId))

            clockMillis.set(baseUtcMillis + 2_000L)
            nextPayload = v2Payload
            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)
            assertEquals(1, db.licenseCacheDao().countByBusinessSync(bizId))

            val finalRow = db.licenseCacheDao().getAllByBusinessSync(bizId).single()
            assertEquals(2L, finalRow.licenseVersion)
            assertEquals("PKG_PRO", finalRow.packageCode)
            assertEquals("key-2", finalRow.signingKeyId)
        } finally {
            db.close()
        }
    }

    @Test
    fun `invalid signature and unknown signing key are rejected while preserving valid cached row`() = runBlocking {
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val trustedKey = H2TestSigningFixture.generateP256KeyPair()
            val rogueKey = H2TestSigningFixture.generateP256KeyPair()
            val registry = AppPinnedPublicKeyRegistry.fromConfiguration(
                "trusted-k1=${Base64.getEncoder().encodeToString(trustedKey.public.encoded)}"
            )
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val h2Service = buildVerificationService(db, registry, coordinator) { clockMillis.get() }

            val validClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-keep-1",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 60_000L,
                validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val validPayload = H2LicenseSignedPayload(
                rawClaimsJson = validClaims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, trustedKey.private, validClaims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "trusted-k1",
                centralLicenseId = "cl-keep-1"
            )

            val tamperedV2Claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-keep-1",
                licenseVersion = 2L,
                issuedAt = baseUtcMillis,
                validUntil = baseUtcMillis + 90L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            // Signed by untrusted rogueKey under trusted key id -> InvalidSignature
            val badSigPayload = H2LicenseSignedPayload(
                rawClaimsJson = tamperedV2Claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, rogueKey.private, tamperedV2Claims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "trusted-k1",
                centralLicenseId = "cl-keep-1"
            )
            // Unknown key id -> UnknownSigningKey
            val unknownKeyPayload = H2LicenseSignedPayload(
                rawClaimsJson = tamperedV2Claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, rogueKey.private, tamperedV2Claims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "rogue-key-99",
                centralLicenseId = "cl-keep-1"
            )

            var currentPayload = validPayload
            val remote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult = H2LicenseRemoteFetchResult.Available(currentPayload)
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = remote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-1" },
                isSigningKeyTrustConfigured = { registry.isConfigured },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)

            currentPayload = badSigPayload
            val badSigResult = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue(badSigResult is H2LicenseProvisioningResult.Rejected)
            assertTrue((badSigResult as H2LicenseProvisioningResult.Rejected).failure is H2VerificationFailure.InvalidSignature)

            currentPayload = unknownKeyPayload
            val unknownKeyResult = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue(unknownKeyResult is H2LicenseProvisioningResult.Rejected)
            assertTrue((unknownKeyResult as H2LicenseProvisioningResult.Rejected).failure is H2VerificationFailure.UnknownSigningKey)

            // Valid v1 row remains untouched and orders still succeed
            val row = db.licenseCacheDao().getAllByBusinessSync(bizId).single()
            assertEquals(1L, row.licenseVersion)
            assertEquals(H2LocalLicenseStatusCategory.VALID, provisioning.inspectLocalLicenseStatus(bizId).statusCategory)
            val orderRes = createOrderRepo(db, h2Service, coordinator) { clockMillis.get() }.createOrder(defaultOrderRequest("idem-preserved-1"))
            assertTrue(orderRes is OrderCreationResult.Created)
        } finally {
            db.close()
        }
    }

    @Test
    fun `expired offline window, expired valid_until, and revoked or suspended licenses block order creation`() = runBlocking {
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "prod-k-status"
            val registry = AppPinnedPublicKeyRegistry.fromConfiguration(
                "$keyId=${Base64.getEncoder().encodeToString(keyPair.public.encoded)}"
            )
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val h2Service = buildVerificationService(db, registry, coordinator) { clockMillis.get() }

            fun signedPayload(version: Long, status: String, validUntil: Long, lastValidatedAt: Long): H2LicenseSignedPayload {
                val claims = H2TestSigningFixture.buildClaimsJson(
                    businessId = bizId,
                    centralLicenseId = "cl-status-1",
                    licenseStatus = status,
                    packageCode = "PKG_MAIN",
                    licenseVersion = version,
                    issuedAt = baseUtcMillis - 60_000L,
                    validUntil = validUntil,
                    lastValidatedAt = lastValidatedAt,
                    snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
                )
                return H2LicenseSignedPayload(
                    rawClaimsJson = claims,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claims),
                    signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    signingKeyId = keyId,
                    centralLicenseId = "cl-status-1"
                )
            }

            var currentPayload = signedPayload(
                version = 1L,
                status = "ACTIVE",
                validUntil = baseUtcMillis + 45L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis
            )
            val remote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult = H2LicenseRemoteFetchResult.Available(currentPayload)
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = remote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-1" },
                isSigningKeyTrustConfigured = { registry.isConfigured },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val orderRepo = createOrderRepo(db, h2Service, coordinator) { clockMillis.get() }

            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)

            // 1. Offline 30-day window expires -> EXPIRED
            clockMillis.set(baseUtcMillis + 31L * 24L * 3600_000L)
            assertEquals(H2LocalLicenseStatusCategory.EXPIRED, provisioning.inspectLocalLicenseStatus(bizId).statusCategory)
            val offlineExpiredOrder = orderRepo.createOrder(defaultOrderRequest("idem-off-exp"))
            assertTrue(offlineExpiredOrder is OrderCreationResult.EntitlementFailure)
            assertEquals(
                OrderEntitlementFailureReason.LICENSE_EXPIRED,
                (offlineExpiredOrder as OrderCreationResult.EntitlementFailure).reason
            )

            // 2. Refresh valid_until then advance past valid_until within 30d offline window -> EXPIRED
            val refreshTime = baseUtcMillis + 32L * 24L * 3600_000L
            clockMillis.set(refreshTime)
            currentPayload = signedPayload(
                version = 2L,
                status = "ACTIVE",
                validUntil = refreshTime + 2L * 24L * 3600_000L,
                lastValidatedAt = refreshTime
            )
            assertTrue(provisioning.syncLocalBusinessLicense(bizId) is H2LicenseProvisioningResult.Provisioned)
            clockMillis.set(refreshTime + 3L * 24L * 3600_000L)
            assertEquals(H2LocalLicenseStatusCategory.EXPIRED, provisioning.inspectLocalLicenseStatus(bizId).statusCategory)
            val validUntilExpiredOrder = orderRepo.createOrder(defaultOrderRequest("idem-vu-exp"))
            assertTrue(validUntilExpiredOrder is OrderCreationResult.EntitlementFailure)

            // 3. Signed SUSPENDED payload -> PersistedNonOrderActive & REVOKED_OR_SUSPENDED
            val suspendTime = refreshTime + 4L * 24L * 3600_000L
            clockMillis.set(suspendTime)
            currentPayload = signedPayload(
                version = 3L,
                status = "SUSPENDED",
                validUntil = suspendTime + 60L * 24L * 3600_000L,
                lastValidatedAt = suspendTime
            )
            val suspendedSync = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue(suspendedSync is H2LicenseProvisioningResult.PersistedNonOrderActive)
            assertEquals(
                H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED,
                provisioning.inspectLocalLicenseStatus(bizId).statusCategory
            )
            val suspendedOrder = orderRepo.createOrder(defaultOrderRequest("idem-susp"))
            assertTrue(suspendedOrder is OrderCreationResult.EntitlementFailure)

            // 4. Signed REVOKED payload -> PersistedNonOrderActive & REVOKED_OR_SUSPENDED
            val revokeTime = suspendTime + 1_000L
            clockMillis.set(revokeTime)
            currentPayload = signedPayload(
                version = 4L,
                status = "REVOKED",
                validUntil = revokeTime + 60L * 24L * 3600_000L,
                lastValidatedAt = revokeTime
            )
            val revokedSync = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue(revokedSync is H2LicenseProvisioningResult.PersistedNonOrderActive)
            assertEquals(
                H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED,
                provisioning.inspectLocalLicenseStatus(bizId).statusCategory
            )
            val revokedOrder = orderRepo.createOrder(defaultOrderRequest("idem-rev"))
            assertTrue(revokedOrder is OrderCreationResult.EntitlementFailure)
        } finally {
            db.close()
        }
    }

    @Test
    fun `database persistence rejection leaves zero corrupt license rows`() = runBlocking {
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val keyPair = H2TestSigningFixture.generateP256KeyPair()
            val keyId = "prod-k-rollback"
            val registry = AppPinnedPublicKeyRegistry.fromConfiguration(
                "$keyId=${Base64.getEncoder().encodeToString(keyPair.public.encoded)}"
            )
            val failingBoundary = object : H2LicensePersistenceBoundary {
                override fun persistVerifiedCache(
                    verifiedWrite: VerifiedLicenseWrite,
                    nowUtcMillis: Long
                ): H2VerificationResult<LicenseCacheEntity> = H2VerificationResult.Rejected(
                    H2VerificationFailure.PersistenceRejected("Simulated SQLite write failure")
                )

                override fun readLatestForVerification(
                    businessId: String,
                    centralLicenseId: String?
                ): H2VerificationResult<LicenseCacheEntity> = H2VerificationResult.Rejected(
                    H2VerificationFailure.LicenseCacheMissing("missing")
                )

                override fun readLatestForVerification(
                    businessId: String,
                    centralLicenseId: String?,
                    operationAccess: DatabaseOperationAccess
                ): H2VerificationResult<LicenseCacheEntity> = H2VerificationResult.Rejected(
                    H2VerificationFailure.LicenseCacheMissing("missing")
                )
            }
            val h2Service = DefaultH2LicenseVerificationService(
                strictClaimsParser = parser,
                jcsCanonicalizer = jcs,
                signatureVerifier = EcdsaP256Sha256SignatureVerifier(registry),
                claimsValidator = DefaultH2ClaimsValidator(parser),
                offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
                persistenceBoundary = failingBoundary,
                clock = H2Clock { clockMillis.get() }
            )
            val claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-rb-1",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val payload = H2LicenseSignedPayload(
                rawClaimsJson = claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyId,
                centralLicenseId = "cl-rb-1"
            )
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = singlePayloadRemoteSource(payload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-rb" },
                isSigningKeyTrustConfigured = { registry.isConfigured },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO
            )

            val result = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue(result is H2LicenseProvisioningResult.Rejected)
            assertTrue((result as H2LicenseProvisioningResult.Rejected).failure is H2VerificationFailure.PersistenceRejected)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertEquals(
                H2LocalLicenseStatusCategory.NOT_AVAILABLE,
                provisioning.inspectLocalLicenseStatus(bizId).statusCategory
            )
        } finally {
            db.close()
        }
    }

    private fun singlePayloadRemoteSource(payload: H2LicenseSignedPayload): H2LicenseRemoteSource =
        object : H2LicenseRemoteSource {
            override val isEndpointConfigured: Boolean = true
            override suspend fun fetchSignedBusinessLicense(
                request: H2LicenseProvisioningRequest
            ): H2LicenseRemoteFetchResult = H2LicenseRemoteFetchResult.Available(payload)
        }

    private fun buildVerificationService(
        db: AppDatabase,
        registry: H2PinnedPublicKeyRegistry,
        coordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        clockMillis: () -> Long
    ): H2LicenseVerificationService = DefaultH2LicenseVerificationService(
        strictClaimsParser = parser,
        jcsCanonicalizer = jcs,
        signatureVerifier = EcdsaP256Sha256SignatureVerifier(registry),
        claimsValidator = DefaultH2ClaimsValidator(parser),
        offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
        persistenceBoundary = RoomH2LicensePersistenceBoundary(
            database = db,
            jcsCanonicalizer = jcs,
            databaseOperationCoordinator = coordinator
        ),
        clock = H2Clock { clockMillis() }
    )

    private fun authenticatedSessionStore(): ProcessAuthSessionStore =
        ProcessAuthSessionStore().apply {
            markAuthenticated(
                businessId = bizId,
                userId = ownerId,
                role = UserRole.OWNER,
                userSessionId = sessionId,
                deviceId = deviceId
            )
        }

    private fun createOrderRepo(
        db: AppDatabase,
        h2Service: H2LicenseVerificationService,
        coordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        clockMillis: () -> Long
    ): OrderCreationRepositoryImpl {
        val partnerAuth = PartnerTestSigningFixture.createAuthenticator(emptyMap(), jcs)
        val partnerProfileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = partnerAuth,
            clock = PartnerClock { clockMillis() }
        )
        val partnerRuleRepo = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { clockMillis() }
        )
        val grantVerifier = E13TestSigningFixture.createGrantVerifier(emptyMap(), jcs)
        val partnerLotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = grantVerifier,
            clock = PartnerClock { clockMillis() }
        )
        val partnerLedgerRepo = RoomPartnerCreditLedgerRepository(
            database = db,
            grantVerifier = grantVerifier
        )

        return OrderCreationRepositoryImpl(
            database = db,
            sessionStore = authenticatedSessionStore(),
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            h2LicenseVerificationService = h2Service,
            perfumePartnerProfileRepository = partnerProfileRepo,
            partnerProgramRuleRepository = partnerRuleRepo,
            partnerCreditLotRepository = partnerLotRepo,
            partnerCreditLedgerRepository = partnerLedgerRepo,
            databaseOperationCoordinator = coordinator,
            calculator = OrderCreationCalculator(jcsCanonicalizer = jcs),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = clockMillis
        )
    }

    private fun defaultOrderRequest(idempotencyKey: String = "idem-1") = OrderCreateRequest(
        businessId = bizId,
        customerId = customerId,
        idempotencyKey = idempotencyKey,
        items = listOf(
            OrderCreateItemInput(
                serviceId = serviceId,
                weightInput = OrderItemWeightInput.Grams(2_000L)
            )
        )
    )

    private suspend fun seedBaseBusinessAndCatalog(db: AppDatabase) {
        db.businessDao().insert(
            BusinessEntity(
                id = bizId,
                businessName = "Zamira Wash Test",
                ownerName = "Owner",
                ownerPhone = "0811111111",
                businessAddress = "Jl. Test",
                businessStatus = "ACTIVE",
                registrationStatus = "LOCAL_ONLY",
                createdAt = baseUtcMillis,
                updatedAt = baseUtcMillis
            )
        )
        val pin = pinHasher.hashPin("123456")
        db.userDao().insertSync(
            UserEntity(
                id = ownerId,
                businessId = bizId,
                displayName = "Owner",
                phone = "0811111111",
                pinHash = pin.pinHash,
                pinSalt = pin.pinSalt,
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = baseUtcMillis
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = bizId,
                deviceName = "POS Utama",
                deviceType = "PHONE",
                appInstallationId = "inst-device-1",
                isPrimary = 1,
                status = "ACTIVE",
                registeredAt = baseUtcMillis
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = sessionId,
                businessId = bizId,
                userId = ownerId,
                deviceId = deviceId,
                startedAt = baseUtcMillis,
                lastActivityAt = baseUtcMillis,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        db.customerDao().insertSync(
            CustomerEntity(
                id = customerId,
                businessId = bizId,
                customerNumber = "PEL-00001",
                name = "Budi",
                normalizedName = "budi",
                phone = "0812345678",
                normalizedPhone = "0812345678",
                status = CustomerStatus.ACTIVE.name,
                createdAt = baseUtcMillis,
                updatedAt = baseUtcMillis
            )
        )
        db.serviceCategoryDao().insertSync(
            ServiceCategoryEntity(
                id = categoryId,
                businessId = bizId,
                name = "Kiloan",
                code = "KILOAN",
                status = CatalogStatus.ACTIVE.name,
                createdAt = baseUtcMillis,
                updatedAt = baseUtcMillis
            )
        )
        db.serviceDao().insertSync(
            ServiceEntity(
                id = serviceId,
                businessId = bizId,
                categoryId = categoryId,
                serviceCode = "CUCI_KG",
                name = "Cuci Lipat",
                unitCode = ServiceUnitCode.KG.name,
                pricingMode = ServicePricingMode.PER_WEIGHT.name,
                basePrice = 8_000L,
                estimatedDurationMinutes = 1440,
                status = CatalogStatus.ACTIVE.name,
                createdAt = baseUtcMillis,
                updatedAt = baseUtcMillis
            )
        )
        DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
            database = db,
            businessId = bizId,
            actorUserId = ownerId,
            nowUtcMillis = baseUtcMillis
        )
    }

    private fun openFileDb(dbName: String): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

    private fun deleteDbFiles(dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }
}

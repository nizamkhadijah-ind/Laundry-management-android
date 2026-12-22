package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMainThreadAccessException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationLeaseException
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2ClaimsValidator
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2OfflineValidityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseContract
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningResult
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseRemoteFetchResult
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseRemoteSource
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseSignedPayload
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.StrictJsonH2ClaimsParser
import com.nizamkhadijah.laundrymanagement.domain.license.UnprovisionedH2LicenseRemoteSource
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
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
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.data.local.dao.LicenseCacheDao
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.security.KeyPair
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class H2LicenseCoordinatorTest {

    private lateinit var context: Context
    private val jcs = Rfc8785JcsCanonicalizer()
    private val parser = StrictJsonH2ClaimsParser(jcs)
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private lateinit var keyPair: KeyPair
    private val keyId = "h2-coord-key"
    private val baseUtcMillis = 1_750_000_000_000L
    private val bizId = "biz-h2-coord"
    private val ownerId = "usr-h2-owner"
    private val deviceId = "dev-h2-1"
    private val sessionId = "sess-h2-1"
    private val customerId = "cust-h2-1"
    private val serviceId = "svc-h2-1"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keyPair = H2TestSigningFixture.generateP256KeyPair()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
    }

    @Test
    fun `M6_01B_24_constructors_require_explicit_coordinator_and_appContainer_injects_singleton`() {
        val boundaryCtors = RoomH2LicensePersistenceBoundary::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue(boundaryCtors.isNotEmpty())
        assertTrue(boundaryCtors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) })
        assertTrue(
            "RoomH2LicensePersistenceBoundary must not have a synthetic \$default constructor",
            RoomH2LicensePersistenceBoundary::class.java.declaredConstructors.none { it.isSynthetic }
        )

        val provisioningCtors = RoomH2LicenseProvisioningService::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue(provisioningCtors.isNotEmpty())
        assertTrue(provisioningCtors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) })

        val db = createInMemoryDb()
        try {
            val syntheticBridges = RoomH2LicenseProvisioningService::class.java.declaredConstructors
                .filter { it.isSynthetic }
            assertTrue("Expected synthetic bridge for defaulted ioDispatcher", syntheticBridges.isNotEmpty())
            val h2 = createVerificationService(db, DatabaseOperationCoordinator(isMainThread = { false }))
            for (bridge in syntheticBridges) {
                val params = bridge.parameterTypes
                val coordIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
                assertTrue(coordIndex >= 0)
                val args = arrayOfNulls<Any>(params.size)
                args[0] = db
                args[1] = h2
                args[2] = UnprovisionedH2LicenseRemoteSource()
                args[3] = InMemoryInstallationIdentityStore { "inst-reflect" }
                args[4] = { false }
                // Omit databaseOperationCoordinator (null) and only default ioDispatcher
                val ioIndex = coordIndex + 1
                args[params.size - 2] = 1 shl ioIndex
                try {
                    bridge.newInstance(*args)
                    fail("Expected NullPointerException when databaseOperationCoordinator is omitted")
                } catch (e: InvocationTargetException) {
                    assertTrue(
                        "Expected NullPointerException, got ${e.targetException}",
                        e.targetException is NullPointerException
                    )
                }
            }
        } finally {
            db.close()
        }

        // Verify AppContainer wires the exact same singleton coordinator reference
        val app = context as ZamiraWashApplication
        val container = app.appContainer
        val singleton = container.databaseOperationCoordinator

        val verificationService = container.h2LicenseVerificationService as DefaultH2LicenseVerificationService
        val boundaryField = DefaultH2LicenseVerificationService::class.java.getDeclaredField("persistenceBoundary")
            .apply { isAccessible = true }
        val boundary = boundaryField.get(verificationService) as RoomH2LicensePersistenceBoundary
        val boundaryCoordField = RoomH2LicensePersistenceBoundary::class.java.getDeclaredField("databaseOperationCoordinator")
            .apply { isAccessible = true }
        assertTrue(
            "AppContainer must inject singleton coordinator into RoomH2LicensePersistenceBoundary",
            boundaryCoordField.get(boundary) === singleton
        )

        val provisioningService = container.h2LicenseProvisioningService as RoomH2LicenseProvisioningService
        val provCoordField = RoomH2LicenseProvisioningService::class.java.getDeclaredField("databaseOperationCoordinator")
            .apply { isAccessible = true }
        assertTrue(
            "AppContainer must inject singleton coordinator into RoomH2LicenseProvisioningService",
            provCoordField.get(provisioningService) === singleton
        )
    }

    @Test
    fun `M6_01B_24_all_sql_runs_under_db_lease_and_network_crypto_run_outside_lease`() = runBlocking {
        val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
        val captureSql = AtomicBoolean(false)
        lateinit var coordinator: DatabaseOperationCoordinator
        coordinator = DatabaseOperationCoordinator(isMainThread = { false })

        val db = createInMemoryDb { sql ->
            if (captureSql.get() && !sql.startsWith("PRAGMA", ignoreCase = true)) {
                observedActiveCounts.add(sql to coordinator.activeOperationCount)
            }
        }
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val eventCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val spyJcs = object : H2JcsCanonicalizer {
                override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> {
                    if (captureSql.get()) {
                        eventCounts.add("jcs.canonicalize" to coordinator.activeOperationCount)
                        assertFalse("jcs.canonicalize must not run inside Room tx", db.inTransaction())
                    }
                    return jcs.canonicalize(rawJson)
                }

                override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
                    if (captureSql.get()) {
                        eventCounts.add("jcs.canonicalizeToString" to coordinator.activeOperationCount)
                        assertFalse("jcs.canonicalizeToString must not run inside Room tx", db.inTransaction())
                    }
                    return jcs.canonicalizeToString(rawJson)
                }
            }
            val spyVerifier = object : H2SignatureVerifier {
                private val real = EcdsaP256Sha256SignatureVerifier(createRegistry())
                override fun verifyDetachedSignature(
                    canonicalClaimsBytes: ByteArray,
                    signaturePayloadBase64Der: String,
                    signatureAlgorithm: String,
                    signingKeyId: String
                ): H2VerificationResult<Unit> {
                    if (captureSql.get()) {
                        eventCounts.add("crypto.verifySignature" to coordinator.activeOperationCount)
                    }
                    return real.verifyDetachedSignature(
                        canonicalClaimsBytes,
                        signaturePayloadBase64Der,
                        signatureAlgorithm,
                        signingKeyId
                    )
                }
            }
            val spyParser = StrictJsonH2ClaimsParser(spyJcs)
            val h2Service = DefaultH2LicenseVerificationService(
                strictClaimsParser = spyParser,
                jcsCanonicalizer = spyJcs,
                signatureVerifier = spyVerifier,
                claimsValidator = DefaultH2ClaimsValidator(spyParser),
                offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
                persistenceBoundary = RoomH2LicensePersistenceBoundary(
                    database = db,
                    jcsCanonicalizer = spyJcs,
                    databaseOperationCoordinator = coordinator
                ),
                clock = H2Clock { clockMillis.get() }
            )

            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)
            val remote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult {
                    eventCounts.add("remote.fetch" to coordinator.activeOperationCount)
                    // Proves remote fetch does NOT hold a DB lease: maintenance can acquire & exit cleanly!
                    coordinator.withMaintenance(timeoutMillis = 2_000L) {
                        assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                    }
                    return H2LicenseRemoteFetchResult.Available(payload)
                }
            }
            val identityStore = object : InstallationIdentityStore {
                override suspend fun getOrCreateInstallationId(): String {
                    eventCounts.add("datastore.installationId" to coordinator.activeOperationCount)
                    return "inst-coord-1"
                }
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2Service,
                remoteSource = remote,
                installationIdentityStore = identityStore,
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            captureSql.set(true)
            val syncRes = provisioning.syncLocalBusinessLicense(bizId)
            val statusRes = provisioning.inspectLocalLicenseStatus(bizId)
            captureSql.set(false)

            assertTrue("Expected Provisioned, got $syncRes", syncRes is H2LicenseProvisioningResult.Provisioned)
            assertEquals(H2LocalLicenseStatusCategory.VALID, statusRes.statusCategory)
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

            assertTrue("Expected SQL statements to be captured", observedActiveCounts.isNotEmpty())
            assertTrue(
                "All H2 SQL must execute under exactly 1 DB lease, got $observedActiveCounts",
                observedActiveCounts.all { it.second == 1 }
            )
            assertTrue("Expected non-DB events to be captured", eventCounts.isNotEmpty())
            assertTrue(
                "DataStore, remote fetch, JCS canonicalize, and signature verify must run with 0 active DB leases, got $eventCounts",
                eventCounts.all { it.second == 0 }
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_rejects_during_maintenance_active_and_draining_without_running_sql`() = runBlocking {
        val sqlCount = AtomicInteger(0)
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb { sql ->
            if (!sql.startsWith("PRAGMA", ignoreCase = true)) {
                sqlCount.incrementAndGet()
            }
        }
        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)
            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)
            val writeReq = H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = payload.centralLicenseId,
                rawClaimsJson = payload.rawClaimsJson,
                signaturePayload = payload.signaturePayload,
                signatureAlgorithm = payload.signatureAlgorithm,
                signingKeyId = payload.signingKeyId
            )
            assertTrue(h2.verifyAndPersist(writeReq) is H2VerificationResult.Verified)

            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = singleRemote(payload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-1" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            // 1. Reject during MAINTENANCE_ACTIVE
            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                }
            }
            maintEntered.await()
            val sqlBeforeActive = sqlCount.get()

            assertThrowsMaintenance { withContext(Dispatchers.IO) { h2.verifyAndPersist(writeReq) } }
            assertThrowsMaintenance { withContext(Dispatchers.IO) { h2.getVerifiedEntitlement(bizId) } }
            assertThrowsMaintenance { provisioning.syncLocalBusinessLicense(bizId) }
            assertThrowsMaintenance { provisioning.inspectLocalLicenseStatus(bizId) }
            assertEquals("No SQL may execute during MAINTENANCE_ACTIVE", sqlBeforeActive, sqlCount.get())

            releaseMaint.complete(Unit)
            maintJob.join()

            // 2. Reject during DRAINING
            val activeEntered = CompletableDeferred<Unit>()
            val releaseActive = CompletableDeferred<Unit>()
            val activeJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withDatabaseOperation {
                    activeEntered.complete(Unit)
                    releaseActive.await()
                }
            }
            activeEntered.await()

            val drainingJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {}
            }
            waitForPhase(coordinator, DatabaseMaintenancePhase.DRAINING)
            val sqlBeforeDrain = sqlCount.get()

            assertThrowsMaintenance { withContext(Dispatchers.IO) { h2.verifyAndPersist(writeReq) } }
            assertThrowsMaintenance { withContext(Dispatchers.IO) { h2.getVerifiedEntitlement(bizId) } }
            assertThrowsMaintenance { provisioning.syncLocalBusinessLicense(bizId) }
            assertThrowsMaintenance { provisioning.inspectLocalLicenseStatus(bizId) }
            assertEquals("No SQL may execute during DRAINING", sqlBeforeDrain, sqlCount.get())

            releaseActive.complete(Unit)
            activeJob.join()
            drainingJob.join()
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_maintenance_waits_for_active_h2_db_operation`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val enteredRead = CountDownLatch(1)
        val allowReadExit = CountDownLatch(1)
        val maintenanceEntered = AtomicBoolean(false)

        val db = createInMemoryDb { sql ->
            if (sql.contains("FROM license_cache", ignoreCase = true) && enteredRead.count > 0L) {
                enteredRead.countDown()
                allowReadExit.await(5, TimeUnit.SECONDS)
            }
        }
        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)

            val readDeferred = async(Dispatchers.IO) {
                h2.getVerifiedEntitlement(bizId)
            }
            assertTrue("Expected H2 DAO read to enter", enteredRead.await(5, TimeUnit.SECONDS))
            assertEquals(1, coordinator.activeOperationCount)

            val maintJob = launch(Dispatchers.IO) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    maintenanceEntered.set(true)
                }
            }
            waitForPhase(coordinator, DatabaseMaintenancePhase.DRAINING)
            assertFalse("Maintenance must wait for active H2 read lease", maintenanceEntered.get())

            allowReadExit.countDown()
            readDeferred.await()
            maintJob.join()
            assertTrue("Maintenance must proceed once H2 read exits", maintenanceEntered.get())
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            allowReadExit.countDown()
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_sync_revalidates_business_state_before_commit_and_rejects_changes`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb()
        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)
            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)

            // 1. Business suspended during remote fetch -> rejected without writing license_cache
            val suspendRemote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult {
                    assertEquals(0, coordinator.activeOperationCount)
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE businesses SET business_status = 'SUSPENDED' WHERE id = '$bizId'"
                    )
                    return H2LicenseRemoteFetchResult.Available(payload)
                }
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = suspendRemote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-reval" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            val res = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue("Expected BusinessNotEligible after suspension during fetch, got $res", res is H2LicenseProvisioningResult.BusinessNotEligible)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertEquals(0, coordinator.activeOperationCount)

            // 2. Restore ACTIVE, then test central_business_id drift during remote fetch
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = 'ACTIVE', central_business_id = 'central-orig' WHERE id = '$bizId'"
            )
            val driftRemote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult {
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE businesses SET central_business_id = 'central-drifted' WHERE id = '$bizId'"
                    )
                    return H2LicenseRemoteFetchResult.Available(payload)
                }
            }
            val provisioningDrift = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = driftRemote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-reval-2" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val driftRes = provisioningDrift.syncLocalBusinessLicense(bizId)
            assertTrue("Expected BusinessNotEligible after central_business_id drift, got $driftRes", driftRes is H2LicenseProvisioningResult.BusinessNotEligible)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_sqlite_trigger_rollback_cancellation_closed_db_and_main_thread_guard_release_lease`() = runBlocking {
        // 1. Trigger rollback on insert leaves zero partial license state and releases lease
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb()
        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)
            db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER fail_h2_insert
                BEFORE INSERT ON license_cache
                BEGIN
                    SELECT RAISE(ABORT, 'simulated H2 insert failure');
                END
                """.trimIndent()
            )
            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)
            val writeRes = withContext(Dispatchers.IO) {
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = payload.centralLicenseId,
                        rawClaimsJson = payload.rawClaimsJson,
                        signaturePayload = payload.signaturePayload,
                        signatureAlgorithm = payload.signatureAlgorithm,
                        signingKeyId = payload.signingKeyId
                    )
                )
            }
            assertTrue(writeRes is H2VerificationResult.Rejected)
            assertTrue((writeRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.PersistenceRejected)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

            // 2. Cancellation during remote fetch propagates CancellationException and leaves lease released
            val remoteStarted = CompletableDeferred<Unit>()
            val neverEndingRemote = object : H2LicenseRemoteSource {
                override val isEndpointConfigured: Boolean = true
                override suspend fun fetchSignedBusinessLicense(
                    request: H2LicenseProvisioningRequest
                ): H2LicenseRemoteFetchResult {
                    remoteStarted.complete(Unit)
                    CompletableDeferred<Unit>().await()
                    return H2LicenseRemoteFetchResult.NotProvisioned("unreachable")
                }
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = neverEndingRemote,
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-cancel" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val job = launch {
                provisioning.syncLocalBusinessLicense(bizId)
            }
            remoteStarted.await()
            assertEquals("No DB lease held while awaiting remote fetch", 0, coordinator.activeOperationCount)
            job.cancel()
            job.join()
            assertTrue(job.isCancelled)
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

            // 3. Main-thread guard rejects standalone blocking boundary calls without acquiring a lease
            val mainThreadCoord = DatabaseOperationCoordinator(isMainThread = { true })
            val mainThreadBoundary = RoomH2LicensePersistenceBoundary(db, jcs, mainThreadCoord)
            try {
                mainThreadBoundary.readLatestForVerification(bizId)
                fail("Expected DatabaseMainThreadAccessException on main thread")
            } catch (_: DatabaseMainThreadAccessException) {
                assertEquals(0, mainThreadCoord.activeOperationCount)
            }
        } finally {
            db.close()
        }

        // 4. Closed database releases lease reliably on exception
        val closedCoord = DatabaseOperationCoordinator(isMainThread = { false })
        val closedDb = createInMemoryDb()
        closedDb.close()
        val closedBoundary = RoomH2LicensePersistenceBoundary(closedDb, jcs, closedCoord)
        try {
            closedBoundary.readLatestForVerification(bizId)
            fail("Expected exception reading from closed database")
        } catch (e: Exception) {
            assertTrue(e is IllegalStateException || e is SQLiteException || e is CancellationException)
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, closedCoord.maintenanceState.value.phase)
        }
    }

    @Test
    fun `M6_01B_24_order_creation_inherits_db_lease_without_nested_lease_or_nested_tx_and_survives_draining`() = runBlocking {
        val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
        val beginExclusiveCount = AtomicInteger(0)
        val savepointCount = AtomicInteger(0)
        val captureSql = AtomicBoolean(false)
        val h2ReadHit = CountDownLatch(1)
        val allowH2ReadProceed = CountDownLatch(1)
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })

        val db = createInMemoryDb { sql ->
            if (captureSql.get() && !sql.startsWith("PRAGMA", ignoreCase = true)) {
                observedActiveCounts.add(sql to coordinator.activeOperationCount)
                if (sql.trim().startsWith("BEGIN EXCLUSIVE", ignoreCase = true)) {
                    beginExclusiveCount.incrementAndGet()
                }
                if (sql.contains("SAVEPOINT", ignoreCase = true)) {
                    savepointCount.incrementAndGet()
                }
            }
            if (sql.contains("FROM license_cache", ignoreCase = true) && h2ReadHit.count > 0L && captureSql.get()) {
                h2ReadHit.countDown()
                allowH2ReadProceed.await(5, TimeUnit.SECONDS)
            }
        }
        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)
            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)
            assertTrue(
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = payload.centralLicenseId,
                        rawClaimsJson = payload.rawClaimsJson,
                        signaturePayload = payload.signaturePayload,
                        signatureAlgorithm = payload.signatureAlgorithm,
                        signingKeyId = payload.signingKeyId
                    )
                ) is H2VerificationResult.Verified
            )

            val sessionStore = ProcessAuthSessionStore().apply {
                markAuthenticated(bizId, ownerId, UserRole.OWNER, sessionId, deviceId)
            }
            val orderRepo = createOrderRepo(db, h2, sessionStore, coordinator)

            // Trigger maintenance DRAINING while OrderCreationRepositoryImpl holds its lease BEFORE H2 lookup
            captureSql.set(true)
            val orderDeferred = async(Dispatchers.IO) {
                orderRepo.createOrder(defaultOrderRequest("idem-h2-inherit-1"))
            }
            assertTrue("Expected H2 lookup inside createOrder tx", h2ReadHit.await(5, TimeUnit.SECONDS))

            val maintEntered = AtomicBoolean(false)
            val maintJob = launch(Dispatchers.IO) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    maintEntered.set(true)
                }
            }
            waitForPhase(coordinator, DatabaseMaintenancePhase.DRAINING)
            assertFalse("Maintenance must wait while inherited H2 read executes", maintEntered.get())

            allowH2ReadProceed.countDown()
            val orderRes = orderDeferred.await()
            captureSql.set(false)
            maintJob.join()

            assertTrue("Expected Created even when DRAINING started mid-tx, got $orderRes", orderRes is OrderCreationResult.Created)
            assertTrue("Maintenance must run after createOrder finishes", maintEntered.get())
            assertEquals("Expected single BEGIN EXCLUSIVE transaction", 1, beginExclusiveCount.get())
            assertEquals("Expected zero nested SAVEPOINT transactions", 0, savepointCount.get())
            assertTrue(
                "All SQL must run under exactly 1 lease (zero nested leases), got $observedActiveCounts",
                observedActiveCounts.isNotEmpty() && observedActiveCounts.all { it.second == 1 }
            )

            // Cross-coordinator operationAccess must be rejected cleanly
            val foreignCoord = DatabaseOperationCoordinator(isMainThread = { false })
            foreignCoord.withDatabaseOperationWithAccess { foreignAccess ->
                try {
                    withContext(Dispatchers.IO) {
                        h2.getVerifiedEntitlement(bizId, operationAccess = foreignAccess)
                    }
                    fail("Expected DatabaseOperationLeaseException for foreign coordinator handle")
                } catch (_: DatabaseOperationLeaseException) {
                    assertEquals(0, coordinator.activeOperationCount)
                }
            }
        } finally {
            allowH2ReadProceed.countDown()
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_existing_h2_invariants_preserved_under_coordinator`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb()
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val h2 = createVerificationService(db, coordinator) { clockMillis.get() }
            val rogueKey = H2TestSigningFixture.generateP256KeyPair()

            // Valid v1
            val v1 = createSignedPayload(version = 1L, atMillis = baseUtcMillis)
            assertTrue(
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = v1.centralLicenseId,
                        rawClaimsJson = v1.rawClaimsJson,
                        signaturePayload = v1.signaturePayload,
                        signatureAlgorithm = v1.signatureAlgorithm,
                        signingKeyId = v1.signingKeyId
                    )
                ) is H2VerificationResult.Verified
            )

            // Invalid signature rejected
            val badSigClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseVersion = 2L,
                issuedAt = baseUtcMillis,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val badSigRes = h2.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-coord-1",
                    rawClaimsJson = badSigClaims,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, rogueKey.private, badSigClaims),
                    signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    signingKeyId = keyId
                )
            )
            assertTrue((badSigRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.InvalidSignature)

            // Unknown key rejected
            val unknownKeyRes = h2.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = "cl-coord-1",
                    rawClaimsJson = badSigClaims,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, rogueKey.private, badSigClaims),
                    signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    signingKeyId = "unknown-key-x"
                )
            )
            assertTrue((unknownKeyRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownSigningKey)

            // Valid v2 persisted, then rollback to v1 rejected
            val v2 = createSignedPayload(version = 2L, atMillis = baseUtcMillis + 1_000L)
            clockMillis.set(baseUtcMillis + 1_000L)
            assertTrue(
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = v2.centralLicenseId,
                        rawClaimsJson = v2.rawClaimsJson,
                        signaturePayload = v2.signaturePayload,
                        signatureAlgorithm = v2.signatureAlgorithm,
                        signingKeyId = v2.signingKeyId
                    )
                ) is H2VerificationResult.Verified
            )
            val rollbackRes = h2.verifyAndPersist(
                H2LicenseWriteRequest(
                    businessId = bizId,
                    centralLicenseId = v1.centralLicenseId,
                    rawClaimsJson = v1.rawClaimsJson,
                    signaturePayload = v1.signaturePayload,
                    signatureAlgorithm = v1.signatureAlgorithm,
                    signingKeyId = v1.signingKeyId
                )
            )
            assertTrue((rollbackRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.VersionRollback)

            // Offline validity expires after 30 days
            clockMillis.set(baseUtcMillis + 32L * 24L * 3600_000L)
            val offlineExpired = h2.getVerifiedEntitlement(bizId)
            assertTrue(offlineExpired is H2VerificationResult.Rejected)
            assertTrue((offlineExpired as H2VerificationResult.Rejected).failure is H2VerificationFailure.OfflineValidationWindowExpired)

            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_fix_jcs_never_runs_under_db_lease_or_room_tx_even_on_non_canonical_same_version_refresh`() = runBlocking {
        // Prove structurally that LicenseCacheDao has no H2JcsCanonicalizer dependency/parameter.
        assertTrue(
            "LicenseCacheDao methods must not accept H2JcsCanonicalizer",
            LicenseCacheDao::class.java.declaredMethods.none { method ->
                method.parameterTypes.any { it == H2JcsCanonicalizer::class.java }
            }
        )

        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureSql = AtomicBoolean(false)
        val sqlActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
        val savepointCount = AtomicInteger(0)
        val jcsObservations = Collections.synchronizedList(mutableListOf<Triple<String, Int, Boolean>>())

        lateinit var db: AppDatabase
        db = createInMemoryDb { sql ->
            if (captureSql.get() && !sql.startsWith("PRAGMA", ignoreCase = true)) {
                sqlActiveCounts.add(sql to coordinator.activeOperationCount)
                if (sql.contains("SAVEPOINT", ignoreCase = true)) {
                    savepointCount.incrementAndGet()
                }
            }
        }
        try {
            seedBaseBusinessAndCatalog(db)
            val clockMillis = AtomicLong(baseUtcMillis)
            val spyJcs = object : H2JcsCanonicalizer {
                override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> {
                    if (captureSql.get()) {
                        jcsObservations.add(Triple("canonicalize", coordinator.activeOperationCount, db.inTransaction()))
                    }
                    return jcs.canonicalize(rawJson)
                }

                override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
                    if (captureSql.get()) {
                        jcsObservations.add(Triple("canonicalizeToString", coordinator.activeOperationCount, db.inTransaction()))
                    }
                    return jcs.canonicalizeToString(rawJson)
                }
            }
            val spyParser = StrictJsonH2ClaimsParser(spyJcs)
            val h2 = DefaultH2LicenseVerificationService(
                strictClaimsParser = spyParser,
                jcsCanonicalizer = spyJcs,
                signatureVerifier = EcdsaP256Sha256SignatureVerifier(createRegistry()),
                claimsValidator = DefaultH2ClaimsValidator(spyParser),
                offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
                persistenceBoundary = RoomH2LicensePersistenceBoundary(db, spyJcs, coordinator),
                clock = H2Clock { clockMillis.get() }
            )

            // Seed a legacy/non-canonical v1 row via raw SQL (different key ordering & whitespace)
            val v1Claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseStatus = "ACTIVE",
                packageCode = "PRO_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val v1Sig = H2TestSigningFixture.signRawJson(jcs, keyPair.private, v1Claims)
            val nonCanonicalSnapshot = """{ "schema_version" : 1 , "order_create" : { "mode" : "UNLIMITED" , "enabled" : true } }"""
            db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO license_cache (
                    id, business_id, central_license_id, license_status, package_code,
                    feature_entitlements_snapshot, license_version, issued_at, valid_until,
                    last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                    created_at, updated_at
                ) VALUES (?, ?, 'cl-coord-1', 'ACTIVE', 'PRO_UNLIMITED', ?, 1, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any>(
                    "lic-noncanonical-1",
                    bizId,
                    nonCanonicalSnapshot,
                    baseUtcMillis - 10_000L,
                    baseUtcMillis + 60L * 24L * 3600_000L,
                    baseUtcMillis,
                    v1Sig,
                    H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    keyId,
                    baseUtcMillis,
                    baseUtcMillis
                )
            )

            // 1. Same-version refresh against non-canonical existing snapshot must succeed AND run JCS outside lease/tx
            clockMillis.set(baseUtcMillis + 5_000L)
            val v1RefreshPayload = createSignedPayload(version = 1L, atMillis = baseUtcMillis + 5_000L).let {
                // Keep identical issuedAt so only last_validated_at advances
                val claims = H2TestSigningFixture.buildClaimsJson(
                    businessId = bizId,
                    centralLicenseId = "cl-coord-1",
                    licenseStatus = "ACTIVE",
                    packageCode = "PRO_UNLIMITED",
                    licenseVersion = 1L,
                    issuedAt = baseUtcMillis - 10_000L,
                    validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                    lastValidatedAt = baseUtcMillis + 5_000L,
                    snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
                )
                H2LicenseSignedPayload(
                    rawClaimsJson = claims,
                    signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claims),
                    signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    signingKeyId = keyId,
                    centralLicenseId = "cl-coord-1"
                )
            }
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = singleRemote(v1RefreshPayload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-jcs" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            captureSql.set(true)
            val refreshRes = provisioning.syncLocalBusinessLicense(bizId)
            captureSql.set(false)

            assertTrue("Expected Provisioned on non-canonical same-version refresh, got $refreshRes", refreshRes is H2LicenseProvisioningResult.Provisioned)
            assertEquals(baseUtcMillis + 5_000L, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-coord-1")!!.lastValidatedAt)
            assertTrue("Expected canonicalizeToString to run", jcsObservations.any { it.first == "canonicalizeToString" })
            assertTrue(
                "All JCS calls must execute with activeOperationCount=0 and inTransaction=false, got $jcsObservations",
                jcsObservations.all { it.second == 0 && !it.third }
            )
            assertTrue("All SQL must run under 1 DB lease", sqlActiveCounts.all { it.second == 1 })
            assertEquals("Zero nested SAVEPOINT transactions allowed", 0, savepointCount.get())

            // 2. Same-version payload mutation (UNLIMITED -> PARTNER_CREDIT) against non-canonical row rejected
            jcsObservations.clear()
            clockMillis.set(baseUtcMillis + 6_000L)
            val mutatedClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseStatus = "ACTIVE",
                packageCode = "PRO_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis + 6_000L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}"""
            )
            captureSql.set(true)
            val mutatedRes = withContext(Dispatchers.IO) {
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-coord-1",
                        rawClaimsJson = mutatedClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, mutatedClaims),
                        signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                        signingKeyId = keyId
                    )
                )
            }
            captureSql.set(false)
            assertTrue((mutatedRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.SameVersionPayloadMutation)
            assertTrue(jcsObservations.all { it.second == 0 && !it.third })

            // 3. Same-version validation timestamp rollback and clock rollback remain rejected
            val tsRollbackClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseStatus = "ACTIVE",
                packageCode = "PRO_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis + 4_000L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val tsRollbackRes = withContext(Dispatchers.IO) {
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-coord-1",
                        rawClaimsJson = tsRollbackClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, tsRollbackClaims),
                        signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                        signingKeyId = keyId
                    )
                )
            }
            assertTrue((tsRollbackRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.ValidationTimestampRollback)

            clockMillis.set(baseUtcMillis + 4_000L) // earlier than stored updated_at = baseUtcMillis + 5_000L
            val clockRollbackClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseStatus = "ACTIVE",
                packageCode = "PRO_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis + 5_500L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val clockRollbackRes = withContext(Dispatchers.IO) {
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-coord-1",
                        rawClaimsJson = clockRollbackClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, clockRollbackClaims),
                        signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                        signingKeyId = keyId
                    )
                )
            }
            assertTrue((clockRollbackRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.ClockRollbackDetected)
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_fix_concurrent_snapshot_change_during_jcs_retry_revalidates_safely`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb()
        try {
            seedBaseBusinessAndCatalog(db)
            val v1Claims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseStatus = "ACTIVE",
                packageCode = "PRO_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val v1Sig = H2TestSigningFixture.signRawJson(jcs, keyPair.private, v1Claims)
            val nonCanonical1 = """{ "schema_version": 1, "order_create": { "mode": "UNLIMITED", "enabled": true } }"""
            db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO license_cache (
                    id, business_id, central_license_id, license_status, package_code,
                    feature_entitlements_snapshot, license_version, issued_at, valid_until,
                    last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                    created_at, updated_at
                ) VALUES (?, ?, 'cl-coord-1', 'ACTIVE', 'PRO_UNLIMITED', ?, 1, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any>(
                    "lic-retry-1",
                    bizId,
                    nonCanonical1,
                    baseUtcMillis - 10_000L,
                    baseUtcMillis + 60L * 24L * 3600_000L,
                    baseUtcMillis,
                    v1Sig,
                    H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                    keyId,
                    baseUtcMillis,
                    baseUtcMillis
                )
            )

            // When boundary drops out of transaction to canonicalize nonCanonical1, concurrently upgrade
            // the row to v2 in DB; on Attempt 2, boundary must re-read v2 and reject v1 with VersionRollback.
            val injectedUpgrade = AtomicBoolean(false)
            val interceptingJcs = object : H2JcsCanonicalizer {
                override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> =
                    jcs.canonicalize(rawJson)

                override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
                    if (rawJson == nonCanonical1 && injectedUpgrade.compareAndSet(false, true)) {
                        assertEquals(0, coordinator.activeOperationCount)
                        assertFalse(db.inTransaction())
                        db.openHelper.writableDatabase.execSQL(
                            "UPDATE license_cache SET license_version = 2 WHERE business_id = ? AND central_license_id = 'cl-coord-1'",
                            arrayOf(bizId)
                        )
                    }
                    return jcs.canonicalizeToString(rawJson)
                }
            }

            val h2 = DefaultH2LicenseVerificationService(
                strictClaimsParser = parser,
                jcsCanonicalizer = interceptingJcs,
                signatureVerifier = EcdsaP256Sha256SignatureVerifier(createRegistry()),
                claimsValidator = DefaultH2ClaimsValidator(parser),
                offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
                persistenceBoundary = RoomH2LicensePersistenceBoundary(db, interceptingJcs, coordinator),
                clock = H2Clock { baseUtcMillis + 5_000L }
            )

            val refreshClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-1",
                licenseStatus = "ACTIVE",
                packageCode = "PRO_UNLIMITED",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 60L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis + 5_000L,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val res = withContext(Dispatchers.IO) {
                h2.verifyAndPersist(
                    H2LicenseWriteRequest(
                        businessId = bizId,
                        centralLicenseId = "cl-coord-1",
                        rawClaimsJson = refreshClaims,
                        signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, refreshClaims),
                        signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                        signingKeyId = keyId
                    )
                )
            }
            assertTrue(injectedUpgrade.get())
            assertTrue((res as H2VerificationResult.Rejected).failure is H2VerificationFailure.VersionRollback)
            assertEquals(2L, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-coord-1")!!.licenseVersion)
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_fix_business_status_and_central_id_drift_during_crypto_before_persist_rejected`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb()
        try {
            seedBaseBusinessAndCatalog(db)
            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)

            // 1. Business suspended AFTER remote fetch returns, DURING signature verification (before persist tx)
            val mutateDuringCrypto = AtomicBoolean(false)
            val onVerifyHook = AtomicBoolean(false)
            val cryptoHookVerifier = object : H2SignatureVerifier {
                private val real = EcdsaP256Sha256SignatureVerifier(createRegistry())
                override fun verifyDetachedSignature(
                    canonicalClaimsBytes: ByteArray,
                    signaturePayloadBase64Der: String,
                    signatureAlgorithm: String,
                    signingKeyId: String
                ): H2VerificationResult<Unit> {
                    if (mutateDuringCrypto.compareAndSet(true, false)) {
                        assertEquals(0, coordinator.activeOperationCount)
                        db.openHelper.writableDatabase.execSQL(
                            "UPDATE businesses SET business_status = 'SUSPENDED' WHERE id = '$bizId'"
                        )
                    } else if (onVerifyHook.compareAndSet(true, false)) {
                        assertEquals(0, coordinator.activeOperationCount)
                        db.openHelper.writableDatabase.execSQL(
                            "UPDATE businesses SET central_business_id = 'central-drifted-after-fetch' WHERE id = '$bizId'"
                        )
                    }
                    return real.verifyDetachedSignature(
                        canonicalClaimsBytes,
                        signaturePayloadBase64Der,
                        signatureAlgorithm,
                        signingKeyId
                    )
                }
            }
            val h2 = DefaultH2LicenseVerificationService(
                strictClaimsParser = parser,
                jcsCanonicalizer = jcs,
                signatureVerifier = cryptoHookVerifier,
                claimsValidator = DefaultH2ClaimsValidator(parser),
                offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
                persistenceBoundary = RoomH2LicensePersistenceBoundary(db, jcs, coordinator),
                clock = H2Clock { baseUtcMillis }
            )
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = singleRemote(payload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-atomic-1" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            mutateDuringCrypto.set(true)
            val suspendRes = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue("Expected BusinessNotEligible when suspended during crypto, got $suspendRes", suspendRes is H2LicenseProvisioningResult.BusinessNotEligible)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertEquals(0, coordinator.activeOperationCount)

            // 2. Restore ACTIVE, then mutate central_business_id AFTER remote fetch, DURING crypto verification
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = 'ACTIVE', central_business_id = 'central-orig' WHERE id = '$bizId'"
            )
            onVerifyHook.set(true)
            val driftRes = provisioning.syncLocalBusinessLicense(bizId)
            assertTrue("Expected BusinessNotEligible when central_business_id drifted during crypto, got $driftRes", driftRes is H2LicenseProvisioningResult.BusinessNotEligible)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_24_fix_final_business_revalidation_and_license_persist_are_atomic_and_uninterruptible`() = runBlocking {
        val dbName = "h2_atomic_reval_${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(dbName)
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val capturePersistenceTx = AtomicBoolean(false)
        val persistCommitObserved = AtomicBoolean(false)
        val capturedSql = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
        val orderingEvents = Collections.synchronizedList(mutableListOf<String>())
        val businessSelectSeenInPersistTx = CountDownLatch(1)
        val concurrentUpdateFinished = CountDownLatch(1)
        val writerPool = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "concurrent-business-writer")
        }

        lateinit var db: AppDatabase
        db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
            .setQueryCallback(
                { sql, _ ->
                    val threadName = Thread.currentThread().name
                    val isWriterThread = threadName.startsWith("concurrent-business-writer")
                    if (capturePersistenceTx.get() &&
                        !persistCommitObserved.get() &&
                        !isWriterThread &&
                        !sql.startsWith("PRAGMA", ignoreCase = true) &&
                        !sql.contains("room_table_modification_log", ignoreCase = true)
                    ) {
                        capturedSql.add(sql to coordinator.activeOperationCount)
                        val trimmed = sql.trim().uppercase()
                        if (trimmed.startsWith("BEGIN EXCLUSIVE") || trimmed.startsWith("BEGIN IMMEDIATE")) {
                            orderingEvents.add("persist:BEGIN")
                        }
                        if (sql.contains("FROM businesses", ignoreCase = true)) {
                            orderingEvents.add("persist:SELECT_BUSINESS")
                            businessSelectSeenInPersistTx.countDown()
                        }
                        if (sql.contains("INSERT", ignoreCase = true) && sql.contains("license_cache", ignoreCase = true)) {
                            orderingEvents.add("persist:INSERT_LICENSE")
                        }
                        if (trimmed.startsWith("END TRANSACTION")) {
                            orderingEvents.add("persist:END_TX")
                            persistCommitObserved.set(true)
                        }
                    }
                },
                Executor { it.run() }
            )
            .build()

        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)
            val payload = createSignedPayload(version = 1L, atMillis = baseUtcMillis)
            val provisioning = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = object : H2LicenseRemoteSource {
                    override val isEndpointConfigured: Boolean = true
                    override suspend fun fetchSignedBusinessLicense(
                        request: H2LicenseProvisioningRequest
                    ): H2LicenseRemoteFetchResult {
                        // Start capturing right before the persistence transaction runs
                        capturePersistenceTx.set(true)
                        return H2LicenseRemoteFetchResult.Available(payload)
                    }
                },
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-atomic-lock" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            // As soon as the final business SELECT executes inside the persistence transaction,
            // attempt a concurrent business suspension on a separate thread/connection.
            // Because business SELECT and license_cache INSERT share the SAME Room write
            // transaction, the concurrent suspension cannot interleave between them.
            val concurrentSuspendFuture = writerPool.submit {
                assertTrue(businessSelectSeenInPersistTx.await(5, TimeUnit.SECONDS))
                orderingEvents.add("writer:BEFORE_UPDATE")
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE businesses SET business_status = 'SUSPENDED' WHERE id = ?",
                    arrayOf(bizId)
                )
                orderingEvents.add("writer:AFTER_UPDATE")
                concurrentUpdateFinished.countDown()
            }

            val syncRes = provisioning.syncLocalBusinessLicense(bizId)
            capturePersistenceTx.set(false)
            assertTrue(concurrentUpdateFinished.await(5, TimeUnit.SECONDS))
            concurrentSuspendFuture.get()

            assertTrue(
                "Final business check and license_cache insert must commit atomically before concurrent suspension acquires lock, got $syncRes",
                syncRes is H2LicenseProvisioningResult.Provisioned
            )

            val beginTxIndices = capturedSql.mapIndexedNotNull { index, entry ->
                val trimmed = entry.first.trim().uppercase()
                if (trimmed.startsWith("BEGIN EXCLUSIVE") || trimmed.startsWith("BEGIN IMMEDIATE")) index else null
            }
            val savepoints = capturedSql.filter { it.first.contains("SAVEPOINT", ignoreCase = true) }
            val businessSelectIndex = capturedSql.indexOfFirst { it.first.contains("FROM businesses", ignoreCase = true) }
            val licenseInsertIndex = capturedSql.indexOfFirst {
                it.first.contains("INSERT", ignoreCase = true) && it.first.contains("license_cache", ignoreCase = true)
            }
            val endTxIndices = capturedSql.mapIndexedNotNull { index, entry ->
                if (entry.first.trim().startsWith("END TRANSACTION", ignoreCase = true)) index else null
            }

            assertTrue(
                "Expected all persistence SQL to hold exactly 1 DB lease, got $capturedSql",
                capturedSql.isNotEmpty() && capturedSql.all { it.second == 1 }
            )
            assertEquals("Expected single persistence BEGIN transaction in $capturedSql", 1, beginTxIndices.size)
            assertEquals("Expected zero nested SAVEPOINT transactions in $capturedSql", 0, savepoints.size)
            assertTrue("Expected business SELECT inside persistence tx in $capturedSql", businessSelectIndex >= 0)
            assertTrue("Expected license_cache INSERT inside persistence tx in $capturedSql", licenseInsertIndex > businessSelectIndex)
            assertTrue(
                "Business SELECT and license_cache INSERT must share the same tx with no END TRANSACTION between them: $capturedSql",
                endTxIndices.none { it in (businessSelectIndex + 1) until licenseInsertIndex }
            )

            val insertEventIdx = orderingEvents.indexOf("persist:INSERT_LICENSE")
            val endTxEventIdx = orderingEvents.indexOf("persist:END_TX")
            val writerAfterIdx = orderingEvents.indexOf("writer:AFTER_UPDATE")
            assertTrue(
                "Concurrent business update must not complete before persistence END_TX commits license_cache: $orderingEvents",
                insertEventIdx >= 0 && endTxEventIdx > insertEventIdx && writerAfterIdx > endTxEventIdx
            )

            assertEquals(1, db.licenseCacheDao().countAll())
            assertEquals(0, coordinator.activeOperationCount)

            // Subsequent sync attempt now observes SUSPENDED atomically and rejects v2 without writing
            val v2Payload = createSignedPayload(version = 2L, atMillis = baseUtcMillis + 1_000L)
            val provisioningV2 = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = singleRemote(v2Payload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-atomic-lock" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val v2Res = provisioningV2.syncLocalBusinessLicense(bizId)
            assertTrue(v2Res is H2LicenseProvisioningResult.BusinessNotEligible)
            assertEquals(1L, db.licenseCacheDao().getByCentralLicenseIdSync(bizId, "cl-coord-1")!!.licenseVersion)
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            writerPool.shutdownNow()
            db.close()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `M6_01B_24_fix_invalid_license_never_creates_active_entitlement_and_releases_lease_on_failures`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val db = createInMemoryDb()
        try {
            seedBaseBusinessAndCatalog(db)
            val h2 = createVerificationService(db, coordinator)
            val rogueKey = H2TestSigningFixture.generateP256KeyPair()

            val invalidClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-invalid",
                licenseStatus = "ACTIVE",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
            )
            val badSigPayload = H2LicenseSignedPayload(
                rawClaimsJson = invalidClaims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, rogueKey.private, invalidClaims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyId,
                centralLicenseId = "cl-coord-invalid"
            )
            val disabledOrderClaims = H2TestSigningFixture.buildClaimsJson(
                businessId = bizId,
                centralLicenseId = "cl-coord-disabled",
                licenseStatus = "ACTIVE",
                licenseVersion = 1L,
                issuedAt = baseUtcMillis - 10_000L,
                validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                lastValidatedAt = baseUtcMillis,
                snapshotJson = """{"schema_version":1,"order_create":{"enabled":false,"mode":"UNLIMITED"}}"""
            )
            val disabledPayload = H2LicenseSignedPayload(
                rawClaimsJson = disabledOrderClaims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, disabledOrderClaims),
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyId,
                centralLicenseId = "cl-coord-disabled"
            )

            // 1. Bad signature rejected before write; zero rows and zero active entitlement
            val badSync = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = singleRemote(badSigPayload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-inv" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            ).syncLocalBusinessLicense(bizId)
            assertTrue(badSync is H2LicenseProvisioningResult.Rejected)
            assertEquals(0, db.licenseCacheDao().countAll())
            assertTrue(h2.getVerifiedEntitlement(bizId) is H2VerificationResult.Rejected)
            assertEquals(0, coordinator.activeOperationCount)

            // 2. Disabled order_create persists non-active or rejects without ever producing Provisioned / active entitlement
            val disabledSync = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = h2,
                remoteSource = singleRemote(disabledPayload),
                installationIdentityStore = InMemoryInstallationIdentityStore { "inst-inv-2" },
                isSigningKeyTrustConfigured = { true },
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            ).syncLocalBusinessLicense(bizId)
            assertFalse("Disabled order_create must never produce Provisioned", disabledSync is H2LicenseProvisioningResult.Provisioned)
            assertTrue(h2.getVerifiedEntitlement(bizId, "cl-coord-disabled") is H2VerificationResult.Rejected)
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    private suspend fun assertThrowsMaintenance(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // expected
        }
    }

    private suspend fun waitForPhase(
        coordinator: DatabaseOperationCoordinator,
        expected: DatabaseMaintenancePhase
    ) {
        withTimeout(5_000L) {
            while (coordinator.maintenanceState.value.phase != expected) {
                kotlinx.coroutines.delay(5L)
            }
        }
    }

    private fun createRegistry(): H2PinnedPublicKeyRegistry =
        AppPinnedPublicKeyRegistry(
            listOf(P256PublicKeyValidator.validatePublicKey(keyId, keyPair.public))
        )

    private fun createVerificationService(
        db: AppDatabase,
        coordinator: DatabaseOperationCoordinator,
        clockMillis: () -> Long = { baseUtcMillis }
    ): H2LicenseVerificationService = DefaultH2LicenseVerificationService(
        strictClaimsParser = parser,
        jcsCanonicalizer = jcs,
        signatureVerifier = EcdsaP256Sha256SignatureVerifier(createRegistry()),
        claimsValidator = DefaultH2ClaimsValidator(parser),
        offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
        persistenceBoundary = RoomH2LicensePersistenceBoundary(db, jcs, coordinator),
        clock = H2Clock { clockMillis() }
    )

    private fun createSignedPayload(version: Long, atMillis: Long): H2LicenseSignedPayload {
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = bizId,
            centralLicenseId = "cl-coord-1",
            licenseStatus = "ACTIVE",
            packageCode = "PRO_UNLIMITED",
            licenseVersion = version,
            issuedAt = atMillis - 10_000L,
            validUntil = atMillis + 60L * 24L * 3600_000L,
            lastValidatedAt = atMillis,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
        )
        return H2LicenseSignedPayload(
            rawClaimsJson = claims,
            signaturePayload = H2TestSigningFixture.signRawJson(jcs, keyPair.private, claims),
            signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
            signingKeyId = keyId,
            centralLicenseId = "cl-coord-1"
        )
    }

    private fun singleRemote(payload: H2LicenseSignedPayload): H2LicenseRemoteSource =
        object : H2LicenseRemoteSource {
            override val isEndpointConfigured: Boolean = true
            override suspend fun fetchSignedBusinessLicense(
                request: H2LicenseProvisioningRequest
            ): H2LicenseRemoteFetchResult = H2LicenseRemoteFetchResult.Available(payload)
        }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun createOrderRepo(
        db: AppDatabase,
        h2: H2LicenseVerificationService,
        sessionStore: ProcessAuthSessionStore,
        coordinator: DatabaseOperationCoordinator
    ): OrderCreationRepositoryImpl = OrderCreationRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
        h2LicenseVerificationService = h2,
        perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(emptyMap(), jcs),
            clock = PartnerClock { baseUtcMillis }
        ),
        partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { baseUtcMillis }
        ),
        partnerCreditLotRepository = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(emptyMap(), jcs),
            clock = PartnerClock { baseUtcMillis }
        ),
        partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
            database = db,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(emptyMap(), jcs)
        ),
        databaseOperationCoordinator = coordinator,
        calculator = OrderCreationCalculator(jcsCanonicalizer = jcs),
        ioDispatcher = Dispatchers.IO,
        utcTimeProvider = { baseUtcMillis }
    )

    private fun defaultOrderRequest(idempotencyKey: String) = OrderCreateRequest(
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
                centralBusinessId = "central-orig",
                businessName = "Zamira Wash Coord",
                ownerName = "Owner",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Uji",
                businessStatus = BusinessStatus.ACTIVE.name,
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
                phone = "081234567890",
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
                deviceName = "POS Test",
                deviceType = "PHONE",
                appInstallationId = "inst-h2",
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
                name = "Pelanggan H2",
                normalizedName = "pelanggan h2",
                phone = "081111222333",
                normalizedPhone = "081111222333",
                status = CustomerStatus.ACTIVE.name,
                createdAt = baseUtcMillis,
                updatedAt = baseUtcMillis
            )
        )
        db.serviceCategoryDao().insertSync(
            ServiceCategoryEntity(
                id = "cat-h2-1",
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
                categoryId = "cat-h2-1",
                serviceCode = "CUCI_KG",
                name = "Cuci Lipat",
                unitCode = ServiceUnitCode.KG.name,
                pricingMode = ServicePricingMode.PER_WEIGHT.name,
                basePrice = 8_000L,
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
}

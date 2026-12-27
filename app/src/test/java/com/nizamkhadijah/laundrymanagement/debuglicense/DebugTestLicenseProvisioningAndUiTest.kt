package com.nizamkhadijah.laundrymanagement.debuglicense

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.BuildConfig
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCRepositorySupport
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2ClaimsValidator
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2OfflineValidityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2ClaimsCanonicalEncoder
import com.nizamkhadijah.laundrymanagement.domain.license.H2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseContract
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.StrictJsonH2ClaimsParser
import com.nizamkhadijah.laundrymanagement.domain.license.SystemH2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.UnprovisionedH2LicenseRemoteSource
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderEntitlementFailureReason
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.DataStoreInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.LicenseStatusViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import java.io.File
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableEntryException
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class DebugTestLicenseProvisioningAndUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private val bizId = "biz-debug-lic-1"
    private val ownerId = "own-debug-lic-1"
    private val employeeId = "emp-debug-lic-1"
    private val ownerSessionId = "sess-own-debug-lic"
    private val empSessionId = "sess-emp-debug-lic"
    private val deviceId = "dev-debug-lic-1"
    private val empDeviceId = "dev-debug-lic-emp"
    private val custActiveId = "cust-debug-lic-1"
    private val custArchivedId = "cust-debug-lic-arch"
    private val catId = "cat-debug-lic-1"
    private val svcPcsId = "svc-debug-lic-pcs"

    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 4, 1, 9, 0, 0)

    private lateinit var ownerUser: User

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
            .build()
        sessionStore = ProcessAuthSessionStore()
        clockMillis = AtomicLong(baseUtcMillis)
        ownerUser = User(
            id = ownerId,
            businessId = bizId,
            displayName = "Nizam Owner",
            phone = "08120000100",
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = baseUtcMillis,
            lastLoginAt = baseUtcMillis
        )
        seedBaseBusinessAndCatalog()
        sessionStore.markAuthenticated(
            businessId = bizId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        Dispatchers.resetMain()
    }

    private fun seedBaseBusinessAndCatalog(businessStatus: String = BusinessStatus.ACTIVE.name) {
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = bizId,
                    businessName = "Zamira Wash Debug Test",
                    ownerName = "Nizam Owner",
                    ownerPhone = "08120000100",
                    businessAddress = "Jl. Uji Coba No. 7",
                    businessStatus = businessStatus,
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            val hash = pinHasher.hashPin("123456")
            db.userDao().insertSync(
                UserEntity(
                    id = ownerId,
                    businessId = bizId,
                    displayName = "Nizam Owner",
                    phone = "08120000100",
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = employeeId,
                    businessId = bizId,
                    displayName = "Kasir Uji",
                    phone = "08120000101",
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = bizId,
                    deviceName = "HP Uji",
                    deviceType = "PHONE",
                    appInstallationId = "inst-debug-lic-1",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = empDeviceId,
                    businessId = bizId,
                    deviceName = "HP Kasir Uji",
                    deviceType = "PHONE",
                    appInstallationId = "inst-debug-lic-emp",
                    isPrimary = 0,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessionId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = deviceId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = empSessionId,
                    businessId = bizId,
                    userId = employeeId,
                    deviceId = empDeviceId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custActiveId,
                    businessId = bizId,
                    customerNumber = "PEL-10001",
                    name = "Pelanggan Uji",
                    normalizedName = "pelanggan uji",
                    phone = "081299990001",
                    normalizedPhone = "081299990001",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custArchivedId,
                    businessId = bizId,
                    customerNumber = "PEL-10002",
                    name = "Pelanggan Arsip",
                    normalizedName = "pelanggan arsip",
                    phone = "081299990002",
                    normalizedPhone = "081299990002",
                    status = CustomerStatus.ARCHIVED.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = catId,
                    businessId = bizId,
                    name = "Satuan",
                    code = "SATUAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcPcsId,
                    businessId = bizId,
                    categoryId = catId,
                    serviceCode = "JAKET_PCS",
                    name = "Cuci Jaket",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 15_000L,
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
    }

    private fun createVerificationService(
        database: AppDatabase = db,
        registry: H2PinnedPublicKeyRegistry = AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS),
        coordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        clock: H2Clock = H2Clock { clockMillis.get() }
    ): H2LicenseVerificationService {
        val parser = StrictJsonH2ClaimsParser(jcs)
        return DefaultH2LicenseVerificationService(
            strictClaimsParser = parser,
            jcsCanonicalizer = jcs,
            signatureVerifier = EcdsaP256Sha256SignatureVerifier(registry),
            claimsValidator = DefaultH2ClaimsValidator(parser),
            offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
            persistenceBoundary = RoomH2LicensePersistenceBoundary(
                database = database,
                jcsCanonicalizer = jcs,
                databaseOperationCoordinator = coordinator
            ),
            clock = clock
        )
    }

    private fun createOrderRepository(
        database: AppDatabase = db,
        coordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        verificationService: H2LicenseVerificationService = createVerificationService(database = database, coordinator = coordinator)
    ): OrderCreationRepositoryImpl {
        val dummyAuth = PartnerTestSigningFixture.createAuthenticator(emptyMap(), jcs)
        val partnerProfileRepo = RoomPerfumePartnerProfileRepository(
            database = database,
            syncAuthenticator = dummyAuth,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerRuleRepo = RoomPartnerProgramRuleRepository(
            database = database,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerGrantVerifier = E13TestSigningFixture.createGrantVerifier(emptyMap(), jcs)
        val partnerLotRepo = RoomPartnerCreditLotRepository(
            database = database,
            jcsCanonicalizer = jcs,
            grantVerifier = partnerGrantVerifier,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerLedgerRepo = RoomPartnerCreditLedgerRepository(
            database = database,
            grantVerifier = partnerGrantVerifier
        )
        return OrderCreationRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(database),
            h2LicenseVerificationService = verificationService,
            perfumePartnerProfileRepository = partnerProfileRepo,
            partnerProgramRuleRepository = partnerRuleRepo,
            partnerCreditLotRepository = partnerLotRepo,
            partnerCreditLedgerRepository = partnerLedgerRepo,
            databaseOperationCoordinator = coordinator,
            calculator = OrderCreationCalculator(
                payloadHasher = OrderCanonicalPayloadHasher(jcs),
                jcsCanonicalizer = jcs
            ),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() }
        )
    }

    @Test
    fun `test license provisioning passes real H2 verification, stores UNLIMITED 14d license, and increments version monotonically`() = runTest(testDispatcher) {
        val prodVerification = createVerificationService(
            registry = AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS)
        )
        val keyManager = TestJvmDebugSigningProvider()
        val keyInfo = (keyManager.ensureInitialized() as DebugKeyInitResult.Ready).info
        val issuer = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = createVerificationService(
                registry = DebugCompositePinnedPublicKeyRegistry(
                    AppPinnedPublicKeyRegistry(emptyList()),
                    keyManager
                )
            ),
            jcsCanonicalizer = jcs,
            keyManager = keyManager,
            verifierRegistry = keyManager,
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )

        val initialSnapshot = issuer.inspectCurrentState(bizId)
        assertEquals(H2LocalLicenseStatusCategory.NOT_AVAILABLE, initialSnapshot.statusCategory)

        val firstIssue = issuer.issueAndVerifyTestLicense(bizId)
        assertTrue("Expected IssuedAndVerified, got $firstIssue", firstIssue is DebugTestLicenseIssueResult.IssuedAndVerified)
        val issued1 = firstIssue as DebugTestLicenseIssueResult.IssuedAndVerified
        assertEquals(bizId, issued1.business.id)
        assertEquals(1L, issued1.verifiedEntitlement.licenseVersion)
        assertEquals(H2OrderCreateMode.UNLIMITED, issued1.verifiedEntitlement.orderCreateMode)
        assertEquals(
            baseUtcMillis + DebugTestLicenseIssuer.DEFAULT_TEST_LICENSE_VALIDITY_MILLIS,
            issued1.verifiedEntitlement.validUntil
        )
        assertEquals("debug-test-license-$bizId", issued1.persisted.centralLicenseId)
        assertEquals(keyInfo.signingKeyId, issued1.persisted.signingKeyId)
        assertEquals(1, db.licenseCacheDao().countAll())

        // Re-issuing updates monotonically without creating duplicate cache rows
        clockMillis.addAndGet(5_000L)
        val secondIssue = issuer.issueAndVerifyTestLicense(bizId)
        assertTrue(secondIssue is DebugTestLicenseIssueResult.IssuedAndVerified)
        val issued2 = secondIssue as DebugTestLicenseIssueResult.IssuedAndVerified
        assertEquals(2L, issued2.verifiedEntitlement.licenseVersion)
        assertEquals(1, db.licenseCacheDao().countAll())

        // Inspect confirms VALID state
        val afterSnapshot = issuer.inspectCurrentState(bizId)
        assertEquals(H2LocalLicenseStatusCategory.VALID, afterSnapshot.statusCategory)
        assertEquals(2L, afterSnapshot.cachedLicenseVersion)
        // Production verifier without Debug test key rejects the test license
        val prodRejected = prodVerification.getVerifiedEntitlement(bizId)
        assertTrue(prodRejected is H2VerificationResult.Rejected)
    }

    @Test
    fun `issuer rejects missing or non-active business without writing fake license cache`() = runTest(testDispatcher) {
        val keyManager = TestJvmDebugSigningProvider()
        val verification = createVerificationService(
            registry = DebugCompositePinnedPublicKeyRegistry(AppPinnedPublicKeyRegistry(emptyList()), keyManager)
        )
        val issuer = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = verification,
            jcsCanonicalizer = jcs,
            keyManager = keyManager,
            verifierRegistry = verification.let { keyManager },
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )

        // 1. Unknown business ID -> Rejected & 0 rows
        val missingRes = issuer.issueAndVerifyTestLicense("biz-does-not-exist")
        assertTrue(missingRes is DebugTestLicenseIssueResult.Rejected)
        assertEquals(0, db.licenseCacheDao().countAll())

        // 2. Non-ACTIVE business -> Rejected & 0 rows
        val existingBiz = db.businessDao().getBusinessByIdSync(bizId)!!
        db.businessDao().update(existingBiz.copy(businessStatus = BusinessStatus.SUSPENDED.name))

        val suspendedRes = issuer.issueAndVerifyTestLicense(bizId)
        assertTrue(suspendedRes is DebugTestLicenseIssueResult.Rejected)
        assertTrue((suspendedRes as DebugTestLicenseIssueResult.Rejected).userSafeReason.contains("SUSPENDED"))
        assertEquals(0, db.licenseCacheDao().countAll())

        // 3. No business at all in database -> Rejected
        val emptyDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
            .build()
        try {
            val emptyIssuer = DebugTestLicenseIssuer(
                database = emptyDb,
                h2LicenseVerificationService = createVerificationService(
                    database = emptyDb,
                    registry = DebugCompositePinnedPublicKeyRegistry(AppPinnedPublicKeyRegistry(emptyList()), keyManager)
                ),
                jcsCanonicalizer = jcs,
                keyManager = keyManager,
                verifierRegistry = keyManager,
                clock = H2Clock { clockMillis.get() },
                ioDispatcher = testDispatcher
            )
            val noBizRes = emptyIssuer.issueAndVerifyTestLicense(null)
            assertTrue(noBizRes is DebugTestLicenseIssueResult.Rejected)
            assertEquals(0, emptyDb.licenseCacheDao().countAll())
        } finally {
            emptyDb.close()
        }
    }

    @Test
    fun `H2 crypto, key, binding, expiration, and non-debug conflict protections reject invalid licenses without persisting fake data`() = runTest(testDispatcher) {
        val keyManager = TestJvmDebugSigningProvider()
        val keyInfo = (keyManager.ensureInitialized() as DebugKeyInitResult.Ready).info
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val verification = createVerificationService(
            registry = DebugCompositePinnedPublicKeyRegistry(AppPinnedPublicKeyRegistry(emptyList()), keyManager),
            coordinator = coordinator
        )

        val validSnapshotJson = H2ClaimsCanonicalEncoder.encodeSnapshotToJson(
            schemaVersion = H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1,
            orderCreateEnabled = true,
            orderCreateMode = H2OrderCreateMode.UNLIMITED.name
        )
        val validClaimsJson = H2ClaimsCanonicalEncoder.encodeClaimsToJson(
            schemaVersion = H2LicenseContract.CLAIMS_SCHEMA_VERSION_V1,
            businessId = bizId,
            centralLicenseId = "debug-test-license-$bizId",
            licenseStatus = "ACTIVE",
            packageCode = DebugTestLicenseIssuer.DEBUG_TEST_PACKAGE_CODE,
            licenseVersion = 1L,
            issuedAt = baseUtcMillis,
            validUntil = baseUtcMillis + DebugTestLicenseIssuer.DEFAULT_TEST_LICENSE_VALIDITY_MILLIS,
            lastValidatedAt = baseUtcMillis,
            canonicalSnapshotObjectJson = validSnapshotJson
        )
        val canonicalBytes = (jcs.canonicalize(validClaimsJson) as H2VerificationResult.Verified).value
        val validSignature = (keyManager.signCanonicalClaims(canonicalBytes) as DebugClaimsSignResult.Signed).signatureBase64Der

        // 1. Tampered signature rejected cleanly
        val tamperedSig = "A" + validSignature.drop(1)
        val tamperedRes = verification.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = "debug-test-license-$bizId",
                rawClaimsJson = validClaimsJson,
                signaturePayload = tamperedSig,
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyInfo.signingKeyId
            )
        )
        assertTrue(tamperedRes is H2VerificationResult.Rejected)
        assertEquals(0, db.licenseCacheDao().countAll())

        // 2. Unknown signing key rejected cleanly
        val unknownKeyRes = verification.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = "debug-test-license-$bizId",
                rawClaimsJson = validClaimsJson,
                signaturePayload = validSignature,
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = "unknown-key-id"
            )
        )
        assertTrue(unknownKeyRes is H2VerificationResult.Rejected)
        assertTrue((unknownKeyRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownSigningKey)
        assertEquals(0, db.licenseCacheDao().countAll())

        // 3. Business ID mismatch rejected cleanly
        val wrongBizClaims = validClaimsJson.replace(bizId, "biz-other-999")
        val wrongBizBytes = (jcs.canonicalize(wrongBizClaims) as H2VerificationResult.Verified).value
        val wrongBizSig = (keyManager.signCanonicalClaims(wrongBizBytes) as DebugClaimsSignResult.Signed).signatureBase64Der
        val wrongBizRes = verification.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = "debug-test-license-$bizId",
                rawClaimsJson = wrongBizClaims,
                signaturePayload = wrongBizSig,
                signatureAlgorithm = H2LicenseContract.SIGNATURE_ALGORITHM_ECDSA_P256_SHA256,
                signingKeyId = keyInfo.signingKeyId
            )
        )
        assertTrue(wrongBizRes is H2VerificationResult.Rejected)
        assertTrue((wrongBizRes as H2VerificationResult.Rejected).failure is H2VerificationFailure.BusinessIdMismatch)
        assertEquals(0, db.licenseCacheDao().countAll())

        // 4. Issue valid license, then advance clock past 14-day validUntil -> EXPIRED & order rejected
        val issuer = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = verification,
            jcsCanonicalizer = jcs,
            keyManager = keyManager,
            verifierRegistry = keyManager,
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )
        assertTrue(issuer.issueAndVerifyTestLicense(bizId) is DebugTestLicenseIssueResult.IssuedAndVerified)

        // Failed re-issuance on simulated clock rollback keeps existing valid v1 row intact
        clockMillis.set(baseUtcMillis - 10_000L)
        val rollbackIssue = issuer.issueAndVerifyTestLicense(bizId)
        assertTrue(rollbackIssue is DebugTestLicenseIssueResult.Rejected)
        assertEquals(1, db.licenseCacheDao().countAll())
        assertEquals(1L, db.licenseCacheDao().getAllByBusinessSync(bizId).single().licenseVersion)

        // Advance past 14-day validUntil -> EXPIRED
        clockMillis.set(baseUtcMillis + DebugTestLicenseIssuer.DEFAULT_TEST_LICENSE_VALIDITY_MILLIS + 1_000L)
        val expiredEntitlement = verification.getVerifiedEntitlement(bizId)
        assertTrue(expiredEntitlement is H2VerificationResult.Rejected)
        assertTrue((expiredEntitlement as H2VerificationResult.Rejected).failure is H2VerificationFailure.LicenseExpiredValidUntil)
        assertEquals(H2LocalLicenseStatusCategory.EXPIRED, issuer.inspectCurrentState(bizId).statusCategory)

        val orderRepo = createOrderRepository(coordinator = coordinator, verificationService = verification)
        val orderAfterExpiry = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = custActiveId,
                idempotencyKey = "idem-expired-check",
                items = listOf(OrderCreateItemInput(serviceId = svcPcsId, quantity = 1L))
            )
        )
        assertTrue(orderAfterExpiry is OrderCreationResult.EntitlementFailure)
        assertEquals(
            OrderEntitlementFailureReason.LICENSE_EXPIRED,
            (orderAfterExpiry as OrderCreationResult.EntitlementFailure).reason
        )
    }

    @Test
    fun `DebugTestLicenseKeyManager fails closed without JVM fallback when AndroidKeyStore provider is absent`() = runTest(testDispatcher) {
        assertEquals("zamira_debug_h2_test_signing_key_v1", DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS)

        val realKeyManager = DebugTestLicenseKeyManager()
        val initResult = realKeyManager.ensureInitialized()
        assertTrue(
            "Expected Unavailable when AndroidKeyStore provider is missing, got $initResult",
            initResult is DebugKeyInitResult.Unavailable
        )
        val signResult = realKeyManager.signCanonicalClaims("{\"hello\":\"world\"}".toByteArray())
        assertTrue(
            "Expected Failed when AndroidKeyStore provider is missing, got $signResult",
            signResult is DebugClaimsSignResult.Failed
        )
        assertNull(realKeyManager.findPublicKey("debug-ks-any"))

        val verification = createVerificationService(
            registry = DebugCompositePinnedPublicKeyRegistry(AppPinnedPublicKeyRegistry(emptyList()), realKeyManager)
        )
        val issuer = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = verification,
            jcsCanonicalizer = jcs,
            keyManager = realKeyManager,
            verifierRegistry = realKeyManager,
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )

        val snapshot = issuer.inspectCurrentState(bizId)
        assertNotNull(snapshot.keystoreError)
        assertEquals("", snapshot.activeDebugKeyId)

        val issueResult = issuer.issueAndVerifyTestLicense(bizId)
        assertTrue(issueResult is DebugTestLicenseIssueResult.Rejected)
        assertEquals(0, db.licenseCacheDao().countAll())

        val vm = DebugTestLicenseViewModel(issuerProvider = { issuer })
        vm.refresh(bizId)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canIssue)
        assertTrue(vm.uiState.value.feedback is DebugProvisioningFeedback.Failure)
    }

    @Test
    fun `DebugTestLicenseKeyManager preserves existing key entry on Keystore read failure and never deletes it`() = runTest(testDispatcher) {
        TestAndroidKeyStoreHarness.withInstalledProvider {
            val manager1 = DebugTestLicenseKeyManager()
            val ready1 = manager1.ensureInitialized()
            assertTrue("Expected Ready with test AndroidKeyStore provider, got $ready1", ready1 is DebugKeyInitResult.Ready)
            assertTrue(TestAndroidKeyStoreHarness.entries.containsKey(DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS))

            // 1. Existing entry read fails with UnrecoverableEntryException -> fail closed WITHOUT deleting entry
            TestAndroidKeyStoreHarness.getEntryExceptionFactory = {
                UnrecoverableEntryException("Simulated Keystore master key lock")
            }
            val managerAfterLock = DebugTestLicenseKeyManager()
            val lockedResult = managerAfterLock.ensureInitialized()
            assertTrue(lockedResult is DebugKeyInitResult.Unavailable)
            assertEquals(0, TestAndroidKeyStoreHarness.deleteEntryCallCount.get())
            assertTrue(TestAndroidKeyStoreHarness.entries.containsKey(DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS))

            val issuerLocked = DebugTestLicenseIssuer(
                database = db,
                h2LicenseVerificationService = createVerificationService(
                    registry = DebugCompositePinnedPublicKeyRegistry(AppPinnedPublicKeyRegistry(emptyList()), managerAfterLock)
                ),
                jcsCanonicalizer = jcs,
                keyManager = managerAfterLock,
                verifierRegistry = managerAfterLock,
                clock = H2Clock { clockMillis.get() },
                ioDispatcher = testDispatcher
            )
            assertTrue(issuerLocked.issueAndVerifyTestLicense(bizId) is DebugTestLicenseIssueResult.Rejected)
            assertEquals(0, db.licenseCacheDao().countAll())

            // 2. Keystore entry corrupted (not a PrivateKeyEntry) -> fail closed WITHOUT deleting entry
            TestAndroidKeyStoreHarness.getEntryExceptionFactory = null
            TestAndroidKeyStoreHarness.entries[DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS] =
                KeyStore.SecretKeyEntry(SecretKeySpec(ByteArray(16) { 1 }, "AES"))
            val managerCorrupted = DebugTestLicenseKeyManager()
            val corruptedResult = managerCorrupted.ensureInitialized()
            assertTrue(corruptedResult is DebugKeyInitResult.Unavailable)
            assertEquals(0, TestAndroidKeyStoreHarness.deleteEntryCallCount.get())
            assertTrue(TestAndroidKeyStoreHarness.entries.containsKey(DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS))

            // 3. Keystore ProviderException during load -> fail closed WITHOUT deleting entry
            TestAndroidKeyStoreHarness.loadExceptionFactory = {
                ProviderException("Keymaster HAL binder failure")
            }
            val managerHalDown = DebugTestLicenseKeyManager()
            assertTrue(managerHalDown.ensureInitialized() is DebugKeyInitResult.Unavailable)
            assertEquals(0, TestAndroidKeyStoreHarness.deleteEntryCallCount.get())
        }
    }

    @Test
    fun `issuer halts provisioning when verifier public key is absent or mismatched with Keystore key`() = runTest(testDispatcher) {
        val keyManager = TestJvmDebugSigningProvider()
        val keyInfo = (keyManager.ensureInitialized() as DebugKeyInitResult.Ready).info

        // Mismatched public key registered under the exact same signingKeyId
        val wrongKeyPair = H2TestSigningFixture.generateP256KeyPair()
        val mismatchedRegistry = object : H2PinnedPublicKeyRegistry {
            override fun findPublicKey(signingKeyId: String) =
                if (signingKeyId == keyInfo.signingKeyId) {
                    P256PublicKeyValidator.validatePublicKey(signingKeyId, wrongKeyPair.public)
                } else {
                    null
                }
        }
        val issuerWithMismatch = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = createVerificationService(registry = mismatchedRegistry),
            jcsCanonicalizer = jcs,
            keyManager = keyManager,
            verifierRegistry = mismatchedRegistry,
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )
        val mismatchRes = issuerWithMismatch.issueAndVerifyTestLicense(bizId)
        assertTrue(mismatchRes is DebugTestLicenseIssueResult.Rejected)
        assertTrue((mismatchRes as DebugTestLicenseIssueResult.Rejected).userSafeReason.contains("tidak cocok"))
        assertEquals(0, db.licenseCacheDao().countAll())

        // Empty verifier registry (missing key) also halts before persistence
        val emptyRegistry = AppPinnedPublicKeyRegistry(emptyList())
        val issuerWithMissing = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = createVerificationService(registry = emptyRegistry),
            jcsCanonicalizer = jcs,
            keyManager = keyManager,
            verifierRegistry = emptyRegistry,
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )
        assertTrue(issuerWithMissing.issueAndVerifyTestLicense(bizId) is DebugTestLicenseIssueResult.Rejected)
        assertEquals(0, db.licenseCacheDao().countAll())
    }

    @Test
    fun `in-process KeyManager, H2 service, and file-backed DB recreation reuses fixed Keystore alias and accepts order while Release rejects it`() = runTest(testDispatcher) {
        // Note: This Robolectric test uses TestAndroidKeyStoreHarness (in-process JCA provider simulation)
        // plus fresh KeyManager / H2LicenseVerificationService / Room DB instances.
        // It does NOT prove Android OS process-death Keystore survival, which requires physical/emulator Force Stop verification.
        val dbFile = File(context.cacheDir, "debug_h2_recreate_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        TestAndroidKeyStoreHarness.withInstalledProvider {
            try {
                val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryExecutor { it.run() }
                    .setTransactionExecutor { it.run() }
                    .addCallback(AppDatabase.constraintCallback)
                    .build()

                val firstKeyId: String
                try {
                    runBlocking {
                        db1.businessDao().insert(
                            BusinessEntity(
                                id = bizId,
                                businessName = "Zamira Recreate DB",
                                ownerName = "Nizam Owner",
                                ownerPhone = "08120000100",
                                businessAddress = "Jl. Restart",
                                businessStatus = BusinessStatus.ACTIVE.name,
                                registrationStatus = "LOCAL_ONLY",
                                createdAt = baseUtcMillis,
                                updatedAt = baseUtcMillis
                            )
                        )
                        val hash = pinHasher.hashPin("123456")
                        db1.userDao().insertSync(
                            UserEntity(
                                id = ownerId,
                                businessId = bizId,
                                displayName = "Nizam Owner",
                                phone = "08120000100",
                                pinHash = hash.pinHash,
                                pinSalt = hash.pinSalt,
                                role = UserRole.OWNER.name,
                                status = UserStatus.ACTIVE.name,
                                createdAt = baseUtcMillis
                            )
                        )
                        db1.registeredDeviceDao().insertSync(
                            RegisteredDeviceEntity(
                                id = deviceId,
                                businessId = bizId,
                                deviceName = "HP Restart",
                                deviceType = "PHONE",
                                appInstallationId = "inst-restart",
                                isPrimary = 1,
                                status = "ACTIVE",
                                registeredAt = baseUtcMillis
                            )
                        )
                        db1.userSessionDao().insertSync(
                            UserSessionEntity(
                                id = ownerSessionId,
                                businessId = bizId,
                                userId = ownerId,
                                deviceId = deviceId,
                                startedAt = baseUtcMillis,
                                lastActivityAt = baseUtcMillis,
                                status = UserSessionStatus.ACTIVE.name
                            )
                        )
                        db1.customerDao().insertSync(
                            CustomerEntity(
                                id = custActiveId,
                                businessId = bizId,
                                customerNumber = "PEL-10001",
                                name = "Pelanggan Uji",
                                normalizedName = "pelanggan uji",
                                phone = "081299990001",
                                normalizedPhone = "081299990001",
                                status = CustomerStatus.ACTIVE.name,
                                createdAt = baseUtcMillis,
                                updatedAt = baseUtcMillis
                            )
                        )
                        db1.serviceCategoryDao().insertSync(
                            ServiceCategoryEntity(
                                id = catId,
                                businessId = bizId,
                                name = "Satuan",
                                code = "SATUAN",
                                status = CatalogStatus.ACTIVE.name,
                                createdAt = baseUtcMillis,
                                updatedAt = baseUtcMillis
                            )
                        )
                        db1.serviceDao().insertSync(
                            ServiceEntity(
                                id = svcPcsId,
                                businessId = bizId,
                                categoryId = catId,
                                serviceCode = "JAKET_PCS",
                                name = "Cuci Jaket",
                                unitCode = ServiceUnitCode.PCS.name,
                                pricingMode = ServicePricingMode.PER_UNIT.name,
                                basePrice = 15_000L,
                                estimatedDurationMinutes = 1440,
                                status = CatalogStatus.ACTIVE.name,
                                createdAt = baseUtcMillis,
                                updatedAt = baseUtcMillis
                            )
                        )
                        DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                            database = db1,
                            businessId = bizId,
                            actorUserId = ownerId,
                            nowUtcMillis = baseUtcMillis
                        )
                    }

                    val keyManager1 = DebugTestLicenseKeyManager()
                    val debugRegistry1 = DebugCompositePinnedPublicKeyRegistry(
                        AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS),
                        keyManager1
                    )
                    val verification1 = createVerificationService(database = db1, registry = debugRegistry1)
                    val issuer = DebugTestLicenseIssuer(
                        database = db1,
                        h2LicenseVerificationService = verification1,
                        jcsCanonicalizer = jcs,
                        keyManager = keyManager1,
                        verifierRegistry = debugRegistry1,
                        clock = H2Clock { clockMillis.get() },
                        ioDispatcher = testDispatcher
                    )
                    val issued = issuer.issueAndVerifyTestLicense(bizId)
                    assertTrue(issued is DebugTestLicenseIssueResult.IssuedAndVerified)
                    firstKeyId = (issued as DebugTestLicenseIssueResult.IssuedAndVerified).signingKeyId
                } finally {
                    db1.close()
                }

                // Reopen file-backed DB + create fresh KeyManager & H2LicenseVerificationService instances
                val db2 = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryExecutor { it.run() }
                    .setTransactionExecutor { it.run() }
                    .addCallback(AppDatabase.constraintCallback)
                    .build()

                try {
                    val keyManager2 = DebugTestLicenseKeyManager()
                    val init2 = keyManager2.ensureInitialized()
                    assertTrue(init2 is DebugKeyInitResult.Ready)
                    assertEquals(firstKeyId, (init2 as DebugKeyInitResult.Ready).info.signingKeyId)

                    val debugRegistry2 = DebugCompositePinnedPublicKeyRegistry(
                        AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS),
                        keyManager2
                    )
                    val debugCoordinator2 = DatabaseOperationCoordinator(isMainThread = { false })
                    val debugVerification2 = createVerificationService(
                        database = db2,
                        registry = debugRegistry2,
                        coordinator = debugCoordinator2
                    )
                    val ent = debugVerification2.getVerifiedEntitlement(bizId)
                    assertTrue("Expected VALID after KeyManager/DB recreation, got $ent", ent is H2VerificationResult.Verified)
                    val verifiedEnt = (ent as H2VerificationResult.Verified).value
                    assertEquals(bizId, verifiedEnt.businessId)
                    assertEquals(H2OrderCreateMode.UNLIMITED, verifiedEnt.orderCreateMode)

                    val debugOrderRepo = createOrderRepository(
                        database = db2,
                        coordinator = debugCoordinator2,
                        verificationService = debugVerification2
                    )
                    val orderCreated = debugOrderRepo.createOrder(
                        OrderCreateRequest(
                            businessId = bizId,
                            customerId = custActiveId,
                            idempotencyKey = "idem-recreate-debug-ok",
                            items = listOf(OrderCreateItemInput(serviceId = svcPcsId, quantity = 1L))
                        )
                    )
                    assertTrue("Expected Created order on reopened DB, got $orderCreated", orderCreated is OrderCreationResult.Created)

                    // Production / Release registry (with ZERO pinned keys OR with a different production public key)
                    // MUST strictly reject the Debug-signed cache row!
                    val emptyProdRegistry = AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS)
                    val someProdKeyPair = H2TestSigningFixture.generateP256KeyPair()
                    val configuredProdRegistry = AppPinnedPublicKeyRegistry(
                        listOf(P256PublicKeyValidator.validatePublicKey("prod-central-v1", someProdKeyPair.public))
                    )

                listOf(emptyProdRegistry, configuredProdRegistry).forEach { releaseRegistry ->
                    val releaseCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                    val releaseVerification = createVerificationService(
                        database = db2,
                        registry = releaseRegistry,
                        coordinator = releaseCoordinator
                    )
                    val releaseEnt = releaseVerification.getVerifiedEntitlement(bizId)
                    assertTrue(
                        "Release verifier must reject Debug test license, got $releaseEnt",
                        releaseEnt is H2VerificationResult.Rejected
                    )
                    assertTrue(
                        (releaseEnt as H2VerificationResult.Rejected).failure is H2VerificationFailure.UnknownSigningKey
                    )

                    val releaseOrderRepo = createOrderRepository(
                        database = db2,
                        coordinator = releaseCoordinator,
                        verificationService = releaseVerification
                    )
                    val releaseOrderRes = releaseOrderRepo.createOrder(
                        OrderCreateRequest(
                            businessId = bizId,
                            customerId = custActiveId,
                            idempotencyKey = "idem-release-must-fail-${releaseRegistry.hashCode()}",
                            items = listOf(OrderCreateItemInput(serviceId = svcPcsId, quantity = 1L))
                        )
                    )
                    assertTrue(
                        "Release order repository must fail entitlement check on Debug-signed license",
                        releaseOrderRes is OrderCreationResult.EntitlementFailure
                    )
                    assertEquals(
                        OrderEntitlementFailureReason.LICENSE_INVALID,
                        (releaseOrderRes as OrderCreationResult.EntitlementFailure).reason
                    )
                    }
                } finally {
                    db2.close()
                }
            } finally {
                dbFile.delete()
                File("${dbFile.absolutePath}-wal").delete()
                File("${dbFile.absolutePath}-shm").delete()
            }
        }
    }

    @Test
    fun `OrderCreationViewModel blocks without license, succeeds after Debug test license, and still enforces permissions and tenant rules`() = runTest(testDispatcher) {
        val keyManager = TestJvmDebugSigningProvider()
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val verification = createVerificationService(
            registry = DebugCompositePinnedPublicKeyRegistry(
                AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS),
                keyManager
            ),
            coordinator = coordinator
        )
        val orderRepo = createOrderRepository(coordinator = coordinator, verificationService = verification)
        val vm = OrderCreationViewModel(
            customerRepository = CustomerRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { clockMillis.get() }
            ),
            serviceCatalogRepository = ServiceCatalogRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { clockMillis.get() }
            ),
            orderCreationCalculator = OrderCreationCalculator(OrderCanonicalPayloadHasher(jcs), jcs),
            orderCreationRepository = orderRepo,
            orderReadRepository = OrderReadRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            )
        )

        // 1. Before test license is installed -> fails cleanly with LICENSE_MISSING message
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vm.onCustomerSearchQueryChange("PEL-10001")
        advanceUntilIdle()
        vm.selectCustomer(vm.uiState.value.customers.first { it.id == custActiveId })
        vm.selectItemService(vm.uiState.value.draftItems.first().lineId, svcPcsId)
        vm.submitOrder()
        advanceUntilIdle()

        assertNull(vm.uiState.value.submissionSuccess)
        assertTrue(
            vm.uiState.value.submitErrorMessage.orEmpty().contains("Lisensi bisnis lokal belum tersedia")
        )
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))

        // 2. Install valid Debug test license -> retry submit succeeds through full ViewModel + H2 + Repo
        val issuer = DebugTestLicenseIssuer(
            database = db,
            h2LicenseVerificationService = verification,
            jcsCanonicalizer = jcs,
            keyManager = keyManager,
            verifierRegistry = keyManager,
            clock = H2Clock { clockMillis.get() },
            ioDispatcher = testDispatcher
        )
        val issued = issuer.issueAndVerifyTestLicense(bizId)
        assertTrue(issued is DebugTestLicenseIssueResult.IssuedAndVerified)

        vm.submitOrder()
        advanceUntilIdle()

        val success = vm.uiState.value.submissionSuccess
        assertNotNull("Expected order creation success after test license, err=${vm.uiState.value.submitErrorMessage}", success)
        assertEquals("ORD-202504-000001", success!!.order.orderNumber)
        assertEquals(15_000L, success.order.grandTotal)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))

        // 3. Even WITH valid Debug test license installed, employee without ORDER_CREATE permission is STILL blocked
        sessionStore.markAuthenticated(
            businessId = bizId,
            userId = employeeId,
            role = UserRole.EMPLOYEE,
            userSessionId = empSessionId,
            deviceId = empDeviceId
        )
        val deniedEmployeeRes = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = custActiveId,
                idempotencyKey = "idem-emp-denied",
                items = listOf(OrderCreateItemInput(serviceId = svcPcsId, quantity = 1L))
            )
        )
        assertTrue(deniedEmployeeRes is OrderCreationResult.AuthorizationFailure)
        assertEquals(
            OrderAuthFailureReason.PERMISSION_DENIED,
            (deniedEmployeeRes as OrderCreationResult.AuthorizationFailure).reason
        )

        // 4. Archived customer is STILL blocked even with valid license & owner auth
        sessionStore.markAuthenticated(
            businessId = bizId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )
        val archivedCustomerRes = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = custArchivedId,
                idempotencyKey = "idem-archived-cust",
                items = listOf(OrderCreateItemInput(serviceId = svcPcsId, quantity = 1L))
            )
        )
        assertTrue(archivedCustomerRes is OrderCreationResult.ValidationFailure)
    }

    @Test
    @Config(qualifiers = "w1200dp-h1600dp")
    fun `LaundryAppShell Debug navigation Pengaturan to Developer Tools to Lisensi Uji issues verified license and refreshes MoreScreen`() {
        val unconfinedDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(unconfinedDispatcher)
        val prefsFile = File(context.filesDir, "datastore/test_h2_ui_${System.nanoTime()}.preferences_pb")
        prefsFile.parentFile?.mkdirs()
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        TestAndroidKeyStoreHarness.withInstalledProvider {
            try {
                val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
                    scope = dataStoreScope,
                    produceFile = { prefsFile }
                )
                val appProdRegistry = AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS)
                val activeRegistry = DebugH2LicenseFeature.createVerifierRegistry(appProdRegistry)
                val verificationService = createVerificationService(
                    registry = activeRegistry,
                    clock = SystemH2Clock
                )
            val provisioningService = RoomH2LicenseProvisioningService(
                database = db,
                h2LicenseVerificationService = verificationService,
                remoteSource = UnprovisionedH2LicenseRemoteSource(),
                installationIdentityStore = DataStoreInstallationIdentityStore(dataStore),
                isSigningKeyTrustConfigured = { appProdRegistry.isConfigured },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = unconfinedDispatcher
            )
            val licenseVm = LicenseStatusViewModel(provisioningService)
            licenseVm.refresh(bizId)

            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val composeView = ComposeView(controller.get())
            try {
                val activity = controller.get()
                composeView.setContent {
                    val licenseUiState by licenseVm.uiState.collectAsState()
                    LaundryManagementTheme {
                        LaundryAppShell(
                            selectedDestination = MainDestination.LAINNYA,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash Debug Test"),
                            selectedOrderFilter = OrderFilter.ALL,
                            onSelectOrderFilter = {},
                            onOpenOrdersWithFilter = {},
                            customerSearchQuery = "",
                            onCustomerSearchQueryChange = {},
                            activeUser = ownerUser,
                            licenseUiState = licenseUiState,
                            databaseProvider = { db },
                            h2LicenseVerificationServiceProvider = { verificationService },
                            h2JcsCanonicalizerProvider = { jcs },
                            onLicenseStateChanged = { licenseVm.refresh(bizId) }
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                // 1. Entry "Pengujian & Developer Tools" exists on Lainnya/Pengaturan, outside production license card
                val licenseCardTexts = collectTextByTag(composeView, "more_license_status_card")
                assertTrue(
                    "Expected 'Lisensi belum tersedia' in $licenseCardTexts",
                    licenseCardTexts.contains("Lisensi belum tersedia")
                )
                assertFalse(licenseCardTexts.any { it.contains("Buat & Pasang Lisensi Uji") })

                val devToolsBtn = findSemanticsNodeByTag(composeView, "more_developer_tools_button")
                assertNotNull("Expected Pengujian & Developer Tools card in Debug", devToolsBtn)
                devToolsBtn!!.config[SemanticsActions.OnClick].action?.invoke()
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                // 2. Opens Pengujian & Developer Tools screen
                assertNotNull(findSemanticsNodeByTag(composeView, "developer_tools_screen"))
                assertTrue(collectTextByTag(composeView, "developer_tools_title").contains("Pengujian & Developer Tools"))

                val testLicenseBtn = findSemanticsNodeByTag(composeView, "dev_tools_test_license_button")
                assertNotNull(testLicenseBtn)
                testLicenseBtn!!.config[SemanticsActions.OnClick].action?.invoke()

                // Wait for Host LaunchedEffect (Dispatchers.IO) to load local business & license state
                waitUntilUi {
                    findSemanticsNodeByTag(composeView, "debug_test_license_screen") != null &&
                        collectTextByTag(composeView, "debug_test_license_business_card").contains("Zamira Wash Debug Test") &&
                        collectTextByTag(composeView, "debug_test_license_status_badge").contains("Belum Tersedia")
                }

                // 3. Verify all required sections on Lisensi Uji screen
                val warningTexts = collectTextByTag(composeView, "debug_test_license_warning_banner")
                assertTrue(warningTexts.any { it.contains("Hanya Untuk Pengujian Debug") })

                val businessCardTexts = collectTextByTag(composeView, "debug_test_license_business_card")
                assertTrue(businessCardTexts.contains("Zamira Wash Debug Test"))
                assertTrue(businessCardTexts.contains(bizId))
                assertTrue(businessCardTexts.contains("ACTIVE"))
                assertTrue(collectTextByTag(composeView, "debug_test_license_status_badge").contains("Belum Tersedia"))

                // 4. Tap "Buat & Pasang Lisensi Uji" -> verifies & persists via real H2 service
                val issueBtn = findSemanticsNodeByTag(composeView, "debug_issue_test_license_button")
                assertNotNull(issueBtn)
                issueBtn!!.config[SemanticsActions.OnClick].action?.invoke()

                waitUntilUi {
                    collectTextByTag(composeView, "debug_test_license_status_badge").contains("VALID & Terverifikasi") &&
                        collectTextByTag(composeView, "debug_test_license_result_banner")
                            .any { it.contains("Lisensi Uji Terpasang & Terverifikasi") }
                }

                assertTrue(collectTextByTag(composeView, "debug_test_license_status_badge").contains("VALID & Terverifikasi"))
                val resultTexts = collectTextByTag(composeView, "debug_test_license_result_banner")
                assertTrue(resultTexts.any { it.contains("Lisensi Uji Terpasang & Terverifikasi") })

                // LicenseStatusViewModel also refreshed -> Production status card on Lainnya updates cleanly,
                // while honestly keeping the unconfigured production trust/sync infra note.
                assertEquals(
                    H2LocalLicenseStatusCategory.VALID,
                    licenseVm.uiState.value.snapshot?.statusCategory
                )
                assertFalse(licenseVm.uiState.value.snapshot?.isSigningKeyTrustConfigured ?: true)

                // Navigate back twice -> closes Lisensi Uji -> returns to Developer Tools -> closes Developer Tools
                findSemanticsNodeByTag(composeView, "debug_test_license_back_button")!!
                    .config[SemanticsActions.OnClick].action?.invoke()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertNotNull(findSemanticsNodeByTag(composeView, "developer_tools_screen"))

                findSemanticsNodeByTag(composeView, "developer_tools_back_button")!!
                    .config[SemanticsActions.OnClick].action?.invoke()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertNull(findSemanticsNodeByTag(composeView, "developer_tools_screen"))
            } finally {
                composeView.disposeComposition()
                controller.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }

            // Re-render LaundryAppShell on LAINNYA with refreshed LicenseStatusViewModel state
            // (matches OrderCreationViewModelTest.withRenderedRoot so SubcomposeLayout in MoreScreen lays out freshly)
            val refreshedController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val refreshedComposeView = ComposeView(refreshedController.get())
            try {
                val activity = refreshedController.get()
                val composeView = refreshedComposeView
                val updatedLicenseState = licenseVm.uiState.value
                composeView.setContent {
                    LaundryManagementTheme {
                        LaundryAppShell(
                            selectedDestination = MainDestination.LAINNYA,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash Debug Test"),
                            selectedOrderFilter = OrderFilter.ALL,
                            onSelectOrderFilter = {},
                            onOpenOrdersWithFilter = {},
                            customerSearchQuery = "",
                            onCustomerSearchQueryChange = {},
                            activeUser = ownerUser,
                            licenseUiState = updatedLicenseState,
                            databaseProvider = { db },
                            h2LicenseVerificationServiceProvider = { verificationService },
                            h2JcsCanonicalizerProvider = { jcs }
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val updatedLicenseCardTexts = collectTextByTag(composeView, "more_license_status_card")
                assertTrue(
                    "Expected 'Lisensi valid' in $updatedLicenseCardTexts",
                    updatedLicenseCardTexts.contains("Lisensi valid")
                )
                assertTrue(
                    "Expected 'DEBUG_TEST_UNLIMITED' in $updatedLicenseCardTexts",
                    updatedLicenseCardTexts.contains("DEBUG_TEST_UNLIMITED")
                )
                assertNotNull(findSemanticsNodeByTag(composeView, "more_license_status_infra_note"))
            } finally {
                refreshedComposeView.disposeComposition()
                refreshedController.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
            } finally {
                runBlocking {
                    dataStoreScope.coroutineContext[Job]?.cancelAndJoin()
                }
                prefsFile.delete()
                Dispatchers.setMain(testDispatcher)
            }
        }
    }

    private fun waitUntilUi(
        timeoutMs: Long = 4_000L,
        onPumpLayout: () -> Unit = {},
        debugMessage: () -> String = { "Timed out waiting for async UI condition" },
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            onPumpLayout()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
            if (condition()) return
            Thread.sleep(15)
        }
        onPumpLayout()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
        assertTrue(debugMessage(), condition())
    }

    @Test
    fun `DebugTestLicenseScreenContent renders failure feedback when Android Keystore fails or business is non-active`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    DebugTestLicenseScreenContent(
                        uiState = DebugTestLicenseUiState(
                            isLoading = false,
                            isIssuing = false,
                            snapshot = DebugTestLicenseSnapshot(
                                business = BusinessEntity(
                                    id = bizId,
                                    businessName = "Zamira Keystore Error",
                                    ownerName = "Owner",
                                    ownerPhone = "08120000100",
                                    businessAddress = null,
                                    businessStatus = BusinessStatus.ACTIVE.name,
                                    registrationStatus = "LOCAL_ONLY",
                                    createdAt = baseUtcMillis,
                                    updatedAt = baseUtcMillis
                                ),
                                statusCategory = H2LocalLicenseStatusCategory.NOT_AVAILABLE,
                                activeDebugKeyId = "",
                                keystoreError = "Android Keystore gagal diakses pada perangkat ini."
                            ),
                            feedback = DebugProvisioningFeedback.Failure(
                                "Android Keystore gagal diakses pada perangkat ini."
                            )
                        ),
                        onIssueAndVerify = {},
                        onClose = {}
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val bannerTexts = collectTextByTag(composeView, "debug_test_license_result_banner")
            assertTrue(bannerTexts.contains("Provisioning Lisensi Uji Gagal"))
            assertTrue(bannerTexts.any { it.contains("Android Keystore gagal diakses") })
            val statusCardTexts = collectTextByTag(composeView, "debug_test_license_status_card")
            assertTrue(statusCardTexts.any { it.contains("Gagal Android Keystore:") })
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun findSemanticsNodeByTag(view: View, tag: String): SemanticsNode? {
        return findFirstSemanticsNode(view) { node ->
            node.config.getOrNull(SemanticsProperties.TestTag) == tag
        }
    }

    private fun findFirstSemanticsNode(
        view: View,
        predicate: (SemanticsNode) -> Boolean
    ): SemanticsNode? {
        val roots = mutableListOf<RootForTest>()
        collectRoots(view, roots)
        for (root in roots) {
            val found = findNode(root.semanticsOwner.unmergedRootSemanticsNode, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun collectTextByTag(view: View, tag: String): List<String> {
        val node = findSemanticsNodeByTag(view, tag) ?: return emptyList()
        val result = mutableListOf<String>()
        fun collect(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { result.add(it.text) }
            n.children.forEach { collect(it) }
        }
        collect(node)
        return result
    }

    private fun collectRoots(view: View, out: MutableList<RootForTest>) {
        if (view is RootForTest) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectRoots(view.getChildAt(i), out)
            }
        }
    }

    private fun findNode(node: SemanticsNode, predicate: (SemanticsNode) -> Boolean): SemanticsNode? {
        if (predicate(node)) return node
        for (child in node.children) {
            val found = findNode(child, predicate)
            if (found != null) return found
        }
        return null
    }
}

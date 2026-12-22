package com.nizamkhadijah.laundrymanagement.ui.viewmodel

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
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceVariantEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCRepositorySupport
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderWriteCheckpoint
import com.nizamkhadijah.laundrymanagement.data.repository.OrderWriteFailureInjectionHook
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderCreationFormScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.OrdersScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class OrderCreationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private val h2KeyId = "h2-key-b63"
    private lateinit var h2KeyPair: KeyPair
    private val e13KeyId = "e13-key-b63"
    private lateinit var e13KeyPair: KeyPair

    private val bizId = "biz-b63-1"
    private val ownerId = "own-b63-1"
    private val employeeId = "emp-b63-1"
    private val ownerSessionId = "sess-own-b63"
    private val empSessionId = "sess-emp-b63"
    private val deviceId = "dev-b63-1"
    private val empDeviceId = "dev-b63-emp"

    private val custActive1Id = "cust-b63-1"
    private val custActive2Id = "cust-b63-2"
    private val custArchivedId = "cust-b63-arch"

    private val catActiveId = "cat-b63-active"
    private val catInactiveId = "cat-b63-inactive"
    private val svcKgId = "svc-b63-kg"
    private val svcPcsId = "svc-b63-pcs"
    private val svcFixedId = "svc-b63-fixed"
    private val svcInactiveId = "svc-b63-inactive"
    private val svcFromInactiveCatId = "svc-b63-inact-cat"

    private val varExpressId = "var-b63-express"
    private val varInactiveId = "var-b63-inactive"

    private val feeItemManualPewangiId = "fee-b63-pewangi"
    private val feeItemInactiveId = "fee-b63-item-inact"
    private val feeOrderMandatoryAutoId = "fee-b63-plastik"
    private val feeOrderOptionalAutoId = "fee-b63-asuransi"
    private val feeOrderManualExpressId = "fee-b63-antar"

    // 2025-03-15T10:00:00Z -> period key 202503 -> ORD-202503-000001
    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)

    private lateinit var ownerUser: User
    private lateinit var employeeUser: User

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
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyPair = E13TestSigningFixture.generateKeyPair()

        ownerUser = User(
            id = ownerId,
            businessId = bizId,
            displayName = "Nizam Owner",
            phone = "08120000001",
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = baseUtcMillis,
            lastLoginAt = baseUtcMillis
        )
        employeeUser = User(
            id = employeeId,
            businessId = bizId,
            displayName = "Kasir Sari",
            phone = "08120000002",
            role = UserRole.EMPLOYEE,
            status = UserStatus.ACTIVE,
            createdAt = baseUtcMillis,
            lastLoginAt = baseUtcMillis
        )

        seedBaseData()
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
        testDispatcher.scheduler.advanceUntilIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        Dispatchers.resetMain()
    }

    private fun seedBaseData() {
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = bizId,
                    businessName = "Zamira Wash Pusat",
                    ownerName = "Nizam Owner",
                    ownerPhone = "08120000001",
                    businessAddress = "Jl. Merdeka 1",
                    businessStatus = "ACTIVE",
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
                    phone = "08120000001",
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
                    displayName = "Kasir Sari",
                    phone = "08120000002",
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
                    deviceName = "Tablet Kasir",
                    deviceType = "TABLET",
                    appInstallationId = "inst-b63",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = empDeviceId,
                    businessId = bizId,
                    deviceName = "Tablet Kasir 2",
                    deviceType = "TABLET",
                    appInstallationId = "inst-b63-emp",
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

            // Customers: two identical names with different customerNumber/phone + 1 archived
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custActive1Id,
                    businessId = bizId,
                    customerNumber = "PEL-00001",
                    name = "Siti Aminah",
                    normalizedName = "siti aminah",
                    phone = "081211111111",
                    normalizedPhone = "081211111111",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custActive2Id,
                    businessId = bizId,
                    customerNumber = "PEL-00002",
                    name = "Siti Aminah",
                    normalizedName = "siti aminah",
                    phone = "081322222222",
                    normalizedPhone = "081322222222",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis + 100L,
                    updatedAt = baseUtcMillis + 100L
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custArchivedId,
                    businessId = bizId,
                    customerNumber = "PEL-00003",
                    name = "Budi Arsip",
                    normalizedName = "budi arsip",
                    phone = "081999999999",
                    normalizedPhone = "081999999999",
                    status = CustomerStatus.ARCHIVED.name,
                    createdAt = baseUtcMillis + 200L,
                    updatedAt = baseUtcMillis + 200L
                )
            )

            // Categories
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = catActiveId,
                    businessId = bizId,
                    name = "Kiloan & Satuan",
                    code = "KILOAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = catInactiveId,
                    businessId = bizId,
                    name = "Kategori Nonaktif",
                    code = "INACT_CAT",
                    status = CatalogStatus.INACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )

            // Services
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcKgId,
                    businessId = bizId,
                    categoryId = catActiveId,
                    serviceCode = "CUCI_KG",
                    name = "Cuci Lipat Kiloan",
                    unitCode = ServiceUnitCode.KG.name,
                    pricingMode = ServicePricingMode.PER_WEIGHT.name,
                    basePrice = 8_000L,
                    estimatedDurationMinutes = 1440,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcPcsId,
                    businessId = bizId,
                    categoryId = catActiveId,
                    serviceCode = "BED_COVER",
                    name = "Bed Cover",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 25_000L,
                    estimatedDurationMinutes = 2880,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcFixedId,
                    businessId = bizId,
                    categoryId = catActiveId,
                    serviceCode = "PAKET_STROLLER",
                    name = "Paket Cuci Stroller",
                    unitCode = ServiceUnitCode.ITEM.name,
                    pricingMode = ServicePricingMode.FIXED.name,
                    basePrice = 75_000L,
                    estimatedDurationMinutes = 2880,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcInactiveId,
                    businessId = bizId,
                    categoryId = catActiveId,
                    serviceCode = "NONAKTIF",
                    name = "Layanan Nonaktif",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 10_000L,
                    status = CatalogStatus.INACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcFromInactiveCatId,
                    businessId = bizId,
                    categoryId = catInactiveId,
                    serviceCode = "INACT_CAT_SVC",
                    name = "Layanan Kategori Nonaktif",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 15_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )

            // Variants
            db.serviceVariantDao().insertSync(
                ServiceVariantEntity(
                    id = varExpressId,
                    businessId = bizId,
                    serviceId = svcKgId,
                    variantCode = "EXPRESS_6H",
                    name = "Express 6 Jam",
                    pricingMode = VariantPricingMode.FIXED_PRICE.name,
                    fixedPrice = 12_000L,
                    minimumWeightGrams = 2_000L,
                    minimumFee = null,
                    weightRoundingMode = WeightRoundingMode.UP.name,
                    weightRoundingIncrementGrams = 500L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceVariantDao().insertSync(
                ServiceVariantEntity(
                    id = varInactiveId,
                    businessId = bizId,
                    serviceId = svcKgId,
                    variantCode = "VAR_INACT",
                    name = "Varian Nonaktif",
                    pricingMode = VariantPricingMode.FIXED_PRICE.name,
                    fixedPrice = 99_000L,
                    weightRoundingMode = WeightRoundingMode.NONE.name,
                    status = CatalogStatus.INACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )

            // Additional fees
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeItemManualPewangiId,
                    businessId = bizId,
                    serviceId = svcKgId,
                    feeCode = "PEWANGI",
                    name = "Pewangi Premium",
                    applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM.name,
                    calculationType = FeeCalculationType.PER_UNIT.name,
                    amount = 1_500L,
                    percentageBasisPoints = null,
                    isOptional = 1,
                    applicationMode = FeeApplicationMode.MANUAL.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeItemInactiveId,
                    businessId = bizId,
                    serviceId = svcKgId,
                    feeCode = "FEE_INACT",
                    name = "Biaya Nonaktif",
                    applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 5_000L,
                    percentageBasisPoints = null,
                    isOptional = 1,
                    applicationMode = FeeApplicationMode.MANUAL.name,
                    status = CatalogStatus.INACTIVE.name
                )
            )
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeOrderMandatoryAutoId,
                    businessId = bizId,
                    serviceId = null,
                    feeCode = "PLASTIK_WAJIB",
                    name = "Plastik Packing",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 2_000L,
                    percentageBasisPoints = null,
                    isOptional = 0,
                    applicationMode = FeeApplicationMode.AUTOMATIC.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeOrderOptionalAutoId,
                    businessId = bizId,
                    serviceId = null,
                    feeCode = "ASURANSI_OPT",
                    name = "Asuransi Kirim",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 1_000L,
                    percentageBasisPoints = null,
                    isOptional = 1,
                    applicationMode = FeeApplicationMode.AUTOMATIC.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeOrderManualExpressId,
                    businessId = bizId,
                    serviceId = null,
                    feeCode = "ANTAR_JEMPUT",
                    name = "Antar Jemput",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 5_000L,
                    percentageBasisPoints = null,
                    isOptional = 1,
                    applicationMode = FeeApplicationMode.MANUAL.name,
                    status = CatalogStatus.ACTIVE.name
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

    private fun seedH2License(mode: String = "UNLIMITED", enabled: Boolean = true) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val snapshot = """{"schema_version":1,"order_create":{"enabled":$enabled,"mode":"$mode"}}"""
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = bizId,
            centralLicenseId = "cl-b63-1",
            licenseVersion = 1L,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
            lastValidatedAt = baseUtcMillis,
            snapshotJson = snapshot
        )
        val sig = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims)
        val res = h2.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = "cl-b63-1",
                rawClaimsJson = claims,
                signaturePayload = sig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = h2KeyId
            )
        )
        assertTrue(res is H2VerificationResult.Verified)
    }

    private fun createOrderRepo(
        failureHook: OrderWriteFailureInjectionHook = OrderWriteFailureInjectionHook {}
    ): OrderCreationRepositoryImpl {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            databaseOperationCoordinator = coordinator,
            clockMillis = { clockMillis.get() }
        )
        val partnerAuth = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs)
        val partnerProfileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = partnerAuth,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerRuleRepo = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerGrantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        val partnerLotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = partnerGrantVerifier,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerLedgerRepo = RoomPartnerCreditLedgerRepository(
            database = db,
            grantVerifier = partnerGrantVerifier
        )
        val calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = jcs),
            jcsCanonicalizer = jcs
        )
        return OrderCreationRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            h2LicenseVerificationService = h2,
            perfumePartnerProfileRepository = partnerProfileRepo,
            partnerProgramRuleRepository = partnerRuleRepo,
            partnerCreditLotRepository = partnerLotRepo,
            partnerCreditLedgerRepository = partnerLedgerRepo,
            databaseOperationCoordinator = coordinator,
            calculator = calculator,
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() },
            failureInjectionHook = failureHook
        )
    }

    private fun createViewModel(
        orderCreationRepo: OrderCreationRepository = createOrderRepo(),
        uuidSequence: (() -> String)? = null
    ): OrderCreationViewModel {
        val counter = AtomicInteger(0)
        return OrderCreationViewModel(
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
            orderCreationCalculator = OrderCreationCalculator(
                payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = jcs),
                jcsCanonicalizer = jcs
            ),
            orderCreationRepository = orderCreationRepo,
            orderReadRepository = OrderReadRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            ),
            uuidProvider = uuidSequence ?: { "uid-${counter.incrementAndGet()}" }
        )
    }

    @Test
    fun `openCreateOrder filters inactive customers and catalog items and supports customer disambiguation`() = runTest(testDispatcher) {
        val vm = createViewModel()
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isCreatingOrder)
        assertFalse(state.isCustomersLoading)
        assertFalse(state.isCatalogLoading)

        // Empty search query must NOT load or show customers
        assertTrue(state.customers.isEmpty())
        assertFalse(state.hasMoreCustomers)

        // Searching "Siti" shows only active customers (archived excluded) and disambiguates identical names
        vm.onCustomerSearchQueryChange("Siti")
        advanceUntilIdle()
        val searchedState = vm.uiState.value
        val customerIds = searchedState.customers.map { it.id }.toSet()
        assertEquals(setOf(custActive1Id, custActive2Id), customerIds)

        // Identical customer names disambiguated via customerNumber and phone
        assertTrue(searchedState.customers.all { it.name == "Siti Aminah" })
        assertEquals(setOf("PEL-00001", "PEL-00002"), searchedState.customers.map { it.customerNumber }.toSet())

        // Search by customerNumber narrows down to single match
        vm.onCustomerSearchQueryChange("PEL-00002")
        advanceUntilIdle()
        assertEquals(listOf(custActive2Id), vm.uiState.value.customers.map { it.id })

        // Clearing search clears customer list
        vm.onCustomerSearchQueryChange("   ")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())

        // Active services exclude inactive service & inactive category's service
        assertEquals(
            setOf(svcKgId, svcPcsId, svcFixedId),
            state.activeServices.map { it.id }.toSet()
        )
        // Active variants exclude inactive variant
        assertEquals(
            listOf(varExpressId),
            state.activeVariantsByServiceId[svcKgId].orEmpty().map { it.id }
        )
        // Active item fees exclude inactive fee
        assertEquals(
            listOf(feeItemManualPewangiId),
            state.activeItemFeesByServiceId[svcKgId].orEmpty().map { it.id }
        )
        // Active order fees include mandatory auto, optional auto, and manual
        assertEquals(
            setOf(feeOrderMandatoryAutoId, feeOrderOptionalAutoId, feeOrderManualExpressId),
            state.activeOrderFees.map { it.id }.toSet()
        )
    }

    @Test
    fun `full multi-item order flow computes exact preview, persists atomic snapshots, and protects against double submit`() = runTest(testDispatcher) {
        seedH2License(mode = "UNLIMITED", enabled = true)
        val vm = createViewModel()

        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()

        // 1. Search and select customer PEL-00001
        vm.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        val targetCustomer = vm.uiState.value.customers.first { it.id == custActive1Id }
        vm.selectCustomer(targetCustomer)

        // 2. Line 0: KG service + variant + decimal comma weight + manual item fee
        val line0Id = vm.uiState.value.draftItems.first().lineId
        vm.selectItemService(line0Id, svcKgId)
        vm.selectItemVariant(line0Id, varExpressId)
        vm.onItemWeightKgChange(line0Id, "2,12")
        vm.toggleItemFee(line0Id, feeItemManualPewangiId)

        // Verify changing to FIXED service resets variant/fees & locks quantity to 1, then switch back to KG
        vm.addDraftItem()
        val line1Id = vm.uiState.value.draftItems[1].lineId
        vm.selectItemService(line1Id, svcFixedId)
        vm.onItemQuantityChange(line1Id, "5")
        assertEquals("1", vm.uiState.value.draftItems[1].quantityInput)

        // Now switch line 1 to Bed Cover (PCS) x 2
        vm.selectItemService(line1Id, svcPcsId)
        vm.stepItemQuantity(line1Id, +1)
        assertEquals("2", vm.uiState.value.draftItems[1].quantityInput)

        // 3. Order fees: exclude optional auto Asuransi (1_000), try toggling mandatory auto Plastik (must remain applied!)
        vm.toggleOrderFee(feeOrderOptionalAutoId)
        vm.toggleOrderFee(feeOrderMandatoryAutoId)
        vm.onNotesChange("Pisahkan pakaian putih")

        // Verify preview calculation from OrderCreationCalculator:
        // Line 0: 2,12 kg -> round UP 500g = 2,5 kg = 2500g @ 12_000/kg = 30_000 subtotal + Pewangi (1_500 * 2,5 = 3_750) = 33_750
        // Line 1: 2 pcs Bed Cover @ 25_000 = 50_000
        // Order fee: Mandatory Plastik = 2_000 (optional Asuransi excluded!)
        // Subtotal = 80_000, AdditionalFee = 5_750, GrandTotal = 85_750
        val preview = vm.uiState.value.previewPlan
        assertNotNull(preview)
        assertEquals(2500, preview!!.items[0].billableWeightGrams)
        assertEquals(30_000L, preview.items[0].lineSubtotal)
        assertEquals(3_750L, preview.items[0].lineAdditionalFee)
        assertEquals(50_000L, preview.items[1].lineSubtotal)
        assertEquals(80_000L, preview.subtotal)
        assertEquals(5_750L, preview.additionalFeeTotal)
        assertEquals(85_750L, preview.grandTotal)
        assertTrue(vm.uiState.value.canSubmit)

        // 4. Double-submit rapid calls: only one order created
        vm.submitOrder()
        vm.submitOrder()
        advanceUntilIdle()

        val success = vm.uiState.value.submissionSuccess
        assertNotNull(success)
        assertFalse(success!!.isIdempotentReplay)
        assertEquals("ORD-202503-000001", success.order.orderNumber)
        assertEquals(85_750L, success.order.grandTotal)
        assertEquals("Pisahkan pakaian putih", success.order.notes)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)

        // 5. Mutating master service price afterwards MUST NOT change persisted order snapshot
        val svcEntity = db.serviceDao().getByIdSync(bizId, svcKgId)!!
        db.serviceDao().updateSync(svcEntity.copy(basePrice = 99_000L, updatedAt = baseUtcMillis + 5000L))
        val persistedItems = db.orderDao().listItemsByOrderSync(bizId, success.order.id)
        assertEquals(12_000L, persistedItems.first { it.serviceId == svcKgId }.unitPrice)

        // 6. Close form -> ordersList refreshed from DB and contains created order
        vm.closeCreateOrder()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isCreatingOrder)
        assertEquals(listOf("ORD-202503-000001"), vm.uiState.value.ordersList.map { it.orderNumber })
    }

    @Test
    fun `invalid weight and quantity inputs show validation errors and prevent submission`() = runTest(testDispatcher) {
        val vm = createViewModel()
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()

        vm.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        vm.selectCustomer(vm.uiState.value.customers.first())
        val lineId = vm.uiState.value.draftItems.first().lineId
        vm.selectItemService(lineId, svcKgId)

        for (badWeight in listOf("", "0", "-1", "2,3456", "abc")) {
            vm.onItemWeightKgChange(lineId, badWeight)
            assertNotNull("Expected error for weight '$badWeight'", vm.uiState.value.draftItems.first().inputErrorMessage)
            assertNull(vm.uiState.value.previewPlan)
            assertFalse(vm.uiState.value.canSubmit)
        }

        vm.selectItemService(lineId, svcPcsId)
        vm.onItemQuantityChange(lineId, "0")
        assertNotNull(vm.uiState.value.draftItems.first().inputErrorMessage)
        assertFalse(vm.uiState.value.canSubmit)

        vm.submitOrder()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.submitErrorMessage)
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))
    }

    @Test
    fun `same idempotency key recovers after transient failure and handles conflict regeneration`() = runTest(testDispatcher) {
        seedH2License(mode = "UNLIMITED", enabled = true)
        val failNext = AtomicReference<OrderWriteCheckpoint?>(OrderWriteCheckpoint.AFTER_ORDER_INSERT)
        val realRepoWithHook = createOrderRepo(
            failureHook = OrderWriteFailureInjectionHook { cp ->
                if (failNext.get() == cp) {
                    throw IllegalStateException("Simulated crash")
                }
            }
        )

        val vm = createViewModel(orderCreationRepo = realRepoWithHook)
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()

        val initialKey = vm.uiState.value.draftIdempotencyKey
        vm.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        val customer = vm.uiState.value.customers.first { it.id == custActive1Id }
        vm.selectCustomer(customer)
        val lineId = vm.uiState.value.draftItems.first().lineId
        vm.selectItemService(lineId, svcPcsId)

        // First attempt fails -> draft & key preserved, 0 DB rows
        vm.submitOrder()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.submitErrorMessage)
        assertNull(vm.uiState.value.submissionSuccess)
        assertEquals(initialKey, vm.uiState.value.draftIdempotencyKey)
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))

        // Retry with same key succeeds
        failNext.set(null)
        vm.submitOrder()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.submissionSuccess)
        assertEquals("ORD-202503-000001", vm.uiState.value.submissionSuccess!!.order.orderNumber)

        // Now test IdempotencyConflict -> user edits payload while reusing old key via fake/mocked conflict
        var attempt = 0
        val conflictThenCreatedRepo = object : OrderCreationRepository {
            override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
                attempt += 1
                return if (attempt == 1) {
                    OrderCreationResult.IdempotencyConflict(
                        businessId = request.businessId,
                        idempotencyKey = request.idempotencyKey,
                        existingOrderId = "ord-existing",
                        message = "Kunci idempoten bentrok dengan payload berbeda."
                    )
                } else {
                    realRepoWithHook.createOrder(request)
                }
            }
        }
        val vmConflict = createViewModel(orderCreationRepo = conflictThenCreatedRepo)
        vmConflict.openCreateOrder(ownerUser)
        advanceUntilIdle()
        val oldKey = vmConflict.uiState.value.draftIdempotencyKey
        vmConflict.selectCustomer(customer)
        vmConflict.selectItemService(vmConflict.uiState.value.draftItems.first().lineId, svcPcsId)

        vmConflict.submitOrder()
        advanceUntilIdle()
        assertTrue(vmConflict.uiState.value.isIdempotencyConflict)
        assertFalse(vmConflict.uiState.value.canSubmit)

        vmConflict.regenerateIdempotencyKeyAfterConflict()
        assertFalse(vmConflict.uiState.value.isIdempotencyConflict)
        assertNotEquals(oldKey, vmConflict.uiState.value.draftIdempotencyKey)
        assertTrue(vmConflict.uiState.value.canSubmit)

        vmConflict.submitOrder()
        advanceUntilIdle()
        assertNotNull(vmConflict.uiState.value.submissionSuccess)
    }

    @Test
    fun `permission denied, missing entitlement, insufficient partner credit, and session reset behave safely`() = runTest(testDispatcher) {
        // 1. Employee with CUSTOMER_VIEW only (no ORDER_CREATE) -> submission blocked with AuthorizationFailure
        runBlocking {
            db.userPermissionDao().upsertPermissionAtomically(
                id = "perm-emp-cv",
                businessId = bizId,
                userId = employeeId,
                permissionCode = PermissionCode.CUSTOMER_VIEW.name,
                isAllowed = 1,
                nowUtcMillis = baseUtcMillis
            )
        }
        sessionStore.markAuthenticated(bizId, employeeId, UserRole.EMPLOYEE, empSessionId, empDeviceId)
        val vmEmp = createViewModel()
        vmEmp.openCreateOrder(employeeUser)
        advanceUntilIdle()
        assertFalse(vmEmp.uiState.value.isCustomerPermissionDenied)
        vmEmp.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        vmEmp.selectCustomer(vmEmp.uiState.value.customers.first())
        vmEmp.selectItemService(vmEmp.uiState.value.draftItems.first().lineId, svcPcsId)
        vmEmp.submitOrder()
        advanceUntilIdle()
        assertNotNull(vmEmp.uiState.value.submitErrorMessage)
        assertNull(vmEmp.uiState.value.submissionSuccess)
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))

        // 2. Missing H2 license as OWNER -> EntitlementFailure surfaced cleanly
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val vmOwner = createViewModel()
        vmOwner.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vmOwner.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        vmOwner.selectCustomer(vmOwner.uiState.value.customers.first())
        vmOwner.selectItemService(vmOwner.uiState.value.draftItems.first().lineId, svcPcsId)
        vmOwner.submitOrder()
        advanceUntilIdle()
        assertNotNull(vmOwner.uiState.value.submitErrorMessage)
        assertNull(vmOwner.uiState.value.submissionSuccess)

        // 3. PARTNER_CREDIT mode without active partner/credit -> blocked safely without crash
        seedH2License(mode = "PARTNER_CREDIT", enabled = true)
        vmOwner.submitOrder()
        advanceUntilIdle()
        assertNotNull(vmOwner.uiState.value.submitErrorMessage)
        assertNull(vmOwner.uiState.value.submissionSuccess)

        // 4. Session change resets all draft & loaded state
        vmOwner.resetForSessionChange()
        assertEquals(OrderCreationUiState(), vmOwner.uiState.value)
    }

    @Test
    fun `Compose UI flow in OrdersScreen creates order and returns to updated order list`() = runTest(testDispatcher) {
        seedH2License(mode = "UNLIMITED", enabled = true)
        val vm = createViewModel()
        val actions = OrderCreationUiActions(
            onEnsureOrdersLoaded = vm::ensureOrdersLoaded,
            onRefreshOrders = vm::refreshOrdersList,
            onOpenCreateOrder = { vm.openCreateOrder(ownerUser) },
            onStartAnotherOrder = vm::startAnotherOrder,
            onCloseCreateOrder = vm::closeCreateOrder,
            onCustomerSearchChange = vm::onCustomerSearchQueryChange,
            onRetryCustomers = vm::retryLoadCustomers,
            onLoadMoreCustomers = vm::loadMoreCustomers,
            onToggleCustomerPicker = vm::toggleCustomerPickerExpanded,
            onSelectCustomer = vm::selectCustomer,
            onRetryCatalog = vm::retryLoadCatalog,
            onAddDraftItem = vm::addDraftItem,
            onRemoveDraftItem = vm::removeDraftItem,
            onSelectItemService = vm::selectItemService,
            onSelectItemVariant = vm::selectItemVariant,
            onItemWeightKgChange = vm::onItemWeightKgChange,
            onItemQuantityChange = vm::onItemQuantityChange,
            onStepItemQuantity = vm::stepItemQuantity,
            onToggleItemFee = vm::toggleItemFee,
            onToggleOrderFee = vm::toggleOrderFee,
            onNotesChange = vm::onNotesChange,
            onRegenerateIdempotencyKey = vm::regenerateIdempotencyKeyAfterConflict,
            onDismissSubmitError = vm::dismissSubmitError,
            onSubmitOrder = vm::submitOrder
        )

        fun <T> withRenderedRoot(block: (SemanticsNode) -> T): T {
            advanceUntilIdle()
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = controller.get()
                val composeView = ComposeView(activity)
                val state = vm.uiState.value
                composeView.setContent {
                    LaundryManagementTheme {
                        LaundryAppShell(
                            selectedDestination = MainDestination.PESANAN,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash Pusat"),
                            selectedOrderFilter = OrderFilter.ALL,
                            onSelectOrderFilter = {},
                            onOpenOrdersWithFilter = {},
                            customerSearchQuery = "",
                            onCustomerSearchQueryChange = {},
                            activeUser = ownerUser,
                            orderCreationUiState = state,
                            orderCreationUiActions = actions
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
                return block(root)
            } finally {
                controller.pause().stop().destroy()
                testDispatcher.scheduler.advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        }

        // 1. OrdersScreen -> click "Buat Pesanan Baru"
        withRenderedRoot { root -> clickNode(root, "orders_create_button") }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())

        // 2. OrderCreationFormScreen -> empty query shows prompt (no list), search loads customer, then select
        withRenderedRoot { root ->
            assertNotNull(findNodeByTag(root, "order_create_screen"))
            assertNotNull(findNodeByTag(root, "order_customer_search_prompt"))
            assertNull(findNodeByTag(root, "order_customer_item_$custActive1Id"))
        }
        vm.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.customers.size)
        withRenderedRoot { root ->
            clickNode(root, "order_customer_item_$custActive1Id")
        }

        // 3. Select KG service + Express variant
        withRenderedRoot { root -> clickNode(root, "order_item_0_service_$svcKgId") }
        withRenderedRoot { root -> clickNode(root, "order_item_0_variant_$varExpressId") }

        // 4. Enter weight 2,5 -> verify preview grand total (33.000) and click Submit
        val line0Id = vm.uiState.value.draftItems.first().lineId
        vm.onItemWeightKgChange(line0Id, "2,5")
        withRenderedRoot { root ->
            val grandTotalNode = findNodeByTag(root, "order_preview_grand_total")
            assertNotNull(grandTotalNode)
            val grandTotalText = grandTotalNode!!.config.getOrNull(SemanticsProperties.Text)
                ?.joinToString("") { it.text }.orEmpty()
            assertTrue("Unexpected grand total text: $grandTotalText", grandTotalText.contains("33.000"))
            clickNode(root, "order_submit_button")
        }
        advanceUntilIdle()

        // 5. Success screen -> verify order number and click Back to List
        withRenderedRoot { root ->
            val successNumberNode = findNodeByTag(root, "order_success_number")
            assertNotNull(successNumberNode)
            val orderNumText = successNumberNode!!.config.getOrNull(SemanticsProperties.Text)
                ?.joinToString("") { it.text }.orEmpty()
            assertEquals("ORD-202503-000001", orderNumText)
            clickNode(root, "order_success_back_to_list_button")
        }
        advanceUntilIdle()

        // 6. Orders list -> persisted order card rendered
        val createdId = db.orderDao().listByBusinessSync(bizId, 10, 0).first().id
        withRenderedRoot { root ->
            assertNotNull(findNodeByTag(root, "orders_list_item_$createdId"))
        }
    }

    @Test
    fun `submitOrder handles unexpected general exception safely without losing draft or idempotency key`() = runTest(testDispatcher) {
        seedH2License(mode = "UNLIMITED", enabled = true)
        val realRepo = createOrderRepo()
        val callCount = AtomicInteger(0)
        val recordedKeys = mutableListOf<String>()
        val throwOnFirstCallRepo = object : OrderCreationRepository {
            override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
                val attempt = callCount.incrementAndGet()
                recordedKeys.add(request.idempotencyKey)
                if (attempt == 1) {
                    throw IllegalStateException("SQLITE_CORRUPT internal_table /data/data/zamira/orders.db")
                }
                return realRepo.createOrder(request)
            }
        }

        val vm = createViewModel(orderCreationRepo = throwOnFirstCallRepo)
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()

        vm.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        val customer = vm.uiState.value.customers.first { it.id == custActive1Id }
        vm.selectCustomer(customer)
        val lineId = vm.uiState.value.draftItems.first().lineId
        vm.selectItemService(lineId, svcPcsId)
        vm.onNotesChange("Catatan penting jangan hilang")
        val initialKey = vm.uiState.value.draftIdempotencyKey

        vm.submitOrder()
        advanceUntilIdle()

        val afterError = vm.uiState.value
        assertFalse(afterError.isSubmitting)
        assertNull(afterError.submissionSuccess)
        val errorMsg = afterError.submitErrorMessage
        assertNotNull(errorMsg)
        assertFalse(errorMsg!!.contains("SQLITE_CORRUPT", ignoreCase = true))
        assertFalse(errorMsg.contains("/data/data", ignoreCase = true))
        assertFalse(errorMsg.contains("IllegalStateException", ignoreCase = true))
        assertEquals(custActive1Id, afterError.selectedCustomer?.id)
        assertEquals(svcPcsId, afterError.draftItems.single().serviceId)
        assertEquals("Catatan penting jangan hilang", afterError.notesInput)
        assertEquals(initialKey, afterError.draftIdempotencyKey)
        assertTrue(afterError.canSubmit)
        // Ensure no automatic retry ran
        assertEquals(1, callCount.get())

        // User retries manually with the exact same draft & idempotency key
        vm.submitOrder()
        advanceUntilIdle()

        val afterRetry = vm.uiState.value
        assertFalse(afterRetry.isSubmitting)
        assertNull(afterRetry.submitErrorMessage)
        assertNotNull(afterRetry.submissionSuccess)
        assertEquals(2, callCount.get())
        assertEquals(listOf(initialKey, initialKey), recordedKeys)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
    }

    @Test
    fun `submitOrder preserves CancellationException semantics and isolates mid-flight session switches and double submits`() = runTest(testDispatcher) {
        seedH2License(mode = "UNLIMITED", enabled = true)
        val realRepo = createOrderRepo()

        // Part 1: Direct CancellationException resets isSubmitting cleanly without error banner
        val cancelFirstRepo = object : OrderCreationRepository {
            val attempts = AtomicInteger(0)
            override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
                if (attempts.incrementAndGet() == 1) {
                    throw CancellationException("Coroutine job cancelled externally")
                }
                return realRepo.createOrder(request)
            }
        }
        val vmCancel = createViewModel(orderCreationRepo = cancelFirstRepo)
        vmCancel.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vmCancel.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        vmCancel.selectCustomer(vmCancel.uiState.value.customers.first { it.id == custActive1Id })
        vmCancel.selectItemService(vmCancel.uiState.value.draftItems.first().lineId, svcPcsId)
        val keyBeforeCancel = vmCancel.uiState.value.draftIdempotencyKey

        vmCancel.submitOrder()
        advanceUntilIdle()
        assertFalse(vmCancel.uiState.value.isSubmitting)
        assertNull(vmCancel.uiState.value.submitErrorMessage)
        assertNull(vmCancel.uiState.value.submissionSuccess)
        assertEquals(keyBeforeCancel, vmCancel.uiState.value.draftIdempotencyKey)
        assertTrue(vmCancel.uiState.value.canSubmit)

        // Subsequent submit succeeds once (confirming submissionInFlight was released)
        vmCancel.submitOrder()
        advanceUntilIdle()
        assertNotNull(vmCancel.uiState.value.submissionSuccess)

        // Part 2: Suspended in-flight submit guards double-submit AND isolates session switch
        val firstGate = CompletableDeferred<OrderCreationResult>()
        val secondGate = CompletableDeferred<OrderCreationResult>()
        val dispatchCount = AtomicInteger(0)
        val gatedRepo = object : OrderCreationRepository {
            override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
                val idx = dispatchCount.incrementAndGet()
                return if (idx == 1) {
                    firstGate.await()
                } else {
                    secondGate.await()
                }
            }
        }
        val vmSwitch = createViewModel(orderCreationRepo = gatedRepo)
        vmSwitch.syncSessionContext(ownerUser)
        vmSwitch.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vmSwitch.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        vmSwitch.selectCustomer(vmSwitch.uiState.value.customers.first { it.id == custActive1Id })
        vmSwitch.selectItemService(vmSwitch.uiState.value.draftItems.first().lineId, svcPcsId)

        // Double-submit while first request is suspended -> only 1 repo call dispatched
        vmSwitch.submitOrder()
        vmSwitch.submitOrder()
        assertTrue(vmSwitch.uiState.value.isSubmitting)
        assertEquals(0, dispatchCount.get())
        // Run queued coroutine up to suspension at firstGate.await()
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, dispatchCount.get())

        // Switch session while first submit is still suspended -> state resets & old submit cancelled
        vmSwitch.syncSessionContext(employeeUser)
        assertFalse(vmSwitch.uiState.value.isCreatingOrder)
        assertFalse(vmSwitch.uiState.value.isSubmitting)
        assertNull(vmSwitch.uiState.value.submissionSuccess)
        assertNull(vmSwitch.uiState.value.submitErrorMessage)
        assertEquals(employeeId, vmSwitch.uiState.value.activeActorId)

        // Start & launch a second submit in the new session, then release firstGate afterward:
        // Cancelled first job must NOT overwrite new session state or clear submissionInFlight for job #2.
        runBlocking {
            db.userPermissionDao().upsertPermissionAtomically(
                id = "perm-emp-cv-switch",
                businessId = bizId,
                userId = employeeId,
                permissionCode = PermissionCode.CUSTOMER_VIEW.name,
                isAllowed = 1,
                nowUtcMillis = baseUtcMillis
            )
            db.userPermissionDao().upsertPermissionAtomically(
                id = "perm-emp-oc-switch",
                businessId = bizId,
                userId = employeeId,
                permissionCode = PermissionCode.ORDER_CREATE.name,
                isAllowed = 1,
                nowUtcMillis = baseUtcMillis
            )
        }
        sessionStore.markAuthenticated(bizId, employeeId, UserRole.EMPLOYEE, empSessionId, empDeviceId)
        vmSwitch.openCreateOrder(employeeUser)
        advanceUntilIdle()
        vmSwitch.onCustomerSearchQueryChange("PEL-00002")
        advanceUntilIdle()
        vmSwitch.selectCustomer(vmSwitch.uiState.value.customers.first { it.id == custActive2Id })
        vmSwitch.selectItemService(vmSwitch.uiState.value.draftItems.first().lineId, svcPcsId)
        vmSwitch.submitOrder()
        testDispatcher.scheduler.runCurrent()
        assertEquals(2, dispatchCount.get())
        assertTrue(vmSwitch.uiState.value.isSubmitting)

        // Complete old deferred (from cancelled session #1) - new session #2 must stay submitting!
        firstGate.complete(
            OrderCreationResult.TransactionFailure(
                reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                message = "Old session error must not leak"
            )
        )
        testDispatcher.scheduler.runCurrent()
        assertTrue(vmSwitch.uiState.value.isSubmitting)
        assertNull(vmSwitch.uiState.value.submitErrorMessage)

        // While job #2 is still in flight, a duplicate click on job #2 is still blocked by submissionInFlight
        vmSwitch.submitOrder()
        testDispatcher.scheduler.runCurrent()
        assertEquals(2, dispatchCount.get())

        // Complete job #2 with real order
        val empOrderResult = realRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = custActive2Id,
                idempotencyKey = vmSwitch.uiState.value.draftIdempotencyKey,
                items = listOf(com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput(serviceId = svcPcsId, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        secondGate.complete(empOrderResult)
        advanceUntilIdle()
        assertFalse(vmSwitch.uiState.value.isSubmitting)
        assertNotNull(vmSwitch.uiState.value.submissionSuccess)
        assertEquals(custActive2Id, vmSwitch.uiState.value.submissionSuccess!!.order.customerId)
    }

    @Test
    fun `OrderReadRepositoryImpl enforces session validation, active user, lock or end state, and tenant isolation`() = runTest(testDispatcher) {
        // Note: PermissionCode defines 9 approved codes (none for reading orders list).
        // Therefore OrderReadRepositoryImpl validates business/actor/session/tenant isolation
        // without inventing an unapproved permission code.
        seedH2License(mode = "UNLIMITED", enabled = true)
        val createRepo = createOrderRepo()
        val readRepo = OrderReadRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher
        )

        // Seed order in primary bizId
        val biz1Created = createRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = custActive1Id,
                idempotencyKey = "read-audit-biz1-1",
                items = listOf(com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput(serviceId = svcPcsId, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(biz1Created is OrderCreationResult.Created)

        // Seed second tenant biz-b63-2 and create an order there
        val biz2Id = "biz-b63-2"
        val owner2Id = "own-b63-2"
        val sess2Id = "sess-own-b63-2"
        val dev2Id = "dev-b63-2"
        val cust2Id = "cust-b63-tenant2"
        val cat2Id = "cat-b63-tenant2"
        val svc2Id = "svc-b63-tenant2"
        val owner2PinHash = pinHasher.hashPin("654321")
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = biz2Id,
                    centralBusinessId = null,
                    businessName = "Laundry Tenant 2",
                    ownerName = "Pemilik 2",
                    ownerPhone = "0819000002",
                    businessAddress = null,
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    identityVerifiedAt = null,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = owner2Id,
                    businessId = biz2Id,
                    displayName = "Pemilik 2",
                    phone = "0819000002",
                    pinHash = owner2PinHash.pinHash,
                    pinSalt = owner2PinHash.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = dev2Id,
                    businessId = biz2Id,
                    deviceName = "POS Tenant 2",
                    deviceType = "TABLET",
                    appInstallationId = "inst-b63-t2",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = sess2Id,
                    businessId = biz2Id,
                    userId = owner2Id,
                    deviceId = dev2Id,
                    status = UserSessionStatus.ACTIVE.name,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = cust2Id,
                    businessId = biz2Id,
                    customerNumber = "PEL-00001",
                    name = "Pelanggan Tenant 2",
                    normalizedName = "pelanggan tenant 2",
                    phone = "08120000999",
                    normalizedPhone = "08120000999",
                    address = null,
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = cat2Id,
                    businessId = biz2Id,
                    name = "Kiloan T2",
                    code = "KILOAN_T2",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svc2Id,
                    businessId = biz2Id,
                    categoryId = cat2Id,
                    serviceCode = "T2_PCS",
                    name = "Layanan T2",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 10_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = db,
                businessId = biz2Id,
                actorUserId = owner2Id,
                nowUtcMillis = baseUtcMillis
            )
        }
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val claims2 = H2TestSigningFixture.buildClaimsJson(
            businessId = biz2Id,
            centralLicenseId = "cl-b63-2",
            licenseVersion = 1L,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
            lastValidatedAt = baseUtcMillis,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
        )
        h2.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = biz2Id,
                centralLicenseId = "cl-b63-2",
                rawClaimsJson = claims2,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims2),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = h2KeyId
            )
        )
        sessionStore.markAuthenticated(biz2Id, owner2Id, UserRole.OWNER, sess2Id, dev2Id)
        val biz2Created = createRepo.createOrder(
            OrderCreateRequest(
                businessId = biz2Id,
                customerId = cust2Id,
                idempotencyKey = "read-audit-biz2-1",
                items = listOf(com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput(serviceId = svc2Id, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(biz2Created is OrderCreationResult.Created)

        // 1. Tenant isolation: Owner 1 only sees bizId orders, never biz2Id
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val ownerRead = readRepo.listOrders()
        assertTrue(ownerRead is OrderListResult.Success)
        val ownerOrders = (ownerRead as OrderListResult.Success).orders
        assertEquals(1, ownerOrders.size)
        assertEquals(bizId, ownerOrders.single().businessId)
        assertEquals((biz1Created as OrderCreationResult.Created).order.id, ownerOrders.single().id)

        // 2. Unauthenticated session -> UnauthenticatedSession
        sessionStore.clear()
        assertEquals(OrderListResult.UnauthenticatedSession, readRepo.listOrders())

        // 3. Cross-tenant actor mismatch -> InvalidSession
        sessionStore.markAuthenticated(bizId, owner2Id, UserRole.OWNER, ownerSessionId, deviceId)
        assertEquals(OrderListResult.InvalidSession, readRepo.listOrders())

        // 4. Locked session -> InvalidSession
        sessionStore.markAuthenticated(bizId, employeeId, UserRole.EMPLOYEE, empSessionId, empDeviceId)
        assertTrue(readRepo.listOrders() is OrderListResult.Success)
        assertEquals(1, db.userSessionDao().lockActiveSessionSync(empSessionId, bizId, baseUtcMillis + 100L))
        assertEquals(OrderListResult.InvalidSession, readRepo.listOrders())

        // 5. Ended session -> InvalidSession
        assertEquals(1, db.userSessionDao().resumeLockedSessionSync(empSessionId, bizId, baseUtcMillis + 200L))
        assertTrue(readRepo.listOrders() is OrderListResult.Success)
        assertEquals(1, db.userSessionDao().endSessionSync(empSessionId, bizId, baseUtcMillis + 300L))
        assertEquals(OrderListResult.InvalidSession, readRepo.listOrders())

        // 6. Inactive user -> InvalidSession
        val empSessActive2 = "sess-emp-b63-active2"
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = empSessActive2,
                businessId = bizId,
                userId = employeeId,
                deviceId = empDeviceId,
                status = UserSessionStatus.ACTIVE.name,
                startedAt = baseUtcMillis + 400L,
                lastActivityAt = baseUtcMillis + 400L
            )
        )
        sessionStore.markAuthenticated(bizId, employeeId, UserRole.EMPLOYEE, empSessActive2, empDeviceId)
        assertEquals(1, db.userDao().updateEmployeeStatusSync(employeeId, bizId, UserStatus.INACTIVE.name))
        assertEquals(OrderListResult.InvalidSession, readRepo.listOrders())

        // 7. Inactive business -> InvalidSession
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val existingBiz = db.businessDao().getBusinessByIdSync(bizId)!!
        runBlocking {
            db.businessDao().update(existingBiz.copy(businessStatus = BusinessStatus.INACTIVE.name))
        }
        assertEquals(OrderListResult.InvalidSession, readRepo.listOrders())
    }

    @Test
    fun `OrdersScreen hides WAITING_QC chip, falls back WAITING_QC filter to ALL, and keeps other filters working`() {
        val sampleOrders = listOf(
            OrderSummaryItem(
                id = "ord-filter-new",
                businessId = bizId,
                customerId = custActive1Id,
                customerName = "Siti Baru",
                customerNumber = "PEL-00001",
                orderNumber = "ORD-202503-000001",
                orderStatus = OrderStatus.RECEIVED,
                paymentStatus = PaymentStatus.UNPAID,
                itemCount = 1,
                subtotal = 15_000L,
                discountTotal = 0L,
                additionalFeeTotal = 0L,
                grandTotal = 15_000L,
                notes = null,
                createdAt = baseUtcMillis
            ),
            OrderSummaryItem(
                id = "ord-filter-proc",
                businessId = bizId,
                customerId = custActive1Id,
                customerName = "Budi Proses",
                customerNumber = "PEL-00002",
                orderNumber = "ORD-202503-000002",
                orderStatus = OrderStatus.IN_PROGRESS,
                paymentStatus = PaymentStatus.UNPAID,
                itemCount = 2,
                subtotal = 30_000L,
                discountTotal = 0L,
                additionalFeeTotal = 0L,
                grandTotal = 30_000L,
                notes = null,
                createdAt = baseUtcMillis + 1000L
            ),
            OrderSummaryItem(
                id = "ord-filter-ready",
                businessId = bizId,
                customerId = custActive1Id,
                customerName = "Ani Siap",
                customerNumber = "PEL-00003",
                orderNumber = "ORD-202503-000003",
                orderStatus = OrderStatus.READY_FOR_HANDOVER,
                paymentStatus = PaymentStatus.PAID,
                itemCount = 1,
                subtotal = 20_000L,
                discountTotal = 0L,
                additionalFeeTotal = 0L,
                grandTotal = 20_000L,
                notes = null,
                createdAt = baseUtcMillis + 2000L
            )
        )
        val uiState = OrderCreationUiState(
            hasLoadedOrders = true,
            ordersList = sampleOrders
        )
        val filterCallbackLog = mutableListOf<OrderFilter>()

        fun <T> renderOrders(filter: OrderFilter, block: (SemanticsNode) -> T): T {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = controller.get()
                val composeView = ComposeView(activity)
                composeView.setContent {
                    LaundryManagementTheme {
                        OrdersScreen(
                            selectedFilter = filter,
                            onSelectFilter = { filterCallbackLog.add(it) },
                            activeUser = ownerUser,
                            orderCreationUiState = uiState,
                            orderCreationUiActions = OrderCreationUiActions()
                        )
                    }
                }
                activity.setContentView(composeView)
                val looper = Shadows.shadowOf(Looper.getMainLooper())
                looper.idle()
                repeat(5) {
                    looper.idleFor(java.time.Duration.ofMillis(16))
                    looper.idle()
                }
                val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
                return block(root)
            } finally {
                controller.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        }

        // 1. WAITING_QC filter chip is NOT rendered, other 4 chips ARE rendered
        // and external WAITING_QC state falls back to ALL (selects ALL chip & renders all orders)
        renderOrders(OrderFilter.WAITING_QC) { root ->
            assertNull(findNodeByTag(root, "orders_filter_waiting_qc"))
            val allChip = findNodeByTag(root, "orders_filter_all")
            assertNotNull(allChip)
            assertEquals(true, allChip!!.config.getOrNull(SemanticsProperties.Selected))
            assertNotNull(findNodeByTag(root, "orders_filter_new"))
            assertNotNull(findNodeByTag(root, "orders_filter_in_progress"))
            assertNotNull(findNodeByTag(root, "orders_filter_ready"))
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-filter-new"))
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-filter-proc"))
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-filter-ready"))
            clickNode(root, "orders_filter_new")
        }
        assertTrue(filterCallbackLog.contains(OrderFilter.NEW))

        // 2. Active filters NEW / IN_PROGRESS / READY keep filtering properly
        renderOrders(OrderFilter.NEW) { root ->
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-filter-new"))
            assertNull(findNodeByTag(root, "orders_list_item_ord-filter-proc"))
            assertNull(findNodeByTag(root, "orders_list_item_ord-filter-ready"))
        }
        renderOrders(OrderFilter.IN_PROGRESS) { root ->
            assertNull(findNodeByTag(root, "orders_list_item_ord-filter-new"))
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-filter-proc"))
            assertNull(findNodeByTag(root, "orders_list_item_ord-filter-ready"))
        }
        renderOrders(OrderFilter.READY) { root ->
            assertNull(findNodeByTag(root, "orders_list_item_ord-filter-new"))
            assertNull(findNodeByTag(root, "orders_list_item_ord-filter-proc"))
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-filter-ready"))
        }
    }

    @Test
    fun `customer search on new order form keeps list empty on blank query, shows not found without fallback, and preserves selected customer on query change`() = runTest(testDispatcher) {
        val vm = createViewModel()
        val actions = OrderCreationUiActions(
            onCustomerSearchChange = vm::onCustomerSearchQueryChange,
            onSelectCustomer = vm::selectCustomer,
            onCloseCreateOrder = vm::closeCreateOrder
        )

        fun <T> renderCreateForm(block: (SemanticsNode) -> T): T {
            advanceUntilIdle()
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = controller.get()
                val composeView = ComposeView(activity)
                composeView.setContent {
                    LaundryManagementTheme {
                        OrderCreationFormScreen(
                            uiState = vm.uiState.value,
                            actions = actions
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
                return block(root)
            } finally {
                controller.pause().stop().destroy()
                testDispatcher.scheduler.advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        }

        // 1. Open Create Order -> query empty -> no customers loaded or displayed
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())
        assertEquals("", vm.uiState.value.customerSearchQuery)
        renderCreateForm { root ->
            assertNotNull(findNodeByTag(root, "order_customer_search_prompt"))
            assertNull(findNodeByTag(root, "order_customer_not_found"))
            assertNull(findNodeByTag(root, "order_customer_item_$custActive1Id"))
        }

        // 2. Whitespace-only query does not trigger customer listing
        vm.onCustomerSearchQueryChange("   ")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())
        renderCreateForm { root ->
            assertNotNull(findNodeByTag(root, "order_customer_search_prompt"))
            assertNull(findNodeByTag(root, "order_customer_item_$custActive1Id"))
        }

        // 3. Matching query loads only matching active customers (not archived)
        vm.onCustomerSearchQueryChange("PEL-00001")
        advanceUntilIdle()
        assertEquals(listOf(custActive1Id), vm.uiState.value.customers.map { it.id })
        renderCreateForm { root ->
            assertNotNull(findNodeByTag(root, "order_customer_item_$custActive1Id"))
            assertNull(findNodeByTag(root, "order_customer_item_$custActive2Id"))
            assertNull(findNodeByTag(root, "order_customer_item_$custArchivedId"))
            clickNode(root, "order_customer_item_$custActive1Id")
        }
        assertEquals(custActive1Id, vm.uiState.value.selectedCustomer?.id)

        // 4. Unmatched query shows "Pelanggan tidak ditemukan" without fallback, and preserves selectedCustomer
        vm.onCustomerSearchQueryChange("Tidak Ada Pelanggan XYZ")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())
        assertEquals(custActive1Id, vm.uiState.value.selectedCustomer?.id)
        renderCreateForm { root ->
            assertNotNull(findNodeByTag(root, "order_customer_not_found"))
            assertNull(findNodeByTag(root, "order_customer_item_$custActive1Id"))
            assertNull(findNodeByTag(root, "order_customer_item_$custActive2Id"))
            assertNotNull(findNodeByTag(root, "order_selected_customer_card"))
        }

        // 5. Clearing search clears displayed list WITHOUT clearing selectedCustomer
        vm.onCustomerSearchQueryChange("")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())
        assertEquals(custActive1Id, vm.uiState.value.selectedCustomer?.id)
        renderCreateForm { root ->
            assertNotNull(findNodeByTag(root, "order_customer_search_prompt"))
            assertNull(findNodeByTag(root, "order_customer_not_found"))
            assertNotNull(findNodeByTag(root, "order_selected_customer_card"))
        }
    }

    private fun clickNode(root: SemanticsNode, tag: String) {
        val node = findNodeByTag(root, tag)
        if (node == null) {
            val allTags = mutableListOf<String>()
            fun collect(n: SemanticsNode) {
                n.config.getOrNull(SemanticsProperties.TestTag)?.let { allTags.add(it) }
                n.children.forEach { collect(it) }
            }
            collect(root)
            error("SemanticsNode with tag '$tag' not found. Available tags: $allTags")
        }
        val action = node.config.getOrNull(SemanticsActions.OnClick)
            ?: error("SemanticsNode '$tag' has no OnClick action")
        assertTrue("Click action returned false for '$tag'", action.action?.invoke() == true)
    }

    private fun findRootForTest(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                val found = findRootForTest(view.getChildAt(index))
                if (found != null) return found
            }
        }
        return null
    }

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
    }
}

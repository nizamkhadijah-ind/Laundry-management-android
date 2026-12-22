package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderManualAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditDirection
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditTransactionType
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationViewModel
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3B7EndToEndAndM2IntegrationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private val testDispatcher = StandardTestDispatcher()
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private lateinit var h2KeyId: String
    private lateinit var h2KeyPair: KeyPair
    private lateinit var e13KeyId: String
    private lateinit var e13KeyPair: KeyPair

    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)

    private val contractedRuleValidator = object : PartnerCreditRuleBusinessValidator {
        override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
            PartnerRuleResult.Verified(rule)
    }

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
        h2KeyId = "m3b7-h2-key"
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyId = "m3b7-e13-key"
        e13KeyPair = E13TestSigningFixture.generateKeyPair()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun createCalculator(): OrderCreationCalculator = OrderCreationCalculator(
        payloadHasher = OrderCanonicalPayloadHasher(jcs),
        jcsCanonicalizer = jcs
    )

    private fun createCustomerRepo(): CustomerRepositoryImpl = CustomerRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        ioDispatcher = testDispatcher,
        utcTimeProvider = { clockMillis.get() }
    )

    private fun createCatalogRepo(): ServiceCatalogRepositoryImpl = ServiceCatalogRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        ioDispatcher = testDispatcher,
        utcTimeProvider = { clockMillis.get() }
    )

    private fun createOrderCreateRepo(): OrderCreationRepositoryImpl {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        return OrderCreationRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
        h2LicenseVerificationService = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            databaseOperationCoordinator = coordinator,
            clockMillis = { clockMillis.get() }
        ),
        perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = contractedRuleValidator,
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerCreditLotRepository = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
            database = db,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        ),
        databaseOperationCoordinator = coordinator,
        calculator = createCalculator(),
        ioDispatcher = testDispatcher,
        utcTimeProvider = { clockMillis.get() }
    )
    }

    private fun createOrderReadRepo(): OrderReadRepositoryImpl = OrderReadRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        ioDispatcher = testDispatcher
    )

    private fun createViewModel(
        customerRepo: CustomerRepositoryImpl = createCustomerRepo(),
        catalogRepo: ServiceCatalogRepositoryImpl = createCatalogRepo(),
        orderCreateRepo: OrderCreationRepositoryImpl = createOrderCreateRepo(),
        orderReadRepo: OrderReadRepositoryImpl = createOrderReadRepo()
    ): OrderCreationViewModel {
        val seq = AtomicInteger(0)
        return OrderCreationViewModel(
            customerRepository = customerRepo,
            serviceCatalogRepository = catalogRepo,
            orderCreationCalculator = createCalculator(),
            orderCreationRepository = orderCreateRepo,
            orderReadRepository = orderReadRepo,
            uuidProvider = { "vm-uuid-${seq.incrementAndGet()}-${UUID.randomUUID()}" }
        )
    }

    private suspend fun bootstrapRealOwnerSession(
        businessName: String = "Zamira Wash E2E",
        ownerName: String = "Nizam Owner"
    ): Pair<String, User> {
        val onboardingRepo = OnboardingRepositoryImpl(
            database = db,
            pinHasher = pinHasher,
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val setup = onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = businessName,
                businessAddress = "Jl. Merdeka No. 1",
                ownerName = ownerName,
                ownerPhone = "08129990001",
                pin = "123456",
                confirmPin = "123456"
            )
        ) as InitialSetupResult.Success

        val installationStore = InMemoryInstallationIdentityStore { "install-${setup.outcome.business.id}" }
        val deviceRepo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = installationStore,
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val deviceRes = deviceRepo.ensureCurrentDeviceRegistered(
            businessId = setup.outcome.business.id,
            deviceName = "POS Utama",
            deviceType = DeviceType.TABLET
        ) as DeviceRegistrationResult.Success

        val userSessionRepo = UserSessionRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            pinHasher = pinHasher,
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() }
        )
        val sessRes = userSessionRepo.startSessionAfterSetup(
            businessId = setup.outcome.business.id,
            userId = setup.outcome.owner.id,
            deviceId = deviceRes.device.id
        ) as SessionActionResult.Active
        assertEquals(UserSessionStatus.ACTIVE, sessRes.session.status)
        return setup.outcome.business.id to setup.outcome.owner
    }

    private fun seedH2License(businessId: String, mode: String, version: Long) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = businessId,
            centralLicenseId = "cl-$businessId",
            licenseVersion = version,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
            lastValidatedAt = baseUtcMillis,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"$mode"}}"""
        )
        val res = h2.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = businessId,
                centralLicenseId = "cl-$businessId",
                rawClaimsJson = claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = h2KeyId
            )
        )
        assertTrue("H2 seed failed: $res", res is H2VerificationResult.Verified)
    }

    private fun seedPartnerCreditInfrastructure(businessId: String, creditsGranted: Long): String {
        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        )
        val profileId = "partner-prof-$businessId"
        val pending = profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = businessId,
                partnerCode = "MITRA-E2E",
                rowIdForInsert = profileId
            )
        )
        assertTrue(pending is PartnerProfileResult.Verified<*>)
        val claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
            businessId = businessId,
            partnerCode = "MITRA-E2E",
            profileId = profileId,
            issuedAt = baseUtcMillis
        )
        val activated = profileRepo.activateProfileFromServerSync(
            AuthenticatedPartnerActivationRequest(
                businessId = businessId,
                partnerCode = "MITRA-E2E",
                profileId = profileId,
                syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, h2KeyId, h2KeyPair, claims)
            )
        )
        assertTrue(activated is PartnerProfileResult.Verified<*>)

        val ruleRepo = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = contractedRuleValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val syncedRule = ruleRepo.syncCentralRule(
            PartnerTestSigningFixture.buildTestE12Envelope(
                businessId = businessId,
                centralRuleId = "rule-$businessId",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"schema_version":1,"credits_per_order":1}""",
                effectiveFrom = baseUtcMillis - 10_000L
            )
        )
        assertTrue(syncedRule is PartnerRuleResult.Verified)

        val lotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        )
        val grantClaims = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = "grant-e2e-$businessId",
            businessId = businessId,
            partnerProfileId = profileId,
            creditsGranted = creditsGranted,
            grantedAt = baseUtcMillis - 5_000L
        )
        val grantRes = lotRepo.ingestSignedGrant(
            E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = businessId,
                expectedPartnerProfileId = profileId,
                rawGrantPayloadJson = grantClaims,
                keyId = e13KeyId,
                keyPair = e13KeyPair,
                rowIdForInsert = "lot-e2e-$businessId",
                jcs = jcs
            )
        ) as E13CreditLotResult.Verified<E13GrantIngestionOutcome>
        return grantRes.value.lot.id
    }

    private fun assertForeignKeysClean() {
        db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            assertEquals("Expected zero foreign_key_check violations", 0, cursor.count)
        }
    }

    @Test
    fun `E2E flow through real M2 repositories, ViewModel, B6-1 atomic repo, and OrderReadRepository succeeds in UNLIMITED and PARTNER_CREDIT`() = runTest(testDispatcher) {
        // 1. Real onboarding + device + session setup
        val (bizId, ownerUser) = bootstrapRealOwnerSession()
        seedH2License(businessId = bizId, mode = "UNLIMITED", version = 1L)

        // 2. Real M2 Customer (walk-in with nullable phone & no membership) + Catalog creation
        val customerRepo = createCustomerRepo()
        val catalogRepo = createCatalogRepo()
        val walkIn = (customerRepo.createCustomer(
            name = "Pelanggan Walk-In",
            phone = null,
            address = null,
            notes = "Tanpa HP"
        ) as CustomerMutationResult.Success).customer
        assertNull(walkIn.phone)

        val svcKg = (catalogRepo.createService(
            categoryId = FixedServiceCategory.KILOAN.code,
            serviceCode = "KG_E2E",
            name = "Cuci Lipat E2E",
            unitCode = ServiceUnitCode.KG,
            pricingMode = ServicePricingMode.PER_WEIGHT,
            basePrice = 8_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service
        val varKgAdj = (catalogRepo.createVariant(
            serviceId = svcKg.id,
            variantCode = "KILAT_ADJ",
            name = "Kilat +2000/kg",
            pricingMode = VariantPricingMode.PRICE_ADJUSTMENT,
            fixedPrice = null,
            adjustmentType = VariantAdjustmentType.FIXED_AMOUNT,
            adjustmentValue = 2_000L,
            minimumWeightGrams = 1_500L,
            minimumFee = null,
            weightRoundingMode = WeightRoundingMode.UP,
            weightRoundingIncrementGrams = 500L,
            estimatedDurationMinutes = 360,
            cutoffTime = null
        ) as ServiceVariantMutationResult.Success).variant

        val svcPair = (catalogRepo.createService(
            categoryId = FixedServiceCategory.SEPATU.code,
            serviceCode = "PAIR_E2E",
            name = "Cuci Sepatu",
            unitCode = ServiceUnitCode.PAIR,
            pricingMode = ServicePricingMode.PER_UNIT,
            basePrice = 25_000L,
            estimatedDurationMinutes = 2880,
            description = null
        ) as ServiceMutationResult.Success).service

        val svcFixed = (catalogRepo.createService(
            categoryId = FixedServiceCategory.SATUAN.code,
            serviceCode = "FIXED_E2E",
            name = "Dry Clean Jas",
            unitCode = ServiceUnitCode.PCS,
            pricingMode = ServicePricingMode.FIXED,
            basePrice = 40_000L,
            estimatedDurationMinutes = 2880,
            description = null
        ) as ServiceMutationResult.Success).service

        val feeItemManual = (catalogRepo.createAdditionalFee(
            serviceId = svcKg.id,
            feeCode = "PEWANGI_E2E",
            name = "Pewangi Sakura",
            applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
            calculationType = FeeCalculationType.FIXED,
            amount = 2_500L,
            percentageBasisPoints = null,
            isOptional = true,
            applicationMode = FeeApplicationMode.MANUAL,
            description = null
        ) as ServiceAdditionalFeeMutationResult.Success).fee

        val feeOrderAuto = (catalogRepo.createAdditionalFee(
            serviceId = null,
            feeCode = "PLASTIK_E2E",
            name = "Plastik Packing",
            applicabilityScope = FeeApplicabilityScope.ORDER,
            calculationType = FeeCalculationType.FIXED,
            amount = 1_500L,
            percentageBasisPoints = null,
            isOptional = false,
            applicationMode = FeeApplicationMode.AUTOMATIC,
            description = null
        ) as ServiceAdditionalFeeMutationResult.Success).fee
        assertNotNull(feeOrderAuto)

        // 3. Drive real OrderCreationViewModel -> UNLIMITED order
        val vm = createViewModel(customerRepo = customerRepo, catalogRepo = catalogRepo)
        vm.syncSessionContext(ownerUser)
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.customers.isEmpty())
        vm.onCustomerSearchQueryChange("Pelanggan Walk-In")
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.customers.size)
        vm.selectCustomer(vm.uiState.value.customers.single())

        val line1 = vm.uiState.value.draftItems.single().lineId
        vm.selectItemService(line1, svcKg.id)
        vm.selectItemVariant(line1, varKgAdj.id)
        vm.onItemWeightKgChange(line1, "1.2") // rounds up 1.5kg -> 1500g * (8000+2000)/1000 = 15_000
        vm.toggleItemFee(line1, feeItemManual.id) // +2_500

        vm.addDraftItem()
        val line2 = vm.uiState.value.draftItems[1].lineId
        vm.selectItemService(line2, svcPair.id)
        vm.onItemQuantityChange(line2, "2") // 2 * 25_000 = 50_000

        vm.addDraftItem()
        val line3 = vm.uiState.value.draftItems[2].lineId
        vm.selectItemService(line3, svcFixed.id) // 40_000

        // Subtotal = 15_000 + 50_000 + 40_000 = 105_000; fees = 2_500 + 1_500 = 4_000; grand = 109_000
        val previewUnlimited = vm.uiState.value.previewPlan!!
        assertEquals(105_000L, previewUnlimited.subtotal)
        assertEquals(4_000L, previewUnlimited.additionalFeeTotal)
        assertEquals(109_000L, previewUnlimited.grandTotal)
        assertTrue(vm.uiState.value.canSubmit)

        vm.submitOrder()
        advanceUntilIdle()

        val successUnlimited = vm.uiState.value.submissionSuccess
        assertNotNull(successUnlimited)
        val order1 = successUnlimited!!.order
        assertEquals("ORD-202503-000001", order1.orderNumber)
        assertEquals(previewUnlimited.subtotal, order1.subtotal)
        assertEquals(previewUnlimited.additionalFeeTotal, order1.additionalFeeTotal)
        assertEquals(previewUnlimited.grandTotal, order1.grandTotal)
        assertEquals(3, order1.items.size)
        assertEquals(2, order1.adjustments.size)

        // Verify no customer duplication & zero E13/E14/E15 in UNLIMITED
        assertEquals(1, db.customerDao().countByBusinessSync(bizId))
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
        assertEquals(0, db.partnerCreditLotDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertEquals(1, db.auditLogDao().listByEntitySync(bizId, AuditAction.ORDER_CREATED, AuditEntityType.ORDER, order1.id).size)

        // Read back via OrderReadRepositoryImpl + VM list
        val readRepo = createOrderReadRepo()
        val read1 = (readRepo.listOrders() as OrderListResult.Success).orders
        assertEquals(1, read1.size)
        assertEquals(order1.id, read1.single().id)
        assertEquals(order1.orderNumber, read1.single().orderNumber)
        assertEquals(walkIn.id, read1.single().customerId)
        assertEquals("Pelanggan Walk-In", read1.single().customerName)
        assertEquals(3, read1.single().itemCount)
        assertEquals(109_000L, read1.single().grandTotal)
        vm.closeCreateOrder()
        advanceUntilIdle()
        assertEquals(read1, vm.uiState.value.ordersList)

        // 4. Switch to PARTNER_CREDIT + seed E11/E12/E13, then submit another order through VM
        seedH2License(businessId = bizId, mode = "PARTNER_CREDIT", version = 2L)
        val lotId = seedPartnerCreditInfrastructure(businessId = bizId, creditsGranted = 3L)

        vm.startAnotherOrder()
        advanceUntilIdle()
        vm.onCustomerSearchQueryChange("Pelanggan Walk-In")
        advanceUntilIdle()
        vm.selectCustomer(vm.uiState.value.customers.single())
        val pcLine = vm.uiState.value.draftItems.single().lineId
        vm.selectItemService(pcLine, svcKg.id)
        vm.onItemWeightKgChange(pcLine, "2.5") // no variant -> 2500 * 8000 / 1000 = 20_000
        val previewPartner = vm.uiState.value.previewPlan!!
        assertEquals(20_000L, previewPartner.subtotal)
        assertEquals(1_500L, previewPartner.additionalFeeTotal)
        assertEquals(21_500L, previewPartner.grandTotal)

        vm.submitOrder()
        advanceUntilIdle()
        val order2 = vm.uiState.value.submissionSuccess!!.order
        assertEquals("ORD-202503-000002", order2.orderNumber)
        assertEquals(previewPartner.grandTotal, order2.grandTotal)

        // Check G3, B10-B12, E13, E14, E15, A6
        assertEquals(3L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
        assertEquals(2, db.orderDao().countByBusinessSync(bizId))
        assertEquals(1, db.orderDao().listItemsByOrderSync(bizId, order2.id).size)
        assertEquals(1, db.orderDao().listAdjustmentsByOrderSync(bizId, order2.id).size)

        val persistedLot = db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!
        assertEquals(2L, persistedLot.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.ACTIVE.name, persistedLot.status)

        val creditTx = db.partnerCreditTransactionDao().getUseByOrderSync(bizId, order2.id)!!
        assertEquals(E14CreditTransactionType.USE.name, creditTx.transactionType)
        assertEquals(E14CreditDirection.OUT.name, creditTx.direction)
        assertEquals(1L, creditTx.credits)
        assertEquals(lotId, creditTx.creditLotId)

        val alloc = db.partnerCreditUsageAllocationDao().getByOrderSync(bizId, order2.id)!!
        assertEquals(1L, alloc.creditsUsed)
        assertEquals(creditTx.id, alloc.creditTransactionId)
        assertEquals(1L, db.partnerCreditUsageAllocationDao().sumAllocatedCreditsForLotSync(bizId, lotId))

        val order2Audit = db.auditLogDao().listByEntitySync(bizId, AuditAction.ORDER_CREATED, AuditEntityType.ORDER, order2.id)
        assertEquals(1, order2Audit.size)
        assertEquals(
            H2OrderCreateMode.PARTNER_CREDIT.name,
            AuditPayloadSerializer.parseEnvelope(order2Audit.single().afterData!!).data["entitlement_mode"]
        )

        // Read back order list again and confirm both orders match stored DB snapshots
        vm.closeCreateOrder()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.ordersList.size)
        assertTrue(vm.uiState.value.ordersList.any { it.id == order1.id && it.grandTotal == 109_000L })
        assertTrue(vm.uiState.value.ordersList.any { it.id == order2.id && it.grandTotal == 21_500L })
        assertForeignKeysClean()
    }

    @Test
    fun `M2 customer integration rejects cross-business or archived customers, blocks FK delete, and preserves order history after customer update and archive`() = runTest(testDispatcher) {
        val (bizAId, ownerA) = bootstrapRealOwnerSession(businessName = "Laundry A", ownerName = "Owner A")
        seedH2License(businessId = bizAId, mode = "UNLIMITED", version = 1L)

        val customerRepo = createCustomerRepo()
        val catalogRepo = createCatalogRepo()
        val custA = (customerRepo.createCustomer("Ani M2", "08121111222", null, null) as CustomerMutationResult.Success).customer
        val svcA = (catalogRepo.createService(
            categoryId = FixedServiceCategory.SATUAN.code,
            serviceCode = "PCS_A",
            name = "Selimut",
            unitCode = ServiceUnitCode.PCS,
            pricingMode = ServicePricingMode.PER_UNIT,
            basePrice = 15_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service

        // Seed Tenant B directly in DB for cross-business checks
        val bizBId = "biz-cross-b"
        val custBId = "cust-cross-b"
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = bizBId,
                    businessName = "Laundry B",
                    ownerName = "Owner B",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custBId,
                    businessId = bizBId,
                    customerNumber = "PEL-B01",
                    name = "Pelanggan B",
                    normalizedName = "pelanggan b",
                    phone = "08139998888",
                    normalizedPhone = "08139998888",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
        }
        val custB = db.customerDao().getByIdSync(bizBId, custBId)!!.let {
            com.nizamkhadijah.laundrymanagement.domain.model.Customer(
                id = it.id,
                businessId = it.businessId,
                customerNumber = it.customerNumber,
                name = it.name,
                normalizedName = it.normalizedName,
                phone = it.phone,
                normalizedPhone = it.normalizedPhone,
                address = it.address,
                notes = it.notes,
                status = CustomerStatus.ACTIVE,
                creditLimitAmount = it.creditLimitAmount,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }

        // VM rejects cross-business customer selection
        val vm = createViewModel(customerRepo = customerRepo, catalogRepo = catalogRepo)
        vm.syncSessionContext(ownerA)
        vm.openCreateOrder(ownerA)
        advanceUntilIdle()
        vm.selectCustomer(custB)
        assertNull(vm.uiState.value.selectedCustomer)
        assertNotNull(vm.uiState.value.submitErrorMessage)

        // Repo rejects cross-business customer with zero writes
        val orderRepo = createOrderCreateRepo()
        val crossReject = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custBId,
                idempotencyKey = "m2-cross-cust",
                items = listOf(OrderCreateItemInput(serviceId = svcA.id, quantity = 2)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(crossReject is OrderCreationResult.ValidationFailure)
        assertEquals("customer_id", (crossReject as OrderCreationResult.ValidationFailure).field)
        assertEquals(0, db.orderDao().countByBusinessSync(bizAId))
        assertEquals(0, db.documentNumberSequenceDao().countAll())

        // Create 2 real orders for custA via VM -> verify customer count stays 1 (no duplication)
        vm.selectCustomer(custA)
        vm.selectItemService(vm.uiState.value.draftItems.single().lineId, svcA.id)
        vm.onItemQuantityChange(vm.uiState.value.draftItems.single().lineId, "2")
        vm.submitOrder()
        advanceUntilIdle()
        val created1 = vm.uiState.value.submissionSuccess!!.order

        vm.startAnotherOrder()
        advanceUntilIdle()
        vm.selectCustomer(custA)
        vm.selectItemService(vm.uiState.value.draftItems.single().lineId, svcA.id)
        vm.onItemQuantityChange(vm.uiState.value.draftItems.single().lineId, "1")
        vm.submitOrder()
        advanceUntilIdle()
        val created2 = vm.uiState.value.submissionSuccess!!.order
        assertEquals(1, db.customerDao().countByBusinessSync(bizAId))

        // Update customer master via M2 CustomerRepositoryImpl & archive customer
        val updatedCust = (customerRepo.updateCustomer(
            customerId = custA.id,
            name = "Ani Baru Diubah",
            phone = "08199990000",
            address = "Jl. Baru",
            notes = null
        ) as CustomerMutationResult.Success).customer
        val archivedCust = (customerRepo.archiveCustomer(custA.id, reason = "Pindah kota") as CustomerMutationResult.Success).customer
        assertEquals(CustomerStatus.ARCHIVED, archivedCust.status)

        // Both VM and Repo reject archived customer for NEW order
        vm.startAnotherOrder()
        advanceUntilIdle()
        vm.onCustomerSearchQueryChange("Ani")
        advanceUntilIdle()
        assertTrue("Archived customer must not appear in active picker", vm.uiState.value.customers.none { it.id == custA.id })
        vm.selectCustomer(archivedCust)
        assertNull(vm.uiState.value.selectedCustomer)
        val archivedOrderAttempt = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "m2-archived-cust",
                items = listOf(OrderCreateItemInput(serviceId = svcA.id, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(archivedOrderAttempt is OrderCreationResult.ValidationFailure)
        assertEquals(2, db.orderDao().countByBusinessSync(bizAId))

        // Hard deleting referenced customer is blocked by FK ON DELETE RESTRICT
        val fkBlocked = runCatching {
            db.openHelper.writableDatabase.execSQL("DELETE FROM customers WHERE id = ?", arrayOf(custA.id))
        }.exceptionOrNull()
        assertTrue("FK ON DELETE RESTRICT must block deleting customer referenced by orders", fkBlocked is SQLiteConstraintException)

        // Historical orders remain intact & readable after customer update + archive
        val readOrders = (createOrderReadRepo().listOrders() as OrderListResult.Success).orders
        assertEquals(2, readOrders.size)
        val o1 = db.orderDao().getByIdInBusinessSync(bizAId, created1.id)!!
        val o2 = db.orderDao().getByIdInBusinessSync(bizAId, created2.id)!!
        assertEquals(30_000L, o1.grandTotal)
        assertEquals(15_000L, o2.grandTotal)
        assertEquals(created1.payloadHash, o1.payloadHash)
        assertEquals(updatedCust.name, readOrders.first().customerName)
        assertForeignKeysClean()
    }

    @Test
    fun `M2 catalog integration rejects cross-tenant, inactive, mismatched items and keeps B11-B12 snapshots immutable after master edits`() = runTest(testDispatcher) {
        val (bizAId, ownerA) = bootstrapRealOwnerSession(businessName = "Laundry Kat A", ownerName = "Owner Kat A")
        seedH2License(businessId = bizAId, mode = "UNLIMITED", version = 1L)

        val customerRepo = createCustomerRepo()
        val catalogRepo = createCatalogRepo()
        val orderRepo = createOrderCreateRepo()

        val custA = (customerRepo.createCustomer("Budi Kat", null, null, null) as CustomerMutationResult.Success).customer

        val svcKg = (catalogRepo.createService(
            categoryId = FixedServiceCategory.KILOAN.code,
            serviceCode = "KG_MAIN",
            name = "Cuci Reguler",
            unitCode = ServiceUnitCode.KG,
            pricingMode = ServicePricingMode.PER_WEIGHT,
            basePrice = 10_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service
        val varKg = (catalogRepo.createVariant(
            serviceId = svcKg.id,
            variantCode = "VAR_PCT",
            name = "Express +50%",
            pricingMode = VariantPricingMode.PRICE_ADJUSTMENT,
            fixedPrice = null,
            adjustmentType = VariantAdjustmentType.PERCENTAGE,
            adjustmentValue = 5_000L, // +50%
            minimumWeightGrams = 1_000L,
            minimumFee = null,
            weightRoundingMode = WeightRoundingMode.UP,
            weightRoundingIncrementGrams = 500L,
            estimatedDurationMinutes = 360,
            cutoffTime = null
        ) as ServiceVariantMutationResult.Success).variant

        val svcOther = (catalogRepo.createService(
            categoryId = FixedServiceCategory.SATUAN.code,
            serviceCode = "ITEM_OTHER",
            name = "Boneka",
            unitCode = ServiceUnitCode.ITEM,
            pricingMode = ServicePricingMode.PER_UNIT,
            basePrice = 12_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service
        val varOther = (catalogRepo.createVariant(
            serviceId = svcOther.id,
            variantCode = "VAR_OTHER",
            name = "Ukuran Besar",
            pricingMode = VariantPricingMode.FIXED_PRICE,
            fixedPrice = 20_000L,
            adjustmentType = null,
            adjustmentValue = null,
            minimumWeightGrams = null,
            minimumFee = null,
            weightRoundingMode = WeightRoundingMode.NONE,
            weightRoundingIncrementGrams = null,
            estimatedDurationMinutes = 1440,
            cutoffTime = null
        ) as ServiceVariantMutationResult.Success).variant

        val feeOtherService = (catalogRepo.createAdditionalFee(
            serviceId = svcOther.id,
            feeCode = "FEE_OTHER_SVC",
            name = "Detergen Khusus",
            applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
            calculationType = FeeCalculationType.FIXED,
            amount = 3_000L,
            percentageBasisPoints = null,
            isOptional = true,
            applicationMode = FeeApplicationMode.MANUAL,
            description = null
        ) as ServiceAdditionalFeeMutationResult.Success).fee

        val feeMandatoryOrder = (catalogRepo.createAdditionalFee(
            serviceId = null,
            feeCode = "FEE_WAJIB",
            name = "Biaya Kemasan Wajib",
            applicabilityScope = FeeApplicabilityScope.ORDER,
            calculationType = FeeCalculationType.FIXED,
            amount = 2_000L,
            percentageBasisPoints = null,
            isOptional = false,
            applicationMode = FeeApplicationMode.AUTOMATIC,
            description = null
        ) as ServiceAdditionalFeeMutationResult.Success).fee

        val feeManualKg = (catalogRepo.createAdditionalFee(
            serviceId = svcKg.id,
            feeCode = "FEE_ITEM_KG",
            name = "Hanger Khusus",
            applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
            calculationType = FeeCalculationType.PERCENTAGE,
            amount = null,
            percentageBasisPoints = 1_000L, // 10%
            isOptional = true,
            applicationMode = FeeApplicationMode.MANUAL,
            description = null
        ) as ServiceAdditionalFeeMutationResult.Success).fee

        // Seed Tenant B catalog directly in DB for cross-business rejections
        val bizBId = "biz-kat-b"
        val svcBId = "svc-kat-b"
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = bizBId,
                    businessName = "Laundry B",
                    ownerName = "Owner B",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "cat-kat-b",
                    businessId = bizBId,
                    name = "Kiloan B",
                    code = "KILOAN_B",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcBId,
                    businessId = bizBId,
                    categoryId = "cat-kat-b",
                    serviceCode = "SVC_B",
                    name = "Layanan Tenant B",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 9_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
        }

        // Reject mismatched variant, cross-service fee, wrong-scope fee, excluding mandatory auto fee, cross-tenant service
        val invalidRequests = listOf(
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "cat-rej-1",
                items = listOf(OrderCreateItemInput(serviceId = svcBId, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            ),
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "cat-rej-2",
                items = listOf(
                    OrderCreateItemInput(
                        serviceId = svcKg.id,
                        variantId = varOther.id,
                        quantity = 1,
                        weightInput = OrderItemWeightInput.Grams(2_000L)
                    )
                ),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            ),
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "cat-rej-3",
                items = listOf(
                    OrderCreateItemInput(
                        serviceId = svcKg.id,
                        quantity = 1,
                        weightInput = OrderItemWeightInput.Grams(2_000L),
                        selectedServiceFeeIds = listOf(feeOtherService.id)
                    )
                ),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            ),
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "cat-rej-4",
                items = listOf(
                    OrderCreateItemInput(
                        serviceId = svcOther.id,
                        quantity = 1,
                        selectedServiceFeeIds = listOf(feeMandatoryOrder.id)
                    )
                ),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            ),
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "cat-rej-5",
                items = listOf(OrderCreateItemInput(serviceId = svcOther.id, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = listOf(feeMandatoryOrder.id),
                notes = null
            )
        )
        for (req in invalidRequests) {
            val res = orderRepo.createOrder(req)
            assertTrue("Expected ValidationFailure for ${req.idempotencyKey}, got $res", res is OrderCreationResult.ValidationFailure)
        }
        assertEquals(0, db.orderDao().countByBusinessSync(bizAId))
        assertEquals(0, db.documentNumberSequenceDao().countAll())

        // Create valid order through real VM with PERCENTAGE adjustment variant + 10% item fee + mandatory order fee
        val vm = createViewModel(customerRepo = customerRepo, catalogRepo = catalogRepo, orderCreateRepo = orderRepo)
        vm.syncSessionContext(ownerA)
        vm.openCreateOrder(ownerA)
        advanceUntilIdle()
        vm.selectCustomer(custA)
        val lineId = vm.uiState.value.draftItems.single().lineId
        vm.selectItemService(lineId, svcKg.id)
        vm.selectItemVariant(lineId, varKg.id)
        vm.onItemWeightKgChange(lineId, "2") // 2kg * (10_000 + 50% = 15_000) = 30_000
        vm.toggleItemFee(lineId, feeManualKg.id) // 10% of 30_000 = 3_000; order fee = 2_000 -> total 35_000

        val preview = vm.uiState.value.previewPlan!!
        assertEquals(30_000L, preview.subtotal)
        assertEquals(5_000L, preview.additionalFeeTotal)
        assertEquals(35_000L, preview.grandTotal)

        vm.submitOrder()
        advanceUntilIdle()
        val created = vm.uiState.value.submissionSuccess!!.order
        assertEquals(35_000L, created.grandTotal)

        // Mutate and deactivate ALL master catalog entities via real M2 ServiceCatalogRepositoryImpl
        assertTrue(
            catalogRepo.updateService(
                serviceId = svcKg.id,
                categoryId = svcKg.categoryId,
                serviceCode = "KG_REVISED",
                name = "Cuci Super Mahal",
                unitCode = ServiceUnitCode.KG,
                pricingMode = ServicePricingMode.PER_WEIGHT,
                basePrice = 99_000L,
                estimatedDurationMinutes = 720,
                description = null
            ) is ServiceMutationResult.Success
        )
        assertTrue(
            catalogRepo.updateVariant(
                variantId = varKg.id,
                variantCode = "VAR_PCT_V2",
                name = "Express Revised",
                pricingMode = VariantPricingMode.FIXED_PRICE,
                fixedPrice = 120_000L,
                adjustmentType = null,
                adjustmentValue = null,
                minimumWeightGrams = 5_000L,
                minimumFee = null,
                weightRoundingMode = WeightRoundingMode.UP,
                weightRoundingIncrementGrams = 1_000L,
                estimatedDurationMinutes = 120,
                cutoffTime = null
            ) is ServiceVariantMutationResult.Success
        )
        assertTrue(
            catalogRepo.updateAdditionalFee(
                feeId = feeManualKg.id,
                serviceId = svcKg.id,
                feeCode = "FEE_REV",
                name = "Biaya Baru",
                applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
                calculationType = FeeCalculationType.FIXED,
                amount = 88_000L,
                percentageBasisPoints = null,
                isOptional = true,
                applicationMode = FeeApplicationMode.MANUAL,
                description = null
            ) is ServiceAdditionalFeeMutationResult.Success
        )

        // Verify historical order B10/B11/B12 snapshots did NOT change
        val storedOrder = db.orderDao().getByIdInBusinessSync(bizAId, created.id)!!
        val storedItem = db.orderDao().listItemsByOrderSync(bizAId, created.id).single()
        val storedAdjustments = db.orderDao().listAdjustmentsByOrderSync(bizAId, created.id)
        assertEquals(30_000L, storedOrder.subtotal)
        assertEquals(5_000L, storedOrder.additionalFeeTotal)
        assertEquals(35_000L, storedOrder.grandTotal)
        assertEquals("Cuci Reguler", storedItem.serviceNameSnapshot)
        assertEquals("KG_MAIN", storedItem.serviceCodeSnapshot)
        assertEquals("Express +50%", storedItem.variantNameSnapshot)
        assertEquals(10_000L, storedItem.basePriceSnapshot)
        assertEquals(15_000L, storedItem.unitPrice)
        assertEquals(30_000L, storedItem.lineSubtotal)
        assertEquals(3_000L, storedItem.lineAdditionalFee)
        assertEquals(33_000L, storedItem.lineTotal)
        val itemFeeAdj = storedAdjustments.single { it.serviceAdditionalFeeId == feeManualKg.id }
        assertEquals("Hanger Khusus", itemFeeAdj.feeNameSnapshot)
        assertEquals("FEE_ITEM_KG", itemFeeAdj.feeCodeSnapshot)
        assertEquals(1_000L, itemFeeAdj.calculationValueSnapshot)
        assertEquals(3_000L, itemFeeAdj.calculatedAmount)

        // Deactivate service, variant, fee and confirm new orders reject them while VM reloads exclude them
        assertTrue(catalogRepo.setVariantStatus(varKg.id, CatalogStatus.INACTIVE) is ServiceVariantMutationResult.Success)
        assertTrue(catalogRepo.setAdditionalFeeStatus(feeManualKg.id, CatalogStatus.INACTIVE) is ServiceAdditionalFeeMutationResult.Success)
        assertTrue(catalogRepo.setServiceStatus(svcKg.id, CatalogStatus.INACTIVE) is ServiceMutationResult.Success)

        val inactiveSvcRes = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custA.id,
                idempotencyKey = "cat-rej-inactive-svc",
                items = listOf(OrderCreateItemInput(serviceId = svcKg.id, quantity = 1, weightInput = OrderItemWeightInput.Grams(2_000L))),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(inactiveSvcRes is OrderCreationResult.ValidationFailure)

        vm.startAnotherOrder()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.activeServices.none { it.id == svcKg.id })
        assertEquals(1, db.orderDao().countByBusinessSync(bizAId))
        assertForeignKeysClean()
    }

    @Test
    fun `calculator and VM enforce bounds, KG overflow, FIXED quantity, and preview-to-DB parity`() = runTest(testDispatcher) {
        val (bizId, ownerUser) = bootstrapRealOwnerSession(businessName = "Laundry Math", ownerName = "Owner Math")
        seedH2License(businessId = bizId, mode = "UNLIMITED", version = 1L)

        val customerRepo = createCustomerRepo()
        val catalogRepo = createCatalogRepo()
        val orderRepo = createOrderCreateRepo()

        val cust = (customerRepo.createCustomer("Cici Math", null, null, null) as CustomerMutationResult.Success).customer
        val svcKg = (catalogRepo.createService(
            categoryId = FixedServiceCategory.KILOAN.code,
            serviceCode = "KG_MATH",
            name = "Kiloan Math",
            unitCode = ServiceUnitCode.KG,
            pricingMode = ServicePricingMode.PER_WEIGHT,
            basePrice = 10_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service
        val svcFixed = (catalogRepo.createService(
            categoryId = FixedServiceCategory.SATUAN.code,
            serviceCode = "FIX_MATH",
            name = "Jas Math",
            unitCode = ServiceUnitCode.PCS,
            pricingMode = ServicePricingMode.FIXED,
            basePrice = 30_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service
        val svcPcs = (catalogRepo.createService(
            categoryId = FixedServiceCategory.SATUAN.code,
            serviceCode = "PCS_MATH",
            name = "Bed Cover",
            unitCode = ServiceUnitCode.PCS,
            pricingMode = ServicePricingMode.PER_UNIT,
            basePrice = 20_000L,
            estimatedDurationMinutes = 1440,
            description = null
        ) as ServiceMutationResult.Success).service

        val vm = createViewModel(customerRepo = customerRepo, catalogRepo = catalogRepo, orderCreateRepo = orderRepo)
        vm.syncSessionContext(ownerUser)
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vm.selectCustomer(cust)
        val lineId = vm.uiState.value.draftItems.single().lineId

        // 1. KG overflow (> Int.MAX_VALUE grams) and invalid weights rejected in VM preview
        vm.selectItemService(lineId, svcKg.id)
        vm.onItemWeightKgChange(lineId, "2147484")
        assertNull(vm.uiState.value.previewPlan)
        assertNotNull(vm.uiState.value.previewErrorMessage)
        assertFalse(vm.uiState.value.canSubmit)

        vm.onItemWeightKgChange(lineId, "0")
        assertNull(vm.uiState.value.previewPlan)
        assertNotNull(vm.uiState.value.draftItems.single().inputErrorMessage)
        assertFalse(vm.uiState.value.canSubmit)

        // 2. Repo also rejects FIXED with qty != 1, PER_WEIGHT without weight, PER_UNIT with weight, discount > total
        val badFixedQty = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = cust.id,
                idempotencyKey = "math-bad-fixed",
                items = listOf(OrderCreateItemInput(serviceId = svcFixed.id, quantity = 2)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(badFixedQty is OrderCreationResult.ValidationFailure)

        val badMissingWeight = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = cust.id,
                idempotencyKey = "math-no-wt",
                items = listOf(OrderCreateItemInput(serviceId = svcKg.id, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(badMissingWeight is OrderCreationResult.ValidationFailure)

        val badUnitWeight = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = cust.id,
                idempotencyKey = "math-unit-wt",
                items = listOf(
                    OrderCreateItemInput(
                        serviceId = svcPcs.id,
                        quantity = 1,
                        weightInput = OrderItemWeightInput.Grams(1_000L)
                    )
                ),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                notes = null
            )
        )
        assertTrue(badUnitWeight is OrderCreationResult.ValidationFailure)

        val badExcessDiscount = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizId,
                customerId = cust.id,
                idempotencyKey = "math-excess-disc",
                items = listOf(OrderCreateItemInput(serviceId = svcPcs.id, quantity = 1)),
                selectedOrderFeeIds = emptyList(),
                excludedOptionalAutoOrderFeeIds = emptyList(),
                manualOrderAdjustments = listOf(
                    OrderManualAdjustmentInput(
                        adjustmentType = OrderAdjustmentType.DISCOUNT,
                        calculationType = OrderAdjustmentCalculationType.FIXED,
                        calculationValue = 50_000L,
                        direction = OrderAdjustmentDirection.DEDUCT,
                        reason = "Terlalu besar",
                        approvedByUserId = ownerUser.id
                    )
                ),
                notes = null
            )
        )
        assertTrue(badExcessDiscount is OrderCreationResult.ValidationFailure)
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))

        // 3. Valid fractional KG via VM -> exact 1:1 parity between previewPlan and persisted B10/B11 rows
        vm.onItemWeightKgChange(lineId, "1.25")
        val preview = vm.uiState.value.previewPlan!!
        assertEquals(12_500L, preview.subtotal)
        assertEquals(12_500L, preview.grandTotal)

        vm.submitOrder()
        advanceUntilIdle()
        val created = vm.uiState.value.submissionSuccess!!.order
        val dbOrder = db.orderDao().getByIdInBusinessSync(bizId, created.id)!!
        val dbItems = db.orderDao().listItemsByOrderSync(bizId, created.id)
        assertEquals(preview.subtotal, dbOrder.subtotal)
        assertEquals(preview.discountTotal, dbOrder.discountTotal)
        assertEquals(preview.additionalFeeTotal, dbOrder.additionalFeeTotal)
        assertEquals(preview.grandTotal, dbOrder.grandTotal)
        assertEquals(preview.items.size, dbItems.size)
        assertEquals(preview.items.single().lineTotal, dbItems.single().lineTotal)
        assertEquals(preview.items.single().billableWeightGrams, dbItems.single().billableWeightGrams)
        assertForeignKeysClean()
    }
}

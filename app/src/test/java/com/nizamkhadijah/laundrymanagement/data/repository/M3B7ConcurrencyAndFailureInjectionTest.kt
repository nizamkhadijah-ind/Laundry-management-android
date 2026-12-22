package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.HistoricalV9AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditUseAndAllocationPair
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationViewModel
import java.io.File
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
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
class M3B7ConcurrencyAndFailureInjectionTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private lateinit var h2KeyId: String
    private lateinit var h2KeyPair: KeyPair
    private lateinit var e13KeyId: String
    private lateinit var e13KeyPair: KeyPair

    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
    private val bizId = "biz-b7-conc"
    private val ownerId = "usr-b7-owner"
    private val ownerSessionId = "sess-b7-owner"
    private val deviceId = "dev-b7-1"
    private val customerId = "cust-b7-1"
    private val svcKgId = "svc-b7-kg"
    private val feeOrderId = "fee-b7-order"

    private val contractedRuleValidator = object : PartnerCreditRuleBusinessValidator {
        override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
            PartnerRuleResult.Verified(rule)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
            .build()
        sessionStore = ProcessAuthSessionStore()
        clockMillis = AtomicLong(baseUtcMillis)
        h2KeyId = "b7-conc-h2"
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyId = "b7-conc-e13"
        e13KeyPair = E13TestSigningFixture.generateKeyPair()

        seedTenantData(db)
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun seedTenantData(targetDb: AppDatabase) {
        val pin = pinHasher.hashPin("123456")
        runBlocking {
            targetDb.businessDao().insert(
                BusinessEntity(
                    id = bizId,
                    businessName = "Laundry Concurrency",
                    ownerName = "Owner",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.userDao().insertSync(
                UserEntity(
                    id = ownerId,
                    businessId = bizId,
                    displayName = "Owner",
                    phone = "08123450000",
                    pinHash = pin.pinHash,
                    pinSalt = pin.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            targetDb.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = bizId,
                    deviceName = "POS B7",
                    deviceType = "TABLET",
                    appInstallationId = "inst-b7-conc",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            targetDb.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessionId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = deviceId,
                    status = UserSessionStatus.ACTIVE.name,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis
                )
            )
            targetDb.customerDao().insertSync(
                CustomerEntity(
                    id = customerId,
                    businessId = bizId,
                    customerNumber = "PEL-B7-001",
                    name = "Pelanggan B7",
                    normalizedName = "pelanggan b7",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "cat-b7-1",
                    businessId = bizId,
                    name = "Kiloan",
                    code = "KILOAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceDao().insertSync(
                ServiceEntity(
                    id = svcKgId,
                    businessId = bizId,
                    categoryId = "cat-b7-1",
                    serviceCode = "KG_B7",
                    name = "Cuci Kiloan B7",
                    unitCode = ServiceUnitCode.KG.name,
                    pricingMode = ServicePricingMode.PER_WEIGHT.name,
                    basePrice = 8_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeOrderId,
                    businessId = bizId,
                    serviceId = null,
                    feeCode = "PACK_B7",
                    name = "Packing Wajib",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 2_000L,
                    percentageBasisPoints = null,
                    isOptional = 0,
                    applicationMode = FeeApplicationMode.AUTOMATIC.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = targetDb,
                businessId = bizId,
                actorUserId = ownerId,
                nowUtcMillis = baseUtcMillis
            )
        }
    }

    private fun seedH2License(targetDb: AppDatabase = db, mode: String) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = targetDb,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = bizId,
            centralLicenseId = "cl-$bizId",
            licenseVersion = 1L,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
            lastValidatedAt = baseUtcMillis,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"$mode"}}"""
        )
        val res = h2.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = "cl-$bizId",
                rawClaimsJson = claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = h2KeyId
            )
        )
        assertTrue(res is H2VerificationResult.Verified)
    }

    private fun seedPartnerCredit(targetDb: AppDatabase = db, creditsGranted: Long): String {
        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = targetDb,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        )
        val profileId = "partner-prof-$bizId"
        assertTrue(
            profileRepo.createPendingProfile(
                CreatePendingPartnerProfileRequest(
                    businessId = bizId,
                    partnerCode = "MITRA-B7",
                    rowIdForInsert = profileId
                )
            ) is PartnerProfileResult.Verified<*>
        )
        val claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
            businessId = bizId,
            partnerCode = "MITRA-B7",
            profileId = profileId,
            issuedAt = baseUtcMillis
        )
        assertTrue(
            profileRepo.activateProfileFromServerSync(
                AuthenticatedPartnerActivationRequest(
                    businessId = bizId,
                    partnerCode = "MITRA-B7",
                    profileId = profileId,
                    syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, h2KeyId, h2KeyPair, claims)
                )
            ) is PartnerProfileResult.Verified<*>
        )
        val ruleRepo = RoomPartnerProgramRuleRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = contractedRuleValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        assertTrue(
            ruleRepo.syncCentralRule(
                PartnerTestSigningFixture.buildTestE12Envelope(
                    businessId = bizId,
                    centralRuleId = "rule-b7",
                    ruleVersion = 1L,
                    ruleType = "CREDIT",
                    ruleConfig = """{"schema_version":1,"credits_per_order":1}""",
                    effectiveFrom = baseUtcMillis - 10_000L
                )
            ) is PartnerRuleResult.Verified
        )
        val lotRepo = RoomPartnerCreditLotRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        )
        val grantClaims = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = "grant-b7-$creditsGranted",
            businessId = bizId,
            partnerProfileId = profileId,
            creditsGranted = creditsGranted,
            grantedAt = baseUtcMillis - 5_000L
        )
        val lotRes = lotRepo.ingestSignedGrant(
            E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = bizId,
                expectedPartnerProfileId = profileId,
                rawGrantPayloadJson = grantClaims,
                keyId = e13KeyId,
                keyPair = e13KeyPair,
                rowIdForInsert = "lot-b7-1",
                jcs = jcs
            )
        ) as E13CreditLotResult.Verified<E13GrantIngestionOutcome>
        return lotRes.value.lot.id
    }

    private fun createCalculator() = OrderCreationCalculator(
        payloadHasher = OrderCanonicalPayloadHasher(jcs),
        jcsCanonicalizer = jcs
    )

    private fun createOrderRepo(
        targetDb: AppDatabase = db,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        ledgerRepoOverride: PartnerCreditLedgerRepository? = null,
        failureHook: OrderWriteFailureInjectionHook = OrderWriteFailureInjectionHook {}
    ): OrderCreationRepositoryImpl {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        return OrderCreationRepositoryImpl(
        database = targetDb,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(targetDb),
        h2LicenseVerificationService = H2TestSigningFixture.createVerificationService(
            database = targetDb,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            databaseOperationCoordinator = coordinator,
            clockMillis = { clockMillis.get() }
        ),
        perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
            database = targetDb,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = contractedRuleValidator,
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerCreditLotRepository = RoomPartnerCreditLotRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerCreditLedgerRepository = ledgerRepoOverride ?: RoomPartnerCreditLedgerRepository(
            database = targetDb,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        ),
        databaseOperationCoordinator = coordinator,
        calculator = createCalculator(),
        ioDispatcher = dispatcher,
        utcTimeProvider = { clockMillis.get() },
        failureInjectionHook = failureHook
    )
    }

    private fun defaultRequest(idempotencyKey: String, weightGrams: Long = 2_000L) = OrderCreateRequest(
        businessId = bizId,
        customerId = customerId,
        idempotencyKey = idempotencyKey,
        items = listOf(
            OrderCreateItemInput(
                serviceId = svcKgId,
                quantity = 1,
                weightInput = OrderItemWeightInput.Grams(weightGrams)
            )
        ),
        selectedOrderFeeIds = emptyList(),
        excludedOptionalAutoOrderFeeIds = emptyList(),
        notes = "Catatan B7"
    )

    private fun countRows(targetDb: AppDatabase = db, table: String, businessScoped: Boolean = true): Int {
        val cursor = if (businessScoped) {
            targetDb.openHelper.writableDatabase.query(
                "SELECT COUNT(*) FROM $table WHERE business_id = ?",
                arrayOf<Any>(bizId)
            )
        } else {
            targetDb.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table")
        }
        return cursor.use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    private fun assertAllOrderSideTablesEmpty(
        targetDb: AppDatabase = db,
        lotId: String,
        expectedCreditsRemaining: Long,
        expectedAuditCount: Int,
        expectedCustomersCount: Int,
        expectedServicesCount: Int
    ) {
        assertEquals("G3 sequences must be empty", 0, countRows(targetDb, "document_number_sequences"))
        assertEquals("B10 orders must be empty", 0, countRows(targetDb, "orders"))
        assertEquals("B11 order_items must be empty", 0, countRows(targetDb, "order_items"))
        assertEquals("B12 order_adjustments must be empty", 0, countRows(targetDb, "order_adjustments"))
        assertEquals("E14 transactions must be empty", 0, countRows(targetDb, "partner_credit_transactions"))
        assertEquals("E15 allocations must be empty", 0, countRows(targetDb, "partner_credit_usage_allocations"))
        assertEquals("A6 audit_logs must stay unchanged", expectedAuditCount, countRows(targetDb, "audit_logs"))
        assertEquals("M2 customers must stay unchanged", expectedCustomersCount, countRows(targetDb, "customers"))
        assertEquals("M2 services must stay unchanged", expectedServicesCount, countRows(targetDb, "services"))
        val lot = targetDb.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!
        assertEquals(expectedCreditsRemaining, lot.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.ACTIVE.name, lot.status)
        targetDb.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            assertEquals(0, cursor.count)
        }
    }

    @Test
    fun `ViewModel double submit, retry after failure, and IdempotencyConflict behave atomically in PARTNER_CREDIT`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        seedH2License(mode = "PARTNER_CREDIT")
        val lotId = seedPartnerCredit(creditsGranted = 2L)

        val ownerUser = User(
            id = ownerId,
            businessId = bizId,
            displayName = "Owner",
            phone = "08123450000",
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = baseUtcMillis,
            lastLoginAt = null
        )

        // 1. Gated double submit through VM -> dispatches only once, debits 1 credit
        val failOnce = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val realRepo = createOrderRepo(
            dispatcher = dispatcher,
            failureHook = OrderWriteFailureInjectionHook { cp ->
                if (cp == OrderWriteCheckpoint.AFTER_E13_CREDIT_CONSUME && failOnce.get() == 1) {
                    throw IllegalStateException("Transient failure on retryable attempt")
                }
            }
        )
        val vmKeySeq = AtomicInteger(0)
        val gatedRepo = object : OrderCreationRepository {
            val dispatches = AtomicInteger(0)
            override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
                val n = dispatches.incrementAndGet()
                if (n == 1) gate.await()
                return realRepo.createOrder(request)
            }
        }
        val vm = OrderCreationViewModel(
            customerRepository = CustomerRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = dispatcher
            ),
            serviceCatalogRepository = ServiceCatalogRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = dispatcher
            ),
            orderCreationCalculator = createCalculator(),
            orderCreationRepository = gatedRepo,
            orderReadRepository = OrderReadRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = dispatcher
            ),
            uuidProvider = { "fixed-vm-id-${vmKeySeq.incrementAndGet()}" }
        )

        vm.syncSessionContext(ownerUser)
        vm.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vm.onCustomerSearchQueryChange("PEL-B7-001")
        advanceUntilIdle()
        vm.selectCustomer(vm.uiState.value.customers.single())
        val lineId = vm.uiState.value.draftItems.single().lineId
        vm.selectItemService(lineId, svcKgId)
        vm.onItemWeightKgChange(lineId, "2")

        vm.submitOrder()
        vm.submitOrder() // duplicate rapid tap while in flight
        testScheduler.runCurrent()
        assertEquals(1, gatedRepo.dispatches.get())
        assertTrue(vm.uiState.value.isSubmitting)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isSubmitting)
        assertEquals("ORD-202503-000001", vm.uiState.value.submissionSuccess!!.order.orderNumber)
        assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)

        // 2. Retry recovery in PARTNER_CREDIT: fail AFTER_E13_CREDIT_CONSUME -> full rollback -> retry same key succeeds
        vm.startAnotherOrder()
        advanceUntilIdle()
        vm.onCustomerSearchQueryChange("PEL-B7-001")
        advanceUntilIdle()
        vm.selectCustomer(vm.uiState.value.customers.single())
        val line2 = vm.uiState.value.draftItems.single().lineId
        vm.selectItemService(line2, svcKgId)
        vm.onItemWeightKgChange(line2, "2")
        val retryKey = vm.uiState.value.draftIdempotencyKey

        failOnce.set(1)
        vm.submitOrder()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.submitErrorMessage)
        assertEquals(retryKey, vm.uiState.value.draftIdempotencyKey)
        assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
        assertEquals(1, countRows(table = "orders"))

        failOnce.set(0)
        vm.submitOrder()
        advanceUntilIdle()
        assertEquals("ORD-202503-000002", vm.uiState.value.submissionSuccess!!.order.orderNumber)
        assertEquals(0L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.DEPLETED.name, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.status)
        assertEquals(2, countRows(table = "orders"))
        assertEquals(2, countRows(table = "partner_credit_transactions"))
        assertEquals(2, countRows(table = "partner_credit_usage_allocations"))

        // 3. IdempotencyConflict with same key & different payload -> zero debit/G3/row writes, UI flags conflict
        val vmConflict = OrderCreationViewModel(
            customerRepository = CustomerRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = dispatcher
            ),
            serviceCatalogRepository = ServiceCatalogRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = dispatcher
            ),
            orderCreationCalculator = createCalculator(),
            orderCreationRepository = realRepo,
            orderReadRepository = OrderReadRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = dispatcher
            ),
            uuidProvider = { retryKey } // deliberately collides with committed retryKey
        )
        vmConflict.syncSessionContext(ownerUser)
        vmConflict.openCreateOrder(ownerUser)
        advanceUntilIdle()
        vmConflict.onCustomerSearchQueryChange("PEL-B7-001")
        advanceUntilIdle()
        vmConflict.selectCustomer(vmConflict.uiState.value.customers.single())
        val lineConflict = vmConflict.uiState.value.draftItems.single().lineId
        vmConflict.selectItemService(lineConflict, svcKgId)
        vmConflict.onItemWeightKgChange(lineConflict, "5") // different weight -> payload_hash mismatch!
        vmConflict.submitOrder()
        advanceUntilIdle()

        assertTrue(vmConflict.uiState.value.isIdempotencyConflict)
        assertNotNull(vmConflict.uiState.value.submitErrorMessage)
        assertEquals(2, countRows(table = "orders"))
        assertEquals(3L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
    }

    @Test
    fun `concurrent last-credit race on migrated v7-v8-v9 WAL database allows at most one winner and never consumes loser G3`() = runBlocking {
        val dbName = "b7_migrated_race_${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(dbName)
        createV7DatabaseFile(context, dbName)
        val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
        try {
            seedTenantData(migratedDb)
            seedH2License(targetDb = migratedDb, mode = "PARTNER_CREDIT")
            val lotId = seedPartnerCredit(targetDb = migratedDb, creditsGranted = 1L)
            val initialAudit = countRows(migratedDb, "audit_logs")

            val repoA = createOrderRepo(targetDb = migratedDb, dispatcher = Dispatchers.Default)
            val repoB = createOrderRepo(targetDb = migratedDb, dispatcher = Dispatchers.Default)

            val readyLatch = CountDownLatch(2)
            val d1 = async(Dispatchers.Default) {
                readyLatch.countDown()
                assertTrue(readyLatch.await(5, TimeUnit.SECONDS))
                repoA.createOrder(defaultRequest("wal-race-1"))
            }
            val d2 = async(Dispatchers.Default) {
                readyLatch.countDown()
                assertTrue(readyLatch.await(5, TimeUnit.SECONDS))
                repoB.createOrder(defaultRequest("wal-race-2"))
            }

            val results = listOf(d1.await(), d2.await())
            val winners = results.filterIsInstance<OrderCreationResult.Created>()
            val losers = results.filter {
                it is OrderCreationResult.InsufficientCredit || it is OrderCreationResult.TransactionFailure
            }
            assertEquals("Expected 1 winner, got $results", 1, winners.size)
            assertEquals("Expected 1 loser, got $results", 1, losers.size)

            assertEquals("ORD-202503-000001", winners.single().order.orderNumber)
            assertEquals(2L, migratedDb.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
            assertEquals(1, countRows(migratedDb, "orders"))
            assertEquals(1, countRows(migratedDb, "order_items"))
            assertEquals(1, countRows(migratedDb, "partner_credit_transactions"))
            assertEquals(1, countRows(migratedDb, "partner_credit_usage_allocations"))
            assertEquals(initialAudit + 1, countRows(migratedDb, "audit_logs"))
            val lot = migratedDb.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!
            assertEquals(0L, lot.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.DEPLETED.name, lot.status)

            migratedDb.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
                assertEquals(0, cursor.count)
            }
        } finally {
            migratedDb.close()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `SQLite constraint failures at G3, B10, B11, B12, E14, E15, E13, A6 and pre-commit cardinality mismatch roll back all tables cleanly`() = runBlocking {
        seedH2License(mode = "PARTNER_CREDIT")
        val lotId = seedPartnerCredit(creditsGranted = 3L)
        val initialAudit = countRows(table = "audit_logs")
        val initialCustomers = countRows(table = "customers")
        val initialServices = countRows(table = "services")
        val sqliteDb = db.openHelper.writableDatabase

        // 1. Pre-commit validation rejection -> zero mutations
        val invalidPreCommit = createOrderRepo().createOrder(defaultRequest("pre-val-fail", weightGrams = -10L))
        assertTrue(invalidPreCommit is OrderCreationResult.ValidationFailure)
        assertAllOrderSideTablesEmpty(lotId = lotId, expectedCreditsRemaining = 3L, expectedAuditCount = initialAudit, expectedCustomersCount = initialCustomers, expectedServicesCount = initialServices)

        // 2. Real SQLite failures at G3, B10, B11, B12, E14, E15, E13, A6
        val stageTriggers = listOf(
            "G3" to ("trg_fail_g3" to "BEFORE INSERT ON document_number_sequences"),
            "B10" to ("trg_fail_b10" to "BEFORE INSERT ON orders"),
            "B11" to ("trg_fail_b11" to "BEFORE INSERT ON order_items"),
            "B12" to ("trg_fail_b12" to "BEFORE INSERT ON order_adjustments"),
            "E14" to ("trg_fail_e14" to "BEFORE INSERT ON partner_credit_transactions"),
            "E15" to ("trg_fail_e15" to "BEFORE INSERT ON partner_credit_usage_allocations"),
            "E13" to ("trg_fail_e13" to "BEFORE UPDATE ON partner_credit_lots"),
            "A6" to ("trg_fail_a6" to "BEFORE INSERT ON audit_logs")
        )
        val repo = createOrderRepo()
        for ((stage, triggerSpec) in stageTriggers) {
            val (triggerName, targetClause) = triggerSpec
            sqliteDb.execSQL(
                "CREATE TRIGGER $triggerName $targetClause BEGIN SELECT RAISE(ABORT, 'Injected SQLite fail at $stage'); END;"
            )
            try {
                val res = repo.createOrder(defaultRequest("sqlite-fail-$stage"))
                assertTrue("Expected TransactionFailure at $stage, got $res", res is OrderCreationResult.TransactionFailure)
                assertAllOrderSideTablesEmpty(
                    lotId = lotId,
                    expectedCreditsRemaining = 3L,
                    expectedAuditCount = initialAudit,
                    expectedCustomersCount = initialCustomers,
                    expectedServicesCount = initialServices
                )
            } finally {
                sqliteDb.execSQL("DROP TRIGGER IF EXISTS $triggerName;")
            }
        }

        // 3. Pre-commit cardinality check failure AFTER E14/E15 recorded in SQLite -> rolls back G3, B10, B11, B12, E14, E15 and keeps E13 untouched
        val realLedger = RoomPartnerCreditLedgerRepository(
            database = db,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        )
        val preCommitFailLedger = object : PartnerCreditLedgerRepository by realLedger {
            override fun verifyPreCommitCardinalityInActiveTx(
                businessId: String,
                orderId: String,
                expectedTransactionId: String?,
                expectedCreditLotId: String?,
                expectedPartnerProfileId: String?
            ): E14E15LedgerResult<PartnerCreditUseAndAllocationPair> {
                // Confirm E14 and E15 actually exist in active tx right before pre-commit rejection!
                assertEquals(1, countRows(table = "partner_credit_transactions"))
                assertEquals(1, countRows(table = "partner_credit_usage_allocations"))
                return E14E15LedgerResult.Rejected(
                    E14E15LedgerFailure.CardinalityViolation(
                        businessId = businessId,
                        orderId = orderId,
                        reason = "Injected pre-commit cardinality mismatch"
                    )
                )
            }
        }
        val preCommitRepo = createOrderRepo(ledgerRepoOverride = preCommitFailLedger)
        val preCommitRes = preCommitRepo.createOrder(defaultRequest("fail-precommit-card")) as OrderCreationResult.TransactionFailure
        assertEquals(OrderTransactionFailureReason.CREDIT_LEDGER_FAILED, preCommitRes.reason)
        assertAllOrderSideTablesEmpty(
            lotId = lotId,
            expectedCreditsRemaining = 3L,
            expectedAuditCount = initialAudit,
            expectedCustomersCount = initialCustomers,
            expectedServicesCount = initialServices
        )

        // 4. Subsequent clean retry with real repo succeeds cleanly on #1
        val recovered = repo.createOrder(defaultRequest("fail-precommit-card")) as OrderCreationResult.Created
        assertEquals("ORD-202503-000001", recovered.order.orderNumber)
        assertEquals(2L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
        assertEquals(1, countRows(table = "orders"))
        assertEquals(1, countRows(table = "order_items"))
        assertEquals(1, countRows(table = "order_adjustments"))
        assertEquals(1, countRows(table = "partner_credit_transactions"))
        assertEquals(1, countRows(table = "partner_credit_usage_allocations"))
        assertEquals(initialAudit + 1, countRows(table = "audit_logs"))
    }

    private fun createV7DatabaseFile(context: Context, dbName: String) {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(File("schemas/$dbFqn/7.json"), File("app/schemas/$dbFqn/7.json"))
            .firstOrNull { it.exists() } ?: error("7.json schema not found")
        val v7Node = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = v7Node.getJSONArray("entities")
        val setupQueries = v7Node.getJSONArray("setupQueries")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entityObj = entities.getJSONObject(i)
                            val tableName = entityObj.getString("tableName")
                            db.execSQL(entityObj.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = entityObj.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    db.execSQL(
                                        indices.getJSONObject(j).getString("createSql")
                                            .replace("\${TABLE_NAME}", tableName)
                                    )
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                        AppDatabase.installCanonicalPartialIndexes(db)
                        AppDatabase.installConstraintTriggers(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.use { assertEquals(7, it.version) }
        helper.close()
    }
}

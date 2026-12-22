package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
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
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.security.KeyPair
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
class OrderDetailRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private val h2KeyId = "h2-key-det"
    private lateinit var h2KeyPair: KeyPair
    private val e13KeyId = "e13-key-det"
    private lateinit var e13KeyPair: KeyPair

    private val bizAId = "biz-det-a"
    private val bizBId = "biz-det-b"
    private val ownerAId = "own-det-a"
    private val employeeAId = "emp-det-a"
    private val ownerBId = "own-det-b"
    private val sessionOwnerAId = "sess-own-det-a"
    private val sessionEmployeeAId = "sess-emp-det-a"
    private val sessionOwnerBId = "sess-own-det-b"
    private val deviceAId = "dev-det-a"
    private val empDeviceAId = "dev-det-emp-a"
    private val deviceBId = "dev-det-b"

    private val custAId = "cust-det-a"
    private val custBId = "cust-det-b"

    private val catAId = "cat-det-a"
    private val catBId = "cat-det-b"
    private val svcAKgId = "svc-det-a-kg"
    private val svcAPcsId = "svc-det-a-pcs"
    private val svcBKgId = "svc-det-b-kg"
    private val varAExpressId = "var-det-a-exp"
    private val feeAItemPewangiId = "fee-det-a-pewangi"
    private val feeAOrderPlastikId = "fee-det-a-plastik"
    private val feeBOrderPlastikId = "fee-det-b-plastik"

    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)

    private lateinit var readRepo: OrderReadRepositoryImpl
    private lateinit var createRepo: OrderCreationRepositoryImpl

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
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyPair = E13TestSigningFixture.generateKeyPair()

        seedTwoBusinesses()
        readRepo = OrderReadRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher
        )
        createRepo = createOrderCreationRepo()
        authenticateAsOwnerA()
    }

    @After
    fun tearDown() {
        if (db.isOpen) {
            db.close()
        }
    }

    @Test
    fun `1_getOrderDetail_returns_full_detail_with_header_customer_items_costs_and_adjustments`() = runTest(testDispatcher) {
        val created = createSampleOrderInBizA(
            idempotencyKey = "idem-det-1",
            notes = "Pisahkan baju putih dan halus",
            includeSecondItem = true,
            includeOrderFee = true
        )

        val result = readRepo.getOrderDetail(created.id)
        assertTrue(result is OrderDetailResult.Success)
        val detail = (result as OrderDetailResult.Success).detail

        assertEquals(created.id, detail.id)
        assertEquals(bizAId, detail.businessId)
        assertEquals(created.orderNumber, detail.orderNumber)
        assertEquals(OrderStatus.RECEIVED, detail.orderStatus)
        assertEquals(PaymentStatus.UNPAID, detail.paymentStatus)
        assertEquals(created.createdAt, detail.createdAt)
        assertEquals("Pisahkan baju putih dan halus", detail.notes)

        assertEquals(custAId, detail.customerId)
        assertEquals("Siti Pelanggan A", detail.customerName)
        assertEquals("PEL-00001", detail.customerNumber)

        // Line 1: Cuci Kiloan Express 2.12 kg -> 2500g @ 12_000 = 30_000 + Pewangi (1_500 * 2,5 = 3_750)
        // Line 2: Bed Cover 2 pcs @ 25_000 = 50_000
        // Order fee: Plastik 2_000
        assertEquals(80_000L, detail.subtotal)
        assertEquals(0L, detail.discountTotal)
        assertEquals(5_750L, detail.additionalFeeTotal)
        assertEquals(85_750L, detail.grandTotal)

        assertEquals(2, detail.items.size)
        val itemKg = detail.items.first { it.serviceId == svcAKgId }
        assertEquals("Cuci Lipat Kiloan", itemKg.serviceNameSnapshot)
        assertEquals("CUCI_KG", itemKg.serviceCodeSnapshot)
        assertEquals(ServiceUnitCode.KG, itemKg.unitCodeSnapshot)
        assertEquals("Express 1 Hari", itemKg.variantNameSnapshot)
        assertEquals(1, itemKg.quantity)
        assertEquals(2_120, itemKg.actualWeightGrams)
        assertEquals(2_500, itemKg.billableWeightGrams)
        assertEquals(12_000L, itemKg.unitPrice)
        assertEquals(30_000L, itemKg.lineSubtotal)
        assertEquals(0L, itemKg.lineDiscount)
        assertEquals(3_750L, itemKg.lineAdditionalFee)
        assertEquals(33_750L, itemKg.lineTotal)

        val itemPcs = detail.items.first { it.serviceId == svcAPcsId }
        assertEquals("Bed Cover", itemPcs.serviceNameSnapshot)
        assertEquals("BED_COVER", itemPcs.serviceCodeSnapshot)
        assertEquals(ServiceUnitCode.PCS, itemPcs.unitCodeSnapshot)
        assertNull(itemPcs.variantNameSnapshot)
        assertEquals(2, itemPcs.quantity)
        assertNull(itemPcs.actualWeightGrams)
        assertNull(itemPcs.billableWeightGrams)
        assertEquals(25_000L, itemPcs.unitPrice)
        assertEquals(50_000L, itemPcs.lineSubtotal)
        assertEquals(50_000L, itemPcs.lineTotal)

        assertEquals(2, detail.adjustments.size)
        val itemAdj = detail.adjustments.first { it.orderItemId != null }
        assertEquals(itemKg.id, itemAdj.orderItemId)
        assertEquals(OrderAdjustmentType.ADDITIONAL_FEE, itemAdj.adjustmentType)
        assertEquals(OrderAdjustmentDirection.ADD, itemAdj.adjustmentDirection)
        assertEquals("PEWANGI", itemAdj.feeCodeSnapshot)
        assertEquals("Pewangi Premium", itemAdj.feeNameSnapshot)
        assertEquals("PER_UNIT", itemAdj.calculationTypeSnapshot)
        assertEquals(3_750L, itemAdj.calculatedAmount)

        val orderAdj = detail.adjustments.first { it.orderItemId == null }
        assertEquals("PLASTIK_WAJIB", orderAdj.feeCodeSnapshot)
        assertEquals("Plastik Packing", orderAdj.feeNameSnapshot)
        assertEquals(OrderAdjustmentCalculationType.FIXED, orderAdj.calculationType)
        assertEquals(2_000L, orderAdj.calculatedAmount)
    }

    @Test
    fun `2_getOrderDetail_when_order_not_found_returns_OrderNotFound`() = runTest(testDispatcher) {
        val missing = readRepo.getOrderDetail("non-existent-order-id")
        assertEquals(OrderDetailResult.OrderNotFound, missing)

        val blank = readRepo.getOrderDetail("   ")
        assertEquals(OrderDetailResult.OrderNotFound, blank)
    }

    @Test
    fun `3_getOrderDetail_cannot_read_order_from_another_business`() = runTest(testDispatcher) {
        authenticateAsOwnerB()
        val orderInBizB = createSampleOrderInBizB(idempotencyKey = "idem-biz-b-1")

        authenticateAsOwnerA()
        val crossTenantResult = readRepo.getOrderDetail(orderInBizB.id)
        assertEquals(OrderDetailResult.OrderNotFound, crossTenantResult)
    }

    @Test
    fun `4_getOrderDetail_rejects_unauthenticated_session`() = runTest(testDispatcher) {
        val created = createSampleOrderInBizA(idempotencyKey = "idem-unauth-1")
        sessionStore.clear()

        val result = readRepo.getOrderDetail(created.id)
        assertEquals(OrderDetailResult.UnauthenticatedSession, result)
    }

    @Test
    fun `5_getOrderDetail_rejects_inactive_actor_cross_business_actor_and_inactive_business`() = runTest(testDispatcher) {
        val created = createSampleOrderInBizA(idempotencyKey = "idem-inact-1")

        // A. Cross-business actor: session claims bizAId but userId belongs to bizBId
        sessionStore.markAuthenticated(
            businessId = bizAId,
            userId = ownerBId,
            role = UserRole.OWNER,
            userSessionId = sessionOwnerAId,
            deviceId = deviceAId
        )
        assertEquals(OrderDetailResult.InvalidSession, readRepo.getOrderDetail(created.id))

        // B. Inactive actor in same business
        db.userDao().updateEmployeeStatusSync(employeeAId, bizAId, UserStatus.INACTIVE.name)
        sessionStore.markAuthenticated(
            businessId = bizAId,
            userId = employeeAId,
            role = UserRole.EMPLOYEE,
            userSessionId = sessionEmployeeAId,
            deviceId = empDeviceAId
        )
        assertEquals(OrderDetailResult.InvalidSession, readRepo.getOrderDetail(created.id))

        // C. Inactive business
        authenticateAsOwnerA()
        val existingBiz = db.businessDao().getBusinessByIdSync(bizAId)!!
        db.businessDao().update(existingBiz.copy(businessStatus = BusinessStatus.SUSPENDED.name))
        assertEquals(OrderDetailResult.InvalidSession, readRepo.getOrderDetail(created.id))
    }

    @Test
    fun `6_getOrderDetail_rejects_locked_ended_or_invalid_bound_user_session`() = runTest(testDispatcher) {
        val created = createSampleOrderInBizA(idempotencyKey = "idem-sess-1")

        // Lock active session in DB
        db.userSessionDao().lockActiveSessionSync(sessionOwnerAId, bizAId, baseUtcMillis + 5_000L)
        assertEquals(OrderDetailResult.InvalidSession, readRepo.getOrderDetail(created.id))

        // End locked session
        db.userSessionDao().endSessionSync(sessionOwnerAId, bizAId, baseUtcMillis + 10_000L)
        assertEquals(OrderDetailResult.InvalidSession, readRepo.getOrderDetail(created.id))

        // Non-existent bound session ID
        sessionStore.markAuthenticated(
            businessId = bizAId,
            userId = ownerAId,
            role = UserRole.OWNER,
            userSessionId = "missing-session-id",
            deviceId = deviceAId
        )
        assertEquals(OrderDetailResult.InvalidSession, readRepo.getOrderDetail(created.id))
    }

    @Test
    fun `7_getOrderDetail_returns_items_and_adjustments_strictly_for_target_order_only`() = runTest(testDispatcher) {
        val order1 = createSampleOrderInBizA(
            idempotencyKey = "idem-strict-1",
            notes = "Order Satu",
            includeSecondItem = false,
            includeOrderFee = true
        )
        clockMillis.addAndGet(10_000L)
        val order2 = createSampleOrderInBizA(
            idempotencyKey = "idem-strict-2",
            notes = "Order Dua",
            includeSecondItem = true,
            includeOrderFee = false
        )

        val detail1 = (readRepo.getOrderDetail(order1.id) as OrderDetailResult.Success).detail
        assertEquals(order1.id, detail1.id)
        assertEquals(1, detail1.items.size)
        assertEquals(order1.items.map { it.id }.toSet(), detail1.items.map { it.id }.toSet())
        assertEquals(order1.adjustments.map { it.id }.toSet(), detail1.adjustments.map { it.id }.toSet())

        val detail2 = (readRepo.getOrderDetail(order2.id) as OrderDetailResult.Success).detail
        assertEquals(order2.id, detail2.id)
        assertEquals(2, detail2.items.size)
        assertEquals(order2.adjustments.map { it.id }.toSet(), detail2.adjustments.map { it.id }.toSet())
        assertTrue(detail1.items.none { item -> order2.items.any { it.id == item.id } })
        assertTrue(detail1.adjustments.none { adj -> order2.adjustments.any { it.id == adj.id } })
    }

    @Test
    fun `8_getOrderDetail_preserves_historical_snapshots_when_catalog_name_and_price_change`() = runTest(testDispatcher) {
        val created = createSampleOrderInBizA(
            idempotencyKey = "idem-snap-1",
            notes = "Snapshot check",
            includeSecondItem = false,
            includeOrderFee = true
        )

        // Mutate master service name/code/price, variant name/price, and fee name/amount in catalog DB
        val svc = db.serviceDao().getByIdSync(bizAId, svcAKgId)!!
        db.serviceDao().updateSync(
            svc.copy(
                name = "Nama Layanan Baru Berubah",
                serviceCode = "NEW_CODE_99",
                basePrice = 99_000L,
                updatedAt = baseUtcMillis + 50_000L
            )
        )
        val variant = db.serviceVariantDao().getByIdSync(bizAId, varAExpressId)!!
        db.serviceVariantDao().updateSync(
            variant.copy(
                name = "Varian Baru Super Mahal",
                fixedPrice = 88_000L,
                updatedAt = baseUtcMillis + 50_000L
            )
        )
        val fee = db.serviceAdditionalFeeDao().getByIdSync(bizAId, feeAItemPewangiId)!!
        db.serviceAdditionalFeeDao().updateSync(
            fee.copy(
                name = "Biaya Baru Berubah",
                amount = 50_000L
            )
        )

        val detail = (readRepo.getOrderDetail(created.id) as OrderDetailResult.Success).detail
        assertEquals(1, detail.items.size)
        val item = detail.items.single()
        assertEquals("Cuci Lipat Kiloan", item.serviceNameSnapshot)
        assertEquals("CUCI_KG", item.serviceCodeSnapshot)
        assertEquals("Express 1 Hari", item.variantNameSnapshot)
        assertEquals(12_000L, item.unitPrice)
        assertEquals(8_000L, item.basePriceSnapshot)
        assertEquals(30_000L, item.lineSubtotal)
        assertEquals(33_750L, item.lineTotal)

        val itemFeeAdj = detail.adjustments.first { it.orderItemId == item.id }
        assertEquals("Pewangi Premium", itemFeeAdj.feeNameSnapshot)
        assertEquals("PEWANGI", itemFeeAdj.feeCodeSnapshot)
        assertEquals(3_750L, itemFeeAdj.calculatedAmount)
    }

    @Test
    fun `9_getOrderDetail_returns_DatabaseError_when_database_fails`() = runTest(testDispatcher) {
        val created = createSampleOrderInBizA(idempotencyKey = "idem-err-1")
        db.close()

        val result = readRepo.getOrderDetail(created.id)
        assertTrue("Expected DatabaseError but got $result", result is OrderDetailResult.DatabaseError)
    }

    private suspend fun createSampleOrderInBizA(
        idempotencyKey: String,
        notes: String? = null,
        includeSecondItem: Boolean = false,
        includeOrderFee: Boolean = true
    ): CreatedOrder {
        val items = mutableListOf(
            OrderCreateItemInput(
                serviceId = svcAKgId,
                variantId = varAExpressId,
                quantity = 1L,
                weightInput = OrderItemWeightInput.Grams(2_120L),
                selectedServiceFeeIds = listOf(feeAItemPewangiId)
            )
        )
        if (includeSecondItem) {
            items.add(
                OrderCreateItemInput(
                    serviceId = svcAPcsId,
                    variantId = null,
                    quantity = 2L,
                    weightInput = null
                )
            )
        }
        val request = OrderCreateRequest(
            businessId = bizAId,
            customerId = custAId,
            idempotencyKey = idempotencyKey,
            items = items,
            selectedOrderFeeIds = if (includeOrderFee) listOf(feeAOrderPlastikId) else emptyList(),
            excludedOptionalAutoOrderFeeIds = if (includeOrderFee) emptyList() else listOf(feeAOrderPlastikId),
            notes = notes
        )
        val result = createRepo.createOrder(request)
        assertTrue("Order creation failed: $result", result is OrderCreationResult.Created)
        return (result as OrderCreationResult.Created).order
    }

    private suspend fun createSampleOrderInBizB(idempotencyKey: String): CreatedOrder {
        val request = OrderCreateRequest(
            businessId = bizBId,
            customerId = custBId,
            idempotencyKey = idempotencyKey,
            items = listOf(
                OrderCreateItemInput(
                    serviceId = svcBKgId,
                    variantId = null,
                    quantity = 1L,
                    weightInput = OrderItemWeightInput.Grams(2_000L)
                )
            ),
            selectedOrderFeeIds = emptyList(),
            excludedOptionalAutoOrderFeeIds = listOf(feeBOrderPlastikId),
            notes = "Rahasia Bisnis B"
        )
        val result = createRepo.createOrder(request)
        assertTrue("Order B creation failed: $result", result is OrderCreationResult.Created)
        return (result as OrderCreationResult.Created).order
    }

    private fun authenticateAsOwnerA() {
        sessionStore.markAuthenticated(
            businessId = bizAId,
            userId = ownerAId,
            role = UserRole.OWNER,
            userSessionId = sessionOwnerAId,
            deviceId = deviceAId
        )
    }

    private fun authenticateAsOwnerB() {
        sessionStore.markAuthenticated(
            businessId = bizBId,
            userId = ownerBId,
            role = UserRole.OWNER,
            userSessionId = sessionOwnerBId,
            deviceId = deviceBId
        )
    }

    private fun createOrderCreationRepo(): OrderCreationRepositoryImpl {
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
            utcTimeProvider = { clockMillis.get() }
        )
    }

    private fun seedTwoBusinesses() {
        runBlocking {
            val hash = pinHasher.hashPin("123456")

            // Business A
            db.businessDao().insert(
                BusinessEntity(
                    id = bizAId,
                    businessName = "Zamira Wash A",
                    ownerName = "Owner A",
                    ownerPhone = "0811111111",
                    businessAddress = "Jl. Satu",
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = ownerAId,
                    businessId = bizAId,
                    displayName = "Owner A",
                    phone = "0811111111",
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = employeeAId,
                    businessId = bizAId,
                    displayName = "Kasir A",
                    phone = "0811111112",
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.userPermissionDao().insertSync(
                UserPermissionEntity(
                    id = "perm-emp-a",
                    businessId = bizAId,
                    userId = employeeAId,
                    permissionCode = PermissionCode.ORDER_CREATE.name,
                    isAllowed = 1,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceAId,
                    businessId = bizAId,
                    deviceName = "Tablet A",
                    deviceType = "TABLET",
                    appInstallationId = "inst-det-a",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = empDeviceAId,
                    businessId = bizAId,
                    deviceName = "Tablet A Kasir",
                    deviceType = "TABLET",
                    appInstallationId = "inst-det-emp-a",
                    isPrimary = 0,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = sessionOwnerAId,
                    businessId = bizAId,
                    userId = ownerAId,
                    deviceId = deviceAId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = sessionEmployeeAId,
                    businessId = bizAId,
                    userId = employeeAId,
                    deviceId = empDeviceAId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custAId,
                    businessId = bizAId,
                    customerNumber = "PEL-00001",
                    name = "Siti Pelanggan A",
                    normalizedName = "siti pelanggan a",
                    phone = "0812111111",
                    normalizedPhone = "0812111111",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = catAId,
                    businessId = bizAId,
                    name = "Kiloan & Satuan",
                    code = "KILOAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcAKgId,
                    businessId = bizAId,
                    categoryId = catAId,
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
                    id = svcAPcsId,
                    businessId = bizAId,
                    categoryId = catAId,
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
            db.serviceVariantDao().insertSync(
                ServiceVariantEntity(
                    id = varAExpressId,
                    businessId = bizAId,
                    serviceId = svcAKgId,
                    variantCode = "EXPRESS",
                    name = "Express 1 Hari",
                    pricingMode = VariantPricingMode.FIXED_PRICE.name,
                    fixedPrice = 12_000L,
                    weightRoundingMode = WeightRoundingMode.UP.name,
                    weightRoundingIncrementGrams = 500,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeAItemPewangiId,
                    businessId = bizAId,
                    serviceId = svcAKgId,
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
                    id = feeAOrderPlastikId,
                    businessId = bizAId,
                    serviceId = null,
                    feeCode = "PLASTIK_WAJIB",
                    name = "Plastik Packing",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 2_000L,
                    percentageBasisPoints = null,
                    isOptional = 1,
                    applicationMode = FeeApplicationMode.AUTOMATIC.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = db,
                businessId = bizAId,
                actorUserId = ownerAId,
                nowUtcMillis = baseUtcMillis
            )
            seedH2LicenseForBusiness(bizAId, "cl-det-a")

            // Business B
            db.businessDao().insert(
                BusinessEntity(
                    id = bizBId,
                    businessName = "Zamira Wash B",
                    ownerName = "Owner B",
                    ownerPhone = "0822222222",
                    businessAddress = "Jl. Dua",
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = ownerBId,
                    businessId = bizBId,
                    displayName = "Owner B",
                    phone = "0822222222",
                    pinHash = hash.pinHash,
                    pinSalt = hash.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceBId,
                    businessId = bizBId,
                    deviceName = "Tablet B",
                    deviceType = "TABLET",
                    appInstallationId = "inst-det-b",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = sessionOwnerBId,
                    businessId = bizBId,
                    userId = ownerBId,
                    deviceId = deviceBId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = custBId,
                    businessId = bizBId,
                    customerNumber = "PEL-00001",
                    name = "Budi Pelanggan B",
                    normalizedName = "budi pelanggan b",
                    phone = "0822999999",
                    normalizedPhone = "0822999999",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = catBId,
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
                    id = svcBKgId,
                    businessId = bizBId,
                    categoryId = catBId,
                    serviceCode = "CUCI_KG_B",
                    name = "Cuci Kiloan B",
                    unitCode = ServiceUnitCode.KG.name,
                    pricingMode = ServicePricingMode.PER_WEIGHT.name,
                    basePrice = 9_000L,
                    estimatedDurationMinutes = 1440,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeBOrderPlastikId,
                    businessId = bizBId,
                    serviceId = null,
                    feeCode = "PLASTIK_B",
                    name = "Plastik B",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 1_500L,
                    percentageBasisPoints = null,
                    isOptional = 1,
                    applicationMode = FeeApplicationMode.AUTOMATIC.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = db,
                businessId = bizBId,
                actorUserId = ownerBId,
                nowUtcMillis = baseUtcMillis
            )
            seedH2LicenseForBusiness(bizBId, "cl-det-b")
        }
    }

    private fun seedH2LicenseForBusiness(businessId: String, centralLicenseId: String) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val snapshot = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = businessId,
            centralLicenseId = centralLicenseId,
            licenseVersion = 1L,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
            lastValidatedAt = baseUtcMillis,
            snapshotJson = snapshot
        )
        val sig = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims)
        val res = h2.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = businessId,
                centralLicenseId = centralLicenseId,
                rawClaimsJson = claims,
                signaturePayload = sig,
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = h2KeyId
            )
        )
        assertTrue(res is H2VerificationResult.Verified)
    }
}

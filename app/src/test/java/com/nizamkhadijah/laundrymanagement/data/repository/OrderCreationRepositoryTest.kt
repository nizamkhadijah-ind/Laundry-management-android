package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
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
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderEntitlementFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderManualAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderManualPriceOverrideInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.security.KeyPair
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OrderCreationRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher()

    private lateinit var h2KeyId: String
    private lateinit var h2KeyPair: KeyPair
    private lateinit var e13KeyId: String
    private lateinit var e13KeyPair: KeyPair

    private val bizId = "biz-order-1"
    private val bizBId = "biz-order-2"
    private val ownerId = "user-owner-1"
    private val employeeId = "user-emp-1"
    private val ownerSessionId = "sess-owner-1"
    private val empSessionId = "sess-emp-1"
    private val deviceId = "dev-1"
    private val empDeviceId = "dev-emp-1"
    private val customerId = "cust-1"
    private val catId = "cat-1"
    private val svcKgId = "svc-kg-1"
    private val svcPcsId = "svc-pcs-1"
    private val varExpressId = "var-exp-1"
    private val feePerUnitId = "fee-pewangi-1"
    private val feeOrderAutoId = "fee-order-pack-1"

    // 2025-03-15T10:00:00Z -> period key 202503
    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = PartnerTestSigningFixture.openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        clockMillis = AtomicLong(baseUtcMillis)
        h2KeyId = "h2-key-2025"
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyId = "e13-key-2025"
        e13KeyPair = E13TestSigningFixture.generateKeyPair()

        seedBaseTenantData(bizId, prefix = "A")
        seedBaseTenantData(bizBId, prefix = "B")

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
        db.close()
    }

    private fun seedBaseTenantData(targetBizId: String, prefix: String) {
        val oId = if (prefix == "A") ownerId else "owner-$prefix"
        val eId = if (prefix == "A") employeeId else "emp-$prefix"
        val dId = if (prefix == "A") deviceId else "dev-$prefix"
        val edId = if (prefix == "A") empDeviceId else "dev-emp-$prefix"
        val osId = if (prefix == "A") ownerSessionId else "sess-owner-$prefix"
        val esId = if (prefix == "A") empSessionId else "sess-emp-$prefix"
        val cId = if (prefix == "A") customerId else "cust-$prefix"
        val cat = if (prefix == "A") catId else "cat-$prefix"
        val sKg = if (prefix == "A") svcKgId else "svc-kg-$prefix"
        val sPcs = if (prefix == "A") svcPcsId else "svc-pcs-$prefix"
        val vExp = if (prefix == "A") varExpressId else "var-exp-$prefix"
        val fUnit = if (prefix == "A") feePerUnitId else "fee-pewangi-$prefix"
        val fOrder = if (prefix == "A") feeOrderAutoId else "fee-order-$prefix"

        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = targetBizId,
                    businessName = "Laundry $prefix",
                    ownerName = "Owner $prefix",
                    ownerPhone = "081111111$prefix",
                    businessAddress = "Jl. Test $prefix",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            val ownerPin = pinHasher.hashPin("123456")
            val empPin = pinHasher.hashPin("654321")
            db.userDao().insertSync(
                UserEntity(
                    id = oId,
                    businessId = targetBizId,
                    displayName = "Owner $prefix",
                    phone = "081111111$prefix",
                    pinHash = ownerPin.pinHash,
                    pinSalt = ownerPin.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = eId,
                    businessId = targetBizId,
                    displayName = "Kasir $prefix",
                    phone = "082222222$prefix",
                    pinHash = empPin.pinHash,
                    pinSalt = empPin.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = dId,
                    businessId = targetBizId,
                    deviceName = "POS $prefix",
                    deviceType = "PHONE",
                    appInstallationId = "install-$prefix",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = edId,
                    businessId = targetBizId,
                    deviceName = "POS Kasir $prefix",
                    deviceType = "PHONE",
                    appInstallationId = "install-emp-$prefix",
                    isPrimary = 0,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = osId,
                    businessId = targetBizId,
                    userId = oId,
                    deviceId = dId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = esId,
                    businessId = targetBizId,
                    userId = eId,
                    deviceId = edId,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.customerDao().insertSync(
                CustomerEntity(
                    id = cId,
                    businessId = targetBizId,
                    customerNumber = "CUST-$prefix-001",
                    name = "Pelanggan $prefix",
                    normalizedName = "pelanggan ${prefix.lowercase()}",
                    phone = "081234500$prefix",
                    normalizedPhone = "081234500${prefix.lowercase()}",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = cat,
                    businessId = targetBizId,
                    name = "Kiloan",
                    code = "KILOAN_$prefix",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = sKg,
                    businessId = targetBizId,
                    categoryId = cat,
                    serviceCode = "CUCI_KG_$prefix",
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
                    id = sPcs,
                    businessId = targetBizId,
                    categoryId = cat,
                    serviceCode = "CUCI_PCS_$prefix",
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
                    id = vExp,
                    businessId = targetBizId,
                    serviceId = sKg,
                    variantCode = "EXPRESS_$prefix",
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
            db.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = fUnit,
                    businessId = targetBizId,
                    serviceId = sKg,
                    feeCode = "PEWANGI_$prefix",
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
                    id = fOrder,
                    businessId = targetBizId,
                    serviceId = null,
                    feeCode = "PLASTIK_$prefix",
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
        }
    }

    private fun seedH2License(
        businessId: String = bizId,
        centralLicenseId: String = "cl-1",
        licenseVersion: Long = 1L,
        mode: String = "UNLIMITED",
        orderCreateEnabled: Boolean = true,
        validUntil: Long = baseUtcMillis + 30L * 24L * 3600_000L,
        lastValidatedAt: Long = baseUtcMillis
    ) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val snapshot = """{"schema_version":1,"order_create":{"enabled":$orderCreateEnabled,"mode":"$mode"}}"""
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = businessId,
            centralLicenseId = centralLicenseId,
            licenseVersion = licenseVersion,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = validUntil,
            lastValidatedAt = lastValidatedAt,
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
        assertTrue("H2 seed failed: $res", res is H2VerificationResult.Verified)
    }

    private fun createRepo(
        creditBusinessValidator: PartnerCreditRuleBusinessValidator = UncontractedCreditRuleBusinessValidator,
        failureHook: OrderWriteFailureInjectionHook = OrderWriteFailureInjectionHook {}
    ): OrderCreationRepositoryImpl {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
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
            creditBusinessValidator = creditBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerGrantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        val partnerLotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = partnerGrantVerifier,
            clock = PartnerClock { clockMillis.get() }
        )

        return OrderCreationRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            h2LicenseVerificationService = h2,
            perfumePartnerProfileRepository = partnerProfileRepo,
            partnerProgramRuleRepository = partnerRuleRepo,
            partnerCreditLotRepository = partnerLotRepo,
            calculator = OrderCreationCalculator(jcsCanonicalizer = jcs),
            ioDispatcher = Dispatchers.Unconfined,
            utcTimeProvider = { clockMillis.get() },
            failureInjectionHook = failureHook
        )
    }

    private fun grantPermission(userId: String, code: PermissionCode, allowed: Boolean) {
        db.userPermissionDao().upsertPermissionAtomicallySync(
            id = "perm-${userId}-${code.name}",
            businessId = bizId,
            userId = userId,
            permissionCode = code.name,
            isAllowed = if (allowed) 1 else 0,
            nowUtcMillis = baseUtcMillis
        )
    }

    private fun defaultOrderRequest(
        idempotencyKey: String = "idem-order-1",
        weightGrams: Long = 2_120L,
        withPerUnitFee: Boolean = true,
        manualOrderAdjs: List<OrderManualAdjustmentInput> = emptyList(),
        manualOverride: OrderManualPriceOverrideInput? = null
    ) = OrderCreateRequest(
        businessId = bizId,
        customerId = customerId,
        idempotencyKey = idempotencyKey,
        items = listOf(
            OrderCreateItemInput(
                serviceId = svcKgId,
                variantId = varExpressId,
                quantity = 1L,
                weightInput = OrderItemWeightInput.Grams(weightGrams),
                manualPriceOverride = manualOverride,
                selectedServiceFeeIds = if (withPerUnitFee) listOf(feePerUnitId) else emptyList()
            )
        ),
        manualOrderAdjustments = manualOrderAdjs,
        estimatedCompletionAtUtcMillis = baseUtcMillis + 6L * 3600_000L,
        notes = "Pisahkan baju putih"
    )

    private fun assertForeignKeysClean() {
        db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            assertEquals("Expected zero SQLite foreign key violations", 0, cursor.count)
        }
    }

    @Test
    fun `UNLIMITED happy path commits G3 B10 B11 B12 A6 atomically and preserves snapshot immutability`() = runBlocking {
        seedH2License(mode = "UNLIMITED")
        val repo = createRepo()

        // 2.120g -> UP 500g = 2.500g * 12.000/kg = 30.000
        // + PER_UNIT fee (2.500g / 1000 * 1.500 = 3.750) + order AUTO fixed fee (2.000) -> 35.750
        val res = repo.createOrder(defaultOrderRequest()) as OrderCreationResult.Created
        assertEquals(H2OrderCreateMode.UNLIMITED, res.entitlementMode)
        assertEquals("ORD-202503-000001", res.order.orderNumber)
        assertEquals(OrderStatus.RECEIVED, res.order.orderStatus)
        assertEquals(PaymentStatus.UNPAID, res.order.paymentStatus)
        assertEquals(30_000L, res.order.subtotal)
        assertEquals(0L, res.order.discountTotal)
        assertEquals(5_750L, res.order.additionalFeeTotal)
        assertEquals(35_750L, res.order.grandTotal)

        val item = res.order.items.single()
        assertEquals(2_120, item.actualWeightGrams)
        assertEquals(2_500, item.billableWeightGrams)
        assertEquals(12_000L, item.unitPrice)
        assertEquals(3_750L, item.lineAdditionalFee)

        val perUnitAdj = res.order.adjustments.first { it.serviceAdditionalFeeId == feePerUnitId }
        assertEquals(OrderAdjustmentCalculationType.FIXED, perUnitAdj.calculationType)
        assertEquals(3_750L, perUnitAdj.persistedCalculationValueForTest())
        assertEquals("PER_UNIT", perUnitAdj.calculationTypeSnapshot)
        assertEquals(1_500L, perUnitAdj.calculationValueSnapshot)

        val auditLogs = db.auditLogDao().listByEntitySync(
            businessId = bizId,
            action = AuditAction.ORDER_CREATED,
            entityType = AuditEntityType.ORDER,
            entityId = res.order.id
        )
        assertEquals(1, auditLogs.size)
        val env = AuditPayloadSerializer.parseEnvelope(auditLogs.single().afterData!!)
        assertEquals("ORD-202503-000001", env.data["order_number"])
        assertEquals(35_750, (env.data["grand_total"] as Number).toInt())

        // Zero E13/E14/E15 side effects
        assertEquals(0, db.partnerCreditLotDao().countAll())
        assertEquals(0, db.partnerCreditTransactionDao().countAll())
        assertEquals(0, db.partnerCreditUsageAllocationDao().countAll())

        // Mutate master catalog after order creation -> historical snapshots remain untouched
        val currentVar = db.serviceVariantDao().getByIdSync(bizId, varExpressId)!!
        db.serviceVariantDao().updateSync(currentVar.copy(fixedPrice = 99_000L, name = "Express Renamed"))
        val persistedItem = db.orderDao().listItemsByOrderSync(bizId, res.order.id).single()
        assertEquals(12_000L, persistedItem.unitPrice)
        assertEquals("Express 6 Jam", persistedItem.variantNameSnapshot)

        // Idempotent replay with same key & payload returns original snapshot and does not re-run G3 or price lookup
        val replay = repo.createOrder(defaultOrderRequest()) as OrderCreationResult.IdempotentReplay
        assertEquals(res.order.id, replay.order.id)
        assertEquals(35_750L, replay.order.grandTotal)
        assertEquals("ORD-202503-000001", replay.order.orderNumber)
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
        assertForeignKeysClean()
    }

    private fun com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrderAdjustment.persistedCalculationValueForTest(): Long =
        calculationValue

    @Test
    fun `idempotency conflict, cross-tenant key isolation, and DEC-136 replay after license expiry`() = runBlocking {
        seedH2License(mode = "UNLIMITED", validUntil = baseUtcMillis + 60_000L)
        val repo = createRepo()

        val created = repo.createOrder(defaultOrderRequest(idempotencyKey = "shared-key")) as OrderCreationResult.Created
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))

        // Different payload under same key in same tenant -> IdempotencyConflict, zero G3 increment
        val conflict = repo.createOrder(defaultOrderRequest(idempotencyKey = "shared-key", weightGrams = 3_000L))
        assertTrue(conflict is OrderCreationResult.IdempotencyConflict)
        assertEquals(created.order.id, (conflict as OrderCreationResult.IdempotencyConflict).existingOrderId)
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)

        // Advance clock past H2 expiry -> DEC-136 replay with identical key & payload STILL succeeds
        clockMillis.set(baseUtcMillis + 120_000L)
        val replayAfterExpiry = repo.createOrder(defaultOrderRequest(idempotencyKey = "shared-key"))
        assertTrue(replayAfterExpiry is OrderCreationResult.IdempotentReplay)
        assertEquals(created.order.id, (replayAfterExpiry as OrderCreationResult.IdempotentReplay).order.id)

        // Same idempotency_key in Tenant B succeeds independently
        clockMillis.set(baseUtcMillis)
        seedH2License(businessId = bizBId, centralLicenseId = "cl-b", mode = "UNLIMITED")
        sessionStore.markAuthenticated(
            businessId = bizBId,
            userId = "owner-B",
            role = UserRole.OWNER,
            userSessionId = "sess-owner-B",
            deviceId = "dev-B"
        )
        val bizBRes = repo.createOrder(
            OrderCreateRequest(
                businessId = bizBId,
                customerId = "cust-B",
                idempotencyKey = "shared-key",
                items = listOf(
                    OrderCreateItemInput(
                        serviceId = "svc-kg-B",
                        weightInput = OrderItemWeightInput.KilogramsText("2,0")
                    )
                )
            )
        ) as OrderCreationResult.Created
        assertEquals("ORD-202503-000001", bizBRes.order.orderNumber)
    }

    @Test
    fun `authorization, permission, owner approval, and catalog status validations fail closed with zero writes`() = runBlocking {
        seedH2License(mode = "UNLIMITED")
        val repo = createRepo()

        // 1. Cleared session
        sessionStore.clear()
        val unauth = repo.createOrder(defaultOrderRequest(idempotencyKey = "auth-1")) as OrderCreationResult.AuthorizationFailure
        assertEquals(OrderAuthFailureReason.UNAUTHENTICATED_SESSION, unauth.reason)

        // 2. Tenant mismatch
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val mismatch = repo.createOrder(
            defaultOrderRequest(idempotencyKey = "auth-2").copy(businessId = bizBId)
        ) as OrderCreationResult.AuthorizationFailure
        assertEquals(OrderAuthFailureReason.TENANT_MISMATCH, mismatch.reason)

        // 3. Employee without ORDER_CREATE denied
        sessionStore.markAuthenticated(bizId, employeeId, UserRole.EMPLOYEE, empSessionId, empDeviceId)
        val noPerm = repo.createOrder(defaultOrderRequest(idempotencyKey = "auth-3")) as OrderCreationResult.AuthorizationFailure
        assertEquals(OrderAuthFailureReason.PERMISSION_DENIED, noPerm.reason)

        // 4. Grant ORDER_CREATE -> regular order succeeds, manual override without ORDER_EDIT/approver requires approval
        grantPermission(employeeId, PermissionCode.ORDER_CREATE, true)
        val empCreated = repo.createOrder(defaultOrderRequest(idempotencyKey = "auth-4"))
        assertTrue(empCreated is OrderCreationResult.Created)

        val needApproval = repo.createOrder(
            defaultOrderRequest(
                idempotencyKey = "auth-5",
                manualOverride = OrderManualPriceOverrideInput(10_000L, "Diskon tanpa izin", null)
            )
        ) as OrderCreationResult.AuthorizationFailure
        assertEquals(OrderAuthFailureReason.APPROVAL_REQUIRED, needApproval.reason)

        // 5. Employee as approver rejected; active Owner approver succeeds
        val empApprover = repo.createOrder(
            defaultOrderRequest(
                idempotencyKey = "auth-5b",
                manualOverride = OrderManualPriceOverrideInput(10_000L, "Approve salah role", employeeId)
            )
        ) as OrderCreationResult.AuthorizationFailure
        assertEquals(OrderAuthFailureReason.APPROVAL_REQUIRED, empApprover.reason)

        val ownerApproved = repo.createOrder(
            defaultOrderRequest(
                idempotencyKey = "auth-6",
                manualOverride = OrderManualPriceOverrideInput(10_000L, "Disetujui owner", ownerId)
            )
        )
        assertTrue(ownerApproved is OrderCreationResult.Created)

        // 6. Inactive customer rejected
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val cust = db.customerDao().getByIdSync(bizId, customerId)!!
        db.customerDao().updateSync(cust.copy(status = CustomerStatus.ARCHIVED.name))
        val archivedCustRes = repo.createOrder(defaultOrderRequest(idempotencyKey = "val-1"))
        assertTrue(archivedCustRes is OrderCreationResult.ValidationFailure)
        assertEquals("customer_id", (archivedCustRes as OrderCreationResult.ValidationFailure).field)

        assertEquals(2, db.orderDao().countByBusinessSync(bizId))
    }

    @Test
    fun `H2 entitlement failures block order creation with zero G3 or table mutations`() = runBlocking {
        val repo = createRepo()

        // Missing license
        val missing = repo.createOrder(defaultOrderRequest(idempotencyKey = "h2-1")) as OrderCreationResult.EntitlementFailure
        assertEquals(OrderEntitlementFailureReason.LICENSE_MISSING, missing.reason)
        assertEquals(0, db.documentNumberSequenceDao().countAll())

        // Disabled order_create
        seedH2License(licenseVersion = 1L, orderCreateEnabled = false)
        val disabled = repo.createOrder(defaultOrderRequest(idempotencyKey = "h2-2")) as OrderCreationResult.EntitlementFailure
        assertEquals(OrderEntitlementFailureReason.ORDER_CREATE_DISABLED, disabled.reason)

        // Expired offline validity
        seedH2License(licenseVersion = 2L, orderCreateEnabled = true, validUntil = baseUtcMillis + 5_000L)
        clockMillis.set(baseUtcMillis + 10_000L)
        val expired = repo.createOrder(defaultOrderRequest(idempotencyKey = "h2-3")) as OrderCreationResult.EntitlementFailure
        assertEquals(OrderEntitlementFailureReason.LICENSE_EXPIRED, expired.reason)

        assertEquals(0, db.documentNumberSequenceDao().countAll())
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))
    }

    @Test
    fun `PARTNER_CREDIT validates E11 E12 E13 FEFO gates and stops fail-closed on B4 B5 consumption conflict`() = runBlocking {
        seedH2License(mode = "PARTNER_CREDIT")
        val repoUncontracted = createRepo(creditBusinessValidator = UncontractedCreditRuleBusinessValidator)

        // 1. Missing E11 -> PARTNER_PROFILE_MISSING
        val noProfile = repoUncontracted.createOrder(defaultOrderRequest(idempotencyKey = "pc-1")) as OrderCreationResult.EntitlementFailure
        assertEquals(OrderEntitlementFailureReason.PARTNER_PROFILE_MISSING, noProfile.reason)

        // 2. Activate E11 -> missing E12 rule -> PARTNER_RULE_UNAVAILABLE
        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        )
        val profileId = "partner-prof-1"
        val pendingRes = profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = bizId,
                partnerCode = "MITRA-01",
                rowIdForInsert = profileId
            )
        )
        assertTrue(pendingRes is PartnerProfileResult.Verified<*>)
        val claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
            businessId = bizId,
            partnerCode = "MITRA-01",
            profileId = profileId,
            issuedAt = baseUtcMillis
        )
        val syncRes = profileRepo.activateProfileFromServerSync(
            AuthenticatedPartnerActivationRequest(
                businessId = bizId,
                partnerCode = "MITRA-01",
                profileId = profileId,
                syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, h2KeyId, h2KeyPair, claims)
            )
        )
        assertTrue("E11 sync failed: $syncRes", syncRes is PartnerProfileResult.Verified<*>)

        val noRule = repoUncontracted.createOrder(defaultOrderRequest(idempotencyKey = "pc-2")) as OrderCreationResult.EntitlementFailure
        assertEquals(OrderEntitlementFailureReason.PARTNER_RULE_UNAVAILABLE, noRule.reason)

        // 3. Sync CREDIT E12 rule -> with UncontractedCreditRuleBusinessValidator -> PARTNER_RULE_UNCONTRACTED
        val ruleRepo = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val syncedRule = ruleRepo.syncCentralRule(
            PartnerTestSigningFixture.buildTestE12Envelope(
                businessId = bizId,
                centralRuleId = "rule-credit-1",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"schema_version":1,"credits_per_order":1}""",
                effectiveFrom = baseUtcMillis - 10_000L
            )
        )
        assertTrue(syncedRule is PartnerRuleResult.Verified)

        val uncontracted = repoUncontracted.createOrder(defaultOrderRequest(idempotencyKey = "pc-3")) as OrderCreationResult.EntitlementFailure
        assertEquals(OrderEntitlementFailureReason.PARTNER_RULE_UNCONTRACTED, uncontracted.reason)

        // 4. With test validator accepting the CREDIT rule -> no E13 lot -> InsufficientCredit
        val testRuleValidator = object : PartnerCreditRuleBusinessValidator {
            override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
                PartnerRuleResult.Verified(rule)
        }
        val repoWithContractedRule = createRepo(creditBusinessValidator = testRuleValidator)
        val noLot = repoWithContractedRule.createOrder(defaultOrderRequest(idempotencyKey = "pc-4"))
        assertTrue(noLot is OrderCreationResult.InsufficientCredit)

        // 5. Grant valid E13 lot -> passes E11 + E12 + E13 FEFO and stops fail-closed on B4/B5 conflict with zero mutations
        val grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        val lotRepo = RoomPartnerCreditLotRepository(
            database = db,
            jcsCanonicalizer = jcs,
            grantVerifier = grantVerifier,
            clock = PartnerClock { clockMillis.get() }
        )
        val grantClaims = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = "grant-1",
            businessId = bizId,
            partnerProfileId = profileId,
            creditsGranted = 5L,
            grantedAt = baseUtcMillis - 5_000L
        )
        val grantRes = lotRepo.ingestSignedGrant(
            E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = bizId,
                expectedPartnerProfileId = profileId,
                rawGrantPayloadJson = grantClaims,
                keyId = e13KeyId,
                keyPair = e13KeyPair,
                jcs = jcs
            )
        )
        assertTrue(grantRes is E13CreditLotResult.Verified<*>)

        val blocked = repoWithContractedRule.createOrder(defaultOrderRequest(idempotencyKey = "pc-5")) as OrderCreationResult.TransactionFailure
        assertEquals(OrderTransactionFailureReason.E13_CREDIT_CONSUMPTION_CONTRACT_BLOCKED, blocked.reason)
        assertEquals(0, db.documentNumberSequenceDao().countAll())
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditTransactionDao().countAll())
        assertEquals(0, db.partnerCreditUsageAllocationDao().countAll())
    }

    @Test
    fun `failure injection at every checkpoint rolls back G3, B10-B12, and A6 cleanly and allows idempotent retry`() = runBlocking {
        seedH2License(mode = "UNLIMITED")
        val failAt = AtomicReference<OrderWriteCheckpoint?>(null)
        val repo = createRepo(
            failureHook = OrderWriteFailureInjectionHook { checkpoint ->
                if (failAt.get() == checkpoint) {
                    throw IllegalStateException("Injected failure at $checkpoint")
                }
            }
        )

        val checkpoints = listOf(
            OrderWriteCheckpoint.AFTER_G3_ALLOCATION,
            OrderWriteCheckpoint.AFTER_ORDER_INSERT,
            OrderWriteCheckpoint.AFTER_ITEMS_INSERT,
            OrderWriteCheckpoint.AFTER_ADJUSTMENTS_INSERT,
            OrderWriteCheckpoint.AFTER_AUDIT_INSERT
        )

        for (cp in checkpoints) {
            failAt.set(cp)
            val failed = repo.createOrder(defaultOrderRequest(idempotencyKey = "retry-after-crash"))
            assertTrue("Expected TransactionFailure at $cp but got $failed", failed is OrderCreationResult.TransactionFailure)
            assertEquals("G3 must roll back on failure at $cp", 0, db.documentNumberSequenceDao().countByBusinessSync(bizId))
            assertEquals("Orders must roll back at $cp", 0, db.orderDao().countByBusinessSync(bizId))
            assertEquals("Audit logs must roll back at $cp", 0, db.auditLogDao().countByBusinessIdSync(bizId))
            assertForeignKeysClean()
        }

        // Also test lease invalidation right before transaction commit at AFTER_AUDIT_INSERT
        failAt.set(null)
        val leaseInvalidatingRepo = createRepo(
            failureHook = OrderWriteFailureInjectionHook { cp ->
                if (cp == OrderWriteCheckpoint.AFTER_AUDIT_INSERT) {
                    sessionStore.clear()
                }
            }
        )
        val invalidated = leaseInvalidatingRepo.createOrder(defaultOrderRequest(idempotencyKey = "retry-after-crash"))
        assertTrue(invalidated is OrderCreationResult.AuthorizationFailure)
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(bizId))
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))
        assertEquals(0, db.auditLogDao().countByBusinessIdSync(bizId))

        // Restore session and retry with same idempotencyKey -> commits cleanly with sequence #1
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val recovered = repo.createOrder(defaultOrderRequest(idempotencyKey = "retry-after-crash")) as OrderCreationResult.Created
        assertEquals("ORD-202503-000001", recovered.order.orderNumber)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
        assertForeignKeysClean()
    }

    @Test
    fun `concurrent identical and distinct order submissions preserve G3 monotonicity and single idempotent commit`() = runBlocking {
        seedH2License(mode = "UNLIMITED")
        val repo = createRepo()

        // 6 parallel submissions with identical idempotency_key
        val sameKeyResults = (1..6).map {
            async(Dispatchers.Default) {
                repo.createOrder(defaultOrderRequest(idempotencyKey = "concurrent-same"))
            }
        }.awaitAll()

        val createdCount = sameKeyResults.count { it is OrderCreationResult.Created }
        val replayCount = sameKeyResults.count { it is OrderCreationResult.IdempotentReplay }
        assertEquals(1, createdCount)
        assertEquals(5, replayCount)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)

        // 4 parallel submissions with distinct idempotency keys
        val distinctResults = (1..4).map { i ->
            async(Dispatchers.Default) {
                repo.createOrder(defaultOrderRequest(idempotencyKey = "concurrent-distinct-$i"))
            }
        }.awaitAll()

        assertTrue(distinctResults.all { it is OrderCreationResult.Created })
        val numbers = distinctResults.map { (it as OrderCreationResult.Created).order.orderNumber }.sorted()
        assertEquals(
            listOf(
                "ORD-202503-000002",
                "ORD-202503-000003",
                "ORD-202503-000004",
                "ORD-202503-000005"
            ),
            numbers
        )
        assertEquals(5, db.orderDao().countByBusinessSync(bizId))
        assertEquals(6L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
    }

    @Test
    fun `AuditPayloadSerializer enforces allowlist and secret rejection for ORDER_CREATED`() {
        val serialized = AuditPayloadSerializer.serializeForAction(
            action = AuditAction.ORDER_CREATED,
            fields = mapOf(
                "order_id" to "ord-1",
                "order_number" to "ORD-202503-000001",
                "customer_id" to customerId,
                "order_status" to "RECEIVED",
                "payment_status" to "UNPAID",
                "subtotal" to 20_000L,
                "discount_total" to 0L,
                "additional_fee_total" to 0L,
                "grand_total" to 20_000L,
                "item_count" to 1,
                "adjustment_count" to 0,
                "entitlement_mode" to "UNLIMITED",
                "idempotency_key" to "idem-1",
                "payload_hash" to "a".repeat(64),
                "estimated_completion_at" to null
            )
        )
        assertNotNull(serialized)

        val unknownRejected = runCatching {
            AuditPayloadSerializer.serializeForAction(
                action = AuditAction.ORDER_CREATED,
                fields = mapOf("unknown_field" to "x")
            )
        }.isFailure
        assertTrue(unknownRejected)
    }
}

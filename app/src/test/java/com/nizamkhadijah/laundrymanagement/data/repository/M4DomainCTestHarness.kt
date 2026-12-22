package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.InMemoryHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.Closeable
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue

internal class M4DomainCTestHarness(
    val db: AppDatabase,
    val sessionStore: ProcessAuthSessionStore,
    val handoverPolicyStore: InMemoryHandoverPolicyStore,
    val clockMillis: AtomicLong
) : Closeable {

    val jcs = Rfc8785JcsCanonicalizer()
    val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
    val h2KeyId = "m4-h2-key"
    val h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
    val e13KeyId = "m4-e13-key"
    val e13KeyPair = E13TestSigningFixture.generateKeyPair()

    val bizAId = "biz-m4-a"
    val bizBId = "biz-m4-b"
    val ownerAId = "owner-m4-a"
    val productionEmpId = "prod-emp-m4-a"
    val cashierEmpId = "cashier-emp-m4-a"
    val inactiveEmpId = "inactive-emp-m4-a"
    val ownerBId = "owner-m4-b"

    val ownerASessId = "sess-owner-m4-a"
    val prodSessId = "sess-prod-m4-a"
    val cashierSessId = "sess-cashier-m4-a"
    val devAId = "dev-m4-a"
    val devProdAId = "dev-prod-m4-a"
    val devCashierAId = "dev-cashier-m4-a"
    val devBId = "dev-m4-b"
    val ownerBSessId = "sess-owner-m4-b"

    val custAId = "cust-m4-a"
    val catAId = "cat-m4-a"
    val svcKgAId = "svc-kg-m4-a"
    val svcPcsAId = "svc-pcs-m4-a"

    val payloadHasher = DomainCCanonicalPayloadHasher(jcs)

    val workflowRepo = ProductionWorkflowRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        handoverPolicyStore = handoverPolicyStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        utcTimeProvider = { clockMillis.get() }
    )
    val stageRepo = ProductionStageRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        utcTimeProvider = { clockMillis.get() }
    )
    val taskRepo = ProductionTaskRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        payloadHasher = payloadHasher,
        utcTimeProvider = { clockMillis.get() }
    )
    val qcRepo = QualityControlRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        payloadHasher = payloadHasher,
        utcTimeProvider = { clockMillis.get() }
    )
    val incidentRepo = IncidentAndReworkRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        payloadHasher = payloadHasher,
        utcTimeProvider = { clockMillis.get() }
    )
    val handoverRepo = OrderHandoverRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        handoverPolicyStore = handoverPolicyStore,
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        payloadHasher = payloadHasher,
        utcTimeProvider = { clockMillis.get() }
    )

    fun createOrderCreationRepo(
        targetDb: AppDatabase = db,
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
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerCreditLotRepository = RoomPartnerCreditLotRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        ),
        partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
            database = targetDb,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        ),
        databaseOperationCoordinator = coordinator,
        calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcs),
            jcsCanonicalizer = jcs
        ),
        ioDispatcher = Dispatchers.IO,
        utcTimeProvider = { clockMillis.get() },
        failureInjectionHook = failureHook
    )
    }

    fun seedStandardTenants(seedWorkflowForA: Boolean = true) {
        val now = clockMillis.get()
        val pin = pinHasher.hashPin("123456")
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = bizAId,
                    businessName = "Zamira A",
                    ownerName = "Owner A",
                    ownerPhone = "0811111111",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.businessDao().insert(
                BusinessEntity(
                    id = bizBId,
                    businessName = "Zamira B",
                    ownerName = "Owner B",
                    ownerPhone = "0822222222",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = now,
                    updatedAt = now
                )
            )
            val users = listOf(
                UserEntity(ownerAId, bizAId, "Owner A", "0811111111", pin.pinHash, pin.pinSalt, UserRole.OWNER.name, UserStatus.ACTIVE.name, now),
                UserEntity(productionEmpId, bizAId, "Staf Produksi", "0811111112", pin.pinHash, pin.pinSalt, UserRole.EMPLOYEE.name, UserStatus.ACTIVE.name, now),
                UserEntity(cashierEmpId, bizAId, "Kasir", "0811111113", pin.pinHash, pin.pinSalt, UserRole.EMPLOYEE.name, UserStatus.ACTIVE.name, now),
                UserEntity(inactiveEmpId, bizAId, "Ex Staf", "0811111114", pin.pinHash, pin.pinSalt, UserRole.EMPLOYEE.name, UserStatus.INACTIVE.name, now),
                UserEntity(ownerBId, bizBId, "Owner B", "0822222222", pin.pinHash, pin.pinSalt, UserRole.OWNER.name, UserStatus.ACTIVE.name, now)
            )
            users.forEach { db.userDao().insertSync(it) }

            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = devAId,
                    businessId = bizAId,
                    deviceName = "Tab A",
                    deviceType = "TABLET",
                    appInstallationId = "inst-m4-a",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = devProdAId,
                    businessId = bizAId,
                    deviceName = "Tab Prod A",
                    deviceType = "TABLET",
                    appInstallationId = "inst-prod-m4-a",
                    isPrimary = 0,
                    status = "ACTIVE",
                    registeredAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = devCashierAId,
                    businessId = bizAId,
                    deviceName = "Tab Cashier A",
                    deviceType = "TABLET",
                    appInstallationId = "inst-cashier-m4-a",
                    isPrimary = 0,
                    status = "ACTIVE",
                    registeredAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = devBId,
                    businessId = bizBId,
                    deviceName = "Tab B",
                    deviceType = "TABLET",
                    appInstallationId = "inst-m4-b",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = now
                )
            )

            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerASessId,
                    businessId = bizAId,
                    userId = ownerAId,
                    deviceId = devAId,
                    startedAt = now,
                    lastActivityAt = now,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = prodSessId,
                    businessId = bizAId,
                    userId = productionEmpId,
                    deviceId = devProdAId,
                    startedAt = now,
                    lastActivityAt = now,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = cashierSessId,
                    businessId = bizAId,
                    userId = cashierEmpId,
                    deviceId = devCashierAId,
                    startedAt = now,
                    lastActivityAt = now,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerBSessId,
                    businessId = bizBId,
                    userId = ownerBId,
                    deviceId = devBId,
                    startedAt = now,
                    lastActivityAt = now,
                    status = UserSessionStatus.ACTIVE.name
                )
            )

            PermissionCode.PRODUCTION_PRESET_CODES.forEach { code ->
                db.userPermissionDao().upsertPermissionAtomicallySync(
                    id = UUID.randomUUID().toString(),
                    businessId = bizAId,
                    userId = productionEmpId,
                    permissionCode = code.name,
                    isAllowed = 1,
                    nowUtcMillis = now
                )
            }
            PermissionCode.CASHIER_PRESET_CODES.forEach { code ->
                db.userPermissionDao().upsertPermissionAtomicallySync(
                    id = UUID.randomUUID().toString(),
                    businessId = bizAId,
                    userId = cashierEmpId,
                    permissionCode = code.name,
                    isAllowed = 1,
                    nowUtcMillis = now
                )
            }

            db.customerDao().insertSync(
                CustomerEntity(
                    id = custAId,
                    businessId = bizAId,
                    customerNumber = "PEL-00001",
                    name = "Siti",
                    normalizedName = "siti",
                    phone = "0812345",
                    normalizedPhone = "0812345",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = catAId,
                    businessId = bizAId,
                    name = "Layanan",
                    code = "LAYANAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcKgAId,
                    businessId = bizAId,
                    categoryId = catAId,
                    serviceCode = "CUCI_KG",
                    name = "Cuci Lipat Kg",
                    unitCode = ServiceUnitCode.KG.name,
                    pricingMode = ServicePricingMode.PER_WEIGHT.name,
                    basePrice = 8_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = svcPcsAId,
                    businessId = bizAId,
                    categoryId = catAId,
                    serviceCode = "JAKET_PCS",
                    name = "Cuci Jaket",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 15_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )

            if (seedWorkflowForA) {
                DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                    database = db,
                    businessId = bizAId,
                    actorUserId = ownerAId,
                    nowUtcMillis = now
                )
            }
        }
        seedH2UnlimitedLicense(bizAId)
        switchToOwnerA()
    }

    fun grantPermission(userId: String, code: PermissionCode, allowed: Boolean = true) {
        val now = clockMillis.get()
        db.userPermissionDao().upsertPermissionAtomicallySync(
            id = UUID.randomUUID().toString(),
            businessId = bizAId,
            userId = userId,
            permissionCode = code.name,
            isAllowed = if (allowed) 1 else 0,
            nowUtcMillis = now
        )
    }

    fun seedH2UnlimitedLicense(businessId: String = bizAId) {
        val now = clockMillis.get()
        val h2 = H2TestSigningFixture.createVerificationService(
            database = db,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { clockMillis.get() }
        )
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = businessId,
            centralLicenseId = "cl-$businessId",
            licenseVersion = 1L,
            issuedAt = now - 60_000L,
            validUntil = now + 30L * 24L * 3600_000L,
            lastValidatedAt = now,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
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
        assertTrue(res is H2VerificationResult.Verified)
    }

    fun switchToOwnerA() {
        sessionStore.markAuthenticated(bizAId, ownerAId, UserRole.OWNER, ownerASessId, devAId)
    }

    fun switchToProductionEmployee() {
        sessionStore.markAuthenticated(bizAId, productionEmpId, UserRole.EMPLOYEE, prodSessId, devProdAId)
    }

    fun switchToCashierEmployee() {
        sessionStore.markAuthenticated(bizAId, cashierEmpId, UserRole.EMPLOYEE, cashierSessId, devCashierAId)
    }

    fun switchToOwnerB() {
        sessionStore.markAuthenticated(bizBId, ownerBId, UserRole.OWNER, ownerBSessId, devBId)
    }

    suspend fun createMixedOrder(
        idempotencyKey: String = "ord-${UUID.randomUUID()}",
        kgGrams: Long = 2_500L,
        pcsQty: Int = 3
    ): CreatedOrder {
        val orderRepo = createOrderCreationRepo()
        val res = orderRepo.createOrder(
            OrderCreateRequest(
                businessId = bizAId,
                customerId = custAId,
                idempotencyKey = idempotencyKey,
                items = listOf(
                    OrderCreateItemInput(
                        serviceId = svcKgAId,
                        quantity = 1,
                        weightInput = OrderItemWeightInput.Grams(kgGrams)
                    ),
                    OrderCreateItemInput(
                        serviceId = svcPcsAId,
                        quantity = pcsQty.toLong()
                    )
                )
            )
        )
        assertTrue("Expected Created but got $res", res is OrderCreationResult.Created)
        return (res as OrderCreationResult.Created).order
    }

    suspend fun completeAllPreHandoverStages(orderId: String) {
        val stages = db.orderItemProductionStageDao().listByOrderSync(bizAId, orderId)
            .filter { it.stageCodeSnapshot != CanonicalMediumStage.HANDED_OVER_CODE }
            .sortedWith(compareBy({ it.orderItemId }, { it.sequenceNumber }))
        for (stage in stages) {
            if (stage.status == OrderItemStageStatus.COMPLETED.name) continue
            if (stage.status == OrderItemStageStatus.PENDING.name) {
                val startRes = stageRepo.startStage(StageTransitionRequest(stage.id, "Mulai ${stage.stageCodeSnapshot}"))
                assertTrue("Expected start success for ${stage.stageCodeSnapshot} but got $startRes", startRes is StageTransitionResult.Success)
            }
            val compRes = stageRepo.completeStage(StageTransitionRequest(stage.id, "Selesai ${stage.stageCodeSnapshot}"))
            assertTrue("Expected complete success for ${stage.stageCodeSnapshot} but got $compRes", compRes is StageTransitionResult.Success)
        }
    }

    fun setOrderPaymentStatusForTest(orderId: String, paymentStatus: PaymentStatus) {
        db.openHelper.writableDatabase.execSQL(
            "UPDATE orders SET payment_status = ? WHERE id = ?",
            arrayOf(paymentStatus.name, orderId)
        )
    }

    override fun close() {
        db.close()
    }

    companion object {
        fun openInMemory(
            baseUtcMillis: Long = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0),
            fileDbPath: String? = null
        ): M4DomainCTestHarness {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = if (fileDbPath == null) {
                Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                    .allowMainThreadQueries()
                    .setQueryExecutor { it.run() }
                    .setTransactionExecutor { it.run() }
                    .addCallback(AppDatabase.constraintCallback)
                    .build()
            } else {
                Room.databaseBuilder(context, AppDatabase::class.java, fileDbPath)
                    .allowMainThreadQueries()
                    .addCallback(AppDatabase.constraintCallback)
                    .build()
            }
            return M4DomainCTestHarness(
                db = db,
                sessionStore = ProcessAuthSessionStore(),
                handoverPolicyStore = InMemoryHandoverPolicyStore(),
                clockMillis = AtomicLong(baseUtcMillis)
            )
        }
    }
}

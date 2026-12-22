package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditDirection
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditTransactionType
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15TestSqlFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLot
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditUseRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.security.KeyPair
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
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

    private fun seedBaseTenantData(targetDb: AppDatabase, targetBizId: String, prefix: String) {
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
            targetDb.businessDao().insert(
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
            targetDb.userDao().insertSync(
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
            targetDb.userDao().insertSync(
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
            targetDb.registeredDeviceDao().insertSync(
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
            targetDb.registeredDeviceDao().insertSync(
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
            targetDb.userSessionDao().insertSync(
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
            targetDb.userSessionDao().insertSync(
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
            targetDb.customerDao().insertSync(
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
            targetDb.serviceCategoryDao().insertSync(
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
            targetDb.serviceDao().insertSync(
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
            targetDb.serviceDao().insertSync(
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
            targetDb.serviceVariantDao().insertSync(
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
            targetDb.serviceAdditionalFeeDao().insertSync(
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
            targetDb.serviceAdditionalFeeDao().insertSync(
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
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = targetDb,
                businessId = targetBizId,
                actorUserId = oId,
                nowUtcMillis = baseUtcMillis
            )
        }
    }

    private fun seedBaseTenantData(targetBizId: String, prefix: String) {
        seedBaseTenantData(db, targetBizId, prefix)
    }

    private fun seedH2License(
        targetDb: AppDatabase = db,
        businessId: String = bizId,
        centralLicenseId: String = "cl-1",
        licenseVersion: Long = 1L,
        mode: String = "UNLIMITED",
        orderCreateEnabled: Boolean = true,
        validUntil: Long = baseUtcMillis + 30L * 24L * 3600_000L,
        lastValidatedAt: Long = baseUtcMillis
    ) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = targetDb,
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

    private val contractedRuleValidator = object : PartnerCreditRuleBusinessValidator {
        override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
            PartnerRuleResult.Verified(rule)
    }

    private fun seedActivePartnerAndCreditRule(
        targetDb: AppDatabase = db,
        targetBizId: String = bizId,
        profileId: String = "partner-prof-1",
        partnerCode: String = "MITRA-01"
    ): String {
        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = targetDb,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { clockMillis.get() }
        )
        val pendingRes = profileRepo.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = targetBizId,
                partnerCode = partnerCode,
                rowIdForInsert = profileId
            )
        )
        assertTrue(pendingRes is PartnerProfileResult.Verified<*>)
        val claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
            businessId = targetBizId,
            partnerCode = partnerCode,
            profileId = profileId,
            issuedAt = baseUtcMillis
        )
        val syncRes = profileRepo.activateProfileFromServerSync(
            AuthenticatedPartnerActivationRequest(
                businessId = targetBizId,
                partnerCode = partnerCode,
                profileId = profileId,
                syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, h2KeyId, h2KeyPair, claims)
            )
        )
        assertTrue("E11 sync failed: $syncRes", syncRes is PartnerProfileResult.Verified<*>)

        val ruleRepo = RoomPartnerProgramRuleRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val syncedRule = ruleRepo.syncCentralRule(
            PartnerTestSigningFixture.buildTestE12Envelope(
                businessId = targetBizId,
                centralRuleId = "rule-credit-$targetBizId",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"schema_version":1,"credits_per_order":1}""",
                effectiveFrom = baseUtcMillis - 10_000L
            )
        )
        assertTrue(syncedRule is PartnerRuleResult.Verified)
        return profileId
    }

    private fun ingestSignedCreditLot(
        targetDb: AppDatabase = db,
        targetBizId: String = bizId,
        partnerProfileId: String,
        grantReferenceId: String,
        creditsGranted: Long,
        grantedAt: Long = baseUtcMillis - 5_000L,
        rowIdForInsert: String? = null
    ): PartnerCreditLot {
        val grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        val lotRepo = RoomPartnerCreditLotRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            grantVerifier = grantVerifier,
            clock = PartnerClock { clockMillis.get() }
        )
        val grantClaims = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = grantReferenceId,
            businessId = targetBizId,
            partnerProfileId = partnerProfileId,
            creditsGranted = creditsGranted,
            grantedAt = grantedAt
        )
        val grantRes = lotRepo.ingestSignedGrant(
            E13TestSigningFixture.buildSignedGrantEnvelope(
                expectedBusinessId = targetBizId,
                expectedPartnerProfileId = partnerProfileId,
                rawGrantPayloadJson = grantClaims,
                keyId = e13KeyId,
                keyPair = e13KeyPair,
                rowIdForInsert = rowIdForInsert,
                jcs = jcs
            )
        )
        assertTrue("E13 grant failed: $grantRes", grantRes is E13CreditLotResult.Verified<*>)
        return (grantRes as E13CreditLotResult.Verified<E13GrantIngestionOutcome>).value.lot
    }

    private fun createLedgerRepo(targetDb: AppDatabase = db): RoomPartnerCreditLedgerRepository {
        val partnerGrantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        return RoomPartnerCreditLedgerRepository(
            database = targetDb,
            grantVerifier = partnerGrantVerifier
        )
    }

    private fun createRepo(
        targetDb: AppDatabase = db,
        targetSessionStore: ProcessAuthSessionStore = sessionStore,
        creditBusinessValidator: PartnerCreditRuleBusinessValidator = UncontractedCreditRuleBusinessValidator,
        failureHook: OrderWriteFailureInjectionHook = OrderWriteFailureInjectionHook {}
    ): OrderCreationRepositoryImpl {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val h2 = H2TestSigningFixture.createVerificationService(
            database = targetDb,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            databaseOperationCoordinator = coordinator,
            clockMillis = { clockMillis.get() }
        )
        val partnerAuth = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs)
        val partnerProfileRepo = RoomPerfumePartnerProfileRepository(
            database = targetDb,
            syncAuthenticator = partnerAuth,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerRuleRepo = RoomPartnerProgramRuleRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = creditBusinessValidator,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerGrantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        val partnerLotRepo = RoomPartnerCreditLotRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            grantVerifier = partnerGrantVerifier,
            clock = PartnerClock { clockMillis.get() }
        )
        val partnerLedgerRepo = RoomPartnerCreditLedgerRepository(
            database = targetDb,
            grantVerifier = partnerGrantVerifier
        )

        return OrderCreationRepositoryImpl(
            database = targetDb,
            sessionStore = targetSessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(targetDb),
            h2LicenseVerificationService = h2,
            perfumePartnerProfileRepository = partnerProfileRepo,
            partnerProgramRuleRepository = partnerRuleRepo,
            partnerCreditLotRepository = partnerLotRepo,
            partnerCreditLedgerRepository = partnerLedgerRepo,
            databaseOperationCoordinator = coordinator,
            calculator = OrderCreationCalculator(jcsCanonicalizer = jcs),
            ioDispatcher = Dispatchers.IO,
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
    fun `PARTNER_CREDIT enforces E11 E12 E13 gates and atomically commits G3, B10-B12, E13-E15, and A6`() = runBlocking {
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

        // 4. With contracted validator -> no E13 lot -> InsufficientCredit (zero mutations)
        val repoWithContractedRule = createRepo(creditBusinessValidator = contractedRuleValidator)
        val noLot = repoWithContractedRule.createOrder(defaultOrderRequest(idempotencyKey = "pc-4"))
        assertTrue(noLot is OrderCreationResult.InsufficientCredit)
        assertEquals(0, db.documentNumberSequenceDao().countAll())

        // 5. Grant valid E13 lot (5 credits) -> PARTNER_CREDIT creates order atomically and debits 1 credit
        val lot = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-happy-1",
            creditsGranted = 5L,
            rowIdForInsert = "lot-happy-1"
        )

        val created = repoWithContractedRule.createOrder(defaultOrderRequest(idempotencyKey = "pc-5")) as OrderCreationResult.Created
        assertEquals(H2OrderCreateMode.PARTNER_CREDIT, created.entitlementMode)
        assertEquals("ORD-202503-000001", created.order.orderNumber)
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(1, db.orderDao().listItemsByOrderSync(bizId, created.order.id).size)
        assertEquals(2, db.orderDao().listAdjustmentsByOrderSync(bizId, created.order.id).size)

        // Verify persisted E13 lot decremented by exactly 1
        val persistedLot = db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!
        assertEquals(5L, persistedLot.creditsGranted)
        assertEquals(4L, persistedLot.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.ACTIVE.name, persistedLot.status)

        // Verify persisted E14 USE/OUT/1 row
        val creditTx = db.partnerCreditTransactionDao().getUseByOrderSync(bizId, created.order.id)!!
        assertEquals(profileId, creditTx.partnerProfileId)
        assertEquals(lot.id, creditTx.creditLotId)
        assertEquals(E14CreditTransactionType.USE.name, creditTx.transactionType)
        assertEquals(E14CreditDirection.OUT.name, creditTx.direction)
        assertEquals(1L, creditTx.credits)
        assertEquals(created.order.id, creditTx.sourceOrderId)

        // Verify persisted E15 allocation row + exact reconciliation
        val alloc = db.partnerCreditUsageAllocationDao().getByOrderSync(bizId, created.order.id)!!
        assertEquals(creditTx.id, alloc.creditTransactionId)
        assertEquals(lot.id, alloc.creditLotId)
        assertEquals(created.order.id, alloc.orderId)
        assertEquals(1L, alloc.creditsUsed)
        assertEquals(1L, db.partnerCreditUsageAllocationDao().sumAllocatedCreditsForLotSync(bizId, lot.id))

        // Verify A6 audit log written inside the same transaction
        val auditLogs = db.auditLogDao().listByEntitySync(
            businessId = bizId,
            action = AuditAction.ORDER_CREATED,
            entityType = AuditEntityType.ORDER,
            entityId = created.order.id
        )
        assertEquals(1, auditLogs.size)
        val env = AuditPayloadSerializer.parseEnvelope(auditLogs.single().afterData!!)
        assertEquals(H2OrderCreateMode.PARTNER_CREDIT.name, env.data["entitlement_mode"])
        assertForeignKeysClean()
    }

    @Test
    fun `PARTNER_CREDIT selects deterministic FEFO lot, skips expired and depleted lots, and handles DEPLETED boundary and B5 rejection`() = runBlocking {
        seedH2License(mode = "PARTNER_CREDIT")
        val profileId = seedActivePartnerAndCreditRule()
        val repo = createRepo(creditBusinessValidator = contractedRuleValidator)

        // Lot B granted earlier (1 credit -> expires sooner -> FEFO #1)
        val lotEarlier = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-fefo-1",
            creditsGranted = 1L,
            grantedAt = baseUtcMillis - 10_000L,
            rowIdForInsert = "lot-fefo-b"
        )
        // Lot C granted later (2 credits -> expires later -> FEFO #2)
        val lotLater = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-fefo-2",
            creditsGranted = 2L,
            grantedAt = baseUtcMillis - 2_000L,
            rowIdForInsert = "lot-fefo-c"
        )
        // Lot A granted at exact same grantedAt as lotLater (expiresAt tie, id "lot-fefo-a" < "lot-fefo-c" -> FEFO tiebreak!)
        val lotSameTimeLowerId = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-fefo-3",
            creditsGranted = 1L,
            grantedAt = baseUtcMillis - 2_000L,
            rowIdForInsert = "lot-fefo-a"
        )

        // Expired lot should be ignored by FEFO
        val expiredGrant = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-fefo-expired",
            creditsGranted = 3L,
            grantedAt = E13TestSigningFixture.utcMillis(2023, 1, 1, 0, 0, 0),
            rowIdForInsert = "lot-fefo-exp"
        )
        assertTrue(expiredGrant.expiresAt < baseUtcMillis)

        // Order 1 consumes last credit of lotEarlier -> DEPLETED
        val ord1 = repo.createOrder(defaultOrderRequest(idempotencyKey = "fefo-1")) as OrderCreationResult.Created
        val pEarlier = db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotEarlier.id)!!
        assertEquals(0L, pEarlier.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.DEPLETED.name, pEarlier.status)
        assertEquals(lotEarlier.id, db.partnerCreditTransactionDao().getUseByOrderSync(bizId, ord1.order.id)!!.creditLotId)
        assertEquals(lotEarlier.id, db.partnerCreditUsageAllocationDao().getByOrderSync(bizId, ord1.order.id)!!.creditLotId)

        // Verify B5 rejects DEPLETED lot directly via E13 evaluator
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, 'RECEIVED', 'UNPAID', 10000, 0, 0, 10000, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                "ord-b5-dep-check",
                bizId,
                customerId,
                "ORD-B5-001",
                "idem-b5-dep-check",
                "b".repeat(64),
                ownerId,
                baseUtcMillis,
                baseUtcMillis
            )
        )
        val ledgerRepo = createLedgerRepo()
        val b5Rejected = db.runInTransaction(Callable {
            ledgerRepo.recordUseTransactionInActiveTx(
                RecordPartnerCreditUseRequest(
                    transactionId = "tx-b5-dep-check",
                    businessId = bizId,
                    partnerProfileId = profileId,
                    creditLotId = lotEarlier.id,
                    sourceOrderId = "ord-b5-dep-check",
                    createdAtUtcMillis = baseUtcMillis
                )
            )
        })
        assertTrue(
            "B5 must reject lot depleted by PARTNER_CREDIT order ($b5Rejected)",
            b5Rejected is E14E15LedgerResult.Rejected &&
                b5Rejected.failure is E14E15LedgerFailure.CreditLotIneligible &&
                (b5Rejected.failure as E14E15LedgerFailure.CreditLotIneligible).underlyingFailure is E13CreditLotFailure.LotDepleted
        )

        // Order 2 picks lotSameTimeLowerId ("lot-fefo-a" < "lot-fefo-c") -> DEPLETED
        val ord2 = repo.createOrder(defaultOrderRequest(idempotencyKey = "fefo-2")) as OrderCreationResult.Created
        assertEquals(lotSameTimeLowerId.id, db.partnerCreditTransactionDao().getUseByOrderSync(bizId, ord2.order.id)!!.creditLotId)
        assertEquals(PartnerCreditLotStatus.DEPLETED.name, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotSameTimeLowerId.id)!!.status)

        // Order 3 & 4 drain lotLater (2 credits -> 1 -> 0 DEPLETED)
        val ord3 = repo.createOrder(defaultOrderRequest(idempotencyKey = "fefo-3")) as OrderCreationResult.Created
        val ord4 = repo.createOrder(defaultOrderRequest(idempotencyKey = "fefo-4")) as OrderCreationResult.Created
        assertEquals(lotLater.id, db.partnerCreditTransactionDao().getUseByOrderSync(bizId, ord3.order.id)!!.creditLotId)
        assertEquals(lotLater.id, db.partnerCreditTransactionDao().getUseByOrderSync(bizId, ord4.order.id)!!.creditLotId)
        assertEquals(0L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotLater.id)!!.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.DEPLETED.name, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotLater.id)!!.status)
        assertEquals(2L, db.partnerCreditUsageAllocationDao().sumAllocatedCreditsForLotSync(bizId, lotLater.id))

        // Order 5 when all lots exhausted/expired -> InsufficientCredit, zero mutations
        val noCredit = repo.createOrder(defaultOrderRequest(idempotencyKey = "fefo-5"))
        assertTrue(noCredit is OrderCreationResult.InsufficientCredit)
        assertEquals(5, db.orderDao().countByBusinessSync(bizId))
        assertEquals(4, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(4, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertEquals(5L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
        assertForeignKeysClean()
    }

    @Test
    fun `PARTNER_CREDIT rolls back G3, B10-B12, E13-E15, and A6 on failure at every ledger, pre-commit, debit, reconciliation, and audit stage`() = runBlocking {
        seedH2License(mode = "PARTNER_CREDIT")
        val profileId = seedActivePartnerAndCreditRule()
        val lot = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-rollback-1",
            creditsGranted = 3L,
            rowIdForInsert = "lot-rollback-1"
        )

        val failAt = AtomicReference<OrderWriteCheckpoint?>(null)
        val hookRepo = createRepo(
            creditBusinessValidator = contractedRuleValidator,
            failureHook = OrderWriteFailureInjectionHook { cp ->
                if (failAt.get() == cp) {
                    throw IllegalStateException("Injected failure at $cp")
                }
            }
        )

        val creditCheckpoints = listOf(
            OrderWriteCheckpoint.AFTER_G3_ALLOCATION,
            OrderWriteCheckpoint.AFTER_ORDER_INSERT,
            OrderWriteCheckpoint.AFTER_ITEMS_INSERT,
            OrderWriteCheckpoint.AFTER_ADJUSTMENTS_INSERT,
            OrderWriteCheckpoint.AFTER_E14_E15_RECORDED,
            OrderWriteCheckpoint.AFTER_PRE_COMMIT_CARDINALITY,
            OrderWriteCheckpoint.AFTER_E13_CREDIT_CONSUME,
            OrderWriteCheckpoint.BEFORE_RECONCILIATION,
            OrderWriteCheckpoint.AFTER_RECONCILIATION,
            OrderWriteCheckpoint.AFTER_AUDIT_INSERT
        )

        val initialAuditCount = db.auditLogDao().countByBusinessIdSync(bizId)

        for (cp in creditCheckpoints) {
            failAt.set(cp)
            val res = hookRepo.createOrder(defaultOrderRequest(idempotencyKey = "rb-$cp"))
            assertTrue("Expected TransactionFailure at $cp, got $res", res is OrderCreationResult.TransactionFailure)
            assertEquals("G3 rolled back at $cp", 0, db.documentNumberSequenceDao().countByBusinessSync(bizId))
            assertEquals("B10 rolled back at $cp", 0, db.orderDao().countByBusinessSync(bizId))
            assertEquals("E14 rolled back at $cp", 0, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
            assertEquals("E15 rolled back at $cp", 0, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
            assertEquals("A6 rolled back at $cp", initialAuditCount, db.auditLogDao().countByBusinessIdSync(bizId))
            val persistedLot = db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!
            assertEquals("E13 creditsRemaining unchanged at $cp", 3L, persistedLot.creditsRemaining)
            assertEquals("E13 status unchanged at $cp", PartnerCreditLotStatus.ACTIVE.name, persistedLot.status)
            assertForeignKeysClean()
        }

        // Also test session lease invalidation at AFTER_E13_CREDIT_CONSUME / AFTER_AUDIT_INSERT in PARTNER_CREDIT mode
        failAt.set(null)
        val leaseRepo = createRepo(
            creditBusinessValidator = contractedRuleValidator,
            failureHook = OrderWriteFailureInjectionHook { cp ->
                if (cp == OrderWriteCheckpoint.AFTER_E13_CREDIT_CONSUME) {
                    sessionStore.clear()
                }
            }
        )
        val authAborted = leaseRepo.createOrder(defaultOrderRequest(idempotencyKey = "rb-lease"))
        assertTrue(authAborted is OrderCreationResult.AuthorizationFailure)
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(bizId))
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertEquals(initialAuditCount, db.auditLogDao().countByBusinessIdSync(bizId))
        assertEquals(3L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!.creditsRemaining)

        // Restore session and test REAL E13 depletion failure mid-transaction right after pre-commit cardinality
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
        val midDepleteRepo = createRepo(
            creditBusinessValidator = contractedRuleValidator,
            failureHook = OrderWriteFailureInjectionHook { cp ->
                if (cp == OrderWriteCheckpoint.AFTER_PRE_COMMIT_CARDINALITY) {
                    // Simulate another concurrent actor depleting the lot between pre-commit check and E13 consume
                    assertEquals(
                        1,
                        E13TestSigningFixture.consumeOneCreditSql(
                            db.openHelper.writableDatabase,
                            bizId,
                            lot.id,
                            profileId,
                            baseUtcMillis
                        )
                    )
                    assertEquals(
                        1,
                        E13TestSigningFixture.consumeOneCreditSql(
                            db.openHelper.writableDatabase,
                            bizId,
                            lot.id,
                            profileId,
                            baseUtcMillis
                        )
                    )
                    assertEquals(
                        1,
                        E13TestSigningFixture.consumeOneCreditSql(
                            db.openHelper.writableDatabase,
                            bizId,
                            lot.id,
                            profileId,
                            baseUtcMillis
                        )
                    )
                }
            }
        )
        val midDepleteRes = midDepleteRepo.createOrder(defaultOrderRequest(idempotencyKey = "rb-mid-deplete"))
        assertTrue("Expected InsufficientCredit on mid-tx E13 depletion, got $midDepleteRes", midDepleteRes is OrderCreationResult.InsufficientCredit)
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(bizId))
        assertEquals(0, db.orderDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(0, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertEquals(initialAuditCount, db.auditLogDao().countByBusinessIdSync(bizId))
        // Note: SQL inside active tx ALSO rolled back when OrderTransactionAbortException threw!
        assertEquals(3L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!.creditsRemaining)
        assertForeignKeysClean()
    }

    @Test
    fun `PARTNER_CREDIT real post-debit reconciliation mismatch detects discrepancy and rolls back entire transaction`() = runBlocking {
        seedH2License(mode = "PARTNER_CREDIT")
        val profileId = seedActivePartnerAndCreditRule()
        val lot = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-recon-1",
            creditsGranted = 3L,
            rowIdForInsert = "lot-recon-1"
        )

        // Seed an extra committed E14/E15 allocation on a historical order WITHOUT decrementing E13 (so lot has creditsRemaining=3 but allocatedSum=1).
        // When a new order decrements 3 -> 2 (used=1) while allocatedSum=2, real reconciliation catches used(1) != allocatedSum(2).
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, 'RECEIVED', 'UNPAID', 10000, 0, 0, 10000, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                "hist-ord-recon",
                bizId,
                customerId,
                "ORD-HIST-001",
                "hist-idem-recon",
                "a".repeat(64),
                ownerId,
                baseUtcMillis - 1_000L,
                baseUtcMillis - 1_000L
            )
        )
        E14E15TestSqlFixture.insertCreditTransactionSql(
            db.openHelper.writableDatabase,
            PartnerCreditTransactionEntity(
                id = "hist-tx-recon",
                businessId = bizId,
                partnerProfileId = profileId,
                creditLotId = lot.id,
                transactionType = "USE",
                direction = "OUT",
                credits = 1L,
                sourceOrderId = "hist-ord-recon",
                referenceTransactionId = null,
                centralApprovalId = null,
                createdAt = baseUtcMillis - 1_000L
            )
        )
        E14E15TestSqlFixture.insertCreditUsageAllocationSql(
            db.openHelper.writableDatabase,
            PartnerCreditUsageAllocationEntity(
                id = "hist-alloc-recon",
                businessId = bizId,
                creditTransactionId = "hist-tx-recon",
                creditLotId = lot.id,
                orderId = "hist-ord-recon",
                creditsUsed = 1L,
                createdAt = baseUtcMillis - 1_000L
            )
        )

        val initialAuditCount = db.auditLogDao().countByBusinessIdSync(bizId)
        val repo = createRepo(creditBusinessValidator = contractedRuleValidator)
        val failed = repo.createOrder(defaultOrderRequest(idempotencyKey = "recon-fail-1")) as OrderCreationResult.TransactionFailure
        assertEquals(OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED, failed.reason)

        // Entire new order rolled back cleanly (only historical seeded rows remain)
        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(bizId))
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(1, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(1, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertEquals(initialAuditCount, db.auditLogDao().countByBusinessIdSync(bizId))
        val lotAfter = db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!
        assertEquals(3L, lotAfter.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.ACTIVE.name, lotAfter.status)
        assertForeignKeysClean()
    }

    @Test
    fun `PARTNER_CREDIT idempotent retry after last-credit DEPLETED replays without extra debit and conflict fails cleanly`() = runBlocking {
        seedH2License(mode = "PARTNER_CREDIT")
        val profileId = seedActivePartnerAndCreditRule()
        val lot = ingestSignedCreditLot(
            partnerProfileId = profileId,
            grantReferenceId = "grant-idem-pc",
            creditsGranted = 1L,
            rowIdForInsert = "lot-idem-pc"
        )
        val repo = createRepo(creditBusinessValidator = contractedRuleValidator)

        val created = repo.createOrder(defaultOrderRequest(idempotencyKey = "pc-idem-1")) as OrderCreationResult.Created
        assertEquals(0L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.DEPLETED.name, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!.status)

        // Replay exact same request AFTER lot became DEPLETED -> IdempotentReplay with zero extra rows/debits
        val replay = repo.createOrder(defaultOrderRequest(idempotencyKey = "pc-idem-1")) as OrderCreationResult.IdempotentReplay
        assertEquals(created.order.id, replay.order.id)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(1, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(1, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertEquals(2L, db.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)

        // Same key with DIFFERENT payload -> IdempotencyConflict with zero extra writes
        val conflict = repo.createOrder(defaultOrderRequest(idempotencyKey = "pc-idem-1", weightGrams = 3_000L))
        assertTrue(conflict is OrderCreationResult.IdempotencyConflict)
        assertEquals(created.order.id, (conflict as OrderCreationResult.IdempotencyConflict).existingOrderId)
        assertEquals(1, db.orderDao().countByBusinessSync(bizId))
        assertEquals(1, db.partnerCreditTransactionDao().countByBusinessSync(bizId))
        assertEquals(1, db.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
        assertForeignKeysClean()
    }

    @Test
    fun `PARTNER_CREDIT concurrent last-credit race across independent repository instances permits only one commit`() = runBlocking {
        val fileDb = PartnerTestSigningFixture.openMigratedV8ToV9FileDb(context, "b61_concurrent_last_credit.db")
        try {
            seedBaseTenantData(fileDb, bizId, prefix = "A")
            seedH2License(targetDb = fileDb, businessId = bizId, mode = "PARTNER_CREDIT")
            val profileId = seedActivePartnerAndCreditRule(targetDb = fileDb, targetBizId = bizId)
            val lot = ingestSignedCreditLot(
                targetDb = fileDb,
                targetBizId = bizId,
                partnerProfileId = profileId,
                grantReferenceId = "grant-concurrent-last-1",
                creditsGranted = 1L,
                rowIdForInsert = "lot-concurrent-last-1"
            )

            val initialAuditCount = fileDb.auditLogDao().countByBusinessIdSync(bizId)

            // Two independent OrderCreationRepositoryImpl instances -> each has its own writeMutex;
            // atomicity and serialization for the last 1 credit come from Room/SQLite transactions & E13 conditional UPDATE.
            val repo1 = createRepo(targetDb = fileDb, creditBusinessValidator = contractedRuleValidator)
            val repo2 = createRepo(targetDb = fileDb, creditBusinessValidator = contractedRuleValidator)

            val d1 = async(Dispatchers.Default) {
                repo1.createOrder(defaultOrderRequest(idempotencyKey = "race-1"))
            }
            val d2 = async(Dispatchers.Default) {
                repo2.createOrder(defaultOrderRequest(idempotencyKey = "race-2"))
            }

            val results = listOf(d1.await(), d2.await())
            val winners = results.filterIsInstance<OrderCreationResult.Created>()
            val losers = results.filter { it is OrderCreationResult.InsufficientCredit || it is OrderCreationResult.TransactionFailure }
            assertEquals("Expected exactly 1 winner and 1 loser (InsufficientCredit or TransactionFailure), got $results", 1, winners.size)
            assertEquals("Expected exactly 1 loser, got $results", 1, losers.size)

            val persistedLot = fileDb.partnerCreditLotDao().getByIdInBusinessSync(bizId, lot.id)!!
            assertEquals(0L, persistedLot.creditsRemaining)
            assertEquals(PartnerCreditLotStatus.DEPLETED.name, persistedLot.status)
            assertEquals(1, fileDb.orderDao().countByBusinessSync(bizId))
            assertEquals(1, fileDb.partnerCreditTransactionDao().countByBusinessSync(bizId))
            assertEquals(1, fileDb.partnerCreditUsageAllocationDao().countByBusinessSync(bizId))
            assertEquals(1L, fileDb.partnerCreditUsageAllocationDao().sumAllocatedCreditsForLotSync(bizId, lot.id))
            assertEquals(initialAuditCount + 1, fileDb.auditLogDao().countByBusinessIdSync(bizId))
            assertEquals(2L, fileDb.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)

            fileDb.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
                assertEquals(0, cursor.count)
            }
        } finally {
            fileDb.close()
            context.getDatabasePath("b61_concurrent_last_credit.db").delete()
        }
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

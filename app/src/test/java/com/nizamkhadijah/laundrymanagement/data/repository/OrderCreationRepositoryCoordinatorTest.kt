package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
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
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15PairedOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLot
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditTransaction
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditUsageAllocation
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditUseAndAllocationPair
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfile
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditUseAndAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.security.KeyPair
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OrderCreationRepositoryCoordinatorTest {

    private lateinit var context: Context
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private lateinit var h2KeyId: String
    private lateinit var h2KeyPair: KeyPair
    private lateinit var e13KeyId: String
    private lateinit var e13KeyPair: KeyPair

    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
    private val bizId = "biz-ord-coord"
    private val ownerId = "usr-ord-owner"
    private val ownerSessionId = "sess-ord-owner"
    private val deviceId = "dev-ord-1"
    private val customerId = "cust-ord-1"
    private val svcKgId = "svc-ord-kg"
    private val feeOrderId = "fee-ord-pack"

    private val contractedRuleValidator = object : PartnerCreditRuleBusinessValidator {
        override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
            PartnerRuleResult.Verified(rule)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        h2KeyId = "ord-coord-h2"
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyId = "ord-coord-e13"
        e13KeyPair = E13TestSigningFixture.generateKeyPair()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
    }

    @Test
    fun `M6_01B_11_constructors_require_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = OrderCreationRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly 2 non-synthetic constructors (internal primary + public secondary)",
            2,
            nonSyntheticConstructors.size
        )
        nonSyntheticConstructors.forEach { ctor ->
            assertTrue(
                "Constructor $ctor must require DatabaseOperationCoordinator",
                ctor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
            )
        }

        val syntheticBridges = OrderCreationRepositoryImpl::class.java.declaredConstructors
            .filter { it.isSynthetic }
        assertEquals(
            "Expected 2 synthetic \$default constructor bridges",
            2,
            syntheticBridges.size
        )

        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val allocator = DocumentNumberSequenceAllocator(db)
            val h2 = H2TestSigningFixture.createVerificationService(
                database = db,
                pinnedKeys = mapOf(h2KeyId to h2KeyPair),
                clockMillis = { baseUtcMillis }
            )
            val profileRepo = RoomPerfumePartnerProfileRepository(
                database = db,
                syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
                clock = PartnerClock { baseUtcMillis }
            )
            val ruleRepo = RoomPartnerProgramRuleRepository(
                database = db,
                jcsCanonicalizer = jcs,
                centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                creditBusinessValidator = contractedRuleValidator,
                clock = PartnerClock { baseUtcMillis }
            )
            val lotRepo = RoomPartnerCreditLotRepository(
                database = db,
                jcsCanonicalizer = jcs,
                grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
                clock = PartnerClock { baseUtcMillis }
            )
            val ledgerRepo = RoomPartnerCreditLedgerRepository(
                database = db,
                grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
            )

            syntheticBridges.forEach { bridge ->
                val params = bridge.parameterTypes
                val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
                assertTrue(
                    "Synthetic bridge must include DatabaseOperationCoordinator",
                    coordinatorIndex >= 0
                )
                val args = arrayOfNulls<Any>(params.size)
                args[0] = db
                args[1] = sessionStore
                args[2] = allocator
                args[3] = h2
                args[4] = profileRepo
                args[5] = ruleRepo
                args[6] = lotRepo
                args[7] = ledgerRepo
                // Omit databaseOperationCoordinator (bit at coordinatorIndex) plus trailing defaults
                var mask = 1 shl coordinatorIndex
                for (i in (coordinatorIndex + 1) until (params.size - 2)) {
                    mask = mask or (1 shl i)
                }
                args[params.size - 2] = mask
                try {
                    bridge.newInstance(*args)
                    fail("Expected NullPointerException when databaseOperationCoordinator is omitted from $bridge")
                } catch (e: InvocationTargetException) {
                    assertTrue(
                        "Expected NullPointerException for omitted coordinator, got ${e.targetException}",
                        e.targetException is NullPointerException
                    )
                }
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_11_appContainer_injects_singleton_coordinator_into_orderCreationRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-ord",
                userId = "owner-singleton-ord",
                role = UserRole.OWNER
            )
            try {
                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()

                assertThrowsMaintenanceInProgress {
                    container.orderCreationRepository.createOrder(
                        defaultRequest(
                            businessId = "biz-singleton-ord",
                            idempotencyKey = "singleton-maint-key"
                        )
                    )
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.deviceRepository.getPrimaryActiveDevice("biz-singleton-ord") }
                assertThrowsMaintenanceInProgress { container.onboardingProgressRepository.getProgress() }
                assertThrowsMaintenanceInProgress { container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-ord") }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-ord") }
                assertThrowsMaintenanceInProgress { container.businessSettingsRepository.getOperatingHours("biz-singleton-ord") }
                assertThrowsMaintenanceInProgress { container.securitySettingsRepository.getAutoLockSettings("biz-singleton-ord") }
                assertThrowsMaintenanceInProgress { container.userPermissionRepository.getPermissionsForUser("biz-singleton-ord", "owner-singleton-ord") }
                assertThrowsMaintenanceInProgress { container.userRepository.getPrimaryBusinessOwner() }
                assertThrowsMaintenanceInProgress { container.userSessionRepository.getSessionById("sess-singleton") }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(
                    DatabaseMaintenancePhase.IDLE,
                    container.databaseOperationCoordinator.maintenanceState.value.phase
                )
            } finally {
                container.processAuthSessionStore.clear()
            }
        }
    }

    @Test
    fun `M6_01B_11_unlimited_createOrder_runs_entire_tx_under_single_db_lease_without_nested_leases`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val beginExclusiveTransactionCount = AtomicInteger(0)
            val savepointCount = AtomicInteger(0)

            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    observedActiveCounts.add(sql to coordinator.activeOperationCount)
                    val upper = sql.trim().uppercase()
                    if (upper.startsWith("BEGIN EXCLUSIVE")) {
                        beginExclusiveTransactionCount.incrementAndGet()
                    }
                    if (upper.startsWith("SAVEPOINT")) {
                        savepointCount.incrementAndGet()
                    }
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "UNLIMITED")
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val checkpointTxStates = Collections.synchronizedList(mutableListOf<Pair<OrderWriteCheckpoint, Pair<Boolean, Int>>>())
                val repo = createOrderRepo(
                    targetDb = db,
                    sessionStore = sessionStore,
                    coordinator = coordinator,
                    failureHook = OrderWriteFailureInjectionHook { cp ->
                        checkpointTxStates.add(cp to (db.inTransaction() to coordinator.activeOperationCount))
                    }
                )

                captureSql.set(true)
                val result = repo.createOrder(defaultRequest(idempotencyKey = "unlimited-single-lease"))
                captureSql.set(false)

                assertTrue("Expected Created result, got $result", result is OrderCreationResult.Created)
                assertTrue("Expected SQL statements during createOrder", observedActiveCounts.isNotEmpty())
                assertTrue(
                    "All SQL must run with activeOperationCount == 1 (never nested or 0), got $observedActiveCounts",
                    observedActiveCounts.all { it.second == 1 }
                )
                assertEquals(
                    "Expected exactly 1 BEGIN EXCLUSIVE TRANSACTION for createOrder",
                    1,
                    beginExclusiveTransactionCount.get()
                )
                assertEquals(
                    "Expected zero nested SAVEPOINT transactions",
                    0,
                    savepointCount.get()
                )
                assertTrue("Expected checkpoints during createOrder", checkpointTxStates.isNotEmpty())
                assertTrue(
                    "All write checkpoints must run inside active Room tx and single DB lease, got $checkpointTxStates",
                    checkpointTxStates.all { (_, state) -> state.first && state.second == 1 }
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(1, countRows(db, "orders"))
                assertEquals(1, countRows(db, "order_items"))
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_partner_credit_createOrder_executes_e11_to_e15_inside_single_caller_tx_and_single_db_lease`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val beginExclusiveTransactionCount = AtomicInteger(0)
            val savepointCount = AtomicInteger(0)

            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    observedActiveCounts.add(sql to coordinator.activeOperationCount)
                    val upper = sql.trim().uppercase()
                    if (upper.startsWith("BEGIN EXCLUSIVE")) {
                        beginExclusiveTransactionCount.incrementAndGet()
                    }
                    if (upper.startsWith("SAVEPOINT")) {
                        savepointCount.incrementAndGet()
                    }
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 2L)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val partnerCallLog = Collections.synchronizedList(mutableListOf<String>())
                val realProfileRepo = RoomPerfumePartnerProfileRepository(
                    database = db,
                    syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
                    clock = PartnerClock { baseUtcMillis }
                )
                val spyProfileRepo = object : PerfumePartnerProfileRepository by realProfileRepo {
                    override fun getActiveProfile(businessId: String): PartnerProfileResult<PerfumePartnerProfile?> {
                        assertTrue("E11 getActiveProfile must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E11.getActiveProfile")
                        return realProfileRepo.getActiveProfile(businessId)
                    }

                    override fun getActiveProfile(
                        businessId: String,
                        operationAccess: com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
                    ): PartnerProfileResult<PerfumePartnerProfile?> {
                        assertTrue("E11 getActiveProfile must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E11.getActiveProfile")
                        return realProfileRepo.getActiveProfile(businessId, operationAccess)
                    }
                }

                val realRuleRepo = RoomPartnerProgramRuleRepository(
                    database = db,
                    jcsCanonicalizer = jcs,
                    centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                    creditBusinessValidator = contractedRuleValidator,
                    clock = PartnerClock { baseUtcMillis }
                )
                val spyRuleRepo = object : PartnerProgramRuleRepository by realRuleRepo {
                    override fun selectOperationalCreditRule(
                        businessId: String,
                        atUtcMillis: Long
                    ): PartnerRuleResult<PartnerProgramRule> {
                        assertTrue("E12 selectOperationalCreditRule must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E12.selectOperationalCreditRule")
                        return realRuleRepo.selectOperationalCreditRule(businessId, atUtcMillis)
                    }

                    override fun selectOperationalCreditRule(
                        businessId: String,
                        atUtcMillis: Long,
                        operationAccess: com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
                    ): PartnerRuleResult<PartnerProgramRule> {
                        assertTrue("E12 selectOperationalCreditRule must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E12.selectOperationalCreditRule")
                        return realRuleRepo.selectOperationalCreditRule(businessId, atUtcMillis, operationAccess)
                    }
                }

                val realLotRepo = RoomPartnerCreditLotRepository(
                    database = db,
                    jcsCanonicalizer = jcs,
                    grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
                    clock = PartnerClock { baseUtcMillis }
                )
                val spyLotRepo = object : PartnerCreditLotRepository by realLotRepo {
                    override fun selectNextEligibleFefoLot(
                        businessId: String,
                        partnerProfileId: String,
                        atUtcMillis: Long
                    ): E13CreditLotResult<PartnerCreditLot> {
                        assertTrue("E13 selectNextEligibleFefoLot must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E13.selectNextEligibleFefoLot")
                        return realLotRepo.selectNextEligibleFefoLot(businessId, partnerProfileId, atUtcMillis)
                    }

                    override fun selectNextEligibleFefoLot(
                        businessId: String,
                        partnerProfileId: String,
                        atUtcMillis: Long,
                        operationAccess: com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
                    ): E13CreditLotResult<PartnerCreditLot> {
                        assertTrue("E13 selectNextEligibleFefoLot must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E13.selectNextEligibleFefoLot")
                        return realLotRepo.selectNextEligibleFefoLot(businessId, partnerProfileId, atUtcMillis, operationAccess)
                    }

                    override fun consumeOneCreditInActiveTx(
                        businessId: String,
                        partnerProfileId: String,
                        lotId: String,
                        atUtcMillis: Long
                    ): E13CreditLotResult<PartnerCreditLot> {
                        assertTrue("E13 consumeOneCreditInActiveTx must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E13.consumeOneCreditInActiveTx")
                        return realLotRepo.consumeOneCreditInActiveTx(businessId, partnerProfileId, lotId, atUtcMillis)
                    }

                    override fun getLotById(businessId: String, lotId: String): E13CreditLotResult<PartnerCreditLot?> {
                        assertTrue("E13 getLotById must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E13.getLotById")
                        return realLotRepo.getLotById(businessId, lotId)
                    }
                }

                val realLedgerRepo = RoomPartnerCreditLedgerRepository(
                    database = db,
                    grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
                )
                val spyLedgerRepo = object : PartnerCreditLedgerRepository by realLedgerRepo {
                    override fun recordUseAndAllocationInActiveTx(
                        request: RecordPartnerCreditUseAndAllocationRequest
                    ): E14E15LedgerResult<E14E15PairedOutcome> {
                        assertTrue("E14/E15 recordUseAndAllocationInActiveTx must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E14_E15.recordUseAndAllocationInActiveTx")
                        return realLedgerRepo.recordUseAndAllocationInActiveTx(request)
                    }

                    override fun verifyPreCommitCardinalityInActiveTx(
                        businessId: String,
                        orderId: String,
                        expectedTransactionId: String?,
                        expectedCreditLotId: String?,
                        expectedPartnerProfileId: String?
                    ): E14E15LedgerResult<PartnerCreditUseAndAllocationPair> {
                        assertTrue("E14/E15 verifyPreCommitCardinalityInActiveTx must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E14_E15.verifyPreCommitCardinalityInActiveTx")
                        return realLedgerRepo.verifyPreCommitCardinalityInActiveTx(
                            businessId, orderId, expectedTransactionId, expectedCreditLotId, expectedPartnerProfileId
                        )
                    }

                    override fun sumAllocatedCreditsForLot(businessId: String, creditLotId: String): E14E15LedgerResult<Long> {
                        assertTrue("E15 sumAllocatedCreditsForLot must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E15.sumAllocatedCreditsForLot")
                        return realLedgerRepo.sumAllocatedCreditsForLot(businessId, creditLotId)
                    }

                    override fun getUseTransactionByOrder(businessId: String, orderId: String): E14E15LedgerResult<PartnerCreditTransaction?> {
                        assertTrue("E14 getUseTransactionByOrder must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E14.getUseTransactionByOrder")
                        return realLedgerRepo.getUseTransactionByOrder(businessId, orderId)
                    }

                    override fun getAllocationByOrder(businessId: String, orderId: String): E14E15LedgerResult<PartnerCreditUsageAllocation?> {
                        assertTrue("E15 getAllocationByOrder must run inside caller tx", db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        partnerCallLog.add("E15.getAllocationByOrder")
                        return realLedgerRepo.getAllocationByOrder(businessId, orderId)
                    }
                }

                val checkpoints = Collections.synchronizedList(mutableListOf<OrderWriteCheckpoint>())
                val repo = OrderCreationRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    h2LicenseVerificationService = H2TestSigningFixture.createVerificationService(
                        database = db,
                        pinnedKeys = mapOf(h2KeyId to h2KeyPair),
                        databaseOperationCoordinator = coordinator,
                        clockMillis = { baseUtcMillis }
                    ),
                    perfumePartnerProfileRepository = spyProfileRepo,
                    partnerProgramRuleRepository = spyRuleRepo,
                    partnerCreditLotRepository = spyLotRepo,
                    partnerCreditLedgerRepository = spyLedgerRepo,
                    databaseOperationCoordinator = coordinator,
                    calculator = createCalculator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { baseUtcMillis },
                    failureInjectionHook = OrderWriteFailureInjectionHook { cp ->
                        assertTrue(db.inTransaction())
                        assertEquals(1, coordinator.activeOperationCount)
                        checkpoints.add(cp)
                    }
                )

                captureSql.set(true)
                val res = repo.createOrder(defaultRequest(idempotencyKey = "partner-single-lease-1"))
                captureSql.set(false)

                assertTrue("Expected Created result, got $res", res is OrderCreationResult.Created)
                assertTrue(
                    "All SQL must execute under single DB lease (activeOperationCount == 1), got $observedActiveCounts",
                    observedActiveCounts.isNotEmpty() && observedActiveCounts.all { it.second == 1 }
                )
                assertEquals(
                    "Expected exactly 1 BEGIN EXCLUSIVE TRANSACTION for partner-credit createOrder",
                    1,
                    beginExclusiveTransactionCount.get()
                )
                assertEquals(
                    "Expected zero nested SAVEPOINT transactions",
                    0,
                    savepointCount.get()
                )
                assertEquals(
                    listOf(
                        "E11.getActiveProfile",
                        "E12.selectOperationalCreditRule",
                        "E13.selectNextEligibleFefoLot",
                        "E14_E15.recordUseAndAllocationInActiveTx",
                        "E14_E15.verifyPreCommitCardinalityInActiveTx",
                        "E13.consumeOneCreditInActiveTx",
                        "E13.getLotById",
                        "E15.sumAllocatedCreditsForLot",
                        "E14.getUseTransactionByOrder",
                        "E15.getAllocationByOrder"
                    ),
                    partnerCallLog
                )
                assertEquals(OrderWriteCheckpoint.entries.toList(), checkpoints)
                assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
                assertEquals(1, countRows(db, "partner_credit_transactions"))
                assertEquals(1, countRows(db, "partner_credit_usage_allocations"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_maintenance_active_propagates_DatabaseMaintenanceInProgressException_with_zero_sql_and_resumes`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = createInMemoryDb { _ ->
                if (trackSql.get()) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 2L)
                val initialAuditCount = countRows(db, "audit_logs")
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val repo = createOrderRepo(targetDb = db, sessionStore = sessionStore, coordinator = coordinator)

                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

                trackSql.set(true)
                // Pre-lease pure input and tenant checks return domain rejections with 0 SQL
                assertTrue(
                    repo.createOrder(defaultRequest(idempotencyKey = "invalid-wt", weightGrams = -5L))
                        is OrderCreationResult.ValidationFailure
                )
                assertTrue(
                    repo.createOrder(defaultRequest(businessId = "other-biz", idempotencyKey = "tenant-fail"))
                        is OrderCreationResult.AuthorizationFailure
                )

                // Valid createOrder MUST propagate DatabaseMaintenanceInProgressException (never mapped to TransactionFailure)
                assertThrowsMaintenanceInProgress {
                    repo.createOrder(defaultRequest(idempotencyKey = "maint-active-reject"))
                }
                trackSql.set(false)

                assertEquals("Zero SQL queries must execute during active maintenance", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertAllOrderSideTablesEmpty(
                    targetDb = db,
                    lotId = lotId,
                    expectedCreditsRemaining = 2L,
                    expectedAuditCount = initialAuditCount
                )

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                val afterMaint = repo.createOrder(defaultRequest(idempotencyKey = "maint-active-reject"))
                assertTrue("Expected Created after maintenance ends, got $afterMaint", afterMaint is OrderCreationResult.Created)
                assertEquals("ORD-202503-000001", (afterMaint as OrderCreationResult.Created).order.orderNumber)
                assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_draining_waits_for_active_order_and_rejects_incoming_before_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val incomingSqlCount = AtomicInteger(0)
            val trackIncomingSql = AtomicBoolean(false)
            val db = createInMemoryDb { sql ->
                if (trackIncomingSql.get() && sql.uppercase().let { it.contains("ORDERS") || it.contains("BUSINESSES") }) {
                    incomingSqlCount.incrementAndGet()
                }
            }
            val pausedInsideTx = CountDownLatch(1)
            val allowFinishTx = CountDownLatch(1)
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 2L)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val pauseFirstOrder = AtomicBoolean(true)

                val repo = createOrderRepo(
                    targetDb = db,
                    sessionStore = sessionStore,
                    coordinator = coordinator,
                    failureHook = OrderWriteFailureInjectionHook { cp ->
                        if (cp == OrderWriteCheckpoint.AFTER_ORDER_INSERT && pauseFirstOrder.compareAndSet(true, false)) {
                            pausedInsideTx.countDown()
                            check(allowFinishTx.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside active order tx"
                            }
                        }
                    }
                )

                val activeOrderJob = async(Dispatchers.IO) {
                    repo.createOrder(defaultRequest(idempotencyKey = "draining-active-1"))
                }
                assertTrue(pausedInsideTx.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(maintEntered.isCompleted)

                // Lock-order proof: activeOrderJob is currently holding writeMutex AND DB lease #1.
                // Incoming createOrder during DRAINING must hit coordinator.withDatabaseOperation BEFORE
                // writeMutex.withLock, so it fails immediately instead of deadlocking on writeMutex.
                trackIncomingSql.set(true)
                withTimeout(1_000L) {
                    assertThrowsMaintenanceInProgress {
                        repo.createOrder(defaultRequest(idempotencyKey = "draining-rejected-2"))
                    }
                }
                trackIncomingSql.set(false)
                assertEquals(0, incomingSqlCount.get())
                // Only activeOrderJob's session lease remains held
                assertEquals(1, sessionStore.activeMutationLeaseCount())
                assertFalse(maintEntered.isCompleted)

                allowFinishTx.countDown()
                val activeResult = activeOrderJob.await()
                assertTrue("Expected Created from activeOrderJob, got $activeResult", activeResult is OrderCreationResult.Created)

                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
            } finally {
                allowFinishTx.countDown()
                trackIncomingSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_cancellation_pre_io_queued_on_writeMutex_and_mid_tx_rolls_back_and_releases_all_locks`() = runBlocking {
        withTimeout(15_000L) {
            // 1. Cancellation before ioDispatcher dispatch releases session lease and never acquires DB lease
            val dispatchEntered = CompletableDeferred<Unit>()
            val pendingDispatch = AtomicReference<Runnable?>(null)
            val pausedDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingDispatch.set(block)
                    dispatchEntered.complete(Unit)
                }
            }
            val preIoDb = createInMemoryDb()
            try {
                val preIoSession = ProcessAuthSessionStore()
                preIoSession.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val preIoCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val preIoRepo = createOrderRepo(
                    targetDb = preIoDb,
                    sessionStore = preIoSession,
                    coordinator = preIoCoordinator,
                    dispatcher = pausedDispatcher
                )
                val preIoJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    preIoRepo.createOrder(defaultRequest(idempotencyKey = "cancel-pre-io"))
                }
                dispatchEntered.await()
                assertEquals(1, preIoSession.activeMutationLeaseCount())
                assertEquals(0, preIoCoordinator.activeOperationCount)

                preIoJob.cancel()
                pendingDispatch.get()?.run()
                preIoJob.join()
                assertTrue(preIoJob.isCancelled)
                assertEquals(0, preIoSession.activeMutationLeaseCount())
                assertEquals(0, preIoCoordinator.activeOperationCount)
            } finally {
                preIoDb.close()
            }

            // 2. Real coroutine cancellation while holding DB lease #2 waiting on writeMutex,
            //    PLUS mid-tx CancellationException inside op1 AFTER_E13_CREDIT_CONSUME
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            val txEntered = CountDownLatch(1)
            val releaseTx = CountDownLatch(1)
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 2L)
                val initialAudit = countRows(db, "audit_logs")
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val pauseMidTx = AtomicBoolean(true)
                val op1JobRef = AtomicReference<Job?>(null)
                val repo = createOrderRepo(
                    targetDb = db,
                    sessionStore = sessionStore,
                    coordinator = coordinator,
                    failureHook = OrderWriteFailureInjectionHook { cp ->
                        if (cp == OrderWriteCheckpoint.AFTER_E13_CREDIT_CONSUME && pauseMidTx.compareAndSet(true, false)) {
                            // Confirm uncommitted writes exist inside active tx before cancellation
                            assertEquals(1, countRows(db, "orders"))
                            assertEquals(1, countRows(db, "partner_credit_transactions"))
                            assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
                            txEntered.countDown()
                            check(releaseTx.await(5, TimeUnit.SECONDS))
                            op1JobRef.get()?.ensureActive()
                        }
                    }
                )

                val op1Job = launch(Dispatchers.IO) {
                    repo.createOrder(defaultRequest(idempotencyKey = "cancel-mid-tx"))
                }
                op1JobRef.set(op1Job)
                assertTrue(txEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                // Launch op2 while op1 holds writeMutex; op2 acquires DB lease #2 and suspends waiting on writeMutex.
                val op2Job = launch(Dispatchers.IO) {
                    repo.createOrder(defaultRequest(idempotencyKey = "cancel-queued-mutex"))
                }
                // Wait until op2 has acquired DB lease #2 (activeOperationCount == 2) without Thread.sleep
                waitUntil { coordinator.activeOperationCount == 2 }
                assertEquals(2, sessionStore.activeMutationLeaseCount())

                // Cancel op2 while queued on writeMutex -> pure Kotlin cancellation releases DB lease #2 & session lease #2
                op2Job.cancel(CancellationException("cancelled-while-queued-on-mutex"))
                op2Job.join()
                assertTrue(op2Job.isCancelled)
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                // Start draining maintenance, then cancel op1 mid-tx
                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

                op1Job.cancel(CancellationException("cancelled-mid-tx"))
                releaseTx.countDown()
                op1Job.join()
                assertTrue(op1Job.isCancelled)

                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertAllOrderSideTablesEmpty(
                    targetDb = db,
                    lotId = lotId,
                    expectedCreditsRemaining = 2L,
                    expectedAuditCount = initialAudit
                )

                // Subsequent clean createOrder succeeds -> proves writeMutex & leases are clean
                val recovered = repo.createOrder(defaultRequest(idempotencyKey = "cancel-mid-tx"))
                assertTrue("Expected Created after cancellation recovery, got $recovered", recovered is OrderCreationResult.Created)
                assertEquals("ORD-202503-000001", (recovered as OrderCreationResult.Created).order.orderNumber)
                assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                releaseTx.countDown()
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_failure_injection_across_all_10_checkpoints_rolls_back_all_tables_and_releases_leases`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 2L)
                val initialAudit = countRows(db, "audit_logs")
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                for (targetCheckpoint in OrderWriteCheckpoint.entries) {
                    val repo = createOrderRepo(
                        targetDb = db,
                        sessionStore = sessionStore,
                        coordinator = coordinator,
                        failureHook = OrderWriteFailureInjectionHook { cp ->
                            if (cp == targetCheckpoint) {
                                throw IllegalStateException("Injected runtime failure at $targetCheckpoint")
                            }
                        }
                    )

                    val res = repo.createOrder(defaultRequest(idempotencyKey = "fail-${targetCheckpoint.name}"))
                    assertTrue(
                        "Expected TransactionFailure at $targetCheckpoint, got $res",
                        res is OrderCreationResult.TransactionFailure &&
                            res.reason == OrderTransactionFailureReason.PERSISTENCE_FAILED
                    )
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                    assertAllOrderSideTablesEmpty(
                        targetDb = db,
                        lotId = lotId,
                        expectedCreditsRemaining = 2L,
                        expectedAuditCount = initialAudit
                    )
                }

                // Clean createOrder after all 10 rollbacks succeeds on #1
                val cleanRepo = createOrderRepo(targetDb = db, sessionStore = sessionStore, coordinator = coordinator)
                val cleanRes = cleanRepo.createOrder(defaultRequest(idempotencyKey = "clean-after-10-rollbacks"))
                assertTrue("Expected Created after rollbacks, got $cleanRes", cleanRes is OrderCreationResult.Created)
                assertEquals("ORD-202503-000001", (cleanRes as OrderCreationResult.Created).order.orderNumber)
                assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_idempotent_replay_and_conflict_run_under_single_db_lease_preserving_dec136`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    observedCounts.add(sql to coordinator.activeOperationCount)
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 1L)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val repo = createOrderRepo(targetDb = db, sessionStore = sessionStore, coordinator = coordinator)
                val firstRequest = defaultRequest(idempotencyKey = "dec136-idemp-key", weightGrams = 2_000L)

                val firstCreated = repo.createOrder(firstRequest) as OrderCreationResult.Created
                // Credit is now 0 (DEPLETED), which proves DEC-136 lookup runs before credit availability
                assertEquals(0L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)

                // 1. Replay under single DB lease
                observedCounts.clear()
                captureSql.set(true)
                val replay = repo.createOrder(firstRequest)
                captureSql.set(false)
                assertTrue("Expected IdempotentReplay, got $replay", replay is OrderCreationResult.IdempotentReplay)
                assertEquals(firstCreated.order, (replay as OrderCreationResult.IdempotentReplay).order)
                assertTrue(
                    "Replay SQL must execute under single DB lease, got $observedCounts",
                    observedCounts.isNotEmpty() && observedCounts.all { it.second == 1 }
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 2. Conflict under single DB lease
                observedCounts.clear()
                captureSql.set(true)
                val conflict = repo.createOrder(
                    defaultRequest(idempotencyKey = "dec136-idemp-key", weightGrams = 3_000L)
                )
                captureSql.set(false)
                assertTrue("Expected IdempotencyConflict, got $conflict", conflict is OrderCreationResult.IdempotencyConflict)
                assertEquals(firstCreated.order.id, (conflict as OrderCreationResult.IdempotencyConflict).existingOrderId)
                assertTrue(
                    "Conflict SQL must execute under single DB lease, got $observedCounts",
                    observedCounts.isNotEmpty() && observedCounts.all { it.second == 1 }
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(1, countRows(db, "orders"))
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_11_session_invalidation_pre_tx_and_mid_tx_returns_authorization_failure_and_rolls_back`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Session cleared after lease acquisition before writeMutex executes
            val dispatchEntered = CompletableDeferred<Unit>()
            val pendingDispatch = AtomicReference<Runnable?>(null)
            val pausedDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingDispatch.set(block)
                    dispatchEntered.complete(Unit)
                }
            }
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db, mode = "PARTNER_CREDIT")
                val lotId = seedPartnerCredit(db, creditsGranted = 2L)
                val initialAudit = countRows(db, "audit_logs")
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val preTxRepo = createOrderRepo(
                    targetDb = db,
                    sessionStore = sessionStore,
                    coordinator = coordinator,
                    dispatcher = pausedDispatcher
                )
                val preTxResult = async(start = CoroutineStart.UNDISPATCHED) {
                    preTxRepo.createOrder(defaultRequest(idempotencyKey = "session-cleared-pre-tx"))
                }
                dispatchEntered.await()
                sessionStore.clear()
                pendingDispatch.get()?.run()

                val authCleared = preTxResult.await()
                assertTrue(
                    "Expected UNAUTHENTICATED_SESSION, got $authCleared",
                    authCleared is OrderCreationResult.AuthorizationFailure &&
                        authCleared.reason == OrderAuthFailureReason.UNAUTHENTICATED_SESSION
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertAllOrderSideTablesEmpty(
                    targetDb = db,
                    lotId = lotId,
                    expectedCreditsRemaining = 2L,
                    expectedAuditCount = initialAudit
                )

                // 2. Concurrent session replacement mid-transaction aborts and rolls back uncommitted writes
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val replacedOnce = AtomicBoolean(true)
                val midTxRepo = createOrderRepo(
                    targetDb = db,
                    sessionStore = sessionStore,
                    coordinator = coordinator,
                    failureHook = OrderWriteFailureInjectionHook { cp ->
                        if (cp == OrderWriteCheckpoint.AFTER_E13_CREDIT_CONSUME && replacedOnce.compareAndSet(true, false)) {
                            sessionStore.markAuthenticated(
                                businessId = bizId,
                                userId = ownerId,
                                role = UserRole.OWNER,
                                userSessionId = ownerSessionId,
                                deviceId = deviceId
                            )
                        }
                    }
                )

                val authReplaced = midTxRepo.createOrder(defaultRequest(idempotencyKey = "session-replaced-mid-tx"))
                assertTrue(
                    "Expected INVALID_SESSION abort, got $authReplaced",
                    authReplaced is OrderCreationResult.AuthorizationFailure &&
                        authReplaced.reason == OrderAuthFailureReason.INVALID_SESSION
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertAllOrderSideTablesEmpty(
                    targetDb = db,
                    lotId = lotId,
                    expectedCreditsRemaining = 2L,
                    expectedAuditCount = initialAudit
                )

                // Valid replacement session succeeds cleanly afterward
                val clean = createOrderRepo(targetDb = db, sessionStore = sessionStore, coordinator = coordinator)
                    .createOrder(defaultRequest(idempotencyKey = "session-valid-after-rollback"))
                assertTrue("Expected Created after session rollback, got $clean", clean is OrderCreationResult.Created)
                assertEquals(1L, db.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!.creditsRemaining)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    private fun allowFinishTxReleaseSafety(flag: AtomicBoolean) {
        flag.set(false)
    }

    private suspend fun waitUntil(condition: () -> Boolean) {
        while (!condition()) {
            kotlinx.coroutines.yield()
        }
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

    private fun seedTenantData(targetDb: AppDatabase) {
        val pin = pinHasher.hashPin("123456")
        runBlocking {
            targetDb.businessDao().insert(
                BusinessEntity(
                    id = bizId,
                    businessName = "Laundry Coordinator Test",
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
                    deviceName = "POS Coord",
                    deviceType = "TABLET",
                    appInstallationId = "inst-ord-coord",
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
                    customerNumber = "PEL-ORD-001",
                    name = "Pelanggan Coord",
                    normalizedName = "pelanggan coord",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "cat-ord-1",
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
                    categoryId = "cat-ord-1",
                    serviceCode = "KG_ORD",
                    name = "Cuci Kiloan",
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
                    feeCode = "PACK_ORD",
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

    private fun seedH2License(targetDb: AppDatabase, mode: String) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = targetDb,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { baseUtcMillis }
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

    private fun seedPartnerCredit(targetDb: AppDatabase, creditsGranted: Long): String {
        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = targetDb,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { baseUtcMillis }
        )
        val profileId = "partner-prof-$bizId"
        assertTrue(
            profileRepo.createPendingProfile(
                CreatePendingPartnerProfileRequest(
                    businessId = bizId,
                    partnerCode = "MITRA-ORD",
                    rowIdForInsert = profileId
                )
            ) is PartnerProfileResult.Verified<*>
        )
        val claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
            businessId = bizId,
            partnerCode = "MITRA-ORD",
            profileId = profileId,
            issuedAt = baseUtcMillis
        )
        assertTrue(
            profileRepo.activateProfileFromServerSync(
                AuthenticatedPartnerActivationRequest(
                    businessId = bizId,
                    partnerCode = "MITRA-ORD",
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
            clock = PartnerClock { baseUtcMillis }
        )
        assertTrue(
            ruleRepo.syncCentralRule(
                PartnerTestSigningFixture.buildTestE12Envelope(
                    businessId = bizId,
                    centralRuleId = "rule-ord",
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
            clock = PartnerClock { baseUtcMillis }
        )
        val grantClaims = E13TestSigningFixture.buildE13GrantClaimsJson(
            grantReferenceId = "grant-ord-$creditsGranted",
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
                rowIdForInsert = "lot-ord-1",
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
        targetDb: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        coordinator: DatabaseOperationCoordinator,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        failureHook: OrderWriteFailureInjectionHook = OrderWriteFailureInjectionHook {}
    ): OrderCreationRepositoryImpl = OrderCreationRepositoryImpl(
        database = targetDb,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(targetDb),
        h2LicenseVerificationService = H2TestSigningFixture.createVerificationService(
            database = targetDb,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            databaseOperationCoordinator = coordinator,
            clockMillis = { baseUtcMillis }
        ),
        perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
            database = targetDb,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
            clock = PartnerClock { baseUtcMillis }
        ),
        partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            creditBusinessValidator = contractedRuleValidator,
            clock = PartnerClock { baseUtcMillis }
        ),
        partnerCreditLotRepository = RoomPartnerCreditLotRepository(
            database = targetDb,
            jcsCanonicalizer = jcs,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
            clock = PartnerClock { baseUtcMillis }
        ),
        partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
            database = targetDb,
            grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
        ),
        databaseOperationCoordinator = coordinator,
        calculator = createCalculator(),
        ioDispatcher = dispatcher,
        utcTimeProvider = { baseUtcMillis },
        failureInjectionHook = failureHook
    )

    private fun defaultRequest(
        idempotencyKey: String,
        businessId: String = bizId,
        weightGrams: Long = 2_000L
    ) = OrderCreateRequest(
        businessId = businessId,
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
        notes = "Catatan Coordinator"
    )

    private fun countRows(targetDb: AppDatabase, table: String): Int {
        val cursor = targetDb.openHelper.writableDatabase.query(
            "SELECT COUNT(*) FROM $table WHERE business_id = ?",
            arrayOf<Any>(bizId)
        )
        return cursor.use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    private fun assertAllOrderSideTablesEmpty(
        targetDb: AppDatabase,
        lotId: String,
        expectedCreditsRemaining: Long,
        expectedAuditCount: Int
    ) {
        assertEquals("G3 sequences must be empty", 0, countRows(targetDb, "document_number_sequences"))
        assertEquals("B10 orders must be empty", 0, countRows(targetDb, "orders"))
        assertEquals("B11 order_items must be empty", 0, countRows(targetDb, "order_items"))
        assertEquals("B12 order_adjustments must be empty", 0, countRows(targetDb, "order_adjustments"))
        assertEquals("M4 stages must be empty", 0, countRows(targetDb, "order_item_production_stages"))
        assertEquals("E14 transactions must be empty", 0, countRows(targetDb, "partner_credit_transactions"))
        assertEquals("E15 allocations must be empty", 0, countRows(targetDb, "partner_credit_usage_allocations"))
        assertEquals("A6 audit_logs must stay unchanged", expectedAuditCount, countRows(targetDb, "audit_logs"))
        val lot = targetDb.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotId)!!
        assertEquals(expectedCreditsRemaining, lot.creditsRemaining)
        assertEquals(PartnerCreditLotStatus.ACTIVE.name, lot.status)
        targetDb.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            assertEquals(0, cursor.count)
        }
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}

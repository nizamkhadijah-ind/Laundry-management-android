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
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
class ServiceCatalogRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
    }

    @Test
    fun `M6_01B_20_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = ServiceCatalogRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on ServiceCatalogRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )
        assertFalse(
            "No constructor overload may omit DatabaseOperationCoordinator",
            nonSyntheticConstructors.any { !it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridge = ServiceCatalogRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = createInMemoryDb()
        try {
            val params = syntheticBridge!!.parameterTypes
            val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
            assertTrue("Synthetic bridge must include DatabaseOperationCoordinator", coordinatorIndex >= 0)
            val args = arrayOfNulls<Any>(params.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
            var mask = 0
            for (i in (coordinatorIndex + 1) until (params.size - 2)) {
                mask = mask or (1 shl i)
            }
            args[params.size - 2] = mask
            try {
                syntheticBridge.newInstance(*args)
                fail("Expected NullPointerException when databaseOperationCoordinator is omitted")
            } catch (e: InvocationTargetException) {
                assertTrue(
                    "Expected NullPointerException for omitted coordinator, got ${e.targetException}",
                    e.targetException is NullPointerException
                )
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_20_appContainer_injects_singleton_coordinator_into_serviceCatalogRepository`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-cat",
                userId = "owner-singleton-cat",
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

                val repo = container.serviceCatalogRepository
                assertThrowsMaintenanceInProgress { repo.getCatalogSnapshot() }
                assertThrowsMaintenanceInProgress {
                    repo.createService(
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = "CKG",
                        name = "Cuci Kering",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 7000L,
                        estimatedDurationMinutes = 1440,
                        description = null
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateService(
                        serviceId = "svc-1",
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = "CKG",
                        name = "Cuci Kering",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 8000L,
                        estimatedDurationMinutes = 1440,
                        description = null
                    )
                }
                assertThrowsMaintenanceInProgress { repo.setServiceStatus("svc-1", CatalogStatus.INACTIVE) }
                assertThrowsMaintenanceInProgress { repo.deleteUnusedService("svc-1") }
                assertThrowsMaintenanceInProgress {
                    repo.createVariant(
                        serviceId = "svc-1",
                        variantCode = "EXP",
                        name = "Express",
                        pricingMode = VariantPricingMode.FIXED_PRICE,
                        fixedPrice = 12000L,
                        adjustmentType = null,
                        adjustmentValue = null,
                        minimumWeightGrams = 1000L,
                        minimumFee = null,
                        weightRoundingMode = WeightRoundingMode.UP,
                        weightRoundingIncrementGrams = 500L,
                        estimatedDurationMinutes = 360,
                        cutoffTime = "14:00"
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.createAdditionalFee(
                        serviceId = null,
                        feeCode = "ANTAR",
                        name = "Antar Jemput",
                        applicabilityScope = FeeApplicabilityScope.ORDER,
                        calculationType = FeeCalculationType.FIXED,
                        amount = 5000L,
                        percentageBasisPoints = null,
                        isOptional = true,
                        applicationMode = FeeApplicationMode.MANUAL,
                        description = null
                    )
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.customerRepository.listCustomers() }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-cat") }
                assertThrowsMaintenanceInProgress { container.attachmentRepository.openVerifiedAttachment("biz-singleton-cat", "att-1") }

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
    fun `M6_01B_20_all_13_public_methods_run_sql_under_db_lease_and_reject_during_maintenance_active_and_draining`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val db = createInMemoryDb { sqlQuery ->
                if (captureSql.get() && isCatalogRepoSql(sqlQuery)) {
                    observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                }
            }
            try {
                val clock = AtomicLong(1_760_950_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                fun assertAllSqlUnderLease(label: String) {
                    assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedLeaseCounts",
                        observedLeaseCounts.all { it.second == 1 }
                    )
                    assertEquals("DB lease leaked after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease leaked after $label", 0, sessionStore.activeMutationLeaseCount())
                    observedLeaseCounts.clear()
                }

                captureSql.set(true)

                // 1. getCatalogSnapshot (includes ensureFixedCategoriesSeededSync inside write lock)
                val snapshotRes = repo.getCatalogSnapshot()
                assertTrue(snapshotRes is ServiceCatalogQueryResult.Success)
                assertAllSqlUnderLease("getCatalogSnapshot")

                // 2. createService
                val svc = (repo.createService(
                    categoryId = FixedServiceCategory.KILOAN.code,
                    serviceCode = "CKG",
                    name = "Cuci Kering",
                    unitCode = ServiceUnitCode.KG,
                    pricingMode = ServicePricingMode.PER_WEIGHT,
                    basePrice = 7000L,
                    estimatedDurationMinutes = 1440,
                    description = "Cuci kering standar"
                ) as ServiceMutationResult.Success).service
                assertAllSqlUnderLease("createService")

                // 3. updateService
                val updatedSvc = (repo.updateService(
                    serviceId = svc.id,
                    categoryId = FixedServiceCategory.KILOAN.code,
                    serviceCode = "CKG",
                    name = "Cuci Kering Reguler",
                    unitCode = ServiceUnitCode.KG,
                    pricingMode = ServicePricingMode.PER_WEIGHT,
                    basePrice = 7500L,
                    estimatedDurationMinutes = 1440,
                    description = "Cuci kering reguler"
                ) as ServiceMutationResult.Success).service
                assertAllSqlUnderLease("updateService")

                // 4. setServiceStatus
                assertTrue(repo.setServiceStatus(updatedSvc.id, CatalogStatus.INACTIVE) is ServiceMutationResult.Success)
                assertAllSqlUnderLease("setServiceStatus")
                assertTrue(repo.setServiceStatus(updatedSvc.id, CatalogStatus.ACTIVE) is ServiceMutationResult.Success)
                assertAllSqlUnderLease("setServiceStatus #2")

                // 5. createVariant
                val variant = (repo.createVariant(
                    serviceId = updatedSvc.id,
                    variantCode = "EXP",
                    name = "Express",
                    pricingMode = VariantPricingMode.FIXED_PRICE,
                    fixedPrice = 12000L,
                    adjustmentType = null,
                    adjustmentValue = null,
                    minimumWeightGrams = 1000L,
                    minimumFee = 12000L,
                    weightRoundingMode = WeightRoundingMode.UP,
                    weightRoundingIncrementGrams = 500L,
                    estimatedDurationMinutes = 360,
                    cutoffTime = "14:00"
                ) as ServiceVariantMutationResult.Success).variant
                assertAllSqlUnderLease("createVariant")

                // 6. updateVariant
                val updatedVariant = (repo.updateVariant(
                    variantId = variant.id,
                    variantCode = "EXP",
                    name = "Express 6 Jam",
                    pricingMode = VariantPricingMode.FIXED_PRICE,
                    fixedPrice = 14000L,
                    adjustmentType = null,
                    adjustmentValue = null,
                    minimumWeightGrams = 1000L,
                    minimumFee = 14000L,
                    weightRoundingMode = WeightRoundingMode.UP,
                    weightRoundingIncrementGrams = 500L,
                    estimatedDurationMinutes = 360,
                    cutoffTime = "15:00"
                ) as ServiceVariantMutationResult.Success).variant
                assertAllSqlUnderLease("updateVariant")

                // 7. setVariantStatus
                assertTrue(repo.setVariantStatus(updatedVariant.id, CatalogStatus.INACTIVE) is ServiceVariantMutationResult.Success)
                assertAllSqlUnderLease("setVariantStatus")

                // 8. createAdditionalFee
                val fee = (repo.createAdditionalFee(
                    serviceId = updatedSvc.id,
                    feeCode = "PEWANGI",
                    name = "Pewangi Premium",
                    applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
                    calculationType = FeeCalculationType.FIXED,
                    amount = 3000L,
                    percentageBasisPoints = null,
                    isOptional = true,
                    applicationMode = FeeApplicationMode.MANUAL,
                    description = "Parfum khusus"
                ) as ServiceAdditionalFeeMutationResult.Success).fee
                assertAllSqlUnderLease("createAdditionalFee")

                // 9. updateAdditionalFee
                val updatedFee = (repo.updateAdditionalFee(
                    feeId = fee.id,
                    serviceId = updatedSvc.id,
                    feeCode = "PEWANGI",
                    name = "Pewangi Ekstra",
                    applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
                    calculationType = FeeCalculationType.FIXED,
                    amount = 4000L,
                    percentageBasisPoints = null,
                    isOptional = true,
                    applicationMode = FeeApplicationMode.MANUAL,
                    description = "Parfum ekstra"
                ) as ServiceAdditionalFeeMutationResult.Success).fee
                assertAllSqlUnderLease("updateAdditionalFee")

                // 10. setAdditionalFeeStatus
                assertTrue(repo.setAdditionalFeeStatus(updatedFee.id, CatalogStatus.INACTIVE) is ServiceAdditionalFeeMutationResult.Success)
                assertAllSqlUnderLease("setAdditionalFeeStatus")

                // 11. deleteUnusedAdditionalFee
                assertEquals(CatalogDeleteResult.Deleted, repo.deleteUnusedAdditionalFee(updatedFee.id))
                assertAllSqlUnderLease("deleteUnusedAdditionalFee")

                // 12. deleteUnusedVariant
                assertEquals(CatalogDeleteResult.Deleted, repo.deleteUnusedVariant(updatedVariant.id))
                assertAllSqlUnderLease("deleteUnusedVariant")

                // 13. deleteUnusedService
                assertEquals(CatalogDeleteResult.Deleted, repo.deleteUnusedService(updatedSvc.id))
                assertAllSqlUnderLease("deleteUnusedService")

                // Pure input validation fails fast before DB lease (0 SQL)
                observedLeaseCounts.clear()
                assertTrue(
                    repo.createService(
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = " ",
                        name = "Test",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 1000L,
                        estimatedDurationMinutes = null,
                        description = null
                    ) is ServiceMutationResult.InvalidInput
                )
                assertTrue(observedLeaseCounts.isEmpty())

                suspend fun verifyAll13MethodsRejectedWithZeroSql(phaseLabel: String) {
                    observedLeaseCounts.clear()
                    assertThrowsMaintenanceInProgress { repo.getCatalogSnapshot() }
                    assertThrowsMaintenanceInProgress {
                        repo.createService(
                            FixedServiceCategory.KILOAN.code,
                            "NEW",
                            "Baru",
                            ServiceUnitCode.KG,
                            ServicePricingMode.PER_WEIGHT,
                            5000L,
                            null,
                            null
                        )
                    }
                    assertThrowsMaintenanceInProgress {
                        repo.updateService(
                            "svc-x",
                            FixedServiceCategory.KILOAN.code,
                            "NEW",
                            "Edit",
                            ServiceUnitCode.KG,
                            ServicePricingMode.PER_WEIGHT,
                            5000L,
                            null,
                            null
                        )
                    }
                    assertThrowsMaintenanceInProgress { repo.setServiceStatus("svc-x", CatalogStatus.INACTIVE) }
                    assertThrowsMaintenanceInProgress { repo.deleteUnusedService("svc-x") }
                    assertThrowsMaintenanceInProgress {
                        repo.createVariant(
                            "svc-x",
                            "V1",
                            "Varian",
                            VariantPricingMode.FIXED_PRICE,
                            10000L,
                            null,
                            null,
                            null,
                            null,
                            WeightRoundingMode.NONE,
                            null,
                            null,
                            null
                        )
                    }
                    assertThrowsMaintenanceInProgress {
                        repo.updateVariant(
                            "var-x",
                            "V1",
                            "Varian Edit",
                            VariantPricingMode.FIXED_PRICE,
                            10000L,
                            null,
                            null,
                            null,
                            null,
                            WeightRoundingMode.NONE,
                            null,
                            null,
                            null
                        )
                    }
                    assertThrowsMaintenanceInProgress { repo.setVariantStatus("var-x", CatalogStatus.INACTIVE) }
                    assertThrowsMaintenanceInProgress { repo.deleteUnusedVariant("var-x") }
                    assertThrowsMaintenanceInProgress {
                        repo.createAdditionalFee(
                            null,
                            "F1",
                            "Fee",
                            FeeApplicabilityScope.ORDER,
                            FeeCalculationType.FIXED,
                            2000L,
                            null,
                            true,
                            FeeApplicationMode.MANUAL,
                            null
                        )
                    }
                    assertThrowsMaintenanceInProgress {
                        repo.updateAdditionalFee(
                            "fee-x",
                            null,
                            "F1",
                            "Fee Edit",
                            FeeApplicabilityScope.ORDER,
                            FeeCalculationType.FIXED,
                            2000L,
                            null,
                            true,
                            FeeApplicationMode.MANUAL,
                            null
                        )
                    }
                    assertThrowsMaintenanceInProgress { repo.setAdditionalFeeStatus("fee-x", CatalogStatus.INACTIVE) }
                    assertThrowsMaintenanceInProgress { repo.deleteUnusedAdditionalFee("fee-x") }

                    assertTrue(
                        "Expected 0 SQL queries during $phaseLabel, got $observedLeaseCounts",
                        observedLeaseCounts.isEmpty()
                    )
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                }

                // MAINTENANCE_ACTIVE rejects all 13 methods
                val activeEntered = CompletableDeferred<Unit>()
                val releaseActive = CompletableDeferred<Unit>()
                val activeMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        activeEntered.complete(Unit)
                        releaseActive.await()
                    }
                }
                activeEntered.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                verifyAll13MethodsRejectedWithZeroSql("MAINTENANCE_ACTIVE")
                releaseActive.complete(Unit)
                activeMaintJob.join()

                // DRAINING rejects all 13 methods
                val opEntered = CompletableDeferred<Unit>()
                val releaseOp = CompletableDeferred<Unit>()
                val externalOpJob = launch(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        opEntered.complete(Unit)
                        releaseOp.await()
                    }
                }
                opEntered.await()

                val drainingEntered = CompletableDeferred<Unit>()
                val drainingMaintJob = launch(Dispatchers.Default) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        drainingEntered.complete(Unit)
                    }
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }
                assertFalse(drainingEntered.isCompleted)
                verifyAll13MethodsRejectedWithZeroSql("DRAINING")

                releaseOp.complete(Unit)
                externalOpJob.join()
                drainingMaintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_20_maintenance_waits_for_active_repo_op_and_concurrent_mutation_fails_fast_without_writeMutex_block`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_960_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                seedActiveFixture(db, sessionStore, now = clock.get())

                val pauseGate = CompletableDeferred<Unit>()
                val opInsideDbLeaseAndMutex = CompletableDeferred<Unit>()
                val pausedOnce = AtomicBoolean(false)

                val repo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pausedOnce.compareAndSet(false, true)) {
                            opInsideDbLeaseAndMutex.complete(Unit)
                            runBlocking { pauseGate.await() }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                val inFlightMutation = async(Dispatchers.IO) {
                    repo.createService(
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = "CKG_WAIT",
                        name = "Cuci Kering Aktif",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 7000L,
                        estimatedDurationMinutes = 1440,
                        description = null
                    )
                }
                opInsideDbLeaseAndMutex.await()
                assertEquals(1, coordinator.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(Dispatchers.Default) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                    }
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }
                assertFalse("Maintenance must wait while active ServiceCatalogRepository op holds DB lease", maintEntered.isCompleted)

                // A concurrent mutation while Operation 1 holds writeMutex must fail fast on DB lease
                // BEFORE trying to acquire writeMutex.
                val concurrentAttempt = withTimeout(2_000L) {
                    runCatching {
                        repo.createService(
                            categoryId = FixedServiceCategory.SATUAN.code,
                            serviceCode = "SAT_FAST",
                            name = "Satuan Cepat",
                            unitCode = ServiceUnitCode.PCS,
                            pricingMode = ServicePricingMode.PER_UNIT,
                            basePrice = 10000L,
                            estimatedDurationMinutes = 1440,
                            description = null
                        )
                    }.exceptionOrNull()
                }
                assertTrue(
                    "Expected DatabaseMaintenanceInProgressException without blocking on writeMutex, got $concurrentAttempt",
                    concurrentAttempt is DatabaseMaintenanceInProgressException
                )
                assertFalse(maintEntered.isCompleted)

                pauseGate.complete(Unit)
                val opResult = inFlightMutation.await()
                assertTrue("Expected in-flight op to succeed, got $opResult", opResult is ServiceMutationResult.Success)

                maintJob.join()
                assertTrue(maintEntered.isCompleted)
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_20_cancellation_and_db_exception_release_leases_and_writeMutex`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_970_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                seedActiveFixture(db, sessionStore, now = clock.get())

                // 1. Pre-dispatch cancellation on paused dispatcher cleans up session lease without acquiring DB lease
                val queuedTasks = mutableListOf<Runnable>()
                val pausedDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        queuedTasks.add(block)
                    }
                }
                val pausedRepo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = pausedDispatcher,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )
                val cancelledBeforeDispatch = async(start = CoroutineStart.UNDISPATCHED) {
                    runCatching {
                        pausedRepo.createService(
                            categoryId = FixedServiceCategory.KILOAN.code,
                            serviceCode = "PRE_CANCEL",
                            name = "Pre Cancel",
                            unitCode = ServiceUnitCode.KG,
                            pricingMode = ServicePricingMode.PER_WEIGHT,
                            basePrice = 6000L,
                            estimatedDurationMinutes = null,
                            description = null
                        )
                    }
                }
                assertEquals(1, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)
                cancelledBeforeDispatch.cancel()
                queuedTasks.forEach { it.run() }
                val cancelledPreResult = runCatching { cancelledBeforeDispatch.await() }.exceptionOrNull()
                assertTrue(cancelledPreResult is CancellationException)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)

                // 2. Cancellation & exception inside writeMutex/DB lease unlock cleanly
                val mode = AtomicInteger(0) // 1 = block until cancelled, 2 = throw RuntimeException, 0 = normal
                val enteredWrite = CompletableDeferred<Unit>()
                val releaseBlocked = CompletableDeferred<Unit>()
                val repo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        when (mode.get()) {
                            1 -> {
                                enteredWrite.complete(Unit)
                                while (!releaseBlocked.isCompleted) {
                                    Thread.sleep(10L)
                                }
                                throw CancellationException("In-flight cancellation")
                            }
                            2 -> throw IllegalStateException("Transient failure inside write")
                            else -> clock.addAndGet(1_000L)
                        }
                    }
                )

                mode.set(1)
                val inFlight = async(Dispatchers.IO) {
                    repo.createService(
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = "INFLIGHT_CANCEL",
                        name = "Cancelled Op",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 6000L,
                        estimatedDurationMinutes = null,
                        description = null
                    )
                }
                enteredWrite.await()
                assertEquals(1, coordinator.activeOperationCount)

                val maintDone = CompletableDeferred<Unit>()
                val maintJob = launch(Dispatchers.Default) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintDone.complete(Unit)
                    }
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }
                inFlight.cancel()
                releaseBlocked.complete(Unit)
                val cancelOutcome = runCatching { inFlight.await() }.exceptionOrNull()
                assertTrue("Expected CancellationException, got $cancelOutcome", cancelOutcome is CancellationException)

                maintJob.join()
                assertTrue(maintDone.isCompleted)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 3. In-flight RuntimeException inside writeMutex returns DatabaseError & releases writeMutex + leases
                mode.set(2)
                val failRes = repo.createService(
                    categoryId = FixedServiceCategory.KILOAN.code,
                    serviceCode = "FAIL_OP",
                    name = "Failure Op",
                    unitCode = ServiceUnitCode.KG,
                    pricingMode = ServicePricingMode.PER_WEIGHT,
                    basePrice = 6000L,
                    estimatedDurationMinutes = null,
                    description = null
                )
                assertTrue("Expected DatabaseError on exception, got $failRes", failRes is ServiceMutationResult.DatabaseError)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // Prove writeMutex was released: next write on same repo succeeds immediately
                mode.set(0)
                val recoverRes = withTimeout(2_000L) {
                    repo.createService(
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = "RECOVER",
                        name = "Recovered",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 6500L,
                        estimatedDurationMinutes = null,
                        description = null
                    )
                }
                assertTrue("Expected writeMutex & leases clean after cancellation/exception, got $recoverRes", recoverRes is ServiceMutationResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 4. Closed AppDatabase triggers real SQLite/Room failure on read & write without leaking leases
                db.close()
                val closedRead = repo.getCatalogSnapshot()
                assertTrue("Expected DatabaseError on closed DB read, got $closedRead", closedRead is ServiceCatalogQueryResult.DatabaseError)
                val closedWrite = repo.createService(
                    categoryId = FixedServiceCategory.KILOAN.code,
                    serviceCode = "CLOSED",
                    name = "Closed DB",
                    unitCode = ServiceUnitCode.KG,
                    pricingMode = ServicePricingMode.PER_WEIGHT,
                    basePrice = 6000L,
                    estimatedDurationMinutes = null,
                    description = null
                )
                assertTrue("Expected DatabaseError on closed DB write, got $closedWrite", closedWrite is ServiceMutationResult.DatabaseError)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                if (db.isOpen) db.close()
            }
        }
    }

    @Test
    fun `M6_01B_20_regression_auth_tenant_isolation_fixed_categories_in_use_guards_and_audit_atomicity`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_980_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixtureA = seedActiveFixture(db, sessionStore, now = clock.get())

                // Seed tenant B
                val bizB = "biz-b-${UUID.randomUUID()}"
                val ownerB = "owner-b-${UUID.randomUUID()}"
                val sessB = "sess-b-${UUID.randomUUID()}"
                val devB = "dev-b-${UUID.randomUUID()}"
                db.businessDao().insert(
                    BusinessEntity(
                        id = bizB,
                        centralBusinessId = null,
                        businessName = "Laundry B",
                        ownerName = "Pemilik B",
                        ownerPhone = "08139990001",
                        businessAddress = "Jl. Melati",
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = clock.get(),
                        updatedAt = clock.get()
                    )
                )
                db.userDao().insert(
                    UserEntity(
                        id = ownerB,
                        businessId = bizB,
                        displayName = "Pemilik B",
                        phone = "08139990001",
                        role = UserRole.OWNER.name,
                        pinHash = "h",
                        pinSalt = "s",
                        status = UserStatus.ACTIVE.name,
                        createdAt = clock.get(),
                        lastLoginAt = clock.get(),
                        mustChangePin = 0
                    )
                )
                db.registeredDeviceDao().insertSync(
                    RegisteredDeviceEntity(
                        id = devB,
                        businessId = bizB,
                        deviceName = "Dev B",
                        deviceType = DeviceType.PHONE.name,
                        appInstallationId = UUID.randomUUID().toString(),
                        centralDeviceId = null,
                        isPrimary = 1,
                        status = DeviceStatus.ACTIVE.name,
                        registeredAt = clock.get(),
                        lastSeenAt = clock.get()
                    )
                )
                db.userSessionDao().insertSync(
                    UserSessionEntity(
                        id = sessB,
                        businessId = bizB,
                        userId = ownerB,
                        deviceId = devB,
                        startedAt = clock.get(),
                        lastActivityAt = clock.get(),
                        lockedAt = null,
                        endedAt = null,
                        status = UserSessionStatus.ACTIVE.name
                    )
                )

                val repo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                // 1. Fixed categories seeded & service/variant/fee created + duplicate guards + in-use delete block
                val snapA = (repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot
                assertTrue(snapA.canManageCatalog)
                assertEquals(
                    FixedServiceCategory.entries.map { it.code },
                    snapA.categories.map { it.code }
                )

                val svcA = (repo.createService(
                    categoryId = FixedServiceCategory.KILOAN.code,
                    serviceCode = "ckg",
                    name = "Cuci Kering",
                    unitCode = ServiceUnitCode.KG,
                    pricingMode = ServicePricingMode.PER_WEIGHT,
                    basePrice = 7000L,
                    estimatedDurationMinutes = 1440,
                    description = null
                ) as ServiceMutationResult.Success).service
                assertEquals("CKG", svcA.serviceCode)
                assertEquals(
                    ServiceMutationResult.DuplicateCode,
                    repo.createService(
                        categoryId = FixedServiceCategory.KILOAN.code,
                        serviceCode = " CKG ",
                        name = "Duplikat",
                        unitCode = ServiceUnitCode.KG,
                        pricingMode = ServicePricingMode.PER_WEIGHT,
                        basePrice = 7000L,
                        estimatedDurationMinutes = null,
                        description = null
                    )
                )

                val variantA = (repo.createVariant(
                    serviceId = svcA.id,
                    variantCode = "exp",
                    name = "Express",
                    pricingMode = VariantPricingMode.FIXED_PRICE,
                    fixedPrice = 12000L,
                    adjustmentType = null,
                    adjustmentValue = null,
                    minimumWeightGrams = 1000L,
                    minimumFee = null,
                    weightRoundingMode = WeightRoundingMode.UP,
                    weightRoundingIncrementGrams = 500L,
                    estimatedDurationMinutes = 360,
                    cutoffTime = "14:00"
                ) as ServiceVariantMutationResult.Success).variant
                assertEquals(
                    ServiceVariantMutationResult.DuplicateCode,
                    repo.createVariant(
                        serviceId = svcA.id,
                        variantCode = "EXP",
                        name = "Duplikat Varian",
                        pricingMode = VariantPricingMode.FIXED_PRICE,
                        fixedPrice = 12000L,
                        adjustmentType = null,
                        adjustmentValue = null,
                        minimumWeightGrams = null,
                        minimumFee = null,
                        weightRoundingMode = WeightRoundingMode.NONE,
                        weightRoundingIncrementGrams = null,
                        estimatedDurationMinutes = null,
                        cutoffTime = null
                    )
                )

                val feeA = (repo.createAdditionalFee(
                    serviceId = svcA.id,
                    feeCode = "parfum",
                    name = "Parfum",
                    applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
                    calculationType = FeeCalculationType.FIXED,
                    amount = 2000L,
                    percentageBasisPoints = null,
                    isOptional = true,
                    applicationMode = FeeApplicationMode.MANUAL,
                    description = null
                ) as ServiceAdditionalFeeMutationResult.Success).fee
                assertTrue(repo.deleteUnusedService(svcA.id) is CatalogDeleteResult.InUseBlocked)

                // 2. Tenant isolation: Owner B cannot see or mutate Tenant A records
                sessionStore.markAuthenticated(bizB, ownerB, UserRole.OWNER, userSessionId = sessB, deviceId = devB)
                val snapB = (repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot
                assertTrue(snapB.services.isEmpty())
                assertTrue(snapB.additionalFees.isEmpty())
                assertEquals(
                    ServiceMutationResult.NotFound,
                    repo.updateService(
                        svcA.id,
                        FixedServiceCategory.KILOAN.code,
                        "HACK",
                        "Hack",
                        ServiceUnitCode.KG,
                        ServicePricingMode.PER_WEIGHT,
                        1000L,
                        null,
                        null
                    )
                )
                assertEquals(ServiceMutationResult.NotFound, repo.setServiceStatus(svcA.id, CatalogStatus.INACTIVE))
                assertEquals(CatalogDeleteResult.NotFound, repo.deleteUnusedService(svcA.id))
                assertEquals(ServiceVariantMutationResult.ServiceNotFound, repo.createVariant(svcA.id, "X", "X", VariantPricingMode.FIXED_PRICE, 1000L, null, null, null, null, WeightRoundingMode.NONE, null, null, null))
                assertEquals(ServiceVariantMutationResult.NotFound, repo.setVariantStatus(variantA.id, CatalogStatus.INACTIVE))
                assertEquals(CatalogDeleteResult.NotFound, repo.deleteUnusedVariant(variantA.id))
                assertEquals(ServiceAdditionalFeeMutationResult.NotFound, repo.setAdditionalFeeStatus(feeA.id, CatalogStatus.INACTIVE))
                assertEquals(CatalogDeleteResult.NotFound, repo.deleteUnusedAdditionalFee(feeA.id))

                // 3. Employee permission gating: SETTINGS_MANAGE required for writes, viewer allowed for snapshot
                sessionStore.markAuthenticated(
                    fixtureA.businessId,
                    fixtureA.employeeId,
                    UserRole.EMPLOYEE,
                    userSessionId = fixtureA.employeeSessionId,
                    deviceId = fixtureA.employeeDeviceId
                )
                val empDeniedSnap = (repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot
                assertFalse(empDeniedSnap.canManageCatalog)
                assertEquals(1, empDeniedSnap.services.size)
                assertEquals(
                    ServiceMutationResult.PermissionDenied,
                    repo.createService(FixedServiceCategory.SATUAN.code, "SAT", "Satuan", ServiceUnitCode.PCS, ServicePricingMode.PER_UNIT, 5000L, null, null)
                )
                assertEquals(ServiceVariantMutationResult.PermissionDenied, repo.setVariantStatus(variantA.id, CatalogStatus.INACTIVE))
                assertEquals(CatalogDeleteResult.PermissionDenied, repo.deleteUnusedAdditionalFee(feeA.id))

                db.userPermissionDao().upsertPermissionAtomically(
                    id = UUID.randomUUID().toString(),
                    businessId = fixtureA.businessId,
                    userId = fixtureA.employeeId,
                    permissionCode = PermissionCode.SETTINGS_MANAGE.name,
                    isAllowed = 1,
                    nowUtcMillis = clock.addAndGet(1_000L)
                )
                val empGrantedSnap = (repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot
                assertTrue(empGrantedSnap.canManageCatalog)
                assertTrue(
                    repo.createService(FixedServiceCategory.SATUAN.code, "SAT", "Satuan", ServiceUnitCode.PCS, ServicePricingMode.PER_UNIT, 5000L, null, null) is ServiceMutationResult.Success
                )

                // 4. Audit + data atomicity: if audit insertion fails mid-transaction, service insert rolls back cleanly
                sessionStore.markAuthenticated(
                    fixtureA.businessId,
                    fixtureA.ownerId,
                    UserRole.OWNER,
                    userSessionId = fixtureA.ownerSessionId,
                    deviceId = fixtureA.deviceId
                )
                val servicesBeforeAtomicFail = db.serviceDao().listByBusinessSync(fixtureA.businessId, null, null).size
                val auditsBeforeAtomicFail = db.auditLogDao().getByBusinessId(fixtureA.businessId, limit = 50).size
                val uuidSeq = AtomicInteger(0)
                val atomicFailRepo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    uuidGenerator = {
                        val n = uuidSeq.incrementAndGet()
                        // Call 1 = ServiceEntity id (categories are already seeded), Call 2 = AuditLogEntity id
                        if (n == 2) throw IllegalStateException("Injected audit insert failure")
                        "atomic-svc-uuid-$n"
                    }
                )
                val failAtomic = atomicFailRepo.createService(
                    categoryId = FixedServiceCategory.SEPATU.code,
                    serviceCode = "ROLLBACK_SPT",
                    name = "Sepatu Rollback",
                    unitCode = ServiceUnitCode.PAIR,
                    pricingMode = ServicePricingMode.PER_UNIT,
                    basePrice = 25000L,
                    estimatedDurationMinutes = null,
                    description = null
                )
                assertTrue("Expected DatabaseError when audit fails, got $failAtomic", failAtomic is ServiceMutationResult.DatabaseError)
                assertEquals(servicesBeforeAtomicFail, db.serviceDao().listByBusinessSync(fixtureA.businessId, null, null).size)
                assertEquals(auditsBeforeAtomicFail, db.auditLogDao().getByBusinessId(fixtureA.businessId, limit = 50).size)

                // Verify committed audit logs exist and counts are clean
                val svcLogs = db.auditLogDao().getByEntity(fixtureA.businessId, AuditEntityType.SERVICE, svcA.id)
                assertTrue(svcLogs.any { it.action == AuditAction.SERVICE_CREATED })
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val deviceId: String,
        val employeeDeviceId: String,
        val ownerSessionId: String,
        val employeeSessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val deviceId = "dev-owner-${UUID.randomUUID()}"
        val employeeDeviceId = "dev-emp-${UUID.randomUUID()}"
        val ownerSessionId = "sess-owner-${UUID.randomUUID()}"
        val employeeSessionId = "sess-emp-${UUID.randomUUID()}"

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Mawar No. 1",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = now,
                updatedAt = now
            )
        )
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = businessId,
                displayName = "Pemilik",
                phone = "081200000001",
                role = UserRole.OWNER.name,
                pinHash = "hash-owner",
                pinSalt = "salt-owner",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Kasir",
                phone = "081200000002",
                role = UserRole.EMPLOYEE.name,
                pinHash = "hash-emp",
                pinSalt = "salt-emp",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "Perangkat Kasir",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = employeeDeviceId,
                businessId = businessId,
                deviceName = "Perangkat Kasir Cadangan",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 0,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = ownerSessionId,
                businessId = businessId,
                userId = ownerId,
                deviceId = deviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = employeeSessionId,
                businessId = businessId,
                userId = employeeId,
                deviceId = employeeDeviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )
        return SeededFixture(businessId, ownerId, employeeId, deviceId, employeeDeviceId, ownerSessionId, employeeSessionId)
    }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun isCatalogRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("SERVICE_CATEGORIES") ||
            upper.contains("SERVICES") ||
            upper.contains("SERVICE_VARIANTS") ||
            upper.contains("SERVICE_ADDITIONAL_FEES") ||
            upper.contains("ORDER_ITEMS") ||
            upper.contains("ORDER_ADJUSTMENTS") ||
            upper.contains("AUDIT_LOGS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("USER_PERMISSIONS") ||
            upper.contains("USER_SESSIONS") ||
            upper.contains("REGISTERED_DEVICES")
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

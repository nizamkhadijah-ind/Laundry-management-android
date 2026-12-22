package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.ServiceCatalogUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogViewModel
import java.io.File
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class FixM2Svc001FixedCategoriesTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        ShadowDialog.getLatestDialog()?.dismiss()
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
    }

    private suspend fun createFixture(
        suffix: String
    ): Triple<AppDatabase, ServiceCatalogRepositoryImpl, FixtureMeta> {
        val dbName = "fix_svc001_${suffix}_${UUID.randomUUID()}.db"
        val businessId = "biz-svc001-$suffix"
        val ownerId = "owner-svc001-$suffix"
        val deviceId = "dev-svc001-$suffix"
        val clock = AtomicLong(1_735_900_000_000L)

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.constraintCallback)
            .build()

        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash SVC001",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Kenanga No. 8",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = 1000L,
                updatedAt = 1000L
            )
        )
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = businessId,
                displayName = "Owner Nizam",
                phone = "08123456789",
                pinHash = hash.pinHash,
                pinSalt = hash.pinSalt,
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = 1000L,
                lastLoginAt = null,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "POS Kasir",
                deviceType = "TABLET",
                appInstallationId = "inst-$suffix",
                centralDeviceId = null,
                isPrimary = 1,
                status = "ACTIVE",
                registeredAt = 1000L,
                lastSeenAt = 1000L
            )
        )

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(
                businessId = businessId,
                userId = ownerId,
                role = UserRole.OWNER,
                deviceId = deviceId,
                userSessionId = "sess-$suffix"
            )
        }
        val repo = ServiceCatalogRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clock.addAndGet(1000L) }
        )
        val ownerUser = User(
            id = ownerId,
            businessId = businessId,
            displayName = "Owner Nizam",
            phone = "08123456789",
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = 1000L,
            lastLoginAt = null
        )
        return Triple(db, repo, FixtureMeta(dbName, businessId, ownerUser, clock))
    }

    private data class FixtureMeta(
        val dbName: String,
        val businessId: String,
        val ownerUser: User,
        val clock: AtomicLong
    )

    private fun deleteDbFiles(dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    @Test
    fun `case 1 2 - exposes strictly 6 fixed categories in order and provides zero freeform category CRUD UI or repo API`() = runTest {
        val (db, repo, meta) = createFixture("six_fixed")
        try {
            // Verify repository interface does not expose category CRUD mutation methods
            val repoMethodNames = ServiceCatalogRepository::class.java.methods.map { it.name }
            assertFalse(repoMethodNames.any { it.contains("Category", ignoreCase = true) })

            val vm = ServiceCatalogViewModel(repo)
            vm.openCatalog()
            advanceUntilIdle()

            val snapshot = vm.uiState.value.snapshot!!
            assertEquals(
                listOf("Kiloan", "Satuan", "Sepatu", "Tas", "Bedcover & Karpet", "Lainnya"),
                snapshot.categories.map { it.name }
            )
            assertEquals(listOf(0, 1, 2, 3, 4, 5), snapshot.categories.map { it.sortOrder })

            // Verify ServiceCatalogScreen has NO categories tab / add category / edit category UI
            val screenTree = renderCatalogScreen(meta.ownerUser, vm)
            assertFalse(screenTree.tags.contains("catalog_tab_categories"))
            assertFalse(screenTree.tags.contains("catalog_add_category_button"))
            assertFalse(screenTree.tags.contains("catalog_need_category_hint"))
            assertFalse(screenTree.tags.contains("catalog_category_form_dialog"))
            assertTrue(screenTree.tags.contains("catalog_filter_all"))
            FixedServiceCategory.entries.forEach { fixed ->
                assertTrue(
                    "Expected filter chip catalog_filter_${fixed.code.lowercase()}",
                    screenTree.tags.contains("catalog_filter_${fixed.code.lowercase()}")
                )
            }

            // Open ServiceFormDialog and expand Category dropdown to confirm strictly the 6 fixed category items exist
            vm.openAddServiceDialog()
            val dialogTree = inspectServiceFormDialog(
                activeUser = meta.ownerUser,
                vm = vm,
                expandTag = "catalog_service_category_dropdown"
            )
            assertTrue(dialogTree.tags.contains("catalog_service_form_dialog"))
            assertTrue(dialogTree.tags.contains("catalog_service_category_dropdown"))
            FixedServiceCategory.entries.forEach { fixed ->
                assertTrue(dialogTree.tags.contains("catalog_service_category_${fixed.code.lowercase()}"))
                assertTrue(dialogTree.texts.contains(fixed.displayName))
            }
            assertFalse(dialogTree.tags.contains("catalog_add_category_button"))
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    @Test
    fun `case 3 4 8 9 10 11 - creates edits filters and simulates services across all 6 categories plus variants and fees`() = runTest {
        val (db, repo, meta) = createFixture("crud_all_six")
        try {
            val vm = ServiceCatalogViewModel(repo)
            vm.openCatalog()
            advanceUntilIdle()

            // Create a service for every single one of the 6 fixed categories
            val createdByCategory = linkedMapOf<FixedServiceCategory, String>()
            FixedServiceCategory.entries.forEachIndexed { idx, fixed ->
                vm.openAddServiceDialog()
                vm.onServiceCategoryChange(fixed)
                vm.onServiceCodeChange("SVC${idx + 1}")
                vm.onServiceNameChange("Layanan ${fixed.displayName}")
                val unit = if (fixed == FixedServiceCategory.KILOAN) ServiceUnitCode.KG else ServiceUnitCode.PCS
                val mode = if (fixed == FixedServiceCategory.KILOAN) ServicePricingMode.PER_WEIGHT else ServicePricingMode.PER_UNIT
                vm.onServiceUnitChange(unit)
                vm.onServicePricingModeChange(mode)
                vm.onServiceBasePriceChange("${(idx + 1) * 5000}")
                vm.submitServiceForm()
                advanceUntilIdle()

                val created = vm.uiState.value.snapshot!!.services.first { it.serviceCode == "SVC${idx + 1}" }
                assertEquals(fixed, vm.uiState.value.snapshot!!.resolveFixedCategory(created.categoryId))
                createdByCategory[fixed] = created.id
            }

            // Case 4: Edit Tas service -> pre-selected Tas, then move to Sepatu
            val tasService = vm.uiState.value.snapshot!!.services.first { it.id == createdByCategory[FixedServiceCategory.TAS] }
            vm.openEditServiceDialog(tasService)
            assertEquals(FixedServiceCategory.TAS, vm.uiState.value.serviceForm.selectedFixedCategory)
            vm.onServiceCategoryChange(FixedServiceCategory.SEPATU)
            vm.onServiceNameChange("Cuci Sepatu & Tas")
            vm.submitServiceForm()
            advanceUntilIdle()

            val updatedTas = vm.uiState.value.snapshot!!.services.first { it.id == tasService.id }
            assertEquals(FixedServiceCategory.SEPATU, vm.uiState.value.snapshot!!.resolveFixedCategory(updatedTas.categoryId))

            // Case 8 & 9: Filter by Sepatu shows 2 items; filter by Tas shows 0 items
            vm.selectCategoryFilter(FixedServiceCategory.SEPATU)
            val sepatuTree = renderCatalogScreen(meta.ownerUser, vm)
            assertTrue(sepatuTree.tags.contains("catalog_service_card_${updatedTas.id}"))
            assertTrue(sepatuTree.tags.contains("catalog_service_card_${createdByCategory[FixedServiceCategory.SEPATU]}"))
            assertFalse(sepatuTree.tags.contains("catalog_service_card_${createdByCategory[FixedServiceCategory.KILOAN]}"))

            vm.selectCategoryFilter(FixedServiceCategory.TAS)
            val tasEmptyTree = renderCatalogScreen(meta.ownerUser, vm)
            assertTrue(tasEmptyTree.texts.any { it.contains("Belum Ada Layanan Terdaftar", ignoreCase = true) })

            // Case 10 & 11: Add variant & fee on Kiloan service and verify Price Simulator shows fixed category label cleanly
            vm.selectCategoryFilter(null)
            val kiloanSvc = vm.uiState.value.snapshot!!.services.first { it.id == createdByCategory[FixedServiceCategory.KILOAN] }
            val vRes = repo.createVariant(
                serviceId = kiloanSvc.id,
                variantCode = "REG",
                name = "Reguler",
                pricingMode = VariantPricingMode.FIXED_PRICE,
                fixedPrice = 8000L,
                adjustmentType = null,
                adjustmentValue = null,
                minimumWeightGrams = 1000L,
                minimumFee = null,
                weightRoundingMode = WeightRoundingMode.UP,
                weightRoundingIncrementGrams = 500L,
                estimatedDurationMinutes = 1440,
                cutoffTime = null
            )
            assertTrue(vRes is ServiceVariantMutationResult.Success)
            val fRes = repo.createAdditionalFee(
                applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
                serviceId = kiloanSvc.id,
                feeCode = "PEW",
                name = "Pewangi Ekstra",
                calculationType = FeeCalculationType.FIXED,
                amount = 1500L,
                percentageBasisPoints = null,
                isOptional = true,
                applicationMode = FeeApplicationMode.MANUAL,
                description = null
            )
            assertTrue(fRes is ServiceAdditionalFeeMutationResult.Success)

            vm.refreshCatalog()
            advanceUntilIdle()
            vm.selectTab(ServiceCatalogTab.SIMULATOR)
            val simTree = renderCatalogScreen(meta.ownerUser, vm)
            assertTrue(simTree.tags.contains("sim_service_${kiloanSvc.id}"))
            assertTrue(simTree.texts.any { it.contains("Layanan Kiloan (Kiloan)") })
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    @Test
    fun `case 5 6 - legacy recognizable and custom categories map safely and preserve historical FK on unchanged edit`() = runTest {
        val (db, repo, meta) = createFixture("legacy_cat")
        try {
            val now = meta.clock.addAndGet(1000L)
            // Seed legacy recognizable category ("KIL") and legacy custom category ("CUSTOM_JAS")
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "legacy-cat-kil",
                    businessId = meta.businessId,
                    name = "Cuci Kiloan Lama",
                    code = "KIL",
                    description = null,
                    sortOrder = 10,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "legacy-cat-jas",
                    businessId = meta.businessId,
                    name = "Laundry Jas",
                    code = "CUSTOM_JAS",
                    description = null,
                    sortOrder = 20,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = "svc-legacy-kil",
                    businessId = meta.businessId,
                    categoryId = "legacy-cat-kil",
                    serviceCode = "LEGKIL",
                    name = "Kiloan Hemat",
                    unitCode = ServiceUnitCode.KG.name,
                    pricingMode = ServicePricingMode.PER_WEIGHT.name,
                    basePrice = 6000L,
                    estimatedDurationMinutes = 1440,
                    description = null,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.serviceDao().insertSync(
                ServiceEntity(
                    id = "svc-legacy-jas",
                    businessId = meta.businessId,
                    categoryId = "legacy-cat-jas",
                    serviceCode = "LEGJAS",
                    name = "Dry Clean Jas",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 35000L,
                    estimatedDurationMinutes = 2880,
                    description = null,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )

            val vm = ServiceCatalogViewModel(repo)
            vm.openCatalog()
            advanceUntilIdle()

            val snap = vm.uiState.value.snapshot!!
            // UI categories list remains strictly 6 fixed categories
            assertEquals(6, snap.categories.size)
            // Legacy categories preserved untouched in SQLite
            val allDbCategories = db.serviceCategoryDao().listByBusinessSync(meta.businessId, null)
            assertTrue(allDbCategories.any { it.id == "legacy-cat-kil" })
            assertTrue(allDbCategories.any { it.id == "legacy-cat-jas" })

            // Mapping checks
            assertEquals(FixedServiceCategory.KILOAN, snap.resolveFixedCategory("legacy-cat-kil"))
            assertEquals(FixedServiceCategory.LAINNYA, snap.resolveFixedCategory("legacy-cat-jas"))

            // Filter by Lainnya shows Dry Clean Jas
            vm.selectCategoryFilter(FixedServiceCategory.LAINNYA)
            val lainnyaTree = renderCatalogScreen(meta.ownerUser, vm)
            assertTrue(lainnyaTree.tags.contains("catalog_service_card_svc-legacy-jas"))
            assertTrue(lainnyaTree.texts.contains("Lainnya"))
            assertFalse(lainnyaTree.tags.contains("catalog_service_card_svc-legacy-kil"))

            // Case 6: Edit Dry Clean Jas price without changing category -> displays Lainnya AND preserves FK "legacy-cat-jas"
            val legacyJasService = snap.services.first { it.id == "svc-legacy-jas" }
            vm.openEditServiceDialog(legacyJasService)
            assertEquals(FixedServiceCategory.LAINNYA, vm.uiState.value.serviceForm.selectedFixedCategory)
            vm.onServiceBasePriceChange("40000")
            vm.submitServiceForm()
            advanceUntilIdle()

            val updatedJasDb = db.serviceDao().getByIdSync(meta.businessId, "svc-legacy-jas")!!
            assertEquals(40_000L, updatedJasDb.basePrice)
            assertEquals("legacy-cat-jas", updatedJasDb.categoryId)

            // If user explicitly chooses Satuan on that legacy service, FK switches cleanly to canonical SATUAN row
            val reloadedJas = vm.uiState.value.snapshot!!.services.first { it.id == "svc-legacy-jas" }
            vm.openEditServiceDialog(reloadedJas)
            vm.onServiceCategoryChange(FixedServiceCategory.SATUAN)
            vm.submitServiceForm()
            advanceUntilIdle()

            val switchedJasDb = db.serviceDao().getByIdSync(meta.businessId, "svc-legacy-jas")!!
            assertEquals(
                vm.uiState.value.snapshot!!.categoryIdFor(FixedServiceCategory.SATUAN),
                switchedJasDb.categoryId
            )
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    @Test
    fun `case 7 - idempotent seeding handles repeated and concurrent catalog loads without duplicate category rows`() = runTest {
        val (db, repo, meta) = createFixture("idempotent")
        try {
            val results = (1..5).map {
                async { repo.getCatalogSnapshot() }
            }.awaitAll()
            results.forEach { res ->
                assertTrue(res is ServiceCatalogQueryResult.Success)
                assertEquals(6, (res as ServiceCatalogQueryResult.Success).snapshot.categories.size)
            }

            // Also create a service using canonical code directly
            val createRes = repo.createService(
                categoryId = FixedServiceCategory.BEDCOVER_KARPET.code,
                serviceCode = "BCV1",
                name = "Cuci Bedcover King",
                unitCode = ServiceUnitCode.PCS,
                pricingMode = ServicePricingMode.PER_UNIT,
                basePrice = 30_000L,
                estimatedDurationMinutes = 2880,
                description = null
            )
            assertTrue(createRes is ServiceMutationResult.Success)

            val dbRows = db.serviceCategoryDao().listByBusinessSync(meta.businessId, null)
            assertEquals(6, dbRows.size)
            assertEquals(
                FixedServiceCategory.entries.map { it.code }.toSet(),
                dbRows.map { it.code }.toSet()
            )
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun buildCatalogActions(vm: ServiceCatalogViewModel): ServiceCatalogUiActions {
        return ServiceCatalogUiActions(
            onOpenCatalog = vm::openCatalog,
            onCloseCatalog = vm::closeCatalog,
            onRefresh = vm::refreshCatalog,
            onSelectTab = vm::selectTab,
            onSelectCategoryFilter = vm::selectCategoryFilter,
            onDismissFeedback = vm::dismissFeedback,
            onOpenAddService = vm::openAddServiceDialog,
            onOpenEditService = vm::openEditServiceDialog,
            onServiceCategoryChange = vm::onServiceCategoryChange,
            onServiceCodeChange = vm::onServiceCodeChange,
            onServiceNameChange = vm::onServiceNameChange,
            onServiceUnitChange = vm::onServiceUnitChange,
            onServicePricingModeChange = vm::onServicePricingModeChange,
            onServiceBasePriceChange = vm::onServiceBasePriceChange,
            onServiceDurationChange = vm::onServiceDurationChange,
            onServiceDescriptionChange = vm::onServiceDescriptionChange,
            onServiceOtherNoteChange = vm::onServiceOtherNoteChange,
            onSubmitService = vm::submitServiceForm,
            onDismissService = vm::dismissServiceDialog,
            onToggleServiceStatus = vm::toggleServiceStatus,
            onDeleteService = vm::deleteUnusedService,
            onOpenAddVariant = vm::openAddVariantDialog,
            onOpenEditVariant = vm::openEditVariantDialog,
            onVariantCodeChange = vm::onVariantCodeChange,
            onVariantNameChange = vm::onVariantNameChange,
            onVariantPricingModeChange = vm::onVariantPricingModeChange,
            onVariantFixedPriceChange = vm::onVariantFixedPriceChange,
            onVariantAdjustmentTypeChange = vm::onVariantAdjustmentTypeChange,
            onVariantAdjustmentValueChange = vm::onVariantAdjustmentValueChange,
            onVariantRoundingModeChange = vm::onVariantRoundingModeChange,
            onVariantRoundingIncrementChange = vm::onVariantRoundingIncrementChange,
            onVariantMinWeightChange = vm::onVariantMinWeightChange,
            onVariantMinFeeChange = vm::onVariantMinFeeChange,
            onVariantCutoffTimeChange = vm::onVariantCutoffTimeChange,
            onSubmitVariant = vm::submitVariantForm,
            onDismissVariant = vm::dismissVariantDialog,
            onToggleVariantStatus = vm::toggleVariantStatus,
            onDeleteVariant = vm::deleteUnusedVariant,
            onOpenAddFee = vm::openAddFeeDialog,
            onOpenEditFee = vm::openEditFeeDialog,
            onFeeScopeChange = vm::onFeeScopeChange,
            onFeeServiceChange = vm::onFeeServiceChange,
            onFeeCodeChange = vm::onFeeCodeChange,
            onFeeNameChange = vm::onFeeNameChange,
            onFeeCalcTypeChange = vm::onFeeCalculationTypeChange,
            onFeeAmountChange = vm::onFeeAmountChange,
            onFeePercentageChange = vm::onFeePercentageChange,
            onFeeModeChange = vm::onFeeApplicationModeChange,
            onFeeOptionalChange = vm::onFeeOptionalChange,
            onFeeDescriptionChange = vm::onFeeDescriptionChange,
            onSubmitFee = vm::submitFeeForm,
            onDismissFee = vm::dismissFeeDialog,
            onToggleFeeStatus = vm::toggleFeeStatus,
            onDeleteFee = vm::deleteUnusedFee,
            onSimSelectService = vm::selectSimulatorService,
            onSimSelectVariant = vm::selectSimulatorVariant,
            onSimWeightChange = vm::onSimulatorWeightKgChange,
            onSimQuantityChange = vm::onSimulatorQuantityChange,
            onSimToggleFee = vm::toggleSimulatorFee
        )
    }

    private fun renderCatalogScreen(
        activeUser: User,
        vm: ServiceCatalogViewModel
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            val catalogState: ServiceCatalogUiState = vm.uiState.value
            val catalogActions = buildCatalogActions(vm)
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.LAINNYA,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash SVC001"),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser,
                        serviceCatalogUiState = catalogState,
                        serviceCatalogUiActions = catalogActions
                    )
                }
            }
            activity.setContentView(composeView)
            stepFrames()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return RenderedTree(tags, texts)
        } finally {
            ShadowDialog.getLatestDialog()?.dismiss()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun inspectServiceFormDialog(
        activeUser: User,
        vm: ServiceCatalogViewModel,
        expandTag: String? = null
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            val catalogState: ServiceCatalogUiState = vm.uiState.value
            val catalogActions = buildCatalogActions(vm)
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.LAINNYA,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash SVC001"),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser,
                        serviceCatalogUiState = catalogState,
                        serviceCatalogUiActions = catalogActions
                    )
                }
            }
            activity.setContentView(composeView)
            stepFrames()
            val dialog = ShadowDialog.getLatestDialog()
            assertNotNull("Expected service form AlertDialog to be shown", dialog)
            val dialogDecor = dialog!!.window!!.decorView
            val dialogRoot = findRootForTest(dialogDecor)!!.semanticsOwner.unmergedRootSemanticsNode
            if (expandTag != null) {
                val dialogTags = mutableSetOf<String>()
                val dialogTexts = mutableSetOf<String>()
                collectTagsAndTexts(dialogRoot, dialogTags, dialogTexts)
                val anchorNode = findNodeByTag(dialogRoot, expandTag)
                assertNotNull(
                    "Expected dropdown anchor $expandTag; dialogTags=$dialogTags, dialogTexts=$dialogTexts",
                    anchorNode
                )
                anchorNode!!.config[SemanticsActions.OnClick].action!!.invoke()
                stepFrames()
            }
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            WindowInspector.getGlobalWindowViews().forEach { windowView ->
                findAllRootsForTest(windowView).forEach { rootForTest ->
                    collectTagsAndTexts(
                        rootForTest.semanticsOwner.unmergedRootSemanticsNode,
                        tags,
                        texts
                    )
                }
            }
            return RenderedTree(tags, texts)
        } finally {
            ShadowDialog.getLatestDialog()?.dismiss()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun stepFrames(count: Int = 5) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        looper.idle()
        repeat(count) {
            looper.idleFor(Duration.ofMillis(16))
            looper.idle()
        }
    }

    private fun findAllRootsForTest(view: View): List<RootForTest> {
        val roots = mutableListOf<RootForTest>()
        if (view is RootForTest) {
            roots.add(view)
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                roots.addAll(findAllRootsForTest(view.getChildAt(index)))
            }
        }
        return roots
    }

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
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

    private fun collectTagsAndTexts(
        node: SemanticsNode,
        tagsOut: MutableSet<String>,
        textsOut: MutableSet<String>
    ) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tagsOut.add(it) }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
            textsOut.add(annotated.text)
        }
        node.children.forEach { child -> collectTagsAndTexts(child, tagsOut, textsOut) }
    }
}

package com.nizamkhadijah.laundrymanagement.ui.screens

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceVariantEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.catalog.ServicePricingCalculator
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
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
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogViewModel
import java.io.File
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class FixM2Svc002ServiceFormSimplificationTest {

    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var testDispatcher: TestDispatcher
    private lateinit var context: Context

    @Before
    fun setUp() {
        testScheduler = TestCoroutineScheduler()
        testDispatcher = StandardTestDispatcher(testScheduler)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        try {
            dismissShowingDialogs()
            testScheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        } finally {
            ShadowChoreographer.reset()
            Dispatchers.resetMain()
        }
    }

    private fun dismissShowingDialogs() {
        ShadowDialog.getShownDialogs().forEach { dialog ->
            if (dialog.isShowing) {
                dialog.dismiss()
            }
        }
    }

    private fun createCatalogViewModel(
        viewModelStore: ViewModelStore,
        repo: ServiceCatalogRepositoryImpl
    ): ServiceCatalogViewModel {
        return ViewModelProvider(
            viewModelStore,
            ServiceCatalogViewModel.Factory { repo }
        )[ServiceCatalogViewModel::class.java]
    }

    private fun cleanupCatalogViewModel(
        viewModelStore: ViewModelStore,
        vm: ServiceCatalogViewModel?
    ) {
        try {
            vm?.closeCatalog()
            testScheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        } finally {
            viewModelStore.clear()
            testScheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private data class Fixture(
        val db: AppDatabase,
        val dbName: String,
        val businessId: String,
        val ownerId: String,
        val deviceId: String,
        val repo: ServiceCatalogRepositoryImpl,
        val ownerUser: User,
        val clock: AtomicLong
    )

    private suspend fun createFixture(suffix: String): Fixture {
        val dbName = "fix_svc002_${suffix}_${UUID.randomUUID()}.db"
        val businessId = "biz-svc002-$suffix"
        val ownerId = "owner-svc002-$suffix"
        val deviceId = "dev-svc002-$suffix"
        val clock = AtomicLong(1_736_000_000_000L)

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.constraintCallback)
            .build()

        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash SVC002",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Melati No. 12",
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
        return Fixture(db, dbName, businessId, ownerId, deviceId, repo, ownerUser, clock)
    }

    private fun deleteDbFiles(dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    @Test
    fun `t1_2_3_5_6_10 - dropdowns display all options, toggling Lainnya shows and hides Keterangan Lainnya, and save button says Simpan Layanan`() = runTest(testDispatcher) {
        val fx = createFixture("dropdowns_and_labels")
        val viewModelStore = ViewModelStore()
        var vm: ServiceCatalogViewModel? = null
        try {
            val catalogVm = createCatalogViewModel(viewModelStore, fx.repo).also { vm = it }
            catalogVm.openCatalog()
            advanceUntilIdle()
            catalogVm.openAddServiceDialog()

            withInteractiveShell(fx.ownerUser, catalogVm) { inspectWindows, clickTagInWindows ->
                // Check save button displays "Simpan Layanan" and NOT "Simpan Pelanggan" on Add
                val initial = inspectWindows()
                assertTrue(initial.tags.contains("catalog_service_submit_button"))
                assertTrue(initial.texts.contains("Simpan Layanan"))
                assertFalse(initial.texts.contains("Simpan Pelanggan"))

                // T3: Initially Kiloan -> Keterangan Lainnya is hidden
                assertFalse(initial.tags.contains("catalog_service_other_note_input"))
                assertFalse(initial.texts.contains("Keterangan Lainnya"))

                // T1: Expand Category dropdown -> shows exactly 6 fixed categories
                clickTagInWindows("catalog_service_category_dropdown")
                val catExpanded = inspectWindows()
                assertEquals(
                    listOf("Kiloan", "Satuan", "Sepatu", "Tas", "Bedcover & Karpet", "Lainnya"),
                    FixedServiceCategory.entries.map { it.displayName }
                )
                FixedServiceCategory.entries.forEach { fixed ->
                    assertTrue(catExpanded.tags.contains("catalog_service_category_${fixed.code.lowercase()}"))
                    assertTrue(catExpanded.texts.contains(fixed.displayName))
                }

                // T2: Select "Lainnya" -> displays "Keterangan Lainnya"
                clickTagInWindows("catalog_service_category_lainnya")
                assertEquals(FixedServiceCategory.LAINNYA, catalogVm.uiState.value.serviceForm.selectedFixedCategory)
                val lainnyaTree = inspectWindows()
                assertTrue(lainnyaTree.tags.contains("catalog_service_other_note_input"))
                assertTrue(lainnyaTree.texts.contains("Keterangan Lainnya"))

                // T3: Select another category ("Sepatu") -> hides "Keterangan Lainnya"
                clickTagInWindows("catalog_service_category_dropdown")
                clickTagInWindows("catalog_service_category_sepatu")
                assertEquals(FixedServiceCategory.SEPATU, catalogVm.uiState.value.serviceForm.selectedFixedCategory)
                val sepatuTree = inspectWindows()
                assertFalse(sepatuTree.tags.contains("catalog_service_other_note_input"))
                assertFalse(sepatuTree.texts.contains("Keterangan Lainnya"))

                // T6: Expand Unit / Weight mode dropdown -> all ServiceUnitCode options available & clickable
                clickTagInWindows("catalog_service_unit_dropdown")
                val unitExpanded = inspectWindows()
                ServiceUnitCode.entries.forEach { unit ->
                    assertTrue(unitExpanded.tags.contains("catalog_service_unit_${unit.name.lowercase()}"))
                    assertTrue(unitExpanded.texts.contains(unit.labelId))
                }
                clickTagInWindows("catalog_service_unit_pair")
                assertEquals(ServiceUnitCode.PAIR, catalogVm.uiState.value.serviceForm.unitCode)

                // T5: Expand Pricing Mode dropdown -> all ServicePricingMode options available & clickable
                clickTagInWindows("catalog_service_pricing_mode_dropdown")
                val modeExpanded = inspectWindows()
                ServicePricingMode.entries.forEach { mode ->
                    assertTrue(modeExpanded.tags.contains("catalog_service_mode_${mode.name.lowercase()}"))
                    assertTrue(modeExpanded.texts.contains(mode.labelId))
                }
                clickTagInWindows("catalog_service_mode_fixed")
                assertEquals(ServicePricingMode.FIXED, catalogVm.uiState.value.serviceForm.pricingMode)
            }
        } finally {
            cleanupCatalogViewModel(viewModelStore, vm)
            fx.db.close()
            deleteDbFiles(fx.dbName)
        }
    }

    @Test
    fun `t4_8_9_10 - add and edit service with Lainnya persists Keterangan Lainnya, restores saved fields on edit, and shows Simpan Layanan`() = runTest(testDispatcher) {
        val fx = createFixture("add_edit_lainnya")
        val viewModelStore = ViewModelStore()
        var vm: ServiceCatalogViewModel? = null
        try {
            val catalogVm = createCatalogViewModel(viewModelStore, fx.repo).also { vm = it }
            catalogVm.openCatalog()
            advanceUntilIdle()

            // T8: Add service with category Lainnya + Keterangan Lainnya = "Cuci Karpet Mobil"
            catalogVm.openAddServiceDialog()
            catalogVm.onServiceCategoryChange(FixedServiceCategory.LAINNYA)
            catalogVm.onServiceOtherNoteChange("Cuci Karpet Mobil")
            catalogVm.onServiceCodeChange("KRM1")
            catalogVm.onServiceNameChange("Layanan Khusus Karpet")
            catalogVm.onServiceUnitChange(ServiceUnitCode.ITEM)
            catalogVm.onServicePricingModeChange(ServicePricingMode.FIXED)
            catalogVm.onServiceBasePriceChange("85000")
            catalogVm.submitServiceForm()
            advanceUntilIdle()

            val snapAfterAdd = catalogVm.uiState.value.snapshot!!
            val created = snapAfterAdd.services.first { it.serviceCode == "KRM1" }
            assertEquals(FixedServiceCategory.LAINNYA, snapAfterAdd.resolveFixedCategory(created.categoryId))
            assertEquals(ServiceUnitCode.ITEM, created.unitCode)
            assertEquals(ServicePricingMode.FIXED, created.pricingMode)
            assertEquals(85_000L, created.basePrice)
            assertEquals("Cuci Karpet Mobil", created.description)

            // Verify DB row directly
            val dbRow = fx.db.serviceDao().getByIdSync(fx.businessId, created.id)!!
            assertEquals("Cuci Karpet Mobil", dbRow.description)

            // T4, T9, T10: Open Edit -> pre-populates Lainnya, Keterangan Lainnya, Unit, Pricing Mode, and button says Simpan Layanan
            catalogVm.openEditServiceDialog(created)
            withInteractiveShell(fx.ownerUser, catalogVm) { inspectWindows, _ ->
                val editTree = inspectWindows()
                assertTrue(editTree.tags.contains("catalog_service_other_note_input"))
                assertTrue(editTree.texts.contains("Keterangan Lainnya"))
                assertTrue(editTree.texts.contains("Cuci Karpet Mobil"))
                assertTrue(editTree.texts.contains("Item"))
                assertTrue(editTree.texts.contains("Harga Tetap"))
                assertTrue(editTree.texts.contains("Simpan Layanan"))
                assertFalse(editTree.texts.contains("Simpan Pelanggan"))
            }

            // Edit Keterangan Lainnya and pricing mode -> save -> verify persistence
            catalogVm.onServiceOtherNoteChange("Cuci Karpet Mobil & Jok")
            catalogVm.onServiceUnitChange(ServiceUnitCode.PCS)
            catalogVm.onServicePricingModeChange(ServicePricingMode.PER_UNIT)
            catalogVm.onServiceBasePriceChange("90000")
            catalogVm.submitServiceForm()
            advanceUntilIdle()

            val updated = catalogVm.uiState.value.snapshot!!.services.first { it.id == created.id }
            assertEquals(FixedServiceCategory.LAINNYA, catalogVm.uiState.value.snapshot!!.resolveFixedCategory(updated.categoryId))
            assertEquals(ServiceUnitCode.PCS, updated.unitCode)
            assertEquals(ServicePricingMode.PER_UNIT, updated.pricingMode)
            assertEquals(90_000L, updated.basePrice)
            assertEquals("Cuci Karpet Mobil & Jok", updated.description)
        } finally {
            cleanupCatalogViewModel(viewModelStore, vm)
            fx.db.close()
            deleteDbFiles(fx.dbName)
        }
    }

    @Test
    fun `t7_14 - Tambah Varian button and variant edit or delete UI actions are removed with zero crashes`() = runTest(testDispatcher) {
        val fx = createFixture("no_variants_ui")
        val viewModelStore = ViewModelStore()
        var vm: ServiceCatalogViewModel? = null
        try {
            val catalogVm = createCatalogViewModel(viewModelStore, fx.repo).also { vm = it }
            catalogVm.openCatalog()
            advanceUntilIdle()

            // Create service and even seed a legacy variant in DB to ensure card still renders safely without variant UI controls
            catalogVm.openAddServiceDialog()
            catalogVm.onServiceCategoryChange(FixedServiceCategory.KILOAN)
            catalogVm.onServiceCodeChange("KLO1")
            catalogVm.onServiceNameChange("Cuci Setrika Kiloan")
            catalogVm.onServiceUnitChange(ServiceUnitCode.KG)
            catalogVm.onServicePricingModeChange(ServicePricingMode.PER_WEIGHT)
            catalogVm.onServiceBasePriceChange("8000")
            catalogVm.submitServiceForm()
            advanceUntilIdle()

            val service = catalogVm.uiState.value.snapshot!!.services.single()
            fx.db.serviceVariantDao().insertSync(
                ServiceVariantEntity(
                    id = "legacy-var-1",
                    businessId = fx.businessId,
                    serviceId = service.id,
                    variantCode = "EXP",
                    name = "Express",
                    pricingMode = VariantPricingMode.FIXED_PRICE.name,
                    fixedPrice = 12_000L,
                    adjustmentType = null,
                    adjustmentValue = null,
                    minimumWeightGrams = 1000L,
                    minimumFee = null,
                    weightRoundingMode = WeightRoundingMode.NONE.name,
                    weightRoundingIncrementGrams = null,
                    estimatedDurationMinutes = null,
                    cutoffTime = null,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = 2000L,
                    updatedAt = 2000L
                )
            )
            catalogVm.refreshCatalog()
            advanceUntilIdle()

            withInteractiveShell(fx.ownerUser, catalogVm) { inspectWindows, _ ->
                val screenTree = inspectWindows()
                assertTrue(screenTree.tags.contains("service_catalog_screen"))
                assertTrue(screenTree.tags.contains("catalog_service_card_${service.id}"))
                // T7: No Tambah Varian button, no variant rows, no VariantFormDialog
                assertFalse(screenTree.tags.contains("catalog_add_variant_${service.id}"))
                assertFalse(screenTree.tags.contains("catalog_variant_row_legacy-var-1"))
                assertFalse(screenTree.tags.contains("catalog_variant_form_dialog"))
                assertFalse(screenTree.texts.contains("Tambah Varian"))
                assertFalse(screenTree.texts.any { it.startsWith("Varian (") })
                assertNull(ShadowDialog.getLatestDialog())
            }
        } finally {
            cleanupCatalogViewModel(viewModelStore, vm)
            fx.db.close()
            deleteDbFiles(fx.dbName)
        }
    }

    @Test
    fun `t11_12_13 - legacy data, historical orders, order selection simulator, and subtotal or total calculations remain intact`() = runTest(testDispatcher) {
        val fx = createFixture("legacy_orders_pricing")
        val viewModelStore = ViewModelStore()
        var vm: ServiceCatalogViewModel? = null
        try {
            val now = fx.clock.addAndGet(1000L)
            // Seed legacy category, legacy service, legacy customer, and historical order + order_item snapshots
            fx.db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "leg-cat-custom",
                    businessId = fx.businessId,
                    name = "Perawatan Khusus",
                    code = "CUST_CARE",
                    description = null,
                    sortOrder = 99,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            fx.db.serviceDao().insertSync(
                ServiceEntity(
                    id = "leg-svc-1",
                    businessId = fx.businessId,
                    categoryId = "leg-cat-custom",
                    serviceCode = "LEG01",
                    name = "Cuci Stroller",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 45_000L,
                    estimatedDurationMinutes = 1440,
                    description = "Stroller lipat kecil",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            fx.db.customerDao().insertSync(
                CustomerEntity(
                    id = "cust-hist-1",
                    businessId = fx.businessId,
                    customerNumber = "PEL-00001",
                    name = "Ibu Ani",
                    normalizedName = "ibu ani",
                    phone = "08123450000",
                    normalizedPhone = "08123450000",
                    address = "Jl. Anggrek",
                    notes = null,
                    status = CatalogStatus.ACTIVE.name,
                    creditLimitAmount = 0L,
                    createdAt = now,
                    updatedAt = now
                )
            )
            // Insert historical order and order_item snapshot referencing leg-svc-1
            fx.db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO orders (
                    id, business_id, customer_id, order_number, idempotency_key,
                    payload_hash, order_status, payment_status, subtotal, discount_total,
                    additional_fee_total, grand_total, estimated_completion_at, actual_completed_at,
                    handed_over_at, notes, created_by_user_id, created_at, updated_at
                ) VALUES (
                    'ord-hist-1', ?, 'cust-hist-1', 'ORD-00001', 'idem-hist-1',
                    '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef',
                    'HANDED_OVER', 'PAID', 90000, 0,
                    5000, 95000, NULL, ?,
                    ?, 'Catatan historis', ?, ?, ?
                )
                """.trimIndent(),
                arrayOf<Any>(fx.businessId, now, now, fx.ownerId, now, now)
            )
            fx.db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO order_items (
                    id, business_id, order_id, service_id,
                    service_name_snapshot, service_code_snapshot, unit_code_snapshot,
                    variant_id, variant_name_snapshot, quantity,
                    actual_weight_grams, billable_weight_grams, unit_price,
                    base_price_snapshot, pricing_formula_snapshot, line_subtotal,
                    line_discount, line_additional_fee, line_total, created_at
                ) VALUES (
                    'oi-hist-1', ?, 'ord-hist-1', 'leg-svc-1',
                    'Cuci Stroller', 'LEG01', 'PCS',
                    NULL, NULL, 2,
                    NULL, NULL, 45000,
                    45000, 'PER_UNIT', 90000,
                    0, 0, 90000, ?
                )
                """.trimIndent(),
                arrayOf<Any>(fx.businessId, now)
            )

            // T11: Legacy service and historical order remain readable
            val catalogVm = createCatalogViewModel(viewModelStore, fx.repo).also { vm = it }
            catalogVm.openCatalog()
            advanceUntilIdle()

            val snapshot = catalogVm.uiState.value.snapshot!!
            val legacySvc = snapshot.services.first { it.id == "leg-svc-1" }
            assertEquals(FixedServiceCategory.LAINNYA, snapshot.resolveFixedCategory(legacySvc.categoryId))
            assertEquals("Stroller lipat kecil", legacySvc.description)
            assertEquals(1, fx.db.orderReferenceDao().countOrderItemsForServiceSync(fx.businessId, "leg-svc-1"))

            // Edit legacy service -> Keterangan Lainnya shows "Stroller lipat kecil" and historical FK is preserved
            catalogVm.openEditServiceDialog(legacySvc)
            assertEquals("Stroller lipat kecil", catalogVm.uiState.value.serviceForm.otherCategoryNote)
            catalogVm.onServiceBasePriceChange("50000")
            catalogVm.submitServiceForm()
            advanceUntilIdle()

            val updatedLegacyDb = fx.db.serviceDao().getByIdSync(fx.businessId, "leg-svc-1")!!
            assertEquals("leg-cat-custom", updatedLegacyDb.categoryId)
            assertEquals(50_000L, updatedLegacyDb.basePrice)

            // Verify historical order_items snapshot price was NOT mutated when catalog price updated
            fx.db.openHelper.readableDatabase.query(
                "SELECT unit_price, base_price_snapshot, line_subtotal, line_total FROM order_items WHERE id = 'oi-hist-1'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(45_000L, cursor.getLong(0))
                assertEquals(45_000L, cursor.getLong(1))
                assertEquals(90_000L, cursor.getLong(2))
                assertEquals(90_000L, cursor.getLong(3))
            }

            // T12 & T13: Order/Simulator service selection & subtotal/total calculation unchanged
            catalogVm.openAddServiceDialog()
            catalogVm.onServiceCategoryChange(FixedServiceCategory.KILOAN)
            catalogVm.onServiceCodeChange("KLO2")
            catalogVm.onServiceNameChange("Cuci Kering")
            catalogVm.onServiceUnitChange(ServiceUnitCode.KG)
            catalogVm.onServicePricingModeChange(ServicePricingMode.PER_WEIGHT)
            catalogVm.onServiceBasePriceChange("7000")
            catalogVm.submitServiceForm()
            advanceUntilIdle()

            val kiloanSvc = catalogVm.uiState.value.snapshot!!.services.first { it.serviceCode == "KLO2" }
            catalogVm.selectTab(ServiceCatalogTab.SIMULATOR)
            catalogVm.selectSimulatorService(kiloanSvc.id)
            catalogVm.onSimulatorWeightKgChange("2,5")
            advanceUntilIdle()
            assertEquals(17_500L, catalogVm.uiState.value.simulator.breakdown!!.finalTotal)

            // Select legacy PCS service in simulator (qty = 3 * 50.000 + order fee 5.000 = 155.000)
            val orderFee = ServiceAdditionalFee(
                id = "fee-order-1",
                businessId = fx.businessId,
                serviceId = null,
                feeCode = "ANT",
                name = "Antar Jemput",
                applicabilityScope = FeeApplicabilityScope.ORDER,
                calculationType = FeeCalculationType.FIXED,
                amount = 5_000L,
                percentageBasisPoints = null,
                isOptional = true,
                applicationMode = FeeApplicationMode.MANUAL,
                description = null,
                status = CatalogStatus.ACTIVE
            )
            val calc = ServicePricingCalculator.calculatePreview(
                ServicePricingCalculator.PricePreviewInput(
                    service = catalogVm.uiState.value.snapshot!!.services.first { it.id == "leg-svc-1" },
                    variant = null,
                    quantity = 3L,
                    actualWeightGrams = null,
                    selectedOrderFees = listOf(orderFee)
                )
            )
            assertEquals(150_000L, calc.lineSubtotalAfterVariant)
            assertEquals(155_000L, calc.finalTotal)

            // Also verify Orders destination renders without crashing
            val ordersController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            var ordersComposeView: ComposeView? = null
            try {
                val activity = ordersController.get()
                val composeView = ComposeView(activity).also { ordersComposeView = it }
                composeView.setContent {
                    LaundryManagementTheme {
                        LaundryAppShell(
                            selectedDestination = MainDestination.PESANAN,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash SVC002"),
                            selectedOrderFilter = OrderFilter.ALL,
                            onSelectOrderFilter = {},
                            onOpenOrdersWithFilter = {},
                            customerSearchQuery = "",
                            onCustomerSearchQueryChange = {},
                            activeUser = fx.ownerUser,
                            serviceCatalogUiState = catalogVm.uiState.value,
                            serviceCatalogUiActions = buildActions(catalogVm)
                        )
                    }
                }
                activity.setContentView(composeView)
                stepFrames()
                assertNotNull(findRootForTest(composeView))
            } finally {
                dismissShowingDialogs()
                ordersComposeView?.disposeComposition()
                ordersController.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        } finally {
            cleanupCatalogViewModel(viewModelStore, vm)
            fx.db.close()
            deleteDbFiles(fx.dbName)
        }
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun withInteractiveShell(
        activeUser: User,
        vm: ServiceCatalogViewModel,
        block: (
            inspectWindows: () -> RenderedTree,
            clickTagInWindows: (String) -> Unit
        ) -> Unit
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var shellComposeView: ComposeView? = null
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity).also { shellComposeView = it }
            val actions = buildActions(vm)
            composeView.setContent {
                val catalogState by vm.uiState.collectAsState()
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.LAINNYA,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash SVC002"),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser,
                        serviceCatalogUiState = catalogState,
                        serviceCatalogUiActions = actions
                    )
                }
            }
            activity.setContentView(composeView)
            stepFrames()

            val inspectWindows: () -> RenderedTree = {
                stepFrames()
                val tags = mutableSetOf<String>()
                val texts = mutableSetOf<String>()
                WindowInspector.getGlobalWindowViews().forEach { windowView ->
                    findAllRootsForTest(windowView).forEach { root ->
                        collectTagsAndTexts(root.semanticsOwner.unmergedRootSemanticsNode, tags, texts)
                    }
                }
                RenderedTree(tags, texts)
            }

            val clickTagInWindows: (String) -> Unit = { tag ->
                stepFrames()
                var targetNode: SemanticsNode? = null
                WindowInspector.getGlobalWindowViews().forEach { windowView ->
                    if (targetNode == null) {
                        findAllRootsForTest(windowView).forEach { root ->
                            if (targetNode == null) {
                                targetNode = findNodeByTag(root.semanticsOwner.unmergedRootSemanticsNode, tag)
                            }
                        }
                    }
                }
                assertNotNull("Expected clickable node with testTag=$tag", targetNode)
                val onClick = targetNode!!.config.getOrNull(SemanticsActions.OnClick)
                assertNotNull("Expected OnClick semantics action on testTag=$tag", onClick)
                onClick!!.action!!.invoke()
                stepFrames()
            }

            block(inspectWindows, clickTagInWindows)
        } finally {
            dismissShowingDialogs()
            shellComposeView?.disposeComposition()
            stepFrames(2)
            controller.pause().stop().destroy()
            testScheduler.advanceUntilIdle()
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

    private fun buildActions(vm: ServiceCatalogViewModel): ServiceCatalogUiActions {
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

    private fun findAllRootsForTest(view: View): List<RootForTest> {
        val roots = mutableListOf<RootForTest>()
        if (view is RootForTest) roots.add(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                roots.addAll(findAllRootsForTest(view.getChildAt(index)))
            }
        }
        return roots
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

    private fun collectTagsAndTexts(
        node: SemanticsNode,
        tagsOut: MutableSet<String>,
        textsOut: MutableSet<String>
    ) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tagsOut.add(it) }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
            textsOut.add(annotated.text)
        }
        node.config.getOrNull(SemanticsProperties.EditableText)?.let { editable ->
            textsOut.add(editable.text)
        }
        node.children.forEach { child -> collectTagsAndTexts(child, tagsOut, textsOut) }
    }
}

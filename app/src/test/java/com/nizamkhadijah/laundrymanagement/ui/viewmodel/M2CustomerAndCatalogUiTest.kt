package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.CustomerUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.ServiceCatalogUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class M2CustomerAndCatalogUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        testDispatcher.scheduler.advanceUntilIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Dispatchers.resetMain()
    }

    private fun deleteDbFiles(dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private suspend fun seedUsers(
        db: AppDatabase,
        businessId: String,
        ownerId: String,
        employeeId: String,
        employeePermissions: Set<PermissionCode>
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash UI",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Melati",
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
                displayName = "Nizam Owner",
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
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Kasir Ana",
                phone = "08127770000",
                pinHash = hash.pinHash,
                pinSalt = hash.pinSalt,
                role = UserRole.EMPLOYEE.name,
                status = UserStatus.ACTIVE.name,
                createdAt = 1000L,
                lastLoginAt = null,
                mustChangePin = 0
            )
        )
        employeePermissions.forEach { perm ->
            db.userPermissionDao().upsertPermissionAtomically(
                id = UUID.randomUUID().toString(),
                businessId = businessId,
                userId = employeeId,
                permissionCode = perm.name,
                isAllowed = 1,
                nowUtcMillis = 1000L
            )
        }
        db.registeredDeviceDao().insert(
            RegisteredDeviceEntity(
                id = "dev-$businessId",
                businessId = businessId,
                deviceName = "Tablet Uji",
                deviceType = "TABLET",
                appInstallationId = "inst-$businessId",
                centralDeviceId = null,
                isPrimary = 1,
                status = "ACTIVE",
                registeredAt = 1000L,
                lastSeenAt = 1000L
            )
        )
    }

    private fun buildCustomerActions(
        vm: CustomerManagementViewModel,
        activeUserProvider: () -> User
    ): CustomerUiActions {
        return CustomerUiActions(
            onEnsureLoaded = vm::ensureLoaded,
            onRefresh = vm::refreshCustomers,
            onStatusFilterSelect = vm::onStatusFilterSelected,
            onLoadMore = vm::loadMoreCustomers,
            onSelectCustomer = vm::selectCustomer,
            onCloseDetail = vm::closeCustomerDetail,
            onRetryDetail = vm::retryCustomerDetail,
            onOpenCreateCustomer = { vm.openCreateCustomerDialog(activeUserProvider()) },
            onOpenEditCustomer = vm::openEditCustomerDialog,
            onCustomerFormNameChange = vm::onCustomerFormNameChange,
            onCustomerFormPhoneChange = vm::onCustomerFormPhoneChange,
            onCustomerFormAddressChange = vm::onCustomerFormAddressChange,
            onCustomerFormNotesChange = vm::onCustomerFormNotesChange,
            onCustomerFormCreditModeChange = vm::onCustomerFormCreditModeChange,
            onCustomerFormCreditAmountChange = vm::onCustomerFormCreditAmountChange,
            onCustomerFormCreditReasonChange = vm::onCustomerFormCreditReasonChange,
            onOpenDuplicateCandidate = vm::openDuplicateCandidateProfile,
            onSubmitCustomerForm = vm::submitCustomerForm,
            onDismissCustomerForm = vm::dismissCustomerFormDialog,
            onRequestArchiveOrReactivate = vm::requestArchiveOrReactivate,
            onConfirmStatusChange = vm::confirmStatusChange,
            onDismissStatusConfirm = vm::dismissStatusConfirmDialog,
            onOpenCreditLimitDialog = vm::openCreditLimitDialog,
            onCreditLimitModeChange = vm::onCreditLimitModeChange,
            onCreditLimitAmountChange = vm::onCreditLimitAmountChange,
            onCreditLimitReasonChange = vm::onCreditLimitReasonChange,
            onSubmitCreditLimit = vm::submitCreditLimitChange,
            onDismissCreditLimit = vm::dismissCreditLimitDialog,
            onSelectCrmTab = vm::selectCrmTab,
            onOpenAddNote = vm::openAddNoteDialog,
            onOpenEditNote = vm::openEditNoteDialog,
            onNoteTypeChange = vm::onNoteTypeChange,
            onNoteContentChange = vm::onNoteContentChange,
            onSubmitNote = vm::submitNoteForm,
            onDismissNote = vm::dismissNoteDialog,
            onArchiveNote = vm::archiveNote,
            onDeleteNote = vm::requestDeleteNote,
            onConfirmDeleteNote = vm::confirmDeleteNote,
            onDismissDeleteNote = vm::dismissDeleteNoteDialog,
            onOpenOperationalPreferences = vm::openOperationalPreferencesDialog,
            onSelectAromaPreference = vm::onSelectAromaPreference,
            onToggleWashHandlingPreference = vm::onToggleWashHandlingPreference,
            onSelectFinishingPreference = vm::onSelectFinishingPreference,
            onSpecialNotesPreferenceChange = vm::onSpecialNotesPreferenceChange,
            onSubmitPreference = vm::submitPreferenceForm,
            onDismissPreference = vm::dismissPreferenceDialog,
            onDeletePreference = vm::deletePreference,
            onOpenAddFollowUp = vm::openAddFollowUpDialog,
            onFollowUpTypeChange = vm::onFollowUpTypeChange,
            onFollowUpDescriptionChange = vm::onFollowUpDescriptionChange,
            onFollowUpDuePresetChange = vm::onFollowUpDuePresetChange,
            onFollowUpAssigneeChange = vm::onFollowUpAssigneeChange,
            onSubmitFollowUp = vm::submitFollowUpForm,
            onDismissFollowUp = vm::dismissFollowUpDialog,
            onCompleteFollowUp = vm::completeFollowUp,
            onCancelFollowUp = vm::cancelFollowUp,
            onDismissFeedback = vm::dismissFeedback
        )
    }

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

    @Test
    fun `CustomersScreen renders list, search, detail CRM tabs, OWNER credit limit controls, and employee permission states`() = runTest {
        val dbName = "ui_customers_${UUID.randomUUID()}.db"
        val businessId = "biz-ui-c"
        val ownerId = "own-ui-c"
        val empId = "emp-ui-c"
        val clock = AtomicLong(1_735_710_000_000L)

        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                seedUsers(db, businessId, ownerId, empId, emptySet())
                val sessionStore = ProcessAuthSessionStore()
                sessionStore.markAuthenticated(businessId, ownerId, role = UserRole.OWNER, userSessionId = "s1")
                val repo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { clock.addAndGet(1000L) }
                )
                val vm = CustomerManagementViewModel(repo)

                val ownerUser = User(ownerId, businessId, "Nizam Owner", "08123456789", UserRole.OWNER, UserStatus.ACTIVE, 1000L, null)
                val empUser = User(empId, businessId, "Kasir Ana", "08127770000", UserRole.EMPLOYEE, UserStatus.ACTIVE, 1000L, null)

                // Create customer via VM form + close detail so list is active
                vm.openCreateCustomerDialog(ownerUser)
                vm.onCustomerFormNameChange("Budi Santoso")
                vm.onCustomerFormPhoneChange("0812-3456-7890")
                vm.onCustomerFormAddressChange("Jl. Merpati 10")
                vm.submitCustomerForm()
                advanceUntilIdle()

                val c1 = vm.uiState.value.customers.first()
                assertEquals("PEL-00001", c1.customerNumber)

                vm.closeCustomerDetail()
                advanceUntilIdle()

                val listTree = renderShellTree(
                    destination = MainDestination.PELANGGAN,
                    activeUser = ownerUser,
                    businessName = "Zamira Wash UI",
                    customerState = vm.uiState.value,
                    customerActions = buildCustomerActions(vm) { ownerUser }
                )
                assertTrue(listTree.tags.contains("customers_search_input"))
                assertTrue(listTree.tags.contains("customer_card_${c1.id}"))

                // Open detail & add CRM note -> OWNER sees edit credit limit + M3 notice + saved note
                vm.selectCustomer(c1.id)
                advanceUntilIdle()
                vm.openAddNoteDialog(c1.id)
                vm.onNoteTypeChange(CustomerNoteType.SERVICE)
                vm.onNoteContentChange("Pakaian putih dipisah")
                vm.submitNoteForm()
                advanceUntilIdle()

                val ownerDetailTree = renderShellTree(
                    destination = MainDestination.PELANGGAN,
                    activeUser = ownerUser,
                    businessName = "Zamira Wash UI",
                    customerState = vm.uiState.value,
                    customerActions = buildCustomerActions(vm) { ownerUser }
                )
                assertTrue(ownerDetailTree.tags.contains("customer_detail_screen"))
                assertTrue(ownerDetailTree.tags.contains("customer_detail_edit_credit_limit_button"))
                assertTrue(ownerDetailTree.tags.contains("customer_detail_m3_notice"))
                assertTrue(ownerDetailTree.texts.any { it.contains("Pakaian putih dipisah") })

                // Switch to EMPLOYEE without CUSTOMER_VIEW -> shows permission denied card
                vm.resetForSessionChange()
                sessionStore.markAuthenticated(businessId, empId, role = UserRole.EMPLOYEE, userSessionId = "s2")
                vm.refreshCustomers()
                advanceUntilIdle()

                val deniedTree = renderShellTree(
                    destination = MainDestination.PELANGGAN,
                    activeUser = empUser,
                    businessName = "Zamira Wash UI",
                    customerState = vm.uiState.value,
                    customerActions = buildCustomerActions(vm) { empUser }
                )
                assertTrue(deniedTree.tags.contains("customers_permission_denied_card"))

                // Grant CUSTOMER_VIEW -> employee sees list + detail, but NOT edit credit limit button
                db.userPermissionDao().upsertPermissionAtomically(
                    id = UUID.randomUUID().toString(),
                    businessId = businessId,
                    userId = empId,
                    permissionCode = PermissionCode.CUSTOMER_VIEW.name,
                    isAllowed = 1,
                    nowUtcMillis = clock.addAndGet(1000L)
                )
                vm.refreshCustomers()
                advanceUntilIdle()
                vm.selectCustomer(c1.id)
                advanceUntilIdle()

                val empDetailTree = renderShellTree(
                    destination = MainDestination.PELANGGAN,
                    activeUser = empUser,
                    businessName = "Zamira Wash UI",
                    customerState = vm.uiState.value,
                    customerActions = buildCustomerActions(vm) { empUser }
                )
                assertTrue(empDetailTree.tags.contains("customer_detail_screen"))
                assertFalse(empDetailTree.tags.contains("customer_detail_edit_credit_limit_button"))

                // Session reset clears state cleanly
                vm.resetForSessionChange()
                assertTrue(vm.uiState.value.customers.isEmpty())
                assertNull(vm.uiState.value.selectedCustomerId)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(dbName)
        }
    }

    @Test
    fun `MoreScreen navigates to ServiceCatalogScreen, creates catalog & simulates 2_35 kg pricing cleanly, and enforces employee read-only`() = runTest {
        val dbName = "ui_catalog_${UUID.randomUUID()}.db"
        val businessId = "biz-ui-cat"
        val ownerId = "own-ui-cat"
        val empId = "emp-ui-cat"
        val clock = AtomicLong(1_735_720_000_000L)

        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                seedUsers(db, businessId, ownerId, empId, emptySet())
                val sessionStore = ProcessAuthSessionStore()
                sessionStore.markAuthenticated(businessId, ownerId, role = UserRole.OWNER, userSessionId = "s-own")

                val catVm = ServiceCatalogViewModel(
                    ServiceCatalogRepositoryImpl(
                        database = db,
                        sessionStore = sessionStore,
                        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                        ioDispatcher = testDispatcher,
                        utcTimeProvider = { clock.addAndGet(1000L) }
                    )
                )

                val ownerUser = User(ownerId, businessId, "Nizam Owner", "08123456789", UserRole.OWNER, UserStatus.ACTIVE, 1000L, null)
                val empUser = User(empId, businessId, "Kasir Ana", "08127770000", UserRole.EMPLOYEE, UserStatus.ACTIVE, 1000L, null)

                // Verify MoreScreen exposes Service Catalog entry point and clicking it opens ServiceCatalogScreen
                renderShellTree(
                    destination = MainDestination.LAINNYA,
                    activeUser = ownerUser,
                    businessName = "Zamira Wash Catalog",
                    catalogState = catVm.uiState.value,
                    catalogActions = buildCatalogActions(catVm),
                    onRootInspected = { root ->
                        val catalogBtn = findNodeByTag(root, "more_service_catalog_button")
                        assertNotNull(catalogBtn)
                        catalogBtn!!.config[SemanticsActions.OnClick].action!!.invoke()
                    }
                )
                advanceUntilIdle()
                assertTrue(catVm.uiState.value.isOpen)

                // 6 fixed categories automatically seeded when opening catalog
                val categories = catVm.uiState.value.snapshot!!.categories
                assertEquals(6, categories.size)
                assertEquals(FixedServiceCategory.entries.map { it.displayName }, categories.map { it.name })

                catVm.openAddServiceDialog()
                catVm.onServiceCategoryChange(FixedServiceCategory.KILOAN)
                catVm.onServiceCodeChange("CKG")
                catVm.onServiceNameChange("Cuci Kering Lipat")
                catVm.onServiceUnitChange(ServiceUnitCode.KG)
                catVm.onServicePricingModeChange(ServicePricingMode.PER_WEIGHT)
                catVm.onServiceBasePriceChange("7000")
                catVm.submitServiceForm()
                advanceUntilIdle()

                val service = catVm.uiState.value.snapshot!!.services.single()
                catVm.openAddVariantDialog(service)
                catVm.onVariantCodeChange("EXP")
                catVm.onVariantNameChange("Express")
                catVm.onVariantPricingModeChange(VariantPricingMode.FIXED_PRICE)
                catVm.onVariantFixedPriceChange("10000")
                catVm.onVariantRoundingModeChange(WeightRoundingMode.UP)
                catVm.onVariantRoundingIncrementChange("500")
                catVm.onVariantMinWeightChange("2000")
                catVm.submitVariantForm()
                advanceUntilIdle()

                val variant = catVm.uiState.value.snapshot!!.variantsByServiceId[service.id]!!.single()
                catVm.openAddFeeDialog()
                catVm.onFeeScopeChange(FeeApplicabilityScope.SERVICE_ITEM)
                catVm.onFeeServiceChange(service.id)
                catVm.onFeeCodeChange("PWG")
                catVm.onFeeNameChange("Pewangi Premium")
                catVm.onFeeCalculationTypeChange(FeeCalculationType.FIXED)
                catVm.onFeeAmountChange("2000")
                catVm.onFeeApplicationModeChange(FeeApplicationMode.MANUAL)
                catVm.submitFeeForm()
                advanceUntilIdle()

                val fee = catVm.uiState.value.snapshot!!.additionalFees.single()

                // Switch to Simulator tab and test 2,35 kg rounded UP 500g -> 2,5 kg * Rp 10.000 + Rp 2.000 = Rp 27.000
                catVm.selectTab(ServiceCatalogTab.SIMULATOR)
                catVm.selectSimulatorService(service.id)
                catVm.selectSimulatorVariant(variant.id)
                catVm.onSimulatorWeightKgChange("2,35")
                catVm.toggleSimulatorFee(fee.id)
                advanceUntilIdle()

                assertEquals(27_000L, catVm.uiState.value.simulator.breakdown!!.finalTotal)

                val simTree = renderShellTree(
                    destination = MainDestination.LAINNYA,
                    activeUser = ownerUser,
                    businessName = "Zamira Wash Catalog",
                    catalogState = catVm.uiState.value,
                    catalogActions = buildCatalogActions(catVm),
                    onRootInspected = { root ->
                        val totalNode = findNodeByTag(root, "catalog_sim_total_value")
                        assertNotNull("Expected catalog_sim_total_value node", totalNode)
                        val totalText = totalNode!!.config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { it.text }
                        assertTrue("Expected Rp 27.000 in simulator total, got $totalText", totalText.contains("27.000"))
                    }
                )
                assertTrue(simTree.tags.contains("service_catalog_screen"))
                assertTrue(simTree.tags.contains("catalog_sim_total_value"))

                // Employee without SETTINGS_MANAGE sees read-only notice on Services tab
                catVm.selectTab(ServiceCatalogTab.SERVICES)
                sessionStore.markAuthenticated(businessId, empId, role = UserRole.EMPLOYEE, userSessionId = "s-emp")
                catVm.refreshCatalog()
                advanceUntilIdle()

                val empTree = renderShellTree(
                    destination = MainDestination.LAINNYA,
                    activeUser = empUser,
                    businessName = "Zamira Wash Catalog",
                    catalogState = catVm.uiState.value,
                    catalogActions = buildCatalogActions(catVm)
                )
                assertTrue(empTree.tags.contains("catalog_readonly_notice"))
                assertFalse(empTree.tags.contains("catalog_add_service_button"))
                assertFalse(empTree.tags.contains("catalog_tab_categories"))
                assertFalse(empTree.tags.contains("catalog_add_category_button"))

                // Reset on session change
                catVm.resetForSessionChange()
                assertFalse(catVm.uiState.value.isOpen)
                assertNull(catVm.uiState.value.snapshot)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(dbName)
        }
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun renderShellTree(
        destination: MainDestination,
        activeUser: User,
        businessName: String,
        customerState: CustomerManagementUiState = CustomerManagementUiState(),
        customerActions: CustomerUiActions = CustomerUiActions(),
        catalogState: ServiceCatalogUiState = ServiceCatalogUiState(),
        catalogActions: ServiceCatalogUiActions = ServiceCatalogUiActions(),
        onRootInspected: ((SemanticsNode) -> Unit)? = null
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = destination,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = businessName),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = customerState.query,
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser,
                        customerManagementUiState = customerState,
                        customerUiActions = customerActions,
                        serviceCatalogUiState = catalogState,
                        serviceCatalogUiActions = catalogActions
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            onRootInspected?.invoke(root)
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            controller.pause().stop().destroy()
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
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
        node.children.forEach { child -> collectTagsAndTexts(child, tagsOut, textsOut) }
    }
}

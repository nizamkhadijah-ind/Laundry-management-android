package com.nizamkhadijah.laundrymanagement.data.repository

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
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerPreferenceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.customer.CustomerPreferenceValidator
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.OperationalCustomerPreferences
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.CustomerUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerCrmTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerManagementUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerManagementViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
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
import org.robolectric.shadows.ShadowDialog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class FixM2Crm002OperationalPreferencesTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        ShadowDialog.getLatestDialog()?.dismiss()
        Dispatchers.resetMain()
    }

    private suspend fun createFixture(
        suffix: String
    ): Triple<AppDatabase, CustomerRepositoryImpl, FixtureMeta> {
        val dbName = "fix_crm002_${suffix}_${UUID.randomUUID()}.db"
        val businessId = "biz-crm002-$suffix"
        val ownerId = "owner-crm002-$suffix"
        val deviceId = "dev-crm002-$suffix"
        val clock = AtomicLong(1_735_800_000_000L)

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.constraintCallback)
            .build()

        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash CRM002",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Melati No. 5",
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
        val repo = CustomerRepositoryImpl(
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
        return Triple(db, repo, FixtureMeta(dbName, businessId, ownerId, ownerUser, clock))
    }

    private data class FixtureMeta(
        val dbName: String,
        val businessId: String,
        val ownerId: String,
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
    fun `case 1 2 3 4 5 - saves updates restores and clears all 4 operational preference groups with audit`() = runTest {
        val (db, repo, meta) = createFixture("all_groups")
        try {
            val cust = (repo.createCustomer("Rina Kusuma", "081211122233", "Jl. Mawar", null) as CustomerMutationResult.Success).customer
            val vm = CustomerManagementViewModel(repo)

            // Case 1 & 2 & 4 & 5: Select Aroma, Wash Handling multi-select, Finishing, Special Notes via ViewModel
            vm.selectCustomer(cust.id)
            advanceUntilIdle()
            vm.openOperationalPreferencesDialog(cust.id)
            vm.onSelectAromaPreference(FragrancePreferenceOption.FLORAL)
            vm.onToggleWashHandlingPreference(WashHandlingPreferenceOption.PISAH_WARNA)
            vm.onToggleWashHandlingPreference(WashHandlingPreferenceOption.PENANGANAN_KHUSUS)
            vm.onSelectFinishingPreference(FinishingPreferenceOption.GANTUNG)
            vm.onSpecialNotesPreferenceChange("  Jangan pakai pemutih pada kerah  ")
            vm.submitPreferenceForm()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.preferenceForm.isVisible)

            // Verify canonical rows in SQLite & CustomerPreferenceValidator compatibility
            val storedRows = db.customerPreferenceDao().listByCustomerSync(meta.businessId, cust.id)
                .associateBy { it.preferenceKey }
            assertEquals(4, storedRows.size)

            val aromaRow = storedRows.getValue(OperationalCustomerPreferences.KEY_AROMA_PARFUM)
            assertEquals("Floral", aromaRow.preferenceValue)
            assertEquals(CustomerPreferenceValueType.STRING.name, aromaRow.valueType)

            val washRow = storedRows.getValue(OperationalCustomerPreferences.KEY_PENANGANAN_CUCIAN)
            assertEquals(CustomerPreferenceValueType.JSON.name, washRow.valueType)
            assertTrue(
                CustomerPreferenceValidator.validateAndCanonicalize(
                    washRow.preferenceKey,
                    washRow.preferenceValue,
                    CustomerPreferenceValueType.JSON
                ) is CustomerPreferenceValidator.ValidationResult.Valid
            )
            val parsedJsonArr = JSONArray(washRow.preferenceValue)
            assertEquals(listOf("Pisah warna", "Penanganan khusus"), (0 until parsedJsonArr.length()).map { parsedJsonArr.getString(it) })

            val finishingRow = storedRows.getValue(OperationalCustomerPreferences.KEY_FINISHING)
            assertEquals("Gantung", finishingRow.preferenceValue)
            assertEquals(CustomerPreferenceValueType.STRING.name, finishingRow.valueType)

            val notesRow = storedRows.getValue(OperationalCustomerPreferences.KEY_CATATAN_KHUSUS)
            assertEquals("Jangan pakai pemutih pada kerah", notesRow.preferenceValue)
            assertEquals(CustomerPreferenceValueType.STRING.name, notesRow.valueType)

            // Case 3: Reopen customer detail + edit dialog restores previously saved values
            val freshVm = CustomerManagementViewModel(repo)
            freshVm.selectCustomer(cust.id)
            advanceUntilIdle()
            freshVm.openOperationalPreferencesDialog(cust.id)
            val restoredForm = freshVm.uiState.value.preferenceForm
            assertEquals(FragrancePreferenceOption.FLORAL, restoredForm.aroma)
            assertEquals(
                setOf(WashHandlingPreferenceOption.PISAH_WARNA, WashHandlingPreferenceOption.PENANGANAN_KHUSUS),
                restoredForm.washHandlings
            )
            assertEquals(FinishingPreferenceOption.GANTUNG, restoredForm.finishing)
            assertEquals("Jangan pakai pemutih pada kerah", restoredForm.specialNotes)

            // Update aroma -> Tanpa parfum, toggle wash handlings, finishing -> Lipat, and clear special notes
            freshVm.onSelectAromaPreference(FragrancePreferenceOption.TANPA_PARFUM)
            freshVm.onToggleWashHandlingPreference(WashHandlingPreferenceOption.PISAH_WARNA)
            freshVm.onToggleWashHandlingPreference(WashHandlingPreferenceOption.PISAH_JENIS_KAIN)
            freshVm.onSelectFinishingPreference(FinishingPreferenceOption.LIPAT)
            freshVm.onSpecialNotesPreferenceChange("   ")
            freshVm.submitPreferenceForm()
            advanceUntilIdle()

            val updatedRows = db.customerPreferenceDao().listByCustomerSync(meta.businessId, cust.id)
                .associateBy { it.preferenceKey }
            assertEquals(3, updatedRows.size)
            assertEquals("Tanpa parfum", updatedRows.getValue(OperationalCustomerPreferences.KEY_AROMA_PARFUM).preferenceValue)
            assertEquals("Lipat", updatedRows.getValue(OperationalCustomerPreferences.KEY_FINISHING).preferenceValue)
            val updatedWash = JSONArray(updatedRows.getValue(OperationalCustomerPreferences.KEY_PENANGANAN_CUCIAN).preferenceValue)
            assertEquals(listOf("Pisah jenis kain", "Penanganan khusus"), (0 until updatedWash.length()).map { updatedWash.getString(it) })
            assertNull(updatedRows[OperationalCustomerPreferences.KEY_CATATAN_KHUSUS])

            // Verify A6 audit trail recorded both upserts and deletion of cleared special notes
            val audits = db.auditLogDao().getByBusinessId(meta.businessId, 50)
            assertTrue(audits.any { it.action == AuditAction.CUSTOMER_PREFERENCE_UPSERTED })
            assertTrue(audits.any { it.action == AuditAction.CUSTOMER_PREFERENCE_DELETED && it.beforeData?.contains("catatan_khusus") == true })
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    @Test
    fun `case 6 7 8 - legacy compatibility maps aliases preserves unknown and invalid legacy rows safely`() = runTest {
        val (db, repo, meta) = createFixture("legacy_compat")
        try {
            val cust = (repo.createCustomer("Pak Hendra", "081299988877", null, null) as CustomerMutationResult.Success).customer
            val now = meta.clock.addAndGet(1000L)

            // Seed legacy preferences directly into SQLite:
            // 6. Recognizable aliases: "parfum", "penanganan" (JSON array), "finishing", "special_notes"
            // 7. Unknown key: "suhu_air"
            // 8. Invalid-format legacy rows: "penanganan_cucian" as STRING (non-JSON), "aroma_parfum" with unknown "Vanila"
            val legacyEntities = listOf(
                CustomerPreferenceEntity(
                    id = "leg-aroma-alias",
                    businessId = meta.businessId,
                    customerId = cust.id,
                    preferenceKey = "parfum",
                    preferenceValue = "soft",
                    valueType = CustomerPreferenceValueType.STRING.name,
                    updatedByUserId = meta.ownerId,
                    updatedAt = now
                ),
                CustomerPreferenceEntity(
                    id = "leg-wash-alias",
                    businessId = meta.businessId,
                    customerId = cust.id,
                    preferenceKey = "penanganan",
                    preferenceValue = "[\"pisah warna\",\"penanganan khusus\"]",
                    valueType = CustomerPreferenceValueType.JSON.name,
                    updatedByUserId = meta.ownerId,
                    updatedAt = now
                ),
                CustomerPreferenceEntity(
                    id = "leg-notes-alias",
                    businessId = meta.businessId,
                    customerId = cust.id,
                    preferenceKey = "special_notes",
                    preferenceValue = "Jangan setrika sablon",
                    valueType = CustomerPreferenceValueType.STRING.name,
                    updatedByUserId = meta.ownerId,
                    updatedAt = now
                ),
                CustomerPreferenceEntity(
                    id = "leg-unknown-key",
                    businessId = meta.businessId,
                    customerId = cust.id,
                    preferenceKey = "suhu_air",
                    preferenceValue = "40",
                    valueType = CustomerPreferenceValueType.INTEGER.name,
                    updatedByUserId = meta.ownerId,
                    updatedAt = now
                ),
                CustomerPreferenceEntity(
                    id = "leg-invalid-wash",
                    businessId = meta.businessId,
                    customerId = cust.id,
                    preferenceKey = OperationalCustomerPreferences.KEY_PENANGANAN_CUCIAN,
                    preferenceValue = "bukan_json_array",
                    valueType = CustomerPreferenceValueType.STRING.name,
                    updatedByUserId = meta.ownerId,
                    updatedAt = now
                ),
                CustomerPreferenceEntity(
                    id = "leg-invalid-aroma",
                    businessId = meta.businessId,
                    customerId = cust.id,
                    preferenceKey = OperationalCustomerPreferences.KEY_AROMA_PARFUM,
                    preferenceValue = "Vanila",
                    valueType = CustomerPreferenceValueType.STRING.name,
                    updatedByUserId = meta.ownerId,
                    updatedAt = now
                )
            )
            legacyEntities.forEach { db.customerPreferenceDao().insertSync(it) }

            val vm = CustomerManagementViewModel(repo)
            vm.selectCustomer(cust.id)
            vm.selectCrmTab(CustomerCrmTab.PREFERENCES)
            advanceUntilIdle()

            // Verify NO automatic DB mutation happened on load
            val beforeSaveRows = db.customerPreferenceDao().listByCustomerSync(meta.businessId, cust.id)
            assertEquals(6, beforeSaveRows.size)

            // Parse result: aliases fill aroma & washHandlings & specialNotes, while unknown + invalid canonical entries stay in legacyOtherPreferences
            val detail = vm.uiState.value.selectedDetail!!
            val parsed = OperationalCustomerPreferences.parse(detail.preferences)
            assertEquals(FragrancePreferenceOption.SOFT, parsed.aroma)
            assertEquals(
                setOf(WashHandlingPreferenceOption.PISAH_WARNA, WashHandlingPreferenceOption.PENANGANAN_KHUSUS),
                parsed.washHandlings
            )
            assertEquals("Jangan setrika sablon", parsed.specialNotes)
            assertEquals(3, parsed.legacyOtherPreferences.size)
            assertTrue(parsed.legacyOtherPreferences.any { it.preference.id == "leg-unknown-key" && !it.isInvalidLegacy })
            assertTrue(parsed.legacyOtherPreferences.any { it.preference.id == "leg-invalid-wash" && it.isInvalidLegacy })
            assertTrue(parsed.legacyOtherPreferences.any { it.preference.id == "leg-invalid-aroma" && it.isInvalidLegacy })

            // Render UI and confirm Legacy section + cards render cleanly with zero crash and NO technical edit buttons
            val detailTree = renderCustomerShell(meta.ownerUser, vm)
            assertTrue(detailTree.tags.contains("customer_operational_preferences_card"))
            assertTrue(detailTree.tags.contains("customer_legacy_preferences_section"))
            assertTrue(detailTree.tags.contains("customer_pref_card_leg-unknown-key"))
            assertTrue(detailTree.tags.contains("customer_pref_card_leg-invalid-wash"))
            assertTrue(detailTree.tags.contains("customer_pref_card_leg-invalid-aroma"))
            assertTrue(detailTree.tags.contains("customer_pref_delete_leg-unknown-key"))
            assertFalse(detailTree.tags.contains("customer_pref_edit_leg-unknown-key"))

            // Open edit dialog -> pre-selected aliases
            vm.openOperationalPreferencesDialog(cust.id)
            val dialogForm = vm.uiState.value.preferenceForm
            assertEquals(FragrancePreferenceOption.SOFT, dialogForm.aroma)
            assertEquals(
                setOf(WashHandlingPreferenceOption.PISAH_WARNA, WashHandlingPreferenceOption.PENANGANAN_KHUSUS),
                dialogForm.washHandlings
            )
            assertEquals("Jangan setrika sablon", dialogForm.specialNotes)

            // User saves ONLY Finishing = Lipat while leaving aroma & washHandlings unchanged?
            //Wait: if user clears aroma/washHandlings in dialog to null/empty and sets finishing = Lipat,
            // invalid canonical rows ("aroma_parfum"="Vanila" & "penanganan_cucian"="bukan_json_array") AND "suhu_air" MUST still be preserved!
            vm.onSelectAromaPreference(FragrancePreferenceOption.SOFT) // toggle off -> null
            vm.onToggleWashHandlingPreference(WashHandlingPreferenceOption.PISAH_WARNA) // off
            vm.onToggleWashHandlingPreference(WashHandlingPreferenceOption.PENANGANAN_KHUSUS) // off
            vm.onSelectFinishingPreference(FinishingPreferenceOption.LIPAT)
            vm.submitPreferenceForm()
            advanceUntilIdle()

            val afterSaveRows = db.customerPreferenceDao().listByCustomerSync(meta.businessId, cust.id)
                .associateBy { it.preferenceKey }
            // Preserved: parfum, penanganan, special_notes, suhu_air, invalid penanganan_cucian, invalid aroma_parfum; Added: finishing, catatan_khusus
            assertEquals("40", afterSaveRows["suhu_air"]?.preferenceValue)
            assertEquals("bukan_json_array", afterSaveRows[OperationalCustomerPreferences.KEY_PENANGANAN_CUCIAN]?.preferenceValue)
            assertEquals("Vanila", afterSaveRows[OperationalCustomerPreferences.KEY_AROMA_PARFUM]?.preferenceValue)
            assertEquals("Lipat", afterSaveRows[OperationalCustomerPreferences.KEY_FINISHING]?.preferenceValue)
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    @Test
    fun `case 9 - repeated edits and case variations do not create duplicate canonical preference rows`() = runTest {
        val (db, repo, meta) = createFixture("dedup")
        try {
            val cust = (repo.createCustomer("Dewi Lestari", "081344455566", null, null) as CustomerMutationResult.Success).customer

            // Direct upsert with mixed case & spaces
            val directUpsert = repo.upsertPreference(
                customerId = cust.id,
                key = " Aroma_Parfum ",
                rawValue = "Fresh",
                valueType = CustomerPreferenceValueType.STRING
            )
            assertTrue(directUpsert is CustomerPreferenceMutationResult.Success)

            // Now save operational preferences repeatedly with different Aroma values
            val res1 = repo.saveOperationalPreferences(
                customerId = cust.id,
                aroma = FragrancePreferenceOption.FLORAL,
                washHandlings = setOf(WashHandlingPreferenceOption.PISAH_WARNA),
                finishing = FinishingPreferenceOption.LIPAT,
                specialNotes = "Catatan 1"
            )
            assertTrue(res1 is OperationalPreferencesSaveResult.Success)

            val res2 = repo.saveOperationalPreferences(
                customerId = cust.id,
                aroma = FragrancePreferenceOption.SOFT,
                washHandlings = setOf(WashHandlingPreferenceOption.PISAH_WARNA, WashHandlingPreferenceOption.PISAH_JENIS_KAIN),
                finishing = FinishingPreferenceOption.GANTUNG,
                specialNotes = "Catatan 2"
            )
            assertTrue(res2 is OperationalPreferencesSaveResult.Success)

            val rows = db.customerPreferenceDao().listByCustomerSync(meta.businessId, cust.id)
            assertEquals(4, rows.size)
            assertEquals(1, rows.count { it.preferenceKey.equals("aroma_parfum", ignoreCase = true) })
            assertEquals("aroma_parfum", rows.first { it.preferenceKey.equals("aroma_parfum", ignoreCase = true) }.preferenceKey)
            assertEquals("Soft", rows.first { it.preferenceKey == "aroma_parfum" }.preferenceValue)

            val detail = (repo.getCustomerDetail(cust.id) as CustomerDetailResult.Success).detail
            assertEquals(4, detail.preferences.size)
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    @Test
    fun `case 10 - normal UI flow shows operational chips and never exposes technical key type value fields`() = runTest {
        val (db, repo, meta) = createFixture("ui_flow")
        try {
            val cust = (repo.createCustomer("Sari Indah", "081566677788", null, null) as CustomerMutationResult.Success).customer
            val vm = CustomerManagementViewModel(repo)
            vm.selectCustomer(cust.id)
            vm.selectCrmTab(CustomerCrmTab.PREFERENCES)
            advanceUntilIdle()

            // Click Add/Atur Preferensi button from CustomerDetailScreen
            val screenTree = renderCustomerShell(meta.ownerUser, vm) { root ->
                val addBtn = findNodeByTag(root, "customer_add_pref_button")
                assertNotNull(addBtn)
                addBtn!!.config[SemanticsActions.OnClick].action!!.invoke()
            }
            assertTrue(screenTree.tags.contains("customer_add_pref_button"))
            assertFalse(screenTree.tags.contains("preference_key_input"))
            assertFalse(screenTree.tags.contains("preference_value_input"))
            assertFalse(screenTree.tags.contains("preference_type_string"))
            assertTrue(vm.uiState.value.preferenceForm.isVisible)

            // Render shell while preference dialog is open and inspect dialog window via ShadowDialog
            val dialogCapture = inspectDialogWhileRendered(meta.ownerUser, vm)
            assertTrue(dialogCapture.tags.contains("preference_form_dialog"))
            assertTrue(dialogCapture.tags.contains("pref_aroma_tanpa_parfum"))
            assertTrue(dialogCapture.tags.contains("pref_aroma_fresh"))
            assertTrue(dialogCapture.tags.contains("pref_aroma_floral"))
            assertTrue(dialogCapture.tags.contains("pref_aroma_soft"))
            assertTrue(dialogCapture.tags.contains("pref_wash_pisah_warna"))
            assertTrue(dialogCapture.tags.contains("pref_wash_pisah_jenis_kain"))
            assertTrue(dialogCapture.tags.contains("pref_wash_penanganan_khusus"))
            assertTrue(dialogCapture.tags.contains("pref_finishing_lipat"))
            assertTrue(dialogCapture.tags.contains("pref_finishing_gantung"))
            assertTrue(dialogCapture.tags.contains("preference_form_notes_input"))
            assertTrue(dialogCapture.tags.contains("preference_form_submit_button"))
            assertTrue(dialogCapture.tags.contains("preference_form_cancel_button"))

            // Ensure technical UI fields and raw internal keys do NOT exist anywhere in dialog
            assertFalse(dialogCapture.tags.contains("preference_key_input"))
            assertFalse(dialogCapture.tags.contains("preference_value_input"))
            assertFalse(dialogCapture.tags.contains("preference_type_string"))
            assertFalse(dialogCapture.tags.contains("preference_type_integer"))
            assertFalse(dialogCapture.tags.contains("preference_type_boolean"))
            assertFalse(dialogCapture.tags.contains("preference_type_json"))
            assertFalse(dialogCapture.texts.any { it.contains("aroma_parfum") || it.contains("penanganan_cucian") })
        } finally {
            db.close()
            deleteDbFiles(meta.dbName)
        }
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun buildCustomerActions(
        vm: CustomerManagementViewModel,
        activeUser: User
    ): CustomerUiActions {
        return CustomerUiActions(
            onEnsureLoaded = vm::ensureLoaded,
            onRefresh = vm::refreshCustomers,
            onStatusFilterSelect = vm::onStatusFilterSelected,
            onLoadMore = vm::loadMoreCustomers,
            onSelectCustomer = vm::selectCustomer,
            onCloseDetail = vm::closeCustomerDetail,
            onRetryDetail = vm::retryCustomerDetail,
            onOpenCreateCustomer = { vm.openCreateCustomerDialog(activeUser) },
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

    private fun renderCustomerShell(
        activeUser: User,
        vm: CustomerManagementViewModel,
        onRootInspected: ((SemanticsNode) -> Unit)? = null
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            val actions = buildCustomerActions(vm, activeUser)
            val state = vm.uiState.value
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.PELANGGAN,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash CRM002"),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = state.query,
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser,
                        customerManagementUiState = state,
                        customerUiActions = actions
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
            return RenderedTree(tags, texts)
        } finally {
            ShadowDialog.getLatestDialog()?.dismiss()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun inspectDialogWhileRendered(
        activeUser: User,
        vm: CustomerManagementViewModel
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            val actions = buildCustomerActions(vm, activeUser)
            val state = vm.uiState.value
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.PELANGGAN,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash CRM002"),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = state.query,
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser,
                        customerManagementUiState = state,
                        customerUiActions = actions
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog()
            assertNotNull("Expected preference AlertDialog to be shown", dialog)
            val dialogDecor = dialog!!.window!!.decorView
            val dialogRoot = findRootForTest(dialogDecor)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(dialogRoot, tags, texts)
            return RenderedTree(tags, texts)
        } finally {
            ShadowDialog.getLatestDialog()?.dismiss()
            controller.pause().stop().destroy()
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

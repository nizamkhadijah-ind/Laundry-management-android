package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.M4DomainCTestHarness
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ProductionStageRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.QualityControlRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPage
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.PendingFollowUpListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionDenyReason
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserPermission
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.production.AcceptQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlocker
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlockerType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionQueueResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingResolutionStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckFindingModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckListResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckRecordResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QualityControlRepository
import com.nizamkhadijah.laundrymanagement.domain.production.RecordQualityCheckRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ReopenStageRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ResolveQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderDetailScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.QcFindingActionDialog
import com.nizamkhadijah.laundrymanagement.ui.screens.QcRecordDialog
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.time.Duration
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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
class OrderDetailQualityControlTest {

    private val testDispatcher = StandardTestDispatcher()
    private val baseMillis = E13TestSigningFixture.utcMillis(2025, 4, 15, 10, 0, 0)
    private val biz1Id = "biz-qc-1"
    private val biz2Id = "biz-qc-2"

    private val ownerBiz1 = User(
        id = "owner-qc-1",
        businessId = biz1Id,
        displayName = "Owner Zamira",
        phone = "0811000001",
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = baseMillis,
        lastLoginAt = baseMillis
    )

    private val staffBiz1 = User(
        id = "staff-qc-1",
        businessId = biz1Id,
        displayName = "Staf QC",
        phone = "0811000002",
        role = UserRole.EMPLOYEE,
        status = UserStatus.ACTIVE,
        createdAt = baseMillis,
        lastLoginAt = baseMillis
    )

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        testDispatcher.scheduler.advanceUntilIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
    }

    // ==================== 1. PER-ITEM QC ISOLATION & DISPLAY ====================

    @Test
    fun `qc_1_per_item_status_is_isolated_across_multiple_items_in_same_order`() {
        val detail = sampleOrderDetail("ord-qc-1", "ORD-202504-000501", OrderStatus.IN_PROGRESS)
        val passCheck = sampleQc(
            id = "qc-item1",
            orderId = detail.id,
            orderItemId = "item-1-${detail.id}",
            status = QualityCheckStatus.PASS,
            notes = "Bersih & rapi"
        )
        val openFinding = sampleFinding(
            id = "fnd-item2",
            qcId = "qc-item2",
            code = "NODA-01",
            type = QcFindingType.STAIN,
            severity = QcFindingSeverity.HIGH,
            description = "Noda tinta di kerah",
            status = QcFindingResolutionStatus.OPEN
        )
        val failCheck = sampleQc(
            id = "qc-item2",
            orderId = detail.id,
            orderItemId = "item-2-${detail.id}",
            status = QualityCheckStatus.FAIL,
            notes = "Perlu cuci ulang",
            findings = listOf(openFinding)
        )

        val state = OrderCreationUiState(
            isOrderDetailVisible = true,
            selectedOrderId = detail.id,
            selectedOrderDetail = detail,
            productionOrderStatus = OrderStatus.IN_PROGRESS,
            isQcAvailable = true,
            qualityChecks = listOf(passCheck, failCheck),
            qcDataLoadedForOrderId = detail.id,
            canRecordQc = true,
            canResolveQcFinding = true,
            canAcceptQcFinding = true,
            canConfirmPacking = true
        )

        renderCompose(content = {
            OrderDetailScreen(
                uiState = state,
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            val item1Status = collectAllText(findNodeByTag(root, "order_detail_qc_item_status_item-1-${detail.id}")!!)
            assertTrue(item1Status.any { it.contains("Lulus QC") })
            assertNull(findNodeByTag(root, "order_detail_qc_item_has_findings_item-1-${detail.id}"))

            val item2Status = collectAllText(findNodeByTag(root, "order_detail_qc_item_status_item-2-${detail.id}")!!)
            assertTrue(item2Status.any { it.contains("Tidak Lulus QC") })
            val item2FindingsSummary = collectAllText(findNodeByTag(root, "order_detail_qc_item_findings_summary_item-2-${detail.id}")!!)
            assertTrue(item2FindingsSummary.any { it.contains("Temuan Belum Diselesaikan (1)") })

            val item3Status = collectAllText(findNodeByTag(root, "order_detail_qc_item_status_item-3-${detail.id}")!!)
            assertTrue(item3Status.any { it.contains("Belum Diperiksa") })

            val findingText = collectAllText(findNodeByTag(root, "order_detail_qc_finding_fnd-item2")!!)
            assertTrue(findingText.any { it.contains("Berat") })
            assertTrue(findingText.any { it.contains("Belum Diselesaikan") })
            assertNotNull(findNodeByTag(root, "order_detail_qc_finding_resolve_fnd-item2"))
            assertNotNull(findNodeByTag(root, "order_detail_qc_finding_accept_fnd-item2"))
        }
    }

    // ==================== 2 & 3. RECORDING QC RESULTS + FINDINGS + SEVERITY + PASS RULE ====================

    @Test
    fun `qc_2_3_real_backend_records_pass_and_fail_with_findings_and_blocks_pass_with_findings`() = runTest(testDispatcher) {
        val harness = M4DomainCTestHarness.openInMemory()
        try {
            harness.seedStandardTenants()
            val created = kotlinx.coroutines.runBlocking { harness.createMixedOrder() }
            kotlinx.coroutines.runBlocking { harness.completeAllPreHandoverStages(created.id) }

            val readRepo = OrderReadRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            )
            val permRepo = UserPermissionRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            )
            val stageRepo = ProductionStageRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { harness.clockMillis.get() }
            )
            val qcRepo = QualityControlRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                payloadHasher = harness.payloadHasher,
                ioDispatcher = testDispatcher,
                utcTimeProvider = { harness.clockMillis.get() }
            )
            val vm = createViewModel(
                readRepo = readRepo,
                prodRepo = stageRepo,
                permRepo = permRepo,
                qcRepo = qcRepo
            )
            val ownerUser = ownerBiz1.copy(id = harness.ownerAId, businessId = harness.bizAId)
            vm.syncSessionContext(ownerUser)
            vm.openOrderDetail(created.id)
            advanceUntilIdle()

            val detail = vm.uiState.value.selectedOrderDetail!!
            val item1Id = detail.items[0].id
            val item2Id = detail.items[1].id

            // Try PASS with finding -> must be rejected by backend ValidationFailure & persist 0 QC
            vm.openRecordQcDialog(item1Id)
            vm.selectRecordQcStatus(QualityCheckStatus.PASS)
            vm.addDraftQcFinding()
            val draft0 = vm.uiState.value.qcRecordDialog!!.draftFindings.single()
            vm.updateDraftQcFindingDescription(draft0.draftId, "Tidak boleh ada di PASS")
            vm.submitRecordQc()
            advanceUntilIdle()

            assertNotNull(vm.uiState.value.qcRecordDialog)
            assertNotNull(vm.uiState.value.qcRecordDialog?.validationError)
            assertTrue(vm.uiState.value.qualityChecks.isEmpty())

            // Switch to FAIL with 2 findings (LOW + HIGH) -> must persist & reload
            vm.selectRecordQcStatus(QualityCheckStatus.FAIL)
            vm.updateRecordQcNotes("Perlu perbaikan noda & kancing")
            vm.updateDraftQcFindingSeverity(draft0.draftId, QcFindingSeverity.HIGH)
            vm.updateDraftQcFindingType(draft0.draftId, QcFindingType.STAIN)
            vm.updateDraftQcFindingDescription(draft0.draftId, "Noda masih terlihat")
            vm.addDraftQcFinding()
            val draft1 = vm.uiState.value.qcRecordDialog!!.draftFindings[1]
            vm.updateDraftQcFindingSeverity(draft1.draftId, QcFindingSeverity.LOW)
            vm.updateDraftQcFindingType(draft1.draftId, QcFindingType.DAMAGE)
            vm.updateDraftQcFindingDescription(draft1.draftId, "Benang lepas")
            vm.submitRecordQc()
            advanceUntilIdle()

            assertNull(vm.uiState.value.qcRecordDialog)
            val checksAfterItem1Fail = vm.uiState.value.qualityChecks
            assertEquals(1, checksAfterItem1Fail.size)
            assertEquals(item1Id, checksAfterItem1Fail[0].orderItemId)
            assertEquals(QualityCheckStatus.FAIL, checksAfterItem1Fail[0].checkStatus)
            assertEquals(2, checksAfterItem1Fail[0].findings.size)
            assertTrue(checksAfterItem1Fail[0].findings.all { it.resolutionStatus == QcFindingResolutionStatus.OPEN })

            // Record PASS on item 2 -> item 1 stays FAIL, item 2 is PASS
            vm.openRecordQcDialog(item2Id)
            vm.selectRecordQcStatus(QualityCheckStatus.PASS)
            vm.updateRecordQcNotes("Jaket bersih sempurna")
            vm.submitRecordQc()
            advanceUntilIdle()

            val allChecks = vm.uiState.value.qualityChecks
            assertEquals(2, allChecks.size)
            assertEquals(QualityCheckStatus.FAIL, allChecks.last { it.orderItemId == item1Id }.checkStatus)
            assertEquals(QualityCheckStatus.PASS, allChecks.last { it.orderItemId == item2Id }.checkStatus)
        } finally {
            harness.close()
        }
    }

    // ==================== 4, 5 & 6. RESOLVE/ACCEPT FINDINGS, FAILED QC NOT PASSED, PACKING GATE ====================

    @Test
    fun `qc_4_5_6_resolve_and_owner_accept_findings_enforce_backend_packing_gate_strictly`() = runTest(testDispatcher) {
        val harness = M4DomainCTestHarness.openInMemory()
        try {
            harness.seedStandardTenants()
            val created = kotlinx.coroutines.runBlocking { harness.createMixedOrder() }
            kotlinx.coroutines.runBlocking { harness.completeAllPreHandoverStages(created.id) }

            val readRepo = OrderReadRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            )
            val permRepo = UserPermissionRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            )
            val stageRepo = ProductionStageRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { harness.clockMillis.get() }
            )
            val qcRepo = QualityControlRepositoryImpl(
                database = harness.db,
                sessionStore = harness.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                payloadHasher = harness.payloadHasher,
                ioDispatcher = testDispatcher,
                utcTimeProvider = { harness.clockMillis.get() }
            )
            val staffUser = staffBiz1.copy(id = harness.productionEmpId, businessId = harness.bizAId)
            val ownerUser = ownerBiz1.copy(id = harness.ownerAId, businessId = harness.bizAId)

            // 1. Staff records FAIL with 2 findings on item 1 and PASS on item 2
            harness.switchToProductionEmployee()
            val staffVm = createViewModel(readRepo, stageRepo, permRepo = permRepo, qcRepo = qcRepo)
            staffVm.syncSessionContext(staffUser)
            staffVm.openOrderDetail(created.id)
            advanceUntilIdle()

            val item1Id = staffVm.uiState.value.selectedOrderDetail!!.items[0].id
            val item2Id = staffVm.uiState.value.selectedOrderDetail!!.items[1].id

            staffVm.openRecordQcDialog(item1Id)
            staffVm.selectRecordQcStatus(QualityCheckStatus.FAIL)
            staffVm.addDraftQcFinding()
            val d1 = staffVm.uiState.value.qcRecordDialog!!.draftFindings[0]
            staffVm.updateDraftQcFindingDescription(d1.draftId, "Noda ringan")
            staffVm.addDraftQcFinding()
            val d2 = staffVm.uiState.value.qcRecordDialog!!.draftFindings[1]
            staffVm.updateDraftQcFindingDescription(d2.draftId, "Bau apek")
            staffVm.submitRecordQc()
            advanceUntilIdle()

            staffVm.openRecordQcDialog(item2Id)
            staffVm.selectRecordQcStatus(QualityCheckStatus.PASS)
            staffVm.submitRecordQc()
            advanceUntilIdle()

            val findings = staffVm.uiState.value.qualityChecks.first { it.orderItemId == item1Id }.findings
            assertEquals(2, findings.size)

            // Staff tries confirmPackingReady -> blocked by OPEN_QC_FINDINGS & UNRESOLVED_QC_FAIL
            staffVm.confirmPackingReady()
            advanceUntilIdle()
            assertTrue(staffVm.uiState.value.packingGateBlockers.any { it.type == PackingGateBlockerType.OPEN_QC_FINDINGS })
            assertTrue(staffVm.uiState.value.packingGateBlockers.any { it.type == PackingGateBlockerType.UNRESOLVED_QC_FAIL })
            assertEquals(OrderStatus.IN_PROGRESS, staffVm.uiState.value.productionOrderStatus)
            // Failed QC stays FAIL even after pressing confirmPackingReady!
            assertEquals(QualityCheckStatus.FAIL, staffVm.uiState.value.qualityChecks.last { it.orderItemId == item1Id }.checkStatus)

            // Staff tries to resolve finding #1 with blank notes -> ValidationFailure keeps dialog open
            staffVm.openResolveFindingDialog(item1Id, findings[0])
            staffVm.updateFindingActionNotes("   ")
            staffVm.submitFindingAction()
            advanceUntilIdle()
            assertNotNull(staffVm.uiState.value.qcFindingActionDialog?.validationError)

            // Staff resolves finding #1 with valid notes -> RESOLVED
            staffVm.updateFindingActionNotes("Dibilas ulang dan bersih")
            staffVm.submitFindingAction()
            advanceUntilIdle()
            assertNull(staffVm.uiState.value.qcFindingActionDialog)
            val f1Updated = staffVm.uiState.value.qualityChecks.flatMap { it.findings }.first { it.id == findings[0].id }
            assertEquals(QcFindingResolutionStatus.RESOLVED, f1Updated.resolutionStatus)
            assertFalse(staffVm.uiState.value.canAcceptQcFinding)

            // Staff still blocked by OPEN finding #2
            staffVm.confirmPackingReady()
            advanceUntilIdle()
            assertTrue(staffVm.uiState.value.packingGateBlockers.any { it.type == PackingGateBlockerType.OPEN_QC_FINDINGS })
            assertEquals(OrderStatus.IN_PROGRESS, staffVm.uiState.value.productionOrderStatus)

            // Switch to Owner -> Owner accepts finding #2 (ACCEPTED)
            harness.switchToOwnerA()
            val ownerVm = createViewModel(readRepo, stageRepo, permRepo = permRepo, qcRepo = qcRepo)
            ownerVm.syncSessionContext(ownerUser)
            ownerVm.openOrderDetail(created.id)
            advanceUntilIdle()
            assertTrue(ownerVm.uiState.value.canAcceptQcFinding)

            val openF2 = ownerVm.uiState.value.qualityChecks.flatMap { it.findings }.first { it.id == findings[1].id }
            ownerVm.openAcceptFindingDialog(item1Id, openF2)
            ownerVm.updateFindingActionNotes("Pelanggan setuju risiko noda samar")
            ownerVm.submitFindingAction()
            advanceUntilIdle()
            val f2Updated = ownerVm.uiState.value.qualityChecks.flatMap { it.findings }.first { it.id == findings[1].id }
            assertEquals(QcFindingResolutionStatus.ACCEPTED, f2Updated.resolutionStatus)

            // Note: f1 is RESOLVED (not ACCEPTED) on a FAIL QC without rework or follow-up PASS ->
            // backend gate STILL rejects with UNRESOLVED_QC_FAIL! Verify UI honors backend rule strictly.
            ownerVm.confirmPackingReady()
            advanceUntilIdle()
            assertTrue(ownerVm.uiState.value.packingGateBlockers.any { it.type == PackingGateBlockerType.UNRESOLVED_QC_FAIL })
            assertEquals(OrderStatus.IN_PROGRESS, ownerVm.uiState.value.productionOrderStatus)

            // Now record follow-up PASS QC on item 1 -> confirmPackingReady succeeds!
            ownerVm.openRecordQcDialog(item1Id)
            ownerVm.selectRecordQcStatus(QualityCheckStatus.PASS)
            ownerVm.updateRecordQcNotes("Lulus pemeriksaan ulang")
            ownerVm.submitRecordQc()
            advanceUntilIdle()

            ownerVm.confirmPackingReady()
            advanceUntilIdle()
            assertNotNull(ownerVm.uiState.value.lastConfirmedPackingResult)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, ownerVm.uiState.value.productionOrderStatus)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, ownerVm.uiState.value.selectedOrderDetail?.orderStatus)
            assertTrue(ownerVm.uiState.value.packingGateBlockers.isEmpty())
        } finally {
            harness.close()
        }
    }

    // ==================== 7. PERMISSIONS & AUTHORIZATION FAILURES ====================

    @Test
    fun `qc_7_permissions_gate_buttons_and_non_owner_cannot_accept_findings`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-qc-perm", "ORD-202504-000507", OrderStatus.IN_PROGRESS)
        val openFinding = sampleFinding(
            id = "fnd-perm",
            qcId = "qc-perm",
            code = "TMN-01",
            type = QcFindingType.OTHER,
            severity = QcFindingSeverity.MEDIUM,
            description = "Kancing longgar",
            status = QcFindingResolutionStatus.OPEN
        )
        val check = sampleQc(
            id = "qc-perm",
            orderId = detail.id,
            orderItemId = "item-1-${detail.id}",
            status = QualityCheckStatus.FAIL,
            findings = listOf(openFinding)
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { OrderProductionDetailResult.Success(it, OrderStatus.IN_PROGRESS, emptyList(), emptyMap()) }
        )

        // Case A: Employee with only VIEW + RECORD + PACKING_CONFIRM (no ACCEPT_FINDING, not OWNER)
        val staffPerms = FakeUserPermissionRepository(
            allowedCodes = setOf(
                PermissionCode.PRODUCTION_QUEUE_VIEW,
                PermissionCode.PRODUCTION_QC_RECORD,
                PermissionCode.PRODUCTION_PACKING_CONFIRM
            )
        )
        val qcRepo = FakeQualityControlRepository(listHandler = { QualityCheckListResult.Success(listOf(check)) })
        val vmStaff = createViewModel(readRepo, prodRepo, permRepo = staffPerms, qcRepo = qcRepo)
        vmStaff.syncSessionContext(staffBiz1)
        vmStaff.openOrderDetail(detail.id)
        advanceUntilIdle()

        assertTrue(vmStaff.uiState.value.canRecordQc)
        assertTrue(vmStaff.uiState.value.canResolveQcFinding)
        assertFalse(vmStaff.uiState.value.canAcceptQcFinding)
        assertTrue(vmStaff.uiState.value.canConfirmPacking)

        renderCompose(content = {
            OrderDetailScreen(uiState = vmStaff.uiState.value, onBack = {}, onRetry = {})
        }) { root ->
            assertNotNull(findNodeByTag(root, "order_detail_qc_record_button_item-1-${detail.id}"))
            assertNotNull(findNodeByTag(root, "order_detail_qc_finding_resolve_fnd-perm"))
            assertNull(findNodeByTag(root, "order_detail_qc_finding_accept_fnd-perm"))
            assertNotNull(findNodeByTag(root, "order_detail_packing_confirm_button"))
        }

        // Case B: Employee denied PRODUCTION_QUEUE_VIEW -> permission denied state on QC card
        val deniedQcRepo = FakeQualityControlRepository(
            listHandler = {
                QualityCheckListResult.AuthorizationFailure(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    "PERMISSION_DENIED raw internal message"
                )
            }
        )
        val vmDenied = createViewModel(
            readRepo,
            prodRepo,
            permRepo = FakeUserPermissionRepository(emptySet()),
            qcRepo = deniedQcRepo
        )
        vmDenied.syncSessionContext(staffBiz1)
        vmDenied.openOrderDetail(detail.id)
        advanceUntilIdle()
        assertTrue(vmDenied.uiState.value.isQcPermissionDenied)
        assertFalse(vmDenied.uiState.value.qcLoadError!!.contains("PERMISSION_DENIED"))
    }

    // ==================== 8. DOUBLE SUBMIT PREVENTION & IDEMPOTENT RETRY ====================

    @Test
    fun `qc_8_double_submit_blocked_and_safe_retry_preserves_idempotency_key`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-qc-double", "ORD-202504-000508", OrderStatus.IN_PROGRESS)
        val gate = CompletableDeferred<QualityCheckRecordResult>()
        val capturedKeys = mutableListOf<String>()
        var callCount = 0

        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(sampleSummary(detail.id, detail.orderNumber))) },
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { OrderProductionDetailResult.Success(it, OrderStatus.IN_PROGRESS, emptyList(), emptyMap()) }
        )
        val permRepo = FakeUserPermissionRepository(
            allowedCodes = setOf(
                PermissionCode.PRODUCTION_QUEUE_VIEW,
                PermissionCode.PRODUCTION_QC_RECORD,
                PermissionCode.PRODUCTION_PACKING_CONFIRM
            )
        )
        val qcRepo = FakeQualityControlRepository(
            listHandler = { QualityCheckListResult.Success(emptyList()) },
            recordHandler = { req ->
                callCount++
                capturedKeys.add(req.idempotencyKey)
                gate.await()
            }
        )

        val vm = createViewModel(readRepo, prodRepo, permRepo = permRepo, qcRepo = qcRepo)
        vm.syncSessionContext(ownerBiz1)
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()

        vm.openRecordQcDialog("item-1-${detail.id}")
        vm.selectRecordQcStatus(QualityCheckStatus.PASS)
        val keyUsed = vm.uiState.value.qcRecordDialog!!.idempotencyKey

        // Rapid double submit while first call is in flight -> only 1 repo call
        vm.submitRecordQc()
        vm.submitRecordQc()
        advanceUntilIdle()
        assertEquals(1, callCount)
        assertTrue(vm.uiState.value.isQcSubmitting)

        // Fail first attempt with DatabaseError -> retry must reuse exact same idempotencyKey
        gate.complete(QualityCheckRecordResult.DatabaseError("DB lock"))
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isQcSubmitting)
        assertNotNull(vm.uiState.value.lastFailedQcAction)
        assertNotNull(vm.uiState.value.qcRecordDialog?.validationError)

        val replayCheck = sampleQc(
            id = "qc-replay",
            orderId = detail.id,
            orderItemId = "item-1-${detail.id}",
            status = QualityCheckStatus.PASS
        )
        qcRepo.recordHandler = { req ->
            callCount++
            capturedKeys.add(req.idempotencyKey)
            QualityCheckRecordResult.IdempotentReplay(replayCheck)
        }
        qcRepo.listHandler = { QualityCheckListResult.Success(listOf(replayCheck)) }

        vm.retryFailedQcAction()
        advanceUntilIdle()

        assertEquals(2, callCount)
        assertEquals(keyUsed, capturedKeys[0])
        assertEquals(keyUsed, capturedKeys[1])
        assertNull(vm.uiState.value.qcRecordDialog)
        assertEquals(1, vm.uiState.value.qualityChecks.size)
    }

    // ==================== 9. ERROR HANDLING, CONCURRENCY & STALE PROTECTION ====================

    @Test
    fun `qc_9_handles_not_found_state_conflict_database_error_and_stale_cancellation`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-qc-err", "ORD-202504-000509", OrderStatus.IN_PROGRESS)
        val finding = sampleFinding(
            id = "fnd-err",
            qcId = "qc-err",
            code = "TMN-ERR",
            type = QcFindingType.STAIN,
            severity = QcFindingSeverity.MEDIUM,
            description = "Noda",
            status = QcFindingResolutionStatus.OPEN
        )
        val check = sampleQc("qc-err", detail.id, "item-1-${detail.id}", QualityCheckStatus.FAIL, findings = listOf(finding))
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { OrderProductionDetailResult.Success(it, OrderStatus.IN_PROGRESS, emptyList(), emptyMap()) }
        )
        val permRepo = FakeUserPermissionRepository(
            allowedCodes = setOf(
                PermissionCode.PRODUCTION_QUEUE_VIEW,
                PermissionCode.PRODUCTION_QC_RECORD,
                PermissionCode.PRODUCTION_QC_ACCEPT_FINDING,
                PermissionCode.PRODUCTION_PACKING_CONFIRM
            )
        )
        val listDeferred = CompletableDeferred<QualityCheckListResult>()
        val qcRepo = FakeQualityControlRepository(
            listHandler = { listDeferred.await() },
            resolveHandler = { QcFindingMutationResult.NotFound },
            acceptHandler = { QcFindingMutationResult.StateConflict("Temuan sudah CLOSED") }
        )

        val vm = createViewModel(readRepo, prodRepo, permRepo = permRepo, qcRepo = qcRepo)
        vm.syncSessionContext(ownerBiz1)

        // Open and immediately close before load finishes -> stale result must be ignored!
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()
        vm.closeOrderDetail()
        listDeferred.complete(QualityCheckListResult.Success(listOf(check)))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isOrderDetailVisible)
        assertTrue(vm.uiState.value.qualityChecks.isEmpty())

        // Cross-business tenant data must be rejected
        qcRepo.listHandler = {
            QualityCheckListResult.Success(
                listOf(check.copy(businessId = biz2Id))
            )
        }
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.qualityChecks.isEmpty())

        // Load valid data then test NotFound & StateConflict on findings
        qcRepo.listHandler = { QualityCheckListResult.Success(listOf(check)) }
        vm.retryOrderQualityControl()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.qualityChecks.size)

        vm.openResolveFindingDialog("item-1-${detail.id}", finding)
        vm.updateFindingActionNotes("Coba selesaikan")
        vm.submitFindingAction()
        advanceUntilIdle()
        assertNull(vm.uiState.value.qcFindingActionDialog)
        assertTrue(vm.uiState.value.qcActionError!!.contains("tidak ditemukan", ignoreCase = true))

        vm.openAcceptFindingDialog("item-1-${detail.id}", finding)
        vm.updateFindingActionNotes("Coba terima")
        vm.submitFindingAction()
        advanceUntilIdle()
        assertNull(vm.uiState.value.qcFindingActionDialog)
        assertTrue(vm.uiState.value.qcActionError!!.contains("CLOSED"))
    }

    // ==================== 10. END-TO-END UI + ORDER NUMBER bodySmall TYPOGRAPHY ====================

    @Test
    fun `qc_10_end_to_end_ui_renders_all_qc_statuses_packing_ready_and_bodySmall_order_number`() {
        val summary = sampleSummary("ord-qc-ui", "ORD-202504-000510", OrderStatus.IN_PROGRESS)
        val detail = sampleOrderDetail(summary.id, summary.orderNumber, OrderStatus.IN_PROGRESS)
        val finding = sampleFinding(
            id = "fnd-ui-1",
            qcId = "qc-ui-2",
            code = "WRN-01",
            type = QcFindingType.COLOR,
            severity = QcFindingSeverity.MEDIUM,
            description = "Warna sedikit pudar",
            status = QcFindingResolutionStatus.OPEN
        )
        var checks = listOf(
            sampleQc("qc-ui-1", detail.id, "item-1-${detail.id}", QualityCheckStatus.PASS),
            sampleQc("qc-ui-2", detail.id, "item-2-${detail.id}", QualityCheckStatus.FAIL, findings = listOf(finding))
        )
        var orderStatus = OrderStatus.IN_PROGRESS

        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary.copy(orderStatus = orderStatus))) },
            detailHandler = { OrderDetailResult.Success(detail.copy(orderStatus = orderStatus)) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { OrderProductionDetailResult.Success(it, orderStatus, emptyList(), emptyMap()) }
        )
        val permRepo = FakeUserPermissionRepository(
            allowedCodes = setOf(
                PermissionCode.PRODUCTION_QUEUE_VIEW,
                PermissionCode.PRODUCTION_QC_RECORD,
                PermissionCode.PRODUCTION_QC_ACCEPT_FINDING,
                PermissionCode.PRODUCTION_PACKING_CONFIRM
            )
        )
        val qcRepo = FakeQualityControlRepository(
            listHandler = { QualityCheckListResult.Success(checks) },
            confirmHandler = {
                orderStatus = OrderStatus.READY_FOR_HANDOVER
                PackingConfirmationResult.Confirmed(
                    orderId = detail.id,
                    previousOrderStatus = OrderStatus.IN_PROGRESS,
                    newOrderStatus = OrderStatus.READY_FOR_HANDOVER,
                    confirmedAtUtcMillis = baseMillis + 50_000L
                )
            }
        )

        withAppShell(readRepo = readRepo, prodRepo = prodRepo, permRepo = permRepo, qcRepo = qcRepo) { _, composeView, _, _ ->
            val listRoot = getUnmergedRoot(composeView)
            val listOrderNum = findNodeByTag(listRoot, "orders_list_item_order_number_${summary.id}")!!
            val listAnnotated = listOrderNum.config[SemanticsProperties.Text].single()
            assertTrue(listAnnotated.spanStyles.isEmpty())
            val listLayout = getTextLayoutResult(listOrderNum)
            assertEquals(11.sp, listLayout.layoutInput.style.fontSize)
            assertEquals(FontWeight.Normal, listLayout.layoutInput.style.fontWeight)

            // Open detail
            clickNode(listRoot, "orders_list_item_${summary.id}")
            idleCompose(composeView)

            val detailRoot = getUnmergedRoot(composeView)
            val detailOrderNum = findNodeByTag(detailRoot, "order_detail_order_number")!!
            val detailLayout = getTextLayoutResult(detailOrderNum)
            assertEquals(11.sp, detailLayout.layoutInput.style.fontSize)
            assertEquals(FontWeight.Normal, detailLayout.layoutInput.style.fontWeight)

            // Check QC card + scroll down to Packing card
            assertNotNull(findNodeByTag(detailRoot, "order_detail_qc_card"))
            val scrollTarget = findNodeByTag(detailRoot, "order_detail_screen")!!
            val scrollToIndex = scrollTarget.config.getOrNull(SemanticsActions.ScrollToIndex)
            if (scrollToIndex != null) {
                assertTrue(scrollToIndex.action?.invoke(5) == true)
                idleCompose(composeView)
            }

            val packingRoot = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(packingRoot, "order_detail_packing_card"))
            val packingBadgeBefore = collectAllText(findNodeByTag(packingRoot, "order_detail_packing_ready_badge")!!)
            assertTrue(packingBadgeBefore.any { it.contains("Belum Siap Packing") })

            // Trigger packing confirm -> transitions to Siap untuk Packing
            clickNode(packingRoot, "order_detail_packing_confirm_button")
            idleCompose(composeView)

            val afterRoot = getUnmergedRoot(composeView)
            val packingBadgeAfter = collectAllText(findNodeByTag(afterRoot, "order_detail_packing_ready_badge")!!)
            assertTrue(packingBadgeAfter.any { it.contains("Siap untuk Packing") })
        }
    }

    @Test
    fun `qc_11_ui_dialogs_render_and_trigger_record_qc_and_finding_action_callbacks`() {
        var selectedStatus: QualityCheckStatus? = null
        var addedFinding = false
        var submittedRecord = false
        val draft = QcDraftFindingUiState(
            draftId = "draft-ui-1",
            findingCode = "NODA-01",
            findingType = QcFindingType.STAIN,
            severity = QcFindingSeverity.HIGH,
            description = "Noda membandel"
        )
        renderCompose(content = {
            QcRecordDialog(
                dialog = QcRecordDialogState(
                    orderId = "ord-ui",
                    orderItemId = "item-ui",
                    itemIndex = 1,
                    itemTitle = "Cuci Jas",
                    itemSubtitle = "1 Pcs",
                    idempotencyKey = "idem-ui",
                    checkStatus = QualityCheckStatus.FAIL,
                    draftFindings = listOf(draft),
                    validationError = "Contoh error validasi"
                ),
                isSubmitting = false,
                onDismiss = {},
                onSelectStatus = { selectedStatus = it },
                onNotesChange = {},
                onAddFinding = { addedFinding = true },
                onRemoveFinding = {},
                onUpdateFindingCode = { _, _ -> },
                onUpdateFindingType = { _, _ -> },
                onUpdateFindingSeverity = { _, _ -> },
                onUpdateFindingDescription = { _, _ -> },
                onRegenerateIdempotencyKey = {},
                onSubmit = { submittedRecord = true }
            )
        }) { _ ->
            val dialogDecor = ShadowDialog.getLatestDialog()!!.window!!.decorView
            val root = findRootForTest(dialogDecor)!!.semanticsOwner.unmergedRootSemanticsNode
            assertNotNull(findNodeByTag(root, "qc_record_dialog"))
            assertNotNull(findNodeByTag(root, "qc_record_validation_error"))
            assertNotNull(findNodeByTag(root, "qc_record_draft_finding_draft-ui-1"))
            clickNode(root, "qc_record_status_pass")
            clickNode(root, "qc_record_add_finding_button")
            clickNode(root, "qc_record_submit_button")
            assertEquals(QualityCheckStatus.PASS, selectedStatus)
            assertTrue(addedFinding)
            assertTrue(submittedRecord)
        }

        var submittedAction = false
        renderCompose(content = {
            QcFindingActionDialog(
                dialog = QcFindingActionDialogState(
                    actionType = QcFindingActionType.RESOLVE,
                    orderId = "ord-ui",
                    orderItemId = "item-ui",
                    findingId = "fnd-ui",
                    findingCode = "NODA-01",
                    findingDescription = "Noda membandel",
                    notesInput = "Dicuci ulang",
                    validationError = null
                ),
                isMutating = false,
                onDismiss = {},
                onNotesChange = {},
                onSubmit = { submittedAction = true }
            )
        }) { _ ->
            val dialogDecor = ShadowDialog.getLatestDialog()!!.window!!.decorView
            val root = findRootForTest(dialogDecor)!!.semanticsOwner.unmergedRootSemanticsNode
            assertNotNull(findNodeByTag(root, "qc_finding_action_dialog"))
            clickNode(root, "qc_finding_action_submit_button")
            assertTrue(submittedAction)
        }
    }

    // ==================== HELPERS & FAKES ====================

    private fun createViewModel(
        readRepo: OrderReadRepository,
        prodRepo: ProductionStageRepository?,
        permRepo: UserPermissionRepository? = null,
        qcRepo: QualityControlRepository? = null
    ): OrderCreationViewModel {
        val calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = Rfc8785JcsCanonicalizer()),
            jcsCanonicalizer = Rfc8785JcsCanonicalizer()
        )
        return OrderCreationViewModel(
            customerRepository = StubCustomerRepository(),
            serviceCatalogRepository = StubServiceCatalogRepository(),
            orderCreationCalculator = calculator,
            orderCreationRepository = StubOrderCreationRepository(),
            orderReadRepository = readRepo,
            uuidProvider = { "uuid-qc-test-${UUID.randomUUID()}" },
            productionStageRepository = prodRepo,
            userPermissionRepository = permRepo,
            qualityControlRepository = qcRepo
        )
    }

    private fun withAppShell(
        readRepo: OrderReadRepository,
        prodRepo: ProductionStageRepository,
        permRepo: UserPermissionRepository,
        qcRepo: QualityControlRepository,
        block: (ComponentActivity, ComposeView, AppShellViewModel, OrderCreationViewModel) -> Unit
    ) {
        val appShellVm = AppShellViewModel().apply {
            openOrdersWithFilter(OrderFilter.ALL)
        }
        val orderVm = createViewModel(readRepo, prodRepo, permRepo = permRepo, qcRepo = qcRepo).apply {
            syncSessionContext(ownerBiz1)
        }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                val selectedDestination by appShellVm.selectedDestination.collectAsState()
                val selectedOrderFilter by appShellVm.selectedOrderFilter.collectAsState()
                val customerSearchQuery by appShellVm.customerSearchQuery.collectAsState()
                val orderState by orderVm.uiState.collectAsState()
                val orderActions = remember {
                    OrderCreationUiActions(
                        onEnsureOrdersLoaded = orderVm::ensureOrdersLoaded,
                        onRefreshOrders = orderVm::refreshOrdersList,
                        onOpenOrderDetail = orderVm::openOrderDetail,
                        onCloseOrderDetail = orderVm::closeOrderDetail,
                        onRetryOrderDetail = orderVm::retryOrderDetail,
                        onRetryOrderProductionProgress = orderVm::retryOrderProductionProgress,
                        onStartProductionStage = orderVm::startProductionStage,
                        onCompleteProductionStage = orderVm::completeProductionStage,
                        onRetryFailedProductionStageAction = orderVm::retryFailedProductionStageAction,
                        onDismissProductionActionFeedback = orderVm::dismissProductionActionFeedback,
                        onRetryOrderQualityControl = orderVm::retryOrderQualityControl,
                        onOpenRecordQcDialog = orderVm::openRecordQcDialog,
                        onDismissRecordQcDialog = orderVm::dismissRecordQcDialog,
                        onSelectRecordQcStatus = orderVm::selectRecordQcStatus,
                        onUpdateRecordQcNotes = orderVm::updateRecordQcNotes,
                        onAddDraftQcFinding = orderVm::addDraftQcFinding,
                        onRemoveDraftQcFinding = orderVm::removeDraftQcFinding,
                        onUpdateDraftQcFindingCode = orderVm::updateDraftQcFindingCode,
                        onUpdateDraftQcFindingType = orderVm::updateDraftQcFindingType,
                        onUpdateDraftQcFindingSeverity = orderVm::updateDraftQcFindingSeverity,
                        onUpdateDraftQcFindingDescription = orderVm::updateDraftQcFindingDescription,
                        onRegenerateQcIdempotencyKey = orderVm::regenerateQcIdempotencyKey,
                        onSubmitRecordQc = orderVm::submitRecordQc,
                        onOpenResolveFindingDialog = orderVm::openResolveFindingDialog,
                        onOpenAcceptFindingDialog = orderVm::openAcceptFindingDialog,
                        onDismissFindingActionDialog = orderVm::dismissFindingActionDialog,
                        onUpdateFindingActionNotes = orderVm::updateFindingActionNotes,
                        onSubmitFindingAction = orderVm::submitFindingAction,
                        onConfirmPackingReady = orderVm::confirmPackingReady,
                        onRetryFailedQcAction = orderVm::retryFailedQcAction,
                        onDismissQcFeedback = orderVm::dismissQcFeedback
                    )
                }
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = selectedDestination,
                        onSelectDestination = appShellVm::selectDestination,
                        homeUiState = HomeUiState(),
                        selectedOrderFilter = selectedOrderFilter,
                        onSelectOrderFilter = appShellVm::selectOrderFilter,
                        onOpenOrdersWithFilter = appShellVm::openOrdersWithFilter,
                        customerSearchQuery = customerSearchQuery,
                        onCustomerSearchQueryChange = appShellVm::updateCustomerSearchQuery,
                        activeUser = ownerBiz1,
                        orderCreationUiState = orderState,
                        orderCreationUiActions = orderActions
                    )
                }
            }
            activity.setContentView(composeView)
            idleCompose(composeView)
            block(activity, composeView, appShellVm, orderVm)
        } finally {
            controller.pause().stop().destroy()
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun renderCompose(
        content: @androidx.compose.runtime.Composable () -> Unit,
        block: (SemanticsNode) -> Unit
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme { content() }
            }
            activity.setContentView(composeView)
            idleCompose(composeView)
            block(getUnmergedRoot(composeView))
        } finally {
            controller.pause().stop().destroy()
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun getUnmergedRoot(composeView: ComposeView): SemanticsNode =
        findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode

    private fun idleCompose(composeView: ComposeView) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        Snapshot.sendApplyNotifications()
        testDispatcher.scheduler.advanceUntilIdle()
        looper.idle()
        repeat(6) {
            Snapshot.sendApplyNotifications()
            testDispatcher.scheduler.advanceUntilIdle()
            looper.idleFor(Duration.ofMillis(16))
            looper.idle()
        }
        composeView.requestLayout()
        Snapshot.sendApplyNotifications()
        testDispatcher.scheduler.advanceUntilIdle()
        looper.idleFor(Duration.ofMillis(16))
        looper.idle()
        if (composeView.width > 0 && composeView.height > 0) {
            repeat(2) {
                forceLayoutRecursively(composeView)
                composeView.measure(
                    View.MeasureSpec.makeMeasureSpec(composeView.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(composeView.height, View.MeasureSpec.EXACTLY)
                )
                composeView.layout(composeView.left, composeView.top, composeView.right, composeView.bottom)
                looper.idle()
            }
        }
    }

    private fun forceLayoutRecursively(view: View) {
        view.forceLayout()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                forceLayoutRecursively(view.getChildAt(index))
            }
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

    private fun clickNode(root: SemanticsNode, tag: String) {
        val node = findNodeByTag(root, tag)
            ?: error("SemanticsNode with tag '$tag' not found")
        val action = node.config.getOrNull(SemanticsActions.OnClick)
            ?: error("SemanticsNode '$tag' has no OnClick action")
        assertTrue("Click action returned false for '$tag'", action.action?.invoke() == true)
    }

    private fun collectAllText(node: SemanticsNode): List<String> {
        val out = mutableListOf<String>()
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out.add(it) }
        node.children.forEach { out.addAll(collectAllText(it)) }
        return out
    }

    private fun getTextLayoutResult(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("SemanticsNode has no GetTextLayoutResult action")
        assertTrue(action.action?.invoke(results) == true)
        return results.single()
    }

    private fun sampleSummary(
        id: String,
        orderNumber: String,
        status: OrderStatus = OrderStatus.IN_PROGRESS
    ): OrderSummaryItem = OrderSummaryItem(
        id = id,
        businessId = biz1Id,
        customerId = "cust-1",
        customerName = "Siti Aminah",
        customerNumber = "PEL-00001",
        orderNumber = orderNumber,
        orderStatus = status,
        paymentStatus = PaymentStatus.UNPAID,
        itemCount = 3,
        subtotal = 100_000L,
        discountTotal = 0L,
        additionalFeeTotal = 0L,
        grandTotal = 100_000L,
        notes = null,
        createdAt = baseMillis
    )

    private fun sampleOrderDetail(
        id: String,
        orderNumber: String,
        orderStatus: OrderStatus = OrderStatus.IN_PROGRESS
    ): OrderDetail = OrderDetail(
        id = id,
        businessId = biz1Id,
        orderNumber = orderNumber,
        orderStatus = orderStatus,
        paymentStatus = PaymentStatus.UNPAID,
        createdAt = baseMillis,
        estimatedCompletionAt = null,
        actualCompletedAt = null,
        handedOverAt = null,
        notes = null,
        customerId = "cust-1",
        customerName = "Siti Aminah",
        customerNumber = "PEL-00001",
        subtotal = 100_000L,
        discountTotal = 0L,
        additionalFeeTotal = 0L,
        grandTotal = 100_000L,
        items = listOf(
            OrderDetailItem(
                id = "item-1-$id",
                serviceId = "svc-1",
                serviceNameSnapshot = "Cuci Lipat Kiloan",
                serviceCodeSnapshot = "CUCI_KG",
                unitCodeSnapshot = ServiceUnitCode.KG,
                variantId = null,
                variantNameSnapshot = null,
                quantity = 1,
                actualWeightGrams = 2_500,
                billableWeightGrams = 2_500,
                unitPrice = 12_000L,
                basePriceSnapshot = 12_000L,
                lineSubtotal = 30_000L,
                lineDiscount = 0L,
                lineAdditionalFee = 0L,
                lineTotal = 30_000L,
                createdAt = baseMillis
            ),
            OrderDetailItem(
                id = "item-2-$id",
                serviceId = "svc-2",
                serviceNameSnapshot = "Bed Cover",
                serviceCodeSnapshot = "BED_COVER",
                unitCodeSnapshot = ServiceUnitCode.PCS,
                variantId = null,
                variantNameSnapshot = null,
                quantity = 2,
                actualWeightGrams = null,
                billableWeightGrams = null,
                unitPrice = 25_000L,
                basePriceSnapshot = 25_000L,
                lineSubtotal = 50_000L,
                lineDiscount = 0L,
                lineAdditionalFee = 0L,
                lineTotal = 50_000L,
                createdAt = baseMillis
            ),
            OrderDetailItem(
                id = "item-3-$id",
                serviceId = "svc-3",
                serviceNameSnapshot = "Cuci Jas",
                serviceCodeSnapshot = "CUCI_JAS",
                unitCodeSnapshot = ServiceUnitCode.PCS,
                variantId = null,
                variantNameSnapshot = null,
                quantity = 1,
                actualWeightGrams = null,
                billableWeightGrams = null,
                unitPrice = 20_000L,
                basePriceSnapshot = 20_000L,
                lineSubtotal = 20_000L,
                lineDiscount = 0L,
                lineAdditionalFee = 0L,
                lineTotal = 20_000L,
                createdAt = baseMillis
            )
        ),
        adjustments = emptyList()
    )

    private fun sampleQc(
        id: String,
        orderId: String,
        orderItemId: String,
        status: QualityCheckStatus,
        notes: String? = null,
        attempt: Long = 1L,
        findings: List<QualityCheckFindingModel> = emptyList()
    ): QualityCheckModel = QualityCheckModel(
        id = id,
        businessId = biz1Id,
        orderId = orderId,
        orderItemId = orderItemId,
        idempotencyKey = "idem-$id",
        payloadHash = "hash-$id",
        attemptNumber = attempt,
        checkStatus = status,
        checkedByUserId = ownerBiz1.id,
        checkedAt = baseMillis + attempt * 1_000L,
        notes = notes,
        createdAt = baseMillis + attempt * 1_000L,
        findings = findings
    )

    private fun sampleFinding(
        id: String,
        qcId: String,
        code: String,
        type: QcFindingType,
        severity: QcFindingSeverity,
        description: String,
        status: QcFindingResolutionStatus,
        resolutionNotes: String? = null
    ): QualityCheckFindingModel = QualityCheckFindingModel(
        id = id,
        businessId = biz1Id,
        qualityCheckId = qcId,
        findingCode = code,
        findingType = type,
        description = description,
        severity = severity,
        resolutionStatus = status,
        resolutionNotes = resolutionNotes,
        resolvedByUserId = if (status == QcFindingResolutionStatus.OPEN) null else ownerBiz1.id,
        resolvedAt = if (status == QcFindingResolutionStatus.OPEN) null else baseMillis + 5_000L,
        createdAt = baseMillis + 1_000L
    )

    private class FakeQualityControlRepository(
        var listHandler: suspend (String) -> QualityCheckListResult = { QualityCheckListResult.Success(emptyList()) },
        var recordHandler: suspend (RecordQualityCheckRequest) -> QualityCheckRecordResult = {
            QualityCheckRecordResult.DatabaseError("Unconfigured")
        },
        var resolveHandler: suspend (ResolveQcFindingRequest) -> QcFindingMutationResult = {
            QcFindingMutationResult.NotFound
        },
        var acceptHandler: suspend (AcceptQcFindingRequest) -> QcFindingMutationResult = {
            QcFindingMutationResult.NotFound
        },
        var confirmHandler: suspend (String) -> PackingConfirmationResult = {
            PackingConfirmationResult.GateRejected(emptyList(), "Unconfigured")
        }
    ) : QualityControlRepository {
        override suspend fun recordQualityCheck(request: RecordQualityCheckRequest): QualityCheckRecordResult =
            recordHandler(request)

        override suspend fun listQualityChecksForOrder(orderId: String): QualityCheckListResult =
            listHandler(orderId)

        override suspend fun listQualityChecksForOrderItem(orderItemId: String): QualityCheckListResult =
            listHandler(orderItemId)

        override suspend fun resolveFinding(request: ResolveQcFindingRequest): QcFindingMutationResult =
            resolveHandler(request)

        override suspend fun acceptFinding(request: AcceptQcFindingRequest): QcFindingMutationResult =
            acceptHandler(request)

        override suspend fun confirmPackingReady(orderId: String): PackingConfirmationResult =
            confirmHandler(orderId)
    }

    private class FakeProductionStageRepository(
        var detailHandler: suspend (String) -> OrderProductionDetailResult = { OrderProductionDetailResult.NotFound }
    ) : ProductionStageRepository {
        override suspend fun listProductionQueue(
            statusFilter: OrderItemStageStatus?,
            stageCodeFilter: String?,
            limit: Int,
            offset: Int
        ): ProductionQueueResult = error("Unused")

        override suspend fun getOrderProductionDetail(orderId: String): OrderProductionDetailResult =
            detailHandler(orderId)

        override suspend fun startStage(request: StageTransitionRequest): StageTransitionResult = error("Unused")
        override suspend fun completeStage(request: StageTransitionRequest): StageTransitionResult = error("Unused")
        override suspend fun reopenStage(request: ReopenStageRequest): StageTransitionResult = error("Unused")
    }

    private class FakeUserPermissionRepository(
        private val allowedCodes: Set<PermissionCode>
    ) : UserPermissionRepository {
        override suspend fun checkPermission(
            businessId: String,
            userId: String,
            permissionCode: PermissionCode
        ): PermissionCheckResult = if (permissionCode in allowedCodes) {
            PermissionCheckResult.Allowed(permissionCode, UserRole.OWNER)
        } else {
            PermissionCheckResult.Denied(PermissionDenyReason.PERMISSION_NOT_GRANTED)
        }

        override suspend fun checkPermission(
            businessId: String,
            userId: String,
            rawPermissionCode: String
        ): PermissionCheckResult {
            val code = PermissionCode.fromCodeOrNull(rawPermissionCode)
                ?: return PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE)
            return checkPermission(businessId, userId, code)
        }

        override suspend fun setPermission(businessId: String, targetUserId: String, permissionCode: PermissionCode, isAllowed: Boolean): PermissionMutationResult = error("Unused")
        override suspend fun setPermission(businessId: String, targetUserId: String, rawPermissionCode: String, isAllowed: Boolean): PermissionMutationResult = error("Unused")
        override suspend fun revokePermission(businessId: String, targetUserId: String, permissionCode: PermissionCode): PermissionMutationResult = error("Unused")
        override suspend fun revokePermission(businessId: String, targetUserId: String, rawPermissionCode: String): PermissionMutationResult = error("Unused")
        override suspend fun getPermissionsForUser(businessId: String, userId: String): PermissionListResult = error("Unused")
        override fun observePermissionsForUser(businessId: String, userId: String): Flow<List<UserPermission>> = emptyFlow()
    }

    private class FakeOrderReadRepository(
        var listHandler: suspend (Int, Int) -> OrderListResult = { _, _ -> OrderListResult.Success(emptyList()) },
        var detailHandler: suspend (String) -> OrderDetailResult = { OrderDetailResult.OrderNotFound }
    ) : OrderReadRepository {
        override suspend fun listOrders(limit: Int, offset: Int): OrderListResult = listHandler(limit, offset)
        override suspend fun getOrderDetail(orderId: String): OrderDetailResult = detailHandler(orderId)
    }

    private class StubOrderCreationRepository : OrderCreationRepository {
        override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult = error("Unused")
    }

    private class StubCustomerRepository : CustomerRepository {
        override suspend fun listCustomers(query: String, statusFilter: CustomerStatusFilter, page: Int, pageSize: Int): CustomerPageResult =
            CustomerPageResult.Success(CustomerPage(emptyList(), page, pageSize, false, 0))
        override suspend fun getCustomerDetail(customerId: String, includeArchivedNotes: Boolean): CustomerDetailResult = error("Unused")
        override suspend fun findDuplicateCandidates(name: String, phone: String?, excludeCustomerId: String?): CustomerDuplicateCheckResult = error("Unused")
        override suspend fun createCustomer(name: String, phone: String?, address: String?, notes: String?, creditLimitAmount: Long?, creditLimitReason: String?): CustomerMutationResult = error("Unused")
        override suspend fun updateCustomer(customerId: String, name: String, phone: String?, address: String?, notes: String?): CustomerMutationResult = error("Unused")
        override suspend fun archiveCustomer(customerId: String, reason: String?): CustomerMutationResult = error("Unused")
        override suspend fun reactivateCustomer(customerId: String, reason: String?): CustomerMutationResult = error("Unused")
        override suspend fun updateCreditLimit(customerId: String, newCreditLimitAmount: Long?, reason: String): CustomerMutationResult = error("Unused")
        override suspend fun addNote(customerId: String, noteType: CustomerNoteType, content: String): CustomerNoteMutationResult = error("Unused")
        override suspend fun updateNote(noteId: String, noteType: CustomerNoteType, content: String): CustomerNoteMutationResult = error("Unused")
        override suspend fun archiveNote(noteId: String): CustomerNoteMutationResult = error("Unused")
        override suspend fun deleteNote(noteId: String): CustomerNoteMutationResult = error("Unused")
        override suspend fun upsertPreference(customerId: String, key: String, rawValue: String, valueType: CustomerPreferenceValueType): CustomerPreferenceMutationResult = error("Unused")
        override suspend fun saveOperationalPreferences(customerId: String, aroma: FragrancePreferenceOption?, washHandlings: Set<WashHandlingPreferenceOption>, finishing: FinishingPreferenceOption?, specialNotes: String): OperationalPreferencesSaveResult = error("Unused")
        override suspend fun deletePreference(preferenceId: String): CustomerPreferenceDeleteResult = error("Unused")
        override suspend fun createFollowUp(customerId: String, followUpType: CustomerFollowUpType, description: String, dueAt: Long?, assignedUserId: String?): CustomerFollowUpMutationResult = error("Unused")
        override suspend fun completeFollowUp(followUpId: String): CustomerFollowUpMutationResult = error("Unused")
        override suspend fun cancelFollowUp(followUpId: String): CustomerFollowUpMutationResult = error("Unused")
        override suspend fun listPendingFollowUps(limit: Int, offset: Int): PendingFollowUpListResult = error("Unused")
    }

    private class StubServiceCatalogRepository : ServiceCatalogRepository {
        override suspend fun getCatalogSnapshot(): ServiceCatalogQueryResult =
            ServiceCatalogQueryResult.Success(ServiceCatalogSnapshot(emptyList(), emptyList(), emptyMap(), emptyList(), true))
        override suspend fun createService(categoryId: String, serviceCode: String, name: String, unitCode: ServiceUnitCode, pricingMode: ServicePricingMode, basePrice: Long, estimatedDurationMinutes: Int?, description: String?): ServiceMutationResult = error("Unused")
        override suspend fun updateService(serviceId: String, categoryId: String, serviceCode: String, name: String, unitCode: ServiceUnitCode, pricingMode: ServicePricingMode, basePrice: Long, estimatedDurationMinutes: Int?, description: String?): ServiceMutationResult = error("Unused")
        override suspend fun setServiceStatus(serviceId: String, status: CatalogStatus): ServiceMutationResult = error("Unused")
        override suspend fun deleteUnusedService(serviceId: String): CatalogDeleteResult = error("Unused")
        override suspend fun createVariant(serviceId: String, variantCode: String, name: String, pricingMode: VariantPricingMode, fixedPrice: Long?, adjustmentType: VariantAdjustmentType?, adjustmentValue: Long?, minimumWeightGrams: Long?, minimumFee: Long?, weightRoundingMode: WeightRoundingMode, weightRoundingIncrementGrams: Long?, estimatedDurationMinutes: Int?, cutoffTime: String?): ServiceVariantMutationResult = error("Unused")
        override suspend fun updateVariant(variantId: String, variantCode: String, name: String, pricingMode: VariantPricingMode, fixedPrice: Long?, adjustmentType: VariantAdjustmentType?, adjustmentValue: Long?, minimumWeightGrams: Long?, minimumFee: Long?, weightRoundingMode: WeightRoundingMode, weightRoundingIncrementGrams: Long?, estimatedDurationMinutes: Int?, cutoffTime: String?): ServiceVariantMutationResult = error("Unused")
        override suspend fun setVariantStatus(variantId: String, status: CatalogStatus): ServiceVariantMutationResult = error("Unused")
        override suspend fun deleteUnusedVariant(variantId: String): CatalogDeleteResult = error("Unused")
        override suspend fun createAdditionalFee(serviceId: String?, feeCode: String, name: String, applicabilityScope: FeeApplicabilityScope, calculationType: FeeCalculationType, amount: Long?, percentageBasisPoints: Long?, isOptional: Boolean, applicationMode: FeeApplicationMode, description: String?): ServiceAdditionalFeeMutationResult = error("Unused")
        override suspend fun updateAdditionalFee(feeId: String, serviceId: String?, feeCode: String, name: String, applicabilityScope: FeeApplicabilityScope, calculationType: FeeCalculationType, amount: Long?, percentageBasisPoints: Long?, isOptional: Boolean, applicationMode: FeeApplicationMode, description: String?): ServiceAdditionalFeeMutationResult = error("Unused")
        override suspend fun setAdditionalFeeStatus(feeId: String, status: CatalogStatus): ServiceAdditionalFeeMutationResult = error("Unused")
        override suspend fun deleteUnusedAdditionalFee(feeId: String): CatalogDeleteResult = error("Unused")
    }
}

package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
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
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionQueueResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ReopenStageRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderDetailScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import java.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class OrderDetailProductionProgressTest {

    private val testDispatcher = StandardTestDispatcher()
    private val baseMillis = E13TestSigningFixture.utcMillis(2025, 4, 2, 10, 0, 0)
    private val biz1Id = "biz-prod-1"
    private val biz2Id = "biz-prod-2"

    private val ownerBiz1 = User(
        id = "user-own-prod-1",
        businessId = biz1Id,
        displayName = "Owner Satu",
        phone = "08120000111",
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = baseMillis,
        lastLoginAt = baseMillis
    )

    private val ownerBiz2 = User(
        id = "user-own-prod-2",
        businessId = biz2Id,
        displayName = "Owner Dua",
        phone = "08120000222",
        role = UserRole.OWNER,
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

    // ==================== VIEWMODEL TESTS (1..12) ====================

    @Test
    fun `vm_prod_1_loads_production_progress_successfully_without_calling_write_methods`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-1", "ORD-202504-000101")
        val stage1 = sampleStage(id = "stg-1", orderId = "ord-1", orderItemId = "item-1-ord-1", seq = 1, name = "Diterima", status = OrderItemStageStatus.COMPLETED)
        val stage2 = sampleStage(id = "stg-2", orderId = "ord-1", orderItemId = "item-1-ord-1", seq = 2, name = "Pencucian", status = OrderItemStageStatus.IN_PROGRESS)
        val ev1 = sampleEvent(id = "ev-1", stageId = "stg-1", type = ProductionStageEventType.COMPLETED, newStatus = OrderItemStageStatus.COMPLETED, notes = "Dicek bersih", createdAt = baseMillis + 5_000L)

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(
                    orderId = orderId,
                    orderStatus = OrderStatus.IN_PROGRESS,
                    stages = listOf(stage2, stage1),
                    eventsByStageId = mapOf("stg-1" to listOf(ev1))
                )
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-1")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(detail, state.selectedOrderDetail)
        assertFalse(state.isProductionLoading)
        assertNull(state.productionLoadError)
        assertFalse(state.isProductionPermissionDenied)
        assertEquals("ord-1", state.productionDataLoadedForOrderId)
        assertEquals(listOf("stg-1", "stg-2"), state.productionStages.map { it.id })
        assertEquals(listOf(ev1), state.productionEventsByStageId["stg-1"])
        assertEquals(0, prodRepo.writeCalls)
        assertEquals(listOf("ord-1"), prodRepo.requestedOrderIds)
    }

    @Test
    fun `vm_prod_2_stages_keep_distinct_order_item_ids_and_events_sorted_chronologically`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-2", "ORD-202504-000102")
        val item1Stage1 = sampleStage(id = "i1-s1", orderId = "ord-2", orderItemId = "item-1-ord-2", seq = 1, name = "Diterima")
        val item2Stage1 = sampleStage(id = "i2-s1", orderId = "ord-2", orderItemId = "item-2-ord-2", seq = 1, name = "Diterima")
        val item1Stage2 = sampleStage(id = "i1-s2", orderId = "ord-2", orderItemId = "item-1-ord-2", seq = 2, name = "Pengeringan")

        val evEarly = sampleEvent(id = "ev-a", stageId = "i1-s1", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS, notes = "Awal", createdAt = baseMillis + 1_000L)
        val evLate = sampleEvent(id = "ev-b", stageId = "i1-s1", type = ProductionStageEventType.COMPLETED, newStatus = OrderItemStageStatus.COMPLETED, notes = "Akhir", createdAt = baseMillis + 10_000L)
        val evForeignStage = sampleEvent(id = "ev-wrong", stageId = "unknown-stage", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS, notes = "Salah", createdAt = baseMillis)

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(
                    orderId = orderId,
                    orderStatus = OrderStatus.IN_PROGRESS,
                    stages = listOf(item1Stage2, item2Stage1, item1Stage1),
                    eventsByStageId = mapOf(
                        "i1-s1" to listOf(evLate, evEarly),
                        "unknown-stage" to listOf(evForeignStage)
                    )
                )
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-2")
        advanceUntilIdle()

        val state = vm.uiState.value
        val grouped = state.productionStages.groupBy { it.orderItemId }
        assertEquals(listOf("i1-s1", "i1-s2"), grouped["item-1-ord-2"]?.map { it.id })
        assertEquals(listOf("i2-s1"), grouped["item-2-ord-2"]?.map { it.id })
        assertEquals(listOf(evEarly, evLate), state.productionEventsByStageId["i1-s1"])
        assertNull(state.productionEventsByStageId["unknown-stage"])
    }

    @Test
    fun `vm_prod_3_handles_NotFound_safely_with_empty_stages`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-nf", "ORD-202504-000103")
        val prodRepo = FakeProductionStageRepository(detailHandler = { OrderProductionDetailResult.NotFound })
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-nf")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(detail, state.selectedOrderDetail)
        assertFalse(state.isProductionLoading)
        assertFalse(state.isProductionPermissionDenied)
        assertNull(state.productionLoadError)
        assertTrue(state.productionStages.isEmpty())
        assertTrue(state.productionEventsByStageId.isEmpty())
        assertNull(state.productionDataLoadedForOrderId)
    }

    @Test
    fun `vm_prod_4_handles_AuthorizationFailure_explicitly`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-auth", "ORD-202504-000104")
        val prodRepo = FakeProductionStageRepository(
            detailHandler = {
                OrderProductionDetailResult.AuthorizationFailure(
                    reason = ProductionAuthFailureReason.PERMISSION_DENIED,
                    message = "Missing PRODUCTION_QUEUE_VIEW raw trace"
                )
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-auth")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isProductionPermissionDenied)
        assertFalse(state.isProductionLoading)
        assertNotNull(state.productionLoadError)
        assertFalse(state.productionLoadError!!.contains("PRODUCTION_QUEUE_VIEW"))
        assertTrue(state.productionStages.isEmpty())
        assertTrue(state.productionEventsByStageId.isEmpty())
    }

    @Test
    fun `vm_prod_5_handles_DatabaseError_with_safe_ui_message`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-db-err", "ORD-202504-000105")
        val prodRepo = FakeProductionStageRepository(
            detailHandler = {
                OrderProductionDetailResult.DatabaseError(
                    message = "SQLiteException: disk I/O error (code 1034)",
                    cause = IllegalStateException("internal stack")
                )
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-db-err")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isProductionLoading)
        assertFalse(state.isProductionPermissionDenied)
        assertNotNull(state.productionLoadError)
        assertFalse(state.productionLoadError!!.contains("SQLiteException"))
        assertFalse(state.productionLoadError!!.contains("1034"))
        assertTrue(state.productionStages.isEmpty())
    }

    @Test
    fun `vm_prod_6_and_12_retry_recovers_after_failure_without_reloading_or_creating_order_and_keeps_detail`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-retry", "ORD-202504-000106")
        val stage = sampleStage(id = "stg-r1", orderId = "ord-retry", orderItemId = "item-1-ord-retry", seq = 1, name = "Diterima")
        var prodAttempts = 0
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                prodAttempts++
                if (prodAttempts == 1) {
                    OrderProductionDetailResult.DatabaseError("Koneksi basis data gagal")
                } else {
                    OrderProductionDetailResult.Success(
                        orderId = orderId,
                        orderStatus = OrderStatus.IN_PROGRESS,
                        stages = listOf(stage),
                        eventsByStageId = emptyMap()
                    )
                }
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val createRepo = CountingOrderCreationRepository()
        val vm = createViewModel(readRepo, prodRepo, createRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-retry")
        advanceUntilIdle()

        // 12: Order detail remains intact when production loading fails
        val errState = vm.uiState.value
        assertEquals(detail, errState.selectedOrderDetail)
        assertNull(errState.orderDetailError)
        assertNotNull(errState.productionLoadError)
        assertTrue(errState.productionStages.isEmpty())

        // 6: Retry production progress recovers without touching order detail or order creation
        vm.retryOrderProductionProgress()
        advanceUntilIdle()

        val recovered = vm.uiState.value
        assertEquals(detail, recovered.selectedOrderDetail)
        assertNull(recovered.productionLoadError)
        assertEquals(listOf(stage), recovered.productionStages)
        assertEquals("ord-retry", recovered.productionDataLoadedForOrderId)
        assertEquals(2, prodAttempts)
        assertEquals(listOf("ord-retry"), readRepo.requestedDetailIds)
        assertEquals(0, createRepo.createCalls)
    }

    @Test
    fun `vm_prod_7_changing_order_cancels_previous_request_and_clears_previous_stages`() = runTest(testDispatcher) {
        val detailA = sampleOrderDetail("ord-A", "ORD-202504-000107")
        val detailB = sampleOrderDetail("ord-B", "ORD-202504-000108")
        val stageA = sampleStage(id = "stg-A", orderId = "ord-A", orderItemId = "item-1-ord-A", seq = 1, name = "Cuci A")
        val stageB = sampleStage(id = "stg-B", orderId = "ord-B", orderItemId = "item-1-ord-B", seq = 1, name = "Cuci B")
        val slowGate = CompletableDeferred<Unit>()
        var cancelledCount = 0

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                if (orderId == "ord-A") {
                    try {
                        slowGate.await()
                    } catch (e: CancellationException) {
                        cancelledCount++
                        throw e
                    }
                    OrderProductionDetailResult.Success("ord-A", OrderStatus.IN_PROGRESS, listOf(stageA), emptyMap())
                } else {
                    OrderProductionDetailResult.Success("ord-B", OrderStatus.IN_PROGRESS, listOf(stageB), emptyMap())
                }
            }
        )
        val readRepo = FakeOrderReadRepository(
            detailHandler = { id ->
                OrderDetailResult.Success(if (id == "ord-A") detailA else detailB)
            }
        )
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        // Load A while slowGate blocks production
        vm.openOrderDetail("ord-A")
        testDispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.isProductionLoading)

        // Switch immediately to B
        vm.openOrderDetail("ord-B")
        advanceUntilIdle()

        assertEquals(1, cancelledCount)
        assertEquals("ord-B", vm.uiState.value.selectedOrderId)
        assertEquals("ord-B", vm.uiState.value.productionDataLoadedForOrderId)
        assertEquals(listOf(stageB), vm.uiState.value.productionStages)
    }

    @Test
    fun `vm_prod_8_stale_response_for_old_order_never_overwrites_active_order`() = runTest(testDispatcher) {
        val detailA = sampleOrderDetail("ord-stale-A", "ORD-202504-000109")
        val detailB = sampleOrderDetail("ord-active-B", "ORD-202504-000110")
        val stageA = sampleStage(id = "stg-stale-A", orderId = "ord-stale-A", orderItemId = "item-1-ord-stale-A", seq = 1, name = "Tahap Lama A")
        val stageB = sampleStage(id = "stg-active-B", orderId = "ord-active-B", orderItemId = "item-1-ord-active-B", seq = 1, name = "Tahap Baru B")

        val gateA = CompletableDeferred<OrderProductionDetailResult>()
        val gateB = CompletableDeferred<OrderProductionDetailResult>()

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                if (orderId == "ord-stale-A") {
                    try {
                        gateA.await()
                    } catch (_: CancellationException) {
                        // Simulate non-cancellable callback returning late anyway
                        gateA.await()
                    }
                } else {
                    gateB.await()
                }
            }
        )
        val readRepo = FakeOrderReadRepository(
            detailHandler = { id -> OrderDetailResult.Success(if (id == "ord-stale-A") detailA else detailB) }
        )
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-stale-A")
        vm.openOrderDetail("ord-active-B")

        gateB.complete(OrderProductionDetailResult.Success("ord-active-B", OrderStatus.IN_PROGRESS, listOf(stageB), emptyMap()))
        advanceUntilIdle()
        assertEquals(listOf(stageB), vm.uiState.value.productionStages)

        // Late result from A completes after B
        gateA.complete(OrderProductionDetailResult.Success("ord-stale-A", OrderStatus.IN_PROGRESS, listOf(stageA), emptyMap()))
        advanceUntilIdle()

        assertEquals("ord-active-B", vm.uiState.value.selectedOrderId)
        assertEquals("ord-active-B", vm.uiState.value.productionDataLoadedForOrderId)
        assertEquals(listOf(stageB), vm.uiState.value.productionStages)
    }

    @Test
    fun `vm_prod_9_closeOrderDetail_cancels_in_flight_request_and_clears_production_state`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<OrderProductionDetailResult>()
        var cancelled = false
        val prodRepo = FakeProductionStageRepository(
            detailHandler = {
                try {
                    gate.await()
                } catch (e: CancellationException) {
                    cancelled = true
                    throw e
                }
            }
        )
        val readRepo = FakeOrderReadRepository(
            detailHandler = { OrderDetailResult.Success(sampleOrderDetail("ord-close", "ORD-202504-000111")) }
        )
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-close")
        testDispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.isProductionLoading)

        vm.closeOrderDetail()
        advanceUntilIdle()

        assertTrue(cancelled)
        val state = vm.uiState.value
        assertFalse(state.isOrderDetailVisible)
        assertFalse(state.isProductionLoading)
        assertNull(state.productionLoadError)
        assertFalse(state.isProductionPermissionDenied)
        assertNull(state.productionDataLoadedForOrderId)
        assertTrue(state.productionStages.isEmpty())
        assertTrue(state.productionEventsByStageId.isEmpty())
    }

    @Test
    fun `vm_prod_10_session_change_clears_production_state_and_rejects_cross_business_data`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-sess", "ORD-202504-000112")
        val stageBiz1 = sampleStage(id = "stg-b1", businessId = biz1Id, orderId = "ord-sess", orderItemId = "item-1-ord-sess", seq = 1, name = "Cuci")
        val crossBizStage = sampleStage(id = "stg-b2", businessId = biz2Id, orderId = "ord-cross", orderItemId = "item-1-ord-cross", seq = 1, name = "Bocor")

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                if (orderId == "ord-sess") {
                    OrderProductionDetailResult.Success("ord-sess", OrderStatus.IN_PROGRESS, listOf(stageBiz1), emptyMap())
                } else {
                    OrderProductionDetailResult.Success("ord-cross", OrderStatus.IN_PROGRESS, listOf(crossBizStage), emptyMap())
                }
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        // Verify cross-business payload rejected even in Success
        vm.openOrderDetail("ord-cross")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.productionStages.isEmpty())
        assertNull(vm.uiState.value.productionDataLoadedForOrderId)

        // Load valid biz1 production data
        vm.openOrderDetail("ord-sess")
        advanceUntilIdle()
        assertEquals(listOf(stageBiz1), vm.uiState.value.productionStages)

        // Switch session -> clears production state completely
        vm.syncSessionContext(ownerBiz2)
        val afterSwitch = vm.uiState.value
        assertEquals(biz2Id, afterSwitch.activeBusinessId)
        assertTrue(afterSwitch.productionStages.isEmpty())
        assertTrue(afterSwitch.productionEventsByStageId.isEmpty())
        assertFalse(afterSwitch.isProductionLoading)
        assertNull(afterSwitch.productionLoadError)
        assertFalse(afterSwitch.isProductionPermissionDenied)
        assertNull(afterSwitch.productionDataLoadedForOrderId)
    }

    @Test
    fun `vm_prod_11_permission_denied_never_exposes_stale_production_data`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-perm", "ORD-202504-000113")
        val stage = sampleStage(id = "stg-p1", orderId = "ord-perm", orderItemId = "item-1-ord-perm", seq = 1, name = "Cuci")
        var deny = false
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                if (!deny) {
                    OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, listOf(stage), emptyMap())
                } else {
                    OrderProductionDetailResult.AuthorizationFailure(
                        ProductionAuthFailureReason.PERMISSION_DENIED,
                        "Denied"
                    )
                }
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-perm")
        advanceUntilIdle()
        assertEquals(listOf(stage), vm.uiState.value.productionStages)

        deny = true
        vm.retryOrderProductionProgress()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isProductionPermissionDenied)
        assertTrue(vm.uiState.value.productionStages.isEmpty())
        assertTrue(vm.uiState.value.productionEventsByStageId.isEmpty())
        assertNull(vm.uiState.value.productionDataLoadedForOrderId)
    }

    // ==================== UI TESTS (1..10) ====================

    @Test
    fun `ui_prod_1_and_3_production_progress_section_shows_grouped_ordered_stages_and_is_read_only`() {
        val detail = sampleOrderDetail("ord-ui-1", "ORD-202504-000201")
        // Deliberately unsorted in input list; must render ordered by sequenceNumber per orderItemId
        val item1Stage2 = sampleStage(
            id = "stg-1-2",
            orderId = detail.id,
            orderItemId = "item-1-${detail.id}",
            seq = 2,
            name = "Pencucian",
            status = OrderItemStageStatus.IN_PROGRESS,
            startedAt = baseMillis + 60_000L,
            completedAt = null
        )
        val item1Stage1 = sampleStage(
            id = "stg-1-1",
            orderId = detail.id,
            orderItemId = "item-1-${detail.id}",
            seq = 1,
            name = "Diterima",
            status = OrderItemStageStatus.COMPLETED,
            startedAt = baseMillis,
            completedAt = baseMillis + 30_000L
        )
        val item2Stage1 = sampleStage(
            id = "stg-2-1",
            orderId = detail.id,
            orderItemId = "item-2-${detail.id}",
            seq = 1,
            name = "Penyortiran",
            isRequired = false,
            status = OrderItemStageStatus.SKIPPED,
            startedAt = null,
            completedAt = null
        )

        val event1Older = sampleEvent(
            id = "ev-old",
            stageId = "stg-1-2",
            type = ProductionStageEventType.STARTED,
            newStatus = OrderItemStageStatus.IN_PROGRESS,
            notes = "Catatan lama",
            createdAt = baseMillis + 60_000L
        )
        val event1Latest = sampleEvent(
            id = "ev-new",
            stageId = "stg-1-2",
            type = ProductionStageEventType.REOPENED,
            previousStatus = OrderItemStageStatus.COMPLETED,
            newStatus = OrderItemStageStatus.IN_PROGRESS,
            notes = "Perlu bilas ulang",
            createdAt = baseMillis + 120_000L
        )
        val eventItem2 = sampleEvent(
            id = "ev-i2",
            stageId = "stg-2-1",
            type = ProductionStageEventType.SKIPPED,
            newStatus = OrderItemStageStatus.SKIPPED,
            notes = "Langsung kering",
            createdAt = baseMillis + 90_000L
        )

        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail,
                    productionStages = listOf(item1Stage2, item2Stage1, item1Stage1),
                    productionEventsByStageId = mapOf(
                        "stg-1-2" to listOf(event1Latest, event1Older),
                        "stg-2-1" to listOf(eventItem2)
                    ),
                    productionDataLoadedForOrderId = detail.id
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            val section = findNodeByTag(root, "order_detail_production_card")
            assertNotNull(section)
            val sectionText = collectAllText(section!!)
            assertTrue(sectionText.any { it == "Progres Produksi" })

            // Grouped by item
            val item1Group = findNodeByTag(root, "order_detail_production_item_item-1-${detail.id}")!!
            val item2Group = findNodeByTag(root, "order_detail_production_item_item-2-${detail.id}")!!
            val item1Stage1Node = findNodeByTag(item1Group, "order_detail_production_stage_stg-1-1")!!
            val item1Stage2Node = findNodeByTag(item1Group, "order_detail_production_stage_stg-1-2")!!
            assertTrue(
                "Expected sequence 1 stage to appear above sequence 2 stage",
                item1Stage1Node.boundsInRoot.top < item1Stage2Node.boundsInRoot.top
            )

            // Verify item isolation & labels
            val item1Texts = collectAllText(item1Group)
            assertTrue(item1Texts.any { it.contains("Cuci Lipat Kiloan") })
            assertTrue(item1Texts.any { it.contains("1. Diterima") })
            assertTrue(item1Texts.any { it.contains("2. Pencucian") })
            assertTrue(item1Texts.any { it.contains("Perlu bilas ulang") })
            assertFalse(item1Texts.any { it.contains("Langsung kering") })

            val item2Texts = collectAllText(item2Group)
            assertTrue(item2Texts.any { it.contains("Bed Cover") })
            assertTrue(item2Texts.any { it.contains("1. Penyortiran") })
            assertTrue(item2Texts.any { it.contains("Langsung kering") })
            assertFalse(item2Texts.any { it.contains("Perlu bilas ulang") })

            // Stage status & timestamps
            assertTrue(collectAllText(findNodeByTag(root, "order_detail_production_stage_status_stg-1-1")!!).contains("Selesai"))
            assertTrue(collectAllText(findNodeByTag(root, "order_detail_production_stage_status_stg-1-2")!!).contains("Sedang Diproses"))
            assertTrue(collectAllText(findNodeByTag(root, "order_detail_production_stage_status_stg-2-1")!!).contains("Dilewati"))
            assertNotNull(findNodeByTag(root, "order_detail_production_stage_started_stg-1-1"))
            assertNotNull(findNodeByTag(root, "order_detail_production_stage_completed_stg-1-1"))
            assertNotNull(findNodeByTag(root, "order_detail_production_stage_started_stg-1-2"))
            assertNull(findNodeByTag(root, "order_detail_production_stage_completed_stg-1-2"))
            assertTrue(
                collectAllText(findNodeByTag(root, "order_detail_production_stage_started_stg-1-1")!!)
                    .any { it.contains(M2Formatting.formatTimestamp(baseMillis)) }
            )

            // Read-only guarantee: no mutation action buttons
            val allTexts = collectAllText(root)
            assertFalse(allTexts.any { it.equals("Mulai Tahap", ignoreCase = true) })
            assertFalse(allTexts.any { it.equals("Selesai Tahap", ignoreCase = true) })
            assertFalse(allTexts.any { it.equals("Buka Ulang", ignoreCase = true) })
        }
    }

    @Test
    fun `ui_prod_2_loading_state_displays_inside_production_section_while_order_detail_visible`() {
        val detail = sampleOrderDetail("ord-ui-load", "ORD-202504-000202")
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail,
                    isProductionLoading = true
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            assertNotNull(findNodeByTag(root, "order_detail_customer_card"))
            val loadingNode = findNodeByTag(root, "order_detail_production_loading")
            assertNotNull(loadingNode)
            assertTrue(collectAllText(loadingNode!!).any { it.contains("Memuat progres produksi") })
        }
    }

    @Test
    fun `ui_prod_4_empty_state_displays_clearly_when_no_stages_exist`() {
        val detail = sampleOrderDetail("ord-ui-empty", "ORD-202504-000203")
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail,
                    productionStages = emptyList(),
                    isProductionLoading = false,
                    productionLoadError = null,
                    isProductionPermissionDenied = false,
                    productionDataLoadedForOrderId = detail.id
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            val emptyNode = findNodeByTag(root, "order_detail_production_empty")
            assertNotNull(emptyNode)
            assertTrue(collectAllText(emptyNode!!).any { it.contains("Belum Ada Tahapan Produksi") })
        }
    }

    @Test
    fun `ui_prod_5_error_state_offers_retry_button_and_recovers_on_click`() {
        val summary = sampleSummary(id = "ord-ui-err", orderNumber = "ORD-202504-000204")
        val detail = sampleOrderDetail(id = summary.id, orderNumber = summary.orderNumber)
        val stage = sampleStage(id = "stg-rec", orderId = summary.id, orderItemId = "item-1-${summary.id}", seq = 1, name = "Diterima")
        var attempts = 0

        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary)) },
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                attempts++
                if (attempts == 1) {
                    OrderProductionDetailResult.DatabaseError("Error sementara")
                } else {
                    OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, listOf(stage), emptyMap())
                }
            }
        )

        withAppShell(readRepo = readRepo, prodRepo = prodRepo) { _, composeView, _, _ ->
            clickNode(getUnmergedRoot(composeView), "orders_list_item_${summary.id}")
            idleCompose(composeView)

            val rootOnError = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(rootOnError, "order_detail_customer_card"))
            val errorNode = findNodeByTag(rootOnError, "order_detail_production_error")
            assertNotNull(errorNode)
            val retryBtn = findNodeByTag(rootOnError, "order_detail_production_retry_button")
            assertNotNull(retryBtn)
            assertTrue(retryBtn!!.boundsInRoot.height >= 48f)

            clickNode(rootOnError, "order_detail_production_retry_button")
            idleCompose(composeView)

            val rootRecovered = getUnmergedRoot(composeView)
            assertNull(findNodeByTag(rootRecovered, "order_detail_production_error"))
            assertNotNull(findNodeByTag(rootRecovered, "order_detail_production_stage_stg-rec"))
            assertEquals(listOf(summary.id), readRepo.requestedDetailIds)
            assertEquals(2, attempts)
        }
    }

    @Test
    fun `ui_prod_6_permission_denied_renders_access_unavailable_without_stages_or_retry`() {
        val detail = sampleOrderDetail("ord-ui-denied", "ORD-202504-000205")
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail,
                    isProductionPermissionDenied = true,
                    productionLoadError = "Akses progres produksi tidak tersedia untuk akun Anda.",
                    productionStages = emptyList()
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            val deniedNode = findNodeByTag(root, "order_detail_production_permission_denied")
            assertNotNull(deniedNode)
            assertTrue(collectAllText(deniedNode!!).any { it.contains("Akses Tidak Tersedia") })
            assertNull(findNodeByTag(root, "order_detail_production_retry_button"))
            assertNull(findNodeByTag(root, "order_detail_production_error"))
        }
    }

    @Test
    fun `ui_prod_7_back_navigation_still_returns_to_orders_list_after_viewing_production_progress`() {
        val summary = sampleSummary(id = "ord-ui-back", orderNumber = "ORD-202504-000206", status = OrderStatus.IN_PROGRESS)
        val detail = sampleOrderDetail(id = summary.id, orderNumber = summary.orderNumber)
        val stage = sampleStage(id = "stg-back", orderId = summary.id, orderItemId = "item-1-${summary.id}", seq = 1, name = "Pencucian")

        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary)) },
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, listOf(stage), emptyMap())
            }
        )

        withAppShell(readRepo = readRepo, prodRepo = prodRepo, initialFilter = OrderFilter.IN_PROGRESS) { activity, composeView, appShellVm, orderVm ->
            clickNode(getUnmergedRoot(composeView), "orders_list_item_${summary.id}")
            idleCompose(composeView)

            val detailRoot = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(detailRoot, "order_detail_production_stage_stg-back"))

            // System Back closes detail & clears production state, returning to PESANAN list
            activity.onBackPressedDispatcher.onBackPressed()
            idleCompose(composeView)

            val listRoot = getUnmergedRoot(composeView)
            val mergedListRoot = getMergedRoot(composeView)
            assertEquals(MainDestination.PESANAN, appShellVm.selectedDestination.value)
            assertEquals(OrderFilter.IN_PROGRESS, appShellVm.selectedOrderFilter.value)
            assertFalse(orderVm.uiState.value.isOrderDetailVisible)
            assertTrue(orderVm.uiState.value.productionStages.isEmpty())
            assertNull(findNodeByTag(listRoot, "order_detail_screen"))
            assertNotNull(findNodeByTag(listRoot, "orders_list_item_${summary.id}"))
            assertNotNull(findNodeByTag(mergedListRoot, "orders_list_item_${summary.id}"))
        }
    }

    @Test
    fun `ui_prod_8_9_10_order_number_uses_uniform_non_bold_labelSmall_on_list_and_detail_while_other_typography_stays_intact`() {
        val summary = sampleSummary(id = "ord-ui-typo", orderNumber = "ORD-202504-000207")
        val detail = sampleOrderDetail(summary.id, summary.orderNumber)
        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary)) },
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, emptyList(), emptyMap())
            }
        )

        var capturedBodyFontSize = 0.sp
        var capturedBodySmallFontSize = 0.sp
        var capturedHeadlineFontSize = 0.sp
        var capturedTitleFontSize = 0.sp
        var capturedLabelFontSize = 0.sp

        withAppShell(readRepo = readRepo, prodRepo = prodRepo) { _, composeView, _, _ ->
            // 1. Check Orders List card typography
            val listRoot = getUnmergedRoot(composeView)
            val listOrderNumNode = findNodeByTag(listRoot, "orders_list_item_order_number_${summary.id}")
            assertNotNull(listOrderNumNode)
            val listAnnotated = listOrderNumNode!!.config[SemanticsProperties.Text].single()
            assertEquals("ORD-202504-000207", listAnnotated.text)
            assertTrue(
                "Expected uniform Text without spanStyles splits between ORD and digits on list card",
                listAnnotated.spanStyles.isEmpty()
            )
            val listLayout = getTextLayoutResult(listOrderNumNode)
            assertEquals(11.sp, listLayout.layoutInput.style.fontSize)
            assertEquals(FontWeight.Normal, listLayout.layoutInput.style.fontWeight)

            // 2. Open Detail and check Order Detail top bar typography + other elements
            clickNode(listRoot, "orders_list_item_${summary.id}")
            idleCompose(composeView)

            val detailRoot = getUnmergedRoot(composeView)
            val detailOrderNumNode = findNodeByTag(detailRoot, "order_detail_order_number")
            assertNotNull(detailOrderNumNode)
            val detailAnnotated = detailOrderNumNode!!.config[SemanticsProperties.Text].single()
            assertEquals("ORD-202504-000207", detailAnnotated.text)
            assertTrue(
                "Expected uniform Text without spanStyles splits between ORD and digits on detail",
                detailAnnotated.spanStyles.isEmpty()
            )
            val detailLayout = getTextLayoutResult(detailOrderNumNode)
            assertEquals(listLayout.layoutInput.style.fontSize, detailLayout.layoutInput.style.fontSize)
            assertEquals(listLayout.layoutInput.style.fontWeight, detailLayout.layoutInput.style.fontWeight)
            assertEquals(FontWeight.Normal, detailLayout.layoutInput.style.fontWeight)
            assertEquals(11.sp, detailLayout.layoutInput.style.fontSize)

            // Other typography elements remain intact
            val titleLayout = getTextLayoutResult(findNodeByTag(detailRoot, "order_detail_title")!!)
            assertEquals(24.sp, titleLayout.layoutInput.style.fontSize)
            val grandTotalLayout = getTextLayoutResult(findNodeByTag(detailRoot, "order_detail_grand_total")!!)
            assertEquals(24.sp, grandTotalLayout.layoutInput.style.fontSize)
        }

        var capturedLabelSmallFontSize = 0.sp
        renderCompose(content = {
            val t = MaterialTheme.typography
            capturedBodyFontSize = t.bodyMedium.fontSize
            capturedBodySmallFontSize = t.bodySmall.fontSize
            capturedHeadlineFontSize = t.headlineSmall.fontSize
            capturedTitleFontSize = t.titleMedium.fontSize
            capturedLabelFontSize = t.labelMedium.fontSize
            capturedLabelSmallFontSize = t.labelSmall.fontSize
        }) { _ ->
            assertEquals(14.sp, capturedBodyFontSize)
            assertEquals(12.sp, capturedBodySmallFontSize)
            assertEquals(24.sp, capturedHeadlineFontSize)
            assertEquals(16.sp, capturedTitleFontSize)
            assertEquals(12.sp, capturedLabelFontSize)
            assertEquals(11.sp, capturedLabelSmallFontSize)
        }
    }

    // ==================== M5-UI-02B: VIEWMODEL & INTEGRATION TESTS ====================

    @Test
    fun `vm_act_1_startProductionStage_updates_repository_reloads_detail_and_syncs_order_status`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-act-1", "ORD-202504-000301", orderStatus = OrderStatus.RECEIVED)
        val stage1 = sampleStage(id = "stg-a1", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        val stage2 = sampleStage(id = "stg-a2", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 2, name = "Pencucian", status = OrderItemStageStatus.PENDING)
        val startGate = CompletableDeferred<StageTransitionResult>()
        var currentStages = listOf(stage1, stage2)
        var currentOrderStatus = OrderStatus.RECEIVED
        var currentEvents = emptyMap<String, List<ProductionStageEventModel>>()

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, currentOrderStatus, currentStages, currentEvents)
            },
            startHandler = { req ->
                assertEquals("stg-a1", req.orderItemProductionStageId)
                startGate.await()
            }
        )
        val permRepo = FakeUserPermissionRepository(allowed = true)
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo, permRepo = permRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail(detail.id)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canUpdateProductionStage)

        vm.startProductionStage("stg-a1")
        testDispatcher.scheduler.runCurrent()

        // No optimistic mutation before backend returns
        val loadingState = vm.uiState.value
        assertEquals("stg-a1", loadingState.mutatingStageId)
        assertEquals(ProductionStageActionType.START, loadingState.mutatingStageAction)
        assertEquals(OrderItemStageStatus.PENDING, loadingState.productionStages.first { it.id == "stg-a1" }.status)

        // Complete repository write + update DB snapshot for reload
        val updatedStage1 = stage1.copy(status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis + 1_000L, updatedAt = baseMillis + 1_000L)
        val startedEv = sampleEvent(id = "ev-start-1", stageId = "stg-a1", type = ProductionStageEventType.STARTED, previousStatus = OrderItemStageStatus.PENDING, newStatus = OrderItemStageStatus.IN_PROGRESS, createdAt = baseMillis + 1_000L)
        currentStages = listOf(updatedStage1, stage2)
        currentOrderStatus = OrderStatus.IN_PROGRESS
        currentEvents = mapOf("stg-a1" to listOf(startedEv))

        startGate.complete(StageTransitionResult.Success(updatedStage1, startedEv, OrderStatus.IN_PROGRESS))
        advanceUntilIdle()

        val finalState = vm.uiState.value
        assertNull(finalState.mutatingStageId)
        assertNull(finalState.mutatingStageAction)
        assertNull(finalState.productionActionError)
        assertEquals("Tahapan produksi berhasil dimulai.", finalState.productionActionSuccessMessage)
        assertEquals(OrderItemStageStatus.IN_PROGRESS, finalState.productionStages.first { it.id == "stg-a1" }.status)
        assertEquals(OrderStatus.IN_PROGRESS, finalState.productionOrderStatus)
        assertEquals(OrderStatus.IN_PROGRESS, finalState.selectedOrderDetail?.orderStatus)
        assertEquals(listOf(startedEv), finalState.productionEventsByStageId["stg-a1"])
        assertEquals(listOf("stg-a1"), prodRepo.startedStageIds)
        assertEquals(2, prodRepo.requestedOrderIds.size)
        assertTrue(finalState.isOrderDetailVisible)
    }

    @Test
    fun `vm_act_2_completeProductionStage_transitions_in_progress_to_completed_and_reloads`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-act-2", "ORD-202504-000302")
        val stage1 = sampleStage(id = "stg-c1", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis)
        var currentStages = listOf(stage1)
        var currentEvents = emptyMap<String, List<ProductionStageEventModel>>()

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, currentStages, currentEvents)
            },
            completeHandler = { req ->
                assertEquals("stg-c1", req.orderItemProductionStageId)
                val completedStage = stage1.copy(status = OrderItemStageStatus.COMPLETED, completedAt = baseMillis + 5_000L, updatedAt = baseMillis + 5_000L)
                val completedEv = sampleEvent(id = "ev-comp-1", stageId = "stg-c1", type = ProductionStageEventType.COMPLETED, previousStatus = OrderItemStageStatus.IN_PROGRESS, newStatus = OrderItemStageStatus.COMPLETED, createdAt = baseMillis + 5_000L)
                currentStages = listOf(completedStage)
                currentEvents = mapOf("stg-c1" to listOf(completedEv))
                StageTransitionResult.Success(completedStage, completedEv, OrderStatus.IN_PROGRESS)
            }
        )
        val permRepo = FakeUserPermissionRepository(allowed = true)
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo, permRepo = permRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail(detail.id)
        advanceUntilIdle()

        vm.completeProductionStage("stg-c1")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(OrderItemStageStatus.COMPLETED, state.productionStages.first().status)
        assertEquals("Tahapan produksi berhasil diselesaikan.", state.productionActionSuccessMessage)
        assertNull(state.productionActionError)
        assertEquals(listOf("stg-c1"), prodRepo.completedStageIds)
    }

    @Test
    fun `vm_act_3_invalid_transitions_are_blocked_without_calling_repository`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-act-invalid", "ORD-202504-000303")
        val stgDone = sampleStage(id = "stg-done", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.COMPLETED)
        val stgReqPend = sampleStage(id = "stg-req-pend", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 2, name = "Pencucian", isRequired = true, status = OrderItemStageStatus.PENDING)
        val stgBlockedNext = sampleStage(id = "stg-next", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 3, name = "Pengeringan", status = OrderItemStageStatus.PENDING)
        val stgSkipped = sampleStage(id = "stg-skip", orderId = detail.id, orderItemId = "item-2-${detail.id}", seq = 1, name = "Penyortiran", isRequired = false, status = OrderItemStageStatus.SKIPPED)
        val stgHandedOver = sampleStage(
            id = "stg-ho",
            orderId = detail.id,
            orderItemId = "item-2-${detail.id}",
            seq = 2,
            name = "Diserahkan",
            stageCode = "HANDED_OVER",
            status = OrderItemStageStatus.PENDING
        )

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(
                    orderId,
                    OrderStatus.IN_PROGRESS,
                    listOf(stgDone, stgReqPend, stgBlockedNext, stgSkipped, stgHandedOver),
                    emptyMap()
                )
            }
        )
        val permRepo = FakeUserPermissionRepository(allowed = true)
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val vm = createViewModel(readRepo, prodRepo, permRepo = permRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail(detail.id)
        advanceUntilIdle()

        // Cannot start COMPLETED, SKIPPED, HANDED_OVER, or PENDING with incomplete required predecessor
        vm.startProductionStage("stg-done")
        assertNotNull(vm.uiState.value.productionActionError)
        vm.startProductionStage("stg-skip")
        assertNotNull(vm.uiState.value.productionActionError)
        vm.startProductionStage("stg-ho")
        assertNotNull(vm.uiState.value.productionActionError)
        vm.startProductionStage("stg-next")
        assertTrue(vm.uiState.value.productionActionError!!.contains("Pencucian"))

        // Cannot complete PENDING or COMPLETED or SKIPPED
        vm.completeProductionStage("stg-req-pend")
        assertNotNull(vm.uiState.value.productionActionError)
        vm.completeProductionStage("stg-done")
        assertNotNull(vm.uiState.value.productionActionError)
        vm.completeProductionStage("stg-skip")
        assertNotNull(vm.uiState.value.productionActionError)

        assertEquals(0, prodRepo.writeCalls)
    }

    @Test
    fun `vm_act_4_permission_denied_hides_actions_even_for_owner_role_and_handles_backend_AuthorizationFailure`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-act-perm", "ORD-202504-000304")
        val stage1 = sampleStage(id = "stg-p-act", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        val permRepo = FakeUserPermissionRepository(allowed = false)
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.RECEIVED, listOf(stage1), emptyMap())
            },
            startHandler = {
                StageTransitionResult.AuthorizationFailure(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    "Missing PRODUCTION_STAGE_UPDATE"
                )
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })

        // Case A: UserPermissionRepository denies (even for OWNER role -> zero-trust, no role hardcode)
        val vmDenied = createViewModel(readRepo, prodRepo, permRepo = permRepo)
        vmDenied.syncSessionContext(ownerBiz1)
        vmDenied.openOrderDetail(detail.id)
        advanceUntilIdle()

        assertFalse(vmDenied.uiState.value.canUpdateProductionStage)
        vmDenied.startProductionStage("stg-p-act")
        advanceUntilIdle()
        assertEquals(0, prodRepo.writeCalls)
        assertNotNull(vmDenied.uiState.value.productionActionError)
        assertNull(vmDenied.uiState.value.productionActionSuccessMessage)

        // Case B: Permission initially allowed, backend subsequently returns AuthorizationFailure
        permRepo.allowed = true
        val vmBackendDenied = createViewModel(readRepo, prodRepo, permRepo = permRepo)
        vmBackendDenied.syncSessionContext(ownerBiz1)
        vmBackendDenied.openOrderDetail(detail.id)
        advanceUntilIdle()
        assertTrue(vmBackendDenied.uiState.value.canUpdateProductionStage)

        vmBackendDenied.startProductionStage("stg-p-act")
        advanceUntilIdle()

        val afterDenied = vmBackendDenied.uiState.value
        assertFalse(afterDenied.canUpdateProductionStage)
        assertNotNull(afterDenied.productionActionError)
        assertFalse(afterDenied.productionActionError!!.contains("PRODUCTION_STAGE_UPDATE"))
        assertNull(afterDenied.productionActionSuccessMessage)
        assertEquals(OrderItemStageStatus.PENDING, afterDenied.productionStages.first().status)
    }

    @Test
    fun `vm_act_5_database_error_and_state_conflict_preserve_data_and_allow_safe_recovery`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-act-err", "ORD-202504-000305")
        val stage1 = sampleStage(id = "stg-e1", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        var snapshotStages = listOf(stage1)
        var mode = "DB_ERR"

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, snapshotStages, emptyMap())
            },
            startHandler = {
                when (mode) {
                    "DB_ERR" -> StageTransitionResult.DatabaseError("SQLiteException: locked (code 5)")
                    "CONFLICT" -> {
                        val updatedByOther = stage1.copy(status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis + 999L)
                        snapshotStages = listOf(updatedByOther)
                        StageTransitionResult.StateConflict("Tahapan sudah dimulai oleh petugas lain.")
                    }
                    else -> {
                        val started = stage1.copy(status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis + 2_000L)
                        val ev = sampleEvent(id = "ev-ok", stageId = "stg-e1", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS)
                        snapshotStages = listOf(started)
                        StageTransitionResult.Success(started, ev, OrderStatus.IN_PROGRESS)
                    }
                }
            }
        )
        val vm = createViewModel(
            FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) }),
            prodRepo,
            permRepo = FakeUserPermissionRepository(allowed = true)
        )
        vm.syncSessionContext(ownerBiz1)
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()

        // 1. DatabaseError retains list, exposes safe message & retry context
        vm.startProductionStage("stg-e1")
        advanceUntilIdle()
        val dbErrState = vm.uiState.value
        assertEquals(listOf(stage1), dbErrState.productionStages)
        assertNull(dbErrState.productionActionSuccessMessage)
        assertNotNull(dbErrState.productionActionError)
        assertFalse(dbErrState.productionActionError!!.contains("SQLiteException"))
        assertNotNull(dbErrState.lastFailedStageAction)

        // 2. Retry succeeds
        mode = "OK"
        vm.retryFailedProductionStageAction()
        advanceUntilIdle()
        val okState = vm.uiState.value
        assertNull(okState.productionActionError)
        assertNull(okState.lastFailedStageAction)
        assertEquals("Tahapan produksi berhasil dimulai.", okState.productionActionSuccessMessage)
        assertEquals(OrderItemStageStatus.IN_PROGRESS, okState.productionStages.first().status)

        // 3. Conflict syncs with snapshot
        snapshotStages = listOf(stage1)
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()
        mode = "CONFLICT"
        vm.startProductionStage("stg-e1")
        advanceUntilIdle()
        val conflictState = vm.uiState.value
        assertNull(conflictState.productionActionSuccessMessage)
        assertEquals("Tahapan sudah dimulai oleh petugas lain.", conflictState.productionActionError)
        assertEquals(OrderItemStageStatus.IN_PROGRESS, conflictState.productionStages.first().status)
    }

    @Test
    fun `vm_act_6_double_tap_prevents_duplicate_backend_calls`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-act-dup", "ORD-202504-000306")
        val stage1 = sampleStage(id = "stg-dup", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        val gate = CompletableDeferred<StageTransitionResult>()
        val started = stage1.copy(status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis + 1_000L)
        val ev = sampleEvent(id = "ev-dup", stageId = "stg-dup", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS)
        var snapshotStages = listOf(stage1)

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, snapshotStages, emptyMap())
            },
            startHandler = { gate.await() }
        )
        val vm = createViewModel(
            FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) }),
            prodRepo,
            permRepo = FakeUserPermissionRepository(allowed = true)
        )
        vm.syncSessionContext(ownerBiz1)
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()

        vm.startProductionStage("stg-dup")
        vm.startProductionStage("stg-dup") // Double tap immediately
        testDispatcher.scheduler.runCurrent()

        assertEquals(1, prodRepo.startedStageIds.size)

        snapshotStages = listOf(started)
        gate.complete(StageTransitionResult.Success(started, ev, OrderStatus.IN_PROGRESS))
        advanceUntilIdle()

        assertEquals(1, prodRepo.startedStageIds.size)
        assertEquals(OrderItemStageStatus.IN_PROGRESS, vm.uiState.value.productionStages.first().status)
    }

    @Test
    fun `vm_act_7_switching_or_closing_order_ignores_late_mutation_result`() = runTest(testDispatcher) {
        val detailA = sampleOrderDetail("ord-mut-A", "ORD-202504-000307")
        val detailB = sampleOrderDetail("ord-mut-B", "ORD-202504-000308")
        val stageA = sampleStage(id = "stg-mut-A", orderId = detailA.id, orderItemId = "item-1-${detailA.id}", seq = 1, name = "Tahap A", status = OrderItemStageStatus.PENDING)
        val stageB = sampleStage(id = "stg-mut-B", orderId = detailB.id, orderItemId = "item-1-${detailB.id}", seq = 1, name = "Tahap B", status = OrderItemStageStatus.PENDING)
        val gateA = CompletableDeferred<StageTransitionResult>()

        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                if (orderId == detailA.id) {
                    OrderProductionDetailResult.Success(orderId, OrderStatus.RECEIVED, listOf(stageA), emptyMap())
                } else {
                    OrderProductionDetailResult.Success(orderId, OrderStatus.RECEIVED, listOf(stageB), emptyMap())
                }
            },
            startHandler = { gateA.await() }
        )
        val readRepo = FakeOrderReadRepository(
            detailHandler = { id -> OrderDetailResult.Success(if (id == detailA.id) detailA else detailB) }
        )
        val vm = createViewModel(readRepo, prodRepo, permRepo = FakeUserPermissionRepository(allowed = true))
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail(detailA.id)
        advanceUntilIdle()
        vm.startProductionStage("stg-mut-A")
        testDispatcher.scheduler.runCurrent()
        assertEquals("stg-mut-A", vm.uiState.value.mutatingStageId)

        // User switches to Order B while Order A mutation is in flight
        vm.openOrderDetail(detailB.id)
        advanceUntilIdle()

        assertNull(vm.uiState.value.mutatingStageId)
        assertEquals(detailB.id, vm.uiState.value.selectedOrderId)
        assertEquals(listOf(stageB), vm.uiState.value.productionStages)

        // Late mutation completion from A must NOT corrupt B
        gateA.complete(
            StageTransitionResult.Success(
                stageA.copy(status = OrderItemStageStatus.IN_PROGRESS),
                sampleEvent(id = "ev-late", stageId = "stg-mut-A", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS),
                OrderStatus.IN_PROGRESS
            )
        )
        advanceUntilIdle()

        assertEquals(detailB.id, vm.uiState.value.selectedOrderId)
        assertEquals(listOf(stageB), vm.uiState.value.productionStages)
        assertNull(vm.uiState.value.productionActionSuccessMessage)
    }

    @Test
    fun `vm_act_8_factory_wires_user_permission_repository_provider`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-fac-perm", "ORD-202504-000309")
        val stage = sampleStage(id = "stg-fac-p", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.RECEIVED, listOf(stage), emptyMap())
            }
        )
        val permRepo = FakeUserPermissionRepository(allowed = true)
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = Rfc8785JcsCanonicalizer()),
            jcsCanonicalizer = Rfc8785JcsCanonicalizer()
        )
        val factory = OrderCreationViewModel.Factory(
            customerRepositoryProvider = { StubCustomerRepository() },
            serviceCatalogRepositoryProvider = { StubServiceCatalogRepository() },
            orderCreationCalculatorProvider = { calculator },
            orderCreationRepositoryProvider = { StubOrderCreationRepository() },
            orderReadRepositoryProvider = { readRepo },
            productionStageRepositoryProvider = { prodRepo },
            userPermissionRepositoryProvider = { permRepo }
        )

        val vm = factory.create(OrderCreationViewModel::class.java)
        vm.syncSessionContext(ownerBiz1)
        vm.openOrderDetail(detail.id)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canUpdateProductionStage)
        assertEquals(listOf(PermissionCode.PRODUCTION_STAGE_UPDATE), permRepo.checkedPermissions)
    }

    // ==================== M5-UI-02B: UI TESTS ====================

    @Test
    fun `ui_act_1_eligible_buttons_render_only_for_allowed_stages_with_48dp_targets_and_no_forbidden_controls`() {
        val detail = sampleOrderDetail("ord-ui-act-1", "ORD-202504-000310")
        val stg1Completed = sampleStage(id = "stg-u1", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.COMPLETED)
        val stg2InProgress = sampleStage(id = "stg-u2", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 2, name = "Pencucian", status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis)
        val stg3PendingBlocked = sampleStage(id = "stg-u3", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 3, name = "Pengeringan", status = OrderItemStageStatus.PENDING)
        val stg4PendingReady = sampleStage(id = "stg-u4", orderId = detail.id, orderItemId = "item-2-${detail.id}", seq = 1, name = "Penyortiran", status = OrderItemStageStatus.PENDING)
        val stg5Skipped = sampleStage(id = "stg-u5", orderId = detail.id, orderItemId = "item-2-${detail.id}", seq = 2, name = "Tambahan", isRequired = false, status = OrderItemStageStatus.SKIPPED)
        val stg6HandedOver = sampleStage(id = "stg-u6", orderId = detail.id, orderItemId = "item-2-${detail.id}", seq = 3, name = "Diserahkan", stageCode = "HANDED_OVER", status = OrderItemStageStatus.PENDING)

        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail,
                    productionOrderStatus = OrderStatus.IN_PROGRESS,
                    canUpdateProductionStage = true,
                    productionStages = listOf(stg1Completed, stg2InProgress, stg3PendingBlocked, stg4PendingReady, stg5Skipped, stg6HandedOver),
                    productionDataLoadedForOrderId = detail.id
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            // Complete button ONLY on IN_PROGRESS stg-u2
            val completeBtn = findNodeByTag(root, "order_detail_production_stage_complete_stg-u2")
            assertNotNull(completeBtn)
            assertTrue(completeBtn!!.boundsInRoot.height >= 48f)

            // Start button ONLY on eligible PENDING stg-u4 (NOT blocked stg-u3, NOT HANDED_OVER stg-u6)
            val startBtn = findNodeByTag(root, "order_detail_production_stage_start_stg-u4")
            assertNotNull(startBtn)
            assertTrue(startBtn!!.boundsInRoot.height >= 48f)

            assertNull(findNodeByTag(root, "order_detail_production_stage_start_stg-u1"))
            assertNull(findNodeByTag(root, "order_detail_production_stage_complete_stg-u1"))
            assertNull(findNodeByTag(root, "order_detail_production_stage_start_stg-u3"))
            assertNull(findNodeByTag(root, "order_detail_production_stage_start_stg-u5"))
            assertNull(findNodeByTag(root, "order_detail_production_stage_start_stg-u6"))

            // No forbidden out-of-scope buttons
            val allText = collectAllText(root)
            assertFalse(allText.any { it.contains("Buka Ulang", ignoreCase = true) })
            assertFalse(allText.any { it.contains("Konfirmasi Siap Ambil", ignoreCase = true) })
            assertFalse(allText.any { it.contains("Serahkan Pesanan", ignoreCase = true) })
        }
    }

    @Test
    fun `ui_act_2_end_to_end_start_and_complete_stages_show_loading_and_update_status_without_leaving_detail`() {
        val summary = sampleSummary(id = "ord-ui-act-2", orderNumber = "ORD-202504-000311", status = OrderStatus.RECEIVED)
        val detail = sampleOrderDetail(summary.id, summary.orderNumber, orderStatus = OrderStatus.RECEIVED)
        val stage1 = sampleStage(id = "stg-e2e-1", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        val stage2 = sampleStage(id = "stg-e2e-2", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 2, name = "Pencucian", status = OrderItemStageStatus.PENDING)

        var currentStages = listOf(stage1, stage2)
        var currentOrderStatus = OrderStatus.RECEIVED
        var currentEvents = emptyMap<String, List<ProductionStageEventModel>>()
        val gate = CompletableDeferred<StageTransitionResult>()

        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary)) },
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, currentOrderStatus, currentStages, currentEvents)
            },
            startHandler = { gate.await() },
            completeHandler = {
                val completed = currentStages.first { it.id == "stg-e2e-1" }.copy(
                    status = OrderItemStageStatus.COMPLETED,
                    completedAt = baseMillis + 10_000L
                )
                val ev = sampleEvent(id = "ev-c", stageId = "stg-e2e-1", type = ProductionStageEventType.COMPLETED, newStatus = OrderItemStageStatus.COMPLETED)
                currentStages = listOf(completed, stage2)
                currentEvents = mapOf("stg-e2e-1" to listOf(ev))
                StageTransitionResult.Success(completed, ev, OrderStatus.IN_PROGRESS)
            }
        )
        val permRepo = FakeUserPermissionRepository(allowed = true)

        withAppShell(readRepo = readRepo, prodRepo = prodRepo, permRepo = permRepo) { activity, composeView, appShellVm, orderVm ->
            clickNode(getUnmergedRoot(composeView), "orders_list_item_${summary.id}")
            idleCompose(composeView)

            val rootReady = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(rootReady, "order_detail_production_stage_start_stg-e2e-1"))
            assertNull(findNodeByTag(rootReady, "order_detail_production_stage_start_stg-e2e-2"))

            // Click Start -> verify loading state & disabled button before gate resolves
            clickNode(rootReady, "order_detail_production_stage_start_stg-e2e-1")
            idleCompose(composeView)

            val rootLoading = getUnmergedRoot(composeView)
            val mutatingStartBtn = findNodeByTag(rootLoading, "order_detail_production_stage_start_stg-e2e-1")
            assertNotNull(mutatingStartBtn)
            assertNotNull(mutatingStartBtn!!.config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(findNodeByTag(rootLoading, "order_detail_production_stage_mutating_stg-e2e-1"))
            assertTrue(collectAllText(rootLoading).any { it.contains("Memulai") })

            // Resolve Start -> stage 1 becomes IN_PROGRESS & Selesai Tahap appears
            val inProgStage1 = stage1.copy(status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis + 5_000L)
            val startEv = sampleEvent(id = "ev-s", stageId = "stg-e2e-1", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS)
            currentStages = listOf(inProgStage1, stage2)
            currentOrderStatus = OrderStatus.IN_PROGRESS
            currentEvents = mapOf("stg-e2e-1" to listOf(startEv))
            gate.complete(StageTransitionResult.Success(inProgStage1, startEv, OrderStatus.IN_PROGRESS))
            idleCompose(composeView)

            val rootStarted = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(rootStarted, "order_detail_screen"))
            assertNotNull(findNodeByTag(rootStarted, "order_detail_production_action_success"))
            assertNotNull(findNodeByTag(rootStarted, "order_detail_production_stage_complete_stg-e2e-1"))
            assertNull(findNodeByTag(rootStarted, "order_detail_production_stage_start_stg-e2e-2"))

            // Click Complete -> stage 1 becomes COMPLETED & stage 2 unlocks Mulai Tahap
            clickNode(rootStarted, "order_detail_production_stage_complete_stg-e2e-1")
            idleCompose(composeView)

            val rootCompleted = getUnmergedRoot(composeView)
            assertTrue(collectAllText(findNodeByTag(rootCompleted, "order_detail_production_stage_status_stg-e2e-1")!!).contains("Selesai"))
            assertNotNull(findNodeByTag(rootCompleted, "order_detail_production_stage_start_stg-e2e-2"))
            assertNull(findNodeByTag(rootCompleted, "order_detail_production_stage_complete_stg-e2e-1"))

            // M5-UI-01 Back navigation still returns cleanly to PESANAN list
            activity.onBackPressedDispatcher.onBackPressed()
            idleCompose(composeView)
            assertEquals(MainDestination.PESANAN, appShellVm.selectedDestination.value)
            assertFalse(orderVm.uiState.value.isOrderDetailVisible)
            assertNotNull(findNodeByTag(getUnmergedRoot(composeView), "orders_list_item_${summary.id}"))
        }
    }

    @Test
    fun `ui_act_3_permission_denied_hides_stage_action_buttons_and_error_banner_retries_cleanly`() {
        val summary = sampleSummary(id = "ord-ui-act-3", orderNumber = "ORD-202504-000312")
        val detail = sampleOrderDetail(summary.id, summary.orderNumber)
        val stage1 = sampleStage(id = "stg-u3-1", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Diterima", status = OrderItemStageStatus.PENDING)
        var currentStages = listOf(stage1)
        var failWrite = true

        val readRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary)) },
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, currentStages, emptyMap())
            },
            startHandler = {
                if (failWrite) {
                    StageTransitionResult.DatabaseError("Write timeout")
                } else {
                    val updated = stage1.copy(status = OrderItemStageStatus.IN_PROGRESS, startedAt = baseMillis + 2_000L)
                    val ev = sampleEvent(id = "ev-r", stageId = "stg-u3-1", type = ProductionStageEventType.STARTED, newStatus = OrderItemStageStatus.IN_PROGRESS)
                    currentStages = listOf(updated)
                    StageTransitionResult.Success(updated, ev, OrderStatus.IN_PROGRESS)
                }
            }
        )

        // First: Permission denied -> stages visible read-only, zero action buttons
        withAppShell(
            readRepo = readRepo,
            prodRepo = prodRepo,
            permRepo = FakeUserPermissionRepository(allowed = false)
        ) { _, composeView, _, _ ->
            clickNode(getUnmergedRoot(composeView), "orders_list_item_${summary.id}")
            idleCompose(composeView)

            val root = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(root, "order_detail_production_stage_stg-u3-1"))
            assertNull(findNodeByTag(root, "order_detail_production_stage_start_stg-u3-1"))
            assertFalse(collectAllText(root).any { it.equals("Mulai Tahap", ignoreCase = true) })
        }

        // Second: Permission allowed, write fails -> error banner + retry recovers
        withAppShell(
            readRepo = readRepo,
            prodRepo = prodRepo,
            permRepo = FakeUserPermissionRepository(allowed = true)
        ) { _, composeView, _, _ ->
            clickNode(getUnmergedRoot(composeView), "orders_list_item_${summary.id}")
            idleCompose(composeView)

            clickNode(getUnmergedRoot(composeView), "order_detail_production_stage_start_stg-u3-1")
            idleCompose(composeView)

            val errorRoot = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(errorRoot, "order_detail_production_action_error"))
            assertNotNull(findNodeByTag(errorRoot, "order_detail_production_stage_stg-u3-1"))
            val retryBtn = findNodeByTag(errorRoot, "order_detail_production_action_retry_button")
            assertNotNull(retryBtn)
            assertTrue(retryBtn!!.boundsInRoot.height >= 48f)

            failWrite = false
            clickNode(errorRoot, "order_detail_production_action_retry_button")
            idleCompose(composeView)

            val recoveredRoot = getUnmergedRoot(composeView)
            assertNull(findNodeByTag(recoveredRoot, "order_detail_production_action_error"))
            assertNotNull(findNodeByTag(recoveredRoot, "order_detail_production_action_success"))
            assertNotNull(findNodeByTag(recoveredRoot, "order_detail_production_stage_complete_stg-u3-1"))
        }
    }

    @Test
    fun `vm_prod_13_factory_wires_production_stage_repository_provider`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail("ord-factory", "ORD-202504-000208")
        val stage = sampleStage(id = "stg-fac", orderId = "ord-factory", orderItemId = "item-1-ord-factory", seq = 1, name = "Diterima")
        val prodRepo = FakeProductionStageRepository(
            detailHandler = { orderId ->
                OrderProductionDetailResult.Success(orderId, OrderStatus.IN_PROGRESS, listOf(stage), emptyMap())
            }
        )
        val readRepo = FakeOrderReadRepository(detailHandler = { OrderDetailResult.Success(detail) })
        val calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = Rfc8785JcsCanonicalizer()),
            jcsCanonicalizer = Rfc8785JcsCanonicalizer()
        )
        val factory = OrderCreationViewModel.Factory(
            customerRepositoryProvider = { StubCustomerRepository() },
            serviceCatalogRepositoryProvider = { StubServiceCatalogRepository() },
            orderCreationCalculatorProvider = { calculator },
            orderCreationRepositoryProvider = { StubOrderCreationRepository() },
            orderReadRepositoryProvider = { readRepo },
            productionStageRepositoryProvider = { prodRepo }
        )

        val vm = factory.create(OrderCreationViewModel::class.java)
        vm.syncSessionContext(ownerBiz1)
        vm.openOrderDetail("ord-factory")
        advanceUntilIdle()

        assertEquals(listOf("ord-factory"), prodRepo.requestedOrderIds)
        assertEquals(listOf(stage), vm.uiState.value.productionStages)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h1200dp")
    fun `ui_prod_11_tablet_layout_renders_production_progress_and_stage_actions_cleanly_in_two_columns`() {
        val detail = sampleOrderDetail("ord-tab-prod", "ORD-202504-000209")
        val stage = sampleStage(id = "stg-tab", orderId = detail.id, orderItemId = "item-1-${detail.id}", seq = 1, name = "Finishing", status = OrderItemStageStatus.PENDING)
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail,
                    canUpdateProductionStage = true,
                    productionStages = listOf(stage),
                    productionDataLoadedForOrderId = detail.id
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root ->
            val prodCard = findNodeByTag(root, "order_detail_production_card")
            val costCard = findNodeByTag(root, "order_detail_cost_card")
            assertNotNull(prodCard)
            assertNotNull(costCard)
            assertNotNull(findNodeByTag(prodCard!!, "order_detail_production_stage_stg-tab"))
            assertNotNull(findNodeByTag(prodCard, "order_detail_production_stage_start_stg-tab"))
            assertTrue(
                "Expected production card in left column and cost card in right column on tablet",
                costCard!!.boundsInRoot.left > prodCard.boundsInRoot.left
            )
        }
    }

    // ==================== HELPERS ====================

    private fun getTextLayoutResult(node: SemanticsNode): TextLayoutResult {
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("Node missing GetTextLayoutResult action")
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(action.action?.invoke(results) == true)
        return results.first()
    }

    private fun createViewModel(
        readRepo: OrderReadRepository,
        prodRepo: ProductionStageRepository?,
        createRepo: OrderCreationRepository = StubOrderCreationRepository(),
        permRepo: UserPermissionRepository? = null
    ): OrderCreationViewModel {
        val calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = Rfc8785JcsCanonicalizer()),
            jcsCanonicalizer = Rfc8785JcsCanonicalizer()
        )
        return OrderCreationViewModel(
            customerRepository = StubCustomerRepository(),
            serviceCatalogRepository = StubServiceCatalogRepository(),
            orderCreationCalculator = calculator,
            orderCreationRepository = createRepo,
            orderReadRepository = readRepo,
            uuidProvider = { "uuid-prod-test-${System.nanoTime()}" },
            productionStageRepository = prodRepo,
            userPermissionRepository = permRepo
        )
    }

    private fun withAppShell(
        readRepo: FakeOrderReadRepository,
        prodRepo: FakeProductionStageRepository,
        permRepo: UserPermissionRepository? = null,
        initialFilter: OrderFilter = OrderFilter.ALL,
        block: (ComponentActivity, ComposeView, AppShellViewModel, OrderCreationViewModel) -> Unit
    ) {
        val appShellVm = AppShellViewModel().apply {
            openOrdersWithFilter(initialFilter)
        }
        val orderVm = createViewModel(readRepo, prodRepo, permRepo = permRepo).apply {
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
                        onDismissProductionActionFeedback = orderVm::dismissProductionActionFeedback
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
                LaundryManagementTheme {
                    content()
                }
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

    private fun getMergedRoot(composeView: ComposeView): SemanticsNode =
        findRootForTest(composeView)!!.semanticsOwner.rootSemanticsNode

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
        itemCount = 2,
        subtotal = 80_000L,
        discountTotal = 0L,
        additionalFeeTotal = 0L,
        grandTotal = 80_000L,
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
        estimatedCompletionAt = baseMillis + 86_400_000L,
        actualCompletedAt = null,
        handedOverAt = null,
        notes = null,
        customerId = "cust-1",
        customerName = "Siti Aminah",
        customerNumber = "PEL-00001",
        subtotal = 80_000L,
        discountTotal = 0L,
        additionalFeeTotal = 0L,
        grandTotal = 80_000L,
        items = listOf(
            OrderDetailItem(
                id = "item-1-$id",
                serviceId = "svc-1",
                serviceNameSnapshot = "Cuci Lipat Kiloan",
                serviceCodeSnapshot = "CUCI_KG",
                unitCodeSnapshot = ServiceUnitCode.KG,
                variantId = "var-1",
                variantNameSnapshot = "Express 1 Hari",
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
            )
        ),
        adjustments = emptyList()
    )

    private fun sampleStage(
        id: String,
        businessId: String = biz1Id,
        orderId: String,
        orderItemId: String,
        seq: Int,
        name: String,
        stageCode: String = "STAGE_$seq",
        isRequired: Boolean = true,
        status: OrderItemStageStatus = OrderItemStageStatus.PENDING,
        startedAt: Long? = null,
        completedAt: Long? = null
    ): OrderItemProductionStageModel = OrderItemProductionStageModel(
        id = id,
        businessId = businessId,
        orderId = orderId,
        orderItemId = orderItemId,
        productionStageId = "wf-stg-$seq",
        workflowId = "wf-1",
        workflowVersion = 1L,
        stageCodeSnapshot = stageCode,
        stageNameSnapshot = name,
        sequenceNumber = seq,
        isRequiredSnapshot = isRequired,
        status = status,
        startedAt = startedAt,
        completedAt = completedAt,
        updatedAt = completedAt ?: startedAt ?: baseMillis
    )

    private fun sampleEvent(
        id: String,
        businessId: String = biz1Id,
        stageId: String,
        type: ProductionStageEventType,
        previousStatus: OrderItemStageStatus? = null,
        newStatus: OrderItemStageStatus,
        notes: String? = null,
        createdAt: Long = baseMillis
    ): ProductionStageEventModel = ProductionStageEventModel(
        id = id,
        businessId = businessId,
        orderItemProductionStageId = stageId,
        eventType = type,
        previousStatus = previousStatus,
        newStatus = newStatus,
        performedByUserId = ownerBiz1.id,
        notes = notes,
        createdAt = createdAt
    )

    private class FakeProductionStageRepository(
        var detailHandler: suspend (String) -> OrderProductionDetailResult = { OrderProductionDetailResult.NotFound },
        var startHandler: (suspend (StageTransitionRequest) -> StageTransitionResult)? = null,
        var completeHandler: (suspend (StageTransitionRequest) -> StageTransitionResult)? = null
    ) : ProductionStageRepository {
        val requestedOrderIds = mutableListOf<String>()
        val startedStageIds = mutableListOf<String>()
        val completedStageIds = mutableListOf<String>()
        var writeCalls = 0

        override suspend fun listProductionQueue(
            statusFilter: OrderItemStageStatus?,
            stageCodeFilter: String?,
            limit: Int,
            offset: Int
        ): ProductionQueueResult = error("Unused in M5-UI-02B")

        override suspend fun getOrderProductionDetail(orderId: String): OrderProductionDetailResult {
            requestedOrderIds.add(orderId)
            return detailHandler(orderId)
        }

        override suspend fun startStage(request: StageTransitionRequest): StageTransitionResult {
            writeCalls++
            startedStageIds.add(request.orderItemProductionStageId)
            return startHandler?.invoke(request)
                ?: error("Read-only test must never call startStage")
        }

        override suspend fun completeStage(request: StageTransitionRequest): StageTransitionResult {
            writeCalls++
            completedStageIds.add(request.orderItemProductionStageId)
            return completeHandler?.invoke(request)
                ?: error("Read-only test must never call completeStage")
        }

        override suspend fun reopenStage(request: ReopenStageRequest): StageTransitionResult {
            writeCalls++
            error("M5-UI-02B must never call reopenStage")
        }
    }

    private class FakeUserPermissionRepository(
        var allowed: Boolean = false
    ) : UserPermissionRepository {
        val checkedPermissions = mutableListOf<PermissionCode>()

        override suspend fun checkPermission(
            businessId: String,
            userId: String,
            permissionCode: PermissionCode
        ): PermissionCheckResult {
            checkedPermissions.add(permissionCode)
            return if (allowed) {
                PermissionCheckResult.Allowed(permissionCode, UserRole.OWNER)
            } else {
                PermissionCheckResult.Denied(PermissionDenyReason.PERMISSION_NOT_GRANTED)
            }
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
        val requestedDetailIds = mutableListOf<String>()

        override suspend fun listOrders(limit: Int, offset: Int): OrderListResult = listHandler(limit, offset)

        override suspend fun getOrderDetail(orderId: String): OrderDetailResult {
            requestedDetailIds.add(orderId)
            return detailHandler(orderId)
        }
    }

    private class CountingOrderCreationRepository : OrderCreationRepository {
        var createCalls = 0
        override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
            createCalls++
            error("Unused in M5-UI-02A")
        }
    }

    private class StubOrderCreationRepository : OrderCreationRepository {
        override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult = error("Unused")
    }

    private class StubCustomerRepository : CustomerRepository {
        override suspend fun listCustomers(
            query: String,
            statusFilter: CustomerStatusFilter,
            page: Int,
            pageSize: Int
        ): CustomerPageResult = CustomerPageResult.Success(CustomerPage(emptyList(), page, pageSize, false, 0))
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

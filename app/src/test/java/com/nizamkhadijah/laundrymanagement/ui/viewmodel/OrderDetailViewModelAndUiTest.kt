package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepository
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
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.PendingFollowUpListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailAdjustment
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderDetailScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.OrdersScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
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
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class OrderDetailViewModelAndUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private val baseMillis = E13TestSigningFixture.utcMillis(2025, 4, 1, 9, 30, 0)
    private val biz1Id = "biz-ui-1"
    private val biz2Id = "biz-ui-2"

    private val ownerBiz1 = User(
        id = "user-own-1",
        businessId = biz1Id,
        displayName = "Owner Satu",
        phone = "08120000001",
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = baseMillis,
        lastLoginAt = baseMillis
    )
    private val ownerBiz2 = User(
        id = "user-own-2",
        businessId = biz2Id,
        displayName = "Owner Dua",
        phone = "08120000002",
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

    // ==================== SECTION 12.B: VIEWMODEL TESTS ====================

    @Test
    fun `vm_1_openOrderDetail_triggers_repository_read_and_loads_detail`() = runTest(testDispatcher) {
        val fakeRepo = FakeOrderReadRepository()
        val detail = sampleOrderDetail(id = "ord-1", orderNumber = "ORD-202504-000001")
        fakeRepo.detailHandler = { orderId ->
            assertEquals("ord-1", orderId)
            OrderDetailResult.Success(detail)
        }
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-1")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isOrderDetailVisible)
        assertEquals("ord-1", state.selectedOrderId)
        assertEquals(detail, state.selectedOrderDetail)
        assertFalse(state.isOrderDetailLoading)
        assertFalse(state.isOrderDetailNotFound)
        assertNull(state.orderDetailError)
        assertEquals(listOf("ord-1"), fakeRepo.requestedDetailIds)
    }

    @Test
    fun `vm_2_openOrderDetail_sets_loading_state_while_fetching`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<OrderDetailResult>()
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = { gate.await() }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-loading")
        // Before repository completes, loading must be visible
        val loadingState = vm.uiState.value
        assertTrue(loadingState.isOrderDetailVisible)
        assertTrue(loadingState.isOrderDetailLoading)
        assertNull(loadingState.selectedOrderDetail)
        assertNull(loadingState.orderDetailError)

        val detail = sampleOrderDetail(id = "ord-loading", orderNumber = "ORD-202504-000099")
        gate.complete(OrderDetailResult.Success(detail))
        advanceUntilIdle()

        val doneState = vm.uiState.value
        assertFalse(doneState.isOrderDetailLoading)
        assertEquals(detail, doneState.selectedOrderDetail)
    }

    @Test
    fun `vm_3_openOrderDetail_error_and_retryOrderDetail_recovers`() = runTest(testDispatcher) {
        var attempt = 0
        val expected = sampleOrderDetail(id = "ord-retry", orderNumber = "ORD-202504-000002")
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = {
                attempt++
                if (attempt == 1) {
                    OrderDetailResult.DatabaseError("Koneksi basis data terputus sementara.")
                } else {
                    OrderDetailResult.Success(expected)
                }
            }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-retry")
        advanceUntilIdle()

        val errState = vm.uiState.value
        assertTrue(errState.isOrderDetailVisible)
        assertFalse(errState.isOrderDetailLoading)
        assertFalse(errState.isOrderDetailNotFound)
        assertNull(errState.selectedOrderDetail)
        assertEquals("Koneksi basis data terputus sementara.", errState.orderDetailError)

        vm.retryOrderDetail()
        advanceUntilIdle()

        val recovered = vm.uiState.value
        assertEquals(expected, recovered.selectedOrderDetail)
        assertNull(recovered.orderDetailError)
        assertFalse(recovered.isOrderDetailLoading)
        assertEquals(2, attempt)
    }

    @Test
    fun `vm_4_openOrderDetail_handles_OrderNotFound_safely`() = runTest(testDispatcher) {
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = { OrderDetailResult.OrderNotFound }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-missing")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isOrderDetailVisible)
        assertFalse(state.isOrderDetailLoading)
        assertTrue(state.isOrderDetailNotFound)
        assertNull(state.selectedOrderDetail)
        assertNotNull(state.orderDetailError)
    }

    @Test
    fun `vm_5_race_protection_ignores_stale_request_for_previous_order`() = runTest(testDispatcher) {
        val gateA = CompletableDeferred<OrderDetailResult>()
        val gateB = CompletableDeferred<OrderDetailResult>()
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = { orderId ->
                if (orderId == "ord-A") gateA.await() else gateB.await()
            }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-A")
        vm.openOrderDetail("ord-B")

        val detailB = sampleOrderDetail(id = "ord-B", orderNumber = "ORD-B")
        val detailA = sampleOrderDetail(id = "ord-A", orderNumber = "ORD-A")

        // B completes first
        gateB.complete(OrderDetailResult.Success(detailB))
        advanceUntilIdle()
        assertEquals("ord-B", vm.uiState.value.selectedOrderId)
        assertEquals(detailB, vm.uiState.value.selectedOrderDetail)

        // Late completion for A MUST be ignored
        gateA.complete(OrderDetailResult.Success(detailA))
        advanceUntilIdle()
        assertEquals("ord-B", vm.uiState.value.selectedOrderId)
        assertEquals(detailB, vm.uiState.value.selectedOrderDetail)
    }

    @Test
    fun `vm_6_session_or_business_change_clears_detail_and_ignores_stale_session_response`() = runTest(testDispatcher) {
        val gateOldSession = CompletableDeferred<OrderDetailResult>()
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = { gateOldSession.await() }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-biz1")
        assertTrue(vm.uiState.value.isOrderDetailVisible)

        // Switch business / user session before old request finishes
        vm.syncSessionContext(ownerBiz2)
        assertFalse(vm.uiState.value.isOrderDetailVisible)
        assertNull(vm.uiState.value.selectedOrderId)
        assertNull(vm.uiState.value.selectedOrderDetail)
        assertEquals(biz2Id, vm.uiState.value.activeBusinessId)

        // Old session response arrives late -> MUST NOT leak into new session state
        val staleBiz1Detail = sampleOrderDetail(
            id = "ord-biz1",
            businessId = biz1Id,
            orderNumber = "ORD-BIZ1-LEAK"
        )
        gateOldSession.complete(OrderDetailResult.Success(staleBiz1Detail))
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isOrderDetailVisible)
        assertNull(vm.uiState.value.selectedOrderDetail)
        assertNull(vm.uiState.value.selectedOrderId)
    }

    @Test
    fun `vm_7_closeOrderDetail_returns_to_list_without_wiping_order_creation_draft`() = runTest(testDispatcher) {
        val detail = sampleOrderDetail(id = "ord-draft-check", orderNumber = "ORD-202504-000010")
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = { OrderDetailResult.Success(detail) }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        // Prepare draft creation state
        vm.openCreateOrder(ownerBiz1)
        advanceUntilIdle()
        val draftCustomer = Customer(
            id = "cust-draft-1",
            businessId = biz1Id,
            customerNumber = "PEL-00077",
            name = "Pelanggan Draft",
            normalizedName = "pelanggan draft",
            phone = "08123456789",
            normalizedPhone = "08123456789",
            address = null,
            notes = null,
            creditLimitAmount = 0L,
            status = CustomerStatus.ACTIVE,
            createdAt = baseMillis,
            updatedAt = baseMillis
        )
        vm.selectCustomer(draftCustomer)
        vm.onNotesChange("Jangan disetrika terlalu panas")
        val savedKey = vm.uiState.value.draftIdempotencyKey
        val savedLineId = vm.uiState.value.draftItems.single().lineId

        // Open and close detail
        vm.openOrderDetail("ord-draft-check")
        advanceUntilIdle()
        assertEquals(detail, vm.uiState.value.selectedOrderDetail)
        assertEquals(draftCustomer, vm.uiState.value.selectedCustomer)
        assertEquals("Jangan disetrika terlalu panas", vm.uiState.value.notesInput)

        vm.closeOrderDetail()
        val afterClose = vm.uiState.value
        assertFalse(afterClose.isOrderDetailVisible)
        assertNull(afterClose.selectedOrderId)
        assertNull(afterClose.selectedOrderDetail)
        assertTrue(afterClose.isCreatingOrder)
        assertEquals(draftCustomer, afterClose.selectedCustomer)
        assertEquals("Jangan disetrika terlalu panas", afterClose.notesInput)
        assertEquals(savedKey, afterClose.draftIdempotencyKey)
        assertEquals(listOf(savedLineId), afterClose.draftItems.map { it.lineId })
    }

    @Test
    fun `vm_8_CancellationException_is_rethrown_not_swallowed_into_error_state`() = runTest(testDispatcher) {
        val fakeRepo = FakeOrderReadRepository(
            detailHandler = { throw CancellationException("Cancelled externally") }
        )
        val vm = createViewModel(fakeRepo)
        vm.syncSessionContext(ownerBiz1)

        vm.openOrderDetail("ord-cancel")
        advanceUntilIdle()

        // CancellationException must not be caught by catch (_: Exception) and turned into orderDetailError
        assertNull(vm.uiState.value.orderDetailError)
        assertNull(vm.uiState.value.selectedOrderDetail)
    }

    // ==================== SECTION 12.C: COMPOSE / UI TESTS ====================

    @Test
    fun `ui_1_and_2_order_summary_card_is_clickable_and_passes_exact_order_id`() {
        val order1 = sampleSummary(id = "id-alpha-1", orderNumber = "ORD-202504-000001")
        val order2 = sampleSummary(id = "id-beta-2", orderNumber = "ORD-202504-000001-ALT")
        val openedOrderIds = mutableListOf<String>()

        renderCompose(content = {
            OrdersScreen(
                selectedFilter = OrderFilter.ALL,
                onSelectFilter = {},
                activeUser = ownerBiz1,
                orderCreationUiState = OrderCreationUiState(
                    hasLoadedOrders = true,
                    ordersList = listOf(order1, order2)
                ),
                orderCreationUiActions = OrderCreationUiActions(
                    onOpenOrderDetail = { openedOrderIds.add(it) }
                )
            )
        }) { root, _ ->
            val card1 = findNodeByTag(root, "orders_list_item_${order1.id}")
            assertNotNull(card1)
            assertNotNull(card1!!.config.getOrNull(SemanticsActions.OnClick))
            assertTrue(card1.boundsInRoot.height >= 48f)

            val openBtn2 = findNodeByTag(root, "orders_list_item_open_detail_${order2.id}")
            assertNotNull(openBtn2)
            assertNotNull(openBtn2!!.config.getOrNull(SemanticsActions.OnClick))

            clickNode(root, "orders_list_item_${order1.id}")
            clickNode(root, "orders_list_item_open_detail_${order2.id}")
        }

        assertEquals(listOf("id-alpha-1", "id-beta-2"), openedOrderIds)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h2400dp")
    fun `ui_3_order_detail_screen_displays_full_detail_and_has_no_payment_or_production_buttons`() {
        val detail = sampleOrderDetail(
            id = "ord-full-ui",
            orderNumber = "ORD-202504-000123",
            notes = "Gunakan parfum lavender",
            estimatedAt = baseMillis + 86_400_000L,
            completedAt = baseMillis + 80_000_000L,
            handedOverAt = null
        )

        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root, _ ->
            assertNotNull(findNodeByTag(root, "order_detail_screen"))
            assertNotNull(findNodeByTag(root, "order_detail_back_button"))
            assertNotNull(findNodeByTag(root, "order_detail_order_number"))
            assertNotNull(findNodeByTag(root, "order_detail_order_status"))
            assertNotNull(findNodeByTag(root, "order_detail_payment_status"))
            assertNotNull(findNodeByTag(root, "order_detail_customer_card"))
            assertNotNull(findNodeByTag(root, "order_detail_items_card"))
            assertNotNull(findNodeByTag(root, "order_detail_cost_card"))
            assertNotNull(findNodeByTag(root, "order_detail_notes_card"))
            assertNotNull(findNodeByTag(root, "order_detail_timestamps_card"))
            assertNotNull(findNodeByTag(root, "order_detail_adjustments_card"))

            val texts = collectAllText(root)
            assertTrue(texts.any { it.contains("ORD-202504-000123") })
            assertTrue(texts.any { it.contains("Siti Aminah") })
            assertTrue(texts.any { it.contains("PEL-00001") })
            assertTrue(texts.any { it.contains("Cuci Lipat Kiloan") })
            assertTrue(texts.any { it.contains("Express 1 Hari") })
            assertTrue(texts.any { it.contains("2,12 kg") })
            assertTrue(texts.any { it.contains("2,5 kg") })
            assertTrue(texts.any { it.contains("Gunakan parfum lavender") })
            assertTrue(texts.any { it.contains("Plastik Packing") })
            assertTrue(texts.any { it.contains("Rp 85.750") })

            // Ensure read-only: no payment / production action buttons on detail screen
            assertFalse(texts.any { it.equals("Bayar", ignoreCase = true) })
            assertFalse(texts.any { it.equals("Terima Pembayaran", ignoreCase = true) })
            assertFalse(texts.any { it.equals("Mulai Produksi", ignoreCase = true) })
            assertFalse(texts.any { it.equals("Serahkan Pesanan", ignoreCase = true) })
        }
    }

    @Test
    fun `ui_4a_clicking_order_card_opens_matching_order_detail_in_app_shell`() {
        val summary1 = sampleSummary(id = "ord-nav-1a", orderNumber = "ORD-202504-000701")
        val summary2 = sampleSummary(id = "ord-nav-1b", orderNumber = "ORD-202504-000702")
        val detail1 = sampleOrderDetail(id = summary1.id, orderNumber = summary1.orderNumber)
        val detail2 = sampleOrderDetail(id = summary2.id, orderNumber = summary2.orderNumber)

        val fakeRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summary1, summary2)) },
            detailHandler = { orderId ->
                when (orderId) {
                    summary1.id -> OrderDetailResult.Success(detail1)
                    summary2.id -> OrderDetailResult.Success(detail2)
                    else -> OrderDetailResult.OrderNotFound
                }
            }
        )

        withAppShell(fakeRepo = fakeRepo, initialFilter = OrderFilter.ALL) { activity, composeView, appShellVm, orderVm ->
            val unmergedBefore = getUnmergedRoot(composeView)
            val mergedBefore = getMergedRoot(composeView)
            assertNull(findNodeByTag(unmergedBefore, "order_detail_screen"))
            assertNotNull(findNodeByTag(unmergedBefore, "orders_list_item_${summary1.id}"))
            assertNotNull(findNodeByTag(mergedBefore, "orders_list_item_${summary1.id}"))
            assertNotNull(findNodeByTag(unmergedBefore, "orders_list_item_${summary2.id}"))
            assertNotNull(findNodeByTag(mergedBefore, "orders_list_item_${summary2.id}"))

            clickNode(unmergedBefore, "orders_list_item_${summary2.id}")
            idleCompose(composeView)

            val unmergedAfter = getUnmergedRoot(composeView)
            val mergedAfter = getMergedRoot(composeView)
            assertEquals(MainDestination.PESANAN, appShellVm.selectedDestination.value)
            assertTrue(orderVm.uiState.value.isOrderDetailVisible)
            assertEquals(summary2.id, orderVm.uiState.value.selectedOrderId)
            assertEquals(detail2, orderVm.uiState.value.selectedOrderDetail)
            assertEquals(listOf(summary2.id), fakeRepo.requestedDetailIds)
            assertNotNull(findNodeByTag(unmergedAfter, "order_detail_screen"))
            assertNotNull(findNodeByTag(mergedAfter, "order_detail_screen"))
            val orderNumNode = findNodeByTag(unmergedAfter, "order_detail_order_number")
            assertNotNull(orderNumNode)
            assertTrue(collectAllText(orderNumNode!!).any { it.contains(summary2.orderNumber) })
            assertNull(findNodeByTag(unmergedAfter, "orders_list_item_${summary2.id}"))
            assertFalse(activity.isFinishing)
        }
    }

    @Test
    fun `ui_4b_system_back_handler_closes_order_detail_to_orders_list_not_beranda`() {
        val summaryInProgress = sampleSummary(
            id = "ord-nav-2",
            orderNumber = "ORD-202504-000888",
            status = OrderStatus.IN_PROGRESS
        )
        val summaryReceived = sampleSummary(
            id = "ord-nav-2-other",
            orderNumber = "ORD-202504-000889",
            status = OrderStatus.RECEIVED
        )
        val detail = sampleOrderDetail(id = summaryInProgress.id, orderNumber = summaryInProgress.orderNumber)
        val fakeRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summaryInProgress, summaryReceived)) },
            detailHandler = { orderId ->
                if (orderId == summaryInProgress.id) OrderDetailResult.Success(detail) else OrderDetailResult.OrderNotFound
            }
        )

        withAppShell(fakeRepo = fakeRepo, initialFilter = OrderFilter.IN_PROGRESS) { activity, composeView, appShellVm, orderVm ->
            val unmergedList = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(unmergedList, "orders_list_item_${summaryInProgress.id}"))
            assertNull(findNodeByTag(unmergedList, "orders_list_item_${summaryReceived.id}"))
            assertEquals(1, fakeRepo.listCalls)

            // Open detail by clicking card
            clickNode(unmergedList, "orders_list_item_${summaryInProgress.id}")
            idleCompose(composeView)

            val unmergedDetail = getUnmergedRoot(composeView)
            val mergedDetail = getMergedRoot(composeView)
            assertTrue(orderVm.uiState.value.isOrderDetailVisible)
            assertEquals(summaryInProgress.id, orderVm.uiState.value.selectedOrderId)
            assertNotNull(findNodeByTag(unmergedDetail, "order_detail_screen"))
            assertNotNull(findNodeByTag(mergedDetail, "order_detail_screen"))
            assertNull(findNodeByTag(unmergedDetail, "orders_list_item_${summaryInProgress.id}"))

            // Press Android system Back
            activity.onBackPressedDispatcher.onBackPressed()
            idleCompose(composeView)

            val unmergedAfterBack = getUnmergedRoot(composeView)
            val mergedAfterBack = getMergedRoot(composeView)
            assertEquals(MainDestination.PESANAN, appShellVm.selectedDestination.value)
            assertEquals(OrderFilter.IN_PROGRESS, appShellVm.selectedOrderFilter.value)
            assertFalse(orderVm.uiState.value.isOrderDetailVisible)
            assertNull(orderVm.uiState.value.selectedOrderId)
            assertNull(orderVm.uiState.value.selectedOrderDetail)
            assertEquals(1, fakeRepo.listCalls)
            assertNull(findNodeByTag(unmergedAfterBack, "order_detail_screen"))
            assertNull(findNodeByTag(mergedAfterBack, "order_detail_screen"))
            assertNotNull(
                "Expected orders_list_item_${summaryInProgress.id} in unmerged tree after system back, tags=${collectAllTags(unmergedAfterBack)}",
                findNodeByTag(unmergedAfterBack, "orders_list_item_${summaryInProgress.id}")
            )
            assertNotNull(
                "Expected orders_list_item_${summaryInProgress.id} in merged tree after system back, tags=${collectAllTags(mergedAfterBack)}",
                findNodeByTag(mergedAfterBack, "orders_list_item_${summaryInProgress.id}")
            )
            assertNull(findNodeByTag(unmergedAfterBack, "orders_list_item_${summaryReceived.id}"))
        }
    }

    @Test
    fun `ui_4c_top_bar_back_button_closes_order_detail_to_orders_list`() {
        val summaryNew = sampleSummary(
            id = "ord-nav-3",
            orderNumber = "ORD-202504-000999",
            status = OrderStatus.RECEIVED
        )
        val summaryInProgress = sampleSummary(
            id = "ord-nav-3-other",
            orderNumber = "ORD-202504-000998",
            status = OrderStatus.IN_PROGRESS
        )
        val detail = sampleOrderDetail(id = summaryNew.id, orderNumber = summaryNew.orderNumber)
        val fakeRepo = FakeOrderReadRepository(
            listHandler = { _, _ -> OrderListResult.Success(listOf(summaryNew, summaryInProgress)) },
            detailHandler = { orderId ->
                if (orderId == summaryNew.id) OrderDetailResult.Success(detail) else OrderDetailResult.OrderNotFound
            }
        )

        withAppShell(fakeRepo = fakeRepo, initialFilter = OrderFilter.NEW) { _, composeView, appShellVm, orderVm ->
            val unmergedList = getUnmergedRoot(composeView)
            assertNotNull(findNodeByTag(unmergedList, "orders_list_item_${summaryNew.id}"))
            assertEquals(1, fakeRepo.listCalls)

            // Open detail by clicking card
            clickNode(unmergedList, "orders_list_item_${summaryNew.id}")
            idleCompose(composeView)

            val unmergedDetail = getUnmergedRoot(composeView)
            val mergedDetail = getMergedRoot(composeView)
            assertTrue(orderVm.uiState.value.isOrderDetailVisible)
            assertNotNull(findNodeByTag(unmergedDetail, "order_detail_screen"))
            assertNotNull(findNodeByTag(mergedDetail, "order_detail_screen"))
            assertNotNull(findNodeByTag(unmergedDetail, "order_detail_back_button"))
            assertNotNull(findNodeByTag(mergedDetail, "order_detail_back_button"))

            // Click top bar Back button
            clickNode(unmergedDetail, "order_detail_back_button")
            idleCompose(composeView)

            val unmergedAfterClick = getUnmergedRoot(composeView)
            val mergedAfterClick = getMergedRoot(composeView)
            assertEquals(MainDestination.PESANAN, appShellVm.selectedDestination.value)
            assertEquals(OrderFilter.NEW, appShellVm.selectedOrderFilter.value)
            assertFalse(orderVm.uiState.value.isOrderDetailVisible)
            assertNull(orderVm.uiState.value.selectedOrderId)
            assertNull(orderVm.uiState.value.selectedOrderDetail)
            assertEquals(1, fakeRepo.listCalls)
            assertNull(findNodeByTag(unmergedAfterClick, "order_detail_screen"))
            assertNull(findNodeByTag(mergedAfterClick, "order_detail_screen"))
            assertNotNull(
                "Expected orders_list_item_${summaryNew.id} in unmerged tree after top bar back, tags=${collectAllTags(unmergedAfterClick)}",
                findNodeByTag(unmergedAfterClick, "orders_list_item_${summaryNew.id}")
            )
            assertNotNull(
                "Expected orders_list_item_${summaryNew.id} in merged tree after top bar back, tags=${collectAllTags(mergedAfterClick)}",
                findNodeByTag(mergedAfterClick, "orders_list_item_${summaryNew.id}")
            )
            assertNull(findNodeByTag(unmergedAfterClick, "orders_list_item_${summaryInProgress.id}"))
        }
    }

    @Test
    fun `ui_4d_shell_rendering_states_for_detail_visibility_and_null_selection`() {
        val summary = sampleSummary(id = "ord-nav-4", orderNumber = "ORD-202504-000444")
        val staleDetail = sampleOrderDetail(id = summary.id, orderNumber = summary.orderNumber)
        var selectedDestination by mutableStateOf(MainDestination.PESANAN)
        var uiState by mutableStateOf(
            OrderCreationUiState(
                hasLoadedOrders = true,
                ordersList = listOf(summary),
                isOrderDetailVisible = true,
                selectedOrderId = null,
                selectedOrderDetail = null
            )
        )

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = selectedDestination,
                        onSelectDestination = { selectedDestination = it },
                        homeUiState = HomeUiState(),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = ownerBiz1,
                        orderCreationUiState = uiState,
                        orderCreationUiActions = OrderCreationUiActions(
                            onCloseOrderDetail = {
                                uiState = uiState.copy(
                                    isOrderDetailVisible = false,
                                    selectedOrderId = null,
                                    selectedOrderDetail = null
                                )
                            }
                        )
                    )
                }
            }
            activity.setContentView(composeView)
            idleCompose(composeView)

            // 1. isOrderDetailVisible = true, selectedOrderId = null, selectedOrderDetail = null -> empty detail screen + back works
            val unmergedEmpty = getUnmergedRoot(composeView)
            val mergedEmpty = getMergedRoot(composeView)
            assertNotNull(findNodeByTag(unmergedEmpty, "order_detail_screen"))
            assertNotNull(findNodeByTag(mergedEmpty, "order_detail_screen"))
            assertNotNull(findNodeByTag(unmergedEmpty, "order_detail_empty"))
            assertNotNull(findNodeByTag(mergedEmpty, "order_detail_empty"))
            assertNull(findNodeByTag(unmergedEmpty, "orders_list_item_${summary.id}"))

            clickNode(unmergedEmpty, "order_detail_back_button")
            idleCompose(composeView)

            // 2. isOrderDetailVisible = false, selectedOrderId = null, selectedOrderDetail = null -> orders list rendered
            val unmergedAfterBack = getUnmergedRoot(composeView)
            val mergedAfterBack = getMergedRoot(composeView)
            assertEquals(MainDestination.PESANAN, selectedDestination)
            assertFalse(uiState.isOrderDetailVisible)
            assertNull(findNodeByTag(unmergedAfterBack, "order_detail_screen"))
            assertNotNull(findNodeByTag(unmergedAfterBack, "orders_list_item_${summary.id}"))
            assertNotNull(findNodeByTag(mergedAfterBack, "orders_list_item_${summary.id}"))

            // 3. isOrderDetailVisible = false even if selectedOrderId/selectedOrderDetail non-null -> orders list remains rendered
            uiState = uiState.copy(
                isOrderDetailVisible = false,
                selectedOrderId = summary.id,
                selectedOrderDetail = staleDetail
            )
            idleCompose(composeView)

            val unmergedStillList = getUnmergedRoot(composeView)
            val mergedStillList = getMergedRoot(composeView)
            assertNull(findNodeByTag(unmergedStillList, "order_detail_screen"))
            assertNotNull(findNodeByTag(unmergedStillList, "orders_list_item_${summary.id}"))
            assertNotNull(findNodeByTag(mergedStillList, "orders_list_item_${summary.id}"))
        } finally {
            controller.pause().stop().destroy()
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `ui_5_and_6_list_filters_and_order_creation_form_still_work`() {
        val received = sampleSummary(id = "ord-f-1", orderNumber = "ORD-1", status = OrderStatus.RECEIVED)
        val inProgress = sampleSummary(id = "ord-f-2", orderNumber = "ORD-2", status = OrderStatus.IN_PROGRESS)
        var openCreateCalled = 0

        renderCompose(content = {
            OrdersScreen(
                selectedFilter = OrderFilter.IN_PROGRESS,
                onSelectFilter = {},
                activeUser = ownerBiz1,
                orderCreationUiState = OrderCreationUiState(
                    hasLoadedOrders = true,
                    ordersList = listOf(received, inProgress)
                ),
                orderCreationUiActions = OrderCreationUiActions(
                    onOpenCreateOrder = { openCreateCalled++ }
                )
            )
        }) { root, _ ->
            assertNull(findNodeByTag(root, "orders_list_item_ord-f-1"))
            assertNotNull(findNodeByTag(root, "orders_list_item_ord-f-2"))
            clickNode(root, "orders_create_button")
        }
        assertEquals(1, openCreateCalled)

        // Creation form takes precedence and opens cleanly
        renderCompose(content = {
            OrdersScreen(
                selectedFilter = OrderFilter.ALL,
                onSelectFilter = {},
                activeUser = ownerBiz1,
                orderCreationUiState = OrderCreationUiState(
                    isCreatingOrder = true,
                    isOrderDetailVisible = false
                ),
                orderCreationUiActions = OrderCreationUiActions()
            )
        }) { root, _ ->
            assertNotNull(findNodeByTag(root, "order_create_back_button"))
            assertNull(findNodeByTag(root, "order_detail_screen"))
        }
    }

    @Test
    fun `ui_7_detail_screen_renders_loading_error_retry_not_found_and_empty_states`() {
        var retryClicks = 0
        var backClicks = 0

        // Loading
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    isOrderDetailLoading = true
                ),
                onBack = { backClicks++ },
                onRetry = { retryClicks++ }
            )
        }) { root, _ ->
            assertNotNull(findNodeByTag(root, "order_detail_loading"))
        }

        // Error + Retry
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    isOrderDetailLoading = false,
                    orderDetailError = "Gagal membaca data detail."
                ),
                onBack = { backClicks++ },
                onRetry = { retryClicks++ }
            )
        }) { root, _ ->
            assertNotNull(findNodeByTag(root, "order_detail_error"))
            clickNode(root, "error_state_retry_button")
        }
        assertEquals(1, retryClicks)

        // Not Found + Back
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    isOrderDetailLoading = false,
                    isOrderDetailNotFound = true,
                    orderDetailError = "Tidak ditemukan"
                ),
                onBack = { backClicks++ },
                onRetry = { retryClicks++ }
            )
        }) { root, _ ->
            assertNotNull(findNodeByTag(root, "order_detail_not_found"))
            clickNode(root, "order_detail_not_found_back_button")
        }
        assertEquals(1, backClicks)

        // Empty fallback
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    isOrderDetailLoading = false,
                    selectedOrderDetail = null
                ),
                onBack = { backClicks++ },
                onRetry = { retryClicks++ }
            )
        }) { root, _ ->
            assertNotNull(findNodeByTag(root, "order_detail_empty"))
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h915dp")
    fun `ui_8a_order_detail_screen_phone_layout_has_no_horizontal_overflow`() {
        val detail = sampleOrderDetail(
            id = "ord-phone",
            orderNumber = "ORD-202504-LONG-000123",
            notes = "Catatan panjang untuk memastikan pembungkusan teks tidak meluber secara horizontal di layar ponsel."
        )
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root, composeView ->
            assertNoHorizontalOverflow(root, composeView.width.toFloat())
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
    fun `ui_8b_order_detail_screen_tablet_layout_renders_two_columns_with_no_horizontal_overflow`() {
        val detail = sampleOrderDetail(
            id = "ord-tablet",
            orderNumber = "ORD-202504-TAB-000123",
            notes = "Tampilan responsif tablet 4 GB RAM tanpa horizontal overflow."
        )
        renderCompose(content = {
            OrderDetailScreen(
                uiState = OrderCreationUiState(
                    isOrderDetailVisible = true,
                    selectedOrderId = detail.id,
                    selectedOrderDetail = detail
                ),
                onBack = {},
                onRetry = {}
            )
        }) { root, composeView ->
            val customerCard = findNodeByTag(root, "order_detail_customer_card")!!
            val costCard = findNodeByTag(root, "order_detail_cost_card")!!
            // In wide tablet layout (>= 840dp), customerCard is in the left column and costCard is in the right column
            assertTrue(
                "Expected side-by-side columns on tablet, customer.left=${customerCard.boundsInRoot.left}, cost.left=${costCard.boundsInRoot.left}",
                costCard.boundsInRoot.left > customerCard.boundsInRoot.left
            )
            assertNoHorizontalOverflow(root, composeView.width.toFloat())
        }
    }

    // ==================== HELPERS ====================

    private fun createViewModel(readRepo: OrderReadRepository): OrderCreationViewModel {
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
            uuidProvider = { "uuid-fixed-${System.nanoTime()}" }
        )
    }

    private fun sampleSummary(
        id: String,
        orderNumber: String,
        status: OrderStatus = OrderStatus.RECEIVED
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
        additionalFeeTotal = 5_750L,
        grandTotal = 85_750L,
        notes = null,
        createdAt = baseMillis
    )

    private fun sampleOrderDetail(
        id: String,
        businessId: String = biz1Id,
        orderNumber: String,
        notes: String? = "Pisahkan pakaian putih",
        estimatedAt: Long? = baseMillis + 86_400_000L,
        completedAt: Long? = null,
        handedOverAt: Long? = null
    ): OrderDetail {
        val item1 = OrderDetailItem(
            id = "item-1-$id",
            serviceId = "svc-1",
            serviceNameSnapshot = "Cuci Lipat Kiloan",
            serviceCodeSnapshot = "CUCI_KG",
            unitCodeSnapshot = ServiceUnitCode.KG,
            variantId = "var-1",
            variantNameSnapshot = "Express 1 Hari",
            quantity = 1,
            actualWeightGrams = 2_120,
            billableWeightGrams = 2_500,
            unitPrice = 12_000L,
            basePriceSnapshot = 8_000L,
            lineSubtotal = 30_000L,
            lineDiscount = 0L,
            lineAdditionalFee = 3_750L,
            lineTotal = 33_750L,
            createdAt = baseMillis
        )
        val item2 = OrderDetailItem(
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
        val adj1 = OrderDetailAdjustment(
            id = "adj-1-$id",
            orderItemId = item1.id,
            adjustmentType = OrderAdjustmentType.ADDITIONAL_FEE,
            calculationType = OrderAdjustmentCalculationType.FIXED,
            calculationValue = 3_750L,
            calculatedAmount = 3_750L,
            adjustmentDirection = OrderAdjustmentDirection.ADD,
            serviceAdditionalFeeId = "fee-pewangi",
            feeCodeSnapshot = "PEWANGI",
            feeNameSnapshot = "Pewangi Premium",
            calculationTypeSnapshot = "PER_UNIT",
            calculationValueSnapshot = 1_500L,
            calculationBaseAmountSnapshot = 2_500L,
            reason = null,
            approvedByUserId = null,
            createdByUserId = ownerBiz1.id,
            createdAt = baseMillis
        )
        val adj2 = OrderDetailAdjustment(
            id = "adj-2-$id",
            orderItemId = null,
            adjustmentType = OrderAdjustmentType.ADDITIONAL_FEE,
            calculationType = OrderAdjustmentCalculationType.FIXED,
            calculationValue = 2_000L,
            calculatedAmount = 2_000L,
            adjustmentDirection = OrderAdjustmentDirection.ADD,
            serviceAdditionalFeeId = "fee-plastik",
            feeCodeSnapshot = "PLASTIK_WAJIB",
            feeNameSnapshot = "Plastik Packing",
            calculationTypeSnapshot = "FIXED",
            calculationValueSnapshot = 2_000L,
            calculationBaseAmountSnapshot = 80_000L,
            reason = null,
            approvedByUserId = null,
            createdByUserId = ownerBiz1.id,
            createdAt = baseMillis
        )
        return OrderDetail(
            id = id,
            businessId = businessId,
            orderNumber = orderNumber,
            orderStatus = OrderStatus.IN_PROGRESS,
            paymentStatus = PaymentStatus.UNPAID,
            createdAt = baseMillis,
            estimatedCompletionAt = estimatedAt,
            actualCompletedAt = completedAt,
            handedOverAt = handedOverAt,
            notes = notes,
            customerId = "cust-1",
            customerName = "Siti Aminah",
            customerNumber = "PEL-00001",
            subtotal = 80_000L,
            discountTotal = 0L,
            additionalFeeTotal = 5_750L,
            grandTotal = 85_750L,
            items = listOf(item1, item2),
            adjustments = listOf(adj1, adj2)
        )
    }

    private fun <T> renderCompose(
        content: @androidx.compose.runtime.Composable () -> Unit,
        block: (SemanticsNode, ComposeView) -> T
    ): T {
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
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            return block(root, composeView)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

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

    private fun assertNoHorizontalOverflow(root: SemanticsNode, maxWidthPx: Float) {
        fun check(node: SemanticsNode) {
            val bounds = node.boundsInRoot
            if (bounds.width > 0f && bounds.height > 0f) {
                assertTrue(
                    "Horizontal overflow detected: tag=${node.config.getOrNull(SemanticsProperties.TestTag)}, right=${bounds.right}, maxWidth=$maxWidthPx",
                    bounds.right <= maxWidthPx + 2f
                )
                assertTrue(
                    "Negative left bound detected: tag=${node.config.getOrNull(SemanticsProperties.TestTag)}, left=${bounds.left}",
                    bounds.left >= -2f
                )
            }
            node.children.forEach { check(it) }
        }
        check(root)
    }

    private fun collectAllText(node: SemanticsNode): List<String> {
        val out = mutableListOf<String>()
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out.add(it) }
        node.children.forEach { out.addAll(collectAllText(it)) }
        return out
    }

    private fun clickNode(root: SemanticsNode, tag: String) {
        val node = findNodeByTag(root, tag)
            ?: error("SemanticsNode with tag '$tag' not found")
        val action = node.config.getOrNull(SemanticsActions.OnClick)
            ?: error("SemanticsNode '$tag' has no OnClick action")
        assertTrue("Click action returned false for '$tag'", action.action?.invoke() == true)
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

    private fun collectAllTags(node: SemanticsNode): List<String> {
        val tags = mutableListOf<String>()
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tags.add(it) }
        node.children.forEach { tags.addAll(collectAllTags(it)) }
        return tags
    }

    private fun withAppShell(
        fakeRepo: FakeOrderReadRepository,
        initialFilter: OrderFilter,
        block: (ComponentActivity, ComposeView, AppShellViewModel, OrderCreationViewModel) -> Unit
    ) {
        val appShellViewModel = AppShellViewModel().apply {
            openOrdersWithFilter(initialFilter)
        }
        val orderCreationViewModel = createViewModel(fakeRepo).apply {
            syncSessionContext(ownerBiz1)
        }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                val selectedDestination by appShellViewModel.selectedDestination.collectAsState()
                val selectedOrderFilter by appShellViewModel.selectedOrderFilter.collectAsState()
                val customerSearchQuery by appShellViewModel.customerSearchQuery.collectAsState()
                val orderState by orderCreationViewModel.uiState.collectAsState()
                val orderActions = remember {
                    OrderCreationUiActions(
                        onEnsureOrdersLoaded = orderCreationViewModel::ensureOrdersLoaded,
                        onRefreshOrders = orderCreationViewModel::refreshOrdersList,
                        onOpenOrderDetail = orderCreationViewModel::openOrderDetail,
                        onCloseOrderDetail = orderCreationViewModel::closeOrderDetail,
                        onRetryOrderDetail = orderCreationViewModel::retryOrderDetail,
                        onRetryOrderProductionProgress = orderCreationViewModel::retryOrderProductionProgress,
                        onStartProductionStage = orderCreationViewModel::startProductionStage,
                        onCompleteProductionStage = orderCreationViewModel::completeProductionStage,
                        onRetryFailedProductionStageAction = orderCreationViewModel::retryFailedProductionStageAction,
                        onDismissProductionActionFeedback = orderCreationViewModel::dismissProductionActionFeedback
                    )
                }
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = selectedDestination,
                        onSelectDestination = appShellViewModel::selectDestination,
                        homeUiState = HomeUiState(),
                        selectedOrderFilter = selectedOrderFilter,
                        onSelectOrderFilter = appShellViewModel::selectOrderFilter,
                        onOpenOrdersWithFilter = appShellViewModel::openOrdersWithFilter,
                        customerSearchQuery = customerSearchQuery,
                        onCustomerSearchQueryChange = appShellViewModel::updateCustomerSearchQuery,
                        activeUser = ownerBiz1,
                        orderCreationUiState = orderState,
                        orderCreationUiActions = orderActions
                    )
                }
            }
            activity.setContentView(composeView)
            idleCompose(composeView)
            block(activity, composeView, appShellViewModel, orderCreationViewModel)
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

    private class FakeOrderReadRepository(
        var listHandler: suspend (Int, Int) -> OrderListResult = { _, _ -> OrderListResult.Success(emptyList()) },
        var detailHandler: suspend (String) -> OrderDetailResult = { OrderDetailResult.OrderNotFound }
    ) : OrderReadRepository {
        var listCalls = 0
        val requestedDetailIds = mutableListOf<String>()

        override suspend fun listOrders(limit: Int, offset: Int): OrderListResult {
            listCalls++
            return listHandler(limit, offset)
        }

        override suspend fun getOrderDetail(orderId: String): OrderDetailResult {
            requestedDetailIds.add(orderId)
            return detailHandler(orderId)
        }
    }

    private class StubCustomerRepository : CustomerRepository {
        override suspend fun listCustomers(
            query: String,
            statusFilter: CustomerStatusFilter,
            page: Int,
            pageSize: Int
        ): CustomerPageResult = CustomerPageResult.Success(
            CustomerPage(items = emptyList(), page = page, pageSize = pageSize, hasMore = false, totalInBusiness = 0)
        )

        override suspend fun getCustomerDetail(customerId: String, includeArchivedNotes: Boolean): CustomerDetailResult =
            error("Unused in test")

        override suspend fun findDuplicateCandidates(
            name: String,
            phone: String?,
            excludeCustomerId: String?
        ): CustomerDuplicateCheckResult = error("Unused in test")

        override suspend fun createCustomer(
            name: String,
            phone: String?,
            address: String?,
            notes: String?,
            creditLimitAmount: Long?,
            creditLimitReason: String?
        ): CustomerMutationResult = error("Unused in test")

        override suspend fun updateCustomer(
            customerId: String,
            name: String,
            phone: String?,
            address: String?,
            notes: String?
        ): CustomerMutationResult = error("Unused in test")

        override suspend fun archiveCustomer(customerId: String, reason: String?): CustomerMutationResult =
            error("Unused in test")

        override suspend fun reactivateCustomer(customerId: String, reason: String?): CustomerMutationResult =
            error("Unused in test")

        override suspend fun updateCreditLimit(
            customerId: String,
            newCreditLimitAmount: Long?,
            reason: String
        ): CustomerMutationResult = error("Unused in test")

        override suspend fun addNote(
            customerId: String,
            noteType: CustomerNoteType,
            content: String
        ): CustomerNoteMutationResult = error("Unused in test")

        override suspend fun updateNote(
            noteId: String,
            noteType: CustomerNoteType,
            content: String
        ): CustomerNoteMutationResult = error("Unused in test")

        override suspend fun archiveNote(noteId: String): CustomerNoteMutationResult = error("Unused in test")

        override suspend fun deleteNote(noteId: String): CustomerNoteMutationResult = error("Unused in test")

        override suspend fun upsertPreference(
            customerId: String,
            key: String,
            rawValue: String,
            valueType: CustomerPreferenceValueType
        ): CustomerPreferenceMutationResult = error("Unused in test")

        override suspend fun saveOperationalPreferences(
            customerId: String,
            aroma: FragrancePreferenceOption?,
            washHandlings: Set<WashHandlingPreferenceOption>,
            finishing: FinishingPreferenceOption?,
            specialNotes: String
        ): OperationalPreferencesSaveResult = error("Unused in test")

        override suspend fun deletePreference(preferenceId: String): CustomerPreferenceDeleteResult =
            error("Unused in test")

        override suspend fun createFollowUp(
            customerId: String,
            followUpType: CustomerFollowUpType,
            description: String,
            dueAt: Long?,
            assignedUserId: String?
        ): CustomerFollowUpMutationResult = error("Unused in test")

        override suspend fun completeFollowUp(followUpId: String): CustomerFollowUpMutationResult =
            error("Unused in test")

        override suspend fun cancelFollowUp(followUpId: String): CustomerFollowUpMutationResult =
            error("Unused in test")

        override suspend fun listPendingFollowUps(limit: Int, offset: Int): PendingFollowUpListResult =
            error("Unused in test")
    }

    private class StubServiceCatalogRepository : ServiceCatalogRepository {
        override suspend fun getCatalogSnapshot(): ServiceCatalogQueryResult = ServiceCatalogQueryResult.Success(
            ServiceCatalogSnapshot(
                categories = emptyList(),
                services = emptyList(),
                variantsByServiceId = emptyMap(),
                additionalFees = emptyList(),
                canManageCatalog = true
            )
        )

        override suspend fun createService(
            categoryId: String,
            serviceCode: String,
            name: String,
            unitCode: ServiceUnitCode,
            pricingMode: ServicePricingMode,
            basePrice: Long,
            estimatedDurationMinutes: Int?,
            description: String?
        ): ServiceMutationResult = error("Unused in test")

        override suspend fun updateService(
            serviceId: String,
            categoryId: String,
            serviceCode: String,
            name: String,
            unitCode: ServiceUnitCode,
            pricingMode: ServicePricingMode,
            basePrice: Long,
            estimatedDurationMinutes: Int?,
            description: String?
        ): ServiceMutationResult = error("Unused in test")

        override suspend fun setServiceStatus(serviceId: String, status: CatalogStatus): ServiceMutationResult =
            error("Unused in test")

        override suspend fun deleteUnusedService(serviceId: String): CatalogDeleteResult = error("Unused in test")

        override suspend fun createVariant(
            serviceId: String,
            variantCode: String,
            name: String,
            pricingMode: VariantPricingMode,
            fixedPrice: Long?,
            adjustmentType: VariantAdjustmentType?,
            adjustmentValue: Long?,
            minimumWeightGrams: Long?,
            minimumFee: Long?,
            weightRoundingMode: WeightRoundingMode,
            weightRoundingIncrementGrams: Long?,
            estimatedDurationMinutes: Int?,
            cutoffTime: String?
        ): ServiceVariantMutationResult = error("Unused in test")

        override suspend fun updateVariant(
            variantId: String,
            variantCode: String,
            name: String,
            pricingMode: VariantPricingMode,
            fixedPrice: Long?,
            adjustmentType: VariantAdjustmentType?,
            adjustmentValue: Long?,
            minimumWeightGrams: Long?,
            minimumFee: Long?,
            weightRoundingMode: WeightRoundingMode,
            weightRoundingIncrementGrams: Long?,
            estimatedDurationMinutes: Int?,
            cutoffTime: String?
        ): ServiceVariantMutationResult = error("Unused in test")

        override suspend fun setVariantStatus(variantId: String, status: CatalogStatus): ServiceVariantMutationResult =
            error("Unused in test")

        override suspend fun deleteUnusedVariant(variantId: String): CatalogDeleteResult = error("Unused in test")

        override suspend fun createAdditionalFee(
            serviceId: String?,
            feeCode: String,
            name: String,
            applicabilityScope: FeeApplicabilityScope,
            calculationType: FeeCalculationType,
            amount: Long?,
            percentageBasisPoints: Long?,
            isOptional: Boolean,
            applicationMode: FeeApplicationMode,
            description: String?
        ): ServiceAdditionalFeeMutationResult = error("Unused in test")

        override suspend fun updateAdditionalFee(
            feeId: String,
            serviceId: String?,
            feeCode: String,
            name: String,
            applicabilityScope: FeeApplicabilityScope,
            calculationType: FeeCalculationType,
            amount: Long?,
            percentageBasisPoints: Long?,
            isOptional: Boolean,
            applicationMode: FeeApplicationMode,
            description: String?
        ): ServiceAdditionalFeeMutationResult = error("Unused in test")

        override suspend fun setAdditionalFeeStatus(
            feeId: String,
            status: CatalogStatus
        ): ServiceAdditionalFeeMutationResult = error("Unused in test")

        override suspend fun deleteUnusedAdditionalFee(feeId: String): CatalogDeleteResult = error("Unused in test")
    }

    private class StubOrderCreationRepository : OrderCreationRepository {
        override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult = error("Unused in test")
    }
}

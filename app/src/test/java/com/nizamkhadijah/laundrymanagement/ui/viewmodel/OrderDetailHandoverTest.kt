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
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.M4DomainCTestHarness
import com.nizamkhadijah.laundrymanagement.data.repository.OrderHandoverRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ProductionStageRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.QualityControlRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepositoryImpl
import java.time.Duration
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CancelOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ExecuteOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverCancelResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverExecuteResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverListResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverRepository
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.util.concurrent.atomic.AtomicInteger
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
import org.junit.Assert.assertNotEquals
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class OrderDetailHandoverTest {

    private val testDispatcher = StandardTestDispatcher()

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

    private fun ownerUser(h: M4DomainCTestHarness): User = User(
        id = h.ownerAId,
        businessId = h.bizAId,
        displayName = "Owner A",
        phone = "0811111111",
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = h.clockMillis.get(),
        lastLoginAt = null
    )

    private fun productionUser(h: M4DomainCTestHarness): User = User(
        id = h.productionEmpId,
        businessId = h.bizAId,
        displayName = "Staf Produksi",
        phone = "0811111112",
        role = UserRole.EMPLOYEE,
        status = UserStatus.ACTIVE,
        createdAt = h.clockMillis.get(),
        lastLoginAt = null
    )

    private fun cashierUser(h: M4DomainCTestHarness): User = User(
        id = h.cashierEmpId,
        businessId = h.bizAId,
        displayName = "Kasir",
        phone = "0811111113",
        role = UserRole.EMPLOYEE,
        status = UserStatus.ACTIVE,
        createdAt = h.clockMillis.get(),
        lastLoginAt = null
    )

    private fun createHandoverRepo(h: M4DomainCTestHarness): OrderHandoverRepositoryImpl =
        OrderHandoverRepositoryImpl(
            database = h.db,
            sessionStore = h.sessionStore,
            handoverPolicyStore = h.handoverPolicyStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            payloadHasher = h.payloadHasher,
            ioDispatcher = testDispatcher,
            utcTimeProvider = { h.clockMillis.get() }
        )

    private fun createViewModel(
        h: M4DomainCTestHarness,
        handoverRepoOverride: OrderHandoverRepository? = null,
        policyStoreOverride: HandoverPolicyStore? = null
    ): OrderCreationViewModel {
        val jcs = Rfc8785JcsCanonicalizer()
        val calculator = OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcs),
            jcsCanonicalizer = jcs
        )
        val stageRepo = ProductionStageRepositoryImpl(
            database = h.db,
            sessionStore = h.sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { h.clockMillis.get() }
        )
        val qcRepo = QualityControlRepositoryImpl(
            database = h.db,
            sessionStore = h.sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            payloadHasher = h.payloadHasher,
            ioDispatcher = testDispatcher,
            utcTimeProvider = { h.clockMillis.get() }
        )
        val handoverRepo = handoverRepoOverride ?: createHandoverRepo(h)
        val permRepo = UserPermissionRepositoryImpl(
            database = h.db,
            sessionStore = h.sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { h.clockMillis.get() }
        )
        return OrderCreationViewModel(
            customerRepository = CustomerRepositoryImpl(
                database = h.db,
                sessionStore = h.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { h.clockMillis.get() }
            ),
            serviceCatalogRepository = ServiceCatalogRepositoryImpl(
                database = h.db,
                sessionStore = h.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { h.clockMillis.get() }
            ),
            orderCreationCalculator = calculator,
            orderCreationRepository = h.createOrderCreationRepo(),
            orderReadRepository = OrderReadRepositoryImpl(
                database = h.db,
                sessionStore = h.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher
            ),
            uuidProvider = { "vm-ho-uuid-${java.util.UUID.randomUUID()}" },
            productionStageRepository = stageRepo,
            userPermissionRepository = permRepo,
            qualityControlRepository = qcRepo,
            orderHandoverRepository = handoverRepo,
            handoverPolicyStore = policyStoreOverride ?: h.handoverPolicyStore
        )
    }

    @Test
    fun `ho_1_order_not_ready_for_handover_shows_blockers_and_confirm_packing_refreshes_handover_readiness`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-1", kgGrams = 2_500L, pcsQty = 3)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()

            // Before stages complete -> packing not ready & handover not ready
            val initialState = vm.uiState.value
            assertNull(initialState.lastConfirmedPackingResult)
            assertEquals(OrderStatus.RECEIVED, initialState.productionOrderStatus)
            assertEquals(2, initialState.itemRemaining.size)
            assertTrue(initialState.handovers.isEmpty())

            // Clicking packing confirm while blockers remain triggers GateRejected and surfaces blockers
            vm.confirmPackingReady()
            advanceUntilIdle()
            assertNull(vm.uiState.value.lastConfirmedPackingResult)
            assertTrue(vm.uiState.value.packingGateBlockers.isNotEmpty())
            assertNotNull(vm.uiState.value.packingGateErrorMessage)

            // Complete pre-handover stages -> confirm packing -> refreshes order status & handover readiness
            h.completeAllPreHandoverStages(order.id)
            vm.retryOrderDetail()
            advanceUntilIdle()

            vm.confirmPackingReady()
            advanceUntilIdle()
            val readyState = vm.uiState.value
            assertNotNull(readyState.lastConfirmedPackingResult)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, readyState.productionOrderStatus)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, readyState.selectedOrderDetail?.orderStatus)
            assertTrue(readyState.canExecuteHandover)
        }
    }

    @Test
    fun `ho_2_full_handover_on_paid_ready_order_transitions_to_handed_over_and_populates_history`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-2", kgGrams = 2_500L, pcsQty = 3)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            h.completeAllPreHandoverStages(order.id)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()

            vm.confirmPackingReady()
            advanceUntilIdle()
            assertEquals(OrderStatus.READY_FOR_HANDOVER, vm.uiState.value.selectedOrderDetail?.orderStatus)

            // Open execute dialog -> pre-filled with remaining quantities (2500g, 3pcs)
            val kgItemId = order.items[0].id
            val pcsItemId = order.items[1].id
            vm.openExecuteHandoverDialog()
            val dialog = vm.uiState.value.executeHandoverDialog!!
            assertEquals(2, dialog.items.size)
            assertTrue(dialog.items.all { it.isSelected })
            assertEquals("2500", dialog.items.first { it.orderItemId == kgItemId }.quantityInput)
            assertEquals("3", dialog.items.first { it.orderItemId == pcsItemId }.quantityInput)

            vm.updateExecuteHandoverRecipientName("Budi Santoso")
            vm.updateExecuteHandoverRecipientRelation("Suami")
            vm.updateExecuteHandoverNotes("Sudah dicek bersama")

            vm.proceedToExecuteHandoverConfirmation()
            assertTrue(vm.uiState.value.executeHandoverDialog!!.isConfirmationStep)

            vm.submitExecuteHandover()
            advanceUntilIdle()

            val after = vm.uiState.value
            assertFalse(after.isExecutingHandover)
            assertNull(after.executeHandoverDialog)
            assertNull(after.handoverActionError)
            assertNotNull(after.handoverActionSuccessMessage)
            assertEquals(OrderStatus.HANDED_OVER, after.productionOrderStatus)
            assertEquals(OrderStatus.HANDED_OVER, after.selectedOrderDetail?.orderStatus)
            assertTrue(after.itemRemaining.all { it.remainingQuantity == 0 })
            assertEquals(1, after.handovers.size)

            val ho = after.handovers.single()
            assertEquals(1L, ho.handoverNumber)
            assertEquals(OrderHandoverStatus.COMPLETED, ho.handoverStatus)
            assertEquals("Budi Santoso", ho.recipientName)
            assertEquals("Suami", ho.recipientRelation)
            assertEquals("Sudah dicek bersama", ho.notes)
            assertEquals(h.ownerAId, ho.handedOverByUserId)
            assertFalse(ho.paymentOverrideUsed)
            assertEquals(1, after.ordersList.count { it.id == order.id && it.orderStatus == OrderStatus.HANDED_OVER })
        }
    }

    @Test
    fun `ho_3_partial_handover_enabled_allows_partial_quantities_and_second_handover_completes_remaining`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            h.workflowRepo.setPartialHandoverEnabled(true)

            val order = h.createMixedOrder("ho-test-3", kgGrams = 2_500L, pcsQty = 3)
            val kgItemId = order.items[0].id
            val pcsItemId = order.items[1].id
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            h.completeAllPreHandoverStages(order.id)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()
            vm.confirmPackingReady()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPartialHandoverEnabled)

            // First handover: partial (1_000g KG + 1 PCS)
            vm.openExecuteHandoverDialog()
            vm.updateExecuteHandoverItemQuantity(kgItemId, "1000")
            vm.updateExecuteHandoverItemQuantity(pcsItemId, "1")
            vm.updateExecuteHandoverRecipientName("Siti")
            vm.proceedToExecuteHandoverConfirmation()
            vm.submitExecuteHandover()
            advanceUntilIdle()

            val afterFirst = vm.uiState.value
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, afterFirst.productionOrderStatus)
            assertEquals(1, afterFirst.handovers.size)
            assertEquals(1_500, afterFirst.itemRemaining.first { it.orderItemId == kgItemId }.remainingQuantity)
            assertEquals(2, afterFirst.itemRemaining.first { it.orderItemId == pcsItemId }.remainingQuantity)

            // Second handover: remaining 1_500g KG + 2 PCS pre-filled automatically
            vm.openExecuteHandoverDialog()
            val secondDialog = vm.uiState.value.executeHandoverDialog!!
            assertEquals("1500", secondDialog.items.first { it.orderItemId == kgItemId }.quantityInput)
            assertEquals("2", secondDialog.items.first { it.orderItemId == pcsItemId }.quantityInput)
            vm.updateExecuteHandoverRecipientName("Siti")
            vm.proceedToExecuteHandoverConfirmation()
            vm.submitExecuteHandover()
            advanceUntilIdle()

            val afterSecond = vm.uiState.value
            assertEquals(OrderStatus.HANDED_OVER, afterSecond.productionOrderStatus)
            assertEquals(2, afterSecond.handovers.size)
            assertTrue(afterSecond.itemRemaining.all { it.remainingQuantity == 0 })
        }
    }

    @Test
    fun `ho_4_partial_handover_disabled_policy_locks_full_remaining_and_rejects_partial_request`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            h.workflowRepo.setPartialHandoverEnabled(false)

            val order = h.createMixedOrder("ho-test-4", kgGrams = 2_500L, pcsQty = 3)
            val kgItemId = order.items[0].id
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            h.completeAllPreHandoverStages(order.id)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()
            vm.confirmPackingReady()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPartialHandoverEnabled)

            // UI dialog locks selection & quantity to full remaining
            vm.openExecuteHandoverDialog()
            vm.toggleExecuteHandoverItem(kgItemId, false)
            vm.updateExecuteHandoverItemQuantity(kgItemId, "500")
            val lockedDialog = vm.uiState.value.executeHandoverDialog!!
            assertFalse(lockedDialog.isPartialHandoverEnabled)
            assertTrue(lockedDialog.items.first { it.orderItemId == kgItemId }.isSelected)
            assertEquals("2500", lockedDialog.items.first { it.orderItemId == kgItemId }.quantityInput)

            // Backend still strictly enforces PartialHandoverDisabled when partial policy is disabled
            val partialBackendRes = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "direct-partial-check",
                    items = listOf(
                        com.nizamkhadijah.laundrymanagement.domain.production.HandoverItemInput(kgItemId, 500)
                    )
                )
            )
            assertTrue(partialBackendRes is OrderHandoverExecuteResult.PartialHandoverDisabled)
        }
    }

    @Test
    fun `ho_5_unpaid_order_without_override_is_rejected_with_payment_required`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-5", kgGrams = 2_000L, pcsQty = 1)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.UNPAID)
            h.completeAllPreHandoverStages(order.id)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()
            vm.confirmPackingReady()
            advanceUntilIdle()

            vm.openExecuteHandoverDialog()
            vm.updateExecuteHandoverRecipientName("Andi")
            vm.proceedToExecuteHandoverConfirmation()
            vm.submitExecuteHandover()
            advanceUntilIdle()

            val after = vm.uiState.value
            assertNotNull(after.executeHandoverDialog)
            assertNotNull(after.executeHandoverDialog?.validationError)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, after.productionOrderStatus)
            assertTrue(after.handovers.isEmpty())
        }
    }

    @Test
    fun `ho_6_unpaid_order_with_valid_owner_override_succeeds_and_persists_override_reason`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-6", kgGrams = 2_000L, pcsQty = 2)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.UNPAID)
            h.completeAllPreHandoverStages(order.id)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()
            vm.confirmPackingReady()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.canOverrideHandoverPayment)

            vm.openExecuteHandoverDialog()
            vm.toggleExecuteHandoverPaymentOverride(true)
            // Blank override reason is blocked
            vm.updateExecuteHandoverOverrideReason("   ")
            vm.proceedToExecuteHandoverConfirmation()
            assertFalse(vm.uiState.value.executeHandoverDialog!!.isConfirmationStep)
            assertNotNull(vm.uiState.value.executeHandoverDialog!!.validationError)

            vm.updateExecuteHandoverOverrideReason("Langganan bayar transfer besok")
            vm.updateExecuteHandoverRecipientName("Dewi")
            vm.proceedToExecuteHandoverConfirmation()
            assertTrue(vm.uiState.value.executeHandoverDialog!!.isConfirmationStep)

            vm.submitExecuteHandover()
            advanceUntilIdle()

            val after = vm.uiState.value
            assertNull(after.executeHandoverDialog)
            assertEquals(OrderStatus.HANDED_OVER, after.productionOrderStatus)
            val ho = after.handovers.single()
            assertTrue(ho.paymentOverrideUsed)
            assertEquals("Langganan bayar transfer besok", ho.overrideReason)
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_EXECUTED, AuditEntityType.ORDER_HANDOVER, ho.id).size
            )
        }
    }

    @Test
    fun `ho_7_non_owner_and_missing_override_permission_cannot_see_or_execute_override`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            // Grant CASHIER HANDOVER_EXECUTE and even grant PRODUCTION_HANDOVER_PAYMENT_OVERRIDE:
            // non-OWNER role MUST STILL be denied Owner Override!
            h.grantPermission(h.cashierEmpId, PermissionCode.HANDOVER_EXECUTE, true)
            h.grantPermission(h.cashierEmpId, PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE, true)

            val order = h.createMixedOrder("ho-test-7", kgGrams = 2_000L, pcsQty = 1)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.UNPAID)
            h.completeAllPreHandoverStages(order.id)
            h.qcRepo.confirmPackingReady(order.id)

            h.switchToCashierEmployee()
            val vmCashier = createViewModel(h)
            vmCashier.syncSessionContext(cashierUser(h))
            vmCashier.openOrderDetail(order.id)
            advanceUntilIdle()

            assertTrue(vmCashier.uiState.value.canExecuteHandover)
            assertFalse(vmCashier.uiState.value.canOverrideHandoverPayment)
            vmCashier.openExecuteHandoverDialog()
            assertFalse(vmCashier.uiState.value.executeHandoverDialog!!.canUsePaymentOverride)
            // Coordinator ignores toggle attempt when unauthorized
            vmCashier.toggleExecuteHandoverPaymentOverride(true)
            assertFalse(vmCashier.uiState.value.executeHandoverDialog!!.paymentOverrideUsed)

            // Direct repository check also rejects non-Owner override
            val directAttempt = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "cashier-override-attempt",
                    items = listOf(com.nizamkhadijah.laundrymanagement.domain.production.HandoverItemInput(order.items[0].id, 2_000)),
                    paymentOverrideUsed = true,
                    overrideReason = "Coba override non-owner"
                )
            )
            assertTrue(directAttempt is OrderHandoverExecuteResult.AuthorizationFailure)
            assertEquals(ProductionAuthFailureReason.OWNER_ONLY_REQUIRED, (directAttempt as OrderHandoverExecuteResult.AuthorizationFailure).reason)

            // Production employee without HANDOVER_EXECUTE cannot execute handover
            h.switchToProductionEmployee()
            val vmProd = createViewModel(h)
            vmProd.syncSessionContext(productionUser(h))
            vmProd.openOrderDetail(order.id)
            advanceUntilIdle()
            assertFalse(vmProd.uiState.value.canExecuteHandover)
            assertFalse(vmProd.uiState.value.canOverrideHandoverPayment)
        }
    }

    @Test
    fun `ho_8_cancel_handover_requires_permission_and_reason_and_recalculates_remaining_and_status`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-8", kgGrams = 2_000L, pcsQty = 2)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            h.completeAllPreHandoverStages(order.id)

            val vmOwner = createViewModel(h)
            vmOwner.syncSessionContext(ownerUser(h))
            vmOwner.openOrderDetail(order.id)
            advanceUntilIdle()
            vmOwner.confirmPackingReady()
            advanceUntilIdle()

            // Execute full handover
            vmOwner.openExecuteHandoverDialog()
            vmOwner.updateExecuteHandoverRecipientName("Rudi")
            vmOwner.proceedToExecuteHandoverConfirmation()
            vmOwner.submitExecuteHandover()
            advanceUntilIdle()
            val handover = vmOwner.uiState.value.handovers.single()
            assertEquals(OrderStatus.HANDED_OVER, vmOwner.uiState.value.productionOrderStatus)

            // Production employee without HANDOVER_CANCEL cannot cancel
            h.switchToProductionEmployee()
            val vmProd = createViewModel(h)
            vmProd.syncSessionContext(productionUser(h))
            vmProd.openOrderDetail(order.id)
            advanceUntilIdle()
            assertFalse(vmProd.uiState.value.canCancelHandover)
            vmProd.openCancelHandoverDialog(handover)
            assertNull(vmProd.uiState.value.cancelHandoverDialog)

            // Switch back to Owner -> cancel with blank reason is rejected, then valid reason succeeds
            h.switchToOwnerA()
            vmOwner.openCancelHandoverDialog(handover)
            vmOwner.updateCancelHandoverReason("   ")
            vmOwner.proceedToCancelHandoverConfirmation()
            assertFalse(vmOwner.uiState.value.cancelHandoverDialog!!.isConfirmationStep)
            assertNotNull(vmOwner.uiState.value.cancelHandoverDialog!!.validationError)

            vmOwner.updateCancelHandoverReason("Salah serah bungkusan pelanggan")
            vmOwner.proceedToCancelHandoverConfirmation()
            assertTrue(vmOwner.uiState.value.cancelHandoverDialog!!.isConfirmationStep)

            vmOwner.submitCancelHandover()
            advanceUntilIdle()

            val afterCancel = vmOwner.uiState.value
            assertNull(afterCancel.cancelHandoverDialog)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, afterCancel.productionOrderStatus)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, afterCancel.selectedOrderDetail?.orderStatus)
            assertEquals(OrderHandoverStatus.CANCELLED, afterCancel.handovers.single().handoverStatus)
            assertEquals(2_000, afterCancel.itemRemaining.first { it.orderItemId == order.items[0].id }.remainingQuantity)
            assertEquals(2, afterCancel.itemRemaining.first { it.orderItemId == order.items[1].id }.remainingQuantity)
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, handover.id).size
            )
        }
    }

    @Test
    fun `ho_9_double_submit_and_idempotency_key_preservation_regeneration_and_conflict_handling`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-9", kgGrams = 2_000L, pcsQty = 1)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            h.completeAllPreHandoverStages(order.id)
            h.qcRepo.confirmPackingReady(order.id)

            val dispatches = AtomicInteger(0)
            val gate = CompletableDeferred<Unit>()
            val failOnceWithDbError = AtomicInteger(0)
            val simulateConflictOnce = AtomicInteger(0)
            val seenKeys = mutableListOf<String>()

            val realHandoverRepo = createHandoverRepo(h)
            val gatedRepo = object : OrderHandoverRepository {
                override suspend fun getOrderHandoverSummary(orderId: String): OrderHandoverListResult =
                    realHandoverRepo.getOrderHandoverSummary(orderId)

                override suspend fun executeHandover(request: ExecuteOrderHandoverRequest): OrderHandoverExecuteResult {
                    val idx = dispatches.incrementAndGet()
                    seenKeys.add(request.idempotencyKey)
                    if (idx == 1) gate.await()
                    if (failOnceWithDbError.getAndSet(0) == 1) {
                        return OrderHandoverExecuteResult.DatabaseError("Simulasi gangguan database sementara")
                    }
                    if (simulateConflictOnce.getAndSet(0) == 1) {
                        return OrderHandoverExecuteResult.IdempotencyConflict(
                            existingHandoverId = "ho-existing-conflict",
                            message = "Kunci idempoten bentrok dengan payload berbeda."
                        )
                    }
                    return realHandoverRepo.executeHandover(request)
                }

                override suspend fun cancelHandover(request: CancelOrderHandoverRequest): OrderHandoverCancelResult =
                    realHandoverRepo.cancelHandover(request)
            }

            val vm = createViewModel(h, handoverRepoOverride = gatedRepo)
            vm.syncSessionContext(ownerUser(h))
            vm.openOrderDetail(order.id)
            advanceUntilIdle()

            vm.openExecuteHandoverDialog()
            vm.updateExecuteHandoverRecipientName("Tono")
            val initialKey = vm.uiState.value.executeHandoverDialog!!.idempotencyKey
            vm.proceedToExecuteHandoverConfirmation()

            // 1. Double-submit rapid taps -> only 1 dispatch
            failOnceWithDbError.set(1)
            vm.submitExecuteHandover()
            vm.submitExecuteHandover()
            testDispatcher.scheduler.runCurrent()
            assertEquals(1, dispatches.get())
            assertTrue(vm.uiState.value.isExecutingHandover)

            // Gate fails with DatabaseError -> key preserved for unchanged retry
            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isExecutingHandover)
            assertEquals(initialKey, vm.uiState.value.executeHandoverDialog!!.idempotencyKey)

            // 2. Editing payload after prior submit attempt regenerates idempotencyKey automatically
            vm.backToExecuteHandoverForm()
            vm.updateExecuteHandoverNotes("Catatan diubah setelah gagal")
            val regeneratedAfterEditKey = vm.uiState.value.executeHandoverDialog!!.idempotencyKey
            assertNotEquals(initialKey, regeneratedAfterEditKey)

            // 3. Simulate IdempotencyConflict -> sets conflict flag -> user regenerates key -> retry succeeds
            simulateConflictOnce.set(1)
            vm.proceedToExecuteHandoverConfirmation()
            vm.submitExecuteHandover()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.executeHandoverDialog!!.isIdempotencyConflict)

            vm.regenerateHandoverIdempotencyKey()
            val afterConflictRegenKey = vm.uiState.value.executeHandoverDialog!!.idempotencyKey
            assertNotEquals(regeneratedAfterEditKey, afterConflictRegenKey)
            assertFalse(vm.uiState.value.executeHandoverDialog!!.isIdempotencyConflict)

            vm.submitExecuteHandover()
            advanceUntilIdle()
            assertNull(vm.uiState.value.executeHandoverDialog)
            assertEquals(OrderStatus.HANDED_OVER, vm.uiState.value.productionOrderStatus)
            assertEquals(1, vm.uiState.value.handovers.size)
        }
    }

    @Test
    fun `ho_10_compose_ui_renders_11sp_order_number_handover_card_execute_and_cancel_dialogs`() = runTest(testDispatcher) {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("ho-test-10", kgGrams = 2_500L, pcsQty = 2)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            h.completeAllPreHandoverStages(order.id)

            val vm = createViewModel(h)
            vm.syncSessionContext(ownerUser(h))
            val appShellVm = AppShellViewModel().apply {
                openOrdersWithFilter(OrderFilter.ALL)
            }

            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = controller.get()
                val composeView = ComposeView(activity)
                composeView.setContent {
                    val selectedDestination by appShellVm.selectedDestination.collectAsState()
                    val selectedOrderFilter by appShellVm.selectedOrderFilter.collectAsState()
                    val customerSearchQuery by appShellVm.customerSearchQuery.collectAsState()
                    val orderState by vm.uiState.collectAsState()
                    val actions = remember {
                        OrderCreationUiActions(
                            onEnsureOrdersLoaded = vm::ensureOrdersLoaded,
                            onRefreshOrders = vm::refreshOrdersList,
                            onOpenOrderDetail = vm::openOrderDetail,
                            onCloseOrderDetail = vm::closeOrderDetail,
                            onRetryOrderDetail = vm::retryOrderDetail,
                            onRetryOrderProductionProgress = vm::retryOrderProductionProgress,
                            onStartProductionStage = vm::startProductionStage,
                            onCompleteProductionStage = vm::completeProductionStage,
                            onRetryFailedProductionStageAction = vm::retryFailedProductionStageAction,
                            onDismissProductionActionFeedback = vm::dismissProductionActionFeedback,
                            onRetryOrderQualityControl = vm::retryOrderQualityControl,
                            onOpenRecordQcDialog = vm::openRecordQcDialog,
                            onDismissRecordQcDialog = vm::dismissRecordQcDialog,
                            onSelectRecordQcStatus = vm::selectRecordQcStatus,
                            onUpdateRecordQcNotes = vm::updateRecordQcNotes,
                            onAddDraftQcFinding = vm::addDraftQcFinding,
                            onRemoveDraftQcFinding = vm::removeDraftQcFinding,
                            onUpdateDraftQcFindingCode = vm::updateDraftQcFindingCode,
                            onUpdateDraftQcFindingType = vm::updateDraftQcFindingType,
                            onUpdateDraftQcFindingSeverity = vm::updateDraftQcFindingSeverity,
                            onUpdateDraftQcFindingDescription = vm::updateDraftQcFindingDescription,
                            onRegenerateQcIdempotencyKey = vm::regenerateQcIdempotencyKey,
                            onSubmitRecordQc = vm::submitRecordQc,
                            onOpenResolveFindingDialog = vm::openResolveFindingDialog,
                            onOpenAcceptFindingDialog = vm::openAcceptFindingDialog,
                            onDismissFindingActionDialog = vm::dismissFindingActionDialog,
                            onUpdateFindingActionNotes = vm::updateFindingActionNotes,
                            onSubmitFindingAction = vm::submitFindingAction,
                            onConfirmPackingReady = vm::confirmPackingReady,
                            onRetryFailedQcAction = vm::retryFailedQcAction,
                            onDismissQcFeedback = vm::dismissQcFeedback,
                            onRetryOrderHandoverSummary = vm::retryOrderHandoverSummary,
                            onOpenExecuteHandoverDialog = vm::openExecuteHandoverDialog,
                            onDismissExecuteHandoverDialog = vm::dismissExecuteHandoverDialog,
                            onToggleExecuteHandoverItem = vm::toggleExecuteHandoverItem,
                            onUpdateExecuteHandoverItemQuantity = vm::updateExecuteHandoverItemQuantity,
                            onUpdateExecuteHandoverRecipientName = vm::updateExecuteHandoverRecipientName,
                            onUpdateExecuteHandoverRecipientRelation = vm::updateExecuteHandoverRecipientRelation,
                            onUpdateExecuteHandoverNotes = vm::updateExecuteHandoverNotes,
                            onToggleExecuteHandoverPaymentOverride = vm::toggleExecuteHandoverPaymentOverride,
                            onUpdateExecuteHandoverOverrideReason = vm::updateExecuteHandoverOverrideReason,
                            onProceedToExecuteHandoverConfirmation = vm::proceedToExecuteHandoverConfirmation,
                            onBackToExecuteHandoverForm = vm::backToExecuteHandoverForm,
                            onRegenerateHandoverIdempotencyKey = vm::regenerateHandoverIdempotencyKey,
                            onSubmitExecuteHandover = vm::submitExecuteHandover,
                            onOpenCancelHandoverDialog = vm::openCancelHandoverDialog,
                            onDismissCancelHandoverDialog = vm::dismissCancelHandoverDialog,
                            onUpdateCancelHandoverReason = vm::updateCancelHandoverReason,
                            onProceedToCancelHandoverConfirmation = vm::proceedToCancelHandoverConfirmation,
                            onBackToCancelHandoverForm = vm::backToCancelHandoverForm,
                            onRegenerateCancelHandoverIdempotencyKey = vm::regenerateCancelHandoverIdempotencyKey,
                            onSubmitCancelHandover = vm::submitCancelHandover,
                            onRetryFailedHandoverAction = vm::retryFailedHandoverAction,
                            onDismissHandoverFeedback = vm::dismissHandoverFeedback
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
                            activeUser = ownerUser(h),
                            orderCreationUiState = orderState,
                            orderCreationUiActions = actions
                        )
                    }
                }
                activity.setContentView(composeView)
                idleCompose(composeView)

                // 1. Order list number typography is uniform 11.sp FontWeight.Normal
                val listRoot = getUnmergedRoot(composeView)
                val listOrderNum = findNodeByTag(listRoot, "orders_list_item_order_number_${order.id}")!!
                val listLayout = getTextLayoutResult(listOrderNum)
                assertEquals(11.sp, listLayout.layoutInput.style.fontSize)
                assertEquals(FontWeight.Normal, listLayout.layoutInput.style.fontWeight)

                // 2. Open Order Detail -> check 11.sp order number + confirm packing + check handover card
                clickNode(listRoot, "orders_list_item_${order.id}")
                idleCompose(composeView)

                val detailRoot = getUnmergedRoot(composeView)
                val detailOrderNum = findNodeByTag(detailRoot, "order_detail_order_number")!!
                val detailLayout = getTextLayoutResult(detailOrderNum)
                assertEquals(11.sp, detailLayout.layoutInput.style.fontSize)
                assertEquals(FontWeight.Normal, detailLayout.layoutInput.style.fontWeight)

                vm.confirmPackingReady()
                idleCompose(composeView)

                // Scroll to bottom so handover card is composed
                val scrollTarget = findNodeByTag(getUnmergedRoot(composeView), "order_detail_screen")!!
                scrollTarget.config.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(6)
                idleCompose(composeView)

                val scrolledRoot = getUnmergedRoot(composeView)
                assertNotNull(findNodeByTag(scrolledRoot, "order_detail_handover_card"))
                assertNotNull(findNodeByTag(scrolledRoot, "order_detail_handover_policy_badge"))

                // 3. Click execute handover CTA -> ExecuteHandoverDialog appears
                clickNode(scrolledRoot, "order_detail_handover_execute_button")
                idleCompose(composeView)
                assertNotNull(vm.uiState.value.executeHandoverDialog)

                vm.updateExecuteHandoverRecipientName("Ani UI")
                vm.proceedToExecuteHandoverConfirmation()
                vm.submitExecuteHandover()
                idleCompose(composeView)

                val afterHo = vm.uiState.value
                assertEquals(1, afterHo.handovers.size)
                val hoId = afterHo.handovers.single().id
                val afterHoRoot = getUnmergedRoot(composeView)
                assertNotNull(findNodeByTag(afterHoRoot, "order_detail_handover_item_$hoId"))
                assertNotNull(findNodeByTag(afterHoRoot, "order_detail_handover_cancel_$hoId"))

                // 4. Click cancel handover button -> CancelHandoverDialog appears & cancels cleanly
                clickNode(afterHoRoot, "order_detail_handover_cancel_$hoId")
                idleCompose(composeView)
                assertNotNull(vm.uiState.value.cancelHandoverDialog)

                vm.updateCancelHandoverReason("Batal uji UI")
                vm.proceedToCancelHandoverConfirmation()
                vm.submitCancelHandover()
                idleCompose(composeView)

                assertEquals(OrderHandoverStatus.CANCELLED, vm.uiState.value.handovers.single().handoverStatus)
                assertEquals(OrderStatus.READY_FOR_HANDOVER, vm.uiState.value.productionOrderStatus)
            } finally {
                controller.pause().stop().destroy()
                testDispatcher.scheduler.advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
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

    private fun getUnmergedRoot(composeView: ComposeView): SemanticsNode {
        return findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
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

    private fun getTextLayoutResult(node: SemanticsNode): TextLayoutResult {
        val list = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("Node has no GetTextLayoutResult action")
        assertTrue(action.action?.invoke(list) == true)
        return list.single()
    }
}

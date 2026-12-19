package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.ResolvedOrderItemMaster
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverRepository
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckFindingModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QualityControlRepository
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class OrderCreationViewModel(
    private val customerRepository: CustomerRepository,
    private val serviceCatalogRepository: ServiceCatalogRepository,
    private val orderCreationCalculator: OrderCreationCalculator,
    private val orderCreationRepository: OrderCreationRepository,
    private val orderReadRepository: OrderReadRepository? = null,
    private val uuidProvider: () -> String = { UUID.randomUUID().toString() },
    private val productionStageRepository: ProductionStageRepository? = null,
    private val userPermissionRepository: UserPermissionRepository? = null,
    private val qualityControlRepository: QualityControlRepository? = null,
    private val orderHandoverRepository: OrderHandoverRepository? = null,
    private val handoverPolicyStore: HandoverPolicyStore? = null,
    private val paymentRepository: PaymentRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(OrderCreationUiState())
    val uiState: StateFlow<OrderCreationUiState> = _uiState.asStateFlow()

    private val customerLoadVersion = AtomicLong(0L)
    private val catalogLoadVersion = AtomicLong(0L)
    private val ordersLoadVersion = AtomicLong(0L)
    private val orderDetailVersion = AtomicLong(0L)
    private val productionLoadVersion = AtomicLong(0L)
    private val productionMutationVersion = AtomicLong(0L)
    private val submitVersion = AtomicLong(0L)

    private var customerSearchJob: Job? = null
    private var customerLoadJob: Job? = null
    private var catalogLoadJob: Job? = null
    private var ordersLoadJob: Job? = null
    private var orderDetailJob: Job? = null
    private var productionLoadJob: Job? = null
    private var productionMutationJob: Job? = null
    private var submitJob: Job? = null

    @Volatile
    private var submissionInFlight: Boolean = false

    @Volatile
    private var stageMutationInFlight: Boolean = false

    private val handoverCoordinator by lazy {
        OrderHandoverCoordinator(
            scope = viewModelScope,
            uiState = _uiState,
            orderHandoverRepository = orderHandoverRepository,
            handoverPolicyStore = handoverPolicyStore,
            productionStageRepository = productionStageRepository,
            qualityControlRepository = qualityControlRepository,
            orderReadRepository = orderReadRepository,
            userPermissionRepository = userPermissionRepository,
            uuidProvider = uuidProvider
        )
    }

    private val qcCoordinator by lazy {
        OrderQcCoordinator(
            scope = viewModelScope,
            uiState = _uiState,
            qualityControlRepository = qualityControlRepository,
            productionStageRepository = productionStageRepository,
            orderReadRepository = orderReadRepository,
            userPermissionRepository = userPermissionRepository,
            uuidProvider = uuidProvider,
            onOrderStateMutated = { mutatedOrderId ->
                if (orderHandoverRepository != null) {
                    handoverCoordinator.loadHandoverSummaryForOrder(mutatedOrderId)
                }
            }
        )
    }

    private val paymentCoordinator by lazy {
        OrderPaymentCoordinator(
            scope = viewModelScope,
            uiState = _uiState,
            paymentRepository = paymentRepository,
            orderReadRepository = orderReadRepository,
            uuidProvider = uuidProvider,
            onOrdersListRefreshNeeded = { refreshOrdersList() }
        )
    }

    fun syncSessionContext(activeUser: User?) {
        val nextBiz = activeUser?.businessId?.trim().orEmpty()
        val nextActor = activeUser?.id?.trim().orEmpty()
        val nextRole = activeUser?.role
        val current = _uiState.value
        val hasExistingSession = current.activeBusinessId.isNotEmpty() || current.activeActorId.isNotEmpty()
        val sessionChanged = current.activeBusinessId != nextBiz ||
            current.activeActorId != nextActor ||
            current.activeActorRole != nextRole
        if (!sessionChanged) return

        if (hasExistingSession) {
            resetForSessionChange()
        }
        if (nextBiz.isNotEmpty() || nextActor.isNotEmpty() || nextRole != null) {
            _uiState.update {
                it.copy(
                    activeBusinessId = nextBiz,
                    activeActorId = nextActor,
                    activeActorRole = nextRole
                )
            }
        }
    }

    fun ensureOrdersLoaded() {
        val state = _uiState.value
        if (!state.hasLoadedOrders && !state.isOrdersLoading) {
            refreshOrdersList()
        }
    }

    fun refreshOrdersList() {
        if (orderReadRepository == null) {
            _uiState.update {
                it.copy(
                    isOrdersLoading = false,
                    hasLoadedOrders = true,
                    ordersLoadError = null
                )
            }
            return
        }
        val version = ordersLoadVersion.incrementAndGet()
        ordersLoadJob?.cancel()
        _uiState.update {
            it.copy(
                isOrdersLoading = true,
                ordersLoadError = null
            )
        }
        ordersLoadJob = viewModelScope.launch {
            try {
                val result = orderReadRepository.listOrders(limit = 50, offset = 0)
                if (ordersLoadVersion.get() != version) return@launch
                when (result) {
                    is OrderListResult.Success -> {
                        _uiState.update {
                            it.copy(
                                ordersList = result.orders,
                                isOrdersLoading = false,
                                hasLoadedOrders = true,
                                ordersLoadError = null
                            )
                        }
                    }
                    OrderListResult.UnauthenticatedSession,
                    OrderListResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                ordersList = emptyList(),
                                isOrdersLoading = false,
                                hasLoadedOrders = true,
                                ordersLoadError = "Sesi login tidak aktif. Silakan masuk ulang."
                            )
                        }
                    }
                    is OrderListResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                isOrdersLoading = false,
                                hasLoadedOrders = true,
                                ordersLoadError = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (ordersLoadVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isOrdersLoading = false,
                            hasLoadedOrders = true,
                            ordersLoadError = "Gagal memuat daftar pesanan. Silakan coba lagi."
                        )
                    }
                }
            }
        }
    }

    fun openOrderDetail(orderId: String) {
        productionMutationVersion.incrementAndGet()
        productionMutationJob?.cancel()
        stageMutationInFlight = false
        qcCoordinator.cancelMutationsForOrderSwitch()
        handoverCoordinator.cancelMutationsForOrderSwitch()
        paymentCoordinator.cancelMutationsForOrderSwitch()
        loadOrderDetail(orderId)
        loadOrderProductionProgress(orderId)
        qcCoordinator.loadQualityChecksForOrder(orderId)
        handoverCoordinator.loadHandoverSummaryForOrder(orderId)
        paymentCoordinator.loadPaymentSummaryForOrder(orderId)
    }

    fun closeOrderDetail() {
        orderDetailVersion.incrementAndGet()
        orderDetailJob?.cancel()
        productionLoadVersion.incrementAndGet()
        productionLoadJob?.cancel()
        productionMutationVersion.incrementAndGet()
        productionMutationJob?.cancel()
        stageMutationInFlight = false
        qcCoordinator.cancelAndResetAll()
        handoverCoordinator.cancelAndResetAll()
        paymentCoordinator.cancelAndResetAll()
        _uiState.update {
            it.copy(
                selectedOrderId = null,
                selectedOrderDetail = null,
                isOrderDetailLoading = false,
                orderDetailError = null,
                isOrderDetailNotFound = false,
                isOrderDetailVisible = false,
                productionOrderStatus = null,
                productionStages = emptyList(),
                productionEventsByStageId = emptyMap(),
                isProductionLoading = false,
                productionLoadError = null,
                isProductionPermissionDenied = false,
                productionDataLoadedForOrderId = null,
                canUpdateProductionStage = false,
                mutatingStageId = null,
                mutatingStageAction = null,
                productionActionError = null,
                productionActionSuccessMessage = null,
                lastFailedStageAction = null,
                isQcAvailable = false,
                qualityChecks = emptyList(),
                isQcLoading = false,
                qcLoadError = null,
                isQcPermissionDenied = false,
                qcDataLoadedForOrderId = null,
                canRecordQc = false,
                canResolveQcFinding = false,
                canAcceptQcFinding = false,
                canConfirmPacking = false,
                qcRecordDialog = null,
                isQcSubmitting = false,
                qcFindingActionDialog = null,
                mutatingFindingId = null,
                isConfirmingPacking = false,
                qcActionError = null,
                qcActionSuccessMessage = null,
                packingGateBlockers = emptyList(),
                packingGateErrorMessage = null,
                lastConfirmedPackingResult = null,
                lastFailedQcAction = null,
                isHandoverAvailable = false,
                handovers = emptyList(),
                itemRemaining = emptyList(),
                isPartialHandoverEnabled = false,
                isHandoverLoading = false,
                handoverLoadError = null,
                isHandoverPermissionDenied = false,
                handoverDataLoadedForOrderId = null,
                canExecuteHandover = false,
                canCancelHandover = false,
                canOverrideHandoverPayment = false,
                executeHandoverDialog = null,
                isExecutingHandover = false,
                cancelHandoverDialog = null,
                cancellingHandoverId = null,
                handoverActionError = null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null,
                isPaymentAvailable = false,
                orderPaymentSummary = null,
                isPaymentSummaryLoading = false,
                paymentSummaryLoadError = null,
                isPaymentPermissionDenied = false,
                paymentSummaryLoadedForOrderId = null,
                canReceivePayment = false,
                receiveCashPaymentDialog = null,
                isSubmittingPayment = false,
                paymentActionError = null,
                paymentActionSuccessMessage = null
            )
        }
    }

    fun retryOrderDetail() {
        val orderId = _uiState.value.selectedOrderId ?: return
        loadOrderDetail(orderId)
        paymentCoordinator.loadPaymentSummaryForOrder(orderId)
    }

    fun retryOrderProductionProgress() {
        val current = _uiState.value
        if (!current.isOrderDetailVisible) return
        val orderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        loadOrderProductionProgress(orderId)
    }

    fun retryOrderQualityControl() {
        val current = _uiState.value
        if (!current.isOrderDetailVisible) return
        val orderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        qcCoordinator.loadQualityChecksForOrder(orderId)
    }

    fun openRecordQcDialog(orderItemId: String) = qcCoordinator.openRecordQcDialog(orderItemId)
    fun dismissRecordQcDialog() = qcCoordinator.dismissRecordQcDialog()
    fun selectRecordQcStatus(status: QualityCheckStatus) = qcCoordinator.selectRecordQcStatus(status)
    fun updateRecordQcNotes(notes: String) = qcCoordinator.updateRecordQcNotes(notes)
    fun addDraftQcFinding() = qcCoordinator.addDraftQcFinding()
    fun removeDraftQcFinding(draftId: String) = qcCoordinator.removeDraftQcFinding(draftId)
    fun updateDraftQcFindingCode(draftId: String, code: String) = qcCoordinator.updateDraftQcFindingCode(draftId, code)
    fun updateDraftQcFindingType(draftId: String, type: QcFindingType) = qcCoordinator.updateDraftQcFindingType(draftId, type)
    fun updateDraftQcFindingSeverity(draftId: String, severity: QcFindingSeverity) = qcCoordinator.updateDraftQcFindingSeverity(draftId, severity)
    fun updateDraftQcFindingDescription(draftId: String, description: String) = qcCoordinator.updateDraftQcFindingDescription(draftId, description)
    fun regenerateQcIdempotencyKey() = qcCoordinator.regenerateQcIdempotencyKey()
    fun submitRecordQc() = qcCoordinator.submitRecordQc()

    fun openResolveFindingDialog(orderItemId: String, finding: QualityCheckFindingModel) =
        qcCoordinator.openResolveFindingDialog(orderItemId, finding)

    fun openAcceptFindingDialog(orderItemId: String, finding: QualityCheckFindingModel) =
        qcCoordinator.openAcceptFindingDialog(orderItemId, finding)

    fun dismissFindingActionDialog() = qcCoordinator.dismissFindingActionDialog()
    fun updateFindingActionNotes(notes: String) = qcCoordinator.updateFindingActionNotes(notes)
    fun submitFindingAction() = qcCoordinator.submitFindingAction()

    fun confirmPackingReady() = qcCoordinator.confirmPackingReady()
    fun retryFailedQcAction() = qcCoordinator.retryFailedQcAction()
    fun dismissQcFeedback() = qcCoordinator.dismissQcFeedback()

    fun retryOrderHandoverSummary() {
        val current = _uiState.value
        if (!current.isOrderDetailVisible) return
        val orderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        handoverCoordinator.loadHandoverSummaryForOrder(orderId)
    }

    fun openExecuteHandoverDialog() = handoverCoordinator.openExecuteHandoverDialog()
    fun dismissExecuteHandoverDialog() = handoverCoordinator.dismissExecuteHandoverDialog()
    fun toggleExecuteHandoverItem(orderItemId: String, selected: Boolean) =
        handoverCoordinator.toggleExecuteHandoverItem(orderItemId, selected)
    fun updateExecuteHandoverItemQuantity(orderItemId: String, rawQuantity: String) =
        handoverCoordinator.updateExecuteHandoverItemQuantity(orderItemId, rawQuantity)
    fun updateExecuteHandoverRecipientName(name: String) =
        handoverCoordinator.updateExecuteHandoverRecipientName(name)
    fun updateExecuteHandoverRecipientRelation(relation: String) =
        handoverCoordinator.updateExecuteHandoverRecipientRelation(relation)
    fun updateExecuteHandoverNotes(notes: String) =
        handoverCoordinator.updateExecuteHandoverNotes(notes)
    fun toggleExecuteHandoverPaymentOverride(enabled: Boolean) =
        handoverCoordinator.toggleExecuteHandoverPaymentOverride(enabled)
    fun updateExecuteHandoverOverrideReason(reason: String) =
        handoverCoordinator.updateExecuteHandoverOverrideReason(reason)
    fun proceedToExecuteHandoverConfirmation() = handoverCoordinator.proceedToExecuteHandoverConfirmation()
    fun backToExecuteHandoverForm() = handoverCoordinator.backToExecuteHandoverForm()
    fun regenerateHandoverIdempotencyKey() = handoverCoordinator.regenerateHandoverIdempotencyKey()
    fun submitExecuteHandover() = handoverCoordinator.submitExecuteHandover()

    fun openCancelHandoverDialog(handover: OrderHandoverModel) =
        handoverCoordinator.openCancelHandoverDialog(handover)
    fun dismissCancelHandoverDialog() = handoverCoordinator.dismissCancelHandoverDialog()
    fun updateCancelHandoverReason(reason: String) = handoverCoordinator.updateCancelHandoverReason(reason)
    fun proceedToCancelHandoverConfirmation() = handoverCoordinator.proceedToCancelHandoverConfirmation()
    fun backToCancelHandoverForm() = handoverCoordinator.backToCancelHandoverForm()
    fun regenerateCancelHandoverIdempotencyKey() = handoverCoordinator.regenerateCancelHandoverIdempotencyKey()
    fun submitCancelHandover() = handoverCoordinator.submitCancelHandover()

    fun retryFailedHandoverAction() = handoverCoordinator.retryFailedHandoverAction()
    fun dismissHandoverFeedback() = handoverCoordinator.dismissHandoverFeedback()

    fun retryOrderPaymentSummary() {
        val current = _uiState.value
        if (!current.isOrderDetailVisible) return
        val orderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        paymentCoordinator.loadPaymentSummaryForOrder(orderId)
    }

    fun openReceiveCashPaymentDialog() = paymentCoordinator.openReceiveCashPaymentDialog()
    fun retryLoadCashPaymentOptions() = paymentCoordinator.retryLoadCashPaymentOptions()
    fun dismissReceiveCashPaymentDialog() = paymentCoordinator.dismissReceiveCashPaymentDialog()
    fun selectPaymentMethod(methodId: String) = paymentCoordinator.selectPaymentMethod(methodId)
    fun selectPaymentAccount(accountId: String) = paymentCoordinator.selectPaymentAccount(accountId)
    fun updatePaymentReceivedAmount(raw: String) = paymentCoordinator.updateReceivedAmount(raw)
    fun updatePaymentChangeAmount(raw: String) = paymentCoordinator.updateChangeAmount(raw)
    fun updatePaymentNotes(raw: String) = paymentCoordinator.updatePaymentNotes(raw)
    fun regeneratePaymentIdempotencyKey() = paymentCoordinator.regeneratePaymentIdempotencyKey()
    fun submitCashPayment() = paymentCoordinator.submitCashPayment()
    fun dismissPaymentFeedback() = paymentCoordinator.dismissPaymentFeedback()

    fun startProductionStage(stageId: String) {
        executeProductionStageTransition(
            stageId = stageId,
            actionType = ProductionStageActionType.START
        )
    }

    fun completeProductionStage(stageId: String) {
        executeProductionStageTransition(
            stageId = stageId,
            actionType = ProductionStageActionType.COMPLETE
        )
    }

    fun retryFailedProductionStageAction() {
        val current = _uiState.value
        val retryContext = current.lastFailedStageAction ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != retryContext.orderId) return
        executeProductionStageTransition(
            stageId = retryContext.stageId,
            actionType = retryContext.actionType
        )
    }

    fun dismissProductionActionFeedback() {
        _uiState.update {
            it.copy(
                productionActionError = null,
                productionActionSuccessMessage = null,
                lastFailedStageAction = null
            )
        }
    }

    fun loadOrderProductionProgress(orderId: String) {
        val targetOrderId = orderId
        val version = productionLoadVersion.incrementAndGet()
        productionLoadJob?.cancel()
        _uiState.update {
            it.copy(
                productionOrderStatus = null,
                productionStages = emptyList(),
                productionEventsByStageId = emptyMap(),
                isProductionLoading = true,
                productionLoadError = null,
                isProductionPermissionDenied = false,
                productionDataLoadedForOrderId = null,
                canUpdateProductionStage = false,
                mutatingStageId = null,
                mutatingStageAction = null,
                productionActionError = null,
                productionActionSuccessMessage = null,
                lastFailedStageAction = null
            )
        }

        val repo = productionStageRepository
        if (repo == null) {
            _uiState.update {
                it.copy(
                    isProductionLoading = false,
                    productionLoadError = null,
                    isProductionPermissionDenied = false,
                    productionDataLoadedForOrderId = null,
                    canUpdateProductionStage = false
                )
            }
            return
        }

        productionLoadJob = viewModelScope.launch {
            try {
                val result = repo.getOrderProductionDetail(targetOrderId)
                if (productionLoadVersion.get() != version) return@launch
                when (result) {
                    is OrderProductionDetailResult.Success -> {
                        val preCheckState = _uiState.value
                        val canUpdate = resolveCanUpdateProductionStage(
                            businessId = preCheckState.activeBusinessId,
                            actorId = preCheckState.activeActorId
                        )
                        if (productionLoadVersion.get() != version) return@launch
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            if (result.orderId != targetOrderId) {
                                return@update current
                            }
                            val activeBiz = current.activeBusinessId
                            if (activeBiz.isNotEmpty() && result.stages.any { it.businessId != activeBiz }) {
                                return@update current.copy(
                                    productionOrderStatus = null,
                                    productionStages = emptyList(),
                                    productionEventsByStageId = emptyMap(),
                                    isProductionLoading = false,
                                    productionLoadError = null,
                                    isProductionPermissionDenied = false,
                                    productionDataLoadedForOrderId = null,
                                    canUpdateProductionStage = false
                                )
                            }
                            val sortedStages = sortProductionStages(result.stages)
                            val sanitizedEvents = sanitizeProductionEvents(
                                stages = sortedStages,
                                rawEventsByStageId = result.eventsByStageId,
                                activeBusinessId = activeBiz
                            )
                            current.copy(
                                productionOrderStatus = result.orderStatus,
                                productionStages = sortedStages,
                                productionEventsByStageId = sanitizedEvents,
                                isProductionLoading = false,
                                productionLoadError = null,
                                isProductionPermissionDenied = false,
                                productionDataLoadedForOrderId = targetOrderId,
                                canUpdateProductionStage = canUpdate
                            )
                        }
                    }
                    OrderProductionDetailResult.NotFound -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                productionOrderStatus = null,
                                productionStages = emptyList(),
                                productionEventsByStageId = emptyMap(),
                                isProductionLoading = false,
                                productionLoadError = null,
                                isProductionPermissionDenied = false,
                                productionDataLoadedForOrderId = null,
                                canUpdateProductionStage = false
                            )
                        }
                    }
                    is OrderProductionDetailResult.AuthorizationFailure -> {
                        val isPermissionDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMessage = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses progres produksi tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                productionOrderStatus = null,
                                productionStages = emptyList(),
                                productionEventsByStageId = emptyMap(),
                                isProductionLoading = false,
                                productionLoadError = safeMessage,
                                isProductionPermissionDenied = isPermissionDenied,
                                productionDataLoadedForOrderId = null,
                                canUpdateProductionStage = false
                            )
                        }
                    }
                    is OrderProductionDetailResult.DatabaseError -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                productionOrderStatus = null,
                                productionStages = emptyList(),
                                productionEventsByStageId = emptyMap(),
                                isProductionLoading = false,
                                productionLoadError = "Gagal memuat progres produksi. Silakan coba lagi.",
                                isProductionPermissionDenied = false,
                                productionDataLoadedForOrderId = null,
                                canUpdateProductionStage = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (productionLoadVersion.get() == version) {
                    _uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            productionOrderStatus = null,
                            productionStages = emptyList(),
                            productionEventsByStageId = emptyMap(),
                            isProductionLoading = false,
                            productionLoadError = "Gagal memuat progres produksi. Silakan coba lagi.",
                            isProductionPermissionDenied = false,
                            productionDataLoadedForOrderId = null,
                            canUpdateProductionStage = false
                        )
                    }
                }
            }
        }
    }

    private fun executeProductionStageTransition(
        stageId: String,
        actionType: ProductionStageActionType
    ) {
        if (stageMutationInFlight || _uiState.value.mutatingStageId != null) return
        val currentState = _uiState.value
        if (!currentState.isOrderDetailVisible || currentState.isProductionLoading) return
        val targetOrderId = currentState.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        val repo = productionStageRepository ?: return

        if (userPermissionRepository != null && !currentState.canUpdateProductionStage) {
            _uiState.update {
                it.copy(
                    productionActionError = "Akses untuk mengubah tahapan produksi tidak tersedia untuk akun Anda.",
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
            return
        }

        val stage = currentState.productionStages.firstOrNull {
            it.id == stageId && it.orderId == targetOrderId
        }
        if (stage == null) {
            _uiState.update {
                it.copy(
                    productionActionError = "Tahapan produksi tidak ditemukan pada pesanan ini.",
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
            return
        }

        val activeBiz = currentState.activeBusinessId
        if (activeBiz.isNotEmpty() && stage.businessId != activeBiz) {
            _uiState.update {
                it.copy(
                    productionActionError = "Tahapan produksi tidak sesuai dengan usaha aktif.",
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
            return
        }

        if (stage.stageCodeSnapshot == CanonicalMediumStage.HANDED_OVER_CODE) {
            _uiState.update {
                it.copy(
                    productionActionError = "Tahapan serah terima dikelola sistem dan tidak dapat diubah manual.",
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
            return
        }

        val effectiveOrderStatus = currentState.productionOrderStatus
            ?: currentState.selectedOrderDetail?.orderStatus
        if (effectiveOrderStatus == OrderStatus.CANCELLED ||
            effectiveOrderStatus == OrderStatus.HANDED_OVER
        ) {
            _uiState.update {
                it.copy(
                    productionActionError = "Tahapan tidak dapat diubah karena status pesanan sudah selesai atau dibatalkan.",
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
            return
        }

        when (actionType) {
            ProductionStageActionType.START -> {
                if (stage.status != OrderItemStageStatus.PENDING) {
                    _uiState.update {
                        it.copy(
                            productionActionError = "Tahapan hanya dapat dimulai ketika berstatus menunggu.",
                            productionActionSuccessMessage = null,
                            lastFailedStageAction = null
                        )
                    }
                    return
                }
                val blockingPredecessor = currentState.productionStages.firstOrNull {
                    it.orderItemId == stage.orderItemId &&
                        it.sequenceNumber < stage.sequenceNumber &&
                        it.isRequiredSnapshot &&
                        it.status != OrderItemStageStatus.COMPLETED
                }
                if (blockingPredecessor != null) {
                    _uiState.update {
                        it.copy(
                            productionActionError = "Selesaikan tahapan '${blockingPredecessor.stageNameSnapshot}' terlebih dahulu sebelum memulai tahapan ini.",
                            productionActionSuccessMessage = null,
                            lastFailedStageAction = null
                        )
                    }
                    return
                }
            }
            ProductionStageActionType.COMPLETE -> {
                if (stage.status != OrderItemStageStatus.IN_PROGRESS) {
                    _uiState.update {
                        it.copy(
                            productionActionError = "Tahapan hanya dapat diselesaikan ketika sedang diproses.",
                            productionActionSuccessMessage = null,
                            lastFailedStageAction = null
                        )
                    }
                    return
                }
            }
        }

        val mutationVersion = productionMutationVersion.incrementAndGet()
        productionMutationJob?.cancel()
        stageMutationInFlight = true
        _uiState.update {
            it.copy(
                mutatingStageId = stage.id,
                mutatingStageAction = actionType,
                productionActionError = null,
                productionActionSuccessMessage = null,
                lastFailedStageAction = null
            )
        }

        productionMutationJob = viewModelScope.launch {
            try {
                val request = StageTransitionRequest(
                    orderItemProductionStageId = stage.id,
                    notes = null
                )
                val result = when (actionType) {
                    ProductionStageActionType.START -> repo.startStage(request)
                    ProductionStageActionType.COMPLETE -> repo.completeStage(request)
                }
                if (productionMutationVersion.get() != mutationVersion) return@launch
                val currentAfter = _uiState.value
                if (!currentAfter.isOrderDetailVisible || currentAfter.selectedOrderId != targetOrderId) {
                    return@launch
                }

                when (result) {
                    is StageTransitionResult.Success -> {
                        val successMsg = if (actionType == ProductionStageActionType.START) {
                            "Tahapan produksi berhasil dimulai."
                        } else {
                            "Tahapan produksi berhasil diselesaikan."
                        }
                        refreshProductionAfterMutation(
                            repo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            transitionSuccess = result,
                            successMessage = successMsg
                        )
                    }
                    is StageTransitionResult.AuthorizationFailure -> {
                        val isDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMessage = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses untuk mengubah tahapan produksi tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                canUpdateProductionStage = if (isDenied) false else current.canUpdateProductionStage,
                                mutatingStageId = null,
                                mutatingStageAction = null,
                                productionActionError = safeMessage,
                                productionActionSuccessMessage = null,
                                lastFailedStageAction = null
                            )
                        }
                    }
                    is StageTransitionResult.ValidationFailure -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                mutatingStageId = null,
                                mutatingStageAction = null,
                                productionActionError = sanitizeStageMutationMessage(
                                    raw = result.message,
                                    fallback = "Tahapan ini tidak valid untuk diubah."
                                ),
                                productionActionSuccessMessage = null,
                                lastFailedStageAction = null
                            )
                        }
                    }
                    is StageTransitionResult.StateConflict -> {
                        val conflictMsg = sanitizeStageMutationMessage(
                            raw = result.message,
                            fallback = "Status tahapan sudah berubah atau syarat urutan belum terpenuhi."
                        )
                        syncProductionAfterConflict(
                            repo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            conflictMessage = conflictMsg
                        )
                    }
                    is StageTransitionResult.DatabaseError -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                mutatingStageId = null,
                                mutatingStageAction = null,
                                productionActionError = "Gagal menyimpan perubahan tahapan produksi. Silakan coba lagi.",
                                productionActionSuccessMessage = null,
                                lastFailedStageAction = StageMutationRetryContext(
                                    orderId = targetOrderId,
                                    stageId = stage.id,
                                    actionType = actionType
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (productionMutationVersion.get() == mutationVersion) {
                    _uiState.update { current ->
                        current.copy(
                            mutatingStageId = null,
                            mutatingStageAction = null
                        )
                    }
                }
                throw e
            } catch (_: Exception) {
                if (productionMutationVersion.get() == mutationVersion) {
                    _uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            mutatingStageId = null,
                            mutatingStageAction = null,
                            productionActionError = "Gagal menyimpan perubahan tahapan produksi. Silakan coba lagi.",
                            productionActionSuccessMessage = null,
                            lastFailedStageAction = StageMutationRetryContext(
                                orderId = targetOrderId,
                                stageId = stage.id,
                                actionType = actionType
                            )
                        )
                    }
                }
            } finally {
                if (productionMutationVersion.get() == mutationVersion) {
                    stageMutationInFlight = false
                }
            }
        }
    }

    private suspend fun refreshProductionAfterMutation(
        repo: ProductionStageRepository,
        targetOrderId: String,
        mutationVersion: Long,
        transitionSuccess: StageTransitionResult.Success,
        successMessage: String
    ) {
        val reloadResult = try {
            repo.getOrderProductionDetail(targetOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OrderProductionDetailResult.DatabaseError("Gagal memuat ulang progres produksi.")
        }
        if (productionMutationVersion.get() != mutationVersion) return

        when (reloadResult) {
            is OrderProductionDetailResult.Success -> {
                val preState = _uiState.value
                val canUpdate = resolveCanUpdateProductionStage(
                    businessId = preState.activeBusinessId,
                    actorId = preState.activeActorId
                )
                if (productionMutationVersion.get() != mutationVersion) return
                _uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    if (reloadResult.orderId != targetOrderId) {
                        return@update current.copy(
                            mutatingStageId = null,
                            mutatingStageAction = null
                        )
                    }
                    val activeBiz = current.activeBusinessId
                    if (activeBiz.isNotEmpty() && reloadResult.stages.any { it.businessId != activeBiz }) {
                        return@update current.copy(
                            mutatingStageId = null,
                            mutatingStageAction = null
                        )
                    }
                    val sortedStages = sortProductionStages(reloadResult.stages)
                    val sanitizedEvents = sanitizeProductionEvents(
                        stages = sortedStages,
                        rawEventsByStageId = reloadResult.eventsByStageId,
                        activeBusinessId = activeBiz
                    )
                    current.copy(
                        selectedOrderDetail = current.selectedOrderDetail
                            ?.takeIf { it.id == targetOrderId }
                            ?.copy(orderStatus = reloadResult.orderStatus),
                        productionOrderStatus = reloadResult.orderStatus,
                        productionStages = sortedStages,
                        productionEventsByStageId = sanitizedEvents,
                        isProductionLoading = false,
                        productionLoadError = null,
                        isProductionPermissionDenied = false,
                        productionDataLoadedForOrderId = targetOrderId,
                        canUpdateProductionStage = canUpdate,
                        mutatingStageId = null,
                        mutatingStageAction = null,
                        productionActionError = null,
                        productionActionSuccessMessage = successMessage,
                        lastFailedStageAction = null
                    )
                }
            }
            OrderProductionDetailResult.NotFound -> {
                _uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    current.copy(
                        productionOrderStatus = null,
                        productionStages = emptyList(),
                        productionEventsByStageId = emptyMap(),
                        productionDataLoadedForOrderId = null,
                        mutatingStageId = null,
                        mutatingStageAction = null,
                        productionActionError = null,
                        productionActionSuccessMessage = successMessage,
                        lastFailedStageAction = null
                    )
                }
            }
            is OrderProductionDetailResult.AuthorizationFailure -> {
                val isPermissionDenied =
                    reloadResult.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                        reloadResult.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                val safeMsg = when (reloadResult.reason) {
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                        "Akses progres produksi tidak tersedia untuk akun Anda."
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    ProductionAuthFailureReason.INVALID_SESSION ->
                        "Sesi login tidak aktif. Silakan masuk ulang."
                }
                _uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    current.copy(
                        productionOrderStatus = null,
                        productionStages = emptyList(),
                        productionEventsByStageId = emptyMap(),
                        isProductionLoading = false,
                        productionLoadError = safeMsg,
                        isProductionPermissionDenied = isPermissionDenied,
                        productionDataLoadedForOrderId = null,
                        canUpdateProductionStage = false,
                        mutatingStageId = null,
                        mutatingStageAction = null,
                        productionActionSuccessMessage = null,
                        lastFailedStageAction = null
                    )
                }
            }
            is OrderProductionDetailResult.DatabaseError -> {
                _uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    val updatedStages = sortProductionStages(
                        current.productionStages.map { existing ->
                            if (existing.id == transitionSuccess.stage.id) transitionSuccess.stage else existing
                        }
                    )
                    val existingEvents = current.productionEventsByStageId[transitionSuccess.stage.id].orEmpty()
                    val mergedEvents = (existingEvents + transitionSuccess.event)
                        .distinctBy { it.id }
                        .sortedWith(compareBy<ProductionStageEventModel> { it.createdAt }.thenBy { it.id })
                    current.copy(
                        selectedOrderDetail = current.selectedOrderDetail
                            ?.takeIf { it.id == targetOrderId }
                            ?.copy(orderStatus = transitionSuccess.updatedOrderStatus),
                        productionOrderStatus = transitionSuccess.updatedOrderStatus,
                        productionStages = updatedStages,
                        productionEventsByStageId = current.productionEventsByStageId +
                            (transitionSuccess.stage.id to mergedEvents),
                        mutatingStageId = null,
                        mutatingStageAction = null,
                        productionActionError = null,
                        productionActionSuccessMessage = successMessage,
                        lastFailedStageAction = null
                    )
                }
            }
        }
    }

    private suspend fun syncProductionAfterConflict(
        repo: ProductionStageRepository,
        targetOrderId: String,
        mutationVersion: Long,
        conflictMessage: String
    ) {
        val reloadResult = try {
            repo.getOrderProductionDetail(targetOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (productionMutationVersion.get() != mutationVersion) return
        if (reloadResult is OrderProductionDetailResult.Success && reloadResult.orderId == targetOrderId) {
            val preState = _uiState.value
            val canUpdate = resolveCanUpdateProductionStage(
                businessId = preState.activeBusinessId,
                actorId = preState.activeActorId
            )
            if (productionMutationVersion.get() != mutationVersion) return
            _uiState.update { current ->
                if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                    return@update current
                }
                val activeBiz = current.activeBusinessId
                if (activeBiz.isNotEmpty() && reloadResult.stages.any { it.businessId != activeBiz }) {
                    return@update current.copy(
                        mutatingStageId = null,
                        mutatingStageAction = null,
                        productionActionError = conflictMessage,
                        productionActionSuccessMessage = null,
                        lastFailedStageAction = null
                    )
                }
                val sortedStages = sortProductionStages(reloadResult.stages)
                val sanitizedEvents = sanitizeProductionEvents(
                    stages = sortedStages,
                    rawEventsByStageId = reloadResult.eventsByStageId,
                    activeBusinessId = activeBiz
                )
                current.copy(
                    selectedOrderDetail = current.selectedOrderDetail
                        ?.takeIf { it.id == targetOrderId }
                        ?.copy(orderStatus = reloadResult.orderStatus),
                    productionOrderStatus = reloadResult.orderStatus,
                    productionStages = sortedStages,
                    productionEventsByStageId = sanitizedEvents,
                    canUpdateProductionStage = canUpdate,
                    mutatingStageId = null,
                    mutatingStageAction = null,
                    productionActionError = conflictMessage,
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
        } else {
            _uiState.update { current ->
                if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                    return@update current
                }
                current.copy(
                    mutatingStageId = null,
                    mutatingStageAction = null,
                    productionActionError = conflictMessage,
                    productionActionSuccessMessage = null,
                    lastFailedStageAction = null
                )
            }
        }
    }

    private suspend fun resolveCanUpdateProductionStage(
        businessId: String,
        actorId: String
    ): Boolean {
        val permRepo = userPermissionRepository ?: return false
        if (businessId.isBlank() || actorId.isBlank()) return false
        return try {
            permRepo.checkPermission(
                businessId = businessId,
                userId = actorId,
                permissionCode = PermissionCode.PRODUCTION_STAGE_UPDATE
            ) is PermissionCheckResult.Allowed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun sortProductionStages(
        stages: List<OrderItemProductionStageModel>
    ): List<OrderItemProductionStageModel> = stages.sortedWith(
        compareBy<OrderItemProductionStageModel> { it.sequenceNumber }
            .thenBy { it.orderItemId }
            .thenBy { it.id }
    )

    private fun sanitizeProductionEvents(
        stages: List<OrderItemProductionStageModel>,
        rawEventsByStageId: Map<String, List<ProductionStageEventModel>>,
        activeBusinessId: String
    ): Map<String, List<ProductionStageEventModel>> {
        val validStageIds = stages.mapTo(HashSet()) { it.id }
        return buildMap {
            rawEventsByStageId.forEach { (stageId, events) ->
                if (stageId in validStageIds) {
                    val filtered = events
                        .filter { event ->
                            event.orderItemProductionStageId == stageId &&
                                (activeBusinessId.isEmpty() || event.businessId == activeBusinessId)
                        }
                        .sortedWith(
                            compareBy<ProductionStageEventModel> { it.createdAt }
                                .thenBy { it.id }
                        )
                    if (filtered.isNotEmpty()) {
                        put(stageId, filtered)
                    }
                }
            }
        }
    }

    private fun sanitizeStageMutationMessage(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase()
        val hasInternalDetail = lower.contains("sqlite") ||
            lower.contains("exception") ||
            lower.contains("stack") ||
            lower.contains("permission_") ||
            lower.contains("production_") ||
            lower.contains("owner_only") ||
            lower.contains("error (code")
        return if (hasInternalDetail) fallback else trimmed
    }

    private fun loadOrderDetail(orderId: String) {
        val version = orderDetailVersion.incrementAndGet()
        orderDetailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedOrderId = orderId,
                selectedOrderDetail = null,
                isOrderDetailLoading = true,
                orderDetailError = null,
                isOrderDetailNotFound = false,
                isOrderDetailVisible = true
            )
        }

        val readRepo = orderReadRepository
        if (readRepo == null) {
            _uiState.update {
                it.copy(
                    isOrderDetailLoading = false,
                    isOrderDetailNotFound = false,
                    orderDetailError = "Layanan baca detail pesanan tidak tersedia."
                )
            }
            return
        }

        orderDetailJob = viewModelScope.launch {
            try {
                val result = readRepo.getOrderDetail(orderId)
                if (orderDetailVersion.get() != version) return@launch
                when (result) {
                    is OrderDetailResult.Success -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != orderId) {
                                return@update current
                            }
                            if (current.activeBusinessId.isNotEmpty() &&
                                result.detail.businessId != current.activeBusinessId
                            ) {
                                return@update current
                            }
                            current.copy(
                                selectedOrderDetail = result.detail,
                                isOrderDetailLoading = false,
                                orderDetailError = null,
                                isOrderDetailNotFound = false
                            )
                        }
                    }
                    OrderDetailResult.OrderNotFound -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != orderId) {
                                return@update current
                            }
                            current.copy(
                                selectedOrderDetail = null,
                                isOrderDetailLoading = false,
                                isOrderDetailNotFound = true,
                                orderDetailError = "Pesanan tidak ditemukan atau tidak tersedia untuk bisnis aktif."
                            )
                        }
                    }
                    OrderDetailResult.UnauthenticatedSession,
                    OrderDetailResult.InvalidSession -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != orderId) {
                                return@update current
                            }
                            current.copy(
                                selectedOrderDetail = null,
                                isOrderDetailLoading = false,
                                isOrderDetailNotFound = false,
                                orderDetailError = "Sesi login tidak aktif. Silakan masuk ulang."
                            )
                        }
                    }
                    is OrderDetailResult.DatabaseError -> {
                        _uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != orderId) {
                                return@update current
                            }
                            current.copy(
                                selectedOrderDetail = null,
                                isOrderDetailLoading = false,
                                isOrderDetailNotFound = false,
                                orderDetailError = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (orderDetailVersion.get() == version) {
                    _uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != orderId) {
                            return@update current
                        }
                        current.copy(
                            selectedOrderDetail = null,
                            isOrderDetailLoading = false,
                            isOrderDetailNotFound = false,
                            orderDetailError = "Gagal memuat detail pesanan. Silakan coba lagi."
                        )
                    }
                }
            }
        }
    }

    fun openCreateOrder(activeUser: User?) {
        if (submissionInFlight) return
        customerSearchJob?.cancel()
        customerLoadJob?.cancel()
        customerLoadVersion.incrementAndGet()
        val businessId = activeUser?.businessId?.trim().orEmpty()
        val actorId = activeUser?.id?.trim().orEmpty()
        val resolvedRole = activeUser?.role
        _uiState.update { current ->
            val resolvedBiz = businessId.ifEmpty { current.activeBusinessId }
            val resolvedActor = actorId.ifEmpty { current.activeActorId }
            current.copy(
                isCreatingOrder = true,
                activeBusinessId = resolvedBiz,
                activeActorId = resolvedActor,
                activeActorRole = resolvedRole ?: current.activeActorRole,
                draftIdempotencyKey = uuidProvider(),
                customerSearchQuery = "",
                customers = emptyList(),
                customersPage = 0,
                hasMoreCustomers = false,
                isCustomersLoading = false,
                isCustomersLoadingMore = false,
                isCustomerPermissionDenied = false,
                customersErrorMessage = null,
                selectedCustomer = null,
                isCustomerPickerExpanded = true,
                draftItems = listOf(OrderDraftItemUiState(lineId = uuidProvider())),
                selectedManualOrderFeeIds = emptySet(),
                excludedOptionalAutoOrderFeeIds = emptySet(),
                notesInput = "",
                previewPlan = null,
                previewErrorMessage = null,
                submitErrorMessage = null,
                isIdempotencyConflict = false,
                submissionSuccess = null
            )
        }
        loadActiveCatalog()
    }

    fun startAnotherOrder() {
        if (submissionInFlight) return
        customerSearchJob?.cancel()
        customerLoadJob?.cancel()
        customerLoadVersion.incrementAndGet()
        _uiState.update { current ->
            current.copy(
                isCreatingOrder = true,
                draftIdempotencyKey = uuidProvider(),
                customerSearchQuery = "",
                customers = emptyList(),
                customersPage = 0,
                hasMoreCustomers = false,
                isCustomersLoading = false,
                isCustomersLoadingMore = false,
                isCustomerPermissionDenied = false,
                customersErrorMessage = null,
                selectedCustomer = null,
                isCustomerPickerExpanded = true,
                draftItems = listOf(OrderDraftItemUiState(lineId = uuidProvider())),
                selectedManualOrderFeeIds = emptySet(),
                excludedOptionalAutoOrderFeeIds = emptySet(),
                notesInput = "",
                previewPlan = null,
                previewErrorMessage = null,
                submitErrorMessage = null,
                isIdempotencyConflict = false,
                submissionSuccess = null
            )
        }
        loadActiveCatalog()
    }

    fun closeCreateOrder() {
        if (submissionInFlight) return
        customerSearchJob?.cancel()
        customerLoadJob?.cancel()
        catalogLoadJob?.cancel()
        customerLoadVersion.incrementAndGet()
        catalogLoadVersion.incrementAndGet()
        _uiState.update { current ->
            current.copy(
                isCreatingOrder = false,
                customerSearchQuery = "",
                customers = emptyList(),
                customersPage = 0,
                hasMoreCustomers = false,
                isCustomersLoading = false,
                isCustomersLoadingMore = false,
                isCustomerPermissionDenied = false,
                customersErrorMessage = null,
                selectedCustomer = null,
                isCustomerPickerExpanded = true,
                draftItems = emptyList(),
                selectedManualOrderFeeIds = emptySet(),
                excludedOptionalAutoOrderFeeIds = emptySet(),
                notesInput = "",
                previewPlan = null,
                previewErrorMessage = null,
                submitErrorMessage = null,
                isIdempotencyConflict = false,
                submissionSuccess = null
            )
        }
        refreshOrdersList()
    }

    fun retryLoadCustomers() {
        if (_uiState.value.customerSearchQuery.trim().isEmpty()) {
            clearCustomerSearchResults()
            return
        }
        loadActiveCustomers(reset = true)
    }

    fun loadMoreCustomers() {
        val state = _uiState.value
        if (state.customerSearchQuery.trim().isEmpty() ||
            state.isCustomersLoading ||
            state.isCustomersLoadingMore ||
            !state.hasMoreCustomers
        ) {
            return
        }
        loadActiveCustomers(reset = false)
    }

    fun onCustomerSearchQueryChange(query: String) {
        customerSearchJob?.cancel()
        customerLoadJob?.cancel()
        customerLoadVersion.incrementAndGet()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    customerSearchQuery = query,
                    isCustomerPickerExpanded = true,
                    customers = emptyList(),
                    customersPage = 0,
                    hasMoreCustomers = false,
                    isCustomersLoading = false,
                    isCustomersLoadingMore = false,
                    isCustomerPermissionDenied = false,
                    customersErrorMessage = null,
                    submitErrorMessage = null
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                customerSearchQuery = query,
                isCustomerPickerExpanded = true,
                submitErrorMessage = null
            )
        }
        customerSearchJob = viewModelScope.launch {
            delay(200L)
            if (_uiState.value.customerSearchQuery.trim().isNotEmpty()) {
                loadActiveCustomers(reset = true)
            }
        }
    }

    fun toggleCustomerPickerExpanded(expanded: Boolean) {
        _uiState.update {
            it.copy(isCustomerPickerExpanded = expanded)
        }
    }

    fun selectCustomer(customer: Customer) {
        if (customer.status != CustomerStatus.ACTIVE) {
            _uiState.update {
                it.copy(submitErrorMessage = "Hanya pelanggan aktif yang dapat dipilih untuk pesanan baru.")
            }
            return
        }
        val activeBusinessId = _uiState.value.activeBusinessId
        if (activeBusinessId.isNotEmpty() && customer.businessId != activeBusinessId) {
            _uiState.update {
                it.copy(submitErrorMessage = "Pelanggan dari bisnis lain tidak dapat dipilih untuk pesanan ini.")
            }
            return
        }
        _uiState.update { current ->
            val resolvedBiz = current.activeBusinessId.ifEmpty { customer.businessId }
            current.copy(
                activeBusinessId = resolvedBiz,
                selectedCustomer = customer,
                isCustomerPickerExpanded = false,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun retryLoadCatalog() {
        loadActiveCatalog()
    }

    fun addDraftItem() {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            current.copy(
                draftItems = current.draftItems + OrderDraftItemUiState(lineId = uuidProvider()),
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun removeDraftItem(lineId: String) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            val remaining = current.draftItems.filterNot { it.lineId == lineId }
            current.copy(
                draftItems = remaining,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun selectItemService(lineId: String, serviceId: String) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            val service = current.activeServices.firstOrNull { it.id == serviceId }
                ?: return@updateDraftAndRecalculate current
            val resolvedBiz = current.activeBusinessId.ifEmpty { service.businessId }
            val updatedItems = current.draftItems.map { item ->
                if (item.lineId != lineId) {
                    item
                } else {
                    val isServiceChanged = item.serviceId != service.id
                    item.copy(
                        serviceId = service.id,
                        variantId = if (isServiceChanged) null else item.variantId,
                        weightKgInput = if (service.unitCode == ServiceUnitCode.KG) {
                            if (isServiceChanged) "" else item.weightKgInput
                        } else {
                            ""
                        },
                        quantityInput = if (service.unitCode == ServiceUnitCode.KG ||
                            service.pricingMode == ServicePricingMode.FIXED
                        ) {
                            "1"
                        } else if (isServiceChanged) {
                            "1"
                        } else {
                            item.quantityInput
                        },
                        selectedManualFeeIds = if (isServiceChanged) emptySet() else item.selectedManualFeeIds,
                        excludedOptionalAutoFeeIds = if (isServiceChanged) {
                            emptySet()
                        } else {
                            item.excludedOptionalAutoFeeIds
                        }
                    )
                }
            }
            current.copy(
                activeBusinessId = resolvedBiz,
                draftItems = updatedItems,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun selectItemVariant(lineId: String, variantId: String?) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            val updatedItems = current.draftItems.map { item ->
                if (item.lineId != lineId) {
                    item
                } else {
                    val serviceId = item.serviceId
                    val validVariantId = if (variantId == null || serviceId == null) {
                        null
                    } else {
                        current.activeVariantsByServiceId[serviceId]
                            .orEmpty()
                            .firstOrNull { it.id == variantId }
                            ?.id
                    }
                    item.copy(variantId = validVariantId)
                }
            }
            current.copy(
                draftItems = updatedItems,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun onItemWeightKgChange(lineId: String, rawWeight: String) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            current.copy(
                draftItems = current.draftItems.map { item ->
                    if (item.lineId == lineId) item.copy(weightKgInput = rawWeight) else item
                },
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun onItemQuantityChange(lineId: String, rawQuantity: String) {
        if (submissionInFlight) return
        val filtered = rawQuantity.filter { it.isDigit() }
        updateDraftAndRecalculate { current ->
            current.copy(
                draftItems = current.draftItems.map { item ->
                    if (item.lineId != lineId) {
                        item
                    } else {
                        val service = current.activeServices.firstOrNull { it.id == item.serviceId }
                        val nextQty = if (service?.pricingMode == ServicePricingMode.FIXED ||
                            service?.unitCode == ServiceUnitCode.KG
                        ) {
                            "1"
                        } else {
                            filtered
                        }
                        item.copy(quantityInput = nextQty)
                    }
                },
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun stepItemQuantity(lineId: String, delta: Int) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            current.copy(
                draftItems = current.draftItems.map { item ->
                    if (item.lineId != lineId) {
                        item
                    } else {
                        val service = current.activeServices.firstOrNull { it.id == item.serviceId }
                        if (service == null ||
                            service.unitCode == ServiceUnitCode.KG ||
                            service.pricingMode == ServicePricingMode.FIXED
                        ) {
                            item.copy(quantityInput = "1")
                        } else {
                            val existing = item.quantityInput.toIntOrNull() ?: 1
                            val next = (existing + delta).coerceAtLeast(1)
                            item.copy(quantityInput = next.toString())
                        }
                    }
                },
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun toggleItemFee(lineId: String, feeId: String) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            val updatedItems = current.draftItems.map { item ->
                if (item.lineId != lineId) {
                    item
                } else {
                    val serviceId = item.serviceId ?: return@map item
                    val fee = current.activeItemFeesByServiceId[serviceId]
                        .orEmpty()
                        .firstOrNull { it.id == feeId }
                        ?: return@map item

                    when (fee.applicationMode) {
                        FeeApplicationMode.AUTOMATIC -> {
                            if (!fee.isOptional) {
                                item
                            } else {
                                val nextExcluded = if (fee.id in item.excludedOptionalAutoFeeIds) {
                                    item.excludedOptionalAutoFeeIds - fee.id
                                } else {
                                    item.excludedOptionalAutoFeeIds + fee.id
                                }
                                item.copy(excludedOptionalAutoFeeIds = nextExcluded)
                            }
                        }
                        FeeApplicationMode.MANUAL -> {
                            val nextSelected = if (fee.id in item.selectedManualFeeIds) {
                                item.selectedManualFeeIds - fee.id
                            } else {
                                item.selectedManualFeeIds + fee.id
                            }
                            item.copy(selectedManualFeeIds = nextSelected)
                        }
                    }
                }
            }
            current.copy(
                draftItems = updatedItems,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun toggleOrderFee(feeId: String) {
        if (submissionInFlight) return
        updateDraftAndRecalculate { current ->
            val fee = current.activeOrderFees.firstOrNull { it.id == feeId }
                ?: return@updateDraftAndRecalculate current
            when (fee.applicationMode) {
                FeeApplicationMode.AUTOMATIC -> {
                    if (!fee.isOptional) {
                        current
                    } else {
                        val nextExcluded = if (fee.id in current.excludedOptionalAutoOrderFeeIds) {
                            current.excludedOptionalAutoOrderFeeIds - fee.id
                        } else {
                            current.excludedOptionalAutoOrderFeeIds + fee.id
                        }
                        current.copy(
                            excludedOptionalAutoOrderFeeIds = nextExcluded,
                            submitErrorMessage = null,
                            isIdempotencyConflict = false
                        )
                    }
                }
                FeeApplicationMode.MANUAL -> {
                    val nextSelected = if (fee.id in current.selectedManualOrderFeeIds) {
                        current.selectedManualOrderFeeIds - fee.id
                    } else {
                        current.selectedManualOrderFeeIds + fee.id
                    }
                    current.copy(
                        selectedManualOrderFeeIds = nextSelected,
                        submitErrorMessage = null,
                        isIdempotencyConflict = false
                    )
                }
            }
        }
    }

    fun onNotesChange(notes: String) {
        if (submissionInFlight) return
        _uiState.update {
            it.copy(
                notesInput = notes,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun regenerateIdempotencyKeyAfterConflict() {
        if (submissionInFlight) return
        _uiState.update {
            it.copy(
                draftIdempotencyKey = uuidProvider(),
                isIdempotencyConflict = false,
                submitErrorMessage = null
            )
        }
    }

    fun dismissSubmitError() {
        _uiState.update {
            it.copy(
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }
    }

    fun submitOrder() {
        if (submissionInFlight) return
        val snapshot = recalculateState(_uiState.value)
        _uiState.value = snapshot

        val customer = snapshot.selectedCustomer
        if (customer == null) {
            _uiState.update {
                it.copy(submitErrorMessage = "Silakan pilih pelanggan aktif terlebih dahulu.")
            }
            return
        }
        if (snapshot.draftItems.isEmpty()) {
            _uiState.update {
                it.copy(submitErrorMessage = "Pesanan harus memiliki minimal satu layanan.")
            }
            return
        }
        val firstInvalidItem = snapshot.draftItems.firstOrNull {
            it.serviceId == null || it.inputErrorMessage != null
        }
        if (firstInvalidItem != null) {
            _uiState.update {
                it.copy(
                    submitErrorMessage = firstInvalidItem.inputErrorMessage
                        ?: "Lengkapi layanan dan jumlah/berat pada setiap baris pesanan."
                )
            }
            return
        }
        if (snapshot.previewPlan == null || snapshot.previewErrorMessage != null) {
            _uiState.update {
                it.copy(
                    submitErrorMessage = snapshot.previewErrorMessage
                        ?: "Rincian perhitungan pesanan belum valid."
                )
            }
            return
        }

        val businessId = snapshot.activeBusinessId.ifEmpty { customer.businessId }
        val idempotencyKey = snapshot.draftIdempotencyKey.ifBlank { uuidProvider() }
        val request = buildOrderCreateRequest(
            state = snapshot.copy(
                activeBusinessId = businessId,
                draftIdempotencyKey = idempotencyKey
            ),
            customerId = customer.id
        ) ?: run {
            _uiState.update {
                it.copy(submitErrorMessage = "Data pesanan belum lengkap untuk disimpan.")
            }
            return
        }

        val version = submitVersion.incrementAndGet()
        submissionInFlight = true
        _uiState.update {
            it.copy(
                activeBusinessId = businessId,
                draftIdempotencyKey = idempotencyKey,
                isSubmitting = true,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
        }

        submitJob = viewModelScope.launch {
            try {
                val result = orderCreationRepository.createOrder(request)
                if (submitVersion.get() != version) return@launch
                when (result) {
                    is OrderCreationResult.Created -> {
                        val summary = result.order.toSummaryItem(customer)
                        _uiState.update { current ->
                            current.copy(
                                isSubmitting = false,
                                submitErrorMessage = null,
                                isIdempotencyConflict = false,
                                ordersList = mergeOrderSummary(current.ordersList, summary),
                                submissionSuccess = OrderSubmissionSuccessUiState(
                                    order = result.order,
                                    customerName = customer.name,
                                    customerNumber = customer.customerNumber,
                                    isIdempotentReplay = false,
                                    entitlementMode = result.entitlementMode
                                )
                            )
                        }
                    }
                    is OrderCreationResult.IdempotentReplay -> {
                        val summary = result.order.toSummaryItem(customer)
                        _uiState.update { current ->
                            current.copy(
                                isSubmitting = false,
                                submitErrorMessage = null,
                                isIdempotencyConflict = false,
                                ordersList = mergeOrderSummary(current.ordersList, summary),
                                submissionSuccess = OrderSubmissionSuccessUiState(
                                    order = result.order,
                                    customerName = customer.name,
                                    customerNumber = customer.customerNumber,
                                    isIdempotentReplay = true,
                                    entitlementMode = null
                                )
                            )
                        }
                    }
                    is OrderCreationResult.IdempotencyConflict -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                isIdempotencyConflict = true,
                                submitErrorMessage = result.message
                            )
                        }
                    }
                    is OrderCreationResult.ValidationFailure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                submitErrorMessage = result.message
                            )
                        }
                    }
                    is OrderCreationResult.AuthorizationFailure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                submitErrorMessage = result.message
                            )
                        }
                    }
                    is OrderCreationResult.EntitlementFailure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                submitErrorMessage = result.message
                            )
                        }
                    }
                    is OrderCreationResult.InsufficientCredit -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                submitErrorMessage = result.message
                            )
                        }
                    }
                    is OrderCreationResult.TransactionFailure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                submitErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (submitVersion.get() == version) {
                    _uiState.update { current ->
                        if (current.isSubmitting) current.copy(isSubmitting = false) else current
                    }
                }
                throw e
            } catch (_: Exception) {
                if (submitVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            submitErrorMessage = "Terjadi kendala saat menyimpan pesanan. Data pesanan Anda tetap tersimpan di formulir, silakan coba lagi.",
                            submissionSuccess = null
                        )
                    }
                }
            } finally {
                if (submitVersion.get() == version) {
                    submissionInFlight = false
                }
            }
        }
    }

    fun resetForSessionChange() {
        customerLoadVersion.incrementAndGet()
        catalogLoadVersion.incrementAndGet()
        ordersLoadVersion.incrementAndGet()
        orderDetailVersion.incrementAndGet()
        productionLoadVersion.incrementAndGet()
        productionMutationVersion.incrementAndGet()
        submitVersion.incrementAndGet()
        customerSearchJob?.cancel()
        customerLoadJob?.cancel()
        catalogLoadJob?.cancel()
        ordersLoadJob?.cancel()
        orderDetailJob?.cancel()
        productionLoadJob?.cancel()
        productionMutationJob?.cancel()
        submitJob?.cancel()
        submissionInFlight = false
        stageMutationInFlight = false
        qcCoordinator.cancelAndResetAll()
        handoverCoordinator.cancelAndResetAll()
        paymentCoordinator.cancelAndResetAll()
        _uiState.value = OrderCreationUiState()
    }

    override fun onCleared() {
        customerSearchJob?.cancel()
        customerLoadJob?.cancel()
        catalogLoadJob?.cancel()
        ordersLoadJob?.cancel()
        orderDetailJob?.cancel()
        productionLoadJob?.cancel()
        productionMutationJob?.cancel()
        submitJob?.cancel()
        submissionInFlight = false
        stageMutationInFlight = false
        qcCoordinator.cancelAndResetAll()
        handoverCoordinator.cancelAndResetAll()
        paymentCoordinator.cancelAndResetAll()
        super.onCleared()
    }

    private fun clearCustomerSearchResults() {
        customerLoadJob?.cancel()
        customerLoadVersion.incrementAndGet()
        _uiState.update {
            it.copy(
                customers = emptyList(),
                customersPage = 0,
                hasMoreCustomers = false,
                isCustomersLoading = false,
                isCustomersLoadingMore = false,
                isCustomerPermissionDenied = false,
                customersErrorMessage = null
            )
        }
    }

    private fun loadActiveCustomers(reset: Boolean) {
        val currentState = _uiState.value
        val targetPage = if (reset) 0 else currentState.customersPage + 1
        val query = currentState.customerSearchQuery.trim()
        if (query.isEmpty()) {
            clearCustomerSearchResults()
            return
        }
        val version = customerLoadVersion.incrementAndGet()
        customerLoadJob?.cancel()

        _uiState.update {
            it.copy(
                isCustomersLoading = reset,
                isCustomersLoadingMore = !reset,
                isCustomerPermissionDenied = false,
                customersErrorMessage = null
            )
        }

        customerLoadJob = viewModelScope.launch {
            try {
                val result = customerRepository.listCustomers(
                    query = query,
                    statusFilter = CustomerStatusFilter.ACTIVE,
                    page = targetPage,
                    pageSize = CustomerRepository.DEFAULT_PAGE_SIZE
                )
                if (customerLoadVersion.get() != version ||
                    _uiState.value.customerSearchQuery.trim() != query
                ) {
                    return@launch
                }

                when (result) {
                    is CustomerPageResult.Success -> {
                        val activeOnly = result.page.items.filter { it.status == CustomerStatus.ACTIVE }
                        _uiState.update { state ->
                            if (state.customerSearchQuery.trim() != query) {
                                return@update state
                            }
                            val combined = if (reset) {
                                activeOnly
                            } else {
                                val existingIds = state.customers.mapTo(HashSet()) { it.id }
                                state.customers + activeOnly.filter { it.id !in existingIds }
                            }
                            val resolvedBiz = state.activeBusinessId.ifEmpty {
                                combined.firstOrNull()?.businessId.orEmpty()
                            }
                            state.copy(
                                activeBusinessId = resolvedBiz,
                                customers = combined,
                                customersPage = result.page.page,
                                hasMoreCustomers = result.page.hasMore,
                                isCustomersLoading = false,
                                isCustomersLoadingMore = false,
                                isCustomerPermissionDenied = false,
                                customersErrorMessage = null
                            )
                        }
                    }
                    CustomerPageResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                customers = emptyList(),
                                hasMoreCustomers = false,
                                isCustomersLoading = false,
                                isCustomersLoadingMore = false,
                                isCustomerPermissionDenied = true,
                                customersErrorMessage = "Akun Anda belum memiliki izin melihat daftar pelanggan."
                            )
                        }
                    }
                    CustomerPageResult.UnauthenticatedSession,
                    CustomerPageResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                customers = emptyList(),
                                hasMoreCustomers = false,
                                isCustomersLoading = false,
                                isCustomersLoadingMore = false,
                                customersErrorMessage = "Sesi pengguna tidak aktif atau tidak valid."
                            )
                        }
                    }
                    is CustomerPageResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                isCustomersLoading = false,
                                isCustomersLoadingMore = false,
                                customersErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (customerLoadVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isCustomersLoading = false,
                            isCustomersLoadingMore = false,
                            customersErrorMessage = "Gagal memuat daftar pelanggan. Silakan coba lagi."
                        )
                    }
                }
            }
        }
    }

    private fun loadActiveCatalog() {
        val version = catalogLoadVersion.incrementAndGet()
        catalogLoadJob?.cancel()
        _uiState.update {
            it.copy(
                isCatalogLoading = true,
                catalogErrorMessage = null
            )
        }
        catalogLoadJob = viewModelScope.launch {
            try {
                val result = serviceCatalogRepository.getCatalogSnapshot()
                if (catalogLoadVersion.get() != version) return@launch
                when (result) {
                    is ServiceCatalogQueryResult.Success -> {
                        applyLoadedCatalog(result.snapshot)
                    }
                    ServiceCatalogQueryResult.UnauthenticatedSession,
                    ServiceCatalogQueryResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                isCatalogLoading = false,
                                catalogSnapshot = null,
                                activeServices = emptyList(),
                                activeVariantsByServiceId = emptyMap(),
                                activeItemFeesByServiceId = emptyMap(),
                                activeOrderFees = emptyList(),
                                catalogErrorMessage = "Sesi pengguna tidak aktif untuk memuat katalog layanan."
                            )
                        }
                    }
                    is ServiceCatalogQueryResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                isCatalogLoading = false,
                                catalogErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (catalogLoadVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isCatalogLoading = false,
                            catalogErrorMessage = "Gagal memuat katalog layanan. Silakan coba lagi."
                        )
                    }
                }
            }
        }
    }

    private fun applyLoadedCatalog(snapshot: ServiceCatalogSnapshot) {
        val currentBusinessId = _uiState.value.activeBusinessId
        val activeCategoryIds = snapshot.categories
            .filter { category ->
                category.status == CatalogStatus.ACTIVE &&
                    (currentBusinessId.isEmpty() || category.businessId == currentBusinessId)
            }
            .mapTo(HashSet()) { it.id }

        val activeServices = snapshot.services.filter { service ->
            service.status == CatalogStatus.ACTIVE &&
                (currentBusinessId.isEmpty() || service.businessId == currentBusinessId) &&
                service.categoryId in activeCategoryIds
        }

        val activeVariantsByServiceId = HashMap<String, List<ServiceVariant>>(activeServices.size)
        val activeItemFeesByServiceId = HashMap<String, List<ServiceAdditionalFee>>(activeServices.size)

        val activeItemFees = snapshot.additionalFees.filter { fee ->
            fee.status == CatalogStatus.ACTIVE &&
                (currentBusinessId.isEmpty() || fee.businessId == currentBusinessId) &&
                fee.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM
        }

        for (service in activeServices) {
            val activeVariants = snapshot.variantsByServiceId[service.id]
                .orEmpty()
                .filter { variant ->
                    variant.status == CatalogStatus.ACTIVE &&
                        variant.businessId == service.businessId &&
                        variant.serviceId == service.id
                }
            activeVariantsByServiceId[service.id] = activeVariants
            activeItemFeesByServiceId[service.id] = activeItemFees.filter { fee ->
                fee.businessId == service.businessId &&
                    (fee.serviceId == null || fee.serviceId == service.id)
            }
        }

        val activeOrderFees = snapshot.additionalFees.filter { fee ->
            fee.status == CatalogStatus.ACTIVE &&
                (currentBusinessId.isEmpty() || fee.businessId == currentBusinessId) &&
                fee.applicabilityScope == FeeApplicabilityScope.ORDER &&
                fee.serviceId == null
        }

        _uiState.update { current ->
            val resolvedBiz = current.activeBusinessId.ifEmpty {
                activeServices.firstOrNull()?.businessId.orEmpty()
            }
            val nextState = current.copy(
                activeBusinessId = resolvedBiz,
                isCatalogLoading = false,
                catalogErrorMessage = null,
                catalogSnapshot = snapshot,
                activeServices = activeServices,
                activeVariantsByServiceId = activeVariantsByServiceId,
                activeItemFeesByServiceId = activeItemFeesByServiceId,
                activeOrderFees = activeOrderFees
            )
            recalculateState(nextState)
        }
    }

    private inline fun updateDraftAndRecalculate(
        transform: (OrderCreationUiState) -> OrderCreationUiState
    ) {
        _uiState.update { current ->
            recalculateState(transform(current))
        }
    }

    private fun recalculateState(state: OrderCreationUiState): OrderCreationUiState {
        if (!state.isCreatingOrder) return state
        if (state.draftItems.isEmpty()) {
            return state.copy(
                previewPlan = null,
                previewErrorMessage = if (state.activeServices.isEmpty()) {
                    null
                } else {
                    "Tambahkan minimal satu layanan untuk menghitung total pesanan."
                }
            )
        }

        val servicesById = state.activeServices.associateBy { it.id }
        val validatedDraftItems = state.draftItems.map { item ->
            val service = item.serviceId?.let { servicesById[it] }
            if (service == null) {
                item.copy(inputErrorMessage = "Pilih layanan terlebih dahulu.")
            } else {
                val error = validateLineInputs(item, service)
                item.copy(inputErrorMessage = error)
            }
        }

        val hasIncompleteLine = validatedDraftItems.any {
            it.serviceId == null || it.inputErrorMessage != null
        }
        if (hasIncompleteLine) {
            return state.copy(
                draftItems = validatedDraftItems,
                previewPlan = null,
                previewErrorMessage = null
            )
        }

        val previewCustomerId = state.selectedCustomer?.id ?: PREVIEW_CUSTOMER_PLACEHOLDER
        val previewBusinessId = state.activeBusinessId
            .ifEmpty { state.selectedCustomer?.businessId.orEmpty() }
            .ifEmpty { state.activeServices.firstOrNull()?.businessId ?: PREVIEW_BUSINESS_PLACEHOLDER }

        val previewRequest = buildOrderCreateRequest(
            state = state.copy(
                activeBusinessId = previewBusinessId,
                draftItems = validatedDraftItems
            ),
            customerId = previewCustomerId
        ) ?: return state.copy(
            draftItems = validatedDraftItems,
            previewPlan = null,
            previewErrorMessage = "Input pesanan tidak valid."
        )

        val validatedInput = when (val pure = orderCreationCalculator.validatePureInput(previewRequest)) {
            is OrderCreationCalculator.PureInputValidationResult.Valid -> pure.validated
            is OrderCreationCalculator.PureInputValidationResult.Invalid -> {
                return state.copy(
                    draftItems = validatedDraftItems,
                    previewPlan = null,
                    previewErrorMessage = pure.message
                )
            }
        }

        val resolvedItems = ArrayList<ResolvedOrderItemMaster>(validatedInput.items.size)
        for (validatedItem in validatedInput.items) {
            val service = servicesById[validatedItem.serviceId]
                ?: return state.copy(
                    draftItems = validatedDraftItems,
                    previewPlan = null,
                    previewErrorMessage = "Layanan tidak ditemukan atau tidak aktif."
                )
            val variant = validatedItem.variantId?.let { vid ->
                state.activeVariantsByServiceId[service.id]
                    .orEmpty()
                    .firstOrNull { it.id == vid }
                    ?: return state.copy(
                        draftItems = validatedDraftItems,
                        previewPlan = null,
                        previewErrorMessage = "Varian yang dipilih tidak valid untuk layanan ${service.name}."
                    )
            }
            val itemFees = resolveAppliedItemFees(
                allServiceFees = state.activeItemFeesByServiceId[service.id].orEmpty(),
                selectedFeeIds = validatedItem.selectedServiceFeeIds,
                excludedOptionalAutoFeeIds = validatedItem.excludedOptionalAutoFeeIds
            )
            resolvedItems.add(
                ResolvedOrderItemMaster(
                    item = validatedItem,
                    service = service,
                    variant = variant,
                    appliedServiceFees = itemFees
                )
            )
        }

        val appliedOrderFees = resolveAppliedOrderFees(
            allOrderFees = state.activeOrderFees,
            selectedOrderFeeIds = validatedInput.selectedOrderFeeIds,
            excludedOptionalAutoOrderFeeIds = validatedInput.excludedOptionalAutoOrderFeeIds
        )

        return when (
            val calcResult = orderCreationCalculator.calculateOrder(
                resolvedItems = resolvedItems,
                appliedOrderFees = appliedOrderFees,
                manualOrderAdjustments = validatedInput.manualOrderAdjustments,
                actorUserId = state.activeActorId.ifEmpty { PREVIEW_ACTOR_PLACEHOLDER }
            )
        ) {
            is OrderCreationCalculator.CalculationResult.Calculated -> {
                state.copy(
                    draftItems = validatedDraftItems,
                    previewPlan = calcResult.plan,
                    previewErrorMessage = null
                )
            }
            is OrderCreationCalculator.CalculationResult.Failed -> {
                state.copy(
                    draftItems = validatedDraftItems,
                    previewPlan = null,
                    previewErrorMessage = calcResult.message
                )
            }
        }
    }

    private fun validateLineInputs(
        item: OrderDraftItemUiState,
        service: ServiceItem
    ): String? {
        return if (service.unitCode == ServiceUnitCode.KG) {
            val raw = item.weightKgInput.trim()
            if (raw.isEmpty()) {
                "Masukkan berat aktual (kg) untuk ${service.name}."
            } else if (OrderCreationCalculator.parseKilogramsExactToGramsOrNull(raw) == null) {
                "Format berat kg tidak valid (maksimal 3 angka desimal dan > 0)."
            } else {
                null
            }
        } else {
            val qty = item.quantityInput.trim().toLongOrNull()
            when {
                qty == null || qty <= 0L || qty > Int.MAX_VALUE.toLong() ->
                    "Jumlah satuan harus bilangan bulat positif."
                service.pricingMode == ServicePricingMode.FIXED && qty != 1L ->
                    "Layanan harga tetap wajib berjumlah 1."
                else -> null
            }
        }
    }

    private fun buildOrderCreateRequest(
        state: OrderCreationUiState,
        customerId: String
    ): OrderCreateRequest? {
        val servicesById = state.activeServices.associateBy { it.id }
        val itemInputs = ArrayList<OrderCreateItemInput>(state.draftItems.size)
        for (draftItem in state.draftItems) {
            val serviceId = draftItem.serviceId ?: return null
            val service = servicesById[serviceId] ?: return null
            val isKg = service.unitCode == ServiceUnitCode.KG
            val qty = if (isKg || service.pricingMode == ServicePricingMode.FIXED) {
                1L
            } else {
                draftItem.quantityInput.trim().toLongOrNull() ?: return null
            }
            val weightInput = if (isKg) {
                OrderItemWeightInput.KilogramsText(draftItem.weightKgInput.trim())
            } else {
                null
            }
            itemInputs.add(
                OrderCreateItemInput(
                    serviceId = service.id,
                    variantId = draftItem.variantId,
                    quantity = qty,
                    weightInput = weightInput,
                    manualPriceOverride = null,
                    selectedServiceFeeIds = draftItem.selectedManualFeeIds.sorted(),
                    excludedOptionalAutoFeeIds = draftItem.excludedOptionalAutoFeeIds.sorted(),
                    manualAdjustments = emptyList()
                )
            )
        }

        return OrderCreateRequest(
            businessId = state.activeBusinessId,
            customerId = customerId,
            idempotencyKey = state.draftIdempotencyKey.ifBlank { uuidProvider() },
            items = itemInputs,
            selectedOrderFeeIds = state.selectedManualOrderFeeIds.sorted(),
            excludedOptionalAutoOrderFeeIds = state.excludedOptionalAutoOrderFeeIds.sorted(),
            manualOrderAdjustments = emptyList(),
            estimatedCompletionAtUtcMillis = null,
            notes = state.notesInput.trim().takeIf { it.isNotEmpty() }
        )
    }

    private fun resolveAppliedItemFees(
        allServiceFees: List<ServiceAdditionalFee>,
        selectedFeeIds: List<String>,
        excludedOptionalAutoFeeIds: List<String>
    ): List<ServiceAdditionalFee> {
        val feesById = allServiceFees.associateBy { it.id }
        val result = ArrayList<ServiceAdditionalFee>()
        val includedIds = HashSet<String>()

        for (id in selectedFeeIds) {
            val fee = feesById[id] ?: continue
            if (includedIds.add(fee.id)) {
                result.add(fee)
            }
        }
        val excludedSet = excludedOptionalAutoFeeIds.toSet()
        for (fee in allServiceFees) {
            if (fee.applicationMode == FeeApplicationMode.AUTOMATIC &&
                fee.id !in excludedSet &&
                includedIds.add(fee.id)
            ) {
                result.add(fee)
            }
        }
        return result
    }

    private fun resolveAppliedOrderFees(
        allOrderFees: List<ServiceAdditionalFee>,
        selectedOrderFeeIds: List<String>,
        excludedOptionalAutoOrderFeeIds: List<String>
    ): List<ServiceAdditionalFee> {
        val feesById = allOrderFees.associateBy { it.id }
        val result = ArrayList<ServiceAdditionalFee>()
        val includedIds = HashSet<String>()

        for (id in selectedOrderFeeIds) {
            val fee = feesById[id] ?: continue
            if (includedIds.add(fee.id)) {
                result.add(fee)
            }
        }
        val excludedSet = excludedOptionalAutoOrderFeeIds.toSet()
        for (fee in allOrderFees) {
            if (fee.applicationMode == FeeApplicationMode.AUTOMATIC &&
                fee.id !in excludedSet &&
                includedIds.add(fee.id)
            ) {
                result.add(fee)
            }
        }
        return result
    }

    private fun CreatedOrder.toSummaryItem(customer: Customer): OrderSummaryItem = OrderSummaryItem(
        id = id,
        businessId = businessId,
        customerId = customerId,
        customerName = customer.name,
        customerNumber = customer.customerNumber,
        orderNumber = orderNumber,
        orderStatus = orderStatus,
        paymentStatus = paymentStatus,
        itemCount = items.size,
        subtotal = subtotal,
        discountTotal = discountTotal,
        additionalFeeTotal = additionalFeeTotal,
        grandTotal = grandTotal,
        notes = notes,
        createdAt = createdAt
    )

    private fun mergeOrderSummary(
        existing: List<OrderSummaryItem>,
        added: OrderSummaryItem
    ): List<OrderSummaryItem> {
        val withoutDuplicate = existing.filterNot { it.id == added.id }
        return listOf(added) + withoutDuplicate
    }

    class Factory(
        private val customerRepositoryProvider: () -> CustomerRepository,
        private val serviceCatalogRepositoryProvider: () -> ServiceCatalogRepository,
        private val orderCreationCalculatorProvider: () -> OrderCreationCalculator,
        private val orderCreationRepositoryProvider: () -> OrderCreationRepository,
        private val orderReadRepositoryProvider: (() -> OrderReadRepository)? = null,
        private val productionStageRepositoryProvider: (() -> ProductionStageRepository)? = null,
        private val userPermissionRepositoryProvider: (() -> UserPermissionRepository)? = null,
        private val qualityControlRepositoryProvider: (() -> QualityControlRepository)? = null,
        private val orderHandoverRepositoryProvider: (() -> OrderHandoverRepository)? = null,
        private val handoverPolicyStoreProvider: (() -> HandoverPolicyStore)? = null,
        private val paymentRepositoryProvider: (() -> PaymentRepository)? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(OrderCreationViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return OrderCreationViewModel(
                customerRepository = customerRepositoryProvider(),
                serviceCatalogRepository = serviceCatalogRepositoryProvider(),
                orderCreationCalculator = orderCreationCalculatorProvider(),
                orderCreationRepository = orderCreationRepositoryProvider(),
                orderReadRepository = orderReadRepositoryProvider?.invoke(),
                productionStageRepository = productionStageRepositoryProvider?.invoke(),
                userPermissionRepository = userPermissionRepositoryProvider?.invoke(),
                qualityControlRepository = qualityControlRepositoryProvider?.invoke(),
                orderHandoverRepository = orderHandoverRepositoryProvider?.invoke(),
                handoverPolicyStore = handoverPolicyStoreProvider?.invoke(),
                paymentRepository = paymentRepositoryProvider?.invoke()
            ) as T
        }
    }

    private companion object {
        const val PREVIEW_CUSTOMER_PLACEHOLDER = "preview-customer"
        const val PREVIEW_BUSINESS_PLACEHOLDER = "preview-business"
        const val PREVIEW_ACTOR_PLACEHOLDER = "preview-actor"
    }
}

package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.order.CalculatedOrderPlan
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderPaymentSummary
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemHandoverRemaining
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlocker
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckModel

enum class ProductionStageActionType {
    START,
    COMPLETE
}

data class StageMutationRetryContext(
    val orderId: String,
    val stageId: String,
    val actionType: ProductionStageActionType
)

data class OrderDraftItemUiState(
    val lineId: String,
    val serviceId: String? = null,
    val variantId: String? = null,
    val weightKgInput: String = "",
    val quantityInput: String = "1",
    val selectedManualFeeIds: Set<String> = emptySet(),
    val excludedOptionalAutoFeeIds: Set<String> = emptySet(),
    val inputErrorMessage: String? = null
)

data class OrderSubmissionSuccessUiState(
    val order: CreatedOrder,
    val customerName: String?,
    val customerNumber: String?,
    val isIdempotentReplay: Boolean,
    val entitlementMode: H2OrderCreateMode?
)

data class OrderCreationUiState(
    val isCreatingOrder: Boolean = false,
    val ordersList: List<OrderSummaryItem> = emptyList(),
    val isOrdersLoading: Boolean = false,
    val hasLoadedOrders: Boolean = false,
    val ordersLoadError: String? = null,
    val selectedOrderId: String? = null,
    val selectedOrderDetail: OrderDetail? = null,
    val isOrderDetailLoading: Boolean = false,
    val orderDetailError: String? = null,
    val isOrderDetailNotFound: Boolean = false,
    val isOrderDetailVisible: Boolean = false,
    val productionOrderStatus: OrderStatus? = null,
    val productionStages: List<OrderItemProductionStageModel> = emptyList(),
    val productionEventsByStageId: Map<String, List<ProductionStageEventModel>> = emptyMap(),
    val isProductionLoading: Boolean = false,
    val productionLoadError: String? = null,
    val isProductionPermissionDenied: Boolean = false,
    val productionDataLoadedForOrderId: String? = null,
    val canUpdateProductionStage: Boolean = false,
    val mutatingStageId: String? = null,
    val mutatingStageAction: ProductionStageActionType? = null,
    val productionActionError: String? = null,
    val productionActionSuccessMessage: String? = null,
    val lastFailedStageAction: StageMutationRetryContext? = null,
    val isQcAvailable: Boolean = false,
    val qualityChecks: List<QualityCheckModel> = emptyList(),
    val isQcLoading: Boolean = false,
    val qcLoadError: String? = null,
    val isQcPermissionDenied: Boolean = false,
    val qcDataLoadedForOrderId: String? = null,
    val canRecordQc: Boolean = false,
    val canResolveQcFinding: Boolean = false,
    val canAcceptQcFinding: Boolean = false,
    val canConfirmPacking: Boolean = false,
    val qcRecordDialog: QcRecordDialogState? = null,
    val isQcSubmitting: Boolean = false,
    val qcFindingActionDialog: QcFindingActionDialogState? = null,
    val mutatingFindingId: String? = null,
    val isConfirmingPacking: Boolean = false,
    val qcActionError: String? = null,
    val qcActionSuccessMessage: String? = null,
    val packingGateBlockers: List<PackingGateBlocker> = emptyList(),
    val packingGateErrorMessage: String? = null,
    val lastConfirmedPackingResult: PackingConfirmationResult.Confirmed? = null,
    val lastFailedQcAction: QcRetryableAction? = null,
    val isHandoverAvailable: Boolean = false,
    val handovers: List<OrderHandoverModel> = emptyList(),
    val itemRemaining: List<OrderItemHandoverRemaining> = emptyList(),
    val isPartialHandoverEnabled: Boolean = false,
    val isHandoverLoading: Boolean = false,
    val handoverLoadError: String? = null,
    val isHandoverPermissionDenied: Boolean = false,
    val handoverDataLoadedForOrderId: String? = null,
    val canExecuteHandover: Boolean = false,
    val canCancelHandover: Boolean = false,
    val canOverrideHandoverPayment: Boolean = false,
    val executeHandoverDialog: ExecuteHandoverDialogState? = null,
    val isExecutingHandover: Boolean = false,
    val cancelHandoverDialog: CancelHandoverDialogState? = null,
    val cancellingHandoverId: String? = null,
    val handoverActionError: String? = null,
    val handoverActionSuccessMessage: String? = null,
    val lastFailedHandoverAction: HandoverRetryableAction? = null,
    val isPaymentAvailable: Boolean = false,
    val orderPaymentSummary: OrderPaymentSummary? = null,
    val isPaymentSummaryLoading: Boolean = false,
    val paymentSummaryLoadError: String? = null,
    val isPaymentPermissionDenied: Boolean = false,
    val paymentSummaryLoadedForOrderId: String? = null,
    val canReceivePayment: Boolean = false,
    val receiveCashPaymentDialog: ReceiveCashPaymentDialogState? = null,
    val isSubmittingPayment: Boolean = false,
    val paymentActionError: String? = null,
    val paymentActionSuccessMessage: String? = null,
    val createdOrderPayments: List<CreatedOrderPaymentRef> = emptyList(),
    val activeBusinessId: String = "",
    val activeActorId: String = "",
    val activeActorRole: UserRole? = null,
    val draftIdempotencyKey: String = "",
    val customerSearchQuery: String = "",
    val customers: List<Customer> = emptyList(),
    val customersPage: Int = 0,
    val hasMoreCustomers: Boolean = false,
    val isCustomersLoading: Boolean = false,
    val isCustomersLoadingMore: Boolean = false,
    val isCustomerPermissionDenied: Boolean = false,
    val customersErrorMessage: String? = null,
    val selectedCustomer: Customer? = null,
    val isCustomerPickerExpanded: Boolean = true,
    val isCatalogLoading: Boolean = false,
    val catalogErrorMessage: String? = null,
    val catalogSnapshot: ServiceCatalogSnapshot? = null,
    val activeServices: List<ServiceItem> = emptyList(),
    val activeVariantsByServiceId: Map<String, List<ServiceVariant>> = emptyMap(),
    val activeItemFeesByServiceId: Map<String, List<ServiceAdditionalFee>> = emptyMap(),
    val activeOrderFees: List<ServiceAdditionalFee> = emptyList(),
    val draftItems: List<OrderDraftItemUiState> = emptyList(),
    val selectedManualOrderFeeIds: Set<String> = emptySet(),
    val excludedOptionalAutoOrderFeeIds: Set<String> = emptySet(),
    val notesInput: String = "",
    val previewPlan: CalculatedOrderPlan? = null,
    val previewErrorMessage: String? = null,
    val isSubmitting: Boolean = false,
    val submitErrorMessage: String? = null,
    val isIdempotencyConflict: Boolean = false,
    val submissionSuccess: OrderSubmissionSuccessUiState? = null
) {
    val canSubmit: Boolean
        get() = isCreatingOrder &&
            !isSubmitting &&
            submissionSuccess == null &&
            !isIdempotencyConflict &&
            activeBusinessId.isNotBlank() &&
            selectedCustomer != null &&
            !isCatalogLoading &&
            catalogErrorMessage == null &&
            draftItems.isNotEmpty() &&
            draftItems.all { it.serviceId != null && it.inputErrorMessage == null } &&
            previewPlan != null &&
            previewErrorMessage == null

    val canShowReceivePaymentButton: Boolean
        get() {
            val detail = selectedOrderDetail ?: return false
            val summary = orderPaymentSummary ?: return false
            return isOrderDetailVisible &&
                !isOrderDetailLoading &&
                !isPaymentSummaryLoading &&
                !isPaymentPermissionDenied &&
                canReceivePayment &&
                summary.orderId == detail.id &&
                detail.orderStatus != OrderStatus.CANCELLED &&
                detail.paymentStatus != PaymentStatus.PAID &&
                summary.canReceivePayment
        }
}

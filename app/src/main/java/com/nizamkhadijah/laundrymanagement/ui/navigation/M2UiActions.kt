package com.nizamkhadijah.laundrymanagement.ui.navigation

import androidx.compose.runtime.Immutable
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUp
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNote
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreference
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverModel
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckFindingModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CreditLimitMode
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerCrmTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FollowUpDuePreset
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogTab

@Immutable
data class CustomerUiActions(
    val onEnsureLoaded: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onStatusFilterSelect: (CustomerStatusFilter) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onSelectCustomer: (String) -> Unit = {},
    val onCloseDetail: () -> Unit = {},
    val onRetryDetail: () -> Unit = {},
    val onOpenCreateCustomer: () -> Unit = {},
    val onOpenEditCustomer: (Customer) -> Unit = {},
    val onCustomerFormNameChange: (String) -> Unit = {},
    val onCustomerFormPhoneChange: (String) -> Unit = {},
    val onCustomerFormAddressChange: (String) -> Unit = {},
    val onCustomerFormNotesChange: (String) -> Unit = {},
    val onCustomerFormCreditModeChange: (CreditLimitMode) -> Unit = {},
    val onCustomerFormCreditAmountChange: (String) -> Unit = {},
    val onCustomerFormCreditReasonChange: (String) -> Unit = {},
    val onOpenDuplicateCandidate: (String) -> Unit = {},
    val onSubmitCustomerForm: () -> Unit = {},
    val onDismissCustomerForm: () -> Unit = {},
    val onRequestArchiveOrReactivate: (Customer) -> Unit = {},
    val onConfirmStatusChange: () -> Unit = {},
    val onDismissStatusConfirm: () -> Unit = {},
    val onOpenCreditLimitDialog: (Customer) -> Unit = {},
    val onCreditLimitModeChange: (CreditLimitMode) -> Unit = {},
    val onCreditLimitAmountChange: (String) -> Unit = {},
    val onCreditLimitReasonChange: (String) -> Unit = {},
    val onSubmitCreditLimit: () -> Unit = {},
    val onDismissCreditLimit: () -> Unit = {},
    val onSelectCrmTab: (CustomerCrmTab) -> Unit = {},
    val onOpenAddNote: (String) -> Unit = {},
    val onOpenEditNote: (CustomerNote) -> Unit = {},
    val onNoteTypeChange: (CustomerNoteType) -> Unit = {},
    val onNoteContentChange: (String) -> Unit = {},
    val onSubmitNote: () -> Unit = {},
    val onDismissNote: () -> Unit = {},
    val onArchiveNote: (CustomerNote) -> Unit = {},
    val onDeleteNote: (CustomerNote) -> Unit = {},
    val onConfirmDeleteNote: () -> Unit = {},
    val onDismissDeleteNote: () -> Unit = {},
    val onOpenOperationalPreferences: (String) -> Unit = {},
    val onSelectAromaPreference: (FragrancePreferenceOption) -> Unit = {},
    val onToggleWashHandlingPreference: (WashHandlingPreferenceOption) -> Unit = {},
    val onSelectFinishingPreference: (FinishingPreferenceOption) -> Unit = {},
    val onSpecialNotesPreferenceChange: (String) -> Unit = {},
    val onSubmitPreference: () -> Unit = {},
    val onDismissPreference: () -> Unit = {},
    val onDeletePreference: (CustomerPreference) -> Unit = {},
    val onOpenAddFollowUp: (String) -> Unit = {},
    val onFollowUpTypeChange: (CustomerFollowUpType) -> Unit = {},
    val onFollowUpDescriptionChange: (String) -> Unit = {},
    val onFollowUpDuePresetChange: (FollowUpDuePreset) -> Unit = {},
    val onFollowUpAssigneeChange: (String?) -> Unit = {},
    val onSubmitFollowUp: () -> Unit = {},
    val onDismissFollowUp: () -> Unit = {},
    val onCompleteFollowUp: (CustomerFollowUp) -> Unit = {},
    val onCancelFollowUp: (CustomerFollowUp) -> Unit = {},
    val onDismissFeedback: () -> Unit = {}
)

@Immutable
data class ServiceCatalogUiActions(
    val onOpenCatalog: () -> Unit = {},
    val onCloseCatalog: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSelectTab: (ServiceCatalogTab) -> Unit = {},
    val onSelectCategoryFilter: (FixedServiceCategory?) -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
    val onOpenAddService: () -> Unit = {},
    val onOpenEditService: (ServiceItem) -> Unit = {},
    val onServiceCategoryChange: (FixedServiceCategory) -> Unit = {},
    val onServiceCodeChange: (String) -> Unit = {},
    val onServiceNameChange: (String) -> Unit = {},
    val onServiceUnitChange: (ServiceUnitCode) -> Unit = {},
    val onServicePricingModeChange: (ServicePricingMode) -> Unit = {},
    val onServiceBasePriceChange: (String) -> Unit = {},
    val onServiceDurationChange: (String) -> Unit = {},
    val onServiceDescriptionChange: (String) -> Unit = {},
    val onServiceOtherNoteChange: (String) -> Unit = {},
    val onSubmitService: () -> Unit = {},
    val onDismissService: () -> Unit = {},
    val onToggleServiceStatus: (ServiceItem) -> Unit = {},
    val onDeleteService: (ServiceItem) -> Unit = {},
    val onOpenAddVariant: (ServiceItem) -> Unit = {},
    val onOpenEditVariant: (ServiceItem, ServiceVariant) -> Unit = { _, _ -> },
    val onVariantCodeChange: (String) -> Unit = {},
    val onVariantNameChange: (String) -> Unit = {},
    val onVariantPricingModeChange: (VariantPricingMode) -> Unit = {},
    val onVariantFixedPriceChange: (String) -> Unit = {},
    val onVariantAdjustmentTypeChange: (VariantAdjustmentType) -> Unit = {},
    val onVariantAdjustmentValueChange: (String) -> Unit = {},
    val onVariantRoundingModeChange: (WeightRoundingMode) -> Unit = {},
    val onVariantRoundingIncrementChange: (String) -> Unit = {},
    val onVariantMinWeightChange: (String) -> Unit = {},
    val onVariantMinFeeChange: (String) -> Unit = {},
    val onVariantCutoffTimeChange: (String) -> Unit = {},
    val onSubmitVariant: () -> Unit = {},
    val onDismissVariant: () -> Unit = {},
    val onToggleVariantStatus: (ServiceVariant) -> Unit = {},
    val onDeleteVariant: (ServiceVariant) -> Unit = {},
    val onOpenAddFee: () -> Unit = {},
    val onOpenEditFee: (ServiceAdditionalFee) -> Unit = {},
    val onFeeScopeChange: (FeeApplicabilityScope) -> Unit = {},
    val onFeeServiceChange: (String?) -> Unit = {},
    val onFeeCodeChange: (String) -> Unit = {},
    val onFeeNameChange: (String) -> Unit = {},
    val onFeeCalcTypeChange: (FeeCalculationType) -> Unit = {},
    val onFeeAmountChange: (String) -> Unit = {},
    val onFeePercentageChange: (String) -> Unit = {},
    val onFeeModeChange: (FeeApplicationMode) -> Unit = {},
    val onFeeOptionalChange: (Boolean) -> Unit = {},
    val onFeeDescriptionChange: (String) -> Unit = {},
    val onSubmitFee: () -> Unit = {},
    val onDismissFee: () -> Unit = {},
    val onToggleFeeStatus: (ServiceAdditionalFee) -> Unit = {},
    val onDeleteFee: (ServiceAdditionalFee) -> Unit = {},
    val onSimSelectService: (String) -> Unit = {},
    val onSimSelectVariant: (String?) -> Unit = {},
    val onSimWeightChange: (String) -> Unit = {},
    val onSimQuantityChange: (String) -> Unit = {},
    val onSimToggleFee: (String) -> Unit = {}
)

@Immutable
data class OrderCreationUiActions(
    val onEnsureOrdersLoaded: () -> Unit = {},
    val onRefreshOrders: () -> Unit = {},
    val onOpenOrderDetail: (String) -> Unit = {},
    val onCloseOrderDetail: () -> Unit = {},
    val onRetryOrderDetail: () -> Unit = {},
    val onRetryOrderProductionProgress: () -> Unit = {},
    val onStartProductionStage: (String) -> Unit = {},
    val onCompleteProductionStage: (String) -> Unit = {},
    val onRetryFailedProductionStageAction: () -> Unit = {},
    val onDismissProductionActionFeedback: () -> Unit = {},
    val onRetryOrderQualityControl: () -> Unit = {},
    val onOpenRecordQcDialog: (String) -> Unit = {},
    val onDismissRecordQcDialog: () -> Unit = {},
    val onSelectRecordQcStatus: (QualityCheckStatus) -> Unit = {},
    val onUpdateRecordQcNotes: (String) -> Unit = {},
    val onAddDraftQcFinding: () -> Unit = {},
    val onRemoveDraftQcFinding: (String) -> Unit = {},
    val onUpdateDraftQcFindingCode: (String, String) -> Unit = { _, _ -> },
    val onUpdateDraftQcFindingType: (String, QcFindingType) -> Unit = { _, _ -> },
    val onUpdateDraftQcFindingSeverity: (String, QcFindingSeverity) -> Unit = { _, _ -> },
    val onUpdateDraftQcFindingDescription: (String, String) -> Unit = { _, _ -> },
    val onRegenerateQcIdempotencyKey: () -> Unit = {},
    val onSubmitRecordQc: () -> Unit = {},
    val onOpenResolveFindingDialog: (String, QualityCheckFindingModel) -> Unit = { _, _ -> },
    val onOpenAcceptFindingDialog: (String, QualityCheckFindingModel) -> Unit = { _, _ -> },
    val onDismissFindingActionDialog: () -> Unit = {},
    val onUpdateFindingActionNotes: (String) -> Unit = {},
    val onSubmitFindingAction: () -> Unit = {},
    val onConfirmPackingReady: () -> Unit = {},
    val onRetryFailedQcAction: () -> Unit = {},
    val onDismissQcFeedback: () -> Unit = {},
    val onRetryOrderHandoverSummary: () -> Unit = {},
    val onOpenExecuteHandoverDialog: () -> Unit = {},
    val onDismissExecuteHandoverDialog: () -> Unit = {},
    val onToggleExecuteHandoverItem: (String, Boolean) -> Unit = { _, _ -> },
    val onUpdateExecuteHandoverItemQuantity: (String, String) -> Unit = { _, _ -> },
    val onUpdateExecuteHandoverRecipientName: (String) -> Unit = {},
    val onUpdateExecuteHandoverRecipientRelation: (String) -> Unit = {},
    val onUpdateExecuteHandoverNotes: (String) -> Unit = {},
    val onToggleExecuteHandoverPaymentOverride: (Boolean) -> Unit = {},
    val onUpdateExecuteHandoverOverrideReason: (String) -> Unit = {},
    val onProceedToExecuteHandoverConfirmation: () -> Unit = {},
    val onBackToExecuteHandoverForm: () -> Unit = {},
    val onRegenerateHandoverIdempotencyKey: () -> Unit = {},
    val onSubmitExecuteHandover: () -> Unit = {},
    val onOpenCancelHandoverDialog: (OrderHandoverModel) -> Unit = {},
    val onDismissCancelHandoverDialog: () -> Unit = {},
    val onUpdateCancelHandoverReason: (String) -> Unit = {},
    val onProceedToCancelHandoverConfirmation: () -> Unit = {},
    val onBackToCancelHandoverForm: () -> Unit = {},
    val onRegenerateCancelHandoverIdempotencyKey: () -> Unit = {},
    val onSubmitCancelHandover: () -> Unit = {},
    val onRetryFailedHandoverAction: () -> Unit = {},
    val onDismissHandoverFeedback: () -> Unit = {},
    val onRetryOrderPaymentSummary: () -> Unit = {},
    val onOpenReceiveCashPaymentDialog: () -> Unit = {},
    val onRetryLoadCashPaymentOptions: () -> Unit = {},
    val onDismissReceiveCashPaymentDialog: () -> Unit = {},
    val onSelectPaymentMethod: (String) -> Unit = {},
    val onSelectPaymentAccount: (String) -> Unit = {},
    val onUpdatePaymentReceivedAmount: (String) -> Unit = {},
    val onUpdatePaymentNotes: (String) -> Unit = {},
    val onRegeneratePaymentIdempotencyKey: () -> Unit = {},
    val onSubmitCashPayment: () -> Unit = {},
    val onDismissPaymentFeedback: () -> Unit = {},
    val onOpenCreateOrder: () -> Unit = {},
    val onStartAnotherOrder: () -> Unit = {},
    val onCloseCreateOrder: () -> Unit = {},
    val onCustomerSearchChange: (String) -> Unit = {},
    val onRetryCustomers: () -> Unit = {},
    val onLoadMoreCustomers: () -> Unit = {},
    val onToggleCustomerPicker: (Boolean) -> Unit = {},
    val onSelectCustomer: (Customer) -> Unit = {},
    val onRetryCatalog: () -> Unit = {},
    val onAddDraftItem: () -> Unit = {},
    val onRemoveDraftItem: (String) -> Unit = {},
    val onSelectItemService: (String, String) -> Unit = { _, _ -> },
    val onSelectItemVariant: (String, String?) -> Unit = { _, _ -> },
    val onItemWeightKgChange: (String, String) -> Unit = { _, _ -> },
    val onItemQuantityChange: (String, String) -> Unit = { _, _ -> },
    val onStepItemQuantity: (String, Int) -> Unit = { _, _ -> },
    val onToggleItemFee: (String, String) -> Unit = { _, _ -> },
    val onToggleOrderFee: (String) -> Unit = {},
    val onNotesChange: (String) -> Unit = {},
    val onRegenerateIdempotencyKey: () -> Unit = {},
    val onDismissSubmitError: () -> Unit = {},
    val onSubmitOrder: () -> Unit = {}
)

@Immutable
data class ReceiptUiActions(
    val onIssueOrderReceipt: (String) -> Unit = {},
    val onIssuePaymentReceipt: (String) -> Unit = {},
    val onLoadOrderReceiptHistory: (String) -> Unit = {},
    val onLoadPaymentReceiptHistory: (String) -> Unit = {},
    val onRefreshHistory: () -> Unit = {},
    val onOpenHistoricalReceipt: (String) -> Unit = {},
    val onDismissPreview: () -> Unit = {},
    val onRequestOutput: (com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel) -> Unit = {},
    val onDismissOutputFeedback: () -> Unit = {},
    val onDismissIssueFeedback: () -> Unit = {},
    val onOpenPrinterPicker: () -> Unit = {},
    val onDismissPrinterPicker: () -> Unit = {},
    val onSelectThermalPrinter: (String) -> Unit = {},
    val onBluetoothPermissionResult: (Boolean) -> Unit = {}
)


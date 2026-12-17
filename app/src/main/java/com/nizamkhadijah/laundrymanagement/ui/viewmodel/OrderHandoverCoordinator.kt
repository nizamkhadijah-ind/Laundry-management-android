package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CancelOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ExecuteOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverItemInput
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverCancelResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverExecuteResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverListResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverRepository
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemHandoverRemaining
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckListResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityControlRepository
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class OrderHandoverCoordinator(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<OrderCreationUiState>,
    private val orderHandoverRepository: OrderHandoverRepository?,
    private val handoverPolicyStore: HandoverPolicyStore?,
    private val productionStageRepository: ProductionStageRepository?,
    private val qualityControlRepository: QualityControlRepository?,
    private val orderReadRepository: OrderReadRepository?,
    private val userPermissionRepository: UserPermissionRepository?,
    private val uuidProvider: () -> String
) {
    private val handoverLoadVersion = AtomicLong(0L)
    private val handoverMutationVersion = AtomicLong(0L)

    private var handoverLoadJob: Job? = null
    private var handoverMutationJob: Job? = null

    @Volatile
    private var handoverMutationInFlight: Boolean = false

    private data class HandoverPermissions(
        val canExecuteHandover: Boolean,
        val canCancelHandover: Boolean,
        val canOverridePayment: Boolean
    )

    fun cancelMutationsForOrderSwitch() {
        handoverMutationVersion.incrementAndGet()
        handoverMutationJob?.cancel()
        handoverMutationInFlight = false
    }

    fun cancelAndResetAll() {
        handoverLoadVersion.incrementAndGet()
        handoverMutationVersion.incrementAndGet()
        handoverLoadJob?.cancel()
        handoverMutationJob?.cancel()
        handoverMutationInFlight = false
    }

    fun loadHandoverSummaryForOrder(orderId: String) {
        val targetOrderId = orderId
        val version = handoverLoadVersion.incrementAndGet()
        handoverLoadJob?.cancel()

        val repo = orderHandoverRepository
        if (repo == null) {
            uiState.update {
                it.copy(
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
                    lastFailedHandoverAction = null
                )
            }
            return
        }

        uiState.update {
            it.copy(
                isHandoverAvailable = true,
                handovers = emptyList(),
                itemRemaining = emptyList(),
                isHandoverLoading = true,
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
                lastFailedHandoverAction = null
            )
        }

        handoverLoadJob = scope.launch {
            try {
                val result = repo.getOrderHandoverSummary(targetOrderId)
                if (handoverLoadVersion.get() != version) return@launch
                when (result) {
                    is OrderHandoverListResult.Success -> {
                        val preState = uiState.value
                        val businessId = preState.activeBusinessId.ifBlank {
                            preState.selectedOrderDetail?.businessId.orEmpty()
                        }
                        val partialEnabled = resolvePartialPolicyEnabled(businessId)
                        val perms = resolveHandoverPermissions(
                            businessId = businessId,
                            actorId = preState.activeActorId,
                            actorRole = preState.activeActorRole
                        )
                        if (handoverLoadVersion.get() != version) return@launch

                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val activeBiz = current.activeBusinessId
                            if (activeBiz.isNotEmpty() && result.handovers.any { it.businessId != activeBiz }) {
                                return@update current.copy(
                                    handovers = emptyList(),
                                    itemRemaining = emptyList(),
                                    isHandoverLoading = false,
                                    handoverLoadError = null,
                                    isHandoverPermissionDenied = false,
                                    handoverDataLoadedForOrderId = null,
                                    canExecuteHandover = false,
                                    canCancelHandover = false,
                                    canOverrideHandoverPayment = false
                                )
                            }
                            val sanitizedHandovers = sanitizeHandovers(result.handovers, targetOrderId, activeBiz)
                            current.copy(
                                handovers = sanitizedHandovers,
                                itemRemaining = result.itemRemaining,
                                isPartialHandoverEnabled = partialEnabled,
                                isHandoverLoading = false,
                                handoverLoadError = null,
                                isHandoverPermissionDenied = false,
                                handoverDataLoadedForOrderId = targetOrderId,
                                canExecuteHandover = perms.canExecuteHandover,
                                canCancelHandover = perms.canCancelHandover,
                                canOverrideHandoverPayment = perms.canOverridePayment
                            )
                        }
                    }
                    OrderHandoverListResult.OrderNotFound -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                handovers = emptyList(),
                                itemRemaining = emptyList(),
                                isHandoverLoading = false,
                                handoverLoadError = "Pesanan tidak ditemukan atau tidak tersedia untuk usaha aktif.",
                                isHandoverPermissionDenied = false,
                                handoverDataLoadedForOrderId = null,
                                canExecuteHandover = false,
                                canCancelHandover = false,
                                canOverrideHandoverPayment = false
                            )
                        }
                    }
                    is OrderHandoverListResult.AuthorizationFailure -> {
                        val isPermissionDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMessage = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses untuk melihat data serah terima tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                handovers = emptyList(),
                                itemRemaining = emptyList(),
                                isHandoverLoading = false,
                                handoverLoadError = safeMessage,
                                isHandoverPermissionDenied = isPermissionDenied,
                                handoverDataLoadedForOrderId = null,
                                canExecuteHandover = false,
                                canCancelHandover = false,
                                canOverrideHandoverPayment = false
                            )
                        }
                    }
                    is OrderHandoverListResult.DatabaseError -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                handovers = emptyList(),
                                itemRemaining = emptyList(),
                                isHandoverLoading = false,
                                handoverLoadError = "Gagal memuat data serah terima. Silakan coba lagi.",
                                isHandoverPermissionDenied = false,
                                handoverDataLoadedForOrderId = null,
                                canExecuteHandover = false,
                                canCancelHandover = false,
                                canOverrideHandoverPayment = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (handoverLoadVersion.get() == version) {
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            handovers = emptyList(),
                            itemRemaining = emptyList(),
                            isHandoverLoading = false,
                            handoverLoadError = "Gagal memuat data serah terima. Silakan coba lagi.",
                            isHandoverPermissionDenied = false,
                            handoverDataLoadedForOrderId = null
                        )
                    }
                }
            }
        }
    }

    fun openExecuteHandoverDialog() {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover || uiState.value.cancellingHandoverId != null) return
        val current = uiState.value
        if (!current.isOrderDetailVisible || current.isHandoverLoading) return
        val targetOrderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        val detail = current.selectedOrderDetail?.takeIf { it.id == targetOrderId } ?: return
        if (orderHandoverRepository == null) return

        if (userPermissionRepository != null && !current.canExecuteHandover) {
            uiState.update {
                it.copy(
                    handoverActionError = "Akses untuk menjalankan serah terima pesanan tidak tersedia untuk akun Anda.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        val effectiveStatus = current.productionOrderStatus ?: detail.orderStatus
        if (effectiveStatus != OrderStatus.READY_FOR_HANDOVER &&
            effectiveStatus != OrderStatus.PARTIALLY_HANDED_OVER
        ) {
            uiState.update {
                it.copy(
                    handoverActionError = "Pesanan harus berstatus Siap Diambil atau Diambil Sebagian sebelum diserahkan.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        val remainingItems = resolveEffectiveRemainingItems(current.itemRemaining, detail)
        val draftItems = remainingItems
            .filter { it.remainingQuantity > 0 }
            .map { rem ->
                HandoverDraftItemInputUiState(
                    orderItemId = rem.orderItemId,
                    serviceNameSnapshot = rem.serviceNameSnapshot,
                    unitCodeSnapshot = rem.unitCodeSnapshot,
                    totalOrderedQuantity = rem.totalOrderedQuantity,
                    totalHandedOverQuantity = rem.totalHandedOverQuantity,
                    remainingQuantity = rem.remainingQuantity,
                    isSelected = true,
                    quantityInput = rem.remainingQuantity.toString()
                )
            }

        if (draftItems.isEmpty()) {
            uiState.update {
                it.copy(
                    handoverActionError = "Seluruh item pada pesanan ini sudah diserahkan.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        val canUseOverride = current.activeActorRole == UserRole.OWNER &&
            (userPermissionRepository == null || (current.canExecuteHandover && current.canOverrideHandoverPayment))

        uiState.update {
            it.copy(
                executeHandoverDialog = ExecuteHandoverDialogState(
                    orderId = targetOrderId,
                    orderNumber = detail.orderNumber,
                    paymentStatus = detail.paymentStatus,
                    isPartialHandoverEnabled = current.isPartialHandoverEnabled,
                    idempotencyKey = uuidProvider(),
                    items = draftItems,
                    recipientNameInput = detail.customerName?.takeIf { n -> n.isNotBlank() }.orEmpty(),
                    recipientRelationInput = "",
                    notesInput = "",
                    canUsePaymentOverride = canUseOverride,
                    paymentOverrideUsed = false,
                    overrideReasonInput = "",
                    isConfirmationStep = false,
                    hasSubmittedWithCurrentKey = false,
                    validationError = null,
                    isIdempotencyConflict = false
                ),
                handoverActionError = null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null
            )
        }
    }

    fun dismissExecuteHandoverDialog() {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        uiState.update { it.copy(executeHandoverDialog = null) }
    }

    fun toggleExecuteHandoverItem(orderItemId: String, selected: Boolean) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        updateExecuteDialogPayload { dialog ->
            if (!dialog.isPartialHandoverEnabled) return@updateExecuteDialogPayload dialog
            dialog.copy(
                items = dialog.items.map { item ->
                    if (item.orderItemId == orderItemId) {
                        item.copy(isSelected = selected)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun updateExecuteHandoverItemQuantity(orderItemId: String, rawQuantity: String) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        val digitsOnly = rawQuantity.filter { it.isDigit() }
        updateExecuteDialogPayload { dialog ->
            if (!dialog.isPartialHandoverEnabled) return@updateExecuteDialogPayload dialog
            dialog.copy(
                items = dialog.items.map { item ->
                    if (item.orderItemId == orderItemId) {
                        item.copy(quantityInput = digitsOnly)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun updateExecuteHandoverRecipientName(name: String) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        updateExecuteDialogPayload { it.copy(recipientNameInput = name) }
    }

    fun updateExecuteHandoverRecipientRelation(relation: String) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        updateExecuteDialogPayload { it.copy(recipientRelationInput = relation) }
    }

    fun updateExecuteHandoverNotes(notes: String) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        updateExecuteDialogPayload { it.copy(notesInput = notes) }
    }

    fun toggleExecuteHandoverPaymentOverride(enabled: Boolean) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        val current = uiState.value
        val isOwnerEligible = current.activeActorRole == UserRole.OWNER &&
            (userPermissionRepository == null || (current.canExecuteHandover && current.canOverrideHandoverPayment))
        if (!isOwnerEligible && enabled) return
        updateExecuteDialogPayload { dialog ->
            if (!dialog.canUsePaymentOverride && enabled) return@updateExecuteDialogPayload dialog
            dialog.copy(
                paymentOverrideUsed = enabled,
                overrideReasonInput = if (!enabled) "" else dialog.overrideReasonInput
            )
        }
    }

    fun updateExecuteHandoverOverrideReason(reason: String) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        updateExecuteDialogPayload { it.copy(overrideReasonInput = reason) }
    }

    fun proceedToExecuteHandoverConfirmation() {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        val current = uiState.value
        val dialog = current.executeHandoverDialog ?: return
        val validationError = validateExecuteHandoverDraft(current, dialog)
        if (validationError != null) {
            uiState.update { state ->
                state.copy(
                    executeHandoverDialog = state.executeHandoverDialog?.copy(
                        validationError = validationError,
                        isConfirmationStep = false
                    )
                )
            }
            return
        }
        uiState.update { state ->
            state.copy(
                executeHandoverDialog = state.executeHandoverDialog?.copy(
                    isConfirmationStep = true,
                    validationError = null
                )
            )
        }
    }

    fun backToExecuteHandoverForm() {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        uiState.update { state ->
            state.copy(
                executeHandoverDialog = state.executeHandoverDialog?.copy(
                    isConfirmationStep = false,
                    validationError = null
                )
            )
        }
    }

    fun regenerateHandoverIdempotencyKey() {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        uiState.update { state ->
            val dialog = state.executeHandoverDialog ?: return@update state
            state.copy(
                executeHandoverDialog = dialog.copy(
                    idempotencyKey = uuidProvider(),
                    hasSubmittedWithCurrentKey = false,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun submitExecuteHandover() {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover) return
        val current = uiState.value
        val dialog = current.executeHandoverDialog ?: return
        val repo = orderHandoverRepository ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != dialog.orderId) return

        if (userPermissionRepository != null && !current.canExecuteHandover) {
            uiState.update {
                it.copy(
                    executeHandoverDialog = null,
                    handoverActionError = "Akses untuk menjalankan serah terima pesanan tidak tersedia untuk akun Anda.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        val validationError = validateExecuteHandoverDraft(current, dialog)
        if (validationError != null) {
            uiState.update { state ->
                state.copy(
                    executeHandoverDialog = state.executeHandoverDialog?.copy(
                        validationError = validationError,
                        isConfirmationStep = false
                    )
                )
            }
            return
        }

        val selectedInputs = dialog.items
            .filter { it.isSelected }
            .mapNotNull { item ->
                val qty = item.quantityInput.trim().toIntOrNull() ?: return@mapNotNull null
                HandoverItemInput(
                    orderItemId = item.orderItemId,
                    quantityHandedOver = qty
                )
            }

        val request = ExecuteOrderHandoverRequest(
            orderId = dialog.orderId,
            idempotencyKey = dialog.idempotencyKey,
            items = selectedInputs,
            recipientName = dialog.recipientNameInput.trim().takeIf { it.isNotEmpty() },
            recipientRelation = dialog.recipientRelationInput.trim().takeIf { it.isNotEmpty() },
            paymentOverrideUsed = dialog.paymentOverrideUsed,
            overrideReason = if (dialog.paymentOverrideUsed) {
                dialog.overrideReasonInput.trim().takeIf { it.isNotEmpty() }
            } else {
                null
            },
            notes = dialog.notesInput.trim().takeIf { it.isNotEmpty() }
        )
        executeOrderHandoverInternal(repo = repo, request = request)
    }

    fun openCancelHandoverDialog(handover: OrderHandoverModel) {
        if (handoverMutationInFlight || uiState.value.isExecutingHandover || uiState.value.cancellingHandoverId != null) return
        val current = uiState.value
        if (!current.isOrderDetailVisible || current.isHandoverLoading) return
        val targetOrderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        if (orderHandoverRepository == null) return

        if (userPermissionRepository != null && !current.canCancelHandover) {
            uiState.update {
                it.copy(
                    handoverActionError = "Akses untuk membatalkan serah terima tidak tersedia untuk akun Anda.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        if (handover.handoverStatus != OrderHandoverStatus.COMPLETED) {
            uiState.update {
                it.copy(
                    handoverActionError = "Hanya serah terima berstatus Selesai yang dapat dibatalkan.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        val recipientSummary = listOfNotNull(
            handover.recipientName?.takeIf { it.isNotBlank() },
            handover.recipientRelation?.takeIf { it.isNotBlank() }?.let { "($it)" }
        ).joinToString(" ").ifBlank { "Pelanggan langsung" }

        uiState.update {
            it.copy(
                cancelHandoverDialog = CancelHandoverDialogState(
                    orderId = targetOrderId,
                    handoverId = handover.id,
                    handoverNumber = handover.handoverNumber,
                    recipientSummary = recipientSummary,
                    idempotencyKey = uuidProvider(),
                    reasonInput = "",
                    isConfirmationStep = false,
                    hasSubmittedWithCurrentKey = false,
                    validationError = null,
                    isIdempotencyConflict = false
                ),
                handoverActionError = null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null
            )
        }
    }

    fun dismissCancelHandoverDialog() {
        if (handoverMutationInFlight || uiState.value.cancellingHandoverId != null) return
        uiState.update { it.copy(cancelHandoverDialog = null) }
    }

    fun updateCancelHandoverReason(reason: String) {
        if (handoverMutationInFlight || uiState.value.cancellingHandoverId != null) return
        uiState.update { current ->
            val dialog = current.cancelHandoverDialog ?: return@update current
            val nextKey = if (dialog.hasSubmittedWithCurrentKey) uuidProvider() else dialog.idempotencyKey
            current.copy(
                cancelHandoverDialog = dialog.copy(
                    reasonInput = reason,
                    idempotencyKey = nextKey,
                    hasSubmittedWithCurrentKey = false,
                    isConfirmationStep = false,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun proceedToCancelHandoverConfirmation() {
        if (handoverMutationInFlight || uiState.value.cancellingHandoverId != null) return
        val current = uiState.value
        val dialog = current.cancelHandoverDialog ?: return
        if (dialog.reasonInput.trim().isEmpty()) {
            uiState.update {
                it.copy(
                    cancelHandoverDialog = it.cancelHandoverDialog?.copy(
                        validationError = "Alasan pembatalan serah terima wajib diisi.",
                        isConfirmationStep = false
                    )
                )
            }
            return
        }
        uiState.update {
            it.copy(
                cancelHandoverDialog = it.cancelHandoverDialog?.copy(
                    isConfirmationStep = true,
                    validationError = null
                )
            )
        }
    }

    fun backToCancelHandoverForm() {
        if (handoverMutationInFlight || uiState.value.cancellingHandoverId != null) return
        uiState.update {
            it.copy(
                cancelHandoverDialog = it.cancelHandoverDialog?.copy(
                    isConfirmationStep = false,
                    validationError = null
                )
            )
        }
    }

    fun regenerateCancelHandoverIdempotencyKey() {
        if (handoverMutationInFlight || uiState.value.cancellingHandoverId != null) return
        uiState.update { current ->
            val dialog = current.cancelHandoverDialog ?: return@update current
            current.copy(
                cancelHandoverDialog = dialog.copy(
                    idempotencyKey = uuidProvider(),
                    hasSubmittedWithCurrentKey = false,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun submitCancelHandover() {
        if (handoverMutationInFlight || uiState.value.cancellingHandoverId != null) return
        val current = uiState.value
        val dialog = current.cancelHandoverDialog ?: return
        val repo = orderHandoverRepository ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != dialog.orderId) return

        if (userPermissionRepository != null && !current.canCancelHandover) {
            uiState.update {
                it.copy(
                    cancelHandoverDialog = null,
                    handoverActionError = "Akses untuk membatalkan serah terima tidak tersedia untuk akun Anda.",
                    handoverActionSuccessMessage = null
                )
            }
            return
        }

        val cleanReason = dialog.reasonInput.trim()
        if (cleanReason.isEmpty()) {
            uiState.update {
                it.copy(
                    cancelHandoverDialog = it.cancelHandoverDialog?.copy(
                        validationError = "Alasan pembatalan serah terima wajib diisi.",
                        isConfirmationStep = false
                    )
                )
            }
            return
        }

        val request = CancelOrderHandoverRequest(
            handoverId = dialog.handoverId,
            idempotencyKey = dialog.idempotencyKey,
            reason = cleanReason
        )
        executeCancelHandoverInternal(
            repo = repo,
            targetOrderId = dialog.orderId,
            request = request
        )
    }

    fun retryFailedHandoverAction() {
        if (handoverMutationInFlight) return
        val current = uiState.value
        val failedAction = current.lastFailedHandoverAction ?: return
        val repo = orderHandoverRepository ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != failedAction.orderId) return

        when (failedAction) {
            is HandoverRetryableAction.Execute -> executeOrderHandoverInternal(
                repo = repo,
                request = failedAction.request
            )
            is HandoverRetryableAction.Cancel -> executeCancelHandoverInternal(
                repo = repo,
                targetOrderId = failedAction.orderId,
                request = failedAction.request
            )
        }
    }

    fun dismissHandoverFeedback() {
        uiState.update {
            it.copy(
                handoverActionError = null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null
            )
        }
    }

    private fun executeOrderHandoverInternal(
        repo: OrderHandoverRepository,
        request: ExecuteOrderHandoverRequest
    ) {
        val targetOrderId = request.orderId
        val mutationVersion = handoverMutationVersion.incrementAndGet()
        handoverMutationJob?.cancel()
        handoverMutationInFlight = true

        uiState.update {
            it.copy(
                isExecutingHandover = true,
                handoverActionError = null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null,
                executeHandoverDialog = it.executeHandoverDialog?.copy(
                    hasSubmittedWithCurrentKey = true,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }

        handoverMutationJob = scope.launch {
            try {
                val result = repo.executeHandover(request)
                if (handoverMutationVersion.get() != mutationVersion) return@launch
                val afterState = uiState.value
                if (!afterState.isOrderDetailVisible || afterState.selectedOrderId != targetOrderId) {
                    return@launch
                }

                when (result) {
                    is OrderHandoverExecuteResult.Executed -> {
                        refreshAllAfterHandoverMutation(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Serah terima #${result.handover.handoverNumber} berhasil dicatat.",
                            closeExecuteDialog = true,
                            closeCancelDialog = false
                        )
                    }
                    is OrderHandoverExecuteResult.IdempotentReplay -> {
                        refreshAllAfterHandoverMutation(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Serah terima #${result.handover.handoverNumber} sudah tercatat sebelumnya.",
                            closeExecuteDialog = true,
                            closeCancelDialog = false
                        )
                    }
                    is OrderHandoverExecuteResult.IdempotencyConflict -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Kunci permintaan serah terima bentrok dengan data sebelumnya. Gunakan kunci baru."
                        )
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isExecutingHandover = false,
                                executeHandoverDialog = current.executeHandoverDialog?.copy(
                                    validationError = msg,
                                    isIdempotencyConflict = true,
                                    isConfirmationStep = false
                                ),
                                handoverActionError = if (current.executeHandoverDialog == null) msg else null
                            )
                        }
                    }
                    is OrderHandoverExecuteResult.ValidationFailure -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Data serah terima belum valid. Periksa kembali isian Anda."
                        )
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isExecutingHandover = false,
                                executeHandoverDialog = current.executeHandoverDialog?.copy(
                                    validationError = msg,
                                    isConfirmationStep = false,
                                    isIdempotencyConflict = false
                                ),
                                handoverActionError = if (current.executeHandoverDialog == null) msg else null
                            )
                        }
                    }
                    is OrderHandoverExecuteResult.PaymentRequired -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Pesanan belum lunas. Lunasi pembayaran atau gunakan Owner Override dengan alasan."
                        )
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isExecutingHandover = false,
                                executeHandoverDialog = current.executeHandoverDialog?.copy(
                                    validationError = msg,
                                    isConfirmationStep = false,
                                    isIdempotencyConflict = false
                                ),
                                handoverActionError = if (current.executeHandoverDialog == null) msg else null
                            )
                        }
                    }
                    is OrderHandoverExecuteResult.PartialHandoverDisabled -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Serah terima sebagian dinonaktifkan. Seluruh sisa item wajib diserahkan sekaligus."
                        )
                        syncAfterPartialHandoverDisabled(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            message = msg
                        )
                    }
                    is OrderHandoverExecuteResult.GateRejected -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Pesanan belum memenuhi syarat gerbang untuk diserahkan."
                        )
                        syncAfterConflictOrGateRejection(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            errorMessage = msg,
                            blockers = result.blockers,
                            closeDialogs = true
                        )
                    }
                    is OrderHandoverExecuteResult.AuthorizationFailure -> {
                        val isDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMsg = when (result.reason) {
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Override pembayaran serah terima hanya dapat dilakukan oleh Owner aktif."
                            ProductionAuthFailureReason.PERMISSION_DENIED ->
                                if (request.paymentOverrideUsed) {
                                    "Izin serah terima atau override pembayaran tidak tersedia untuk akun Anda."
                                } else {
                                    "Akses untuk menjalankan serah terima tidak tersedia untuk akun Anda."
                                }
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isExecutingHandover = false,
                                executeHandoverDialog = null,
                                canExecuteHandover = if (result.reason == ProductionAuthFailureReason.PERMISSION_DENIED && !request.paymentOverrideUsed) {
                                    false
                                } else {
                                    current.canExecuteHandover
                                },
                                canOverrideHandoverPayment = if (isDenied && request.paymentOverrideUsed) {
                                    false
                                } else {
                                    current.canOverrideHandoverPayment
                                },
                                handoverActionError = safeMsg,
                                handoverActionSuccessMessage = null,
                                lastFailedHandoverAction = null
                            )
                        }
                    }
                    is OrderHandoverExecuteResult.DatabaseError -> {
                        val retryMsg = "Gagal memproses serah terima. Anda dapat mencoba ulang dengan aman."
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isExecutingHandover = false,
                                executeHandoverDialog = current.executeHandoverDialog?.copy(
                                    validationError = retryMsg,
                                    isIdempotencyConflict = false
                                ),
                                handoverActionError = if (current.executeHandoverDialog == null) retryMsg else null,
                                handoverActionSuccessMessage = null,
                                lastFailedHandoverAction = HandoverRetryableAction.Execute(
                                    orderId = targetOrderId,
                                    request = request
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (handoverMutationVersion.get() == mutationVersion) {
                    uiState.update { it.copy(isExecutingHandover = false) }
                }
                throw e
            } catch (_: Exception) {
                if (handoverMutationVersion.get() == mutationVersion) {
                    val retryMsg = "Gagal memproses serah terima. Anda dapat mencoba ulang dengan aman."
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            isExecutingHandover = false,
                            executeHandoverDialog = current.executeHandoverDialog?.copy(validationError = retryMsg),
                            handoverActionError = if (current.executeHandoverDialog == null) retryMsg else null,
                            lastFailedHandoverAction = HandoverRetryableAction.Execute(
                                orderId = targetOrderId,
                                request = request
                            )
                        )
                    }
                }
            } finally {
                if (handoverMutationVersion.get() == mutationVersion) {
                    handoverMutationInFlight = false
                }
            }
        }
    }

    private fun executeCancelHandoverInternal(
        repo: OrderHandoverRepository,
        targetOrderId: String,
        request: CancelOrderHandoverRequest
    ) {
        val mutationVersion = handoverMutationVersion.incrementAndGet()
        handoverMutationJob?.cancel()
        handoverMutationInFlight = true

        uiState.update {
            it.copy(
                cancellingHandoverId = request.handoverId,
                handoverActionError = null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null,
                cancelHandoverDialog = it.cancelHandoverDialog?.copy(
                    hasSubmittedWithCurrentKey = true,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }

        handoverMutationJob = scope.launch {
            try {
                val result = repo.cancelHandover(request)
                if (handoverMutationVersion.get() != mutationVersion) return@launch
                val afterState = uiState.value
                if (!afterState.isOrderDetailVisible || afterState.selectedOrderId != targetOrderId) {
                    return@launch
                }

                when (result) {
                    is OrderHandoverCancelResult.Cancelled -> {
                        refreshAllAfterHandoverMutation(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Serah terima #${result.handover.handoverNumber} berhasil dibatalkan.",
                            closeExecuteDialog = false,
                            closeCancelDialog = true
                        )
                    }
                    is OrderHandoverCancelResult.IdempotentReplay -> {
                        refreshAllAfterHandoverMutation(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Pembatalan serah terima #${result.handover.handoverNumber} sudah tercatat sebelumnya.",
                            closeExecuteDialog = false,
                            closeCancelDialog = true
                        )
                    }
                    is OrderHandoverCancelResult.IdempotencyConflict -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Kunci permintaan pembatalan bentrok dengan data sebelumnya. Gunakan kunci baru."
                        )
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                cancellingHandoverId = null,
                                cancelHandoverDialog = current.cancelHandoverDialog?.copy(
                                    validationError = msg,
                                    isIdempotencyConflict = true,
                                    isConfirmationStep = false
                                ),
                                handoverActionError = if (current.cancelHandoverDialog == null) msg else null
                            )
                        }
                    }
                    OrderHandoverCancelResult.NotFound -> {
                        syncAfterConflictOrGateRejection(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            errorMessage = "Catatan serah terima tidak ditemukan atau sudah tidak tersedia.",
                            blockers = null,
                            closeDialogs = true
                        )
                    }
                    is OrderHandoverCancelResult.ValidationFailure -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Alasan pembatalan serah terima wajib diisi."
                        )
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                cancellingHandoverId = null,
                                cancelHandoverDialog = current.cancelHandoverDialog?.copy(
                                    validationError = msg,
                                    isConfirmationStep = false,
                                    isIdempotencyConflict = false
                                ),
                                handoverActionError = if (current.cancelHandoverDialog == null) msg else null
                            )
                        }
                    }
                    is OrderHandoverCancelResult.StateConflict -> {
                        val msg = sanitizeHandoverMessage(
                            raw = result.message,
                            fallback = "Status serah terima sudah berubah dan tidak dapat dibatalkan lagi."
                        )
                        syncAfterConflictOrGateRejection(
                            handoverRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            errorMessage = msg,
                            blockers = null,
                            closeDialogs = true
                        )
                    }
                    is OrderHandoverCancelResult.AuthorizationFailure -> {
                        val isDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMsg = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses untuk membatalkan serah terima tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                cancellingHandoverId = null,
                                cancelHandoverDialog = null,
                                canCancelHandover = if (isDenied) false else current.canCancelHandover,
                                handoverActionError = safeMsg,
                                handoverActionSuccessMessage = null,
                                lastFailedHandoverAction = null
                            )
                        }
                    }
                    is OrderHandoverCancelResult.DatabaseError -> {
                        val retryMsg = "Gagal membatalkan serah terima. Anda dapat mencoba ulang dengan aman."
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                cancellingHandoverId = null,
                                cancelHandoverDialog = current.cancelHandoverDialog?.copy(
                                    validationError = retryMsg,
                                    isIdempotencyConflict = false
                                ),
                                handoverActionError = if (current.cancelHandoverDialog == null) retryMsg else null,
                                handoverActionSuccessMessage = null,
                                lastFailedHandoverAction = HandoverRetryableAction.Cancel(
                                    orderId = targetOrderId,
                                    request = request
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (handoverMutationVersion.get() == mutationVersion) {
                    uiState.update { it.copy(cancellingHandoverId = null) }
                }
                throw e
            } catch (_: Exception) {
                if (handoverMutationVersion.get() == mutationVersion) {
                    val retryMsg = "Gagal membatalkan serah terima. Anda dapat mencoba ulang dengan aman."
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            cancellingHandoverId = null,
                            cancelHandoverDialog = current.cancelHandoverDialog?.copy(validationError = retryMsg),
                            handoverActionError = if (current.cancelHandoverDialog == null) retryMsg else null,
                            lastFailedHandoverAction = HandoverRetryableAction.Cancel(
                                orderId = targetOrderId,
                                request = request
                            )
                        )
                    }
                }
            } finally {
                if (handoverMutationVersion.get() == mutationVersion) {
                    handoverMutationInFlight = false
                }
            }
        }
    }

    private suspend fun refreshAllAfterHandoverMutation(
        handoverRepo: OrderHandoverRepository,
        targetOrderId: String,
        mutationVersion: Long,
        successMessage: String,
        closeExecuteDialog: Boolean,
        closeCancelDialog: Boolean
    ) {
        val handoverReload = try {
            handoverRepo.getOrderHandoverSummary(targetOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OrderHandoverListResult.DatabaseError("Gagal memuat ulang data serah terima.")
        }
        if (handoverMutationVersion.get() != mutationVersion) return

        val prodReload = productionStageRepository?.let { prodRepo ->
            try {
                prodRepo.getOrderProductionDetail(targetOrderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (handoverMutationVersion.get() != mutationVersion) return

        val qcReload = qualityControlRepository?.let { qcRepo ->
            try {
                qcRepo.listQualityChecksForOrder(targetOrderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (handoverMutationVersion.get() != mutationVersion) return

        val detailReload = orderReadRepository?.let { readRepo ->
            try {
                readRepo.getOrderDetail(targetOrderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val ordersListReload = orderReadRepository?.let { readRepo ->
            runCatching { readRepo.listOrders(limit = 50, offset = 0) }.getOrNull()
        }
        if (handoverMutationVersion.get() != mutationVersion) return

        val preState = uiState.value
        val businessId = preState.activeBusinessId.ifBlank {
            preState.selectedOrderDetail?.businessId.orEmpty()
        }
        val partialEnabled = resolvePartialPolicyEnabled(businessId)
        val perms = resolveHandoverPermissions(
            businessId = businessId,
            actorId = preState.activeActorId,
            actorRole = preState.activeActorRole
        )
        if (handoverMutationVersion.get() != mutationVersion) return

        uiState.update { current ->
            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                return@update current
            }
            val activeBiz = current.activeBusinessId

            var nextSelectedDetail = current.selectedOrderDetail
            if (detailReload is OrderDetailResult.Success &&
                detailReload.detail.id == targetOrderId &&
                (activeBiz.isEmpty() || detailReload.detail.businessId == activeBiz)
            ) {
                nextSelectedDetail = detailReload.detail
            }

            var nextOrderStatus = current.productionOrderStatus ?: nextSelectedDetail?.orderStatus
            var nextStages = current.productionStages
            var nextEvents = current.productionEventsByStageId
            if (prodReload is OrderProductionDetailResult.Success &&
                prodReload.orderId == targetOrderId &&
                (activeBiz.isEmpty() || prodReload.stages.all { it.businessId == activeBiz })
            ) {
                nextOrderStatus = prodReload.orderStatus
                nextStages = prodReload.stages.sortedWith(
                    compareBy<OrderItemProductionStageModel> { it.sequenceNumber }
                        .thenBy { it.orderItemId }
                        .thenBy { it.id }
                )
                val validIds = nextStages.mapTo(HashSet()) { it.id }
                nextEvents = prodReload.eventsByStageId.filterKeys { it in validIds }
                nextSelectedDetail = nextSelectedDetail?.copy(orderStatus = prodReload.orderStatus)
            } else if (nextSelectedDetail != null && nextOrderStatus != null) {
                nextSelectedDetail = nextSelectedDetail.copy(orderStatus = nextOrderStatus)
            }

            val nextOrdersList = when (ordersListReload) {
                is OrderListResult.Success -> ordersListReload.orders
                else -> if (nextOrderStatus != null) {
                    current.ordersList.map { summary ->
                        if (summary.id == targetOrderId) summary.copy(orderStatus = nextOrderStatus) else summary
                    }
                } else {
                    current.ordersList
                }
            }

            val nextQualityChecks = if (qcReload is QualityCheckListResult.Success &&
                (activeBiz.isEmpty() || qcReload.checks.all { it.businessId == activeBiz })
            ) {
                qcReload.checks.filter { it.orderId == targetOrderId }
            } else {
                current.qualityChecks
            }

            val nextHandovers: List<OrderHandoverModel>
            val nextRemaining: List<OrderItemHandoverRemaining>
            val nextLoadError: String?
            val nextLoadedForOrderId: String?
            when (handoverReload) {
                is OrderHandoverListResult.Success -> {
                    val tenantMatches = activeBiz.isEmpty() || handoverReload.handovers.all { it.businessId == activeBiz }
                    if (tenantMatches) {
                        nextHandovers = sanitizeHandovers(handoverReload.handovers, targetOrderId, activeBiz)
                        nextRemaining = handoverReload.itemRemaining
                        nextLoadError = null
                        nextLoadedForOrderId = targetOrderId
                    } else {
                        nextHandovers = current.handovers
                        nextRemaining = current.itemRemaining
                        nextLoadError = null
                        nextLoadedForOrderId = current.handoverDataLoadedForOrderId
                    }
                }
                OrderHandoverListResult.OrderNotFound -> {
                    nextHandovers = emptyList()
                    nextRemaining = emptyList()
                    nextLoadError = "Pesanan tidak ditemukan."
                    nextLoadedForOrderId = null
                }
                is OrderHandoverListResult.AuthorizationFailure -> {
                    nextHandovers = emptyList()
                    nextRemaining = emptyList()
                    nextLoadError = "Akses melihat data serah terima tidak tersedia untuk akun Anda."
                    nextLoadedForOrderId = null
                }
                is OrderHandoverListResult.DatabaseError -> {
                    nextHandovers = current.handovers
                    nextRemaining = current.itemRemaining
                    nextLoadError = "Data tersimpan, tetapi gagal memuat ulang riwayat serah terima."
                    nextLoadedForOrderId = current.handoverDataLoadedForOrderId
                }
            }

            current.copy(
                selectedOrderDetail = nextSelectedDetail,
                ordersList = nextOrdersList,
                productionOrderStatus = nextOrderStatus,
                productionStages = nextStages,
                productionEventsByStageId = nextEvents,
                qualityChecks = nextQualityChecks,
                handovers = nextHandovers,
                itemRemaining = nextRemaining,
                isPartialHandoverEnabled = partialEnabled,
                isHandoverLoading = false,
                handoverLoadError = nextLoadError,
                handoverDataLoadedForOrderId = nextLoadedForOrderId,
                canExecuteHandover = perms.canExecuteHandover,
                canCancelHandover = perms.canCancelHandover,
                canOverrideHandoverPayment = perms.canOverridePayment,
                executeHandoverDialog = if (closeExecuteDialog) null else current.executeHandoverDialog,
                isExecutingHandover = false,
                cancelHandoverDialog = if (closeCancelDialog) null else current.cancelHandoverDialog,
                cancellingHandoverId = null,
                handoverActionError = null,
                handoverActionSuccessMessage = successMessage,
                lastFailedHandoverAction = null
            )
        }
    }

    private suspend fun syncAfterPartialHandoverDisabled(
        handoverRepo: OrderHandoverRepository,
        targetOrderId: String,
        mutationVersion: Long,
        message: String
    ) {
        val handoverReload = runCatching { handoverRepo.getOrderHandoverSummary(targetOrderId) }.getOrNull()
        if (handoverMutationVersion.get() != mutationVersion) return
        uiState.update { current ->
            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                return@update current
            }
            val activeBiz = current.activeBusinessId
            val nextRemaining = (handoverReload as? OrderHandoverListResult.Success)?.itemRemaining
                ?: current.itemRemaining
            val nextHandovers = (handoverReload as? OrderHandoverListResult.Success)?.let {
                sanitizeHandovers(it.handovers, targetOrderId, activeBiz)
            } ?: current.handovers

            val updatedDialog = current.executeHandoverDialog?.let { dlg ->
                val remainingMap = nextRemaining.associateBy { it.orderItemId }
                dlg.copy(
                    isPartialHandoverEnabled = false,
                    items = dlg.items.map { item ->
                        val freshRemaining = remainingMap[item.orderItemId]?.remainingQuantity ?: item.remainingQuantity
                        item.copy(
                            remainingQuantity = freshRemaining,
                            isSelected = freshRemaining > 0,
                            quantityInput = freshRemaining.toString()
                        )
                    },
                    isConfirmationStep = false,
                    validationError = message,
                    isIdempotencyConflict = false
                )
            }

            current.copy(
                handovers = nextHandovers,
                itemRemaining = nextRemaining,
                isPartialHandoverEnabled = false,
                isExecutingHandover = false,
                executeHandoverDialog = updatedDialog,
                handoverActionError = if (updatedDialog == null) message else null,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null
            )
        }
    }

    private suspend fun syncAfterConflictOrGateRejection(
        handoverRepo: OrderHandoverRepository,
        targetOrderId: String,
        mutationVersion: Long,
        errorMessage: String,
        blockers: List<com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlocker>?,
        closeDialogs: Boolean
    ) {
        val handoverReload = runCatching { handoverRepo.getOrderHandoverSummary(targetOrderId) }.getOrNull()
        val prodReload = productionStageRepository?.let { prodRepo ->
            runCatching { prodRepo.getOrderProductionDetail(targetOrderId) }.getOrNull()
        }
        val qcReload = qualityControlRepository?.let { qcRepo ->
            runCatching { qcRepo.listQualityChecksForOrder(targetOrderId) }.getOrNull()
        }
        val detailReload = orderReadRepository?.let { readRepo ->
            runCatching { readRepo.getOrderDetail(targetOrderId) }.getOrNull()
        }
        if (handoverMutationVersion.get() != mutationVersion) return

        val preState = uiState.value
        val businessId = preState.activeBusinessId.ifBlank {
            preState.selectedOrderDetail?.businessId.orEmpty()
        }
        val partialEnabled = resolvePartialPolicyEnabled(businessId)
        if (handoverMutationVersion.get() != mutationVersion) return

        uiState.update { current ->
            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                return@update current
            }
            val activeBiz = current.activeBusinessId
            val nextDetail = if (detailReload is OrderDetailResult.Success &&
                detailReload.detail.id == targetOrderId &&
                (activeBiz.isEmpty() || detailReload.detail.businessId == activeBiz)
            ) {
                detailReload.detail
            } else {
                current.selectedOrderDetail
            }
            val nextOrderStatus = (prodReload as? OrderProductionDetailResult.Success)
                ?.takeIf { it.orderId == targetOrderId }
                ?.orderStatus
                ?: nextDetail?.orderStatus
                ?: current.productionOrderStatus
            val nextStages = (prodReload as? OrderProductionDetailResult.Success)
                ?.takeIf { it.orderId == targetOrderId && (activeBiz.isEmpty() || it.stages.all { s -> s.businessId == activeBiz }) }
                ?.stages
                ?.sortedWith(compareBy<OrderItemProductionStageModel> { it.sequenceNumber }.thenBy { it.orderItemId }.thenBy { it.id })
                ?: current.productionStages
            val nextChecks = if (qcReload is QualityCheckListResult.Success &&
                (activeBiz.isEmpty() || qcReload.checks.all { it.businessId == activeBiz })
            ) {
                qcReload.checks.filter { it.orderId == targetOrderId }
            } else {
                current.qualityChecks
            }
            val nextHandovers = if (handoverReload is OrderHandoverListResult.Success &&
                (activeBiz.isEmpty() || handoverReload.handovers.all { it.businessId == activeBiz })
            ) {
                sanitizeHandovers(handoverReload.handovers, targetOrderId, activeBiz)
            } else {
                current.handovers
            }
            val nextRemaining = (handoverReload as? OrderHandoverListResult.Success)?.itemRemaining
                ?: current.itemRemaining

            current.copy(
                selectedOrderDetail = nextDetail?.let { d ->
                    if (nextOrderStatus != null) d.copy(orderStatus = nextOrderStatus) else d
                },
                productionOrderStatus = nextOrderStatus,
                productionStages = nextStages,
                qualityChecks = nextChecks,
                handovers = nextHandovers,
                itemRemaining = nextRemaining,
                isPartialHandoverEnabled = partialEnabled,
                packingGateBlockers = blockers ?: current.packingGateBlockers,
                packingGateErrorMessage = if (blockers != null && blockers.isNotEmpty()) errorMessage else current.packingGateErrorMessage,
                executeHandoverDialog = if (closeDialogs) null else current.executeHandoverDialog,
                isExecutingHandover = false,
                cancelHandoverDialog = if (closeDialogs) null else current.cancelHandoverDialog,
                cancellingHandoverId = null,
                handoverActionError = errorMessage,
                handoverActionSuccessMessage = null,
                lastFailedHandoverAction = null
            )
        }
    }

    private fun validateExecuteHandoverDraft(
        current: OrderCreationUiState,
        dialog: ExecuteHandoverDialogState
    ): String? {
        val selectedItems = dialog.items.filter { it.isSelected }
        if (selectedItems.isEmpty()) {
            return "Pilih minimal satu item yang akan diserahkan."
        }
        for (item in selectedItems) {
            val parsed = item.quantityInput.trim().toIntOrNull()
            if (parsed == null || parsed <= 0) {
                return "Jumlah serah terima untuk '${item.serviceNameSnapshot}' harus berupa bilangan bulat lebih dari 0."
            }
            if (parsed > item.remainingQuantity) {
                return "Jumlah serah terima '${item.serviceNameSnapshot}' ($parsed) melebihi sisa (${item.remainingQuantity})."
            }
        }
        if (!dialog.isPartialHandoverEnabled) {
            val incomplete = dialog.items.any { item ->
                if (!item.isSelected) {
                    item.remainingQuantity > 0
                } else {
                    val qty = item.quantityInput.trim().toIntOrNull() ?: 0
                    qty != item.remainingQuantity
                }
            }
            if (incomplete) {
                return "Serah terima sebagian dinonaktifkan. Seluruh sisa item wajib diserahkan sekaligus."
            }
        }
        if (dialog.paymentOverrideUsed) {
            val isOwnerEligible = current.activeActorRole == UserRole.OWNER &&
                (userPermissionRepository == null || (current.canExecuteHandover && current.canOverrideHandoverPayment))
            if (!isOwnerEligible) {
                return "Override pembayaran serah terima hanya dapat dilakukan oleh Owner aktif dengan izin lengkap."
            }
            if (dialog.overrideReasonInput.trim().isEmpty()) {
                return "Alasan override pembayaran oleh Owner wajib diisi."
            }
        }
        return null
    }

    private fun resolveEffectiveRemainingItems(
        loadedRemaining: List<OrderItemHandoverRemaining>,
        detail: OrderDetail
    ): List<OrderItemHandoverRemaining> {
        if (loadedRemaining.isNotEmpty()) return loadedRemaining
        return detail.items.map { item ->
            val totalOrdered = if (item.unitCodeSnapshot == ServiceUnitCode.KG) {
                item.actualWeightGrams ?: 0
            } else {
                item.quantity
            }
            OrderItemHandoverRemaining(
                orderItemId = item.id,
                serviceNameSnapshot = item.serviceNameSnapshot,
                unitCodeSnapshot = item.unitCodeSnapshot,
                totalOrderedQuantity = totalOrdered,
                totalHandedOverQuantity = 0,
                remainingQuantity = totalOrdered
            )
        }
    }

    private inline fun updateExecuteDialogPayload(
        transform: (ExecuteHandoverDialogState) -> ExecuteHandoverDialogState
    ) {
        uiState.update { current ->
            val dialog = current.executeHandoverDialog ?: return@update current
            val updated = transform(dialog)
            val nextKey = if (dialog.hasSubmittedWithCurrentKey && updated != dialog) {
                uuidProvider()
            } else {
                updated.idempotencyKey
            }
            current.copy(
                executeHandoverDialog = updated.copy(
                    idempotencyKey = nextKey,
                    hasSubmittedWithCurrentKey = if (nextKey != dialog.idempotencyKey) false else dialog.hasSubmittedWithCurrentKey,
                    isConfirmationStep = false,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    private suspend fun resolvePartialPolicyEnabled(businessId: String): Boolean {
        val store = handoverPolicyStore ?: return false
        if (businessId.isBlank()) return false
        return try {
            store.isPartialHandoverEnabled(businessId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun resolveHandoverPermissions(
        businessId: String,
        actorId: String,
        actorRole: UserRole?
    ): HandoverPermissions {
        val permRepo = userPermissionRepository ?: return HandoverPermissions(
            canExecuteHandover = false,
            canCancelHandover = false,
            canOverridePayment = false
        )
        if (businessId.isBlank() || actorId.isBlank()) {
            return HandoverPermissions(
                canExecuteHandover = false,
                canCancelHandover = false,
                canOverridePayment = false
            )
        }

        suspend fun isAllowed(code: PermissionCode): Boolean = try {
            permRepo.checkPermission(
                businessId = businessId,
                userId = actorId,
                permissionCode = code
            ) is PermissionCheckResult.Allowed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

        val canExecute = isAllowed(PermissionCode.HANDOVER_EXECUTE)
        val canCancel = isAllowed(PermissionCode.HANDOVER_CANCEL)
        val canOverride = actorRole == UserRole.OWNER &&
            canExecute &&
            isAllowed(PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE)

        return HandoverPermissions(
            canExecuteHandover = canExecute,
            canCancelHandover = canCancel,
            canOverridePayment = canOverride
        )
    }

    private fun sanitizeHandovers(
        handovers: List<OrderHandoverModel>,
        orderId: String,
        activeBusinessId: String
    ): List<OrderHandoverModel> {
        return handovers
            .filter { handover ->
                handover.orderId == orderId &&
                    (activeBusinessId.isEmpty() || handover.businessId == activeBusinessId)
            }
            .sortedWith(
                compareByDescending<OrderHandoverModel> { it.handoverNumber }
                    .thenByDescending { it.handedOverAt }
                    .thenBy { it.id }
            )
    }

    private fun sanitizeHandoverMessage(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase(Locale.ROOT)
        val hasInternalDetail = lower.contains("sqlite") ||
            lower.contains("exception") ||
            lower.contains("stack") ||
            lower.contains("permission_") ||
            lower.contains("handover_") ||
            lower.contains("production_") ||
            lower.contains("owner_only") ||
            lower.contains("error (code")
        return if (hasInternalDetail) fallback else trimmed
    }
}

package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.AcceptQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingInput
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
import com.nizamkhadijah.laundrymanagement.domain.production.ResolveQcFindingRequest
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class OrderQcCoordinator(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<OrderCreationUiState>,
    private val qualityControlRepository: QualityControlRepository?,
    private val productionStageRepository: ProductionStageRepository?,
    private val orderReadRepository: OrderReadRepository?,
    private val userPermissionRepository: UserPermissionRepository?,
    private val uuidProvider: () -> String,
    private val onOrderStateMutated: (String) -> Unit = {}
) {
    private val qcLoadVersion = AtomicLong(0L)
    private val qcMutationVersion = AtomicLong(0L)

    private var qcLoadJob: Job? = null
    private var qcMutationJob: Job? = null

    @Volatile
    private var qcMutationInFlight: Boolean = false

    private data class QcPermissions(
        val canRecordQc: Boolean,
        val canResolveFinding: Boolean,
        val canAcceptFinding: Boolean,
        val canConfirmPacking: Boolean
    )

    fun cancelMutationsForOrderSwitch() {
        qcMutationVersion.incrementAndGet()
        qcMutationJob?.cancel()
        qcMutationInFlight = false
    }

    fun cancelAndResetAll() {
        qcLoadVersion.incrementAndGet()
        qcMutationVersion.incrementAndGet()
        qcLoadJob?.cancel()
        qcMutationJob?.cancel()
        qcMutationInFlight = false
    }

    fun loadQualityChecksForOrder(orderId: String) {
        val targetOrderId = orderId
        val version = qcLoadVersion.incrementAndGet()
        qcLoadJob?.cancel()

        val repo = qualityControlRepository
        if (repo == null) {
            uiState.update {
                it.copy(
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
                    lastFailedQcAction = null
                )
            }
            return
        }

        uiState.update {
            it.copy(
                isQcAvailable = true,
                qualityChecks = emptyList(),
                isQcLoading = true,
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
                lastFailedQcAction = null
            )
        }

        qcLoadJob = scope.launch {
            try {
                val result = repo.listQualityChecksForOrder(targetOrderId)
                if (qcLoadVersion.get() != version) return@launch
                when (result) {
                    is QualityCheckListResult.Success -> {
                        val preState = uiState.value
                        val perms = resolveQcPermissions(
                            businessId = preState.activeBusinessId,
                            actorId = preState.activeActorId,
                            actorRole = preState.activeActorRole
                        )
                        if (qcLoadVersion.get() != version) return@launch
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val activeBiz = current.activeBusinessId
                            if (activeBiz.isNotEmpty() && result.checks.any { it.businessId != activeBiz }) {
                                return@update current.copy(
                                    qualityChecks = emptyList(),
                                    isQcLoading = false,
                                    qcLoadError = null,
                                    isQcPermissionDenied = false,
                                    qcDataLoadedForOrderId = null,
                                    canRecordQc = false,
                                    canResolveQcFinding = false,
                                    canAcceptQcFinding = false,
                                    canConfirmPacking = false
                                )
                            }
                            val sanitizedChecks = sanitizeQualityChecks(
                                checks = result.checks,
                                orderId = targetOrderId,
                                activeBusinessId = activeBiz
                            )
                            current.copy(
                                qualityChecks = sanitizedChecks,
                                isQcLoading = false,
                                qcLoadError = null,
                                isQcPermissionDenied = false,
                                qcDataLoadedForOrderId = targetOrderId,
                                canRecordQc = perms.canRecordQc,
                                canResolveQcFinding = perms.canResolveFinding,
                                canAcceptQcFinding = perms.canAcceptFinding,
                                canConfirmPacking = perms.canConfirmPacking
                            )
                        }
                    }
                    is QualityCheckListResult.AuthorizationFailure -> {
                        val isPermissionDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMessage = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses Quality Control tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                qualityChecks = emptyList(),
                                isQcLoading = false,
                                qcLoadError = safeMessage,
                                isQcPermissionDenied = isPermissionDenied,
                                qcDataLoadedForOrderId = null,
                                canRecordQc = false,
                                canResolveQcFinding = false,
                                canAcceptQcFinding = false,
                                canConfirmPacking = false
                            )
                        }
                    }
                    is QualityCheckListResult.DatabaseError -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                qualityChecks = emptyList(),
                                isQcLoading = false,
                                qcLoadError = "Gagal memuat data Quality Control. Silakan coba lagi.",
                                isQcPermissionDenied = false,
                                qcDataLoadedForOrderId = null,
                                canRecordQc = false,
                                canResolveQcFinding = false,
                                canAcceptQcFinding = false,
                                canConfirmPacking = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (qcLoadVersion.get() == version) {
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            qualityChecks = emptyList(),
                            isQcLoading = false,
                            qcLoadError = "Gagal memuat data Quality Control. Silakan coba lagi.",
                            isQcPermissionDenied = false,
                            qcDataLoadedForOrderId = null
                        )
                    }
                }
            }
        }
    }

    fun openRecordQcDialog(orderItemId: String) {
        if (qcMutationInFlight) return
        val current = uiState.value
        if (!current.isOrderDetailVisible || current.isQcSubmitting || current.isConfirmingPacking) return
        val targetOrderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        val detail = current.selectedOrderDetail?.takeIf { it.id == targetOrderId } ?: return
        if (qualityControlRepository == null) return

        if (userPermissionRepository != null && !current.canRecordQc) {
            uiState.update {
                it.copy(
                    qcActionError = "Akses untuk mencatat Quality Control tidak tersedia untuk akun Anda.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        val effectiveStatus = current.productionOrderStatus ?: detail.orderStatus
        if (effectiveStatus == OrderStatus.CANCELLED || effectiveStatus == OrderStatus.HANDED_OVER) {
            uiState.update {
                it.copy(
                    qcActionError = "QC tidak dapat dicatat karena status pesanan sudah selesai atau dibatalkan.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        val itemIndex = detail.items.indexOfFirst { it.id == orderItemId }
        val item = detail.items.getOrNull(itemIndex)
        if (item == null) {
            uiState.update {
                it.copy(
                    qcActionError = "Item pesanan tidak ditemukan.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        uiState.update {
            it.copy(
                qcRecordDialog = QcRecordDialogState(
                    orderId = targetOrderId,
                    orderItemId = item.id,
                    itemIndex = itemIndex + 1,
                    itemTitle = item.serviceNameSnapshot,
                    itemSubtitle = buildItemSubtitle(item),
                    idempotencyKey = uuidProvider(),
                    checkStatus = QualityCheckStatus.PASS,
                    notesInput = "",
                    draftFindings = emptyList(),
                    validationError = null,
                    isIdempotencyConflict = false
                ),
                qcActionError = null,
                qcActionSuccessMessage = null,
                lastFailedQcAction = null
            )
        }
    }

    fun dismissRecordQcDialog() {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { it.copy(qcRecordDialog = null) }
    }

    fun selectRecordQcStatus(status: QualityCheckStatus) {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { current ->
            val dialog = current.qcRecordDialog ?: return@update current
            current.copy(
                qcRecordDialog = dialog.copy(
                    checkStatus = status,
                    validationError = if (status == QualityCheckStatus.PASS && dialog.draftFindings.isNotEmpty()) {
                        "Hasil QC Lulus (PASS) tidak boleh memiliki temuan ketidaksesuaian. Hapus temuan atau pilih Tidak Lulus."
                    } else {
                        null
                    },
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun updateRecordQcNotes(notes: String) {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { current ->
            val dialog = current.qcRecordDialog ?: return@update current
            current.copy(
                qcRecordDialog = dialog.copy(
                    notesInput = notes,
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun addDraftQcFinding() {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { current ->
            val dialog = current.qcRecordDialog ?: return@update current
            val nextNumber = dialog.draftFindings.size + 1
            val defaultCode = "TMN-${nextNumber.toString().padStart(2, '0')}"
            val nextFindings = dialog.draftFindings + QcDraftFindingUiState(
                draftId = uuidProvider(),
                findingCode = defaultCode,
                findingType = QcFindingType.STAIN,
                severity = QcFindingSeverity.MEDIUM,
                description = ""
            )
            current.copy(
                qcRecordDialog = dialog.copy(
                    draftFindings = nextFindings,
                    validationError = if (dialog.checkStatus == QualityCheckStatus.PASS) {
                        "Hasil QC Lulus (PASS) tidak boleh memiliki temuan ketidaksesuaian."
                    } else {
                        null
                    },
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun removeDraftQcFinding(draftId: String) {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { current ->
            val dialog = current.qcRecordDialog ?: return@update current
            current.copy(
                qcRecordDialog = dialog.copy(
                    draftFindings = dialog.draftFindings.filterNot { it.draftId == draftId },
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun updateDraftQcFindingCode(draftId: String, code: String) {
        updateDraftFinding(draftId) { it.copy(findingCode = code) }
    }

    fun updateDraftQcFindingType(draftId: String, type: QcFindingType) {
        updateDraftFinding(draftId) { it.copy(findingType = type) }
    }

    fun updateDraftQcFindingSeverity(draftId: String, severity: QcFindingSeverity) {
        updateDraftFinding(draftId) { it.copy(severity = severity) }
    }

    fun updateDraftQcFindingDescription(draftId: String, description: String) {
        updateDraftFinding(draftId) { it.copy(description = description) }
    }

    fun regenerateQcIdempotencyKey() {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { current ->
            val dialog = current.qcRecordDialog ?: return@update current
            current.copy(
                qcRecordDialog = dialog.copy(
                    idempotencyKey = uuidProvider(),
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    fun submitRecordQc() {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        val current = uiState.value
        val dialog = current.qcRecordDialog ?: return
        val repo = qualityControlRepository ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != dialog.orderId) return

        if (userPermissionRepository != null && !current.canRecordQc) {
            uiState.update {
                it.copy(
                    qcRecordDialog = null,
                    qcActionError = "Akses untuk mencatat Quality Control tidak tersedia untuk akun Anda.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        val request = RecordQualityCheckRequest(
            orderId = dialog.orderId,
            orderItemId = dialog.orderItemId,
            idempotencyKey = dialog.idempotencyKey,
            checkStatus = dialog.checkStatus,
            notes = dialog.notesInput.trim().takeIf { it.isNotEmpty() },
            findings = dialog.draftFindings.map { draft ->
                QcFindingInput(
                    findingCode = draft.findingCode.trim(),
                    findingType = draft.findingType,
                    description = draft.description.trim(),
                    severity = draft.severity
                )
            }
        )
        executeRecordQc(repo = repo, request = request)
    }

    fun openResolveFindingDialog(orderItemId: String, finding: QualityCheckFindingModel) {
        openFindingActionDialog(orderItemId, finding, QcFindingActionType.RESOLVE)
    }

    fun openAcceptFindingDialog(orderItemId: String, finding: QualityCheckFindingModel) {
        openFindingActionDialog(orderItemId, finding, QcFindingActionType.ACCEPT)
    }

    fun dismissFindingActionDialog() {
        if (qcMutationInFlight || uiState.value.mutatingFindingId != null) return
        uiState.update { it.copy(qcFindingActionDialog = null) }
    }

    fun updateFindingActionNotes(notes: String) {
        if (qcMutationInFlight || uiState.value.mutatingFindingId != null) return
        uiState.update { current ->
            val dialog = current.qcFindingActionDialog ?: return@update current
            current.copy(
                qcFindingActionDialog = dialog.copy(
                    notesInput = notes,
                    validationError = null
                )
            )
        }
    }

    fun submitFindingAction() {
        if (qcMutationInFlight || uiState.value.mutatingFindingId != null) return
        val current = uiState.value
        val dialog = current.qcFindingActionDialog ?: return
        val repo = qualityControlRepository ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != dialog.orderId) return

        val notes = dialog.notesInput.trim()
        when (dialog.actionType) {
            QcFindingActionType.RESOLVE -> {
                if (userPermissionRepository != null && !current.canResolveQcFinding) {
                    uiState.update {
                        it.copy(
                            qcFindingActionDialog = null,
                            qcActionError = "Akses untuk menyelesaikan temuan QC tidak tersedia untuk akun Anda."
                        )
                    }
                    return
                }
                executeResolveFinding(
                    repo = repo,
                    targetOrderId = dialog.orderId,
                    request = ResolveQcFindingRequest(
                        findingId = dialog.findingId,
                        resolutionNotes = notes
                    )
                )
            }
            QcFindingActionType.ACCEPT -> {
                val isOwner = current.activeActorRole == UserRole.OWNER
                if (!isOwner || (userPermissionRepository != null && !current.canAcceptQcFinding)) {
                    uiState.update {
                        it.copy(
                            qcFindingActionDialog = null,
                            qcActionError = "Penerimaan risiko temuan QC hanya dapat dilakukan oleh Owner."
                        )
                    }
                    return
                }
                executeAcceptFinding(
                    repo = repo,
                    targetOrderId = dialog.orderId,
                    request = AcceptQcFindingRequest(
                        findingId = dialog.findingId,
                        acceptanceNotes = notes
                    )
                )
            }
        }
    }

    fun confirmPackingReady() {
        if (qcMutationInFlight || uiState.value.isConfirmingPacking) return
        val current = uiState.value
        if (!current.isOrderDetailVisible || current.isQcLoading) return
        val targetOrderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        val repo = qualityControlRepository ?: return

        if (userPermissionRepository != null && !current.canConfirmPacking) {
            uiState.update {
                it.copy(
                    qcActionError = "Akses untuk mengonfirmasi kesiapan packing tidak tersedia untuk akun Anda.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        val effectiveStatus = current.productionOrderStatus ?: current.selectedOrderDetail?.orderStatus
        if (effectiveStatus == OrderStatus.CANCELLED || effectiveStatus == OrderStatus.HANDED_OVER) {
            uiState.update {
                it.copy(
                    qcActionError = "Pesanan yang sudah dibatalkan atau diserahkan tidak dapat dikonfirmasi siap packing.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        executeConfirmPacking(repo = repo, targetOrderId = targetOrderId)
    }

    fun retryFailedQcAction() {
        if (qcMutationInFlight) return
        val current = uiState.value
        val failedAction = current.lastFailedQcAction ?: return
        val repo = qualityControlRepository ?: return
        if (!current.isOrderDetailVisible || current.selectedOrderId != failedAction.orderId) return

        when (failedAction) {
            is QcRetryableAction.RecordQc -> executeRecordQc(repo = repo, request = failedAction.request)
            is QcRetryableAction.ResolveFinding -> executeResolveFinding(
                repo = repo,
                targetOrderId = failedAction.orderId,
                request = failedAction.request
            )
            is QcRetryableAction.AcceptFinding -> executeAcceptFinding(
                repo = repo,
                targetOrderId = failedAction.orderId,
                request = failedAction.request
            )
            is QcRetryableAction.ConfirmPacking -> executeConfirmPacking(
                repo = repo,
                targetOrderId = failedAction.orderId
            )
        }
    }

    fun dismissQcFeedback() {
        uiState.update {
            it.copy(
                qcActionError = null,
                qcActionSuccessMessage = null,
                packingGateErrorMessage = null,
                packingGateBlockers = emptyList(),
                lastFailedQcAction = null
            )
        }
    }

    private fun openFindingActionDialog(
        orderItemId: String,
        finding: QualityCheckFindingModel,
        actionType: QcFindingActionType
    ) {
        if (qcMutationInFlight || uiState.value.mutatingFindingId != null) return
        val current = uiState.value
        if (!current.isOrderDetailVisible || current.isQcSubmitting || current.isConfirmingPacking) return
        val targetOrderId = current.selectedOrderId?.takeIf { it.isNotBlank() } ?: return
        if (qualityControlRepository == null) return

        if (finding.resolutionStatus != QcFindingResolutionStatus.OPEN) {
            uiState.update {
                it.copy(
                    qcActionError = "Temuan QC sudah tidak berstatus terbuka dan tidak dapat diubah.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        if (actionType == QcFindingActionType.RESOLVE &&
            userPermissionRepository != null &&
            !current.canResolveQcFinding
        ) {
            uiState.update {
                it.copy(
                    qcActionError = "Akses untuk menyelesaikan temuan QC tidak tersedia untuk akun Anda.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        if (actionType == QcFindingActionType.ACCEPT &&
            (current.activeActorRole != UserRole.OWNER ||
                (userPermissionRepository != null && !current.canAcceptQcFinding))
        ) {
            uiState.update {
                it.copy(
                    qcActionError = "Penerimaan risiko temuan QC hanya dapat dilakukan oleh Owner.",
                    qcActionSuccessMessage = null
                )
            }
            return
        }

        uiState.update {
            it.copy(
                qcFindingActionDialog = QcFindingActionDialogState(
                    orderId = targetOrderId,
                    orderItemId = orderItemId,
                    findingId = finding.id,
                    findingCode = finding.findingCode,
                    findingDescription = finding.description,
                    actionType = actionType,
                    notesInput = "",
                    validationError = null
                ),
                qcActionError = null,
                qcActionSuccessMessage = null,
                lastFailedQcAction = null
            )
        }
    }

    private fun executeRecordQc(
        repo: QualityControlRepository,
        request: RecordQualityCheckRequest
    ) {
        val targetOrderId = request.orderId
        val mutationVersion = qcMutationVersion.incrementAndGet()
        qcMutationJob?.cancel()
        qcMutationInFlight = true
        uiState.update {
            it.copy(
                isQcSubmitting = true,
                qcActionError = null,
                qcActionSuccessMessage = null,
                packingGateBlockers = emptyList(),
                packingGateErrorMessage = null,
                lastFailedQcAction = null,
                qcRecordDialog = it.qcRecordDialog?.copy(
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }

        qcMutationJob = scope.launch {
            try {
                val result = repo.recordQualityCheck(request)
                if (qcMutationVersion.get() != mutationVersion) return@launch
                val currentAfter = uiState.value
                if (!currentAfter.isOrderDetailVisible || currentAfter.selectedOrderId != targetOrderId) {
                    return@launch
                }

                when (result) {
                    is QualityCheckRecordResult.Recorded -> {
                        refreshOrderAndQcAfterMutation(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Hasil QC untuk item berhasil disimpan.",
                            closeRecordDialog = true,
                            closeFindingDialog = false
                        )
                    }
                    is QualityCheckRecordResult.IdempotentReplay -> {
                        refreshOrderAndQcAfterMutation(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Hasil QC sudah tercatat sebelumnya.",
                            closeRecordDialog = true,
                            closeFindingDialog = false
                        )
                    }
                    is QualityCheckRecordResult.IdempotencyConflict -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val msg = sanitizeQcMessage(
                                raw = result.message,
                                fallback = "Kunci permintaan QC bentrok dengan data sebelumnya. Gunakan kunci baru."
                            )
                            current.copy(
                                isQcSubmitting = false,
                                qcRecordDialog = current.qcRecordDialog?.copy(
                                    validationError = msg,
                                    isIdempotencyConflict = true
                                ),
                                qcActionError = if (current.qcRecordDialog == null) msg else null
                            )
                        }
                    }
                    is QualityCheckRecordResult.ValidationFailure -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val msg = sanitizeQcMessage(
                                raw = result.message,
                                fallback = "Data pemeriksaan QC belum valid. Periksa kembali isian Anda."
                            )
                            current.copy(
                                isQcSubmitting = false,
                                qcRecordDialog = current.qcRecordDialog?.copy(
                                    validationError = msg,
                                    isIdempotencyConflict = false
                                ),
                                qcActionError = if (current.qcRecordDialog == null) msg else null
                            )
                        }
                    }
                    is QualityCheckRecordResult.StateConflict -> {
                        val conflictMsg = sanitizeQcMessage(
                            raw = result.message,
                            fallback = "Status pesanan sudah berubah sehingga QC tidak dapat dicatat."
                        )
                        syncAfterConflictOrNotFound(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            errorMessage = conflictMsg,
                            closeDialogs = true
                        )
                    }
                    is QualityCheckRecordResult.AuthorizationFailure -> {
                        val isDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMsg = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses untuk mencatat Quality Control tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isQcSubmitting = false,
                                qcRecordDialog = null,
                                canRecordQc = if (isDenied) false else current.canRecordQc,
                                qcActionError = safeMsg,
                                qcActionSuccessMessage = null,
                                lastFailedQcAction = null
                            )
                        }
                    }
                    is QualityCheckRecordResult.DatabaseError -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val retryMsg = "Gagal menyimpan hasil QC. Anda dapat mencoba ulang dengan aman."
                            current.copy(
                                isQcSubmitting = false,
                                qcRecordDialog = current.qcRecordDialog?.copy(
                                    validationError = retryMsg,
                                    isIdempotencyConflict = false
                                ),
                                qcActionError = if (current.qcRecordDialog == null) retryMsg else null,
                                qcActionSuccessMessage = null,
                                lastFailedQcAction = QcRetryableAction.RecordQc(
                                    orderId = targetOrderId,
                                    request = request
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (qcMutationVersion.get() == mutationVersion) {
                    uiState.update { it.copy(isQcSubmitting = false) }
                }
                throw e
            } catch (_: Exception) {
                if (qcMutationVersion.get() == mutationVersion) {
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        val retryMsg = "Gagal menyimpan hasil QC. Anda dapat mencoba ulang dengan aman."
                        current.copy(
                            isQcSubmitting = false,
                            qcRecordDialog = current.qcRecordDialog?.copy(validationError = retryMsg),
                            qcActionError = if (current.qcRecordDialog == null) retryMsg else null,
                            lastFailedQcAction = QcRetryableAction.RecordQc(
                                orderId = targetOrderId,
                                request = request
                            )
                        )
                    }
                }
            } finally {
                if (qcMutationVersion.get() == mutationVersion) {
                    qcMutationInFlight = false
                }
            }
        }
    }

    private fun executeResolveFinding(
        repo: QualityControlRepository,
        targetOrderId: String,
        request: ResolveQcFindingRequest
    ) {
        executeFindingMutation(
            repo = repo,
            targetOrderId = targetOrderId,
            findingId = request.findingId,
            successMessage = "Temuan QC berhasil diselesaikan.",
            retryAction = QcRetryableAction.ResolveFinding(targetOrderId, request),
            isAcceptAction = false
        ) {
            repo.resolveFinding(request)
        }
    }

    private fun executeAcceptFinding(
        repo: QualityControlRepository,
        targetOrderId: String,
        request: AcceptQcFindingRequest
    ) {
        executeFindingMutation(
            repo = repo,
            targetOrderId = targetOrderId,
            findingId = request.findingId,
            successMessage = "Risiko temuan QC berhasil diterima oleh Owner.",
            retryAction = QcRetryableAction.AcceptFinding(targetOrderId, request),
            isAcceptAction = true
        ) {
            repo.acceptFinding(request)
        }
    }

    private fun executeFindingMutation(
        repo: QualityControlRepository,
        targetOrderId: String,
        findingId: String,
        successMessage: String,
        retryAction: QcRetryableAction,
        isAcceptAction: Boolean,
        call: suspend () -> QcFindingMutationResult
    ) {
        val mutationVersion = qcMutationVersion.incrementAndGet()
        qcMutationJob?.cancel()
        qcMutationInFlight = true
        uiState.update {
            it.copy(
                mutatingFindingId = findingId,
                qcActionError = null,
                qcActionSuccessMessage = null,
                lastFailedQcAction = null,
                qcFindingActionDialog = it.qcFindingActionDialog?.copy(validationError = null)
            )
        }

        qcMutationJob = scope.launch {
            try {
                val result = call()
                if (qcMutationVersion.get() != mutationVersion) return@launch
                val currentAfter = uiState.value
                if (!currentAfter.isOrderDetailVisible || currentAfter.selectedOrderId != targetOrderId) {
                    return@launch
                }

                when (result) {
                    is QcFindingMutationResult.Success -> {
                        refreshOrderAndQcAfterMutation(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = successMessage,
                            closeRecordDialog = false,
                            closeFindingDialog = true
                        )
                    }
                    is QcFindingMutationResult.ValidationFailure -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val msg = sanitizeQcMessage(
                                raw = result.message,
                                fallback = "Catatan penanganan temuan QC wajib diisi."
                            )
                            current.copy(
                                mutatingFindingId = null,
                                qcFindingActionDialog = current.qcFindingActionDialog?.copy(
                                    validationError = msg
                                ),
                                qcActionError = if (current.qcFindingActionDialog == null) msg else null
                            )
                        }
                    }
                    QcFindingMutationResult.NotFound -> {
                        syncAfterConflictOrNotFound(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            errorMessage = "Temuan QC tidak ditemukan atau sudah tidak tersedia.",
                            closeDialogs = true
                        )
                    }
                    is QcFindingMutationResult.StateConflict -> {
                        val conflictMsg = sanitizeQcMessage(
                            raw = result.message,
                            fallback = "Status temuan QC sudah berubah dan tidak dapat diubah lagi."
                        )
                        syncAfterConflictOrNotFound(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            errorMessage = conflictMsg,
                            closeDialogs = true
                        )
                    }
                    is QcFindingMutationResult.AuthorizationFailure -> {
                        val isDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMsg = when (result.reason) {
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Aksi penerimaan risiko temuan QC hanya dapat dilakukan oleh Owner aktif."
                            ProductionAuthFailureReason.PERMISSION_DENIED ->
                                if (isAcceptAction) {
                                    "Akses untuk menerima risiko temuan QC tidak tersedia untuk akun Anda."
                                } else {
                                    "Akses untuk menyelesaikan temuan QC tidak tersedia untuk akun Anda."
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
                                mutatingFindingId = null,
                                qcFindingActionDialog = null,
                                canResolveQcFinding = if (!isAcceptAction && isDenied) false else current.canResolveQcFinding,
                                canAcceptQcFinding = if (isAcceptAction && isDenied) false else current.canAcceptQcFinding,
                                qcActionError = safeMsg,
                                qcActionSuccessMessage = null,
                                lastFailedQcAction = null
                            )
                        }
                    }
                    is QcFindingMutationResult.DatabaseError -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            val errMsg = "Gagal menyimpan penanganan temuan QC. Silakan coba lagi."
                            current.copy(
                                mutatingFindingId = null,
                                qcFindingActionDialog = current.qcFindingActionDialog?.copy(
                                    validationError = errMsg
                                ),
                                qcActionError = if (current.qcFindingActionDialog == null) errMsg else null,
                                qcActionSuccessMessage = null,
                                lastFailedQcAction = retryAction
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (qcMutationVersion.get() == mutationVersion) {
                    uiState.update { it.copy(mutatingFindingId = null) }
                }
                throw e
            } catch (_: Exception) {
                if (qcMutationVersion.get() == mutationVersion) {
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        val errMsg = "Gagal menyimpan penanganan temuan QC. Silakan coba lagi."
                        current.copy(
                            mutatingFindingId = null,
                            qcFindingActionDialog = current.qcFindingActionDialog?.copy(validationError = errMsg),
                            qcActionError = if (current.qcFindingActionDialog == null) errMsg else null,
                            lastFailedQcAction = retryAction
                        )
                    }
                }
            } finally {
                if (qcMutationVersion.get() == mutationVersion) {
                    qcMutationInFlight = false
                }
            }
        }
    }

    private fun executeConfirmPacking(
        repo: QualityControlRepository,
        targetOrderId: String
    ) {
        val mutationVersion = qcMutationVersion.incrementAndGet()
        qcMutationJob?.cancel()
        qcMutationInFlight = true
        uiState.update {
            it.copy(
                isConfirmingPacking = true,
                qcActionError = null,
                qcActionSuccessMessage = null,
                packingGateBlockers = emptyList(),
                packingGateErrorMessage = null,
                lastFailedQcAction = null
            )
        }

        qcMutationJob = scope.launch {
            try {
                val result = repo.confirmPackingReady(targetOrderId)
                if (qcMutationVersion.get() != mutationVersion) return@launch
                val currentAfter = uiState.value
                if (!currentAfter.isOrderDetailVisible || currentAfter.selectedOrderId != targetOrderId) {
                    return@launch
                }

                when (result) {
                    is PackingConfirmationResult.Confirmed -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                lastConfirmedPackingResult = result,
                                productionOrderStatus = result.newOrderStatus,
                                selectedOrderDetail = current.selectedOrderDetail
                                    ?.takeIf { it.id == targetOrderId }
                                    ?.copy(
                                        orderStatus = result.newOrderStatus,
                                        actualCompletedAt = current.selectedOrderDetail.actualCompletedAt
                                            ?: result.confirmedAtUtcMillis
                                    ),
                                ordersList = current.ordersList.map { summary ->
                                    if (summary.id == targetOrderId) {
                                        summary.copy(orderStatus = result.newOrderStatus)
                                    } else {
                                        summary
                                    }
                                },
                                packingGateBlockers = emptyList(),
                                packingGateErrorMessage = null
                            )
                        }
                        refreshOrderAndQcAfterMutation(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            successMessage = "Pesanan berhasil dikonfirmasi siap untuk packing.",
                            closeRecordDialog = false,
                            closeFindingDialog = false
                        )
                    }
                    is PackingConfirmationResult.GateRejected -> {
                        val gateMsg = sanitizeQcMessage(
                            raw = result.message,
                            fallback = "Pesanan belum memenuhi seluruh syarat kesiapan packing."
                        )
                        syncAfterPackingGateRejected(
                            qcRepo = repo,
                            targetOrderId = targetOrderId,
                            mutationVersion = mutationVersion,
                            blockers = result.blockers,
                            message = gateMsg
                        )
                    }
                    is PackingConfirmationResult.AuthorizationFailure -> {
                        val isDenied =
                            result.reason == ProductionAuthFailureReason.PERMISSION_DENIED ||
                                result.reason == ProductionAuthFailureReason.OWNER_ONLY_REQUIRED
                        val safeMsg = when (result.reason) {
                            ProductionAuthFailureReason.PERMISSION_DENIED,
                            ProductionAuthFailureReason.OWNER_ONLY_REQUIRED ->
                                "Akses untuk mengonfirmasi kesiapan packing tidak tersedia untuk akun Anda."
                            ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                            ProductionAuthFailureReason.INVALID_SESSION ->
                                "Sesi login tidak aktif. Silakan masuk ulang."
                        }
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isConfirmingPacking = false,
                                canConfirmPacking = if (isDenied) false else current.canConfirmPacking,
                                qcActionError = safeMsg,
                                qcActionSuccessMessage = null,
                                lastFailedQcAction = null
                            )
                        }
                    }
                    is PackingConfirmationResult.DatabaseError -> {
                        uiState.update { current ->
                            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                                return@update current
                            }
                            current.copy(
                                isConfirmingPacking = false,
                                qcActionError = "Gagal mengonfirmasi kesiapan packing. Silakan coba lagi.",
                                qcActionSuccessMessage = null,
                                lastFailedQcAction = QcRetryableAction.ConfirmPacking(targetOrderId)
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (qcMutationVersion.get() == mutationVersion) {
                    uiState.update { it.copy(isConfirmingPacking = false) }
                }
                throw e
            } catch (_: Exception) {
                if (qcMutationVersion.get() == mutationVersion) {
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                            return@update current
                        }
                        current.copy(
                            isConfirmingPacking = false,
                            qcActionError = "Gagal mengonfirmasi kesiapan packing. Silakan coba lagi.",
                            qcActionSuccessMessage = null,
                            lastFailedQcAction = QcRetryableAction.ConfirmPacking(targetOrderId)
                        )
                    }
                }
            } finally {
                if (qcMutationVersion.get() == mutationVersion) {
                    qcMutationInFlight = false
                }
            }
        }
    }

    private suspend fun refreshOrderAndQcAfterMutation(
        qcRepo: QualityControlRepository,
        targetOrderId: String,
        mutationVersion: Long,
        successMessage: String,
        closeRecordDialog: Boolean,
        closeFindingDialog: Boolean
    ) {
        val qcReload = try {
            qcRepo.listQualityChecksForOrder(targetOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            QualityCheckListResult.DatabaseError("Gagal memuat ulang data QC.")
        }
        if (qcMutationVersion.get() != mutationVersion) return

        val prodReload = productionStageRepository?.let { prodRepo ->
            try {
                prodRepo.getOrderProductionDetail(targetOrderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (qcMutationVersion.get() != mutationVersion) return

        val detailReload = orderReadRepository?.let { readRepo ->
            try {
                readRepo.getOrderDetail(targetOrderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (qcMutationVersion.get() != mutationVersion) return

        val preState = uiState.value
        val perms = resolveQcPermissions(
            businessId = preState.activeBusinessId,
            actorId = preState.activeActorId,
            actorRole = preState.activeActorRole
        )
        if (qcMutationVersion.get() != mutationVersion) return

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
                    compareBy<com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel> {
                        it.sequenceNumber
                    }.thenBy { it.orderItemId }.thenBy { it.id }
                )
                val validIds = nextStages.mapTo(HashSet()) { it.id }
                nextEvents = prodReload.eventsByStageId.filterKeys { it in validIds }
                nextSelectedDetail = nextSelectedDetail?.copy(orderStatus = prodReload.orderStatus)
            } else if (nextSelectedDetail != null && nextOrderStatus != null) {
                nextSelectedDetail = nextSelectedDetail.copy(orderStatus = nextOrderStatus)
            }

            val nextOrdersList = if (nextOrderStatus != null) {
                current.ordersList.map { summary ->
                    if (summary.id == targetOrderId) summary.copy(orderStatus = nextOrderStatus) else summary
                }
            } else {
                current.ordersList
            }

            val nextChecks: List<QualityCheckModel>
            val nextQcLoadError: String?
            val nextLoadedForOrderId: String?
            when (qcReload) {
                is QualityCheckListResult.Success -> {
                    val tenantMatches = activeBiz.isEmpty() || qcReload.checks.all { it.businessId == activeBiz }
                    if (tenantMatches) {
                        nextChecks = sanitizeQualityChecks(qcReload.checks, targetOrderId, activeBiz)
                        nextQcLoadError = null
                        nextLoadedForOrderId = targetOrderId
                    } else {
                        nextChecks = current.qualityChecks
                        nextQcLoadError = null
                        nextLoadedForOrderId = current.qcDataLoadedForOrderId
                    }
                }
                is QualityCheckListResult.AuthorizationFailure -> {
                    nextChecks = emptyList()
                    nextQcLoadError = "Akses melihat riwayat QC tidak tersedia untuk akun Anda."
                    nextLoadedForOrderId = null
                }
                is QualityCheckListResult.DatabaseError -> {
                    nextChecks = current.qualityChecks
                    nextQcLoadError = "Data tersimpan, tetapi gagal memuat ulang riwayat QC."
                    nextLoadedForOrderId = current.qcDataLoadedForOrderId
                }
            }

            current.copy(
                selectedOrderDetail = nextSelectedDetail,
                ordersList = nextOrdersList,
                productionOrderStatus = nextOrderStatus,
                productionStages = nextStages,
                productionEventsByStageId = nextEvents,
                qualityChecks = nextChecks,
                isQcLoading = false,
                qcLoadError = nextQcLoadError,
                qcDataLoadedForOrderId = nextLoadedForOrderId,
                canRecordQc = perms.canRecordQc,
                canResolveQcFinding = perms.canResolveFinding,
                canAcceptQcFinding = perms.canAcceptFinding,
                canConfirmPacking = perms.canConfirmPacking,
                qcRecordDialog = if (closeRecordDialog) null else current.qcRecordDialog,
                isQcSubmitting = false,
                qcFindingActionDialog = if (closeFindingDialog) null else current.qcFindingActionDialog,
                mutatingFindingId = null,
                isConfirmingPacking = false,
                qcActionError = null,
                qcActionSuccessMessage = successMessage,
                lastFailedQcAction = null
            )
        }
        onOrderStateMutated(targetOrderId)
    }

    private suspend fun syncAfterConflictOrNotFound(
        qcRepo: QualityControlRepository,
        targetOrderId: String,
        mutationVersion: Long,
        errorMessage: String,
        closeDialogs: Boolean
    ) {
        val qcReload = runCatching { qcRepo.listQualityChecksForOrder(targetOrderId) }.getOrNull()
        val prodReload = productionStageRepository?.let { prodRepo ->
            runCatching { prodRepo.getOrderProductionDetail(targetOrderId) }.getOrNull()
        }
        val detailReload = orderReadRepository?.let { readRepo ->
            runCatching { readRepo.getOrderDetail(targetOrderId) }.getOrNull()
        }
        if (qcMutationVersion.get() != mutationVersion) return

        uiState.update { current ->
            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                return@update current
            }
            val activeBiz = current.activeBusinessId
            val nextChecks = if (qcReload is QualityCheckListResult.Success &&
                (activeBiz.isEmpty() || qcReload.checks.all { it.businessId == activeBiz })
            ) {
                sanitizeQualityChecks(qcReload.checks, targetOrderId, activeBiz)
            } else {
                current.qualityChecks
            }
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

            current.copy(
                selectedOrderDetail = nextDetail?.let { d ->
                    if (nextOrderStatus != null) d.copy(orderStatus = nextOrderStatus) else d
                },
                productionOrderStatus = nextOrderStatus,
                qualityChecks = nextChecks,
                qcRecordDialog = if (closeDialogs) null else current.qcRecordDialog,
                isQcSubmitting = false,
                qcFindingActionDialog = if (closeDialogs) null else current.qcFindingActionDialog,
                mutatingFindingId = null,
                isConfirmingPacking = false,
                qcActionError = errorMessage,
                qcActionSuccessMessage = null,
                lastFailedQcAction = null
            )
        }
    }

    private suspend fun syncAfterPackingGateRejected(
        qcRepo: QualityControlRepository,
        targetOrderId: String,
        mutationVersion: Long,
        blockers: List<com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlocker>,
        message: String
    ) {
        val qcReload = runCatching { qcRepo.listQualityChecksForOrder(targetOrderId) }.getOrNull()
        val prodReload = productionStageRepository?.let { prodRepo ->
            runCatching { prodRepo.getOrderProductionDetail(targetOrderId) }.getOrNull()
        }
        val detailReload = orderReadRepository?.let { readRepo ->
            runCatching { readRepo.getOrderDetail(targetOrderId) }.getOrNull()
        }
        if (qcMutationVersion.get() != mutationVersion) return

        uiState.update { current ->
            if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                return@update current
            }
            val activeBiz = current.activeBusinessId
            val nextChecks = if (qcReload is QualityCheckListResult.Success &&
                (activeBiz.isEmpty() || qcReload.checks.all { it.businessId == activeBiz })
            ) {
                sanitizeQualityChecks(qcReload.checks, targetOrderId, activeBiz)
            } else {
                current.qualityChecks
            }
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

            current.copy(
                selectedOrderDetail = nextDetail?.let { d ->
                    if (nextOrderStatus != null) d.copy(orderStatus = nextOrderStatus) else d
                },
                productionOrderStatus = nextOrderStatus,
                qualityChecks = nextChecks,
                isConfirmingPacking = false,
                packingGateBlockers = blockers,
                packingGateErrorMessage = message,
                qcActionError = null,
                qcActionSuccessMessage = null,
                lastFailedQcAction = null
            )
        }
    }

    private suspend fun resolveQcPermissions(
        businessId: String,
        actorId: String,
        actorRole: UserRole?
    ): QcPermissions {
        val permRepo = userPermissionRepository ?: return QcPermissions(
            canRecordQc = false,
            canResolveFinding = false,
            canAcceptFinding = false,
            canConfirmPacking = false
        )
        if (businessId.isBlank() || actorId.isBlank()) {
            return QcPermissions(
                canRecordQc = false,
                canResolveFinding = false,
                canAcceptFinding = false,
                canConfirmPacking = false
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

        val canRecord = isAllowed(PermissionCode.PRODUCTION_QC_RECORD)
        val hasAcceptPerm = actorRole == UserRole.OWNER && isAllowed(PermissionCode.PRODUCTION_QC_ACCEPT_FINDING)
        val canResolve = canRecord || hasAcceptPerm
        val canConfirm = isAllowed(PermissionCode.PRODUCTION_PACKING_CONFIRM)
        return QcPermissions(
            canRecordQc = canRecord,
            canResolveFinding = canResolve,
            canAcceptFinding = hasAcceptPerm,
            canConfirmPacking = canConfirm
        )
    }

    private inline fun updateDraftFinding(
        draftId: String,
        transform: (QcDraftFindingUiState) -> QcDraftFindingUiState
    ) {
        if (qcMutationInFlight || uiState.value.isQcSubmitting) return
        uiState.update { current ->
            val dialog = current.qcRecordDialog ?: return@update current
            current.copy(
                qcRecordDialog = dialog.copy(
                    draftFindings = dialog.draftFindings.map { draft ->
                        if (draft.draftId == draftId) transform(draft) else draft
                    },
                    validationError = null,
                    isIdempotencyConflict = false
                )
            )
        }
    }

    private fun sanitizeQualityChecks(
        checks: List<QualityCheckModel>,
        orderId: String,
        activeBusinessId: String
    ): List<QualityCheckModel> {
        return checks
            .filter { qc ->
                qc.orderId == orderId &&
                    (activeBusinessId.isEmpty() || qc.businessId == activeBusinessId)
            }
            .map { qc ->
                qc.copy(
                    findings = qc.findings
                        .filter { finding ->
                            finding.qualityCheckId == qc.id &&
                                (activeBusinessId.isEmpty() || finding.businessId == activeBusinessId)
                        }
                        .sortedWith(compareBy<QualityCheckFindingModel> { it.createdAt }.thenBy { it.id })
                )
            }
            .sortedWith(
                compareBy<QualityCheckModel> { it.attemptNumber }
                    .thenBy { it.checkedAt }
                    .thenBy { it.id }
            )
    }

    private fun sanitizeQcMessage(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase(Locale.ROOT)
        val hasInternalDetail = lower.contains("sqlite") ||
            lower.contains("exception") ||
            lower.contains("stack") ||
            lower.contains("permission_") ||
            lower.contains("production_") ||
            lower.contains("owner_only") ||
            lower.contains("error (code")
        return if (hasInternalDetail) fallback else trimmed
    }

    private fun buildItemSubtitle(item: OrderDetailItem): String {
        val qtyPart = "${item.quantity} ${item.unitCodeSnapshot.labelId}"
        val weightPart = item.actualWeightGrams?.let { grams ->
            val kgText = String.format(Locale.forLanguageTag("id-ID"), "%.2f", grams / 1000.0)
            "$kgText kg ($grams g)"
        }
        val variantPart = item.variantNameSnapshot?.takeIf { it.isNotBlank() }
        return listOfNotNull(variantPart, weightPart ?: qtyPart).joinToString(" • ")
    }
}

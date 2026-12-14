package com.nizamkhadijah.laundrymanagement.domain.production

import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus

enum class ProductionAuthFailureReason {
    UNAUTHENTICATED_SESSION,
    INVALID_SESSION,
    PERMISSION_DENIED,
    OWNER_ONLY_REQUIRED
}

// ============================================================
// C1/C2: Workflows & Stages
// ============================================================

data class ProductionStageModel(
    val id: String,
    val businessId: String,
    val workflowId: String,
    val stageCode: String,
    val stageName: String,
    val sequenceNumber: Int,
    val isRequired: Boolean,
    val isActive: Boolean,
    val createdAt: Long
)

data class ProductionWorkflowModel(
    val id: String,
    val businessId: String,
    val name: String,
    val workflowType: ProductionWorkflowType,
    val versionNumber: Long,
    val isDefault: Boolean,
    val status: ProductionWorkflowStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val stages: List<ProductionStageModel>
)

data class StageActivationSetting(
    val stageCode: String,
    val isActive: Boolean,
    val stageName: String? = null
)

data class ConfigureMediumWorkflowInput(
    val workflowName: String? = null,
    val requestedWorkflowType: ProductionWorkflowType = ProductionWorkflowType.MEDIUM,
    val stageSettings: List<StageActivationSetting>
)

sealed interface WorkflowQueryResult {
    data class Success(val workflow: ProductionWorkflowModel) : WorkflowQueryResult
    data object NotFound : WorkflowQueryResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : WorkflowQueryResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : WorkflowQueryResult
}

sealed interface WorkflowConfigResult {
    data class Success(
        val workflow: ProductionWorkflowModel,
        val versionedForkCreated: Boolean
    ) : WorkflowConfigResult
    data class ValidationFailure(val field: String?, val message: String) : WorkflowConfigResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : WorkflowConfigResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : WorkflowConfigResult
}

sealed interface HandoverPolicyResult {
    data class Success(val partialHandoverEnabled: Boolean) : HandoverPolicyResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : HandoverPolicyResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : HandoverPolicyResult
}

// ============================================================
// C3/C4: Order Item Production Stages & Events
// ============================================================

data class OrderItemProductionStageModel(
    val id: String,
    val businessId: String,
    val orderId: String,
    val orderItemId: String,
    val productionStageId: String,
    val workflowId: String,
    val workflowVersion: Long,
    val stageCodeSnapshot: String,
    val stageNameSnapshot: String,
    val sequenceNumber: Int,
    val isRequiredSnapshot: Boolean,
    val status: OrderItemStageStatus,
    val startedAt: Long?,
    val completedAt: Long?,
    val updatedAt: Long
)

data class ProductionStageEventModel(
    val id: String,
    val businessId: String,
    val orderItemProductionStageId: String,
    val eventType: ProductionStageEventType,
    val previousStatus: OrderItemStageStatus?,
    val newStatus: OrderItemStageStatus,
    val performedByUserId: String?,
    val notes: String?,
    val createdAt: Long
)

data class StageTransitionRequest(
    val orderItemProductionStageId: String,
    val notes: String? = null
)

data class ReopenStageRequest(
    val orderItemProductionStageId: String,
    val reason: String
)

sealed interface ProductionQueueResult {
    data class Success(val stages: List<OrderItemProductionStageModel>) : ProductionQueueResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : ProductionQueueResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ProductionQueueResult
}

sealed interface OrderProductionDetailResult {
    data class Success(
        val orderId: String,
        val orderStatus: OrderStatus,
        val stages: List<OrderItemProductionStageModel>,
        val eventsByStageId: Map<String, List<ProductionStageEventModel>>
    ) : OrderProductionDetailResult
    data object NotFound : OrderProductionDetailResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : OrderProductionDetailResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderProductionDetailResult
}

sealed interface StageTransitionResult {
    data class Success(
        val stage: OrderItemProductionStageModel,
        val event: ProductionStageEventModel,
        val updatedOrderStatus: OrderStatus
    ) : StageTransitionResult
    data class ValidationFailure(val field: String?, val message: String) : StageTransitionResult
    data class StateConflict(val message: String) : StageTransitionResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : StageTransitionResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : StageTransitionResult
}

// ============================================================
// C5/C6: Tasks & Assignees
// ============================================================

data class TaskAssigneeModel(
    val id: String,
    val businessId: String,
    val taskId: String,
    val userId: String,
    val assignedByUserId: String?,
    val assignedAt: Long,
    val unassignedAt: Long?,
    val status: TaskAssigneeStatus
)

data class ProductionTaskModel(
    val id: String,
    val businessId: String,
    val taskCode: String,
    val idempotencyKey: String,
    val payloadHash: String,
    val taskType: ProductionTaskType,
    val taskScope: ProductionTaskScope,
    val orderId: String?,
    val orderItemId: String?,
    val orderItemProductionStageId: String?,
    val incidentId: String?,
    val title: String,
    val description: String?,
    val priority: ProductionTaskPriority,
    val status: ProductionTaskStatus,
    val dueAt: Long?,
    val completedAt: Long?,
    val createdByUserId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val assignees: List<TaskAssigneeModel> = emptyList()
)

data class CreateProductionTaskRequest(
    val idempotencyKey: String,
    val taskType: ProductionTaskType,
    val taskScope: ProductionTaskScope,
    val orderId: String? = null,
    val orderItemId: String? = null,
    val orderItemProductionStageId: String? = null,
    val incidentId: String? = null,
    val title: String,
    val description: String? = null,
    val priority: ProductionTaskPriority = ProductionTaskPriority.NORMAL,
    val dueAtUtcMillis: Long? = null,
    val initialAssigneeUserId: String? = null
)

data class UpdateTaskDetailsRequest(
    val taskId: String,
    val title: String,
    val description: String?,
    val priority: ProductionTaskPriority,
    val dueAtUtcMillis: Long?
)

data class ChangeTaskStatusRequest(
    val taskId: String,
    val newStatus: ProductionTaskStatus
)

data class AssignTaskUserRequest(
    val taskId: String,
    val assigneeUserId: String,
    val replaceExistingActiveAssignments: Boolean = true
)

data class RemoveTaskAssigneeRequest(
    val taskId: String,
    val userId: String
)

sealed interface TaskCreateResult {
    data class Created(val task: ProductionTaskModel) : TaskCreateResult
    data class IdempotentReplay(val task: ProductionTaskModel) : TaskCreateResult
    data class IdempotencyConflict(val existingTaskId: String, val message: String) : TaskCreateResult
    data class ValidationFailure(val field: String?, val message: String) : TaskCreateResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : TaskCreateResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : TaskCreateResult
}

sealed interface TaskMutationResult {
    data class Success(val task: ProductionTaskModel) : TaskMutationResult
    data object NotFound : TaskMutationResult
    data class ValidationFailure(val field: String?, val message: String) : TaskMutationResult
    data class StateConflict(val message: String) : TaskMutationResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : TaskMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : TaskMutationResult
}

sealed interface TaskListResult {
    data class Success(val tasks: List<ProductionTaskModel>) : TaskListResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : TaskListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : TaskListResult
}

// ============================================================
// C7/C8: Quality Control & Packing Readiness Gate
// ============================================================

data class QualityCheckFindingModel(
    val id: String,
    val businessId: String,
    val qualityCheckId: String,
    val findingCode: String,
    val findingType: QcFindingType,
    val description: String,
    val severity: QcFindingSeverity,
    val resolutionStatus: QcFindingResolutionStatus,
    val resolutionNotes: String?,
    val resolvedByUserId: String?,
    val resolvedAt: Long?,
    val createdAt: Long
)

data class QualityCheckModel(
    val id: String,
    val businessId: String,
    val orderId: String,
    val orderItemId: String,
    val idempotencyKey: String,
    val payloadHash: String,
    val attemptNumber: Long,
    val checkStatus: QualityCheckStatus,
    val checkedByUserId: String,
    val checkedAt: Long,
    val notes: String?,
    val createdAt: Long,
    val findings: List<QualityCheckFindingModel>
)

data class QcFindingInput(
    val findingCode: String,
    val findingType: QcFindingType,
    val description: String,
    val severity: QcFindingSeverity
)

data class RecordQualityCheckRequest(
    val orderId: String,
    val orderItemId: String,
    val idempotencyKey: String,
    val checkStatus: QualityCheckStatus,
    val notes: String? = null,
    val findings: List<QcFindingInput> = emptyList()
)

data class ResolveQcFindingRequest(
    val findingId: String,
    val resolutionNotes: String
)

data class AcceptQcFindingRequest(
    val findingId: String,
    val acceptanceNotes: String
)

sealed interface QualityCheckRecordResult {
    data class Recorded(val qualityCheck: QualityCheckModel) : QualityCheckRecordResult
    data class IdempotentReplay(val qualityCheck: QualityCheckModel) : QualityCheckRecordResult
    data class IdempotencyConflict(val existingQualityCheckId: String, val message: String) : QualityCheckRecordResult
    data class ValidationFailure(val field: String?, val message: String) : QualityCheckRecordResult
    data class StateConflict(val message: String) : QualityCheckRecordResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : QualityCheckRecordResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : QualityCheckRecordResult
}

sealed interface QcFindingMutationResult {
    data class Success(val finding: QualityCheckFindingModel) : QcFindingMutationResult
    data object NotFound : QcFindingMutationResult
    data class ValidationFailure(val field: String?, val message: String) : QcFindingMutationResult
    data class StateConflict(val message: String) : QcFindingMutationResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : QcFindingMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : QcFindingMutationResult
}

sealed interface QualityCheckListResult {
    data class Success(val checks: List<QualityCheckModel>) : QualityCheckListResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : QualityCheckListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : QualityCheckListResult
}

enum class PackingGateBlockerType {
    ORDER_NOT_ACTIVE,
    INCOMPLETE_REQUIRED_STAGES,
    OPEN_QC_FINDINGS,
    UNRESOLVED_QC_FAIL,
    ACTIVE_REWORK_JOBS,
    BLOCKING_INCIDENTS
}

data class PackingGateBlocker(
    val type: PackingGateBlockerType,
    val count: Int,
    val detail: String
)

sealed interface PackingConfirmationResult {
    data class Confirmed(
        val orderId: String,
        val previousOrderStatus: OrderStatus,
        val newOrderStatus: OrderStatus,
        val confirmedAtUtcMillis: Long
    ) : PackingConfirmationResult
    data class GateRejected(
        val blockers: List<PackingGateBlocker>,
        val message: String
    ) : PackingConfirmationResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : PackingConfirmationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : PackingConfirmationResult
}

// ============================================================
// C13/C14/C15: Incidents, Events & Rework
// ============================================================

data class IncidentEventModel(
    val id: String,
    val businessId: String,
    val incidentId: String,
    val eventType: IncidentEventType,
    val previousStatus: IncidentStatus?,
    val newStatus: IncidentStatus?,
    val decisionType: IncidentDecisionType?,
    val performedByUserId: String?,
    val notes: String?,
    val createdAt: Long
)

data class IncidentModel(
    val id: String,
    val businessId: String,
    val orderId: String,
    val orderItemId: String?,
    val incidentNumber: String,
    val idempotencyKey: String,
    val payloadHash: String,
    val incidentType: IncidentType,
    val severity: IncidentSeverity,
    val status: IncidentStatus,
    val description: String,
    val resolutionSummary: String?,
    val reportedByUserId: String,
    val assignedToUserId: String?,
    val resolvedByUserId: String?,
    val resolvedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val events: List<IncidentEventModel> = emptyList()
)

data class ReworkJobModel(
    val id: String,
    val businessId: String,
    val orderId: String,
    val orderItemId: String,
    val incidentId: String?,
    val sourceQualityCheckId: String?,
    val idempotencyKey: String,
    val payloadHash: String,
    val reworkType: ReworkType,
    val description: String,
    val status: ReworkStatus,
    val assignedToUserId: String?,
    val createdByUserId: String,
    val completedAt: Long?,
    val createdAt: Long
)

data class ReportIncidentRequest(
    val orderId: String,
    val orderItemId: String? = null,
    val idempotencyKey: String,
    val incidentType: IncidentType,
    val severity: IncidentSeverity,
    val description: String,
    val assignedToUserId: String? = null
)

data class TransitionIncidentRequest(
    val incidentId: String,
    val newStatus: IncidentStatus,
    val eventType: IncidentEventType? = null,
    val decisionType: IncidentDecisionType? = null,
    val assignedToUserId: String? = null,
    val resolutionSummary: String? = null,
    val notes: String? = null
)

data class CreateReworkJobRequest(
    val orderId: String,
    val orderItemId: String,
    val incidentId: String? = null,
    val sourceQualityCheckId: String? = null,
    val idempotencyKey: String,
    val reworkType: ReworkType,
    val description: String,
    val assignedToUserId: String? = null
)

data class ChangeReworkStatusRequest(
    val reworkJobId: String,
    val newStatus: ReworkStatus,
    val assignedToUserId: String? = null
)

sealed interface IncidentCreateResult {
    data class Created(val incident: IncidentModel) : IncidentCreateResult
    data class IdempotentReplay(val incident: IncidentModel) : IncidentCreateResult
    data class IdempotencyConflict(val existingIncidentId: String, val message: String) : IncidentCreateResult
    data class ValidationFailure(val field: String?, val message: String) : IncidentCreateResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : IncidentCreateResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : IncidentCreateResult
}

sealed interface IncidentMutationResult {
    data class Success(val incident: IncidentModel) : IncidentMutationResult
    data object NotFound : IncidentMutationResult
    data class ValidationFailure(val field: String?, val message: String) : IncidentMutationResult
    data class StateConflict(val message: String) : IncidentMutationResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : IncidentMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : IncidentMutationResult
}

sealed interface IncidentListResult {
    data class Success(val incidents: List<IncidentModel>) : IncidentListResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : IncidentListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : IncidentListResult
}

sealed interface ReworkCreateResult {
    data class Created(val reworkJob: ReworkJobModel) : ReworkCreateResult
    data class IdempotentReplay(val reworkJob: ReworkJobModel) : ReworkCreateResult
    data class IdempotencyConflict(val existingReworkJobId: String, val message: String) : ReworkCreateResult
    data class ValidationFailure(val field: String?, val message: String) : ReworkCreateResult
    data class StateConflict(val message: String) : ReworkCreateResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : ReworkCreateResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReworkCreateResult
}

sealed interface ReworkMutationResult {
    data class Success(val reworkJob: ReworkJobModel) : ReworkMutationResult
    data object NotFound : ReworkMutationResult
    data class ValidationFailure(val field: String?, val message: String) : ReworkMutationResult
    data class StateConflict(val message: String) : ReworkMutationResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : ReworkMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReworkMutationResult
}

sealed interface ReworkListResult {
    data class Success(val reworkJobs: List<ReworkJobModel>) : ReworkListResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : ReworkListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReworkListResult
}

// ============================================================
// C11/C12: Handover & Cancellation
// ============================================================

data class OrderHandoverItemModel(
    val id: String,
    val businessId: String,
    val orderId: String,
    val handoverId: String,
    val orderItemId: String,
    val quantityHandedOver: Int,
    val createdAt: Long
)

data class OrderHandoverModel(
    val id: String,
    val businessId: String,
    val orderId: String,
    val handoverNumber: Long,
    val idempotencyKey: String,
    val payloadHash: String,
    val handoverStatus: OrderHandoverStatus,
    val recipientName: String?,
    val recipientRelation: String?,
    val paymentOverrideUsed: Boolean,
    val overrideReason: String?,
    val handedOverByUserId: String,
    val handedOverAt: Long,
    val notes: String?,
    val createdAt: Long,
    val items: List<OrderHandoverItemModel>
)

data class OrderItemHandoverRemaining(
    val orderItemId: String,
    val serviceNameSnapshot: String,
    val unitCodeSnapshot: ServiceUnitCode,
    val totalOrderedQuantity: Int,
    val totalHandedOverQuantity: Int,
    val remainingQuantity: Int
)

data class HandoverItemInput(
    val orderItemId: String,
    val quantityHandedOver: Int
)

data class ExecuteOrderHandoverRequest(
    val orderId: String,
    val idempotencyKey: String,
    val items: List<HandoverItemInput>,
    val recipientName: String? = null,
    val recipientRelation: String? = null,
    val paymentOverrideUsed: Boolean = false,
    val overrideReason: String? = null,
    val notes: String? = null
)

data class CancelOrderHandoverRequest(
    val handoverId: String,
    val idempotencyKey: String,
    val reason: String
)

sealed interface OrderHandoverExecuteResult {
    data class Executed(
        val handover: OrderHandoverModel,
        val updatedOrderStatus: OrderStatus,
        val paymentStatus: PaymentStatus,
        val itemRemaining: List<OrderItemHandoverRemaining>
    ) : OrderHandoverExecuteResult
    data class IdempotentReplay(
        val handover: OrderHandoverModel,
        val currentOrderStatus: OrderStatus
    ) : OrderHandoverExecuteResult
    data class IdempotencyConflict(
        val existingHandoverId: String,
        val message: String
    ) : OrderHandoverExecuteResult
    data class ValidationFailure(val field: String?, val message: String) : OrderHandoverExecuteResult
    data class GateRejected(val message: String, val blockers: List<PackingGateBlocker> = emptyList()) : OrderHandoverExecuteResult
    data class PaymentRequired(val message: String) : OrderHandoverExecuteResult
    data class PartialHandoverDisabled(val message: String) : OrderHandoverExecuteResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : OrderHandoverExecuteResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderHandoverExecuteResult
}

sealed interface OrderHandoverCancelResult {
    data class Cancelled(
        val handover: OrderHandoverModel,
        val updatedOrderStatus: OrderStatus,
        val itemRemaining: List<OrderItemHandoverRemaining>
    ) : OrderHandoverCancelResult
    data class IdempotentReplay(
        val cancellationId: String,
        val handover: OrderHandoverModel,
        val updatedOrderStatus: OrderStatus,
        val itemRemaining: List<OrderItemHandoverRemaining>
    ) : OrderHandoverCancelResult
    data class IdempotencyConflict(
        val existingCancellationId: String,
        val existingHandoverId: String,
        val message: String
    ) : OrderHandoverCancelResult
    data object NotFound : OrderHandoverCancelResult
    data class ValidationFailure(val field: String?, val message: String) : OrderHandoverCancelResult
    data class StateConflict(val message: String) : OrderHandoverCancelResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : OrderHandoverCancelResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderHandoverCancelResult
}

sealed interface OrderHandoverListResult {
    data class Success(
        val handovers: List<OrderHandoverModel>,
        val itemRemaining: List<OrderItemHandoverRemaining>
    ) : OrderHandoverListResult
    data object OrderNotFound : OrderHandoverListResult
    data class AuthorizationFailure(val reason: ProductionAuthFailureReason, val message: String) : OrderHandoverListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderHandoverListResult
}

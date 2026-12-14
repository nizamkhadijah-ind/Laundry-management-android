package com.nizamkhadijah.laundrymanagement.domain.production

interface ProductionWorkflowRepository {
    suspend fun getActiveDefaultWorkflow(): WorkflowQueryResult
    suspend fun configureMediumWorkflow(input: ConfigureMediumWorkflowInput): WorkflowConfigResult
    suspend fun isPartialHandoverEnabled(): HandoverPolicyResult
    suspend fun setPartialHandoverEnabled(enabled: Boolean): HandoverPolicyResult
}

interface ProductionStageRepository {
    suspend fun listProductionQueue(
        statusFilter: OrderItemStageStatus? = null,
        stageCodeFilter: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): ProductionQueueResult

    suspend fun getOrderProductionDetail(orderId: String): OrderProductionDetailResult
    suspend fun startStage(request: StageTransitionRequest): StageTransitionResult
    suspend fun completeStage(request: StageTransitionRequest): StageTransitionResult
    suspend fun reopenStage(request: ReopenStageRequest): StageTransitionResult
}

interface ProductionTaskRepository {
    suspend fun createTask(request: CreateProductionTaskRequest): TaskCreateResult
    suspend fun getTask(taskId: String): TaskMutationResult
    suspend fun listTasks(
        statusFilter: ProductionTaskStatus? = null,
        orderIdFilter: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): TaskListResult
    suspend fun listTasksForAssignee(
        assigneeUserId: String,
        limit: Int = 100,
        offset: Int = 0
    ): TaskListResult
    suspend fun updateTaskDetails(request: UpdateTaskDetailsRequest): TaskMutationResult
    suspend fun changeTaskStatus(request: ChangeTaskStatusRequest): TaskMutationResult
    suspend fun assignUser(request: AssignTaskUserRequest): TaskMutationResult
    suspend fun removeAssignee(request: RemoveTaskAssigneeRequest): TaskMutationResult
}

interface QualityControlRepository {
    suspend fun recordQualityCheck(request: RecordQualityCheckRequest): QualityCheckRecordResult
    suspend fun listQualityChecksForOrder(orderId: String): QualityCheckListResult
    suspend fun listQualityChecksForOrderItem(orderItemId: String): QualityCheckListResult
    suspend fun resolveFinding(request: ResolveQcFindingRequest): QcFindingMutationResult
    suspend fun acceptFinding(request: AcceptQcFindingRequest): QcFindingMutationResult
    suspend fun confirmPackingReady(orderId: String): PackingConfirmationResult
}

interface IncidentAndReworkRepository {
    suspend fun reportIncident(request: ReportIncidentRequest): IncidentCreateResult
    suspend fun getIncident(incidentId: String): IncidentMutationResult
    suspend fun listIncidentsForOrder(orderId: String): IncidentListResult
    suspend fun listBlockingIncidents(limit: Int = 100, offset: Int = 0): IncidentListResult
    suspend fun transitionIncident(request: TransitionIncidentRequest): IncidentMutationResult

    suspend fun createReworkJob(request: CreateReworkJobRequest): ReworkCreateResult
    suspend fun getReworkJob(reworkJobId: String): ReworkMutationResult
    suspend fun listReworkJobsForOrder(orderId: String): ReworkListResult
    suspend fun changeReworkStatus(request: ChangeReworkStatusRequest): ReworkMutationResult
}

interface OrderHandoverRepository {
    suspend fun executeHandover(request: ExecuteOrderHandoverRequest): OrderHandoverExecuteResult
    suspend fun cancelHandover(request: CancelOrderHandoverRequest): OrderHandoverCancelResult
    suspend fun getOrderHandoverSummary(orderId: String): OrderHandoverListResult
}

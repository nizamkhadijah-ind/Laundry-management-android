package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.AssignTaskUserRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.ChangeTaskStatusRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ConfigureMediumWorkflowInput
import com.nizamkhadijah.laundrymanagement.domain.production.CreateProductionTaskRequest
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentType
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskPriority
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskScope
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import com.nizamkhadijah.laundrymanagement.domain.production.RemoveTaskAssigneeRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ReopenStageRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageActivationSetting
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
import com.nizamkhadijah.laundrymanagement.domain.production.TaskAssigneeStatus
import com.nizamkhadijah.laundrymanagement.domain.production.TaskCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.TaskMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.WorkflowConfigResult
import com.nizamkhadijah.laundrymanagement.domain.production.WorkflowQueryResult
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M4WorkflowStageAndTaskRepositoryTest {

    @Test
    fun `onboarding seeds active default Medium workflow with 8 ordered stages atomically`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            val onboarding = OnboardingRepositoryImpl(
                database = h.db,
                pinHasher = h.pinHasher,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { h.clockMillis.get() },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val setup = onboarding.submitInitialSetup(
                InitialSetupInput(
                    businessName = "Zamira Medium",
                    ownerName = "Nizam",
                    pin = "123456",
                    confirmPin = "123456"
                )
            ) as InitialSetupResult.Success

            val wf = h.db.productionWorkflowDao().getActiveDefaultSync(setup.outcome.business.id)!!
            assertEquals(ProductionWorkflowType.MEDIUM.name, wf.workflowType)
            assertEquals(1L, wf.versionNumber)
            val stages = h.db.productionStageDao().listByWorkflowSync(setup.outcome.business.id, wf.id)
            assertEquals(CanonicalMediumStage.entries.map { it.name }, stages.map { it.stageCode })
            assertEquals(CanonicalMediumStage.entries.map { it.sequenceNumber.toLong() }, stages.map { it.sequenceNumber })
        }
    }

    @Test
    fun `M4-001 M4-002 M4-003 order snapshot atomicity, missing workflow rollback, and snapshot isolation`() = runBlocking {
        // M4-002: missing workflow rolls back order + G3 + B10/B11/B12 atomically
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants(seedWorkflowForA = false)
            val orderRepo = h.createOrderCreationRepo()
            val failed = orderRepo.createOrder(
                OrderCreateRequest(
                    businessId = h.bizAId,
                    customerId = h.custAId,
                    idempotencyKey = "no-wf-1",
                    items = listOf(OrderCreateItemInput(serviceId = h.svcPcsAId, quantity = 2))
                )
            )
            assertTrue("Expected TransactionFailure but got $failed", failed is OrderCreationResult.TransactionFailure)
            assertEquals(
                OrderTransactionFailureReason.INVALID_STATE,
                (failed as OrderCreationResult.TransactionFailure).reason
            )
            assertEquals(0, h.db.orderDao().countByBusinessSync(h.bizAId))
            assertEquals(0, h.db.documentNumberSequenceDao().countByBusinessSync(h.bizAId))
            assertEquals(0, h.db.orderItemProductionStageDao().listByBusinessSync(h.bizAId, 50, 0).size)
        }

        // M4-001 & M4-003: snapshot creation + workflow fork preserves existing order snapshots
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants(seedWorkflowForA = true)
            val order1 = h.createMixedOrder(idempotencyKey = "m4-001-ord")
            val snapshots1Before = h.db.orderItemProductionStageDao().listByOrderSync(h.bizAId, order1.id)
            assertEquals(16, snapshots1Before.size) // 2 items x 8 Medium stages

            // Owner reconfigures workflow: disables DRYING & renames WASHING -> forks v2
            val configRes = h.workflowRepo.configureMediumWorkflow(
                ConfigureMediumWorkflowInput(
                    workflowName = "Alur Medium v2",
                    stageSettings = listOf(
                        StageActivationSetting(CanonicalMediumStage.WASHING.name, true, "Cuci Bersih"),
                        StageActivationSetting(CanonicalMediumStage.DRYING.name, false)
                    )
                )
            )
            assertTrue("Expected WorkflowConfigResult.Success but got $configRes", configRes is WorkflowConfigResult.Success)
            val forked = configRes as WorkflowConfigResult.Success
            assertTrue(forked.versionedForkCreated)
            assertEquals(2L, forked.workflow.versionNumber)

            // Order1 C3 snapshot untouched
            val snapshots1After = h.db.orderItemProductionStageDao().listByOrderSync(h.bizAId, order1.id)
            assertEquals(snapshots1Before, snapshots1After)

            // New order picks up v2 active stages (7 per item = 14)
            val order2 = h.createMixedOrder(idempotencyKey = "m4-003-ord")
            val snapshots2 = h.db.orderItemProductionStageDao().listByOrderSync(h.bizAId, order2.id)
            assertEquals(14, snapshots2.size)
            assertTrue(snapshots2.none { it.stageCodeSnapshot == CanonicalMediumStage.DRYING.name })
            assertTrue(snapshots2.any { it.stageNameSnapshot == "Cuci Bersih" && it.workflowVersion == 2L })
        }
    }

    @Test
    fun `DEC-153 and DEC-093 workflow policy guards reject SIMPLE DETAILED presets, HANDED_OVER disable, and non-OWNER`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()

            // Default partial handover is OFF
            assertEquals(HandoverPolicyResult.Success(false), h.workflowRepo.isPartialHandoverEnabled())

            // Reject SIMPLE/DETAILED
            val simpleRes = h.workflowRepo.configureMediumWorkflow(
                ConfigureMediumWorkflowInput(
                    requestedWorkflowType = ProductionWorkflowType.SIMPLE,
                    stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.WASHING.name, true))
                )
            )
            assertTrue(simpleRes is WorkflowConfigResult.ValidationFailure)

            val detailedRes = h.workflowRepo.configureMediumWorkflow(
                ConfigureMediumWorkflowInput(
                    requestedWorkflowType = ProductionWorkflowType.DETAILED,
                    stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.WASHING.name, true))
                )
            )
            assertTrue(detailedRes is WorkflowConfigResult.ValidationFailure)

            // Reject disabling HANDED_OVER
            val disableHandover = h.workflowRepo.configureMediumWorkflow(
                ConfigureMediumWorkflowInput(
                    stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.HANDED_OVER.name, false))
                )
            )
            assertTrue(disableHandover is WorkflowConfigResult.ValidationFailure)

            // Even if EMPLOYEE has A3 grant for PRODUCTION_WORKFLOW_CONFIGURE, hard OWNER-only denies
            h.grantPermission(h.productionEmpId, PermissionCode.PRODUCTION_WORKFLOW_CONFIGURE, true)
            h.switchToProductionEmployee()
            val empConfigure = h.workflowRepo.configureMediumWorkflow(
                ConfigureMediumWorkflowInput(
                    stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                )
            )
            assertTrue(empConfigure is WorkflowConfigResult.AuthorizationFailure)
            assertEquals(
                ProductionAuthFailureReason.OWNER_ONLY_REQUIRED,
                (empConfigure as WorkflowConfigResult.AuthorizationFailure).reason
            )

            val empPolicy = h.workflowRepo.setPartialHandoverEnabled(true)
            assertTrue(empPolicy is HandoverPolicyResult.AuthorizationFailure)
            assertEquals(
                ProductionAuthFailureReason.OWNER_ONLY_REQUIRED,
                (empPolicy as HandoverPolicyResult.AuthorizationFailure).reason
            )

            h.switchToOwnerA()
            assertEquals(HandoverPolicyResult.Success(true), h.workflowRepo.setPartialHandoverEnabled(true))
            val audits = h.db.auditLogDao().listByEntitySync(
                h.bizAId,
                AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                AuditEntityType.PRODUCTION_WORKFLOW,
                h.bizAId
            )
            assertEquals(1, audits.size)
            assertTrue(h.workflowRepo.getActiveDefaultWorkflow() is WorkflowQueryResult.Success)
        }
    }

    @Test
    fun `M4-004 to M4-007 M4-046 stage lifecycle, skip rejection, HANDED_OVER lock, reopen audit, and C4 append-only`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-stage-1")
            val item1Id = order.items.first().id
            val item1Stages = h.db.orderItemProductionStageDao().listByOrderItemSync(h.bizAId, item1Id)
                .sortedBy { it.sequenceNumber }

            h.switchToProductionEmployee()

            // M4-005/006: Skipping stage 1 to start stage 2 must fail with no C3/C4 mutation
            val skipStart = h.stageRepo.startStage(StageTransitionRequest(item1Stages[1].id))
            assertTrue("Expected StateConflict but got $skipStart", skipStart is StageTransitionResult.StateConflict)
            assertEquals(
                OrderItemStageStatus.PENDING.name,
                h.db.orderItemProductionStageDao().getByIdSync(h.bizAId, item1Stages[1].id)!!.status
            )
            assertTrue(h.db.productionStageEventDao().listByStageSync(h.bizAId, item1Stages[1].id).isEmpty())

            // M4-046: Manual start/complete of HANDED_OVER must fail
            val handedOverStage = item1Stages.last()
            assertEquals(CanonicalMediumStage.HANDED_OVER_CODE, handedOverStage.stageCodeSnapshot)
            assertTrue(h.stageRepo.startStage(StageTransitionRequest(handedOverStage.id)) is StageTransitionResult.ValidationFailure)
            assertTrue(h.stageRepo.completeStage(StageTransitionRequest(handedOverStage.id)) is StageTransitionResult.ValidationFailure)

            // M4-004: Start -> Complete stage 1 (RECEIVED) commits C3 + C4 + transitions B10 to IN_PROGRESS
            val s0Start = h.stageRepo.startStage(StageTransitionRequest(item1Stages[0].id, "Mulai sortir awal")) as StageTransitionResult.Success
            assertEquals(OrderItemStageStatus.IN_PROGRESS, s0Start.stage.status)
            assertEquals(ProductionStageEventType.STARTED, s0Start.event.eventType)
            assertEquals(OrderStatus.IN_PROGRESS, s0Start.updatedOrderStatus)

            val s0Comp = h.stageRepo.completeStage(StageTransitionRequest(item1Stages[0].id, "Selesai diterima")) as StageTransitionResult.Success
            assertEquals(OrderItemStageStatus.COMPLETED, s0Comp.stage.status)
            assertEquals(ProductionStageEventType.COMPLETED, s0Comp.event.eventType)

            // C4 append-only trigger check
            var c4Mutated = false
            try {
                h.db.openHelper.writableDatabase.execSQL(
                    "UPDATE production_stage_events SET notes = 'tamper' WHERE id = ?",
                    arrayOf(s0Comp.event.id)
                )
                c4Mutated = true
            } catch (_: SQLiteException) {
                // expected
            }
            assertFalse("C4 production_stage_events UPDATE must be blocked by SQLite trigger", c4Mutated)

            // Complete all pre-handover stages -> confirm packing ready -> reopen requires reason & privileged actor
            h.switchToOwnerA()
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult.Confirmed)
            assertEquals(OrderStatus.READY_FOR_HANDOVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)

            // Employee without PRODUCTION_STAGE_REOPEN rejected
            h.switchToProductionEmployee()
            val deniedReopen = h.stageRepo.reopenStage(ReopenStageRequest(item1Stages[5].id, "Perlu ulang"))
            assertTrue(deniedReopen is StageTransitionResult.AuthorizationFailure)

            // Blank reason rejected
            h.switchToOwnerA()
            val blankReason = h.stageRepo.reopenStage(ReopenStageRequest(item1Stages[5].id, "   "))
            assertTrue(blankReason is StageTransitionResult.ValidationFailure)

            // M4-007: Reopen COMPLETED -> IN_PROGRESS writes C4 REOPENED + A6 audit + reverts READY_FOR_HANDOVER -> IN_PROGRESS
            val reopened = h.stageRepo.reopenStage(ReopenStageRequest(item1Stages[5].id, "Noda belum hilang")) as StageTransitionResult.Success
            assertEquals(OrderItemStageStatus.IN_PROGRESS, reopened.stage.status)
            assertEquals(ProductionStageEventType.REOPENED, reopened.event.eventType)
            assertEquals(OrderStatus.IN_PROGRESS, reopened.updatedOrderStatus)
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(
                    h.bizAId,
                    AuditAction.PRODUCTION_STAGE_REOPENED,
                    AuditEntityType.ORDER_ITEM_STAGE,
                    item1Stages[5].id
                ).size
            )

            val detail = h.stageRepo.getOrderProductionDetail(order.id) as OrderProductionDetailResult.Success
            assertEquals(OrderStatus.IN_PROGRESS, detail.orderStatus)
            assertTrue(detail.eventsByStageId[item1Stages[5].id]!!.any { it.eventType == ProductionStageEventType.REOPENED })

            // M4-007: SKIPPED remains terminal at DB trigger & repository levels
            val skipOrder = h.createMixedOrder("m4-stage-skip-terminal")
            val skipTargetStageId = h.db.orderItemProductionStageDao()
                .listByOrderItemSync(h.bizAId, skipOrder.items.first().id)
                .minBy { it.sequenceNumber }.id
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE order_item_production_stages SET status = 'SKIPPED' WHERE id = ?",
                arrayOf(skipTargetStageId)
            )
            assertTrue(
                h.stageRepo.reopenStage(ReopenStageRequest(skipTargetStageId, "Coba buka skipped")) is StageTransitionResult.StateConflict
            )
            var skippedReopened = false
            try {
                h.db.openHelper.writableDatabase.execSQL(
                    "UPDATE order_item_production_stages SET status = 'IN_PROGRESS', started_at = ? WHERE id = ?",
                    arrayOf<Any?>(h.clockMillis.get(), skipTargetStageId)
                )
                skippedReopened = true
            } catch (_: SQLiteException) {
                // expected by trg_c3_order_item_stages_validate_update
            }
            assertFalse("SKIPPED stage must remain terminal under DB trigger", skippedReopened)
        }
    }

    @Test
    fun `M4-008 M4-009 M4-010 DEC-146 tasks enforce scopes, cross-tenant isolation, duplicate assignee guard, and idempotency`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-task-ord")
            val item1 = order.items.first()
            val stage1 = h.db.orderItemProductionStageDao().listByOrderItemSync(h.bizAId, item1.id).first()

            // M4-008: scope target mismatch rejected
            val badScope = h.taskRepo.createTask(
                CreateProductionTaskRequest(
                    idempotencyKey = "tsk-bad-scope",
                    taskType = ProductionTaskType.PRODUCTION,
                    taskScope = ProductionTaskScope.ORDER,
                    orderId = order.id,
                    orderItemId = item1.id, // forbidden for ORDER scope
                    title = "Salah scope"
                )
            )
            assertTrue(badScope is TaskCreateResult.ValidationFailure)

            // M4-009: cross-tenant assignee rejected
            val crossAssignee = h.taskRepo.createTask(
                CreateProductionTaskRequest(
                    idempotencyKey = "tsk-cross-user",
                    taskType = ProductionTaskType.PRODUCTION,
                    taskScope = ProductionTaskScope.ORDER_ITEM,
                    orderId = order.id,
                    orderItemId = item1.id,
                    title = "Cuci item",
                    initialAssigneeUserId = h.ownerBId
                )
            )
            assertTrue(crossAssignee is TaskCreateResult.ValidationFailure)

            // Inactive assignee rejected
            val inactiveAssignee = h.taskRepo.createTask(
                CreateProductionTaskRequest(
                    idempotencyKey = "tsk-inact-user",
                    taskType = ProductionTaskType.PRODUCTION,
                    taskScope = ProductionTaskScope.PRODUCTION_STAGE,
                    orderId = order.id,
                    orderItemId = item1.id,
                    orderItemProductionStageId = stage1.id,
                    title = "Tahap 1",
                    initialAssigneeUserId = h.inactiveEmpId
                )
            )
            assertTrue(inactiveAssignee is TaskCreateResult.ValidationFailure)

            // Cross-tenant incident rejected even with direct DB insert in Tenant B
            val now = h.clockMillis.get()
            h.db.customerDao().insertSync(
                com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity(
                    id = "cust-m4-b",
                    businessId = h.bizBId,
                    customerNumber = "PEL-00001",
                    name = "Budi",
                    normalizedName = "budi",
                    phone = "0822222",
                    normalizedPhone = "0822222",
                    status = com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            h.db.serviceCategoryDao().insertSync(
                com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity(
                    id = "cat-m4-b",
                    businessId = h.bizBId,
                    name = "Layanan",
                    code = "LAYANAN",
                    status = com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            h.db.serviceDao().insertSync(
                com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity(
                    id = "svc-pcs-m4-b",
                    businessId = h.bizBId,
                    categoryId = "cat-m4-b",
                    serviceCode = "JAKET_PCS",
                    name = "Cuci Jaket",
                    unitCode = com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode.PCS.name,
                    pricingMode = com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode.PER_UNIT.name,
                    basePrice = 15_000L,
                    status = com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = h.db,
                businessId = h.bizBId,
                actorUserId = h.ownerBId,
                nowUtcMillis = now
            )
            h.seedH2UnlimitedLicense(h.bizBId)
            h.switchToOwnerB()
            val orderBRes = h.createOrderCreationRepo().createOrder(
                OrderCreateRequest(
                    businessId = h.bizBId,
                    customerId = "cust-m4-b",
                    idempotencyKey = "ord-m4-b-1",
                    items = listOf(OrderCreateItemInput(serviceId = "svc-pcs-m4-b", quantity = 1L))
                )
            ) as OrderCreationResult.Created
            val incBId = "inc-b-1"
            h.db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO incidents (id, business_id, order_id, order_item_id, incident_number, idempotency_key, payload_hash, incident_type, severity, status, description, resolution_summary, reported_by_user_id, assigned_to_user_id, resolved_by_user_id, resolved_at, created_at, updated_at)
                VALUES (?, ?, ?, NULL, 'INC-000001', 'k', ?, 'OTHER', 'LOW', 'OPEN', 'd', NULL, ?, NULL, NULL, NULL, 1000, 1000)
                """.trimIndent(),
                arrayOf(incBId, h.bizBId, orderBRes.order.id, "a".repeat(64), h.ownerBId)
            )
            h.switchToOwnerA()
            val crossIncident = h.taskRepo.createTask(
                CreateProductionTaskRequest(
                    idempotencyKey = "tsk-cross-inc",
                    taskType = ProductionTaskType.FOLLOW_UP,
                    taskScope = ProductionTaskScope.INCIDENT,
                    incidentId = incBId,
                    title = "Cross-tenant incident"
                )
            )
            assertTrue(crossIncident is TaskCreateResult.ValidationFailure)

            // Valid create + DEC-146 replay & conflict
            val createReq = CreateProductionTaskRequest(
                idempotencyKey = "tsk-ok-1",
                taskType = ProductionTaskType.PRODUCTION,
                taskScope = ProductionTaskScope.PRODUCTION_STAGE,
                orderId = order.id,
                orderItemId = item1.id,
                orderItemProductionStageId = stage1.id,
                title = "Cuci Jaket",
                priority = ProductionTaskPriority.HIGH,
                initialAssigneeUserId = h.productionEmpId
            )
            val created = h.taskRepo.createTask(createReq) as TaskCreateResult.Created
            assertEquals("TSK-000001", created.task.taskCode)
            assertEquals(1, created.task.assignees.count { it.status == TaskAssigneeStatus.ACTIVE })

            val replay = h.taskRepo.createTask(createReq)
            assertTrue(replay is TaskCreateResult.IdempotentReplay)
            assertEquals(created.task.id, (replay as TaskCreateResult.IdempotentReplay).task.id)

            val conflict = h.taskRepo.createTask(createReq.copy(title = "Beda payload"))
            assertTrue(conflict is TaskCreateResult.IdempotencyConflict)

            // M4-010: duplicate active assignment rejected when replaceExistingActiveAssignments=false
            val dupAssign = h.taskRepo.assignUser(
                AssignTaskUserRequest(
                    taskId = created.task.id,
                    assigneeUserId = h.productionEmpId,
                    replaceExistingActiveAssignments = false
                )
            )
            assertTrue(dupAssign is TaskMutationResult.StateConflict)

            // Reassignment closes prior assignment keeping history
            val reassigned = h.taskRepo.assignUser(
                AssignTaskUserRequest(
                    taskId = created.task.id,
                    assigneeUserId = h.cashierEmpId,
                    replaceExistingActiveAssignments = true
                )
            ) as TaskMutationResult.Success
            assertEquals(1, reassigned.task.assignees.count { it.status == TaskAssigneeStatus.REMOVED && it.userId == h.productionEmpId })
            assertEquals(1, reassigned.task.assignees.count { it.status == TaskAssigneeStatus.ACTIVE && it.userId == h.cashierEmpId })

            // Remove assignee & complete task
            val removed = h.taskRepo.removeAssignee(RemoveTaskAssigneeRequest(created.task.id, h.cashierEmpId)) as TaskMutationResult.Success
            assertEquals(0, removed.task.assignees.count { it.status == TaskAssigneeStatus.ACTIVE })
            val completed = h.taskRepo.changeTaskStatus(ChangeTaskStatusRequest(created.task.id, ProductionTaskStatus.COMPLETED)) as TaskMutationResult.Success
            assertEquals(ProductionTaskStatus.COMPLETED, completed.task.status)
        }
    }
}

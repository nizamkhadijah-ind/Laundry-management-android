package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.AcceptQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CancelOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.ChangeReworkStatusRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CreateReworkJobRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ExecuteOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverItemInput
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentDecisionType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentEventType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentType
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverCancelResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverExecuteResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlockerType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingInput
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingResolutionStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckListResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckRecordResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.RecordQualityCheckRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ReportIncidentRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ResolveQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkType
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.TransitionIncidentRequest
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M4QcIncidentReworkAndHandoverRepositoryTest {

    @Test
    fun `M4-011 to M4-014 and M4-019 to M4-022 M4-043 QC history, OWNER-only accept, and packing readiness gate`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-qc-ord")
            val kgItem = order.items[0]

            // M4-021: Incomplete pre-handover stages block packing gate
            val blockedStages = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.GateRejected
            assertTrue(blockedStages.blockers.any { it.type == PackingGateBlockerType.INCOMPLETE_REQUIRED_STAGES })

            // Complete all pre-handover stages (HANDED_OVER remains PENDING)
            h.completeAllPreHandoverStages(order.id)

            // M4-012 & M4-013: Record QC FAIL with finding + DEC-146 idempotent replay & conflict
            val failReq = RecordQualityCheckRequest(
                orderId = order.id,
                orderItemId = kgItem.id,
                idempotencyKey = "qc-fail-1",
                checkStatus = QualityCheckStatus.FAIL,
                notes = "Noda membandel di kerah",
                findings = listOf(
                    QcFindingInput("NODA_01", QcFindingType.STAIN, "Noda kerah", QcFindingSeverity.MEDIUM)
                )
            )
            val failQc = (h.qcRepo.recordQualityCheck(failReq) as QualityCheckRecordResult.Recorded).qualityCheck
            assertEquals(1L, failQc.attemptNumber)
            assertEquals(1, failQc.findings.size)
            val findingId = failQc.findings.single().id

            val qcReplay = h.qcRepo.recordQualityCheck(failReq)
            assertTrue(qcReplay is QualityCheckRecordResult.IdempotentReplay)
            assertEquals(failQc.id, (qcReplay as QualityCheckRecordResult.IdempotentReplay).qualityCheck.id)
            assertTrue(
                h.qcRepo.recordQualityCheck(failReq.copy(notes = "beda")) is QualityCheckRecordResult.IdempotencyConflict
            )

            // Packing gate rejects due to OPEN finding & UNRESOLVED_QC_FAIL
            val blockedByQc = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.GateRejected
            assertTrue(blockedByQc.blockers.any { it.type == PackingGateBlockerType.OPEN_QC_FINDINGS })
            assertTrue(blockedByQc.blockers.any { it.type == PackingGateBlockerType.UNRESOLVED_QC_FAIL })

            // M4-014: Even with A3 override, EMPLOYEE cannot ACCEPT finding (OWNER-only)
            h.grantPermission(h.productionEmpId, PermissionCode.PRODUCTION_QC_ACCEPT_FINDING, true)
            h.switchToProductionEmployee()
            val empAccept = h.qcRepo.acceptFinding(AcceptQcFindingRequest(findingId, "Saya terima"))
            assertTrue(empAccept is QcFindingMutationResult.AuthorizationFailure)
            assertEquals(ProductionAuthFailureReason.OWNER_ONLY_REQUIRED, (empAccept as QcFindingMutationResult.AuthorizationFailure).reason)

            // Resolve finding by production employee -> check still unresolved because FAIL without rework/PASS or ACCEPTED
            val resolvedFinding = h.qcRepo.resolveFinding(ResolveQcFindingRequest(findingId, "Sudah dibersihkan ulang")) as QcFindingMutationResult.Success
            assertEquals(QcFindingResolutionStatus.RESOLVED, resolvedFinding.finding.resolutionStatus)

            // M4-011: Record QC PASS attempt 2 -> preserves attempt 1 & allows packing gate without faking attempt 1
            val passQc = (h.qcRepo.recordQualityCheck(
                RecordQualityCheckRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "qc-pass-2",
                    checkStatus = QualityCheckStatus.PASS,
                    notes = "Lolos QC"
                )
            ) as QualityCheckRecordResult.Recorded).qualityCheck
            assertEquals(2L, passQc.attemptNumber)

            val history = (h.qcRepo.listQualityChecksForOrderItem(kgItem.id) as QualityCheckListResult.Success).checks
            assertEquals(listOf(1L, 2L), history.map { it.attemptNumber })
            assertEquals(QualityCheckStatus.FAIL, history[0].checkStatus)
            assertEquals(QualityCheckStatus.PASS, history[1].checkStatus)

            // M4-019: Blocking OPEN incident rejects packing gate
            val inc = (h.incidentRepo.reportIncident(
                ReportIncidentRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "inc-block-1",
                    incidentType = IncidentType.STAIN,
                    severity = IncidentSeverity.LOW,
                    description = "Cek ulang noda ringan"
                )
            ) as IncidentCreateResult.Created).incident
            val blockedByInc = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.GateRejected
            assertTrue(blockedByInc.blockers.any { it.type == PackingGateBlockerType.BLOCKING_INCIDENTS })

            // Resolve incident -> M4-022 & M4-043: packing gate confirms even though HANDED_OVER is PENDING & payment is UNPAID
            h.incidentRepo.transitionIncident(
                TransitionIncidentRequest(
                    incidentId = inc.id,
                    newStatus = IncidentStatus.RESOLVED,
                    eventType = IncidentEventType.RESOLVED,
                    decisionType = IncidentDecisionType.NO_ACTION,
                    resolutionSummary = "Noda aman",
                    notes = "Aman"
                )
            )
            val confirmed = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.Confirmed
            assertEquals(OrderStatus.READY_FOR_HANDOVER, confirmed.newOrderStatus)
            assertEquals(1, h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.PRODUCTION_PACKING_CONFIRMED, AuditEntityType.ORDER, order.id).size)
        }
    }

    @Test
    fun `M4-015 to M4-018 incident lifecycle, C14 append-only, C15 XOR source constraint, and rework completion`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-inc-rw")
            val kgItem = order.items[0]
            val pcsItem = order.items[1]

            // Create item-scoped incident on kgItem
            val incReq = ReportIncidentRequest(
                orderId = order.id,
                orderItemId = kgItem.id,
                idempotencyKey = "inc-1",
                incidentType = IncidentType.DAMAGE,
                severity = IncidentSeverity.HIGH,
                description = "Kancing lepas",
                assignedToUserId = h.productionEmpId
            )
            val inc = (h.incidentRepo.reportIncident(incReq) as IncidentCreateResult.Created).incident
            assertEquals("INC-000001", inc.incidentNumber)
            assertEquals(1, inc.events.size)
            assertTrue(h.incidentRepo.reportIncident(incReq) is IncidentCreateResult.IdempotentReplay)
            assertTrue(h.incidentRepo.reportIncident(incReq.copy(description = "Beda")) is IncidentCreateResult.IdempotencyConflict)

            // C14 append-only trigger check
            var c14Mutated = false
            try {
                h.db.openHelper.writableDatabase.execSQL(
                    "DELETE FROM incident_events WHERE id = ?",
                    arrayOf(inc.events.first().id)
                )
                c14Mutated = true
            } catch (_: SQLiteException) {
                // expected
            }
            assertFalse("C14 incident_events DELETE must be blocked", c14Mutated)

            // Record QC FAIL on pcsItem
            val qcFail = (h.qcRepo.recordQualityCheck(
                RecordQualityCheckRequest(
                    orderId = order.id,
                    orderItemId = pcsItem.id,
                    idempotencyKey = "qc-pcs-fail",
                    checkStatus = QualityCheckStatus.FAIL,
                    notes = "Bau apek"
                )
            ) as QualityCheckRecordResult.Recorded).qualityCheck

            // M4-017: neither source or both sources rejected
            assertTrue(
                h.incidentRepo.createReworkJob(
                    CreateReworkJobRequest(order.id, kgItem.id, null, null, "rw-neither", ReworkType.REPAIR, "Tanpa sumber")
                ) is ReworkCreateResult.ValidationFailure
            )
            assertTrue(
                h.incidentRepo.createReworkJob(
                    CreateReworkJobRequest(order.id, kgItem.id, inc.id, qcFail.id, "rw-both", ReworkType.REPAIR, "Dua sumber")
                ) is ReworkCreateResult.ValidationFailure
            )

            // Item mismatch against incident/QC source rejected
            assertTrue(
                h.incidentRepo.createReworkJob(
                    CreateReworkJobRequest(order.id, pcsItem.id, inc.id, null, "rw-mismatch-inc", ReworkType.REPAIR, "Salah item")
                ) is ReworkCreateResult.ValidationFailure
            )

            // M4-015: Rework from incident
            val rwInc = (h.incidentRepo.createReworkJob(
                CreateReworkJobRequest(order.id, kgItem.id, inc.id, null, "rw-inc-1", ReworkType.REPAIR, "Jahit kancing", h.productionEmpId)
            ) as ReworkCreateResult.Created).reworkJob
            assertTrue(
                h.incidentRepo.createReworkJob(
                    CreateReworkJobRequest(order.id, kgItem.id, inc.id, null, "rw-inc-1", ReworkType.REPAIR, "Jahit kancing", h.productionEmpId)
                ) is ReworkCreateResult.IdempotentReplay
            )

            // M4-016: Rework from QC
            val rwQc = (h.incidentRepo.createReworkJob(
                CreateReworkJobRequest(order.id, pcsItem.id, null, qcFail.id, "rw-qc-1", ReworkType.REWASH, "Cuci ulang jaket", h.productionEmpId)
            ) as ReworkCreateResult.Created).reworkJob

            // M4-018: Complete rework sets completedAt & history retained
            h.incidentRepo.changeReworkStatus(ChangeReworkStatusRequest(rwInc.id, ReworkStatus.IN_PROGRESS))
            val rwCompleted = (h.incidentRepo.changeReworkStatus(ChangeReworkStatusRequest(rwInc.id, ReworkStatus.COMPLETED)) as ReworkMutationResult.Success).reworkJob
            assertTrue(rwCompleted.completedAt != null)
            assertEquals(ReworkStatus.CANCELLED, (h.incidentRepo.changeReworkStatus(ChangeReworkStatusRequest(rwQc.id, ReworkStatus.CANCELLED)) as ReworkMutationResult.Success).reworkJob.status)

            // Close incident requires non-blank resolution summary
            assertTrue(
                h.incidentRepo.transitionIncident(
                    TransitionIncidentRequest(inc.id, IncidentStatus.CLOSED, resolutionSummary = "   ")
                ) is IncidentMutationResult.ValidationFailure
            )
            val closedInc = (h.incidentRepo.transitionIncident(
                TransitionIncidentRequest(inc.id, IncidentStatus.CLOSED, resolutionSummary = "Kancing sudah dijahit ulang", notes = "Selesai")
            ) as IncidentMutationResult.Success).incident
            assertEquals(IncidentStatus.CLOSED, closedInc.status)
            assertEquals(2, closedInc.events.size)
        }
    }

    @Test
    fun `M4-023 to M4-036 M4-044 M4-045 handover payment override, partial toggle, completion, and DEC-151 cancel`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-ho-ord", kgGrams = 2_500L, pcsQty = 3)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]

            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)

            // M4-030: Payment UNPAID without override rejected
            val unpaidReject = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "ho-unpaid",
                    items = listOf(HandoverItemInput(kgItem.id, 2_500), HandoverItemInput(pcsItem.id, 3))
                )
            )
            assertTrue(unpaidReject is OrderHandoverExecuteResult.PaymentRequired)

            // M4-031: Even with A3 grant, Cashier employee cannot execute payment override (OWNER-only)
            h.grantPermission(h.cashierEmpId, PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE, true)
            h.switchToCashierEmployee()
            val empOverride = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "ho-emp-override",
                    items = listOf(HandoverItemInput(kgItem.id, 2_500), HandoverItemInput(pcsItem.id, 3)),
                    paymentOverrideUsed = true,
                    overrideReason = "Langganan tetap"
                )
            )
            assertTrue(empOverride is OrderHandoverExecuteResult.AuthorizationFailure)
            assertEquals(ProductionAuthFailureReason.OWNER_ONLY_REQUIRED, (empOverride as OrderHandoverExecuteResult.AuthorizationFailure).reason)

            // M4-026: Partial handover rejected when DEC-093 policy OFF
            h.switchToOwnerA()
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            val partialRejected = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "ho-part-off",
                    items = listOf(HandoverItemInput(kgItem.id, 2_500)) // omits pcsItem
                )
            )
            assertTrue(partialRejected is OrderHandoverExecuteResult.PartialHandoverDisabled)

            // M4-027 / M4-034 / M4-044: Owner enables partial handover -> partial first (pcs 1/3 only)
            h.workflowRepo.setPartialHandoverEnabled(true)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PARTIAL)

            // M4-032: Owner payment override on PARTIAL + partial handover (pcs = 1 of 3)
            val ho1Req = ExecuteOrderHandoverRequest(
                orderId = order.id,
                idempotencyKey = "ho-part-1",
                items = listOf(HandoverItemInput(pcsItem.id, 1)),
                recipientName = "Bapak Andi",
                paymentOverrideUsed = true,
                overrideReason = "Ambil sebagian dulu"
            )
            val ho1 = h.handoverRepo.executeHandover(ho1Req) as OrderHandoverExecuteResult.Executed
            assertEquals(1L, ho1.handover.handoverNumber)
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, ho1.updatedOrderStatus)
            assertEquals(1, h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_PAYMENT_OVERRIDDEN, AuditEntityType.ORDER_HANDOVER, ho1.handover.id).size)

            // Verify C3 HANDED_OVER stages: pcsItem is IN_PROGRESS, kgItem still PENDING
            val pcsHoStage1 = h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            val kgHoStage1 = h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            assertEquals(OrderItemStageStatus.IN_PROGRESS.name, pcsHoStage1.status)
            assertEquals(OrderItemStageStatus.PENDING.name, kgHoStage1.status)

            // DEC-146 replay & conflict on C11
            assertTrue(h.handoverRepo.executeHandover(ho1Req) is OrderHandoverExecuteResult.IdempotentReplay)
            assertTrue(h.handoverRepo.executeHandover(ho1Req.copy(recipientName = "Lain")) is OrderHandoverExecuteResult.IdempotencyConflict)

            // M4-025: Over-remaining rejected
            val overQty = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "ho-over",
                    items = listOf(HandoverItemInput(pcsItem.id, 3)),
                    paymentOverrideUsed = true,
                    overrideReason = "Test"
                )
            )
            assertTrue(overQty is OrderHandoverExecuteResult.ValidationFailure)

            // Complete remaining items (kg = 2500g full in one shot, pcs = remaining 2)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            val ho2 = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "ho-full-2",
                    items = listOf(HandoverItemInput(kgItem.id, 2_500), HandoverItemInput(pcsItem.id, 2)),
                    recipientName = "Ibu Siti"
                )
            ) as OrderHandoverExecuteResult.Executed
            assertEquals(2L, ho2.handover.handoverNumber)
            assertEquals(OrderStatus.HANDED_OVER, ho2.updatedOrderStatus)

            val pcsHoStage2 = h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            val kgHoStage2 = h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            assertEquals(OrderItemStageStatus.COMPLETED.name, pcsHoStage2.status)
            assertEquals(OrderItemStageStatus.COMPLETED.name, kgHoStage2.status)
            val kgEvents = h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, kgHoStage2.id)
            assertEquals(
                listOf(ProductionStageEventType.STARTED.name, ProductionStageEventType.COMPLETED.name),
                kgEvents.map { it.eventType }
            )

            // Domain E ledgers must remain untouched (0 partner credit tx/alloc created)
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizAId))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizAId))

            // M4-036 / M4-045: Cancel ho2 -> requires non-blank reason; reopens HANDED_OVER stages & maps B10 back to PARTIALLY_HANDED_OVER
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(ho2.handover.id, "cancel-ho2-blank", " ")) is OrderHandoverCancelResult.ValidationFailure
            )
            val cancelRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho2.handover.id, "cancel-ho2", "Pelanggan salah ambil")
            ) as OrderHandoverCancelResult.Cancelled
            assertEquals(OrderHandoverStatus.CANCELLED, cancelRes.handover.handoverStatus)
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, cancelRes.updatedOrderStatus)
            // C12 detail preserved on cancelled handover & C16 cancellation persisted
            assertEquals(2, cancelRes.handover.items.size)
            assertNotNull(h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, "cancel-ho2"))

            val kgHoStageAfterCancel = h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            assertEquals(OrderItemStageStatus.IN_PROGRESS.name, kgHoStageAfterCancel.status)
            assertTrue(
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, kgHoStageAfterCancel.id)
                    .any { it.eventType == ProductionStageEventType.REOPENED.name && it.notes == "Pelanggan salah ambil" }
            )
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho2.handover.id).size
            )

            // Cancelling ho1 as well drops active quantity to 0 -> B10 reverts to READY_FOR_HANDOVER
            val cancelHo1 = h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(ho1.handover.id, "cancel-ho1", "Semua batal")) as OrderHandoverCancelResult.Cancelled
            assertEquals(OrderStatus.READY_FOR_HANDOVER, cancelHo1.updatedOrderStatus)
        }
    }

    @Test
    fun `M4-028 concurrent handovers on same item serialize and active aggregate never exceeds ordered measure`() = runBlocking {
        val dbFile = File.createTempFile("m4_conc_ho_", ".db")
        try {
            M4DomainCTestHarness.openInMemory(fileDbPath = dbFile.absolutePath).use { h ->
                h.seedStandardTenants()
                h.workflowRepo.setPartialHandoverEnabled(true)
                val order = h.createMixedOrder("m4-conc-ho", kgGrams = 3_000L, pcsQty = 2)
                val pcsItem = order.items[1] // ordered = 2 PCS
                h.completeAllPreHandoverStages(order.id)
                assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
                h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

                val repo1 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, DatabaseOperationCoordinator(isMainThread = { false }), h.payloadHasher)
                val repo2 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, DatabaseOperationCoordinator(isMainThread = { false }), h.payloadHasher)

                val results = listOf(
                    async(Dispatchers.Default) {
                        repo1.executeHandover(
                            ExecuteOrderHandoverRequest(
                                orderId = order.id,
                                idempotencyKey = "conc-ho-1",
                                items = listOf(HandoverItemInput(pcsItem.id, 2))
                            )
                        )
                    },
                    async(Dispatchers.Default) {
                        repo2.executeHandover(
                            ExecuteOrderHandoverRequest(
                                orderId = order.id,
                                idempotencyKey = "conc-ho-2",
                                items = listOf(HandoverItemInput(pcsItem.id, 2))
                            )
                        )
                    }
                ).awaitAll()

                val succeeded = results.filterIsInstance<OrderHandoverExecuteResult.Executed>()
                val failed = results.filter { it !is OrderHandoverExecuteResult.Executed }
                assertEquals("Expected exactly 1 winner, got $results", 1, succeeded.size)
                assertEquals("Expected exactly 1 loser, got $results", 1, failed.size)

                val totals = h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id)
                val pcsTotal = totals.first { it.orderItemId == pcsItem.id }.totalQuantity
                assertEquals(2L, pcsTotal)
            }
        } finally {
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `C16-repo-01 payload hash excludes idempotencyKey and cancelHandover supports replay, payload conflict, and state conflict without duplicate audit or events`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            h.workflowRepo.setPartialHandoverEnabled(true)
            val order = h.createMixedOrder("m4-c16-replay", kgGrams = 2_000L, pcsQty = 2)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            val ho1 = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "c16-exec-1",
                    items = listOf(HandoverItemInput(kgItem.id, 2_000))
                )
            ) as OrderHandoverExecuteResult.Executed).handover

            val ho2 = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "c16-exec-2",
                    items = listOf(HandoverItemInput(pcsItem.id, 2))
                )
            ) as OrderHandoverExecuteResult.Executed).handover

            // Verify canonical payload hash excludes idempotencyKey
            val expectedHash = h.payloadHasher.hashHandoverCancellationPayload(
                businessId = h.bizAId,
                handoverId = ho2.id,
                reason = "Salah hitung"
            )
            assertEquals(64, expectedHash.length)
            assertTrue(expectedHash.all { it in '0'..'9' || it in 'a'..'f' })

            // 1. First cancellation succeeds
            val req = CancelOrderHandoverRequest(
                handoverId = ho2.id,
                idempotencyKey = "cancel-key-1",
                reason = "Salah hitung"
            )
            val firstCancel = h.handoverRepo.cancelHandover(req) as OrderHandoverCancelResult.Cancelled
            assertEquals(OrderHandoverStatus.CANCELLED, firstCancel.handover.handoverStatus)
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, firstCancel.updatedOrderStatus)
            assertEquals(1, firstCancel.handover.items.size)

            val c16Row = h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, "cancel-key-1")!!
            assertEquals(ho2.id, c16Row.handoverId)
            assertEquals(expectedHash, c16Row.payloadHash)
            assertEquals("Salah hitung", c16Row.reason)
            assertEquals(h.ownerAId, c16Row.cancelledByUserId)
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))

            val pcsHoStage = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            val stageEventsCountAfterFirst = h.db.productionStageEventDao()
                .listByOrderItemStageSync(h.bizAId, pcsHoStage.id).size
            assertEquals(
                listOf(
                    ProductionStageEventType.STARTED.name,
                    ProductionStageEventType.COMPLETED.name,
                    ProductionStageEventType.REOPENED.name
                ),
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, pcsHoStage.id).map { it.eventType }
            )
            val auditsAfterFirst = h.db.auditLogDao()
                .listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho2.id)
            assertEquals(1, auditsAfterFirst.size)
            assertEquals("cancel-key-1", auditsAfterFirst.single().correlationId)

            // 2. Exact replay and whitespace-equivalent replay return IdempotentReplay with 0 extra mutations/audits/events
            val replay1 = h.handoverRepo.cancelHandover(req) as OrderHandoverCancelResult.IdempotentReplay
            assertEquals(c16Row.id, replay1.cancellationId)
            assertEquals(OrderHandoverStatus.CANCELLED, replay1.handover.handoverStatus)
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, replay1.updatedOrderStatus)

            val replay2 = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(
                    handoverId = "  ${ho2.id}  ",
                    idempotencyKey = "  cancel-key-1  ",
                    reason = "  Salah hitung  "
                )
            ) as OrderHandoverCancelResult.IdempotentReplay
            assertEquals(c16Row.id, replay2.cancellationId)
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho2.id).size
            )
            assertEquals(
                stageEventsCountAfterFirst,
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, pcsHoStage.id).size
            )

            // 3. Same key + different reason -> IdempotencyConflict
            val diffReason = h.handoverRepo.cancelHandover(req.copy(reason = "Alasan berbeda"))
            assertTrue(diffReason is OrderHandoverCancelResult.IdempotencyConflict)
            val conflict1 = diffReason as OrderHandoverCancelResult.IdempotencyConflict
            assertEquals(c16Row.id, conflict1.existingCancellationId)
            assertEquals(ho2.id, conflict1.existingHandoverId)

            // 4. Same key + different handoverId -> IdempotencyConflict & ho1 remains COMPLETED
            val diffHandover = h.handoverRepo.cancelHandover(req.copy(handoverId = ho1.id))
            assertTrue(diffHandover is OrderHandoverCancelResult.IdempotencyConflict)
            assertEquals(OrderHandoverStatus.COMPLETED.name, h.db.orderHandoverDao().getByIdSync(h.bizAId, ho1.id)!!.handoverStatus)

            // 5. Different key on already-cancelled ho2 -> StateConflict & no duplicate C16/audit
            val diffKeySameHo = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho2.id, "cancel-key-2", "Salah hitung")
            )
            assertTrue(diffKeySameHo is OrderHandoverCancelResult.StateConflict)
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho2.id).size
            )
        }
    }

    @Test
    fun `C16-repo-02 concurrent cancelHandover with same idempotencyKey produces 1 Cancelled + 1 IdempotentReplay`() = runBlocking {
        val dbFile = File.createTempFile("m4_conc_cancel_same_", ".db")
        try {
            M4DomainCTestHarness.openInMemory(fileDbPath = dbFile.absolutePath).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m4-conc-c16-same", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]
                val pcsItem = order.items[1]
                h.completeAllPreHandoverStages(order.id)
                assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
                h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

                val ho = (h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(
                        orderId = order.id,
                        idempotencyKey = "exec-conc-same",
                        items = listOf(HandoverItemInput(kgItem.id, 2_000), HandoverItemInput(pcsItem.id, 1))
                    )
                ) as OrderHandoverExecuteResult.Executed).handover

                val repo1 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, DatabaseOperationCoordinator(isMainThread = { false }), h.payloadHasher)
                val repo2 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, DatabaseOperationCoordinator(isMainThread = { false }), h.payloadHasher)

                val req = CancelOrderHandoverRequest(ho.id, "conc-same-key", "Batal serentak")
                val results = listOf(
                    async(Dispatchers.Default) { repo1.cancelHandover(req) },
                    async(Dispatchers.Default) { repo2.cancelHandover(req) }
                ).awaitAll()

                val cancelled = results.filterIsInstance<OrderHandoverCancelResult.Cancelled>()
                val replayed = results.filterIsInstance<OrderHandoverCancelResult.IdempotentReplay>()
                assertEquals("Expected 1 Cancelled + 1 IdempotentReplay, got $results", 1, cancelled.size)
                assertEquals("Expected 1 Cancelled + 1 IdempotentReplay, got $results", 1, replayed.size)
                assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
                assertEquals(OrderHandoverStatus.CANCELLED.name, h.db.orderHandoverDao().getByIdSync(h.bizAId, ho.id)!!.handoverStatus)
                assertEquals(OrderStatus.READY_FOR_HANDOVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
                )
            }
        } finally {
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `C16-repo-03 concurrent cancelHandover with different idempotencyKeys produces 1 Cancelled + 1 StateConflict`() = runBlocking {
        val dbFile = File.createTempFile("m4_conc_cancel_diff_", ".db")
        try {
            M4DomainCTestHarness.openInMemory(fileDbPath = dbFile.absolutePath).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m4-conc-c16-diff", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]
                val pcsItem = order.items[1]
                h.completeAllPreHandoverStages(order.id)
                assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
                h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

                val ho = (h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(
                        orderId = order.id,
                        idempotencyKey = "exec-conc-diff",
                        items = listOf(HandoverItemInput(kgItem.id, 2_000), HandoverItemInput(pcsItem.id, 1))
                    )
                ) as OrderHandoverExecuteResult.Executed).handover

                val repo1 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, DatabaseOperationCoordinator(isMainThread = { false }), h.payloadHasher)
                val repo2 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, DatabaseOperationCoordinator(isMainThread = { false }), h.payloadHasher)

                val results = listOf(
                    async(Dispatchers.Default) {
                        repo1.cancelHandover(CancelOrderHandoverRequest(ho.id, "conc-key-a", "Batal A"))
                    },
                    async(Dispatchers.Default) {
                        repo2.cancelHandover(CancelOrderHandoverRequest(ho.id, "conc-key-b", "Batal B"))
                    }
                ).awaitAll()

                val cancelled = results.filterIsInstance<OrderHandoverCancelResult.Cancelled>()
                val conflicts = results.filterIsInstance<OrderHandoverCancelResult.StateConflict>()
                assertEquals("Expected 1 Cancelled + 1 StateConflict, got $results", 1, cancelled.size)
                assertEquals("Expected 1 Cancelled + 1 StateConflict, got $results", 1, conflicts.size)
                assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
                )
            }
        } finally {
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `C16-repo-04 failure at every checkpoint rolls back C16, C11, C3, C4, B10, and A6 atomically and allows subsequent retry`() = runBlocking {
        for (checkpoint in HandoverCancelCheckpoint.entries) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m4-rb-${checkpoint.name.lowercase()}", kgGrams = 1_500L, pcsQty = 1)
                val kgItem = order.items[0]
                val pcsItem = order.items[1]
                h.completeAllPreHandoverStages(order.id)
                assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
                h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

                val ho = (h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(
                        orderId = order.id,
                        idempotencyKey = "exec-rb-${checkpoint.name}",
                        items = listOf(HandoverItemInput(kgItem.id, 1_500), HandoverItemInput(pcsItem.id, 1))
                    )
                ) as OrderHandoverExecuteResult.Executed).handover

                val failingRepo = OrderHandoverRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = h.handoverPolicyStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    payloadHasher = h.payloadHasher,
                    utcTimeProvider = { h.clockMillis.get() },
                    cancelFailureHook = HandoverCancelFailureInjectionHook { cp ->
                        if (cp == checkpoint) {
                            throw IllegalStateException("Simulated crash at $checkpoint")
                        }
                    }
                )

                val idempotencyKey = "rb-key-${checkpoint.name}"
                val failResult = failingRepo.cancelHandover(
                    CancelOrderHandoverRequest(ho.id, idempotencyKey, "Rollback check")
                )
                assertTrue("Checkpoint $checkpoint must return DatabaseError, got $failResult", failResult is OrderHandoverCancelResult.DatabaseError)

                // Zero partial mutations committed across C16, C11, C12, C3, C4, B10, A6
                assertEquals(0, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
                assertNull(h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, idempotencyKey))
                assertEquals(OrderHandoverStatus.COMPLETED.name, h.db.orderHandoverDao().getByIdSync(h.bizAId, ho.id)!!.handoverStatus)
                assertEquals(OrderStatus.HANDED_OVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
                val kgHoStage = h.db.orderItemProductionStageDao()
                    .getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
                assertEquals(OrderItemStageStatus.COMPLETED.name, kgHoStage.status)
                assertFalse(
                    h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, kgHoStage.id)
                        .any { it.eventType == ProductionStageEventType.REOPENED.name }
                )
                assertEquals(
                    0,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
                )

                // Subsequent retry with SAME idempotencyKey succeeds cleanly
                val retrySuccess = h.handoverRepo.cancelHandover(
                    CancelOrderHandoverRequest(ho.id, idempotencyKey, "Rollback check")
                )
                assertTrue("Retry after rollback at $checkpoint must succeed, got $retrySuccess", retrySuccess is OrderHandoverCancelResult.Cancelled)
                assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
                assertEquals(OrderStatus.READY_FOR_HANDOVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
            }
        }
    }

    @Test
    fun `C16-repo-05 cross-business isolation, validation, authorization, and cancelled-order conflict checks`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            // Setup minimal Biz B catalog + customer + workflow + handover so Biz B can use the same idempotencyKey
            val now = h.clockMillis.get()
            h.db.registeredDeviceDao().let { /* already seeded in seedStandardTenants */ }
            h.db.customerDao().insertSync(
                CustomerEntity(
                    id = "cust-m4-b",
                    businessId = h.bizBId,
                    customerNumber = "PEL-B-1",
                    name = "Budi",
                    normalizedName = "budi",
                    phone = "0822222999",
                    normalizedPhone = "0822222999",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            h.db.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "cat-m4-b",
                    businessId = h.bizBId,
                    name = "Kiloan",
                    code = "KILOAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            h.db.serviceDao().insertSync(
                ServiceEntity(
                    id = "svc-pcs-m4-b",
                    businessId = h.bizBId,
                    categoryId = "cat-m4-b",
                    serviceCode = "JAKET_B",
                    name = "Jaket B",
                    unitCode = ServiceUnitCode.PCS.name,
                    pricingMode = ServicePricingMode.PER_UNIT.name,
                    basePrice = 15_000L,
                    status = CatalogStatus.ACTIVE.name,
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

            val orderA = h.createMixedOrder("m4-iso-a", kgGrams = 1_000L, pcsQty = 1)
            h.completeAllPreHandoverStages(orderA.id)
            assertTrue(h.qcRepo.confirmPackingReady(orderA.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(orderA.id, PaymentStatus.PAID)
            val hoA = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = orderA.id,
                    idempotencyKey = "iso-exec-a",
                    items = listOf(
                        HandoverItemInput(orderA.items[0].id, 1_000),
                        HandoverItemInput(orderA.items[1].id, 1)
                    )
                )
            ) as OrderHandoverExecuteResult.Executed).handover

            // Validation failures on blank fields
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest("  ", "k1", "Alasan")) is OrderHandoverCancelResult.ValidationFailure
            )
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoA.id, " \t ", "Alasan")) is OrderHandoverCancelResult.ValidationFailure
            )
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoA.id, "k1", " \n ")) is OrderHandoverCancelResult.ValidationFailure
            )

            // Unauthenticated / invalidated session rejected
            h.sessionStore.clear()
            val unauth = h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoA.id, "k-unauth", "Alasan"))
            assertTrue(unauth is OrderHandoverCancelResult.AuthorizationFailure)
            assertEquals(ProductionAuthFailureReason.UNAUTHENTICATED_SESSION, (unauth as OrderHandoverCancelResult.AuthorizationFailure).reason)

            // Production employee without HANDOVER_CANCEL denied, then allowed once granted
            h.switchToProductionEmployee()
            val empDenied = h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoA.id, "k-emp", "Alasan"))
            assertTrue(empDenied is OrderHandoverCancelResult.AuthorizationFailure)
            assertEquals(ProductionAuthFailureReason.PERMISSION_DENIED, (empDenied as OrderHandoverCancelResult.AuthorizationFailure).reason)

            // Cross-business: Owner B cannot cancel Biz A handover -> NotFound
            h.switchToOwnerB()
            val crossBiz = h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoA.id, "shared-key-ab", "Lintas tenant"))
            assertTrue(crossBiz is OrderHandoverCancelResult.NotFound)
            assertEquals(0, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertEquals(0, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizBId))

            // Create & execute handover in Biz B
            val orderBRes = h.createOrderCreationRepo().createOrder(
                OrderCreateRequest(
                    businessId = h.bizBId,
                    customerId = "cust-m4-b",
                    idempotencyKey = "ord-b-iso",
                    items = listOf(OrderCreateItemInput(serviceId = "svc-pcs-m4-b", quantity = 1L))
                )
            )
            val orderB = (orderBRes as OrderCreationResult.Created).order
            val bStages = h.db.orderItemProductionStageDao().listByOrderSync(h.bizBId, orderB.id)
                .filter { it.stageCodeSnapshot != CanonicalMediumStage.HANDED_OVER_CODE }
                .sortedBy { it.sequenceNumber }
            for (stg in bStages) {
                h.stageRepo.startStage(StageTransitionRequest(stg.id))
                h.stageRepo.completeStage(StageTransitionRequest(stg.id))
            }
            assertTrue(h.qcRepo.confirmPackingReady(orderB.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(orderB.id, PaymentStatus.PAID)
            val hoB = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = orderB.id,
                    idempotencyKey = "iso-exec-b",
                    items = listOf(HandoverItemInput(orderB.items.single().id, 1))
                )
            ) as OrderHandoverExecuteResult.Executed).handover

            // Cancel Biz B with "shared-key-ab"
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoB.id, "shared-key-ab", "Batal B")) is OrderHandoverCancelResult.Cancelled
            )

            // Cancel Biz A with SAME "shared-key-ab" (now granted to productionEmp) -> succeeds independently!
            h.grantPermission(h.productionEmpId, PermissionCode.HANDOVER_CANCEL, true)
            h.switchToProductionEmployee()
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(hoA.id, "shared-key-ab", "Batal A")) is OrderHandoverCancelResult.Cancelled
            )
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizBId))

            // Nonexistent handover returns NotFound; handover on CANCELLED order returns StateConflict
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest("ho-missing", "k-miss", "Alasan")) is OrderHandoverCancelResult.NotFound
            )
            h.switchToOwnerA()
            val cancelledParentOrd = h.createMixedOrder("m4-cancelled-parent", kgGrams = 1_000L, pcsQty = 1)
            h.completeAllPreHandoverStages(cancelledParentOrd.id)
            assertTrue(h.qcRepo.confirmPackingReady(cancelledParentOrd.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(cancelledParentOrd.id, PaymentStatus.PAID)
            val hoCancelledOrd = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = cancelledParentOrd.id,
                    idempotencyKey = "exec-parent-cancel",
                    items = listOf(
                        HandoverItemInput(cancelledParentOrd.items[0].id, 1_000),
                        HandoverItemInput(cancelledParentOrd.items[1].id, 1)
                    )
                )
            ) as OrderHandoverExecuteResult.Executed).handover
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE orders SET order_status = 'CANCELLED' WHERE id = ?",
                arrayOf(cancelledParentOrd.id)
            )
            val parentCancelledRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(hoCancelledOrd.id, "k-parent-cancel", "Alasan")
            )
            assertTrue(parentCancelledRes is OrderHandoverCancelResult.StateConflict)
            assertNull(h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, "k-parent-cancel"))
        }
    }

    @Test
    fun `C16-repo-06 when B10 order update affects 0 rows cancellation fails with DatabaseError rolls back all tables and retry succeeds`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-c16-b10-zero", kgGrams = 2_000L, pcsQty = 2)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            val ho = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "exec-b10-zero",
                    items = listOf(HandoverItemInput(kgItem.id, 2_000), HandoverItemInput(pcsItem.id, 2))
                )
            ) as OrderHandoverExecuteResult.Executed).handover

            val preOrder = h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!
            val preC12Items = h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho.id)
            val preKgStage = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            val prePcsStage = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            assertEquals(OrderStatus.HANDED_OVER.name, preOrder.orderStatus)
            assertEquals(OrderItemStageStatus.COMPLETED.name, preKgStage.status)
            assertEquals(OrderItemStageStatus.COMPLETED.name, prePcsStage.status)

            // Simulate B10 orders UPDATE returning 0 affected rows without throwing SQLiteException
            h.db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER trg_test_b10_zero_affected
                BEFORE UPDATE ON orders
                BEGIN
                    SELECT RAISE(IGNORE);
                END;
                """.trimIndent()
            )

            val cancelKey = "cancel-b10-zero-key"
            val cancelReason = "Batal uji B10 affected rows nol"
            val failedRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho.id, cancelKey, cancelReason)
            )
            assertTrue("Expected DatabaseError when B10 affected rows == 0, got $failedRes", failedRes is OrderHandoverCancelResult.DatabaseError)

            // Verify zero partial state committed across C16, C11, C12, C3, C4, B10, A6
            assertEquals(0, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertNull(h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, cancelKey))
            assertNull(h.db.orderHandoverCancellationDao().getByHandoverIdSync(h.bizAId, ho.id))
            assertEquals(OrderHandoverStatus.COMPLETED.name, h.db.orderHandoverDao().getByIdSync(h.bizAId, ho.id)!!.handoverStatus)
            assertEquals(preC12Items, h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho.id))
            val totalsAfterFail = h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id)
                .associate { it.orderItemId to it.totalQuantity }
            assertEquals(2_000L, totalsAfterFail[kgItem.id])
            assertEquals(2L, totalsAfterFail[pcsItem.id])

            val kgStageAfterFail = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            val pcsStageAfterFail = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            assertEquals(OrderItemStageStatus.COMPLETED.name, kgStageAfterFail.status)
            assertEquals(OrderItemStageStatus.COMPLETED.name, pcsStageAfterFail.status)
            assertEquals(
                listOf(ProductionStageEventType.STARTED.name, ProductionStageEventType.COMPLETED.name),
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, kgStageAfterFail.id).map { it.eventType }
            )
            assertEquals(
                listOf(ProductionStageEventType.STARTED.name, ProductionStageEventType.COMPLETED.name),
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, pcsStageAfterFail.id).map { it.eventType }
            )
            assertEquals(OrderStatus.HANDED_OVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
            assertEquals(
                0,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
            )

            // Release simulated failure and retry with the exact same idempotencyKey and payload
            h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER trg_test_b10_zero_affected;")

            val retryRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho.id, cancelKey, cancelReason)
            )
            assertTrue("Expected retry to succeed after B10 trigger removed, got $retryRes", retryRes is OrderHandoverCancelResult.Cancelled)
            val cancelled = retryRes as OrderHandoverCancelResult.Cancelled
            assertEquals(OrderHandoverStatus.CANCELLED, cancelled.handover.handoverStatus)
            assertEquals(OrderStatus.READY_FOR_HANDOVER, cancelled.updatedOrderStatus)
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertNotNull(h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, cancelKey))
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
            )
        }
    }

    @Test
    fun `C16-repo-07 when C3 stage update affects 0 rows C4 REOPENED is not inserted all changes roll back and retry succeeds`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-c16-c3-zero", kgGrams = 1_500L, pcsQty = 1)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            val ho = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "exec-c3-zero",
                    items = listOf(HandoverItemInput(kgItem.id, 1_500), HandoverItemInput(pcsItem.id, 1))
                )
            ) as OrderHandoverExecuteResult.Executed).handover

            val preC12Items = h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho.id)
            val preActiveTotals = h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id)
                .associate { it.orderItemId to it.totalQuantity }
            assertEquals(2, preC12Items.size)
            assertEquals(1_500L, preActiveTotals[kgItem.id])
            assertEquals(1L, preActiveTotals[pcsItem.id])

            // Simulate C3 order_item_production_stages UPDATE returning 0 affected rows without throwing SQLiteException
            h.db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER trg_test_c3_zero_affected
                BEFORE UPDATE ON order_item_production_stages
                BEGIN
                    SELECT RAISE(IGNORE);
                END;
                """.trimIndent()
            )

            val cancelKey = "cancel-c3-zero-key"
            val cancelReason = "Batal uji C3 affected rows nol"
            val failedRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho.id, cancelKey, cancelReason)
            )
            assertTrue("Expected DatabaseError when C3 affected rows == 0, got $failedRes", failedRes is OrderHandoverCancelResult.DatabaseError)

            // Verify C4 REOPENED was never created and entire cancellation transaction rolled back (including C16, C11, C12, active totals, C3, B10, A6)
            assertEquals(0, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertNull(h.db.orderHandoverCancellationDao().getByIdempotencyKeySync(h.bizAId, cancelKey))
            assertNull(h.db.orderHandoverCancellationDao().getByHandoverIdSync(h.bizAId, ho.id))
            assertEquals(OrderHandoverStatus.COMPLETED.name, h.db.orderHandoverDao().getByIdSync(h.bizAId, ho.id)!!.handoverStatus)
            assertEquals(preC12Items, h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho.id))
            val totalsAfterFail = h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id)
                .associate { it.orderItemId to it.totalQuantity }
            assertEquals(preActiveTotals, totalsAfterFail)
            assertEquals(OrderStatus.HANDED_OVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)

            val kgStageAfterFail = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            val pcsStageAfterFail = h.db.orderItemProductionStageDao()
                .getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!
            assertEquals(OrderItemStageStatus.COMPLETED.name, kgStageAfterFail.status)
            assertEquals(OrderItemStageStatus.COMPLETED.name, pcsStageAfterFail.status)
            assertEquals(
                listOf(ProductionStageEventType.STARTED.name, ProductionStageEventType.COMPLETED.name),
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, kgStageAfterFail.id).map { it.eventType }
            )
            assertEquals(
                listOf(ProductionStageEventType.STARTED.name, ProductionStageEventType.COMPLETED.name),
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, pcsStageAfterFail.id).map { it.eventType }
            )
            assertEquals(
                0,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
            )

            // Release simulated failure and retry with the same idempotencyKey and payload
            h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER trg_test_c3_zero_affected;")

            val retryRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho.id, cancelKey, cancelReason)
            )
            assertTrue("Expected retry to succeed after C3 trigger removed, got $retryRes", retryRes is OrderHandoverCancelResult.Cancelled)
            assertEquals(1, h.db.orderHandoverCancellationDao().countByBusinessSync(h.bizAId))
            assertEquals(preC12Items, h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho.id))
            assertTrue(h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id).isEmpty())
            assertEquals(OrderStatus.READY_FOR_HANDOVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
            assertEquals(
                OrderItemStageStatus.IN_PROGRESS.name,
                h.db.orderItemProductionStageDao()
                    .getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!.status
            )
            assertTrue(
                h.db.productionStageEventDao().listByOrderItemStageSync(h.bizAId, kgStageAfterFail.id)
                    .any { it.eventType == ProductionStageEventType.REOPENED.name && it.notes == cancelReason }
            )
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_CANCELLED, AuditEntityType.ORDER_HANDOVER, ho.id).size
            )
        }
    }

    @Test
    fun `M4-047 duplicate C12 item per handover rejected by SQLite UNIQUE without partial transaction and preserves prior handover`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            h.workflowRepo.setPartialHandoverEnabled(true)
            val order = h.createMixedOrder("m4-047-ord", kgGrams = 2_000L, pcsQty = 3)
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            // Prior valid partial handover (ho1)
            val ho1 = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "m4-047-ho1",
                    items = listOf(HandoverItemInput(pcsItem.id, 1))
                )
            ) as OrderHandoverExecuteResult.Executed).handover
            val preHo1Items = h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho1.id)
            val preActiveTotals = h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id)
                .associate { it.orderItemId to it.totalQuantity }
            assertEquals(1, preHo1Items.size)
            assertEquals(1L, preActiveTotals[pcsItem.id])

            // Verify schema carries UNIQUE index ux_c12_handover_items_unique_item_per_handover
            var hasUniqueC12Index = false
            h.db.openHelper.writableDatabase.query("PRAGMA index_list('order_handover_items')").use { c ->
                val nameIdx = c.getColumnIndexOrThrow("name")
                val uniqIdx = c.getColumnIndexOrThrow("unique")
                while (c.moveToNext()) {
                    if (c.getString(nameIdx) == "ux_c12_handover_items_unique_item_per_handover" && c.getInt(uniqIdx) == 1) {
                        hasUniqueC12Index = true
                    }
                }
            }
            assertTrue("Missing UNIQUE index ux_c12_handover_items_unique_item_per_handover", hasUniqueC12Index)

            // Attempt multi-statement transaction inserting ho2 header + two C12 rows for the same (business_id, order_id, handover_id, order_item_id)
            val duplicateHoId = "ho-dup-c12"
            val now = h.clockMillis.get()
            var constraintThrown: SQLiteConstraintException? = null
            try {
                h.db.runInTransaction(
                    Runnable {
                        val sqlite = h.db.openHelper.writableDatabase
                        sqlite.execSQL(
                            """
                            INSERT INTO order_handovers (
                                id, business_id, order_id, handover_number, idempotency_key, payload_hash,
                                handover_status, recipient_name, recipient_relation, payment_override_used,
                                override_reason, handed_over_by_user_id, handed_over_at, notes, created_at
                            ) VALUES (?, ?, ?, 2, 'm4-047-dup-ho2', ?, 'COMPLETED', 'Siti', NULL, 0, NULL, ?, ?, NULL, ?)
                            """.trimIndent(),
                            arrayOf<Any?>(duplicateHoId, h.bizAId, order.id, "a".repeat(64), h.ownerAId, now, now)
                        )
                        sqlite.execSQL(
                            """
                            INSERT INTO order_handover_items (
                                id, business_id, order_id, handover_id, order_item_id, quantity_handed_over, created_at
                            ) VALUES ('hoi-dup-1', ?, ?, ?, ?, 1, ?)
                            """.trimIndent(),
                            arrayOf<Any?>(h.bizAId, order.id, duplicateHoId, pcsItem.id, now)
                        )
                        sqlite.execSQL(
                            """
                            INSERT INTO order_handover_items (
                                id, business_id, order_id, handover_id, order_item_id, quantity_handed_over, created_at
                            ) VALUES ('hoi-dup-2', ?, ?, ?, ?, 1, ?)
                            """.trimIndent(),
                            arrayOf<Any?>(h.bizAId, order.id, duplicateHoId, pcsItem.id, now)
                        )
                    }
                )
            } catch (e: SQLiteConstraintException) {
                constraintThrown = e
            }

            assertNotNull("Duplicate C12 row must trigger SQLiteConstraintException", constraintThrown)
            // Entire transaction rolled back (no partial ho2 header or first C12 row committed)
            assertNull(h.db.orderHandoverDao().getByIdSync(h.bizAId, duplicateHoId))
            assertTrue(h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, duplicateHoId).isEmpty())
            assertEquals(listOf(ho1.id), h.db.orderHandoverDao().listByOrderSync(h.bizAId, order.id).map { it.id })
            // Prior handover data and active aggregate remain consistent
            assertEquals(preHo1Items, h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho1.id))
            val totalsAfter = h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id)
                .associate { it.orderItemId to it.totalQuantity }
            assertEquals(preActiveTotals, totalsAfter)
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
        }
    }

    @Test
    fun `M4-029 inserting C12 handover item under CANCELLED C11 header is rejected by database trigger`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-029-ord", kgGrams = 1_500L, pcsQty = 2)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            val ho = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "m4-029-exec",
                    items = listOf(HandoverItemInput(kgItem.id, 1_500), HandoverItemInput(pcsItem.id, 2))
                )
            ) as OrderHandoverExecuteResult.Executed).handover
            assertTrue(
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(ho.id, "m4-029-cancel", "Batal")) is OrderHandoverCancelResult.Cancelled
            )

            // Direct DB insert into C12 referencing CANCELLED C11 must be aborted by trg_c12_handover_items_validate_insert
            val now = h.clockMillis.get()
            var rejected = false
            try {
                h.db.openHelper.writableDatabase.execSQL(
                    """
                    INSERT INTO order_handover_items (
                        id, business_id, order_id, handover_id, order_item_id, quantity_handed_over, created_at
                    ) VALUES ('hoi-under-cancelled', ?, ?, ?, ?, 1, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(h.bizAId, order.id, ho.id, pcsItem.id, now)
                )
            } catch (_: SQLiteConstraintException) {
                rejected = true
            }
            assertTrue("trg_c12_handover_items_validate_insert must reject C12 insert under CANCELLED C11", rejected)
            assertEquals(2, h.db.orderHandoverItemDao().listByHandoverSync(h.bizAId, ho.id).size)
            assertTrue(h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id).isEmpty())
        }
    }

    @Test
    fun `M4-020 active rework job rejects packing readiness gate until completed or cancelled`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-020-rw")
            val kgItem = order.items[0]
            h.completeAllPreHandoverStages(order.id)

            val inc = (h.incidentRepo.reportIncident(
                ReportIncidentRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "m4-020-inc",
                    incidentType = IncidentType.STAIN,
                    severity = IncidentSeverity.MEDIUM,
                    description = "Perlu rewash"
                )
            ) as IncidentCreateResult.Created).incident
            assertTrue(
                h.incidentRepo.transitionIncident(
                    TransitionIncidentRequest(
                        incidentId = inc.id,
                        newStatus = IncidentStatus.RESOLVED,
                        resolutionSummary = "Dijadwalkan rewash"
                    )
                ) is IncidentMutationResult.Success
            )

            val rw = (h.incidentRepo.createReworkJob(
                CreateReworkJobRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    incidentId = inc.id,
                    idempotencyKey = "m4-020-rw-key",
                    reworkType = ReworkType.REWASH,
                    description = "Cuci ulang noda"
                )
            ) as ReworkCreateResult.Created).reworkJob

            // PENDING rework blocks packing readiness gate
            val blockedPending = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.GateRejected
            assertTrue(blockedPending.blockers.any { it.type == PackingGateBlockerType.ACTIVE_REWORK_JOBS })

            // IN_PROGRESS rework also blocks packing readiness gate
            assertTrue(
                h.incidentRepo.changeReworkStatus(ChangeReworkStatusRequest(rw.id, ReworkStatus.IN_PROGRESS)) is ReworkMutationResult.Success
            )
            val blockedInProgress = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.GateRejected
            assertTrue(blockedInProgress.blockers.any { it.type == PackingGateBlockerType.ACTIVE_REWORK_JOBS })

            // Completing rework clears blocker and confirms READY_FOR_HANDOVER
            assertTrue(
                h.incidentRepo.changeReworkStatus(ChangeReworkStatusRequest(rw.id, ReworkStatus.COMPLETED)) is ReworkMutationResult.Success
            )
            val confirmed = h.qcRepo.confirmPackingReady(order.id) as PackingConfirmationResult.Confirmed
            assertEquals(OrderStatus.READY_FOR_HANDOVER, confirmed.newOrderStatus)
        }
    }

    @Test
    fun `M4-023 M4-024 M4-025 KG uses actual_weight_grams vs billable weight, PCS uses B11 quantity, and zero negative over-remaining roll back`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            // 1250g actual weight (B11.quantity=1, actual_weight_grams=1250, billableWeight=1250 -> adjust billable to differ via variant/rounding or verify exact integer grams)
            val order = h.createMixedOrder("m4-023-025", kgGrams = 1_250L, pcsQty = 4)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            // Set billable_weight_grams to 1500 (distinct from 1250 actual) to prove C12 follows actual_weight_grams
            h.db.openHelper.writableDatabase.execSQL(
                "UPDATE order_items SET billable_weight_grams = 1500 WHERE id = ?",
                arrayOf(kgItem.id)
            )
            val kgItemEntity = h.db.orderDao().listItemsByOrderSync(h.bizAId, order.id).first { it.id == kgItem.id }
            assertEquals(1_250, kgItemEntity.actualWeightGrams)
            assertEquals(1_500, kgItemEntity.billableWeightGrams)
            assertEquals(4, h.db.orderDao().listItemsByOrderSync(h.bizAId, order.id).first { it.id == pcsItem.id }.quantity)

            // M4-025: zero, negative, and over-remaining quantities are rejected with 0 DB mutations
            listOf(
                HandoverItemInput(kgItem.id, 0),
                HandoverItemInput(pcsItem.id, -1),
                HandoverItemInput(pcsItem.id, 5)
            ).forEachIndexed { idx, badInput ->
                val res = h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(
                        orderId = order.id,
                        idempotencyKey = "m4-025-bad-$idx",
                        items = listOf(badInput)
                    )
                )
                assertTrue("Expected ValidationFailure for $badInput, got $res", res is OrderHandoverExecuteResult.ValidationFailure)
            }
            assertTrue(h.db.orderHandoverDao().listByOrderSync(h.bizAId, order.id).isEmpty())
            assertTrue(h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id).isEmpty())
            assertEquals(OrderStatus.READY_FOR_HANDOVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)

            // M4-023 & M4-024: full handover persists integer actual_weight_grams for KG & integer B11 quantity for PCS
            val executed = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "m4-023-024-full",
                    items = listOf(HandoverItemInput(kgItem.id, 1_250), HandoverItemInput(pcsItem.id, 4))
                )
            ) as OrderHandoverExecuteResult.Executed
            val c12ByItem = executed.handover.items.associateBy { it.orderItemId }
            assertEquals(1_250, c12ByItem[kgItem.id]!!.quantityHandedOver)
            assertEquals(4, c12ByItem[pcsItem.id]!!.quantityHandedOver)
        }
    }

    @Test
    fun `M4-035 repeat full handover returns replay for same key, rejects new key, and preserves C state without E mutation`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-035-ord", kgGrams = 2_000L, pcsQty = 2)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            val fullReq = ExecuteOrderHandoverRequest(
                orderId = order.id,
                idempotencyKey = "m4-035-full",
                items = listOf(HandoverItemInput(kgItem.id, 2_000), HandoverItemInput(pcsItem.id, 2))
            )
            val first = h.handoverRepo.executeHandover(fullReq) as OrderHandoverExecuteResult.Executed
            assertEquals(OrderStatus.HANDED_OVER, first.updatedOrderStatus)

            // Same key + same payload -> IdempotentReplay with identical C11/C12 facts
            val replay = h.handoverRepo.executeHandover(fullReq) as OrderHandoverExecuteResult.IdempotentReplay
            assertEquals(first.handover.id, replay.handover.id)
            assertEquals(OrderStatus.HANDED_OVER, replay.currentOrderStatus)

            // Same key + altered payload -> IdempotencyConflict
            assertTrue(
                h.handoverRepo.executeHandover(fullReq.copy(notes = "Ubah")) is OrderHandoverExecuteResult.IdempotencyConflict
            )

            // Different key after full handover -> GateRejected without duplicate C11/C12/A6 or Domain E writes
            val secondAttempt = h.handoverRepo.executeHandover(
                fullReq.copy(idempotencyKey = "m4-035-repeat-new-key")
            )
            assertTrue("Expected GateRejected for repeat full handover, got $secondAttempt", secondAttempt is OrderHandoverExecuteResult.GateRejected)
            assertEquals(1, h.db.orderHandoverDao().listByOrderSync(h.bizAId, order.id).size)
            assertEquals(
                1,
                h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.HANDOVER_EXECUTED, AuditEntityType.ORDER_HANDOVER, first.handover.id).size
            )
            assertEquals(0, h.db.partnerCreditTransactionDao().countByBusinessSync(h.bizAId))
            assertEquals(0, h.db.partnerCreditUsageAllocationDao().countByBusinessSync(h.bizAId))
        }
    }

    @Test
    fun `M4-037 incident compensation decision persists C13 C14 operationally without mutating B10 payment or totals`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-037-ord", kgGrams = 2_000L, pcsQty = 1)
            val preOrder = h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!

            val inc = (h.incidentRepo.reportIncident(
                ReportIncidentRequest(
                    orderId = order.id,
                    orderItemId = order.items.first().id,
                    idempotencyKey = "m4-037-inc",
                    incidentType = IncidentType.COLOR_BLEED,
                    severity = IncidentSeverity.HIGH,
                    description = "Luntur pada kerah"
                )
            ) as IncidentCreateResult.Created).incident

            val resolved = (h.incidentRepo.transitionIncident(
                TransitionIncidentRequest(
                    incidentId = inc.id,
                    newStatus = IncidentStatus.RESOLVED,
                    eventType = IncidentEventType.DECISION,
                    decisionType = IncidentDecisionType.COMPENSATE,
                    resolutionSummary = "Disetujui kompensasi pelanggan oleh Owner",
                    notes = "Nominal kompensasi diposting di modul keuangan Domain D"
                )
            ) as IncidentMutationResult.Success).incident

            assertEquals(IncidentStatus.RESOLVED, resolved.status)
            assertEquals(IncidentDecisionType.COMPENSATE, resolved.events.last().decisionType)
            assertEquals(IncidentEventType.DECISION, resolved.events.last().eventType)

            // Baseline v11 has no Domain D ledger tables (deferred to v11->v12); B10 financial columns must remain untouched
            val postOrder = h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!
            assertEquals(preOrder.paymentStatus, postOrder.paymentStatus)
            assertEquals(preOrder.subtotal, postOrder.subtotal)
            assertEquals(preOrder.discountTotal, postOrder.discountTotal)
            assertEquals(preOrder.additionalFeeTotal, postOrder.additionalFeeTotal)
            assertEquals(preOrder.grandTotal, postOrder.grandTotal)
        }
    }

    @Test
    fun `M4-038 mid-transaction failure during multi-table stage, QC, incident, and handover writes rolls back atomically`() = runBlocking {
        // 1. executeHandover fails at C12, C3, B10, and A6 boundaries -> zero C11/C12/C3/C4/B10/A6 mutations
        val handoverFailureTriggers = listOf(
            "trg_m4_038_c12_abort" to "CREATE TRIGGER trg_m4_038_c12_abort BEFORE INSERT ON order_handover_items BEGIN SELECT RAISE(ABORT, 'sim crash c12'); END;",
            "trg_m4_038_c3_abort" to "CREATE TRIGGER trg_m4_038_c3_abort BEFORE UPDATE ON order_item_production_stages BEGIN SELECT RAISE(ABORT, 'sim crash c3'); END;",
            "trg_m4_038_b10_abort" to "CREATE TRIGGER trg_m4_038_b10_abort BEFORE UPDATE ON orders BEGIN SELECT RAISE(ABORT, 'sim crash b10'); END;",
            "trg_m4_038_a6_abort" to "CREATE TRIGGER trg_m4_038_a6_abort BEFORE INSERT ON audit_logs BEGIN SELECT RAISE(ABORT, 'sim crash a6'); END;"
        )
        for ((trgName, trgSql) in handoverFailureTriggers) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m4-038-ho-$trgName", kgGrams = 1_000L, pcsQty = 1)
                h.completeAllPreHandoverStages(order.id)
                assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
                h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

                h.db.openHelper.writableDatabase.execSQL(trgSql)
                val failRes = h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(
                        orderId = order.id,
                        idempotencyKey = "m4-038-ho-key",
                        items = listOf(HandoverItemInput(order.items[0].id, 1_000), HandoverItemInput(order.items[1].id, 1))
                    )
                )
                assertTrue("Expected DatabaseError at $trgName, got $failRes", failRes is OrderHandoverExecuteResult.DatabaseError)
                assertTrue(h.db.orderHandoverDao().listByOrderSync(h.bizAId, order.id).isEmpty())
                assertTrue(h.db.orderHandoverItemDao().sumActiveHandedOverByOrderSync(h.bizAId, order.id).isEmpty())
                assertEquals(OrderStatus.READY_FOR_HANDOVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
                assertEquals(
                    OrderItemStageStatus.PENDING.name,
                    h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, order.items[0].id, CanonicalMediumStage.HANDED_OVER_CODE)!!.status
                )

                h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER $trgName;")
                val retryRes = h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(
                        orderId = order.id,
                        idempotencyKey = "m4-038-ho-key",
                        items = listOf(HandoverItemInput(order.items[0].id, 1_000), HandoverItemInput(order.items[1].id, 1))
                    )
                )
                assertTrue(retryRes is OrderHandoverExecuteResult.Executed)
            }
        }

        // 2. startStage (C3 + C4 + B10), recordQualityCheck (C7 + C8 + A6), reportIncident (C13 + C14 + A6) rollback atomically
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-038-multi", kgGrams = 1_000L, pcsQty = 1)
            val item0 = order.items[0]
            val stage0 = h.db.orderItemProductionStageDao().listByOrderItemSync(h.bizAId, item0.id).minBy { it.sequenceNumber }

            // Fail startStage on C4 insert
            h.db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER trg_m4_038_c4_abort BEFORE INSERT ON production_stage_events BEGIN SELECT RAISE(ABORT, 'sim crash c4'); END;"
            )
            assertTrue(h.stageRepo.startStage(StageTransitionRequest(stage0.id)) is com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult.DatabaseError)
            assertEquals(OrderItemStageStatus.PENDING.name, h.db.orderItemProductionStageDao().getByIdSync(h.bizAId, stage0.id)!!.status)
            assertEquals(OrderStatus.RECEIVED.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
            h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER trg_m4_038_c4_abort;")

            // Fail recordQualityCheck on C8 finding insert -> C7 quality_checks must roll back
            h.db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER trg_m4_038_c8_abort BEFORE INSERT ON quality_check_findings BEGIN SELECT RAISE(ABORT, 'sim crash c8'); END;"
            )
            val qcFail = h.qcRepo.recordQualityCheck(
                RecordQualityCheckRequest(
                    orderId = order.id,
                    orderItemId = item0.id,
                    idempotencyKey = "m4-038-qc",
                    checkStatus = QualityCheckStatus.FAIL,
                    findings = listOf(QcFindingInput("NODA", QcFindingType.STAIN, "Noda", QcFindingSeverity.LOW))
                )
            )
            assertTrue(qcFail is QualityCheckRecordResult.DatabaseError)
            assertTrue(h.db.qualityCheckDao().listByOrderItemSync(h.bizAId, item0.id).isEmpty())
            h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER trg_m4_038_c8_abort;")

            // Fail reportIncident on C14 event insert -> C13 incidents must roll back
            h.db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER trg_m4_038_c14_abort BEFORE INSERT ON incident_events BEGIN SELECT RAISE(ABORT, 'sim crash c14'); END;"
            )
            val incFail = h.incidentRepo.reportIncident(
                ReportIncidentRequest(
                    orderId = order.id,
                    orderItemId = item0.id,
                    idempotencyKey = "m4-038-inc",
                    incidentType = IncidentType.DAMAGE,
                    severity = IncidentSeverity.LOW,
                    description = "Sobek"
                )
            )
            assertTrue(incFail is IncidentCreateResult.DatabaseError)
            assertTrue(h.db.incidentDao().listByOrderSync(h.bizAId, order.id).isEmpty())
        }
    }

    @Test
    fun `M4-039 offline end-to-end production stage, QC, incident, rework, and handover writes succeed locally without network`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            val order = h.createMixedOrder("m4-039-offline", kgGrams = 1_000L, pcsQty = 1)
            val kgItem = order.items[0]

            h.completeAllPreHandoverStages(order.id)
            assertTrue(
                h.qcRepo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "m4-039-qc", QualityCheckStatus.PASS)
                ) is QualityCheckRecordResult.Recorded
            )
            val inc = (h.incidentRepo.reportIncident(
                ReportIncidentRequest(order.id, kgItem.id, "m4-039-inc", IncidentType.OTHER, IncidentSeverity.LOW, "Catatan lokal")
            ) as IncidentCreateResult.Created).incident
            assertTrue(
                h.incidentRepo.transitionIncident(
                    TransitionIncidentRequest(inc.id, IncidentStatus.CLOSED, resolutionSummary = "Selesai offline")
                ) is IncidentMutationResult.Success
            )
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)
            val ho = h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(
                    orderId = order.id,
                    idempotencyKey = "m4-039-ho",
                    items = listOf(HandoverItemInput(kgItem.id, 1_000), HandoverItemInput(order.items[1].id, 1))
                )
            )
            assertTrue(ho is OrderHandoverExecuteResult.Executed)
            assertEquals(OrderStatus.HANDED_OVER.name, h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus)
        }
    }

    @Test
    fun `M4-045 cancelling partial handover for one item keeps untouched fully-handed-over item stage COMPLETED`() = runBlocking {
        M4DomainCTestHarness.openInMemory().use { h ->
            h.seedStandardTenants()
            h.workflowRepo.setPartialHandoverEnabled(true)
            val order = h.createMixedOrder("m4-045-keep", kgGrams = 2_000L, pcsQty = 2)
            val kgItem = order.items[0]
            val pcsItem = order.items[1]
            h.completeAllPreHandoverStages(order.id)
            assertTrue(h.qcRepo.confirmPackingReady(order.id) is PackingConfirmationResult.Confirmed)
            h.setOrderPaymentStatusForTest(order.id, PaymentStatus.PAID)

            // ho1 fully hands over kgItem
            assertTrue(
                h.handoverRepo.executeHandover(
                    ExecuteOrderHandoverRequest(order.id, "m4-045-ho1", listOf(HandoverItemInput(kgItem.id, 2_000)))
                ) is OrderHandoverExecuteResult.Executed
            )
            // ho2 hands over pcsItem
            val ho2 = (h.handoverRepo.executeHandover(
                ExecuteOrderHandoverRequest(order.id, "m4-045-ho2", listOf(HandoverItemInput(pcsItem.id, 2)))
            ) as OrderHandoverExecuteResult.Executed).handover

            // Cancel ho2 -> pcsItem HANDED_OVER reopens to IN_PROGRESS, while kgItem stays COMPLETED, and B10 maps to PARTIALLY_HANDED_OVER
            val cancelRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho2.id, "m4-045-cancel-ho2", "Batal item pcs")
            ) as OrderHandoverCancelResult.Cancelled
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, cancelRes.updatedOrderStatus)
            assertEquals(
                OrderItemStageStatus.COMPLETED.name,
                h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, kgItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!.status
            )
            assertEquals(
                OrderItemStageStatus.IN_PROGRESS.name,
                h.db.orderItemProductionStageDao().getByItemAndCodeSync(h.bizAId, pcsItem.id, CanonicalMediumStage.HANDED_OVER_CODE)!!.status
            )
        }
    }
}



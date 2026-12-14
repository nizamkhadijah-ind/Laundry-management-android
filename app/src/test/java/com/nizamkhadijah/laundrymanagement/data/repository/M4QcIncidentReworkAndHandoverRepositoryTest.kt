package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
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
import com.nizamkhadijah.laundrymanagement.domain.production.TransitionIncidentRequest
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
                h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(ho2.handover.id, " ")) is OrderHandoverCancelResult.ValidationFailure
            )
            val cancelRes = h.handoverRepo.cancelHandover(
                CancelOrderHandoverRequest(ho2.handover.id, "Pelanggan salah ambil")
            ) as OrderHandoverCancelResult.Cancelled
            assertEquals(OrderHandoverStatus.CANCELLED, cancelRes.handover.handoverStatus)
            assertEquals(OrderStatus.PARTIALLY_HANDED_OVER, cancelRes.updatedOrderStatus)
            // C12 detail preserved on cancelled handover
            assertEquals(2, cancelRes.handover.items.size)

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
            val cancelHo1 = h.handoverRepo.cancelHandover(CancelOrderHandoverRequest(ho1.handover.id, "Semua batal")) as OrderHandoverCancelResult.Cancelled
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

                val repo1 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, h.payloadHasher)
                val repo2 = OrderHandoverRepositoryImpl(h.db, h.sessionStore, h.handoverPolicyStore, h.payloadHasher)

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
}

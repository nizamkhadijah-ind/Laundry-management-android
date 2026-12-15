package com.nizamkhadijah.laundrymanagement.domain.production

import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Computes deterministic RFC 8785 JCS + lowercase 64-hex SHA-256 `payload_hash`
 * for DEC-146 / DEC-156 idempotent tables in Domain C: C5 (`tasks`), C7 (`quality_checks`),
 * C11 (`order_handovers`), C13 (`incidents`), C15 (`rework_jobs`), and
 * C16 (`order_handover_cancellations`).
 *
 * `idempotency_key`, generated entity IDs, sequential counters, and system timestamps
 * are excluded so retries with identical business inputs hash identically.
 */
class DomainCCanonicalPayloadHasher(
    private val jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
) {

    fun hashTaskPayload(
        businessId: String,
        taskType: ProductionTaskType,
        taskScope: ProductionTaskScope,
        orderId: String?,
        orderItemId: String?,
        orderItemProductionStageId: String?,
        incidentId: String?,
        title: String,
        description: String?,
        priority: ProductionTaskPriority,
        dueAtUtcMillis: Long?,
        initialAssigneeUserId: String?
    ): String {
        val root = JSONObject().apply {
            put("entity", "C5_TASK")
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId)
            put("task_type", taskType.name)
            put("task_scope", taskScope.name)
            put("order_id", orderId ?: JSONObject.NULL)
            put("order_item_id", orderItemId ?: JSONObject.NULL)
            put("order_item_production_stage_id", orderItemProductionStageId ?: JSONObject.NULL)
            put("incident_id", incidentId ?: JSONObject.NULL)
            put("title", title)
            put("description", description ?: JSONObject.NULL)
            put("priority", priority.name)
            put("due_at", dueAtUtcMillis ?: JSONObject.NULL)
            put("initial_assignee_user_id", initialAssigneeUserId ?: JSONObject.NULL)
        }
        return hashJsonObject(root)
    }

    fun hashQualityCheckPayload(
        businessId: String,
        orderId: String,
        orderItemId: String,
        checkStatus: QualityCheckStatus,
        notes: String?,
        findings: List<QcFindingInput>
    ): String {
        val sortedFindings = findings
            .map {
                Triple(
                    it.findingCode.trim(),
                    it.findingType.name,
                    it.severity.name to it.description.trim()
                )
            }
            .sortedWith(
                compareBy<Triple<String, String, Pair<String, String>>>(
                    { it.first },
                    { it.second },
                    { it.third.first },
                    { it.third.second }
                )
            )
        val root = JSONObject().apply {
            put("entity", "C7_QUALITY_CHECK")
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId)
            put("order_id", orderId)
            put("order_item_id", orderItemId)
            put("check_status", checkStatus.name)
            put("notes", notes ?: JSONObject.NULL)
            put("findings", JSONArray().apply {
                sortedFindings.forEach { (code, type, sevDesc) ->
                    put(
                        JSONObject().apply {
                            put("finding_code", code)
                            put("finding_type", type)
                            put("severity", sevDesc.first)
                            put("description", sevDesc.second)
                        }
                    )
                }
            })
        }
        return hashJsonObject(root)
    }

    fun hashHandoverPayload(
        businessId: String,
        orderId: String,
        items: List<HandoverItemInput>,
        recipientName: String?,
        recipientRelation: String?,
        paymentOverrideUsed: Boolean,
        overrideReason: String?,
        notes: String?
    ): String {
        val normalizedItems = items
            .map { it.orderItemId.trim() to it.quantityHandedOver }
            .sortedWith(compareBy<Pair<String, Int>>({ it.first }, { it.second }))
        val root = JSONObject().apply {
            put("entity", "C11_ORDER_HANDOVER")
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId)
            put("order_id", orderId)
            put("recipient_name", recipientName ?: JSONObject.NULL)
            put("recipient_relation", recipientRelation ?: JSONObject.NULL)
            put("payment_override_used", paymentOverrideUsed)
            put("override_reason", overrideReason ?: JSONObject.NULL)
            put("notes", notes ?: JSONObject.NULL)
            put("items", JSONArray().apply {
                normalizedItems.forEach { (orderItemId, qty) ->
                    put(
                        JSONObject().apply {
                            put("order_item_id", orderItemId)
                            put("quantity_handed_over", qty)
                        }
                    )
                }
            })
        }
        return hashJsonObject(root)
    }

    fun hashHandoverCancellationPayload(
        businessId: String,
        handoverId: String,
        reason: String
    ): String {
        val root = JSONObject().apply {
            put("entity", "C16_ORDER_HANDOVER_CANCELLATION")
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId)
            put("handover_id", handoverId)
            put("reason", reason)
        }
        return hashJsonObject(root)
    }

    fun hashIncidentPayload(
        businessId: String,
        orderId: String,
        orderItemId: String?,
        incidentType: IncidentType,
        severity: IncidentSeverity,
        description: String,
        assignedToUserId: String?
    ): String {
        val root = JSONObject().apply {
            put("entity", "C13_INCIDENT")
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId)
            put("order_id", orderId)
            put("order_item_id", orderItemId ?: JSONObject.NULL)
            put("incident_type", incidentType.name)
            put("severity", severity.name)
            put("description", description)
            put("assigned_to_user_id", assignedToUserId ?: JSONObject.NULL)
        }
        return hashJsonObject(root)
    }

    fun hashReworkPayload(
        businessId: String,
        orderId: String,
        orderItemId: String,
        incidentId: String?,
        sourceQualityCheckId: String?,
        reworkType: ReworkType,
        description: String,
        assignedToUserId: String?
    ): String {
        val root = JSONObject().apply {
            put("entity", "C15_REWORK_JOB")
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId)
            put("order_id", orderId)
            put("order_item_id", orderItemId)
            put("incident_id", incidentId ?: JSONObject.NULL)
            put("source_quality_check_id", sourceQualityCheckId ?: JSONObject.NULL)
            put("rework_type", reworkType.name)
            put("description", description)
            put("assigned_to_user_id", assignedToUserId ?: JSONObject.NULL)
        }
        return hashJsonObject(root)
    }

    private fun hashJsonObject(root: JSONObject): String {
        val canonical = when (val res = jcsCanonicalizer.canonicalizeToString(root.toString())) {
            is H2VerificationResult.Verified -> res.value
            is H2VerificationResult.Rejected ->
                throw IllegalStateException("Gagal kanonikalisasi payload Domain C: ${res.failure.reason}")
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { b ->
            val v = b.toInt() and 0xFF
            HEX_CHARS[v ushr 4].toString() + HEX_CHARS[v and 0x0F].toString()
        }
    }

    companion object {
        private const val SCHEMA_VERSION = 1
        private const val HEX_CHARS = "0123456789abcdef"
    }
}

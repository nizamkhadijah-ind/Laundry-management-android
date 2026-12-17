package com.nizamkhadijah.laundrymanagement.domain.payment

import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Computes deterministic RFC-8785 JCS canonical JSON + lowercase 64-hex SHA-256 `payload_hash`
 * for Domain D settlement creation, payment component intake, and non-cash confirmation.
 *
 * Generated UUIDs, G3 numbers, timestamps, and volatile UI state are excluded so crash retries
 * with identical canonical business parameters produce identical digests.
 */
class PaymentCanonicalPayloadHasher(
    private val jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
) {
    fun hashCreateSettlement(
        businessId: String,
        notes: String?,
        components: List<CanonicalPaymentComponent>
    ): String {
        val root = JSONObject().apply {
            put("schema_version", CANONICAL_PAYLOAD_SCHEMA_VERSION)
            put("operation", "CREATE_SETTLEMENT")
            put("business_id", businessId)
            put("notes", notes ?: JSONObject.NULL)
            put(
                "components",
                JSONArray().apply {
                    components.forEach { component ->
                        put(serializeComponent(component))
                    }
                }
            )
        }
        return canonicalSha256Hex(root)
    }

    fun hashPaymentComponent(
        businessId: String,
        settlementId: String?,
        component: CanonicalPaymentComponent
    ): String {
        val root = serializeComponent(component).apply {
            put("schema_version", CANONICAL_PAYLOAD_SCHEMA_VERSION)
            put("operation", "RECORD_PAYMENT")
            put("business_id", businessId)
            put("settlement_id", settlementId ?: JSONObject.NULL)
        }
        return canonicalSha256Hex(root)
    }

    fun hashConfirmNonCash(
        businessId: String,
        paymentId: String,
        allocations: CanonicalAllocations,
        ownerApprovalReasonForCrossPayer: String?
    ): String {
        val root = JSONObject().apply {
            put("schema_version", CANONICAL_PAYLOAD_SCHEMA_VERSION)
            put("operation", "CONFIRM_NON_CASH")
            put("business_id", businessId)
            put("payment_id", paymentId)
            put("allocations", serializeAllocations(allocations))
            put(
                "owner_approval_reason_for_cross_payer",
                ownerApprovalReasonForCrossPayer ?: JSONObject.NULL
            )
        }
        return canonicalSha256Hex(root)
    }

    data class CanonicalOrderAllocation(
        val orderId: String,
        val allocatedAmount: Long
    )

    data class CanonicalDepositAllocation(
        val depositId: String,
        val allocatedAmount: Long
    )

    data class CanonicalCreditAllocation(
        val creditId: String,
        val allocatedAmount: Long
    )

    data class CanonicalAllocations(
        val orderAllocations: List<CanonicalOrderAllocation>,
        val depositAllocations: List<CanonicalDepositAllocation>,
        val creditAllocations: List<CanonicalCreditAllocation>
    )

    data class CanonicalPaymentComponent(
        val componentIdempotencyKey: String,
        val paymentMethodId: String,
        val financialAccountId: String,
        val payerType: PaymentPayerType,
        val payerCustomerId: String?,
        val payerName: String?,
        val receivedAmount: Long,
        val changeAmount: Long,
        val netReceivedAmount: Long,
        val referenceNumber: String?,
        val notes: String?,
        val allocations: CanonicalAllocations,
        val ownerApprovalReasonForCrossPayer: String?
    )

    private fun serializeComponent(component: CanonicalPaymentComponent): JSONObject {
        return JSONObject().apply {
            put("component_idempotency_key", component.componentIdempotencyKey)
            put("payment_method_id", component.paymentMethodId)
            put("financial_account_id", component.financialAccountId)
            put("payer_type", component.payerType.name)
            put("payer_customer_id", component.payerCustomerId ?: JSONObject.NULL)
            put("payer_name", component.payerName ?: JSONObject.NULL)
            put("received_amount", component.receivedAmount)
            put("change_amount", component.changeAmount)
            put("net_received_amount", component.netReceivedAmount)
            put("reference_number", component.referenceNumber ?: JSONObject.NULL)
            put("notes", component.notes ?: JSONObject.NULL)
            put("allocations", serializeAllocations(component.allocations))
            put(
                "owner_approval_reason_for_cross_payer",
                component.ownerApprovalReasonForCrossPayer ?: JSONObject.NULL
            )
        }
    }

    private fun serializeAllocations(allocations: CanonicalAllocations): JSONObject {
        val sortedOrders = allocations.orderAllocations.sortedBy { it.orderId }
        val sortedDeposits = allocations.depositAllocations.sortedBy { it.depositId }
        val sortedCredits = allocations.creditAllocations.sortedBy { it.creditId }
        return JSONObject().apply {
            put(
                "order_allocations",
                JSONArray().apply {
                    sortedOrders.forEach { item ->
                        put(
                            JSONObject().apply {
                                put("order_id", item.orderId)
                                put("allocated_amount", item.allocatedAmount)
                            }
                        )
                    }
                }
            )
            put(
                "deposit_allocations",
                JSONArray().apply {
                    sortedDeposits.forEach { item ->
                        put(
                            JSONObject().apply {
                                put("deposit_id", item.depositId)
                                put("allocated_amount", item.allocatedAmount)
                            }
                        )
                    }
                }
            )
            put(
                "credit_allocations",
                JSONArray().apply {
                    sortedCredits.forEach { item ->
                        put(
                            JSONObject().apply {
                                put("credit_id", item.creditId)
                                put("allocated_amount", item.allocatedAmount)
                            }
                        )
                    }
                }
            )
        }
    }

    private fun canonicalSha256Hex(root: JSONObject): String {
        val canonical = when (val jcs = jcsCanonicalizer.canonicalizeToString(root.toString())) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected ->
                throw IllegalStateException("Failed to canonicalize payment payload: ${jcs.failure.reason}")
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { b ->
            val v = b.toInt() and 0xFF
            HEX_CHARS[v ushr 4].toString() + HEX_CHARS[v and 0x0F].toString()
        }
    }

    companion object {
        const val CANONICAL_PAYLOAD_SCHEMA_VERSION = 1
        private const val HEX_CHARS = "0123456789abcdef"
    }
}

package com.nizamkhadijah.laundrymanagement.domain.order

import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Computes deterministic canonical JSON and lowercase 64-hex SHA-256 `payload_hash`
 * for B10 order creation idempotency checks (DEC-136, DOC-045 §4, M3 §7).
 *
 * Volatile UI metadata, `idempotency_key`, generated UUIDs, G3 `order_number`, and timestamps
 * are deliberately excluded so crash retries with the same request hash identically.
 */
class OrderCanonicalPayloadHasher(
    private val jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
) {
    data class CanonicalPayloadDigest(
        val canonicalJson: String,
        val sha256Hex: String
    )

    fun hashValidatedInput(
        businessId: String,
        customerId: String,
        items: List<ValidatedOrderCreateItem>,
        selectedOrderFeeIds: List<String>,
        excludedOptionalAutoOrderFeeIds: List<String>,
        manualOrderAdjustments: List<ValidatedManualAdjustment>,
        estimatedCompletionAtUtcMillis: Long?,
        notes: String?,
        centralLicenseId: String?,
        numberPrefix: String?,
        numberPaddingLength: Int,
        numberResetPolicyName: String
    ): CanonicalPayloadDigest {
        val root = JSONObject().apply {
            put("schema_version", CANONICAL_PAYLOAD_SCHEMA_VERSION)
            put("calculation_contract_version", CALCULATION_CONTRACT_VERSION)
            put("business_id", businessId)
            put("customer_id", customerId)
            put("estimated_completion_at", estimatedCompletionAtUtcMillis ?: JSONObject.NULL)
            put("notes", notes ?: JSONObject.NULL)
            put("central_license_id", centralLicenseId ?: JSONObject.NULL)
            put("number_prefix", numberPrefix ?: JSONObject.NULL)
            put("number_padding_length", numberPaddingLength)
            put("number_reset_policy", numberResetPolicyName)
            put("items", JSONArray().apply {
                items.forEach { item ->
                    put(serializeItem(item))
                }
            })
            put("selected_order_fee_ids", JSONArray(selectedOrderFeeIds.distinct().sorted()))
            put(
                "excluded_optional_auto_order_fee_ids",
                JSONArray(excludedOptionalAutoOrderFeeIds.distinct().sorted())
            )
            put("manual_order_adjustments", JSONArray().apply {
                manualOrderAdjustments.forEach { adj ->
                    put(serializeManualAdjustment(adj))
                }
            })
        }

        val canonical = when (val jcs = jcsCanonicalizer.canonicalizeToString(root.toString())) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected ->
                throw IllegalStateException("Failed to canonicalize order payload JSON: ${jcs.failure.reason}")
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        val hex = digest.joinToString(separator = "") { b ->
            val v = b.toInt() and 0xFF
            HEX_CHARS[v ushr 4].toString() + HEX_CHARS[v and 0x0F].toString()
        }
        return CanonicalPayloadDigest(
            canonicalJson = canonical,
            sha256Hex = hex
        )
    }

    private fun serializeItem(item: ValidatedOrderCreateItem): JSONObject {
        return JSONObject().apply {
            put("service_id", item.serviceId)
            put("variant_id", item.variantId ?: JSONObject.NULL)
            put("quantity", item.quantity)
            put("actual_weight_grams", item.actualWeightGrams ?: JSONObject.NULL)
            put(
                "manual_price_override",
                item.manualPriceOverride?.let { ov ->
                    JSONObject().apply {
                        put("override_unit_price", ov.overrideUnitPrice)
                        put("reason", ov.reason)
                        put("approved_by_user_id", ov.approvedByUserId ?: JSONObject.NULL)
                    }
                } ?: JSONObject.NULL
            )
            put("selected_service_fee_ids", JSONArray(item.selectedServiceFeeIds.distinct().sorted()))
            put(
                "excluded_optional_auto_fee_ids",
                JSONArray(item.excludedOptionalAutoFeeIds.distinct().sorted())
            )
            put("manual_adjustments", JSONArray().apply {
                item.manualAdjustments.forEach { adj ->
                    put(serializeManualAdjustment(adj))
                }
            })
        }
    }

    private fun serializeManualAdjustment(adj: ValidatedManualAdjustment): JSONObject {
        return JSONObject().apply {
            put("adjustment_type", adj.adjustmentType.name)
            put("calculation_type", adj.calculationType.name)
            put("calculation_value", adj.calculationValue)
            put("direction", adj.direction.name)
            put("reason", adj.reason)
            put("approved_by_user_id", adj.approvedByUserId ?: JSONObject.NULL)
        }
    }

    companion object {
        const val CANONICAL_PAYLOAD_SCHEMA_VERSION = 1
        const val CALCULATION_CONTRACT_VERSION = 1
        private const val HEX_CHARS = "0123456789abcdef"
    }
}

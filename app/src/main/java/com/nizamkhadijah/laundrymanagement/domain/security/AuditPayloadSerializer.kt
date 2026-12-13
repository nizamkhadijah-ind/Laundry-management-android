package com.nizamkhadijah.laundrymanagement.domain.security

import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

data class AuditPayloadEnvelope(
    val schemaVersion: Int,
    val data: Map<String, Any?>
)

/**
 * Produces and validates versioned audit JSON payloads (`schema_version = 1`)
 * with strict per-event allowlists and fail-closed rejection of any PIN,
 * hash, salt, token, password, or secret key material.
 */
object AuditPayloadSerializer {
    const val CURRENT_SCHEMA_VERSION = 1

    private val forbiddenKeyNames = setOf(
        "pin",
        "temporary_pin",
        "temp_pin",
        "new_pin",
        "old_pin",
        "pin_hash",
        "pin_salt",
        "temporarypin",
        "temppin",
        "newpin",
        "oldpin",
        "pinhash",
        "pinsalt",
        "password",
        "passcode",
        "token",
        "access_token",
        "refresh_token",
        "secret",
        "key_material",
        "private_key"
    )

    private val allowlistByAction: Map<String, Set<String>> = mapOf(
        AuditAction.EMPLOYEE_CREATED to setOf(
            "user_id",
            "role",
            "status",
            "display_name",
            "phone",
            "must_change_pin"
        ),
        AuditAction.EMPLOYEE_UPDATED to setOf(
            "display_name",
            "phone"
        ),
        AuditAction.EMPLOYEE_ACTIVATED to setOf(
            "status"
        ),
        AuditAction.EMPLOYEE_DEACTIVATED to setOf(
            "status",
            "revoked_sessions_count"
        ),
        AuditAction.EMPLOYEE_PIN_RESET to setOf(
            "must_change_pin",
            "revoked_sessions_count"
        ),
        AuditAction.USER_PIN_CHANGED to setOf(
            "must_change_pin"
        ),
        AuditAction.USER_PERMISSION_GRANTED to setOf(
            "permission_code",
            "is_allowed"
        ),
        AuditAction.USER_PERMISSION_REVOKED to setOf(
            "permission_code",
            "is_allowed"
        ),
        AuditAction.DEVICE_REGISTERED to setOf(
            "device_id",
            "device_type",
            "status",
            "is_primary"
        ),
        AuditAction.DEVICE_REVOKED to setOf(
            "device_id",
            "status",
            "is_primary"
        ),
        AuditAction.DEVICE_REPLACED to setOf(
            "device_id",
            "status",
            "is_primary"
        ),
        AuditAction.SESSION_STARTED to setOf(
            "session_id",
            "user_id",
            "device_id",
            "status"
        ),
        AuditAction.SESSION_LOCKED to setOf(
            "status",
            "device_id"
        ),
        AuditAction.SESSION_UNLOCKED to setOf(
            "status",
            "device_id"
        ),
        AuditAction.SESSION_ENDED to setOf(
            "status",
            "device_id"
        ),
        AuditAction.USER_SWITCHED to setOf(
            "previous_session_id",
            "previous_user_id",
            "new_session_id",
            "new_user_id",
            "device_id"
        ),
        AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED to setOf(
            "idle_timeout",
            "background_timeout"
        ),
        AuditAction.ONBOARDING_STEP_COMPLETED to setOf(
            "step_code",
            "status",
            "is_optional",
            "completed_at"
        ),
        AuditAction.ONBOARDING_STEP_SKIPPED to setOf(
            "step_code",
            "status",
            "is_optional",
            "completed_at"
        ),
        AuditAction.CUSTOMER_CREATED to setOf(
            "customer_number",
            "name",
            "normalized_name",
            "phone",
            "normalized_phone",
            "address",
            "notes",
            "status",
            "credit_limit_amount"
        ),
        AuditAction.CUSTOMER_UPDATED to setOf(
            "name",
            "normalized_name",
            "phone",
            "normalized_phone",
            "address",
            "notes"
        ),
        AuditAction.CUSTOMER_ARCHIVED to setOf(
            "status"
        ),
        AuditAction.CUSTOMER_REACTIVATED to setOf(
            "status"
        ),
        AuditAction.CUSTOMER_CREDIT_LIMIT_UPDATED to setOf(
            "credit_limit_amount"
        ),
        AuditAction.CUSTOMER_NOTE_CREATED to setOf(
            "customer_id",
            "note_type",
            "content",
            "status",
            "created_by_user_id"
        ),
        AuditAction.CUSTOMER_NOTE_UPDATED to setOf(
            "note_type",
            "content",
            "status"
        ),
        AuditAction.CUSTOMER_NOTE_ARCHIVED to setOf(
            "status"
        ),
        AuditAction.CUSTOMER_NOTE_DELETED to setOf(
            "id",
            "business_id",
            "customer_id",
            "note_type",
            "content",
            "created_by_user_id",
            "created_at",
            "updated_at",
            "status"
        ),
        AuditAction.CUSTOMER_PREFERENCE_UPSERTED to setOf(
            "customer_id",
            "preference_key",
            "preference_value",
            "value_type"
        ),
        AuditAction.CUSTOMER_PREFERENCE_DELETED to setOf(
            "customer_id",
            "preference_key",
            "preference_value",
            "value_type"
        ),
        AuditAction.CUSTOMER_FOLLOW_UP_CREATED to setOf(
            "customer_id",
            "follow_up_type",
            "description",
            "due_at",
            "status",
            "assigned_user_id"
        ),
        AuditAction.CUSTOMER_FOLLOW_UP_COMPLETED to setOf(
            "status",
            "completed_at",
            "cancelled_at"
        ),
        AuditAction.CUSTOMER_FOLLOW_UP_CANCELLED to setOf(
            "status",
            "completed_at",
            "cancelled_at"
        ),
        AuditAction.SERVICE_CATEGORY_CREATED to setOf(
            "code",
            "name",
            "description",
            "sort_order",
            "status"
        ),
        AuditAction.SERVICE_CATEGORY_UPDATED to setOf(
            "code",
            "name",
            "description",
            "sort_order"
        ),
        AuditAction.SERVICE_CATEGORY_STATUS_CHANGED to setOf(
            "status"
        ),
        AuditAction.SERVICE_CATEGORY_DELETED to setOf(
            "code",
            "name",
            "status"
        ),
        AuditAction.SERVICE_CREATED to setOf(
            "category_id",
            "service_code",
            "name",
            "unit_code",
            "pricing_mode",
            "base_price",
            "estimated_duration_minutes",
            "description",
            "status"
        ),
        AuditAction.SERVICE_UPDATED to setOf(
            "category_id",
            "service_code",
            "name",
            "unit_code",
            "pricing_mode",
            "base_price",
            "estimated_duration_minutes",
            "description"
        ),
        AuditAction.SERVICE_STATUS_CHANGED to setOf(
            "status"
        ),
        AuditAction.SERVICE_DELETED to setOf(
            "service_code",
            "name",
            "status"
        ),
        AuditAction.SERVICE_VARIANT_CREATED to setOf(
            "service_id",
            "variant_code",
            "name",
            "pricing_mode",
            "fixed_price",
            "adjustment_type",
            "adjustment_value",
            "minimum_weight_grams",
            "minimum_fee",
            "weight_rounding_mode",
            "weight_rounding_increment_grams",
            "estimated_duration_minutes",
            "cutoff_time",
            "status"
        ),
        AuditAction.SERVICE_VARIANT_UPDATED to setOf(
            "variant_code",
            "name",
            "pricing_mode",
            "fixed_price",
            "adjustment_type",
            "adjustment_value",
            "minimum_weight_grams",
            "minimum_fee",
            "weight_rounding_mode",
            "weight_rounding_increment_grams",
            "estimated_duration_minutes",
            "cutoff_time"
        ),
        AuditAction.SERVICE_VARIANT_STATUS_CHANGED to setOf(
            "status"
        ),
        AuditAction.SERVICE_VARIANT_DELETED to setOf(
            "service_id",
            "variant_code",
            "name",
            "status"
        ),
        AuditAction.SERVICE_ADDITIONAL_FEE_CREATED to setOf(
            "service_id",
            "fee_code",
            "name",
            "applicability_scope",
            "calculation_type",
            "amount",
            "percentage_basis_points",
            "is_optional",
            "application_mode",
            "description",
            "status"
        ),
        AuditAction.SERVICE_ADDITIONAL_FEE_UPDATED to setOf(
            "service_id",
            "fee_code",
            "name",
            "applicability_scope",
            "calculation_type",
            "amount",
            "percentage_basis_points",
            "is_optional",
            "application_mode",
            "description"
        ),
        AuditAction.SERVICE_ADDITIONAL_FEE_STATUS_CHANGED to setOf(
            "status"
        ),
        AuditAction.SERVICE_ADDITIONAL_FEE_DELETED to setOf(
            "fee_code",
            "name",
            "applicability_scope",
            "status"
        ),
        AuditAction.ORDER_CREATED to setOf(
            "order_id",
            "order_number",
            "customer_id",
            "order_status",
            "payment_status",
            "subtotal",
            "discount_total",
            "additional_fee_total",
            "grand_total",
            "item_count",
            "adjustment_count",
            "entitlement_mode",
            "idempotency_key",
            "payload_hash",
            "estimated_completion_at"
        )
    )

    fun serializeForAction(
        action: String,
        fields: Map<String, Any?>?
    ): String? {
        if (fields == null) return null
        val trimmedAction = action.trim()
        require(trimmedAction.isNotEmpty()) { "Action audit tidak boleh kosong" }

        val allowedKeys = allowlistByAction[trimmedAction]
            ?: throw IllegalArgumentException("Action audit tidak memiliki allowlist payload: $trimmedAction")

        val dataObject = JSONObject()
        fields.entries
            .sortedBy { it.key }
            .forEach { (key, value) ->
                validateSafeKey(key, allowedKeys)
                if (key.trim() == "must_change_pin") {
                    require(value is Boolean) {
                        "Field must_change_pin pada payload audit wajib Boolean"
                    }
                }
                validateSafeNestedValue(value)
                dataObject.put(key, value ?: JSONObject.NULL)
            }

        return JSONObject()
            .put("schema_version", CURRENT_SCHEMA_VERSION)
            .put("data", dataObject)
            .toString()
    }

    fun parseEnvelope(rawJson: String): AuditPayloadEnvelope {
        val root = JSONObject(rawJson)
        require(root.has("schema_version")) { "Payload audit tidak memiliki schema_version" }
        require(root.has("data")) { "Payload audit tidak memiliki objek data" }
        val version = root.getInt("schema_version")
        val dataJson = root.getJSONObject("data")
        val dataMap = linkedMapOf<String, Any?>()
        val keys = dataJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = dataJson.get(key)
            dataMap[key] = if (value === JSONObject.NULL) null else value
        }
        return AuditPayloadEnvelope(
            schemaVersion = version,
            data = dataMap
        )
    }

    private fun validateSafeKey(key: String, allowedKeys: Set<String>?) {
        val trimmed = key.trim()
        require(trimmed.isNotEmpty()) { "Nama field payload audit tidak boleh kosong" }
        val normalized = trimmed.lowercase(Locale.ROOT)
        val isSafeTopLevelFlag = normalized == "must_change_pin" && allowedKeys != null
        require(
            isSafeTopLevelFlag ||
                (normalized !in forbiddenKeyNames && !containsForbiddenToken(normalized))
        ) {
            "Field sensitif tidak diizinkan pada payload audit: $key"
        }
        if (allowedKeys != null) {
            require(trimmed in allowedKeys) {
                "Field tidak terdaftar dalam allowlist audit: $key"
            }
        }
    }

    private fun containsForbiddenToken(normalizedKey: String): Boolean {
        return normalizedKey == "pin" ||
            normalizedKey.endsWith("_pin") ||
            normalizedKey.startsWith("pin_") ||
            normalizedKey.contains("pin_hash") ||
            normalizedKey.contains("pin_salt") ||
            normalizedKey.contains("pinhash") ||
            normalizedKey.contains("pinsalt") ||
            normalizedKey.contains("password") ||
            normalizedKey.contains("token") ||
            normalizedKey.contains("secret") ||
            normalizedKey.contains("key_material") ||
            normalizedKey.contains("private_key")
    }

    private fun validateSafeNestedValue(value: Any?) {
        when (value) {
            null, is Boolean, is Number, is String -> Unit
            is Map<*, *> -> {
                value.entries.forEach { (k, v) ->
                    require(k is String) { "Kunci map nested pada payload audit wajib String" }
                    validateSafeKey(k, allowedKeys = null)
                    validateSafeNestedValue(v)
                }
            }
            is Iterable<*> -> value.forEach { validateSafeNestedValue(it) }
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    validateSafeKey(key, allowedKeys = null)
                    validateSafeNestedValue(value.get(key))
                }
            }
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    validateSafeNestedValue(value.get(index))
                }
            }
            else -> {
                if (value !== JSONObject.NULL) {
                    throw IllegalArgumentException("Tipe nilai payload audit tidak didukung: ${value::class.java.simpleName}")
                }
            }
        }
    }
}

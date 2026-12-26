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
        ),
        AuditAction.PRODUCTION_WORKFLOW_SEEDED to setOf(
            "workflow_id",
            "workflow_type",
            "version_number",
            "stage_count"
        ),
        AuditAction.PRODUCTION_WORKFLOW_CONFIGURED to setOf(
            "workflow_id",
            "previous_workflow_id",
            "workflow_type",
            "version_number",
            "active_stage_codes",
            "versioned_fork"
        ),
        AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED to setOf(
            "partial_handover_enabled"
        ),
        AuditAction.PRODUCTION_STAGE_REOPENED to setOf(
            "order_id",
            "order_item_id",
            "stage_code",
            "previous_status",
            "new_status",
            "previous_order_status",
            "new_order_status"
        ),
        AuditAction.TASK_CREATED to setOf(
            "task_code",
            "task_type",
            "task_scope",
            "priority",
            "status",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.TASK_ASSIGNED to setOf(
            "task_id",
            "user_id",
            "previous_assignee_user_id",
            "status"
        ),
        AuditAction.TASK_STATUS_CHANGED to setOf(
            "task_code",
            "previous_status",
            "new_status",
            "completed_at"
        ),
        AuditAction.QC_RECORDED to setOf(
            "order_id",
            "order_item_id",
            "attempt_number",
            "check_status",
            "finding_count",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.QC_FINDING_RESOLVED to setOf(
            "quality_check_id",
            "finding_code",
            "previous_status",
            "new_status",
            "resolution_notes"
        ),
        AuditAction.QC_FINDING_ACCEPTED to setOf(
            "quality_check_id",
            "finding_code",
            "previous_status",
            "new_status",
            "resolution_notes"
        ),
        AuditAction.PRODUCTION_PACKING_CONFIRMED to setOf(
            "order_id",
            "previous_order_status",
            "new_order_status",
            "item_count"
        ),
        AuditAction.HANDOVER_EXECUTED to setOf(
            "order_id",
            "handover_number",
            "handover_status",
            "payment_override_used",
            "previous_order_status",
            "new_order_status",
            "item_count",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.HANDOVER_PAYMENT_OVERRIDDEN to setOf(
            "order_id",
            "handover_id",
            "handover_number",
            "payment_status",
            "grand_total"
        ),
        AuditAction.HANDOVER_CANCELLED to setOf(
            "cancellation_id",
            "order_id",
            "handover_number",
            "previous_handover_status",
            "new_handover_status",
            "previous_order_status",
            "new_order_status",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.INCIDENT_REPORTED to setOf(
            "incident_number",
            "order_id",
            "order_item_id",
            "incident_type",
            "severity",
            "status",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.INCIDENT_STATUS_CHANGED to setOf(
            "incident_number",
            "event_type",
            "previous_status",
            "new_status",
            "assigned_to_user_id",
            "resolution_summary"
        ),
        AuditAction.REWORK_CREATED to setOf(
            "order_id",
            "order_item_id",
            "incident_id",
            "source_quality_check_id",
            "rework_type",
            "status",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.REWORK_STATUS_CHANGED to setOf(
            "previous_status",
            "new_status",
            "completed_at"
        ),
        AuditAction.BUSINESS_SETTING_CHANGED to setOf(
            "setting_key",
            "value_type",
            "version_id",
            "version_number",
            "previous_value",
            "new_value",
            "effective_from"
        ),
        AuditAction.RECEIPT_TEMPLATE_CREATED to setOf(
            "template_name",
            "document_type",
            "is_default",
            "status",
            "version_id",
            "version_number",
            "effective_from"
        ),
        AuditAction.RECEIPT_TEMPLATE_VERSION_PUBLISHED to setOf(
            "template_id",
            "document_type",
            "previous_version_id",
            "previous_version_number",
            "version_id",
            "version_number",
            "effective_from"
        ),
        AuditAction.RECEIPT_TEMPLATE_UPDATED to setOf(
            "template_name",
            "document_type",
            "is_default",
            "status"
        ),
        AuditAction.RECEIPT_TEMPLATE_STATUS_CHANGED to setOf(
            "document_type",
            "previous_status",
            "new_status",
            "is_default"
        ),
        AuditAction.RECEIPT_DOCUMENT_ISSUED to setOf(
            "document_number",
            "document_type",
            "template_version_id",
            "order_id",
            "payment_id",
            "file_attachment_id",
            "issued_at"
        ),
        AuditAction.ATTACHMENT_IMPORTED to setOf(
            "file_name",
            "mime_type",
            "file_size_bytes",
            "storage_path",
            "checksum_sha256",
            "attachment_type",
            "status"
        ),
        AuditAction.ATTACHMENT_STATUS_CHANGED to setOf(
            "previous_status",
            "new_status"
        ),
        AuditAction.PAYMENT_CONFIRMED to setOf(
            "payment_id",
            "settlement_id",
            "idempotency_key",
            "payload_hash"
        ),
        AuditAction.REMINDER_RULE_CREATED to setOf(
            "rule_code",
            "target_type",
            "trigger_type",
            "delay_minutes",
            "is_enabled"
        ),
        AuditAction.REMINDER_RULE_UPDATED to setOf(
            "rule_name",
            "trigger_type",
            "delay_minutes",
            "is_enabled"
        ),
        AuditAction.REMINDER_RULE_STATUS_CHANGED to setOf(
            "is_enabled"
        ),
        AuditAction.REMINDER_INSTANCE_STATUS_CHANGED to setOf(
            "status"
        ),
        AuditAction.MESSAGE_TEMPLATE_CREATED to setOf(
            "template_code",
            "message_category",
            "status"
        ),
        AuditAction.MESSAGE_TEMPLATE_UPDATED to setOf(
            "message_category",
            "status"
        ),
        AuditAction.MESSAGE_TEMPLATE_STATUS_CHANGED to setOf(
            "status"
        ),
        AuditAction.COMMUNICATION_PREPARED to setOf(
            "channel",
            "message_category",
            "status"
        ),
        AuditAction.COMMUNICATION_OPENED to setOf(
            "status"
        ),
        AuditAction.COMMUNICATION_CONFIRMED_SENT to setOf(
            "status"
        ),
        AuditAction.COMMUNICATION_CANCELLED to setOf(
            "status"
        ),
        AuditAction.PAYMENT_REJECTED to setOf(
            "payment_id",
            "settlement_id",
            "payment_status"
        ),
        AuditAction.PAYMENT_REVERSED to setOf(
            "payment_id",
            "settlement_id",
            "payment_status",
            "net_received_amount",
            "reversed_order_count",
            "reversed_deposit_count",
            "reversed_credit_count"
        ),
        AuditAction.PAYMENT_SETTLEMENT_CANCELLED to setOf(
            "settlement_id",
            "settlement_number",
            "settlement_status"
        ),
        AuditAction.PAYMENT_ALLOCATION_APPROVED to setOf(
            "allocation_id",
            "payment_id",
            "order_id",
            "allocation_status"
        ),
        AuditAction.PAYMENT_ALLOCATION_REJECTED to setOf(
            "allocation_id",
            "payment_id",
            "order_id",
            "allocation_status"
        ),
        AuditAction.REFUND_REQUESTED to setOf(
            "refund_number",
            "payment_id",
            "order_id",
            "refund_amount",
            "refund_method_id",
            "refund_account_id",
            "refund_status"
        ),
        AuditAction.REFUND_APPROVED to setOf(
            "refund_number",
            "refund_status",
            "refund_amount"
        ),
        AuditAction.REFUND_REJECTED to setOf(
            "refund_number",
            "refund_status",
            "refund_amount"
        ),
        AuditAction.REFUND_PAID to setOf(
            "refund_number",
            "payment_id",
            "order_id",
            "refund_amount",
            "refund_account_id",
            "refund_status",
            "financial_transaction_id"
        ),
        AuditAction.RECEIVABLE_CREATED to setOf(
            "receivable_number",
            "customer_id",
            "order_id",
            "original_amount",
            "outstanding_amount",
            "due_date",
            "status"
        ),
        AuditAction.RECEIVABLE_UPDATED to setOf(
            "receivable_number",
            "outstanding_amount",
            "due_date",
            "status"
        ),
        AuditAction.RECEIVABLE_WRITTEN_OFF to setOf(
            "receivable_id",
            "receivable_number",
            "write_off_amount",
            "new_outstanding_amount",
            "status"
        ),
        AuditAction.CUSTOMER_DEPOSIT_ACCOUNT_CREATED to setOf(
            "customer_id",
            "deposit_number",
            "status"
        ),
        AuditAction.CUSTOMER_DEPOSIT_ACCOUNT_STATUS_CHANGED to setOf(
            "deposit_number",
            "previous_status",
            "new_status"
        ),
        AuditAction.CUSTOMER_DEPOSIT_USED to setOf(
            "deposit_id",
            "order_id",
            "settlement_id",
            "amount"
        ),
        AuditAction.CUSTOMER_DEPOSIT_REFUNDED to setOf(
            "deposit_id",
            "order_id",
            "amount"
        ),
        AuditAction.CUSTOMER_DEPOSIT_ADJUSTED to setOf(
            "deposit_id",
            "direction",
            "amount"
        ),
        AuditAction.CUSTOMER_DEPOSIT_REVERSED to setOf(
            "deposit_id",
            "reference_transaction_id",
            "direction",
            "amount"
        ),
        AuditAction.CUSTOMER_DEPOSIT_TRANSFER_COMPLETED to setOf(
            "transfer_number",
            "source_deposit_id",
            "destination_deposit_id",
            "amount",
            "transfer_status"
        ),
        AuditAction.CUSTOMER_DEPOSIT_TRANSFER_CANCELLED to setOf(
            "transfer_number",
            "transfer_status"
        ),
        AuditAction.CUSTOMER_CREDIT_ACCOUNT_CREATED to setOf(
            "customer_id",
            "credit_number",
            "status"
        ),
        AuditAction.CUSTOMER_CREDIT_ACCOUNT_STATUS_CHANGED to setOf(
            "credit_number",
            "previous_status",
            "new_status"
        ),
        AuditAction.CUSTOMER_CREDIT_USED to setOf(
            "credit_id",
            "order_id",
            "settlement_id",
            "amount"
        ),
        AuditAction.CUSTOMER_CREDIT_ADJUSTED to setOf(
            "credit_id",
            "direction",
            "amount"
        ),
        AuditAction.CUSTOMER_CREDIT_REVERSED to setOf(
            "credit_id",
            "reference_transaction_id",
            "direction",
            "amount"
        ),
        AuditAction.CUSTOMER_CREDIT_TRANSFER_CREATED to setOf(
            "transfer_number",
            "source_credit_id",
            "destination_credit_id",
            "amount",
            "transfer_status"
        ),
        AuditAction.CUSTOMER_CREDIT_TRANSFER_COMPLETED to setOf(
            "transfer_number",
            "source_credit_id",
            "destination_credit_id",
            "amount",
            "transfer_status"
        ),
        AuditAction.CUSTOMER_CREDIT_TRANSFER_CANCELLED to setOf(
            "transfer_number",
            "transfer_status"
        ),
        AuditAction.FINANCIAL_ACCOUNT_CREATED to setOf(
            "account_code",
            "account_name",
            "account_type",
            "opening_balance",
            "is_default",
            "status"
        ),
        AuditAction.FINANCIAL_ACCOUNT_UPDATED to setOf(
            "account_code",
            "account_name",
            "account_type",
            "is_default"
        ),
        AuditAction.FINANCIAL_ACCOUNT_STATUS_CHANGED to setOf(
            "account_code",
            "previous_status",
            "new_status"
        ),
        AuditAction.PAYMENT_METHOD_CREATED to setOf(
            "method_code",
            "method_name",
            "method_type",
            "requires_manual_confirmation",
            "default_account_id",
            "status"
        ),
        AuditAction.PAYMENT_METHOD_UPDATED to setOf(
            "method_code",
            "method_name",
            "method_type",
            "requires_manual_confirmation",
            "default_account_id"
        ),
        AuditAction.PAYMENT_METHOD_STATUS_CHANGED to setOf(
            "method_code",
            "previous_status",
            "new_status"
        ),
        AuditAction.EXPENSE_CATEGORY_CREATED to setOf(
            "category_code",
            "category_name",
            "status"
        ),
        AuditAction.EXPENSE_CATEGORY_UPDATED to setOf(
            "category_code",
            "category_name"
        ),
        AuditAction.EXPENSE_CATEGORY_STATUS_CHANGED to setOf(
            "category_code",
            "previous_status",
            "new_status"
        ),
        AuditAction.EXPENSE_CREATED to setOf(
            "expense_number",
            "category_id",
            "total_amount",
            "payment_status"
        ),
        AuditAction.EXPENSE_UPDATED to setOf(
            "expense_number",
            "category_id",
            "total_amount",
            "payment_status"
        ),
        AuditAction.EXPENSE_PAYMENT_CONFIRMED to setOf(
            "expense_id",
            "financial_account_id",
            "payment_method_id",
            "paid_amount",
            "payment_status",
            "financial_transaction_id"
        ),
        AuditAction.ACCOUNT_TRANSFER_COMPLETED to setOf(
            "transfer_number",
            "from_account_id",
            "to_account_id",
            "transfer_amount",
            "transfer_fee",
            "transfer_status",
            "financial_transaction_id"
        ),
        AuditAction.ACCOUNT_TRANSFER_CANCELLED to setOf(
            "transfer_number",
            "transfer_status"
        ),
        AuditAction.ACCOUNT_ADJUSTMENT_CREATED to setOf(
            "adjustment_number",
            "financial_account_id",
            "direction",
            "adjustment_category",
            "amount",
            "adjustment_status"
        ),
        AuditAction.ACCOUNT_ADJUSTMENT_POSTED to setOf(
            "adjustment_number",
            "financial_account_id",
            "direction",
            "adjustment_category",
            "amount",
            "adjustment_status",
            "financial_transaction_id"
        ),
        AuditAction.ACCOUNT_ADJUSTMENT_REJECTED to setOf(
            "adjustment_number",
            "adjustment_status"
        ),
        AuditAction.OWNER_FUNDING_CREATED to setOf(
            "transaction_number",
            "owner_user_id",
            "financial_account_id",
            "owner_transaction_type",
            "amount",
            "transaction_status"
        ),
        AuditAction.OWNER_FUNDING_POSTED to setOf(
            "transaction_number",
            "owner_user_id",
            "financial_account_id",
            "owner_transaction_type",
            "amount",
            "transaction_status",
            "financial_transaction_id"
        ),
        AuditAction.OWNER_FUNDING_REJECTED to setOf(
            "transaction_number",
            "transaction_status"
        ),
        AuditAction.CASH_COUNT_RECORDED to setOf(
            "cash_count_number",
            "financial_account_id",
            "ledger_balance_snapshot",
            "physical_amount",
            "variance_amount",
            "count_status"
        ),
        AuditAction.CASH_COUNT_ADJUSTED to setOf(
            "cash_count_number",
            "financial_account_id",
            "variance_amount",
            "account_adjustment_id",
            "count_status"
        ),
        AuditAction.CASH_COUNT_REJECTED to setOf(
            "cash_count_number",
            "variance_amount",
            "count_status"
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

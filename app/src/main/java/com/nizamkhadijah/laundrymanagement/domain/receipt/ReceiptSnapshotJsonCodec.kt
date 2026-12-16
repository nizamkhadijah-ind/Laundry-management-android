package com.nizamkhadijah.laundrymanagement.domain.receipt

import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

sealed interface ReceiptSnapshotParseResult {
    data class Valid(
        val snapshot: ReceiptSnapshot,
        val canonicalJson: String
    ) : ReceiptSnapshotParseResult

    data class Invalid(val message: String) : ReceiptSnapshotParseResult
}

object ReceiptSnapshotJsonCodec {

    const val SCHEMA_VERSION = 1

    fun serialize(snapshot: ReceiptSnapshot): ReceiptSnapshotParseResult {
        if (snapshot.schemaVersion != SCHEMA_VERSION) {
            return ReceiptSnapshotParseResult.Invalid("schema_version snapshot harus $SCHEMA_VERSION")
        }
        if (snapshot.documentNumber.trim().isEmpty()) {
            return ReceiptSnapshotParseResult.Invalid("document_number snapshot wajib diisi")
        }
        if (snapshot.sourceId.trim().isEmpty() || snapshot.sourceNumber.trim().isEmpty()) {
            return ReceiptSnapshotParseResult.Invalid("source_id dan source_number snapshot wajib diisi")
        }
        if (snapshot.templateId.trim().isEmpty() || snapshot.templateVersionId.trim().isEmpty()) {
            return ReceiptSnapshotParseResult.Invalid("template_id dan template_version_id snapshot wajib diisi")
        }
        if (snapshot.templateVersionNumber <= 0L) {
            return ReceiptSnapshotParseResult.Invalid("template_version_number snapshot harus > 0")
        }
        if (snapshot.businessId.trim().isEmpty() || snapshot.businessName.trim().isEmpty()) {
            return ReceiptSnapshotParseResult.Invalid("Identitas usaha pada snapshot wajib diisi")
        }
        if (snapshot.issuedAtUtcMillis < 0L) {
            return ReceiptSnapshotParseResult.Invalid("issued_at snapshot tidak boleh negatif")
        }
        if (snapshot.subtotalAmount < 0L ||
            snapshot.discountAmount < 0L ||
            snapshot.additionalFeeAmount < 0L ||
            snapshot.grandTotalAmount < 0L ||
            snapshot.receivedAmount < 0L ||
            snapshot.changeAmount < 0L ||
            snapshot.netReceivedAmount < 0L
        ) {
            return ReceiptSnapshotParseResult.Invalid("Nominal snapshot tidak boleh negatif")
        }

        val configResult = ReceiptTemplateConfigJsonCodec.validateAndSerialize(snapshot.templateConfig)
        val validConfig = when (configResult) {
            is ReceiptTemplateConfigParseResult.Valid -> configResult
            is ReceiptTemplateConfigParseResult.Invalid -> {
                return ReceiptSnapshotParseResult.Invalid("Konfigurasi render template tidak valid: ${configResult.message}")
            }
        }

        val root = JSONObject().apply {
            put("schema_version", snapshot.schemaVersion)
            put("document_type", snapshot.documentType.name)
            put("document_number", snapshot.documentNumber.trim())
            put("source", JSONObject().apply {
                put("source_id", snapshot.sourceId.trim())
                put("source_number", snapshot.sourceNumber.trim())
            })
            put("template", JSONObject().apply {
                put("template_id", snapshot.templateId.trim())
                put("template_version_id", snapshot.templateVersionId.trim())
                put("template_version_number", snapshot.templateVersionNumber)
                put("config", JSONObject(validConfig.canonicalJson))
            })
            put("business", JSONObject().apply {
                put("business_id", snapshot.businessId.trim())
                put("business_name", snapshot.businessName.trim())
                put("business_address", snapshot.businessAddress?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                put("business_phone", snapshot.businessPhone?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
            })
            put("customer", JSONObject().apply {
                put("customer_id", snapshot.customerId?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                put("customer_name", snapshot.customerName?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                put("customer_phone", snapshot.customerPhone?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
            })
            put("amounts", JSONObject().apply {
                put("subtotal_amount", snapshot.subtotalAmount)
                put("discount_amount", snapshot.discountAmount)
                put("additional_fee_amount", snapshot.additionalFeeAmount)
                put("grand_total_amount", snapshot.grandTotalAmount)
                put("received_amount", snapshot.receivedAmount)
                put("change_amount", snapshot.changeAmount)
                put("net_received_amount", snapshot.netReceivedAmount)
                put("payment_method_name", snapshot.paymentMethodName?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
            })
            put("render_metadata", JSONObject().apply {
                put("issued_at", snapshot.issuedAtUtcMillis)
                put("paper_width_mm", validConfig.config.paperWidth.widthMm)
                put("cashier_user_id", snapshot.cashierUserId?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                put("cashier_display_name", snapshot.cashierDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
            })
        }

        val normalizedSnapshot = snapshot.copy(
            documentNumber = snapshot.documentNumber.trim(),
            sourceId = snapshot.sourceId.trim(),
            sourceNumber = snapshot.sourceNumber.trim(),
            templateId = snapshot.templateId.trim(),
            templateVersionId = snapshot.templateVersionId.trim(),
            businessId = snapshot.businessId.trim(),
            businessName = snapshot.businessName.trim(),
            businessAddress = snapshot.businessAddress?.trim()?.takeIf { it.isNotEmpty() },
            businessPhone = snapshot.businessPhone?.trim()?.takeIf { it.isNotEmpty() },
            customerId = snapshot.customerId?.trim()?.takeIf { it.isNotEmpty() },
            customerName = snapshot.customerName?.trim()?.takeIf { it.isNotEmpty() },
            customerPhone = snapshot.customerPhone?.trim()?.takeIf { it.isNotEmpty() },
            paymentMethodName = snapshot.paymentMethodName?.trim()?.takeIf { it.isNotEmpty() },
            cashierUserId = snapshot.cashierUserId?.trim()?.takeIf { it.isNotEmpty() },
            cashierDisplayName = snapshot.cashierDisplayName?.trim()?.takeIf { it.isNotEmpty() },
            templateConfig = validConfig.config
        )

        return ReceiptSnapshotParseResult.Valid(
            snapshot = normalizedSnapshot,
            canonicalJson = root.toString()
        )
    }

    fun parse(rawJson: String): ReceiptSnapshotParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ReceiptSnapshotParseResult.Invalid("document_snapshot tidak boleh kosong")
        }
        val root = try {
            JSONTokener(trimmed).nextValue() as? JSONObject
                ?: return ReceiptSnapshotParseResult.Invalid("document_snapshot harus berupa objek JSON")
        } catch (e: JSONException) {
            return ReceiptSnapshotParseResult.Invalid(
                "document_snapshot bukan JSON yang valid: ${e.message ?: "parse error"}"
            )
        }

        val schemaVersion = root.optInt("schema_version", -1)
        if (schemaVersion != SCHEMA_VERSION) {
            return ReceiptSnapshotParseResult.Invalid("schema_version snapshot tidak didukung: $schemaVersion")
        }

        val docType = ReceiptDocumentType.fromStorageOrNull(root.optString("document_type", ""))
            ?: return ReceiptSnapshotParseResult.Invalid("document_type snapshot tidak valid")

        val sourceObj = root.optJSONObject("source")
            ?: return ReceiptSnapshotParseResult.Invalid("Bagian source snapshot tidak ditemukan")
        val templateObj = root.optJSONObject("template")
            ?: return ReceiptSnapshotParseResult.Invalid("Bagian template snapshot tidak ditemukan")
        val configObj = templateObj.optJSONObject("config")
            ?: return ReceiptSnapshotParseResult.Invalid("Konfigurasi template snapshot tidak ditemukan")
        val businessObj = root.optJSONObject("business")
            ?: return ReceiptSnapshotParseResult.Invalid("Bagian business snapshot tidak ditemukan")
        val customerObj = root.optJSONObject("customer")
            ?: return ReceiptSnapshotParseResult.Invalid("Bagian customer snapshot tidak ditemukan")
        val amountsObj = root.optJSONObject("amounts")
            ?: return ReceiptSnapshotParseResult.Invalid("Bagian amounts snapshot tidak ditemukan")
        val renderObj = root.optJSONObject("render_metadata")
            ?: return ReceiptSnapshotParseResult.Invalid("Bagian render_metadata snapshot tidak ditemukan")

        val parsedConfig = when (val cfg = ReceiptTemplateConfigJsonCodec.validateAndCanonicalize(configObj.toString())) {
            is ReceiptTemplateConfigParseResult.Valid -> cfg.config
            is ReceiptTemplateConfigParseResult.Invalid -> {
                return ReceiptSnapshotParseResult.Invalid("template.config snapshot tidak valid: ${cfg.message}")
            }
        }

        fun optNullableString(obj: JSONObject, key: String): String? {
            if (!obj.has(key) || obj.isNull(key)) return null
            return obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
        }

        return serialize(
            ReceiptSnapshot(
                schemaVersion = schemaVersion,
                documentType = docType,
                documentNumber = root.optString("document_number", ""),
                sourceId = sourceObj.optString("source_id", ""),
                sourceNumber = sourceObj.optString("source_number", ""),
                templateId = templateObj.optString("template_id", ""),
                templateVersionId = templateObj.optString("template_version_id", ""),
                templateVersionNumber = templateObj.optLong("template_version_number", -1L),
                businessId = businessObj.optString("business_id", ""),
                businessName = businessObj.optString("business_name", ""),
                businessAddress = optNullableString(businessObj, "business_address"),
                businessPhone = optNullableString(businessObj, "business_phone"),
                customerId = optNullableString(customerObj, "customer_id"),
                customerName = optNullableString(customerObj, "customer_name"),
                customerPhone = optNullableString(customerObj, "customer_phone"),
                subtotalAmount = amountsObj.optLong("subtotal_amount", -1L),
                discountAmount = amountsObj.optLong("discount_amount", -1L),
                additionalFeeAmount = amountsObj.optLong("additional_fee_amount", -1L),
                grandTotalAmount = amountsObj.optLong("grand_total_amount", -1L),
                receivedAmount = amountsObj.optLong("received_amount", -1L),
                changeAmount = amountsObj.optLong("change_amount", -1L),
                netReceivedAmount = amountsObj.optLong("net_received_amount", -1L),
                paymentMethodName = optNullableString(amountsObj, "payment_method_name"),
                cashierUserId = optNullableString(renderObj, "cashier_user_id"),
                cashierDisplayName = optNullableString(renderObj, "cashier_display_name"),
                issuedAtUtcMillis = renderObj.optLong("issued_at", -1L),
                templateConfig = parsedConfig
            )
        )
    }
}

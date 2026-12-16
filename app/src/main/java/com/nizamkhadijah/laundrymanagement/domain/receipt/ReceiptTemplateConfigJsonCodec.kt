package com.nizamkhadijah.laundrymanagement.domain.receipt

import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

sealed interface ReceiptTemplateConfigParseResult {
    data class Valid(
        val config: ReceiptTemplateConfig,
        val canonicalJson: String
    ) : ReceiptTemplateConfigParseResult

    data class Invalid(val message: String) : ReceiptTemplateConfigParseResult
}

object ReceiptTemplateConfigJsonCodec {

    private val allowedTopLevelKeys = setOf(
        "schema_version",
        "paper_width_mm",
        "layout",
        "header_text",
        "footer_text"
    )

    private val requiredLayoutKeys = setOf(
        "show_business_name",
        "show_business_address",
        "show_business_phone",
        "show_customer_name",
        "show_customer_phone",
        "show_cashier_name",
        "show_item_details",
        "show_price_breakdown",
        "show_payment_summary",
        "show_payment_method",
        "show_notes"
    )

    fun validateAndSerialize(config: ReceiptTemplateConfig): ReceiptTemplateConfigParseResult {
        if (config.schemaVersion != ReceiptTemplateDefaults.SCHEMA_VERSION) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "schema_version template tidak didukung: ${config.schemaVersion}"
            )
        }

        val normalizedHeader = config.headerText?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedHeader != null && normalizedHeader.length > ReceiptTemplateDefaults.MAX_HEADER_LENGTH) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "header_text melebihi batas ${ReceiptTemplateDefaults.MAX_HEADER_LENGTH} karakter"
            )
        }

        val normalizedFooter = config.footerText.trim()
        if (normalizedFooter.isEmpty()) {
            return ReceiptTemplateConfigParseResult.Invalid("footer_text wajib diisi")
        }
        if (normalizedFooter.length > ReceiptTemplateDefaults.MAX_FOOTER_LENGTH) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "footer_text melebihi batas ${ReceiptTemplateDefaults.MAX_FOOTER_LENGTH} karakter"
            )
        }

        val canonicalConfig = config.copy(
            headerText = normalizedHeader,
            footerText = normalizedFooter
        )
        return ReceiptTemplateConfigParseResult.Valid(
            config = canonicalConfig,
            canonicalJson = toCanonicalJson(canonicalConfig)
        )
    }

    fun validateAndCanonicalize(rawJson: String): ReceiptTemplateConfigParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ReceiptTemplateConfigParseResult.Invalid("template_config JSON tidak boleh kosong")
        }

        val root = try {
            val parsed = JSONTokener(trimmed).nextValue()
            parsed as? JSONObject
                ?: return ReceiptTemplateConfigParseResult.Invalid("template_config harus berupa objek JSON")
        } catch (e: JSONException) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "template_config bukan JSON yang valid: ${e.message ?: "parse error"}"
            )
        }

        val keys = root.keys().asSequence().toSet()
        val unknownKeys = keys - allowedTopLevelKeys
        if (unknownKeys.isNotEmpty()) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "Properti tidak dikenal pada template_config: ${unknownKeys.sorted().joinToString(", ")}"
            )
        }

        val schemaVersion = readStrictInt(root, "schema_version")
            ?: return ReceiptTemplateConfigParseResult.Invalid("schema_version wajib integer")
        if (schemaVersion != ReceiptTemplateDefaults.SCHEMA_VERSION) {
            return ReceiptTemplateConfigParseResult.Invalid("schema_version harus ${ReceiptTemplateDefaults.SCHEMA_VERSION}")
        }

        val paperWidthMm = readStrictInt(root, "paper_width_mm")
            ?: return ReceiptTemplateConfigParseResult.Invalid("paper_width_mm wajib integer")
        val paperWidth = ReceiptPaperWidth.fromWidthMmOrNull(paperWidthMm)
            ?: return ReceiptTemplateConfigParseResult.Invalid("paper_width_mm hanya mendukung 58 atau 80")

        val layoutObj = root.opt("layout") as? JSONObject
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout wajib berupa objek JSON")
        val layoutKeys = layoutObj.keys().asSequence().toSet()
        val missingLayoutKeys = requiredLayoutKeys - layoutKeys
        if (missingLayoutKeys.isNotEmpty()) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "layout tidak lengkap: ${missingLayoutKeys.sorted().joinToString(", ")}"
            )
        }
        val extraLayoutKeys = layoutKeys - requiredLayoutKeys
        if (extraLayoutKeys.isNotEmpty()) {
            return ReceiptTemplateConfigParseResult.Invalid(
                "Properti layout tidak dikenal: ${extraLayoutKeys.sorted().joinToString(", ")}"
            )
        }

        fun readBool(key: String): Boolean? {
            val raw = layoutObj.opt(key)
            return raw as? Boolean
        }

        val showBusinessName = readBool("show_business_name")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_business_name wajib boolean")
        val showBusinessAddress = readBool("show_business_address")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_business_address wajib boolean")
        val showBusinessPhone = readBool("show_business_phone")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_business_phone wajib boolean")
        val showCustomerName = readBool("show_customer_name")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_customer_name wajib boolean")
        val showCustomerPhone = readBool("show_customer_phone")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_customer_phone wajib boolean")
        val showCashierName = readBool("show_cashier_name")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_cashier_name wajib boolean")
        val showItemDetails = readBool("show_item_details")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_item_details wajib boolean")
        val showPriceBreakdown = readBool("show_price_breakdown")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_price_breakdown wajib boolean")
        val showPaymentSummary = readBool("show_payment_summary")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_payment_summary wajib boolean")
        val showPaymentMethod = readBool("show_payment_method")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_payment_method wajib boolean")
        val showNotes = readBool("show_notes")
            ?: return ReceiptTemplateConfigParseResult.Invalid("layout.show_notes wajib boolean")

        val headerRaw = if (!root.has("header_text") || root.isNull("header_text")) {
            null
        } else {
            val str = root.opt("header_text") as? String
                ?: return ReceiptTemplateConfigParseResult.Invalid("header_text harus berupa string atau null")
            str.trim().takeIf { it.isNotEmpty() }
        }

        val footerRaw = root.opt("footer_text") as? String
            ?: return ReceiptTemplateConfigParseResult.Invalid("footer_text wajib berupa string")

        return validateAndSerialize(
            ReceiptTemplateConfig(
                schemaVersion = schemaVersion,
                paperWidth = paperWidth,
                showBusinessName = showBusinessName,
                showBusinessAddress = showBusinessAddress,
                showBusinessPhone = showBusinessPhone,
                showCustomerName = showCustomerName,
                showCustomerPhone = showCustomerPhone,
                showCashierName = showCashierName,
                showItemDetails = showItemDetails,
                showPriceBreakdown = showPriceBreakdown,
                showPaymentSummary = showPaymentSummary,
                showPaymentMethod = showPaymentMethod,
                showNotes = showNotes,
                headerText = headerRaw,
                footerText = footerRaw
            )
        )
    }

    private fun readStrictInt(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key)
        return when (raw) {
            is Int -> raw
            is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else null
            else -> null
        }
    }

    private fun toCanonicalJson(config: ReceiptTemplateConfig): String {
        val sb = StringBuilder(384)
        sb.append('{')
        sb.append("\"schema_version\":").append(config.schemaVersion).append(',')
        sb.append("\"paper_width_mm\":").append(config.paperWidth.widthMm).append(',')
        sb.append("\"layout\":{")
        sb.append("\"show_business_name\":").append(config.showBusinessName).append(',')
        sb.append("\"show_business_address\":").append(config.showBusinessAddress).append(',')
        sb.append("\"show_business_phone\":").append(config.showBusinessPhone).append(',')
        sb.append("\"show_customer_name\":").append(config.showCustomerName).append(',')
        sb.append("\"show_customer_phone\":").append(config.showCustomerPhone).append(',')
        sb.append("\"show_cashier_name\":").append(config.showCashierName).append(',')
        sb.append("\"show_item_details\":").append(config.showItemDetails).append(',')
        sb.append("\"show_price_breakdown\":").append(config.showPriceBreakdown).append(',')
        sb.append("\"show_payment_summary\":").append(config.showPaymentSummary).append(',')
        sb.append("\"show_payment_method\":").append(config.showPaymentMethod).append(',')
        sb.append("\"show_notes\":").append(config.showNotes)
        sb.append("},")
        sb.append("\"header_text\":").append(
            if (config.headerText == null) "null" else JSONObject.quote(config.headerText)
        ).append(',')
        sb.append("\"footer_text\":").append(JSONObject.quote(config.footerText))
        sb.append('}')
        return sb.toString()
    }
}

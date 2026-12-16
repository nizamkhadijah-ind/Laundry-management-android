package com.nizamkhadijah.laundrymanagement.domain.model

enum class ReceiptDocumentType {
    ORDER_RECEIPT,
    PAYMENT_RECEIPT;

    companion object {
        fun fromStorage(value: String): ReceiptDocumentType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe dokumen nota tidak dikenali atau dinonaktifkan: $value")
        }

        fun fromStorageOrNull(value: String): ReceiptDocumentType? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class ReceiptTemplateStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): ReceiptTemplateStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status template nota tidak dikenali: $value")
        }
    }
}

enum class ReceiptPaperWidth(val widthMm: Int) {
    THERMAL_58MM(58),
    THERMAL_80MM(80);

    companion object {
        fun fromWidthMmOrNull(widthMm: Int): ReceiptPaperWidth? {
            return entries.firstOrNull { it.widthMm == widthMm }
        }
    }
}

data class ReceiptTemplateConfig(
    val schemaVersion: Int = ReceiptTemplateDefaults.SCHEMA_VERSION,
    val paperWidth: ReceiptPaperWidth = ReceiptPaperWidth.THERMAL_58MM,
    val showBusinessName: Boolean = true,
    val showBusinessAddress: Boolean = true,
    val showBusinessPhone: Boolean = true,
    val showCustomerName: Boolean = true,
    val showCustomerPhone: Boolean = true,
    val showCashierName: Boolean = true,
    val showItemDetails: Boolean = true,
    val showPriceBreakdown: Boolean = true,
    val showPaymentSummary: Boolean = true,
    val showPaymentMethod: Boolean = true,
    val showNotes: Boolean = true,
    val headerText: String? = null,
    val footerText: String = ReceiptTemplateDefaults.DEFAULT_FOOTER_TEXT
)

object ReceiptTemplateDefaults {
    const val SCHEMA_VERSION = 1
    const val MAX_HEADER_LENGTH = 200
    const val MAX_FOOTER_LENGTH = 300

    const val DEFAULT_ORDER_TEMPLATE_NAME = "Nota Pesanan Default"
    const val DEFAULT_PAYMENT_TEMPLATE_NAME = "Bukti Pembayaran Default"
    const val DEFAULT_FOOTER_TEXT = "Terima kasih telah mempercayakan cucian Anda kepada kami."

    val DEFAULT_ORDER_CONFIG = ReceiptTemplateConfig(
        schemaVersion = SCHEMA_VERSION,
        paperWidth = ReceiptPaperWidth.THERMAL_58MM,
        showBusinessName = true,
        showBusinessAddress = true,
        showBusinessPhone = true,
        showCustomerName = true,
        showCustomerPhone = true,
        showCashierName = true,
        showItemDetails = true,
        showPriceBreakdown = true,
        showPaymentSummary = true,
        showPaymentMethod = false,
        showNotes = true,
        headerText = "NOTA PESANAN",
        footerText = DEFAULT_FOOTER_TEXT
    )

    val DEFAULT_PAYMENT_CONFIG = ReceiptTemplateConfig(
        schemaVersion = SCHEMA_VERSION,
        paperWidth = ReceiptPaperWidth.THERMAL_58MM,
        showBusinessName = true,
        showBusinessAddress = true,
        showBusinessPhone = true,
        showCustomerName = true,
        showCustomerPhone = true,
        showCashierName = true,
        showItemDetails = false,
        showPriceBreakdown = true,
        showPaymentSummary = true,
        showPaymentMethod = true,
        showNotes = true,
        headerText = "BUKTI PEMBAYARAN",
        footerText = DEFAULT_FOOTER_TEXT
    )

    const val DEFAULT_ORDER_TEMPLATE_CONFIG_JSON =
        "{\"schema_version\":1,\"paper_width_mm\":58,\"layout\":{\"show_business_name\":true,\"show_business_address\":true,\"show_business_phone\":true,\"show_customer_name\":true,\"show_customer_phone\":true,\"show_cashier_name\":true,\"show_item_details\":true,\"show_price_breakdown\":true,\"show_payment_summary\":true,\"show_payment_method\":false,\"show_notes\":true},\"header_text\":\"NOTA PESANAN\",\"footer_text\":\"Terima kasih telah mempercayakan cucian Anda kepada kami.\"}"

    const val DEFAULT_PAYMENT_TEMPLATE_CONFIG_JSON =
        "{\"schema_version\":1,\"paper_width_mm\":58,\"layout\":{\"show_business_name\":true,\"show_business_address\":true,\"show_business_phone\":true,\"show_customer_name\":true,\"show_customer_phone\":true,\"show_cashier_name\":true,\"show_item_details\":false,\"show_price_breakdown\":true,\"show_payment_summary\":true,\"show_payment_method\":true,\"show_notes\":true},\"header_text\":\"BUKTI PEMBAYARAN\",\"footer_text\":\"Terima kasih telah mempercayakan cucian Anda kepada kami.\"}"
}

data class ReceiptTemplate(
    val id: String,
    val businessId: String,
    val templateName: String,
    val documentType: ReceiptDocumentType,
    val isDefault: Boolean,
    val status: ReceiptTemplateStatus,
    val createdAt: Long,
    val updatedAt: Long
)

data class ReceiptTemplateVersion(
    val id: String,
    val businessId: String,
    val templateId: String,
    val versionNumber: Long,
    val templateConfigJson: String,
    val parsedConfig: ReceiptTemplateConfig,
    val effectiveFrom: Long,
    val effectiveUntil: Long?,
    val createdByUserId: String?,
    val createdAt: Long
)

data class ReceiptTemplateWithCurrentVersion(
    val template: ReceiptTemplate,
    val currentVersion: ReceiptTemplateVersion
)

sealed interface ReceiptTemplateListResult {
    data class Success(val templates: List<ReceiptTemplateWithCurrentVersion>) : ReceiptTemplateListResult
    data object InvalidInput : ReceiptTemplateListResult
    data object UnauthenticatedSession : ReceiptTemplateListResult
    data object InvalidSession : ReceiptTemplateListResult
    data object ActorNotActiveUser : ReceiptTemplateListResult
    data object TenantMismatch : ReceiptTemplateListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReceiptTemplateListResult
}

sealed interface ReceiptTemplateMutationResult {
    data class Success(
        val template: ReceiptTemplate,
        val version: ReceiptTemplateVersion
    ) : ReceiptTemplateMutationResult

    data class ValidationError(val message: String) : ReceiptTemplateMutationResult
    data object NotFound : ReceiptTemplateMutationResult
    data object LastActiveTemplateCannotBeDeactivated : ReceiptTemplateMutationResult
    data object UnauthenticatedSession : ReceiptTemplateMutationResult
    data object InvalidSession : ReceiptTemplateMutationResult
    data object ActorNotActiveOwner : ReceiptTemplateMutationResult
    data object TenantMismatch : ReceiptTemplateMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReceiptTemplateMutationResult
}

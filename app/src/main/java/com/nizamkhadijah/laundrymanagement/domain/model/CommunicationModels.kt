package com.nizamkhadijah.laundrymanagement.domain.model

enum class MessageCategory {
    OPERATIONAL,
    PROMOTIONAL;

    companion object {
        fun fromStorage(value: String): MessageCategory =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Kategori pesan tidak dikenali: $value")
    }
}

enum class MessageTemplateStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): MessageTemplateStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status template pesan tidak dikenali: $value")
    }
}

enum class CommunicationChannel {
    WHATSAPP,
    SMS,
    OTHER;

    companion object {
        fun fromStorage(value: String): CommunicationChannel =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Kanal komunikasi tidak dikenali: $value")
    }
}

enum class CommunicationLogStatus {
    PREPARED,
    OPENED,
    CONFIRMED_SENT,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == CONFIRMED_SENT || this == CANCELLED

    companion object {
        fun fromStorage(value: String): CommunicationLogStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status log komunikasi tidak dikenali: $value")
    }
}

data class MessageTemplate(
    val id: String,
    val businessId: String,
    val templateCode: String,
    val templateName: String,
    val messageCategory: MessageCategory,
    val messageContent: String,
    val status: MessageTemplateStatus,
    val createdAt: Long,
    val updatedAt: Long
)

data class CommunicationLog(
    val id: String,
    val businessId: String,
    val customerId: String?,
    val messageTemplateId: String?,
    val promotionCommunicationId: String?,
    val channel: CommunicationChannel,
    val messageCategory: MessageCategory,
    val messageSnapshot: String,
    val status: CommunicationLogStatus,
    val preparedByUserId: String?,
    val preparedAt: Long,
    val openedAt: Long?,
    val confirmedSentAt: Long?
)

data class CommunicationLogItem(
    val log: CommunicationLog,
    val customerName: String?,
    val customerPhone: String?,
    val templateName: String?,
    val preparedByName: String?
)

/**
 * Safe allowlist of placeholders for WhatsApp message templates (M6-03).
 */
object MessageTemplateVariables {
    const val CUSTOMER_NAME = "nama_pelanggan"
    const val ORDER_NUMBER = "nomor_pesanan"
    const val ORDER_STATUS = "status_pesanan"
    const val TOTAL_AMOUNT = "total_tagihan"
    const val REMAINING_AMOUNT = "sisa_tagihan"
    const val ESTIMATED_COMPLETION = "estimasi_selesai"
    const val BUSINESS_NAME = "nama_usaha"
    const val PAYMENT_NUMBER = "nomor_pembayaran"

    val allowedKeys: Set<String> = setOf(
        CUSTOMER_NAME,
        ORDER_NUMBER,
        ORDER_STATUS,
        TOTAL_AMOUNT,
        REMAINING_AMOUNT,
        ESTIMATED_COMPLETION,
        BUSINESS_NAME,
        PAYMENT_NUMBER
    )

    private val placeholderRegex = Regex("\\{([^{}]*)\\}")

    fun extractPlaceholders(template: String): List<String> =
        placeholderRegex.findAll(template).map { it.groupValues[1].trim() }.toList()

    fun findUnknownPlaceholders(template: String): List<String> =
        extractPlaceholders(template).filter { it.isEmpty() || it !in allowedKeys }.distinct()

    data class RenderResult(
        val renderedMessage: String,
        val unknownPlaceholders: List<String>,
        val missingValueKeys: List<String>
    ) {
        val isValid: Boolean
            get() = unknownPlaceholders.isEmpty() && missingValueKeys.isEmpty() && renderedMessage.isNotBlank()
    }

    fun render(
        templateContent: String,
        values: Map<String, String?>
    ): RenderResult {
        val unknown = mutableListOf<String>()
        val missing = mutableListOf<String>()

        val rendered = placeholderRegex.replace(templateContent) { match ->
            val rawKey = match.groupValues[1].trim()
            if (rawKey.isEmpty() || rawKey !in allowedKeys) {
                unknown.add(rawKey.ifEmpty { "<kosong>" })
                match.value
            } else {
                val resolved = values[rawKey]?.trim().orEmpty()
                if (resolved.isEmpty()) {
                    missing.add(rawKey)
                    ""
                } else {
                    resolved
                }
            }
        }.replace(Regex("[ \\t]{2,}"), " ").trim()

        return RenderResult(
            renderedMessage = rendered,
            unknownPlaceholders = unknown.distinct(),
            missingValueKeys = missing.distinct()
        )
    }

    fun validateTemplateContent(templateContent: String): String? {
        val trimmed = templateContent.trim()
        if (trimmed.isEmpty()) return "Isi template pesan tidak boleh kosong."
        if (trimmed.length > 2000) return "Isi template pesan maksimal 2000 karakter."
        val unclosedOpen = trimmed.count { it == '{' }
        val unclosedClose = trimmed.count { it == '}' }
        if (unclosedOpen != unclosedClose) {
            return "Tanda kurung kurawal '{' dan '}' tidak seimbang."
        }
        val unknown = findUnknownPlaceholders(trimmed)
        if (unknown.isNotEmpty()) {
            return "Variabel template tidak dikenali: ${unknown.joinToString(", ") { "{$it}" }}"
        }
        return null
    }
}

object WhatsAppPhoneFormatter {
    sealed interface ValidationResult {
        data class Valid(val e164Digits: String, val display: String) : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }

    fun normalizeAndValidate(rawPhone: String?): ValidationResult {
        val raw = rawPhone?.trim().orEmpty()
        if (raw.isEmpty()) {
            return ValidationResult.Invalid("Nomor telepon pelanggan belum tersedia.")
        }
        val hasLetters = raw.any { it.isLetter() }
        if (hasLetters) {
            return ValidationResult.Invalid("Nomor telepon mengandung karakter huruf yang tidak valid.")
        }
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) {
            return ValidationResult.Invalid("Nomor telepon tidak mengandung angka yang valid.")
        }
        val normalized = when {
            digits.startsWith("00") -> digits.drop(2)
            digits.startsWith("0") -> "62${digits.drop(1)}"
            digits.startsWith("8") -> "62$digits"
            else -> digits
        }
        if (normalized.length < 9 || normalized.length > 15) {
            return ValidationResult.Invalid("Panjang nomor WhatsApp tidak valid (${normalized.length} digit).")
        }
        return ValidationResult.Valid(e164Digits = normalized, display = "+$normalized")
    }
}

object DefaultMessageTemplates {
    data class Spec(
        val templateCode: String,
        val templateName: String,
        val category: MessageCategory,
        val content: String
    )

    val specs: List<Spec> = listOf(
        Spec(
            templateCode = "ORDER_READY_PICKUP",
            templateName = "Pesanan Siap Diambil",
            category = MessageCategory.OPERATIONAL,
            content = "Halo {nama_pelanggan}, pesanan laundry Anda {nomor_pesanan} sudah selesai dan siap diambil di {nama_usaha}. Total tagihan: {total_tagihan}. Terima kasih."
        ),
        Spec(
            templateCode = "ORDER_DELAY_NOTICE",
            templateName = "Informasi Keterlambatan Pesanan",
            category = MessageCategory.OPERATIONAL,
            content = "Halo {nama_pelanggan}, mohon maaf pesanan {nomor_pesanan} di {nama_usaha} sedang dalam proses penyelesaian (status: {status_pesanan}). Estimasi selesai: {estimasi_selesai}. Terima kasih atas pengertiannya."
        ),
        Spec(
            templateCode = "PAYMENT_REMINDER",
            templateName = "Pengingat Tagihan / Pembayaran",
            category = MessageCategory.OPERATIONAL,
            content = "Halo {nama_pelanggan}, kami mengingatkan tagihan pesanan {nomor_pesanan} di {nama_usaha} dengan sisa pembayaran {sisa_tagihan}. Mohon konfirmasi jika sudah melakukan pembayaran."
        ),
        Spec(
            templateCode = "ORDER_RECEIVED_CONFIRM",
            templateName = "Konfirmasi Pesanan Diterima",
            category = MessageCategory.OPERATIONAL,
            content = "Halo {nama_pelanggan}, pesanan {nomor_pesanan} telah diterima oleh {nama_usaha}. Total: {total_tagihan}, estimasi selesai: {estimasi_selesai}. Terima kasih."
        )
    )
}

sealed interface MessageTemplateMutationResult {
    data class Success(val template: MessageTemplate) : MessageTemplateMutationResult
    data class InvalidInput(val message: String) : MessageTemplateMutationResult
    data object DuplicateTemplateCode : MessageTemplateMutationResult
    data object NotFound : MessageTemplateMutationResult
    data object UnauthenticatedSession : MessageTemplateMutationResult
    data object InvalidSession : MessageTemplateMutationResult
    data object ActorNotActiveOwner : MessageTemplateMutationResult
    data object TenantMismatch : MessageTemplateMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : MessageTemplateMutationResult
}

sealed interface CommunicationMutationResult {
    data class Success(val log: CommunicationLog) : CommunicationMutationResult
    data class InvalidInput(val message: String) : CommunicationMutationResult
    data class MarketingConsentRequired(val message: String) : CommunicationMutationResult
    data class InvalidStateTransition(val message: String) : CommunicationMutationResult
    data object NotFound : CommunicationMutationResult
    data object UnauthenticatedSession : CommunicationMutationResult
    data object InvalidSession : CommunicationMutationResult
    data object ActorNotAuthorized : CommunicationMutationResult
    data object TenantMismatch : CommunicationMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CommunicationMutationResult
}

sealed interface CommunicationQueryResult<out T> {
    data class Success<T>(val data: T) : CommunicationQueryResult<T>
    data object UnauthenticatedSession : CommunicationQueryResult<Nothing>
    data object InvalidSession : CommunicationQueryResult<Nothing>
    data object ActorNotAuthorized : CommunicationQueryResult<Nothing>
    data object TenantMismatch : CommunicationQueryResult<Nothing>
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CommunicationQueryResult<Nothing>
}

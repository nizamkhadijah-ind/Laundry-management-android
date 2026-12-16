package com.nizamkhadijah.laundrymanagement.domain.model

enum class DocumentType {
    ORDER,
    RECEIPT,
    PAYMENT,
    EXPENSE,
    SETTLEMENT,
    REFUND,
    RECEIVABLE,
    DEPOSIT_TRANSFER,
    CREDIT_TRANSFER,
    ACCOUNT_TRANSFER,
    ACCOUNT_ADJUSTMENT,
    OWNER_FUNDING,
    CASH_COUNT,
    SUPPLIER_PAYMENT,
    OTHER
}

enum class SequenceResetPolicy {
    NEVER,
    YEARLY,
    MONTHLY
}

object DocumentNumberDefaults {
    const val ORDER_DEFAULT_PREFIX = "ORD"
    const val ORDER_DEFAULT_PADDING_LENGTH = 6
    val ORDER_DEFAULT_RESET_POLICY = SequenceResetPolicy.MONTHLY

    const val DEPOSIT_TRANSFER_PREFIX = "DTR"
    const val DEPOSIT_TRANSFER_PADDING_LENGTH = 6
    val DEPOSIT_TRANSFER_RESET_POLICY = SequenceResetPolicy.NEVER

    const val MIN_PADDING_LENGTH = 1
    const val MAX_PADDING_LENGTH = 12
    const val MIN_PREFIX_LENGTH = 1
    const val MAX_PREFIX_LENGTH = 10
    const val EXHAUSTED_SENTINEL = Long.MAX_VALUE
}

data class DocumentNumberAllocationRequest(
    val businessId: String,
    val documentType: DocumentType,
    val documentCreatedAtUtcMillis: Long,
    val prefix: String? = null,
    val paddingLength: Int,
    val resetPolicy: SequenceResetPolicy,
    val updatedAtUtcMillis: Long = documentCreatedAtUtcMillis
)

data class AllocatedDocumentNumber(
    val sequenceId: String,
    val businessId: String,
    val documentType: DocumentType,
    val periodKey: String,
    val sequenceValue: Long,
    val formattedNumber: String,
    val rawPrefix: String?,
    val effectivePrefix: String?,
    val paddingLength: Int,
    val resetPolicy: SequenceResetPolicy
)

sealed class DocumentNumberAllocationException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause) {

    class TransactionRequiredException(message: String) :
        DocumentNumberAllocationException(message)

    class InvalidAllocationInputException(message: String) :
        DocumentNumberAllocationException(message)

    class BusinessNotFoundException(message: String) :
        DocumentNumberAllocationException(message)

    class InvalidBusinessTimezoneException(message: String, cause: Throwable? = null) :
        DocumentNumberAllocationException(message, cause)

    class SequenceConfigurationConflictException(message: String, cause: Throwable? = null) :
        DocumentNumberAllocationException(message, cause)

    class SequenceExhaustedException(message: String) :
        DocumentNumberAllocationException(message)
}

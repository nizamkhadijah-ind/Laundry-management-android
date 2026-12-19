package com.nizamkhadijah.laundrymanagement.domain.model

data class ReceiptSnapshot(
    val schemaVersion: Int = 1,
    val documentType: ReceiptDocumentType,
    val documentNumber: String,
    val sourceId: String,
    val sourceNumber: String,
    val templateId: String,
    val templateVersionId: String,
    val templateVersionNumber: Long,
    val businessId: String,
    val businessName: String,
    val businessAddress: String?,
    val businessPhone: String?,
    val customerId: String?,
    val customerName: String?,
    val customerPhone: String?,
    val subtotalAmount: Long,
    val discountAmount: Long,
    val additionalFeeAmount: Long,
    val grandTotalAmount: Long,
    val receivedAmount: Long,
    val changeAmount: Long,
    val netReceivedAmount: Long,
    val paymentMethodName: String?,
    val cashierUserId: String?,
    val cashierDisplayName: String?,
    val issuedAtUtcMillis: Long,
    val templateConfig: ReceiptTemplateConfig
)

data class ReceiptDocument(
    val id: String,
    val businessId: String,
    val documentNumber: String,
    val documentType: ReceiptDocumentType,
    val templateVersionId: String,
    val orderId: String?,
    val paymentId: String?,
    val documentSnapshotJson: String,
    val parsedSnapshot: ReceiptSnapshot,
    val fileAttachmentId: String?,
    val issuedAt: Long,
    val createdByUserId: String?
)

sealed interface IssueReceiptResult {
    data class Success(val document: ReceiptDocument) : IssueReceiptResult
    data class ValidationError(val message: String) : IssueReceiptResult
    data object SourceNotFound : IssueReceiptResult
    data object PaymentNotConfirmed : IssueReceiptResult
    data object ActiveTemplateNotFound : IssueReceiptResult
    data object AttachmentNotActiveOrNotFound : IssueReceiptResult
    data object UnauthenticatedSession : IssueReceiptResult
    data object InvalidSession : IssueReceiptResult
    data object ActorNotActiveUser : IssueReceiptResult
    data object PermissionDenied : IssueReceiptResult
    data object TenantMismatch : IssueReceiptResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : IssueReceiptResult
}

sealed interface ReceiptDocumentReadResult {
    data class Found(val document: ReceiptDocument) : ReceiptDocumentReadResult
    data object NotFound : ReceiptDocumentReadResult
    data object InvalidInput : ReceiptDocumentReadResult
    data object UnauthenticatedSession : ReceiptDocumentReadResult
    data object InvalidSession : ReceiptDocumentReadResult
    data object ActorNotActiveUser : ReceiptDocumentReadResult
    data object PermissionDenied : ReceiptDocumentReadResult
    data object TenantMismatch : ReceiptDocumentReadResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReceiptDocumentReadResult
}

sealed interface ReceiptDocumentListResult {
    data class Success(val documents: List<ReceiptDocument>) : ReceiptDocumentListResult
    data object InvalidInput : ReceiptDocumentListResult
    data object UnauthenticatedSession : ReceiptDocumentListResult
    data object InvalidSession : ReceiptDocumentListResult
    data object ActorNotActiveUser : ReceiptDocumentListResult
    data object PermissionDenied : ReceiptDocumentListResult
    data object TenantMismatch : ReceiptDocumentListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReceiptDocumentListResult
}

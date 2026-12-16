package com.nizamkhadijah.laundrymanagement.domain.model

import java.io.File

enum class AttachmentType {
    PHOTO,
    PAYMENT_PROOF,
    DOCUMENT,
    OTHER;

    companion object {
        fun fromStorage(value: String): AttachmentType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe lampiran tidak dikenali: $value")
        }
    }
}

enum class AttachmentStatus {
    ACTIVE,
    MISSING,
    DELETED;

    companion object {
        fun fromStorage(value: String): AttachmentStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status lampiran tidak dikenali: $value")
        }
    }
}

data class Attachment(
    val id: String,
    val businessId: String,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val storagePath: String,
    val checksumSha256: String,
    val attachmentType: AttachmentType,
    val status: AttachmentStatus,
    val createdByUserId: String?,
    val createdAt: Long
)

sealed interface AttachmentImportResult {
    data class Success(val attachment: Attachment) : AttachmentImportResult
    data class InvalidInput(val message: String) : AttachmentImportResult
    data object UnauthenticatedSession : AttachmentImportResult
    data object InvalidSession : AttachmentImportResult
    data object ActorNotActiveUser : AttachmentImportResult
    data object TenantMismatch : AttachmentImportResult
    data class PermissionDenied(val message: String, val cause: Throwable? = null) : AttachmentImportResult
    data class StorageWriteFailed(val message: String, val cause: Throwable? = null) : AttachmentImportResult
    data class ChecksumMismatch(val expectedSha256: String?, val actualSha256: String) : AttachmentImportResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : AttachmentImportResult
}

sealed interface AttachmentAccessResult {
    data class ValidFile(val attachment: Attachment, val file: File) : AttachmentAccessResult
    data class MissingOrCorruptedFile(val attachment: Attachment, val reason: String) : AttachmentAccessResult
    data class Deleted(val attachment: Attachment) : AttachmentAccessResult
    data object NotFound : AttachmentAccessResult
    data object InvalidInput : AttachmentAccessResult
    data object UnauthenticatedSession : AttachmentAccessResult
    data object InvalidSession : AttachmentAccessResult
    data object ActorNotActiveUser : AttachmentAccessResult
    data object TenantMismatch : AttachmentAccessResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : AttachmentAccessResult
}

sealed interface AttachmentStatusMutationResult {
    data class Success(val attachment: Attachment) : AttachmentStatusMutationResult
    data object NotFound : AttachmentStatusMutationResult
    data object InvalidInput : AttachmentStatusMutationResult
    data object UnauthenticatedSession : AttachmentStatusMutationResult
    data object InvalidSession : AttachmentStatusMutationResult
    data object ActorNotActiveOwner : AttachmentStatusMutationResult
    data object TenantMismatch : AttachmentStatusMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : AttachmentStatusMutationResult
}

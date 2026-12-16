package com.nizamkhadijah.laundrymanagement.data.repository

import android.net.Uri
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentAccessResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentImportResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatusMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import java.io.InputStream

interface AttachmentRepository {

    suspend fun importFromUri(
        businessId: String,
        uri: Uri,
        fileName: String,
        mimeType: String,
        attachmentType: AttachmentType,
        expectedSha256: String? = null
    ): AttachmentImportResult

    suspend fun importFromStream(
        businessId: String,
        fileName: String,
        mimeType: String,
        attachmentType: AttachmentType,
        expectedSha256: String? = null,
        openStream: () -> InputStream
    ): AttachmentImportResult

    suspend fun openVerifiedAttachment(
        businessId: String,
        attachmentId: String
    ): AttachmentAccessResult

    suspend fun markAttachmentDeleted(
        businessId: String,
        attachmentId: String
    ): AttachmentStatusMutationResult
}

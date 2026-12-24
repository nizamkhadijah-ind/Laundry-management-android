package com.nizamkhadijah.laundrymanagement.data.backup

import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec.Companion.toLowerHex
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreFailureReason
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale

data class StagedAttachmentsResult(
    val stagedAttachmentsRootDir: File,
    val verifiedCount: Int,
    val totalBytes: Long
)

/**
 * Stages verified extracted attachments into an isolated restore staging root using the exact
 * managed relative path hierarchy (`<businessId>/<attachmentId><ext>`), cross-checking every
 * `ACTIVE` database row against manifest entries and physical extracted files without touching
 * `<filesDir>/zamira_attachments/`.
 */
class RestoreAttachmentStager {

    fun stageAndVerifyAttachments(
        dbActiveAttachments: List<AttachmentEntity>,
        manifest: BackupManifest,
        extractedAttachmentsById: Map<String, File>,
        stagedAttachmentsRootDir: File,
        onAttachmentStaged: (processed: Int, total: Int) -> Unit = { _, _ -> },
        checkCancelled: () -> Unit = {}
    ): StagedAttachmentsResult {
        checkCancelled()

        val manifestById = manifest.attachments.associateBy { it.attachmentId }
        if (manifestById.size != manifest.attachments.size) {
            throw RestoreExecutionException(
                RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                "Manifest memiliki entri lampiran duplikat."
            )
        }

        val dbActiveById = dbActiveAttachments.associateBy { it.id }
        if (dbActiveById.size != manifestById.size) {
            throw RestoreExecutionException(
                RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                "Jumlah lampiran ACTIVE di database (${dbActiveById.size}) tidak cocok dengan manifest (${manifestById.size})."
            )
        }

        if (stagedAttachmentsRootDir.exists()) {
            stagedAttachmentsRootDir.deleteRecursively()
        }
        if (!stagedAttachmentsRootDir.mkdirs() && !stagedAttachmentsRootDir.exists()) {
            throw RestoreExecutionException(
                RestoreFailureReason.INSUFFICIENT_STORAGE,
                "Gagal menyiapkan direktori staging lampiran untuk restore."
            )
        }
        val canonicalStagingRoot = stagedAttachmentsRootDir.canonicalFile
        if (Files.isSymbolicLink(canonicalStagingRoot.toPath())) {
            throw RestoreExecutionException(
                RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                "Direktori staging lampiran tidak boleh berupa symbolic link."
            )
        }

        var totalBytes = 0L
        val totalCount = dbActiveAttachments.size
        dbActiveAttachments.forEachIndexed { index, entity ->
            checkCancelled()

            val manifestEntry = manifestById[entity.id]
                ?: throw RestoreExecutionException(
                    RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                    "Lampiran ACTIVE '${entity.id}' ada di database tetapi tidak tercantum pada manifest arsip."
                )

            if (manifestEntry.businessId != entity.businessId) {
                throw RestoreExecutionException(
                    RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                    "Identitas usaha lampiran '${entity.id}' tidak konsisten antara database dan manifest."
                )
            }
            if (manifestEntry.sizeBytes != entity.fileSizeBytes ||
                !manifestEntry.sha256.equals(entity.checksumSha256, ignoreCase = true)
            ) {
                throw RestoreExecutionException(
                    RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                    "Metadata ukuran/checksum lampiran '${entity.id}' di database berbeda dari manifest arsip."
                )
            }

            val storagePath = entity.storagePath
            if (!AttachmentStorageManager.isValidManagedRelativePath(storagePath) ||
                storagePath.contains("/.tmp.") ||
                storagePath.startsWith(".tmp.") ||
                !storagePath.startsWith("${entity.businessId}/")
            ) {
                throw RestoreExecutionException(
                    RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                    "Path relatif lampiran '${entity.id}' tidak valid (${entity.storagePath})."
                )
            }

            val extractedSource = extractedAttachmentsById[entity.id]
                ?: throw RestoreExecutionException(
                    RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                    "File fisik lampiran '${entity.fileName}' (${entity.id}) tidak ditemukan hasil ekstraksi arsip."
                )
            if (!extractedSource.isFile || Files.isSymbolicLink(extractedSource.toPath())) {
                throw RestoreExecutionException(
                    RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                    "File ekstraksi lampiran '${entity.id}' tidak valid."
                )
            }

            val rawTarget = File(canonicalStagingRoot, storagePath)
            val canonicalTarget = rawTarget.canonicalFile
            if (!canonicalTarget.path.startsWith("${canonicalStagingRoot.path}${File.separator}")) {
                throw RestoreExecutionException(
                    RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                    "Target staging lampiran '${entity.id}' keluar dari direktori staging yang aman."
                )
            }
            canonicalTarget.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.INSUFFICIENT_STORAGE,
                        "Gagal membuat subdirektori staging untuk lampiran '${entity.id}'."
                    )
                }
            }

            val (writtenBytes, writtenSha) = copyAndHashFile(extractedSource, canonicalTarget, checkCancelled)
            if (writtenBytes != entity.fileSizeBytes ||
                writtenSha != entity.checksumSha256.lowercase(Locale.ROOT)
            ) {
                canonicalTarget.delete()
                throw RestoreExecutionException(
                    RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                    "Verifikasi ukuran/checksum staging lampiran '${entity.id}' gagal."
                )
            }
            totalBytes += writtenBytes
            onAttachmentStaged(index + 1, totalCount)
        }

        return StagedAttachmentsResult(
            stagedAttachmentsRootDir = canonicalStagingRoot,
            verifiedCount = totalCount,
            totalBytes = totalBytes
        )
    }

    private fun copyAndHashFile(
        source: File,
        target: File,
        checkCancelled: () -> Unit
    ): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var total = 0L
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        checkCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                            total += read.toLong()
                        }
                    }
                    output.flush()
                    try {
                        output.fd.sync()
                    } catch (_: IOException) {
                    }
                }
            }
        } catch (io: IOException) {
            if (target.exists()) target.delete()
            val isSpace = EncryptedBackupArchiveCodec.isInsufficientSpaceError(io)
            throw RestoreExecutionException(
                if (isSpace) RestoreFailureReason.INSUFFICIENT_STORAGE else RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID,
                "Gagal menulis staging lampiran: ${io.message ?: "IO error"}",
                io
            )
        }
        return total to digest.digest().toLowerHex()
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 32 * 1024
    }
}

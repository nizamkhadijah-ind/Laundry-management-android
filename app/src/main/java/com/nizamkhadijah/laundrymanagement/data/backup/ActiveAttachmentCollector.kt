package com.nizamkhadijah.laundrymanagement.data.backup

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationAccess
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.ManagedFileVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.ManifestAttachmentEntry
import com.nizamkhadijah.laundrymanagement.domain.backup.ManifestDatabaseEntry
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class CollectedBackupPayload(
    val payloadZipFile: File,
    val manifest: BackupManifest
)

/**
 * Collects strictly `ACTIVE` attachments recorded in [AppDatabase] and packages them alongside
 * the verified SQLite snapshot and `manifest.json` while holding exclusive DB maintenance and
 * attachment snapshot accesses. Staging directories/temp files are strictly excluded.
 */
class ActiveAttachmentCollector(
    private val database: AppDatabase,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val attachmentOperationCoordinator: AttachmentOperationCoordinator,
    private val attachmentStorageManager: AttachmentStorageManager
) {

    /**
     * Phase A step (requires BOTH exclusive DB maintenance and attachment snapshot gates):
     * snapshots all `ACTIVE` attachment metadata rows from Room so DB snapshot and attachment
     * file list reflect the exact same transactional state.
     */
    fun collectActiveAttachmentMetadata(
        databaseAccess: DatabaseOperationAccess,
        checkCancelled: () -> Unit = {}
    ): List<AttachmentEntity> {
        return databaseOperationCoordinator.withDatabaseOperationBlocking(databaseAccess) {
            checkCancelled()
            database.attachmentDao().listAllByStatusSync(STATUS_ACTIVE)
        }
    }

    /**
     * Phase B step (runs after DB maintenance is released, while holding the exclusive
     * [AttachmentOperationCoordinator] snapshot gate so physical files and attachment statuses
     * remain frozen): verifies every snapshotted `ACTIVE` attachment file and packages the
     * DB snapshot, verified attachments, and `manifest.json` into [outputPayloadZipFile].
     */
    fun verifyAndPackageAttachmentsPayload(
        attachmentAccess: AttachmentOperationAccess,
        activeEntities: List<AttachmentEntity>,
        backupId: String,
        createdAtUtcMillis: Long,
        appVersionName: String,
        kdfParameters: BackupKdfParameters,
        databaseSnapshot: DatabaseSnapshotResult,
        outputPayloadZipFile: File,
        onAttachmentProcessed: (processed: Int, total: Int) -> Unit = { _, _ -> },
        checkCancelled: () -> Unit = {}
    ): CollectedBackupPayload {
        return attachmentOperationCoordinator.withAttachmentOperationBlocking(attachmentAccess) {
            checkCancelled()
            val totalAttachments = activeEntities.size
            val verifiedEntries = ArrayList<Pair<ManifestAttachmentEntry, File>>(totalAttachments)
            val usedArchivePaths = HashSet<String>(totalAttachments + 4)
            usedArchivePaths.add(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME)
            usedArchivePaths.add(EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME)

            val stagingRootPath = "${attachmentStorageManager.stagingRootDir.canonicalPath}${File.separator}"
            val activeRootPath = "${attachmentStorageManager.rootDir.canonicalPath}${File.separator}"

            activeEntities.forEachIndexed { index, entity ->
                checkCancelled()
                val storagePath = entity.storagePath
                if (!AttachmentStorageManager.isValidManagedRelativePath(storagePath) ||
                    storagePath.contains("/.tmp.") ||
                    storagePath.startsWith(".tmp.")
                ) {
                    throw BackupExecutionException(
                        BackupFailureReason.ATTACHMENT_UNSAFE_PATH,
                        "Path lampiran ACTIVE '${entity.id}' tidak valid atau mengarah ke file sementara."
                    )
                }

                val verification = attachmentStorageManager.resolveAndVerifyExistingFile(
                    storagePath = storagePath,
                    expectedSizeBytes = entity.fileSizeBytes,
                    expectedChecksumSha256 = entity.checksumSha256
                )
                val verifiedFile = when (verification) {
                    is ManagedFileVerificationOutcome.Valid -> verification.file
                    is ManagedFileVerificationOutcome.Missing -> {
                        throw BackupExecutionException(
                            BackupFailureReason.ATTACHMENT_MISSING_OR_CORRUPT,
                            "Lampiran ACTIVE '${entity.fileName}' (${entity.id}) hilang: ${verification.reason}"
                        )
                    }
                    is ManagedFileVerificationOutcome.Corrupted -> {
                        throw BackupExecutionException(
                            BackupFailureReason.ATTACHMENT_MISSING_OR_CORRUPT,
                            "Lampiran ACTIVE '${entity.fileName}' (${entity.id}) rusak/tidak cocok: ${verification.reason}"
                        )
                    }
                }

                val canonicalPath = verifiedFile.canonicalPath
                if (Files.isSymbolicLink(verifiedFile.toPath()) ||
                    canonicalPath.startsWith(stagingRootPath) ||
                    !canonicalPath.startsWith(activeRootPath) ||
                    verifiedFile.name.startsWith(".tmp.")
                ) {
                    throw BackupExecutionException(
                        BackupFailureReason.ATTACHMENT_UNSAFE_PATH,
                        "Lokasi file lampiran ACTIVE '${entity.id}' tidak memenuhi isolasi direktori aman."
                    )
                }

                val archivePath = buildSafeArchivePath(
                    attachmentId = entity.id,
                    rawFileName = entity.fileName,
                    usedArchivePaths = usedArchivePaths
                )
                val entry = ManifestAttachmentEntry(
                    attachmentId = entity.id,
                    businessId = entity.businessId,
                    attachmentType = entity.attachmentType,
                    fileName = sanitizeFileName(entity.fileName, fallback = entity.id),
                    mimeType = entity.mimeType,
                    archiveEntryPath = archivePath,
                    sizeBytes = entity.fileSizeBytes,
                    sha256 = entity.checksumSha256,
                    createdAtUtcMillis = entity.createdAt
                )
                verifiedEntries.add(entry to verifiedFile)
                onAttachmentProcessed(index + 1, totalAttachments)
            }

            val manifest = BackupManifest(
                formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
                backupId = backupId,
                createdAtUtcMillis = createdAtUtcMillis,
                appVersionName = appVersionName,
                schemaVersion = AppDatabase.DATABASE_VERSION,
                kdfAlgorithm = KDF_ALGORITHM_LABEL,
                kdfIterations = kdfParameters.iterations,
                database = ManifestDatabaseEntry(
                    archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                    sizeBytes = databaseSnapshot.sizeBytes,
                    sha256 = databaseSnapshot.sha256,
                    userVersion = databaseSnapshot.userVersion,
                    integrityCheckPassed = databaseSnapshot.integrityCheckPassed
                ),
                attachments = verifiedEntries.map { it.first }
            )

            writePayloadZip(
                outputPayloadZipFile = outputPayloadZipFile,
                manifest = manifest,
                databaseSnapshotFile = databaseSnapshot.snapshotFile,
                verifiedAttachments = verifiedEntries,
                checkCancelled = checkCancelled
            )

            CollectedBackupPayload(
                payloadZipFile = outputPayloadZipFile,
                manifest = manifest
            )
        }
    }

    fun collectAndPackagePayload(
        databaseAccess: DatabaseOperationAccess,
        attachmentAccess: AttachmentOperationAccess,
        backupId: String,
        createdAtUtcMillis: Long,
        appVersionName: String,
        kdfParameters: BackupKdfParameters,
        databaseSnapshot: DatabaseSnapshotResult,
        outputPayloadZipFile: File,
        onAttachmentProcessed: (processed: Int, total: Int) -> Unit = { _, _ -> },
        checkCancelled: () -> Unit = {}
    ): CollectedBackupPayload {
        val activeEntities = collectActiveAttachmentMetadata(
            databaseAccess = databaseAccess,
            checkCancelled = checkCancelled
        )
        return verifyAndPackageAttachmentsPayload(
            attachmentAccess = attachmentAccess,
            activeEntities = activeEntities,
            backupId = backupId,
            createdAtUtcMillis = createdAtUtcMillis,
            appVersionName = appVersionName,
            kdfParameters = kdfParameters,
            databaseSnapshot = databaseSnapshot,
            outputPayloadZipFile = outputPayloadZipFile,
            onAttachmentProcessed = onAttachmentProcessed,
            checkCancelled = checkCancelled
        )
    }

    private fun writePayloadZip(
        outputPayloadZipFile: File,
        manifest: BackupManifest,
        databaseSnapshotFile: File,
        verifiedAttachments: List<Pair<ManifestAttachmentEntry, File>>,
        checkCancelled: () -> Unit
    ) {
        outputPayloadZipFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        try {
            FileOutputStream(outputPayloadZipFile).use { rawOut ->
                BufferedOutputStream(rawOut, STREAM_BUFFER_SIZE).use { bufOut ->
                    ZipOutputStream(bufOut).use { zip ->
                        zip.setLevel(Deflater.BEST_SPEED)

                        checkCancelled()
                        zip.putNextEntry(ZipEntry(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME))
                        zip.write(manifest.toJsonString().toByteArray(Charsets.UTF_8))
                        zip.closeEntry()

                        checkCancelled()
                        zip.putNextEntry(ZipEntry(EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME))
                        copyFileToZip(databaseSnapshotFile, zip, checkCancelled)
                        zip.closeEntry()

                        for ((entry, file) in verifiedAttachments) {
                            checkCancelled()
                            zip.putNextEntry(ZipEntry(entry.archiveEntryPath))
                            copyFileToZip(file, zip, checkCancelled)
                            zip.closeEntry()
                        }
                        zip.finish()
                    }
                    bufOut.flush()
                }
                try {
                    rawOut.fd.sync()
                } catch (_: IOException) {
                }
            }
        } catch (io: IOException) {
            if (outputPayloadZipFile.exists()) {
                outputPayloadZipFile.delete()
            }
            val isSpace = io.message?.contains("ENOSPC", ignoreCase = true) == true ||
                io.message?.contains("space", ignoreCase = true) == true
            throw BackupExecutionException(
                if (isSpace) BackupFailureReason.INSUFFICIENT_STORAGE else BackupFailureReason.ENCRYPTION_FAILED,
                "Gagal menyusun payload backup: ${io.message ?: "IO error"}",
                io
            )
        }
    }

    private fun copyFileToZip(
        source: File,
        zip: ZipOutputStream,
        checkCancelled: () -> Unit
    ) {
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        FileInputStream(source).use { input ->
            while (true) {
                checkCancelled()
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) {
                    zip.write(buffer, 0, read)
                }
            }
        }
    }

    private fun buildSafeArchivePath(
        attachmentId: String,
        rawFileName: String,
        usedArchivePaths: MutableSet<String>
    ): String {
        val safeId = attachmentId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
            .ifBlank { "att" }
        val safeName = sanitizeFileName(rawFileName, fallback = "file.bin")
        var candidate = "attachments/$safeId/$safeName"
        var suffix = 1
        while (!usedArchivePaths.add(candidate)) {
            candidate = "attachments/$safeId/${suffix}_$safeName"
            suffix++
        }
        return candidate
    }

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = leaf.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.')
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") fallback else cleaned
    }

    companion object {
        const val STATUS_ACTIVE = "ACTIVE"
        private const val KDF_ALGORITHM_LABEL = "PBKDF2WithHmacSHA256"
        private const val STREAM_BUFFER_SIZE = 32 * 1024
    }
}

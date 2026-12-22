package com.nizamkhadijah.laundrymanagement.domain.attachment

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

sealed interface StagedAttachmentCopyOutcome {
    data class Success(
        val normalizedStoragePath: String,
        val checksumSha256: String,
        val fileSizeBytes: Long,
        val managedFile: File
    ) : StagedAttachmentCopyOutcome

    data class InvalidInput(val message: String) : StagedAttachmentCopyOutcome
    data class PermissionDenied(val message: String, val cause: Throwable? = null) : StagedAttachmentCopyOutcome
    data class StorageWriteFailed(val message: String, val cause: Throwable? = null) : StagedAttachmentCopyOutcome
    data class ChecksumMismatch(val expectedSha256: String, val actualSha256: String) : StagedAttachmentCopyOutcome
}

sealed interface StagedTempFileOutcome {
    data class Success(
        val normalizedStoragePath: String,
        val checksumSha256: String,
        val fileSizeBytes: Long,
        val tempFile: File,
        val finalFile: File
    ) : StagedTempFileOutcome

    data class InvalidInput(val message: String) : StagedTempFileOutcome
    data class PermissionDenied(val message: String, val cause: Throwable? = null) : StagedTempFileOutcome
    data class StorageWriteFailed(val message: String, val cause: Throwable? = null) : StagedTempFileOutcome
    data class ChecksumMismatch(val expectedSha256: String, val actualSha256: String) : StagedTempFileOutcome
}

sealed interface ManagedFileVerificationOutcome {
    data class Valid(val file: File) : ManagedFileVerificationOutcome
    data class Missing(val reason: String) : ManagedFileVerificationOutcome
    data class Corrupted(val reason: String) : ManagedFileVerificationOutcome
}

/**
 * Manages app-private attachment files stored strictly inside `<filesDir>/zamira_attachments/`.
 *
 * All copies stage to a temporary file inside the tenant subdirectory, compute streaming SHA-256 + byte count,
 * verify expectations before promoting via move/rename, and clean up temporary/target artifacts on any failure.
 */
class AttachmentStorageManager(
    managedRootDir: File,
    private val tempIdProvider: () -> String = { UUID.randomUUID().toString() },
    private val copyChunkObserver: ((totalBytesSoFar: Long) -> Unit)? = null,
    private val verifyChunkObserver: ((totalBytesSoFar: Long) -> Unit)? = null
) {
    constructor(context: Context) : this(
        managedRootDir = File(context.applicationContext.filesDir, DEFAULT_ROOT_DIRECTORY_NAME)
    )

    val rootDir: File = managedRootDir.canonicalFile

    fun copyFromUri(
        contentResolver: ContentResolver,
        businessId: String,
        attachmentId: String,
        sourceUri: Uri,
        rawFileName: String,
        expectedSha256: String? = null
    ): StagedAttachmentCopyOutcome {
        return copyFromStream(
            businessId = businessId,
            attachmentId = attachmentId,
            rawFileName = rawFileName,
            expectedSha256 = expectedSha256,
            openInputStream = {
                contentResolver.openInputStream(sourceUri)
                    ?: throw IOException("ContentResolver mengembalikan stream null untuk URI lampiran.")
            }
        )
    }

    fun copyFromStream(
        businessId: String,
        attachmentId: String,
        rawFileName: String,
        expectedSha256: String? = null,
        openInputStream: () -> InputStream
    ): StagedAttachmentCopyOutcome {
        return when (
            val staged = stageFromStream(
                businessId = businessId,
                attachmentId = attachmentId,
                rawFileName = rawFileName,
                expectedSha256 = expectedSha256,
                openInputStream = openInputStream
            )
        ) {
            is StagedTempFileOutcome.Success -> promoteStagedFile(staged)
            is StagedTempFileOutcome.InvalidInput -> StagedAttachmentCopyOutcome.InvalidInput(staged.message)
            is StagedTempFileOutcome.PermissionDenied -> {
                StagedAttachmentCopyOutcome.PermissionDenied(staged.message, staged.cause)
            }
            is StagedTempFileOutcome.StorageWriteFailed -> {
                StagedAttachmentCopyOutcome.StorageWriteFailed(staged.message, staged.cause)
            }
            is StagedTempFileOutcome.ChecksumMismatch -> {
                StagedAttachmentCopyOutcome.ChecksumMismatch(staged.expectedSha256, staged.actualSha256)
            }
        }
    }

    fun stageFromStream(
        businessId: String,
        attachmentId: String,
        rawFileName: String,
        expectedSha256: String? = null,
        openInputStream: () -> InputStream
    ): StagedTempFileOutcome {
        val safeBusinessId = validateSafePathToken(businessId, "businessId")
            ?: return StagedTempFileOutcome.InvalidInput("businessId tidak aman untuk path penyimpanan.")
        val safeAttachmentId = validateSafePathToken(attachmentId, "attachmentId")
            ?: return StagedTempFileOutcome.InvalidInput("attachmentId tidak aman untuk path penyimpanan.")

        val normalizedExpectedSha = if (expectedSha256 == null) {
            null
        } else {
            val candidate = expectedSha256.trim().lowercase(Locale.ROOT)
            if (!SHA256_HEX_REGEX.matches(candidate)) {
                return StagedTempFileOutcome.InvalidInput(
                    "expectedSha256 harus berupa 64 karakter hex SHA-256."
                )
            }
            candidate
        }

        val sanitizedExt = extractSafeExtension(rawFileName)
        val relativePath = "$safeBusinessId/$safeAttachmentId$sanitizedExt"
        if (!isValidManagedRelativePath(relativePath)) {
            return StagedTempFileOutcome.InvalidInput("Path relatif lampiran tidak valid.")
        }

        val businessDir = try {
            ensureCanonicalDirectory(File(rootDir, safeBusinessId), parentRoot = rootDir)
        } catch (t: SecurityException) {
            return StagedTempFileOutcome.PermissionDenied(
                message = "Akses direktori lampiran ditolak oleh sistem.",
                cause = t
            )
        } catch (t: IOException) {
            return StagedTempFileOutcome.StorageWriteFailed(
                message = "Gagal menyiapkan direktori penyimpanan lampiran.",
                cause = t
            )
        }

        val tempFile = File(businessDir, ".tmp.$safeAttachmentId.${tempIdProvider()}").canonicalFile
        val finalFile = File(businessDir, "$safeAttachmentId$sanitizedExt").canonicalFile

        val canonicalBusinessPath = businessDir.canonicalFile.path
        if (!tempFile.path.startsWith("$canonicalBusinessPath${File.separator}") ||
            !finalFile.path.startsWith("$canonicalBusinessPath${File.separator}")
        ) {
            return StagedTempFileOutcome.InvalidInput("Target file keluar dari direktori tenant.")
        }

        var keepTempFile = false
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            val buffer = ByteArray(COPY_BUFFER_SIZE_BYTES)

            openInputStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                            totalBytes += read.toLong()
                            copyChunkObserver?.invoke(totalBytes)
                        }
                    }
                    output.flush()
                    try {
                        output.fd.sync()
                    } catch (_: IOException) {
                        // Some virtual filesystems in unit/Robolectric environments throw on fd.sync.
                    }
                }
            }

            if (!tempFile.isFile || tempFile.length() != totalBytes) {
                tempFile.delete()
                return StagedTempFileOutcome.StorageWriteFailed(
                    message = "Verifikasi ukuran file staging lampiran gagal."
                )
            }

            val actualSha256 = digest.digest().toLowerHex()
            if (normalizedExpectedSha != null && actualSha256 != normalizedExpectedSha) {
                tempFile.delete()
                return StagedTempFileOutcome.ChecksumMismatch(
                    expectedSha256 = normalizedExpectedSha,
                    actualSha256 = actualSha256
                )
            }

            keepTempFile = true
            return StagedTempFileOutcome.Success(
                normalizedStoragePath = relativePath,
                checksumSha256 = actualSha256,
                fileSizeBytes = totalBytes,
                tempFile = tempFile,
                finalFile = finalFile
            )
        } catch (t: SecurityException) {
            tempFile.delete()
            return StagedTempFileOutcome.PermissionDenied(
                message = "Izin membaca sumber lampiran atau SAF ditolak.",
                cause = t
            )
        } catch (t: IOException) {
            tempFile.delete()
            return StagedTempFileOutcome.StorageWriteFailed(
                message = "Gagal menyalin file ke staging penyimpanan privat aplikasi.",
                cause = t
            )
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            if (!keepTempFile && tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun promoteStagedFile(staged: StagedTempFileOutcome.Success): StagedAttachmentCopyOutcome {
        val tempFile = staged.tempFile.canonicalFile
        val finalFile = staged.finalFile.canonicalFile
        val rootPrefix = "${rootDir.path}${File.separator}"
        if (!tempFile.path.startsWith(rootPrefix) || !finalFile.path.startsWith(rootPrefix)) {
            return StagedAttachmentCopyOutcome.InvalidInput("Target file keluar dari direktori privat.")
        }

        try {
            if (!tempFile.isFile || tempFile.length() != staged.fileSizeBytes) {
                tempFile.delete()
                return StagedAttachmentCopyOutcome.StorageWriteFailed(
                    message = "File staging lampiran hilang atau berubah sebelum promosi."
                )
            }

            moveStagingFileToFinal(tempFile = tempFile, finalFile = finalFile)

            if (!finalFile.isFile || finalFile.length() != staged.fileSizeBytes) {
                finalFile.delete()
                return StagedAttachmentCopyOutcome.StorageWriteFailed(
                    message = "Verifikasi pasca-tulis file lampiran gagal."
                )
            }

            return StagedAttachmentCopyOutcome.Success(
                normalizedStoragePath = staged.normalizedStoragePath,
                checksumSha256 = staged.checksumSha256,
                fileSizeBytes = staged.fileSizeBytes,
                managedFile = finalFile
            )
        } catch (t: SecurityException) {
            tempFile.delete()
            finalFile.delete()
            return StagedAttachmentCopyOutcome.PermissionDenied(
                message = "Izin memindahkan file staging ke penyimpanan aktif ditolak.",
                cause = t
            )
        } catch (t: IOException) {
            tempFile.delete()
            finalFile.delete()
            return StagedAttachmentCopyOutcome.StorageWriteFailed(
                message = "Gagal mempromosikan file staging ke penyimpanan aktif aplikasi.",
                cause = t
            )
        } catch (t: Throwable) {
            tempFile.delete()
            finalFile.delete()
            throw t
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun cleanupStagedTempFile(staged: StagedTempFileOutcome.Success): Boolean {
        val tempFile = staged.tempFile.canonicalFile
        val rootPrefix = "${rootDir.path}${File.separator}"
        if (!tempFile.path.startsWith(rootPrefix)) return false
        return if (tempFile.exists()) tempFile.delete() else true
    }

    fun cleanupStagedAndFinalTarget(staged: StagedTempFileOutcome.Success): Boolean {
        val tempDeleted = cleanupStagedTempFile(staged)
        val finalDeleted = cleanupManagedRelativePath(staged.normalizedStoragePath)
        return tempDeleted && finalDeleted
    }

    fun cleanupManagedRelativePath(storagePath: String): Boolean {
        val target = resolveManagedFileOrNull(storagePath) ?: return false
        return if (target.exists()) target.delete() else true
    }

    fun resolveAndVerifyExistingFile(
        storagePath: String,
        expectedSizeBytes: Long,
        expectedChecksumSha256: String
    ): ManagedFileVerificationOutcome {
        if (!isValidManagedRelativePath(storagePath)) {
            return ManagedFileVerificationOutcome.Corrupted("Path penyimpanan lampiran tidak valid.")
        }
        val normalizedExpectedSha = expectedChecksumSha256.trim().lowercase(Locale.ROOT)
        if (!SHA256_HEX_REGEX.matches(normalizedExpectedSha)) {
            return ManagedFileVerificationOutcome.Corrupted("Metadata checksum SHA-256 tidak valid.")
        }
        if (expectedSizeBytes < 0L) {
            return ManagedFileVerificationOutcome.Corrupted("Metadata ukuran file tidak valid.")
        }

        val target = resolveManagedFileOrNull(storagePath)
            ?: return ManagedFileVerificationOutcome.Corrupted("Lokasi file keluar dari sandbox penyimpanan privat.")

        if (!target.exists() || !target.isFile) {
            return ManagedFileVerificationOutcome.Missing("File fisik lampiran tidak ditemukan di penyimpanan privat.")
        }

        val actualLength = target.length()
        if (actualLength != expectedSizeBytes) {
            return ManagedFileVerificationOutcome.Corrupted(
                "Ukuran file fisik ($actualLength byte) berbeda dari metadata ($expectedSizeBytes byte)."
            )
        }

        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(COPY_BUFFER_SIZE_BYTES)
            var totalVerifiedBytes = 0L
            FileInputStream(target).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) {
                        digest.update(buffer, 0, read)
                        totalVerifiedBytes += read.toLong()
                        verifyChunkObserver?.invoke(totalVerifiedBytes)
                    }
                }
            }
            val actualSha = digest.digest().toLowerHex()
            if (actualSha != normalizedExpectedSha) {
                ManagedFileVerificationOutcome.Corrupted(
                    "Checksum SHA-256 file fisik tidak cocok dengan metadata terverifikasi."
                )
            } else {
                ManagedFileVerificationOutcome.Valid(target)
            }
        } catch (t: IOException) {
            ManagedFileVerificationOutcome.Corrupted(
                "Gagal membaca file fisik lampiran untuk verifikasi checksum: ${t.message ?: "IO error"}"
            )
        }
    }

    fun resolveManagedFileOrNull(storagePath: String): File? {
        if (!isValidManagedRelativePath(storagePath)) return null
        val candidate = File(rootDir, storagePath).canonicalFile
        val rootPath = rootDir.path
        if (!candidate.path.startsWith("$rootPath${File.separator}")) {
            return null
        }
        return candidate
    }

    private fun ensureCanonicalDirectory(dir: File, parentRoot: File): File {
        if (!parentRoot.exists() && !parentRoot.mkdirs() && !parentRoot.exists()) {
            throw IOException("Gagal membuat root direktori lampiran: ${parentRoot.path}")
        }
        val canonicalParent = parentRoot.canonicalFile
        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
            throw IOException("Gagal membuat subdirektori tenant lampiran: ${dir.path}")
        }
        val canonicalDir = dir.canonicalFile
        if (!canonicalDir.path.startsWith("${canonicalParent.path}${File.separator}")) {
            throw SecurityException("Subdirektori tenant keluar dari batas root penyimpanan privat.")
        }
        return canonicalDir
    }

    private fun moveStagingFileToFinal(tempFile: File, finalFile: File) {
        finalFile.parentFile?.let { parent ->
            if (!parent.exists()) {
                parent.mkdirs()
            }
        }
        try {
            Files.move(
                tempFile.toPath(),
                finalFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tempFile.toPath(),
                finalFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    companion object {
        const val DEFAULT_ROOT_DIRECTORY_NAME = "zamira_attachments"
        private const val COPY_BUFFER_SIZE_BYTES = 16 * 1024
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
        private val SAFE_TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")
        private val SAFE_EXTENSION_REGEX = Regex("^[a-z0-9]{1,10}$")

        fun isValidManagedRelativePath(path: String): Boolean {
            if (path.isEmpty() || path != path.trim()) return false
            if (path.startsWith("/") || path.startsWith("\\")) return false
            if (path.contains("\\") || path.contains("//") || path.contains(":")) return false
            if (path == "." || path == "..") return false
            if (path.startsWith("./") || path.startsWith("../")) return false
            if (path.endsWith("/.") || path.endsWith("/..")) return false
            if (path.contains("/./") || path.contains("/../")) return false
            return true
        }

        private fun validateSafePathToken(raw: String, @Suppress("UNUSED_PARAMETER") label: String): String? {
            val trimmed = raw.trim()
            if (!SAFE_TOKEN_REGEX.matches(trimmed)) return null
            return trimmed
        }

        private fun extractSafeExtension(rawFileName: String): String {
            val baseName = rawFileName.substringAfterLast('/').substringAfterLast('\\').trim()
            val dotIndex = baseName.lastIndexOf('.')
            if (dotIndex <= 0 || dotIndex >= baseName.length - 1) return ""
            val candidate = baseName.substring(dotIndex + 1).lowercase(Locale.ROOT)
            return if (SAFE_EXTENSION_REGEX.matches(candidate)) ".$candidate" else ""
        }

        private fun ByteArray.toLowerHex(): String {
            val hexChars = "0123456789abcdef"
            val result = CharArray(size * 2)
            for (i in indices) {
                val value = this[i].toInt() and 0xFF
                result[i * 2] = hexChars[value ushr 4]
                result[i * 2 + 1] = hexChars[value and 0x0F]
            }
            return String(result)
        }
    }
}

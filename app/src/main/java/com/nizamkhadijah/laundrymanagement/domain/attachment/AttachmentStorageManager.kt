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
    private val copyChunkObserver: ((totalBytesSoFar: Long) -> Unit)? = null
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
        val safeBusinessId = validateSafePathToken(businessId, "businessId")
            ?: return StagedAttachmentCopyOutcome.InvalidInput("businessId tidak aman untuk path penyimpanan.")
        val safeAttachmentId = validateSafePathToken(attachmentId, "attachmentId")
            ?: return StagedAttachmentCopyOutcome.InvalidInput("attachmentId tidak aman untuk path penyimpanan.")

        val normalizedExpectedSha = if (expectedSha256 == null) {
            null
        } else {
            val candidate = expectedSha256.trim().lowercase(Locale.ROOT)
            if (!SHA256_HEX_REGEX.matches(candidate)) {
                return StagedAttachmentCopyOutcome.InvalidInput(
                    "expectedSha256 harus berupa 64 karakter hex SHA-256."
                )
            }
            candidate
        }

        val sanitizedExt = extractSafeExtension(rawFileName)
        val relativePath = "$safeBusinessId/$safeAttachmentId$sanitizedExt"
        if (!isValidManagedRelativePath(relativePath)) {
            return StagedAttachmentCopyOutcome.InvalidInput("Path relatif lampiran tidak valid.")
        }

        val businessDir = try {
            ensureCanonicalDirectory(File(rootDir, safeBusinessId), parentRoot = rootDir)
        } catch (t: SecurityException) {
            return StagedAttachmentCopyOutcome.PermissionDenied(
                message = "Akses direktori lampiran ditolak oleh sistem.",
                cause = t
            )
        } catch (t: IOException) {
            return StagedAttachmentCopyOutcome.StorageWriteFailed(
                message = "Gagal menyiapkan direktori penyimpanan lampiran.",
                cause = t
            )
        }

        val tempFile = File(businessDir, ".tmp.$safeAttachmentId.${tempIdProvider()}")
        val finalFile = File(businessDir, "$safeAttachmentId$sanitizedExt")

        try {
            val canonicalBusinessPath = businessDir.canonicalFile.path
            val canonicalFinal = finalFile.canonicalFile
            if (!canonicalFinal.path.startsWith("$canonicalBusinessPath${File.separator}")) {
                return StagedAttachmentCopyOutcome.InvalidInput("Target file keluar dari direktori tenant.")
            }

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

            val actualSha256 = digest.digest().toLowerHex()
            if (normalizedExpectedSha != null && actualSha256 != normalizedExpectedSha) {
                tempFile.delete()
                return StagedAttachmentCopyOutcome.ChecksumMismatch(
                    expectedSha256 = normalizedExpectedSha,
                    actualSha256 = actualSha256
                )
            }

            moveStagingFileToFinal(tempFile = tempFile, finalFile = canonicalFinal)

            if (!canonicalFinal.isFile || canonicalFinal.length() != totalBytes) {
                canonicalFinal.delete()
                return StagedAttachmentCopyOutcome.StorageWriteFailed(
                    message = "Verifikasi pasca-tulis file lampiran gagal."
                )
            }

            return StagedAttachmentCopyOutcome.Success(
                normalizedStoragePath = relativePath,
                checksumSha256 = actualSha256,
                fileSizeBytes = totalBytes,
                managedFile = canonicalFinal
            )
        } catch (t: SecurityException) {
            tempFile.delete()
            finalFile.delete()
            return StagedAttachmentCopyOutcome.PermissionDenied(
                message = "Izin membaca sumber lampiran atau SAF ditolak.",
                cause = t
            )
        } catch (t: IOException) {
            tempFile.delete()
            finalFile.delete()
            return StagedAttachmentCopyOutcome.StorageWriteFailed(
                message = "Gagal menyalin file ke penyimpanan privat aplikasi.",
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
            FileInputStream(target).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) {
                        digest.update(buffer, 0, read)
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

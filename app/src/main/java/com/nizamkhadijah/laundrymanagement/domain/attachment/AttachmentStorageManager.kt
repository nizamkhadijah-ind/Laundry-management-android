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
        val businessId: String,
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
 * Manages app-private attachment files stored strictly inside `<filesDir>/zamira_attachments/`
 * while isolating all temporary staging I/O inside a separate sibling staging directory
 * (`<filesDir>/zamira_attachment_staging/`).
 *
 * Active attachment files under [rootDir] are never created or mutated until staging validation
 * succeeds and [promoteStagedFile] promotes the verified file from [stagingRootDir] under the
 * caller's coordination locks.
 */
class AttachmentStorageManager(
    managedRootDir: File,
    private val tempIdProvider: () -> String = { UUID.randomUUID().toString() },
    private val copyChunkObserver: ((totalBytesSoFar: Long) -> Unit)? = null,
    private val verifyChunkObserver: ((totalBytesSoFar: Long) -> Unit)? = null,
    stagingRootDir: File? = null
) {
    constructor(context: Context) : this(
        managedRootDir = File(context.applicationContext.filesDir, DEFAULT_ROOT_DIRECTORY_NAME),
        stagingRootDir = File(context.applicationContext.filesDir, DEFAULT_STAGING_DIRECTORY_NAME)
    )

    val rootDir: File = managedRootDir.canonicalFile
    val stagingRootDir: File = (stagingRootDir ?: defaultStagingRootFor(managedRootDir)).canonicalFile

    init {
        val activePath = rootDir.path
        val stagingPath = this.stagingRootDir.path
        require(
            stagingPath != activePath &&
                !stagingPath.startsWith("$activePath${File.separator}") &&
                !activePath.startsWith("$stagingPath${File.separator}")
        ) {
            "Direktori staging lampiran harus terpisah dari direktori attachment aktif."
        }
    }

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
        val safeTempId = validateSafePathToken(tempIdProvider(), "tempId")
            ?: return StagedTempFileOutcome.InvalidInput("Identifier file staging tidak aman.")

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

        if (Files.isSymbolicLink(stagingRootDir.toPath())) {
            return StagedTempFileOutcome.InvalidInput("Staging root tidak boleh berupa symbolic link.")
        }
        if (Files.isSymbolicLink(rootDir.toPath())) {
            return StagedTempFileOutcome.InvalidInput("Attachment root tidak boleh berupa symbolic link.")
        }

        val rawStagingTenantDir = File(stagingRootDir, safeBusinessId)
        if (Files.isSymbolicLink(rawStagingTenantDir.toPath())) {
            return StagedTempFileOutcome.InvalidInput("Subdirektori tenant staging tidak boleh berupa symbolic link.")
        }

        val stagingBusinessDir = try {
            ensureCanonicalDirectory(rawStagingTenantDir, parentRoot = stagingRootDir)
        } catch (t: SecurityException) {
            return StagedTempFileOutcome.InvalidInput(t.message ?: "Direktori staging keluar dari batas aman.")
        } catch (t: IOException) {
            return StagedTempFileOutcome.StorageWriteFailed(
                message = "Gagal menyiapkan direktori staging lampiran.",
                cause = t
            )
        }

        val rawTempFile = File(stagingBusinessDir, ".tmp.$safeAttachmentId.$safeTempId")
        if (Files.isSymbolicLink(rawTempFile.toPath())) {
            return StagedTempFileOutcome.InvalidInput("File staging tidak boleh berupa symbolic link.")
        }

        val rawActiveTenantDir = File(rootDir, safeBusinessId)
        if (Files.isSymbolicLink(rawActiveTenantDir.toPath())) {
            return StagedTempFileOutcome.InvalidInput("Subdirektori tenant aktif tidak boleh berupa symbolic link.")
        }
        val rawFinalFile = File(rawActiveTenantDir, "$safeAttachmentId$sanitizedExt")
        if (Files.isSymbolicLink(rawFinalFile.toPath())) {
            return StagedTempFileOutcome.InvalidInput("Target file aktif tidak boleh berupa symbolic link.")
        }

        val tempFile = rawTempFile.canonicalFile
        val finalFile = rawFinalFile.canonicalFile
        val expectedActiveTenantPath = rawActiveTenantDir.canonicalFile.path

        if (tempFile.parentFile?.canonicalFile != stagingBusinessDir ||
            !tempFile.path.startsWith("${stagingBusinessDir.path}${File.separator}") ||
            !tempFile.path.startsWith("${stagingRootDir.path}${File.separator}") ||
            tempFile.path.startsWith("${rootDir.path}${File.separator}")
        ) {
            return StagedTempFileOutcome.InvalidInput("File staging keluar dari direktori staging yang diizinkan.")
        }

        if (finalFile.parentFile?.canonicalFile?.path != expectedActiveTenantPath ||
            !expectedActiveTenantPath.startsWith("${rootDir.path}${File.separator}") ||
            !finalFile.path.startsWith("$expectedActiveTenantPath${File.separator}")
        ) {
            return StagedTempFileOutcome.InvalidInput("Target file aktif keluar dari direktori tenant.")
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

            if (Files.isSymbolicLink(tempFile.toPath()) || !tempFile.isFile || tempFile.length() != totalBytes) {
                deleteRegularFileSafely(tempFile, expectedRoot = stagingRootDir)
                return StagedTempFileOutcome.StorageWriteFailed(
                    message = "Verifikasi ukuran file staging lampiran gagal."
                )
            }

            val actualSha256 = digest.digest().toLowerHex()
            if (normalizedExpectedSha != null && actualSha256 != normalizedExpectedSha) {
                deleteRegularFileSafely(tempFile, expectedRoot = stagingRootDir)
                return StagedTempFileOutcome.ChecksumMismatch(
                    expectedSha256 = normalizedExpectedSha,
                    actualSha256 = actualSha256
                )
            }

            keepTempFile = true
            return StagedTempFileOutcome.Success(
                businessId = safeBusinessId,
                normalizedStoragePath = relativePath,
                checksumSha256 = actualSha256,
                fileSizeBytes = totalBytes,
                tempFile = tempFile,
                finalFile = finalFile
            )
        } catch (t: SecurityException) {
            deleteRegularFileSafely(tempFile, expectedRoot = stagingRootDir)
            return StagedTempFileOutcome.PermissionDenied(
                message = "Izin membaca sumber lampiran atau SAF ditolak.",
                cause = t
            )
        } catch (t: IOException) {
            deleteRegularFileSafely(tempFile, expectedRoot = stagingRootDir)
            return StagedTempFileOutcome.StorageWriteFailed(
                message = "Gagal menyalin file ke staging penyimpanan privat aplikasi.",
                cause = t
            )
        } catch (t: Throwable) {
            deleteRegularFileSafely(tempFile, expectedRoot = stagingRootDir)
            throw t
        } finally {
            if (!keepTempFile) {
                deleteRegularFileSafely(tempFile, expectedRoot = stagingRootDir)
            }
        }
    }

    fun promoteStagedFile(staged: StagedTempFileOutcome.Success): StagedAttachmentCopyOutcome {
        val validatedPaths = validatePromotionPaths(staged)
        if (validatedPaths == null) {
            deleteRegularFileSafely(staged.tempFile, expectedRoot = stagingRootDir)
            return StagedAttachmentCopyOutcome.InvalidInput(
                "Path staging atau target promosi tidak valid atau keluar dari direktori yang diizinkan."
            )
        }

        val canonicalSource = validatedPaths.sourceFile
        val rawTenantDir = validatedPaths.rawActiveTenantDir
        val expectedTarget = validatedPaths.targetFile

        if (!canonicalSource.isFile || canonicalSource.length() != staged.fileSizeBytes) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            return StagedAttachmentCopyOutcome.StorageWriteFailed(
                message = "File staging lampiran hilang atau berubah sebelum promosi."
            )
        }

        val canonicalTenantDir = try {
            ensureCanonicalDirectory(rawTenantDir, parentRoot = rootDir)
        } catch (t: SecurityException) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            return StagedAttachmentCopyOutcome.InvalidInput(
                t.message ?: "Subdirektori tenant target tidak aman."
            )
        } catch (t: IOException) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            return StagedAttachmentCopyOutcome.StorageWriteFailed(
                message = "Gagal menyiapkan direktori tenant lampiran aktif.",
                cause = t
            )
        }

        val canonicalTarget = expectedTarget.canonicalFile
        if (Files.isSymbolicLink(expectedTarget.toPath()) ||
            canonicalTarget.parentFile?.canonicalFile != canonicalTenantDir ||
            !canonicalTarget.path.startsWith("${canonicalTenantDir.path}${File.separator}")
        ) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            return StagedAttachmentCopyOutcome.InvalidInput(
                "Target file aktif keluar dari subdirektori tenant yang benar."
            )
        }

        var moveAttempted = false
        return try {
            moveAttempted = true
            moveStagingFileToFinal(tempFile = canonicalSource, finalFile = canonicalTarget)

            if (Files.isSymbolicLink(canonicalTarget.toPath()) ||
                !canonicalTarget.isFile ||
                canonicalTarget.length() != staged.fileSizeBytes
            ) {
                deleteRegularFileSafely(canonicalTarget, expectedRoot = rootDir)
                return StagedAttachmentCopyOutcome.StorageWriteFailed(
                    message = "Verifikasi pasca-tulis file lampiran gagal."
                )
            }

            StagedAttachmentCopyOutcome.Success(
                normalizedStoragePath = staged.normalizedStoragePath,
                checksumSha256 = staged.checksumSha256,
                fileSizeBytes = staged.fileSizeBytes,
                managedFile = canonicalTarget
            )
        } catch (t: SecurityException) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            if (moveAttempted) {
                deleteRegularFileSafely(canonicalTarget, expectedRoot = rootDir)
            }
            StagedAttachmentCopyOutcome.PermissionDenied(
                message = "Izin memindahkan file staging ke penyimpanan aktif ditolak.",
                cause = t
            )
        } catch (t: IOException) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            if (moveAttempted) {
                deleteRegularFileSafely(canonicalTarget, expectedRoot = rootDir)
            }
            StagedAttachmentCopyOutcome.StorageWriteFailed(
                message = "Gagal mempromosikan file staging ke penyimpanan aktif aplikasi.",
                cause = t
            )
        } catch (t: Throwable) {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
            if (moveAttempted) {
                deleteRegularFileSafely(canonicalTarget, expectedRoot = rootDir)
            }
            throw t
        } finally {
            deleteRegularFileSafely(canonicalSource, expectedRoot = stagingRootDir)
        }
    }

    fun cleanupStagedTempFile(staged: StagedTempFileOutcome.Success): Boolean {
        return deleteRegularFileSafely(staged.tempFile, expectedRoot = stagingRootDir)
    }

    fun cleanupStagedAndFinalTarget(staged: StagedTempFileOutcome.Success): Boolean {
        val tempDeleted = cleanupStagedTempFile(staged)
        val parsed = parseNormalizedRelativePath(staged.normalizedStoragePath) ?: return false
        if (parsed.businessId != staged.businessId) return false
        val finalDeleted = cleanupManagedRelativePath(staged.normalizedStoragePath)
        return tempDeleted && finalDeleted
    }

    fun cleanupManagedRelativePath(storagePath: String): Boolean {
        val target = resolveManagedFileOrNull(storagePath) ?: return false
        if (Files.isSymbolicLink(target.toPath())) return false
        return if (target.exists()) target.delete() else true
    }

    /**
     * Lists active managed attachment relative paths under [rootDir] only.
     * Staging files under [stagingRootDir] and any `.tmp*` staging artifacts are strictly excluded.
     */
    fun listActiveManagedRelativePaths(): List<String> {
        if (!rootDir.exists() || !rootDir.isDirectory || Files.isSymbolicLink(rootDir.toPath())) {
            return emptyList()
        }
        val result = mutableListOf<String>()
        val rootPrefix = "${rootDir.path}${File.separator}"
        val tenantDirs = rootDir.listFiles()?.sortedBy { it.name }.orEmpty()
        for (tenantDir in tenantDirs) {
            if (!tenantDir.isDirectory || Files.isSymbolicLink(tenantDir.toPath())) continue
            val tenantId = validateSafePathToken(tenantDir.name, "businessId") ?: continue
            val canonicalTenant = tenantDir.canonicalFile
            if (!canonicalTenant.path.startsWith(rootPrefix)) continue
            val files = canonicalTenant.listFiles()?.sortedBy { it.name }.orEmpty()
            for (file in files) {
                if (!file.isFile || Files.isSymbolicLink(file.toPath())) continue
                if (file.name.startsWith(STAGING_TEMP_FILE_PREFIX)) continue
                val canonicalFile = file.canonicalFile
                if (!canonicalFile.path.startsWith("${canonicalTenant.path}${File.separator}")) continue
                val relPath = "$tenantId/${file.name}"
                if (isValidManagedRelativePath(relPath)) {
                    result.add(relPath)
                }
            }
        }
        return result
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

        if (!target.exists() || !target.isFile || Files.isSymbolicLink(target.toPath())) {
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
        val rawCandidate = File(rootDir, storagePath)
        if (Files.isSymbolicLink(rootDir.toPath()) ||
            Files.isSymbolicLink(rawCandidate.toPath()) ||
            rawCandidate.parentFile?.let { Files.isSymbolicLink(it.toPath()) } == true
        ) {
            return null
        }
        val candidate = rawCandidate.canonicalFile
        val rootPath = rootDir.path
        if (!candidate.path.startsWith("$rootPath${File.separator}")) {
            return null
        }
        return candidate
    }

    private fun validatePromotionPaths(staged: StagedTempFileOutcome.Success): ValidatedPromotionPaths? {
        val parsed = parseNormalizedRelativePath(staged.normalizedStoragePath) ?: return null
        val declaredBusinessId = validateSafePathToken(staged.businessId, "businessId") ?: return null
        if (declaredBusinessId != parsed.businessId) return null

        if (Files.isSymbolicLink(stagingRootDir.toPath()) || Files.isSymbolicLink(rootDir.toPath())) {
            return null
        }
        if (Files.isSymbolicLink(staged.tempFile.toPath()) || Files.isSymbolicLink(staged.finalFile.toPath())) {
            return null
        }

        val rawStagingTenant = File(stagingRootDir, parsed.businessId)
        if (Files.isSymbolicLink(rawStagingTenant.toPath())) return null
        val canonicalStagingTenant = rawStagingTenant.canonicalFile
        if (!canonicalStagingTenant.path.startsWith("${stagingRootDir.path}${File.separator}")) {
            return null
        }

        val canonicalSource = staged.tempFile.canonicalFile
        if (canonicalSource.parentFile?.canonicalFile != canonicalStagingTenant ||
            !canonicalSource.path.startsWith("${canonicalStagingTenant.path}${File.separator}") ||
            !canonicalSource.path.startsWith("${stagingRootDir.path}${File.separator}") ||
            canonicalSource.path.startsWith("${rootDir.path}${File.separator}")
        ) {
            return null
        }

        val rawActiveTenant = File(rootDir, parsed.businessId)
        if (Files.isSymbolicLink(rawActiveTenant.toPath())) return null
        val canonicalActiveTenant = rawActiveTenant.canonicalFile
        if (!canonicalActiveTenant.path.startsWith("${rootDir.path}${File.separator}")) {
            return null
        }

        val rawExpectedFinal = File(rawActiveTenant, parsed.fileName)
        if (Files.isSymbolicLink(rawExpectedFinal.toPath())) return null
        val canonicalExpectedFinal = rawExpectedFinal.canonicalFile
        val canonicalTarget = staged.finalFile.canonicalFile

        if (canonicalTarget != canonicalExpectedFinal ||
            canonicalTarget.parentFile?.canonicalFile != canonicalActiveTenant ||
            !canonicalTarget.path.startsWith("${canonicalActiveTenant.path}${File.separator}") ||
            !canonicalTarget.path.startsWith("${rootDir.path}${File.separator}")
        ) {
            return null
        }

        return ValidatedPromotionPaths(
            sourceFile = canonicalSource,
            rawActiveTenantDir = rawActiveTenant,
            targetFile = canonicalTarget
        )
    }

    private fun deleteRegularFileSafely(candidate: File, expectedRoot: File): Boolean {
        if (Files.isSymbolicLink(candidate.toPath()) ||
            candidate.parentFile?.let { Files.isSymbolicLink(it.toPath()) } == true ||
            Files.isSymbolicLink(expectedRoot.toPath())
        ) {
            return false
        }
        val canonicalCandidate = candidate.canonicalFile
        val canonicalRoot = expectedRoot.canonicalFile
        if (!canonicalCandidate.path.startsWith("${canonicalRoot.path}${File.separator}")) {
            return false
        }
        return if (canonicalCandidate.exists()) {
            canonicalCandidate.isFile && canonicalCandidate.delete()
        } else {
            true
        }
    }

    private fun ensureCanonicalDirectory(dir: File, parentRoot: File): File {
        if (Files.isSymbolicLink(parentRoot.toPath())) {
            throw SecurityException("Root penyimpanan privat tidak boleh berupa symbolic link.")
        }
        if (!parentRoot.exists() && !parentRoot.mkdirs() && !parentRoot.exists()) {
            throw IOException("Gagal membuat root direktori lampiran: ${parentRoot.path}")
        }
        val canonicalParent = parentRoot.canonicalFile
        if (Files.isSymbolicLink(dir.toPath())) {
            throw SecurityException("Subdirektori tenant tidak boleh berupa symbolic link.")
        }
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

    private data class ParsedRelativePath(
        val businessId: String,
        val fileName: String
    )

    private data class ValidatedPromotionPaths(
        val sourceFile: File,
        val rawActiveTenantDir: File,
        val targetFile: File
    )

    companion object {
        const val DEFAULT_ROOT_DIRECTORY_NAME = "zamira_attachments"
        const val DEFAULT_STAGING_DIRECTORY_NAME = "zamira_attachment_staging"
        private const val STAGING_TEMP_FILE_PREFIX = ".tmp."
        private const val COPY_BUFFER_SIZE_BYTES = 16 * 1024
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
        private val SAFE_TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")
        private val SAFE_EXTENSION_REGEX = Regex("^[a-z0-9]{1,10}$")

        private fun defaultStagingRootFor(managedRootDir: File): File {
            val canonicalManaged = managedRootDir.canonicalFile
            val parent = canonicalManaged.parentFile
            val dirName = if (canonicalManaged.name == DEFAULT_ROOT_DIRECTORY_NAME) {
                DEFAULT_STAGING_DIRECTORY_NAME
            } else {
                "${canonicalManaged.name}_staging"
            }
            return if (parent != null) File(parent, dirName) else File("${canonicalManaged.path}_staging")
        }

        private fun parseNormalizedRelativePath(path: String): ParsedRelativePath? {
            if (!isValidManagedRelativePath(path)) return null
            val slashIdx = path.indexOf('/')
            if (slashIdx <= 0 || slashIdx >= path.length - 1) return null
            if (path.indexOf('/', slashIdx + 1) >= 0) return null
            val rawBusinessId = path.substring(0, slashIdx)
            val businessId = validateSafePathToken(rawBusinessId, "businessId") ?: return null
            val fileName = path.substring(slashIdx + 1)
            if (fileName.isEmpty() || fileName == "." || fileName == ".." || fileName.contains('/') || fileName.contains('\\')) {
                return null
            }
            if (fileName.startsWith(STAGING_TEMP_FILE_PREFIX)) {
                return null
            }
            return ParsedRelativePath(businessId = businessId, fileName = fileName)
        }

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

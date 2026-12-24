package com.nizamkhadijah.laundrymanagement.domain.backup

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

enum class ArchiveCodecFailureKind {
    INVALID_PASSWORD,
    CORRUPT_HEADER_OR_MAGIC,
    UNSUPPORTED_ARCHIVE_VERSION,
    TRUNCATED_ARCHIVE,
    AUTHENTICATION_FAILED,
    MANIFEST_INVALID_OR_MISSING,
    UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
    CHECKSUM_OR_SIZE_MISMATCH,
    ATTACHMENT_MISSING_OR_INVALID,
    INSUFFICIENT_STORAGE,
    IO_OR_CRYPTO_ERROR
}

data class DecryptedArchiveExtractionResult(
    val header: BackupArchiveHeader,
    val manifest: BackupManifest,
    val extractedDatabaseFile: File,
    val extractedAttachmentsById: Map<String, File>
)

/**
 * Streaming AES-256-GCM + PBKDF2-HMAC-SHA256 encoder, verifier, and authenticated extractor
 * for Zamira `.zmbk` archives.
 *
 * Binary layout (big-endian):
 * - `[0..3]`   Magic: `"ZMBK"` (4 bytes)
 * - `[4..5]`   Format version (`Short`, currently `1`)
 * - `[6]`      KDF algorithm ID (`Byte`, `1` = PBKDF2-HMAC-SHA256)
 * - `[7]`      Cipher algorithm ID (`Byte`, `1` = AES-256-GCM-128)
 * - `[8..11]`  KDF iteration count (`Int`, bounds `[100_000 .. 5_000_000]`)
 * - `[12]`     Salt length (`Byte`, `32`)
 * - `[13..44]` Salt (`32` bytes)
 * - `[45]`     GCM nonce length (`Byte`, `12`)
 * - `[46..57]` GCM nonce (`12` bytes)
 * - `[58..65]` Ciphertext + 16-byte GCM tag length (`Long`)
 *
 * All 66 header bytes are bound as GCM AAD (`cipher.updateAAD(headerBytes)`), so tampering
 * with any header parameter (magic, version, KDF iteration count, salt, nonce, or length)
 * immediately fails AEAD authentication before any ZIP entry or manifest is parsed.
 */
class EncryptedBackupArchiveCodec(
    private val secureRandom: SecureRandom = SecureRandom()
) {

    fun encryptArchive(
        payloadZipFile: File,
        outputArchiveFile: File,
        passwordChars: CharArray,
        kdfParameters: BackupKdfParameters = BackupKdfParameters(),
        checkCancelled: () -> Unit = {}
    ): BackupArchiveHeader {
        if (passwordChars.size < MIN_PASSWORD_LENGTH) {
            throw BackupExecutionException(
                BackupFailureReason.INVALID_PASSWORD,
                "Kata sandi backup minimal harus $MIN_PASSWORD_LENGTH karakter."
            )
        }
        if (!payloadZipFile.isFile) {
            throw BackupExecutionException(
                BackupFailureReason.ENCRYPTION_FAILED,
                "Payload ZIP staging untuk enkripsi tidak ditemukan."
            )
        }

        val salt = ByteArray(kdfParameters.saltLengthBytes).also(secureRandom::nextBytes)
        val nonce = ByteArray(kdfParameters.nonceLengthBytes).also(secureRandom::nextBytes)
        val plaintextLength = payloadZipFile.length()
        val ciphertextWithTagLength = plaintextLength + BackupKdfParameters.GCM_TAG_LENGTH_BYTES

        val headerBytes = encodeHeaderBytes(
            formatVersion = FORMAT_VERSION_1,
            kdfAlgorithmId = kdfParameters.algorithmId,
            cipherAlgorithmId = kdfParameters.cipherAlgorithmId,
            kdfIterations = kdfParameters.iterations,
            salt = salt,
            nonce = nonce,
            ciphertextWithTagLength = ciphertextWithTagLength
        )

        var rawKey: ByteArray? = null
        try {
            checkCancelled()
            rawKey = BackupKdfBenchmark.deriveRawKey(
                passwordChars = passwordChars,
                salt = salt,
                iterations = kdfParameters.iterations
            )
            val keySpec = SecretKeySpec(rawKey, "AES")
            Arrays.fill(rawKey, 0)
            rawKey = null

            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                init(
                    Cipher.ENCRYPT_MODE,
                    keySpec,
                    GCMParameterSpec(BackupKdfParameters.GCM_TAG_LENGTH_BITS, nonce)
                )
                updateAAD(headerBytes)
            }

            outputArchiveFile.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }

            FileInputStream(payloadZipFile).use { rawIn ->
                BufferedInputStream(rawIn, STREAM_BUFFER_SIZE).use { input ->
                    FileOutputStream(outputArchiveFile).use { rawOut ->
                        rawOut.write(headerBytes)
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        while (true) {
                            checkCancelled()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                val encryptedChunk = cipher.update(buffer, 0, read)
                                if (encryptedChunk != null && encryptedChunk.isNotEmpty()) {
                                    rawOut.write(encryptedChunk)
                                }
                            }
                        }
                        val finalBlock = cipher.doFinal()
                        if (finalBlock.isNotEmpty()) {
                            rawOut.write(finalBlock)
                        }
                        rawOut.flush()
                        try {
                            rawOut.fd.sync()
                        } catch (_: IOException) {
                            // Some virtual/test filesystems do not support fsync.
                        }
                    }
                }
            }

            val expectedTotalSize = headerBytes.size.toLong() + ciphertextWithTagLength
            if (outputArchiveFile.length() != expectedTotalSize) {
                throw BackupExecutionException(
                    BackupFailureReason.ENCRYPTION_FAILED,
                    "Ukuran arsip terenkripsi tidak sesuai (${outputArchiveFile.length()} != $expectedTotalSize)."
                )
            }

            return BackupArchiveHeader(
                formatVersion = FORMAT_VERSION_1,
                kdfAlgorithmId = kdfParameters.algorithmId,
                cipherAlgorithmId = kdfParameters.cipherAlgorithmId,
                kdfIterations = kdfParameters.iterations,
                salt = salt.copyOf(),
                nonce = nonce.copyOf(),
                ciphertextWithTagLength = ciphertextWithTagLength,
                rawHeaderBytes = headerBytes.copyOf()
            )
        } catch (e: BackupExecutionException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw BackupExecutionException(
                BackupFailureReason.ENCRYPTION_FAILED,
                "Enkripsi arsip backup gagal: ${e.message ?: "error kriptografi"}",
                e
            )
        } catch (e: IOException) {
            throw BackupExecutionException(
                if (isInsufficientSpaceError(e)) {
                    BackupFailureReason.INSUFFICIENT_STORAGE
                } else {
                    BackupFailureReason.ENCRYPTION_FAILED
                },
                "Gagal menulis arsip backup terenkripsi: ${e.message ?: "IO error"}",
                e
            )
        } finally {
            rawKey?.let { Arrays.fill(it, 0) }
        }
    }

    fun readAndValidateHeader(archiveFile: File): BackupArchiveHeader {
        return readAndValidateHeaderInternal(
            archiveFile = archiveFile,
            failureMapper = ::mapFailureForBackup
        )
    }

    /**
     * Decrypts [archiveFile] into a temporary zip inside [tempVerifyDir] while checking the GCM tag
     * (covering both header AAD and ciphertext), then verifies `manifest.json`, `database.sqlite`,
     * and every listed attachment entry's byte size and SHA-256 checksum before deleting the temp zip.
     */
    fun verifyEncryptedArchive(
        archiveFile: File,
        passwordChars: CharArray,
        tempVerifyDir: File,
        expectedManifest: BackupManifest? = null,
        checkCancelled: () -> Unit = {}
    ): BackupVerificationSummary {
        val (header, manifest, _) = decryptAndProcessArchive(
            archiveFile = archiveFile,
            passwordChars = passwordChars,
            tempWorkDir = tempVerifyDir,
            expectedManifest = expectedManifest,
            extractDatabaseFile = null,
            extractAttachmentsDir = null,
            enforceStrictAttachmentCountField = false,
            checkCancelled = checkCancelled,
            failureMapper = ::mapFailureForBackup
        )
        return BackupVerificationSummary(
            header = header,
            manifest = manifest,
            verifiedAttachmentCount = manifest.attachments.size
        )
    }

    /**
     * Authenticates, decrypts, strictly validates ZIP structure (duplicate entries, path traversal,
     * unexpected entries, manifest completeness), and extracts `database.sqlite` + verified
     * attachment files into caller-owned staging paths.
     *
     * Never trusts or reads `manifest.json` before AES-256-GCM tag verification (`cipher.doFinal()`)
     * succeeds.
     */
    fun decryptAndExtractForRestore(
        archiveFile: File,
        passwordChars: CharArray,
        tempDecryptDir: File,
        outputDatabaseFile: File,
        outputAttachmentsDir: File,
        checkCancelled: () -> Unit = {}
    ): DecryptedArchiveExtractionResult {
        if (passwordChars.size < MIN_PASSWORD_LENGTH || passwordChars.all { it.isWhitespace() }) {
            throw RestoreExecutionException(
                RestoreFailureReason.INVALID_PASSWORD,
                "Kata sandi arsip minimal harus $MIN_PASSWORD_LENGTH karakter dan tidak boleh hanya spasi."
            )
        }
        val (header, manifest, extractedAttachments) = decryptAndProcessArchive(
            archiveFile = archiveFile,
            passwordChars = passwordChars,
            tempWorkDir = tempDecryptDir,
            expectedManifest = null,
            extractDatabaseFile = outputDatabaseFile,
            extractAttachmentsDir = outputAttachmentsDir,
            enforceStrictAttachmentCountField = true,
            checkCancelled = checkCancelled,
            failureMapper = ::mapFailureForRestore
        )
        return DecryptedArchiveExtractionResult(
            header = header,
            manifest = manifest,
            extractedDatabaseFile = outputDatabaseFile,
            extractedAttachmentsById = extractedAttachments
        )
    }

    private fun readAndValidateHeaderInternal(
        archiveFile: File,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ): BackupArchiveHeader {
        if (!archiveFile.isFile) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "File arsip backup tidak ditemukan atau tidak valid.",
                null
            )
        }
        val actualFileLen = archiveFile.length()
        if (actualFileLen < MAGIC_BYTES.size.toLong()) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "File terlalu kecil dan bukan arsip backup Zamira (.zmbk).",
                null
            )
        }

        val headerBytes = ByteArray(HEADER_SIZE_BYTES)
        val bytesRead = try {
            FileInputStream(archiveFile).use { input ->
                var offset = 0
                while (offset < HEADER_SIZE_BYTES) {
                    val read = input.read(headerBytes, offset, HEADER_SIZE_BYTES - offset)
                    if (read <= 0) break
                    offset += read
                }
                offset
            }
        } catch (io: IOException) {
            throw failureMapper(
                ArchiveCodecFailureKind.IO_OR_CRYPTO_ERROR,
                "Gagal membaca header arsip backup: ${io.message ?: "IO error"}",
                io
            )
        }

        if (bytesRead >= MAGIC_BYTES.size) {
            val magicSlice = headerBytes.copyOfRange(0, MAGIC_BYTES.size)
            if (!magicSlice.contentEquals(MAGIC_BYTES)) {
                throw failureMapper(
                    ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                    "Format file bukan arsip backup Zamira (.zmbk) yang valid.",
                    null
                )
            }
        }
        if (bytesRead < HEADER_SIZE_BYTES) {
            throw failureMapper(
                ArchiveCodecFailureKind.TRUNCATED_ARCHIVE,
                "Header arsip backup terpotong atau tidak lengkap.",
                null
            )
        }

        val buffer = ByteBuffer.wrap(headerBytes).order(ByteOrder.BIG_ENDIAN)
        buffer.position(MAGIC_BYTES.size)

        val version = buffer.short
        if (version != FORMAT_VERSION_1) {
            throw failureMapper(
                ArchiveCodecFailureKind.UNSUPPORTED_ARCHIVE_VERSION,
                "Versi format arsip backup tidak didukung: $version.",
                null
            )
        }

        val kdfAlgId = buffer.get()
        if (kdfAlgId != BackupKdfParameters.KDF_ALG_PBKDF2_HMAC_SHA256) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Algoritma KDF arsip tidak didukung: $kdfAlgId.",
                null
            )
        }

        val cipherAlgId = buffer.get()
        if (cipherAlgId != BackupKdfParameters.CIPHER_ALG_AES_256_GCM) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Algoritma cipher arsip tidak didukung: $cipherAlgId.",
                null
            )
        }

        val iterations = buffer.int
        if (iterations !in BackupKdfParameters.MIN_PBKDF2_ITERATIONS..BackupKdfParameters.MAX_PBKDF2_ITERATIONS) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Parameter iterasi KDF berada di luar batas yang didukung: $iterations.",
                null
            )
        }

        val saltLen = buffer.get().toInt() and 0xFF
        if (saltLen != BackupKdfParameters.DEFAULT_SALT_BYTES) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Panjang salt arsip tidak valid: $saltLen.",
                null
            )
        }
        val salt = ByteArray(saltLen).also { buffer.get(it) }

        val nonceLen = buffer.get().toInt() and 0xFF
        if (nonceLen != BackupKdfParameters.DEFAULT_NONCE_BYTES) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Panjang nonce arsip tidak valid: $nonceLen.",
                null
            )
        }
        val nonce = ByteArray(nonceLen).also { buffer.get(it) }

        val ciphertextLen = buffer.long
        if (ciphertextLen < BackupKdfParameters.GCM_TAG_LENGTH_BYTES) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Panjang payload terenkripsi tidak valid.",
                null
            )
        }

        val expectedTotal = HEADER_SIZE_BYTES.toLong() + ciphertextLen
        if (actualFileLen < expectedTotal) {
            throw failureMapper(
                ArchiveCodecFailureKind.TRUNCATED_ARCHIVE,
                "Arsip backup terpotong ($actualFileLen byte dari $expectedTotal byte yang diharapkan).",
                null
            )
        }
        if (actualFileLen > expectedTotal) {
            throw failureMapper(
                ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC,
                "Ukuran arsip ($actualFileLen byte) tidak cocok dengan header ($expectedTotal byte).",
                null
            )
        }

        return BackupArchiveHeader(
            formatVersion = version,
            kdfAlgorithmId = kdfAlgId,
            cipherAlgorithmId = cipherAlgId,
            kdfIterations = iterations,
            salt = salt,
            nonce = nonce,
            ciphertextWithTagLength = ciphertextLen,
            rawHeaderBytes = headerBytes
        )
    }

    private fun decryptAndProcessArchive(
        archiveFile: File,
        passwordChars: CharArray,
        tempWorkDir: File,
        expectedManifest: BackupManifest?,
        extractDatabaseFile: File?,
        extractAttachmentsDir: File?,
        enforceStrictAttachmentCountField: Boolean,
        checkCancelled: () -> Unit,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ): Triple<BackupArchiveHeader, BackupManifest, Map<String, File>> {
        val header = readAndValidateHeaderInternal(archiveFile, failureMapper)
        if (!tempWorkDir.exists() && !tempWorkDir.mkdirs() && !tempWorkDir.exists()) {
            throw failureMapper(
                ArchiveCodecFailureKind.INSUFFICIENT_STORAGE,
                "Gagal menyiapkan direktori kerja sementara untuk dekripsi arsip.",
                null
            )
        }
        val tempZipFile = File.createTempFile("zmbk_dec_", ".tmp.zip", tempWorkDir)
        var rawKey: ByteArray? = null

        return try {
            checkCancelled()
            rawKey = BackupKdfBenchmark.deriveRawKey(
                passwordChars = passwordChars,
                salt = header.salt,
                iterations = header.kdfIterations
            )
            val keySpec = SecretKeySpec(rawKey, "AES")
            Arrays.fill(rawKey, 0)
            rawKey = null

            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                init(
                    Cipher.DECRYPT_MODE,
                    keySpec,
                    GCMParameterSpec(BackupKdfParameters.GCM_TAG_LENGTH_BITS, header.nonce)
                )
                updateAAD(header.rawHeaderBytes)
            }

            FileInputStream(archiveFile).use { rawIn ->
                var skipped = 0L
                while (skipped < header.rawHeaderBytes.size.toLong()) {
                    val step = rawIn.skip(header.rawHeaderBytes.size.toLong() - skipped)
                    if (step <= 0L) {
                        if (rawIn.read() < 0) {
                            throw failureMapper(
                                ArchiveCodecFailureKind.TRUNCATED_ARCHIVE,
                                "Arsip terpotong pada header.",
                                null
                            )
                        }
                        skipped += 1L
                    } else {
                        skipped += step
                    }
                }

                FileOutputStream(tempZipFile).use { rawOut ->
                    BufferedOutputStream(rawOut, STREAM_BUFFER_SIZE).use { zipOut ->
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        var totalEncryptedRead = 0L
                        while (true) {
                            checkCancelled()
                            val read = rawIn.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                totalEncryptedRead += read.toLong()
                                val plain = cipher.update(buffer, 0, read)
                                if (plain != null && plain.isNotEmpty()) {
                                    zipOut.write(plain)
                                }
                            }
                        }
                        if (totalEncryptedRead != header.ciphertextWithTagLength) {
                            throw failureMapper(
                                ArchiveCodecFailureKind.TRUNCATED_ARCHIVE,
                                "Panjang payload terenkripsi tidak sesuai dengan header.",
                                null
                            )
                        }
                        val tail = cipher.doFinal()
                        if (tail.isNotEmpty()) {
                            zipOut.write(tail)
                        }
                        zipOut.flush()
                    }
                }
            }

            // AEAD authentication succeeded; now strictly inspect ZIP entries & manifest.
            val (manifest, extractedAttachments) = verifyAndOptionallyExtractZipContents(
                zipFile = tempZipFile,
                expectedManifest = expectedManifest,
                extractDatabaseFile = extractDatabaseFile,
                extractAttachmentsDir = extractAttachmentsDir,
                enforceStrictAttachmentCountField = enforceStrictAttachmentCountField,
                checkCancelled = checkCancelled,
                failureMapper = failureMapper
            )
            Triple(header, manifest, extractedAttachments)
        } catch (ce: java.util.concurrent.CancellationException) {
            throw ce
        } catch (e: BackupExecutionException) {
            throw e
        } catch (e: RestoreExecutionException) {
            throw e
        } catch (e: AEADBadTagException) {
            throw failureMapper(
                ArchiveCodecFailureKind.AUTHENTICATION_FAILED,
                "Autentikasi arsip gagal: kata sandi salah atau header/isi file backup telah dimodifikasi.",
                e
            )
        } catch (e: GeneralSecurityException) {
            throw failureMapper(
                ArchiveCodecFailureKind.IO_OR_CRYPTO_ERROR,
                "Dekripsi atau verifikasi kriptografi arsip gagal: ${e.message ?: "error kriptografi"}",
                e
            )
        } catch (e: IOException) {
            val kind = if (isInsufficientSpaceError(e)) {
                ArchiveCodecFailureKind.INSUFFICIENT_STORAGE
            } else {
                ArchiveCodecFailureKind.IO_OR_CRYPTO_ERROR
            }
            throw failureMapper(
                kind,
                "Gagal membaca atau mengekstrak isi arsip backup: ${e.message ?: "IO error"}",
                e
            )
        } finally {
            rawKey?.let { Arrays.fill(it, 0) }
            if (tempZipFile.exists()) {
                tempZipFile.delete()
            }
        }
    }

    private fun verifyAndOptionallyExtractZipContents(
        zipFile: File,
        expectedManifest: BackupManifest?,
        extractDatabaseFile: File?,
        extractAttachmentsDir: File?,
        enforceStrictAttachmentCountField: Boolean,
        checkCancelled: () -> Unit,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ): Pair<BackupManifest, Map<String, File>> {
        // 1. Sequential ZipInputStream scan detects duplicate local file headers, unsafe names,
        // directories, and truncation that ZipFile alone might silently swallow.
        val streamEntryNames = HashSet<String>()
        try {
            FileInputStream(zipFile).use { raw ->
                BufferedInputStream(raw, STREAM_BUFFER_SIZE).use { buf ->
                    ZipInputStream(buf).use { zis ->
                        while (true) {
                            checkCancelled()
                            val entry = zis.nextEntry ?: break
                            validateSafeZipEntryName(entry, failureMapper)
                            if (!streamEntryNames.add(entry.name)) {
                                throw failureMapper(
                                    ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                                    "Arsip backup berisi entri ZIP duplikat (${entry.name}) dan ditolak demi keamanan.",
                                    null
                                )
                            }
                            zis.closeEntry()
                        }
                    }
                }
            }
        } catch (ce: java.util.concurrent.CancellationException) {
            throw ce
        } catch (e: BackupExecutionException) {
            throw e
        } catch (e: RestoreExecutionException) {
            throw e
        } catch (eof: EOFException) {
            throw failureMapper(
                ArchiveCodecFailureKind.TRUNCATED_ARCHIVE,
                "Isi ZIP di dalam arsip backup terpotong.",
                eof
            )
        } catch (zipEx: ZipException) {
            throw failureMapper(
                ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING,
                "Struktur arsip ZIP backup rusak atau tidak valid.",
                zipEx
            )
        }

        // 2. Central directory scan cross-checks entry count and uniqueness.
        ZipFile(zipFile).use { zip ->
            val cdNames = HashSet<String>()
            val enumeration = zip.entries()
            while (enumeration.hasMoreElements()) {
                checkCancelled()
                val entry = enumeration.nextElement()
                validateSafeZipEntryName(entry, failureMapper)
                if (!cdNames.add(entry.name)) {
                    throw failureMapper(
                        ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                        "Direktori pusat ZIP berisi entri duplikat (${entry.name}).",
                        null
                    )
                }
            }
            if (cdNames != streamEntryNames) {
                throw failureMapper(
                    ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                    "Ketidaksesuaian daftar entri ZIP antara stream lokal dan direktori pusat.",
                    null
                )
            }

            val manifestEntry = zip.getEntry(MANIFEST_ENTRY_NAME)
                ?: throw failureMapper(
                    ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING,
                    "manifest.json tidak ditemukan di dalam arsip backup.",
                    null
                )
            if (manifestEntry.size > MAX_MANIFEST_BYTES) {
                throw failureMapper(
                    ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING,
                    "Ukuran manifest.json melebihi batas aman.",
                    null
                )
            }
            val manifestJson = readManifestTextBounded(zip, manifestEntry, failureMapper)
            val manifest = parseAndValidateManifest(
                manifestJson = manifestJson,
                enforceAttachmentCountField = enforceStrictAttachmentCountField,
                failureMapper = failureMapper
            )

            if (expectedManifest != null && manifest != expectedManifest) {
                throw failureMapper(
                    ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING,
                    "Manifest hasil dekripsi tidak cocok dengan manifest backup aktif.",
                    null
                )
            }

            if (manifest.database.archiveEntryPath != DATABASE_ENTRY_NAME) {
                throw failureMapper(
                    ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                    "Path entri database pada manifest tidak valid (${manifest.database.archiveEntryPath}).",
                    null
                )
            }

            // Ensure no unexpected entries exist outside manifest + database + attachments
            val expectedEntries = HashSet<String>(manifest.attachments.size + 2).apply {
                add(MANIFEST_ENTRY_NAME)
                add(manifest.database.archiveEntryPath)
                for (att in manifest.attachments) {
                    if (!add(att.archiveEntryPath)) {
                        throw failureMapper(
                            ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                            "Manifest memiliki path arsip lampiran duplikat (${att.archiveEntryPath}).",
                            null
                        )
                    }
                }
            }
            val unexpected = cdNames.firstOrNull { it !in expectedEntries }
            if (unexpected != null) {
                throw failureMapper(
                    ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                    "Arsip berisi entri tidak dikenal di luar manifest: $unexpected",
                    null
                )
            }

            val seenAttachmentIds = HashSet<String>(manifest.attachments.size)
            for (att in manifest.attachments) {
                if (att.attachmentId.isBlank() || !seenAttachmentIds.add(att.attachmentId)) {
                    throw failureMapper(
                        ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                        "Manifest berisi ID lampiran duplikat atau kosong: ${att.attachmentId}",
                        null
                    )
                }
            }

            // 3. Verify & optionally extract database snapshot
            streamVerifyAndOptionallyWriteEntry(
                zip = zip,
                entryPath = manifest.database.archiveEntryPath,
                expectedSize = manifest.database.sizeBytes,
                expectedSha256 = manifest.database.sha256,
                targetFile = extractDatabaseFile,
                failureKindOnMissingOrBadHash = ArchiveCodecFailureKind.CHECKSUM_OR_SIZE_MISMATCH,
                label = "snapshot database",
                checkCancelled = checkCancelled,
                failureMapper = failureMapper
            )

            // 4. Verify & optionally extract attachments into safe flat/per-id paths inside extractAttachmentsDir
            val extractedMap = LinkedHashMap<String, File>(manifest.attachments.size)
            if (extractAttachmentsDir != null && !extractAttachmentsDir.exists()) {
                if (!extractAttachmentsDir.mkdirs() && !extractAttachmentsDir.exists()) {
                    throw failureMapper(
                        ArchiveCodecFailureKind.INSUFFICIENT_STORAGE,
                        "Gagal menyiapkan direktori staging ekstraksi lampiran.",
                        null
                    )
                }
            }
            val canonicalExtractRoot = extractAttachmentsDir?.canonicalFile

            for (attachment in manifest.attachments) {
                checkCancelled()
                val destFile = if (canonicalExtractRoot != null) {
                    val safeFileToken = attachment.attachmentId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
                        .ifBlank { throw failureMapper(ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE, "ID lampiran tidak aman.", null) }
                    val candidate = File(canonicalExtractRoot, "$safeFileToken.extracted")
                    val canonicalDest = candidate.canonicalFile
                    if (!canonicalDest.path.startsWith("${canonicalExtractRoot.path}${File.separator}")) {
                        throw failureMapper(
                            ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                            "Lokasi ekstraksi lampiran keluar dari direktori staging yang diizinkan.",
                            null
                        )
                    }
                    canonicalDest
                } else {
                    null
                }

                streamVerifyAndOptionallyWriteEntry(
                    zip = zip,
                    entryPath = attachment.archiveEntryPath,
                    expectedSize = attachment.sizeBytes,
                    expectedSha256 = attachment.sha256,
                    targetFile = destFile,
                    failureKindOnMissingOrBadHash = ArchiveCodecFailureKind.ATTACHMENT_MISSING_OR_INVALID,
                    label = "lampiran ${attachment.attachmentId}",
                    checkCancelled = checkCancelled,
                    failureMapper = failureMapper
                )
                if (destFile != null) {
                    extractedMap[attachment.attachmentId] = destFile
                }
            }

            return manifest to extractedMap
        }
    }

    private fun readManifestTextBounded(
        zip: ZipFile,
        entry: ZipEntry,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        zip.getInputStream(entry).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read.toLong()
                if (total > MAX_MANIFEST_BYTES) {
                    throw failureMapper(
                        ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING,
                        "manifest.json terlalu besar atau tidak valid.",
                        null
                    )
                }
                if (read > 0) {
                    out.write(buf, 0, read)
                }
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun parseAndValidateManifest(
        manifestJson: String,
        enforceAttachmentCountField: Boolean,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ): BackupManifest {
        return try {
            val root = JSONObject(manifestJson)
            val manifest = BackupManifest.fromJsonString(manifestJson)
            if (enforceAttachmentCountField) {
                if (!root.has("attachmentCount")) {
                    throw IllegalArgumentException("Field attachmentCount tidak ada pada manifest.")
                }
                val declaredCount = root.getInt("attachmentCount")
                if (declaredCount != manifest.attachments.size) {
                    throw IllegalArgumentException(
                        "attachmentCount manifest ($declaredCount) tidak cocok dengan jumlah entri (${manifest.attachments.size})."
                    )
                }
            }
            if (manifest.formatVersion != FORMAT_VERSION_1.toInt() ||
                manifest.backupId.isBlank() ||
                manifest.schemaVersion < 1 ||
                manifest.database.sizeBytes <= 0L ||
                !SHA256_HEX_REGEX.matches(manifest.database.sha256.lowercase(Locale.ROOT)) ||
                !manifest.database.integrityCheckPassed
            ) {
                throw IllegalArgumentException("Metadata database atau versi manifest tidak lengkap/valid.")
            }
            for (att in manifest.attachments) {
                validateSafeEntryPathString(att.archiveEntryPath, allowManifestOrDb = false, failureMapper = failureMapper)
                if (att.businessId.isBlank() ||
                    att.sizeBytes < 0L ||
                    !SHA256_HEX_REGEX.matches(att.sha256.lowercase(Locale.ROOT))
                ) {
                    throw IllegalArgumentException("Metadata lampiran pada manifest tidak lengkap: ${att.attachmentId}")
                }
            }
            manifest
        } catch (ce: java.util.concurrent.CancellationException) {
            throw ce
        } catch (e: BackupExecutionException) {
            throw e
        } catch (e: RestoreExecutionException) {
            throw e
        } catch (t: Throwable) {
            throw failureMapper(
                ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING,
                "manifest.json tidak valid atau rusak: ${t.message ?: "format salah"}",
                t
            )
        }
    }

    private fun validateSafeZipEntryName(
        entry: ZipEntry,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ) {
        if (entry.isDirectory) {
            throw failureMapper(
                ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                "Entri direktori atau symlink di dalam arsip ZIP tidak diizinkan (${entry.name}).",
                null
            )
        }
        validateSafeEntryPathString(entry.name, allowManifestOrDb = true, failureMapper = failureMapper)
    }

    private fun validateSafeEntryPathString(
        name: String,
        allowManifestOrDb: Boolean,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ) {
        val isUnsafe = name.isEmpty() ||
            name != name.trim() ||
            name.contains('\u0000') ||
            name.any { it.code < 0x20 } ||
            name.startsWith("/") ||
            name.startsWith("\\") ||
            name.endsWith("/") ||
            name.contains("\\") ||
            name.contains("//") ||
            name.contains(":") ||
            name == "." ||
            name == ".." ||
            name.split('/').any { it.isEmpty() || it == "." || it == ".." }

        if (isUnsafe) {
            throw failureMapper(
                ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                "Path entri arsip tidak aman (path traversal / karakter terlarang): $name",
                null
            )
        }
        if (!allowManifestOrDb && (name == MANIFEST_ENTRY_NAME || name == DATABASE_ENTRY_NAME || !name.startsWith("attachments/"))) {
            throw failureMapper(
                ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
                "Path entri lampiran di arsip tidak valid: $name",
                null
            )
        }
    }

    private fun streamVerifyAndOptionallyWriteEntry(
        zip: ZipFile,
        entryPath: String,
        expectedSize: Long,
        expectedSha256: String,
        targetFile: File?,
        failureKindOnMissingOrBadHash: ArchiveCodecFailureKind,
        label: String,
        checkCancelled: () -> Unit,
        failureMapper: (ArchiveCodecFailureKind, String, Throwable?) -> RuntimeException
    ) {
        val entry = zip.getEntry(entryPath)
            ?: throw failureMapper(
                failureKindOnMissingOrBadHash,
                "Entri $label ($entryPath) hilang dari arsip backup.",
                null
            )
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0L

        try {
            if (targetFile != null) {
                targetFile.parentFile?.let { parent ->
                    if (!parent.exists()) parent.mkdirs()
                }
                FileOutputStream(targetFile).use { rawOut ->
                    zip.getInputStream(entry).use { input ->
                        while (true) {
                            checkCancelled()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                digest.update(buffer, 0, read)
                                rawOut.write(buffer, 0, read)
                                total += read.toLong()
                            }
                        }
                    }
                    rawOut.flush()
                    try {
                        rawOut.fd.sync()
                    } catch (_: IOException) {
                    }
                }
            } else {
                zip.getInputStream(entry).use { input ->
                    while (true) {
                        checkCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            digest.update(buffer, 0, read)
                            total += read.toLong()
                        }
                    }
                }
            }
        } catch (io: IOException) {
            if (targetFile != null && targetFile.exists()) {
                targetFile.delete()
            }
            val kind = if (isInsufficientSpaceError(io)) {
                ArchiveCodecFailureKind.INSUFFICIENT_STORAGE
            } else {
                failureKindOnMissingOrBadHash
            }
            throw failureMapper(
                kind,
                "Gagal membaca/menulis $label: ${io.message ?: "IO error"}",
                io
            )
        }

        if (total != expectedSize) {
            if (targetFile != null && targetFile.exists()) {
                targetFile.delete()
            }
            throw failureMapper(
                failureKindOnMissingOrBadHash,
                "Ukuran $label ($total byte) tidak sesuai manifest ($expectedSize byte).",
                null
            )
        }
        val actualSha = digest.digest().toLowerHex()
        if (actualSha != expectedSha256.lowercase(Locale.ROOT)) {
            if (targetFile != null && targetFile.exists()) {
                targetFile.delete()
            }
            throw failureMapper(
                failureKindOnMissingOrBadHash,
                "Checksum SHA-256 $label tidak sesuai manifest.",
                null
            )
        }
    }

    private fun encodeHeaderBytes(
        formatVersion: Short,
        kdfAlgorithmId: Byte,
        cipherAlgorithmId: Byte,
        kdfIterations: Int,
        salt: ByteArray,
        nonce: ByteArray,
        ciphertextWithTagLength: Long
    ): ByteArray {
        val out = ByteArray(HEADER_SIZE_BYTES)
        ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN).apply {
            put(MAGIC_BYTES)
            putShort(formatVersion)
            put(kdfAlgorithmId)
            put(cipherAlgorithmId)
            putInt(kdfIterations)
            put(salt.size.toByte())
            put(salt)
            put(nonce.size.toByte())
            put(nonce)
            putLong(ciphertextWithTagLength)
        }
        return out
    }

    private fun mapFailureForBackup(
        @Suppress("UNUSED_PARAMETER") kind: ArchiveCodecFailureKind,
        message: String,
        cause: Throwable?
    ): RuntimeException {
        return BackupExecutionException(
            reason = if (kind == ArchiveCodecFailureKind.INSUFFICIENT_STORAGE) {
                BackupFailureReason.INSUFFICIENT_STORAGE
            } else {
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED
            },
            message = message,
            cause = cause
        )
    }

    private fun mapFailureForRestore(
        kind: ArchiveCodecFailureKind,
        message: String,
        cause: Throwable?
    ): RuntimeException {
        val reason = when (kind) {
            ArchiveCodecFailureKind.INVALID_PASSWORD -> RestoreFailureReason.INVALID_PASSWORD
            ArchiveCodecFailureKind.CORRUPT_HEADER_OR_MAGIC -> RestoreFailureReason.CORRUPT_HEADER_OR_MAGIC
            ArchiveCodecFailureKind.UNSUPPORTED_ARCHIVE_VERSION -> RestoreFailureReason.UNSUPPORTED_ARCHIVE_VERSION
            ArchiveCodecFailureKind.TRUNCATED_ARCHIVE -> RestoreFailureReason.TRUNCATED_ARCHIVE
            ArchiveCodecFailureKind.AUTHENTICATION_FAILED -> RestoreFailureReason.AUTHENTICATION_FAILED
            ArchiveCodecFailureKind.MANIFEST_INVALID_OR_MISSING -> RestoreFailureReason.MANIFEST_INVALID_OR_MISSING
            ArchiveCodecFailureKind.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE -> RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE
            ArchiveCodecFailureKind.CHECKSUM_OR_SIZE_MISMATCH -> RestoreFailureReason.CHECKSUM_OR_SIZE_MISMATCH
            ArchiveCodecFailureKind.ATTACHMENT_MISSING_OR_INVALID -> RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID
            ArchiveCodecFailureKind.INSUFFICIENT_STORAGE -> RestoreFailureReason.INSUFFICIENT_STORAGE
            ArchiveCodecFailureKind.IO_OR_CRYPTO_ERROR -> RestoreFailureReason.CORRUPT_HEADER_OR_MAGIC
        }
        return RestoreExecutionException(
            reason = reason,
            message = message,
            cause = cause
        )
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val FORMAT_VERSION_1: Short = 1
        const val HEADER_SIZE_BYTES = 66
        const val MANIFEST_ENTRY_NAME = "manifest.json"
        const val DATABASE_ENTRY_NAME = "database.sqlite"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val STREAM_BUFFER_SIZE = 32 * 1024
        private const val MAX_MANIFEST_BYTES = 16 * 1024 * 1024L
        private val MAGIC_BYTES = "ZMBK".toByteArray(Charsets.US_ASCII)
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

        internal fun isInsufficientSpaceError(t: Throwable?): Boolean {
            var current = t
            while (current != null) {
                val msg = current.message.orEmpty()
                if (msg.contains("ENOSPC", ignoreCase = true) ||
                    msg.contains("No space left", ignoreCase = true) ||
                    msg.contains("disk full", ignoreCase = true)
                ) {
                    return true
                }
                current = current.cause
            }
            return false
        }

        internal fun ByteArray.toLowerHex(): String {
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

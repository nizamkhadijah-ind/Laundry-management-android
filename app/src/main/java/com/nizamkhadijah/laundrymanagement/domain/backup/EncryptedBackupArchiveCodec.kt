package com.nizamkhadijah.laundrymanagement.domain.backup

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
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
import java.util.zip.ZipFile
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Streaming AES-256-GCM + PBKDF2-HMAC-SHA256 encoder & verifier for Zamira `.zmbk` archives.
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
 * immediately fails AEAD authentication.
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
                BackupFailureReason.ENCRYPTION_FAILED,
                "Gagal menulis arsip backup terenkripsi: ${e.message ?: "IO error"}",
                e
            )
        } finally {
            rawKey?.let { Arrays.fill(it, 0) }
        }
    }

    fun readAndValidateHeader(archiveFile: File): BackupArchiveHeader {
        if (!archiveFile.isFile || archiveFile.length() < HEADER_SIZE_BYTES + BackupKdfParameters.GCM_TAG_LENGTH_BYTES) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "File arsip backup terlalu kecil atau rusak."
            )
        }

        val headerBytes = ByteArray(HEADER_SIZE_BYTES)
        FileInputStream(archiveFile).use { input ->
            var offset = 0
            while (offset < HEADER_SIZE_BYTES) {
                val read = input.read(headerBytes, offset, HEADER_SIZE_BYTES - offset)
                if (read <= 0) {
                    throw BackupExecutionException(
                        BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                        "Header arsip backup terpotong."
                    )
                }
                offset += read
            }
        }

        val buffer = ByteBuffer.wrap(headerBytes).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(4).also { buffer.get(it) }
        if (!magic.contentEquals(MAGIC_BYTES)) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Format file bukan arsip backup Zamira (.zmbk) yang valid."
            )
        }

        val version = buffer.short
        if (version != FORMAT_VERSION_1) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Versi format arsip backup tidak didukung: $version."
            )
        }

        val kdfAlgId = buffer.get()
        if (kdfAlgId != BackupKdfParameters.KDF_ALG_PBKDF2_HMAC_SHA256) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Algoritma KDF arsip tidak didukung: $kdfAlgId."
            )
        }

        val cipherAlgId = buffer.get()
        if (cipherAlgId != BackupKdfParameters.CIPHER_ALG_AES_256_GCM) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Algoritma cipher arsip tidak didukung: $cipherAlgId."
            )
        }

        val iterations = buffer.int
        if (iterations !in BackupKdfParameters.MIN_PBKDF2_ITERATIONS..BackupKdfParameters.MAX_PBKDF2_ITERATIONS) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Parameter iterasi KDF berada di luar batas yang didukung: $iterations."
            )
        }

        val saltLen = buffer.get().toInt() and 0xFF
        if (saltLen != BackupKdfParameters.DEFAULT_SALT_BYTES) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Panjang salt arsip tidak valid: $saltLen."
            )
        }
        val salt = ByteArray(saltLen).also { buffer.get(it) }

        val nonceLen = buffer.get().toInt() and 0xFF
        if (nonceLen != BackupKdfParameters.DEFAULT_NONCE_BYTES) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Panjang nonce arsip tidak valid: $nonceLen."
            )
        }
        val nonce = ByteArray(nonceLen).also { buffer.get(it) }

        val ciphertextLen = buffer.long
        if (ciphertextLen < BackupKdfParameters.GCM_TAG_LENGTH_BYTES) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Panjang payload terenkripsi tidak valid."
            )
        }

        val expectedTotal = HEADER_SIZE_BYTES.toLong() + ciphertextLen
        val actualFileLen = archiveFile.length()
        if (actualFileLen != expectedTotal) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Ukuran arsip ($actualFileLen byte) tidak cocok dengan header ($expectedTotal byte)."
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
        val header = readAndValidateHeader(archiveFile)
        if (!tempVerifyDir.exists()) {
            tempVerifyDir.mkdirs()
        }
        val tempZipFile = File.createTempFile("verify_", ".tmp.zip", tempVerifyDir)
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
                            throw BackupExecutionException(
                                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                                "Arsip terpotong pada header."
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
                            throw BackupExecutionException(
                                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                                "Panjang payload terenkripsi tidak sesuai dengan header."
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

            val parsedManifest = verifyDecryptedZipContents(
                zipFile = tempZipFile,
                expectedManifest = expectedManifest,
                checkCancelled = checkCancelled
            )
            BackupVerificationSummary(
                header = header,
                manifest = parsedManifest,
                verifiedAttachmentCount = parsedManifest.attachments.size
            )
        } catch (e: BackupExecutionException) {
            throw e
        } catch (e: AEADBadTagException) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Autentikasi arsip gagal (kata sandi salah atau file backup termodifikasi/rusak).",
                e
            )
        } catch (e: GeneralSecurityException) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Verifikasi kriptografi arsip gagal: ${e.message ?: "error kriptografi"}",
                e
            )
        } catch (e: IOException) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Gagal memverifikasi isi arsip backup: ${e.message ?: "IO error"}",
                e
            )
        } finally {
            rawKey?.let { Arrays.fill(it, 0) }
            if (tempZipFile.exists()) {
                tempZipFile.delete()
            }
        }
    }

    private fun verifyDecryptedZipContents(
        zipFile: File,
        expectedManifest: BackupManifest?,
        checkCancelled: () -> Unit
    ): BackupManifest {
        ZipFile(zipFile).use { zip ->
            val manifestEntry = zip.getEntry(MANIFEST_ENTRY_NAME)
                ?: throw BackupExecutionException(
                    BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                    "manifest.json tidak ditemukan di dalam arsip backup."
                )
            val manifestJson = zip.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            val manifest = try {
                BackupManifest.fromJsonString(manifestJson)
            } catch (t: Throwable) {
                throw BackupExecutionException(
                    BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                    "manifest.json tidak valid atau rusak.",
                    t
                )
            }

            if (expectedManifest != null && manifest != expectedManifest) {
                throw BackupExecutionException(
                    BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                    "Manifest hasil dekripsi tidak cocok dengan manifest backup aktif."
                )
            }

            verifyZipEntryHash(
                zip = zip,
                entryPath = manifest.database.archiveEntryPath,
                expectedSize = manifest.database.sizeBytes,
                expectedSha256 = manifest.database.sha256,
                label = "snapshot database",
                checkCancelled = checkCancelled
            )

            for (attachment in manifest.attachments) {
                checkCancelled()
                verifyZipEntryHash(
                    zip = zip,
                    entryPath = attachment.archiveEntryPath,
                    expectedSize = attachment.sizeBytes,
                    expectedSha256 = attachment.sha256,
                    label = "lampiran ${attachment.attachmentId}",
                    checkCancelled = checkCancelled
                )
            }
            return manifest
        }
    }

    private fun verifyZipEntryHash(
        zip: ZipFile,
        entryPath: String,
        expectedSize: Long,
        expectedSha256: String,
        label: String,
        checkCancelled: () -> Unit
    ) {
        val entry = zip.getEntry(entryPath)
            ?: throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Entri $label ($entryPath) hilang dari arsip backup."
            )
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0L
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
        if (total != expectedSize) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Ukuran $label ($total byte) tidak sesuai manifest ($expectedSize byte)."
            )
        }
        val actualSha = digest.digest().toLowerHex()
        if (actualSha != expectedSha256.lowercase(Locale.ROOT)) {
            throw BackupExecutionException(
                BackupFailureReason.ARCHIVE_VERIFICATION_FAILED,
                "Checksum SHA-256 $label tidak sesuai manifest."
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

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val FORMAT_VERSION_1: Short = 1
        const val HEADER_SIZE_BYTES = 66
        const val MANIFEST_ENTRY_NAME = "manifest.json"
        const val DATABASE_ENTRY_NAME = "database.sqlite"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val STREAM_BUFFER_SIZE = 32 * 1024
        private val MAGIC_BYTES = "ZMBK".toByteArray(Charsets.US_ASCII)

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

package com.nizamkhadijah.laundrymanagement.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException

data class SafExportOutcome(
    val exportedBytes: Long,
    val verificationStatus: SafVerificationStatus,
    val verificationDetail: String? = null
)

/**
 * Exports a verified `.zmbk` archive to an Android SAF destination [Uri] opened via
 * [ContentResolver.openOutputStream] with flush/sync/close guarantees and post-write re-read
 * verification via [openInputStream] when supported by the document provider.
 *
 * Honesty contract:
 * - Returns [SafVerificationStatus.VERIFIED_RE_READ] only when the exported document was actually
 *   re-read and matched exact byte length (+ AEAD/manifest verification when [passwordChars] is given).
 * - Returns [SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ] when the SAF provider refuses
 *   read-back (`null` stream, `UnsupportedOperationException`, or `SecurityException` on read).
 * - Fails closed and deletes the SAF document if re-read succeeds and detects truncation,
 *   corruption, AEAD mismatch, or manifest mismatch.
 */
class SafBackupExporter(
    private val contentResolver: ContentResolver,
    private val appContext: Context? = null,
    private val openOutputStream: (ContentResolver, Uri) -> OutputStream? = { cr, uri ->
        cr.openOutputStream(uri, "w")
    },
    private val openInputStream: (ContentResolver, Uri) -> InputStream? = { cr, uri ->
        cr.openInputStream(uri)
    },
    private val codec: EncryptedBackupArchiveCodec = EncryptedBackupArchiveCodec(),
    private val provenNewEmptyDocumentChecker: ((ContentResolver, Uri) -> Boolean)? = null,
    private val deleteDocumentOnFailure: (ContentResolver, Uri) -> Unit = { cr, uri ->
        try {
            if (appContext != null && DocumentsContract.isDocumentUri(appContext, uri)) {
                DocumentsContract.deleteDocument(cr, uri)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
        }
    }
) {
    constructor(context: Context) : this(
        contentResolver = context.applicationContext.contentResolver,
        appContext = context.applicationContext
    )

    fun exportToUri(
        encryptedArchiveFile: File,
        targetUri: Uri,
        passwordChars: CharArray? = null,
        expectedManifest: BackupManifest? = null,
        verifyTempDir: File? = null,
        destinationCreatedForThisExport: Boolean = false,
        checkCancelled: () -> Unit = {}
    ): SafExportOutcome {
        if (targetUri == Uri.EMPTY || targetUri.scheme.isNullOrBlank()) {
            throw BackupExecutionException(
                BackupFailureReason.INVALID_EXPORT_URI,
                "Lokasi tujuan ekspor SAF tidak valid."
            )
        }
        if (!encryptedArchiveFile.isFile) {
            throw BackupExecutionException(
                BackupFailureReason.SAF_WRITE_FAILED,
                "File arsip terenkripsi staging tidak ditemukan untuk diekspor."
            )
        }

        val expectedSize = encryptedArchiveFile.length()
        // Inspect ownership BEFORE opening output stream ("w"): pre-existing non-empty
        // documents or unverified URIs must never be auto-deleted on export failure.
        val canDeleteOwnedDocumentOnFailure = if (destinationCreatedForThisExport) {
            checkProvenNewEmptyDocument(targetUri)
        } else {
            false
        }

        val outStream = try {
            openOutputStream(contentResolver, targetUri)
        } catch (se: SecurityException) {
            throw BackupExecutionException(
                BackupFailureReason.SAF_OPEN_FAILED,
                "Izin menulis ke file tujuan SAF ditolak.",
                se
            )
        } catch (io: IOException) {
            throw BackupExecutionException(
                mapIoFailureReason(io, fallback = BackupFailureReason.SAF_OPEN_FAILED),
                "Gagal membuka dokumen tujuan SAF: ${io.message ?: "IO error"}",
                io
            )
        } ?: throw BackupExecutionException(
            BackupFailureReason.SAF_OPEN_FAILED,
            "Android gagal membuka stream output untuk lokasi tujuan."
        )

        var totalWritten = 0L
        var completedCleanly = false
        try {
            outStream.use { dest ->
                FileInputStream(encryptedArchiveFile).use { src ->
                    val buffer = ByteArray(EXPORT_BUFFER_SIZE)
                    while (true) {
                        checkCancelled()
                        val read = src.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            dest.write(buffer, 0, read)
                            totalWritten += read.toLong()
                        }
                    }
                }
                dest.flush()
                if (dest is FileOutputStream) {
                    try {
                        dest.fd.sync()
                    } catch (_: IOException) {
                        // Some SAF providers back onto virtual streams where fd.sync is unsupported.
                    }
                }
            }
            if (totalWritten != expectedSize) {
                throw BackupExecutionException(
                    BackupFailureReason.SAF_WRITE_FAILED,
                    "Jumlah byte terekspor ($totalWritten) tidak sesuai ukuran arsip ($expectedSize)."
                )
            }

            val outcome = verifyExportedDocumentByReRead(
                targetUri = targetUri,
                expectedSize = expectedSize,
                passwordChars = passwordChars,
                expectedManifest = expectedManifest,
                verifyTempDir = verifyTempDir,
                checkCancelled = checkCancelled
            )
            completedCleanly = true
            return outcome
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: BackupExecutionException) {
            throw e
        } catch (se: SecurityException) {
            throw BackupExecutionException(
                BackupFailureReason.SAF_OPEN_FAILED,
                "Izin menulis ke lokasi SAF hilang saat proses ekspor.",
                se
            )
        } catch (io: IOException) {
            throw BackupExecutionException(
                mapIoFailureReason(io, fallback = BackupFailureReason.SAF_WRITE_FAILED),
                "Gagal menulis arsip backup ke lokasi tujuan: ${io.message ?: "IO error"}",
                io
            )
        } finally {
            if (!completedCleanly && canDeleteOwnedDocumentOnFailure) {
                deleteDocumentOnFailure(contentResolver, targetUri)
            }
        }
    }

    private fun verifyExportedDocumentByReRead(
        targetUri: Uri,
        expectedSize: Long,
        passwordChars: CharArray?,
        expectedManifest: BackupManifest?,
        verifyTempDir: File?,
        checkCancelled: () -> Unit
    ): SafExportOutcome {
        val readStream = try {
            openInputStream(contentResolver, targetUri)
        } catch (_: UnsupportedOperationException) {
            return SafExportOutcome(
                exportedBytes = expectedSize,
                verificationStatus = SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ,
                verificationDetail = "Penyedia penyimpanan tidak mendukung pembacaan ulang untuk verifikasi akhir."
            )
        } catch (_: SecurityException) {
            return SafExportOutcome(
                exportedBytes = expectedSize,
                verificationStatus = SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ,
                verificationDetail = "Izin baca ulang tidak diberikan oleh penyedia penyimpanan; verifikasi akhir SAF tidak dapat dijalankan."
            )
        } catch (io: IOException) {
            throw BackupExecutionException(
                BackupFailureReason.SAF_VERIFICATION_FAILED,
                "Gagal membaca ulang dokumen SAF untuk verifikasi akhir: ${io.message ?: "IO error"}",
                io
            )
        }

        if (readStream == null) {
            return SafExportOutcome(
                exportedBytes = expectedSize,
                verificationStatus = SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ,
                verificationDetail = "Penyedia penyimpanan tidak mengembalikan stream baca ulang; verifikasi akhir SAF tidak dapat dijalankan."
            )
        }

        val ownsVerifyDir = verifyTempDir == null
        val rootDir = verifyTempDir ?: File.createTempFile("saf_verify_root_", "").apply {
            delete()
            mkdirs()
        }
        if (!rootDir.exists() && !rootDir.mkdirs() && !rootDir.exists()) {
            try {
                readStream.close()
            } catch (_: Throwable) {
            }
            throw BackupExecutionException(
                BackupFailureReason.INSUFFICIENT_STORAGE,
                "Gagal menyiapkan direktori sementara untuk verifikasi ulang SAF."
            )
        }

        val reReadFile = File(rootDir, "saf_reread.tmp.zmbk")
        val decryptTempDir = File(rootDir, "saf_decrypt_tmp")
        return try {
            var totalRead = 0L
            readStream.use { input ->
                FileOutputStream(reReadFile).use { out ->
                    val buffer = ByteArray(EXPORT_BUFFER_SIZE)
                    while (true) {
                        checkCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            out.write(buffer, 0, read)
                            totalRead += read.toLong()
                        }
                    }
                    out.flush()
                }
            }

            if (totalRead != expectedSize) {
                throw BackupExecutionException(
                    BackupFailureReason.SAF_VERIFICATION_FAILED,
                    "Ukuran file hasil baca ulang SAF ($totalRead byte) tidak cocok dengan arsip sumber ($expectedSize byte)."
                )
            }

            if (passwordChars != null) {
                codec.verifyEncryptedArchive(
                    archiveFile = reReadFile,
                    passwordChars = passwordChars,
                    tempVerifyDir = decryptTempDir,
                    expectedManifest = expectedManifest,
                    checkCancelled = checkCancelled
                )
            } else {
                codec.readAndValidateHeader(reReadFile)
            }

            SafExportOutcome(
                exportedBytes = expectedSize,
                verificationStatus = SafVerificationStatus.VERIFIED_RE_READ,
                verificationDetail = null
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: BackupExecutionException) {
            if (e.reason == BackupFailureReason.SAF_VERIFICATION_FAILED) {
                throw e
            }
            throw BackupExecutionException(
                BackupFailureReason.SAF_VERIFICATION_FAILED,
                "Verifikasi ulang file SAF gagal: ${e.message ?: "arsip tidak valid"}",
                e
            )
        } catch (io: IOException) {
            throw BackupExecutionException(
                BackupFailureReason.SAF_VERIFICATION_FAILED,
                "Gagal membaca ulang atau memvalidasi arsip di lokasi SAF: ${io.message ?: "IO error"}",
                io
            )
        } finally {
            if (reReadFile.exists()) reReadFile.delete()
            if (decryptTempDir.exists()) decryptTempDir.deleteRecursively()
            if (ownsVerifyDir && rootDir.exists()) rootDir.deleteRecursively()
        }
    }

    private fun mapIoFailureReason(io: IOException, fallback: BackupFailureReason): BackupFailureReason {
        var current: Throwable? = io
        while (current != null) {
            if (current is ErrnoException && current.errno == OsConstants.ENOSPC) {
                return BackupFailureReason.INSUFFICIENT_STORAGE
            }
            val msg = current.message
            if (msg != null && (msg.contains("ENOSPC", ignoreCase = true) ||
                    msg.contains("No space left", ignoreCase = true) ||
                    msg.contains("disk full", ignoreCase = true))
            ) {
                return BackupFailureReason.INSUFFICIENT_STORAGE
            }
            current = current.cause
        }
        return fallback
    }

    private fun checkProvenNewEmptyDocument(uri: Uri): Boolean {
        return try {
            provenNewEmptyDocumentChecker?.invoke(contentResolver, uri)
                ?: isProvenNewEmptySafDocument(contentResolver, appContext, uri)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        private const val EXPORT_BUFFER_SIZE = 32 * 1024

        internal fun isProvenNewEmptySafDocument(
            contentResolver: ContentResolver,
            context: Context?,
            uri: Uri
        ): Boolean {
            if (context == null || !DocumentsContract.isDocumentUri(context, uri)) {
                return false
            }
            return try {
                contentResolver.query(
                    uri,
                    arrayOf(
                        OpenableColumns.SIZE,
                        DocumentsContract.Document.COLUMN_FLAGS
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use false
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx < 0 || cursor.isNull(sizeIdx)) return@use false
                    if (cursor.getLong(sizeIdx) != 0L) return@use false

                    val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                    if (flagsIdx >= 0 && !cursor.isNull(flagsIdx)) {
                        val flags = cursor.getInt(flagsIdx)
                        if ((flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) == 0) {
                            return@use false
                        }
                    }
                    true
                } ?: false
            } catch (_: Throwable) {
                false
            }
        }
    }
}

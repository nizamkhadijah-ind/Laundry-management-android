package com.nizamkhadijah.laundrymanagement.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.OsConstants
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Exports a verified `.zmbk` archive to an Android SAF destination [Uri] opened via
 * [ContentResolver.openOutputStream] with strict flush/sync/close guarantees and no partial
 * success reporting.
 */
class SafBackupExporter(
    private val contentResolver: ContentResolver,
    private val appContext: Context? = null,
    private val openOutputStream: (ContentResolver, Uri) -> OutputStream? = { cr, uri ->
        cr.openOutputStream(uri, "w")
    },
    private val deleteDocumentOnFailure: (ContentResolver, Uri) -> Unit = { cr, uri ->
        try {
            if (appContext != null && DocumentsContract.isDocumentUri(appContext, uri)) {
                DocumentsContract.deleteDocument(cr, uri)
            }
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
        checkCancelled: () -> Unit = {}
    ): Long {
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
            completedCleanly = true
            return totalWritten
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
            if (!completedCleanly) {
                deleteDocumentOnFailure(contentResolver, targetUri)
            }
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

    companion object {
        private const val EXPORT_BUFFER_SIZE = 32 * 1024
    }
}

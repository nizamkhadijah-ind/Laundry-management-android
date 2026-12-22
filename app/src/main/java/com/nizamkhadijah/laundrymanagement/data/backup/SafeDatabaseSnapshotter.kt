package com.nizamkhadijah.laundrymanagement.data.backup

import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec.Companion.toLowerHex
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

data class WalCheckpointResult(
    val busy: Int,
    val logPages: Int,
    val checkpointedPages: Int
)

data class DatabaseSnapshotResult(
    val snapshotFile: File,
    val sizeBytes: Long,
    val sha256: String,
    val userVersion: Int,
    val integrityCheckPassed: Boolean,
    val walCheckpoint: WalCheckpointResult
)

/**
 * Produces a consistent file-level snapshot of [AppDatabase] strictly while the caller holds
 * exclusive [DatabaseOperationCoordinator] maintenance ownership ([DatabaseOperationAccess]),
 * without closing or reopening the singleton [AppDatabase] instance and without relying on
 * `VACUUM INTO` (so minSdk 26 is fully supported).
 */
class SafeDatabaseSnapshotter(
    private val database: AppDatabase,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val checkpointExecutor: (SupportSQLiteDatabase) -> WalCheckpointResult = ::defaultWalCheckpoint,
    private val postCheckpointHook: (() -> Unit)? = null
) {

    fun captureConsistentSnapshot(
        databaseAccess: DatabaseOperationAccess,
        targetSnapshotFile: File,
        checkCancelled: () -> Unit = {}
    ): DatabaseSnapshotResult {
        val mainDbPath = databaseOperationCoordinator.withDatabaseOperationBlocking(databaseAccess) {
            checkCancelled()
            val writableDb = database.openHelper.writableDatabase
            if (writableDb.inTransaction()) {
                throw BackupExecutionException(
                    BackupFailureReason.DATABASE_WAL_CHECKPOINT_FAILED,
                    "Transaksi SQLite masih terbuka saat snapshot hendak dimulai."
                )
            }
            val rawPath = writableDb.path
            if (rawPath.isNullOrBlank() || rawPath == ":memory:") {
                throw BackupExecutionException(
                    BackupFailureReason.DATABASE_INTEGRITY_FAILED,
                    "Database in-memory tidak mendukung snapshot file fisik."
                )
            }

            val checkpoint = checkpointExecutor(writableDb)
            postCheckpointHook?.invoke()

            val walFile = File("$rawPath-wal")
            if (checkpoint.busy != 0) {
                throw BackupExecutionException(
                    BackupFailureReason.DATABASE_WAL_CHECKPOINT_FAILED,
                    "Checkpoint WAL tidak dapat diselesaikan karena koneksi SQLite masih sibuk (busy=${checkpoint.busy})."
                )
            }
            if (checkpoint.logPages > checkpoint.checkpointedPages && walFile.exists() && walFile.length() > 0L) {
                throw BackupExecutionException(
                    BackupFailureReason.DATABASE_WAL_CHECKPOINT_FAILED,
                    "Checkpoint WAL belum tuntas (${checkpoint.checkpointedPages}/${checkpoint.logPages} halaman)."
                )
            }

            val sourceDbFile = File(rawPath)
            if (!sourceDbFile.isFile || !sourceDbFile.canRead()) {
                throw BackupExecutionException(
                    BackupFailureReason.DATABASE_INTEGRITY_FAILED,
                    "File database SQLite utama tidak ditemukan atau tidak dapat dibaca."
                )
            }

            targetSnapshotFile.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var copiedBytes = 0L
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            try {
                FileInputStream(sourceDbFile).use { input ->
                    FileOutputStream(targetSnapshotFile).use { output ->
                        while (true) {
                            checkCancelled()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                digest.update(buffer, 0, read)
                                output.write(buffer, 0, read)
                                copiedBytes += read.toLong()
                            }
                        }
                        output.flush()
                        try {
                            output.fd.sync()
                        } catch (_: IOException) {
                            // Virtual/test filesystems may throw on fd.sync.
                        }
                    }
                }
            } catch (e: IOException) {
                if (targetSnapshotFile.exists()) {
                    targetSnapshotFile.delete()
                }
                val isSpace = e.message?.contains("ENOSPC", ignoreCase = true) == true ||
                    e.message?.contains("space", ignoreCase = true) == true
                throw BackupExecutionException(
                    if (isSpace) BackupFailureReason.INSUFFICIENT_STORAGE else BackupFailureReason.DATABASE_INTEGRITY_FAILED,
                    "Gagal menyalin snapshot database ke staging: ${e.message ?: "IO error"}",
                    e
                )
            }

            Triple(checkpoint, copiedBytes, digest.digest().toLowerHex())
        }

        val (checkpoint, copiedBytes, sha256) = mainDbPath

        val (integrityOk, userVersion) = verifySnapshotFileIntegrity(targetSnapshotFile)
        if (!integrityOk || userVersion != AppDatabase.DATABASE_VERSION) {
            if (targetSnapshotFile.exists()) {
                targetSnapshotFile.delete()
            }
            throw BackupExecutionException(
                BackupFailureReason.DATABASE_INTEGRITY_FAILED,
                "Verifikasi integritas snapshot gagal (integrity=$integrityOk, userVersion=$userVersion)."
            )
        }

        return DatabaseSnapshotResult(
            snapshotFile = targetSnapshotFile,
            sizeBytes = copiedBytes,
            sha256 = sha256,
            userVersion = userVersion,
            integrityCheckPassed = integrityOk,
            walCheckpoint = checkpoint
        )
    }

    private fun verifySnapshotFileIntegrity(snapshotFile: File): Pair<Boolean, Int> {
        var roDb: SQLiteDatabase? = null
        return try {
            roDb = SQLiteDatabase.openDatabase(
                snapshotFile.path,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            val integrity = roDb.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                val rows = mutableListOf<String>()
                while (cursor.moveToNext()) {
                    rows.add(cursor.getString(0)?.trim().orEmpty())
                }
                rows.size == 1 && rows[0].equals("ok", ignoreCase = true)
            }
            val userVersion = roDb.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }
            integrity to userVersion
        } catch (t: Throwable) {
            throw BackupExecutionException(
                BackupFailureReason.DATABASE_INTEGRITY_FAILED,
                "Gagal membuka/memeriksa snapshot SQLite: ${t.message ?: "error"}",
                t
            )
        } finally {
            try {
                roDb?.close()
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 32 * 1024

        fun defaultWalCheckpoint(db: SupportSQLiteDatabase): WalCheckpointResult {
            db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                if (!cursor.moveToFirst()) {
                    throw BackupExecutionException(
                        BackupFailureReason.DATABASE_WAL_CHECKPOINT_FAILED,
                        "PRAGMA wal_checkpoint(TRUNCATE) tidak mengembalikan status."
                    )
                }
                return WalCheckpointResult(
                    busy = cursor.getInt(0),
                    logPages = cursor.getInt(1),
                    checkpointedPages = cursor.getInt(2)
                )
            }
        }
    }
}

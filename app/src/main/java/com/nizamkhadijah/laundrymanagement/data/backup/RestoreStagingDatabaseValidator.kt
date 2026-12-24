package com.nizamkhadijah.laundrymanagement.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.migration.Migration
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.BusinessIdentityValidationMode
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec.Companion.toLowerHex
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreFailureReason
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException

data class ValidatedStagingDatabaseResult(
    val stagedDatabaseFile: File,
    val sourceSchemaVersion: Int,
    val targetSchemaVersion: Int,
    val migratedDatabaseSizeBytes: Long,
    val migratedDatabaseSha256: String,
    val businessId: String,
    val centralBusinessId: String?,
    val businessName: String,
    val activeAttachments: List<AttachmentEntity>
)

/**
 * Validates and migrates an extracted backup SQLite file inside an isolated staging copy using
 * the active [AppDatabase] migrations and constraint callbacks — without touching the live
 * database file or singleton [AppDatabase] instance, and strictly disallowing destructive migrations.
 */
class RestoreStagingDatabaseValidator(
    private val context: Context,
    private val migrations: Array<Migration> = AppDatabase.ALL_MIGRATIONS,
    private val targetSchemaVersion: Int = AppDatabase.DATABASE_VERSION
) {

    fun validateAndMigrateToStaging(
        extractedDatabaseFile: File,
        stagingDatabaseOutputFile: File,
        manifest: BackupManifest,
        expectedActiveBusiness: BusinessEntity?,
        businessIdentityValidationMode: BusinessIdentityValidationMode,
        checkCancelled: () -> Unit = {}
    ): ValidatedStagingDatabaseResult {
        checkCancelled()
        verifySqliteFileHeader(extractedDatabaseFile)

        val (sourceVersion, preflightIntegrityOk) = readPreflightVersionAndIntegrity(extractedDatabaseFile)
        if (sourceVersion < 1) {
            throw RestoreExecutionException(
                RestoreFailureReason.MANIFEST_INVALID_OR_MISSING,
                "Versi schema database arsip tidak valid ($sourceVersion)."
            )
        }
        if (sourceVersion != manifest.schemaVersion || sourceVersion != manifest.database.userVersion) {
            throw RestoreExecutionException(
                RestoreFailureReason.MANIFEST_INVALID_OR_MISSING,
                "Ketidaksesuaian versi schema antara manifest (${manifest.schemaVersion}) dan database ($sourceVersion)."
            )
        }
        if (sourceVersion > targetSchemaVersion) {
            throw RestoreExecutionException(
                RestoreFailureReason.UNSUPPORTED_NEWER_SCHEMA,
                "Arsip dibuat dari schema v$sourceVersion yang lebih baru daripada aplikasi saat ini (v$targetSchemaVersion). Perbarui aplikasi terlebih dahulu."
            )
        }
        if (!hasContiguousMigrationPath(migrations, sourceVersion, targetSchemaVersion)) {
            throw RestoreExecutionException(
                RestoreFailureReason.MISSING_MIGRATION_PATH,
                "Jalur migrasi lengkap dari schema v$sourceVersion ke v$targetSchemaVersion tidak tersedia."
            )
        }
        if (!preflightIntegrityOk) {
            throw RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Pemeriksaan integritas SQLite awal (PRAGMA integrity_check) pada arsip gagal."
            )
        }

        checkCancelled()
        copyFileToStagingWithSiblingCleanup(extractedDatabaseFile, stagingDatabaseOutputFile, checkCancelled)

        var stagingRoomDb: AppDatabase? = null
        val (businessEntity, activeAttachments) = try {
            val builder = Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                stagingDatabaseOutputFile.absolutePath
            )
                .addMigrations(*migrations)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
            // Intentionally NEVER enable fallbackToDestructiveMigration().

            stagingRoomDb = builder.build()
            val writableDb = stagingRoomDb.openHelper.writableDatabase

            val postVersion = writableDb.query("PRAGMA user_version").use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }
            if (postVersion != targetSchemaVersion) {
                throw RestoreExecutionException(
                    RestoreFailureReason.MISSING_MIGRATION_PATH,
                    "Versi database hasil migrasi staging ($postVersion) tidak mencapai target v$targetSchemaVersion."
                )
            }

            assertPragmaIntegrityOk(writableDb)
            assertPragmaForeignKeyClean(writableDb)

            val businesses = queryBusinessesBlocking(writableDb)
            val primaryBusiness = selectAndValidatePrimaryBusiness(
                businesses = businesses,
                stagingDb = stagingRoomDb,
                writableDb = writableDb,
                manifest = manifest,
                expectedActiveBusiness = expectedActiveBusiness,
                mode = businessIdentityValidationMode
            )

            val attachments = stagingRoomDb.attachmentDao().listAllByStatusSync(STATUS_ACTIVE)

            // Flush all WAL pages into the main SQLite staging file cleanly before close.
            writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                if (cursor.moveToFirst() && cursor.getInt(0) != 0) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                        "Gagal menyatukan WAL database staging saat persiapan aktivasi."
                    )
                }
            }

            primaryBusiness to attachments
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: RestoreExecutionException) {
            throw e
        } catch (t: Throwable) {
            throw classifyStagingMigrationFailure(t, sourceVersion, targetSchemaVersion)
        } finally {
            try {
                stagingRoomDb?.close()
            } catch (_: Throwable) {
            }
        }

        // Remove empty or transient WAL/SHM/Journal files next to staging DB and verify standalone readability.
        deleteSqliteSidecars(stagingDatabaseOutputFile)
        val (postCloseIntegrityOk, finalUserVersion, postCloseFkOk) = readStandaloneVerification(stagingDatabaseOutputFile)
        if (!postCloseIntegrityOk) {
            throw RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Database staging gagal lolos PRAGMA integrity_check setelah checkpoint."
            )
        }
        if (!postCloseFkOk) {
            throw RestoreExecutionException(
                RestoreFailureReason.FOREIGN_KEY_VIOLATION,
                "Database staging memiliki pelanggaran relasi foreign key."
            )
        }
        if (finalUserVersion != targetSchemaVersion) {
            throw RestoreExecutionException(
                RestoreFailureReason.MISSING_MIGRATION_PATH,
                "Versi final database staging ($finalUserVersion) tidak sesuai target v$targetSchemaVersion."
            )
        }

        val (finalSize, finalSha) = computeFileSizeAndSha256(stagingDatabaseOutputFile, checkCancelled)
        return ValidatedStagingDatabaseResult(
            stagedDatabaseFile = stagingDatabaseOutputFile,
            sourceSchemaVersion = sourceVersion,
            targetSchemaVersion = targetSchemaVersion,
            migratedDatabaseSizeBytes = finalSize,
            migratedDatabaseSha256 = finalSha,
            businessId = businessEntity.id,
            centralBusinessId = businessEntity.centralBusinessId,
            businessName = businessEntity.businessName,
            activeAttachments = activeAttachments
        )
    }

    private fun verifySqliteFileHeader(file: File) {
        if (!file.isFile || file.length() < SQLITE_MAGIC.size.toLong()) {
            throw RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "File database di dalam arsip tidak valid atau terlalu kecil."
            )
        }
        val header = ByteArray(SQLITE_MAGIC.size)
        FileInputStream(file).use { input ->
            var read = 0
            while (read < header.size) {
                val n = input.read(header, read, header.size - read)
                if (n <= 0) break
                read += n
            }
            if (read != header.size || !header.contentEquals(SQLITE_MAGIC)) {
                throw RestoreExecutionException(
                    RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                    "Header SQLite tidak valid pada database di dalam arsip backup."
                )
            }
        }
    }

    private fun readPreflightVersionAndIntegrity(file: File): Pair<Int, Boolean> {
        var roDb: SQLiteDatabase? = null
        return try {
            roDb = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
            val version = roDb.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }
            val integrity = checkSqliteIntegrity(roDb)
            version to integrity
        } catch (t: Throwable) {
            throw RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Gagal membaca database SQLite arsip untuk validasi awal: ${t.message ?: "error"}",
                t
            )
        } finally {
            try {
                roDb?.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun readStandaloneVerification(file: File): Triple<Boolean, Int, Boolean> {
        var roDb: SQLiteDatabase? = null
        return try {
            roDb = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
            val integrity = checkSqliteIntegrity(roDb)
            val version = roDb.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }
            val fkClean = roDb.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                !cursor.moveToFirst()
            }
            Triple(integrity, version, fkClean)
        } catch (t: Throwable) {
            throw RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Gagal memverifikasi database staging pasca-migrasi: ${t.message ?: "error"}",
                t
            )
        } finally {
            try {
                roDb?.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun checkSqliteIntegrity(db: SQLiteDatabase): Boolean {
        return db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
            val rows = mutableListOf<String>()
            while (cursor.moveToNext()) {
                rows.add(cursor.getString(0)?.trim().orEmpty())
            }
            rows.size == 1 && rows[0].equals("ok", ignoreCase = true)
        }
    }

    private fun assertPragmaIntegrityOk(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        val ok = db.query("PRAGMA integrity_check").use { cursor ->
            val rows = mutableListOf<String>()
            while (cursor.moveToNext()) {
                rows.add(cursor.getString(0)?.trim().orEmpty())
            }
            rows.size == 1 && rows[0].equals("ok", ignoreCase = true)
        }
        if (!ok) {
            throw RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Database hasil migrasi gagal lolos pemeriksaan PRAGMA integrity_check."
            )
        }
    }

    private fun assertPragmaForeignKeyClean(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.query("PRAGMA foreign_key_check").use { cursor ->
            if (cursor.moveToFirst()) {
                val table = cursor.getString(0)
                val rowId = cursor.getLong(1)
                val parent = cursor.getString(2)
                throw RestoreExecutionException(
                    RestoreFailureReason.FOREIGN_KEY_VIOLATION,
                    "Ditemukan pelanggaran foreign key pada tabel '$table' (rowid=$rowId, parent='$parent')."
                )
            }
        }
    }

    private fun queryBusinessesBlocking(db: androidx.sqlite.db.SupportSQLiteDatabase): List<BusinessEntity> {
        val result = mutableListOf<BusinessEntity>()
        db.query(
            """
            SELECT `id`, `central_business_id`, `business_name`, `owner_name`, `owner_phone`,
                   `business_address`, `business_status`, `registration_status`,
                   `identity_verified_at`, `business_timezone`, `created_at`, `updated_at`
            FROM `businesses`
            ORDER BY `created_at` ASC
            """.trimIndent()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    BusinessEntity(
                        id = cursor.getString(0),
                        centralBusinessId = if (cursor.isNull(1)) null else cursor.getString(1),
                        businessName = cursor.getString(2),
                        ownerName = cursor.getString(3),
                        ownerPhone = if (cursor.isNull(4)) null else cursor.getString(4),
                        businessAddress = if (cursor.isNull(5)) null else cursor.getString(5),
                        businessStatus = cursor.getString(6),
                        registrationStatus = cursor.getString(7),
                        identityVerifiedAt = if (cursor.isNull(8)) null else cursor.getLong(8),
                        businessTimezone = cursor.getString(9),
                        createdAt = cursor.getLong(10),
                        updatedAt = cursor.getLong(11)
                    )
                )
            }
        }
        return result
    }

    private fun selectAndValidatePrimaryBusiness(
        businesses: List<BusinessEntity>,
        stagingDb: AppDatabase,
        writableDb: androidx.sqlite.db.SupportSQLiteDatabase,
        manifest: BackupManifest,
        expectedActiveBusiness: BusinessEntity?,
        mode: BusinessIdentityValidationMode
    ): BusinessEntity {
        if (businesses.size != 1) {
            throw RestoreExecutionException(
                RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                "Database backup harus memiliki tepat satu identitas usaha utama (ditemukan ${businesses.size})."
            )
        }
        val primary = businesses.first()
        if (primary.businessStatus != STATUS_ACTIVE || primary.id.isBlank()) {
            throw RestoreExecutionException(
                RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                "Status usaha pada database backup tidak ACTIVE atau ID usaha kosong."
            )
        }

        // Verify active OWNER exists for primary business
        val activeOwnersCount = writableDb.query(
            "SELECT COUNT(*) FROM `users` WHERE `business_id` = ? AND `role` = 'OWNER' AND `status` = 'ACTIVE'",
            arrayOf(primary.id)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
        if (activeOwnersCount < 1) {
            throw RestoreExecutionException(
                RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                "Database backup tidak memiliki akun Pemilik (OWNER) aktif yang terhubung ke usaha."
            )
        }

        // All manifest attachments must belong to the archive's primary business
        val mismatchedManifestAtt = manifest.attachments.firstOrNull { it.businessId != primary.id }
        if (mismatchedManifestAtt != null) {
            throw RestoreExecutionException(
                RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                "Identitas usaha lampiran pada manifest (${mismatchedManifestAtt.businessId}) tidak cocok dengan usaha database (${primary.id})."
            )
        }

        // Every backup_jobs entry with backupId must match primary business
        val jobBusinessId = stagingDb.backupJobDao().getByIdSync(manifest.backupId)?.businessId
        if (jobBusinessId != null && jobBusinessId != primary.id) {
            throw RestoreExecutionException(
                RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                "Identitas usaha pada catatan backup (${jobBusinessId}) tidak cocok dengan usaha database (${primary.id})."
            )
        }

        if (mode == BusinessIdentityValidationMode.MATCH_ACTIVE_BUSINESS && expectedActiveBusiness != null) {
            val sameLocalId = primary.id == expectedActiveBusiness.id
            val sameVerifiedCentralId = !expectedActiveBusiness.centralBusinessId.isNullOrBlank() &&
                primary.centralBusinessId == expectedActiveBusiness.centralBusinessId
            if (!sameLocalId && !sameVerifiedCentralId) {
                throw RestoreExecutionException(
                    RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH,
                    "Arsip backup berasal dari usaha berbeda ('${primary.businessName}') dan tidak sesuai dengan usaha aktif ('${expectedActiveBusiness.businessName}')."
                )
            }
        }

        return primary
    }

    private fun copyFileToStagingWithSiblingCleanup(
        sourceFile: File,
        targetFile: File,
        checkCancelled: () -> Unit
    ) {
        deleteSqliteSidecars(targetFile)
        if (targetFile.exists()) {
            targetFile.delete()
        }
        targetFile.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw RestoreExecutionException(
                    RestoreFailureReason.INSUFFICIENT_STORAGE,
                    "Gagal menyiapkan direktori staging database."
                )
            }
        }
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        checkCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) output.write(buffer, 0, read)
                    }
                    output.flush()
                    try {
                        output.fd.sync()
                    } catch (_: IOException) {
                    }
                }
            }
        } catch (io: IOException) {
            if (targetFile.exists()) targetFile.delete()
            val isSpace = EncryptedBackupArchiveCodec.isInsufficientSpaceError(io)
            throw RestoreExecutionException(
                if (isSpace) RestoreFailureReason.INSUFFICIENT_STORAGE else RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Gagal menyalin database ke staging migrasi: ${io.message ?: "IO error"}",
                io
            )
        }
    }

    private fun classifyStagingMigrationFailure(
        t: Throwable,
        sourceVersion: Int,
        targetVersion: Int
    ): RestoreExecutionException {
        if (t is RestoreExecutionException) return t
        val msg = generateSequence(t) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")
        return when {
            EncryptedBackupArchiveCodec.isInsufficientSpaceError(t) -> RestoreExecutionException(
                RestoreFailureReason.INSUFFICIENT_STORAGE,
                "Penyimpanan tidak cukup saat memigrasi database staging.",
                t
            )
            msg.contains("migration didn't properly handle", ignoreCase = true) ||
                msg.contains("A migration from", ignoreCase = true) ||
                msg.contains("cannot verify the data integrity", ignoreCase = true) ||
                msg.contains("Pre-packaged database", ignoreCase = true) -> RestoreExecutionException(
                RestoreFailureReason.MISSING_MIGRATION_PATH,
                "Schema atau jalur migrasi dari v$sourceVersion ke v$targetVersion tidak kompatibel: ${t.message ?: "migration error"}",
                t
            )
            msg.contains("foreign key", ignoreCase = true) -> RestoreExecutionException(
                RestoreFailureReason.FOREIGN_KEY_VIOLATION,
                "Database gagal validasi foreign key saat migrasi: ${t.message ?: "FK error"}",
                t
            )
            else -> RestoreExecutionException(
                RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                "Validasi atau migrasi database staging gagal: ${t.message ?: t::class.java.simpleName}",
                t
            )
        }
    }

    private fun computeFileSizeAndSha256(
        file: File,
        checkCancelled: () -> Unit
    ): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var total = 0L
        FileInputStream(file).use { input ->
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
        return total to digest.digest().toLowerHex()
    }

    companion object {
        private const val STATUS_ACTIVE = "ACTIVE"
        private const val COPY_BUFFER_SIZE = 32 * 1024
        private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        fun hasContiguousMigrationPath(
            migrations: Array<Migration>,
            startVersion: Int,
            targetVersion: Int
        ): Boolean {
            if (startVersion == targetVersion) return true
            if (startVersion > targetVersion) return false
            val edges = HashMap<Int, MutableList<Int>>()
            for (migration in migrations) {
                if (migration.endVersion > migration.startVersion &&
                    migration.startVersion >= startVersion &&
                    migration.endVersion <= targetVersion
                ) {
                    edges.getOrPut(migration.startVersion) { mutableListOf() }
                        .add(migration.endVersion)
                }
            }
            val visited = HashSet<Int>()
            val queue = ArrayDeque<Int>()
            queue.addLast(startVersion)
            visited.add(startVersion)
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val nexts = edges[current].orEmpty()
                for (next in nexts) {
                    if (next == targetVersion) return true
                    if (visited.add(next)) {
                        queue.addLast(next)
                    }
                }
            }
            return false
        }

        internal fun deleteSqliteSidecars(dbFile: File) {
            listOf("-wal", "-shm", "-journal").forEach { suffix ->
                val sidecar = File("${dbFile.path}$suffix")
                if (sidecar.exists()) {
                    sidecar.delete()
                }
            }
        }
    }
}

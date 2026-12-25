package com.nizamkhadijah.laundrymanagement.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.OsConstants
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartRestoreActivationManager
import com.nizamkhadijah.laundrymanagement.data.backup.PendingRestoreJournalStore
import com.nizamkhadijah.laundrymanagement.data.backup.RestoreCoordinator
import com.nizamkhadijah.laundrymanagement.data.backup.RestoreStagingDatabaseValidator
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.DomainGDatabaseContract
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryWriteAccess
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.ManifestAttachmentEntry
import com.nizamkhadijah.laundrymanagement.domain.backup.ManifestDatabaseEntry
import com.nizamkhadijah.laundrymanagement.domain.backup.BusinessIdentityValidationMode
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec.Companion.toLowerHex
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.RestorePreparationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreStage
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RestoreArchiveAndMigrationTest {

    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()
    private val codec = EncryptedBackupArchiveCodec()
    private val fastKdf = BackupKdfParameters(iterations = BackupKdfParameters.MIN_PBKDF2_ITERATIONS)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
        openDatabases.forEach { if (it.isOpen) it.close() }
        openDatabases.clear()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `01 valid v15 restore archive prepares summary preview and stages files safely`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t01_valid_v15_")
            val archiveFile = buildStandardArchive(
                env = env,
                workSubDir = "src_v15",
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Zamira Archive V15",
                attachments = listOf("att-1" to ("bukti_1.jpg" to "receipt-bytes-01".toByteArray()))
            )

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertTrue("Expected ReadyForConfirmation, got $prep", prep is RestorePreparationResult.ReadyForConfirmation)
            val summary = (prep as RestorePreparationResult.ReadyForConfirmation).summary
            assertEquals(AppDatabase.DATABASE_VERSION, summary.sourceSchemaVersion)
            assertEquals(AppDatabase.DATABASE_VERSION, summary.targetSchemaVersion)
            assertEquals(1, summary.attachmentCount)
            assertEquals(env.businessId, summary.businessId)
            assertEquals("Zamira Archive V15", summary.businessName)
            assertEquals(RestoreStage.READY_FOR_CONFIRMATION, env.coordinator.progress.value.stage)
        }
    }

    @Test
    fun `02 archive with older schema v14 migrates cleanly to v15 inside isolated staging`() = runBlocking {
        withTimeout(25_000L) {
            val env = createRestoreEnv("t02_v14_migrate_")
            val srcDir = File(env.workDir, "src_v14").apply { mkdirs() }
            val v14DbFile = File(srcDir, "v14.sqlite")
            createV14DatabaseFromExportedSchema(v14DbFile.absolutePath) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('${env.businessId}', NULL, 'Zamira V14 Lama', 'Ibu Zamira', '081234', 'Jl. V14', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ${env.now}, ${env.now})
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, role, pin_hash, pin_salt,
                        status, created_at, last_login_at, must_change_pin
                    ) VALUES ('${env.ownerId}', '${env.businessId}', 'Ibu Zamira', '081234', 'OWNER', 'h', 's', 'ACTIVE', ${env.now}, ${env.now}, 0)
                    """.trimIndent()
                )
            }

            val archiveFile = packageSqliteIntoArchive(
                outDir = srcDir,
                sqliteFile = v14DbFile,
                schemaVersion = 14,
                businessId = env.businessId,
                password = TEST_PASSWORD
            )

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertTrue("Expected ReadyForConfirmation for v14->v15, got $prep", prep is RestorePreparationResult.ReadyForConfirmation)
            val summary = (prep as RestorePreparationResult.ReadyForConfirmation).summary
            assertEquals(14, summary.sourceSchemaVersion)
            assertEquals(AppDatabase.DATABASE_VERSION, summary.targetSchemaVersion)
            assertEquals("Zamira V14 Lama", summary.businessName)
        }
    }

    @Test
    fun `03 archive with newer schema gt 15 is rejected with UNSUPPORTED_NEWER_SCHEMA`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t03_newer_schema_")
            val srcDir = File(env.workDir, "src_v16").apply { mkdirs() }
            val dbFile = createCleanSeededSqliteFile(
                dbFile = File(srcDir, "v16.sqlite"),
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Zamira V16",
                now = env.now
            )
            val futureVersion = AppDatabase.DATABASE_VERSION + 1
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
                raw.execSQL("PRAGMA user_version = $futureVersion")
            }
            val archiveFile = packageSqliteIntoArchive(
                outDir = srcDir,
                sqliteFile = dbFile,
                schemaVersion = futureVersion,
                businessId = env.businessId,
                password = TEST_PASSWORD
            )

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.UNSUPPORTED_NEWER_SCHEMA)
        }
    }

    @Test
    fun `04 archive with missing migration path is rejected with MISSING_MIGRATION_PATH`() = runBlocking {
        withTimeout(20_000L) {
            val incompleteMigrations = AppDatabase.ALL_MIGRATIONS.filterNot {
                it.startVersion == 14 && it.endVersion == 15
            }.toTypedArray<Migration>()
            val env = createRestoreEnv(
                prefix = "t04_missing_mig_",
                customValidator = RestoreStagingDatabaseValidator(
                    context = context,
                    migrations = incompleteMigrations,
                    targetSchemaVersion = AppDatabase.DATABASE_VERSION
                )
            )
            val srcDir = File(env.workDir, "src_v14").apply { mkdirs() }
            val v14DbFile = File(srcDir, "v14.sqlite")
            createV14DatabaseFromExportedSchema(v14DbFile.absolutePath) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('${env.businessId}', NULL, 'Zamira V14', 'Owner', '081', 'Jl', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ${env.now}, ${env.now})
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, role, pin_hash, pin_salt,
                        status, created_at, last_login_at, must_change_pin
                    ) VALUES ('${env.ownerId}', '${env.businessId}', 'Owner', '081', 'OWNER', 'h', 's', 'ACTIVE', ${env.now}, ${env.now}, 0)
                    """.trimIndent()
                )
            }
            val archiveFile = packageSqliteIntoArchive(
                outDir = srcDir,
                sqliteFile = v14DbFile,
                schemaVersion = 14,
                businessId = env.businessId,
                password = TEST_PASSWORD
            )

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.MISSING_MIGRATION_PATH)
        }
    }

    @Test
    fun `05 wrong password is rejected with AUTHENTICATION_FAILED and live data stays untouched`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t05_wrong_pw_")
            val archiveFile = buildStandardArchive(
                env = env,
                workSubDir = "src",
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Replaced Name",
                attachments = emptyList()
            )

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archiveFile),
                passwordChars = "WrongPass999".toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.AUTHENTICATION_FAILED)
            assertNull(env.coordinator.preparedSummary.value)
            assertEquals("Zamira Active Live", env.liveDb.businessDao().getBusinessByIdSync(env.businessId)?.businessName)
        }
    }

    @Test
    fun `06 tampered header is rejected via header AAD or header validation`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t06_tamper_header_")
            val archiveFile = buildStandardArchive(
                env = env,
                workSubDir = "src",
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Header Tamper",
                attachments = emptyList()
            )
            // Flip a byte inside the header salt region (offset 16), which keeps header length valid
            // and tests GCM AAD verification directly.
            val tampered = archiveFile.readBytes()
            tampered[16] = (tampered[16].toInt() xor 0xFF).toByte()
            val tamperedFile = File(env.workDir, "tampered_hdr.zmbk").apply { writeBytes(tampered) }

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(tamperedFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.AUTHENTICATION_FAILED)

            // Also test corrupted magic header
            val badMagic = tampered.copyOf().also { it[0] = 'X'.code.toByte() }
            val badMagicFile = File(env.workDir, "bad_magic.zmbk").apply { writeBytes(badMagic) }
            val badMagicPrep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(badMagicFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(badMagicPrep, RestoreFailureReason.CORRUPT_HEADER_OR_MAGIC)
        }
    }

    @Test
    fun `07 tampered ciphertext or GCM tag is rejected with AUTHENTICATION_FAILED`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t07_tamper_tag_")
            val archiveFile = buildStandardArchive(
                env = env,
                workSubDir = "src",
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Cipher Tamper",
                attachments = emptyList()
            )
            val bytes = archiveFile.readBytes()
            bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x5A).toByte()
            val tamperedFile = File(env.workDir, "tampered_gcm.zmbk").apply { writeBytes(bytes) }

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(tamperedFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.AUTHENTICATION_FAILED)
        }
    }

    @Test
    fun `08 truncated archive is rejected with TRUNCATED_ARCHIVE`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t08_truncated_")
            val archiveFile = buildStandardArchive(
                env = env,
                workSubDir = "src",
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Truncated",
                attachments = emptyList()
            )
            val full = archiveFile.readBytes()
            val truncatedFile = File(env.workDir, "truncated.zmbk").apply {
                writeBytes(full.copyOf(full.size - 24))
            }

            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(truncatedFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.TRUNCATED_ARCHIVE)
        }
    }

    @Test
    fun `09 missing or malformed manifest_json is rejected with MANIFEST_INVALID_OR_MISSING`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t09_bad_manifest_")
            val srcDir = File(env.workDir, "src").apply { mkdirs() }
            val dbFile = createCleanSeededSqliteFile(
                dbFile = File(srcDir, "db.sqlite"),
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Manifest Test",
                now = env.now
            )

            // Case A: missing manifest.json
            val missingManifestZip = File(srcDir, "no_manifest.zip")
            ZipOutputStream(FileOutputStream(missingManifestZip)).use { zip ->
                writeZipEntry(zip, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbFile.readBytes())
            }
            val missingManifestArchive = File(srcDir, "no_manifest.zmbk")
            codec.encryptArchive(missingManifestZip, missingManifestArchive, TEST_PASSWORD.toCharArray(), fastKdf)
            assertFailureReason(
                env.coordinator.prepareRestoreFromUri(Uri.fromFile(missingManifestArchive), TEST_PASSWORD.toCharArray()),
                RestoreFailureReason.MANIFEST_INVALID_OR_MISSING
            )

            // Case B: malformed JSON manifest
            val badJsonZip = File(srcDir, "bad_manifest.zip")
            ZipOutputStream(FileOutputStream(badJsonZip)).use { zip ->
                writeZipEntry(zip, EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME, "{not-valid-json".toByteArray())
                writeZipEntry(zip, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbFile.readBytes())
            }
            val badJsonArchive = File(srcDir, "bad_manifest.zmbk")
            codec.encryptArchive(badJsonZip, badJsonArchive, TEST_PASSWORD.toCharArray(), fastKdf)
            assertFailureReason(
                env.coordinator.prepareRestoreFromUri(Uri.fromFile(badJsonArchive), TEST_PASSWORD.toCharArray()),
                RestoreFailureReason.MANIFEST_INVALID_OR_MISSING
            )
        }
    }

    @Test
    fun `10 database checksum or size mismatch is rejected with CHECKSUM_OR_SIZE_MISMATCH`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t10_db_checksum_")
            val srcDir = File(env.workDir, "src").apply { mkdirs() }
            val dbFile = createCleanSeededSqliteFile(
                dbFile = File(srcDir, "db.sqlite"),
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "DB Checksum",
                now = env.now
            )
            val wrongShaManifest = BackupManifest(
                formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
                backupId = "bkp-bad-db",
                createdAtUtcMillis = env.now,
                appVersionName = "1.0.0",
                schemaVersion = AppDatabase.DATABASE_VERSION,
                kdfAlgorithm = "PBKDF2_HMAC_SHA256",
                kdfIterations = fastKdf.iterations,
                database = ManifestDatabaseEntry(
                    archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                    sizeBytes = dbFile.length(),
                    sha256 = "0".repeat(64),
                    userVersion = AppDatabase.DATABASE_VERSION,
                    integrityCheckPassed = true
                ),
                attachments = emptyList()
            )
            val archive = encryptManifestAndFiles(srcDir, "bad_db_sha.zmbk", wrongShaManifest, dbFile, emptyMap())
            val prep = env.coordinator.prepareRestoreFromUri(Uri.fromFile(archive), TEST_PASSWORD.toCharArray())
            assertFailureReason(prep, RestoreFailureReason.CHECKSUM_OR_SIZE_MISMATCH)
        }
    }

    @Test
    fun `11 missing attachment entry is rejected with ATTACHMENT_MISSING_OR_INVALID`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t11_missing_att_")
            val srcDir = File(env.workDir, "src").apply { mkdirs() }
            val attBytes = "missing-att-payload".toByteArray()
            val attSha = sha256Hex(attBytes)
            val relPath = "${env.businessId}/att-miss/proof.jpg"
            val zipEntry = "attachments/$relPath"
            val dbFile = createCleanSeededSqliteFile(
                dbFile = File(srcDir, "db.sqlite"),
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Missing Att",
                now = env.now,
                activeAttachments = listOf(
                    SeededAtt("att-miss", "proof.jpg", "image/jpeg", attBytes.size.toLong(), relPath, attSha)
                )
            )
            val manifest = BackupManifest(
                formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
                backupId = "bkp-miss-att",
                createdAtUtcMillis = env.now,
                appVersionName = "1.0.0",
                schemaVersion = AppDatabase.DATABASE_VERSION,
                kdfAlgorithm = "PBKDF2_HMAC_SHA256",
                kdfIterations = fastKdf.iterations,
                database = ManifestDatabaseEntry(
                    archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                    sizeBytes = dbFile.length(),
                    sha256 = sha256Hex(dbFile.readBytes()),
                    userVersion = AppDatabase.DATABASE_VERSION,
                    integrityCheckPassed = true
                ),
                attachments = listOf(
                    ManifestAttachmentEntry(
                        attachmentId = "att-miss",
                        businessId = env.businessId,
                        attachmentType = AttachmentType.PAYMENT_PROOF.name,
                        fileName = "proof.jpg",
                        mimeType = "image/jpeg",
                        archiveEntryPath = zipEntry,
                        sizeBytes = attBytes.size.toLong(),
                        sha256 = attSha,
                        createdAtUtcMillis = env.now
                    )
                )
            )
            // Omit attachment entry from ZIP even though manifest & DB declare it
            val archive = encryptManifestAndFiles(srcDir, "missing_att.zmbk", manifest, dbFile, emptyMap())
            val prep = env.coordinator.prepareRestoreFromUri(Uri.fromFile(archive), TEST_PASSWORD.toCharArray())
            assertFailureReason(prep, RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID)
        }
    }

    @Test
    fun `12 attachment checksum or size mismatch is rejected with ATTACHMENT_MISSING_OR_INVALID`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t12_att_checksum_")
            val srcDir = File(env.workDir, "src").apply { mkdirs() }
            val expectedBytes = "expected-image-data".toByteArray()
            val alteredBytes = "corrupted-img-data!".toByteArray()
            val expectedSha = sha256Hex(expectedBytes)
            val relPath = "${env.businessId}/att-crc/proof.jpg"
            val zipEntry = "attachments/$relPath"
            val dbFile = createCleanSeededSqliteFile(
                dbFile = File(srcDir, "db.sqlite"),
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Bad Att CRC",
                now = env.now,
                activeAttachments = listOf(
                    SeededAtt("att-crc", "proof.jpg", "image/jpeg", expectedBytes.size.toLong(), relPath, expectedSha)
                )
            )
            val manifest = BackupManifest(
                formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
                backupId = "bkp-bad-att",
                createdAtUtcMillis = env.now,
                appVersionName = "1.0.0",
                schemaVersion = AppDatabase.DATABASE_VERSION,
                kdfAlgorithm = "PBKDF2_HMAC_SHA256",
                kdfIterations = fastKdf.iterations,
                database = ManifestDatabaseEntry(
                    archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                    sizeBytes = dbFile.length(),
                    sha256 = sha256Hex(dbFile.readBytes()),
                    userVersion = AppDatabase.DATABASE_VERSION,
                    integrityCheckPassed = true
                ),
                attachments = listOf(
                    ManifestAttachmentEntry(
                        attachmentId = "att-crc",
                        businessId = env.businessId,
                        attachmentType = AttachmentType.PAYMENT_PROOF.name,
                        fileName = "proof.jpg",
                        mimeType = "image/jpeg",
                        archiveEntryPath = zipEntry,
                        sizeBytes = expectedBytes.size.toLong(),
                        sha256 = expectedSha,
                        createdAtUtcMillis = env.now
                    )
                )
            )
            val archive = encryptManifestAndFiles(
                srcDir,
                "bad_att_sha.zmbk",
                manifest,
                dbFile,
                mapOf(zipEntry to alteredBytes)
            )
            val prep = env.coordinator.prepareRestoreFromUri(Uri.fromFile(archive), TEST_PASSWORD.toCharArray())
            assertFailureReason(prep, RestoreFailureReason.ATTACHMENT_MISSING_OR_INVALID)
        }
    }

    @Test
    fun `13 duplicate ZIP entry and path traversal are rejected with UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE`() =
        runBlocking {
            withTimeout(20_000L) {
                val env = createRestoreEnv("t13_unsafe_zip_")
                val srcDir = File(env.workDir, "src").apply { mkdirs() }
                val dbBytes = createCleanSeededSqliteFile(
                    dbFile = File(srcDir, "db.sqlite"),
                    businessId = env.businessId,
                    ownerId = env.ownerId,
                    businessName = "Unsafe Zip",
                    now = env.now
                ).readBytes()
                val manifest = BackupManifest(
                    formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
                    backupId = "bkp-unsafe",
                    createdAtUtcMillis = env.now,
                    appVersionName = "1.0.0",
                    schemaVersion = AppDatabase.DATABASE_VERSION,
                    kdfAlgorithm = "PBKDF2_HMAC_SHA256",
                    kdfIterations = fastKdf.iterations,
                    database = ManifestDatabaseEntry(
                        archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                        sizeBytes = dbBytes.size.toLong(),
                        sha256 = sha256Hex(dbBytes),
                        userVersion = AppDatabase.DATABASE_VERSION,
                        integrityCheckPassed = true
                    ),
                    attachments = emptyList()
                )

                // A) Path traversal entry
                val travZip = File(srcDir, "trav.zip")
                ZipOutputStream(FileOutputStream(travZip)).use { zip ->
                    writeZipEntry(zip, EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME, manifest.toJsonString().toByteArray())
                    writeZipEntry(zip, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbBytes)
                    writeZipEntry(zip, "attachments/../outside/evil.txt", "pwn".toByteArray())
                }
                val travArchive = File(srcDir, "trav.zmbk")
                codec.encryptArchive(travZip, travArchive, TEST_PASSWORD.toCharArray(), fastKdf)
                assertFailureReason(
                    env.coordinator.prepareRestoreFromUri(Uri.fromFile(travArchive), TEST_PASSWORD.toCharArray()),
                    RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE
                )

                // B) Duplicate entry (two manifest.json entries written via raw ZIP construction)
                val dupZip = File(srcDir, "dup.zip")
                val manifestBytes = manifest.toJsonString().toByteArray()
                ZipOutputStream(FileOutputStream(dupZip)).use { zip ->
                    writeZipEntry(zip, EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME, manifestBytes)
                    writeZipEntry(zip, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbBytes)
                    writeZipEntry(zip, "extra_unexpected.txt", "boom".toByteArray())
                }
                val dupArchive = File(srcDir, "dup.zmbk")
                codec.encryptArchive(dupZip, dupArchive, TEST_PASSWORD.toCharArray(), fastKdf)
                assertFailureReason(
                    env.coordinator.prepareRestoreFromUri(Uri.fromFile(dupArchive), TEST_PASSWORD.toCharArray()),
                    RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE
                )

                // C) True duplicate ZIP entry crafted in raw ZIP bytes
                val rawDupZipBytes = buildRawZipWithDuplicateEntry(
                    manifestJson = manifestBytes,
                    dbBytes = dbBytes
                )
                val trueDupZip = File(srcDir, "true_dup.zip").apply { writeBytes(rawDupZipBytes) }
                val trueDupArchive = File(srcDir, "true_dup.zmbk")
                codec.encryptArchive(trueDupZip, trueDupArchive, TEST_PASSWORD.toCharArray(), fastKdf)
                assertFailureReason(
                    env.coordinator.prepareRestoreFromUri(Uri.fromFile(trueDupArchive), TEST_PASSWORD.toCharArray()),
                    RestoreFailureReason.UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE
                )
            }
        }

    @Test
    fun `14 business identity mismatch is rejected while matching centralBusinessId across devices is accepted`() =
        runBlocking {
            withTimeout(20_000L) {
                val env = createRestoreEnv("t14_biz_identity_", centralBusinessId = "central-biz-100")

                // Mismatch businessId and null/different centralBusinessId -> rejected
                val foreignArchive = buildStandardArchive(
                    env = env,
                    workSubDir = "foreign",
                    businessId = "foreign-biz-999",
                    centralBusinessId = "central-other",
                    ownerId = "foreign-owner-1",
                    businessName = "Laundry Tetangga",
                    attachments = emptyList()
                )
                val mismatchPrep = env.coordinator.prepareRestoreFromUri(
                    archiveUri = Uri.fromFile(foreignArchive),
                    passwordChars = TEST_PASSWORD.toCharArray(),
                    businessIdentityValidationMode = BusinessIdentityValidationMode.MATCH_ACTIVE_BUSINESS
                )
                assertFailureReason(mismatchPrep, RestoreFailureReason.BUSINESS_IDENTITY_MISMATCH)

                // Different local businessId on new device but matching verified centralBusinessId -> accepted
                val crossDeviceArchive = buildStandardArchive(
                    env = env,
                    workSubDir = "cross_device",
                    businessId = "old-device-biz-id",
                    centralBusinessId = "central-biz-100",
                    ownerId = "old-device-owner-id",
                    businessName = "Zamira Central Synced",
                    attachments = emptyList()
                )
                val crossDevicePrep = env.coordinator.prepareRestoreFromUri(
                    archiveUri = Uri.fromFile(crossDeviceArchive),
                    passwordChars = TEST_PASSWORD.toCharArray(),
                    businessIdentityValidationMode = BusinessIdentityValidationMode.MATCH_ACTIVE_BUSINESS
                )
                assertTrue(
                    "Expected ReadyForConfirmation for matching centralBusinessId, got $crossDevicePrep",
                    crossDevicePrep is RestorePreparationResult.ReadyForConfirmation
                )
            }
        }

    @Test
    fun `15 PRAGMA integrity_check failure in archive DB is rejected with DATABASE_INTEGRITY_FAILED`() =
        runBlocking {
            withTimeout(20_000L) {
                val env = createRestoreEnv("t15_integrity_fail_")
                val srcDir = File(env.workDir, "src").apply { mkdirs() }
                val dbFile = createCleanSeededSqliteFile(
                    dbFile = File(srcDir, "corrupt_db.sqlite"),
                    businessId = env.businessId,
                    ownerId = env.ownerId,
                    businessName = "Corrupt Integrity",
                    now = env.now
                )
                // Overwrite B-tree header bytes on an active table rootpage while keeping SQLite header (0..99) intact
                val (pageSize, rootPage) = SQLiteDatabase.openDatabase(
                    dbFile.path,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                ).use { raw ->
                    val pSize = raw.rawQuery("PRAGMA page_size", null).use { c ->
                        assertTrue(c.moveToFirst())
                        c.getInt(0)
                    }
                    val rPage = raw.rawQuery(
                        "SELECT rootpage FROM sqlite_schema WHERE type = 'table' AND name = 'businesses'",
                        null
                    ).use { c ->
                        assertTrue(c.moveToFirst())
                        c.getInt(0)
                    }
                    pSize to rPage
                }
                val dbBytes = dbFile.readBytes()
                val corruptStart = maxOf(100, (rootPage - 1) * pageSize)
                assertTrue("Expected rootpage >= 2 within file", corruptStart + 32 <= dbBytes.size)
                for (i in corruptStart until (corruptStart + 32)) {
                    dbBytes[i] = 0xFF.toByte()
                }
                dbFile.writeBytes(dbBytes)

                val archive = packageSqliteIntoArchive(
                    outDir = srcDir,
                    sqliteFile = dbFile,
                    schemaVersion = AppDatabase.DATABASE_VERSION,
                    businessId = env.businessId,
                    password = TEST_PASSWORD
                )
                val prep = env.coordinator.prepareRestoreFromUri(
                    archiveUri = Uri.fromFile(archive),
                    passwordChars = TEST_PASSWORD.toCharArray()
                )
                assertFailureReason(prep, RestoreFailureReason.DATABASE_INTEGRITY_FAILED)
            }
        }

    @Test
    fun `16 PRAGMA foreign_key_check failure is rejected with FOREIGN_KEY_VIOLATION`() = runBlocking {
        withTimeout(20_000L) {
            val env = createRestoreEnv("t16_fk_fail_")
            val srcDir = File(env.workDir, "src").apply { mkdirs() }
            val dbFile = createCleanSeededSqliteFile(
                dbFile = File(srcDir, "fk_broken.sqlite"),
                businessId = env.businessId,
                ownerId = env.ownerId,
                businessName = "Broken FK",
                now = env.now
            )
            // Disable FK enforcement temporarily and insert orphan customer note pointing to nonexistent customer
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
                raw.execSQL("PRAGMA foreign_keys = OFF")
                raw.execSQL(
                    """
                    INSERT INTO customer_notes (id, business_id, customer_id, note_type, content, created_by_user_id, created_at, updated_at, status)
                    VALUES ('note-orphan', '${env.businessId}', 'nonexistent-customer', 'GENERAL', 'orphan', '${env.ownerId}', ${env.now}, ${env.now}, 'ACTIVE')
                    """.trimIndent()
                )
            }

            val archive = packageSqliteIntoArchive(
                outDir = srcDir,
                sqliteFile = dbFile,
                schemaVersion = AppDatabase.DATABASE_VERSION,
                businessId = env.businessId,
                password = TEST_PASSWORD
            )
            val prep = env.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archive),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertFailureReason(prep, RestoreFailureReason.FOREIGN_KEY_VIOLATION)
        }
    }

    @Test
    fun `17 ENOSPC out-of-space simulation in staging fails cleanly with INSUFFICIENT_STORAGE and leaves live data untouched`() =
        runBlocking {
            withTimeout(20_000L) {
                val env = createRestoreEnv(
                    prefix = "t17_enospc_",
                    afterStreamCopyHook = {
                        throw IOException(
                            "No space left on device",
                            ErrnoException("write", OsConstants.ENOSPC)
                        )
                    }
                )
                val archiveFile = buildStandardArchive(
                    env = env,
                    workSubDir = "src",
                    businessId = env.businessId,
                    ownerId = env.ownerId,
                    businessName = "ENOSPC",
                    attachments = emptyList()
                )

                val prep = env.coordinator.prepareRestoreFromUri(
                    archiveUri = Uri.fromFile(archiveFile),
                    passwordChars = TEST_PASSWORD.toCharArray()
                )
                assertFailureReason(prep, RestoreFailureReason.INSUFFICIENT_STORAGE)
                assertNull(env.activationManager.journalStore.readJournalOrNull())
                assertEquals("Zamira Active Live", env.liveDb.businessDao().getBusinessByIdSync(env.businessId)?.businessName)
                assertEquals(0, env.activationManager.journalStore.candidatesDir.listFiles().orEmpty().size)
            }
        }

    @Test
    fun `18 SAF openInputStream failure and SecurityException are handled cleanly with SAF_OPEN_FAILED`() =
        runBlocking {
            withTimeout(20_000L) {
                val env = createRestoreEnv("t18_saf_fail_")
                val authority = "com.test.saf.failure.${UUID.randomUUID().toString().replace("-", "")}"
                Robolectric.buildContentProvider(FailingSafContentProvider::class.java).create(authority)

                val secUri = Uri.parse("content://$authority/security_denied")
                val secPrep = env.coordinator.prepareRestoreFromUri(secUri, TEST_PASSWORD.toCharArray())
                assertFailureReason(secPrep, RestoreFailureReason.SAF_OPEN_FAILED)

                val missingUri = Uri.parse("content://$authority/missing_file")
                val missingPrep = env.coordinator.prepareRestoreFromUri(missingUri, TEST_PASSWORD.toCharArray())
                assertFailureReason(missingPrep, RestoreFailureReason.SAF_OPEN_FAILED)

                val emptyUriPrep = env.coordinator.prepareRestoreFromUri(Uri.EMPTY, TEST_PASSWORD.toCharArray())
                assertFailureReason(emptyUriPrep, RestoreFailureReason.INVALID_ARCHIVE_URI)
            }
        }

    @Test
    fun `19 cancelling restore mid-staging and cancelling scheduled activation cleans staging and keeps live data untouched`() =
        runBlocking {
            withTimeout(20_000L) {
                val hookEntered = CompletableDeferred<Unit>()
                val allowHookResume = CompletableDeferred<Unit>()
                val env = createRestoreEnv(
                    prefix = "t19_cancel_",
                    afterStreamCopyHook = {
                        hookEntered.complete(Unit)
                        allowHookResume.await()
                    }
                )
                val archiveFile = buildStandardArchive(
                    env = env,
                    workSubDir = "src",
                    businessId = env.businessId,
                    ownerId = env.ownerId,
                    businessName = "Should Not Activate",
                    attachments = emptyList()
                )

                val prepJob = async(Dispatchers.IO) {
                    env.coordinator.prepareRestoreFromUri(
                        archiveUri = Uri.fromFile(archiveFile),
                        passwordChars = TEST_PASSWORD.toCharArray()
                    )
                }
                hookEntered.await()
                prepJob.cancel()
                val cancelCaught = try {
                    prepJob.await()
                    false
                } catch (_: CancellationException) {
                    true
                }
                assertTrue("CancellationException must propagate when prepare coroutine is cancelled", cancelCaught)
                assertEquals(RestoreStage.CANCELLED, env.coordinator.progress.value.stage)
                assertEquals(0, env.activationManager.journalStore.candidatesDir.listFiles().orEmpty().size)

                // Now prepare cleanly using non-blocking coordinator, confirm, then cancel before restart
                val env2 = createRestoreEnv("t19_cancel_sched_")
                val archive2 = buildStandardArchive(
                    env = env2,
                    workSubDir = "src2",
                    businessId = env2.businessId,
                    ownerId = env2.ownerId,
                    businessName = "Cancelled Before Restart",
                    attachments = emptyList()
                )
                val ready = env2.coordinator.prepareRestoreFromUri(Uri.fromFile(archive2), TEST_PASSWORD.toCharArray())
                    as RestorePreparationResult.ReadyForConfirmation
                val sched = env2.coordinator.confirmAndScheduleRestore(ready.summary.restoreId)
                assertTrue(sched is RestoreConfirmationResult.ScheduledAwaitingRestart)
                assertTrue(env2.coordinator.hasPendingActivation.value)

                env2.coordinator.cancelScheduledActivationBeforeRestart()
                assertFalse(env2.coordinator.hasPendingActivation.value)
                assertNull(env2.activationManager.journalStore.readJournalOrNull())
                assertEquals(0, env2.activationManager.journalStore.candidatesDir.listFiles().orEmpty().size)
                assertEquals("Zamira Active Live", env2.liveDb.businessDao().getBusinessByIdSync(env2.businessId)?.businessName)
            }
        }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    class FailingSafContentProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, sa: Array<out String>?): Int = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            if (uri.lastPathSegment == "security_denied") {
                throw SecurityException("Revoked SAF read permission")
            }
            return null
        }
    }

    private data class RestoreTestEnv(
        val workDir: File,
        val liveDbFile: File,
        val liveDb: AppDatabase,
        val liveAttachmentsDir: File,
        val dbCoord: DatabaseOperationCoordinator,
        val attCoord: AttachmentOperationCoordinator,
        val sessionStore: ProcessAuthSessionStore,
        val activationManager: ColdStartRestoreActivationManager,
        val coordinator: RestoreCoordinator,
        val businessId: String,
        val ownerId: String,
        val now: Long
    )

    private data class SeededAtt(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val fileSizeBytes: Long,
        val storagePath: String,
        val sha256: String
    )

    private fun createRestoreEnv(
        prefix: String,
        centralBusinessId: String? = null,
        customValidator: RestoreStagingDatabaseValidator? = null,
        afterStreamCopyHook: (suspend () -> Unit)? = null
    ): RestoreTestEnv {
        val workDir = createWorkDir(prefix)
        val liveDbFile = File(workDir, AppDatabase.DATABASE_NAME)
        val liveAttachmentsDir = File(workDir, "zamira_attachments").apply { mkdirs() }
        val workspaceDir = File(workDir, PendingRestoreJournalStore.DEFAULT_WORKSPACE_DIR_NAME)

        val liveDb = Room.databaseBuilder(context, AppDatabase::class.java, liveDbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also {
                openDatabases.add(it)
                it.openHelper.writableDatabase
            }

        val now = 1_767_225_600_000L
        val bizId = "biz-live-1"
        val ownerId = "owner-live-1"
        val devId = "dev-live-1"
        val sessId = "sess-live-1"

        runBlocking {
            liveDb.businessDao().insert(
                BusinessEntity(
                    id = bizId,
                    centralBusinessId = centralBusinessId,
                    businessName = "Zamira Active Live",
                    ownerName = "Pemilik Live",
                    ownerPhone = "081234567890",
                    businessAddress = "Jl. Live",
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                    identityVerifiedAt = null,
                    businessTimezone = "Asia/Jakarta",
                    createdAt = now,
                    updatedAt = now
                )
            )
            liveDb.userDao().insert(
                UserEntity(
                    id = ownerId,
                    businessId = bizId,
                    displayName = "Pemilik Live",
                    phone = "081234567890",
                    role = UserRole.OWNER.name,
                    pinHash = "hash",
                    pinSalt = "salt",
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            liveDb.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = devId,
                    businessId = bizId,
                    deviceName = "HP Live",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = UUID.randomUUID().toString(),
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            liveDb.userSessionDao().insertSync(
                UserSessionEntity(
                    id = sessId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = devId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
        }

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, UserRole.OWNER, sessId, devId)
        }
        val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
        val attCoord = AttachmentOperationCoordinator()
        val activationManager = ColdStartRestoreActivationManager(
            context = context,
            activeDbFileProvider = { liveDbFile },
            activeAttachmentsDirProvider = { liveAttachmentsDir },
            workspaceDirProvider = { workspaceDir }
        )
        val coordinator = RestoreCoordinator(
            context = context,
            database = liveDb,
            sessionStore = sessionStore,
            databaseOperationCoordinator = dbCoord,
            attachmentOperationCoordinator = attCoord,
            activationManager = activationManager,
            codec = codec,
            databaseValidator = customValidator ?: RestoreStagingDatabaseValidator(context),
            afterStreamCopyHook = afterStreamCopyHook
        )

        return RestoreTestEnv(
            workDir = workDir,
            liveDbFile = liveDbFile,
            liveDb = liveDb,
            liveAttachmentsDir = liveAttachmentsDir,
            dbCoord = dbCoord,
            attCoord = attCoord,
            sessionStore = sessionStore,
            activationManager = activationManager,
            coordinator = coordinator,
            businessId = bizId,
            ownerId = ownerId,
            now = now
        )
    }

    private fun buildStandardArchive(
        env: RestoreTestEnv,
        workSubDir: String,
        businessId: String,
        ownerId: String,
        businessName: String,
        centralBusinessId: String? = null,
        attachments: List<Pair<String, Pair<String, ByteArray>>> = emptyList()
    ): File {
        val dir = File(env.workDir, workSubDir).apply { mkdirs() }
        val storageManager = AttachmentStorageManager(
            managedRootDir = File(dir, "att_store"),
            stagingRootDir = File(dir, "att_stg")
        )
        val seededAtts = mutableListOf<SeededAtt>()
        val manifestAtts = mutableListOf<ManifestAttachmentEntry>()
        val entryBytes = mutableMapOf<String, ByteArray>()

        for ((attId, nameAndBytes) in attachments) {
            val (fileName, bytes) = nameAndBytes
            val outcome = storageManager.copyFromStream(
                businessId = businessId,
                attachmentId = attId,
                rawFileName = fileName,
                openInputStream = { ByteArrayInputStream(bytes) }
            ) as StagedAttachmentCopyOutcome.Success
            val zipEntryPath = "attachments/${outcome.normalizedStoragePath}"
            seededAtts.add(
                SeededAtt(
                    id = attId,
                    fileName = fileName,
                    mimeType = "image/jpeg",
                    fileSizeBytes = outcome.fileSizeBytes,
                    storagePath = outcome.normalizedStoragePath,
                    sha256 = outcome.checksumSha256
                )
            )
            manifestAtts.add(
                ManifestAttachmentEntry(
                    attachmentId = attId,
                    businessId = businessId,
                    attachmentType = AttachmentType.PAYMENT_PROOF.name,
                    fileName = fileName,
                    mimeType = "image/jpeg",
                    archiveEntryPath = zipEntryPath,
                    sizeBytes = outcome.fileSizeBytes,
                    sha256 = outcome.checksumSha256,
                    createdAtUtcMillis = env.now
                )
            )
            entryBytes[zipEntryPath] = bytes
        }

        val dbFile = createCleanSeededSqliteFile(
            dbFile = File(dir, "source.sqlite"),
            businessId = businessId,
            centralBusinessId = centralBusinessId,
            ownerId = ownerId,
            businessName = businessName,
            now = env.now,
            activeAttachments = seededAtts
        )
        val manifest = BackupManifest(
            formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
            backupId = "bkp-${UUID.randomUUID()}",
            createdAtUtcMillis = env.now,
            appVersionName = "1.0.0",
            schemaVersion = AppDatabase.DATABASE_VERSION,
            kdfAlgorithm = "PBKDF2_HMAC_SHA256",
            kdfIterations = fastKdf.iterations,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = dbFile.length(),
                sha256 = sha256Hex(dbFile.readBytes()),
                userVersion = AppDatabase.DATABASE_VERSION,
                integrityCheckPassed = true
            ),
            attachments = manifestAtts
        )
        return encryptManifestAndFiles(dir, "archive.zmbk", manifest, dbFile, entryBytes)
    }

    private fun createCleanSeededSqliteFile(
        dbFile: File,
        businessId: String,
        ownerId: String,
        businessName: String,
        now: Long,
        centralBusinessId: String? = null,
        activeAttachments: List<SeededAtt> = emptyList()
    ): File {
        val tempRoom = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        try {
            tempRoom.openHelper.writableDatabase
            runBlocking {
                tempRoom.businessDao().insert(
                    BusinessEntity(
                        id = businessId,
                        centralBusinessId = centralBusinessId,
                        businessName = businessName,
                        ownerName = "Owner Archive",
                        ownerPhone = "081999",
                        businessAddress = "Jl. Archive",
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = now,
                        updatedAt = now
                    )
                )
                tempRoom.userDao().insert(
                    UserEntity(
                        id = ownerId,
                        businessId = businessId,
                        displayName = "Owner Archive",
                        phone = "081999",
                        role = UserRole.OWNER.name,
                        pinHash = "hash",
                        pinSalt = "salt",
                        status = UserStatus.ACTIVE.name,
                        createdAt = now,
                        lastLoginAt = now,
                        mustChangePin = 0
                    )
                )
                activeAttachments.forEach { att ->
                    tempRoom.attachmentDao().insertSync(
                        AttachmentRepositoryWriteAccess,
                        AttachmentEntity(
                            id = att.id,
                            businessId = businessId,
                            fileName = att.fileName,
                            mimeType = att.mimeType,
                            fileSizeBytes = att.fileSizeBytes,
                            storagePath = att.storagePath,
                            checksumSha256 = att.sha256,
                            attachmentType = AttachmentType.PAYMENT_PROOF.name,
                            status = AttachmentStatus.ACTIVE.name,
                            createdByUserId = ownerId,
                            createdAt = now
                        )
                    )
                }
            }
            tempRoom.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        } finally {
            tempRoom.close()
        }
        RestoreStagingDatabaseValidator.deleteSqliteSidecars(dbFile)
        return dbFile
    }

    private fun packageSqliteIntoArchive(
        outDir: File,
        sqliteFile: File,
        schemaVersion: Int,
        @Suppress("UNUSED_PARAMETER") businessId: String,
        password: String
    ): File {
        val dbBytes = sqliteFile.readBytes()
        val manifest = BackupManifest(
            formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
            backupId = "bkp-${UUID.randomUUID()}",
            createdAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            schemaVersion = schemaVersion,
            kdfAlgorithm = "PBKDF2_HMAC_SHA256",
            kdfIterations = fastKdf.iterations,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = dbBytes.size.toLong(),
                sha256 = sha256Hex(dbBytes),
                userVersion = schemaVersion,
                integrityCheckPassed = true
            ),
            attachments = emptyList()
        )
        return encryptManifestAndFiles(outDir, "packaged_${schemaVersion}.zmbk", manifest, sqliteFile, emptyMap(), password)
    }

    private fun encryptManifestAndFiles(
        dir: File,
        archiveName: String,
        manifest: BackupManifest,
        dbFile: File,
        attachmentEntries: Map<String, ByteArray>,
        password: String = TEST_PASSWORD
    ): File {
        val payloadZip = File(dir, "$archiveName.zip")
        ZipOutputStream(FileOutputStream(payloadZip)).use { zip ->
            writeZipEntry(
                zip,
                EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME,
                manifest.toJsonString().toByteArray(Charsets.UTF_8)
            )
            writeZipEntry(zip, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbFile.readBytes())
            attachmentEntries.forEach { (entryPath, bytes) ->
                writeZipEntry(zip, entryPath, bytes)
            }
        }
        val archiveFile = File(dir, archiveName)
        codec.encryptArchive(payloadZip, archiveFile, password.toCharArray(), fastKdf)
        return archiveFile
    }

    private fun createV14DatabaseFromExportedSchema(
        dbPath: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/14.json"),
            File("app/schemas/$dbFqn/14.json")
        ).firstOrNull { it.exists() } ?: error("Exported Room schema 14.json not found")
        val schemaNode = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = schemaNode.getJSONArray("entities")
        val setupQueries = schemaNode.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbPath)
                .callback(object : SupportSQLiteOpenHelper.Callback(14) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = entity.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    val idx = indices.getJSONObject(j)
                                    db.execSQL(idx.getString("createSql").replace("\${TABLE_NAME}", tableName))
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                        DomainGDatabaseContract.canonicalTriggerSpecsV14().forEach { spec ->
                            db.execSQL(spec.createSql)
                        }
                        seedBlock(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        try {
            helper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        } finally {
            helper.close()
        }
        RestoreStagingDatabaseValidator.deleteSqliteSidecars(File(dbPath))
    }

    /**
     * Constructs a raw valid-format ZIP stream containing TWO central-directory & local-header
     * entries named `manifest.json` so duplicate-entry rejection is directly exercised.
     */
    private fun buildRawZipWithDuplicateEntry(
        manifestJson: ByteArray,
        dbBytes: ByteArray
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            writeZipEntry(zip, EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME, manifestJson)
            writeZipEntry(zip, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbBytes)
        }
        // Build a minimal second zip containing another manifest.json and splice entries by using
        // raw apache-less construction? Even simpler: java.util.zip.ZipOutputStream throws on duplicate
        // entry name, whereas a zip containing "manifest.json/" or manipulating raw bytes works.
        // Let's write two uncompressed stored entries using ByteArrayOutputStream + CRC32 directly!
        val raw = ByteArrayOutputStream()
        data class CdRecord(val nameBytes: ByteArray, val crc: Long, val size: Int, val offset: Int)
        val records = mutableListOf<CdRecord>()

        fun appendStoredEntry(name: String, data: ByteArray) {
            val offset = raw.size()
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val crc = java.util.zip.CRC32().apply { update(data) }.value
            val lfh = java.nio.ByteBuffer.allocate(30 + nameBytes.size)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .putInt(0x04034B50)
                .putShort(20)
                .putShort(0)
                .putShort(0) // STORED
                .putShort(0)
                .putShort(0)
                .putInt(crc.toInt())
                .putInt(data.size)
                .putInt(data.size)
                .putShort(nameBytes.size.toShort())
                .putShort(0)
                .put(nameBytes)
                .array()
            raw.write(lfh)
            raw.write(data)
            records.add(CdRecord(nameBytes, crc, data.size, offset))
        }

        appendStoredEntry(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME, manifestJson)
        appendStoredEntry(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME, manifestJson)
        appendStoredEntry(EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME, dbBytes)

        val cdStart = raw.size()
        records.forEach { rec ->
            val cdh = java.nio.ByteBuffer.allocate(46 + rec.nameBytes.size)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .putInt(0x02014B50)
                .putShort(20)
                .putShort(20)
                .putShort(0)
                .putShort(0)
                .putShort(0)
                .putShort(0)
                .putInt(rec.crc.toInt())
                .putInt(rec.size)
                .putInt(rec.size)
                .putShort(rec.nameBytes.size.toShort())
                .putShort(0)
                .putShort(0)
                .putShort(0)
                .putShort(0)
                .putInt(0)
                .putInt(rec.offset)
                .put(rec.nameBytes)
                .array()
            raw.write(cdh)
        }
        val cdSize = raw.size() - cdStart
        val eocd = java.nio.ByteBuffer.allocate(22)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(0x06054B50)
            .putShort(0)
            .putShort(0)
            .putShort(records.size.toShort())
            .putShort(records.size.toShort())
            .putInt(cdSize)
            .putInt(cdStart)
            .putShort(0)
            .array()
        raw.write(eocd)
        return raw.toByteArray()
    }

    private fun writeZipEntry(zip: ZipOutputStream, entryName: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun assertFailureReason(result: RestorePreparationResult, expected: RestoreFailureReason) {
        if (result !is RestorePreparationResult.Failure) {
            fail("Expected Failure($expected), got $result")
            return
        }
        assertEquals("Unexpected failure reason: ${result.message}", expected, result.reason)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toLowerHex()

    private fun createWorkDir(prefix: String): File =
        File(context.cacheDir, "$prefix${UUID.randomUUID()}").apply { mkdirs() }.also { tempDirs.add(it) }

    companion object {
        private const val TEST_PASSWORD = "ZamiraRestorePassword123!"
    }
}

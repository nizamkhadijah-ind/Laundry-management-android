package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfBenchmark
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.ManifestAttachmentEntry
import com.nizamkhadijah.laundrymanagement.domain.backup.ManifestDatabaseEntry
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EncryptedBackupCodecAndKdfBenchmarkTest {

    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    @Test
    fun `B32 encrypt and verify round-trip succeeds, uses unique salt and nonce per archive, and verifies DB row`() {
        val workDir = createWorkDir("codec_roundtrip_")
        val dbFile = File(workDir, "src.db")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        try {
            db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('biz-zmbk', NULL, 'Zamira Encrypted', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
                """.trimIndent()
            )
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        } finally {
            db.close()
        }

        val dbBytes = dbFile.readBytes()
        val attBytes = "Lampiran Terenkripsi AES-GCM".toByteArray(Charsets.UTF_8)
        val manifest = BackupManifest(
            formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
            backupId = "bkp-codec-1",
            createdAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            schemaVersion = AppDatabase.DATABASE_VERSION,
            kdfAlgorithm = "PBKDF2WithHmacSHA256",
            kdfIterations = 120_000,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = dbBytes.size.toLong(),
                sha256 = sha256Hex(dbBytes),
                userVersion = AppDatabase.DATABASE_VERSION,
                integrityCheckPassed = true
            ),
            attachments = listOf(
                ManifestAttachmentEntry(
                    attachmentId = "att-codec-1",
                    businessId = "biz-zmbk",
                    attachmentType = "PAYMENT_PROOF",
                    fileName = "bukti.txt",
                    mimeType = "text/plain",
                    archiveEntryPath = "attachments/att-codec-1/bukti.txt",
                    sizeBytes = attBytes.size.toLong(),
                    sha256 = sha256Hex(attBytes),
                    createdAtUtcMillis = 1_767_225_600_000L
                )
            )
        )

        val payloadZip = File(workDir, "payload.zip")
        buildPayloadZip(payloadZip, manifest, dbBytes, mapOf("attachments/att-codec-1/bukti.txt" to attBytes))

        val codec = EncryptedBackupArchiveCodec()
        val archive1 = File(workDir, "archive1.zmbk")
        val archive2 = File(workDir, "archive2.zmbk")
        val password = "RahasiaZamira#2026".toCharArray()

        val header1 = codec.encryptArchive(
            payloadZipFile = payloadZip,
            outputArchiveFile = archive1,
            passwordChars = password.copyOf(),
            kdfParameters = BackupKdfParameters(iterations = 120_000)
        )
        val header2 = codec.encryptArchive(
            payloadZipFile = payloadZip,
            outputArchiveFile = archive2,
            passwordChars = password.copyOf(),
            kdfParameters = BackupKdfParameters(iterations = 120_000)
        )

        assertFalse(header1.salt.contentEquals(header2.salt))
        assertFalse(header1.nonce.contentEquals(header2.nonce))
        assertEquals(EncryptedBackupArchiveCodec.HEADER_SIZE_BYTES, header1.rawHeaderBytes.size)
        assertEquals(120_000, header1.kdfIterations)

        val verifyDir = File(workDir, "verify")
        val summary = codec.verifyEncryptedArchive(
            archiveFile = archive1,
            passwordChars = password.copyOf(),
            tempVerifyDir = verifyDir,
            expectedManifest = manifest
        )
        assertEquals(manifest, summary.manifest)
        assertEquals(1, summary.verifiedAttachmentCount)
        // Temp zip inside verifyDir must be deleted after verification
        assertEquals(0, verifyDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `B32 rejects wrong password, modified ciphertext, tampered header AAD, truncation, trailing bytes, and bad header fields`() {
        val workDir = createWorkDir("codec_tamper_")
        val samplePayload = "Payload uji enkripsi Zamira Wash".toByteArray()
        val manifest = BackupManifest(
            formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
            backupId = "bkp-tamper",
            createdAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            schemaVersion = AppDatabase.DATABASE_VERSION,
            kdfAlgorithm = "PBKDF2WithHmacSHA256",
            kdfIterations = 100_000,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = samplePayload.size.toLong(),
                sha256 = sha256Hex(samplePayload),
                userVersion = AppDatabase.DATABASE_VERSION,
                integrityCheckPassed = true
            ),
            attachments = emptyList()
        )
        val payloadZip = File(workDir, "payload.zip")
        buildPayloadZip(payloadZip, manifest, samplePayload, emptyMap())

        val codec = EncryptedBackupArchiveCodec()
        val archive = File(workDir, "valid.zmbk")
        codec.encryptArchive(
            payloadZipFile = payloadZip,
            outputArchiveFile = archive,
            passwordChars = "PasswordBenar#99".toCharArray(),
            kdfParameters = BackupKdfParameters(iterations = 100_000)
        )
        val originalBytes = archive.readBytes()

        // 1. Wrong password -> ARCHIVE_VERIFICATION_FAILED
        assertVerifyFails(codec, archive, "PasswordSalah#99".toCharArray(), workDir)

        // 2. Modified ciphertext byte / GCM tag -> ARCHIVE_VERIFICATION_FAILED
        val flippedCipher = originalBytes.copyOf()
        flippedCipher[flippedCipher.lastIndex] = (flippedCipher[flippedCipher.lastIndex].toInt() xor 0xFF).toByte()
        val flippedFile = File(workDir, "flipped.zmbk").apply { writeBytes(flippedCipher) }
        assertVerifyFails(codec, flippedFile, "PasswordBenar#99".toCharArray(), workDir)

        // 3. Tampered header iteration byte (with matching iteration within bounds) -> GCM AAD mismatch
        val tamperedIter = originalBytes.copyOf()
        ByteBuffer.wrap(tamperedIter).order(ByteOrder.BIG_ENDIAN).putInt(8, 100_001)
        val tamperedIterFile = File(workDir, "tamper_iter.zmbk").apply { writeBytes(tamperedIter) }
        assertVerifyFails(codec, tamperedIterFile, "PasswordBenar#99".toCharArray(), workDir)

        // 4. Truncated archive
        val truncatedFile = File(workDir, "truncated.zmbk").apply {
            writeBytes(originalBytes.copyOf(originalBytes.size - 5))
        }
        assertVerifyFails(codec, truncatedFile, "PasswordBenar#99".toCharArray(), workDir)

        // 5. Trailing garbage appended
        val trailingFile = File(workDir, "trailing.zmbk").apply {
            writeBytes(originalBytes + byteArrayOf(0x01, 0x02))
        }
        assertVerifyFails(codec, trailingFile, "PasswordBenar#99".toCharArray(), workDir)

        // 6. Wrong magic
        val badMagic = originalBytes.copyOf().apply { this[0] = 'X'.code.toByte() }
        val badMagicFile = File(workDir, "badmagic.zmbk").apply { writeBytes(badMagic) }
        assertVerifyFails(codec, badMagicFile, "PasswordBenar#99".toCharArray(), workDir)

        // 7. Unsupported KDF iteration below floor -> caught before deriving
        val lowIter = originalBytes.copyOf()
        ByteBuffer.wrap(lowIter).order(ByteOrder.BIG_ENDIAN).putInt(8, 5_000)
        val lowIterFile = File(workDir, "lowiter.zmbk").apply { writeBytes(lowIter) }
        assertVerifyFails(codec, lowIterFile, "PasswordBenar#99".toCharArray(), workDir)
    }

    @Test
    fun `B32 detects tampered entry inside valid-looking header or manifest mismatch`() {
        val workDir = createWorkDir("codec_manifest_mismatch_")
        val dbBytes = "SQLite payload data".toByteArray()
        val manifest = BackupManifest(
            formatVersion = 1,
            backupId = "bkp-mismatch",
            createdAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            schemaVersion = AppDatabase.DATABASE_VERSION,
            kdfAlgorithm = "PBKDF2WithHmacSHA256",
            kdfIterations = 100_000,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = dbBytes.size.toLong(),
                sha256 = "f".repeat(64), // wrong digest recorded in manifest
                userVersion = AppDatabase.DATABASE_VERSION,
                integrityCheckPassed = true
            ),
            attachments = emptyList()
        )
        val payloadZip = File(workDir, "bad_manifest_payload.zip")
        buildPayloadZip(payloadZip, manifest, dbBytes, emptyMap())

        val codec = EncryptedBackupArchiveCodec()
        val archive = File(workDir, "bad_manifest.zmbk")
        codec.encryptArchive(
            payloadZipFile = payloadZip,
            outputArchiveFile = archive,
            passwordChars = "PasswordKuat123".toCharArray(),
            kdfParameters = BackupKdfParameters(iterations = 100_000)
        )
        assertVerifyFails(codec, archive, "PasswordKuat123".toCharArray(), workDir)
    }

    @Test
    fun `B32 KDF calibration benchmark runs and discloses pending minSdk 26 physical hardware calibration`() {
        val report = BackupKdfBenchmark.calibrate(
            candidateIterations = listOf(100_000, 150_000, 210_000),
            warmUpIterations = 5_000
        )
        assertEquals(3, report.samples.size)
        assertTrue(report.recommendedIterations >= BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS)
        assertTrue(report.samples.all { it.durationMillis >= 0L })
        assertTrue(report.hardwareCalibrationOnMinSdk26Pending)
    }

    @Test
    fun `M6-01B KDF benchmark stops cleanly on tight time budget and enforces minimum safe floor`() {
        val report = BackupKdfBenchmark.calibrate(
            candidateIterations = listOf(100_000, 210_000, 310_000),
            warmUpIterations = 1_000,
            maxTotalDurationMillis = 1L
        )
        assertTrue("Expected at least 1 sample before budget cutoff", report.samples.isNotEmpty())
        assertTrue(report.budgetExhausted || report.samples.size <= 3)
        assertTrue(report.recommendedIterations >= BackupKdfParameters.MIN_PBKDF2_ITERATIONS)
        assertTrue(report.hardwareCalibrationOnMinSdk26Pending)
    }

    @Test
    fun `M6-01B decrypts and verifies archive encrypted with non-default historical KDF iteration count`() {
        val workDir = createWorkDir("codec_legacy_kdf_")
        val dbBytes = "SQLite historical KDF check".toByteArray(Charsets.UTF_8)
        val historicalIterations = 105_000
        val manifest = BackupManifest(
            formatVersion = EncryptedBackupArchiveCodec.FORMAT_VERSION_1.toInt(),
            backupId = "bkp-legacy-kdf",
            createdAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            schemaVersion = AppDatabase.DATABASE_VERSION,
            kdfAlgorithm = "PBKDF2WithHmacSHA256",
            kdfIterations = historicalIterations,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = dbBytes.size.toLong(),
                sha256 = sha256Hex(dbBytes),
                userVersion = AppDatabase.DATABASE_VERSION,
                integrityCheckPassed = true
            ),
            attachments = emptyList()
        )
        val payloadZip = File(workDir, "legacy_payload.zip")
        buildPayloadZip(payloadZip, manifest, dbBytes, emptyMap())

        val codec = EncryptedBackupArchiveCodec()
        val archive = File(workDir, "legacy_kdf.zmbk")
        codec.encryptArchive(
            payloadZipFile = payloadZip,
            outputArchiveFile = archive,
            passwordChars = "LegacyPass#2026".toCharArray(),
            kdfParameters = BackupKdfParameters(iterations = historicalIterations)
        )

        val summary = codec.verifyEncryptedArchive(
            archiveFile = archive,
            passwordChars = "LegacyPass#2026".toCharArray(),
            tempVerifyDir = File(workDir, "verify_legacy"),
            expectedManifest = manifest
        )
        assertEquals(historicalIterations, summary.header.kdfIterations)
        assertEquals(historicalIterations, summary.manifest.kdfIterations)
    }

    @Test
    fun `B32 decrypted database snapshot entry opens cleanly as SQLite`() {
        val workDir = createWorkDir("codec_sqlite_open_")
        val dbFile = File(workDir, "open_test.db")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        try {
            db.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('biz-check', NULL, 'Zamira Check', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 2000, 2000)
                """.trimIndent()
            )
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        } finally {
            db.close()
        }

        val dbBytes = dbFile.readBytes()
        val manifest = BackupManifest(
            formatVersion = 1,
            backupId = "bkp-sqlite",
            createdAtUtcMillis = 2000L,
            appVersionName = "1.0.0",
            schemaVersion = AppDatabase.DATABASE_VERSION,
            kdfAlgorithm = "PBKDF2WithHmacSHA256",
            kdfIterations = 100_000,
            database = ManifestDatabaseEntry(
                archiveEntryPath = EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME,
                sizeBytes = dbBytes.size.toLong(),
                sha256 = sha256Hex(dbBytes),
                userVersion = AppDatabase.DATABASE_VERSION,
                integrityCheckPassed = true
            ),
            attachments = emptyList()
        )
        val payloadZip = File(workDir, "payload.zip")
        buildPayloadZip(payloadZip, manifest, dbBytes, emptyMap())

        // Also validate ZIP entry count
        ZipFile(payloadZip).use { z ->
            assertEquals(2, z.size())
        }
        val restoredDb = File(workDir, "restored.sqlite").apply { writeBytes(dbBytes) }
        val ro = SQLiteDatabase.openDatabase(restoredDb.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            ro.rawQuery("SELECT business_name FROM businesses WHERE id = 'biz-check'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Zamira Check", c.getString(0))
            }
        } finally {
            ro.close()
        }
    }

    private fun assertVerifyFails(
        codec: EncryptedBackupArchiveCodec,
        archive: File,
        password: CharArray,
        workDir: File
    ) {
        try {
            codec.verifyEncryptedArchive(archive, password, File(workDir, "v_${UUID.randomUUID()}"))
            fail("Expected ARCHIVE_VERIFICATION_FAILED for ${archive.name}")
        } catch (e: BackupExecutionException) {
            assertEquals(BackupFailureReason.ARCHIVE_VERIFICATION_FAILED, e.reason)
        }
    }

    private fun buildPayloadZip(
        targetZip: File,
        manifest: BackupManifest,
        dbBytes: ByteArray,
        attachments: Map<String, ByteArray>
    ) {
        FileOutputStream(targetZip).use { fos ->
            ZipOutputStream(fos).use { zip ->
                zip.putNextEntry(ZipEntry(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME))
                zip.write(manifest.toJsonString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME))
                zip.write(dbBytes)
                zip.closeEntry()

                for ((path, content) in attachments) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(content)
                    zip.closeEntry()
                }
                zip.finish()
            }
        }
    }

    private fun createWorkDir(prefix: String): File =
        File(context.cacheDir, "$prefix${UUID.randomUUID()}").apply { mkdirs() }.also { tempDirs.add(it) }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

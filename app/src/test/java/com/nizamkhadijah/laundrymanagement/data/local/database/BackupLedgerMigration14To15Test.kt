package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.backup.BackupJobLedgerStore
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class, RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupLedgerMigration14To15Test {

    private lateinit var context: Context
    private val createdDbNames = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        createdDbNames.forEach { deleteDbFiles(it) }
        createdDbNames.clear()
    }

    @Test
    fun `migration v14 to v15 preserves existing data, matches fresh v15 schema, and passes integrity checks`() {
        val migratedName = isolatedDbName("mig_14_15")
        val freshName = isolatedDbName("fresh_15")
        val now = 1_767_225_600_000L

        createV14DatabaseFromExportedSchema(migratedName) { db ->
            db.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('biz-m15', NULL, 'Zamira Laundry', 'Ibu Zamira', '08123456', 'Jl. Mawar', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', $now, $now)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, role, pin_hash, pin_salt,
                    status, created_at, last_login_at, must_change_pin
                ) VALUES ('owner-m15', 'biz-m15', 'Ibu Zamira', '08123456', 'OWNER', 'hash', 'salt', 'ACTIVE', $now, $now, 0)
                """.trimIndent()
            )
        }

        val migratedRoom = Room.databaseBuilder(context, AppDatabase::class.java, migratedName)
            .addMigrations(AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        val freshRoom = Room.databaseBuilder(context, AppDatabase::class.java, freshName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val migDb = migratedRoom.openHelper.writableDatabase
            val freshDb = freshRoom.openHelper.writableDatabase

            assertEquals(AppDatabase.DATABASE_VERSION, migDb.version)
            assertEquals(AppDatabase.DATABASE_VERSION, freshDb.version)

            // Existing data preserved
            migDb.query("SELECT business_name FROM businesses WHERE id = 'biz-m15'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Zamira Laundry", c.getString(0))
            }
            migDb.query("SELECT display_name FROM users WHERE id = 'owner-m15'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Ibu Zamira", c.getString(0))
            }

            // Schema parity for backup_jobs columns, indices, and triggers
            assertEquals(readColumns(freshDb, "backup_jobs"), readColumns(migDb, "backup_jobs"))
            assertEquals(readIndexes(freshDb, "backup_jobs"), readIndexes(migDb, "backup_jobs"))
            assertEquals(readTriggerNames(freshDb, "backup_jobs"), readTriggerNames(migDb, "backup_jobs"))

            // Integrity & foreign keys clean
            migDb.query("PRAGMA foreign_key_check").use { c ->
                assertFalse("foreign_key_check must return zero rows", c.moveToFirst())
            }
            migDb.query("PRAGMA integrity_check").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ok", c.getString(0))
            }
        } finally {
            migratedRoom.close()
            freshRoom.close()
        }
    }

    @Test
    fun `backup_jobs triggers enforce RUNNING-first insert, valid state transitions, no-delete, and FK integrity`() {
        val dbName = isolatedDbName("triggers_v15")
        val now = 1_767_225_600_000L
        val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val db = room.openHelper.writableDatabase
            seedBusinessAndOwner(db, "biz-t15", "owner-t15", now)

            // Direct INSERT of COMPLETED must fail
            assertSqlFails("direct COMPLETED insert") {
                db.execSQL(
                    """
                    INSERT INTO backup_jobs (
                        id, business_id, created_by_user_id, backup_type, backup_scope, status,
                        started_at_utc, finished_at_utc, schema_version, attachment_count,
                        archive_size_bytes, saf_verification_status, error_summary, created_at
                    ) VALUES (
                        'bad-1', 'biz-t15', 'owner-t15', 'MANUAL', 'FULL', 'COMPLETED',
                        $now, $now, 15, 0, 1024, 'VERIFIED_RE_READ', NULL, $now
                    )
                    """.trimIndent()
                )
            }

            // FK violation must fail
            assertSqlFails("missing business FK") {
                db.execSQL(
                    """
                    INSERT INTO backup_jobs (
                        id, business_id, created_by_user_id, backup_type, backup_scope, status,
                        started_at_utc, finished_at_utc, schema_version, attachment_count,
                        archive_size_bytes, saf_verification_status, error_summary, created_at
                    ) VALUES (
                        'bad-fk', 'biz-missing', NULL, 'MANUAL', 'FULL', 'RUNNING',
                        $now, NULL, 15, 0, 0, NULL, NULL, $now
                    )
                    """.trimIndent()
                )
            }

            // Valid RUNNING insert
            db.execSQL(
                """
                INSERT INTO backup_jobs (
                    id, business_id, created_by_user_id, backup_type, backup_scope, status,
                    started_at_utc, finished_at_utc, schema_version, attachment_count,
                    archive_size_bytes, saf_verification_status, error_summary, created_at
                ) VALUES (
                    'job-ok', 'biz-t15', 'owner-t15', 'MANUAL', 'FULL', 'RUNNING',
                    $now, NULL, 15, 0, 0, NULL, NULL, $now
                )
                """.trimIndent()
            )

            // COMPLETED with zero archive size must fail
            assertSqlFails("COMPLETED zero archive size") {
                db.execSQL(
                    """
                    UPDATE backup_jobs
                    SET status = 'COMPLETED', finished_at_utc = ${now + 10}, archive_size_bytes = 0, saf_verification_status = 'VERIFIED_RE_READ'
                    WHERE id = 'job-ok'
                    """.trimIndent()
                )
            }

            // COMPLETED with invalid saf_verification_status must fail
            assertSqlFails("COMPLETED invalid saf status") {
                db.execSQL(
                    """
                    UPDATE backup_jobs
                    SET status = 'COMPLETED', finished_at_utc = ${now + 10}, archive_size_bytes = 512, saf_verification_status = 'BOGUS'
                    WHERE id = 'job-ok'
                    """.trimIndent()
                )
            }

            // Valid RUNNING -> COMPLETED
            db.execSQL(
                """
                UPDATE backup_jobs
                SET status = 'COMPLETED', finished_at_utc = ${now + 10}, archive_size_bytes = 512, saf_verification_status = 'VERIFIED_RE_READ'
                WHERE id = 'job-ok'
                """.trimIndent()
            )

            // Terminal COMPLETED -> RUNNING or FAILED must fail
            assertSqlFails("COMPLETED -> RUNNING") {
                db.execSQL("UPDATE backup_jobs SET status = 'RUNNING', finished_at_utc = NULL WHERE id = 'job-ok'")
            }
            assertSqlFails("COMPLETED -> FAILED") {
                db.execSQL("UPDATE backup_jobs SET status = 'FAILED', error_summary = 'oops' WHERE id = 'job-ok'")
            }

            // DELETE must fail
            assertSqlFails("DELETE backup_jobs") {
                db.execSQL("DELETE FROM backup_jobs WHERE id = 'job-ok'")
            }

            // Valid RUNNING -> FAILED, then FAILED -> COMPLETED must fail
            db.execSQL(
                """
                INSERT INTO backup_jobs (
                    id, business_id, created_by_user_id, backup_type, backup_scope, status,
                    started_at_utc, finished_at_utc, schema_version, attachment_count,
                    archive_size_bytes, saf_verification_status, error_summary, created_at
                ) VALUES (
                    'job-fail', 'biz-t15', 'owner-t15', 'MANUAL', 'FULL', 'RUNNING',
                    ${now + 20}, NULL, 15, 0, 0, NULL, NULL, ${now + 20}
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                UPDATE backup_jobs
                SET status = 'FAILED', finished_at_utc = ${now + 30}, error_summary = 'Export gagal'
                WHERE id = 'job-fail'
                """.trimIndent()
            )
            assertSqlFails("FAILED -> COMPLETED") {
                db.execSQL(
                    """
                    UPDATE backup_jobs
                    SET status = 'COMPLETED', finished_at_utc = ${now + 40}, archive_size_bytes = 512, saf_verification_status = 'VERIFIED_RE_READ'
                    WHERE id = 'job-fail'
                    """.trimIndent()
                )
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `migration v14 to v15 rolls back atomically when midMigrationHook throws`() {
        val dbName = isolatedDbName("rollback_14_15")
        createV14DatabaseFromExportedSchema(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(14) {
                    override fun onCreate(db: SupportSQLiteDatabase) {}
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        try {
            val db = helper.writableDatabase
            assertEquals(14, db.version)
            try {
                AppDatabase.migrate14To15(db) {
                    throw IllegalStateException("Injected v14->v15 failure")
                }
                fail("Expected injected IllegalStateException")
            } catch (_: IllegalStateException) {
                // Expected rollback
            }
            assertEquals(14, db.version)
            db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'backup_jobs'").use { c ->
                assertFalse("backup_jobs table must not exist after atomic rollback", c.moveToFirst())
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun `BackupJobLedgerStore Flow emits Room updates and re-subscribes cleanly after maintenance`() =
        runBlocking {
            withTimeout(15_000L) {
                val dbName = isolatedDbName("ledger_flow_v15")
                val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                    .addCallback(AppDatabase.constraintCallback)
                    .allowMainThreadQueries()
                    .build()
                try {
                    val coord = DatabaseOperationCoordinator(isMainThread = { false })
                    val ledger = BackupJobLedgerStore(
                        database = room,
                        databaseOperationCoordinator = coord
                    )
                    val now = 1_767_225_600_000L
                    seedBusinessAndOwner(room.openHelper.writableDatabase, "biz-f15", "owner-f15", now)

                    val seenStatuses = mutableListOf<BackupJobStatus?>()
                    val firstEmission = CompletableDeferred<Unit>()
                    val collector = launch(Dispatchers.IO) {
                        ledger.lastJobRecord.collect { record ->
                            seenStatuses.add(record?.status)
                            if (!firstEmission.isCompleted) firstEmission.complete(Unit)
                        }
                    }

                    firstEmission.await()
                    assertNull(ledger.lastJobRecord.first())

                    ledger.markRunning(
                        jobId = "job-flow-1",
                        businessId = "biz-f15",
                        initiatedByUserId = "owner-f15",
                        startedAtUtcMillis = now
                    )

                    val maintenanceEntered = CompletableDeferred<Unit>()
                    val releaseMaintenance = CompletableDeferred<Unit>()
                    val maintJob = async(Dispatchers.IO) {
                        coord.withMaintenanceWithAccess {
                            maintenanceEntered.complete(Unit)
                            releaseMaintenance.await()
                        }
                    }
                    maintenanceEntered.await()
                    releaseMaintenance.complete(Unit)
                    maintJob.await()

                    val completed = ledger.markCompleted(
                        jobId = "job-flow-1",
                        finishedAtUtcMillis = now + 1000L,
                        attachmentCount = 2,
                        archiveSizeBytes = 4096L,
                        safVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ
                    )
                    assertEquals(BackupJobStatus.COMPLETED, completed.status)

                    val after = withTimeout(5_000L) {
                        ledger.lastJobRecord.first { it?.status == BackupJobStatus.COMPLETED }
                    }
                    assertNotNull(after)
                    assertEquals(SafVerificationStatus.VERIFIED_RE_READ, after?.safVerificationStatus)
                    assertEquals(now + 1000L, ledger.lastCompletedAtUtcMillis.first())

                    collector.cancel()
                } finally {
                    room.close()
                }
            }
        }

    private fun seedBusinessAndOwner(db: SupportSQLiteDatabase, businessId: String, ownerId: String, now: Long) {
        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES ('$businessId', NULL, 'Zamira Test', 'Owner', '081234', 'Jl. Test', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', $now, $now)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, role, pin_hash, pin_salt,
                status, created_at, last_login_at, must_change_pin
            ) VALUES ('$ownerId', '$businessId', 'Owner', '081234', 'OWNER', 'h', 's', 'ACTIVE', $now, $now, 0)
            """.trimIndent()
        )
    }

    private fun assertSqlFails(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected SQLite failure for: $label")
        } catch (_: SQLiteConstraintException) {
            // Expected
        } catch (_: SQLiteException) {
            // Expected (RAISE(ABORT) surfaces as SQLiteConstraintException or SQLiteException)
        }
    }

    private fun createV14DatabaseFromExportedSchema(
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit = {}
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
                .name(dbName)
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
            helper.writableDatabase
        } finally {
            helper.close()
        }
    }

    private fun readColumns(db: SupportSQLiteDatabase, table: String): List<String> {
        val result = mutableListOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                result.add("${c.getString(1)}|${c.getString(2)}|${c.getInt(3)}|${c.getString(4)}|${c.getInt(5)}")
            }
        }
        return result
    }

    private fun readIndexes(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table' AND name NOT LIKE 'sqlite_autoindex%'").use { c ->
            while (c.moveToNext()) {
                result.add(c.getString(0))
            }
        }
        return result
    }

    private fun readTriggerNames(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'trigger' AND tbl_name = '$table'").use { c ->
            while (c.moveToNext()) {
                result.add(c.getString(0))
            }
        }
        return result
    }

    private fun isolatedDbName(prefix: String): String =
        "${prefix}_${UUID.randomUUID()}.db".also { createdDbNames.add(it) }

    private fun deleteDbFiles(dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File("${dbFile.absolutePath}-journal").delete()
    }
}

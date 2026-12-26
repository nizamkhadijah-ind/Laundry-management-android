package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.model.DefaultMessageTemplates
import com.nizamkhadijah.laundrymanagement.domain.model.DefaultReminderRules
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M603Migration15To16Test {

    private lateinit var context: Context
    private val createdDbNames = mutableListOf<String>()
    private val g7ToG13Tables = listOf(
        "reminder_rules",
        "reminder_instances",
        "reminder_delivery_attempts",
        "notifications",
        "notification_delivery_logs",
        "message_templates",
        "communication_logs"
    )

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
    fun `migration v15 to v16 preserves data, seeds defaults, matches fresh v16 schema, and passes integrity checks`() {
        val migratedName = isolatedDbName("mig_15_16")
        val freshName = isolatedDbName("fresh_16")
        val now = 1_767_225_600_000L

        assertTrue(AppDatabase.DATABASE_VERSION >= 16)

        createV15DatabaseFromExportedSchema(migratedName) { db ->
            db.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('biz-m16', NULL, 'Zamira V15', 'Ibu Zamira', '081234567890', 'Jl. Kenanga', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', $now, $now)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, role, pin_hash, pin_salt,
                    status, created_at, last_login_at, must_change_pin
                ) VALUES ('owner-m16', 'biz-m16', 'Ibu Zamira', '081234567890', 'OWNER', 'hash', 'salt', 'ACTIVE', $now, $now, 0)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO customers (
                    id, business_id, customer_number, name, normalized_name, phone, normalized_phone,
                    address, notes, status, credit_limit_amount, created_at, updated_at
                ) VALUES ('cust-m16', 'biz-m16', 'CUST-0001', 'Budi Santoso', 'budi santoso', '081200001111', '6281200001111', 'Jl. Melati', NULL, 'ACTIVE', 0, $now, $now)
                """.trimIndent()
            )
        }

        val migratedRoom = Room.databaseBuilder(context, AppDatabase::class.java, migratedName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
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

            // Verify version
            assertEquals(AppDatabase.DATABASE_VERSION, migDb.version)
            assertEquals(AppDatabase.DATABASE_VERSION, freshDb.version)

            // Historical data preserved
            migDb.query("SELECT business_name FROM businesses WHERE id = 'biz-m16'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Zamira V15", c.getString(0))
            }
            migDb.query("SELECT name FROM customers WHERE id = 'cust-m16'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Budi Santoso", c.getString(0))
            }

            // Default G7 rules and G12 templates seeded for existing business
            migDb.query("SELECT COUNT(*) FROM reminder_rules WHERE business_id = 'biz-m16'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(DefaultReminderRules.specs.size, c.getInt(0))
            }
            migDb.query("SELECT COUNT(*) FROM message_templates WHERE business_id = 'biz-m16'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(DefaultMessageTemplates.specs.size, c.getInt(0))
            }

            // Schema parity across all G7-G13 tables (columns, indexes, triggers)
            for (table in g7ToG13Tables) {
                assertEquals("Columns mismatch for $table", readColumns(freshDb, table), readColumns(migDb, table))
                assertEquals("Indexes mismatch for $table", readIndexes(freshDb, table), readIndexes(migDb, table))
                assertEquals("Triggers mismatch for $table", readTriggerNames(freshDb, table), readTriggerNames(migDb, table))
            }

            // SQLite integrity & FK check
            migDb.query("PRAGMA integrity_check").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ok", c.getString(0))
            }
            migDb.query("PRAGMA foreign_key_check").use { c ->
                assertEquals("Expected zero FK violations after migration", 0, c.count)
            }
        } finally {
            migratedRoom.close()
            freshRoom.close()
        }
    }

    @Test
    fun `exported schema 16 json includes all G7 to G13 tables`() {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/16.json"),
            File("app/schemas/$dbFqn/16.json")
        ).firstOrNull { it.exists() } ?: error("Exported Room schema 16.json not found")

        val json = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        assertEquals(16, json.getInt("version"))
        val entities = json.getJSONArray("entities")
        val tableNames = (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }.toSet()
        g7ToG13Tables.forEach { table ->
            assertTrue("Missing table $table in 16.json", table in tableNames)
        }
    }

    @Test
    fun `G7 to G13 triggers, unique partial indexes, and tenant isolation FKs fail closed`() {
        val dbName = isolatedDbName("m603_constraints")
        val now = 1_767_225_600_000L
        val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()

        try {
            val db = room.openHelper.writableDatabase
            seedTwoBusinesses(db, now)

            // Cross-tenant FK rejection on reminder_instances (biz-a rule referencing biz-b customer order)
            assertSqlFails("cross-tenant reminder_instances order FK") {
                db.execSQL(
                    """
                    INSERT INTO reminder_instances (
                        id, business_id, reminder_rule_id, target_order_id, target_payment_id,
                        target_entity_type, target_entity_id, scheduled_at, status,
                        repeat_number, created_at
                    ) VALUES ('ri-xt', 'biz-a', 'rule-a', 'ord-b', NULL, NULL, NULL, $now, 'PENDING', 0, $now)
                    """.trimIndent()
                )
            }

            // Target shape enforcement: ORDER requires target_order_id
            assertSqlFails("ORDER rule without target_order_id") {
                db.execSQL(
                    """
                    INSERT INTO reminder_instances (
                        id, business_id, reminder_rule_id, target_order_id, target_payment_id,
                        target_entity_type, target_entity_id, scheduled_at, status,
                        repeat_number, created_at
                    ) VALUES ('ri-bad-shape', 'biz-a', 'rule-a', NULL, NULL, 'ORDER', 'ord-a', $now, 'PENDING', 0, $now)
                    """.trimIndent()
                )
            }

            // Valid ORDER reminder + duplicate repeat_number rejected by partial unique index
            db.execSQL(
                """
                INSERT INTO reminder_instances (
                    id, business_id, reminder_rule_id, target_order_id, target_payment_id,
                    target_entity_type, target_entity_id, scheduled_at, status,
                    repeat_number, created_at
                ) VALUES ('ri-ok-1', 'biz-a', 'rule-a', 'ord-a', NULL, NULL, NULL, $now, 'PENDING', 0, $now)
                """.trimIndent()
            )
            assertSqlFails("duplicate ORDER repeat_number") {
                db.execSQL(
                    """
                    INSERT INTO reminder_instances (
                        id, business_id, reminder_rule_id, target_order_id, target_payment_id,
                        target_entity_type, target_entity_id, scheduled_at, status,
                        repeat_number, created_at
                    ) VALUES ('ri-ok-dup', 'biz-a', 'rule-a', 'ord-a', NULL, NULL, NULL, $now, 'PENDING', 0, $now)
                    """.trimIndent()
                )
            }

            // Terminal status lock: COMPLETED cannot revert to PENDING
            db.execSQL("UPDATE reminder_instances SET status = 'COMPLETED' WHERE id = 'ri-ok-1'")
            assertSqlFails("transition out of terminal COMPLETED status") {
                db.execSQL("UPDATE reminder_instances SET status = 'PENDING' WHERE id = 'ri-ok-1'")
            }

            // G10: is_read = 1 requires read_at
            assertSqlFails("G10 is_read=1 without read_at") {
                db.execSQL(
                    """
                    INSERT INTO notifications (
                        id, business_id, user_id, notification_type, title, message,
                        priority, is_read, read_at, created_at
                    ) VALUES ('n-bad', 'biz-a', 'owner-a', 'ORDER', 'Judul', 'Pesan', 'NORMAL', 1, NULL, $now)
                    """.trimIndent()
                )
            }
            db.execSQL(
                """
                INSERT INTO notifications (
                    id, business_id, user_id, notification_type, title, message,
                    priority, is_read, read_at, created_at
                ) VALUES ('n-ok', 'biz-a', 'owner-a', 'ORDER', 'Judul', 'Pesan', 'NORMAL', 0, NULL, $now)
                """.trimIndent()
            )

            // G11: DELIVERED requires delivered_at
            assertSqlFails("G11 DELIVERED without delivered_at") {
                db.execSQL(
                    """
                    INSERT INTO notification_delivery_logs (
                        id, business_id, notification_id, channel, status, attempted_at, delivered_at, error_code
                    ) VALUES ('ndl-bad', 'biz-a', 'n-ok', 'ANDROID_LOCAL', 'DELIVERED', $now, NULL, NULL)
                    """.trimIndent()
                )
            }

            // G13: PROMOTIONAL fails closed until B5 customer_consents exists
            assertSqlFails("G13 PROMOTIONAL insert rejected while B5 deferred") {
                db.execSQL(
                    """
                    INSERT INTO communication_logs (
                        id, business_id, customer_id, channel, message_category,
                        message_snapshot, status, prepared_by_user_id, prepared_at
                    ) VALUES ('cl-promo', 'biz-a', 'cust-a', 'WHATSAPP', 'PROMOTIONAL', 'Diskon!', 'PREPARED', 'owner-a', $now)
                    """.trimIndent()
                )
            }

            // G13: direct CONFIRMED_SENT insert rejected
            assertSqlFails("G13 direct CONFIRMED_SENT insert rejected") {
                db.execSQL(
                    """
                    INSERT INTO communication_logs (
                        id, business_id, customer_id, channel, message_category,
                        message_snapshot, status, prepared_by_user_id, prepared_at, confirmed_sent_at
                    ) VALUES ('cl-direct', 'biz-a', 'cust-a', 'WHATSAPP', 'OPERATIONAL', 'Halo', 'CONFIRMED_SENT', 'owner-a', $now, $now)
                    """.trimIndent()
                )
            }

            // G13: message_snapshot immutability
            db.execSQL(
                """
                INSERT INTO communication_logs (
                    id, business_id, customer_id, channel, message_category,
                    message_snapshot, status, prepared_by_user_id, prepared_at
                ) VALUES ('cl-ok', 'biz-a', 'cust-a', 'WHATSAPP', 'OPERATIONAL', 'Snapshot Asli', 'PREPARED', 'owner-a', $now)
                """.trimIndent()
            )
            assertSqlFails("G13 message_snapshot cannot be mutated") {
                db.execSQL("UPDATE communication_logs SET message_snapshot = 'Snapshot Diubah' WHERE id = 'cl-ok'")
            }

            // G13: promotion_communication_id must stay NULL until E26 exists
            assertSqlFails("G13 non-null promotion_communication_id rejected") {
                db.execSQL(
                    """
                    INSERT INTO communication_logs (
                        id, business_id, customer_id, promotion_communication_id, channel, message_category,
                        message_snapshot, status, prepared_by_user_id, prepared_at
                    ) VALUES ('cl-e26', 'biz-a', 'cust-a', 'promo-comm-1', 'WHATSAPP', 'OPERATIONAL', 'Halo', 'PREPARED', 'owner-a', $now)
                    """.trimIndent()
                )
            }
        } finally {
            room.close()
        }
    }

    private fun seedTwoBusinesses(db: SupportSQLiteDatabase, now: Long) {
        listOf("a" to "Bisnis A", "b" to "Bisnis B").forEach { (suffix, name) ->
            val biz = "biz-$suffix"
            val owner = "owner-$suffix"
            val cust = "cust-$suffix"
            val ord = "ord-$suffix"
            val rule = "rule-$suffix"
            db.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('$biz', NULL, '$name', 'Owner $suffix', '0812345', 'Jl. $suffix', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', $now, $now)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, role, pin_hash, pin_salt,
                    status, created_at, last_login_at, must_change_pin
                ) VALUES ('$owner', '$biz', 'Owner $suffix', '0812345', 'OWNER', 'h', 's', 'ACTIVE', $now, $now, 0)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO customers (
                    id, business_id, customer_number, name, normalized_name, phone, normalized_phone,
                    address, notes, status, credit_limit_amount, created_at, updated_at
                ) VALUES ('$cust', '$biz', 'CUST-$suffix', 'Cust $suffix', 'cust $suffix', '08123456789', '628123456789', 'Jl', NULL, 'ACTIVE', 0, $now, $now)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO orders (
                    id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                    order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                    estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at
                ) VALUES ('$ord', '$biz', '$cust', 'ORD-$suffix', 'idk-$suffix', '${"a".repeat(64)}', 'IN_PROGRESS', 'UNPAID', 20000, 0, 0, 20000, ${now - 60_000}, NULL, NULL, NULL, '$owner', $now, $now)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO reminder_rules (
                    id, business_id, rule_code, rule_name, target_type, trigger_type,
                    delay_minutes, repeat_interval_minutes, maximum_repeats, is_enabled, created_at, updated_at
                ) VALUES ('$rule', '$biz', 'TEST_ORD_$suffix', 'Test Order $suffix', 'ORDER', 'AFTER_DUE', 0, 60, 2, 1, $now, $now)
                """.trimIndent()
            )
        }
    }

    private fun createV15DatabaseFromExportedSchema(
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit = {}
    ) {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/15.json"),
            File("app/schemas/$dbFqn/15.json")
        ).firstOrNull { it.exists() } ?: error("Exported Room schema 15.json not found")
        val schemaNode = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = schemaNode.getJSONArray("entities")
        val setupQueries = schemaNode.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(15) {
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
                        DomainGDatabaseContract.canonicalTriggerSpecsV15().forEach { spec ->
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

    private fun assertSqlFails(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected SQLite failure for: $label")
        } catch (_: SQLiteConstraintException) {
            // Expected
        } catch (_: SQLiteException) {
            // Expected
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

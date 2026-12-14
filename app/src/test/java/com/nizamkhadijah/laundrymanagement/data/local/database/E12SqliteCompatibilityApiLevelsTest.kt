package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.os.Build
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerProgramRuleDao
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.UntrustedPartnerProgramRuleDraft
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.lang.reflect.Modifier
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 30, 33])
class E12SqliteCompatibilityApiLevelsTest {

    private fun isolatedDbName(prefix: String): String =
        "${prefix}_api${Build.VERSION.SDK_INT}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun readExportedSchemaJson(version: Int): JSONObject {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        ).firstOrNull { it.exists() }
            ?: error("Exported Room schema $version.json not found")
        return JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
    }

    private fun createV8DatabaseFromSchema(
        context: Context,
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val v8Node = readExportedSchemaJson(8)
        val entities = v8Node.getJSONArray("entities")
        val setupQueries = v8Node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entityObj = entities.getJSONObject(i)
                            val tableName = entityObj.getString("tableName")
                            db.execSQL(
                                entityObj.getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                            )
                            val indices = entityObj.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    db.execSQL(
                                        indices.getJSONObject(j)
                                            .getString("createSql")
                                            .replace("\${TABLE_NAME}", tableName)
                                    )
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                        AppDatabase.installCanonicalPartialIndexes(db)
                        AppDatabase.installConstraintTriggers(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            helper.writableDatabase.use { db ->
                db.setForeignKeyConstraintsEnabled(true)
                assertEquals(8, db.version)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun seedTwoBusinesses(db: SupportSQLiteDatabase): Pair<String, String> {
        val bizA = "biz-a-${UUID.randomUUID()}"
        val bizB = "biz-b-${UUID.randomUUID()}"
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")

        listOf(bizA to "Tenant A", bizB to "Tenant B").forEachIndexed { idx, (bizId, name) ->
            db.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES (?, NULL, ?, 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
                """.trimIndent(),
                arrayOf<Any>(bizId, name)
            )
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (?, ?, 'Owner', NULL, ?, ?, 'OWNER', 'ACTIVE', 1000, NULL, 0)
                """.trimIndent(),
                arrayOf<Any>("owner-$idx-${UUID.randomUUID()}", bizId, hash.pinHash, hash.pinSalt)
            )
        }
        return bizA to bizB
    }

    private fun readTriggers(db: SupportSQLiteDatabase): Map<String, String> {
        val out = linkedMapOf<String, String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name ASC").use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = AppDatabase.normalizeTriggerSql(c.getString(1) ?: "")
            }
        }
        return out
    }

    @Test
    fun `E12 triggers operate without SQLite JSON1 and match fresh and migrated v9 across API 26, 28, 30, and 33`() = runBlocking {
        assertTrue(Build.VERSION.SDK_INT in setOf(26, 28, 30, 33))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val freshDbName = isolatedDbName("e12_compat_fresh")
        val migratedDbName = isolatedDbName("e12_compat_mig")

        try {
            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            val freshSqlite = freshDb.openHelper.writableDatabase
            freshSqlite.setForeignKeyConstraintsEnabled(true)
            val (freshBizA, _) = seedTwoBusinesses(freshSqlite)

            lateinit var migratedBizA: String
            createV8DatabaseFromSchema(context, migratedDbName) { db8 ->
                migratedBizA = seedTwoBusinesses(db8).first
            }
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_8_9)
                .allowMainThreadQueries()
                .build()
            val migratedSqlite = migratedDb.openHelper.writableDatabase
            migratedSqlite.setForeignKeyConstraintsEnabled(true)

            try {
                // Verify all 15 Domain H/E triggers (69 total) exist and Fresh == Migrated
                assertEquals(15, DomainHAndEM3DatabaseContract.canonicalTriggerSpecs.size)
                assertEquals(69, HistoricalV9AppDatabase.canonicalTriggerSpecsV9().size)
                AppDatabase.verifyManagedTriggersStrict(freshSqlite)
                AppDatabase.verifyManagedTriggersStrict(migratedSqlite)

                val freshTriggers = readTriggers(freshSqlite)
                val migratedTriggers = readTriggers(migratedSqlite)
                assertEquals(69, freshTriggers.size)
                assertEquals(freshTriggers, migratedTriggers)

                // Verify E12 triggers contain zero SQLite JSON1 calls
                listOf(
                    "trg_e12_program_rules_validate_insert",
                    "trg_e12_program_rules_validate_update"
                ).forEach { triggerName ->
                    val sql = freshTriggers.getValue(triggerName).lowercase()
                    assertFalse("$triggerName must not call json_valid", sql.contains("json_valid"))
                    assertFalse("$triggerName must not call json_type", sql.contains("json_type"))
                    assertFalse("$triggerName must not call any json_* function", sql.contains("json_"))
                }

                // Diagnostic check of Robolectric SQLite version & JSON1 availability on this API level
                val sqliteVersion = freshSqlite.query("SELECT sqlite_version()").use { c ->
                    assertTrue(c.moveToFirst()); c.getString(0)
                }
                val hasJson1 = runCatching {
                    freshSqlite.query("SELECT json_valid('{}')").use { c -> c.moveToFirst() }
                }.getOrDefault(false)
                println("E12CompatCheck API=${Build.VERSION.SDK_INT} sqlite_version=$sqliteVersion has_json1=$hasJson1")

                // Verify PartnerProgramRuleDao has no raw insert/update compatibility bridges and raw primitives stay protected
                val daoMethods = PartnerProgramRuleDao::class.java.declaredMethods
                val insertRawMethod = daoMethods.first { it.name == "insertRawSync" }
                val updateRawMethod = daoMethods.first { it.name == "updateEffectiveUntilAndSyncedAtRawSync" }
                assertTrue(
                    "insertRawSync must remain protected so no caller bypasses validator",
                    Modifier.isProtected(insertRawMethod.modifiers)
                )
                assertTrue(
                    "updateEffectiveUntilAndSyncedAtRawSync must remain protected",
                    Modifier.isProtected(updateRawMethod.modifiers)
                )
                assertTrue(
                    "Compatibility bridges insertSync/updateEffectiveUntilSync must not exist on PartnerProgramRuleDao",
                    daoMethods.none {
                        val base = it.name.substringBefore('$')
                        base == "insertSync" || base == "updateEffectiveUntilSync" || base == "updateSync"
                    }
                )

                val unopenDbName = isolatedDbName("e12_unopened_guard")
                val unopenDb = Room.databaseBuilder(context, AppDatabase::class.java, unopenDbName)
                    .addCallback(AppDatabase.constraintCallback)
                    .allowMainThreadQueries()
                    .build()
                try {
                    assertFalse(unopenDb.isOpen)
                    val unopenedRepo = RoomPartnerProgramRuleRepository(unopenDb, Rfc8785JcsCanonicalizer())
                    val preTxResult = unopenedRepo.stageUnverifiedRule(
                        UntrustedPartnerProgramRuleDraft(
                            businessId = freshBizA,
                            centralRuleId = "pre-tx-bad",
                            ruleVersion = 1L,
                            ruleType = "CREDIT",
                            ruleConfig = "{bad:json}",
                            effectiveFrom = 1_000L,
                            effectiveUntil = null
                        )
                    )
                    assertTrue(
                        "Invalid JSON must be rejected before starting DB transaction",
                        preTxResult is PartnerRuleResult.Rejected && preTxResult.failure is PartnerRuleFailure.InvalidRuleConfigJson
                    )
                    assertFalse("Database must not even be opened when validator rejects invalid JSON", unopenDb.isOpen)
                } finally {
                    unopenDb.close()
                    deleteDbFiles(context, unopenDbName)
                }

                listOf(
                    Triple(freshDb, freshSqlite, freshBizA),
                    Triple(migratedDb, migratedSqlite, migratedBizA)
                ).forEach { (roomDb, db, bizA) ->
                    val dao = roomDb.partnerProgramRuleDao()
                    val repo = RoomPartnerProgramRuleRepository(roomDb, Rfc8785JcsCanonicalizer())

                    // Valid insert succeeds without JSON1
                    val v1 = PartnerProgramRuleEntity(
                        id = UUID.randomUUID().toString(),
                        businessId = bizA,
                        centralRuleId = "central-api-compat-a",
                        ruleVersion = 1L,
                        ruleType = "CREDIT",
                        ruleConfig = """{"schema_version":1,"nested":{"ok":true},"items":[1,2]}""",
                        effectiveFrom = 1_000L,
                        effectiveUntil = 2_000L,
                        syncedAt = 1_000L,
                        createdAt = 1_000L
                    )
                    E11E12TestSqlFixture.insertRuleSql(db, v1)

                    // Adjacent interval [2000, 3000) succeeds
                    val v2 = v1.copy(
                        id = UUID.randomUUID().toString(),
                        ruleVersion = 2L,
                        effectiveFrom = 2_000L,
                        effectiveUntil = 3_000L
                    )
                    E11E12TestSqlFixture.insertRuleSql(db, v2)

                    // Overlap on different central_rule_id allowed and preserves ambiguity
                    val otherCentral = v1.copy(
                        id = UUID.randomUUID().toString(),
                        centralRuleId = "central-api-compat-b",
                        ruleVersion = 1L,
                        effectiveFrom = 2_100L,
                        effectiveUntil = 2_600L
                    )
                    E11E12TestSqlFixture.insertRuleSql(db, otherCentral)
                    assertEquals(2, dao.listEffectiveRulesAtSync(bizA, "CREDIT", 2_200L).size)

                    // Overlap on same central_rule_id rejected by trigger
                    assertConstraintRejected("same central_rule_id overlap") {
                        E11E12TestSqlFixture.insertRuleSql(
                            db,
                            v1.copy(
                                id = UUID.randomUUID().toString(),
                                ruleVersion = 3L,
                                effectiveFrom = 2_500L,
                                effectiveUntil = 4_000L
                            )
                        )
                    }

                    // Monotonic version rollback rejected by trigger
                    assertConstraintRejected("version rollback") {
                        E11E12TestSqlFixture.insertRuleSql(
                            db,
                            v1.copy(
                                id = UUID.randomUUID().toString(),
                                ruleVersion = 2L,
                                effectiveFrom = 3_000L,
                                effectiveUntil = 4_000L
                            )
                        )
                    }

                    // Application/repository validation rejects malformed JSON before DB write
                    val countBefore = dao.countByBusinessSync(bizA)
                    listOf(
                        "",
                        "   ",
                        "{bad:json}",
                        "{not_json}",
                        """{"a":1,}""",
                        "{'a':1}",
                        """{"a":1} trailing""",
                        "[]",
                        "[1,2]",
                        "\"hello\"",
                        "123",
                        "true",
                        "false",
                        "null"
                    ).forEach { badJson ->
                        val res = repo.stageUnverifiedRule(
                            UntrustedPartnerProgramRuleDraft(
                                businessId = bizA,
                                centralRuleId = "central-bad-${UUID.randomUUID()}",
                                ruleVersion = 1L,
                                ruleType = "CREDIT",
                                ruleConfig = badJson,
                                effectiveFrom = 5_000L,
                                effectiveUntil = null
                            )
                        )
                        assertTrue(
                            "Repository must reject invalid JSON '$badJson' before DB insert",
                            res is PartnerRuleResult.Rejected && res.failure is PartnerRuleFailure.InvalidRuleConfigJson
                        )
                    }
                    assertEquals(countBefore, dao.countByBusinessSync(bizA))

                    // Trigger structural check rejects blank & non-object shapes on raw SQL
                    listOf("", "   ", "\t\n ", "{", "{bad", "[]", "plain", "123", "true", "null").forEach { badShape ->
                        assertConstraintRejected("raw SQL non-object shape '$badShape'") {
                            db.execSQL(
                                """
                                INSERT INTO partner_program_rules (
                                    id, business_id, central_rule_id, rule_version, rule_type,
                                    rule_config, effective_from, effective_until, synced_at, created_at
                                ) VALUES (?, ?, ?, 1, 'CREDIT', ?, 5000, NULL, NULL, 1000)
                                """.trimIndent(),
                                arrayOf<Any>(UUID.randomUUID().toString(), bizA, "sql-bad-${UUID.randomUUID()}", badShape)
                            )
                        }
                    }
                }
            } finally {
                freshDb.close()
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, freshDbName)
            deleteDbFiles(context, migratedDbName)
        }
    }

    private inline fun assertConstraintRejected(label: String, block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue("Expected SQLiteConstraintException for [$label]", rejected)
    }
}

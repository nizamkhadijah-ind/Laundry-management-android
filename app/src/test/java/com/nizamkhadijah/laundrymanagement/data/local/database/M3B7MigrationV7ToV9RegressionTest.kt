package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3B7MigrationV7ToV9RegressionTest {

    private data class ColumnSpec(
        val name: String,
        val type: String,
        val notNull: Int,
        val defaultValue: String?,
        val primaryKeyOrder: Int
    )

    private data class ForeignKeySpec(
        val table: String,
        val fromColumns: List<String>,
        val toColumns: List<String>,
        val onUpdate: String,
        val onDelete: String
    )

    private data class IndexSpec(
        val name: String,
        val unique: Int,
        val columns: List<String>
    )

    private val jcs = Rfc8785JcsCanonicalizer()
    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0)
    private val contractedRuleValidator = object : PartnerCreditRuleBusinessValidator {
        override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
            PartnerRuleResult.Verified(rule)
    }

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun resolveSchemaFile(version: Int): File {
        val dbFqn = AppDatabase::class.java.name
        return listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        ).firstOrNull { it.exists() }
            ?: error("Exported schema $version.json not found")
    }

    private fun readExportedSchemaJson(version: Int): JSONObject =
        JSONObject(resolveSchemaFile(version).readText(Charsets.UTF_8)).getJSONObject("database")

    private fun createSchemaDatabase(
        context: Context,
        dbName: String,
        version: Int,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val node = readExportedSchemaJson(version)
        val entities = node.getJSONArray("entities")
        val setupQueries = node.getJSONArray("setupQueries")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val e = entities.getJSONObject(i)
                            val tableName = e.getString("tableName")
                            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = e.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    db.execSQL(
                                        indices.getJSONObject(j).getString("createSql")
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
                assertEquals(version, db.version)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun seedRichV7OperationalData(
        db: SupportSQLiteDatabase,
        bizId: String,
        ownerId: String,
        empId: String,
        deviceId: String,
        sessionId: String,
        custId: String,
        catId: String,
        svcId: String,
        varId: String,
        feeId: String,
        histOrderId: String
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")
        val payloadHex = "a".repeat(64)

        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, 'Zamira V7 Full', 'Owner V7', '0811111111', 'Jl. V7', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, baseUtcMillis - 100_000L, baseUtcMillis - 100_000L)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner V7', '0811111111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, baseUtcMillis - 90_000L)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Kasir V7', '0812222222', ?, ?, 'EMPLOYEE', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(empId, bizId, hash.pinHash, hash.pinSalt, baseUtcMillis - 85_000L)
        )
        db.execSQL(
            """
            INSERT INTO user_permissions (
                id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
            ) VALUES ('perm-v7-1', ?, ?, ?, 1, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, empId, PermissionCode.ORDER_CREATE.name, baseUtcMillis - 80_000L, baseUtcMillis - 80_000L)
        )
        db.execSQL(
            """
            INSERT INTO registered_devices (
                id, business_id, device_name, device_type, app_installation_id,
                central_device_id, is_primary, status, registered_at, last_seen_at
            ) VALUES (?, ?, 'POS V7', 'TABLET', 'inst-v7-1', NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(deviceId, bizId, baseUtcMillis - 80_000L, baseUtcMillis - 80_000L)
        )
        db.execSQL(
            """
            INSERT INTO user_sessions (
                id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
            ) VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, 'ACTIVE')
            """.trimIndent(),
            arrayOf<Any?>(sessionId, bizId, ownerId, deviceId, baseUtcMillis - 70_000L, baseUtcMillis - 70_000L)
        )
        db.execSQL(
            """
            INSERT INTO business_security_settings (
                business_id, idle_timeout, background_timeout, updated_at
            ) VALUES (?, 'FIVE_MINUTES', 'FIVE_MINUTES', ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, baseUtcMillis - 70_000L)
        )
        db.execSQL(
            """
            INSERT INTO onboarding_progress (
                id, business_id, step_code, status, completed_at, updated_at
            ) VALUES ('onb-v7-1', ?, 'SERVICES_READY', 'COMPLETED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, baseUtcMillis - 65_000L, baseUtcMillis - 65_000L)
        )
        db.execSQL(
            """
            INSERT INTO audit_logs (
                id, business_id, actor_user_id, actor_type, action, entity_type, entity_id,
                before_data, after_data, reason, device_id, correlation_id, created_at
            ) VALUES ('aud-v7-1', ?, ?, 'USER', 'SERVICE_CREATED', 'SERVICE', ?, NULL, '{"schema_version":1}', NULL, ?, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, ownerId, svcId, deviceId, baseUtcMillis - 60_000L)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-V7-001', 'Budi Santoso', 'budi santoso', '08123456789', '08123456789', 'Jl. Lama', NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, baseUtcMillis - 55_000L, baseUtcMillis - 55_000L)
        )
        db.execSQL(
            """
            INSERT INTO service_categories (
                id, business_id, name, code, description, sort_order, status, created_at, updated_at
            ) VALUES (?, ?, 'Kiloan', 'KILOAN', NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(catId, bizId, baseUtcMillis - 50_000L, baseUtcMillis - 50_000L)
        )
        db.execSQL(
            """
            INSERT INTO services (
                id, business_id, category_id, service_code, name, unit_code, pricing_mode,
                base_price, estimated_duration_minutes, description, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'KG_V7', 'Cuci Lipat V7', 'KG', 'PER_WEIGHT', 8000, 1440, NULL, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(svcId, bizId, catId, baseUtcMillis - 45_000L, baseUtcMillis - 45_000L)
        )
        db.execSQL(
            """
            INSERT INTO service_variants (
                id, business_id, service_id, variant_code, name, pricing_mode,
                fixed_price, adjustment_type, adjustment_value, minimum_weight_grams,
                minimum_fee, weight_rounding_mode, weight_rounding_increment_grams,
                estimated_duration_minutes, cutoff_time, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'EXP_V7', 'Express V7', 'FIXED_PRICE', 12000, NULL, NULL, 1000, NULL, 'UP', 500, 360, NULL, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(varId, bizId, svcId, baseUtcMillis - 40_000L, baseUtcMillis - 40_000L)
        )
        db.execSQL(
            """
            INSERT INTO service_additional_fees (
                id, business_id, service_id, fee_code, name, applicability_scope,
                calculation_type, amount, percentage_basis_points, is_optional, application_mode, description, status
            ) VALUES (?, ?, NULL, 'PACK_V7', 'Plastik V7', 'ORDER', 'FIXED', 2000, NULL, 0, 'AUTOMATIC', NULL, 'ACTIVE')
            """.trimIndent(),
            arrayOf<Any?>(feeId, bizId)
        )
        db.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, 'ORD-202502-000099', 'hist-v7-idem', ?, 'HANDED_OVER', 'PAID', 24000, 0, 2000, 26000, NULL, ?, ?, 'Hist V7', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                histOrderId,
                bizId,
                custId,
                payloadHex,
                baseUtcMillis - 20_000L,
                baseUtcMillis - 10_000L,
                ownerId,
                baseUtcMillis - 30_000L,
                baseUtcMillis - 10_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO order_items (
                id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot,
                unit_code_snapshot, variant_id, variant_name_snapshot, quantity,
                actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot,
                pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at
            ) VALUES ('oi-v7-1', ?, ?, ?, 'Cuci Lipat V7', 'KG_V7', 'KG', ?, 'Express V7', 1, 2000, 2000, 12000, 8000, '{"mode":"FIXED_PRICE"}', 24000, 0, 0, 24000, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, histOrderId, svcId, varId, baseUtcMillis - 30_000L)
        )
        db.execSQL(
            """
            INSERT INTO order_adjustments (
                id, business_id, order_id, order_item_id, adjustment_type, calculation_type,
                calculation_value, calculated_amount, adjustment_direction, service_additional_fee_id,
                fee_code_snapshot, fee_name_snapshot, calculation_type_snapshot,
                calculation_value_snapshot, calculation_base_amount_snapshot, reason, approved_by_user_id, created_by_user_id, created_at
            ) VALUES ('oa-v7-1', ?, ?, NULL, 'ADDITIONAL_FEE', 'FIXED', 2000, 2000, 'ADD', ?, 'PACK_V7', 'Plastik V7', 'FIXED', 2000, 24000, NULL, NULL, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, histOrderId, feeId, ownerId, baseUtcMillis - 30_000L)
        )
    }

    @Test
    fun `explicit sequential migration v7 to v8 to v9 preserves full v7 data, matches fresh v9 and supports new M3 orders`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("b7_seq_v7_v8_v9")
        val freshDbName = isolatedDbName("b7_fresh_v9")

        val bizId = "biz-v7-full"
        val ownerId = "usr-v7-owner"
        val empId = "usr-v7-emp"
        val deviceId = "dev-v7-1"
        val sessionId = "sess-v7-1"
        val custId = "cust-v7-1"
        val catId = "cat-v7-1"
        val svcId = "svc-v7-1"
        val varId = "var-v7-1"
        val feeId = "fee-v7-1"
        val histOrderId = "ord-v7-hist"

        try {
            // 1. Seed full v7 DB
            createSchemaDatabase(context, migratedDbName, version = 7) { db7 ->
                seedRichV7OperationalData(
                    db = db7,
                    bizId = bizId,
                    ownerId = ownerId,
                    empId = empId,
                    deviceId = deviceId,
                    sessionId = sessionId,
                    custId = custId,
                    catId = catId,
                    svcId = svcId,
                    varId = varId,
                    feeId = feeId,
                    histOrderId = histOrderId
                )
            }

            // 2. Step v7 -> v8 explicitly using AppDatabase.MIGRATION_7_8
            val step78Helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(migratedDbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                        override fun onConfigure(db: SupportSQLiteDatabase) {
                            db.setForeignKeyConstraintsEnabled(true)
                        }

                        override fun onCreate(db: SupportSQLiteDatabase) = Unit

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                            assertEquals(7, oldVersion)
                            assertEquals(8, newVersion)
                            AppDatabase.MIGRATION_7_8.migrate(db)
                        }
                    })
                    .build()
            )
            step78Helper.writableDatabase.use { db8 ->
                assertEquals(8, db8.version)
                assertEquals(1, queryCount(db8, "businesses"))
                assertEquals(1, queryCount(db8, "orders"))
                assertEquals(0, queryCount(db8, "document_number_sequences"))
                assertTrue(listDomainTables(db8).contains("document_number_sequences"))
            }
            step78Helper.close()

            // 3. Step v8 -> v9 via Room (MIGRATION_8_9) without constraintCallback so migration installs all triggers/indexes
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migSql = migratedDb.openHelper.writableDatabase
                val freshSql = freshDb.openHelper.writableDatabase
                assertEquals(9, migSql.version)
                assertEquals(9, freshSql.version)

                // Verify ALL v7 operational data survived v7 -> v8 -> v9 intact
                assertEquals("Zamira V7 Full", migratedDb.businessDao().getBusinessByIdSync(bizId)!!.businessName)
                assertEquals(2, queryCount(migSql, "users"))
                assertEquals(1, queryCount(migSql, "user_permissions"))
                assertEquals(1, queryCount(migSql, "registered_devices"))
                assertEquals(1, queryCount(migSql, "user_sessions"))
                assertEquals(1, queryCount(migSql, "business_security_settings"))
                assertEquals(1, queryCount(migSql, "onboarding_progress"))
                assertEquals(1, queryCount(migSql, "audit_logs"))
                assertEquals("Budi Santoso", migratedDb.customerDao().getByIdSync(bizId, custId)!!.name)
                assertEquals("Cuci Lipat V7", migratedDb.serviceDao().getByIdSync(bizId, svcId)!!.name)
                assertEquals("Express V7", migratedDb.serviceVariantDao().getByIdSync(bizId, varId)!!.name)
                assertEquals("Plastik V7", migratedDb.serviceAdditionalFeeDao().getByIdSync(bizId, feeId)!!.name)
                val histOrder = migratedDb.orderDao().getByIdInBusinessSync(bizId, histOrderId)!!
                assertEquals("ORD-202502-000099", histOrder.orderNumber)
                assertEquals(26_000L, histOrder.grandTotal)
                assertEquals(1, migratedDb.orderDao().listItemsByOrderSync(bizId, histOrderId).size)
                assertEquals(1, migratedDb.orderDao().listAdjustmentsByOrderSync(bizId, histOrderId).size)

                // Full parity with fresh v9 + 9.json schema identity & PRAGMA checks
                val freshTables = listDomainTables(freshSql)
                val migratedTables = listDomainTables(migSql)
                assertEquals(27, freshTables.size)
                assertEquals(freshTables, migratedTables)
                for (table in freshTables) {
                    assertEquals("Columns mismatch on $table", readColumns(freshSql, table), readColumns(migSql, table))
                    assertEquals("FK mismatch on $table", readForeignKeys(freshSql, table), readForeignKeys(migSql, table))
                    assertEquals("Indices mismatch on $table", readIndices(freshSql, table), readIndices(migSql, table))
                }
                val expectedHash = readExportedSchemaJson(9).getString("identityHash")
                assertEquals(expectedHash, readIdentityHash(migSql))
                assertEquals(expectedHash, readIdentityHash(freshSql))
                AppDatabase.verifyManagedTriggersStrict(migSql)
                AppDatabase.verifyManagedTriggersStrict(freshSql)
                assertEquals(readTriggers(freshSql), readTriggers(migSql))
                assertEquals(listOf("ok"), readIntegrityCheck(migSql))
                migSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }

                // 4. Execute real M3 UNLIMITED and PARTNER_CREDIT orders on this migrated DB!
                val sessionStore = ProcessAuthSessionStore().apply {
                    markAuthenticated(bizId, ownerId, UserRole.OWNER, sessionId, deviceId)
                }
                val h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
                val e13KeyPair = E13TestSigningFixture.generateKeyPair()
                val h2KeyId = "mig-h2-key"
                val e13KeyId = "mig-e13-key"
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val h2Service = H2TestSigningFixture.createVerificationService(
                    database = migratedDb,
                    pinnedKeys = mapOf(h2KeyId to h2KeyPair),
                    databaseOperationCoordinator = coordinator,
                    clockMillis = { baseUtcMillis }
                )

                fun seedLicense(mode: String, version: Long) {
                    val claims = H2TestSigningFixture.buildClaimsJson(
                        businessId = bizId,
                        centralLicenseId = "cl-mig-1",
                        licenseVersion = version,
                        issuedAt = baseUtcMillis - 60_000L,
                        validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                        lastValidatedAt = baseUtcMillis,
                        snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"$mode"}}"""
                    )
                    val res = h2Service.verifyAndPersist(
                        H2LicenseWriteRequest(
                            businessId = bizId,
                            centralLicenseId = "cl-mig-1",
                            rawClaimsJson = claims,
                            signaturePayload = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims),
                            signatureAlgorithm = "ECDSA_P256_SHA256",
                            signingKeyId = h2KeyId
                        )
                    )
                    assertTrue(res is H2VerificationResult.Verified)
                }

                val orderRepo = OrderCreationRepositoryImpl(
                    database = migratedDb,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(migratedDb),
                    h2LicenseVerificationService = h2Service,
                    perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
                        database = migratedDb,
                        syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
                        clock = PartnerClock { baseUtcMillis }
                    ),
                    partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
                        database = migratedDb,
                        jcsCanonicalizer = jcs,
                        centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                        creditBusinessValidator = contractedRuleValidator,
                        clock = PartnerClock { baseUtcMillis }
                    ),
                    partnerCreditLotRepository = RoomPartnerCreditLotRepository(
                        database = migratedDb,
                        jcsCanonicalizer = jcs,
                        grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
                        clock = PartnerClock { baseUtcMillis }
                    ),
                    partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
                        database = migratedDb,
                        grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
                    ),
                    databaseOperationCoordinator = coordinator,
                    calculator = OrderCreationCalculator(OrderCanonicalPayloadHasher(jcs), jcs),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { baseUtcMillis }
                )

                // UNLIMITED order on migrated v7->v8->v9 DB
                seedLicense("UNLIMITED", 1L)
                val unlim = orderRepo.createOrder(
                    OrderCreateRequest(
                        businessId = bizId,
                        customerId = custId,
                        idempotencyKey = "mig-unlim-1",
                        items = listOf(OrderCreateItemInput(serviceId = svcId, variantId = varId, quantity = 1, weightInput = OrderItemWeightInput.Grams(2_000L))),
                        selectedOrderFeeIds = emptyList(),
                        excludedOptionalAutoOrderFeeIds = emptyList(),
                        notes = "Migrated UNLIMITED"
                    )
                ) as OrderCreationResult.Created
                assertEquals("ORD-202503-000001", unlim.order.orderNumber)
                assertEquals(26_000L, unlim.order.grandTotal)

                // PARTNER_CREDIT order on migrated v7->v8->v9 DB
                seedLicense("PARTNER_CREDIT", 2L)
                val profileRepo = RoomPerfumePartnerProfileRepository(
                    database = migratedDb,
                    syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
                    clock = PartnerClock { baseUtcMillis }
                )
                val profileId = "prof-mig-1"
                assertTrue(
                    profileRepo.createPendingProfile(
                        CreatePendingPartnerProfileRequest(
                            businessId = bizId,
                            partnerCode = "MITRA-MIG",
                            rowIdForInsert = profileId
                        )
                    ) is PartnerProfileResult.Verified<*>
                )
                val e11Claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                    businessId = bizId,
                    partnerCode = "MITRA-MIG",
                    profileId = profileId,
                    issuedAt = baseUtcMillis
                )
                assertTrue(
                    profileRepo.activateProfileFromServerSync(
                        AuthenticatedPartnerActivationRequest(
                            businessId = bizId,
                            partnerCode = "MITRA-MIG",
                            profileId = profileId,
                            syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, h2KeyId, h2KeyPair, e11Claims)
                        )
                    ) is PartnerProfileResult.Verified<*>
                )
                val ruleRepo = RoomPartnerProgramRuleRepository(
                    database = migratedDb,
                    jcsCanonicalizer = jcs,
                    centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                    creditBusinessValidator = contractedRuleValidator,
                    clock = PartnerClock { baseUtcMillis }
                )
                assertTrue(
                    ruleRepo.syncCentralRule(
                        PartnerTestSigningFixture.buildTestE12Envelope(
                            businessId = bizId,
                            centralRuleId = "rule-mig-1",
                            ruleVersion = 1L,
                            ruleType = "CREDIT",
                            ruleConfig = """{"schema_version":1,"credits_per_order":1}""",
                            effectiveFrom = baseUtcMillis - 10_000L
                        )
                    ) is PartnerRuleResult.Verified
                )
                val lotRepo = RoomPartnerCreditLotRepository(
                    database = migratedDb,
                    jcsCanonicalizer = jcs,
                    grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
                    clock = PartnerClock { baseUtcMillis }
                )
                val grantClaims = E13TestSigningFixture.buildE13GrantClaimsJson(
                    grantReferenceId = "grant-mig-1",
                    businessId = bizId,
                    partnerProfileId = profileId,
                    creditsGranted = 2L,
                    grantedAt = baseUtcMillis - 5_000L
                )
                val lotCreated = (lotRepo.ingestSignedGrant(
                    E13TestSigningFixture.buildSignedGrantEnvelope(
                        expectedBusinessId = bizId,
                        expectedPartnerProfileId = profileId,
                        rawGrantPayloadJson = grantClaims,
                        keyId = e13KeyId,
                        keyPair = e13KeyPair,
                        rowIdForInsert = "lot-mig-1",
                        jcs = jcs
                    )
                ) as E13CreditLotResult.Verified<E13GrantIngestionOutcome>).value

                val pc = orderRepo.createOrder(
                    OrderCreateRequest(
                        businessId = bizId,
                        customerId = custId,
                        idempotencyKey = "mig-pc-1",
                        items = listOf(OrderCreateItemInput(serviceId = svcId, quantity = 1, weightInput = OrderItemWeightInput.Grams(2_000L))),
                        selectedOrderFeeIds = emptyList(),
                        excludedOptionalAutoOrderFeeIds = emptyList(),
                        notes = "Migrated PARTNER_CREDIT"
                    )
                ) as OrderCreationResult.Created
                assertEquals(H2OrderCreateMode.PARTNER_CREDIT, pc.entitlementMode)
                assertEquals("ORD-202503-000002", pc.order.orderNumber)
                assertEquals(1L, migratedDb.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotCreated.lot.id)!!.creditsRemaining)
                assertEquals(PartnerCreditLotStatus.ACTIVE.name, migratedDb.partnerCreditLotDao().getByIdInBusinessSync(bizId, lotCreated.lot.id)!!.status)
                assertEquals(1, migratedDb.auditLogDao().listByEntitySync(bizId, AuditAction.ORDER_CREATED, AuditEntityType.ORDER, pc.order.id).size)

                // Read back all 3 orders (1 historical v7 + 2 new M3) via OrderReadRepositoryImpl
                val readRes = OrderReadRepositoryImpl(
                    database = migratedDb,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO
                ).listOrders() as OrderListResult.Success
                assertEquals(3, readRes.orders.size)
                assertEquals(3L, migratedDb.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
                migSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            } finally {
                migratedDb.close()
                freshDb.close()
            }
        } finally {
            deleteDbFiles(context, migratedDbName)
            deleteDbFiles(context, freshDbName)
        }
    }

    @Test
    fun `explicit migration v8 to v9 preserves active G3 next_number and continues sequential numbering`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("b7_v8_to_v9_g3")
        val bizId = "biz-v8-g3"
        val ownerId = "usr-v8-owner"
        val devId = "dev-v8-1"
        val sessId = "sess-v8-1"
        val custId = "cust-v8-1"
        val svcId = "svc-v8-1"

        try {
            createSchemaDatabase(context, dbName, version = 8) { db8 ->
                seedRichV7OperationalData(
                    db = db8,
                    bizId = bizId,
                    ownerId = ownerId,
                    empId = "usr-v8-emp",
                    deviceId = devId,
                    sessionId = sessId,
                    custId = custId,
                    catId = "cat-v8-1",
                    svcId = svcId,
                    varId = "var-v8-1",
                    feeId = "fee-v8-1",
                    histOrderId = "ord-v8-hist"
                )
                db8.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES ('seq-v8-keep', ?, 'ORDER', '2025-03', NULL, 7, 6, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizId, baseUtcMillis - 10_000L)
                )
            }

            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_8_9)
                .allowMainThreadQueries()
                .build()
            try {
                val seq = migratedDb.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!
                assertEquals(7L, seq.nextNumber)

                val h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
                val h2KeyId = "v89-h2-key"
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val h2Service = H2TestSigningFixture.createVerificationService(
                    database = migratedDb,
                    pinnedKeys = mapOf(h2KeyId to h2KeyPair),
                    databaseOperationCoordinator = coordinator,
                    clockMillis = { baseUtcMillis }
                )
                val claims = H2TestSigningFixture.buildClaimsJson(
                    businessId = bizId,
                    centralLicenseId = "cl-v89",
                    licenseVersion = 1L,
                    issuedAt = baseUtcMillis - 60_000L,
                    validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
                    lastValidatedAt = baseUtcMillis,
                    snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
                )
                assertTrue(
                    h2Service.verifyAndPersist(
                        H2LicenseWriteRequest(
                            businessId = bizId,
                            centralLicenseId = "cl-v89",
                            rawClaimsJson = claims,
                            signaturePayload = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims),
                            signatureAlgorithm = "ECDSA_P256_SHA256",
                            signingKeyId = h2KeyId
                        )
                    ) is H2VerificationResult.Verified
                )

                val sessionStore = ProcessAuthSessionStore().apply {
                    markAuthenticated(bizId, ownerId, UserRole.OWNER, sessId, devId)
                }
                val orderRepo = OrderCreationRepositoryImpl(
                    database = migratedDb,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(migratedDb),
                    h2LicenseVerificationService = h2Service,
                    perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
                        database = migratedDb,
                        syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
                        clock = PartnerClock { baseUtcMillis }
                    ),
                    partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
                        database = migratedDb,
                        jcsCanonicalizer = jcs,
                        centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                        creditBusinessValidator = contractedRuleValidator,
                        clock = PartnerClock { baseUtcMillis }
                    ),
                    partnerCreditLotRepository = RoomPartnerCreditLotRepository(
                        database = migratedDb,
                        jcsCanonicalizer = jcs,
                        grantVerifier = E13TestSigningFixture.createGrantVerifier(emptyMap(), jcs),
                        clock = PartnerClock { baseUtcMillis }
                    ),
                    partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
                        database = migratedDb,
                        grantVerifier = E13TestSigningFixture.createGrantVerifier(emptyMap(), jcs)
                    ),
                    databaseOperationCoordinator = coordinator,
                    calculator = OrderCreationCalculator(OrderCanonicalPayloadHasher(jcs), jcs),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { baseUtcMillis }
                )

                val created = orderRepo.createOrder(
                    OrderCreateRequest(
                        businessId = bizId,
                        customerId = custId,
                        idempotencyKey = "v89-order-7",
                        items = listOf(OrderCreateItemInput(serviceId = svcId, quantity = 1, weightInput = OrderItemWeightInput.Grams(1_000L))),
                        selectedOrderFeeIds = emptyList(),
                        excludedOptionalAutoOrderFeeIds = emptyList(),
                        notes = null
                    )
                ) as OrderCreationResult.Created

                assertEquals("ORD-202503-000007", created.order.orderNumber)
                assertEquals(8L, migratedDb.documentNumberSequenceDao().getByKeySync(bizId, DocumentType.ORDER.name, "2025-03")!!.nextNumber)
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    private fun queryCount(db: SupportSQLiteDatabase, table: String): Int {
        return db.query("SELECT COUNT(*) FROM `$table`").use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun listDomainTables(db: SupportSQLiteDatabase): List<String> {
        val out = mutableListOf<String>()
        db.query(
            """
            SELECT name FROM sqlite_master
            WHERE type = 'table'
              AND name NOT LIKE 'sqlite_%'
              AND name != 'android_metadata'
              AND name != 'room_master_table'
            ORDER BY name
            """.trimIndent()
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    private fun readIdentityHash(db: SupportSQLiteDatabase): String =
        db.query("SELECT identity_hash FROM room_master_table WHERE id = 42 LIMIT 1").use { c ->
            assertTrue(c.moveToFirst())
            c.getString(0)
        }

    private fun readColumns(db: SupportSQLiteDatabase, table: String): List<ColumnSpec> {
        val out = mutableListOf<ColumnSpec>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                out.add(
                    ColumnSpec(
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        type = c.getString(c.getColumnIndexOrThrow("type")),
                        notNull = c.getInt(c.getColumnIndexOrThrow("notnull")),
                        defaultValue = c.getString(c.getColumnIndexOrThrow("dflt_value")),
                        primaryKeyOrder = c.getInt(c.getColumnIndexOrThrow("pk"))
                    )
                )
            }
        }
        return out
    }

    private fun readForeignKeys(db: SupportSQLiteDatabase, table: String): List<ForeignKeySpec> {
        val grouped = linkedMapOf<Int, MutableList<Pair<Int, ForeignKeySpec>>>()
        db.query("PRAGMA foreign_key_list(`$table`)").use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(c.getColumnIndexOrThrow("id"))
                val seq = c.getInt(c.getColumnIndexOrThrow("seq"))
                grouped.getOrPut(id) { mutableListOf() }.add(
                    seq to ForeignKeySpec(
                        table = c.getString(c.getColumnIndexOrThrow("table")),
                        fromColumns = listOf(c.getString(c.getColumnIndexOrThrow("from"))),
                        toColumns = listOf(c.getString(c.getColumnIndexOrThrow("to"))),
                        onUpdate = c.getString(c.getColumnIndexOrThrow("on_update")),
                        onDelete = c.getString(c.getColumnIndexOrThrow("on_delete"))
                    )
                )
            }
        }
        return grouped.values.map { parts ->
            val sorted = parts.sortedBy { it.first }
            ForeignKeySpec(
                table = sorted.first().second.table,
                fromColumns = sorted.flatMap { it.second.fromColumns },
                toColumns = sorted.flatMap { it.second.toColumns },
                onUpdate = sorted.first().second.onUpdate,
                onDelete = sorted.first().second.onDelete
            )
        }
    }

    private fun readIndices(db: SupportSQLiteDatabase, table: String): List<IndexSpec> {
        val out = mutableListOf<IndexSpec>()
        db.query("PRAGMA index_list(`$table`)").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(c.getColumnIndexOrThrow("name"))
                val unique = c.getInt(c.getColumnIndexOrThrow("unique"))
                val cols = mutableListOf<Pair<Int, String>>()
                db.query("PRAGMA index_info(`$name`)").use { ic ->
                    while (ic.moveToNext()) {
                        cols.add(
                            ic.getInt(ic.getColumnIndexOrThrow("seqno")) to
                                ic.getString(ic.getColumnIndexOrThrow("name"))
                        )
                    }
                }
                out.add(IndexSpec(name, unique, cols.sortedBy { it.first }.map { it.second }))
            }
        }
        return out.sortedBy { it.name }
    }

    private fun readTriggers(db: SupportSQLiteDatabase): Map<String, String> {
        val out = linkedMapOf<String, String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name").use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = AppDatabase.normalizeTriggerSql(c.getString(1) ?: "")
            }
        }
        return out
    }

    private fun readIntegrityCheck(db: SupportSQLiteDatabase): List<String> {
        val out = mutableListOf<String>()
        db.query("PRAGMA integrity_check").use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }
}

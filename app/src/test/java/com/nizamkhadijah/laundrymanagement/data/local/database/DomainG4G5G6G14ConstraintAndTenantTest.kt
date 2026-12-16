package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DomainG4G5G6G14ConstraintAndTenantTest {

    private val baseUtc = 1_760_500_000_000L
    private val validSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val otherSha256 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File("${dbFile.absolutePath}-journal").delete()
    }

    private fun openFreshV14WithTenants(context: Context, dbName: String): AppDatabase {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        val sqlite = db.openHelper.writableDatabase
        seedTenant(sqlite, suffix = "a")
        seedTenant(sqlite, suffix = "b")
        return db
    }

    private fun seedTenant(db: SupportSQLiteDatabase, suffix: String) {
        val bizId = "biz-$suffix"
        val ownerId = "usr-owner-$suffix"
        val empId = "usr-emp-$suffix"
        val custId = "cust-$suffix"
        val orderId = "ord-$suffix"
        val accId = "acc-$suffix"
        val pmId = "pm-$suffix"
        val stlId = "stl-$suffix"
        val payConfirmedId = "pay-conf-$suffix"
        val payPendingId = "pay-pend-$suffix"
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")

        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, ?, 'Owner', '0811111', 'Jl. Zamira', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, "Zamira $suffix", baseUtc, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner', '081111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Kasir', NULL, ?, ?, 'EMPLOYEE', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(empId, bizId, hash.pinHash, hash.pinSalt, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner Inactive', NULL, ?, ?, 'OWNER', 'INACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>("usr-inactive-$suffix", bizId, hash.pinHash, hash.pinSalt, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, ?, 'Pelanggan', 'pelanggan', '08123', '08123', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, "PEL-$suffix", baseUtc, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'UNPAID', 30000, 0, 0, 30000, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderId, bizId, custId, "ORD-$suffix", "idem-$orderId", validSha256, OrderStatus.RECEIVED.name, ownerId, baseUtc, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Kas', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(accId, bizId, baseUtc, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Tunai', 'CASH', 0, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(pmId, bizId, accId, baseUtc, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(stlId, bizId, "STL-$suffix", "idem-$stlId", validSha256, ownerId, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Pelanggan', 'CUSTOMER', 30000, 0, 30000, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(payConfirmedId, bizId, "PAY-C-$suffix", "idem-$payConfirmedId", validSha256, stlId, custId, pmId, accId, ownerId, baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, 30000, 'IN', 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>("ft-$payConfirmedId", bizId, payConfirmedId, "idem-ft-$payConfirmedId", baseUtc)
        )
        db.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', 30000, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>("at-$payConfirmedId", bizId, "ft-$payConfirmedId", accId, baseUtc)
        )
        db.execSQL(
            """
            UPDATE payments
            SET payment_status = 'CONFIRMED',
                confirmed_by_user_id = ?,
                confirmed_at = ?
            WHERE id = ?
            """.trimIndent(),
            arrayOf<Any?>(ownerId, baseUtc, payConfirmedId)
        )
        db.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Pelanggan', 'CUSTOMER', 15000, 0, 15000, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(payPendingId, bizId, "PAY-P-$suffix", "idem-$payPendingId", validSha256, stlId, custId, pmId, accId, ownerId, baseUtc)
        )
    }

    private fun assertConstraintBlocks(
        db: SupportSQLiteDatabase,
        sql: String,
        args: Array<Any?>,
        reason: String
    ) {
        var threw = false
        try {
            db.execSQL(sql, args)
        } catch (_: SQLiteConstraintException) {
            threw = true
        }
        assertTrue(reason, threw)
    }

    @Test
    fun `G4_receipt_templates_enforces_enum_partial_unique_default_last_active_guard_immutability_and_no_delete`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g4_constraints")

        try {
            val db = openFreshV14WithTenants(context, dbName)
            try {
                val sqlite = db.openHelper.writableDatabase

                // Seed valid active default for ORDER_RECEIPT and PAYMENT_RECEIPT in tenant A
                sqlite.execSQL(
                    """
                    INSERT INTO receipt_templates (
                        id, business_id, template_name, document_type, is_default, status, created_at, updated_at
                    ) VALUES ('tpl-a-ord-1', 'biz-a', 'Nota A Default', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO receipt_templates (
                        id, business_id, template_name, document_type, is_default, status, created_at, updated_at
                    ) VALUES ('tpl-a-pay-1', 'biz-a', 'Bayar A Default', 'PAYMENT_RECEIPT', 1, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtc, baseUtc)
                )

                // Invalid document_type (OTHER / unknown)
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-bad-other', 'biz-a', 'Other', 'OTHER', 0, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "G4 must reject document_type = OTHER"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-bad-type', 'biz-a', 'Bad', 'UNKNOWN', 0, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "G4 must reject unknown document_type"
                )
                // Blank id / template_name / invalid is_default / invalid status / bad timestamps
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('   ', 'biz-a', 'Name', 'ORDER_RECEIPT', 0, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "G4 must reject blank id"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-blank-name', 'biz-a', '   ', 'ORDER_RECEIPT', 0, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "G4 must reject blank template_name"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-bad-def', 'biz-a', 'Name', 'ORDER_RECEIPT', 2, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "G4 must reject is_default not in (0,1)"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-bad-st', 'biz-a', 'Name', 'ORDER_RECEIPT', 0, 'ARCHIVED', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "G4 must reject invalid status"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-bad-ts', 'biz-a', 'Name', 'ORDER_RECEIPT', 0, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc - 1L),
                    "G4 must reject updated_at < created_at"
                )

                // Partial unique index ux_receipt_template_default_active blocks 2nd ACTIVE is_default=1 for same (business_id, document_type)
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_templates VALUES ('tpl-a-ord-dup-def', 'biz-a', 'Dup Def', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)",
                    arrayOf(baseUtc, baseUtc),
                    "Partial unique index must reject two ACTIVE default templates for same business & document_type"
                )
                // Cross-tenant active default for ORDER_RECEIPT IS allowed
                sqlite.execSQL(
                    "INSERT INTO receipt_templates VALUES ('tpl-b-ord-1', 'biz-b', 'Nota B Default', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)",
                    arrayOf<Any?>(baseUtc, baseUtc)
                )
                // Multiple INACTIVE is_default=1 rows are allowed (partial index only filters ACTIVE)
                sqlite.execSQL(
                    "INSERT INTO receipt_templates VALUES ('tpl-a-ord-inact1', 'biz-a', 'Old 1', 'ORDER_RECEIPT', 1, 'INACTIVE', ?, ?)",
                    arrayOf<Any?>(baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_templates VALUES ('tpl-a-ord-inact2', 'biz-a', 'Old 2', 'ORDER_RECEIPT', 1, 'INACTIVE', ?, ?)",
                    arrayOf<Any?>(baseUtc, baseUtc)
                )

                // Cannot deactivate the ONLY ACTIVE template for (business_id, document_type)
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_templates SET status = 'INACTIVE', updated_at = ? WHERE id = 'tpl-a-ord-1'",
                    arrayOf(baseUtc + 1_000L),
                    "G4 must block deactivating last active template for document_type"
                )

                // Once a 2nd ACTIVE non-default template exists, the first can be deactivated safely
                sqlite.execSQL(
                    "INSERT INTO receipt_templates VALUES ('tpl-a-ord-2', 'biz-a', 'Nota A Cadangan', 'ORDER_RECEIPT', 0, 'ACTIVE', ?, ?)",
                    arrayOf<Any?>(baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    "UPDATE receipt_templates SET is_default = 0, status = 'INACTIVE', updated_at = ? WHERE id = 'tpl-a-ord-1'",
                    arrayOf<Any?>(baseUtc + 2_000L)
                )

                // Immutable fields (id, business_id, document_type, created_at) cannot change
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_templates SET document_type = 'PAYMENT_RECEIPT', updated_at = ? WHERE id = 'tpl-a-ord-2'",
                    arrayOf(baseUtc + 3_000L),
                    "G4 must reject changing document_type"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_templates SET business_id = 'biz-b', updated_at = ? WHERE id = 'tpl-a-ord-2'",
                    arrayOf(baseUtc + 3_000L),
                    "G4 must reject changing business_id"
                )

                // DELETE blocked by trg_g4_no_delete
                assertConstraintBlocks(
                    sqlite,
                    "DELETE FROM receipt_templates WHERE id = 'tpl-a-ord-1'",
                    emptyArray(),
                    "G4 must block DELETE"
                )

                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G5_receipt_template_versions_enforces_monotonic_versions_owner_actor_close_once_and_tenant_FK`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g5_constraints")

        try {
            val db = openFreshV14WithTenants(context, dbName)
            try {
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL(
                    "INSERT INTO receipt_templates VALUES ('tpl-a-1', 'biz-a', 'Default A', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)",
                    arrayOf<Any?>(baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_templates VALUES ('tpl-b-1', 'biz-b', 'Default B', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)",
                    arrayOf<Any?>(baseUtc, baseUtc)
                )

                // v1 with NULL actor (system seed) succeeds
                sqlite.execSQL(
                    """
                    INSERT INTO receipt_template_versions (
                        id, business_id, template_id, version_number, template_config,
                        effective_from, effective_until, created_by_user_id, created_at
                    ) VALUES ('ver-a-1', 'biz-a', 'tpl-a-1', 1, ?, ?, NULL, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc, baseUtc)
                )

                // Reject blank config, version <= 0, gap version (3), non-increasing effective_from, bad effective_until
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-bad-cfg', 'biz-a', 'tpl-a-1', 2, '   ', ?, NULL, 'usr-owner-a', ?)",
                    arrayOf(baseUtc + 1_000L, baseUtc + 1_000L),
                    "G5 must reject empty template_config"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-skip', 'biz-a', 'tpl-a-1', 3, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc + 1_000L, baseUtc + 1_000L),
                    "G5 must reject non-consecutive version_number"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-backts', 'biz-a', 'tpl-a-1', 2, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc, baseUtc + 1_000L),
                    "G5 must reject non-increasing effective_from"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-baduntil', 'biz-a', 'tpl-a-1', 2, ?, ?, ?, 'usr-owner-a', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc + 2_000L, baseUtc + 2_000L, baseUtc + 2_000L),
                    "G5 must reject effective_until <= effective_from"
                )

                // Reject EMPLOYEE, INACTIVE OWNER, and cross-tenant OWNER actor
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-emp', 'biz-a', 'tpl-a-1', 2, ?, ?, NULL, 'usr-emp-a', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc + 2_000L, baseUtc + 2_000L),
                    "G5 must reject EMPLOYEE actor"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-inact', 'biz-a', 'tpl-a-1', 2, ?, ?, NULL, 'usr-inactive-a', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc + 2_000L, baseUtc + 2_000L),
                    "G5 must reject INACTIVE OWNER actor"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-cross-usr', 'biz-a', 'tpl-a-1', 2, ?, ?, NULL, 'usr-owner-b', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc + 2_000L, baseUtc + 2_000L),
                    "G5 must reject cross-tenant actor"
                )
                // Cross-tenant template FK rejected
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_template_versions VALUES ('ver-cross-tpl', 'biz-a', 'tpl-b-1', 1, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc + 2_000L, baseUtc + 2_000L),
                    "G5 must reject cross-tenant template_id FK"
                )

                // Cannot close v1 effective_until before v2 exists
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_template_versions SET effective_until = ? WHERE id = 'ver-a-1'",
                    arrayOf(baseUtc + 5_000L),
                    "G5 must reject setting effective_until before N+1 version exists"
                )

                // Insert v2 by ACTIVE OWNER A, then close v1.effective_until = v2.effective_from once
                val v2EffectiveFrom = baseUtc + 5_000L
                sqlite.execSQL(
                    """
                    INSERT INTO receipt_template_versions VALUES (
                        'ver-a-2', 'biz-a', 'tpl-a-1', 2, ?, ?, NULL, 'usr-owner-a', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, v2EffectiveFrom, v2EffectiveFrom)
                )
                sqlite.execSQL(
                    "UPDATE receipt_template_versions SET effective_until = ? WHERE id = 'ver-a-1'",
                    arrayOf<Any?>(v2EffectiveFrom)
                )

                // Closing effective_until a second time or mutating template_config / version_number rejected
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_template_versions SET effective_until = ? WHERE id = 'ver-a-1'",
                    arrayOf(v2EffectiveFrom + 1_000L),
                    "G5 must reject changing effective_until after it was closed"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_template_versions SET template_config = '{}' WHERE id = 'ver-a-2'",
                    emptyArray(),
                    "G5 must reject mutating template_config"
                )
                // DELETE blocked
                assertConstraintBlocks(
                    sqlite,
                    "DELETE FROM receipt_template_versions WHERE id = 'ver-a-2'",
                    emptyArray(),
                    "G5 must block DELETE"
                )

                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G6_receipt_documents_enforces_source_type_confirmed_payment_template_window_active_attachment_and_immutability`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g6_constraints")

        try {
            val db = openFreshV14WithTenants(context, dbName)
            try {
                val sqlite = db.openHelper.writableDatabase

                // G4 + G5 setup for tenant A (active ORDER_RECEIPT v1 closed at t+10s, v2 open from t+10s; active PAYMENT_RECEIPT; INACTIVE ORDER_RECEIPT)
                sqlite.execSQL("INSERT INTO receipt_templates VALUES ('tpl-a-ord', 'biz-a', 'Nota A', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)", arrayOf<Any?>(baseUtc, baseUtc))
                sqlite.execSQL("INSERT INTO receipt_templates VALUES ('tpl-a-ord-inact', 'biz-a', 'Nota A Off', 'ORDER_RECEIPT', 0, 'INACTIVE', ?, ?)", arrayOf<Any?>(baseUtc, baseUtc))
                sqlite.execSQL("INSERT INTO receipt_templates VALUES ('tpl-a-pay', 'biz-a', 'Bayar A', 'PAYMENT_RECEIPT', 1, 'ACTIVE', ?, ?)", arrayOf<Any?>(baseUtc, baseUtc))
                sqlite.execSQL("INSERT INTO receipt_templates VALUES ('tpl-b-ord', 'biz-b', 'Nota B', 'ORDER_RECEIPT', 1, 'ACTIVE', ?, ?)", arrayOf<Any?>(baseUtc, baseUtc))

                val v2Time = baseUtc + 10_000L
                sqlite.execSQL(
                    "INSERT INTO receipt_template_versions VALUES ('ver-a-ord-1', 'biz-a', 'tpl-a-ord', 1, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_template_versions VALUES ('ver-a-ord-2', 'biz-a', 'tpl-a-ord', 2, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, v2Time, v2Time)
                )
                sqlite.execSQL(
                    "UPDATE receipt_template_versions SET effective_until = ? WHERE id = 'ver-a-ord-1'",
                    arrayOf<Any?>(v2Time)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_template_versions VALUES ('ver-a-ord-inact', 'biz-a', 'tpl-a-ord-inact', 1, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_template_versions VALUES ('ver-a-pay-1', 'biz-a', 'tpl-a-pay', 1, ?, ?, NULL, 'usr-owner-a', ?)",
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_PAYMENT_TEMPLATE_CONFIG_JSON, baseUtc, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_template_versions VALUES ('ver-b-ord-1', 'biz-b', 'tpl-b-ord', 1, ?, ?, NULL, 'usr-owner-b', ?)",
                    arrayOf<Any?>(ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON, baseUtc, baseUtc)
                )

                // G14 attachments: ACTIVE in A, MISSING in A, ACTIVE in B
                sqlite.execSQL(
                    "INSERT INTO attachments VALUES ('att-a-act', 'biz-a', 'a.pdf', 'application/pdf', 120, 'biz-a/att-a-act.pdf', ?, 'DOCUMENT', 'ACTIVE', 'usr-owner-a', ?)",
                    arrayOf<Any?>(validSha256, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO attachments VALUES ('att-a-miss', 'biz-a', 'm.pdf', 'application/pdf', 120, 'biz-a/att-a-miss.pdf', ?, 'DOCUMENT', 'MISSING', 'usr-owner-a', ?)",
                    arrayOf<Any?>(validSha256, baseUtc)
                )
                sqlite.execSQL(
                    "INSERT INTO attachments VALUES ('att-b-act', 'biz-b', 'b.pdf', 'application/pdf', 120, 'biz-b/att-b-act.pdf', ?, 'DOCUMENT', 'ACTIVE', 'usr-owner-b', ?)",
                    arrayOf<Any?>(validSha256, baseUtc)
                )

                val snap = """{"schema_version":1,"doc":"ok"}"""

                // Reject OTHER, blank fields, mismatched source FK combinations
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-other', 'biz-a', 'RCP-1', 'OTHER', 'ver-a-ord-2', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject document_type = OTHER"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-both', 'biz-a', 'RCP-2', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', 'pay-conf-a', ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 ORDER_RECEIPT must reject non-null payment_id"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-none', 'biz-a', 'RCP-3', 'ORDER_RECEIPT', 'ver-a-ord-2', NULL, NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 ORDER_RECEIPT must reject null order_id"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-pay-ord', 'biz-a', 'RCP-4', 'PAYMENT_RECEIPT', 'ver-a-pay-1', 'ord-a', 'pay-conf-a', ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 PAYMENT_RECEIPT must reject non-null order_id"
                )

                // Reject PAYMENT_RECEIPT for PENDING payment
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-pend', 'biz-a', 'RCP-5', 'PAYMENT_RECEIPT', 'ver-a-pay-1', NULL, 'pay-pend-a', ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 PAYMENT_RECEIPT must reject PENDING D3 payment"
                )

                // Reject wrong template document_type, INACTIVE template, and out-of-window version [effective_from, effective_until)
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-wrong-tpl', 'biz-a', 'RCP-6', 'ORDER_RECEIPT', 'ver-a-pay-1', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject template of wrong document_type"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-inact-tpl', 'biz-a', 'RCP-7', 'ORDER_RECEIPT', 'ver-a-ord-inact', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject INACTIVE template"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-expired-ver', 'biz-a', 'RCP-8', 'ORDER_RECEIPT', 'ver-a-ord-1', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject v1 at issued_at >= v1.effective_until"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-future-ver', 'biz-a', 'RCP-9', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time - 1L),
                    "G6 must reject v2 at issued_at < v2.effective_from"
                )

                // Reject MISSING or cross-tenant attachments & cross-tenant FKs
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-miss-att', 'biz-a', 'RCP-10', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', NULL, ?, 'att-a-miss', ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject non-ACTIVE attachment"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-cross-att', 'biz-a', 'RCP-11', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', NULL, ?, 'att-b-act', ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject cross-tenant file_attachment_id"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-cross-ord', 'biz-a', 'RCP-12', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-b', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject cross-tenant order_id"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-cross-ver', 'biz-a', 'RCP-13', 'ORDER_RECEIPT', 'ver-b-ord-1', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject cross-tenant template_version_id"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-cross-usr', 'biz-a', 'RCP-14', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-b')",
                    arrayOf(snap, v2Time),
                    "G6 must reject cross-tenant created_by_user_id"
                )

                // Valid ORDER_RECEIPT (with v2 at v2Time and ACTIVE attachment) and valid CONFIRMED PAYMENT_RECEIPT succeed
                sqlite.execSQL(
                    "INSERT INTO receipt_documents VALUES ('doc-ok-ord', 'biz-a', 'RCP-202612-000001', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', NULL, ?, 'att-a-act', ?, 'usr-emp-a')",
                    arrayOf<Any?>(snap, v2Time)
                )
                sqlite.execSQL(
                    "INSERT INTO receipt_documents VALUES ('doc-ok-pay', 'biz-a', 'RCP-202612-000002', 'PAYMENT_RECEIPT', 'ver-a-pay-1', NULL, 'pay-conf-a', ?, NULL, ?, 'usr-emp-a')",
                    arrayOf<Any?>(snap, v2Time)
                )
                // Same document_number IS allowed in Tenant B, duplicate in Tenant A rejected
                sqlite.execSQL(
                    "INSERT INTO receipt_documents VALUES ('doc-b-same-no', 'biz-b', 'RCP-202612-000001', 'ORDER_RECEIPT', 'ver-b-ord-1', 'ord-b', NULL, ?, NULL, ?, 'usr-owner-b')",
                    arrayOf<Any?>(snap, baseUtc)
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO receipt_documents VALUES ('doc-a-dup-no', 'biz-a', 'RCP-202612-000001', 'ORDER_RECEIPT', 'ver-a-ord-2', 'ord-a', NULL, ?, NULL, ?, 'usr-owner-a')",
                    arrayOf(snap, v2Time),
                    "G6 must reject duplicate document_number within same business"
                )

                // Strict immutability on G6: UPDATE & DELETE rejected
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE receipt_documents SET document_snapshot = '{}' WHERE id = 'doc-ok-ord'",
                    emptyArray(),
                    "G6 must reject UPDATE"
                )
                assertConstraintBlocks(
                    sqlite,
                    "DELETE FROM receipt_documents WHERE id = 'doc-ok-ord'",
                    emptyArray(),
                    "G6 must reject DELETE"
                )

                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G14_attachments_enforces_relative_path_lowercase_sha256_enums_immutable_fields_no_delete_and_index_plans`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g14_constraints")

        try {
            val db = openFreshV14WithTenants(context, dbName)
            try {
                val sqlite = db.openHelper.writableDatabase

                val badPaths = listOf(
                    "",
                    "   ",
                    ".",
                    "..",
                    "content://media/external/file/1",
                    "file:///storage/emulated/0/foo.pdf",
                    "/data/user/0/foo.pdf",
                    "./biz-a/file.pdf",
                    "../biz-a/file.pdf",
                    "biz-a/../etc/passwd",
                    "biz-a/..",
                    "biz-a/./file.pdf",
                    "biz-a\\file.pdf",
                    "C:file.pdf",
                    "biz-a//file.pdf",
                    " biz-a/file.pdf",
                    "biz-a/file.pdf\n"
                )
                badPaths.forEachIndexed { idx, badPath ->
                    assertConstraintBlocks(
                        sqlite,
                        "INSERT INTO attachments VALUES (?, 'biz-a', 'file.pdf', 'application/pdf', 100, ?, ?, 'DOCUMENT', 'ACTIVE', 'usr-owner-a', ?)",
                        arrayOf("att-bad-path-$idx", badPath, validSha256, baseUtc),
                        "G14 must reject unsafe storage_path '$badPath'"
                    )
                }

                // Bad checksums (uppercase, too short, non-hex)
                listOf(
                    validSha256.uppercase(),
                    validSha256.dropLast(1),
                    validSha256.dropLast(1) + "z"
                ).forEachIndexed { idx, badSha ->
                    assertConstraintBlocks(
                        sqlite,
                        "INSERT INTO attachments VALUES (?, 'biz-a', 'file.pdf', 'application/pdf', 100, 'biz-a/file.pdf', ?, 'DOCUMENT', 'ACTIVE', 'usr-owner-a', ?)",
                        arrayOf("att-bad-sha-$idx", badSha, baseUtc),
                        "G14 must reject invalid sha256 '$badSha'"
                    )
                }

                // Negative file_size_bytes, bad enums, cross-tenant actor
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO attachments VALUES ('att-neg-sz', 'biz-a', 'file.pdf', 'application/pdf', -1, 'biz-a/file.pdf', ?, 'DOCUMENT', 'ACTIVE', 'usr-owner-a', ?)",
                    arrayOf(validSha256, baseUtc),
                    "G14 must reject negative file_size_bytes"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO attachments VALUES ('att-bad-type', 'biz-a', 'file.pdf', 'application/pdf', 10, 'biz-a/file.pdf', ?, 'AUDIO', 'ACTIVE', 'usr-owner-a', ?)",
                    arrayOf(validSha256, baseUtc),
                    "G14 must reject invalid attachment_type"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO attachments VALUES ('att-bad-st', 'biz-a', 'file.pdf', 'application/pdf', 10, 'biz-a/file.pdf', ?, 'DOCUMENT', 'TEMP', 'usr-owner-a', ?)",
                    arrayOf(validSha256, baseUtc),
                    "G14 must reject invalid status"
                )
                assertConstraintBlocks(
                    sqlite,
                    "INSERT INTO attachments VALUES ('att-cross-usr', 'biz-a', 'file.pdf', 'application/pdf', 10, 'biz-a/file.pdf', ?, 'DOCUMENT', 'ACTIVE', 'usr-owner-b', ?)",
                    arrayOf(validSha256, baseUtc),
                    "G14 must reject cross-tenant created_by_user_id"
                )

                // Valid insert (file_size_bytes = 0 allowed for empty valid file, relative path, lowercase sha256)
                sqlite.execSQL(
                    "INSERT INTO attachments VALUES ('att-ok', 'biz-a', 'nota.pdf', 'application/pdf', 2048, 'biz-a/att-ok.pdf', ?, 'DOCUMENT', 'ACTIVE', 'usr-emp-a', ?)",
                    arrayOf<Any?>(validSha256, baseUtc)
                )

                // Immutable fields cannot be updated (including valid storage_path and valid lowercase sha256)
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET file_name = 'hacked.pdf' WHERE id = 'att-ok'",
                    emptyArray(),
                    "G14 must reject changing file_name"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET file_size_bytes = 999 WHERE id = 'att-ok'",
                    emptyArray(),
                    "G14 must reject changing file_size_bytes"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET storage_path = '/abs/path.pdf' WHERE id = 'att-ok'",
                    emptyArray(),
                    "G14 must reject changing storage_path to unsafe path"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET storage_path = 'biz-a/other-valid-path.pdf' WHERE id = 'att-ok'",
                    emptyArray(),
                    "G14 must reject changing storage_path to another valid relative path"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET checksum_sha256 = ? WHERE id = 'att-ok'",
                    arrayOf(otherSha256.uppercase()),
                    "G14 must reject changing checksum_sha256 to uppercase"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET checksum_sha256 = ? WHERE id = 'att-ok'",
                    arrayOf(otherSha256),
                    "G14 must reject replacing checksum_sha256 with another valid lowercase SHA-256"
                )
                assertConstraintBlocks(
                    sqlite,
                    "UPDATE attachments SET storage_path = 'biz-a/other-valid-path.pdf', checksum_sha256 = ?, status = 'MISSING' WHERE id = 'att-ok'",
                    arrayOf(otherSha256),
                    "G14 must reject changing storage_path/checksum_sha256 even alongside a valid status change"
                )

                // Failed metadata mutations must leave original row completely unchanged
                sqlite.query(
                    """
                    SELECT business_id, file_name, mime_type, file_size_bytes, storage_path,
                           checksum_sha256, attachment_type, status, created_by_user_id, created_at
                    FROM attachments WHERE id = 'att-ok'
                    """.trimIndent()
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("biz-a", c.getString(0))
                    assertEquals("nota.pdf", c.getString(1))
                    assertEquals("application/pdf", c.getString(2))
                    assertEquals(2048L, c.getLong(3))
                    assertEquals("biz-a/att-ok.pdf", c.getString(4))
                    assertEquals(validSha256, c.getString(5))
                    assertEquals("DOCUMENT", c.getString(6))
                    assertEquals("ACTIVE", c.getString(7))
                    assertEquals("usr-emp-a", c.getString(8))
                    assertEquals(baseUtc, c.getLong(9))
                }

                // Status update ACTIVE -> MISSING -> DELETED succeeds, DELETE blocked
                sqlite.execSQL("UPDATE attachments SET status = 'MISSING' WHERE id = 'att-ok'")
                sqlite.execSQL("UPDATE attachments SET status = 'DELETED' WHERE id = 'att-ok'")
                sqlite.query("SELECT status, storage_path, checksum_sha256 FROM attachments WHERE id = 'att-ok'").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("DELETED", c.getString(0))
                    assertEquals("biz-a/att-ok.pdf", c.getString(1))
                    assertEquals(validSha256, c.getString(2))
                }
                assertConstraintBlocks(
                    sqlite,
                    "DELETE FROM attachments WHERE id = 'att-ok'",
                    emptyArray(),
                    "G14 must reject DELETE"
                )

                // Verify EXPLAIN QUERY PLAN uses indexes for critical lookups
                fun explainPlan(sql: String, args: Array<Any?>): String {
                    return buildString {
                        sqlite.query("EXPLAIN QUERY PLAN $sql", args).use { c ->
                            while (c.moveToNext()) {
                                append(c.getString(c.getColumnIndexOrThrow("detail"))).append('\n')
                            }
                        }
                    }
                }

                val attPlan = explainPlan(
                    "SELECT * FROM attachments WHERE business_id = ? AND checksum_sha256 = ? AND status = ?",
                    arrayOf("biz-a", validSha256, "ACTIVE")
                )
                assertTrue("Expected ix_attachments_checksum_status in plan: $attPlan", attPlan.contains("ix_attachments_checksum_status"))

                val tplPlan = explainPlan(
                    "SELECT * FROM receipt_templates WHERE business_id = ? AND document_type = ? AND status = 'ACTIVE'",
                    arrayOf("biz-a", "ORDER_RECEIPT")
                )
                assertTrue("Expected index usage on receipt_templates: $tplPlan", tplPlan.contains("USING INDEX"))

                val g6OrderPlan = explainPlan(
                    "SELECT * FROM receipt_documents WHERE business_id = ? AND order_id = ? ORDER BY issued_at DESC",
                    arrayOf("biz-a", "ord-a")
                )
                assertTrue("Expected idx_g6_receipt_documents_order_issued in plan: $g6OrderPlan", g6OrderPlan.contains("idx_g6_receipt_documents_order_issued"))

                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }
}

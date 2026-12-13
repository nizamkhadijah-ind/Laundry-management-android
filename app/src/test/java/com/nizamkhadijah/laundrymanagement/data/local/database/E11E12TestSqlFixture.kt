package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity

/**
 * Test-only SQL seeding/trigger-verification fixture for M3-B1 schema & SQLite trigger tests.
 *
 * Lives strictly under `app/src/test` so production code (`app/src/main`) retains zero DAO
 * compatibility bridges or unvalidated write methods for E11 (`perfume_partner_profiles`) or
 * E12 (`partner_program_rules`).
 */
internal object E11E12TestSqlFixture {

    fun insertProfileSql(db: SupportSQLiteDatabase, entity: PerfumePartnerProfileEntity) {
        db.execSQL(
            """
            INSERT INTO perfume_partner_profiles (
                id, business_id, partner_code, partner_status,
                joined_at, activated_at, terminated_at, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                entity.id,
                entity.businessId,
                entity.partnerCode,
                entity.partnerStatus,
                entity.joinedAt,
                entity.activatedAt,
                entity.terminatedAt,
                entity.createdAt,
                entity.updatedAt
            )
        )
    }

    fun updateProfileSql(db: SupportSQLiteDatabase, entity: PerfumePartnerProfileEntity): Int {
        val sql = """
            UPDATE perfume_partner_profiles
            SET partner_code = ?,
                partner_status = ?,
                joined_at = ?,
                activated_at = ?,
                terminated_at = ?,
                created_at = ?,
                updated_at = ?
            WHERE id = ? AND business_id = ?
        """.trimIndent()
        return db.compileStatement(sql).use { stmt ->
            stmt.bindString(1, entity.partnerCode)
            stmt.bindString(2, entity.partnerStatus)
            bindNullableLong(stmt, 3, entity.joinedAt)
            bindNullableLong(stmt, 4, entity.activatedAt)
            bindNullableLong(stmt, 5, entity.terminatedAt)
            stmt.bindLong(6, entity.createdAt)
            stmt.bindLong(7, entity.updatedAt)
            stmt.bindString(8, entity.id)
            stmt.bindString(9, entity.businessId)
            stmt.executeUpdateDelete()
        }
    }

    fun insertRuleSql(db: SupportSQLiteDatabase, entity: PartnerProgramRuleEntity) {
        db.execSQL(
            """
            INSERT INTO partner_program_rules (
                id, business_id, central_rule_id, rule_version, rule_type,
                rule_config, effective_from, effective_until, synced_at, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                entity.id,
                entity.businessId,
                entity.centralRuleId,
                entity.ruleVersion,
                entity.ruleType,
                entity.ruleConfig,
                entity.effectiveFrom,
                entity.effectiveUntil,
                entity.syncedAt,
                entity.createdAt
            )
        )
    }

    fun updateRuleEffectiveUntilSql(
        db: SupportSQLiteDatabase,
        businessId: String,
        id: String,
        effectiveUntil: Long?,
        syncedAt: Long?
    ): Int {
        val sql = """
            UPDATE partner_program_rules
            SET effective_until = ?,
                synced_at = ?
            WHERE business_id = ?
              AND id = ?
        """.trimIndent()
        return db.compileStatement(sql).use { stmt ->
            bindNullableLong(stmt, 1, effectiveUntil)
            bindNullableLong(stmt, 2, syncedAt)
            stmt.bindString(3, businessId)
            stmt.bindString(4, id)
            stmt.executeUpdateDelete()
        }
    }

    private fun bindNullableLong(
        stmt: androidx.sqlite.db.SupportSQLiteStatement,
        index: Int,
        value: Long?
    ) {
        if (value == null) {
            stmt.bindNull(index)
        } else {
            stmt.bindLong(index, value)
        }
    }
}

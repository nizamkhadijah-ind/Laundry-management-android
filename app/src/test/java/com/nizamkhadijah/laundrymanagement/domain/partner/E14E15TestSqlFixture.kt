package com.nizamkhadijah.laundrymanagement.domain.partner

import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity

/**
 * Test-only SQLite seeding helpers for E14/E15 schema and adversarial state tests.
 * Never ship SQL bypass helpers in `app/src/main`.
 */
object E14E15TestSqlFixture {

    fun insertCreditTransactionSql(
        db: SupportSQLiteDatabase,
        entity: PartnerCreditTransactionEntity
    ) {
        db.execSQL(
            """
            INSERT INTO partner_credit_transactions (
                id, business_id, partner_profile_id, credit_lot_id,
                transaction_type, direction, credits, source_order_id,
                reference_transaction_id, central_approval_id, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                entity.id,
                entity.businessId,
                entity.partnerProfileId,
                entity.creditLotId,
                entity.transactionType,
                entity.direction,
                entity.credits,
                entity.sourceOrderId,
                entity.referenceTransactionId,
                entity.centralApprovalId,
                entity.createdAt
            )
        )
    }

    fun insertCreditUsageAllocationSql(
        db: SupportSQLiteDatabase,
        entity: PartnerCreditUsageAllocationEntity
    ) {
        db.execSQL(
            """
            INSERT INTO partner_credit_usage_allocations (
                id, business_id, credit_transaction_id, credit_lot_id,
                order_id, credits_used, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                entity.id,
                entity.businessId,
                entity.creditTransactionId,
                entity.creditLotId,
                entity.orderId,
                entity.creditsUsed,
                entity.createdAt
            )
        )
    }
}

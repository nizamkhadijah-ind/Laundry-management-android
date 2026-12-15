package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

internal object DomainDDatabaseContract {

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = "ux_financial_accounts_default_active",
            tableName = "financial_accounts",
            createSql = "CREATE UNIQUE INDEX `ux_financial_accounts_default_active` ON `financial_accounts` (`business_id`) WHERE `is_default` = 1 AND `status` = 'ACTIVE'"
        ),
        ManagedPartialIndexSpec(
            name = "ux_financial_transactions_payment",
            tableName = "financial_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_financial_transactions_payment` ON `financial_transactions` (`business_id`, `payment_id`) WHERE `payment_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_financial_transactions_expense_allocation",
            tableName = "financial_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_financial_transactions_expense_allocation` ON `financial_transactions` (`business_id`, `expense_payment_allocation_id`) WHERE `expense_payment_allocation_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_financial_transactions_refund",
            tableName = "financial_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_financial_transactions_refund` ON `financial_transactions` (`business_id`, `refund_id`) WHERE `refund_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_financial_transactions_transfer",
            tableName = "financial_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_financial_transactions_transfer` ON `financial_transactions` (`business_id`, `account_transfer_id`) WHERE `account_transfer_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_financial_transactions_adjustment",
            tableName = "financial_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_financial_transactions_adjustment` ON `financial_transactions` (`business_id`, `account_adjustment_id`) WHERE `account_adjustment_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_financial_transactions_owner_funding",
            tableName = "financial_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_financial_transactions_owner_funding` ON `financial_transactions` (`business_id`, `owner_funding_transaction_id`) WHERE `owner_funding_transaction_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_cash_counts_adjustment",
            tableName = "cash_counts",
            createSql = "CREATE UNIQUE INDEX `ux_cash_counts_adjustment` ON `cash_counts` (`business_id`, `account_adjustment_id`) WHERE `account_adjustment_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_d16_topup_payment_deposit",
            tableName = "customer_deposit_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_d16_topup_payment_deposit` ON `customer_deposit_transactions` (`business_id`, `source_payment_id`, `deposit_id`) WHERE `transaction_type` = 'TOP_UP'"
        ),
        ManagedPartialIndexSpec(
            name = "ux_d19_topup_payment_credit",
            tableName = "customer_credit_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_d19_topup_payment_credit` ON `customer_credit_transactions` (`business_id`, `source_payment_id`, `credit_id`) WHERE `transaction_type` = 'TOP_UP'"
        ),
        ManagedPartialIndexSpec(
            name = "ux_d16_reversal_once",
            tableName = "customer_deposit_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_d16_reversal_once` ON `customer_deposit_transactions` (`business_id`, `reference_transaction_id`) WHERE `transaction_type` = 'REVERSAL'"
        ),
        ManagedPartialIndexSpec(
            name = "ux_d19_reversal_once",
            tableName = "customer_credit_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_d19_reversal_once` ON `customer_credit_transactions` (`business_id`, `reference_transaction_id`) WHERE `transaction_type` = 'REVERSAL'"
        )
    )

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> =
        DomainDCanonicalTriggersPart1.specs +
            DomainDCanonicalTriggersPart2.specs +
            DomainDValidationTriggers.specs

    init {
        val duplicateTriggers = canonicalTriggerSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(duplicateTriggers.isEmpty()) {
            "Duplicate Domain D trigger names detected: ${duplicateTriggers.keys}"
        }
        val duplicateIndexes = canonicalPartialIndexSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(duplicateIndexes.isEmpty()) {
            "Duplicate Domain D partial index names detected: ${duplicateIndexes.keys}"
        }
    }

    fun execCreateTablesAndIndexes11To12(db: SupportSQLiteDatabase) {
        DomainDTableDdl.execCreateTablesAndIndexes11To12(db)
    }

    fun seedMinimumAccountsAndMethods11To12(
        db: SupportSQLiteDatabase,
        nowUtcMillis: Long = System.currentTimeMillis()
    ) {
        val businesses = mutableListOf<Triple<String, Long, Long>>()
        db.query(
            "SELECT `id`, `created_at`, `updated_at` FROM `businesses` ORDER BY `created_at` ASC, `id` ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                businesses += Triple(
                    cursor.getString(0),
                    cursor.getLong(1),
                    cursor.getLong(2)
                )
            }
        }
        if (businesses.isEmpty()) return

        for ((businessId, bizCreatedAt, bizUpdatedAt) in businesses) {
            val seedTimestamp = maxOf(nowUtcMillis, bizCreatedAt, bizUpdatedAt, 1L)

            val existingCashMainId = db.query(
                """
                SELECT `id` FROM `financial_accounts`
                WHERE `business_id` = ? AND `account_code` = 'CASH_MAIN'
                LIMIT 1
                """.trimIndent(),
                arrayOf(businessId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

            val cashMainAccountId = if (existingCashMainId != null) {
                existingCashMainId
            } else {
                val hasActiveDefault = db.query(
                    """
                    SELECT 1 FROM `financial_accounts`
                    WHERE `business_id` = ? AND `is_default` = 1 AND `status` = 'ACTIVE'
                    LIMIT 1
                    """.trimIndent(),
                    arrayOf(businessId)
                ).use { cursor -> cursor.moveToFirst() }
                val isDefault = if (hasActiveDefault) 0 else 1
                val newAccountId = UUID.randomUUID().toString()
                db.execSQL(
                    """
                    INSERT INTO `financial_accounts` (
                        `id`, `business_id`, `account_code`, `account_name`, `account_type`,
                        `provider_name`, `account_number_masked`, `opening_balance`,
                        `is_default`, `status`, `created_at`, `updated_at`
                    ) VALUES (?, ?, 'CASH_MAIN', 'Kas Utama', 'CASH', NULL, NULL, 0, ?, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        newAccountId,
                        businessId,
                        isDefault,
                        seedTimestamp,
                        seedTimestamp
                    )
                )
                newAccountId
            }

            val hasCashMethod = db.query(
                """
                SELECT 1 FROM `payment_methods`
                WHERE `business_id` = ? AND `method_code` = 'CASH'
                LIMIT 1
                """.trimIndent(),
                arrayOf(businessId)
            ).use { cursor -> cursor.moveToFirst() }

            if (!hasCashMethod) {
                db.execSQL(
                    """
                    INSERT INTO `payment_methods` (
                        `id`, `business_id`, `method_code`, `method_name`, `method_type`,
                        `requires_manual_confirmation`, `default_account_id`, `status`,
                        `created_at`, `updated_at`
                    ) VALUES (?, ?, 'CASH', 'Tunai', 'CASH', 0, ?, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        UUID.randomUUID().toString(),
                        businessId,
                        cashMainAccountId,
                        seedTimestamp,
                        seedTimestamp
                    )
                )
            }
        }
    }
}

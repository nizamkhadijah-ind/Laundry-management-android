package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase

internal object DomainDTableDdl {

    fun execCreateTablesAndIndexes11To12(db: SupportSQLiteDatabase) {
        // D1: financial_accounts (ux_financial_accounts_default_active installed as partial index afterwards)
        db.execSQL(
            """
            CREATE TABLE `financial_accounts` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `account_code` TEXT NOT NULL,
                `account_name` TEXT NOT NULL,
                `account_type` TEXT NOT NULL,
                `provider_name` TEXT,
                `account_number_masked` TEXT,
                `opening_balance` INTEGER NOT NULL,
                `is_default` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d1_financial_accounts_business_id_id` ON `financial_accounts` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d1_financial_accounts_account_code` ON `financial_accounts` (`business_id`, `account_code`)"
        )

        // D2: payment_methods
        db.execSQL(
            """
            CREATE TABLE `payment_methods` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `method_code` TEXT NOT NULL,
                `method_name` TEXT NOT NULL,
                `method_type` TEXT NOT NULL,
                `requires_manual_confirmation` INTEGER NOT NULL,
                `default_account_id` TEXT,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `default_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d2_payment_methods_business_id_id` ON `payment_methods` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d2_payment_methods_method_code` ON `payment_methods` (`business_id`, `method_code`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d2_payment_methods_default_account` ON `payment_methods` (`business_id`, `default_account_id`)"
        )

        // D3A: payment_settlements
        db.execSQL(
            """
            CREATE TABLE `payment_settlements` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `settlement_number` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `settlement_status` TEXT NOT NULL,
                `created_by_user_id` TEXT NOT NULL,
                `completed_by_user_id` TEXT,
                `completed_at` INTEGER,
                `notes` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `completed_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d3a_payment_settlements_business_id_id` ON `payment_settlements` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d3a_payment_settlements_settlement_number` ON `payment_settlements` (`business_id`, `settlement_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d3a_payment_settlements_idempotency_key` ON `payment_settlements` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3a_payment_settlements_created_by` ON `payment_settlements` (`business_id`, `created_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3a_payment_settlements_completed_by` ON `payment_settlements` (`business_id`, `completed_by_user_id`)"
        )

        // D3: payments
        db.execSQL(
            """
            CREATE TABLE `payments` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `payment_number` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `settlement_id` TEXT NOT NULL,
                `payer_customer_id` TEXT,
                `payment_method_id` TEXT NOT NULL,
                `financial_account_id` TEXT NOT NULL,
                `payer_name` TEXT,
                `payer_type` TEXT NOT NULL,
                `received_amount` INTEGER NOT NULL,
                `change_amount` INTEGER NOT NULL,
                `net_received_amount` INTEGER NOT NULL,
                `payment_status` TEXT NOT NULL,
                `reference_number` TEXT,
                `confirmed_by_user_id` TEXT,
                `confirmed_at` INTEGER,
                `received_by_user_id` TEXT NOT NULL,
                `received_at` INTEGER NOT NULL,
                `notes` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `settlement_id`) REFERENCES `payment_settlements`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `payer_customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `payment_method_id`) REFERENCES `payment_methods`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `financial_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `confirmed_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `received_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d3_payments_business_id_id` ON `payments` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d3_payments_payment_number` ON `payments` (`business_id`, `payment_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d3_payments_idempotency_key` ON `payments` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3_payments_settlement` ON `payments` (`business_id`, `settlement_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3_payments_payer_customer` ON `payments` (`business_id`, `payer_customer_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3_payments_payment_method` ON `payments` (`business_id`, `payment_method_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3_payments_financial_account` ON `payments` (`business_id`, `financial_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3_payments_confirmed_by` ON `payments` (`business_id`, `confirmed_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d3_payments_received_by` ON `payments` (`business_id`, `received_by_user_id`)"
        )

        // D9: expense_categories
        db.execSQL(
            """
            CREATE TABLE `expense_categories` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `category_code` TEXT NOT NULL,
                `category_name` TEXT NOT NULL,
                `description` TEXT,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d9_expense_categories_business_id_id` ON `expense_categories` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d9_expense_categories_category_code` ON `expense_categories` (`business_id`, `category_code`)"
        )

        // D10: expenses
        db.execSQL(
            """
            CREATE TABLE `expenses` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `expense_number` TEXT NOT NULL,
                `category_id` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `total_amount` INTEGER NOT NULL,
                `expense_date` INTEGER NOT NULL,
                `due_date` INTEGER,
                `payment_status` TEXT NOT NULL,
                `created_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `category_id`) REFERENCES `expense_categories`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d10_expenses_business_id_id` ON `expenses` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d10_expenses_expense_number` ON `expenses` (`business_id`, `expense_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d10_expenses_category` ON `expenses` (`business_id`, `category_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d10_expenses_created_by` ON `expenses` (`business_id`, `created_by_user_id`)"
        )

        // D11: expense_payment_allocations
        db.execSQL(
            """
            CREATE TABLE `expense_payment_allocations` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `expense_id` TEXT NOT NULL,
                `financial_account_id` TEXT NOT NULL,
                `payment_method_id` TEXT NOT NULL,
                `paid_amount` INTEGER NOT NULL,
                `payment_reference` TEXT,
                `paid_by_user_id` TEXT NOT NULL,
                `paid_at` INTEGER NOT NULL,
                `payment_status` TEXT NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `expense_id`) REFERENCES `expenses`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `financial_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `payment_method_id`) REFERENCES `payment_methods`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `paid_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d11_expense_payment_allocations_business_id_id` ON `expense_payment_allocations` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d11_expense_payment_allocations_expense` ON `expense_payment_allocations` (`business_id`, `expense_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d11_expense_payment_allocations_account` ON `expense_payment_allocations` (`business_id`, `financial_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d11_expense_payment_allocations_method` ON `expense_payment_allocations` (`business_id`, `payment_method_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d11_expense_payment_allocations_paid_by` ON `expense_payment_allocations` (`business_id`, `paid_by_user_id`)"
        )

        // D15: customer_deposits
        db.execSQL(
            """
            CREATE TABLE `customer_deposits` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `deposit_number` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d15_customer_deposits_business_id_id` ON `customer_deposits` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d15_customer_deposits_deposit_number` ON `customer_deposits` (`business_id`, `deposit_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d15_customer_deposits_customer` ON `customer_deposits` (`business_id`, `customer_id`)"
        )

        // D17: customer_deposit_transfers (created before D16 because D16 references D17)
        db.execSQL(
            """
            CREATE TABLE `customer_deposit_transfers` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `transfer_number` TEXT NOT NULL,
                `source_deposit_id` TEXT NOT NULL,
                `destination_deposit_id` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `reason` TEXT NOT NULL,
                `transfer_status` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `approved_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `source_deposit_id`) REFERENCES `customer_deposits`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `destination_deposit_id`) REFERENCES `customer_deposits`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d17_customer_deposit_transfers_business_id_id` ON `customer_deposit_transfers` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d17_customer_deposit_transfers_transfer_number` ON `customer_deposit_transfers` (`business_id`, `transfer_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d17_customer_deposit_transfers_idempotency_key` ON `customer_deposit_transfers` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d17_customer_deposit_transfers_source` ON `customer_deposit_transfers` (`business_id`, `source_deposit_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d17_customer_deposit_transfers_destination` ON `customer_deposit_transfers` (`business_id`, `destination_deposit_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d17_customer_deposit_transfers_approved_by` ON `customer_deposit_transfers` (`business_id`, `approved_by_user_id`)"
        )

        // D16: customer_deposit_transactions (partial indexes ux_d16_topup_payment_deposit & ux_d16_reversal_once installed afterwards)
        db.execSQL(
            """
            CREATE TABLE `customer_deposit_transactions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `deposit_id` TEXT NOT NULL,
                `transaction_type` TEXT NOT NULL,
                `direction` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `source_payment_id` TEXT,
                `source_order_id` TEXT,
                `reference_transaction_id` TEXT,
                `settlement_id` TEXT,
                `deposit_transfer_id` TEXT,
                `reason` TEXT,
                `created_by_user_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `deposit_id`) REFERENCES `customer_deposits`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `source_payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `source_order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `reference_transaction_id`) REFERENCES `customer_deposit_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `settlement_id`) REFERENCES `payment_settlements`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `deposit_transfer_id`) REFERENCES `customer_deposit_transfers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d16_customer_deposit_transactions_business_id_id` ON `customer_deposit_transactions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `ix_deposit_ledger_time` ON `customer_deposit_transactions` (`business_id`, `deposit_id`, `created_at`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d16_source_order` ON `customer_deposit_transactions` (`business_id`, `source_order_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d16_settlement` ON `customer_deposit_transactions` (`business_id`, `settlement_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d16_deposit_transfer` ON `customer_deposit_transactions` (`business_id`, `deposit_transfer_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d16_created_by` ON `customer_deposit_transactions` (`business_id`, `created_by_user_id`)"
        )

        // D18: customer_credits
        db.execSQL(
            """
            CREATE TABLE `customer_credits` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `credit_number` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d18_customer_credits_business_id_id` ON `customer_credits` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d18_customer_credits_credit_number` ON `customer_credits` (`business_id`, `credit_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d18_customer_credits_customer` ON `customer_credits` (`business_id`, `customer_id`)"
        )

        // D19A: customer_credit_transfers (created before D19 because D19 references D19A)
        db.execSQL(
            """
            CREATE TABLE `customer_credit_transfers` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `transfer_number` TEXT NOT NULL,
                `source_credit_id` TEXT NOT NULL,
                `destination_credit_id` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `reason` TEXT NOT NULL,
                `transfer_status` TEXT NOT NULL,
                `requested_by_user_id` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `completed_at` INTEGER,
                `idempotency_key` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `source_credit_id`) REFERENCES `customer_credits`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `destination_credit_id`) REFERENCES `customer_credits`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `requested_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d19a_customer_credit_transfers_business_id_id` ON `customer_credit_transfers` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d19a_customer_credit_transfers_transfer_number` ON `customer_credit_transfers` (`business_id`, `transfer_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d19a_customer_credit_transfers_idempotency_key` ON `customer_credit_transfers` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19a_customer_credit_transfers_source` ON `customer_credit_transfers` (`business_id`, `source_credit_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19a_customer_credit_transfers_destination` ON `customer_credit_transfers` (`business_id`, `destination_credit_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19a_customer_credit_transfers_requested_by` ON `customer_credit_transfers` (`business_id`, `requested_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19a_customer_credit_transfers_approved_by` ON `customer_credit_transfers` (`business_id`, `approved_by_user_id`)"
        )

        // D19: customer_credit_transactions (partial indexes ux_d19_topup_payment_credit & ux_d19_reversal_once installed afterwards)
        db.execSQL(
            """
            CREATE TABLE `customer_credit_transactions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `credit_id` TEXT NOT NULL,
                `transaction_type` TEXT NOT NULL,
                `direction` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `source_payment_id` TEXT,
                `source_order_id` TEXT,
                `reference_transaction_id` TEXT,
                `settlement_id` TEXT,
                `credit_transfer_id` TEXT,
                `reason` TEXT,
                `created_by_user_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `credit_id`) REFERENCES `customer_credits`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `source_payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `source_order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `reference_transaction_id`) REFERENCES `customer_credit_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `settlement_id`) REFERENCES `payment_settlements`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `credit_transfer_id`) REFERENCES `customer_credit_transfers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d19_customer_credit_transactions_business_id_id` ON `customer_credit_transactions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `ix_credit_ledger_time` ON `customer_credit_transactions` (`business_id`, `credit_id`, `created_at`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19_source_order` ON `customer_credit_transactions` (`business_id`, `source_order_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19_settlement` ON `customer_credit_transactions` (`business_id`, `settlement_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19_credit_transfer` ON `customer_credit_transactions` (`business_id`, `credit_transfer_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d19_created_by` ON `customer_credit_transactions` (`business_id`, `created_by_user_id`)"
        )

        // D8A: account_adjustments
        db.execSQL(
            """
            CREATE TABLE `account_adjustments` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `adjustment_number` TEXT NOT NULL,
                `financial_account_id` TEXT NOT NULL,
                `direction` TEXT NOT NULL,
                `adjustment_category` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `reason` TEXT NOT NULL,
                `evidence_reference` TEXT,
                `adjustment_status` TEXT NOT NULL,
                `requested_by_user_id` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `approved_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `financial_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `requested_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d8a_account_adjustments_business_id_id` ON `account_adjustments` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d8a_account_adjustments_adjustment_number` ON `account_adjustments` (`business_id`, `adjustment_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d8a_account_adjustments_account` ON `account_adjustments` (`business_id`, `financial_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d8a_account_adjustments_requested_by` ON `account_adjustments` (`business_id`, `requested_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d8a_account_adjustments_approved_by` ON `account_adjustments` (`business_id`, `approved_by_user_id`)"
        )

        // D21: account_transfers
        db.execSQL(
            """
            CREATE TABLE `account_transfers` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `transfer_number` TEXT NOT NULL,
                `from_account_id` TEXT NOT NULL,
                `to_account_id` TEXT NOT NULL,
                `transfer_amount` INTEGER NOT NULL,
                `transfer_fee` INTEGER NOT NULL DEFAULT 0,
                `transfer_status` TEXT NOT NULL,
                `transfer_reference` TEXT,
                `transfer_reason` TEXT,
                `transferred_by` TEXT NOT NULL,
                `completed_at` INTEGER,
                `idempotency_key` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `from_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `to_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `transferred_by`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d21_account_transfers_business_id_id` ON `account_transfers` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d21_account_transfers_transfer_number` ON `account_transfers` (`business_id`, `transfer_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d21_account_transfers_idempotency_key` ON `account_transfers` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d21_account_transfers_from_account` ON `account_transfers` (`business_id`, `from_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d21_account_transfers_to_account` ON `account_transfers` (`business_id`, `to_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d21_account_transfers_transferred_by` ON `account_transfers` (`business_id`, `transferred_by`)"
        )

        // D22: owner_funding_transactions
        db.execSQL(
            """
            CREATE TABLE `owner_funding_transactions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `transaction_number` TEXT NOT NULL,
                `owner_user_id` TEXT NOT NULL,
                `financial_account_id` TEXT NOT NULL,
                `owner_transaction_type` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `transaction_date` INTEGER NOT NULL,
                `description` TEXT NOT NULL,
                `evidence_reference` TEXT,
                `transaction_status` TEXT NOT NULL,
                `requested_by_user_id` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `approved_at` INTEGER,
                `idempotency_key` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `owner_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `financial_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `requested_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d22_owner_funding_business_id_id` ON `owner_funding_transactions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d22_owner_funding_transaction_number` ON `owner_funding_transactions` (`business_id`, `transaction_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d22_owner_funding_idempotency_key` ON `owner_funding_transactions` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d22_owner_funding_owner_user` ON `owner_funding_transactions` (`business_id`, `owner_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d22_owner_funding_financial_account` ON `owner_funding_transactions` (`business_id`, `financial_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d22_owner_funding_requested_by` ON `owner_funding_transactions` (`business_id`, `requested_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d22_owner_funding_approved_by` ON `owner_funding_transactions` (`business_id`, `approved_by_user_id`)"
        )

        // D23: cash_counts (ux_cash_counts_adjustment installed as partial index afterwards)
        db.execSQL(
            """
            CREATE TABLE `cash_counts` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `cash_count_number` TEXT NOT NULL,
                `financial_account_id` TEXT NOT NULL,
                `ledger_balance_snapshot` INTEGER NOT NULL,
                `physical_amount` INTEGER NOT NULL,
                `variance_amount` INTEGER NOT NULL,
                `counted_by_user_id` TEXT NOT NULL,
                `counted_at` INTEGER NOT NULL,
                `reason` TEXT NOT NULL,
                `evidence_reference` TEXT,
                `count_status` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `approved_at` INTEGER,
                `account_adjustment_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `financial_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `counted_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `account_adjustment_id`) REFERENCES `account_adjustments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d23_cash_counts_business_id_id` ON `cash_counts` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d23_cash_counts_cash_count_number` ON `cash_counts` (`business_id`, `cash_count_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d23_cash_counts_financial_account` ON `cash_counts` (`business_id`, `financial_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d23_cash_counts_counted_by` ON `cash_counts` (`business_id`, `counted_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d23_cash_counts_approved_by` ON `cash_counts` (`business_id`, `approved_by_user_id`)"
        )

        // D12: refunds
        db.execSQL(
            """
            CREATE TABLE `refunds` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `refund_number` TEXT NOT NULL,
                `payment_id` TEXT NOT NULL,
                `order_id` TEXT,
                `refund_amount` INTEGER NOT NULL,
                `refund_method_id` TEXT NOT NULL,
                `refund_account_id` TEXT NOT NULL,
                `reason` TEXT NOT NULL,
                `refund_status` TEXT NOT NULL,
                `requested_by_user_id` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `paid_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `refund_method_id`) REFERENCES `payment_methods`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `refund_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `requested_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d12_refunds_business_id_id` ON `refunds` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d12_refunds_refund_number` ON `refunds` (`business_id`, `refund_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d12_refunds_payment` ON `refunds` (`business_id`, `payment_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d12_refunds_order` ON `refunds` (`business_id`, `order_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d12_refunds_method` ON `refunds` (`business_id`, `refund_method_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d12_refunds_account` ON `refunds` (`business_id`, `refund_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d12_refunds_requested_by` ON `refunds` (`business_id`, `requested_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d12_refunds_approved_by` ON `refunds` (`business_id`, `approved_by_user_id`)"
        )

        // D4: payment_order_allocations
        db.execSQL(
            """
            CREATE TABLE `payment_order_allocations` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `payment_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `allocated_amount` INTEGER NOT NULL,
                `allocation_status` TEXT NOT NULL DEFAULT 'CONFIRMED',
                `approval_required` INTEGER NOT NULL DEFAULT 0,
                `requested_by_user_id` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `approved_at` INTEGER,
                `approval_reason` TEXT,
                `reversal_reason` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `requested_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d4_payment_order_allocations_business_id_id` ON `payment_order_allocations` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d4_payment_order_allocations_payment_order` ON `payment_order_allocations` (`business_id`, `payment_id`, `order_id`)"
        )
        db.execSQL(
            "CREATE INDEX `ix_payment_allocations_payment` ON `payment_order_allocations` (`business_id`, `payment_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d4_payment_order_allocations_order` ON `payment_order_allocations` (`business_id`, `order_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d4_payment_order_allocations_requested_by` ON `payment_order_allocations` (`business_id`, `requested_by_user_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d4_payment_order_allocations_approved_by` ON `payment_order_allocations` (`business_id`, `approved_by_user_id`)"
        )

        // D5: payment_deposit_allocations
        db.execSQL(
            """
            CREATE TABLE `payment_deposit_allocations` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `payment_id` TEXT NOT NULL,
                `deposit_transaction_id` TEXT NOT NULL,
                `allocated_amount` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `deposit_transaction_id`) REFERENCES `customer_deposit_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d5_payment_deposit_allocations_business_id_id` ON `payment_deposit_allocations` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d5_payment_deposit_allocations_payment_deposit_tx` ON `payment_deposit_allocations` (`business_id`, `payment_id`, `deposit_transaction_id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d5_deposit_transaction_once` ON `payment_deposit_allocations` (`business_id`, `deposit_transaction_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d5_payment_deposit_allocations_payment` ON `payment_deposit_allocations` (`business_id`, `payment_id`)"
        )

        // D6: payment_credit_allocations
        db.execSQL(
            """
            CREATE TABLE `payment_credit_allocations` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `payment_id` TEXT NOT NULL,
                `credit_transaction_id` TEXT NOT NULL,
                `allocated_amount` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `credit_transaction_id`) REFERENCES `customer_credit_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d6_payment_credit_allocations_business_id_id` ON `payment_credit_allocations` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d6_payment_credit_allocations_payment_credit_tx` ON `payment_credit_allocations` (`business_id`, `payment_id`, `credit_transaction_id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d6_credit_transaction_once` ON `payment_credit_allocations` (`business_id`, `credit_transaction_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d6_payment_credit_allocations_payment` ON `payment_credit_allocations` (`business_id`, `payment_id`)"
        )

        // D13: receivables
        db.execSQL(
            """
            CREATE TABLE `receivables` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `order_id` TEXT,
                `receivable_number` TEXT NOT NULL,
                `original_amount` INTEGER NOT NULL,
                `outstanding_amount` INTEGER NOT NULL,
                `due_date` INTEGER,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d13_receivables_business_id_id` ON `receivables` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d13_receivables_receivable_number` ON `receivables` (`business_id`, `receivable_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d13_receivables_customer` ON `receivables` (`business_id`, `customer_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d13_receivables_order` ON `receivables` (`business_id`, `order_id`)"
        )

        // D14: receivable_write_offs
        db.execSQL(
            """
            CREATE TABLE `receivable_write_offs` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `receivable_id` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `reason` TEXT NOT NULL,
                `approved_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `receivable_id`) REFERENCES `receivables`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d14_receivable_write_offs_business_id_id` ON `receivable_write_offs` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d14_receivable_write_offs_receivable` ON `receivable_write_offs` (`business_id`, `receivable_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_d14_receivable_write_offs_approved_by` ON `receivable_write_offs` (`business_id`, `approved_by_user_id`)"
        )

        // D7: financial_transactions (D20 supplier_payment_id reserved nullable, no D20 FK; 6 partial indexes installed afterwards)
        db.execSQL(
            """
            CREATE TABLE `financial_transactions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `transaction_type` TEXT NOT NULL,
                `payment_id` TEXT,
                `expense_payment_allocation_id` TEXT,
                `refund_id` TEXT,
                `supplier_payment_id` TEXT,
                `account_transfer_id` TEXT,
                `account_adjustment_id` TEXT,
                `owner_funding_transaction_id` TEXT,
                `amount` INTEGER NOT NULL,
                `direction` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `expense_payment_allocation_id`) REFERENCES `expense_payment_allocations`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `refund_id`) REFERENCES `refunds`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `account_transfer_id`) REFERENCES `account_transfers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `account_adjustment_id`) REFERENCES `account_adjustments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `owner_funding_transaction_id`) REFERENCES `owner_funding_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d7_financial_transactions_business_id_id` ON `financial_transactions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d7_financial_transactions_idempotency_key` ON `financial_transactions` (`business_id`, `idempotency_key`)"
        )

        // D8: account_transactions
        db.execSQL(
            """
            CREATE TABLE `account_transactions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `financial_transaction_id` TEXT NOT NULL,
                `financial_account_id` TEXT NOT NULL,
                `direction` TEXT NOT NULL,
                `amount` INTEGER NOT NULL,
                `balance_after` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `financial_transaction_id`) REFERENCES `financial_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `financial_account_id`) REFERENCES `financial_accounts`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d8_account_transactions_business_id_id` ON `account_transactions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_d8_account_transactions_ft_account` ON `account_transactions` (`business_id`, `financial_transaction_id`, `financial_account_id`)"
        )
        db.execSQL(
            "CREATE INDEX `ix_account_transactions_account_time` ON `account_transactions` (`business_id`, `financial_account_id`, `created_at`)"
        )
    }
}

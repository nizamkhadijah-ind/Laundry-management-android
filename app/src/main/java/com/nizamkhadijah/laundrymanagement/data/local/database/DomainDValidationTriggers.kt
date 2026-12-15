package com.nizamkhadijah.laundrymanagement.data.local.database

internal object DomainDValidationTriggers {

    private fun isBlankSql(expr: String): String =
        "trim(replace(replace(replace($expr, char(9), ' '), char(10), ' '), char(13), ' ')) = ''"

    private fun isNonNegIntSql(expr: String): String =
        "typeof($expr) = 'integer' AND $expr >= 0"

    private fun isPosIntSql(expr: String): String =
        "typeof($expr) = 'integer' AND $expr > 0"

    val specs: List<ManagedTriggerSpec> = listOf(
        // D1: financial_accounts
        ManagedTriggerSpec(
            name = "trg_d1_financial_accounts_validate_insert",
            tableName = "financial_accounts",
            createSql = """
                CREATE TRIGGER `trg_d1_financial_accounts_validate_insert`
                BEFORE INSERT ON `financial_accounts`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`account_code`")}
                    OR ${isBlankSql("NEW.`account_name`")}
                    THEN RAISE(ABORT, 'D1 id, account_code, and account_name must not be blank') END;
                  SELECT CASE WHEN NEW.`account_type` NOT IN ('CASH', 'BANK', 'EWALLET', 'PETTY_CASH', 'OTHER')
                    OR NOT (${isNonNegIntSql("NEW.`opening_balance`")})
                    OR NEW.`is_default` NOT IN (0, 1)
                    OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D1 financial_accounts attributes') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'D1 invalid financial_accounts timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d1_financial_accounts_validate_update",
            tableName = "financial_accounts",
            createSql = """
                CREATE TRIGGER `trg_d1_financial_accounts_validate_update`
                BEFORE UPDATE ON `financial_accounts`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D1 financial_accounts identity and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`account_code`")}
                    OR ${isBlankSql("NEW.`account_name`")}
                    THEN RAISE(ABORT, 'D1 account_code and account_name must not be blank') END;
                  SELECT CASE WHEN NEW.`account_type` NOT IN ('CASH', 'BANK', 'EWALLET', 'PETTY_CASH', 'OTHER')
                    OR NOT (${isNonNegIntSql("NEW.`opening_balance`")})
                    OR NEW.`is_default` NOT IN (0, 1)
                    OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D1 financial_accounts attributes') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'D1 invalid updated_at') END;
                END
            """.trimIndent()
        ),

        // D2: payment_methods
        ManagedTriggerSpec(
            name = "trg_d2_payment_methods_validate_insert",
            tableName = "payment_methods",
            createSql = """
                CREATE TRIGGER `trg_d2_payment_methods_validate_insert`
                BEFORE INSERT ON `payment_methods`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`method_code`")}
                    OR ${isBlankSql("NEW.`method_name`")}
                    THEN RAISE(ABORT, 'D2 id, method_code, and method_name must not be blank') END;
                  SELECT CASE WHEN NEW.`method_type` NOT IN ('CASH', 'TRANSFER', 'QRIS', 'EWALLET', 'CARD', 'OTHER')
                    OR NEW.`requires_manual_confirmation` NOT IN (0, 1)
                    OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D2 payment_methods attributes') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'D2 invalid payment_methods timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d2_payment_methods_validate_update",
            tableName = "payment_methods",
            createSql = """
                CREATE TRIGGER `trg_d2_payment_methods_validate_update`
                BEFORE UPDATE ON `payment_methods`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D2 payment_methods identity and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`method_code`")}
                    OR ${isBlankSql("NEW.`method_name`")}
                    THEN RAISE(ABORT, 'D2 method_code and method_name must not be blank') END;
                  SELECT CASE WHEN NEW.`method_type` NOT IN ('CASH', 'TRANSFER', 'QRIS', 'EWALLET', 'CARD', 'OTHER')
                    OR NEW.`requires_manual_confirmation` NOT IN (0, 1)
                    OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D2 payment_methods attributes') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'D2 invalid updated_at') END;
                END
            """.trimIndent()
        ),

        // D3A: payment_settlements
        ManagedTriggerSpec(
            name = "trg_d3a_payment_settlements_validate_insert",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_payment_settlements_validate_insert`
                BEFORE INSERT ON `payment_settlements`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`settlement_number`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D3A id, settlement_number, and idempotency_key must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'CHECK constraint failed: D3A payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN NEW.`settlement_status` NOT IN ('OPEN', 'COMPLETED', 'CANCELLED')
                    OR NOT ((NEW.`settlement_status` = 'COMPLETED' AND NEW.`completed_by_user_id` IS NOT NULL AND NEW.`completed_at` IS NOT NULL)
                      OR NEW.`settlement_status` <> 'COMPLETED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D3A settlement_status or completion evidence') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`completed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`completed_at`")}))
                    THEN RAISE(ABORT, 'D3A invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3a_payment_settlements_validate_update",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_payment_settlements_validate_update`
                BEFORE UPDATE ON `payment_settlements`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`settlement_number` <> OLD.`settlement_number`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`payload_hash` <> OLD.`payload_hash`
                    OR NEW.`created_by_user_id` <> OLD.`created_by_user_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D3A settlement facts and created_at are immutable') END;
                  SELECT CASE WHEN NEW.`settlement_status` NOT IN ('OPEN', 'COMPLETED', 'CANCELLED')
                    OR NOT ((NEW.`settlement_status` = 'COMPLETED' AND NEW.`completed_by_user_id` IS NOT NULL AND NEW.`completed_at` IS NOT NULL)
                      OR NEW.`settlement_status` <> 'COMPLETED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D3A settlement_status or completion evidence') END;
                  SELECT CASE WHEN NEW.`completed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`completed_at`")})
                    THEN RAISE(ABORT, 'D3A invalid completed_at') END;
                END
            """.trimIndent()
        ),

        // D3: payments
        ManagedTriggerSpec(
            name = "trg_d3_payments_validate_insert",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_payments_validate_insert`
                BEFORE INSERT ON `payments`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`payment_number`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D3 id, payment_number, and idempotency_key must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'CHECK constraint failed: D3 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN NEW.`payer_type` NOT IN ('CUSTOMER', 'THIRD_PARTY', 'OTHER')
                    OR NEW.`payment_status` NOT IN ('PENDING', 'CONFIRMED', 'REJECTED', 'REVERSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D3 payer_type or payment_status') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`received_amount`")})
                    OR NOT (${isNonNegIntSql("NEW.`change_amount`")})
                    OR NOT (${isPosIntSql("NEW.`net_received_amount`")})
                    OR NEW.`change_amount` > NEW.`received_amount`
                    OR NEW.`net_received_amount` <> NEW.`received_amount` - NEW.`change_amount`
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D3 payment amount arithmetic') END;
                  SELECT CASE WHEN NOT ((NEW.`payment_status` IN ('CONFIRMED', 'REVERSED')
                      AND NEW.`confirmed_at` IS NOT NULL AND NEW.`confirmed_by_user_id` IS NOT NULL)
                    OR NEW.`payment_status` IN ('PENDING', 'REJECTED'))
                    THEN RAISE(ABORT, 'CHECK constraint failed: D3 confirmation evidence invariant violated') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`received_at`")})
                    OR (NEW.`confirmed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`confirmed_at`")}))
                    THEN RAISE(ABORT, 'D3 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_payments_validate_update",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_payments_validate_update`
                BEFORE UPDATE ON `payments`
                BEGIN
                  SELECT CASE WHEN NEW.`payment_status` NOT IN ('PENDING', 'CONFIRMED', 'REJECTED', 'REVERSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D3 payment_status') END;
                  SELECT CASE WHEN NOT ((NEW.`payment_status` IN ('CONFIRMED', 'REVERSED')
                      AND NEW.`confirmed_at` IS NOT NULL AND NEW.`confirmed_by_user_id` IS NOT NULL)
                    OR NEW.`payment_status` IN ('PENDING', 'REJECTED'))
                    THEN RAISE(ABORT, 'CHECK constraint failed: D3 confirmation evidence invariant violated') END;
                  SELECT CASE WHEN NEW.`confirmed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`confirmed_at`")})
                    THEN RAISE(ABORT, 'D3 invalid confirmed_at') END;
                END
            """.trimIndent()
        ),

        // D4: payment_order_allocations
        ManagedTriggerSpec(
            name = "trg_d4_allocations_validate_insert",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_allocations_validate_insert`
                BEFORE INSERT ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D4 id must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`allocated_amount`")})
                    OR NEW.`approval_required` NOT IN (0, 1)
                    OR NEW.`allocation_status` NOT IN ('PENDING', 'CONFIRMED', 'REJECTED', 'REVERSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D4 amount, approval_required, or allocation_status') END;
                  SELECT CASE WHEN NOT (
                    (NEW.`approval_required` = 0 AND NEW.`allocation_status` = 'CONFIRMED'
                      AND NEW.`approved_by_user_id` IS NULL AND NEW.`approved_at` IS NULL
                      AND NEW.`approval_reason` IS NULL AND NEW.`reversal_reason` IS NULL)
                    OR
                    (NEW.`approval_required` = 0 AND NEW.`allocation_status` = 'REVERSED'
                      AND NEW.`approved_by_user_id` IS NULL AND NEW.`approved_at` IS NULL
                      AND NEW.`approval_reason` IS NULL
                      AND NEW.`reversal_reason` IS NOT NULL AND length(trim(NEW.`reversal_reason`)) > 0)
                    OR
                    (NEW.`approval_required` = 1 AND NEW.`allocation_status` = 'PENDING'
                      AND NEW.`approved_by_user_id` IS NULL AND NEW.`approved_at` IS NULL
                      AND NEW.`approval_reason` IS NULL AND NEW.`reversal_reason` IS NULL)
                    OR
                    (NEW.`approval_required` = 1 AND NEW.`allocation_status` IN ('CONFIRMED', 'REJECTED')
                      AND NEW.`approved_by_user_id` IS NOT NULL AND NEW.`approved_at` IS NOT NULL
                      AND NEW.`approval_reason` IS NOT NULL AND length(trim(NEW.`approval_reason`)) > 0
                      AND NEW.`reversal_reason` IS NULL)
                    OR
                    (NEW.`approval_required` = 1 AND NEW.`allocation_status` = 'REVERSED'
                      AND NEW.`reversal_reason` IS NOT NULL AND length(trim(NEW.`reversal_reason`)) > 0)
                  ) THEN RAISE(ABORT, 'CHECK constraint failed: D4 approval/reversal metadata invariant violated') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")}))
                    THEN RAISE(ABORT, 'D4 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_allocations_validate_update",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_allocations_validate_update`
                BEFORE UPDATE ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id` OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D4 id and created_at are immutable') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`allocated_amount`")})
                    OR NEW.`approval_required` NOT IN (0, 1)
                    OR NEW.`allocation_status` NOT IN ('PENDING', 'CONFIRMED', 'REJECTED', 'REVERSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D4 amount, approval_required, or allocation_status') END;
                  SELECT CASE WHEN NOT (
                    (NEW.`approval_required` = 0 AND NEW.`allocation_status` = 'CONFIRMED'
                      AND NEW.`approved_by_user_id` IS NULL AND NEW.`approved_at` IS NULL
                      AND NEW.`approval_reason` IS NULL AND NEW.`reversal_reason` IS NULL)
                    OR
                    (NEW.`approval_required` = 0 AND NEW.`allocation_status` = 'REVERSED'
                      AND NEW.`approved_by_user_id` IS NULL AND NEW.`approved_at` IS NULL
                      AND NEW.`approval_reason` IS NULL
                      AND NEW.`reversal_reason` IS NOT NULL AND length(trim(NEW.`reversal_reason`)) > 0)
                    OR
                    (NEW.`approval_required` = 1 AND NEW.`allocation_status` = 'PENDING'
                      AND NEW.`approved_by_user_id` IS NULL AND NEW.`approved_at` IS NULL
                      AND NEW.`approval_reason` IS NULL AND NEW.`reversal_reason` IS NULL)
                    OR
                    (NEW.`approval_required` = 1 AND NEW.`allocation_status` IN ('CONFIRMED', 'REJECTED')
                      AND NEW.`approved_by_user_id` IS NOT NULL AND NEW.`approved_at` IS NOT NULL
                      AND NEW.`approval_reason` IS NOT NULL AND length(trim(NEW.`approval_reason`)) > 0
                      AND NEW.`reversal_reason` IS NULL)
                    OR
                    (NEW.`approval_required` = 1 AND NEW.`allocation_status` = 'REVERSED'
                      AND NEW.`reversal_reason` IS NOT NULL AND length(trim(NEW.`reversal_reason`)) > 0)
                  ) THEN RAISE(ABORT, 'CHECK constraint failed: D4 approval/reversal metadata invariant violated') END;
                  SELECT CASE WHEN NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")})
                    THEN RAISE(ABORT, 'D4 invalid approved_at') END;
                END
            """.trimIndent()
        ),

        // D5: payment_deposit_allocations (update/delete blocked by trg_d5_no_update/no_delete)
        ManagedTriggerSpec(
            name = "trg_d5_allocations_validate_insert",
            tableName = "payment_deposit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d5_allocations_validate_insert`
                BEFORE INSERT ON `payment_deposit_allocations`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D5 id must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`allocated_amount`")})
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: D5 allocated_amount must be > 0 and created_at >= 0') END;
                END
            """.trimIndent()
        ),

        // D6: payment_credit_allocations (update/delete blocked by trg_d6_no_update/no_delete)
        ManagedTriggerSpec(
            name = "trg_d6_allocations_validate_insert",
            tableName = "payment_credit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d6_allocations_validate_insert`
                BEFORE INSERT ON `payment_credit_allocations`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D6 id must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`allocated_amount`")})
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: D6 allocated_amount must be > 0 and created_at >= 0') END;
                END
            """.trimIndent()
        ),

        // D7: financial_transactions
        ManagedTriggerSpec(
            name = "trg_d7_financial_transactions_validate_insert",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_financial_transactions_validate_insert`
                BEFORE INSERT ON `financial_transactions`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D7 id and idempotency_key must not be blank') END;
                  SELECT CASE WHEN NEW.`transaction_type` NOT IN ('PAYMENT', 'EXPENSE', 'REFUND', 'ACCOUNT_TRANSFER', 'ACCOUNT_ADJUSTMENT', 'OWNER_FUNDING')
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`direction` NOT IN ('IN', 'OUT', 'TRANSFER')
                    OR NEW.`status` NOT IN ('POSTED', 'REVERSED')
                    OR (
                      (NEW.`payment_id` IS NOT NULL)
                      + (NEW.`expense_payment_allocation_id` IS NOT NULL)
                      + (NEW.`refund_id` IS NOT NULL)
                      + (NEW.`supplier_payment_id` IS NOT NULL)
                      + (NEW.`account_transfer_id` IS NOT NULL)
                      + (NEW.`account_adjustment_id` IS NOT NULL)
                      + (NEW.`owner_funding_transaction_id` IS NOT NULL)
                    ) <> 1
                    OR NEW.`supplier_payment_id` IS NOT NULL
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D7 financial_transactions source or attributes') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'D7 invalid created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d7_financial_transactions_validate_update",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_financial_transactions_validate_update`
                BEFORE UPDATE ON `financial_transactions`
                BEGIN
                  SELECT CASE WHEN NEW.`status` NOT IN ('POSTED', 'REVERSED')
                    OR NEW.`supplier_payment_id` IS NOT NULL
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D7 financial_transactions status or supplier_payment_id') END;
                END
            """.trimIndent()
        ),

        // D8: account_transactions (update/delete blocked by trg_account_transactions_no_update/no_delete)
        ManagedTriggerSpec(
            name = "trg_d8_account_transactions_validate_insert",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_d8_account_transactions_validate_insert`
                BEFORE INSERT ON `account_transactions`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D8 id must not be blank') END;
                  SELECT CASE WHEN NEW.`direction` NOT IN ('IN', 'OUT')
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR (NEW.`balance_after` IS NOT NULL AND typeof(NEW.`balance_after`) <> 'integer')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D8 account_transactions attributes') END;
                END
            """.trimIndent()
        ),

        // D8A: account_adjustments
        ManagedTriggerSpec(
            name = "trg_d8a_account_adjustments_validate_insert",
            tableName = "account_adjustments",
            createSql = """
                CREATE TRIGGER `trg_d8a_account_adjustments_validate_insert`
                BEFORE INSERT ON `account_adjustments`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`adjustment_number`")}
                    OR ${isBlankSql("NEW.`reason`")}
                    THEN RAISE(ABORT, 'D8A id, adjustment_number, and reason must not be blank') END;
                  SELECT CASE WHEN NEW.`direction` NOT IN ('IN', 'OUT')
                    OR NEW.`adjustment_category` NOT IN ('OPENING_BALANCE', 'CASH_VARIANCE', 'DATA_CORRECTION', 'OTHER')
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`adjustment_status` NOT IN ('PENDING', 'APPROVED', 'POSTED', 'REJECTED')
                    OR NOT ((NEW.`adjustment_status` = 'POSTED' AND NEW.`approved_by_user_id` IS NOT NULL AND NEW.`approved_at` IS NOT NULL)
                      OR NEW.`adjustment_status` <> 'POSTED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D8A account_adjustments attributes') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")}))
                    THEN RAISE(ABORT, 'D8A invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8a_account_adjustments_validate_update",
            tableName = "account_adjustments",
            createSql = """
                CREATE TRIGGER `trg_d8a_account_adjustments_validate_update`
                BEFORE UPDATE ON `account_adjustments`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`adjustment_number` <> OLD.`adjustment_number`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D8A identity, adjustment_number, and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`reason`")}
                    THEN RAISE(ABORT, 'D8A reason must not be blank') END;
                  SELECT CASE WHEN NEW.`direction` NOT IN ('IN', 'OUT')
                    OR NEW.`adjustment_category` NOT IN ('OPENING_BALANCE', 'CASH_VARIANCE', 'DATA_CORRECTION', 'OTHER')
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`adjustment_status` NOT IN ('PENDING', 'APPROVED', 'POSTED', 'REJECTED')
                    OR NOT ((NEW.`adjustment_status` = 'POSTED' AND NEW.`approved_by_user_id` IS NOT NULL AND NEW.`approved_at` IS NOT NULL)
                      OR NEW.`adjustment_status` <> 'POSTED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D8A account_adjustments attributes') END;
                  SELECT CASE WHEN NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")})
                    THEN RAISE(ABORT, 'D8A invalid approved_at') END;
                END
            """.trimIndent()
        ),

        // D9: expense_categories
        ManagedTriggerSpec(
            name = "trg_d9_expense_categories_validate_insert",
            tableName = "expense_categories",
            createSql = """
                CREATE TRIGGER `trg_d9_expense_categories_validate_insert`
                BEFORE INSERT ON `expense_categories`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`category_code`")}
                    OR ${isBlankSql("NEW.`category_name`")}
                    THEN RAISE(ABORT, 'D9 id, category_code, and category_name must not be blank') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D9 expense_categories attributes') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d9_expense_categories_validate_update",
            tableName = "expense_categories",
            createSql = """
                CREATE TRIGGER `trg_d9_expense_categories_validate_update`
                BEFORE UPDATE ON `expense_categories`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D9 identity and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`category_code`")}
                    OR ${isBlankSql("NEW.`category_name`")}
                    THEN RAISE(ABORT, 'D9 category_code and category_name must not be blank') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D9 status') END;
                END
            """.trimIndent()
        ),

        // D10: expenses
        ManagedTriggerSpec(
            name = "trg_d10_expenses_validate_insert",
            tableName = "expenses",
            createSql = """
                CREATE TRIGGER `trg_d10_expenses_validate_insert`
                BEFORE INSERT ON `expenses`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`expense_number`")}
                    OR ${isBlankSql("NEW.`description`")}
                    THEN RAISE(ABORT, 'D10 id, expense_number, and description must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`total_amount`")})
                    OR NEW.`payment_status` NOT IN ('UNPAID', 'PARTIAL', 'PAID')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D10 total_amount or payment_status') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`expense_date`")})
                    OR (NEW.`due_date` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`due_date`")}))
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'D10 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d10_expenses_validate_update",
            tableName = "expenses",
            createSql = """
                CREATE TRIGGER `trg_d10_expenses_validate_update`
                BEFORE UPDATE ON `expenses`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`expense_number` <> OLD.`expense_number`
                    OR NEW.`created_by_user_id` <> OLD.`created_by_user_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D10 identity, expense_number, creator, and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`description`")}
                    THEN RAISE(ABORT, 'D10 description must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`total_amount`")})
                    OR NEW.`payment_status` NOT IN ('UNPAID', 'PARTIAL', 'PAID')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D10 total_amount or payment_status') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`expense_date`")})
                    OR (NEW.`due_date` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`due_date`")}))
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'D10 invalid timestamps') END;
                END
            """.trimIndent()
        ),

        // D11: expense_payment_allocations
        ManagedTriggerSpec(
            name = "trg_d11_allocations_validate_insert",
            tableName = "expense_payment_allocations",
            createSql = """
                CREATE TRIGGER `trg_d11_allocations_validate_insert`
                BEFORE INSERT ON `expense_payment_allocations`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D11 id must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`paid_amount`")})
                    OR NEW.`payment_status` NOT IN ('PENDING', 'CONFIRMED', 'REVERSED')
                    OR NOT (${isNonNegIntSql("NEW.`paid_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D11 expense_payment_allocations attributes') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d11_allocations_validate_update",
            tableName = "expense_payment_allocations",
            createSql = """
                CREATE TRIGGER `trg_d11_allocations_validate_update`
                BEFORE UPDATE ON `expense_payment_allocations`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`paid_amount` <> OLD.`paid_amount`
                    OR NEW.`paid_at` <> OLD.`paid_at`
                    THEN RAISE(ABORT, 'D11 identity, paid_amount, and paid_at are immutable') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`paid_amount`")})
                    OR NEW.`payment_status` NOT IN ('PENDING', 'CONFIRMED', 'REVERSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D11 payment_status') END;
                END
            """.trimIndent()
        ),

        // D12: refunds
        ManagedTriggerSpec(
            name = "trg_d12_refunds_validate_insert",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_refunds_validate_insert`
                BEFORE INSERT ON `refunds`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`refund_number`")}
                    OR ${isBlankSql("NEW.`reason`")}
                    THEN RAISE(ABORT, 'D12 id, refund_number, and reason must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`refund_amount`")})
                    OR NEW.`refund_status` NOT IN ('REQUESTED', 'APPROVED', 'PAID', 'REJECTED')
                    OR NOT (
                      (NEW.`refund_status` = 'PAID' AND NEW.`paid_at` IS NOT NULL AND NEW.`approved_by_user_id` IS NOT NULL)
                      OR (NEW.`refund_status` = 'APPROVED' AND NEW.`paid_at` IS NULL AND NEW.`approved_by_user_id` IS NOT NULL)
                      OR (NEW.`refund_status` = 'REQUESTED' AND NEW.`paid_at` IS NULL AND NEW.`approved_by_user_id` IS NULL)
                      OR (NEW.`refund_status` = 'REJECTED' AND NEW.`paid_at` IS NULL)
                    )
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D12 refunds status or approval invariant') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`paid_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`paid_at`")}))
                    THEN RAISE(ABORT, 'D12 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_refunds_validate_update",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_refunds_validate_update`
                BEFORE UPDATE ON `refunds`
                BEGIN
                  SELECT CASE WHEN NEW.`refund_status` NOT IN ('REQUESTED', 'APPROVED', 'PAID', 'REJECTED')
                    OR NOT (
                      (NEW.`refund_status` = 'PAID' AND NEW.`paid_at` IS NOT NULL AND NEW.`approved_by_user_id` IS NOT NULL)
                      OR (NEW.`refund_status` = 'APPROVED' AND NEW.`paid_at` IS NULL AND NEW.`approved_by_user_id` IS NOT NULL)
                      OR (NEW.`refund_status` = 'REQUESTED' AND NEW.`paid_at` IS NULL AND NEW.`approved_by_user_id` IS NULL)
                      OR (NEW.`refund_status` = 'REJECTED' AND NEW.`paid_at` IS NULL)
                    )
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D12 refunds status or approval invariant') END;
                  SELECT CASE WHEN NEW.`paid_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`paid_at`")})
                    THEN RAISE(ABORT, 'D12 invalid paid_at') END;
                END
            """.trimIndent()
        ),

        // D13: receivables
        ManagedTriggerSpec(
            name = "trg_d13_receivables_validate_insert",
            tableName = "receivables",
            createSql = """
                CREATE TRIGGER `trg_d13_receivables_validate_insert`
                BEFORE INSERT ON `receivables`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`receivable_number`")}
                    THEN RAISE(ABORT, 'D13 id and receivable_number must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`original_amount`")})
                    OR NOT (${isNonNegIntSql("NEW.`outstanding_amount`")})
                    OR NEW.`outstanding_amount` > NEW.`original_amount`
                    OR NEW.`status` NOT IN ('OPEN', 'PARTIAL', 'SETTLED', 'WRITTEN_OFF')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D13 receivables amounts or status') END;
                  SELECT CASE WHEN (NEW.`due_date` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`due_date`")}))
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'D13 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d13_receivables_validate_update",
            tableName = "receivables",
            createSql = """
                CREATE TRIGGER `trg_d13_receivables_validate_update`
                BEFORE UPDATE ON `receivables`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`customer_id` <> OLD.`customer_id`
                    OR NEW.`receivable_number` <> OLD.`receivable_number`
                    OR NEW.`original_amount` <> OLD.`original_amount`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D13 identity, receivable_number, original_amount, and created_at are immutable') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`outstanding_amount`")})
                    OR NEW.`outstanding_amount` > OLD.`original_amount`
                    OR NEW.`status` NOT IN ('OPEN', 'PARTIAL', 'SETTLED', 'WRITTEN_OFF')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D13 outstanding_amount or status') END;
                  SELECT CASE WHEN (NEW.`due_date` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`due_date`")}))
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'D13 invalid timestamps') END;
                END
            """.trimIndent()
        ),

        // D14: receivable_write_offs
        ManagedTriggerSpec(
            name = "trg_d14_write_offs_validate_insert",
            tableName = "receivable_write_offs",
            createSql = """
                CREATE TRIGGER `trg_d14_write_offs_validate_insert`
                BEFORE INSERT ON `receivable_write_offs`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`reason`")}
                    THEN RAISE(ABORT, 'D14 id and reason must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`amount`")})
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: D14 amount must be > 0 and created_at >= 0') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d14_write_offs_validate_update",
            tableName = "receivable_write_offs",
            createSql = """
                CREATE TRIGGER `trg_d14_write_offs_validate_update`
                BEFORE UPDATE ON `receivable_write_offs`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D14 identity and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`reason`")}
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: D14 invalid reason or amount') END;
                END
            """.trimIndent()
        ),

        // D15: customer_deposits
        ManagedTriggerSpec(
            name = "trg_d15_customer_deposits_validate_insert",
            tableName = "customer_deposits",
            createSql = """
                CREATE TRIGGER `trg_d15_customer_deposits_validate_insert`
                BEFORE INSERT ON `customer_deposits`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`deposit_number`")}
                    THEN RAISE(ABORT, 'D15 id and deposit_number must not be blank') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'CLOSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D15 status') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'D15 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d15_customer_deposits_validate_update",
            tableName = "customer_deposits",
            createSql = """
                CREATE TRIGGER `trg_d15_customer_deposits_validate_update`
                BEFORE UPDATE ON `customer_deposits`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`customer_id` <> OLD.`customer_id`
                    OR NEW.`deposit_number` <> OLD.`deposit_number`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D15 identity, customer_id, deposit_number, and created_at are immutable') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'CLOSED')
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D15 status or updated_at') END;
                END
            """.trimIndent()
        ),

        // D16: customer_deposit_transactions (update/delete blocked by trg_deposit_ledger_no_update/no_delete)
        ManagedTriggerSpec(
            name = "trg_d16_deposit_tx_validate_insert",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d16_deposit_tx_validate_insert`
                BEFORE INSERT ON `customer_deposit_transactions`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D16 id must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`transaction_type` NOT IN ('TOP_UP', 'PAYMENT', 'REFUND', 'REVERSAL', 'ADJUSTMENT', 'TRANSFER')
                    OR NEW.`direction` NOT IN ('IN', 'OUT')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D16 amount, transaction_type, direction, or created_at') END;
                  SELECT CASE WHEN NOT (
                    (NEW.`transaction_type` = 'TOP_UP' AND NEW.`direction` = 'IN'
                      AND NEW.`source_payment_id` IS NOT NULL AND NEW.`settlement_id` IS NOT NULL
                      AND NEW.`source_order_id` IS NULL AND NEW.`reference_transaction_id` IS NULL
                      AND NEW.`deposit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'PAYMENT' AND NEW.`direction` = 'OUT'
                      AND NEW.`source_payment_id` IS NULL AND NEW.`settlement_id` IS NOT NULL
                      AND NEW.`source_order_id` IS NOT NULL AND NEW.`reference_transaction_id` IS NULL
                      AND NEW.`deposit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'REFUND' AND NEW.`direction` = 'IN'
                      AND NEW.`source_payment_id` IS NULL AND NEW.`source_order_id` IS NOT NULL
                      AND NEW.`reference_transaction_id` IS NULL AND NEW.`deposit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'REVERSAL'
                      AND NEW.`reference_transaction_id` IS NOT NULL AND NEW.`source_payment_id` IS NULL
                      AND NEW.`source_order_id` IS NULL AND NEW.`deposit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'ADJUSTMENT'
                      AND NEW.`reason` IS NOT NULL AND NOT (${isBlankSql("NEW.`reason`")})
                      AND NEW.`source_payment_id` IS NULL AND NEW.`source_order_id` IS NULL
                      AND NEW.`reference_transaction_id` IS NULL AND NEW.`deposit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'TRANSFER'
                      AND NEW.`deposit_transfer_id` IS NOT NULL AND NEW.`source_payment_id` IS NULL
                      AND NEW.`source_order_id` IS NULL AND NEW.`reference_transaction_id` IS NULL
                      AND NEW.`reason` IS NULL)
                  ) THEN RAISE(ABORT, 'CHECK constraint failed: D16 transaction_type field matrix violated') END;
                END
            """.trimIndent()
        ),

        // D17: customer_deposit_transfers
        ManagedTriggerSpec(
            name = "trg_d17_deposit_transfers_validate_insert",
            tableName = "customer_deposit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d17_deposit_transfers_validate_insert`
                BEFORE INSERT ON `customer_deposit_transfers`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`transfer_number`")}
                    OR ${isBlankSql("NEW.`reason`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D17 id, transfer_number, reason, and idempotency_key must not be blank') END;
                  SELECT CASE WHEN NEW.`source_deposit_id` = NEW.`destination_deposit_id`
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`transfer_status` NOT IN ('PENDING', 'COMPLETED', 'CANCELLED')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D17 customer_deposit_transfers attributes') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d17_deposit_transfers_validate_update",
            tableName = "customer_deposit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d17_deposit_transfers_validate_update`
                BEFORE UPDATE ON `customer_deposit_transfers`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`transfer_number` <> OLD.`transfer_number`
                    OR NEW.`source_deposit_id` <> OLD.`source_deposit_id`
                    OR NEW.`destination_deposit_id` <> OLD.`destination_deposit_id`
                    OR NEW.`amount` <> OLD.`amount`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D17 identity, transfer_number, deposits, amount, idempotency_key, and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`reason`")}
                    OR NEW.`transfer_status` NOT IN ('PENDING', 'COMPLETED', 'CANCELLED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D17 reason or transfer_status') END;
                END
            """.trimIndent()
        ),

        // D18: customer_credits
        ManagedTriggerSpec(
            name = "trg_d18_customer_credits_validate_insert",
            tableName = "customer_credits",
            createSql = """
                CREATE TRIGGER `trg_d18_customer_credits_validate_insert`
                BEFORE INSERT ON `customer_credits`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`credit_number`")}
                    THEN RAISE(ABORT, 'D18 id and credit_number must not be blank') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'CLOSED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D18 status') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'D18 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d18_customer_credits_validate_update",
            tableName = "customer_credits",
            createSql = """
                CREATE TRIGGER `trg_d18_customer_credits_validate_update`
                BEFORE UPDATE ON `customer_credits`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`customer_id` <> OLD.`customer_id`
                    OR NEW.`credit_number` <> OLD.`credit_number`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D18 identity, customer_id, credit_number, and created_at are immutable') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'CLOSED')
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D18 status or updated_at') END;
                END
            """.trimIndent()
        ),

        // D19A: customer_credit_transfers
        ManagedTriggerSpec(
            name = "trg_d19a_credit_transfers_validate_insert",
            tableName = "customer_credit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d19a_credit_transfers_validate_insert`
                BEFORE INSERT ON `customer_credit_transfers`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`transfer_number`")}
                    OR ${isBlankSql("NEW.`reason`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D19A id, transfer_number, reason, and idempotency_key must not be blank') END;
                  SELECT CASE WHEN NEW.`source_credit_id` = NEW.`destination_credit_id`
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`transfer_status` NOT IN ('PENDING', 'COMPLETED', 'CANCELLED')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`completed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`completed_at`")}))
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D19A customer_credit_transfers attributes') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19a_credit_transfers_validate_update",
            tableName = "customer_credit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d19a_credit_transfers_validate_update`
                BEFORE UPDATE ON `customer_credit_transfers`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`transfer_number` <> OLD.`transfer_number`
                    OR NEW.`source_credit_id` <> OLD.`source_credit_id`
                    OR NEW.`destination_credit_id` <> OLD.`destination_credit_id`
                    OR NEW.`amount` <> OLD.`amount`
                    OR NEW.`requested_by_user_id` <> OLD.`requested_by_user_id`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D19A identity, transfer_number, credits, amount, requester, idempotency_key, and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`reason`")}
                    OR NEW.`transfer_status` NOT IN ('PENDING', 'COMPLETED', 'CANCELLED')
                    OR (NEW.`completed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`completed_at`")}))
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D19A reason, transfer_status, or completed_at') END;
                END
            """.trimIndent()
        ),

        // D19: customer_credit_transactions (update/delete blocked by trg_credit_ledger_no_update/no_delete)
        ManagedTriggerSpec(
            name = "trg_d19_credit_tx_validate_insert",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d19_credit_tx_validate_insert`
                BEFORE INSERT ON `customer_credit_transactions`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    THEN RAISE(ABORT, 'D19 id must not be blank') END;
                  SELECT CASE WHEN NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`transaction_type` NOT IN ('TOP_UP', 'PAYMENT', 'REVERSAL', 'ADJUSTMENT', 'TRANSFER')
                    OR NEW.`direction` NOT IN ('IN', 'OUT')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D19 amount, transaction_type, direction, or created_at') END;
                  SELECT CASE WHEN NOT (
                    (NEW.`transaction_type` = 'TOP_UP' AND NEW.`direction` = 'IN'
                      AND NEW.`source_payment_id` IS NOT NULL AND NEW.`settlement_id` IS NOT NULL
                      AND NEW.`source_order_id` IS NULL AND NEW.`reference_transaction_id` IS NULL
                      AND NEW.`credit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'PAYMENT' AND NEW.`direction` = 'OUT'
                      AND NEW.`source_payment_id` IS NULL AND NEW.`settlement_id` IS NOT NULL
                      AND NEW.`source_order_id` IS NOT NULL AND NEW.`reference_transaction_id` IS NULL
                      AND NEW.`credit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'REVERSAL'
                      AND NEW.`reference_transaction_id` IS NOT NULL AND NEW.`source_payment_id` IS NULL
                      AND NEW.`source_order_id` IS NULL AND NEW.`credit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'ADJUSTMENT'
                      AND NEW.`reason` IS NOT NULL AND NOT (${isBlankSql("NEW.`reason`")})
                      AND NEW.`source_payment_id` IS NULL AND NEW.`source_order_id` IS NULL
                      AND NEW.`reference_transaction_id` IS NULL AND NEW.`credit_transfer_id` IS NULL)
                    OR
                    (NEW.`transaction_type` = 'TRANSFER'
                      AND NEW.`credit_transfer_id` IS NOT NULL AND NEW.`source_payment_id` IS NULL
                      AND NEW.`source_order_id` IS NULL AND NEW.`reference_transaction_id` IS NULL
                      AND NEW.`reason` IS NULL)
                  ) THEN RAISE(ABORT, 'CHECK constraint failed: D19 transaction_type field matrix violated') END;
                END
            """.trimIndent()
        ),

        // D21: account_transfers
        ManagedTriggerSpec(
            name = "trg_d21_account_transfers_validate_insert",
            tableName = "account_transfers",
            createSql = """
                CREATE TRIGGER `trg_d21_account_transfers_validate_insert`
                BEFORE INSERT ON `account_transfers`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`transfer_number`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D21 id, transfer_number, and idempotency_key must not be blank') END;
                  SELECT CASE WHEN NEW.`from_account_id` = NEW.`to_account_id`
                    OR NOT (${isPosIntSql("NEW.`transfer_amount`")})
                    OR NOT (${isNonNegIntSql("NEW.`transfer_fee`")})
                    OR NEW.`transfer_status` NOT IN ('PENDING', 'COMPLETED', 'CANCELLED')
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`completed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`completed_at`")}))
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D21 account_transfers attributes') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d21_account_transfers_validate_update",
            tableName = "account_transfers",
            createSql = """
                CREATE TRIGGER `trg_d21_account_transfers_validate_update`
                BEFORE UPDATE ON `account_transfers`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`transfer_number` <> OLD.`transfer_number`
                    OR NEW.`from_account_id` <> OLD.`from_account_id`
                    OR NEW.`to_account_id` <> OLD.`to_account_id`
                    OR NEW.`transfer_amount` <> OLD.`transfer_amount`
                    OR NEW.`transfer_fee` <> OLD.`transfer_fee`
                    OR NEW.`transferred_by` <> OLD.`transferred_by`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D21 identity, accounts, amounts, actor, idempotency_key, and created_at are immutable') END;
                  SELECT CASE WHEN NEW.`transfer_status` NOT IN ('PENDING', 'COMPLETED', 'CANCELLED')
                    OR (NEW.`completed_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`completed_at`")}))
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D21 transfer_status or completed_at') END;
                END
            """.trimIndent()
        ),

        // D22: owner_funding_transactions
        ManagedTriggerSpec(
            name = "trg_d22_owner_funding_validate_insert",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_owner_funding_validate_insert`
                BEFORE INSERT ON `owner_funding_transactions`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`transaction_number`")}
                    OR ${isBlankSql("NEW.`description`")}
                    OR ${isBlankSql("NEW.`idempotency_key`")}
                    THEN RAISE(ABORT, 'D22 id, transaction_number, description, and idempotency_key must not be blank') END;
                  SELECT CASE WHEN NEW.`owner_transaction_type` NOT IN ('CAPITAL_CONTRIBUTION', 'CAPITAL_RETURN', 'OWNER_DRAWING', 'OWNER_LOAN_RECEIVED', 'OWNER_LOAN_REPAYMENT')
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`transaction_status` NOT IN ('PENDING', 'APPROVED', 'POSTED', 'REJECTED', 'REVERSED')
                    OR NOT ((NEW.`transaction_status` = 'POSTED' AND NEW.`approved_by_user_id` IS NOT NULL AND NEW.`approved_at` IS NOT NULL)
                      OR NEW.`transaction_status` <> 'POSTED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D22 owner_funding_transactions attributes') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`transaction_date`")})
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")}))
                    THEN RAISE(ABORT, 'D22 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_owner_funding_validate_update",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_owner_funding_validate_update`
                BEFORE UPDATE ON `owner_funding_transactions`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`transaction_number` <> OLD.`transaction_number`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'D22 identity, transaction_number, idempotency_key, and created_at are immutable') END;
                  SELECT CASE WHEN ${isBlankSql("NEW.`description`")}
                    THEN RAISE(ABORT, 'D22 description must not be blank') END;
                  SELECT CASE WHEN NEW.`owner_transaction_type` NOT IN ('CAPITAL_CONTRIBUTION', 'CAPITAL_RETURN', 'OWNER_DRAWING', 'OWNER_LOAN_RECEIVED', 'OWNER_LOAN_REPAYMENT')
                    OR NOT (${isPosIntSql("NEW.`amount`")})
                    OR NEW.`transaction_status` NOT IN ('PENDING', 'APPROVED', 'POSTED', 'REJECTED', 'REVERSED')
                    OR NOT ((NEW.`transaction_status` = 'POSTED' AND NEW.`approved_by_user_id` IS NOT NULL AND NEW.`approved_at` IS NOT NULL)
                      OR NEW.`transaction_status` <> 'POSTED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D22 owner_funding_transactions attributes') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`transaction_date`")})
                    OR (NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")}))
                    THEN RAISE(ABORT, 'D22 invalid timestamps') END;
                END
            """.trimIndent()
        ),

        // D23: cash_counts (fact immutability handled by trg_d23_facts_immutable)
        ManagedTriggerSpec(
            name = "trg_d23_cash_counts_validate_insert",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_cash_counts_validate_insert`
                BEFORE INSERT ON `cash_counts`
                BEGIN
                  SELECT CASE WHEN ${isBlankSql("NEW.`id`")}
                    OR ${isBlankSql("NEW.`cash_count_number`")}
                    OR ${isBlankSql("NEW.`reason`")}
                    THEN RAISE(ABORT, 'D23 id, cash_count_number, and reason must not be blank') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`ledger_balance_snapshot`")})
                    OR NOT (${isNonNegIntSql("NEW.`physical_amount`")})
                    OR typeof(NEW.`variance_amount`) <> 'integer'
                    OR NEW.`variance_amount` <> NEW.`physical_amount` - NEW.`ledger_balance_snapshot`
                    OR NEW.`count_status` NOT IN ('RECORDED', 'PENDING_APPROVAL', 'ADJUSTED', 'REJECTED')
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D23 cash_counts amounts or status') END;
                  SELECT CASE WHEN NOT (${isNonNegIntSql("NEW.`counted_at`")})
                    OR NOT (${isNonNegIntSql("NEW.`created_at`")})
                    OR (NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")}))
                    THEN RAISE(ABORT, 'D23 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d23_cash_counts_validate_update",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_cash_counts_validate_update`
                BEFORE UPDATE ON `cash_counts`
                BEGIN
                  SELECT CASE WHEN NEW.`count_status` NOT IN ('RECORDED', 'PENDING_APPROVAL', 'ADJUSTED', 'REJECTED')
                    OR (NEW.`approved_at` IS NOT NULL AND NOT (${isNonNegIntSql("NEW.`approved_at`")}))
                    THEN RAISE(ABORT, 'CHECK constraint failed: invalid D23 count_status or approved_at') END;
                END
            """.trimIndent()
        )
    )
}

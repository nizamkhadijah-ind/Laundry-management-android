package com.nizamkhadijah.laundrymanagement.data.local.database

internal object DomainDCanonicalTriggersPart1 {

    val specs: List<ManagedTriggerSpec> = listOf(
        // Append-only ledgers (D16, D19, D8)
        ManagedTriggerSpec(
            name = "trg_deposit_ledger_no_update",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_deposit_ledger_no_update`
                BEFORE UPDATE ON `customer_deposit_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'customer_deposit_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_deposit_ledger_no_delete",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_deposit_ledger_no_delete`
                BEFORE DELETE ON `customer_deposit_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'customer_deposit_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_credit_ledger_no_update",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_credit_ledger_no_update`
                BEFORE UPDATE ON `customer_credit_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'customer_credit_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_credit_ledger_no_delete",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_credit_ledger_no_delete`
                BEFORE DELETE ON `customer_credit_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'customer_credit_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_account_transactions_no_update",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_account_transactions_no_update`
                BEFORE UPDATE ON `account_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'account_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_account_transactions_no_delete",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_account_transactions_no_delete`
                BEFORE DELETE ON `account_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'account_transactions is append-only');
                END
            """.trimIndent()
        ),

        // D7: financial_transactions
        ManagedTriggerSpec(
            name = "trg_d7_source_type",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_source_type`
                BEFORE INSERT ON `financial_transactions`
                BEGIN
                  SELECT CASE WHEN (NEW.`payment_id` IS NOT NULL AND NEW.`transaction_type` <> 'PAYMENT')
                    OR (NEW.`expense_payment_allocation_id` IS NOT NULL AND NEW.`transaction_type` <> 'EXPENSE')
                    OR (NEW.`refund_id` IS NOT NULL AND NEW.`transaction_type` <> 'REFUND')
                    OR (NEW.`account_transfer_id` IS NOT NULL AND NEW.`transaction_type` <> 'ACCOUNT_TRANSFER')
                    OR (NEW.`account_adjustment_id` IS NOT NULL AND NEW.`transaction_type` <> 'ACCOUNT_ADJUSTMENT')
                    OR (NEW.`owner_funding_transaction_id` IS NOT NULL AND NEW.`transaction_type` <> 'OWNER_FUNDING')
                    OR (NEW.`payment_id` IS NOT NULL AND NEW.`direction` <> 'IN')
                    OR (NEW.`expense_payment_allocation_id` IS NOT NULL AND NEW.`direction` <> 'OUT')
                    OR (NEW.`refund_id` IS NOT NULL AND NEW.`direction` <> 'OUT')
                    OR (NEW.`account_transfer_id` IS NOT NULL AND NEW.`direction` <> 'TRANSFER')
                    OR (NEW.`account_adjustment_id` IS NOT NULL AND NEW.`direction` <> (SELECT `direction` FROM `account_adjustments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`account_adjustment_id`))
                    OR (NEW.`owner_funding_transaction_id` IS NOT NULL AND NEW.`direction` <> (SELECT CASE WHEN `owner_transaction_type` IN ('CAPITAL_CONTRIBUTION', 'OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_funding_transaction_id`))
                  THEN RAISE(ABORT, 'financial transaction type does not match source') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d7_source_type_update",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_source_type_update`
                BEFORE UPDATE OF `business_id`, `transaction_type`, `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, `owner_funding_transaction_id`, `direction` ON `financial_transactions`
                BEGIN
                  SELECT CASE WHEN (NEW.`payment_id` IS NOT NULL AND NEW.`transaction_type` <> 'PAYMENT')
                    OR (NEW.`expense_payment_allocation_id` IS NOT NULL AND NEW.`transaction_type` <> 'EXPENSE')
                    OR (NEW.`refund_id` IS NOT NULL AND NEW.`transaction_type` <> 'REFUND')
                    OR (NEW.`account_transfer_id` IS NOT NULL AND NEW.`transaction_type` <> 'ACCOUNT_TRANSFER')
                    OR (NEW.`account_adjustment_id` IS NOT NULL AND NEW.`transaction_type` <> 'ACCOUNT_ADJUSTMENT')
                    OR (NEW.`owner_funding_transaction_id` IS NOT NULL AND NEW.`transaction_type` <> 'OWNER_FUNDING')
                    OR (NEW.`payment_id` IS NOT NULL AND NEW.`direction` <> 'IN')
                    OR (NEW.`expense_payment_allocation_id` IS NOT NULL AND NEW.`direction` <> 'OUT')
                    OR (NEW.`refund_id` IS NOT NULL AND NEW.`direction` <> 'OUT')
                    OR (NEW.`account_transfer_id` IS NOT NULL AND NEW.`direction` <> 'TRANSFER')
                    OR (NEW.`account_adjustment_id` IS NOT NULL AND NEW.`direction` <> (SELECT `direction` FROM `account_adjustments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`account_adjustment_id`))
                    OR (NEW.`owner_funding_transaction_id` IS NOT NULL AND NEW.`direction` <> (SELECT CASE WHEN `owner_transaction_type` IN ('CAPITAL_CONTRIBUTION', 'OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_funding_transaction_id`))
                  THEN RAISE(ABORT, 'financial transaction type/direction does not match source') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d7_source_amount",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_source_amount`
                BEFORE INSERT ON `financial_transactions`
                BEGIN
                  SELECT CASE WHEN
                    (NEW.`payment_id` IS NOT NULL AND (
                       NEW.`amount` <> (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                       OR NEW.`transaction_type` <> 'PAYMENT' OR NEW.`direction` <> 'IN'))
                    OR (NEW.`expense_payment_allocation_id` IS NOT NULL AND (
                       NEW.`amount` <> (SELECT `paid_amount` FROM `expense_payment_allocations` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`expense_payment_allocation_id`)
                       OR NEW.`transaction_type` <> 'EXPENSE' OR NEW.`direction` <> 'OUT'))
                    OR (NEW.`refund_id` IS NOT NULL AND (
                       NEW.`amount` <> (SELECT `refund_amount` FROM `refunds` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`refund_id`)
                       OR NEW.`transaction_type` <> 'REFUND' OR NEW.`direction` <> 'OUT'))
                    OR (NEW.`account_transfer_id` IS NOT NULL AND (
                       NEW.`amount` <> (SELECT `transfer_amount` FROM `account_transfers` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`account_transfer_id`)
                       OR NEW.`transaction_type` <> 'ACCOUNT_TRANSFER' OR NEW.`direction` <> 'TRANSFER'))
                    OR (NEW.`account_adjustment_id` IS NOT NULL AND (
                       NEW.`amount` <> (SELECT `amount` FROM `account_adjustments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`account_adjustment_id`)
                       OR NEW.`transaction_type` <> 'ACCOUNT_ADJUSTMENT'
                       OR NEW.`direction` <> (SELECT `direction` FROM `account_adjustments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`account_adjustment_id`)))
                    OR (NEW.`owner_funding_transaction_id` IS NOT NULL AND (
                       NEW.`amount` <> (SELECT `amount` FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_funding_transaction_id`)
                       OR NEW.`transaction_type` <> 'OWNER_FUNDING'
                       OR NEW.`direction` <> (SELECT CASE WHEN `owner_transaction_type` IN ('CAPITAL_CONTRIBUTION', 'OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END
                         FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_funding_transaction_id`)))
                  THEN RAISE(ABORT, 'D7 amount/type/direction must match exactly one source') END;
                  SELECT CASE WHEN NEW.`supplier_payment_id` IS NOT NULL
                  THEN RAISE(ABORT, 'D20 supplier source is deferred until F6 exists') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d7_immutable_source_update",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_immutable_source_update`
                BEFORE UPDATE ON `financial_transactions`
                WHEN NEW.`id` <> OLD.`id` OR NEW.`business_id` <> OLD.`business_id` OR NEW.`transaction_type` <> OLD.`transaction_type`
                  OR NEW.`payment_id` IS NOT OLD.`payment_id`
                  OR NEW.`expense_payment_allocation_id` IS NOT OLD.`expense_payment_allocation_id`
                  OR NEW.`refund_id` IS NOT OLD.`refund_id` OR NEW.`supplier_payment_id` IS NOT OLD.`supplier_payment_id`
                  OR NEW.`account_transfer_id` IS NOT OLD.`account_transfer_id`
                  OR NEW.`account_adjustment_id` IS NOT OLD.`account_adjustment_id`
                  OR NEW.`owner_funding_transaction_id` IS NOT OLD.`owner_funding_transaction_id`
                  OR NEW.`amount` <> OLD.`amount` OR NEW.`direction` <> OLD.`direction`
                  OR NEW.`idempotency_key` <> OLD.`idempotency_key` OR NEW.`created_at` <> OLD.`created_at`
                  OR NOT (OLD.`status` = 'POSTED' AND NEW.`status` = 'REVERSED')
                BEGIN
                  SELECT RAISE(ABORT, 'D7 source and amount are immutable; only POSTED to REVERSED is allowed');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d7_no_delete",
            tableName = "financial_transactions",
            createSql = """
                CREATE TRIGGER `trg_d7_no_delete`
                BEFORE DELETE ON `financial_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'D7 financial transaction history is immutable');
                END
            """.trimIndent()
        ),

        // D8: account_transactions
        ManagedTriggerSpec(
            name = "trg_d8_matches_posted_d7_insert",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_d8_matches_posted_d7_insert`
                BEFORE INSERT ON `account_transactions`
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `financial_transactions` ft
                    WHERE ft.`business_id` = NEW.`business_id` AND ft.`id` = NEW.`financial_transaction_id`
                      AND ft.`status` = 'POSTED' AND ft.`amount` = NEW.`amount`
                      AND (
                        (ft.`payment_id` IS NOT NULL AND NEW.`direction` = 'IN') OR
                        (ft.`expense_payment_allocation_id` IS NOT NULL AND NEW.`direction` = 'OUT') OR
                        (ft.`refund_id` IS NOT NULL AND NEW.`direction` = 'OUT') OR
                        (ft.`account_adjustment_id` IS NOT NULL AND NEW.`direction` = (SELECT `direction` FROM `account_adjustments` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_adjustment_id`)) OR
                        (ft.`owner_funding_transaction_id` IS NOT NULL AND NEW.`direction` = (SELECT CASE WHEN `owner_transaction_type` IN ('CAPITAL_CONTRIBUTION', 'OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM `owner_funding_transactions` WHERE `business_id` = ft.`business_id` AND `id` = ft.`owner_funding_transaction_id`)) OR
                        (ft.`account_transfer_id` IS NOT NULL AND EXISTS (
                           SELECT 1 FROM `account_transfers` tr WHERE tr.`business_id` = ft.`business_id` AND tr.`id` = ft.`account_transfer_id`
                           AND ((NEW.`direction` = 'OUT' AND NEW.`financial_account_id` = tr.`from_account_id`) OR (NEW.`direction` = 'IN' AND NEW.`financial_account_id` = tr.`to_account_id`))
                        ))
                      )
                  ) THEN RAISE(ABORT, 'D8 must match a POSTED D7 source, amount, and direction') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8_matches_posted_d7_update",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_d8_matches_posted_d7_update`
                BEFORE UPDATE OF `business_id`, `financial_transaction_id`, `financial_account_id`, `direction`, `amount` ON `account_transactions`
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `financial_transactions` ft
                    WHERE ft.`business_id` = NEW.`business_id` AND ft.`id` = NEW.`financial_transaction_id`
                      AND ft.`status` = 'POSTED' AND ft.`amount` = NEW.`amount`
                      AND (
                        (ft.`payment_id` IS NOT NULL AND NEW.`direction` = 'IN') OR
                        (ft.`expense_payment_allocation_id` IS NOT NULL AND NEW.`direction` = 'OUT') OR
                        (ft.`refund_id` IS NOT NULL AND NEW.`direction` = 'OUT') OR
                        (ft.`account_adjustment_id` IS NOT NULL AND NEW.`direction` = (SELECT `direction` FROM `account_adjustments` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_adjustment_id`)) OR
                        (ft.`owner_funding_transaction_id` IS NOT NULL AND NEW.`direction` = (SELECT CASE WHEN `owner_transaction_type` IN ('CAPITAL_CONTRIBUTION', 'OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM `owner_funding_transactions` WHERE `business_id` = ft.`business_id` AND `id` = ft.`owner_funding_transaction_id`)) OR
                        (ft.`account_transfer_id` IS NOT NULL AND EXISTS (
                           SELECT 1 FROM `account_transfers` tr WHERE tr.`business_id` = ft.`business_id` AND tr.`id` = ft.`account_transfer_id`
                           AND ((NEW.`direction` = 'OUT' AND NEW.`financial_account_id` = tr.`from_account_id`) OR (NEW.`direction` = 'IN' AND NEW.`financial_account_id` = tr.`to_account_id`))
                        ))
                      )
                  ) THEN RAISE(ABORT, 'D8 must match a POSTED D7 source, amount, and direction') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8_source_account_insert",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_d8_source_account_insert`
                BEFORE INSERT ON `account_transactions`
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `financial_transactions` ft
                    WHERE ft.`business_id` = NEW.`business_id` AND ft.`id` = NEW.`financial_transaction_id` AND (
                      (ft.`payment_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `payments` WHERE `business_id` = ft.`business_id` AND `id` = ft.`payment_id`))
                      OR (ft.`expense_payment_allocation_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `expense_payment_allocations` WHERE `business_id` = ft.`business_id` AND `id` = ft.`expense_payment_allocation_id`))
                      OR (ft.`refund_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `refund_account_id` FROM `refunds` WHERE `business_id` = ft.`business_id` AND `id` = ft.`refund_id`))
                      OR (ft.`account_adjustment_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `account_adjustments` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_adjustment_id`))
                      OR (ft.`owner_funding_transaction_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `owner_funding_transactions` WHERE `business_id` = ft.`business_id` AND `id` = ft.`owner_funding_transaction_id`))
                      OR (ft.`account_transfer_id` IS NOT NULL AND NEW.`financial_account_id` IN (
                        SELECT `from_account_id` FROM `account_transfers` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_transfer_id`
                        UNION ALL SELECT `to_account_id` FROM `account_transfers` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_transfer_id`))
                    )
                  ) THEN RAISE(ABORT, 'D8 account must match financial source account') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8_source_account_update",
            tableName = "account_transactions",
            createSql = """
                CREATE TRIGGER `trg_d8_source_account_update`
                BEFORE UPDATE OF `financial_account_id`, `financial_transaction_id` ON `account_transactions`
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `financial_transactions` ft
                    WHERE ft.`business_id` = NEW.`business_id` AND ft.`id` = NEW.`financial_transaction_id` AND (
                      (ft.`payment_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `payments` WHERE `business_id` = ft.`business_id` AND `id` = ft.`payment_id`))
                      OR (ft.`expense_payment_allocation_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `expense_payment_allocations` WHERE `business_id` = ft.`business_id` AND `id` = ft.`expense_payment_allocation_id`))
                      OR (ft.`refund_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `refund_account_id` FROM `refunds` WHERE `business_id` = ft.`business_id` AND `id` = ft.`refund_id`))
                      OR (ft.`account_adjustment_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `account_adjustments` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_adjustment_id`))
                      OR (ft.`owner_funding_transaction_id` IS NOT NULL AND NEW.`financial_account_id` = (SELECT `financial_account_id` FROM `owner_funding_transactions` WHERE `business_id` = ft.`business_id` AND `id` = ft.`owner_funding_transaction_id`))
                      OR (ft.`account_transfer_id` IS NOT NULL AND NEW.`financial_account_id` IN (
                        SELECT `from_account_id` FROM `account_transfers` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_transfer_id`
                        UNION ALL SELECT `to_account_id` FROM `account_transfers` WHERE `business_id` = ft.`business_id` AND `id` = ft.`account_transfer_id`))
                    )
                  ) THEN RAISE(ABORT, 'D8 account must match financial source account') END;
                END
            """.trimIndent()
        ),

        // D8A: account_adjustments
        ManagedTriggerSpec(
            name = "trg_d8a_no_direct_posted_insert",
            tableName = "account_adjustments",
            createSql = """
                CREATE TRIGGER `trg_d8a_no_direct_posted_insert`
                BEFORE INSERT ON `account_adjustments`
                WHEN NEW.`adjustment_status` = 'POSTED'
                BEGIN
                  SELECT RAISE(ABORT, 'account adjustment must be posted through posting transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8a_owner_approval_insert",
            tableName = "account_adjustments",
            createSql = """
                CREATE TRIGGER `trg_d8a_owner_approval_insert`
                BEFORE INSERT ON `account_adjustments`
                WHEN NEW.`adjustment_status` IN ('APPROVED', 'POSTED')
                BEGIN
                  SELECT CASE WHEN NEW.`approved_by_user_id` IS NULL OR NEW.`approved_at` IS NULL
                    OR (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D8A approval requires ACTIVE OWNER and timestamp') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8a_owner_approval",
            tableName = "account_adjustments",
            createSql = """
                CREATE TRIGGER `trg_d8a_owner_approval`
                BEFORE UPDATE OF `adjustment_status` ON `account_adjustments`
                WHEN NEW.`adjustment_status` IN ('APPROVED', 'POSTED')
                BEGIN
                  SELECT CASE WHEN (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                    OR NEW.`approved_at` IS NULL
                  THEN RAISE(ABORT, 'D8A approval requires ACTIVE OWNER and timestamp') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d8a_posted_requires_posting",
            tableName = "account_adjustments",
            createSql = """
                CREATE TRIGGER `trg_d8a_posted_requires_posting`
                BEFORE UPDATE OF `adjustment_status` ON `account_adjustments`
                WHEN NEW.`adjustment_status` = 'POSTED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `financial_transactions` WHERE `business_id` = NEW.`business_id` AND `account_adjustment_id` = NEW.`id` AND `transaction_type` = 'ACCOUNT_ADJUSTMENT' AND `status` = 'POSTED' AND `amount` = NEW.`amount`) <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id` WHERE ft.`business_id` = NEW.`business_id` AND ft.`account_adjustment_id` = NEW.`id` AND at.`direction` = NEW.`direction` AND at.`amount` = NEW.`amount`) <> 1
                  THEN RAISE(ABORT, 'posted adjustment requires one matching D7 and D8 posting') END;
                END
            """.trimIndent()
        ),

        // D10/D11: expenses & expense_payment_allocations
        ManagedTriggerSpec(
            name = "trg_d11_expense_total_not_below_confirmed",
            tableName = "expenses",
            createSql = """
                CREATE TRIGGER `trg_d11_expense_total_not_below_confirmed`
                BEFORE UPDATE OF `total_amount` ON `expenses`
                BEGIN
                  SELECT CASE WHEN NEW.`total_amount` < COALESCE((SELECT SUM(`paid_amount`) FROM `expense_payment_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `expense_id` = NEW.`id` AND `payment_status` = 'CONFIRMED'), 0)
                  THEN RAISE(ABORT, 'expense total cannot be lower than confirmed payments') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d11_no_direct_confirmed_insert",
            tableName = "expense_payment_allocations",
            createSql = """
                CREATE TRIGGER `trg_d11_no_direct_confirmed_insert`
                BEFORE INSERT ON `expense_payment_allocations`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT RAISE(ABORT, 'expense payment must be confirmed through posting transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d11_confirm_requires_posting",
            tableName = "expense_payment_allocations",
            createSql = """
                CREATE TRIGGER `trg_d11_confirm_requires_posting`
                BEFORE UPDATE OF `payment_status` ON `expense_payment_allocations`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `financial_transactions` WHERE `business_id` = NEW.`business_id` AND `expense_payment_allocation_id` = NEW.`id` AND `transaction_type` = 'EXPENSE' AND `status` = 'POSTED' AND `amount` = NEW.`paid_amount`) <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id` WHERE ft.`business_id` = NEW.`business_id` AND ft.`expense_payment_allocation_id` = NEW.`id` AND at.`direction` = 'OUT' AND at.`amount` = NEW.`paid_amount`) <> 1
                  THEN RAISE(ABORT, 'confirmed expense allocation requires one matching D7 and D8 OUT posting') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d11_expense_total_limit_insert",
            tableName = "expense_payment_allocations",
            createSql = """
                CREATE TRIGGER `trg_d11_expense_total_limit_insert`
                BEFORE INSERT ON `expense_payment_allocations`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`paid_amount`) FROM `expense_payment_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `expense_id` = NEW.`expense_id` AND `payment_status` = 'CONFIRMED'), 0) + NEW.`paid_amount` >
                    (SELECT `total_amount` FROM `expenses` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`expense_id`)
                  THEN RAISE(ABORT, 'confirmed expense allocations exceed expense total') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d11_expense_total_limit_update",
            tableName = "expense_payment_allocations",
            createSql = """
                CREATE TRIGGER `trg_d11_expense_total_limit_update`
                BEFORE UPDATE OF `business_id`, `expense_id`, `paid_amount`, `payment_status` ON `expense_payment_allocations`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`paid_amount`) FROM `expense_payment_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `expense_id` = NEW.`expense_id` AND `payment_status` = 'CONFIRMED' AND `id` <> OLD.`id`), 0) + NEW.`paid_amount` >
                    (SELECT `total_amount` FROM `expenses` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`expense_id`)
                  THEN RAISE(ABORT, 'confirmed expense allocations exceed expense total') END;
                END
            """.trimIndent()
        ),

        // D14: receivable_write_offs
        ManagedTriggerSpec(
            name = "trg_d14_writeoff_limit",
            tableName = "receivable_write_offs",
            createSql = """
                CREATE TRIGGER `trg_d14_writeoff_limit`
                BEFORE INSERT ON `receivable_write_offs`
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`amount`) FROM `receivable_write_offs` WHERE `business_id` = NEW.`business_id` AND `receivable_id` = NEW.`receivable_id`), 0) + NEW.`amount` >
                    (SELECT `outstanding_amount` FROM `receivables` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`receivable_id`)
                  THEN RAISE(ABORT, 'write-off exceeds receivable outstanding') END;
                  SELECT CASE WHEN (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'write-off requires ACTIVE OWNER approval') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d14_writeoff_limit_update",
            tableName = "receivable_write_offs",
            createSql = """
                CREATE TRIGGER `trg_d14_writeoff_limit_update`
                BEFORE UPDATE OF `amount`, `receivable_id` ON `receivable_write_offs`
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`amount`) FROM `receivable_write_offs` WHERE `business_id` = NEW.`business_id` AND `receivable_id` = NEW.`receivable_id` AND `id` <> OLD.`id`), 0) + NEW.`amount` >
                    (SELECT `outstanding_amount` FROM `receivables` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`receivable_id`)
                  THEN RAISE(ABORT, 'write-off exceeds receivable outstanding') END;
                END
            """.trimIndent()
        ),

        // D16 & D17: customer_deposit_transactions & customer_deposit_transfers
        ManagedTriggerSpec(
            name = "trg_d16_nonnegative_balance",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d16_nonnegative_balance`
                BEFORE INSERT ON `customer_deposit_transactions`
                BEGIN
                  SELECT CASE WHEN NEW.`direction` = 'OUT' AND COALESCE((SELECT SUM(CASE `direction` WHEN 'IN' THEN `amount` ELSE -`amount` END) FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `deposit_id` = NEW.`deposit_id`), 0) < NEW.`amount`
                  THEN RAISE(ABORT, 'customer deposit balance cannot be negative') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d16_reversal_validate",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d16_reversal_validate`
                BEFORE INSERT ON `customer_deposit_transactions`
                WHEN NEW.`transaction_type` = 'REVERSAL'
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `customer_deposit_transactions` o
                    WHERE o.`business_id` = NEW.`business_id` AND o.`id` = NEW.`reference_transaction_id`
                      AND o.`deposit_id` = NEW.`deposit_id` AND o.`amount` = NEW.`amount`
                      AND o.`direction` <> NEW.`direction` AND o.`transaction_type` <> 'REVERSAL'
                  ) THEN RAISE(ABORT, 'D16 reversal must fully reverse one matching original transaction') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d16_transfer_validate",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d16_transfer_validate`
                BEFORE INSERT ON `customer_deposit_transactions`
                WHEN NEW.`transaction_type` = 'TRANSFER'
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `customer_deposit_transfers` h
                    WHERE h.`business_id` = NEW.`business_id` AND h.`id` = NEW.`deposit_transfer_id`
                      AND h.`amount` = NEW.`amount`
                      AND ((NEW.`direction` = 'OUT' AND NEW.`deposit_id` = h.`source_deposit_id`)
                        OR (NEW.`direction` = 'IN' AND NEW.`deposit_id` = h.`destination_deposit_id`))
                  ) THEN RAISE(ABORT, 'D16 TRANSFER must match D17 header/source/destination/amount') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d16_topup_requires_confirmed_payment",
            tableName = "customer_deposit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d16_topup_requires_confirmed_payment`
                BEFORE INSERT ON `customer_deposit_transactions`
                WHEN NEW.`transaction_type` = 'TOP_UP'
                BEGIN
                  SELECT CASE WHEN (SELECT `payment_status` FROM `payments`
                    WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`source_payment_id`) NOT IN ('PENDING', 'CONFIRMED')
                    OR NOT EXISTS (SELECT 1 FROM `financial_transactions` ft WHERE ft.`business_id` = NEW.`business_id`
                      AND ft.`payment_id` = NEW.`source_payment_id` AND ft.`status` = 'POSTED')
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft
                        ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id`
                        WHERE ft.`business_id` = NEW.`business_id` AND ft.`payment_id` = NEW.`source_payment_id` AND ft.`status` = 'POSTED') <> 1
                  THEN RAISE(ABORT, 'D16 TOP_UP requires pending/confirmed payment with posted D7/D8') END;
                  SELECT CASE WHEN NEW.`settlement_id` IS NOT (SELECT `settlement_id` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`source_payment_id`)
                  THEN RAISE(ABORT, 'D16 TOP_UP settlement must match source D3 settlement') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d17_completed_pair_insert",
            tableName = "customer_deposit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d17_completed_pair_insert`
                BEFORE INSERT ON `customer_deposit_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'create paired deposit ledger rows before completing transfer');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d17_active_owner_approval",
            tableName = "customer_deposit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d17_active_owner_approval`
                BEFORE INSERT ON `customer_deposit_transfers`
                BEGIN
                  SELECT CASE WHEN (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D17 transfer requires ACTIVE OWNER approval') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d17_completed_pair",
            tableName = "customer_deposit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d17_completed_pair`
                BEFORE UPDATE OF `transfer_status` ON `customer_deposit_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `deposit_transfer_id` = NEW.`id`) <> 2
                    OR (SELECT COUNT(*) FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `deposit_transfer_id` = NEW.`id` AND `direction` = 'OUT' AND `deposit_id` = NEW.`source_deposit_id` AND `amount` = NEW.`amount`) <> 1
                    OR (SELECT COUNT(*) FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `deposit_transfer_id` = NEW.`id` AND `direction` = 'IN' AND `deposit_id` = NEW.`destination_deposit_id` AND `amount` = NEW.`amount`) <> 1
                  THEN RAISE(ABORT, 'completed deposit transfer requires matching OUT/IN pair') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d17_completed_immutable",
            tableName = "customer_deposit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d17_completed_immutable`
                BEFORE UPDATE ON `customer_deposit_transfers`
                WHEN OLD.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'completed deposit transfer is immutable');
                END
            """.trimIndent()
        ),

        // D19 & D19A: customer_credit_transactions & customer_credit_transfers
        ManagedTriggerSpec(
            name = "trg_d19_nonnegative_balance",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d19_nonnegative_balance`
                BEFORE INSERT ON `customer_credit_transactions`
                BEGIN
                  SELECT CASE WHEN NEW.`direction` = 'OUT' AND COALESCE((SELECT SUM(CASE `direction` WHEN 'IN' THEN `amount` ELSE -`amount` END) FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `credit_id` = NEW.`credit_id`), 0) < NEW.`amount`
                  THEN RAISE(ABORT, 'customer credit balance cannot be negative') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19_reversal_validate",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d19_reversal_validate`
                BEFORE INSERT ON `customer_credit_transactions`
                WHEN NEW.`transaction_type` = 'REVERSAL'
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `customer_credit_transactions` o
                    WHERE o.`business_id` = NEW.`business_id` AND o.`id` = NEW.`reference_transaction_id`
                      AND o.`credit_id` = NEW.`credit_id` AND o.`amount` = NEW.`amount`
                      AND o.`direction` <> NEW.`direction` AND o.`transaction_type` <> 'REVERSAL'
                  ) THEN RAISE(ABORT, 'D19 reversal must fully reverse one matching original transaction') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19_transfer_validate",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d19_transfer_validate`
                BEFORE INSERT ON `customer_credit_transactions`
                WHEN NEW.`transaction_type` = 'TRANSFER'
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `customer_credit_transfers` h
                    WHERE h.`business_id` = NEW.`business_id` AND h.`id` = NEW.`credit_transfer_id`
                      AND h.`amount` = NEW.`amount`
                      AND ((NEW.`direction` = 'OUT' AND NEW.`credit_id` = h.`source_credit_id`)
                        OR (NEW.`direction` = 'IN' AND NEW.`credit_id` = h.`destination_credit_id`))
                  ) THEN RAISE(ABORT, 'D19 TRANSFER must match D19A header/source/destination/amount') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19_topup_requires_confirmed_payment",
            tableName = "customer_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_d19_topup_requires_confirmed_payment`
                BEFORE INSERT ON `customer_credit_transactions`
                WHEN NEW.`transaction_type` = 'TOP_UP'
                BEGIN
                  SELECT CASE WHEN (SELECT `payment_status` FROM `payments`
                    WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`source_payment_id`) NOT IN ('PENDING', 'CONFIRMED')
                    OR NOT EXISTS (SELECT 1 FROM `financial_transactions` ft WHERE ft.`business_id` = NEW.`business_id`
                      AND ft.`payment_id` = NEW.`source_payment_id` AND ft.`status` = 'POSTED')
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft
                        ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id`
                        WHERE ft.`business_id` = NEW.`business_id` AND ft.`payment_id` = NEW.`source_payment_id` AND ft.`status` = 'POSTED') <> 1
                  THEN RAISE(ABORT, 'D19 TOP_UP requires pending/confirmed payment with posted D7/D8') END;
                  SELECT CASE WHEN NEW.`settlement_id` IS NOT (SELECT `settlement_id` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`source_payment_id`)
                  THEN RAISE(ABORT, 'D19 TOP_UP settlement must match source D3 settlement') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19a_completed_pair_insert",
            tableName = "customer_credit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d19a_completed_pair_insert`
                BEFORE INSERT ON `customer_credit_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'create paired credit ledger rows before completing transfer');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19a_completed_pair",
            tableName = "customer_credit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d19a_completed_pair`
                BEFORE UPDATE OF `transfer_status` ON `customer_credit_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `credit_transfer_id` = NEW.`id`) <> 2
                    OR (SELECT COUNT(*) FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `credit_transfer_id` = NEW.`id` AND `direction` = 'OUT' AND `credit_id` = NEW.`source_credit_id` AND `amount` = NEW.`amount`) <> 1
                    OR (SELECT COUNT(*) FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `credit_transfer_id` = NEW.`id` AND `direction` = 'IN' AND `credit_id` = NEW.`destination_credit_id` AND `amount` = NEW.`amount`) <> 1
                  THEN RAISE(ABORT, 'completed credit transfer requires matching OUT/IN pair') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19a_completed_owner_approval",
            tableName = "customer_credit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d19a_completed_owner_approval`
                BEFORE UPDATE OF `transfer_status` ON `customer_credit_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT CASE WHEN NEW.`approved_by_user_id` IS NULL OR NEW.`completed_at` IS NULL
                    OR (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D19A completion requires ACTIVE OWNER approval and timestamp') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d19a_completed_immutable",
            tableName = "customer_credit_transfers",
            createSql = """
                CREATE TRIGGER `trg_d19a_completed_immutable`
                BEFORE UPDATE ON `customer_credit_transfers`
                WHEN OLD.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'completed credit transfer is immutable');
                END
            """.trimIndent()
        ),

        // D21: account_transfers
        ManagedTriggerSpec(
            name = "trg_d21_completed_pair_insert",
            tableName = "account_transfers",
            createSql = """
                CREATE TRIGGER `trg_d21_completed_pair_insert`
                BEFORE INSERT ON `account_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'create D7 and D8 postings before completing account transfer');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d21_completed_pair",
            tableName = "account_transfers",
            createSql = """
                CREATE TRIGGER `trg_d21_completed_pair`
                BEFORE UPDATE OF `transfer_status` ON `account_transfers`
                WHEN NEW.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `financial_transactions` WHERE `business_id` = NEW.`business_id` AND `account_transfer_id` = NEW.`id` AND `transaction_type` = 'ACCOUNT_TRANSFER' AND `status` = 'POSTED') <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id` WHERE ft.`business_id` = NEW.`business_id` AND ft.`account_transfer_id` = NEW.`id` AND ((at.`direction` = 'OUT' AND at.`financial_account_id` = NEW.`from_account_id`) OR (at.`direction` = 'IN' AND at.`financial_account_id` = NEW.`to_account_id`)) AND at.`amount` = NEW.`transfer_amount`) <> 2
                  THEN RAISE(ABORT, 'completed account transfer requires one D7 and matching two D8 postings') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d21_completed_immutable",
            tableName = "account_transfers",
            createSql = """
                CREATE TRIGGER `trg_d21_completed_immutable`
                BEFORE UPDATE ON `account_transfers`
                WHEN OLD.`transfer_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'completed account transfer is immutable');
                END
            """.trimIndent()
        ),

        // D22: owner_funding_transactions
        ManagedTriggerSpec(
            name = "trg_d22_no_direct_posted_insert",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_no_direct_posted_insert`
                BEFORE INSERT ON `owner_funding_transactions`
                WHEN NEW.`transaction_status` = 'POSTED'
                BEGIN
                  SELECT RAISE(ABORT, 'owner funding must be posted through posting transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_owner_approval_insert",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_owner_approval_insert`
                BEFORE INSERT ON `owner_funding_transactions`
                WHEN NEW.`transaction_status` IN ('APPROVED', 'POSTED')
                BEGIN
                  SELECT CASE WHEN NEW.`approved_by_user_id` IS NULL OR NEW.`approved_at` IS NULL
                    OR (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D22 approval requires ACTIVE OWNER and timestamp') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_active_owner_insert",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_active_owner_insert`
                BEFORE INSERT ON `owner_funding_transactions`
                BEGIN
                  SELECT CASE WHEN (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'owner funding requires an ACTIVE OWNER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_active_owner_update",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_active_owner_update`
                BEFORE UPDATE OF `owner_user_id`, `business_id` ON `owner_funding_transactions`
                BEGIN
                  SELECT CASE WHEN (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`owner_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'owner funding requires an ACTIVE OWNER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_owner_funding_caps",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_owner_funding_caps`
                BEFORE INSERT ON `owner_funding_transactions`
                WHEN NEW.`transaction_status` = 'POSTED'
                BEGIN
                  SELECT CASE WHEN NEW.`owner_transaction_type` = 'CAPITAL_RETURN' AND NEW.`amount` >
                    COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'CAPITAL_CONTRIBUTION' AND `transaction_status` = 'POSTED'), 0)
                    - COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'CAPITAL_RETURN' AND `transaction_status` = 'POSTED'), 0)
                  THEN RAISE(ABORT, 'capital return exceeds net contribution') END;
                  SELECT CASE WHEN NEW.`owner_transaction_type` = 'OWNER_LOAN_REPAYMENT' AND NEW.`amount` >
                    COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'OWNER_LOAN_RECEIVED' AND `transaction_status` = 'POSTED'), 0)
                    - COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'OWNER_LOAN_REPAYMENT' AND `transaction_status` = 'POSTED'), 0)
                  THEN RAISE(ABORT, 'owner loan repayment exceeds outstanding loan') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_owner_funding_caps_update",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_owner_funding_caps_update`
                BEFORE UPDATE OF `business_id`, `transaction_status`, `amount`, `owner_transaction_type`, `owner_user_id` ON `owner_funding_transactions`
                WHEN NEW.`transaction_status` = 'POSTED'
                BEGIN
                  SELECT CASE WHEN NEW.`owner_transaction_type` = 'CAPITAL_RETURN' AND NEW.`amount` >
                    COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'CAPITAL_CONTRIBUTION' AND `transaction_status` = 'POSTED' AND `id` <> OLD.`id`), 0)
                    - COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'CAPITAL_RETURN' AND `transaction_status` = 'POSTED' AND `id` <> OLD.`id`), 0)
                  THEN RAISE(ABORT, 'capital return exceeds net contribution') END;
                  SELECT CASE WHEN NEW.`owner_transaction_type` = 'OWNER_LOAN_REPAYMENT' AND NEW.`amount` >
                    COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'OWNER_LOAN_RECEIVED' AND `transaction_status` = 'POSTED' AND `id` <> OLD.`id`), 0)
                    - COALESCE((SELECT SUM(`amount`) FROM `owner_funding_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_user_id` = NEW.`owner_user_id` AND `owner_transaction_type` = 'OWNER_LOAN_REPAYMENT' AND `transaction_status` = 'POSTED' AND `id` <> OLD.`id`), 0)
                  THEN RAISE(ABORT, 'owner loan repayment exceeds outstanding loan') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_owner_approval",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_owner_approval`
                BEFORE UPDATE OF `transaction_status` ON `owner_funding_transactions`
                WHEN NEW.`transaction_status` IN ('APPROVED', 'POSTED')
                BEGIN
                  SELECT CASE WHEN (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                    OR NEW.`approved_at` IS NULL
                  THEN RAISE(ABORT, 'D22 approval requires ACTIVE OWNER and timestamp') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d22_posted_requires_posting",
            tableName = "owner_funding_transactions",
            createSql = """
                CREATE TRIGGER `trg_d22_posted_requires_posting`
                BEFORE UPDATE OF `transaction_status` ON `owner_funding_transactions`
                WHEN NEW.`transaction_status` = 'POSTED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `financial_transactions` WHERE `business_id` = NEW.`business_id` AND `owner_funding_transaction_id` = NEW.`id` AND `transaction_type` = 'OWNER_FUNDING' AND `status` = 'POSTED' AND `amount` = NEW.`amount`) <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id` WHERE ft.`business_id` = NEW.`business_id` AND ft.`owner_funding_transaction_id` = NEW.`id` AND at.`amount` = NEW.`amount`) <> 1
                  THEN RAISE(ABORT, 'posted owner funding requires one matching D7 and D8 posting') END;
                END
            """.trimIndent()
        ),

        // D23: cash_counts
        ManagedTriggerSpec(
            name = "trg_d23_initial_state",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_initial_state`
                BEFORE INSERT ON `cash_counts`
                WHEN (NEW.`variance_amount` = 0 AND NEW.`count_status` <> 'RECORDED')
                  OR (NEW.`variance_amount` <> 0 AND NEW.`count_status` <> 'PENDING_APPROVAL')
                  OR NEW.`approved_by_user_id` IS NOT NULL OR NEW.`approved_at` IS NOT NULL
                  OR NEW.`account_adjustment_id` IS NOT NULL
                BEGIN
                  SELECT RAISE(ABORT, 'D23 must start RECORDED for zero variance or PENDING_APPROVAL for nonzero variance');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d23_petty_cash_only",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_petty_cash_only`
                BEFORE INSERT ON `cash_counts`
                BEGIN
                  SELECT CASE WHEN (SELECT `account_type` FROM `financial_accounts` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`financial_account_id`) <> 'PETTY_CASH'
                  THEN RAISE(ABORT, 'cash count only supports PETTY_CASH account') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d23_petty_cash_only_update",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_petty_cash_only_update`
                BEFORE UPDATE OF `financial_account_id` ON `cash_counts`
                BEGIN
                  SELECT CASE WHEN (SELECT `account_type` FROM `financial_accounts` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`financial_account_id`) <> 'PETTY_CASH'
                  THEN RAISE(ABORT, 'cash count only supports PETTY_CASH account') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d23_state_transition",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_state_transition`
                BEFORE UPDATE OF `count_status` ON `cash_counts`
                WHEN NOT (OLD.`count_status` = 'PENDING_APPROVAL' AND NEW.`count_status` IN ('ADJUSTED', 'REJECTED'))
                BEGIN
                  SELECT RAISE(ABORT, 'invalid D23 cash count state transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d23_facts_immutable",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_facts_immutable`
                BEFORE UPDATE ON `cash_counts`
                WHEN NEW.`id` <> OLD.`id` OR NEW.`business_id` <> OLD.`business_id` OR NEW.`cash_count_number` <> OLD.`cash_count_number`
                  OR NEW.`financial_account_id` <> OLD.`financial_account_id`
                  OR NEW.`ledger_balance_snapshot` <> OLD.`ledger_balance_snapshot` OR NEW.`physical_amount` <> OLD.`physical_amount`
                  OR NEW.`variance_amount` <> OLD.`variance_amount` OR NEW.`counted_by_user_id` <> OLD.`counted_by_user_id`
                  OR NEW.`counted_at` <> OLD.`counted_at` OR NEW.`reason` <> OLD.`reason`
                  OR NEW.`evidence_reference` IS NOT OLD.`evidence_reference` OR NEW.`created_at` <> OLD.`created_at`
                BEGIN
                  SELECT RAISE(ABORT, 'D23 count facts are immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d23_approval_validate",
            tableName = "cash_counts",
            createSql = """
                CREATE TRIGGER `trg_d23_approval_validate`
                BEFORE UPDATE OF `count_status` ON `cash_counts`
                WHEN NEW.`count_status` IN ('ADJUSTED', 'REJECTED')
                BEGIN
                  SELECT CASE WHEN NEW.`approved_by_user_id` IS NULL OR NEW.`approved_at` IS NULL
                    OR (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D23 nonzero variance requires ACTIVE OWNER approval') END;
                  SELECT CASE WHEN NEW.`count_status` = 'ADJUSTED' AND NOT EXISTS (
                    SELECT 1 FROM `account_adjustments` a
                    WHERE a.`business_id` = NEW.`business_id` AND a.`id` = NEW.`account_adjustment_id`
                      AND a.`financial_account_id` = NEW.`financial_account_id`
                      AND a.`adjustment_category` = 'CASH_VARIANCE' AND a.`adjustment_status` = 'POSTED'
                      AND a.`amount` = ABS(NEW.`variance_amount`)
                      AND a.`direction` = CASE WHEN NEW.`variance_amount` > 0 THEN 'IN' ELSE 'OUT' END
                  ) THEN RAISE(ABORT, 'D23 ADJUSTED requires matching POSTED D8A CASH_VARIANCE') END;
                  SELECT CASE WHEN NEW.`count_status` = 'REJECTED' AND NEW.`account_adjustment_id` IS NOT NULL
                  THEN RAISE(ABORT, 'D23 rejected count cannot post adjustment') END;
                END
            """.trimIndent()
        )
    )
}

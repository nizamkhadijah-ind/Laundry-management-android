package com.nizamkhadijah.laundrymanagement.data.local.database

internal object DomainDCanonicalTriggersPart2 {

    val specs: List<ManagedTriggerSpec> = listOf(
        // D3A: payment_settlements
        ManagedTriggerSpec(
            name = "trg_d3a_no_direct_terminal_insert",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_no_direct_terminal_insert`
                BEFORE INSERT ON `payment_settlements`
                WHEN NEW.`settlement_status` <> 'OPEN'
                BEGIN
                  SELECT RAISE(ABORT, 'D3A must start OPEN');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3a_state_transition",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_state_transition`
                BEFORE UPDATE OF `settlement_status` ON `payment_settlements`
                WHEN NOT (OLD.`settlement_status` = 'OPEN' AND NEW.`settlement_status` IN ('COMPLETED', 'CANCELLED'))
                BEGIN
                  SELECT RAISE(ABORT, 'invalid D3A settlement state transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3a_settlement_complete",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_settlement_complete`
                BEFORE UPDATE OF `settlement_status` ON `payment_settlements`
                WHEN NEW.`settlement_status` = 'COMPLETED'
                BEGIN
                  SELECT CASE WHEN EXISTS (SELECT 1 FROM `payments`
                    WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id` AND `payment_status` = 'PENDING')
                  THEN RAISE(ABORT, 'D3A cannot complete while a payment component is PENDING') END;
                  SELECT CASE WHEN NOT EXISTS (SELECT 1 FROM `payments`
                    WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id` AND `payment_status` = 'CONFIRMED')
                    AND NOT EXISTS (SELECT 1 FROM `customer_deposit_transactions`
                      WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id`
                        AND `transaction_type` = 'PAYMENT' AND `direction` = 'OUT')
                    AND NOT EXISTS (SELECT 1 FROM `customer_credit_transactions`
                      WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id`
                        AND `transaction_type` = 'PAYMENT' AND `direction` = 'OUT')
                  THEN RAISE(ABORT, 'D3A requires a confirmed cash payment or a posted deposit/credit usage') END;
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM `payments` p WHERE p.`business_id` = NEW.`business_id` AND p.`settlement_id` = NEW.`id`
                      AND p.`payment_status` = 'CONFIRMED'
                      AND (EXISTS (SELECT 1 FROM `payment_order_allocations` pa
                           WHERE pa.`business_id` = p.`business_id` AND pa.`payment_id` = p.`id` AND pa.`allocation_status` = 'PENDING')
                        OR p.`net_received_amount` <> (
                        COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_order_allocations`
                          WHERE `business_id` = p.`business_id` AND `payment_id` = p.`id` AND `allocation_status` IN ('PENDING', 'CONFIRMED')), 0)
                        + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_deposit_allocations`
                          WHERE `business_id` = p.`business_id` AND `payment_id` = p.`id`), 0)
                        + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_credit_allocations`
                          WHERE `business_id` = p.`business_id` AND `payment_id` = p.`id`), 0)))
                  ) THEN RAISE(ABORT, 'D3A confirmed payment components must be fully allocated and approved') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3a_cancel_guard",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_cancel_guard`
                BEFORE UPDATE OF `settlement_status` ON `payment_settlements`
                WHEN NEW.`settlement_status` = 'CANCELLED'
                BEGIN
                  SELECT CASE WHEN EXISTS (SELECT 1 FROM `payments`
                    WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id`
                      AND (`payment_status` = 'CONFIRMED' OR EXISTS (
                        SELECT 1 FROM `financial_transactions` WHERE `business_id` = NEW.`business_id`
                          AND `payment_id` = `payments`.`id` AND `status` = 'POSTED')))
                  THEN RAISE(ABORT, 'D3A with confirmed money/posting cannot be cancelled') END;
                  SELECT CASE WHEN EXISTS (SELECT 1 FROM `payment_order_allocations` a
                    JOIN `payments` p ON p.`business_id` = a.`business_id` AND p.`id` = a.`payment_id`
                    WHERE p.`business_id` = NEW.`business_id` AND p.`settlement_id` = NEW.`id`)
                    OR EXISTS (SELECT 1 FROM `payment_deposit_allocations` a
                      JOIN `payments` p ON p.`business_id` = a.`business_id` AND p.`id` = a.`payment_id`
                      WHERE p.`business_id` = NEW.`business_id` AND p.`settlement_id` = NEW.`id`)
                    OR EXISTS (SELECT 1 FROM `payment_credit_allocations` a
                      JOIN `payments` p ON p.`business_id` = a.`business_id` AND p.`id` = a.`payment_id`
                      WHERE p.`business_id` = NEW.`business_id` AND p.`settlement_id` = NEW.`id`)
                    OR EXISTS (SELECT 1 FROM `customer_deposit_transactions`
                      WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id`)
                    OR EXISTS (SELECT 1 FROM `customer_credit_transactions`
                      WHERE `business_id` = NEW.`business_id` AND `settlement_id` = NEW.`id`)
                  THEN RAISE(ABORT, 'D3A with allocations cannot be cancelled') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3a_terminal_immutable",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_terminal_immutable`
                BEFORE UPDATE ON `payment_settlements`
                WHEN OLD.`settlement_status` IN ('COMPLETED', 'CANCELLED')
                BEGIN
                  SELECT RAISE(ABORT, 'terminal D3A settlement is immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3a_completed_immutable",
            tableName = "payment_settlements",
            createSql = """
                CREATE TRIGGER `trg_d3a_completed_immutable`
                BEFORE UPDATE ON `payment_settlements`
                WHEN OLD.`settlement_status` = 'COMPLETED'
                BEGIN
                  SELECT RAISE(ABORT, 'completed D3A settlement is immutable');
                END
            """.trimIndent()
        ),

        // D3: payments
        ManagedTriggerSpec(
            name = "trg_d3_initial_state",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_initial_state`
                BEFORE INSERT ON `payments`
                WHEN NEW.`payment_status` <> 'PENDING'
                BEGIN
                  SELECT RAISE(ABORT, 'D3 payment must start PENDING and be confirmed through posting');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_no_direct_confirmed_insert",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_no_direct_confirmed_insert`
                BEFORE INSERT ON `payments`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT RAISE(ABORT, 'payment must be confirmed through posting transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_non_cash_no_change_insert",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_non_cash_no_change_insert`
                BEFORE INSERT ON `payments`
                WHEN (SELECT `method_type` FROM `payment_methods` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_method_id`) <> 'CASH'
                  AND NEW.`change_amount` <> 0
                BEGIN
                  SELECT RAISE(ABORT, 'non-cash D3 payment cannot contain change');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_account_active_insert",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_account_active_insert`
                BEFORE INSERT ON `payments`
                BEGIN
                  SELECT CASE WHEN (SELECT `status` FROM `financial_accounts`
                    WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`financial_account_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D3 requires ACTIVE financial account') END;
                  SELECT CASE WHEN (SELECT `default_account_id` FROM `payment_methods`
                    WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_method_id`) IS NOT NULL
                    AND NEW.`financial_account_id` IS NOT (SELECT `default_account_id` FROM `payment_methods`
                      WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_method_id`)
                  THEN RAISE(ABORT, 'D3 account must match payment method default account') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_confirmation_actor",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_confirmation_actor`
                BEFORE UPDATE OF `payment_status` ON `payments`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT CASE WHEN NEW.`confirmed_by_user_id` IS NULL OR NEW.`confirmed_at` IS NULL
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`confirmed_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D3 confirmation requires ACTIVE user and timestamp') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_payment_state_transition",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_payment_state_transition`
                BEFORE UPDATE OF `payment_status` ON `payments`
                WHEN NOT (OLD.`payment_status` = NEW.`payment_status`
                  OR (OLD.`payment_status` = 'PENDING' AND NEW.`payment_status` IN ('CONFIRMED', 'REJECTED'))
                  OR (OLD.`payment_status` = 'CONFIRMED' AND NEW.`payment_status` = 'REVERSED'))
                BEGIN
                  SELECT RAISE(ABORT, 'invalid D3 payment state transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_non_cash_no_change_update",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_non_cash_no_change_update`
                BEFORE UPDATE OF `payment_method_id`, `change_amount` ON `payments`
                WHEN (SELECT `method_type` FROM `payment_methods` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_method_id`) <> 'CASH'
                  AND NEW.`change_amount` <> 0
                BEGIN
                  SELECT RAISE(ABORT, 'non-cash D3 payment cannot contain change');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_confirm_requires_posting",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_confirm_requires_posting`
                BEFORE UPDATE OF `payment_status` ON `payments`
                WHEN NEW.`payment_status` = 'CONFIRMED'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `financial_transactions` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`id` AND `transaction_type` = 'PAYMENT' AND `status` = 'POSTED' AND `amount` = NEW.`net_received_amount`) <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id` WHERE ft.`business_id` = NEW.`business_id` AND ft.`payment_id` = NEW.`id` AND at.`direction` = 'IN' AND at.`amount` = NEW.`net_received_amount`) <> 1
                  THEN RAISE(ABORT, 'confirmed payment requires one matching D7 and D8 IN posting') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_reverse_requires_no_paid_refund",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_reverse_requires_no_paid_refund`
                BEFORE UPDATE OF `payment_status` ON `payments`
                WHEN NEW.`payment_status` = 'REVERSED'
                BEGIN
                  SELECT CASE WHEN EXISTS (SELECT 1 FROM `refunds`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`id` AND `refund_status` = 'PAID')
                  THEN RAISE(ABORT, 'D3 cannot be reversed after a PAID refund') END;
                  SELECT CASE WHEN EXISTS (SELECT 1 FROM `financial_transactions`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`id` AND `status` <> 'REVERSED')
                  THEN RAISE(ABORT, 'D3 reversal requires D7 to be REVERSED in the same transaction') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_payment_facts_immutable",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_payment_facts_immutable`
                BEFORE UPDATE ON `payments`
                WHEN NEW.`id` <> OLD.`id` OR NEW.`business_id` <> OLD.`business_id` OR NEW.`payment_number` <> OLD.`payment_number`
                  OR NEW.`idempotency_key` <> OLD.`idempotency_key` OR NEW.`payload_hash` <> OLD.`payload_hash`
                  OR NEW.`settlement_id` <> OLD.`settlement_id` OR NEW.`payer_customer_id` IS NOT OLD.`payer_customer_id`
                  OR NEW.`payment_method_id` <> OLD.`payment_method_id` OR NEW.`financial_account_id` <> OLD.`financial_account_id`
                  OR NEW.`payer_name` IS NOT OLD.`payer_name` OR NEW.`payer_type` <> OLD.`payer_type`
                  OR NEW.`received_amount` <> OLD.`received_amount` OR NEW.`change_amount` <> OLD.`change_amount`
                  OR NEW.`net_received_amount` <> OLD.`net_received_amount` OR NEW.`reference_number` IS NOT OLD.`reference_number`
                  OR NEW.`received_by_user_id` <> OLD.`received_by_user_id` OR NEW.`received_at` <> OLD.`received_at`
                  OR NEW.`notes` IS NOT OLD.`notes`
                BEGIN
                  SELECT RAISE(ABORT, 'D3 payment facts are immutable after receipt');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d3_confirmed_metadata_immutable",
            tableName = "payments",
            createSql = """
                CREATE TRIGGER `trg_d3_confirmed_metadata_immutable`
                BEFORE UPDATE ON `payments`
                WHEN OLD.`payment_status` IN ('CONFIRMED', 'REVERSED')
                  AND (NEW.`confirmed_by_user_id` IS NOT OLD.`confirmed_by_user_id` OR NEW.`confirmed_at` IS NOT OLD.`confirmed_at`)
                BEGIN
                  SELECT RAISE(ABORT, 'D3 confirmation evidence is immutable after confirmation');
                END
            """.trimIndent()
        ),

        // D4: payment_order_allocations
        ManagedTriggerSpec(
            name = "trg_d4_no_direct_terminal_insert",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_no_direct_terminal_insert`
                BEFORE INSERT ON `payment_order_allocations`
                WHEN (NEW.`approval_required` = 0 AND NEW.`allocation_status` <> 'CONFIRMED')
                  OR (NEW.`approval_required` = 1 AND NEW.`allocation_status` <> 'PENDING')
                BEGIN
                  SELECT RAISE(ABORT, 'D4 allocation must start CONFIRMED or PENDING according to approval_required');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_state_validate_insert",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_state_validate_insert`
                BEFORE INSERT ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`requested_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D4 requester must be ACTIVE user in same business') END;
                  SELECT CASE WHEN (SELECT `payment_status` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`) <> 'CONFIRMED'
                    OR (SELECT COUNT(*) FROM `financial_transactions` ft WHERE ft.`business_id` = NEW.`business_id`
                      AND ft.`payment_id` = NEW.`payment_id` AND ft.`transaction_type` = 'PAYMENT' AND ft.`status` = 'POSTED'
                      AND ft.`amount` = (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)) <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft
                        ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id`
                        WHERE ft.`business_id` = NEW.`business_id` AND ft.`payment_id` = NEW.`payment_id` AND ft.`status` = 'POSTED'
                          AND at.`direction` = 'IN' AND at.`amount` = (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id')) <> 1
                  THEN RAISE(ABORT, 'D4 requires CONFIRMED D3 with exactly one matching POSTED D7 and D8') END;
                  SELECT CASE WHEN NEW.`approval_required` = 1 AND NEW.`allocation_status` <> 'PENDING'
                    AND ((SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                      OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE')
                    THEN RAISE(ABORT, 'D4 approval requires ACTIVE OWNER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_payer_approval_insert",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_payer_approval_insert`
                BEFORE INSERT ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN
                    ((SELECT `payer_type` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`) = 'CUSTOMER'
                     AND (SELECT `payer_customer_id` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                        = (SELECT `customer_id` FROM `orders` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`order_id`)
                     AND NEW.`approval_required` <> 0)
                    OR
                    (((SELECT `payer_type` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`) <> 'CUSTOMER'
                       OR (SELECT `payer_customer_id` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                          IS NOT (SELECT `customer_id` FROM `orders` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`order_id`))
                     AND NEW.`approval_required` <> 1)
                  THEN RAISE(ABORT, 'D4 approval_required must match payer/debtor relationship') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_allocation_limit_insert_order",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_allocation_limit_insert_order`
                BEFORE INSERT ON `payment_order_allocations`
                WHEN NEW.`allocation_status` IN ('PENDING', 'CONFIRMED')
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(a.`allocated_amount`) FROM `payment_order_allocations` a
                    JOIN `payments` p ON p.`business_id` = a.`business_id` AND p.`id` = a.`payment_id`
                    WHERE a.`business_id` = NEW.`business_id` AND a.`order_id` = NEW.`order_id`
                      AND a.`allocation_status` IN ('PENDING', 'CONFIRMED') AND p.`payment_status` IN ('PENDING', 'CONFIRMED')), 0) + NEW.`allocated_amount`
                    > COALESCE((SELECT `grand_total` FROM `orders` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`order_id`), 0)
                      + COALESCE((SELECT SUM(`refund_amount`) FROM `refunds`
                         WHERE `business_id` = NEW.`business_id` AND `order_id` = NEW.`order_id` AND `refund_status` = 'PAID'), 0)
                  THEN RAISE(ABORT, 'D4 active allocations exceed order collectible total') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_allocation_limit",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_allocation_limit`
                BEFORE INSERT ON `payment_order_allocations`
                WHEN NEW.`allocation_status` IN ('PENDING', 'CONFIRMED')
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_order_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`
                      AND `allocation_status` IN ('PENDING', 'CONFIRMED')), 0)
                    + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_deposit_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`), 0)
                    + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_credit_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`), 0)
                    + NEW.`allocated_amount`
                    > (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                  THEN RAISE(ABORT, 'payment allocations exceed net received amount') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_state_validate_update",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_state_validate_update`
                BEFORE UPDATE ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN OLD.`allocation_status` IN ('REJECTED', 'REVERSED')
                    THEN RAISE(ABORT, 'terminal D4 allocation is immutable') END;
                  SELECT CASE WHEN NEW.`business_id` <> OLD.`business_id` OR NEW.`payment_id` <> OLD.`payment_id`
                    OR NEW.`order_id` <> OLD.`order_id` OR NEW.`allocated_amount` <> OLD.`allocated_amount`
                    OR NEW.`requested_by_user_id` <> OLD.`requested_by_user_id`
                    OR NEW.`approval_required` <> OLD.`approval_required`
                    THEN RAISE(ABORT, 'D4 source, amount, requester, approval mode and identity are immutable') END;
                  SELECT CASE WHEN NOT (
                    (OLD.`allocation_status` = 'PENDING' AND NEW.`allocation_status` IN ('CONFIRMED', 'REJECTED', 'REVERSED'))
                    OR (OLD.`allocation_status` = 'CONFIRMED' AND NEW.`allocation_status` = 'REVERSED')
                  ) THEN RAISE(ABORT, 'invalid D4 allocation state transition') END;
                  SELECT CASE WHEN NEW.`approval_required` = 1 AND NEW.`allocation_status` IN ('CONFIRMED', 'REJECTED')
                    AND ((SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                      OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE')
                    THEN RAISE(ABORT, 'D4 approval requires ACTIVE OWNER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_allocation_limit_update_state",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_allocation_limit_update_state`
                BEFORE UPDATE OF `allocation_status`, `approval_required` ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN NEW.`allocation_status` IN ('PENDING', 'CONFIRMED')
                    AND COALESCE((SELECT SUM(a.`allocated_amount`) FROM `payment_order_allocations` a
                       JOIN `payments` p ON p.`business_id` = a.`business_id` AND p.`id` = a.`payment_id`
                       WHERE a.`business_id` = NEW.`business_id` AND a.`order_id` = NEW.`order_id`
                         AND a.`allocation_status` IN ('PENDING', 'CONFIRMED') AND p.`payment_status` IN ('PENDING', 'CONFIRMED') AND a.`id` <> OLD.`id`), 0)
                        + NEW.`allocated_amount`
                        > COALESCE((SELECT `grand_total` FROM `orders` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`order_id`), 0)
                        + COALESCE((SELECT SUM(`refund_amount`) FROM `refunds`
                           WHERE `business_id` = NEW.`business_id` AND `order_id` = NEW.`order_id` AND `refund_status` = 'PAID'), 0)
                    THEN RAISE(ABORT, 'D4 active allocations exceed order collectible total') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_m5a_scope_guard_insert",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_m5a_scope_guard_insert`
                BEFORE INSERT ON `payment_order_allocations`
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `payments` p
                    JOIN `orders` o ON o.`business_id` = p.`business_id`
                      AND o.`id` = NEW.`order_id`
                    WHERE p.`business_id` = NEW.`business_id`
                      AND p.`id` = NEW.`payment_id`
                      AND p.`payer_type` = 'CUSTOMER'
                      AND p.`payer_customer_id` = o.`customer_id`
                  ) THEN RAISE(ABORT, 'M5-A D4 requires same-customer payment and order') END;
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM `payment_order_allocations` a
                    JOIN `payments` p ON p.`business_id` = a.`business_id`
                      AND p.`id` = a.`payment_id`
                    WHERE p.`business_id` = NEW.`business_id`
                      AND p.`settlement_id` = (
                        SELECT `settlement_id` FROM `payments`
                        WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id')
                      AND a.`order_id` <> NEW.`order_id`
                  ) THEN RAISE(ABORT, 'M5-A settlement may allocate to only one order') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_no_reverse_after_paid_refund",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_no_reverse_after_paid_refund`
                BEFORE UPDATE OF `allocation_status` ON `payment_order_allocations`
                WHEN OLD.`allocation_status` = 'CONFIRMED' AND NEW.`allocation_status` = 'REVERSED'
                BEGIN
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM `refunds`
                    WHERE `business_id` = OLD.`business_id`
                      AND `payment_id` = OLD.`payment_id`
                      AND `order_id` = OLD.`order_id`
                      AND `refund_status` = 'PAID'
                  ) THEN RAISE(ABORT, 'D4 cannot be reversed while a PAID refund exists for payment/order') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d4_reversal_preserves_approval",
            tableName = "payment_order_allocations",
            createSql = """
                CREATE TRIGGER `trg_d4_reversal_preserves_approval`
                BEFORE UPDATE ON `payment_order_allocations`
                WHEN OLD.`allocation_status` = 'CONFIRMED' AND NEW.`allocation_status` = 'REVERSED'
                  AND (NEW.`approved_by_user_id` IS NOT OLD.`approved_by_user_id`
                    OR NEW.`approved_at` IS NOT OLD.`approved_at`
                    OR NEW.`approval_reason` IS NOT OLD.`approval_reason`)
                BEGIN
                  SELECT RAISE(ABORT, 'D4 reversal must preserve original approval evidence');
                END
            """.trimIndent()
        ),

        // D5 & D6: payment_deposit_allocations & payment_credit_allocations
        ManagedTriggerSpec(
            name = "trg_d5_allocation_limit",
            tableName = "payment_deposit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d5_allocation_limit`
                BEFORE INSERT ON `payment_deposit_allocations`
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_order_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`
                      AND `allocation_status` IN ('PENDING', 'CONFIRMED')), 0)
                    + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_deposit_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`), 0)
                    + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_credit_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`), 0)
                    + NEW.`allocated_amount` > (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                  THEN RAISE(ABORT, 'payment allocations exceed net received amount') END;
                  SELECT CASE WHEN (SELECT `transaction_type` FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`deposit_transaction_id`) <> 'TOP_UP'
                    OR (SELECT `source_payment_id` FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`deposit_transaction_id`) <> NEW.`payment_id`
                    OR NEW.`allocated_amount` <> (SELECT `amount` FROM `customer_deposit_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`deposit_transaction_id`)
                  THEN RAISE(ABORT, 'deposit allocation must target exact TOP_UP from same payment') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d5_no_update",
            tableName = "payment_deposit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d5_no_update`
                BEFORE UPDATE ON `payment_deposit_allocations`
                BEGIN
                  SELECT RAISE(ABORT, 'D5 payment/deposit provenance is immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d5_no_delete",
            tableName = "payment_deposit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d5_no_delete`
                BEFORE DELETE ON `payment_deposit_allocations`
                BEGIN
                  SELECT RAISE(ABORT, 'D5 payment/deposit provenance is immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d6_allocation_limit",
            tableName = "payment_credit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d6_allocation_limit`
                BEFORE INSERT ON `payment_credit_allocations`
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_order_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`
                      AND `allocation_status` IN ('PENDING', 'CONFIRMED')), 0)
                    + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_deposit_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`), 0)
                    + COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_credit_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`), 0)
                    + NEW.`allocated_amount` > (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                  THEN RAISE(ABORT, 'payment allocations exceed net received amount') END;
                  SELECT CASE WHEN (SELECT `transaction_type` FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`credit_transaction_id`) <> 'TOP_UP'
                    OR (SELECT `source_payment_id` FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`credit_transaction_id`) <> NEW.`payment_id`
                    OR NEW.`allocated_amount` <> (SELECT `amount` FROM `customer_credit_transactions` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`credit_transaction_id`)
                  THEN RAISE(ABORT, 'credit allocation must target exact TOP_UP from same payment') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d6_no_update",
            tableName = "payment_credit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d6_no_update`
                BEFORE UPDATE ON `payment_credit_allocations`
                BEGIN
                  SELECT RAISE(ABORT, 'D6 payment/credit provenance is immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d6_no_delete",
            tableName = "payment_credit_allocations",
            createSql = """
                CREATE TRIGGER `trg_d6_no_delete`
                BEFORE DELETE ON `payment_credit_allocations`
                BEGIN
                  SELECT RAISE(ABORT, 'D6 payment/credit provenance is immutable');
                END
            """.trimIndent()
        ),

        // D12: refunds
        ManagedTriggerSpec(
            name = "trg_d12_initial_state",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_initial_state`
                BEFORE INSERT ON `refunds`
                WHEN NEW.`refund_status` <> 'REQUESTED'
                BEGIN
                  SELECT RAISE(ABORT, 'D12 refund must start REQUESTED');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_no_direct_paid_insert",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_no_direct_paid_insert`
                BEFORE INSERT ON `refunds`
                WHEN NEW.`refund_status` = 'PAID'
                BEGIN
                  SELECT RAISE(ABORT, 'refund must be paid through posting transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_requires_order_attribution_insert",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_requires_order_attribution_insert`
                BEFORE INSERT ON `refunds`
                WHEN NEW.`order_id` IS NULL AND EXISTS (
                  SELECT 1 FROM `payment_order_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`
                )
                BEGIN
                  SELECT RAISE(ABORT, 'D12 refund must identify order when payment has D4 allocations');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_requires_order_attribution_update",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_requires_order_attribution_update`
                BEFORE UPDATE OF `order_id`, `payment_id` ON `refunds`
                WHEN NEW.`order_id` IS NULL AND EXISTS (
                  SELECT 1 FROM `payment_order_allocations` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id`
                )
                BEGIN
                  SELECT RAISE(ABORT, 'D12 refund must identify order when payment has D4 allocations');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_order_source_validate",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_order_source_validate`
                BEFORE INSERT ON `refunds`
                WHEN NEW.`order_id` IS NOT NULL
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `payment_order_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `order_id` = NEW.`order_id`
                  ) THEN RAISE(ABORT, 'D12 order attribution must match payment/order D4 allocation') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_order_source_validate_update",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_order_source_validate_update`
                BEFORE UPDATE OF `payment_id`, `order_id` ON `refunds`
                WHEN NEW.`order_id` IS NOT NULL
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `payment_order_allocations`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `order_id` = NEW.`order_id`
                  ) THEN RAISE(ABORT, 'D12 order attribution must match payment/order D4 allocation') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_refund_limit",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_refund_limit`
                BEFORE INSERT ON `refunds`
                WHEN NEW.`refund_status` = 'PAID'
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`refund_amount`) FROM `refunds` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `refund_status` = 'PAID'), 0) + NEW.`refund_amount` >
                    (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                  THEN RAISE(ABORT, 'paid refunds exceed net payment received') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_refund_limit_update",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_refund_limit_update`
                BEFORE UPDATE OF `refund_status`, `refund_amount` ON `refunds`
                WHEN NEW.`refund_status` = 'PAID'
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`refund_amount`) FROM `refunds` WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `refund_status` = 'PAID' AND `id` <> NEW.`id`), 0) + NEW.`refund_amount` >
                    (SELECT `net_received_amount` FROM `payments` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`payment_id`)
                  THEN RAISE(ABORT, 'paid refunds exceed net payment received') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_refund_order_limit_insert",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_refund_order_limit_insert`
                BEFORE INSERT ON `refunds`
                WHEN NEW.`refund_status` = 'PAID' AND NEW.`order_id` IS NOT NULL
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`refund_amount`) FROM `refunds`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `order_id` = NEW.`order_id` AND `refund_status` = 'PAID'), 0)
                    + NEW.`refund_amount` >
                    COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_order_allocations`
                      WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `order_id` = NEW.`order_id`
                        AND `allocation_status` = 'CONFIRMED'), 0)
                  THEN RAISE(ABORT, 'paid refund exceeds confirmed allocation for payment/order pair') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_refund_order_limit_update",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_refund_order_limit_update`
                BEFORE UPDATE OF `refund_status`, `refund_amount`, `order_id`, `payment_id` ON `refunds`
                WHEN NEW.`refund_status` = 'PAID' AND NEW.`order_id` IS NOT NULL
                BEGIN
                  SELECT CASE WHEN COALESCE((SELECT SUM(`refund_amount`) FROM `refunds`
                    WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `order_id` = NEW.`order_id`
                      AND `refund_status` = 'PAID' AND `id` <> OLD.`id`), 0) + NEW.`refund_amount` >
                    COALESCE((SELECT SUM(`allocated_amount`) FROM `payment_order_allocations`
                      WHERE `business_id` = NEW.`business_id` AND `payment_id` = NEW.`payment_id` AND `order_id` = NEW.`order_id`
                        AND `allocation_status` = 'CONFIRMED'), 0)
                  THEN RAISE(ABORT, 'paid refund exceeds confirmed allocation for payment/order pair') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_owner_approval",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_owner_approval`
                BEFORE UPDATE OF `refund_status` ON `refunds`
                WHEN NEW.`refund_status` IN ('APPROVED', 'PAID')
                BEGIN
                  SELECT CASE WHEN NEW.`approved_by_user_id` IS NULL
                    OR (SELECT `role` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'OWNER'
                    OR (SELECT `status` FROM `users` WHERE `business_id` = NEW.`business_id` AND `id` = NEW.`approved_by_user_id`) <> 'ACTIVE'
                  THEN RAISE(ABORT, 'D12 approval requires ACTIVE OWNER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_facts_immutable",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_facts_immutable`
                BEFORE UPDATE ON `refunds`
                WHEN NEW.`id` <> OLD.`id` OR NEW.`business_id` <> OLD.`business_id` OR NEW.`refund_number` <> OLD.`refund_number`
                  OR NEW.`payment_id` <> OLD.`payment_id` OR NEW.`order_id` IS NOT OLD.`order_id`
                  OR NEW.`refund_amount` <> OLD.`refund_amount` OR NEW.`refund_method_id` <> OLD.`refund_method_id`
                  OR NEW.`refund_account_id` <> OLD.`refund_account_id` OR NEW.`reason` <> OLD.`reason`
                  OR NEW.`requested_by_user_id` <> OLD.`requested_by_user_id` OR NEW.`created_at` <> OLD.`created_at`
                  OR (OLD.`refund_status` = 'PAID' AND NEW.`refund_status` = 'PAID')
                BEGIN
                  SELECT RAISE(ABORT, 'D12 refund facts are immutable; only status/approval metadata may change');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_state_transition",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_state_transition`
                BEFORE UPDATE OF `refund_status` ON `refunds`
                WHEN NOT (OLD.`refund_status` = NEW.`refund_status`
                  OR (OLD.`refund_status` = 'REQUESTED' AND NEW.`refund_status` IN ('APPROVED', 'REJECTED'))
                  OR (OLD.`refund_status` = 'APPROVED' AND NEW.`refund_status` IN ('PAID', 'REJECTED')))
                BEGIN
                  SELECT RAISE(ABORT, 'invalid D12 refund state transition');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_d12_paid_requires_posting",
            tableName = "refunds",
            createSql = """
                CREATE TRIGGER `trg_d12_paid_requires_posting`
                BEFORE UPDATE OF `refund_status` ON `refunds`
                WHEN NEW.`refund_status` = 'PAID'
                BEGIN
                  SELECT CASE WHEN (SELECT COUNT(*) FROM `financial_transactions` WHERE `business_id` = NEW.`business_id` AND `refund_id` = NEW.`id` AND `transaction_type` = 'REFUND' AND `status` = 'POSTED' AND `amount` = NEW.`refund_amount`) <> 1
                    OR (SELECT COUNT(*) FROM `account_transactions` at JOIN `financial_transactions` ft ON ft.`business_id` = at.`business_id` AND ft.`id` = at.`financial_transaction_id` WHERE ft.`business_id` = NEW.`business_id` AND ft.`refund_id` = NEW.`id` AND at.`direction` = 'OUT' AND at.`amount` = NEW.`refund_amount`) <> 1
                  THEN RAISE(ABORT, 'paid refund requires one matching D7 and D8 OUT posting') END;
                END
            """.trimIndent()
        )
    )
}

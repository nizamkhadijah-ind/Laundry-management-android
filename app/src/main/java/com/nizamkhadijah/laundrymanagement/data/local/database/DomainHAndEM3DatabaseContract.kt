package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase

internal object DomainHAndEM3DatabaseContract {

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = "ux_e11_partner_profiles_active_business",
            tableName = "perfume_partner_profiles",
            createSql = "CREATE UNIQUE INDEX `ux_e11_partner_profiles_active_business` ON `perfume_partner_profiles` (`business_id`) WHERE `partner_status` = 'ACTIVE'"
        ),
        ManagedPartialIndexSpec(
            name = "ux_e14_credit_transactions_use_source_order",
            tableName = "partner_credit_transactions",
            createSql = "CREATE UNIQUE INDEX `ux_e14_credit_transactions_use_source_order` ON `partner_credit_transactions` (`business_id`, `source_order_id`) WHERE `transaction_type` = 'USE'"
        )
    )

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        ManagedTriggerSpec(
            name = "trg_h2_license_cache_validate_insert",
            tableName = "license_cache",
            createSql = """
                CREATE TRIGGER `trg_h2_license_cache_validate_insert`
                BEFORE INSERT ON `license_cache`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`central_license_id`) = ''
                    OR trim(NEW.`signature_payload`) = ''
                    OR trim(NEW.`signing_key_id`) = ''
                    OR (NEW.`package_code` IS NOT NULL AND trim(NEW.`package_code`) = '')
                    OR length(trim(NEW.`feature_entitlements_snapshot`)) = 0
                    OR substr(trim(NEW.`feature_entitlements_snapshot`), 1, 1) <> '{'
                    OR substr(trim(NEW.`feature_entitlements_snapshot`), length(trim(NEW.`feature_entitlements_snapshot`)), 1) <> '}'
                    THEN RAISE(ABORT, 'H2 license_cache required fields or JSON snapshot invalid') END;
                  SELECT CASE WHEN NEW.`license_status` NOT IN ('ACTIVE', 'EXPIRED', 'SUSPENDED', 'REVOKED')
                    THEN RAISE(ABORT, 'H2 invalid license_status') END;
                  SELECT CASE WHEN typeof(NEW.`license_version`) <> 'integer' OR NEW.`license_version` <= 0
                    THEN RAISE(ABORT, 'H2 license_version must be positive INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.`issued_at`) <> 'integer' OR NEW.`issued_at` < 0
                    OR typeof(NEW.`last_validated_at`) <> 'integer' OR NEW.`last_validated_at` < 0
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    OR (NEW.`valid_until` IS NOT NULL AND (typeof(NEW.`valid_until`) <> 'integer' OR NEW.`valid_until` <= NEW.`issued_at`))
                    THEN RAISE(ABORT, 'H2 invalid license timestamps') END;
                  SELECT CASE WHEN NEW.`signature_algorithm` <> 'ECDSA_P256_SHA256'
                    THEN RAISE(ABORT, 'H2 invalid signature_algorithm') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_h2_license_cache_validate_update",
            tableName = "license_cache",
            createSql = """
                CREATE TRIGGER `trg_h2_license_cache_validate_update`
                BEFORE UPDATE ON `license_cache`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`central_license_id` <> OLD.`central_license_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'H2 license_cache identity is immutable') END;
                  SELECT CASE WHEN trim(NEW.`signature_payload`) = ''
                    OR trim(NEW.`signing_key_id`) = ''
                    OR (NEW.`package_code` IS NOT NULL AND trim(NEW.`package_code`) = '')
                    OR length(trim(NEW.`feature_entitlements_snapshot`)) = 0
                    OR substr(trim(NEW.`feature_entitlements_snapshot`), 1, 1) <> '{'
                    OR substr(trim(NEW.`feature_entitlements_snapshot`), length(trim(NEW.`feature_entitlements_snapshot`)), 1) <> '}'
                    THEN RAISE(ABORT, 'H2 license_cache required fields or JSON snapshot invalid') END;
                  SELECT CASE WHEN NEW.`license_status` NOT IN ('ACTIVE', 'EXPIRED', 'SUSPENDED', 'REVOKED')
                    THEN RAISE(ABORT, 'H2 invalid license_status') END;
                  SELECT CASE WHEN typeof(NEW.`license_version`) <> 'integer' OR NEW.`license_version` <= 0
                    OR NEW.`license_version` < OLD.`license_version`
                    THEN RAISE(ABORT, 'H2 license_version must be positive and non-decreasing') END;
                  SELECT CASE WHEN typeof(NEW.`issued_at`) <> 'integer' OR NEW.`issued_at` < 0
                    OR typeof(NEW.`last_validated_at`) <> 'integer' OR NEW.`last_validated_at` < 0
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    OR (NEW.`valid_until` IS NOT NULL AND (typeof(NEW.`valid_until`) <> 'integer' OR NEW.`valid_until` <= NEW.`issued_at`))
                    THEN RAISE(ABORT, 'H2 invalid license timestamps') END;
                  SELECT CASE WHEN NEW.`signature_algorithm` <> 'ECDSA_P256_SHA256'
                    THEN RAISE(ABORT, 'H2 invalid signature_algorithm') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e11_partner_profiles_validate_insert",
            tableName = "perfume_partner_profiles",
            createSql = """
                CREATE TRIGGER `trg_e11_partner_profiles_validate_insert`
                BEFORE INSERT ON `perfume_partner_profiles`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = '' OR trim(NEW.`partner_code`) = ''
                    THEN RAISE(ABORT, 'E11 id and partner_code must not be blank') END;
                  SELECT CASE WHEN NEW.`partner_status` NOT IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'TERMINATED')
                    THEN RAISE(ABORT, 'E11 invalid partner_status') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    OR (NEW.`joined_at` IS NOT NULL AND (typeof(NEW.`joined_at`) <> 'integer' OR NEW.`joined_at` < 0))
                    OR (NEW.`activated_at` IS NOT NULL AND (typeof(NEW.`activated_at`) <> 'integer' OR NEW.`activated_at` < 0))
                    OR (NEW.`terminated_at` IS NOT NULL AND (typeof(NEW.`terminated_at`) <> 'integer' OR NEW.`terminated_at` < 0))
                    THEN RAISE(ABORT, 'E11 invalid partner profile timestamps') END;
                  SELECT CASE WHEN (NEW.`partner_status` = 'PENDING' AND (NEW.`activated_at` IS NOT NULL OR NEW.`terminated_at` IS NOT NULL))
                    OR (NEW.`partner_status` = 'ACTIVE' AND (NEW.`activated_at` IS NULL OR NEW.`terminated_at` IS NOT NULL))
                    OR (NEW.`partner_status` = 'SUSPENDED' AND (NEW.`activated_at` IS NULL OR NEW.`terminated_at` IS NOT NULL))
                    OR (NEW.`partner_status` = 'TERMINATED' AND NEW.`terminated_at` IS NULL)
                    OR (NEW.`joined_at` IS NOT NULL AND NEW.`activated_at` IS NOT NULL AND NEW.`activated_at` < NEW.`joined_at`)
                    OR (NEW.`activated_at` IS NOT NULL AND NEW.`terminated_at` IS NOT NULL AND NEW.`terminated_at` < NEW.`activated_at`)
                    OR (NEW.`joined_at` IS NOT NULL AND NEW.`terminated_at` IS NOT NULL AND NEW.`terminated_at` < NEW.`joined_at`)
                    THEN RAISE(ABORT, 'E11 partner_status timestamp invariant violated') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e11_partner_profiles_validate_update",
            tableName = "perfume_partner_profiles",
            createSql = """
                CREATE TRIGGER `trg_e11_partner_profiles_validate_update`
                BEFORE UPDATE ON `perfume_partner_profiles`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`partner_code` <> OLD.`partner_code`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'E11 partner profile identity and partner_code are immutable') END;
                  SELECT CASE WHEN NEW.`partner_status` NOT IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'TERMINATED')
                    THEN RAISE(ABORT, 'E11 invalid partner_status') END;
                  SELECT CASE WHEN NOT (
                    (OLD.`partner_status` = 'PENDING' AND NEW.`partner_status` IN ('PENDING', 'ACTIVE', 'TERMINATED'))
                    OR (OLD.`partner_status` = 'ACTIVE' AND NEW.`partner_status` IN ('ACTIVE', 'SUSPENDED', 'TERMINATED'))
                    OR (OLD.`partner_status` = 'SUSPENDED' AND NEW.`partner_status` IN ('SUSPENDED', 'ACTIVE', 'TERMINATED'))
                    OR (OLD.`partner_status` = 'TERMINATED' AND NEW.`partner_status` = 'TERMINATED')
                  ) THEN RAISE(ABORT, 'E11 forbidden partner_status transition') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    OR (NEW.`joined_at` IS NOT NULL AND (typeof(NEW.`joined_at`) <> 'integer' OR NEW.`joined_at` < 0))
                    OR (NEW.`activated_at` IS NOT NULL AND (typeof(NEW.`activated_at`) <> 'integer' OR NEW.`activated_at` < 0))
                    OR (NEW.`terminated_at` IS NOT NULL AND (typeof(NEW.`terminated_at`) <> 'integer' OR NEW.`terminated_at` < 0))
                    THEN RAISE(ABORT, 'E11 invalid partner profile timestamps') END;
                  SELECT CASE WHEN (NEW.`partner_status` = 'PENDING' AND (NEW.`activated_at` IS NOT NULL OR NEW.`terminated_at` IS NOT NULL))
                    OR (NEW.`partner_status` = 'ACTIVE' AND (NEW.`activated_at` IS NULL OR NEW.`terminated_at` IS NOT NULL))
                    OR (NEW.`partner_status` = 'SUSPENDED' AND (NEW.`activated_at` IS NULL OR NEW.`terminated_at` IS NOT NULL))
                    OR (NEW.`partner_status` = 'TERMINATED' AND NEW.`terminated_at` IS NULL)
                    OR (NEW.`joined_at` IS NOT NULL AND NEW.`activated_at` IS NOT NULL AND NEW.`activated_at` < NEW.`joined_at`)
                    OR (NEW.`activated_at` IS NOT NULL AND NEW.`terminated_at` IS NOT NULL AND NEW.`terminated_at` < NEW.`activated_at`)
                    OR (NEW.`joined_at` IS NOT NULL AND NEW.`terminated_at` IS NOT NULL AND NEW.`terminated_at` < NEW.`joined_at`)
                    THEN RAISE(ABORT, 'E11 partner_status timestamp invariant violated') END;
                END
            """.trimIndent()
        ),
        /*
         * Integrity boundary (API 26-33 SQLite compatibility):
         * System SQLite on Android API 26-33 cannot be assumed to include the SQLite JSON1 extension
         * (`json_valid`, `json_type`). Therefore, `trg_e12_program_rules_validate_insert` only enforces
         * structural object delimiters (`{...}`) and non-blank text compatible with legacy SQLite.
         * It does NOT guarantee full RFC 8259 syntax validity against raw SQL inserts bypassing the
         * application layer; strict JSON object validation is enforced by
         * `PartnerProgramRuleConfigValidator` and `PartnerProgramRuleDao.stageUnverifiedRuleSync` /
         * `PartnerProgramRuleSyncAuthenticator` before any DB write.
         */
        ManagedTriggerSpec(
            name = "trg_e12_program_rules_validate_insert",
            tableName = "partner_program_rules",
            createSql = """
                CREATE TRIGGER `trg_e12_program_rules_validate_insert`
                BEFORE INSERT ON `partner_program_rules`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = '' OR trim(NEW.`central_rule_id`) = ''
                    THEN RAISE(ABORT, 'E12 id and central_rule_id must not be blank') END;
                  SELECT CASE WHEN typeof(NEW.`rule_version`) <> 'integer' OR NEW.`rule_version` <= 0
                    THEN RAISE(ABORT, 'E12 rule_version must be positive INTEGER') END;
                  SELECT CASE WHEN NEW.`rule_type` NOT IN ('CREDIT', 'POINT', 'EXCHANGE', 'REWARD')
                    THEN RAISE(ABORT, 'E12 invalid rule_type') END;
                  SELECT CASE WHEN length(trim(NEW.`rule_config`, char(9, 10, 13, 32))) < 2
                    OR substr(trim(NEW.`rule_config`, char(9, 10, 13, 32)), 1, 1) <> '{'
                    OR substr(trim(NEW.`rule_config`, char(9, 10, 13, 32)), length(trim(NEW.`rule_config`, char(9, 10, 13, 32))), 1) <> '}'
                    THEN RAISE(ABORT, 'E12 rule_config must be non-blank and delimited as a JSON object') END;
                  SELECT CASE WHEN typeof(NEW.`effective_from`) <> 'integer' OR NEW.`effective_from` < 0
                    OR (NEW.`effective_until` IS NOT NULL AND (typeof(NEW.`effective_until`) <> 'integer' OR NEW.`effective_until` <= NEW.`effective_from`))
                    OR (NEW.`synced_at` IS NOT NULL AND (typeof(NEW.`synced_at`) <> 'integer' OR NEW.`synced_at` < 0))
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'E12 invalid effective interval or timestamps') END;
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM `partner_program_rules` r
                    WHERE r.`business_id` = NEW.`business_id`
                      AND r.`central_rule_id` = NEW.`central_rule_id`
                      AND r.`rule_version` >= NEW.`rule_version`
                  ) THEN RAISE(ABORT, 'E12 rule_version rollback rejected') END;
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM `partner_program_rules` r
                    WHERE r.`business_id` = NEW.`business_id`
                      AND r.`central_rule_id` = NEW.`central_rule_id`
                      AND (r.`effective_until` IS NULL OR NEW.`effective_from` < r.`effective_until`)
                      AND (NEW.`effective_until` IS NULL OR r.`effective_from` < NEW.`effective_until`)
                  ) THEN RAISE(ABORT, 'E12 overlapping effective interval for business and central_rule_id') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e12_program_rules_validate_update",
            tableName = "partner_program_rules",
            createSql = """
                CREATE TRIGGER `trg_e12_program_rules_validate_update`
                BEFORE UPDATE ON `partner_program_rules`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`central_rule_id` <> OLD.`central_rule_id`
                    OR NEW.`rule_version` <> OLD.`rule_version`
                    OR NEW.`rule_type` <> OLD.`rule_type`
                    OR NEW.`rule_config` <> OLD.`rule_config`
                    OR NEW.`effective_from` <> OLD.`effective_from`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'E12 rule identity, version, type, config, and effective_from are immutable') END;
                  SELECT CASE WHEN (NEW.`effective_until` IS NOT NULL AND (typeof(NEW.`effective_until`) <> 'integer' OR NEW.`effective_until` <= OLD.`effective_from`))
                    OR (NEW.`synced_at` IS NOT NULL AND (typeof(NEW.`synced_at`) <> 'integer' OR NEW.`synced_at` < 0))
                    THEN RAISE(ABORT, 'E12 invalid effective_until or synced_at') END;
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM `partner_program_rules` r
                    WHERE r.`business_id` = OLD.`business_id`
                      AND r.`central_rule_id` = OLD.`central_rule_id`
                      AND r.`id` <> OLD.`id`
                      AND (r.`effective_until` IS NULL OR OLD.`effective_from` < r.`effective_until`)
                      AND (NEW.`effective_until` IS NULL OR r.`effective_from` < NEW.`effective_until`)
                  ) THEN RAISE(ABORT, 'E12 overlapping effective interval for business and central_rule_id') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e13_credit_lots_validate_insert",
            tableName = "partner_credit_lots",
            createSql = """
                CREATE TRIGGER `trg_e13_credit_lots_validate_insert`
                BEFORE INSERT ON `partner_credit_lots`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`grant_reference_id`) = ''
                    OR trim(NEW.`grant_signature`) = ''
                    OR trim(NEW.`grant_signing_key_id`) = ''
                    OR length(trim(NEW.`grant_payload_json`)) = 0
                    OR substr(trim(NEW.`grant_payload_json`), 1, 1) <> '{'
                    OR substr(trim(NEW.`grant_payload_json`), length(trim(NEW.`grant_payload_json`)), 1) <> '}'
                    THEN RAISE(ABORT, 'E13 credit lot proof fields or payload JSON invalid') END;
                  SELECT CASE WHEN typeof(NEW.`credits_granted`) <> 'integer' OR NEW.`credits_granted` <= 0
                    OR typeof(NEW.`credits_remaining`) <> 'integer' OR NEW.`credits_remaining` < 0 OR NEW.`credits_remaining` > NEW.`credits_granted`
                    THEN RAISE(ABORT, 'E13 invalid credits_granted or credits_remaining') END;
                  SELECT CASE WHEN typeof(NEW.`granted_at`) <> 'integer' OR NEW.`granted_at` < 0
                    OR typeof(NEW.`expires_at`) <> 'integer' OR NEW.`expires_at` <= NEW.`granted_at`
                    THEN RAISE(ABORT, 'E13 invalid granted_at or expires_at') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'EXPIRED', 'DEPLETED')
                    OR (NEW.`credits_remaining` = 0 AND NEW.`status` = 'ACTIVE')
                    OR (NEW.`credits_remaining` > 0 AND NEW.`status` = 'DEPLETED')
                    THEN RAISE(ABORT, 'E13 credit lot status/balance invariant violated') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e13_credit_lots_validate_update",
            tableName = "partner_credit_lots",
            createSql = """
                CREATE TRIGGER `trg_e13_credit_lots_validate_update`
                BEFORE UPDATE ON `partner_credit_lots`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`partner_profile_id` <> OLD.`partner_profile_id`
                    OR NEW.`grant_reference_id` <> OLD.`grant_reference_id`
                    OR NEW.`grant_payload_json` <> OLD.`grant_payload_json`
                    OR NEW.`grant_signature` <> OLD.`grant_signature`
                    OR NEW.`grant_signing_key_id` <> OLD.`grant_signing_key_id`
                    OR NEW.`credits_granted` <> OLD.`credits_granted`
                    OR NEW.`granted_at` <> OLD.`granted_at`
                    OR NEW.`expires_at` <> OLD.`expires_at`
                    THEN RAISE(ABORT, 'E13 credit lot grant proof and immutable attributes cannot change') END;
                  SELECT CASE WHEN typeof(NEW.`credits_remaining`) <> 'integer'
                    OR NEW.`credits_remaining` < 0
                    OR NEW.`credits_remaining` > OLD.`credits_granted`
                    OR NEW.`credits_remaining` > OLD.`credits_remaining`
                    OR (NEW.`credits_remaining` < OLD.`credits_remaining` AND OLD.`status` <> 'ACTIVE')
                    THEN RAISE(ABORT, 'E13 invalid credits_remaining update') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'EXPIRED', 'DEPLETED')
                    OR (NEW.`credits_remaining` = 0 AND NEW.`status` = 'ACTIVE')
                    OR (NEW.`credits_remaining` > 0 AND NEW.`status` = 'DEPLETED')
                    OR (OLD.`status` IN ('DEPLETED', 'EXPIRED') AND NEW.`status` = 'ACTIVE')
                    THEN RAISE(ABORT, 'E13 invalid credit lot status transition or balance state') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e13_credit_lots_no_delete",
            tableName = "partner_credit_lots",
            createSql = """
                CREATE TRIGGER `trg_e13_credit_lots_no_delete`
                BEFORE DELETE ON `partner_credit_lots`
                BEGIN
                  SELECT RAISE(ABORT, 'E13 partner_credit_lots cannot be deleted');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e14_credit_transactions_validate_insert",
            tableName = "partner_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_e14_credit_transactions_validate_insert`
                BEFORE INSERT ON `partner_credit_transactions`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'E14 invalid id or created_at') END;
                  SELECT CASE WHEN NEW.`transaction_type` NOT IN ('GRANT', 'USE', 'EXPIRE', 'RESTORE', 'EXCHANGE', 'REVERSAL')
                    THEN RAISE(ABORT, 'E14 invalid transaction_type') END;
                  SELECT CASE WHEN NEW.`transaction_type` <> 'USE'
                    OR NEW.`direction` <> 'OUT'
                    OR typeof(NEW.`credits`) <> 'integer'
                    OR NEW.`credits` <> 1
                    OR NEW.`credit_lot_id` IS NULL
                    OR NEW.`source_order_id` IS NULL
                    OR NEW.`reference_transaction_id` IS NOT NULL
                    THEN RAISE(ABORT, 'E14 M3-B1 only permits USE/OUT/1-credit transactions tied to lot and source order') END;
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `partner_credit_lots` l
                    WHERE l.`business_id` = NEW.`business_id`
                      AND l.`id` = NEW.`credit_lot_id`
                      AND l.`partner_profile_id` = NEW.`partner_profile_id`
                      AND l.`status` <> 'EXPIRED'
                  ) THEN RAISE(ABORT, 'E14 credit_lot_id must match business, partner_profile, and non-EXPIRED status') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e14_credit_transactions_no_update",
            tableName = "partner_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_e14_credit_transactions_no_update`
                BEFORE UPDATE ON `partner_credit_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'E14 partner_credit_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e14_credit_transactions_no_delete",
            tableName = "partner_credit_transactions",
            createSql = """
                CREATE TRIGGER `trg_e14_credit_transactions_no_delete`
                BEFORE DELETE ON `partner_credit_transactions`
                BEGIN
                  SELECT RAISE(ABORT, 'E14 partner_credit_transactions is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e15_credit_allocations_validate_insert",
            tableName = "partner_credit_usage_allocations",
            createSql = """
                CREATE TRIGGER `trg_e15_credit_allocations_validate_insert`
                BEFORE INSERT ON `partner_credit_usage_allocations`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR typeof(NEW.`credits_used`) <> 'integer' OR NEW.`credits_used` <> 1
                    THEN RAISE(ABORT, 'E15 invalid allocation id, created_at, or credits_used') END;
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1
                    FROM `partner_credit_transactions` tx
                    INNER JOIN `partner_credit_lots` l
                      ON l.`business_id` = tx.`business_id`
                     AND l.`id` = tx.`credit_lot_id`
                    WHERE tx.`business_id` = NEW.`business_id`
                      AND tx.`id` = NEW.`credit_transaction_id`
                      AND tx.`transaction_type` = 'USE'
                      AND tx.`direction` = 'OUT'
                      AND tx.`credits` = NEW.`credits_used`
                      AND tx.`credit_lot_id` = NEW.`credit_lot_id`
                      AND tx.`source_order_id` = NEW.`order_id`
                      AND l.`partner_profile_id` = tx.`partner_profile_id`
                      AND l.`status` <> 'EXPIRED'
                  ) THEN RAISE(ABORT, 'E15 allocation must match USE transaction, order_id, and non-EXPIRED lot') END;
                  SELECT CASE WHEN (
                    SELECT COALESCE(SUM(a.`credits_used`), 0)
                    FROM `partner_credit_usage_allocations` a
                    WHERE a.`business_id` = NEW.`business_id`
                      AND a.`credit_lot_id` = NEW.`credit_lot_id`
                  ) + NEW.`credits_used` > (
                    SELECT l.`credits_granted`
                    FROM `partner_credit_lots` l
                    WHERE l.`business_id` = NEW.`business_id`
                      AND l.`id` = NEW.`credit_lot_id`
                  ) THEN RAISE(ABORT, 'E15 total allocated credits cannot exceed lot credits_granted') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e15_credit_allocations_no_update",
            tableName = "partner_credit_usage_allocations",
            createSql = """
                CREATE TRIGGER `trg_e15_credit_allocations_no_update`
                BEFORE UPDATE ON `partner_credit_usage_allocations`
                BEGIN
                  SELECT RAISE(ABORT, 'E15 partner_credit_usage_allocations is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_e15_credit_allocations_no_delete",
            tableName = "partner_credit_usage_allocations",
            createSql = """
                CREATE TRIGGER `trg_e15_credit_allocations_no_delete`
                BEFORE DELETE ON `partner_credit_usage_allocations`
                BEGIN
                  SELECT RAISE(ABORT, 'E15 partner_credit_usage_allocations is append-only');
                END
            """.trimIndent()
        )
    )

    fun execCreateTablesAndIndexes8To9(db: SupportSQLiteDatabase) {
        // H2: license_cache
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `license_cache` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `central_license_id` TEXT NOT NULL,
                `license_status` TEXT NOT NULL,
                `package_code` TEXT,
                `feature_entitlements_snapshot` TEXT NOT NULL,
                `license_version` INTEGER NOT NULL,
                `issued_at` INTEGER NOT NULL,
                `valid_until` INTEGER,
                `last_validated_at` INTEGER NOT NULL,
                `signature_payload` TEXT NOT NULL,
                `signature_algorithm` TEXT NOT NULL,
                `signing_key_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_h2_license_cache_business_id_id` ON `license_cache` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_h2_license_cache_business_central_license` ON `license_cache` (`business_id`, `central_license_id`)"
        )

        // E11: perfume_partner_profiles
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `perfume_partner_profiles` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `partner_code` TEXT NOT NULL,
                `partner_status` TEXT NOT NULL,
                `joined_at` INTEGER,
                `activated_at` INTEGER,
                `terminated_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e11_partner_profiles_business_id_id` ON `perfume_partner_profiles` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e11_partner_profiles_business_partner_code` ON `perfume_partner_profiles` (`business_id`, `partner_code`)"
        )

        // E12: partner_program_rules
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `partner_program_rules` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `central_rule_id` TEXT NOT NULL,
                `rule_version` INTEGER NOT NULL,
                `rule_type` TEXT NOT NULL,
                `rule_config` TEXT NOT NULL,
                `effective_from` INTEGER NOT NULL,
                `effective_until` INTEGER,
                `synced_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e12_program_rules_business_id_id` ON `partner_program_rules` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e12_program_rules_business_central_version` ON `partner_program_rules` (`business_id`, `central_rule_id`, `rule_version`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e12_program_rules_lookup` ON `partner_program_rules` (`business_id`, `rule_type`, `effective_from`, `effective_until`)"
        )

        // E13: partner_credit_lots
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `partner_credit_lots` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `partner_profile_id` TEXT NOT NULL,
                `grant_reference_id` TEXT NOT NULL,
                `grant_payload_json` TEXT NOT NULL,
                `grant_signature` TEXT NOT NULL,
                `grant_signing_key_id` TEXT NOT NULL,
                `credits_granted` INTEGER NOT NULL,
                `credits_remaining` INTEGER NOT NULL,
                `granted_at` INTEGER NOT NULL,
                `expires_at` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `partner_profile_id`) REFERENCES `perfume_partner_profiles`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e13_credit_lots_business_id_id` ON `partner_credit_lots` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e13_credit_lots_business_grant_ref` ON `partner_credit_lots` (`business_id`, `grant_reference_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e13_credit_lots_fefo` ON `partner_credit_lots` (`business_id`, `status`, `expires_at`, `granted_at`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e13_credit_lots_partner_profile` ON `partner_credit_lots` (`business_id`, `partner_profile_id`)"
        )

        // E14: partner_credit_transactions
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `partner_credit_transactions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `partner_profile_id` TEXT NOT NULL,
                `credit_lot_id` TEXT,
                `transaction_type` TEXT NOT NULL,
                `direction` TEXT NOT NULL,
                `credits` INTEGER NOT NULL,
                `source_order_id` TEXT,
                `reference_transaction_id` TEXT,
                `central_approval_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `partner_profile_id`) REFERENCES `perfume_partner_profiles`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `credit_lot_id`) REFERENCES `partner_credit_lots`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `source_order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `reference_transaction_id`) REFERENCES `partner_credit_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e14_credit_transactions_business_id_id` ON `partner_credit_transactions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e14_credit_transactions_partner_created` ON `partner_credit_transactions` (`business_id`, `partner_profile_id`, `created_at`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e14_credit_transactions_credit_lot` ON `partner_credit_transactions` (`business_id`, `credit_lot_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e14_credit_transactions_reference` ON `partner_credit_transactions` (`business_id`, `reference_transaction_id`)"
        )

        // E15: partner_credit_usage_allocations
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `partner_credit_usage_allocations` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `credit_transaction_id` TEXT NOT NULL,
                `credit_lot_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `credits_used` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `credit_transaction_id`) REFERENCES `partner_credit_transactions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `credit_lot_id`) REFERENCES `partner_credit_lots`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e15_credit_allocations_business_id_id` ON `partner_credit_usage_allocations` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e15_credit_allocations_business_order` ON `partner_credit_usage_allocations` (`business_id`, `order_id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_e15_credit_allocations_business_transaction` ON `partner_credit_usage_allocations` (`business_id`, `credit_transaction_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_e15_credit_allocations_credit_lot` ON `partner_credit_usage_allocations` (`business_id`, `credit_lot_id`)"
        )
    }
}

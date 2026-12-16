package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase

internal object DomainGDatabaseContract {

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        ManagedTriggerSpec(
            name = "trg_g3_validate_insert",
            tableName = "document_number_sequences",
            createSql = """
                CREATE TRIGGER trg_g3_validate_insert BEFORE INSERT ON document_number_sequences
                BEGIN
                  SELECT CASE WHEN NEW.document_type NOT IN ('ORDER','RECEIPT','PAYMENT','EXPENSE','OTHER')
                    THEN RAISE(ABORT,'G3 invalid document_type') END;
                  SELECT CASE WHEN NEW.document_type='OTHER'
                    THEN RAISE(ABORT,'G3 OTHER is disabled until source whitelist approval') END;
                  SELECT CASE WHEN NEW.reset_policy NOT IN ('NEVER','YEARLY','MONTHLY')
                    THEN RAISE(ABORT,'G3 invalid reset_policy') END;
                  SELECT CASE WHEN typeof(NEW.next_number)<>'integer' OR NEW.next_number<1
                    THEN RAISE(ABORT,'G3 next_number must be positive signed INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.padding_length)<>'integer' OR NEW.padding_length NOT BETWEEN 1 AND 12
                    THEN RAISE(ABORT,'G3 padding_length must be 1..12') END;
                  SELECT CASE WHEN NEW.prefix IS NOT NULL AND
                    (length(NEW.prefix) NOT BETWEEN 1 AND 10 OR NEW.prefix<>trim(NEW.prefix) OR NEW.prefix GLOB '*[^A-Z0-9]*')
                    THEN RAISE(ABORT,'G3 prefix must be trimmed uppercase ASCII alphanumeric, length 1..10') END;
                  SELECT CASE WHEN NOT (
                    (NEW.reset_policy='NEVER' AND NEW.period_key='') OR
                    (NEW.reset_policy='YEARLY' AND length(NEW.period_key)=4 AND NEW.period_key GLOB '[0-9][0-9][0-9][0-9]' AND CAST(NEW.period_key AS INTEGER) BETWEEN 1 AND 9999) OR
                    (NEW.reset_policy='MONTHLY' AND length(NEW.period_key)=7
                      AND substr(NEW.period_key,1,4) GLOB '[0-9][0-9][0-9][0-9]'
                      AND CAST(substr(NEW.period_key,1,4) AS INTEGER) BETWEEN 1 AND 9999
                      AND substr(NEW.period_key,5,1)='-'
                      AND substr(NEW.period_key,6,2) GLOB '[0-9][0-9]'
                      AND CAST(substr(NEW.period_key,6,2) AS INTEGER) BETWEEN 1 AND 12)
                  ) THEN RAISE(ABORT,'G3 period_key does not match reset_policy') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<0
                    THEN RAISE(ABORT,'G3 updated_at must be non-negative INTEGER') END;
                  SELECT CASE WHEN EXISTS (
                    SELECT 1 FROM document_number_sequences s
                    WHERE s.business_id=NEW.business_id AND s.document_type=NEW.document_type
                      AND s.next_number>1
                      AND (
                        COALESCE(s.prefix,CASE WHEN s.document_type='ORDER' THEN 'ORD' ELSE '' END)
                          <> COALESCE(NEW.prefix,CASE WHEN NEW.document_type='ORDER' THEN 'ORD' ELSE '' END)
                        OR s.padding_length<>NEW.padding_length OR s.reset_policy<>NEW.reset_policy
                      )
                  ) THEN RAISE(ABORT,'G3 configuration frozen across periods') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g3_validate_update",
            tableName = "document_number_sequences",
            createSql = """
                CREATE TRIGGER trg_g3_validate_update BEFORE UPDATE ON document_number_sequences
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id
                    OR NEW.document_type<>OLD.document_type OR NEW.period_key<>OLD.period_key
                    THEN RAISE(ABORT,'G3 sequence identity is immutable') END;
                  SELECT CASE WHEN NEW.document_type NOT IN ('ORDER','RECEIPT','PAYMENT','EXPENSE','OTHER')
                    THEN RAISE(ABORT,'G3 invalid document_type') END;
                  SELECT CASE WHEN NEW.document_type='OTHER'
                    THEN RAISE(ABORT,'G3 OTHER is disabled until source whitelist approval') END;
                  SELECT CASE WHEN NEW.reset_policy NOT IN ('NEVER','YEARLY','MONTHLY')
                    THEN RAISE(ABORT,'G3 invalid reset_policy') END;
                  SELECT CASE WHEN typeof(NEW.next_number)<>'integer' OR NEW.next_number<1
                    THEN RAISE(ABORT,'G3 next_number must be positive signed INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.padding_length)<>'integer' OR NEW.padding_length NOT BETWEEN 1 AND 12
                    THEN RAISE(ABORT,'G3 padding_length must be 1..12') END;
                  SELECT CASE WHEN NEW.prefix IS NOT NULL AND
                    (length(NEW.prefix) NOT BETWEEN 1 AND 10 OR NEW.prefix<>trim(NEW.prefix) OR NEW.prefix GLOB '*[^A-Z0-9]*')
                    THEN RAISE(ABORT,'G3 prefix must be trimmed uppercase ASCII alphanumeric, length 1..10') END;
                  SELECT CASE WHEN NOT (
                    (NEW.reset_policy='NEVER' AND NEW.period_key='') OR
                    (NEW.reset_policy='YEARLY' AND length(NEW.period_key)=4 AND NEW.period_key GLOB '[0-9][0-9][0-9][0-9]' AND CAST(NEW.period_key AS INTEGER) BETWEEN 1 AND 9999) OR
                    (NEW.reset_policy='MONTHLY' AND length(NEW.period_key)=7
                      AND substr(NEW.period_key,1,4) GLOB '[0-9][0-9][0-9][0-9]'
                      AND CAST(substr(NEW.period_key,1,4) AS INTEGER) BETWEEN 1 AND 9999
                      AND substr(NEW.period_key,5,1)='-'
                      AND substr(NEW.period_key,6,2) GLOB '[0-9][0-9]'
                      AND CAST(substr(NEW.period_key,6,2) AS INTEGER) BETWEEN 1 AND 12)
                  ) THEN RAISE(ABORT,'G3 period_key does not match reset_policy') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<0
                    THEN RAISE(ABORT,'G3 updated_at must be non-negative INTEGER') END;
                  SELECT CASE WHEN (
                      COALESCE(NEW.prefix,CASE WHEN NEW.document_type='ORDER' THEN 'ORD' ELSE '' END)
                        IS NOT COALESCE(OLD.prefix,CASE WHEN OLD.document_type='ORDER' THEN 'ORD' ELSE '' END)
                      OR NEW.padding_length<>OLD.padding_length OR NEW.reset_policy<>OLD.reset_policy
                    ) AND EXISTS (
                      SELECT 1 FROM document_number_sequences s
                      WHERE s.business_id=OLD.business_id AND s.document_type=OLD.document_type AND s.next_number>1
                    ) THEN RAISE(ABORT,'G3 configuration frozen after first committed allocation') END;
                  SELECT CASE WHEN NEW.next_number>OLD.next_number AND EXISTS (
                    SELECT 1 FROM document_number_sequences s
                    WHERE s.business_id=OLD.business_id AND s.document_type=OLD.document_type
                      AND s.id<>OLD.id
                      AND (
                        COALESCE(s.prefix,CASE WHEN s.document_type='ORDER' THEN 'ORD' ELSE '' END)
                          <> COALESCE(NEW.prefix,CASE WHEN NEW.document_type='ORDER' THEN 'ORD' ELSE '' END)
                        OR s.padding_length<>NEW.padding_length OR s.reset_policy<>NEW.reset_policy
                      )
                  ) THEN RAISE(ABORT,'G3 first allocation requires consistent configuration across all periods') END;
                  SELECT CASE WHEN NEW.next_number<>OLD.next_number AND
                    (OLD.next_number>=9223372036854775807 OR NEW.next_number<=OLD.next_number)
                    THEN RAISE(ABORT,'G3 next_number must increase monotonically without overflow') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g3_no_delete",
            tableName = "document_number_sequences",
            createSql = """
                CREATE TRIGGER trg_g3_no_delete BEFORE DELETE ON document_number_sequences
                BEGIN SELECT RAISE(ABORT,'G3 sequence rows cannot be deleted or reset'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_key_allowlist_insert",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_key_allowlist_insert BEFORE INSERT ON business_settings
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G1 id cannot be blank') END;
                  SELECT CASE WHEN NEW.setting_key<>'business.operating_hours' OR NEW.value_type<>'JSON'
                    THEN RAISE(ABORT,'M1-07 only allows business.operating_hours JSON') END;
                  SELECT CASE WHEN length(trim(NEW.setting_value))=0
                    THEN RAISE(ABORT,'G1 setting_value cannot be blank') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<0
                    THEN RAISE(ABORT,'G1 updated_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_key_allowlist_update",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_key_allowlist_update BEFORE UPDATE ON business_settings
                BEGIN
                  SELECT CASE WHEN NEW.setting_key<>'business.operating_hours' OR NEW.value_type<>'JSON'
                    THEN RAISE(ABORT,'M1-07 only allows business.operating_hours JSON') END;
                  SELECT CASE WHEN length(trim(NEW.setting_value))=0
                    THEN RAISE(ABORT,'G1 setting_value cannot be blank') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<0
                    THEN RAISE(ABORT,'G1 updated_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_setting_key_immutable",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_setting_key_immutable BEFORE UPDATE ON business_settings
                WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.setting_key<>OLD.setting_key
                BEGIN
                  SELECT RAISE(ABORT,'G1 setting identity is immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_insert_actor",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_insert_actor BEFORE INSERT ON business_settings
                BEGIN
                  SELECT CASE
                    WHEN NEW.updated_by_user_id IS NULL AND (
                      NEW.setting_key<>'business.operating_hours'
                      OR NEW.value_type<>'JSON'
                      OR NEW.setting_value<>'{"schema_version":1,"configured":false,"days":{}}'
                      OR NOT EXISTS (
                        SELECT 1 FROM businesses b
                        WHERE b.id=NEW.business_id
                      )
                      OR NOT EXISTS (
                        SELECT 1 FROM business_setting_versions v
                        WHERE v.business_id=NEW.business_id
                          AND v.setting_key=NEW.setting_key
                          AND v.version_number=1
                          AND v.setting_value_snapshot='{"schema_version":1,"configured":false,"days":{}}'
                          AND v.changed_by_user_id IS NULL
                          AND v.change_reason='INITIAL_DEFAULT_SEED'
                          AND v.effective_from=NEW.updated_at
                      )
                      OR EXISTS (
                        SELECT 1 FROM business_setting_versions x
                        WHERE x.business_id=NEW.business_id
                          AND x.setting_key=NEW.setting_key
                          AND x.version_number>1
                      )
                    ) THEN RAISE(ABORT,'G1 null actor is only allowed for INITIAL_DEFAULT_SEED')
                    WHEN NEW.updated_by_user_id IS NOT NULL AND NOT EXISTS (
                      SELECT 1 FROM users
                      WHERE business_id=NEW.business_id
                        AND id=NEW.updated_by_user_id
                        AND role='OWNER'
                        AND status='ACTIVE'
                    ) THEN RAISE(ABORT,'G1 insert actor must be ACTIVE OWNER')
                  END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_owner_update",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_owner_update BEFORE UPDATE ON business_settings
                WHEN NEW.updated_by_user_id IS NULL
                  OR NOT EXISTS (
                    SELECT 1 FROM users
                    WHERE business_id=NEW.business_id
                      AND id=NEW.updated_by_user_id
                      AND role='OWNER'
                      AND status='ACTIVE'
                  )
                BEGIN
                  SELECT RAISE(ABORT,'G1 update requires ACTIVE OWNER in the same business');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_current_matches_latest_version",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_current_matches_latest_version AFTER UPDATE ON business_settings
                BEGIN
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM business_setting_versions v
                    WHERE v.business_id=NEW.business_id
                      AND v.setting_key=NEW.setting_key
                      AND v.version_number=(
                        SELECT MAX(x.version_number) FROM business_setting_versions x
                        WHERE x.business_id=NEW.business_id AND x.setting_key=NEW.setting_key
                      )
                      AND v.setting_value_snapshot=NEW.setting_value
                      AND v.changed_by_user_id IS NEW.updated_by_user_id
                      AND v.effective_from=NEW.updated_at
                  ) THEN RAISE(ABORT,'G1 current value must match latest G2 version in the same transaction') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g1_no_delete",
            tableName = "business_settings",
            createSql = """
                CREATE TRIGGER trg_g1_no_delete BEFORE DELETE ON business_settings
                BEGIN SELECT RAISE(ABORT,'business settings cannot be deleted'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g2_key_allowlist_insert",
            tableName = "business_setting_versions",
            createSql = """
                CREATE TRIGGER trg_g2_key_allowlist_insert BEFORE INSERT ON business_setting_versions
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G2 id cannot be blank') END;
                  SELECT CASE WHEN NEW.setting_key<>'business.operating_hours'
                    THEN RAISE(ABORT,'M1-07 G2 only versions business.operating_hours') END;
                  SELECT CASE WHEN length(trim(NEW.setting_value_snapshot))=0
                    THEN RAISE(ABORT,'G2 setting_value_snapshot cannot be blank') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g2_version_sequence",
            tableName = "business_setting_versions",
            createSql = """
                CREATE TRIGGER trg_g2_version_sequence BEFORE INSERT ON business_setting_versions
                BEGIN
                  SELECT CASE WHEN typeof(NEW.version_number)<>'integer' OR NEW.version_number<=0
                    THEN RAISE(ABORT,'G2 version_number must be positive INTEGER') END;
                  SELECT CASE WHEN NEW.version_number<>COALESCE((
                    SELECT MAX(version_number)+1 FROM business_setting_versions
                    WHERE business_id=NEW.business_id AND setting_key=NEW.setting_key
                  ),1) THEN RAISE(ABORT,'G2 version_number must be next consecutive version') END;
                  SELECT CASE WHEN typeof(NEW.effective_from)<>'integer' OR NEW.effective_from<0
                    THEN RAISE(ABORT,'G2 effective_from must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.effective_from<=COALESCE((
                    SELECT MAX(effective_from) FROM business_setting_versions
                    WHERE business_id=NEW.business_id AND setting_key=NEW.setting_key
                  ),-1) THEN RAISE(ABORT,'G2 effective_from must be strictly increasing') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G2 created_at must be non-negative INTEGER') END;
                  SELECT CASE
                    WHEN NEW.version_number=1
                      AND NEW.changed_by_user_id IS NULL
                      AND NEW.setting_key='business.operating_hours'
                      AND NEW.setting_value_snapshot='{"schema_version":1,"configured":false,"days":{}}'
                      AND NEW.change_reason='INITIAL_DEFAULT_SEED'
                      AND EXISTS (
                        SELECT 1 FROM businesses b
                        WHERE b.id=NEW.business_id
                      )
                      AND NOT EXISTS (
                        SELECT 1 FROM business_settings g1
                        WHERE g1.business_id=NEW.business_id
                          AND g1.setting_key=NEW.setting_key
                      )
                    THEN 0
                    WHEN NEW.changed_by_user_id IS NULL
                      OR NOT EXISTS (
                        SELECT 1 FROM users
                        WHERE business_id=NEW.business_id
                          AND id=NEW.changed_by_user_id
                          AND role='OWNER'
                          AND status='ACTIVE'
                      )
                    THEN RAISE(ABORT,'G2 change actor must be ACTIVE OWNER except INITIAL_DEFAULT_SEED version 1')
                  END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g2_no_update",
            tableName = "business_setting_versions",
            createSql = """
                CREATE TRIGGER trg_g2_no_update BEFORE UPDATE ON business_setting_versions
                BEGIN SELECT RAISE(ABORT,'business setting versions are append-only'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g2_no_delete",
            tableName = "business_setting_versions",
            createSql = """
                CREATE TRIGGER trg_g2_no_delete BEFORE DELETE ON business_setting_versions
                BEGIN SELECT RAISE(ABORT,'business setting versions are append-only'); END
            """.trimIndent()
        )
    )

    private const val OPERATING_HOURS_KEY = "business.operating_hours"
    private const val DEFAULT_OPERATING_HOURS_VALUE = "{\"schema_version\":1,\"configured\":false,\"days\":{}}"
    private const val SEED_REASON = "INITIAL_DEFAULT_SEED"

    fun execCreateTablesAndIndexes7To8(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `document_number_sequences` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `document_type` TEXT NOT NULL,
                `period_key` TEXT NOT NULL,
                `prefix` TEXT,
                `next_number` INTEGER NOT NULL DEFAULT 1,
                `padding_length` INTEGER NOT NULL,
                `reset_policy` TEXT NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_g3_sequences_business_id_id` ON `document_number_sequences` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_g3_sequences_business_type_period` ON `document_number_sequences` (`business_id`, `document_type`, `period_key`)"
        )
    }

    fun execCreateTablesAndIndexes12To13(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `business_settings` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `setting_key` TEXT NOT NULL,
                `setting_value` TEXT NOT NULL,
                `value_type` TEXT NOT NULL,
                `updated_by_user_id` TEXT,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `updated_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g1_business_settings_business_id_id` ON `business_settings` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g1_business_settings_business_key` ON `business_settings` (`business_id`, `setting_key`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g1_business_settings_updated_by` ON `business_settings` (`business_id`, `updated_by_user_id`)"
        )

        db.execSQL(
            """
            CREATE TABLE `business_setting_versions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `setting_key` TEXT NOT NULL,
                `version_number` INTEGER NOT NULL,
                `setting_value_snapshot` TEXT NOT NULL,
                `effective_from` INTEGER NOT NULL,
                `changed_by_user_id` TEXT,
                `change_reason` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `changed_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g2_business_setting_versions_business_id_id` ON `business_setting_versions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g2_business_setting_versions_key_version` ON `business_setting_versions` (`business_id`, `setting_key`, `version_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g2_business_setting_versions_effective` ON `business_setting_versions` (`business_id`, `setting_key`, `effective_from`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g2_business_setting_versions_changed_by` ON `business_setting_versions` (`business_id`, `changed_by_user_id`)"
        )
    }

    fun seedDefaultSettings12To13(
        db: SupportSQLiteDatabase,
        nowUtcMillis: Long = System.currentTimeMillis(),
        perBusinessHook: ((String, SupportSQLiteDatabase) -> Unit)? = null
    ) {
        val businesses = mutableListOf<Triple<String, Long, Long>>()
        db.query(
            "SELECT `id`, `created_at`, `updated_at` FROM `businesses` ORDER BY `created_at` ASC, `id` ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: ""
                val createdAt = cursor.getLong(1)
                val updatedAt = cursor.getLong(2)
                check(id.trim().isNotEmpty()) {
                    "Migrasi v12 -> v13 mendeteksi business dengan id kosong"
                }
                businesses += Triple(id, createdAt, updatedAt)
            }
        }

        for ((businessId, bizCreatedAt, bizUpdatedAt) in businesses) {
            val g1Count = countRows(
                db = db,
                sql = "SELECT COUNT(*) FROM `business_settings` WHERE `business_id` = ? AND `setting_key` = ?",
                args = arrayOf(businessId, OPERATING_HOURS_KEY)
            )
            val g2Count = countRows(
                db = db,
                sql = "SELECT COUNT(*) FROM `business_setting_versions` WHERE `business_id` = ? AND `setting_key` = ?",
                args = arrayOf(businessId, OPERATING_HOURS_KEY)
            )

            when {
                g1Count > 0 && g2Count > 0 -> Unit
                g1Count > 0 && g2Count == 0 -> {
                    throw IllegalStateException(
                        "Migrasi v12 -> v13 ditolak: business $businessId memiliki G1 tanpa G2"
                    )
                }
                g1Count == 0 && g2Count > 0 -> {
                    throw IllegalStateException(
                        "Migrasi v12 -> v13 ditolak: business $businessId memiliki G2 tanpa G1"
                    )
                }
                else -> {
                    val seedTimestamp = maxOf(nowUtcMillis, bizCreatedAt, bizUpdatedAt, 1L)
                    db.execSQL(
                        """
                        INSERT INTO `business_setting_versions` (
                            `id`, `business_id`, `setting_key`, `version_number`,
                            `setting_value_snapshot`, `effective_from`,
                            `changed_by_user_id`, `change_reason`, `created_at`
                        ) VALUES (?, ?, ?, 1, ?, ?, NULL, ?, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            java.util.UUID.randomUUID().toString(),
                            businessId,
                            OPERATING_HOURS_KEY,
                            DEFAULT_OPERATING_HOURS_VALUE,
                            seedTimestamp,
                            SEED_REASON,
                            seedTimestamp
                        )
                    )
                    db.execSQL(
                        """
                        INSERT INTO `business_settings` (
                            `id`, `business_id`, `setting_key`, `setting_value`,
                            `value_type`, `updated_by_user_id`, `updated_at`
                        ) VALUES (?, ?, ?, ?, 'JSON', NULL, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            java.util.UUID.randomUUID().toString(),
                            businessId,
                            OPERATING_HOURS_KEY,
                            DEFAULT_OPERATING_HOURS_VALUE,
                            seedTimestamp
                        )
                    )
                }
            }
            perBusinessHook?.invoke(businessId, db)
        }

        // Strict post-seed invariant: zero missing G1/G2 pairs or partial half-seeded rows.
        val missingG1Count = countRows(
            db = db,
            sql = """
                SELECT COUNT(*) FROM `businesses` b
                WHERE NOT EXISTS (
                    SELECT 1 FROM `business_settings` g1
                    WHERE g1.`business_id` = b.`id` AND g1.`setting_key` = ?
                )
            """.trimIndent(),
            args = arrayOf(OPERATING_HOURS_KEY)
        )
        val missingG2Count = countRows(
            db = db,
            sql = """
                SELECT COUNT(*) FROM `businesses` b
                WHERE NOT EXISTS (
                    SELECT 1 FROM `business_setting_versions` g2
                    WHERE g2.`business_id` = b.`id` AND g2.`setting_key` = ?
                )
            """.trimIndent(),
            args = arrayOf(OPERATING_HOURS_KEY)
        )
        check(missingG1Count == 0 && missingG2Count == 0) {
            "Migrasi v12 -> v13 gagal verifikasi seed G1/G2: missingG1=$missingG1Count, missingG2=$missingG2Count"
        }
    }

    private fun countRows(
        db: SupportSQLiteDatabase,
        sql: String,
        args: Array<Any?>
    ): Int {
        return db.query(sql, args).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }
}

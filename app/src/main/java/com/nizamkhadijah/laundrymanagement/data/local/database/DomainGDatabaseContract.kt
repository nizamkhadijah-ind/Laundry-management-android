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
        )
    )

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
}

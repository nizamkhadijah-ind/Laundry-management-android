package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults

internal object DomainGDatabaseContract {

    private const val G3_ALLOWED_TYPES_V7_TO_V13 =
        "'ORDER','RECEIPT','PAYMENT','EXPENSE','OTHER'"

    private const val G3_ALLOWED_TYPES_V14 =
        "'ORDER','RECEIPT','PAYMENT','EXPENSE','SETTLEMENT','REFUND','RECEIVABLE','DEPOSIT_TRANSFER','CREDIT_TRANSFER','ACCOUNT_TRANSFER','ACCOUNT_ADJUSTMENT','OWNER_FUNDING','CASH_COUNT','SUPPLIER_PAYMENT','OTHER'"

    private fun buildG3InsertTriggerSpec(allowedTypesSql: String): ManagedTriggerSpec {
        return ManagedTriggerSpec(
            name = "trg_g3_validate_insert",
            tableName = "document_number_sequences",
            createSql = """
                CREATE TRIGGER trg_g3_validate_insert BEFORE INSERT ON document_number_sequences
                BEGIN
                  SELECT CASE WHEN NEW.document_type NOT IN ($allowedTypesSql)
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
        )
    }

    private fun buildG3UpdateTriggerSpec(allowedTypesSql: String): ManagedTriggerSpec {
        return ManagedTriggerSpec(
            name = "trg_g3_validate_update",
            tableName = "document_number_sequences",
            createSql = """
                CREATE TRIGGER trg_g3_validate_update BEFORE UPDATE ON document_number_sequences
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id
                    OR NEW.document_type<>OLD.document_type OR NEW.period_key<>OLD.period_key
                    THEN RAISE(ABORT,'G3 sequence identity is immutable') END;
                  SELECT CASE WHEN NEW.document_type NOT IN ($allowedTypesSql)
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
        )
    }

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = "ux_receipt_template_default_active",
            tableName = "receipt_templates",
            createSql = "CREATE UNIQUE INDEX `ux_receipt_template_default_active` ON `receipt_templates` (`business_id`, `document_type`) WHERE `is_default` = 1 AND `status` = 'ACTIVE'"
        )
    ) + DomainGM603DatabaseContract.canonicalPartialIndexSpecs

    private val sharedTriggerSpecs: List<ManagedTriggerSpec> = listOf(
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
        ),

        // G14: attachments
        ManagedTriggerSpec(
            name = "trg_g14_validate_insert",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_validate_insert BEFORE INSERT ON attachments
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.file_name)='' OR trim(NEW.mime_type)=''
                    THEN RAISE(ABORT,'G14 id, file_name, and mime_type cannot be blank') END;
                  SELECT CASE WHEN typeof(NEW.file_size_bytes)<>'integer' OR NEW.file_size_bytes<0
                    THEN RAISE(ABORT,'G14 file_size_bytes must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.attachment_type NOT IN ('PHOTO','PAYMENT_PROOF','DOCUMENT','OTHER')
                    THEN RAISE(ABORT,'G14 invalid attachment_type') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','MISSING','DELETED')
                    THEN RAISE(ABORT,'G14 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G14 created_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g14_validate_update",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_validate_update BEFORE UPDATE ON attachments
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id
                    OR NEW.file_name<>OLD.file_name OR NEW.mime_type<>OLD.mime_type
                    OR NEW.file_size_bytes<>OLD.file_size_bytes
                    OR NEW.storage_path<>OLD.storage_path OR NEW.checksum_sha256<>OLD.checksum_sha256
                    OR NEW.attachment_type<>OLD.attachment_type
                    OR NEW.created_by_user_id IS NOT OLD.created_by_user_id OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G14 immutable attachment attributes cannot be changed') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','MISSING','DELETED')
                    THEN RAISE(ABORT,'G14 invalid status') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g14_checksum_lowercase",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_checksum_lowercase BEFORE INSERT ON attachments
                WHEN length(NEW.checksum_sha256)<>64 OR NEW.checksum_sha256 GLOB '*[^0-9a-f]*'
                  OR length(trim(NEW.storage_path))=0
                BEGIN
                  SELECT RAISE(ABORT,'G14 requires lowercase SHA-256 and non-empty relative app-private path');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g14_checksum_lowercase_update",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_checksum_lowercase_update BEFORE UPDATE OF checksum_sha256,storage_path ON attachments
                WHEN length(NEW.checksum_sha256)<>64 OR NEW.checksum_sha256 GLOB '*[^0-9a-f]*'
                  OR length(trim(NEW.storage_path))=0
                BEGIN
                  SELECT RAISE(ABORT,'G14 requires lowercase SHA-256 and non-empty relative app-private path');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g14_reject_dot_paths",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_reject_dot_paths BEFORE INSERT ON attachments
                WHEN NEW.storage_path IN ('.','..')
                  OR NEW.storage_path<>trim(replace(replace(replace(NEW.storage_path,char(9),' '),char(10),' '),char(13),' '))
                  OR NEW.storage_path LIKE 'content://%' OR NEW.storage_path LIKE 'file://%'
                  OR NEW.storage_path LIKE '/%'
                  OR NEW.storage_path LIKE './%' OR NEW.storage_path LIKE '../%' OR NEW.storage_path LIKE '%/..'
                  OR instr('/'||NEW.storage_path||'/','/./')>0
                  OR instr('/'||NEW.storage_path||'/','/../')>0
                  OR instr(NEW.storage_path,char(92))>0 OR instr(NEW.storage_path,':')>0
                  OR instr(NEW.storage_path,'//')>0
                BEGIN
                  SELECT RAISE(ABORT,'G14 storage_path must be a normalized relative app-private path');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g14_reject_dot_paths_update",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_reject_dot_paths_update BEFORE UPDATE OF storage_path ON attachments
                WHEN NEW.storage_path IN ('.','..')
                  OR NEW.storage_path<>trim(replace(replace(replace(NEW.storage_path,char(9),' '),char(10),' '),char(13),' '))
                  OR NEW.storage_path LIKE 'content://%' OR NEW.storage_path LIKE 'file://%'
                  OR NEW.storage_path LIKE '/%'
                  OR NEW.storage_path LIKE './%' OR NEW.storage_path LIKE '../%' OR NEW.storage_path LIKE '%/..'
                  OR instr('/'||NEW.storage_path||'/','/./')>0
                  OR instr('/'||NEW.storage_path||'/','/../')>0
                  OR instr(NEW.storage_path,char(92))>0 OR instr(NEW.storage_path,':')>0
                  OR instr(NEW.storage_path,'//')>0
                BEGIN
                  SELECT RAISE(ABORT,'G14 storage_path must be a normalized relative app-private path');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g14_no_delete",
            tableName = "attachments",
            createSql = """
                CREATE TRIGGER trg_g14_no_delete BEFORE DELETE ON attachments
                BEGIN SELECT RAISE(ABORT,'G14 attachment metadata cannot be deleted'); END
            """.trimIndent()
        ),

        // G4: receipt_templates
        ManagedTriggerSpec(
            name = "trg_g4_validate_insert",
            tableName = "receipt_templates",
            createSql = """
                CREATE TRIGGER trg_g4_validate_insert BEFORE INSERT ON receipt_templates
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.template_name)=''
                    THEN RAISE(ABORT,'G4 id and template_name cannot be blank') END;
                  SELECT CASE WHEN NEW.document_type NOT IN ('ORDER_RECEIPT','PAYMENT_RECEIPT')
                    THEN RAISE(ABORT,'G4 only allows ORDER_RECEIPT or PAYMENT_RECEIPT') END;
                  SELECT CASE WHEN typeof(NEW.is_default)<>'integer' OR NEW.is_default NOT IN (0,1)
                    THEN RAISE(ABORT,'G4 is_default must be 0 or 1') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','INACTIVE')
                    THEN RAISE(ABORT,'G4 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    OR typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<NEW.created_at
                    THEN RAISE(ABORT,'G4 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g4_validate_update",
            tableName = "receipt_templates",
            createSql = """
                CREATE TRIGGER trg_g4_validate_update BEFORE UPDATE ON receipt_templates
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id
                    OR NEW.document_type<>OLD.document_type OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G4 template identity, document_type, and created_at are immutable') END;
                  SELECT CASE WHEN trim(NEW.template_name)=''
                    THEN RAISE(ABORT,'G4 template_name cannot be blank') END;
                  SELECT CASE WHEN typeof(NEW.is_default)<>'integer' OR NEW.is_default NOT IN (0,1)
                    THEN RAISE(ABORT,'G4 is_default must be 0 or 1') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','INACTIVE')
                    THEN RAISE(ABORT,'G4 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<OLD.created_at
                    THEN RAISE(ABORT,'G4 invalid updated_at') END;
                  SELECT CASE WHEN OLD.status='ACTIVE' AND NEW.status='INACTIVE'
                    AND NOT EXISTS (
                      SELECT 1 FROM receipt_templates t
                      WHERE t.business_id=OLD.business_id
                        AND t.document_type=OLD.document_type
                        AND t.status='ACTIVE'
                        AND t.id<>OLD.id
                    )
                    THEN RAISE(ABORT,'G4 cannot deactivate last active receipt template for document_type') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g4_no_delete",
            tableName = "receipt_templates",
            createSql = """
                CREATE TRIGGER trg_g4_no_delete BEFORE DELETE ON receipt_templates
                BEGIN SELECT RAISE(ABORT,'G4 receipt templates cannot be deleted; deactivate instead'); END
            """.trimIndent()
        ),

        // G5: receipt_template_versions
        ManagedTriggerSpec(
            name = "trg_g5_no_delete",
            tableName = "receipt_template_versions",
            createSql = """
                CREATE TRIGGER trg_g5_no_delete BEFORE DELETE ON receipt_template_versions
                BEGIN SELECT RAISE(ABORT,'G5 template versions are immutable'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g5_version_sequence",
            tableName = "receipt_template_versions",
            createSql = """
                CREATE TRIGGER trg_g5_version_sequence BEFORE INSERT ON receipt_template_versions
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G5 id cannot be blank') END;
                  SELECT CASE WHEN length(trim(NEW.template_config))=0
                    THEN RAISE(ABORT,'G5 template_config cannot be empty') END;
                  SELECT CASE WHEN typeof(NEW.version_number)<>'integer' OR NEW.version_number<=0
                    THEN RAISE(ABORT,'G5 version_number must be positive INTEGER') END;
                  SELECT CASE WHEN NEW.version_number<>COALESCE((
                    SELECT MAX(version_number)+1 FROM receipt_template_versions
                    WHERE business_id=NEW.business_id AND template_id=NEW.template_id
                  ),1) THEN RAISE(ABORT,'G5 version_number must be next consecutive version') END;
                  SELECT CASE WHEN typeof(NEW.effective_from)<>'integer' OR NEW.effective_from<0
                    THEN RAISE(ABORT,'G5 effective_from must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.effective_from<=COALESCE((
                    SELECT MAX(effective_from) FROM receipt_template_versions
                    WHERE business_id=NEW.business_id AND template_id=NEW.template_id
                  ),-1) THEN RAISE(ABORT,'G5 effective_from must be strictly increasing') END;
                  SELECT CASE WHEN NEW.effective_until IS NOT NULL
                    AND (typeof(NEW.effective_until)<>'integer' OR NEW.effective_until<=NEW.effective_from)
                    THEN RAISE(ABORT,'G5 effective_until must be greater than effective_from') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G5 created_at must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.created_by_user_id IS NOT NULL AND NOT EXISTS (
                    SELECT 1 FROM users
                    WHERE business_id=NEW.business_id
                      AND id=NEW.created_by_user_id
                      AND role='OWNER'
                      AND status='ACTIVE'
                  ) THEN RAISE(ABORT,'G5 actor must be ACTIVE OWNER in same business') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g5_effective_until_once",
            tableName = "receipt_template_versions",
            createSql = """
                CREATE TRIGGER trg_g5_effective_until_once BEFORE UPDATE ON receipt_template_versions
                WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.template_id<>OLD.template_id
                  OR NEW.version_number<>OLD.version_number OR NEW.template_config<>OLD.template_config
                  OR NEW.effective_from<>OLD.effective_from OR NEW.created_by_user_id IS NOT OLD.created_by_user_id
                  OR NEW.created_at<>OLD.created_at
                  OR NOT (OLD.effective_until IS NULL AND NEW.effective_until IS NOT NULL
                    AND typeof(NEW.effective_until)='integer'
                    AND NEW.effective_until>OLD.effective_from
                    AND EXISTS (
                      SELECT 1 FROM receipt_template_versions n
                      WHERE n.business_id=OLD.business_id
                        AND n.template_id=OLD.template_id
                        AND n.version_number=OLD.version_number+1
                        AND n.effective_from=NEW.effective_until
                    ))
                BEGIN
                  SELECT RAISE(ABORT,'G5 version is immutable; effective_until may be set once to next version start');
                END
            """.trimIndent()
        ),

        // G6: receipt_documents
        ManagedTriggerSpec(
            name = "trg_receipt_documents_no_update",
            tableName = "receipt_documents",
            createSql = """
                CREATE TRIGGER trg_receipt_documents_no_update BEFORE UPDATE ON receipt_documents
                BEGIN SELECT RAISE(ABORT,'receipt_documents is immutable'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_receipt_documents_no_delete",
            tableName = "receipt_documents",
            createSql = """
                CREATE TRIGGER trg_receipt_documents_no_delete BEFORE DELETE ON receipt_documents
                BEGIN SELECT RAISE(ABORT,'receipt_documents is immutable'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g6_template_source_validate",
            tableName = "receipt_documents",
            createSql = """
                CREATE TRIGGER trg_g6_template_source_validate BEFORE INSERT ON receipt_documents
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.document_number)=''
                    THEN RAISE(ABORT,'G6 id and document_number cannot be blank') END;
                  SELECT CASE WHEN typeof(NEW.issued_at)<>'integer' OR NEW.issued_at<0
                    THEN RAISE(ABORT,'G6 issued_at must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.document_type NOT IN ('ORDER_RECEIPT','PAYMENT_RECEIPT')
                    THEN RAISE(ABORT,'G6 only allows ORDER_RECEIPT or PAYMENT_RECEIPT') END;
                  SELECT CASE WHEN NOT (
                    (NEW.document_type='ORDER_RECEIPT' AND NEW.order_id IS NOT NULL AND NEW.payment_id IS NULL)
                    OR (NEW.document_type='PAYMENT_RECEIPT' AND NEW.payment_id IS NOT NULL AND NEW.order_id IS NULL)
                  ) THEN RAISE(ABORT,'G6 requires exactly one matching source FK for document_type') END;
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM receipt_template_versions v
                    JOIN receipt_templates t ON t.business_id=v.business_id AND t.id=v.template_id
                    WHERE v.business_id=NEW.business_id AND v.id=NEW.template_version_id
                      AND t.document_type=NEW.document_type AND t.status='ACTIVE'
                      AND v.effective_from<=NEW.issued_at
                      AND (v.effective_until IS NULL OR NEW.issued_at<v.effective_until)
                  ) THEN RAISE(ABORT,'G6 template version must match document type and issued_at interval') END;
                  SELECT CASE WHEN NEW.document_type='PAYMENT_RECEIPT'
                    AND (SELECT payment_status FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)<>'CONFIRMED'
                    THEN RAISE(ABORT,'G6 PAYMENT_RECEIPT requires CONFIRMED D3 payment') END;
                  SELECT CASE WHEN length(trim(NEW.document_snapshot))=0
                    THEN RAISE(ABORT,'G6 document_snapshot cannot be empty') END;
                  SELECT CASE WHEN NEW.file_attachment_id IS NOT NULL
                    AND (SELECT status FROM attachments WHERE business_id=NEW.business_id AND id=NEW.file_attachment_id)<>'ACTIVE'
                    THEN RAISE(ABORT,'G6 file_attachment_id must reference ACTIVE G14 attachment') END;
                END
            """.trimIndent()
        )
    )

    private val triggerSpecsV7ToV13: List<ManagedTriggerSpec> = listOf(
        buildG3InsertTriggerSpec(G3_ALLOWED_TYPES_V7_TO_V13),
        buildG3UpdateTriggerSpec(G3_ALLOWED_TYPES_V7_TO_V13)
    ) + sharedTriggerSpecs

    private val backupJobsTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        ManagedTriggerSpec(
            name = "trg_g21_backup_jobs_validate_insert",
            tableName = "backup_jobs",
            createSql = """
                CREATE TRIGGER trg_g21_backup_jobs_validate_insert BEFORE INSERT ON backup_jobs
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G21 id cannot be blank') END;
                  SELECT CASE WHEN NEW.backup_type NOT IN ('MANUAL')
                    THEN RAISE(ABORT,'G21 invalid backup_type') END;
                  SELECT CASE WHEN NEW.backup_scope NOT IN ('FULL')
                    THEN RAISE(ABORT,'G21 invalid backup_scope') END;
                  SELECT CASE WHEN NEW.status NOT IN ('RUNNING','FAILED','CANCELLED')
                    THEN RAISE(ABORT,'G21 direct INSERT of COMPLETED backup job is forbidden; must transition from RUNNING') END;
                  SELECT CASE WHEN typeof(NEW.started_at_utc)<>'integer' OR NEW.started_at_utc<0
                    THEN RAISE(ABORT,'G21 started_at_utc must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.status='RUNNING' AND NEW.finished_at_utc IS NOT NULL
                    THEN RAISE(ABORT,'G21 RUNNING backup job cannot have finished_at_utc') END;
                  SELECT CASE WHEN NEW.status IN ('FAILED','CANCELLED')
                    AND (NEW.finished_at_utc IS NULL OR typeof(NEW.finished_at_utc)<>'integer' OR NEW.finished_at_utc<NEW.started_at_utc)
                    THEN RAISE(ABORT,'G21 terminal backup job requires valid finished_at_utc >= started_at_utc') END;
                  SELECT CASE WHEN typeof(NEW.schema_version)<>'integer' OR NEW.schema_version<15
                    THEN RAISE(ABORT,'G21 schema_version must be >= 15') END;
                  SELECT CASE WHEN typeof(NEW.attachment_count)<>'integer' OR NEW.attachment_count<0
                    THEN RAISE(ABORT,'G21 attachment_count must be non-negative INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.archive_size_bytes)<>'integer' OR NEW.archive_size_bytes<0
                    THEN RAISE(ABORT,'G21 archive_size_bytes must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.saf_verification_status IS NOT NULL
                    THEN RAISE(ABORT,'G21 saf_verification_status can only be set on COMPLETED transition') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G21 created_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g21_backup_jobs_validate_update",
            tableName = "backup_jobs",
            createSql = """
                CREATE TRIGGER trg_g21_backup_jobs_validate_update BEFORE UPDATE ON backup_jobs
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id
                    OR NEW.created_by_user_id IS NOT OLD.created_by_user_id
                    OR NEW.backup_type<>OLD.backup_type
                    OR NEW.backup_scope<>OLD.backup_scope
                    OR NEW.started_at_utc<>OLD.started_at_utc
                    OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G21 backup job identity and start metadata are immutable') END;
                  SELECT CASE WHEN OLD.status<>'RUNNING' OR NEW.status NOT IN ('COMPLETED','FAILED','CANCELLED')
                    THEN RAISE(ABORT,'G21 invalid backup job status transition; only RUNNING -> COMPLETED|FAILED|CANCELLED is allowed') END;
                  SELECT CASE WHEN NEW.finished_at_utc IS NULL OR typeof(NEW.finished_at_utc)<>'integer' OR NEW.finished_at_utc<OLD.started_at_utc
                    THEN RAISE(ABORT,'G21 terminal backup job requires valid finished_at_utc >= started_at_utc') END;
                  SELECT CASE WHEN typeof(NEW.schema_version)<>'integer' OR NEW.schema_version<15
                    THEN RAISE(ABORT,'G21 schema_version must be >= 15') END;
                  SELECT CASE WHEN typeof(NEW.attachment_count)<>'integer' OR NEW.attachment_count<0
                    THEN RAISE(ABORT,'G21 attachment_count must be non-negative INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.archive_size_bytes)<>'integer' OR NEW.archive_size_bytes<0
                    THEN RAISE(ABORT,'G21 archive_size_bytes must be non-negative INTEGER') END;
                  SELECT CASE WHEN NEW.status='COMPLETED' AND NEW.archive_size_bytes<=0
                    THEN RAISE(ABORT,'G21 COMPLETED backup job requires archive_size_bytes > 0') END;
                  SELECT CASE WHEN NEW.status='COMPLETED'
                    AND (NEW.saf_verification_status IS NULL OR NEW.saf_verification_status NOT IN ('VERIFIED_RE_READ','UNVERIFIABLE_PROVIDER_NO_READ'))
                    THEN RAISE(ABORT,'G21 COMPLETED backup job requires valid saf_verification_status') END;
                  SELECT CASE WHEN NEW.status IN ('FAILED','CANCELLED') AND NEW.saf_verification_status IS NOT NULL
                    THEN RAISE(ABORT,'G21 non-COMPLETED backup job cannot carry saf_verification_status') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g21_backup_jobs_no_delete",
            tableName = "backup_jobs",
            createSql = """
                CREATE TRIGGER trg_g21_backup_jobs_no_delete BEFORE DELETE ON backup_jobs
                BEGIN SELECT RAISE(ABORT,'G21 backup_jobs rows cannot be deleted'); END
            """.trimIndent()
        )
    )

    private val triggerSpecsV14: List<ManagedTriggerSpec> = listOf(
        buildG3InsertTriggerSpec(G3_ALLOWED_TYPES_V14),
        buildG3UpdateTriggerSpec(G3_ALLOWED_TYPES_V14)
    ) + sharedTriggerSpecs

    private val triggerSpecsV15: List<ManagedTriggerSpec> = triggerSpecsV14 + backupJobsTriggerSpecs

    private val triggerSpecsV16: List<ManagedTriggerSpec> = triggerSpecsV15 + DomainGM603DatabaseContract.canonicalTriggerSpecs

    private val triggerSpecsV17: List<ManagedTriggerSpec> = triggerSpecsV16 + DomainGM604DatabaseContract.canonicalTriggerSpecs

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = triggerSpecsV17

    fun canonicalTriggerSpecsV14(): List<ManagedTriggerSpec> = triggerSpecsV14

    fun canonicalTriggerSpecsV15(): List<ManagedTriggerSpec> = triggerSpecsV15

    fun canonicalTriggerSpecsV16(): List<ManagedTriggerSpec> = triggerSpecsV16

    fun canonicalTriggerSpecs(useV14G3Allowlist: Boolean = true): List<ManagedTriggerSpec> =
        if (useV14G3Allowlist) triggerSpecsV16 else triggerSpecsV7ToV13

    init {
        val duplicateTriggers = triggerSpecsV16.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(duplicateTriggers.isEmpty()) {
            "Duplicate Domain G trigger names detected: ${duplicateTriggers.keys}"
        }
        val duplicateIndexes = canonicalPartialIndexSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(duplicateIndexes.isEmpty()) {
            "Duplicate Domain G partial index names detected: ${duplicateIndexes.keys}"
        }
    }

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

    fun execCreateTablesAndIndexes13To14(db: SupportSQLiteDatabase) {
        // 1. G14: attachments (parent FK for G6.file_attachment_id)
        db.execSQL(
            """
            CREATE TABLE `attachments` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `file_name` TEXT NOT NULL,
                `mime_type` TEXT NOT NULL,
                `file_size_bytes` INTEGER NOT NULL,
                `storage_path` TEXT NOT NULL,
                `checksum_sha256` TEXT NOT NULL,
                `attachment_type` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `created_by_user_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g14_attachments_business_id_id` ON `attachments` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `ix_attachments_checksum_status` ON `attachments` (`business_id`, `checksum_sha256`, `status`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g14_attachments_status_created` ON `attachments` (`business_id`, `status`, `created_at`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g14_attachments_created_by` ON `attachments` (`business_id`, `created_by_user_id`)"
        )

        // 2. G4: receipt_templates (parent FK for G5)
        db.execSQL(
            """
            CREATE TABLE `receipt_templates` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `template_name` TEXT NOT NULL,
                `document_type` TEXT NOT NULL,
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
            "CREATE UNIQUE INDEX `ux_g4_receipt_templates_business_id_id` ON `receipt_templates` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g4_receipt_templates_business_type_status` ON `receipt_templates` (`business_id`, `document_type`, `status`)"
        )

        // 3. G5: receipt_template_versions (parent FK for G6)
        db.execSQL(
            """
            CREATE TABLE `receipt_template_versions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `template_id` TEXT NOT NULL,
                `version_number` INTEGER NOT NULL,
                `template_config` TEXT NOT NULL,
                `effective_from` INTEGER NOT NULL,
                `effective_until` INTEGER,
                `created_by_user_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `template_id`) REFERENCES `receipt_templates`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g5_receipt_template_versions_business_id_id` ON `receipt_template_versions` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g5_receipt_template_versions_template_version` ON `receipt_template_versions` (`business_id`, `template_id`, `version_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g5_receipt_template_versions_effective` ON `receipt_template_versions` (`business_id`, `template_id`, `effective_from`, `effective_until`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g5_receipt_template_versions_created_by` ON `receipt_template_versions` (`business_id`, `created_by_user_id`)"
        )

        // 4. G6: receipt_documents
        db.execSQL(
            """
            CREATE TABLE `receipt_documents` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `document_number` TEXT NOT NULL,
                `document_type` TEXT NOT NULL,
                `template_version_id` TEXT NOT NULL,
                `order_id` TEXT,
                `payment_id` TEXT,
                `document_snapshot` TEXT NOT NULL,
                `file_attachment_id` TEXT,
                `issued_at` INTEGER NOT NULL,
                `created_by_user_id` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `template_version_id`) REFERENCES `receipt_template_versions`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `file_attachment_id`) REFERENCES `attachments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g6_receipt_documents_business_id_id` ON `receipt_documents` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g6_receipt_documents_document_number` ON `receipt_documents` (`business_id`, `document_number`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g6_receipt_documents_order_issued` ON `receipt_documents` (`business_id`, `order_id`, `issued_at`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g6_receipt_documents_payment_issued` ON `receipt_documents` (`business_id`, `payment_id`, `issued_at`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g6_receipt_documents_template_version` ON `receipt_documents` (`business_id`, `template_version_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g6_receipt_documents_file_attachment` ON `receipt_documents` (`business_id`, `file_attachment_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g6_receipt_documents_created_by` ON `receipt_documents` (`business_id`, `created_by_user_id`)"
        )
    }

    fun execCreateTablesAndIndexes14To15(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `backup_jobs` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `created_by_user_id` TEXT,
                `backup_type` TEXT NOT NULL,
                `backup_scope` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `started_at_utc` INTEGER NOT NULL,
                `finished_at_utc` INTEGER,
                `schema_version` INTEGER NOT NULL,
                `attachment_count` INTEGER NOT NULL,
                `archive_size_bytes` INTEGER NOT NULL,
                `saf_verification_status` TEXT,
                `error_summary` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_g21_backup_jobs_business_id_id` ON `backup_jobs` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g21_backup_jobs_business_started` ON `backup_jobs` (`business_id`, `started_at_utc`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g21_backup_jobs_status_started` ON `backup_jobs` (`status`, `started_at_utc`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_g21_backup_jobs_created_by` ON `backup_jobs` (`business_id`, `created_by_user_id`)"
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

    fun seedDefaultReceiptTemplates13To14(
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
                    "Migrasi v13 -> v14 mendeteksi business dengan id kosong"
                }
                businesses += Triple(id, createdAt, updatedAt)
            }
        }

        val requiredSpecs = listOf(
            Triple(
                ReceiptDocumentType.ORDER_RECEIPT.name,
                ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_NAME,
                ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON
            ),
            Triple(
                ReceiptDocumentType.PAYMENT_RECEIPT.name,
                ReceiptTemplateDefaults.DEFAULT_PAYMENT_TEMPLATE_NAME,
                ReceiptTemplateDefaults.DEFAULT_PAYMENT_TEMPLATE_CONFIG_JSON
            )
        )

        for ((businessId, bizCreatedAt, bizUpdatedAt) in businesses) {
            val seedTimestamp = maxOf(nowUtcMillis, bizCreatedAt, bizUpdatedAt, 1L)
            for ((docType, templateName, templateConfigJson) in requiredSpecs) {
                val templateCount = countRows(
                    db = db,
                    sql = "SELECT COUNT(*) FROM `receipt_templates` WHERE `business_id` = ? AND `document_type` = ?",
                    args = arrayOf(businessId, docType)
                )
                val activeDefaultCount = countRows(
                    db = db,
                    sql = """
                        SELECT COUNT(*) FROM `receipt_templates` t
                        WHERE t.`business_id` = ? AND t.`document_type` = ?
                          AND t.`status` = 'ACTIVE' AND t.`is_default` = 1
                    """.trimIndent(),
                    args = arrayOf(businessId, docType)
                )
                val versionForDefaultCount = countRows(
                    db = db,
                    sql = """
                        SELECT COUNT(*) FROM `receipt_template_versions` v
                        JOIN `receipt_templates` t ON t.`business_id` = v.`business_id` AND t.`id` = v.`template_id`
                        WHERE t.`business_id` = ? AND t.`document_type` = ?
                          AND t.`status` = 'ACTIVE' AND t.`is_default` = 1
                    """.trimIndent(),
                    args = arrayOf(businessId, docType)
                )

                when {
                    activeDefaultCount > 0 && versionForDefaultCount > 0 -> Unit
                    templateCount > 0 -> {
                        throw IllegalStateException(
                            "Migrasi v13 -> v14 ditolak: business $businessId memiliki template $docType dalam status tidak lengkap (activeDefault=$activeDefaultCount, versions=$versionForDefaultCount)"
                        )
                    }
                    else -> {
                        val templateId = java.util.UUID.randomUUID().toString()
                        val versionId = java.util.UUID.randomUUID().toString()
                        db.execSQL(
                            """
                            INSERT INTO `receipt_templates` (
                                `id`, `business_id`, `template_name`, `document_type`,
                                `is_default`, `status`, `created_at`, `updated_at`
                            ) VALUES (?, ?, ?, ?, 1, 'ACTIVE', ?, ?)
                            """.trimIndent(),
                            arrayOf<Any?>(
                                templateId,
                                businessId,
                                templateName,
                                docType,
                                seedTimestamp,
                                seedTimestamp
                            )
                        )
                        db.execSQL(
                            """
                            INSERT INTO `receipt_template_versions` (
                                `id`, `business_id`, `template_id`, `version_number`,
                                `template_config`, `effective_from`, `effective_until`,
                                `created_by_user_id`, `created_at`
                            ) VALUES (?, ?, ?, 1, ?, ?, NULL, NULL, ?)
                            """.trimIndent(),
                            arrayOf<Any?>(
                                versionId,
                                businessId,
                                templateId,
                                templateConfigJson,
                                seedTimestamp,
                                seedTimestamp
                            )
                        )
                    }
                }
            }
            perBusinessHook?.invoke(businessId, db)
        }

        // Strict post-seed invariant: every business must have active default G4 + G5 v1 for both ORDER_RECEIPT and PAYMENT_RECEIPT.
        for (docType in listOf(ReceiptDocumentType.ORDER_RECEIPT.name, ReceiptDocumentType.PAYMENT_RECEIPT.name)) {
            val missingDefaultCount = countRows(
                db = db,
                sql = """
                    SELECT COUNT(*) FROM `businesses` b
                    WHERE NOT EXISTS (
                        SELECT 1 FROM `receipt_templates` t
                        JOIN `receipt_template_versions` v
                          ON v.`business_id` = t.`business_id` AND v.`template_id` = t.`id`
                        WHERE t.`business_id` = b.`id`
                          AND t.`document_type` = ?
                          AND t.`status` = 'ACTIVE'
                          AND t.`is_default` = 1
                    )
                """.trimIndent(),
                args = arrayOf(docType)
            )
            check(missingDefaultCount == 0) {
                "Migrasi v13 -> v14 gagal verifikasi seed G4/G5 ($docType): missing=$missingDefaultCount"
            }
        }
        val orphanTemplateCount = countRows(
            db = db,
            sql = """
                SELECT COUNT(*) FROM `receipt_templates` t
                WHERE NOT EXISTS (
                    SELECT 1 FROM `receipt_template_versions` v
                    WHERE v.`business_id` = t.`business_id` AND v.`template_id` = t.`id`
                )
            """.trimIndent(),
            args = emptyArray()
        )
        check(orphanTemplateCount == 0) {
            "Migrasi v13 -> v14 gagal verifikasi seed G4/G5: template tanpa versi=$orphanTemplateCount"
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

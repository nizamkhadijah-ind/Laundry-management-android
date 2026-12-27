package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Canonical Room schema contract for M7-03 table `tenant_registration_requests`
 * (migration v17 -> v18).
 *
 * Enforces:
 * - At most one `ACTIVE` request per `(tenant_id, device_id)` via partial unique index.
 * - Immutable core request fields after insert.
 * - Append-only history (no DELETE).
 * - Terminal states (`EXPIRED`, `CONSUMED`, `CANCELLED`) can never transition back to `ACTIVE`.
 * - `tenant_id == business_id`, valid TTL (`0 < expires_at - issued_at <= 600000`),
 *   `device_fingerprint` length 64, `request_type = 'REGISTER_TENANT'`, `current_sequence >= 0`.
 */
internal object TenantRegistrationDatabaseContract {

    const val TABLE_NAME = "tenant_registration_requests"
    const val PARTIAL_UNIQUE_ACTIVE_INDEX = "ux_tenant_reg_req_active_tenant_device"

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = PARTIAL_UNIQUE_ACTIVE_INDEX,
            tableName = TABLE_NAME,
            createSql = """
                CREATE UNIQUE INDEX `$PARTIAL_UNIQUE_ACTIVE_INDEX`
                ON `$TABLE_NAME` (`tenant_id`, `device_id`)
                WHERE `status` = 'ACTIVE'
            """.trimIndent()
        )
    )

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        ManagedTriggerSpec(
            name = "trg_tenant_reg_req_validate_insert",
            tableName = TABLE_NAME,
            createSql = """
                CREATE TRIGGER trg_tenant_reg_req_validate_insert BEFORE INSERT ON $TABLE_NAME
                BEGIN
                  SELECT CASE WHEN trim(NEW.request_id)='' OR trim(NEW.business_id)='' OR trim(NEW.tenant_id)=''
                    OR trim(NEW.device_id)='' OR trim(NEW.device_fingerprint)='' OR trim(NEW.challenge_id)=''
                    OR trim(NEW.request_type)=''
                    THEN RAISE(ABORT,'M7-03 required fields cannot be blank') END;
                  SELECT CASE WHEN NEW.tenant_id<>NEW.business_id
                    THEN RAISE(ABORT,'M7-03 tenant_id must equal business_id') END;
                  SELECT CASE WHEN length(NEW.device_fingerprint)<>64
                    THEN RAISE(ABORT,'M7-03 device_fingerprint must be 64 hex chars') END;
                  SELECT CASE WHEN NEW.request_type<>'REGISTER_TENANT'
                    THEN RAISE(ABORT,'M7-03 invalid request_type') END;
                  SELECT CASE WHEN typeof(NEW.current_sequence)<>'integer' OR NEW.current_sequence<0
                    THEN RAISE(ABORT,'M7-03 current_sequence must be non-negative INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.issued_at)<>'integer' OR NEW.issued_at<=0
                    OR typeof(NEW.expires_at)<>'integer' OR NEW.expires_at<=NEW.issued_at
                    OR (NEW.expires_at - NEW.issued_at)>600000
                    THEN RAISE(ABORT,'M7-03 invalid issued_at/expires_at TTL window') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','EXPIRED','CONSUMED','CANCELLED')
                    THEN RAISE(ABORT,'M7-03 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    OR typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<NEW.created_at
                    THEN RAISE(ABORT,'M7-03 invalid created_at/updated_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_tenant_reg_req_validate_update",
            tableName = TABLE_NAME,
            createSql = """
                CREATE TRIGGER trg_tenant_reg_req_validate_update BEFORE UPDATE ON $TABLE_NAME
                BEGIN
                  SELECT CASE WHEN NEW.request_id<>OLD.request_id
                    OR NEW.business_id<>OLD.business_id
                    OR NEW.tenant_id<>OLD.tenant_id
                    OR NEW.device_id<>OLD.device_id
                    OR NEW.device_fingerprint<>OLD.device_fingerprint
                    OR NEW.challenge_id<>OLD.challenge_id
                    OR NEW.issued_at<>OLD.issued_at
                    OR NEW.expires_at<>OLD.expires_at
                    OR NEW.request_type<>OLD.request_type
                    OR NEW.current_sequence<>OLD.current_sequence
                    OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'M7-03 core request fields are immutable') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','EXPIRED','CONSUMED','CANCELLED')
                    THEN RAISE(ABORT,'M7-03 invalid status') END;
                  SELECT CASE WHEN OLD.status<>'ACTIVE' AND NEW.status<>OLD.status
                    THEN RAISE(ABORT,'M7-03 terminal request status cannot be changed') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<OLD.updated_at
                    THEN RAISE(ABORT,'M7-03 updated_at cannot move backwards') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_tenant_reg_req_no_delete",
            tableName = TABLE_NAME,
            createSql = """
                CREATE TRIGGER trg_tenant_reg_req_no_delete BEFORE DELETE ON $TABLE_NAME
                BEGIN
                  SELECT RAISE(ABORT,'M7-03 tenant registration requests history cannot be deleted');
                END
            """.trimIndent()
        )
    )

    init {
        val dupTriggers = canonicalTriggerSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(dupTriggers.isEmpty()) { "Duplicate M7-03 triggers: ${dupTriggers.keys}" }
    }

    fun execCreateTablesAndIndexes17To18(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `$TABLE_NAME` (
                `request_id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `tenant_id` TEXT NOT NULL,
                `device_id` TEXT NOT NULL,
                `device_fingerprint` TEXT NOT NULL,
                `challenge_id` TEXT NOT NULL,
                `issued_at` INTEGER NOT NULL,
                `expires_at` INTEGER NOT NULL,
                `request_type` TEXT NOT NULL,
                `current_sequence` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`request_id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX `idx_tenant_reg_req_business_status` " +
                "ON `$TABLE_NAME` (`business_id`, `status`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_tenant_reg_req_tenant_device_status` " +
                "ON `$TABLE_NAME` (`tenant_id`, `device_id`, `status`)"
        )
    }
}

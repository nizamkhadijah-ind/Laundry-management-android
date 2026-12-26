package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Canonical Room schema contract for M6-04 tables G24 and G25 (migration v16 -> v17).
 */
internal object DomainGM604DatabaseContract {

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        // G24: export_jobs
        ManagedTriggerSpec(
            name = "trg_g24_export_jobs_validate_insert",
            tableName = "export_jobs",
            createSql = """
                CREATE TRIGGER trg_g24_export_jobs_validate_insert BEFORE INSERT ON export_jobs
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.business_id)='' OR trim(NEW.filter_snapshot)='' OR trim(NEW.requested_by_user_id)=''
                    THEN RAISE(ABORT,'G24 required fields cannot be blank') END;
                  SELECT CASE WHEN NEW.export_type NOT IN ('CUSTOMERS','ORDERS','PAYMENTS','REPORT','INVENTORY','FULL_DATA')
                    THEN RAISE(ABORT,'G24 invalid export_type') END;
                  SELECT CASE WHEN NEW.file_format NOT IN ('CSV','XLSX','PDF')
                    THEN RAISE(ABORT,'G24 invalid file_format') END;
                  SELECT CASE WHEN NEW.status NOT IN ('QUEUED','RUNNING','COMPLETED','FAILED')
                    THEN RAISE(ABORT,'G24 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G24 created_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g24_export_jobs_validate_update",
            tableName = "export_jobs",
            createSql = """
                CREATE TRIGGER trg_g24_export_jobs_validate_update BEFORE UPDATE ON export_jobs
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.export_type<>OLD.export_type OR NEW.file_format<>OLD.file_format OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G24 core identity and export type are immutable') END;
                  SELECT CASE WHEN NEW.status NOT IN ('QUEUED','RUNNING','COMPLETED','FAILED')
                    THEN RAISE(ABORT,'G24 invalid status') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g24_export_jobs_no_delete",
            tableName = "export_jobs",
            createSql = """
                CREATE TRIGGER trg_g24_export_jobs_no_delete BEFORE DELETE ON export_jobs
                BEGIN SELECT RAISE(ABORT,'G24 export jobs ledger records are append/state-machine and cannot be deleted'); END
            """.trimIndent()
        ),

        // G25: data_export_files
        ManagedTriggerSpec(
            name = "trg_g25_data_export_files_validate_insert",
            tableName = "data_export_files",
            createSql = """
                CREATE TRIGGER trg_g25_data_export_files_validate_insert BEFORE INSERT ON data_export_files
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.business_id)='' OR trim(NEW.export_job_id)='' OR trim(NEW.file_name)='' OR trim(NEW.file_path)='' OR trim(NEW.checksum_sha256)=''
                    THEN RAISE(ABORT,'G25 required fields cannot be blank') END;
                  SELECT CASE WHEN typeof(NEW.file_size_bytes)<>'integer' OR NEW.file_size_bytes<0
                    THEN RAISE(ABORT,'G25 file_size_bytes must be >= 0') END;
                  SELECT CASE WHEN NEW.expires_at IS NOT NULL AND NEW.expires_at<=NEW.created_at
                    THEN RAISE(ABORT,'G25 expires_at must be greater than created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g25_data_export_files_no_update",
            tableName = "data_export_files",
            createSql = """
                CREATE TRIGGER trg_g25_data_export_files_no_update BEFORE UPDATE ON data_export_files
                BEGIN SELECT RAISE(ABORT,'G25 data export files metadata is immutable'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g25_data_export_files_no_delete",
            tableName = "data_export_files",
            createSql = """
                CREATE TRIGGER trg_g25_data_export_files_no_delete BEFORE DELETE ON data_export_files
                BEGIN SELECT RAISE(ABORT,'G25 data export files cannot be deleted'); END
            """.trimIndent()
        )
    )

    init {
        val dupTriggers = canonicalTriggerSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(dupTriggers.isEmpty()) { "Duplicate G24-G25 triggers: ${dupTriggers.keys}" }
    }

    fun execCreateTablesAndIndexes16To17(db: SupportSQLiteDatabase) {
        // G24: export_jobs
        db.execSQL(
            """
            CREATE TABLE `export_jobs` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `export_type` TEXT NOT NULL,
                `file_format` TEXT NOT NULL,
                `filter_snapshot` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `requested_by_user_id` TEXT NOT NULL,
                `started_at_utc` INTEGER,
                `completed_at_utc` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `requested_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g24_export_jobs_business_id_id` ON `export_jobs` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `idx_g24_export_jobs_business_created` ON `export_jobs` (`business_id`, `created_at`)")
        db.execSQL("CREATE INDEX `idx_g24_export_jobs_status_created` ON `export_jobs` (`status`, `created_at`)")
        db.execSQL("CREATE INDEX `idx_g24_export_jobs_requested_by` ON `export_jobs` (`business_id`, `requested_by_user_id`)")

        // G25: data_export_files
        db.execSQL(
            """
            CREATE TABLE `data_export_files` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `export_job_id` TEXT NOT NULL,
                `file_name` TEXT NOT NULL,
                `file_path` TEXT NOT NULL,
                `file_size_bytes` INTEGER NOT NULL,
                `checksum_sha256` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `expires_at` INTEGER,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `export_job_id`) REFERENCES `export_jobs`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g25_data_export_files_business_id_id` ON `data_export_files` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `idx_g25_data_export_files_business_job` ON `data_export_files` (`business_id`, `export_job_id`)")
    }
}

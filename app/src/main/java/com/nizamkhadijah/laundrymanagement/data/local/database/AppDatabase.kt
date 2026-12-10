package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSecuritySettingsDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RegisteredDeviceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserSessionDao
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSecuritySettingsEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity

@Database(
    entities = [
        BusinessEntity::class,
        UserEntity::class,
        UserPermissionEntity::class,
        RegisteredDeviceEntity::class,
        UserSessionEntity::class,
        BusinessSecuritySettingsEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun businessDao(): BusinessDao

    abstract fun userDao(): UserDao

    abstract fun userPermissionDao(): UserPermissionDao

    abstract fun registeredDeviceDao(): RegisteredDeviceDao

    abstract fun userSessionDao(): UserSessionDao

    abstract fun businessSecuritySettingsDao(): BusinessSecuritySettingsDao

    companion object {
        const val DATABASE_NAME = "zamira_wash_local.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `users` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL,
                        `phone` TEXT,
                        `pin_hash` TEXT NOT NULL,
                        `pin_salt` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `last_login_at` INTEGER,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_users_business_id_id` ON `users` (`business_id`, `id`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_permissions` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `permission_code` TEXT NOT NULL,
                        `is_allowed` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`, `user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_user_permissions_business_id_user_id_permission_code` ON `user_permissions` (`business_id`, `user_id`, `permission_code`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_permissions_business_id_permission_code` ON `user_permissions` (`business_id`, `permission_code`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_permissions_user_id` ON `user_permissions` (`user_id`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `registered_devices` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `device_name` TEXT NOT NULL,
                        `device_type` TEXT NOT NULL,
                        `app_installation_id` TEXT NOT NULL,
                        `central_device_id` TEXT,
                        `is_primary` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `registered_at` INTEGER NOT NULL,
                        `last_seen_at` INTEGER,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_registered_devices_business_id_id` ON `registered_devices` (`business_id`, `id`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_registered_devices_business_id_app_installation_id` ON `registered_devices` (`business_id`, `app_installation_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_registered_devices_business_id_is_primary_status` ON `registered_devices` (`business_id`, `is_primary`, `status`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_sessions` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `device_id` TEXT NOT NULL,
                        `started_at` INTEGER NOT NULL,
                        `last_activity_at` INTEGER NOT NULL,
                        `locked_at` INTEGER,
                        `ended_at` INTEGER,
                        `status` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`, `user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`business_id`, `device_id`) REFERENCES `registered_devices`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_user_id` ON `user_sessions` (`business_id`, `user_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_device_id` ON `user_sessions` (`business_id`, `device_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_device_id_status` ON `user_sessions` (`business_id`, `device_id`, `status`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_status` ON `user_sessions` (`business_id`, `status`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_security_settings` (
                        `business_id` TEXT NOT NULL,
                        `idle_timeout` TEXT NOT NULL DEFAULT 'FIVE_MINUTES',
                        `background_timeout` TEXT NOT NULL DEFAULT 'FIVE_MINUTES',
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`business_id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `business_security_settings` (
                        `business_id`, `idle_timeout`, `background_timeout`, `updated_at`
                    )
                    SELECT `id`, 'FIVE_MINUTES', 'FIVE_MINUTES', `updated_at`
                    FROM `businesses`
                    """.trimIndent()
                )

                installConstraintTriggers(db)
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `users` ADD COLUMN `must_change_pin` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        internal fun installConstraintTriggers(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_registered_devices_one_primary_active_insert`
                BEFORE INSERT ON `registered_devices`
                WHEN NEW.`is_primary` = 1 AND NEW.`status` = 'ACTIVE'
                BEGIN
                    SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active primary device per business')
                    WHERE EXISTS (
                        SELECT 1 FROM `registered_devices`
                        WHERE `business_id` = NEW.`business_id`
                          AND `is_primary` = 1
                          AND `status` = 'ACTIVE'
                    );
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_registered_devices_one_primary_active_update`
                BEFORE UPDATE ON `registered_devices`
                WHEN NEW.`is_primary` = 1 AND NEW.`status` = 'ACTIVE'
                BEGIN
                    SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active primary device per business')
                    WHERE EXISTS (
                        SELECT 1 FROM `registered_devices`
                        WHERE `business_id` = NEW.`business_id`
                          AND `is_primary` = 1
                          AND `status` = 'ACTIVE'
                          AND `id` != NEW.`id`
                    );
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_user_sessions_one_active_per_device_insert`
                BEFORE INSERT ON `user_sessions`
                WHEN NEW.`status` = 'ACTIVE'
                BEGIN
                    SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active session per device')
                    WHERE EXISTS (
                        SELECT 1 FROM `user_sessions`
                        WHERE `business_id` = NEW.`business_id`
                          AND `device_id` = NEW.`device_id`
                          AND `status` = 'ACTIVE'
                    );
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_user_sessions_one_active_per_device_update`
                BEFORE UPDATE ON `user_sessions`
                WHEN NEW.`status` = 'ACTIVE'
                BEGIN
                    SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active session per device')
                    WHERE EXISTS (
                        SELECT 1 FROM `user_sessions`
                        WHERE `business_id` = NEW.`business_id`
                          AND `device_id` = NEW.`device_id`
                          AND `status` = 'ACTIVE'
                          AND `id` != NEW.`id`
                    );
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_business_security_settings_validate_insert`
                BEFORE INSERT ON `business_security_settings`
                WHEN NEW.`idle_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                  OR NEW.`background_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                BEGIN
                    SELECT RAISE(ABORT, 'CHECK constraint failed: invalid auto_lock duration option');
                END
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_business_security_settings_validate_update`
                BEFORE UPDATE ON `business_security_settings`
                WHEN NEW.`idle_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                  OR NEW.`background_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                BEGIN
                    SELECT RAISE(ABORT, 'CHECK constraint failed: invalid auto_lock duration option');
                END
                """.trimIndent()
            )
        }

        private val constraintCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                installConstraintTriggers(db)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                if (!db.isReadOnly) {
                    installConstraintTriggers(db)
                }
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .addCallback(constraintCallback)
                    .build()
                    .also { created ->
                        instance = created
                    }
            }
        }
    }
}

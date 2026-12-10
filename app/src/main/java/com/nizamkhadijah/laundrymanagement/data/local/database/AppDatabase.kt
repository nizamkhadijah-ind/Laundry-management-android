package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity

@Database(
    entities = [
        BusinessEntity::class,
        UserEntity::class,
        UserPermissionEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun businessDao(): BusinessDao

    abstract fun userDao(): UserDao

    abstract fun userPermissionDao(): UserPermissionDao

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

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { created ->
                        instance = created
                    }
            }
        }
    }
}

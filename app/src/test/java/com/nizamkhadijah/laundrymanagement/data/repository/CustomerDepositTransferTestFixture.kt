package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID

internal object DepositTransferTestFixture {
    const val DEFAULT_CREATED_AT = 1767225600000L // 2026-01-01T00:00:00Z
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    fun openFileBackedDb(context: Context, dbName: String): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    fun openInMemoryDb(context: Context): AppDatabase {
        return Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    fun seedBusiness(
        db: AppDatabase,
        businessId: String,
        timezone: String = "Asia/Jakarta",
        status: String = BusinessStatus.ACTIVE.name
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, 'Zamira Test', 'Owner Zamira', NULL, NULL, ?, ?, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf(businessId, status, RegistrationStatus.LOCAL_ONLY.name, timezone, DEFAULT_CREATED_AT, DEFAULT_CREATED_AT)
        )
    }

    fun seedUser(
        db: AppDatabase,
        userId: String,
        businessId: String,
        role: UserRole = UserRole.OWNER,
        status: UserStatus = UserStatus.ACTIVE,
        displayName: String = "User $userId"
    ) {
        val hash = pinHasher.hashPin("123456")
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, ?, NULL, ?, ?, ?, ?, ?, NULL, 0)
            """.trimIndent(),
            arrayOf(userId, businessId, displayName, hash.pinHash, hash.pinSalt, role.name, status.name, DEFAULT_CREATED_AT)
        )
    }

    fun seedSession(
        db: AppDatabase,
        sessionId: String,
        businessId: String,
        userId: String,
        status: UserSessionStatus = UserSessionStatus.ACTIVE,
        deviceId: String = "dev-$sessionId"
    ) {
        val writableDb = db.openHelper.writableDatabase
        val deviceExists = writableDb.query(
            "SELECT 1 FROM registered_devices WHERE business_id = ? AND id = ? LIMIT 1",
            arrayOf(businessId, deviceId)
        ).use { it.moveToFirst() }
        if (!deviceExists) {
            val hasPrimary = writableDb.query(
                "SELECT 1 FROM registered_devices WHERE business_id = ? AND is_primary = 1 AND status = 'ACTIVE' LIMIT 1",
                arrayOf(businessId)
            ).use { it.moveToFirst() }
            val isPrimary = if (hasPrimary) 0 else 1
            writableDb.execSQL(
                """
                INSERT INTO registered_devices (
                    id, business_id, device_name, device_type, app_installation_id,
                    central_device_id, is_primary, status, registered_at, last_seen_at
                ) VALUES (?, ?, 'POS Tablet', 'TABLET', ?, NULL, ?, 'ACTIVE', ?, NULL)
                """.trimIndent(),
                arrayOf(deviceId, businessId, "inst-$deviceId", isPrimary, DEFAULT_CREATED_AT)
            )
        }
        val lockedAt: Long? = if (status == UserSessionStatus.LOCKED) DEFAULT_CREATED_AT else null
        val endedAt: Long? = if (status == UserSessionStatus.ENDED) DEFAULT_CREATED_AT else null
        writableDb.execSQL(
            """
            INSERT INTO user_sessions (
                id, business_id, user_id, device_id, started_at, last_activity_at,
                locked_at, ended_at, status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                sessionId,
                businessId,
                userId,
                deviceId,
                DEFAULT_CREATED_AT,
                DEFAULT_CREATED_AT,
                lockedAt,
                endedAt,
                status.name
            )
        )
    }

    fun seedCustomer(
        db: AppDatabase,
        customerId: String,
        businessId: String,
        name: String
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf(customerId, businessId, "PEL-${customerId.take(12)}", name, name.lowercase(), DEFAULT_CREATED_AT, DEFAULT_CREATED_AT)
        )
    }

    fun seedCustomerDeposit(
        db: AppDatabase,
        depositId: String,
        businessId: String,
        customerId: String,
        depositNumber: String,
        status: String = "ACTIVE"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_deposits (
                id, business_id, customer_id, deposit_number, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf(depositId, businessId, customerId, depositNumber, status, DEFAULT_CREATED_AT, DEFAULT_CREATED_AT)
        )
    }

    data class StandardTenantSeed(
        val businessId: String = "biz-x20-${UUID.randomUUID()}",
        val ownerId: String = "usr-owner-${UUID.randomUUID()}",
        val sessionId: String = "sess-${UUID.randomUUID()}",
        val sourceCustomerId: String = "cust-src-${UUID.randomUUID()}",
        val destinationCustomerId: String = "cust-dst-${UUID.randomUUID()}",
        val sourceDepositId: String = "dep-src-${UUID.randomUUID()}",
        val destinationDepositId: String = "dep-dst-${UUID.randomUUID()}"
    )

    fun seedStandardTenant(db: AppDatabase): StandardTenantSeed {
        val seed = StandardTenantSeed()
        seedBusiness(db, seed.businessId)
        seedUser(db, seed.ownerId, seed.businessId, UserRole.OWNER, UserStatus.ACTIVE)
        seedSession(db, seed.sessionId, seed.businessId, seed.ownerId, UserSessionStatus.ACTIVE)
        seedCustomer(db, seed.sourceCustomerId, seed.businessId, "Customer Source")
        seedCustomer(db, seed.destinationCustomerId, seed.businessId, "Customer Dest")
        seedCustomerDeposit(db, seed.sourceDepositId, seed.businessId, seed.sourceCustomerId, "DEP-SRC-01")
        seedCustomerDeposit(db, seed.destinationDepositId, seed.businessId, seed.destinationCustomerId, "DEP-DST-01")
        return seed
    }
}

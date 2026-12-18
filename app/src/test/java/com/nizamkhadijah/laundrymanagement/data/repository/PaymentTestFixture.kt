package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.util.UUID
import java.util.concurrent.Executor

internal object PaymentTestFixture {
    const val DEFAULT_TIME_MS = 1767225600000L // 2026-01-01T00:00:00Z
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    fun openInMemoryDb(
        context: Context,
        queryCallback: RoomDatabase.QueryCallback? = null
    ): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (queryCallback != null) {
            builder.setQueryCallback(queryCallback, Executor { it.run() })
        }
        return builder.build()
    }

    fun seedBusiness(
        db: AppDatabase,
        businessId: String,
        status: BusinessStatus = BusinessStatus.ACTIVE,
        timezone: String = "Asia/Jakarta"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, 'Zamira Payment Test', 'Owner Zamira', NULL, NULL, ?, ?, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(businessId, status.name, RegistrationStatus.LOCAL_ONLY.name, timezone, DEFAULT_TIME_MS, DEFAULT_TIME_MS)
        )
    }

    fun seedUser(
        db: AppDatabase,
        userId: String,
        businessId: String,
        role: UserRole,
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
            arrayOf<Any?>(userId, businessId, displayName, hash.pinHash, hash.pinSalt, role.name, status.name, DEFAULT_TIME_MS)
        )
    }

    fun seedPermission(
        db: AppDatabase,
        businessId: String,
        userId: String,
        grantedByUserId: String,
        permissionCode: PermissionCode,
        isAllowed: Int = 1
    ) {
        @Suppress("UNUSED_VARIABLE")
        val unusedActor = grantedByUserId
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO user_permissions (
                id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                "perm-${UUID.randomUUID()}",
                businessId,
                userId,
                permissionCode.name,
                isAllowed,
                DEFAULT_TIME_MS,
                DEFAULT_TIME_MS
            )
        )
    }

    fun updatePermissionAllowed(
        db: AppDatabase,
        businessId: String,
        userId: String,
        permissionCode: PermissionCode,
        isAllowed: Int
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            UPDATE user_permissions
            SET is_allowed = ?, updated_at = ?
            WHERE business_id = ? AND user_id = ? AND permission_code = ?
            """.trimIndent(),
            arrayOf<Any?>(isAllowed, DEFAULT_TIME_MS + 10_000L, businessId, userId, permissionCode.name)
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
                ) VALUES (?, ?, 'POS Device', 'TABLET', ?, NULL, ?, 'ACTIVE', ?, NULL)
                """.trimIndent(),
                arrayOf<Any?>(deviceId, businessId, "inst-$deviceId", isPrimary, DEFAULT_TIME_MS)
            )
        }
        val lockedAt: Long? = if (status == UserSessionStatus.LOCKED) DEFAULT_TIME_MS else null
        val endedAt: Long? = if (status == UserSessionStatus.ENDED) DEFAULT_TIME_MS else null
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
                DEFAULT_TIME_MS,
                DEFAULT_TIME_MS,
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
        name: String = "Pelanggan $customerId",
        status: String = "ACTIVE"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, ?, 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                customerId,
                businessId,
                "PEL-${customerId.take(10)}",
                name,
                name.lowercase(),
                status,
                DEFAULT_TIME_MS,
                DEFAULT_TIME_MS
            )
        )
    }

    fun seedOrder(
        db: AppDatabase,
        orderId: String,
        businessId: String,
        customerId: String,
        createdByUserId: String,
        grandTotal: Long,
        orderStatus: OrderStatus = OrderStatus.IN_PROGRESS,
        paymentStatus: PaymentStatus = PaymentStatus.UNPAID
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                orderId,
                businessId,
                customerId,
                "ORD-${orderId.take(10)}",
                "idem-ord-$orderId",
                "a".repeat(64),
                orderStatus.name,
                paymentStatus.name,
                grandTotal,
                grandTotal,
                createdByUserId,
                DEFAULT_TIME_MS,
                DEFAULT_TIME_MS
            )
        )
    }

    fun seedFinancialAccount(
        db: AppDatabase,
        accountId: String,
        businessId: String,
        accountCode: String,
        accountName: String,
        accountType: String,
        openingBalance: Long = 0L,
        isDefault: Int = 0,
        status: String = "ACTIVE"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default, status,
                created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                accountId,
                businessId,
                accountCode,
                accountName,
                accountType,
                openingBalance,
                isDefault,
                status,
                DEFAULT_TIME_MS,
                DEFAULT_TIME_MS
            )
        )
    }

    fun seedPaymentMethod(
        db: AppDatabase,
        methodId: String,
        businessId: String,
        methodCode: String,
        methodName: String,
        methodType: String,
        requiresManualConfirmation: Int,
        defaultAccountId: String?,
        status: String = "ACTIVE"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                methodId,
                businessId,
                methodCode,
                methodName,
                methodType,
                requiresManualConfirmation,
                defaultAccountId,
                status,
                DEFAULT_TIME_MS,
                DEFAULT_TIME_MS
            )
        )
    }

    fun seedCustomerDeposit(
        db: AppDatabase,
        depositId: String,
        businessId: String,
        customerId: String,
        depositNumber: String = "DEP-${depositId.take(8)}",
        status: String = "ACTIVE"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_deposits (
                id, business_id, customer_id, deposit_number, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(depositId, businessId, customerId, depositNumber, status, DEFAULT_TIME_MS, DEFAULT_TIME_MS)
        )
    }

    fun seedCustomerCredit(
        db: AppDatabase,
        creditId: String,
        businessId: String,
        customerId: String,
        creditNumber: String = "CRD-${creditId.take(8)}",
        status: String = "ACTIVE"
    ) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO customer_credits (
                id, business_id, customer_id, credit_number, status, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(creditId, businessId, customerId, creditNumber, status, DEFAULT_TIME_MS, DEFAULT_TIME_MS)
        )
    }

    fun queryTableCountForBusiness(db: AppDatabase, table: String, businessId: String): Int {
        return db.openHelper.writableDatabase.query(
            "SELECT COUNT(*) FROM $table WHERE business_id = ?",
            arrayOf(businessId)
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
    }

    data class PaymentTenantSeed(
        val businessId: String,
        val ownerId: String,
        val ownerSessionId: String,
        val cashierUserId: String,
        val cashierSessionId: String,
        val cashierNoPermUserId: String,
        val cashierNoPermSessionId: String,
        val customerId: String,
        val otherCustomerId: String,
        val cashAccountId: String,
        val bankAccountId: String,
        val cashMethodId: String,
        val transferMethodId: String,
        val qrisMethodId: String,
        val orderId: String,
        val secondOrderId: String,
        val depositId: String,
        val creditId: String
    )

    fun seedStandardPaymentTenant(
        db: AppDatabase,
        suffix: String = UUID.randomUUID().toString().take(8),
        orderGrandTotal: Long = 100_000L,
        secondOrderGrandTotal: Long = 50_000L,
        cashOpeningBalance: Long = 500_000L,
        bankOpeningBalance: Long = 1_000_000L
    ): PaymentTenantSeed {
        val bizId = "biz-pay-$suffix"
        val ownerId = "usr-owner-$suffix"
        val ownerSessionId = "sess-owner-$suffix"
        val cashierId = "usr-cashier-$suffix"
        val cashierSessionId = "sess-cashier-$suffix"
        val cashierNoPermId = "usr-noperm-$suffix"
        val cashierNoPermSessionId = "sess-noperm-$suffix"
        val custId = "cust-a-$suffix"
        val otherCustId = "cust-b-$suffix"
        val cashAccId = "acc-cash-$suffix"
        val bankAccId = "acc-bank-$suffix"
        val cashMethodId = "pm-cash-$suffix"
        val transferMethodId = "pm-trf-$suffix"
        val qrisMethodId = "pm-qris-$suffix"
        val orderId = "ord-1-$suffix"
        val secondOrderId = "ord-2-$suffix"
        val depositId = "dep-1-$suffix"
        val creditId = "crd-1-$suffix"

        seedBusiness(db, bizId)
        seedUser(db, ownerId, bizId, UserRole.OWNER, UserStatus.ACTIVE, "Owner $suffix")
        seedUser(db, cashierId, bizId, UserRole.EMPLOYEE, UserStatus.ACTIVE, "Cashier $suffix")
        seedUser(db, cashierNoPermId, bizId, UserRole.EMPLOYEE, UserStatus.ACTIVE, "NoPerm $suffix")
        seedPermission(db, bizId, cashierId, ownerId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 1)
        seedSession(db, ownerSessionId, bizId, ownerId)
        seedSession(db, cashierSessionId, bizId, cashierId)
        seedSession(db, cashierNoPermSessionId, bizId, cashierNoPermId)

        seedCustomer(db, custId, bizId, "Sari $suffix")
        seedCustomer(db, otherCustId, bizId, "Budi $suffix")
        seedOrder(db, orderId, bizId, custId, ownerId, grandTotal = orderGrandTotal)
        seedOrder(db, secondOrderId, bizId, otherCustId, ownerId, grandTotal = secondOrderGrandTotal)
        seedCustomerDeposit(db, depositId, bizId, custId, "DEP-$suffix")
        seedCustomerCredit(db, creditId, bizId, custId, "CRD-$suffix")

        seedFinancialAccount(
            db = db,
            accountId = cashAccId,
            businessId = bizId,
            accountCode = "CASH_MAIN",
            accountName = "Kas Utama",
            accountType = "CASH",
            openingBalance = cashOpeningBalance,
            isDefault = 1
        )
        seedFinancialAccount(
            db = db,
            accountId = bankAccId,
            businessId = bizId,
            accountCode = "BANK_BCA",
            accountName = "Bank BCA",
            accountType = "BANK",
            openingBalance = bankOpeningBalance,
            isDefault = 0
        )
        seedPaymentMethod(
            db = db,
            methodId = cashMethodId,
            businessId = bizId,
            methodCode = "CASH",
            methodName = "Tunai",
            methodType = "CASH",
            requiresManualConfirmation = 0,
            defaultAccountId = cashAccId
        )
        seedPaymentMethod(
            db = db,
            methodId = transferMethodId,
            businessId = bizId,
            methodCode = "TRANSFER",
            methodName = "Transfer Bank",
            methodType = "TRANSFER",
            requiresManualConfirmation = 1,
            defaultAccountId = bankAccId
        )
        seedPaymentMethod(
            db = db,
            methodId = qrisMethodId,
            businessId = bizId,
            methodCode = "QRIS",
            methodName = "QRIS",
            methodType = "QRIS",
            requiresManualConfirmation = 1,
            defaultAccountId = bankAccId
        )

        return PaymentTenantSeed(
            businessId = bizId,
            ownerId = ownerId,
            ownerSessionId = ownerSessionId,
            cashierUserId = cashierId,
            cashierSessionId = cashierSessionId,
            cashierNoPermUserId = cashierNoPermId,
            cashierNoPermSessionId = cashierNoPermSessionId,
            customerId = custId,
            otherCustomerId = otherCustId,
            cashAccountId = cashAccId,
            bankAccountId = bankAccId,
            cashMethodId = cashMethodId,
            transferMethodId = transferMethodId,
            qrisMethodId = qrisMethodId,
            orderId = orderId,
            secondOrderId = secondOrderId,
            depositId = depositId,
            creditId = creditId
        )
    }
}

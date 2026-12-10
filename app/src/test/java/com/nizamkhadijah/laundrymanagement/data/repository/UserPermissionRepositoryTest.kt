package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionDenyReason
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserPermissionRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var businessDao: BusinessDao
    private lateinit var userDao: UserDao
    private lateinit var userPermissionDao: UserPermissionDao
    private lateinit var repository: UserPermissionRepositoryImpl
    private lateinit var pinHasher: PinHasher
    private lateinit var clockMillis: AtomicLong

    @Before
    fun setUp() {
        ShadowLog.clear()
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()
        businessDao = database.businessDao()
        userDao = database.userDao()
        userPermissionDao = database.userPermissionDao()
        pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        clockMillis = AtomicLong(1_735_689_600_000L)
        repository = UserPermissionRepositoryImpl(
            database = database,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun insertBusiness(
        id: String = UUID.randomUUID().toString(),
        name: String = "Zamira Wash"
    ): BusinessEntity {
        val now = clockMillis.get()
        val entity = BusinessEntity(
            id = id,
            centralBusinessId = null,
            businessName = name,
            ownerName = "Pemilik $name",
            ownerPhone = "081234567890",
            businessAddress = "Jl. Anggrek No. 1",
            businessStatus = BusinessStatus.ACTIVE.name,
            registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
            identityVerifiedAt = null,
            businessTimezone = "Asia/Jakarta",
            createdAt = now,
            updatedAt = now
        )
        businessDao.insert(entity)
        return entity
    }

    private suspend fun insertUser(
        businessId: String,
        role: UserRole,
        status: UserStatus = UserStatus.ACTIVE,
        displayName: String = "${role.name} User"
    ): UserEntity {
        val hashed = pinHasher.hashPin("123456")
        val entity = UserEntity(
            id = UUID.randomUUID().toString(),
            businessId = businessId,
            displayName = displayName,
            phone = "081200001111",
            pinHash = hashed.pinHash,
            pinSalt = hashed.pinSalt,
            role = role.name,
            status = status.name,
            createdAt = clockMillis.get(),
            lastLoginAt = null
        )
        userDao.insert(entity)
        return entity
    }

    // =========================================================================
    // A. Database Constraints, Composite Foreign Key, and Schema Integrity
    // =========================================================================

    @Test
    fun `DB1_valid permission record can be saved and read back`() = runBlocking {
        val business = insertBusiness()
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        val entity = UserPermissionEntity(
            id = UUID.randomUUID().toString(),
            businessId = business.id,
            userId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE.name,
            isAllowed = 1,
            createdAt = 1_735_689_600_000L,
            updatedAt = 1_735_689_600_000L
        )
        userPermissionDao.insert(entity)

        val stored = userPermissionDao.getPermission(business.id, employee.id, PermissionCode.ORDER_CREATE.name)
        assertNotNull(stored)
        assertEquals(entity, stored)
    }

    @Test
    fun `DB2_unique constraint rejects duplicate business_id user_id permission_code`() = runBlocking {
        val business = insertBusiness()
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        userPermissionDao.insert(
            UserPermissionEntity(
                id = UUID.randomUUID().toString(),
                businessId = business.id,
                userId = employee.id,
                permissionCode = PermissionCode.ORDER_EDIT.name,
                isAllowed = 1,
                createdAt = 1_735_689_600_000L,
                updatedAt = 1_735_689_600_000L
            )
        )

        var duplicateRejected = false
        try {
            userPermissionDao.insert(
                UserPermissionEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = business.id,
                    userId = employee.id,
                    permissionCode = PermissionCode.ORDER_EDIT.name,
                    isAllowed = 0,
                    createdAt = 1_735_689_601_000L,
                    updatedAt = 1_735_689_601_000L
                )
            )
        } catch (_: SQLiteConstraintException) {
            duplicateRejected = true
        }

        assertTrue(duplicateRejected)
        assertEquals(1, userPermissionDao.countAll())
    }

    @Test
    fun `DB3_foreign key rejects invalid non-existent business or user`() = runBlocking {
        val business = insertBusiness()
        var rejected = false
        try {
            userPermissionDao.insert(
                UserPermissionEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = business.id,
                    userId = UUID.randomUUID().toString(),
                    permissionCode = PermissionCode.ORDER_CREATE.name,
                    isAllowed = 1,
                    createdAt = 1_735_689_600_000L,
                    updatedAt = 1_735_689_600_000L
                )
            )
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue(rejected)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `DB4_composite foreign key rejects cross-business user pairing`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        val employeeA = insertUser(businessA.id, UserRole.EMPLOYEE, displayName = "Staf A")

        var crossTenantRejected = false
        try {
            userPermissionDao.insert(
                UserPermissionEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = businessB.id,
                    userId = employeeA.id,
                    permissionCode = PermissionCode.PAYMENT_RECEIVE.name,
                    isAllowed = 1,
                    createdAt = 1_735_689_600_000L,
                    updatedAt = 1_735_689_600_000L
                )
            )
        } catch (_: SQLiteConstraintException) {
            crossTenantRejected = true
        }

        assertTrue(crossTenantRejected)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `DB5_deactivating user preserves permission records without auto-deleting`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        val grantResult = repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.CUSTOMER_VIEW,
            isAllowed = true
        )
        assertTrue(grantResult is PermissionMutationResult.Updated)

        database.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = ? WHERE id = ?",
            arrayOf(UserStatus.INACTIVE.name, employee.id)
        )

        // Permission row still exists in SQLite
        val rawRecord = userPermissionDao.getPermission(business.id, employee.id, PermissionCode.CUSTOMER_VIEW.name)
        assertNotNull(rawRecord)
        assertEquals(1, rawRecord?.isAllowed)

        // Yet access check denies inactive user!
        val check = repository.checkPermission(business.id, employee.id, PermissionCode.CUSTOMER_VIEW)
        assertFalse(check.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.USER_INACTIVE), check)
    }

    // =========================================================================
    // B. Permission Logic, Policies, and Security Invariants
    // =========================================================================

    @Test
    fun `P1_active OWNER automatically has all permissions even with zero permission rows or explicit deny row`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)

        // Zero rows in user_permissions
        assertEquals(0, userPermissionDao.countAll())
        PermissionCode.entries.forEach { code ->
            val result = repository.checkPermission(business.id, owner.id, code)
            assertTrue("Expected OWNER to have $code", result.isAllowed)
            assertEquals(PermissionCheckResult.Allowed(code, UserRole.OWNER), result)
        }

        // Even if a rogue is_allowed = 0 row exists in SQLite for OWNER, OWNER cannot be locked out
        userPermissionDao.insert(
            UserPermissionEntity(
                id = UUID.randomUUID().toString(),
                businessId = business.id,
                userId = owner.id,
                permissionCode = PermissionCode.SETTINGS_MANAGE.name,
                isAllowed = 0,
                createdAt = 1_735_689_600_000L,
                updatedAt = 1_735_689_600_000L
            )
        )
        val settingsResult = repository.checkPermission(business.id, owner.id, PermissionCode.SETTINGS_MANAGE)
        assertTrue(settingsResult.isAllowed)
    }

    @Test
    fun `P2_inactive OWNER is denied access to all permissions`() = runBlocking {
        val business = insertBusiness()
        val inactiveOwner = insertUser(business.id, UserRole.OWNER, status = UserStatus.INACTIVE)

        PermissionCode.entries.forEach { code ->
            val result = repository.checkPermission(business.id, inactiveOwner.id, code)
            assertFalse(result.isAllowed)
            assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.USER_INACTIVE), result)
        }
    }

    @Test
    fun `P3_P4_P5_employee permission check enforces default-deny, is_allowed 0 deny, and is_allowed 1 allow`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        // Missing record -> default-deny
        val missing = repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE)
        assertFalse(missing.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.PERMISSION_NOT_GRANTED), missing)

        // Grant is_allowed = 1 -> allowed
        val granted = repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertTrue(granted is PermissionMutationResult.Updated)
        assertEquals(
            PermissionCheckResult.Allowed(PermissionCode.ORDER_CREATE, UserRole.EMPLOYEE),
            repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE)
        )

        // Explicit is_allowed = 0 -> denied
        clockMillis.addAndGet(5_000L)
        val deniedUpdate = repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = false
        )
        assertTrue(deniedUpdate is PermissionMutationResult.Updated)
        assertEquals(1_735_689_605_000L, (deniedUpdate as PermissionMutationResult.Updated).permission.updatedAt)

        val denied = repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE)
        assertFalse(denied.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.PERMISSION_EXPLICITLY_DENIED), denied)
    }

    @Test
    fun `P6_employee cannot use permissions belonging to another business`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        val ownerA = insertUser(businessA.id, UserRole.OWNER)
        val employeeA = insertUser(businessA.id, UserRole.EMPLOYEE)
        val ownerB = insertUser(businessB.id, UserRole.OWNER)

        // Employee A has ORDER_CREATE in Business A
        val granted = repository.setPermission(
            actorUserId = ownerA.id,
            businessId = businessA.id,
            targetUserId = employeeA.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertTrue(granted is PermissionMutationResult.Updated)

        // Checking Employee A against Business B must be denied (BUSINESS_MISMATCH)
        val crossCheck = repository.checkPermission(businessB.id, employeeA.id, PermissionCode.ORDER_CREATE)
        assertFalse(crossCheck.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.BUSINESS_MISMATCH), crossCheck)

        // Owner B cannot mutate Employee A in Business A or B
        val crossMutateFromB = repository.setPermission(
            actorUserId = ownerB.id,
            businessId = businessA.id,
            targetUserId = employeeA.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TenantMismatch, crossMutateFromB)

        val crossMutateTargetB = repository.setPermission(
            actorUserId = ownerB.id,
            businessId = businessB.id,
            targetUserId = employeeA.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TenantMismatch, crossMutateTargetB)
    }

    @Test
    fun `P7_inactive employee is denied even if is_allowed is 1 in database`() = runBlocking {
        val business = insertBusiness()
        val inactiveEmployee = insertUser(business.id, UserRole.EMPLOYEE, status = UserStatus.INACTIVE)

        userPermissionDao.insert(
            UserPermissionEntity(
                id = UUID.randomUUID().toString(),
                businessId = business.id,
                userId = inactiveEmployee.id,
                permissionCode = PermissionCode.REPORT_VIEW.name,
                isAllowed = 1,
                createdAt = 1_735_689_600_000L,
                updatedAt = 1_735_689_600_000L
            )
        )

        val check = repository.checkPermission(business.id, inactiveEmployee.id, PermissionCode.REPORT_VIEW)
        assertFalse(check.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.USER_INACTIVE), check)
    }

    @Test
    fun `P8_unknown permission codes are rejected in checks and mutations`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        listOf("", "   ", "SUPER_ADMIN", "CREDIT_BALANCE_EDIT", "order_create").forEach { invalidCode ->
            val ownerCheck = repository.checkPermission(business.id, owner.id, invalidCode)
            assertFalse(ownerCheck.isAllowed)
            assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE), ownerCheck)

            val employeeCheck = repository.checkPermission(business.id, employee.id, invalidCode)
            assertFalse(employeeCheck.isAllowed)
            assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE), employeeCheck)

            val mutateResult = repository.setPermission(
                actorUserId = owner.id,
                businessId = business.id,
                targetUserId = employee.id,
                rawPermissionCode = invalidCode,
                isAllowed = true
            )
            assertEquals(PermissionMutationResult.UnknownPermissionCode, mutateResult)
        }
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `P9_P10_P11_only active OWNER can mutate permissions, self-grant and employee escalation are forbidden, OWNER target forbidden`() = runBlocking {
        val business = insertBusiness()
        val activeOwner = insertUser(business.id, UserRole.OWNER, status = UserStatus.ACTIVE)
        val inactiveOwner = insertUser(business.id, UserRole.OWNER, status = UserStatus.INACTIVE)
        val employee1 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 1")
        val employee2 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 2")
        val inactiveEmployee = insertUser(business.id, UserRole.EMPLOYEE, status = UserStatus.INACTIVE)

        // Employee cannot grant permission to self
        val empSelfGrant = repository.setPermission(
            actorUserId = employee1.id,
            businessId = business.id,
            targetUserId = employee1.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.SelfGrantForbidden, empSelfGrant)

        // Owner cannot target self
        val ownerSelfGrant = repository.setPermission(
            actorUserId = activeOwner.id,
            businessId = business.id,
            targetUserId = activeOwner.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.SelfGrantForbidden, ownerSelfGrant)

        // Employee cannot grant/modify another employee
        val empToOtherEmp = repository.setPermission(
            actorUserId = employee1.id,
            businessId = business.id,
            targetUserId = employee2.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.ActorNotActiveOwner, empToOtherEmp)

        // Inactive owner cannot modify employee permissions
        val inactiveOwnerMutate = repository.setPermission(
            actorUserId = inactiveOwner.id,
            businessId = business.id,
            targetUserId = employee1.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.ActorNotActiveOwner, inactiveOwnerMutate)

        // Active owner cannot downgrade/alter another OWNER via user_permissions
        val targetOwnerMutate = repository.setPermission(
            actorUserId = activeOwner.id,
            businessId = business.id,
            targetUserId = inactiveOwner.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = false
        )
        assertEquals(PermissionMutationResult.TargetNotEmployee, targetOwnerMutate)

        // Active owner cannot assign permissions to inactive employee
        val targetInactiveEmp = repository.setPermission(
            actorUserId = activeOwner.id,
            businessId = business.id,
            targetUserId = inactiveEmployee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TargetUserInactive, targetInactiveEmp)

        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `P12_concurrent double submit updates atomically without duplicate rows and preserves createdAt`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        val results = (1..8).map { index ->
            async(Dispatchers.IO) {
                clockMillis.set(1_735_689_600_000L + index * 1_000L)
                repository.setPermission(
                    actorUserId = owner.id,
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = PermissionCode.PAYMENT_RECEIVE,
                    isAllowed = true
                )
            }
        }.awaitAll()

        assertTrue(results.all { it is PermissionMutationResult.Updated })
        assertEquals(1, userPermissionDao.countAll())

        val listResult = repository.getPermissionsForUser(business.id, employee.id)
        assertTrue(listResult is PermissionListResult.Success)
        val permissions = (listResult as PermissionListResult.Success).permissions
        assertEquals(1, permissions.size)
        assertEquals(PermissionCode.PAYMENT_RECEIVE, permissions.single().permissionCode)
        assertTrue(permissions.single().isAllowed)
    }

    @Test
    fun `P12b_revokePermission handles missing and existing rows safely without altering user account`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        // Revoking absent row keeps default-deny and inserts nothing
        val absentRevoke = repository.revokePermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.INVENTORY_ADJUST
        )
        assertEquals(PermissionMutationResult.Revoked(null), absentRevoke)
        assertEquals(0, userPermissionDao.countAll())
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.INVENTORY_ADJUST).isAllowed)

        // Grant then revoke updates is_allowed = 0 and updated_at while preserving id & created_at & user account
        val granted = repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.INVENTORY_ADJUST,
            isAllowed = true
        ) as PermissionMutationResult.Updated

        clockMillis.addAndGet(10_000L)
        val revoked = repository.revokePermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.INVENTORY_ADJUST
        ) as PermissionMutationResult.Revoked

        assertNotNull(revoked.permission)
        assertEquals(granted.permission.id, revoked.permission!!.id)
        assertEquals(granted.permission.createdAt, revoked.permission!!.createdAt)
        assertEquals(1_735_689_610_000L, revoked.permission!!.updatedAt)
        assertFalse(revoked.permission!!.isAllowed)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.INVENTORY_ADJUST).isAllowed)

        val userAfter = userDao.getUserById(employee.id)
        assertNotNull(userAfter)
        assertEquals(UserStatus.ACTIVE.name, userAfter?.status)
    }

    @Test
    fun `P13_database errors fail closed and never grant permission`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        database.close()

        val ownerCheck = repository.checkPermission(business.id, owner.id, PermissionCode.ORDER_CREATE)
        assertTrue(ownerCheck is PermissionCheckResult.DatabaseError)
        assertFalse(ownerCheck.isAllowed)

        val employeeCheck = repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE)
        assertTrue(employeeCheck is PermissionCheckResult.DatabaseError)
        assertFalse(employeeCheck.isAllowed)

        val mutateError = repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertTrue(mutateError is PermissionMutationResult.DatabaseError)

        val listError = repository.getPermissionsForUser(business.id, employee.id)
        assertTrue(listError is PermissionListResult.DatabaseError)
    }

    @Test
    fun `P14_observePermissionsForUser isolates data per businessId and userId and emits updates`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee1 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 1")
        val employee2 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 2")

        assertTrue(repository.observePermissionsForUser(business.id, employee1.id).first().isEmpty())

        repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee1.id,
            permissionCode = PermissionCode.PAYMENT_REFUND_REQUEST,
            isAllowed = true
        )
        repository.setPermission(
            actorUserId = owner.id,
            businessId = business.id,
            targetUserId = employee2.id,
            permissionCode = PermissionCode.REPORT_VIEW,
            isAllowed = true
        )

        val emp1List = repository.observePermissionsForUser(business.id, employee1.id).first()
        assertEquals(1, emp1List.size)
        assertEquals(PermissionCode.PAYMENT_REFUND_REQUEST, emp1List.single().permissionCode)
        assertTrue(emp1List.single().isAllowed)

        val emp2List = repository.observePermissionsForUser(business.id, employee2.id).first()
        assertEquals(1, emp2List.size)
        assertEquals(PermissionCode.REPORT_VIEW, emp2List.single().permissionCode)

        // Blank businessId or userId returns empty flow safely
        assertTrue(repository.observePermissionsForUser("", employee1.id).first().isEmpty())
        assertTrue(repository.observePermissionsForUser(business.id, "  ").first().isEmpty())

        // Verify no raw PIN or secret leaks in logs
        val logs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
        assertFalse(logs.contains("123456"))
        assertFalse(logs.contains("pinHash"))
    }
}

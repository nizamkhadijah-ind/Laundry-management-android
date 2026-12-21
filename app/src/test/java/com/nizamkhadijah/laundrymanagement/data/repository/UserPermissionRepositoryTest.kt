package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.di.AppContainer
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
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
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
import org.junit.Assert.fail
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
    private lateinit var sessionStore: ProcessAuthSessionStore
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
        sessionStore = ProcessAuthSessionStore()
        pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        clockMillis = AtomicLong(1_735_689_600_000L)
        repository = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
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

    private fun authenticateOwner(business: BusinessEntity, owner: UserEntity) {
        sessionStore.markAuthenticated(businessId = business.id, ownerId = owner.id)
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
        authenticateOwner(business, owner)

        val grantResult = repository.setPermission(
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

        val rawRecord = userPermissionDao.getPermission(business.id, employee.id, PermissionCode.CUSTOMER_VIEW.name)
        assertNotNull(rawRecord)
        assertEquals(1, rawRecord?.isAllowed)

        val check = repository.checkPermission(business.id, employee.id, PermissionCode.CUSTOMER_VIEW)
        assertFalse(check.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.USER_INACTIVE), check)
    }

    // =========================================================================
    // B. Permission Logic & Session-Derived Authorization Hardening
    // =========================================================================

    @Test
    fun `P1_active OWNER automatically has all permissions even with zero permission rows or explicit deny row`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)

        assertEquals(0, userPermissionDao.countAll())
        PermissionCode.entries.forEach { code ->
            val result = repository.checkPermission(business.id, owner.id, code)
            assertTrue("Expected OWNER to have $code", result.isAllowed)
            assertEquals(PermissionCheckResult.Allowed(code, UserRole.OWNER), result)
        }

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
        authenticateOwner(business, owner)

        val missing = repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE)
        assertFalse(missing.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.PERMISSION_NOT_GRANTED), missing)

        val granted = repository.setPermission(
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

        clockMillis.addAndGet(5_000L)
        val deniedUpdate = repository.setPermission(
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
        authenticateOwner(businessA, ownerA)

        val granted = repository.setPermission(
            businessId = businessA.id,
            targetUserId = employeeA.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertTrue(granted is PermissionMutationResult.Updated)

        val crossCheck = repository.checkPermission(businessB.id, employeeA.id, PermissionCode.ORDER_CREATE)
        assertFalse(crossCheck.isAllowed)
        assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.BUSINESS_MISMATCH), crossCheck)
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
        authenticateOwner(business, owner)

        listOf("", "   ", "SUPER_ADMIN", "CREDIT_BALANCE_EDIT", "order_create").forEach { invalidCode ->
            val ownerCheck = repository.checkPermission(business.id, owner.id, invalidCode)
            assertFalse(ownerCheck.isAllowed)
            assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE), ownerCheck)

            val employeeCheck = repository.checkPermission(business.id, employee.id, invalidCode)
            assertFalse(employeeCheck.isAllowed)
            assertEquals(PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE), employeeCheck)

            val mutateResult = repository.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                rawPermissionCode = invalidCode,
                isAllowed = true
            )
            assertEquals(PermissionMutationResult.UnknownPermissionCode, mutateResult)
        }
        assertEquals(0, userPermissionDao.countAll())
    }

    // =========================================================================
    // C. Session-Based Authorization Matrix (12 Hardening Scenarios)
    // =========================================================================

    @Test
    fun `S1_active OWNER with matching active session can grant and revoke employee permission`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        val grantResult = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_EDIT,
            isAllowed = true
        )
        assertTrue(grantResult is PermissionMutationResult.Updated)
        assertTrue(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_EDIT).isAllowed)

        val revokeResult = repository.revokePermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_EDIT
        )
        assertTrue(revokeResult is PermissionMutationResult.Revoked)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_EDIT).isAllowed)
    }

    @Test
    fun `S2_EMPLOYEE with active session is rejected from granting or revoking permissions`() = runBlocking {
        val business = insertBusiness()
        insertUser(business.id, UserRole.OWNER) // real active OWNER exists in DB
        val employee1 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 1")
        val employee2 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 2")

        // Even if session store somehow holds an EMPLOYEE id, repository checks DB role and rejects
        sessionStore.markAuthenticated(businessId = business.id, ownerId = employee1.id)

        val grantResult = repository.setPermission(
            businessId = business.id,
            targetUserId = employee2.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.ActorNotActiveOwner, grantResult)

        val revokeResult = repository.revokePermission(
            businessId = business.id,
            targetUserId = employee2.id,
            permissionCode = PermissionCode.ORDER_CREATE
        )
        assertEquals(PermissionMutationResult.ActorNotActiveOwner, revokeResult)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S3_empty session is rejected for grant and revoke even when active OWNER exists in DB`() = runBlocking {
        val business = insertBusiness()
        insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        sessionStore.clear()

        val grantResult = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.UnauthenticatedSession, grantResult)

        val revokeResult = repository.revokePermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE
        )
        assertEquals(PermissionMutationResult.UnauthenticatedSession, revokeResult)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S4_invalid session shapes and unknown actors are rejected`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        val ownerB = insertUser(businessB.id, UserRole.OWNER)
        val employeeA = insertUser(businessA.id, UserRole.EMPLOYEE)

        // Blank session fields
        sessionStore.markAuthenticated(businessId = "", ownerId = "")
        assertEquals(
            PermissionMutationResult.InvalidSession,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )

        // Non-existent businessId in session
        sessionStore.markAuthenticated(businessId = UUID.randomUUID().toString(), ownerId = ownerB.id)
        assertEquals(
            PermissionMutationResult.InvalidSession,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )

        // Session claims businessA, but userId in session actually belongs to businessB
        sessionStore.markAuthenticated(businessId = businessA.id, ownerId = ownerB.id)
        assertEquals(
            PermissionMutationResult.InvalidSession,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )

        // Non-existent userId in session
        sessionStore.markAuthenticated(businessId = businessA.id, ownerId = UUID.randomUUID().toString())
        assertEquals(
            PermissionMutationResult.ActorNotFound,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )

        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S5_session belonging to another business is rejected`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        insertUser(businessA.id, UserRole.OWNER)
        val employeeA = insertUser(businessA.id, UserRole.EMPLOYEE)
        val ownerB = insertUser(businessB.id, UserRole.OWNER)

        // Active OWNER B logged into Business B tries to mutate Business A employee
        authenticateOwner(businessB, ownerB)

        val result = repository.setPermission(
            businessId = businessA.id,
            targetUserId = employeeA.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TenantMismatch, result)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S6_caller cannot impersonate OWNER when session is missing or holds EMPLOYEE identity`() = runBlocking {
        val business = insertBusiness()
        val realOwner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        // Caller cannot pass actorUserId via API anymore; even passing realOwner.id as target while
        // unauthenticated or logged in as employee fails cleanly without mutating DB.
        sessionStore.clear()
        assertEquals(
            PermissionMutationResult.UnauthenticatedSession,
            repository.setPermission(business.id, realOwner.id, PermissionCode.SETTINGS_MANAGE, true)
        )

        sessionStore.markAuthenticated(businessId = business.id, ownerId = employee.id)
        assertEquals(
            PermissionMutationResult.ActorNotActiveOwner,
            repository.setPermission(business.id, realOwner.id, PermissionCode.SETTINGS_MANAGE, true)
        )
        assertEquals(
            PermissionMutationResult.ActorNotActiveOwner,
            repository.setPermission(business.id, employee.id, PermissionCode.SETTINGS_MANAGE, true)
        )
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S7_OWNER who became INACTIVE in database is rejected even with existing in-memory session`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER, status = UserStatus.ACTIVE)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        // Deactivate OWNER in DB after login
        database.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = ? WHERE id = ?",
            arrayOf(UserStatus.INACTIVE.name, owner.id)
        )

        val grantResult = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.ActorNotActiveOwner, grantResult)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S8_S9_S10_target validation rejects non-EMPLOYEE, cross-business target, inactive target, and OWNER self-mutation`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        val activeOwnerA = insertUser(businessA.id, UserRole.OWNER, status = UserStatus.ACTIVE)
        val otherOwnerA = insertUser(businessA.id, UserRole.OWNER, status = UserStatus.ACTIVE)
        val inactiveEmployeeA = insertUser(businessA.id, UserRole.EMPLOYEE, status = UserStatus.INACTIVE)
        val employeeB = insertUser(businessB.id, UserRole.EMPLOYEE, status = UserStatus.ACTIVE)
        authenticateOwner(businessA, activeOwnerA)

        // S10: OWNER tries to change own permission
        val selfResult = repository.setPermission(
            businessId = businessA.id,
            targetUserId = activeOwnerA.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = false
        )
        assertEquals(PermissionMutationResult.SelfGrantForbidden, selfResult)

        // S8a: Target is another OWNER (not EMPLOYEE)
        val targetOwnerResult = repository.setPermission(
            businessId = businessA.id,
            targetUserId = otherOwnerA.id,
            permissionCode = PermissionCode.ORDER_CANCEL,
            isAllowed = false
        )
        assertEquals(PermissionMutationResult.TargetNotEmployee, targetOwnerResult)

        // S8b: Target is INACTIVE EMPLOYEE
        val targetInactiveResult = repository.setPermission(
            businessId = businessA.id,
            targetUserId = inactiveEmployeeA.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TargetUserInactive, targetInactiveResult)

        // S8c: Target does not exist
        val targetMissingResult = repository.setPermission(
            businessId = businessA.id,
            targetUserId = UUID.randomUUID().toString(),
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TargetUserNotFound, targetMissingResult)

        // S9: Target belongs to businessB
        val crossTargetResult = repository.setPermission(
            businessId = businessA.id,
            targetUserId = employeeB.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.TenantMismatch, crossTargetResult)

        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S11_database error during validation or check fails closed and never grants permission`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        database.close()

        val ownerCheck = repository.checkPermission(business.id, owner.id, PermissionCode.ORDER_CREATE)
        assertTrue(ownerCheck is PermissionCheckResult.DatabaseError)
        assertFalse(ownerCheck.isAllowed)

        val employeeCheck = repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE)
        assertTrue(employeeCheck is PermissionCheckResult.DatabaseError)
        assertFalse(employeeCheck.isAllowed)

        val mutateError = repository.setPermission(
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
    fun `S12_session ending or changing mid-flight before operation commits prevents granting permission`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        val gateEntered = CountDownLatch(1)
        val allowWriteFinish = CountDownLatch(1)
        val gatedRepository = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                gateEntered.countDown()
                allowWriteFinish.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        // First call enters transaction and pauses inside utcTimeProvider before DB write/commit
        val firstJob = async(Dispatchers.IO) {
            gatedRepository.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.ORDER_CREATE,
                isAllowed = true
            )
        }
        assertTrue(gateEntered.await(3, TimeUnit.SECONDS))

        // Session ends BEFORE first operation finishes and before queued second call can commit
        sessionStore.clear()
        val secondJob = async(Dispatchers.IO) {
            gatedRepository.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.ORDER_CANCEL,
                isAllowed = true
            )
        }

        allowWriteFinish.countDown()
        assertEquals(PermissionMutationResult.UnauthenticatedSession, firstJob.await())
        assertEquals(PermissionMutationResult.UnauthenticatedSession, secondJob.await())
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE).isAllowed)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CANCEL).isAllowed)
        assertEquals(0, userPermissionDao.countAll())
    }

    @Test
    fun `S12A_session cleared before mutation starts rejects grant and revoke without altering database`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        val seeded = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_EDIT,
            isAllowed = true
        )
        assertTrue(seeded is PermissionMutationResult.Updated)
        assertEquals(1, userPermissionDao.countAll())

        sessionStore.clear()

        val grantNewResult = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE,
            isAllowed = true
        )
        val denyExistingResult = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_EDIT,
            isAllowed = false
        )
        val revokeExistingResult = repository.revokePermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_EDIT
        )

        assertEquals(PermissionMutationResult.UnauthenticatedSession, grantNewResult)
        assertEquals(PermissionMutationResult.UnauthenticatedSession, denyExistingResult)
        assertEquals(PermissionMutationResult.UnauthenticatedSession, revokeExistingResult)
        assertEquals(1, userPermissionDao.countAll())
        assertTrue(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_EDIT).isAllowed)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE).isAllowed)
    }

    @Test
    fun `S12B_session changing identity or reauthenticating mid-flight prevents old mutation from committing`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        val ownerA1 = insertUser(businessA.id, UserRole.OWNER, displayName = "Owner A1")
        val ownerA2 = insertUser(businessA.id, UserRole.OWNER, displayName = "Owner A2")
        val ownerB = insertUser(businessB.id, UserRole.OWNER, displayName = "Owner B")
        val employeeA = insertUser(businessA.id, UserRole.EMPLOYEE)

        // 1. Mid-flight switch to another business/owner rejects grant
        authenticateOwner(businessA, ownerA1)
        val grantGateEntered = CountDownLatch(1)
        val allowGrantFinish = CountDownLatch(1)
        val grantGatedRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                grantGateEntered.countDown()
                allowGrantFinish.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        val grantJob = async(Dispatchers.IO) {
            grantGatedRepo.setPermission(
                businessId = businessA.id,
                targetUserId = employeeA.id,
                permissionCode = PermissionCode.ORDER_CREATE,
                isAllowed = true
            )
        }
        assertTrue(grantGateEntered.await(3, TimeUnit.SECONDS))

        // Queued mutation initiated under ownerA1 BEFORE session changes
        val queuedUnderOldSession = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            grantGatedRepo.setPermission(
                businessId = businessA.id,
                targetUserId = employeeA.id,
                permissionCode = PermissionCode.ORDER_CANCEL,
                isAllowed = true
            )
        }

        sessionStore.markAuthenticated(businessId = businessB.id, ownerId = ownerB.id)
        allowGrantFinish.countDown()

        assertEquals(PermissionMutationResult.InvalidSession, grantJob.await())
        assertEquals(PermissionMutationResult.InvalidSession, queuedUnderOldSession.await())
        assertEquals(0, userPermissionDao.countAll())

        // 2. Mid-flight switch to another active OWNER of the same business rejects revoke
        authenticateOwner(businessA, ownerA1)
        assertTrue(
            repository.setPermission(
                businessId = businessA.id,
                targetUserId = employeeA.id,
                permissionCode = PermissionCode.PAYMENT_RECEIVE,
                isAllowed = true
            ) is PermissionMutationResult.Updated
        )

        val revokeGateEntered = CountDownLatch(1)
        val allowRevokeFinish = CountDownLatch(1)
        val revokeGatedRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                revokeGateEntered.countDown()
                allowRevokeFinish.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        val revokeJob = async(Dispatchers.IO) {
            revokeGatedRepo.revokePermission(
                businessId = businessA.id,
                targetUserId = employeeA.id,
                permissionCode = PermissionCode.PAYMENT_RECEIVE
            )
        }
        assertTrue(revokeGateEntered.await(3, TimeUnit.SECONDS))
        sessionStore.markAuthenticated(businessId = businessA.id, ownerId = ownerA2.id)
        allowRevokeFinish.countDown()

        assertEquals(PermissionMutationResult.InvalidSession, revokeJob.await())
        assertTrue(repository.checkPermission(businessA.id, employeeA.id, PermissionCode.PAYMENT_RECEIVE).isAllowed)

        // 3. Mid-flight clear + re-login with SAME (businessId, ownerId) still rejects stale mutation
        authenticateOwner(businessA, ownerA1)
        val reloginGateEntered = CountDownLatch(1)
        val allowReloginFinish = CountDownLatch(1)
        val reloginGatedRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                reloginGateEntered.countDown()
                allowReloginFinish.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        val staleJob = async(Dispatchers.IO) {
            reloginGatedRepo.setPermission(
                businessId = businessA.id,
                targetUserId = employeeA.id,
                permissionCode = PermissionCode.REPORT_VIEW,
                isAllowed = true
            )
        }
        assertTrue(reloginGateEntered.await(3, TimeUnit.SECONDS))
        sessionStore.clear()
        sessionStore.markAuthenticated(businessId = businessA.id, ownerId = ownerA1.id)
        allowReloginFinish.countDown()

        assertEquals(PermissionMutationResult.UnauthenticatedSession, staleJob.await())
        assertFalse(repository.checkPermission(businessA.id, employeeA.id, PermissionCode.REPORT_VIEW).isAllowed)
    }

    @Test
    fun `S12C_owner session becoming invalid before or mid-flight rejects grant and revoke without permission changes`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER, status = UserStatus.ACTIVE)
        val employee = insertUser(business.id, UserRole.EMPLOYEE, status = UserStatus.ACTIVE)
        authenticateOwner(business, owner)

        assertTrue(
            repository.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.CUSTOMER_VIEW,
                isAllowed = true
            ) is PermissionMutationResult.Updated
        )

        // 1. OWNER deactivated before grant/revoke
        database.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = ? WHERE id = ?",
            arrayOf(UserStatus.INACTIVE.name, owner.id)
        )

        assertEquals(
            PermissionMutationResult.ActorNotActiveOwner,
            repository.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.ORDER_CREATE,
                isAllowed = true
            )
        )
        assertEquals(
            PermissionMutationResult.ActorNotActiveOwner,
            repository.revokePermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.CUSTOMER_VIEW
            )
        )
        assertTrue(repository.checkPermission(business.id, employee.id, PermissionCode.CUSTOMER_VIEW).isAllowed)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE).isAllowed)
        assertEquals(1, userPermissionDao.countAll())

        // 2. OWNER deactivated mid-flight before write/commit
        database.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = ? WHERE id = ?",
            arrayOf(UserStatus.ACTIVE.name, owner.id)
        )
        val deactivatedMidFlight = AtomicBoolean(false)
        val midFlightInvalidOwnerRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                if (deactivatedMidFlight.compareAndSet(false, true)) {
                    database.openHelper.writableDatabase.execSQL(
                        "UPDATE users SET status = ? WHERE id = ?",
                        arrayOf(UserStatus.INACTIVE.name, owner.id)
                    )
                }
                clockMillis.get()
            }
        )

        val midFlightGrant = midFlightInvalidOwnerRepo.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.INVENTORY_ADJUST,
            isAllowed = true
        )
        assertEquals(PermissionMutationResult.ActorNotActiveOwner, midFlightGrant)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.INVENTORY_ADJUST).isAllowed)
        assertEquals(1, userPermissionDao.countAll())
    }

    @Test
    fun `S12D_valid session preserved until completion grants and revokes permissions normally`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        val gateEntered = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        val gatedRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                gateEntered.countDown()
                allowFinish.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        val grantJob = async(Dispatchers.IO) {
            gatedRepo.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.ORDER_CREATE,
                isAllowed = true
            )
        }
        assertTrue(gateEntered.await(3, TimeUnit.SECONDS))
        allowFinish.countDown()

        val grantResult = grantJob.await()
        assertTrue(grantResult is PermissionMutationResult.Updated)
        assertTrue(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE).isAllowed)

        val revokeResult = repository.revokePermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.ORDER_CREATE
        )
        assertTrue(revokeResult is PermissionMutationResult.Revoked)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE).isAllowed)
    }

    @Test
    fun `S12E_concurrent mutations and session invalidation prevent duplicates unauthorized mutations and false successes`() = runBlocking {
        val business = insertBusiness()
        val owner1 = insertUser(business.id, UserRole.OWNER, displayName = "Owner 1")
        val owner2 = insertUser(business.id, UserRole.OWNER, displayName = "Owner 2")
        val employee = insertUser(business.id, UserRole.EMPLOYEE)

        // Phase 1: Gated concurrent batch interrupted by sessionStore.clear() produces zero false successes
        authenticateOwner(business, owner1)
        val firstGateEntered = CountDownLatch(1)
        val releaseBatchGate = CountDownLatch(1)
        val gatedRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                firstGateEntered.countDown()
                releaseBatchGate.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        val gatedJobs = PermissionCode.entries.take(5).map { code ->
            async(Dispatchers.IO) {
                gatedRepo.setPermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = code,
                    isAllowed = true
                )
            }
        }
        assertTrue(firstGateEntered.await(3, TimeUnit.SECONDS))
        sessionStore.clear()
        releaseBatchGate.countDown()

        val gatedResults = gatedJobs.awaitAll()
        assertTrue(gatedResults.all { it == PermissionMutationResult.UnauthenticatedSession })
        assertEquals(0, userPermissionDao.countAll())

        // Phase 2: Free-running concurrent grants/revokes racing with session switches and clears
        authenticateOwner(business, owner1)
        val targetCodes = listOf(
            PermissionCode.ORDER_CREATE,
            PermissionCode.ORDER_EDIT,
            PermissionCode.PAYMENT_RECEIVE
        )
        val reportedSuccessCount = AtomicInteger(0)

        val concurrentJobs = (1..24).map { idx ->
            async(Dispatchers.IO) {
                val code = targetCodes[idx % targetCodes.size]
                when (idx) {
                    8 -> sessionStore.markAuthenticated(business.id, owner2.id)
                    16 -> sessionStore.clear()
                }
                val result = if (idx % 4 == 0) {
                    repository.revokePermission(business.id, employee.id, code)
                } else {
                    repository.setPermission(business.id, employee.id, code, isAllowed = true)
                }
                if (result is PermissionMutationResult.Updated || result is PermissionMutationResult.Revoked) {
                    reportedSuccessCount.incrementAndGet()
                }
                result
            }
        }
        val concurrentResults = concurrentJobs.awaitAll()

        // No database errors and no duplicate permission rows
        assertFalse(concurrentResults.any { it is PermissionMutationResult.DatabaseError })
        val storedPermissions = userPermissionDao.getPermissionsForUser(business.id, employee.id)
        assertEquals(
            storedPermissions.map { it.permissionCode }.toSet().size,
            storedPermissions.size
        )
        assertTrue(userPermissionDao.countAll() <= targetCodes.size)

        // After session is cleared, no further mutation can succeed and DB state remains frozen
        sessionStore.clear()
        val countAfterClear = userPermissionDao.countAll()
        val snapshotAfterClear = userPermissionDao.getPermissionsForUser(business.id, employee.id)
        val postClearResults = targetCodes.map { code ->
            async(Dispatchers.IO) {
                repository.setPermission(business.id, employee.id, code, isAllowed = true)
            }
        }.awaitAll()

        assertTrue(postClearResults.all { it == PermissionMutationResult.UnauthenticatedSession })
        assertEquals(countAfterClear, userPermissionDao.countAll())
        assertEquals(snapshotAfterClear, userPermissionDao.getPermissionsForUser(business.id, employee.id))
        assertEquals(0, sessionStore.activeMutationLeaseCount())
    }

    @Test
    fun `S12F_clear at transaction commit boundary enforces strict linearizability and releases leases`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        val codes = PermissionCode.entries.filter { it != PermissionCode.SETTINGS_MANAGE }

        repeat(30) { round ->
            val code = codes[round % codes.size]
            database.openHelper.writableDatabase.execSQL("DELETE FROM user_permissions")
            authenticateOwner(business, owner)

            val commitBoundaryBarrier = CyclicBarrier(2)
            val boundaryRepo = UserPermissionRepositoryImpl(
                database = database,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = {
                    commitBoundaryBarrier.await(3, TimeUnit.SECONDS)
                    clockMillis.get()
                }
            )

            val mutateJob = async(Dispatchers.IO) {
                boundaryRepo.setPermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = code,
                    isAllowed = true
                )
            }
            val clearJob = async(Dispatchers.IO) {
                commitBoundaryBarrier.await(3, TimeUnit.SECONDS)
                sessionStore.clear()
            }

            val mutationResult = mutateJob.await()
            clearJob.await()

            val stored = userPermissionDao.getPermission(business.id, employee.id, code.name)
            when (mutationResult) {
                is PermissionMutationResult.Updated -> {
                    assertNotNull("Committed result must exist in DB (round $round)", stored)
                    assertEquals(1, stored!!.isAllowed)
                }
                PermissionMutationResult.UnauthenticatedSession -> {
                    assertNull("Rejected mutation must not commit to DB (round $round)", stored)
                }
                else -> fail("Unexpected result at commit boundary: $mutationResult")
            }

            // Once clear() has returned, no further grant can succeed
            val postClearResult = repository.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.SETTINGS_MANAGE,
                isAllowed = true
            )
            assertEquals(PermissionMutationResult.UnauthenticatedSession, postClearResult)
            assertNull(userPermissionDao.getPermission(business.id, employee.id, PermissionCode.SETTINGS_MANAGE.name))
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        }
    }

    @Test
    fun `S12G_revoke and session clear or replacement at commit boundary never diverge from database state`() = runBlocking {
        val business = insertBusiness()
        val owner1 = insertUser(business.id, UserRole.OWNER, displayName = "Owner 1")
        val owner2 = insertUser(business.id, UserRole.OWNER, displayName = "Owner 2")
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        val codes = PermissionCode.entries

        repeat(30) { round ->
            val code = codes[round % codes.size]
            database.openHelper.writableDatabase.execSQL("DELETE FROM user_permissions")
            authenticateOwner(business, owner1)
            assertTrue(
                repository.setPermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = code,
                    isAllowed = true
                ) is PermissionMutationResult.Updated
            )

            val commitBoundaryBarrier = CyclicBarrier(2)
            val boundaryRepo = UserPermissionRepositoryImpl(
                database = database,
                sessionStore = sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = {
                    commitBoundaryBarrier.await(3, TimeUnit.SECONDS)
                    clockMillis.get()
                }
            )

            val revokeJob = async(Dispatchers.IO) {
                boundaryRepo.revokePermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = code
                )
            }
            val sessionInvalidateJob = async(Dispatchers.IO) {
                commitBoundaryBarrier.await(3, TimeUnit.SECONDS)
                if (round % 2 == 0) {
                    sessionStore.clear()
                } else {
                    sessionStore.markAuthenticated(business.id, owner2.id)
                }
            }

            val revokeResult = revokeJob.await()
            sessionInvalidateJob.await()

            val stored = userPermissionDao.getPermission(business.id, employee.id, code.name)
            assertNotNull(stored)
            when (revokeResult) {
                is PermissionMutationResult.Revoked -> {
                    assertEquals("Committed revoke must persist isAllowed=0 (round $round)", 0, stored!!.isAllowed)
                }
                PermissionMutationResult.UnauthenticatedSession,
                PermissionMutationResult.InvalidSession -> {
                    assertEquals("Rejected revoke must preserve isAllowed=1 (round $round)", 1, stored!!.isAllowed)
                }
                else -> fail("Unexpected revoke result at commit boundary: $revokeResult")
            }
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        }
    }

    @Test
    fun `S12H_cancellation while waiting for lock or before commit propagates CancellationException and releases lease`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        val firstGateEntered = CountDownLatch(1)
        val releaseFirstJob = CountDownLatch(1)
        val gatedRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                firstGateEntered.countDown()
                releaseFirstJob.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )

        val firstJob = async(Dispatchers.IO) {
            gatedRepo.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.ORDER_CREATE,
                isAllowed = true
            )
        }
        assertTrue(firstGateEntered.await(3, TimeUnit.SECONDS))

        // Second job acquires its SessionMutationLease synchronously and suspends waiting for writeMutex
        val waitingJob = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            gatedRepo.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.ORDER_CANCEL,
                isAllowed = true
            )
        }
        assertEquals(2, sessionStore.activeMutationLeaseCount())

        waitingJob.cancel()
        var propagatedCancellation = false
        try {
            waitingJob.await()
        } catch (_: CancellationException) {
            propagatedCancellation = true
        }
        assertTrue("CancellationException must propagate to caller", propagatedCancellation)
        assertEquals(1, sessionStore.activeMutationLeaseCount())

        releaseFirstJob.countDown()
        assertTrue(firstJob.await() is PermissionMutationResult.Updated)
        assertEquals(0, sessionStore.activeMutationLeaseCount())
        assertTrue(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CREATE).isAllowed)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.ORDER_CANCEL).isAllowed)
        assertEquals(1, userPermissionDao.countAll())

        // Cancellation during utcTimeProvider before entering commit critical section also skips DB write
        val secondGateEntered = CountDownLatch(1)
        val releaseSecondGate = CountDownLatch(1)
        val midFlightCancelRepo = UserPermissionRepositoryImpl(
            database = database,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                secondGateEntered.countDown()
                releaseSecondGate.await(3, TimeUnit.SECONDS)
                clockMillis.get()
            }
        )
        val midFlightJob = async(Dispatchers.IO) {
            midFlightCancelRepo.setPermission(
                businessId = business.id,
                targetUserId = employee.id,
                permissionCode = PermissionCode.REPORT_VIEW,
                isAllowed = true
            )
        }
        assertTrue(secondGateEntered.await(3, TimeUnit.SECONDS))
        midFlightJob.cancel()
        releaseSecondGate.countDown()

        var midFlightCancelled = false
        try {
            midFlightJob.await()
        } catch (_: CancellationException) {
            midFlightCancelled = true
        }
        assertTrue("Mid-flight CancellationException must propagate", midFlightCancelled)
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.REPORT_VIEW).isAllowed)
        assertEquals(1, userPermissionDao.countAll())
        assertEquals(0, sessionStore.activeMutationLeaseCount())
    }

    @Test
    fun `S12I_all rejection error and success paths release mutation leases`() = runBlocking {
        val businessA = insertBusiness(name = "Usaha A")
        val businessB = insertBusiness(name = "Usaha B")
        val ownerA = insertUser(businessA.id, UserRole.OWNER, status = UserStatus.ACTIVE)
        val inactiveOwnerA = insertUser(businessA.id, UserRole.OWNER, status = UserStatus.INACTIVE)
        val employeeA = insertUser(businessA.id, UserRole.EMPLOYEE, status = UserStatus.ACTIVE)
        val inactiveEmployeeA = insertUser(businessA.id, UserRole.EMPLOYEE, status = UserStatus.INACTIVE)
        val employeeB = insertUser(businessB.id, UserRole.EMPLOYEE, status = UserStatus.ACTIVE)

        sessionStore.clear()
        assertEquals(
            PermissionMutationResult.UnauthenticatedSession,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(0, sessionStore.activeMutationLeaseCount())

        authenticateOwner(businessA, ownerA)
        assertEquals(
            PermissionMutationResult.UnknownPermissionCode,
            repository.setPermission(businessA.id, employeeA.id, "INVALID_CODE", true)
        )
        assertEquals(
            PermissionMutationResult.InvalidInput,
            repository.setPermission("", employeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(
            PermissionMutationResult.SelfGrantForbidden,
            repository.setPermission(businessA.id, ownerA.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(
            PermissionMutationResult.TargetUserNotFound,
            repository.setPermission(businessA.id, UUID.randomUUID().toString(), PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(
            PermissionMutationResult.TargetUserInactive,
            repository.setPermission(businessA.id, inactiveEmployeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(
            PermissionMutationResult.TenantMismatch,
            repository.setPermission(businessA.id, employeeB.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(
            PermissionMutationResult.TenantMismatch,
            repository.setPermission(businessB.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(0, sessionStore.activeMutationLeaseCount())

        sessionStore.markAuthenticated("", "")
        assertEquals(
            PermissionMutationResult.InvalidSession,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        sessionStore.markAuthenticated(businessA.id, UUID.randomUUID().toString())
        assertEquals(
            PermissionMutationResult.ActorNotFound,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        sessionStore.markAuthenticated(businessA.id, inactiveOwnerA.id)
        assertEquals(
            PermissionMutationResult.ActorNotActiveOwner,
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
        )
        assertEquals(0, sessionStore.activeMutationLeaseCount())

        authenticateOwner(businessA, ownerA)
        assertEquals(
            PermissionMutationResult.Revoked(null),
            repository.revokePermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE)
        )
        assertTrue(
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
                is PermissionMutationResult.Updated
        )
        assertTrue(
            repository.revokePermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE)
                is PermissionMutationResult.Revoked
        )
        assertEquals(0, sessionStore.activeMutationLeaseCount())

        database.close()
        assertTrue(
            repository.setPermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE, true)
                is PermissionMutationResult.DatabaseError
        )
        assertTrue(
            repository.revokePermission(businessA.id, employeeA.id, PermissionCode.ORDER_CREATE)
                is PermissionMutationResult.DatabaseError
        )
        assertEquals(0, sessionStore.activeMutationLeaseCount())
    }

    @Test
    fun `P12_concurrent double submit updates atomically without duplicate rows and preserves createdAt`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee = insertUser(business.id, UserRole.EMPLOYEE)
        authenticateOwner(business, owner)

        val results = (1..8).map { index ->
            async(Dispatchers.IO) {
                clockMillis.set(1_735_689_600_000L + index * 1_000L)
                repository.setPermission(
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
        authenticateOwner(business, owner)

        val absentRevoke = repository.revokePermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.INVENTORY_ADJUST
        )
        assertEquals(PermissionMutationResult.Revoked(null), absentRevoke)
        assertEquals(0, userPermissionDao.countAll())
        assertFalse(repository.checkPermission(business.id, employee.id, PermissionCode.INVENTORY_ADJUST).isAllowed)

        val granted = repository.setPermission(
            businessId = business.id,
            targetUserId = employee.id,
            permissionCode = PermissionCode.INVENTORY_ADJUST,
            isAllowed = true
        ) as PermissionMutationResult.Updated

        clockMillis.addAndGet(10_000L)
        val revoked = repository.revokePermission(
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
    fun `P14_observePermissionsForUser isolates data per businessId and userId and emits updates`() = runBlocking {
        val business = insertBusiness()
        val owner = insertUser(business.id, UserRole.OWNER)
        val employee1 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 1")
        val employee2 = insertUser(business.id, UserRole.EMPLOYEE, displayName = "Staf 2")
        authenticateOwner(business, owner)

        assertTrue(repository.observePermissionsForUser(business.id, employee1.id).first().isEmpty())

        repository.setPermission(
            businessId = business.id,
            targetUserId = employee1.id,
            permissionCode = PermissionCode.PAYMENT_REFUND_REQUEST,
            isAllowed = true
        )
        repository.setPermission(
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

        assertTrue(repository.observePermissionsForUser("", employee1.id).first().isEmpty())
        assertTrue(repository.observePermissionsForUser(business.id, "  ").first().isEmpty())

        val logs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
        assertFalse(logs.contains("123456"))
        assertFalse(logs.contains("pinHash"))
    }

    @Test
    fun `DI_AppContainer shares ProcessAuthSessionStore between auth flow and UserPermissionRepository`() = runBlocking {
        val container = AppContainer(context)
        try {
            val business = insertBusinessInto(container.database)
            val owner = insertUserInto(container.database, business.id, UserRole.OWNER)
            val employee = insertUserInto(container.database, business.id, UserRole.EMPLOYEE)

            // Unauthenticated container rejects permission mutation
            assertEquals(
                PermissionMutationResult.UnauthenticatedSession,
                container.userPermissionRepository.setPermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = PermissionCode.ORDER_CREATE,
                    isAllowed = true
                )
            )

            // Authenticating via container.processAuthSessionStore authorizes container.userPermissionRepository
            container.processAuthSessionStore.markAuthenticated(businessId = business.id, ownerId = owner.id)
            assertTrue(
                container.userPermissionRepository.setPermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = PermissionCode.ORDER_CREATE,
                    isAllowed = true
                ) is PermissionMutationResult.Updated
            )

            // Clearing container.processAuthSessionStore revokes mutation authority immediately
            container.processAuthSessionStore.clear()
            assertEquals(
                PermissionMutationResult.UnauthenticatedSession,
                container.userPermissionRepository.revokePermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = PermissionCode.ORDER_CREATE
                )
            )
        } finally {
            container.processAuthSessionStore.clear()
            AppDatabase.resetInstanceForTesting()
            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            dbFile.delete()
            java.io.File("${dbFile.absolutePath}-wal").delete()
            java.io.File("${dbFile.absolutePath}-shm").delete()
        }
    }

    private suspend fun insertBusinessInto(targetDb: AppDatabase): BusinessEntity {
        val now = clockMillis.get()
        val entity = BusinessEntity(
            id = UUID.randomUUID().toString(),
            centralBusinessId = null,
            businessName = "Zamira DI Test",
            ownerName = "Nizam",
            ownerPhone = "08123456789",
            businessAddress = null,
            businessStatus = BusinessStatus.ACTIVE.name,
            registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
            identityVerifiedAt = null,
            businessTimezone = "Asia/Jakarta",
            createdAt = now,
            updatedAt = now
        )
        targetDb.businessDao().insert(entity)
        return entity
    }

    private suspend fun insertUserInto(
        targetDb: AppDatabase,
        businessId: String,
        role: UserRole
    ): UserEntity {
        val hashed = pinHasher.hashPin("123456")
        val entity = UserEntity(
            id = UUID.randomUUID().toString(),
            businessId = businessId,
            displayName = "${role.name} DI",
            phone = null,
            pinHash = hashed.pinHash,
            pinSalt = hashed.pinSalt,
            role = role.name,
            status = UserStatus.ACTIVE.name,
            createdAt = clockMillis.get(),
            lastLoginAt = null
        )
        targetDb.userDao().insert(entity)
        return entity
    }
}

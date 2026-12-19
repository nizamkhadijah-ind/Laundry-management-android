package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.canAccessFinance
import com.nizamkhadijah.laundrymanagement.ui.navigation.resolveGuardedDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.visibleDestinationsFor
import com.nizamkhadijah.laundrymanagement.ui.state.PreviewStateType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private fun testUser(
        id: String = "usr-owner",
        businessId: String = "biz-a",
        role: UserRole = UserRole.OWNER,
        status: UserStatus = UserStatus.ACTIVE
    ) = User(
        id = id,
        businessId = businessId,
        displayName = "Pengguna Uji",
        phone = null,
        role = role,
        status = status,
        createdAt = 1_000L,
        lastLoginAt = 1_000L
    )

    private fun testSession(
        id: String = "sess-1",
        businessId: String = "biz-a",
        userId: String = "usr-owner",
        status: UserSessionStatus = UserSessionStatus.ACTIVE
    ) = UserSession(
        id = id,
        businessId = businessId,
        userId = userId,
        deviceId = "dev-1",
        startedAt = 1_000L,
        lastActivityAt = 1_000L,
        lockedAt = null,
        endedAt = null,
        status = status
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `navigates across all five main destinations`() = runTest {
        val viewModel = AppShellViewModel()
        val owner = testUser(role = UserRole.OWNER, status = UserStatus.ACTIVE)
        val session = testSession(userId = owner.id, businessId = owner.businessId)
        viewModel.syncSessionContext(owner, session)

        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        MainDestination.entries.forEach { destination ->
            viewModel.selectDestination(destination)
            assertEquals(destination, viewModel.selectedDestination.value)
        }
    }

    @Test
    fun `openOrdersWithFilter switches destination to Pesanan and applies filter`() = runTest {
        val viewModel = AppShellViewModel()

        viewModel.openOrdersWithFilter(OrderFilter.WAITING_QC)

        assertEquals(MainDestination.PESANAN, viewModel.selectedDestination.value)
        assertEquals(OrderFilter.WAITING_QC, viewModel.selectedOrderFilter.value)
    }

    @Test
    fun `selectPreviewState updates active preview state`() = runTest {
        val viewModel = AppShellViewModel()

        PreviewStateType.entries.forEach { stateType ->
            viewModel.selectPreviewState(stateType)
            assertEquals(stateType, viewModel.previewStateType.value)
        }
    }

    @Test
    fun `finance menu and direct route are denied for employee inactive owner and invalid session`() = runTest {
        val employee = testUser(id = "usr-emp", role = UserRole.EMPLOYEE, status = UserStatus.ACTIVE)
        val employeeSession = testSession(userId = employee.id, businessId = employee.businessId)
        val inactiveOwner = testUser(id = "usr-owner-off", role = UserRole.OWNER, status = UserStatus.INACTIVE)
        val inactiveOwnerSession = testSession(userId = inactiveOwner.id, businessId = inactiveOwner.businessId)
        val activeOwner = testUser(id = "usr-owner", role = UserRole.OWNER, status = UserStatus.ACTIVE)
        val matchingActiveSession = testSession(userId = activeOwner.id, businessId = activeOwner.businessId, status = UserSessionStatus.ACTIVE)
        val endedSession = testSession(userId = activeOwner.id, businessId = activeOwner.businessId, status = UserSessionStatus.ENDED)
        val lockedSession = testSession(userId = activeOwner.id, businessId = activeOwner.businessId, status = UserSessionStatus.LOCKED)
        val mismatchedUserSession = testSession(userId = "usr-other", businessId = activeOwner.businessId)
        val mismatchedTenantSession = testSession(userId = activeOwner.id, businessId = "biz-b")
        val blankSessionId = testSession(id = "   ", userId = activeOwner.id, businessId = activeOwner.businessId)

        assertTrue(canAccessFinance(activeOwner, matchingActiveSession))
        assertTrue(visibleDestinationsFor(activeOwner, matchingActiveSession).contains(MainDestination.KEUANGAN))

        assertFalse(canAccessFinance(null, null))
        assertFalse(canAccessFinance(activeOwner, null))
        assertFalse(canAccessFinance(employee, employeeSession))
        assertFalse(canAccessFinance(inactiveOwner, inactiveOwnerSession))
        assertFalse(canAccessFinance(activeOwner, mismatchedUserSession))
        assertFalse(canAccessFinance(activeOwner, mismatchedTenantSession))
        assertFalse(canAccessFinance(activeOwner, endedSession))
        assertFalse(canAccessFinance(activeOwner, lockedSession))
        assertFalse(canAccessFinance(activeOwner, blankSessionId))

        assertFalse(visibleDestinationsFor(activeOwner, null).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(employee, employeeSession).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(inactiveOwner, inactiveOwnerSession).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(activeOwner, mismatchedUserSession).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(activeOwner, mismatchedTenantSession).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(activeOwner, endedSession).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(activeOwner, lockedSession).contains(MainDestination.KEUANGAN))
        assertFalse(visibleDestinationsFor(null, null).contains(MainDestination.KEUANGAN))

        assertEquals(MainDestination.BERANDA, resolveGuardedDestination(MainDestination.KEUANGAN, isFinanceAllowed = false))
        assertEquals(MainDestination.KEUANGAN, resolveGuardedDestination(MainDestination.KEUANGAN, isFinanceAllowed = true))

        val viewModel = AppShellViewModel()
        // Default state before session sync is fail-closed
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)
        assertFalse(viewModel.isFinanceAccessAllowed.value)

        // OWNER + null session MUST be denied
        viewModel.syncSessionContext(activeOwner, null)
        assertFalse(viewModel.isFinanceAccessAllowed.value)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        // OWNER + matching ACTIVE session is allowed
        viewModel.syncSessionContext(activeOwner, matchingActiveSession)
        assertTrue(viewModel.isFinanceAccessAllowed.value)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.KEUANGAN, viewModel.selectedDestination.value)

        // OWNER + mismatched user/tenant or ENDED session bounces to BERANDA
        viewModel.syncSessionContext(activeOwner, mismatchedUserSession)
        assertFalse(viewModel.isFinanceAccessAllowed.value)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        viewModel.syncSessionContext(activeOwner, matchingActiveSession)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        viewModel.syncSessionContext(activeOwner, mismatchedTenantSession)
        assertFalse(viewModel.isFinanceAccessAllowed.value)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        viewModel.syncSessionContext(activeOwner, matchingActiveSession)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        viewModel.syncSessionContext(activeOwner, endedSession)
        assertFalse(viewModel.isFinanceAccessAllowed.value)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        // Employee attempting direct route is blocked
        viewModel.syncSessionContext(employee, employeeSession)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)
    }

    @Test
    fun `switching role or session clears prior finance access immediately`() = runTest {
        val owner = testUser(id = "usr-owner", businessId = "biz-a", role = UserRole.OWNER, status = UserStatus.ACTIVE)
        val ownerSession = testSession(id = "sess-owner", businessId = "biz-a", userId = owner.id)
        val employee = testUser(id = "usr-emp", businessId = "biz-a", role = UserRole.EMPLOYEE, status = UserStatus.ACTIVE)
        val employeeSession = testSession(id = "sess-emp", businessId = "biz-a", userId = employee.id)

        val viewModel = AppShellViewModel()
        viewModel.syncSessionContext(owner, ownerSession)
        assertTrue(viewModel.isFinanceAccessAllowed.value)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.KEUANGAN, viewModel.selectedDestination.value)

        // Role switch from OWNER -> EMPLOYEE without calling reset must bounce immediately
        viewModel.syncSessionContext(employee, employeeSession)
        assertFalse(viewModel.isFinanceAccessAllowed.value)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        // Re-grant owner, navigate to Finance, then resetForSessionChange clears state
        viewModel.syncSessionContext(owner, ownerSession)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.KEUANGAN, viewModel.selectedDestination.value)
        viewModel.resetForSessionChange()
        assertFalse(viewModel.isFinanceAccessAllowed.value)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)
        viewModel.selectDestination(MainDestination.KEUANGAN)
        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)
    }
}

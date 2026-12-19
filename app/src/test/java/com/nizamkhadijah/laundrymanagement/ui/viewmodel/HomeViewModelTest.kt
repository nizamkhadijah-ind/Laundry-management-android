package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardReadResult
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardRepository
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `dashboard includes all seven required groups with no fake data`() {
        val viewModel = HomeViewModel()
        val state = viewModel.uiState.value
        val allItems = state.financialHighlights + state.operationalSummaries

        assertEquals(7, allItems.size)
        assertEquals(
            DashboardMetricType.entries.toSet(),
            allItems.map { it.type }.toSet()
        )
        allItems.forEach { item ->
            assertFalse("Dashboard item ${item.type} must not report fake data", item.isDataAvailable)
        }
    }

    @Test
    fun `refresh loads cash in and orders today independently`() = runTest(testDispatcher) {
        val repo = FakeHomeDashboardRepository(
            cashInHandler = { HomeDashboardReadResult.Success(175_000L) },
            ordersHandler = { HomeDashboardReadResult.Success(6) }
        )
        val viewModel = HomeViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(HomeCashInMetricState.Success(175_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(6), viewModel.uiState.value.ordersTodayState)
        val cashHighlight = viewModel.uiState.value.financialHighlights.first {
            it.type == DashboardMetricType.ACTUAL_CASH_TODAY
        }
        assertTrue(cashHighlight.isDataAvailable)
        assertEquals(1, repo.cashInCalls)
        assertEquals(1, repo.ordersCalls)
    }

    @Test
    fun `partial failure keeps successful metric intact and retry reloads only failed metric`() = runTest(testDispatcher) {
        var cashAttempts = 0
        var orderAttempts = 0
        val repo = FakeHomeDashboardRepository(
            cashInHandler = {
                cashAttempts += 1
                if (cashAttempts == 1) {
                    HomeDashboardReadResult.DatabaseFailure("DB cash fail")
                } else {
                    HomeDashboardReadResult.Success(250_000L)
                }
            },
            ordersHandler = {
                orderAttempts += 1
                HomeDashboardReadResult.Success(9)
            }
        )
        val viewModel = HomeViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.cashInTodayState is HomeCashInMetricState.Error)
        assertEquals(HomeOrdersTodayMetricState.Success(9), viewModel.uiState.value.ordersTodayState)
        assertEquals(1, repo.cashInCalls)
        assertEquals(1, repo.ordersCalls)

        viewModel.retryCashInToday()
        advanceUntilIdle()

        assertEquals(2, repo.cashInCalls)
        assertEquals(1, repo.ordersCalls)
        assertEquals(HomeCashInMetricState.Success(250_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(9), viewModel.uiState.value.ordersTodayState)
    }

    @Test
    fun `orders failure preserves cash in and retryOrdersToday reloads only orders`() = runTest(testDispatcher) {
        var orderAttempts = 0
        val repo = FakeHomeDashboardRepository(
            cashInHandler = { HomeDashboardReadResult.Success(80_000L) },
            ordersHandler = {
                orderAttempts += 1
                if (orderAttempts == 1) {
                    HomeDashboardReadResult.DatabaseFailure("DB orders fail")
                } else {
                    HomeDashboardReadResult.Success(3)
                }
            }
        )
        val viewModel = HomeViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(HomeCashInMetricState.Success(80_000L), viewModel.uiState.value.cashInTodayState)
        assertTrue(viewModel.uiState.value.ordersTodayState is HomeOrdersTodayMetricState.Error)

        viewModel.retryOrdersToday()
        advanceUntilIdle()

        assertEquals(1, repo.cashInCalls)
        assertEquals(2, repo.ordersCalls)
        assertEquals(HomeCashInMetricState.Success(80_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(3), viewModel.uiState.value.ordersTodayState)
    }

    @Test
    fun `refresh transitions to Loading instead of showing stale values and ignores slow stale results`() = runTest(testDispatcher) {
        val slowCashGate = CompletableDeferred<Unit>()
        val slowOrdersGate = CompletableDeferred<Unit>()
        var cashCall = 0
        var ordersCall = 0

        val repo = FakeHomeDashboardRepository(
            cashInHandler = {
                val index = ++cashCall
                when (index) {
                    1 -> HomeDashboardReadResult.Success(100_000L)
                    2 -> {
                        slowCashGate.await()
                        HomeDashboardReadResult.Success(120_000L)
                    }
                    else -> HomeDashboardReadResult.Success(450_000L)
                }
            },
            ordersHandler = {
                val index = ++ordersCall
                when (index) {
                    1 -> HomeDashboardReadResult.Success(2)
                    2 -> {
                        slowOrdersGate.await()
                        HomeDashboardReadResult.Success(5)
                    }
                    else -> HomeDashboardReadResult.Success(8)
                }
            }
        )
        val viewModel = HomeViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(HomeCashInMetricState.Success(100_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(2), viewModel.uiState.value.ordersTodayState)

        // Second refresh must clear stale success state to Loading while in-flight.
        viewModel.refresh()
        assertEquals(HomeCashInMetricState.Loading, viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Loading, viewModel.uiState.value.ordersTodayState)
        testDispatcher.scheduler.runCurrent()

        // Third refresh completes before the slow second refresh.
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(HomeCashInMetricState.Success(450_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(8), viewModel.uiState.value.ordersTodayState)

        // Releasing stale second refresh must NOT overwrite newer values.
        slowCashGate.complete(Unit)
        slowOrdersGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(HomeCashInMetricState.Success(450_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(8), viewModel.uiState.value.ordersTodayState)
    }

    @Test
    fun `resetForSessionChange clears previous business data and ignores cancelled in-flight load`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        var attempt = 0
        val repo = FakeHomeDashboardRepository(
            cashInHandler = {
                attempt += 1
                if (attempt == 1) {
                    gate.await()
                    HomeDashboardReadResult.Success(999_000L)
                } else {
                    HomeDashboardReadResult.Success(15_000L)
                }
            },
            ordersHandler = {
                if (attempt == 1) HomeDashboardReadResult.Success(99) else HomeDashboardReadResult.Success(1)
            }
        )
        val viewModel = HomeViewModel(repo)

        viewModel.refresh()
        testDispatcher.scheduler.runCurrent()
        viewModel.resetForSessionChange()

        assertEquals(HomeCashInMetricState.Loading, viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Loading, viewModel.uiState.value.ordersTodayState)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(HomeCashInMetricState.Loading, viewModel.uiState.value.cashInTodayState)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(HomeCashInMetricState.Success(15_000L), viewModel.uiState.value.cashInTodayState)
        assertEquals(HomeOrdersTodayMetricState.Success(1), viewModel.uiState.value.ordersTodayState)
    }

    private class FakeHomeDashboardRepository(
        private val cashInHandler: suspend () -> HomeDashboardReadResult<Long>,
        private val ordersHandler: suspend () -> HomeDashboardReadResult<Int>
    ) : HomeDashboardRepository {
        var cashInCalls: Int = 0
            private set
        var ordersCalls: Int = 0
            private set

        override suspend fun getConfirmedCashInToday(): HomeDashboardReadResult<Long> {
            cashInCalls += 1
            return cashInHandler()
        }

        override suspend fun getOrdersCreatedTodayCount(): HomeDashboardReadResult<Int> {
            ordersCalls += 1
            return ordersHandler()
        }
    }
}

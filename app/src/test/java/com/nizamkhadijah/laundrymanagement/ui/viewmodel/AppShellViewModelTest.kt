package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.data.preferences.ThemePreferencesStore
import com.nizamkhadijah.laundrymanagement.domain.model.ThemeMode
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.state.PreviewStateType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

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
        val store = FakeThemePreferencesStore()
        val viewModel = AppShellViewModel(store)

        assertEquals(MainDestination.BERANDA, viewModel.selectedDestination.value)

        MainDestination.entries.forEach { destination ->
            viewModel.selectDestination(destination)
            assertEquals(destination, viewModel.selectedDestination.value)
        }
    }

    @Test
    fun `openOrdersWithFilter switches destination to Pesanan and applies filter`() = runTest {
        val store = FakeThemePreferencesStore()
        val viewModel = AppShellViewModel(store)

        viewModel.openOrdersWithFilter(OrderFilter.WAITING_QC)

        assertEquals(MainDestination.PESANAN, viewModel.selectedDestination.value)
        assertEquals(OrderFilter.WAITING_QC, viewModel.selectedOrderFilter.value)
    }

    @Test
    fun `setThemeMode persists Light Dark and System modes`() = runTest {
        val store = FakeThemePreferencesStore()
        val viewModel = AppShellViewModel(store)
        val collectJob = launch { viewModel.themeMode.collect() }

        viewModel.setThemeMode(ThemeMode.DARK)
        advanceUntilIdle()
        assertEquals(ThemeMode.DARK, viewModel.themeMode.value)

        viewModel.setThemeMode(ThemeMode.LIGHT)
        advanceUntilIdle()
        assertEquals(ThemeMode.LIGHT, viewModel.themeMode.value)

        viewModel.setThemeMode(ThemeMode.SYSTEM)
        advanceUntilIdle()
        assertEquals(ThemeMode.SYSTEM, viewModel.themeMode.value)

        collectJob.cancel()
    }

    @Test
    fun `selectPreviewState updates active preview state`() = runTest {
        val store = FakeThemePreferencesStore()
        val viewModel = AppShellViewModel(store)

        PreviewStateType.entries.forEach { stateType ->
            viewModel.selectPreviewState(stateType)
            assertEquals(stateType, viewModel.previewStateType.value)
        }
    }

    private class FakeThemePreferencesStore : ThemePreferencesStore {
        private val flow = MutableStateFlow(ThemeMode.SYSTEM)
        override val themeMode: Flow<ThemeMode> = flow

        override suspend fun setThemeMode(mode: ThemeMode) {
            flow.value = mode
        }
    }
}

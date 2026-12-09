package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.state.PreviewStateType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
        val viewModel = AppShellViewModel()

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
}

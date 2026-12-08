package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeViewModelTest {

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
}

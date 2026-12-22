package com.nizamkhadijah.laundrymanagement.diagnostics

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal object DebugSqliteDiagnosticsFeature {
    const val isAvailable: Boolean = false

    @Suppress("UNUSED_PARAMETER")
    @Composable
    fun MoreEntryCard(
        onClick: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        // Excluded in Release builds.
    }

    @Suppress("UNUSED_PARAMETER")
    @Composable
    fun Screen(
        databaseProvider: () -> AppDatabase?,
        onClose: () -> Unit,
        onUserInteraction: () -> Unit = {},
        databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null },
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        modifier: Modifier = Modifier
    ) {
        // Excluded in Release builds.
    }
}

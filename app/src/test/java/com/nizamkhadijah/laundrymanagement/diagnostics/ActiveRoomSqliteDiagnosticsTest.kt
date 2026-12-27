package com.nizamkhadijah.laundrymanagement.diagnostics

import android.content.Context
import android.database.Cursor
import android.database.CursorWrapper
import android.database.MatrixCursor
import android.database.sqlite.SQLiteException
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.di.AppContainer
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.screens.MoreScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class ActiveRoomSqliteDiagnosticsTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        AppDatabase.resetInstanceForTesting()
        deleteDefaultDbFiles()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        AppDatabase.resetInstanceForTesting()
        deleteDefaultDbFiles()
        Dispatchers.resetMain()
    }

    private fun deleteDefaultDbFiles() {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    @Test
    fun `inspect reads sqlite_version directly from active AppContainer RoomDatabase without modifying data or schema`() {
        val container = AppContainer(context)
        val activeDb = container.database

        assertSame(activeDb, AppDatabase.getInstance(context))

        val expectedVersion = activeDb.openHelper.readableDatabase
            .query("SELECT sqlite_version();")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getString(0)
            }
        val expectedUserVersion = activeDb.openHelper.readableDatabase
            .query("PRAGMA user_version")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getInt(0)
            }

        val result = ActiveRoomSqliteDiagnostics.inspect { container.database }

        assertTrue("Expected Success but got $result", result is SqliteInspectionResult.Success)
        val success = result as SqliteInspectionResult.Success
        assertEquals(expectedVersion, success.sqliteVersion)
        assertTrue(success.sqliteVersion.isNotBlank())
        assertEquals(AppDatabase.DATABASE_NAME, success.databaseName)
        assertTrue(success.isOpen)
        assertEquals(AppDatabase.DATABASE_VERSION, expectedUserVersion)
        assertSame(activeDb, container.database)
    }

    @Test
    fun `inspect handles missing RoomDatabase instance and provider exceptions gracefully`() {
        val nullResult = ActiveRoomSqliteDiagnostics.inspect { null }
        assertTrue(nullResult is SqliteInspectionResult.Failed)
        assertTrue((nullResult as SqliteInspectionResult.Failed).errorMessage.contains("belum tersedia"))

        val throwingResult = ActiveRoomSqliteDiagnostics.inspect {
            error("container not initialized")
        }
        assertTrue(throwingResult is SqliteInspectionResult.Failed)
        assertTrue(
            (throwingResult as SqliteInspectionResult.Failed)
                .errorMessage
                .contains("container not initialized")
        )
    }

    @Test
    fun `inspect handles unreadable or closed database cleanly without crashing`() {
        val closedDb = proxySupportDb(isOpen = false)
        val closedResult = ActiveRoomSqliteDiagnostics.inspectSupportDatabase(
            db = closedDb,
            databaseName = AppDatabase.DATABASE_NAME
        )
        assertTrue(closedResult is SqliteInspectionResult.Failed)
        assertFalse((closedResult as SqliteInspectionResult.Failed).isOpen ?: true)

        val failingOpenHelperDb = object : RoomDatabase() {
            override fun createOpenHelper(config: androidx.room.DatabaseConfiguration): SupportSQLiteOpenHelper {
                throw UnsupportedOperationException("not used")
            }

            override fun createInvalidationTracker(): androidx.room.InvalidationTracker {
                throw UnsupportedOperationException("not used")
            }

            override fun clearAllTables() = Unit

            override val openHelper: SupportSQLiteOpenHelper
                get() = proxyOpenHelper(databaseName = AppDatabase.DATABASE_NAME) {
                    throw SQLiteException("disk I/O error opening database")
                }
        }

        val openFailure = ActiveRoomSqliteDiagnostics.inspect { failingOpenHelperDb }
        assertTrue(openFailure is SqliteInspectionResult.Failed)
        assertTrue(
            (openFailure as SqliteInspectionResult.Failed)
                .errorMessage
                .contains("disk I/O error opening database")
        )
    }

    @Test
    fun `inspect handles query failure, empty cursor, null or blank values, and always closes cursor`() {
        val queryThrowDb = proxySupportDb(
            isOpen = true,
            onQuery = { sql ->
                assertEquals(ActiveRoomSqliteDiagnostics.SQLITE_VERSION_QUERY, sql)
                throw SQLiteException("syntax error simulated")
            }
        )
        val queryFailed = ActiveRoomSqliteDiagnostics.inspectSupportDatabase(queryThrowDb)
        assertTrue(queryFailed is SqliteInspectionResult.Failed)
        assertTrue((queryFailed as SqliteInspectionResult.Failed).errorMessage.contains("syntax error simulated"))

        val emptyCursor = TrackedCursor(MatrixCursor(arrayOf("sqlite_version()")))
        val emptyResult = ActiveRoomSqliteDiagnostics.inspectSupportDatabase(
            proxySupportDb(isOpen = true, onQuery = { emptyCursor })
        )
        assertTrue(emptyResult is SqliteInspectionResult.Failed)
        assertTrue(emptyCursor.closed)
        assertTrue((emptyResult as SqliteInspectionResult.Failed).errorMessage.contains("tidak mengembalikan baris"))

        val nullCursor = TrackedCursor(
            MatrixCursor(arrayOf("sqlite_version()")).apply {
                addRow(arrayOf<Any?>(null))
            }
        )
        val nullValueResult = ActiveRoomSqliteDiagnostics.inspectSupportDatabase(
            proxySupportDb(isOpen = true, onQuery = { nullCursor })
        )
        assertTrue(nullValueResult is SqliteInspectionResult.Failed)
        assertTrue(nullCursor.closed)
        assertTrue((nullValueResult as SqliteInspectionResult.Failed).errorMessage.contains("kosong atau null"))

        val blankCursor = TrackedCursor(
            MatrixCursor(arrayOf("sqlite_version()")).apply {
                addRow(arrayOf<Any?>("   "))
            }
        )
        val blankValueResult = ActiveRoomSqliteDiagnostics.inspectSupportDatabase(
            proxySupportDb(isOpen = true, onQuery = { blankCursor })
        )
        assertTrue(blankValueResult is SqliteInspectionResult.Failed)
        assertTrue(blankCursor.closed)

        val throwingReadCursor = object : TrackedCursor(
            MatrixCursor(arrayOf("sqlite_version()")).apply {
                addRow(arrayOf<Any?>("3.45.0"))
            }
        ) {
            override fun getString(columnIndex: Int): String {
                throw IllegalStateException("cursor read failed")
            }
        }
        val readExceptionResult = ActiveRoomSqliteDiagnostics.inspectSupportDatabase(
            proxySupportDb(isOpen = true, onQuery = { throwingReadCursor })
        )
        assertTrue(readExceptionResult is SqliteInspectionResult.Failed)
        assertTrue(throwingReadCursor.closed)
        assertTrue(
            (readExceptionResult as SqliteInspectionResult.Failed)
                .errorMessage
                .contains("cursor read failed")
        )
    }

    @Test
    fun `SqliteDiagnosticsViewModel supports repeated checks and recovers from transient failures`() = runTest(testDispatcher) {
        val container = AppContainer(context)
        var shouldReturnNull = true
        val viewModel = SqliteDiagnosticsViewModel(
            databaseProvider = { if (shouldReturnNull) null else container.database },
            ioDispatcher = testDispatcher
        )

        viewModel.ensureInitialCheck()
        assertEquals(SqliteDiagnosticStatus.CHECKING, viewModel.uiState.value.status)
        advanceUntilIdle()

        val firstState = viewModel.uiState.value
        assertEquals(SqliteDiagnosticStatus.FAILED, firstState.status)
        assertNull(firstState.sqliteVersion)
        assertNotNull(firstState.errorMessage)
        assertEquals(1, firstState.checkCount)

        shouldReturnNull = false
        repeat(3) {
            viewModel.runCheck()
            advanceUntilIdle()
        }

        val finalState = viewModel.uiState.value
        assertEquals(SqliteDiagnosticStatus.SUCCESS, finalState.status)
        assertFalse(finalState.sqliteVersion.isNullOrBlank())
        assertNull(finalState.errorMessage)
        assertEquals(AppDatabase.DATABASE_NAME, finalState.databaseName)
        assertEquals(true, finalState.isConnectionOpen)
        assertEquals(4, finalState.checkCount)
    }

    @Test
    @Config(qualifiers = "w1024dp-h1600dp")
    fun `MoreScreen opens SQLite Diagnostics screen in debug build and reruns check cleanly`() {
        val unconfinedDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(unconfinedDispatcher)
        try {
            val container = AppContainer(context)
            val owner = User(
                id = "owner-1",
                businessId = "biz-1",
                displayName = "Nizam",
                phone = "08123456789",
                role = UserRole.OWNER,
                status = UserStatus.ACTIVE,
                mustChangePin = false,
                createdAt = 1000L,
                lastLoginAt = 1000L
            )

            val moreController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = moreController.get()
                val composeView = ComposeView(activity)
                var openedFromMore = false

                composeView.setContent {
                    LaundryManagementTheme {
                        MoreScreen(
                            activeUser = owner,
                            onOpenSqliteDiagnostics = { openedFromMore = true }
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val entryButton = findSemanticsNodeByTag(composeView, "more_sqlite_diagnostics_button")
                assertNotNull("Expected SQLite Diagnostics entry in MoreScreen for debug builds", entryButton)
                entryButton!!.config[SemanticsActions.OnClick].action?.invoke()
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                assertTrue("Expected tapping MoreScreen entry to trigger onOpenSqliteDiagnostics", openedFromMore)
            } finally {
                moreController.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }

            val screenController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = screenController.get()
                val composeView = ComposeView(activity)
                var interactionCount = 0

                composeView.setContent {
                    LaundryManagementTheme {
                        DebugSqliteDiagnosticsFeature.Screen(
                            databaseProvider = { container.database },
                            onClose = {},
                            onUserInteraction = { interactionCount++ },
                            ioDispatcher = unconfinedDispatcher
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val vm = androidx.lifecycle.ViewModelProvider(activity)[SqliteDiagnosticsViewModel::class.java]
                assertEquals(SqliteDiagnosticStatus.SUCCESS, vm.uiState.value.status)
                assertEquals(1, vm.uiState.value.checkCount)

                val titleTexts = collectTextByTag(composeView, "sqlite_diagnostics_title")
                assertTrue("Expected SQLite Diagnostics title, got $titleTexts", titleTexts.contains("SQLite Diagnostics"))

                val statusTexts = collectTextByTag(composeView, "sqlite_diagnostics_status_badge")
                assertTrue("Expected SUCCESS badge, got $statusTexts", statusTexts.contains("SUCCESS"))

                val versionTexts = collectTextByTag(composeView, "sqlite_diagnostics_version_text")
                assertTrue(versionTexts.any { it.isNotBlank() && it != "Tidak tersedia" })
                assertTrue(collectTextByTag(composeView, "sqlite_diagnostics_connection_card").contains("1"))

                val rerunButton = findSemanticsNodeByTag(composeView, "sqlite_diagnostics_rerun_button")
                assertNotNull(rerunButton)
                val invoked = rerunButton!!.config[SemanticsActions.OnClick].action?.invoke()
                assertEquals(true, invoked)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                assertEquals("Expected onUserInteraction to fire on rerun click", 1, interactionCount)
                assertEquals(SqliteDiagnosticStatus.SUCCESS, vm.uiState.value.status)
                assertEquals(2, vm.uiState.value.checkCount)
                assertFalse(vm.uiState.value.sqliteVersion.isNullOrBlank())
            } finally {
                screenController.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        } finally {
            Dispatchers.setMain(testDispatcher)
        }
    }

    @Test
    fun `inspect executes E1 through E4 query plan audits and reports PASS on active database with v7 indexes`() {
        val container = AppContainer(context)
        val activeDb = container.database

        val result = ActiveRoomSqliteDiagnostics.inspect { activeDb }
        assertTrue(result is SqliteInspectionResult.Success)
        val success = result as SqliteInspectionResult.Success

        assertEquals(4, success.queryPlanAudits.size)
        success.queryPlanAudits.forEach { audit ->
            assertEquals("PASS", audit.status)
            assertNull(audit.reason)
            assertTrue(audit.planDetails.isNotEmpty())
        }

        val codes = success.queryPlanAudits.map { it.code }
        assertEquals(listOf("E1", "E2", "E3", "E4"), codes)
    }

    @Test
    fun `SqliteDiagnosticsScreenContent renders SUCCESS and FAILED states without crashing`() {
        val successController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = successController.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    SqliteDiagnosticsScreenContent(
                        uiState = SqliteDiagnosticsUiState(
                            status = SqliteDiagnosticStatus.SUCCESS,
                            sqliteVersion = "3.46.1",
                            errorMessage = null,
                            databaseName = AppDatabase.DATABASE_NAME,
                            isConnectionOpen = true,
                            isReadOnlyConnection = false,
                            checkCount = 2
                        ),
                        onRunCheck = {},
                        onClose = {}
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertTrue(collectTextByTag(composeView, "sqlite_diagnostics_status_badge").contains("SUCCESS"))
            assertTrue(collectTextByTag(composeView, "sqlite_diagnostics_version_text").contains("3.46.1"))
            assertTrue(collectTextByTag(composeView, "sqlite_diagnostics_connection_card").contains("2"))
        } finally {
            successController.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            var rerunCount = 0
            composeView.setContent {
                LaundryManagementTheme {
                    SqliteDiagnosticsScreenContent(
                        uiState = SqliteDiagnosticsUiState(
                            status = SqliteDiagnosticStatus.FAILED,
                            sqliteVersion = null,
                            errorMessage = "Instance RoomDatabase belum tersedia.",
                            databaseName = AppDatabase.DATABASE_NAME,
                            isConnectionOpen = false,
                            isReadOnlyConnection = null,
                            checkCount = 1
                        ),
                        onRunCheck = { rerunCount++ },
                        onClose = {}
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertTrue(collectTextByTag(composeView, "sqlite_diagnostics_title").contains("SQLite Diagnostics"))
            assertTrue(collectTextByTag(composeView, "sqlite_diagnostics_status_badge").contains("FAILED"))
            assertTrue(
                collectTextByTag(composeView, "sqlite_diagnostics_error_message")
                    .contains("Instance RoomDatabase belum tersedia.")
            )
            findSemanticsNodeByTag(composeView, "sqlite_diagnostics_rerun_button")!!
                .config[SemanticsActions.OnClick].action?.invoke()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, rerunCount)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private open class TrackedCursor(cursor: Cursor) : CursorWrapper(cursor) {
        var closed: Boolean = false
            private set

        override fun close() {
            closed = true
            super.close()
        }
    }

    private fun proxySupportDb(
        isOpen: Boolean,
        isReadOnly: Boolean = false,
        onQuery: (String) -> Cursor = { MatrixCursor(arrayOf("sqlite_version()")) }
    ): SupportSQLiteDatabase {
        return Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "isOpen" -> isOpen
                "isReadOnly" -> isReadOnly
                "query" -> onQuery(args?.firstOrNull()?.toString().orEmpty())
                "close" -> Unit
                "inTransaction" -> false
                else -> error("Unexpected SupportSQLiteDatabase call: ${method.name}")
            }
        } as SupportSQLiteDatabase
    }

    private fun proxyOpenHelper(
        databaseName: String,
        onReadableDatabase: () -> SupportSQLiteDatabase
    ): SupportSQLiteOpenHelper {
        return Proxy.newProxyInstance(
            SupportSQLiteOpenHelper::class.java.classLoader,
            arrayOf(SupportSQLiteOpenHelper::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getDatabaseName" -> databaseName
                "getReadableDatabase" -> onReadableDatabase()
                "close" -> Unit
                else -> error("Unexpected SupportSQLiteOpenHelper call: ${method.name}")
            }
        } as SupportSQLiteOpenHelper
    }

    private fun findSemanticsNodeByTag(view: View, tag: String): SemanticsNode? {
        return findFirstSemanticsNode(view) { node ->
            node.config.getOrNull(SemanticsProperties.TestTag) == tag
        }
    }

    private fun findFirstSemanticsNode(
        view: View,
        predicate: (SemanticsNode) -> Boolean
    ): SemanticsNode? {
        val roots = mutableListOf<RootForTest>()
        collectRoots(view, roots)
        for (root in roots) {
            val found = findNode(root.semanticsOwner.unmergedRootSemanticsNode, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun collectTextByTag(view: View, tag: String): List<String> {
        val node = findSemanticsNodeByTag(view, tag) ?: return emptyList()
        val result = mutableListOf<String>()
        fun collect(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { result.add(it.text) }
            n.children.forEach { collect(it) }
        }
        collect(node)
        return result
    }

    private fun collectRoots(view: View, out: MutableList<RootForTest>) {
        if (view is RootForTest) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectRoots(view.getChildAt(i), out)
            }
        }
    }

    private fun findNode(node: SemanticsNode, predicate: (SemanticsNode) -> Boolean): SemanticsNode? {
        if (predicate(node)) return node
        for (child in node.children) {
            val found = findNode(child, predicate)
            if (found != null) return found
        }
        return null
    }
}

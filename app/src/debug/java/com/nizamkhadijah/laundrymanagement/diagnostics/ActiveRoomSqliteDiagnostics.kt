package com.nizamkhadijah.laundrymanagement.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMainThreadAccessException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class SqliteDiagnosticStatus {
    IDLE,
    CHECKING,
    SUCCESS,
    FAILED
}

internal data class QueryPlanAuditItem(
    val code: String,
    val title: String,
    val indexName: String,
    val sql: String,
    val planDetails: List<String>,
    val selectedIndex: String?,
    val hasTempBTree: Boolean,
    val status: String,
    val reason: String?
)

internal data class SqliteDiagnosticsUiState(
    val status: SqliteDiagnosticStatus = SqliteDiagnosticStatus.IDLE,
    val sqliteVersion: String? = null,
    val errorMessage: String? = null,
    val databaseName: String? = null,
    val isConnectionOpen: Boolean? = null,
    val isReadOnlyConnection: Boolean? = null,
    val checkCount: Int = 0,
    val queryPlanAudits: List<QueryPlanAuditItem> = emptyList()
)

internal sealed interface SqliteInspectionResult {
    data class Success(
        val sqliteVersion: String,
        val databaseName: String?,
        val isOpen: Boolean,
        val isReadOnly: Boolean,
        val queryPlanAudits: List<QueryPlanAuditItem>
    ) : SqliteInspectionResult

    data class Failed(
        val errorMessage: String,
        val databaseName: String? = null,
        val isOpen: Boolean? = null,
        val isReadOnly: Boolean? = null,
        val queryPlanAudits: List<QueryPlanAuditItem> = emptyList()
    ) : SqliteInspectionResult
}

internal object ActiveRoomSqliteDiagnostics {
    const val SQLITE_VERSION_QUERY = "SELECT sqlite_version();"

    fun inspect(
        databaseOperationCoordinator: DatabaseOperationCoordinator? = null,
        databaseProvider: () -> RoomDatabase?
    ): SqliteInspectionResult {
        val roomDatabase = try {
            databaseProvider()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return SqliteInspectionResult.Failed(
                errorMessage = formatThrowableError(
                    prefix = "Instance RoomDatabase belum tersedia",
                    throwable = t
                )
            )
        }

        if (roomDatabase == null) {
            return SqliteInspectionResult.Failed(
                errorMessage = "Instance RoomDatabase belum tersedia."
            )
        }

        val dbName = runCatching { roomDatabase.openHelper.databaseName }.getOrNull()

        fun inspectUnderConnection(): SqliteInspectionResult {
            val readableDatabase = try {
                roomDatabase.openHelper.readableDatabase
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                return SqliteInspectionResult.Failed(
                    errorMessage = formatThrowableError(
                        prefix = "Database belum berhasil dibuka",
                        throwable = t
                    ),
                    databaseName = dbName,
                    isOpen = false
                )
            }

            return inspectSupportDatabase(
                db = readableDatabase,
                databaseName = dbName
            )
        }

        if (databaseOperationCoordinator == null) {
            return inspectUnderConnection()
        }

        return try {
            databaseOperationCoordinator.withDatabaseOperationBlocking {
                inspectUnderConnection()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: DatabaseMaintenanceInProgressException) {
            SqliteInspectionResult.Failed(
                errorMessage = "Diagnostik SQLite ditolak sementara karena maintenance/backup database sedang berlangsung.",
                databaseName = dbName,
                isOpen = null
            )
        } catch (_: DatabaseMainThreadAccessException) {
            SqliteInspectionResult.Failed(
                errorMessage = "Diagnostik SQLite blocking tidak boleh dijalankan pada main thread.",
                databaseName = dbName,
                isOpen = null
            )
        }
    }

    internal fun inspectSupportDatabase(
        db: SupportSQLiteDatabase,
        databaseName: String? = null
    ): SqliteInspectionResult {
        val isOpen = try {
            db.isOpen
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return SqliteInspectionResult.Failed(
                errorMessage = formatThrowableError(
                    prefix = "Gagal memeriksa status pembukaan database",
                    throwable = t
                ),
                databaseName = databaseName
            )
        }

        if (!isOpen) {
            return SqliteInspectionResult.Failed(
                errorMessage = "Database belum berhasil dibuka (koneksi tidak aktif).",
                databaseName = databaseName,
                isOpen = false
            )
        }

        val isReadOnly = runCatching { db.isReadOnly }.getOrNull()
        val audits = auditQueryPlans(db)

        return try {
            db.query(SQLITE_VERSION_QUERY).use { cursor ->
                if (!cursor.moveToFirst()) {
                    return@use SqliteInspectionResult.Failed(
                        errorMessage = "Query SQLite tidak mengembalikan baris.",
                        databaseName = databaseName,
                        isOpen = true,
                        isReadOnly = isReadOnly,
                        queryPlanAudits = audits
                    )
                }

                val rawVersion = if (cursor.isNull(0)) null else cursor.getString(0)
                val normalizedVersion = rawVersion?.trim().orEmpty()
                if (normalizedVersion.isEmpty()) {
                    return@use SqliteInspectionResult.Failed(
                        errorMessage = "Nilai versi SQLite kosong atau null.",
                        databaseName = databaseName,
                        isOpen = true,
                        isReadOnly = isReadOnly,
                        queryPlanAudits = audits
                    )
                }

                SqliteInspectionResult.Success(
                    sqliteVersion = normalizedVersion,
                    databaseName = databaseName,
                    isOpen = true,
                    isReadOnly = isReadOnly == true,
                    queryPlanAudits = audits
                )
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            SqliteInspectionResult.Failed(
                errorMessage = formatThrowableError(
                    prefix = "Query SQLite gagal dijalankan",
                    throwable = t
                ),
                databaseName = databaseName,
                isOpen = isOpen,
                isReadOnly = isReadOnly,
                queryPlanAudits = audits
            )
        }
    }

    internal fun auditQueryPlans(db: SupportSQLiteDatabase): List<QueryPlanAuditItem> {
        val audits = listOf(
            Triple("E1", "Pencarian Nama Pelanggan", "idx_b_customers_normalized_name"),
            Triple("E2", "Riwayat Pesanan Pelanggan", "idx_b_orders_customer_created"),
            Triple("E3", "Daftar Pesanan Berdasarkan Status", "idx_b_orders_status_created"),
            Triple("E4", "Pencarian Item Berdasarkan Layanan", "idx_b_order_items_service")
        )

        val queries = mapOf(
            "E1" to "EXPLAIN QUERY PLAN SELECT id, customer_number, name, normalized_name FROM customers WHERE business_id = 'biz-1' AND normalized_name >= 'ALI' AND normalized_name < 'ALJ' ORDER BY normalized_name ASC, id ASC LIMIT 50;",
            "E2" to "EXPLAIN QUERY PLAN SELECT id, order_number, order_status, payment_status, grand_total, created_at FROM orders WHERE business_id = 'biz-1' AND customer_id = 'cust-1' ORDER BY created_at DESC, id ASC LIMIT 50;",
            "E3" to "EXPLAIN QUERY PLAN SELECT id, order_number, customer_id, order_status, payment_status, grand_total, created_at FROM orders WHERE business_id = 'biz-1' AND order_status = 'RECEIVED' ORDER BY created_at DESC, id ASC LIMIT 50;",
            "E4" to "EXPLAIN QUERY PLAN SELECT id FROM order_items WHERE business_id = 'biz-1' AND service_id = 'serv-1';"
        )

        return audits.map { (code, title, expectedIndex) ->
            val sql = queries[code] ?: ""
            try {
                val details = mutableListOf<String>()
                db.query(sql).use { cursor ->
                    val detailCol = cursor.getColumnIndex("detail")
                    while (cursor.moveToNext()) {
                        val detail = if (detailCol >= 0 && !cursor.isNull(detailCol)) {
                            cursor.getString(detailCol)
                        } else if (cursor.columnCount > 3) {
                            cursor.getString(3) ?: ""
                        } else {
                            cursor.getString(0) ?: ""
                        }
                        details.add(detail)
                    }
                }

                val usedIndex = details.any { it.contains(expectedIndex, ignoreCase = true) }
                val hasTempBTree = details.any { it.contains("TEMP B-TREE", ignoreCase = true) || it.contains("TEMP-BTREE", ignoreCase = true) }

                val status: String
                val reason: String?

                if (!usedIndex) {
                    status = "FAIL"
                    reason = "Indeks '$expectedIndex' tidak digunakan oleh SQLite."
                } else if ((code == "E2" || code == "E3") && hasTempBTree) {
                    status = "FAIL"
                    reason = "Ditemukan temporary B-tree untuk sorting."
                } else {
                    status = "PASS"
                    reason = null
                }

                QueryPlanAuditItem(
                    code = code,
                    title = title,
                    indexName = expectedIndex,
                    sql = sql,
                    planDetails = details,
                    selectedIndex = if (usedIndex) expectedIndex else null,
                    hasTempBTree = hasTempBTree,
                    status = status,
                    reason = reason
                )
            } catch (t: Throwable) {
                QueryPlanAuditItem(
                    code = code,
                    title = title,
                    indexName = expectedIndex,
                    sql = sql,
                    planDetails = emptyList(),
                    selectedIndex = null,
                    hasTempBTree = false,
                    status = "BLOCKED",
                    reason = "Gagal menjalankan EXPLAIN QUERY PLAN (${t.message ?: t::class.java.simpleName})."
                )
            }
        }
    }

    private fun formatThrowableError(prefix: String, throwable: Throwable): String {
        val detail = throwable.message?.trim().orEmpty()
        val typeName = throwable::class.java.simpleName.ifBlank { "Throwable" }
        return if (detail.isNotEmpty()) {
            "$prefix ($typeName: $detail)"
        } else {
            "$prefix ($typeName)"
        }
    }
}

internal class SqliteDiagnosticsViewModel(
    private val databaseProvider: () -> RoomDatabase?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null }
) : ViewModel() {

    private val _uiState = MutableStateFlow(SqliteDiagnosticsUiState())
    val uiState: StateFlow<SqliteDiagnosticsUiState> = _uiState.asStateFlow()

    private var activeCheckJob: Job? = null

    init {
        ensureInitialCheck()
    }

    fun ensureInitialCheck() {
        if (_uiState.value.status == SqliteDiagnosticStatus.IDLE && activeCheckJob == null) {
            runCheck()
        }
    }

    fun runCheck() {
        if (activeCheckJob?.isActive == true) {
            return
        }

        _uiState.update { current ->
            current.copy(
                status = SqliteDiagnosticStatus.CHECKING,
                errorMessage = null
            )
        }

        activeCheckJob = viewModelScope.launch {
            val result = try {
                withContext(ioDispatcher) {
                    ActiveRoomSqliteDiagnostics.inspect(
                        databaseProvider = databaseProvider,
                        databaseOperationCoordinator = databaseOperationCoordinatorProvider()
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                SqliteInspectionResult.Failed(
                    errorMessage = "Terjadi kesalahan saat membaca versi SQLite (${t.message ?: t::class.java.simpleName})."
                )
            }

            _uiState.update { current ->
                when (result) {
                    is SqliteInspectionResult.Success -> current.copy(
                        status = SqliteDiagnosticStatus.SUCCESS,
                        sqliteVersion = result.sqliteVersion,
                        errorMessage = null,
                        databaseName = result.databaseName,
                        isConnectionOpen = result.isOpen,
                        isReadOnlyConnection = result.isReadOnly,
                        checkCount = current.checkCount + 1,
                        queryPlanAudits = result.queryPlanAudits
                    )

                    is SqliteInspectionResult.Failed -> current.copy(
                        status = SqliteDiagnosticStatus.FAILED,
                        sqliteVersion = null,
                        errorMessage = result.errorMessage,
                        databaseName = result.databaseName,
                        isConnectionOpen = result.isOpen,
                        isReadOnlyConnection = result.isReadOnly,
                        checkCount = current.checkCount + 1,
                        queryPlanAudits = result.queryPlanAudits
                    )
                }
            }
        }
    }

    class Factory(
        private val databaseProvider: () -> RoomDatabase?,
        private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        private val databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SqliteDiagnosticsViewModel(
                databaseProvider = databaseProvider,
                ioDispatcher = ioDispatcher,
                databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider
            ) as T
        }
    }
}

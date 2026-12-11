package com.nizamkhadijah.laundrymanagement.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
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

internal data class SqliteDiagnosticsUiState(
    val status: SqliteDiagnosticStatus = SqliteDiagnosticStatus.IDLE,
    val sqliteVersion: String? = null,
    val errorMessage: String? = null,
    val databaseName: String? = null,
    val isConnectionOpen: Boolean? = null,
    val isReadOnlyConnection: Boolean? = null,
    val checkCount: Int = 0
)

internal sealed interface SqliteInspectionResult {
    data class Success(
        val sqliteVersion: String,
        val databaseName: String?,
        val isOpen: Boolean,
        val isReadOnly: Boolean
    ) : SqliteInspectionResult

    data class Failed(
        val errorMessage: String,
        val databaseName: String? = null,
        val isOpen: Boolean? = null,
        val isReadOnly: Boolean? = null
    ) : SqliteInspectionResult
}

internal object ActiveRoomSqliteDiagnostics {
    const val SQLITE_VERSION_QUERY = "SELECT sqlite_version();"

    fun inspect(databaseProvider: () -> RoomDatabase?): SqliteInspectionResult {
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

        return try {
            db.query(SQLITE_VERSION_QUERY).use { cursor ->
                if (!cursor.moveToFirst()) {
                    return@use SqliteInspectionResult.Failed(
                        errorMessage = "Query SQLite tidak mengembalikan baris.",
                        databaseName = databaseName,
                        isOpen = true,
                        isReadOnly = isReadOnly
                    )
                }

                val rawVersion = if (cursor.isNull(0)) null else cursor.getString(0)
                val normalizedVersion = rawVersion?.trim().orEmpty()
                if (normalizedVersion.isEmpty()) {
                    return@use SqliteInspectionResult.Failed(
                        errorMessage = "Nilai versi SQLite kosong atau null.",
                        databaseName = databaseName,
                        isOpen = true,
                        isReadOnly = isReadOnly
                    )
                }

                SqliteInspectionResult.Success(
                    sqliteVersion = normalizedVersion,
                    databaseName = databaseName,
                    isOpen = true,
                    isReadOnly = isReadOnly == true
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
                isReadOnly = isReadOnly
            )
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
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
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
                    ActiveRoomSqliteDiagnostics.inspect(databaseProvider)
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
                        checkCount = current.checkCount + 1
                    )

                    is SqliteInspectionResult.Failed -> current.copy(
                        status = SqliteDiagnosticStatus.FAILED,
                        sqliteVersion = null,
                        errorMessage = result.errorMessage,
                        databaseName = result.databaseName,
                        isConnectionOpen = result.isOpen,
                        isReadOnlyConnection = result.isReadOnly,
                        checkCount = current.checkCount + 1
                    )
                }
            }
        }
    }

    class Factory(
        private val databaseProvider: () -> RoomDatabase?,
        private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SqliteDiagnosticsViewModel(
                databaseProvider = databaseProvider,
                ioDispatcher = ioDispatcher
            ) as T
        }
    }
}

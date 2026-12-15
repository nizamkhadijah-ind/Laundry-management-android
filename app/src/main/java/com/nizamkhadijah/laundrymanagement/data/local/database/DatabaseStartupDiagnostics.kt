package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Safe startup diagnostics for Room initialization, migration, schema validation,
 * constraint callback verification, and startup status queries.
 *
 * Security rule: Never log PINs, passwords, auth hashes/salts, tokens, customer PII,
 * or transaction contents.
 */
internal object DatabaseStartupDiagnostics {

    const val TAG = "ZamiraDatabaseStartup"
    const val TARGET_DATABASE_VERSION = 13

    enum class Stage {
        DATABASE_INITIALIZATION,
        DATABASE_OPEN,
        MIGRATION,
        ROOM_SCHEMA_VALIDATION,
        DATABASE_CALLBACK,
        STARTUP_QUERY,
        STARTUP_STATUS_RESULT
    }

    private val lock = Any()
    private var lastKnownDbVersion: Int? = null
    private var activeMigrationPair: Pair<Int, Int>? = null
    private var failedMigrationPair: Pair<Int, Int>? = null
    private var migrationFailedInAttempt: Boolean = false
    private var callbackFailedInAttempt: Boolean = false
    private var openCompletedInAttempt: Boolean = false
    private var startupQueryStartedInAttempt: Boolean = false
    private val loggedFailuresInAttempt: MutableSet<Throwable> =
        Collections.newSetFromMap(IdentityHashMap())
    private val attemptSequence = AtomicInteger(0)
    private val activeAttemptId = AtomicInteger(0)
    private val lastFailureStageRef = AtomicReference<Stage?>(null)

    fun beginStartupAttempt() {
        val nextId = attemptSequence.incrementAndGet()
        synchronized(lock) {
            activeAttemptId.set(nextId)
            activeMigrationPair = null
            failedMigrationPair = null
            migrationFailedInAttempt = false
            callbackFailedInAttempt = false
            openCompletedInAttempt = false
            startupQueryStartedInAttempt = false
            loggedFailuresInAttempt.clear()
            lastFailureStageRef.set(null)
        }
    }

    fun markStartupQueryStarted() {
        synchronized(lock) {
            startupQueryStartedInAttempt = true
        }
    }

    fun logInitializationStart(context: Context, databaseName: String) {
        val dbInfo = inspectDatabaseFileMetadata(context, databaseName)
        logInfo(
            stage = Stage.DATABASE_INITIALIZATION,
            message = "action=getInstance_start dbName=$databaseName targetVersion=$TARGET_DATABASE_VERSION $dbInfo"
        )
    }

    fun logInitializationComplete(databaseName: String, reusedExistingInstance: Boolean) {
        logInfo(
            stage = Stage.DATABASE_INITIALIZATION,
            message = "action=getInstance_ready dbName=$databaseName targetVersion=$TARGET_DATABASE_VERSION reusedInstance=$reusedExistingInstance"
        )
    }

    fun logContainerInitStart() {
        logInfo(
            stage = Stage.DATABASE_INITIALIZATION,
            message = "action=appContainer_database_init_start targetVersion=$TARGET_DATABASE_VERSION"
        )
    }

    fun logContainerInitReady() {
        logInfo(
            stage = Stage.DATABASE_INITIALIZATION,
            message = "action=appContainer_database_init_ready targetVersion=$TARGET_DATABASE_VERSION"
        )
    }

    fun logMigrationStart(fromVersion: Int, toVersion: Int, db: SupportSQLiteDatabase) {
        synchronized(lock) {
            lastKnownDbVersion = fromVersion
            activeMigrationPair = fromVersion to toVersion
        }
        val dbVersion = runCatching { db.version }.getOrNull() ?: fromVersion
        logInfo(
            stage = Stage.MIGRATION,
            message = "action=start fromVersion=$fromVersion toVersion=$toVersion sqliteUserVersion=$dbVersion inTransaction=${safeInTransaction(db)}"
        )
    }

    fun logMigrationSuccess(fromVersion: Int, toVersion: Int, db: SupportSQLiteDatabase) {
        synchronized(lock) {
            lastKnownDbVersion = toVersion
            activeMigrationPair = null
        }
        val fkEnabled = safeIsForeignKeysEnabled(db)
        logInfo(
            stage = Stage.MIGRATION,
            message = "action=success fromVersion=$fromVersion toVersion=$toVersion foreignKeysEnabled=$fkEnabled"
        )
    }

    fun logMigrationFailure(fromVersion: Int, toVersion: Int, db: SupportSQLiteDatabase, throwable: Throwable) {
        synchronized(lock) {
            lastKnownDbVersion = fromVersion
            activeMigrationPair = null
            failedMigrationPair = fromVersion to toVersion
            migrationFailedInAttempt = true
        }
        val sqliteVersion = runCatching { db.version }.getOrNull() ?: fromVersion
        logFailure(
            stage = Stage.MIGRATION,
            throwable = throwable,
            safeDbVersion = sqliteVersion,
            extraContext = "fromVersion=$fromVersion toVersion=$toVersion targetVersion=$TARGET_DATABASE_VERSION"
        )
    }

    fun logDatabaseOpenAndSchemaValidation(db: SupportSQLiteDatabase, expectedVersion: Int) {
        val dbVersion = runCatching { db.version }.getOrNull()
        val isReadOnly = runCatching { db.isReadOnly }.getOrNull()
        val fkEnabled = safeIsForeignKeysEnabled(db)
        val masterHash = safeReadRoomMasterIdentityHash(db)
        synchronized(lock) {
            if (dbVersion != null) {
                lastKnownDbVersion = dbVersion
            }
            openCompletedInAttempt = true
        }
        logInfo(
            stage = Stage.DATABASE_OPEN,
            message = "action=opened dbVersion=${dbVersion ?: "unknown"} expectedVersion=$expectedVersion isReadOnly=${isReadOnly ?: "unknown"} inTransaction=${safeInTransaction(db)} foreignKeysEnabled=$fkEnabled roomIdentityHash=${masterHash ?: "absent"}"
        )
        logInfo(
            stage = Stage.ROOM_SCHEMA_VALIDATION,
            message = "status=passed validatedVersion=${dbVersion ?: "unknown"} expectedVersion=$expectedVersion roomIdentityHash=${masterHash ?: "absent"}"
        )
    }

    fun logDestructiveMigrationInvoked(db: SupportSQLiteDatabase) {
        val dbVersion = runCatching { db.version }.getOrNull()
        logWarn(
            stage = Stage.DATABASE_OPEN,
            message = "action=onDestructiveMigration_invoked dbVersion=${dbVersion ?: "unknown"}"
        )
    }

    fun logCallbackStart(event: String, db: SupportSQLiteDatabase) {
        val dbVersion = runCatching { db.version }.getOrNull()
        val isReadOnly = runCatching { db.isReadOnly }.getOrNull()
        logInfo(
            stage = Stage.DATABASE_CALLBACK,
            message = "event=$event action=start dbVersion=${dbVersion ?: "unknown"} isReadOnly=${isReadOnly ?: "unknown"} inTransaction=${safeInTransaction(db)}"
        )
    }

    fun logCallbackSuccess(
        event: String,
        db: SupportSQLiteDatabase,
        partialIndexCount: Int,
        triggerCount: Int
    ) {
        val dbVersion = runCatching { db.version }.getOrNull()
        val fkEnabled = safeIsForeignKeysEnabled(db)
        logInfo(
            stage = Stage.DATABASE_CALLBACK,
            message = "event=$event action=success dbVersion=${dbVersion ?: "unknown"} foreignKeysEnabled=$fkEnabled partialIndexesVerified=$partialIndexCount triggersVerified=$triggerCount"
        )
    }

    fun logCallbackFailure(event: String, db: SupportSQLiteDatabase, throwable: Throwable) {
        synchronized(lock) {
            callbackFailedInAttempt = true
        }
        val dbVersion = runCatching { db.version }.getOrNull()
        logFailure(
            stage = Stage.DATABASE_CALLBACK,
            throwable = throwable,
            safeDbVersion = dbVersion,
            extraContext = "event=$event isReadOnly=${runCatching { db.isReadOnly }.getOrNull() ?: "unknown"}"
        )
    }

    fun logStartupQueryStart(safeDbVersion: Int?) {
        logInfo(
            stage = Stage.STARTUP_QUERY,
            message = "action=checkStartupStatus_start dbVersion=${safeDbVersion ?: lastKnownVersionOrUnknown()}"
        )
    }

    fun logStartupQueryResult(
        outcome: String,
        hasPrimaryBusiness: Boolean,
        hasActiveOwner: Boolean,
        safeDbVersion: Int?
    ) {
        logInfo(
            stage = Stage.STARTUP_QUERY,
            message = "action=checkStartupStatus_success outcome=$outcome hasPrimaryBusiness=$hasPrimaryBusiness hasActiveOwner=$hasActiveOwner dbVersion=${safeDbVersion ?: lastKnownVersionOrUnknown()}"
        )
    }

    fun logStartupStatusResult(
        result: String,
        errorStage: Stage? = null,
        errorClass: String? = null
    ) {
        val extra = buildString {
            append("result=$result")
            if (errorStage != null) append(" failedStage=${errorStage.name}")
            if (errorClass != null) append(" errorClass=$errorClass")
        }
        logInfo(stage = Stage.STARTUP_STATUS_RESULT, message = extra)
    }

    fun classifyOpenOrQueryFailure(throwable: Throwable): Stage {
        synchronized(lock) {
            if (migrationFailedInAttempt) return Stage.MIGRATION
            if (callbackFailedInAttempt) return Stage.DATABASE_CALLBACK
        }
        val fullText = buildCauseChain(throwable) + " " + sanitizeText(throwable.message)
        if (
            fullText.contains("Room cannot verify the data integrity", ignoreCase = true) ||
            fullText.contains("Migration didn't properly handle", ignoreCase = true) ||
            fullText.contains("Pre-packaged database has an invalid schema", ignoreCase = true)
        ) {
            return Stage.ROOM_SCHEMA_VALIDATION
        }
        if (
            fullText.contains("A migration from", ignoreCase = true) ||
            fullText.contains("DEC-154:", ignoreCase = true) ||
            fullText.contains("preflight", ignoreCase = true) ||
            fullText.contains("migrasi", ignoreCase = true)
        ) {
            return Stage.MIGRATION
        }
        if (
            fullText.contains("Canonical constraint trigger verification failed", ignoreCase = true) ||
            fullText.contains("Canonical partial index verification failed", ignoreCase = true)
        ) {
            return Stage.DATABASE_CALLBACK
        }
        synchronized(lock) {
            if (startupQueryStartedInAttempt) return Stage.STARTUP_QUERY
            if (!openCompletedInAttempt) return Stage.DATABASE_OPEN
        }
        return Stage.STARTUP_QUERY
    }

    fun resolveLastKnownFailureStage(): Stage? = lastFailureStageRef.get()

    fun resolveSafeDbVersion(database: AppDatabase? = null): Int? {
        if (database != null && database.isOpen) {
            val openVersion = runCatching { database.openHelper.writableDatabase.version }.getOrNull()
            if (openVersion != null) {
                synchronized(lock) { lastKnownDbVersion = openVersion }
                return openVersion
            }
        }
        return synchronized(lock) { lastKnownDbVersion }
    }

    fun logFailureIfNeeded(
        stage: Stage,
        throwable: Throwable,
        safeDbVersion: Int? = null,
        extraContext: String? = null
    ) {
        val alreadyLogged = synchronized(lock) {
            loggedFailuresInAttempt.contains(throwable)
        }
        if (alreadyLogged) {
            val migrationInfo = synchronized(lock) { failedMigrationPair }
            val suffix = migrationInfo?.let { " migration=${it.first}->${it.second}" }.orEmpty()
            logError(
                stage = Stage.STARTUP_QUERY,
                message = "action=propagated_failure originalStage=${stage.name} exceptionClass=${throwable::class.java.name} dbVersion=${safeDbVersion ?: lastKnownVersionOrUnknown()}$suffix"
            )
            return
        }
        logFailure(stage, throwable, safeDbVersion, extraContext)
    }

    fun logFailure(
        stage: Stage,
        throwable: Throwable,
        safeDbVersion: Int? = null,
        extraContext: String? = null
    ) {
        synchronized(lock) {
            loggedFailuresInAttempt.add(throwable)
            lastFailureStageRef.set(stage)
        }
        val versionText = safeDbVersion ?: synchronized(lock) { lastKnownDbVersion } ?: "unknown"
        val migrationPair = synchronized(lock) { failedMigrationPair ?: activeMigrationPair }
        val sanitizedMessage = sanitizeText(throwable.message)
        val causeChain = buildCauseChain(throwable)
        val stackTrace = sanitizeText(Log.getStackTraceString(throwable))

        val payload = buildString {
            append("[STAGE=${stage.name}] ")
            append("status=FAILED ")
            append("dbVersion=$versionText ")
            append("targetVersion=$TARGET_DATABASE_VERSION ")
            if (migrationPair != null) {
                append("migration=${migrationPair.first}->${migrationPair.second} ")
            }
            append("exceptionClass=${throwable::class.java.name} ")
            append("message=\"$sanitizedMessage\" ")
            append("causeChain=\"$causeChain\"")
            if (!extraContext.isNullOrBlank()) {
                append(" context=\"${sanitizeText(extraContext)}\"")
            }
            if (stackTrace.isNotBlank()) {
                append("\nstackTrace:\n")
                append(stackTrace)
            }
        }
        runCatching { Log.e(TAG, payload) }
    }

    internal fun inspectDatabaseFileMetadata(context: Context, databaseName: String): String {
        val dbFile = runCatching { context.getDatabasePath(databaseName) }.getOrNull()
            ?: return "dbFile=unavailable"
        val exists = dbFile.exists()
        val sizeBytes = if (exists) dbFile.length() else 0L
        val walExists = File("${dbFile.absolutePath}-wal").exists()
        val shmExists = File("${dbFile.absolutePath}-shm").exists()
        val preOpenVersion = if (exists && sizeBytes > 0L) {
            readSqliteUserVersionReadOnly(dbFile)
        } else {
            null
        }
        if (preOpenVersion != null) {
            synchronized(lock) { lastKnownDbVersion = preOpenVersion }
        }
        return "dbFileExists=$exists dbSizeBytes=$sizeBytes preOpenUserVersion=${preOpenVersion ?: "unknown"} walExists=$walExists shmExists=$shmExists"
    }

    private fun readSqliteUserVersionReadOnly(dbFile: File): Int? {
        return runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { roDb ->
                roDb.version
            }
        }.getOrNull()
    }

    internal fun buildCauseChain(throwable: Throwable): String {
        val parts = mutableListOf<String>()
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && visited.add(current) && depth < 16) {
            val msg = sanitizeText(current.message)
            parts += "[$depth] ${current::class.java.name}: $msg"
            current = current.cause
            depth++
        }
        return parts.joinToString(" -> ")
    }

    internal fun sanitizeText(raw: String?): String {
        if (raw.isNullOrBlank()) return "<empty>"
        var sanitized = raw
        // Redact SQL VALUES(...) payloads in SQLite exceptions so user PII/transactions/hashes never leak.
        sanitized = SQL_VALUES_REGEX.replace(sanitized, "VALUES(<REDACTED>)")
        // Redact key=value / key: value secrets, PINs, hashes, salts, tokens, PII fields.
        sanitized = SENSITIVE_KV_REGEX.replace(sanitized) { match ->
            "${match.groupValues[1]}=<REDACTED>"
        }
        // Redact quoted 64-char hex digests if any slipped into error messages.
        sanitized = HEX_64_REGEX.replace(sanitized, "<HEX64_REDACTED>")
        return sanitized
    }

    private fun safeInTransaction(db: SupportSQLiteDatabase): String {
        return runCatching { db.inTransaction().toString() }.getOrDefault("unknown")
    }

    private fun safeIsForeignKeysEnabled(db: SupportSQLiteDatabase): String {
        return runCatching {
            db.query("PRAGMA foreign_keys").use { cursor ->
                if (cursor.moveToFirst()) (cursor.getInt(0) == 1).toString() else "unknown"
            }
        }.getOrDefault("unknown")
    }

    private fun safeReadRoomMasterIdentityHash(db: SupportSQLiteDatabase): String? {
        return runCatching {
            val hasTable = db.query(
                "SELECT 1 FROM `sqlite_master` WHERE `type` = 'table' AND `name` = 'room_master_table' LIMIT 1"
            ).use { cursor -> cursor.moveToFirst() }
            if (!hasTable) return@runCatching null
            db.query("SELECT `identity_hash` FROM `room_master_table` WHERE `id` = 42 LIMIT 1").use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun lastKnownVersionOrUnknown(): String {
        return synchronized(lock) { lastKnownDbVersion?.toString() ?: "unknown" }
    }

    private fun logInfo(stage: Stage, message: String) {
        runCatching { Log.i(TAG, "[STAGE=${stage.name}] ${sanitizeText(message)}") }
    }

    private fun logWarn(stage: Stage, message: String) {
        runCatching { Log.w(TAG, "[STAGE=${stage.name}] ${sanitizeText(message)}") }
    }

    private fun logError(stage: Stage, message: String) {
        runCatching { Log.e(TAG, "[STAGE=${stage.name}] ${sanitizeText(message)}") }
    }

    private val SQL_VALUES_REGEX = Regex("(?is)VALUES\\s*\\([^)]*\\)")
    private val SENSITIVE_KV_REGEX = Regex(
        "(?i)\\b(pin_hash|pin_salt|pin|password|passcode|token|auth_token|bearer|secret|signature_payload|owner_phone|phone|normalized_phone|address|business_address|display_name|owner_name|business_name)\\b\\s*[:=]\\s*([^\\s,;]+)"
    )
    private val HEX_64_REGEX = Regex("\\b[0-9a-fA-F]{64}\\b")
}

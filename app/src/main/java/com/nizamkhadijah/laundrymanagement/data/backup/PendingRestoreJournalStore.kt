package com.nizamkhadijah.laundrymanagement.data.backup

import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec.Companion.toLowerHex
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreJournalReadResult
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONTokener

interface JournalFileOps {
    fun syncOutput(out: FileOutputStream)
    fun atomicMove(source: File, target: File)
    fun copyFileSynced(source: File, target: File)
    fun deleteFile(file: File): Boolean = file.delete()
}

class DefaultJournalFileOps : JournalFileOps {
    override fun syncOutput(out: FileOutputStream) {
        out.fd.sync()
    }

    override fun atomicMove(source: File, target: File) {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
        )
    }

    override fun copyFileSynced(source: File, target: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        FileInputStream(source).use { input ->
            FileOutputStream(target).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) {
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        copied += read.toLong()
                    }
                }
                output.flush()
                syncOutput(output)
            }
        }
        val expectedHash = digest.digest().toLowerHex()
        val actualHash = sha256File(target)
        if (copied != source.length() || expectedHash != actualHash) {
            throw IOException("Verifikasi salin file jurnal gagal untuk ${target.name}.")
        }
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toLowerHex()
    }
}

/**
 * Room-independent, DataStore-independent durable workspace store under `<filesDir>/zamira_restore_workspace/`.
 *
 * Writes `journal.json` inside an integrity-checked SHA-256 envelope using temp file + `fd.sync()` +
 * `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`. If `ATOMIC_MOVE` is unsupported, uses a verified
 * backup-generation fallback (`journal.bak.json` + `.journal.promote.guard`) so any write or `fd.sync()`
 * failure preserves the immediate predecessor journal without allowing stale backups to resurrect
 * over terminal states or failing silently during `clearJournal()`.
 * Never persists passwords, encryption keys, or SAF URIs.
 */
class PendingRestoreJournalStore(
    val workspaceDir: File,
    private val fileOps: JournalFileOps = DefaultJournalFileOps()
) {
    val candidatesDir: File = File(workspaceDir, CANDIDATES_DIR_NAME)
    val rollbackRootDir: File = File(workspaceDir, ROLLBACK_DIR_NAME)
    val journalFile: File = File(workspaceDir, JOURNAL_FILE_NAME)
    val backupJournalFile: File = File(workspaceDir, JOURNAL_BACKUP_FILE_NAME)
    val promoteGuardFile: File = File(workspaceDir, JOURNAL_PROMOTE_GUARD_FILE_NAME)
    val lastResultFile: File = File(workspaceDir, LAST_RESULT_FILE_NAME)

    /**
     * Classifies persisted journal state explicitly into [RestoreJournalReadResult.Absent],
     * [RestoreJournalReadResult.Valid], or [RestoreJournalReadResult.Corrupt].
     *
     * Rules:
     * - Valid terminal primary (`COMMITTED` / `ROLLED_BACK`) ALWAYS takes priority over a stale
     *   non-terminal backup (`journal.bak.json`), unless both are conflicting terminal states.
     * - Corrupt or missing primary NEVER automatically resurrects `journal.bak.json` unless a
     *   verified in-flight promotion guard matches `journal.bak.json` AND does not contradict
     *   any terminal `last_result.json`.
     * - Ambiguous or inconsistent combinations fail closed as [RestoreJournalReadResult.Corrupt]
     *   and preserve all journal files untouched.
     */
    fun readJournalClassified(): RestoreJournalReadResult {
        val primaryExists = journalFile.exists()
        val backupExists = backupJournalFile.exists()

        if (!primaryExists && !backupExists) {
            return RestoreJournalReadResult.Absent
        }

        if (primaryExists) {
            when (val primaryCheck = inspectJournalFile(journalFile)) {
                is FileParseResult.Valid -> {
                    val primary = primaryCheck.journal
                    if (!backupExists) {
                        return RestoreJournalReadResult.Valid(
                            journal = primary,
                            recoveredFromBackup = false
                        )
                    }
                    return when (val backupCheck = inspectJournalFile(backupJournalFile)) {
                        is FileParseResult.Invalid -> RestoreJournalReadResult.Valid(
                            journal = primary,
                            recoveredFromBackup = false
                        )
                        is FileParseResult.Valid -> classifyValidPrimaryAndValidBackup(
                            primary = primary,
                            backup = backupCheck.journal
                        )
                    }
                }
                is FileParseResult.Invalid -> {
                    if (!backupExists) {
                        return RestoreJournalReadResult.Corrupt(
                            reason = "Jurnal aktivasi restore rusak atau terpotong (${primaryCheck.reason}).",
                            corruptedPrimary = true,
                            corruptedBackup = false
                        )
                    }
                    return when (val backupCheck = inspectJournalFile(backupJournalFile)) {
                        is FileParseResult.Invalid -> RestoreJournalReadResult.Corrupt(
                            reason = "Jurnal utama (${primaryCheck.reason}) dan cadangan jurnal (${backupCheck.reason}) keduanya rusak.",
                            corruptedPrimary = true,
                            corruptedBackup = true
                        )
                        is FileParseResult.Valid -> evaluateBackupRecovery(
                            backup = backupCheck.journal,
                            primaryFailureReason = primaryCheck.reason,
                            corruptedPrimary = true
                        )
                    }
                }
            }
        }

        // Primary missing while backup exists: NEVER resurrect stale backup unless verified in-flight guard matches.
        return when (val backupCheck = inspectJournalFile(backupJournalFile)) {
            is FileParseResult.Invalid -> RestoreJournalReadResult.Corrupt(
                reason = "File cadangan jurnal restore rusak (${backupCheck.reason}).",
                corruptedPrimary = false,
                corruptedBackup = true
            )
            is FileParseResult.Valid -> evaluateBackupRecovery(
                backup = backupCheck.journal,
                primaryFailureReason = "file jurnal utama tidak ada",
                corruptedPrimary = false
            )
        }
    }

    /**
     * Legacy convenience returning [RestoreActivationJournal] only when [readJournalClassified]
     * succeeds as [RestoreJournalReadResult.Valid]. Production callers should prefer [readJournalClassified]
     * so corruption is never confused with absence.
     */
    fun readJournalOrNull(): RestoreActivationJournal? {
        return (readJournalClassified() as? RestoreJournalReadResult.Valid)?.journal
    }

    fun writeJournalAtomically(journal: RestoreActivationJournal) {
        ensureWorkspaceExists()
        val payloadJson = journal.toJsonString()
        val envelopeJson = encodeJournalEnvelope(payloadJson)
        val parent = journalFile.parentFile ?: workspaceDir
        val tempFile = File(parent, ".tmp.${JOURNAL_FILE_NAME}.${System.nanoTime()}")

        try {
            FileOutputStream(tempFile).use { out ->
                out.write(envelopeJson.toByteArray(Charsets.UTF_8))
                out.flush()
                fileOps.syncOutput(out)
            }
            val verifiedTemp = inspectJournalFile(tempFile)
            if (verifiedTemp !is FileParseResult.Valid || verifiedTemp.journal != journal) {
                throw IOException("Verifikasi pra-promosi jurnal sementara gagal.")
            }

            try {
                fileOps.atomicMove(tempFile, journalFile)
                syncDirectoryBestEffort(parent)
                deleteFileVerifiedIfExists(backupJournalFile)
                deleteFileVerifiedIfExists(promoteGuardFile)
            } catch (_: AtomicMoveNotSupportedException) {
                promoteJournalWithVerifiedBackupFallback(
                    tempFile = tempFile,
                    expectedJournal = journal,
                    parentDir = parent
                )
            }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    /**
     * Strictly removes `journal.bak.json` BEFORE `journal.json` and verifies filesystem absence after
     * every deletion. If removing `journal.bak.json` fails, aborts immediately leaving `journal.json`
     * intact and throws [IOException] so callers never assume cleanup succeeded.
     */
    fun clearJournal() {
        val backupPresent = backupJournalFile.exists()
        val primaryPresent = journalFile.exists()

        if (backupPresent) {
            val backupDeleted = fileOps.deleteFile(backupJournalFile)
            if (!backupDeleted || backupJournalFile.exists()) {
                throw IOException(
                    "Gagal menghapus file cadangan jurnal (${backupJournalFile.name}); jurnal utama dipertahankan untuk mencegah kebangkitan state usang."
                )
            }
        }

        // Extra defense-in-depth: confirm backup is absent on filesystem before deleting primary.
        if (backupJournalFile.exists()) {
            throw IOException("File cadangan jurnal (${backupJournalFile.name}) masih ada; penghapusan jurnal utama dibatalkan.")
        }

        if (primaryPresent || journalFile.exists()) {
            val primaryDeleted = fileOps.deleteFile(journalFile)
            if (!primaryDeleted || journalFile.exists()) {
                throw IOException("Gagal menghapus file jurnal utama (${journalFile.name}).")
            }
        }

        if (promoteGuardFile.exists()) {
            deleteFileVerifiedIfExists(promoteGuardFile)
        }

        workspaceDir.listFiles()?.forEach { file ->
            if (file.isFile && (
                    file.name.startsWith(".tmp.${JOURNAL_FILE_NAME}.") ||
                        file.name.startsWith(".tmp.${JOURNAL_BACKUP_FILE_NAME}.") ||
                        file.name.startsWith(".tmp.${JOURNAL_PROMOTE_GUARD_FILE_NAME}.")
                    )
            ) {
                fileOps.deleteFile(file)
            }
        }
        syncDirectoryBestEffort(workspaceDir)
    }

    fun readLastResultOrNull(): PostStartupRestoreOutcome? {
        if (!lastResultFile.isFile) return null
        return try {
            PostStartupRestoreOutcome.fromJsonString(lastResultFile.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    fun writeLastResultAtomically(outcome: PostStartupRestoreOutcome) {
        ensureWorkspaceExists()
        writeFileWithStrictSync(lastResultFile, outcome.toJsonString())
    }

    fun clearLastResult() {
        if (lastResultFile.exists()) {
            lastResultFile.delete()
        }
    }

    fun resolveInsideWorkspaceOrNull(relativePath: String): File? {
        if (relativePath.isBlank() ||
            relativePath.startsWith("/") ||
            relativePath.contains("..") ||
            relativePath.contains("\\")
        ) {
            return null
        }
        val canonicalWorkspace = workspaceDir.canonicalFile
        val resolved = File(canonicalWorkspace, relativePath).canonicalFile
        if (!resolved.path.startsWith("${canonicalWorkspace.path}${File.separator}")) {
            return null
        }
        return resolved
    }

    fun ensureWorkspaceExists() {
        if (!workspaceDir.exists() && !workspaceDir.mkdirs() && !workspaceDir.exists()) {
            throw IOException("Gagal menyiapkan workspace restore privat aplikasi.")
        }
    }

    private fun promoteJournalWithVerifiedBackupFallback(
        tempFile: File,
        expectedJournal: RestoreActivationJournal,
        parentDir: File
    ) {
        val primaryExists = journalFile.exists()
        val backupExists = backupJournalFile.exists()

        // 1. Protect valid predecessor into journal.bak.json + write verified promotion guard.
        if (primaryExists) {
            when (val existingCheck = inspectJournalFile(journalFile)) {
                is FileParseResult.Valid -> {
                    val bakTmp = File(parentDir, ".tmp.${JOURNAL_BACKUP_FILE_NAME}.${System.nanoTime()}")
                    try {
                        fileOps.copyFileSynced(journalFile, bakTmp)
                        val bakCheck = inspectJournalFile(bakTmp)
                        if (bakCheck !is FileParseResult.Valid || bakCheck.journal != existingCheck.journal) {
                            throw IOException("Verifikasi salinan cadangan jurnal sebelumnya gagal.")
                        }
                        fileOps.copyFileSynced(bakTmp, backupJournalFile)
                        val persistedBak = inspectJournalFile(backupJournalFile)
                        if (persistedBak !is FileParseResult.Valid || persistedBak.journal != existingCheck.journal) {
                            throw IOException("Verifikasi file journal.bak.json sebelum pembaruan gagal.")
                        }
                        writePromoteGuard(existingCheck.journal, expectedJournal)
                    } finally {
                        if (bakTmp.exists()) bakTmp.delete()
                    }
                }
                is FileParseResult.Invalid -> {
                    // Only allow self-healing a corrupt primary if it matches an explicit verified promotion backup!
                    val verifiedRecovery = backupExists &&
                        inspectJournalFile(backupJournalFile).let { bak ->
                            bak is FileParseResult.Valid &&
                                bak.journal == expectedJournal &&
                                isGuardMatchingBackup(bak.journal)
                        }
                    if (!verifiedRecovery) {
                        throw IOException("Menolak menimpa jurnal yang sudah rusak (${existingCheck.reason}).")
                    }
                }
            }
        } else if (backupExists) {
            // Do not allow an unguarded orphan backup to linger beside a fresh write.
            val bakCheck = inspectJournalFile(backupJournalFile)
            val verifiedRecovery = bakCheck is FileParseResult.Valid &&
                bakCheck.journal == expectedJournal &&
                isGuardMatchingBackup(bakCheck.journal)
            if (!verifiedRecovery) {
                throw IOException("Cadangan jurnal usang ditemukan tanpa jurnal utama; menolak menulis di atas state ambigu.")
            }
        }

        // 2. Write & sync the new verified temp file over journal.json WITHOUT claiming atomic move.
        fileOps.copyFileSynced(tempFile, journalFile)
        val postWriteCheck = inspectJournalFile(journalFile)
        if (postWriteCheck !is FileParseResult.Valid || postWriteCheck.journal != expectedJournal) {
            throw IOException("Verifikasi baca-ulang jurnal setelah fallback non-atomic gagal.")
        }
        syncDirectoryBestEffort(parentDir)

        // 3. Remove generation backup & guard ONLY AFTER new primary journal is synced & verified.
        // Never ignore deletion failure.
        deleteFileVerifiedIfExists(backupJournalFile)
        deleteFileVerifiedIfExists(promoteGuardFile)
        syncDirectoryBestEffort(parentDir)
    }

    private fun classifyValidPrimaryAndValidBackup(
        primary: RestoreActivationJournal,
        backup: RestoreActivationJournal
    ): RestoreJournalReadResult {
        val primaryTerminal = isTerminalState(primary.state)
        val backupTerminal = isTerminalState(backup.state)

        // Rule A: Valid terminal primary ALWAYS beats stale non-terminal backup.
        if (primaryTerminal) {
            if (backupTerminal &&
                backup.restoreId == primary.restoreId &&
                backup.state != primary.state
            ) {
                return RestoreJournalReadResult.Corrupt(
                    reason = "Kombinasi state terminal jurnal bertentangan antara ${primary.state} dan ${backup.state}.",
                    corruptedPrimary = true,
                    corruptedBackup = true
                )
            }
            return RestoreJournalReadResult.Valid(
                journal = primary,
                recoveredFromBackup = false
            )
        }

        // Rule B: Non-terminal primary CANNOT override a terminal backup (impossible state regression).
        if (backupTerminal &&
            (backup.restoreId == primary.restoreId || backup.updatedAtUtcMillis >= primary.updatedAtUtcMillis)
        ) {
            return RestoreJournalReadResult.Corrupt(
                reason = "Kombinasi state ambigu: jurnal utama non-terminal (${primary.state}) ditemukan bersama cadangan terminal (${backup.state}).",
                corruptedPrimary = true,
                corruptedBackup = false
            )
        }

        // Rule C: Two valid non-terminal journals for different restoreIds is ambiguous.
        if (backup.restoreId != primary.restoreId) {
            return RestoreJournalReadResult.Corrupt(
                reason = "Kombinasi jurnal ambigu dari restoreId berbeda (${primary.restoreId} vs ${backup.restoreId}).",
                corruptedPrimary = true,
                corruptedBackup = false
            )
        }

        // Rule D: Within same restoreId, primary must not regress relative to backup.
        if (stateRank(primary.state) < stateRank(backup.state) ||
            primary.updatedAtUtcMillis < backup.updatedAtUtcMillis
        ) {
            return RestoreJournalReadResult.Corrupt(
                reason = "Jurnal utama (${primary.state}) lebih lama daripada cadangan (${backup.state}).",
                corruptedPrimary = true,
                corruptedBackup = false
            )
        }

        return RestoreJournalReadResult.Valid(
            journal = primary,
            recoveredFromBackup = false
        )
    }

    private fun evaluateBackupRecovery(
        backup: RestoreActivationJournal,
        primaryFailureReason: String,
        corruptedPrimary: Boolean
    ): RestoreJournalReadResult {
        val lastResult = readLastResultOrNull()
        val contradictsTerminalOutcome = !isTerminalState(backup.state) &&
            lastResult != null &&
            lastResult.restoreId == backup.restoreId &&
            (lastResult.status == com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcomeStatus.SUCCEEDED ||
                lastResult.status == com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcomeStatus.ROLLED_BACK)

        if (contradictsTerminalOutcome) {
            return RestoreJournalReadResult.Corrupt(
                reason = "Jurnal utama rusak ($primaryFailureReason) dan cadangan jurnal (${backup.state}) bertentangan dengan hasil terminal ${lastResult?.status}.",
                corruptedPrimary = corruptedPrimary,
                corruptedBackup = false
            )
        }

        // Do NOT automatically pick journal.bak.json just because journal.json failed to read:
        // require an explicit verified in-flight non-atomic promotion guard matching backup!
        if (!isGuardMatchingBackup(backup)) {
            return RestoreJournalReadResult.Corrupt(
                reason = "Jurnal aktivasi restore bermasalah ($primaryFailureReason) dan cadangan jurnal tidak memiliki guard transisi terverifikasi; pemulihan diblokir secara aman.",
                corruptedPrimary = corruptedPrimary,
                corruptedBackup = false
            )
        }

        return RestoreJournalReadResult.Valid(
            journal = backup,
            recoveredFromBackup = true
        )
    }

    private fun writePromoteGuard(
        previous: RestoreActivationJournal,
        next: RestoreActivationJournal
    ) {
        val guardJson = JSONObject().apply {
            put("guardVersion", 1)
            put("backupRestoreId", previous.restoreId)
            put("backupState", previous.state.name)
            put("backupUpdatedAtUtcMillis", previous.updatedAtUtcMillis)
            put("backupFileSha256", sha256FileHex(backupJournalFile))
            put("targetRestoreId", next.restoreId)
            put("targetState", next.state.name)
        }.toString(2)
        writeFileWithStrictSync(promoteGuardFile, guardJson)
    }

    private fun isGuardMatchingBackup(backup: RestoreActivationJournal): Boolean {
        if (!promoteGuardFile.isFile || !backupJournalFile.isFile) return false
        return try {
            val trimmed = promoteGuardFile.readText(Charsets.UTF_8).trim()
            val tokener = JSONTokener(trimmed)
            val obj = tokener.nextValue() as? JSONObject ?: return false
            if (tokener.more()) return false
            if (obj.optInt("guardVersion", -1) != 1) return false
            if (obj.optString("backupRestoreId", "") != backup.restoreId) return false
            if (obj.optString("backupState", "") != backup.state.name) return false
            if (obj.optLong("backupUpdatedAtUtcMillis", Long.MIN_VALUE) != backup.updatedAtUtcMillis) return false
            val expectedSha = obj.optString("backupFileSha256", "")
            expectedSha.isNotBlank() && expectedSha == sha256FileHex(backupJournalFile)
        } catch (_: Throwable) {
            false
        }
    }

    private fun deleteFileVerifiedIfExists(file: File) {
        if (!file.exists()) return
        val deleted = fileOps.deleteFile(file)
        if (!deleted || file.exists()) {
            throw IOException("Gagal menghapus file '${file.name}' secara terverifikasi dari filesystem.")
        }
    }

    private fun isTerminalState(state: com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState): Boolean {
        return state == com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.COMMITTED ||
            state == com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.ROLLED_BACK
    }

    private fun stateRank(state: com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState): Int = when (state) {
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.STAGED_AWAITING_COLD_START -> 0
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK -> 1
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.ACTIVE_BACKED_UP -> 2
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.ACTIVATING_STAGED_DATA -> 3
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK -> 4
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.ROLLING_BACK -> 5
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.COMMITTED,
        com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState.ROLLED_BACK -> 6
    }

    private fun writeFileWithStrictSync(targetFile: File, content: String) {
        val parent = targetFile.parentFile ?: workspaceDir
        if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
            throw IOException("Gagal menyiapkan direktori jurnal restore.")
        }
        val tempFile = File(parent, ".tmp.${targetFile.name}.${System.nanoTime()}")
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                fileOps.syncOutput(out)
            }
            try {
                fileOps.atomicMove(tempFile, targetFile)
            } catch (_: AtomicMoveNotSupportedException) {
                fileOps.copyFileSynced(tempFile, targetFile)
            }
            syncDirectoryBestEffort(parent)
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun syncDirectoryBestEffort(dir: File) {
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { channel ->
                channel.force(true)
            }
        } catch (_: Throwable) {
            // Directory fsync may throw AccessDeniedException or UnsupportedOperationException on some filesystems
        }
    }

    private sealed interface FileParseResult {
        data class Valid(val journal: RestoreActivationJournal) : FileParseResult
        data class Invalid(val reason: String) : FileParseResult
    }

    private fun inspectJournalFile(file: File): FileParseResult {
        if (!file.isFile) {
            return FileParseResult.Invalid("file tidak ditemukan")
        }
        return try {
            val raw = file.readText(Charsets.UTF_8)
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{") || !trimmed.endsWith("}")) {
                return FileParseResult.Invalid("struktur JSON tidak lengkap atau kosong")
            }
            val tokener = JSONTokener(trimmed)
            val root = tokener.nextValue() as? JSONObject
                ?: return FileParseResult.Invalid("root JSON bukan objek")
            if (tokener.more()) {
                return FileParseResult.Invalid("terdapat data tambahan setelah objek JSON")
            }

            if (root.has(KEY_ENVELOPE_VERSION) || root.has(KEY_CHECKSUM_SHA256) || root.has(KEY_PAYLOAD_JSON)) {
                val version = root.optInt(KEY_ENVELOPE_VERSION, -1)
                if (version != ENVELOPE_VERSION) {
                    return FileParseResult.Invalid("versi envelope jurnal tidak didukung: $version")
                }
                val expectedSha = root.optString(KEY_CHECKSUM_SHA256, "")
                val payloadJson = root.optString(KEY_PAYLOAD_JSON, "")
                if (expectedSha.isBlank() || payloadJson.isBlank()) {
                    return FileParseResult.Invalid("checksum atau payload envelope jurnal kosong")
                }
                val actualSha = sha256StringHex(payloadJson)
                if (!actualSha.equals(expectedSha, ignoreCase = false)) {
                    return FileParseResult.Invalid("checksum SHA-256 jurnal tidak cocok")
                }
                val journal = RestoreActivationJournal.fromJsonString(payloadJson)
                FileParseResult.Valid(journal)
            } else {
                // Legacy un-enveloped JSON: still require strict token consumption & non-blank required fields
                val journal = RestoreActivationJournal.fromJsonString(trimmed)
                FileParseResult.Valid(journal)
            }
        } catch (t: Throwable) {
            FileParseResult.Invalid(t.message ?: t::class.java.simpleName)
        }
    }

    private fun encodeJournalEnvelope(payloadJson: String): String {
        val checksum = sha256StringHex(payloadJson)
        return JSONObject().apply {
            put(KEY_ENVELOPE_VERSION, ENVELOPE_VERSION)
            put(KEY_CHECKSUM_SHA256, checksum)
            put(KEY_PAYLOAD_JSON, payloadJson)
        }.toString(2)
    }

    private fun sha256StringHex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray(Charsets.UTF_8)).toLowerHex()
    }

    private fun sha256FileHex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toLowerHex()
    }

    companion object {
        const val DEFAULT_WORKSPACE_DIR_NAME = "zamira_restore_workspace"
        const val CANDIDATES_DIR_NAME = "candidates"
        const val ROLLBACK_DIR_NAME = "rollback"
        const val JOURNAL_FILE_NAME = "journal.json"
        const val JOURNAL_BACKUP_FILE_NAME = "journal.bak.json"
        const val JOURNAL_PROMOTE_GUARD_FILE_NAME = ".journal.promote.guard"
        const val LAST_RESULT_FILE_NAME = "last_result.json"

        private const val ENVELOPE_VERSION = 2
        private const val KEY_ENVELOPE_VERSION = "envelopeVersion"
        private const val KEY_CHECKSUM_SHA256 = "checksumSha256"
        private const val KEY_PAYLOAD_JSON = "payloadJson"
    }
}

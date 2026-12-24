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
 * backup-generation fallback (`journal.bak.json`) so any write or `fd.sync()` failure preserves the
 * previous valid journal intact without falsely claiming atomic move.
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
    val lastResultFile: File = File(workspaceDir, LAST_RESULT_FILE_NAME)

    /**
     * Classifies persisted journal state explicitly into [RestoreJournalReadResult.Absent],
     * [RestoreJournalReadResult.Valid], or [RestoreJournalReadResult.Corrupt].
     *
     * Never silently maps corruption/truncation to [RestoreJournalReadResult.Absent].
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
                    return RestoreJournalReadResult.Valid(
                        journal = primaryCheck.journal,
                        recoveredFromBackup = false
                    )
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
                        is FileParseResult.Valid -> RestoreJournalReadResult.Valid(
                            journal = backupCheck.journal,
                            recoveredFromBackup = true
                        )
                        is FileParseResult.Invalid -> RestoreJournalReadResult.Corrupt(
                            reason = "Jurnal utama (${primaryCheck.reason}) dan cadangan jurnal (${backupCheck.reason}) keduanya rusak.",
                            corruptedPrimary = true,
                            corruptedBackup = true
                        )
                    }
                }
            }
        }

        // Primary missing while verified generation backup exists (e.g. interruption during non-atomic promote)
        return when (val backupCheck = inspectJournalFile(backupJournalFile)) {
            is FileParseResult.Valid -> RestoreJournalReadResult.Valid(
                journal = backupCheck.journal,
                recoveredFromBackup = true
            )
            is FileParseResult.Invalid -> RestoreJournalReadResult.Corrupt(
                reason = "File cadangan jurnal restore rusak (${backupCheck.reason}).",
                corruptedPrimary = false,
                corruptedBackup = true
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
                if (backupJournalFile.exists()) {
                    backupJournalFile.delete()
                }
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

    fun clearJournal() {
        if (journalFile.exists()) {
            journalFile.delete()
        }
        if (backupJournalFile.exists()) {
            backupJournalFile.delete()
        }
        workspaceDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith(".tmp.${JOURNAL_FILE_NAME}.")) {
                file.delete()
            }
        }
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
        // 1. If a valid primary journal currently exists, save & verify it into journal.bak.json first.
        if (journalFile.exists()) {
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
                    } finally {
                        if (bakTmp.exists()) bakTmp.delete()
                    }
                }
                is FileParseResult.Invalid -> {
                    throw IOException("Menolak menimpa jurnal yang sudah rusak (${existingCheck.reason}).")
                }
            }
        }

        // 2. Write & sync the new verified temp file over journal.json WITHOUT claiming atomic move.
        fileOps.copyFileSynced(tempFile, journalFile)
        val postWriteCheck = inspectJournalFile(journalFile)
        if (postWriteCheck !is FileParseResult.Valid || postWriteCheck.journal != expectedJournal) {
            throw IOException("Verifikasi baca-ulang jurnal setelah fallback non-atomic gagal.")
        }
        syncDirectoryBestEffort(parentDir)

        // 3. Only remove generation backup AFTER new primary journal is synced & verified.
        if (backupJournalFile.exists()) {
            backupJournalFile.delete()
        }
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

    companion object {
        const val DEFAULT_WORKSPACE_DIR_NAME = "zamira_restore_workspace"
        const val CANDIDATES_DIR_NAME = "candidates"
        const val ROLLBACK_DIR_NAME = "rollback"
        const val JOURNAL_FILE_NAME = "journal.json"
        const val JOURNAL_BACKUP_FILE_NAME = "journal.bak.json"
        const val LAST_RESULT_FILE_NAME = "last_result.json"

        private const val ENVELOPE_VERSION = 2
        private const val KEY_ENVELOPE_VERSION = "envelopeVersion"
        private const val KEY_CHECKSUM_SHA256 = "checksumSha256"
        private const val KEY_PAYLOAD_JSON = "payloadJson"
    }
}

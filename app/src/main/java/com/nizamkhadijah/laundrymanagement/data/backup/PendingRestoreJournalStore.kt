package com.nizamkhadijah.laundrymanagement.data.backup

import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Room-independent, DataStore-independent atomic workspace store under `<filesDir>/zamira_restore_workspace/`.
 *
 * Writes `journal.json` and `last_result.json` using temp file + `fd.sync()` + `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`
 * so crash recovery on cold start never observes half-written state.
 * Never persists passwords, encryption keys, or SAF URIs.
 */
class PendingRestoreJournalStore(
    val workspaceDir: File
) {
    val candidatesDir: File = File(workspaceDir, CANDIDATES_DIR_NAME)
    val rollbackRootDir: File = File(workspaceDir, ROLLBACK_DIR_NAME)
    val journalFile: File = File(workspaceDir, JOURNAL_FILE_NAME)
    val lastResultFile: File = File(workspaceDir, LAST_RESULT_FILE_NAME)

    fun readJournalOrNull(): RestoreActivationJournal? {
        if (!journalFile.isFile) return null
        return try {
            RestoreActivationJournal.fromJsonString(journalFile.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    fun writeJournalAtomically(journal: RestoreActivationJournal) {
        ensureWorkspaceExists()
        writeAtomically(journalFile, journal.toJsonString())
    }

    fun clearJournal() {
        if (journalFile.exists()) {
            journalFile.delete()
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
        writeAtomically(lastResultFile, outcome.toJsonString())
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

    private fun writeAtomically(targetFile: File, content: String) {
        val parent = targetFile.parentFile ?: workspaceDir
        if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
            throw IOException("Gagal menyiapkan direktori jurnal restore.")
        }
        val tempFile = File(parent, ".tmp.${targetFile.name}.${System.nanoTime()}")
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                try {
                    out.fd.sync()
                } catch (_: IOException) {
                }
            }
            try {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_WORKSPACE_DIR_NAME = "zamira_restore_workspace"
        const val CANDIDATES_DIR_NAME = "candidates"
        const val ROLLBACK_DIR_NAME = "rollback"
        const val JOURNAL_FILE_NAME = "journal.json"
        const val LAST_RESULT_FILE_NAME = "last_result.json"
    }
}

package com.nizamkhadijah.laundrymanagement.domain.backup

import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

interface RestoreRepository {
    val progress: StateFlow<RestoreProgress>
    val preparedSummary: StateFlow<RestoreSummaryPreview?>
    val hasPendingActivation: StateFlow<Boolean>
    val postStartupOutcome: StateFlow<PostStartupRestoreOutcome?>

    /**
     * Streams the `.zmbk` archive from [archiveUri] via SAF, validates header + AES-256-GCM tag
     * using [passwordChars], extracts & verifies `manifest.json`, `database.sqlite`, and attachments,
     * validates schema/migrations in an isolated staging DB (PRAGMA integrity_check + foreign_key_check
     * + business identity consistency), and stages verified attachments without touching live data.
     *
     * Zeros [passwordChars] in `finally`.
     */
    suspend fun prepareRestoreFromUri(
        archiveUri: Uri,
        passwordChars: CharArray,
        businessIdentityValidationMode: BusinessIdentityValidationMode = BusinessIdentityValidationMode.MATCH_ACTIVE_BUSINESS
    ): RestorePreparationResult

    /**
     * Persists explicit destructive-replacement confirmation into the atomic cold-start activation
     * journal (`STAGED_AWAITING_COLD_START`) and invalidates active authentication sessions so the
     * verified staging bundle swaps cleanly on next cold start before Room/AppContainer open.
     */
    suspend fun confirmAndScheduleRestore(restoreId: String): RestoreConfirmationResult

    /**
     * Cancels an unconfirmed staged restore candidate and securely deletes all temporary restore files
     * without affecting active database or active attachments.
     */
    suspend fun cancelPreparedRestore()

    /**
     * Cancels a scheduled `STAGED_AWAITING_COLD_START` restore ONLY if cold-start activation has not yet
     * begun (`STAGED_AWAITING_COLD_START`). Leaves active data intact.
     */
    suspend fun cancelScheduledActivationBeforeRestart(): Boolean

    /** Refreshes pending-activation & post-startup outcome banner states from the atomic workspace store. */
    fun refreshStateFromWorkspace()

    /** Dismisses the post-startup restore outcome banner after the user acknowledges it. */
    fun dismissPostStartupOutcome()
}

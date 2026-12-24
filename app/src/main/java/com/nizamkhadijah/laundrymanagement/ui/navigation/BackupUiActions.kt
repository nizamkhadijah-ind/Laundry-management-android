package com.nizamkhadijah.laundrymanagement.ui.navigation

import android.net.Uri

data class BackupUiActions(
    val onOpenBackupRestore: () -> Unit = {},
    val onCloseBackupRestore: () -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onConfirmPasswordChange: (String) -> Unit = {},
    val onValidateBeforeSaf: () -> Boolean = { false },
    val suggestBackupFileName: () -> String = { "zamira-wash-backup.zmbk" },
    val onSafExportUriSelected: (Uri?) -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
    val onRunKdfBenchmark: () -> Unit = {},
    // M6-02 Restore Actions
    val onRestorePasswordChange: (String) -> Unit = {},
    val onValidateRestoreBeforeSaf: () -> Boolean = { false },
    val onSafRestoreUriSelected: (Uri?) -> Unit = {},
    val onCancelRestorePrepare: () -> Unit = {},
    val onConfirmScheduledRestore: () -> Unit = {},
    val onCancelPreparedRestore: () -> Unit = {},
    val onCancelScheduledRestoreBeforeRestart: () -> Unit = {},
    val onRequestCloseAppForRestart: () -> Unit = {},
    val onDismissRestoreFeedback: () -> Unit = {},
    val onDismissPostStartupRestoreOutcome: () -> Unit = {}
)

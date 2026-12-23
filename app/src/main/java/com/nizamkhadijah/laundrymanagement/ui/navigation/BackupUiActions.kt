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
    val onRunKdfBenchmark: () -> Unit = {}
)

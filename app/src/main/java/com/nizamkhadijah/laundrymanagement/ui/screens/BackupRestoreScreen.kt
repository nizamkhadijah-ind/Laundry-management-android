package com.nizamkhadijah.laundrymanagement.ui.screens

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcomeStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreStage
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupUiState

@Composable
fun BackupRestoreScreen(
    activeUser: User?,
    uiState: BackupUiState,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onValidateBeforeSaf: () -> Boolean,
    suggestBackupFileName: () -> String,
    onSafExportUriSelected: (Uri?) -> Unit,
    onDismissFeedback: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onUserInteraction: () -> Unit = {},
    onRunKdfBenchmark: () -> Unit = {},
    onRestorePasswordChange: (String) -> Unit = {},
    onValidateRestoreBeforeSaf: () -> Boolean = { false },
    onSafRestoreUriSelected: (Uri?) -> Unit = {},
    onCancelRestorePrepare: () -> Unit = {},
    onConfirmScheduledRestore: () -> Unit = {},
    onCancelPreparedRestore: () -> Unit = {},
    onCancelScheduledRestoreBeforeRestart: () -> Unit = {},
    onRequestCloseAppForRestart: () -> Unit = {},
    onDismissRestoreFeedback: () -> Unit = {},
    onDismissPostStartupRestoreOutcome: () -> Unit = {}
) {
    val isNavigationLocked = uiState.isRunning || uiState.restoreState.isBusy
    BackHandler(enabled = !isNavigationLocked) {
        onUserInteraction()
        onClose()
    }

    val context = LocalContext.current
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var showConfirmPassword by rememberSaveable { mutableStateOf(false) }
    var showRestorePassword by rememberSaveable { mutableStateOf(false) }

    val safCreateDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { selectedUri ->
        onUserInteraction()
        onSafExportUriSelected(selectedUri)
    }

    val safOpenRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { selectedUri ->
        onUserInteraction()
        onSafRestoreUriSelected(selectedUri)
    }

    val isMaintenanceBannerVisible =
        uiState.maintenanceState.isBlockingNewOperations || uiState.isRunning
    val isActiveOwner =
        activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("backup_restore_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        onUserInteraction()
                        onClose()
                    },
                    enabled = !isNavigationLocked,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("backup_screen_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.backup_screen_back_cd),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.backup_screen_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag("backup_screen_title")
                    )
                    Text(
                        text = stringResource(R.string.backup_screen_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = stringResource(R.string.more_autolock_owner_only_badge),
                    tone = StatusTone.INFO
                )
            }

            // Post-startup restore outcome banner
            uiState.restoreState.postStartupOutcome?.let { outcome ->
                val isSuccess = outcome.status == PostStartupRestoreOutcomeStatus.SUCCEEDED
                val containerColor = if (isSuccess) {
                    LaundryTheme.colors.successContainer
                } else {
                    LaundryTheme.colors.warningContainer
                }
                val contentColor = if (isSuccess) {
                    LaundryTheme.colors.onSuccessContainer
                } else {
                    LaundryTheme.colors.onWarningContainer
                }
                val borderColor = if (isSuccess) {
                    LaundryTheme.colors.success.copy(alpha = 0.45f)
                } else {
                    LaundryTheme.colors.warning.copy(alpha = 0.45f)
                }
                val titleRes = when (outcome.status) {
                    PostStartupRestoreOutcomeStatus.SUCCEEDED -> R.string.restore_outcome_success_title
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK -> R.string.restore_outcome_rollback_title
                    PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED -> R.string.restore_outcome_rollback_error_title
                }
                Surface(
                    color = containerColor,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_post_startup_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isSuccess) Icons.Outlined.CheckCircleOutline else Icons.Outlined.WarningAmber,
                                contentDescription = stringResource(titleRes),
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = contentColor
                            )
                        }
                        Text(
                            text = outcome.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor,
                            modifier = Modifier.testTag("restore_post_startup_message")
                        )
                        TextButton(
                            onClick = {
                                onUserInteraction()
                                onDismissPostStartupRestoreOutcome()
                            },
                            modifier = Modifier
                                .align(Alignment.End)
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("restore_dismiss_outcome_button")
                        ) {
                            Text(text = stringResource(R.string.backup_dismiss_feedback_cta))
                        }
                    }
                }
            }

            if (isMaintenanceBannerVisible) {
                Surface(
                    color = LaundryTheme.colors.infoContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_maintenance_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.backup_maintenance_banner_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = LaundryTheme.colors.onInfoContainer
                            )
                        }
                        Text(
                            text = uiState.progress.statusDetail.ifBlank {
                                stringResource(R.string.backup_maintenance_banner_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onInfoContainer,
                            modifier = Modifier.testTag("backup_progress_detail_text")
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_progress_indicator")
                        )
                    }
                }
            }

            // Irrecoverable password security notice
            Surface(
                color = LaundryTheme.colors.warningContainer,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, LaundryTheme.colors.warning.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_irrecoverable_warning_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = stringResource(R.string.backup_irrecoverable_warning_title),
                        tint = LaundryTheme.colors.onWarningContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.backup_irrecoverable_warning_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = LaundryTheme.colors.onWarningContainer
                        )
                        Text(
                            text = stringResource(R.string.backup_irrecoverable_warning_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onWarningContainer
                        )
                    }
                }
            }

            // Backup Feedback banners
            if (uiState.feedbackSuccess != null) {
                val success = uiState.feedbackSuccess
                val formattedSize = Formatter.formatShortFileSize(
                    context,
                    success.archiveSizeBytes
                )
                val isVerifiedReRead =
                    success.safVerificationStatus == SafVerificationStatus.VERIFIED_RE_READ
                val containerColor = if (isVerifiedReRead) {
                    LaundryTheme.colors.successContainer
                } else {
                    LaundryTheme.colors.warningContainer
                }
                val contentColor = if (isVerifiedReRead) {
                    LaundryTheme.colors.onSuccessContainer
                } else {
                    LaundryTheme.colors.onWarningContainer
                }
                val borderColor = if (isVerifiedReRead) {
                    LaundryTheme.colors.success.copy(alpha = 0.45f)
                } else {
                    LaundryTheme.colors.warning.copy(alpha = 0.45f)
                }
                Surface(
                    color = containerColor,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(
                            if (isVerifiedReRead) "backup_success_banner"
                            else "backup_success_unverified_banner"
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isVerifiedReRead) {
                                    Icons.Outlined.CheckCircleOutline
                                } else {
                                    Icons.Outlined.WarningAmber
                                },
                                contentDescription = stringResource(
                                    if (isVerifiedReRead) R.string.backup_success_title
                                    else R.string.backup_success_unverified_title
                                ),
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isVerifiedReRead) R.string.backup_success_title
                                    else R.string.backup_success_unverified_title
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = contentColor
                            )
                        }
                        Text(
                            text = if (isVerifiedReRead) {
                                stringResource(
                                    R.string.backup_success_body,
                                    formattedSize,
                                    success.attachmentCount
                                )
                            } else {
                                stringResource(
                                    R.string.backup_success_unverified_body,
                                    formattedSize,
                                    success.attachmentCount
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor,
                            modifier = Modifier.testTag("backup_success_body_text")
                        )
                        if (!isVerifiedReRead && !success.safVerificationDetail.isNullOrBlank()) {
                            Text(
                                text = success.safVerificationDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = contentColor
                            )
                        }
                        TextButton(
                            onClick = {
                                onUserInteraction()
                                onDismissFeedback()
                            },
                            modifier = Modifier
                                .align(Alignment.End)
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("backup_dismiss_feedback_button")
                        ) {
                            Text(text = stringResource(R.string.backup_dismiss_feedback_cta))
                        }
                    }
                }
            } else if (!uiState.feedbackError.isNullOrBlank()) {
                Surface(
                    color = LaundryTheme.colors.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_error_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = stringResource(R.string.backup_failure_title),
                                tint = LaundryTheme.colors.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.backup_failure_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = LaundryTheme.colors.onErrorContainer
                            )
                        }
                        Text(
                            text = uiState.feedbackError,
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onErrorContainer,
                            modifier = Modifier.testTag("backup_error_message")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    onUserInteraction()
                                    onDismissFeedback()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("backup_dismiss_error_button")
                            ) {
                                Text(text = stringResource(R.string.backup_dismiss_feedback_cta))
                            }
                        }
                    }
                }
            } else if (uiState.wasSafPickerCancelled) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_cancelled_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.backup_cancelled_message),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.backup_cancelled_message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Main Password + Export Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_form_card"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.backup_form_section_title),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.backup_form_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    OutlinedTextField(
                        value = uiState.passwordInput,
                        onValueChange = {
                            onUserInteraction()
                            onPasswordChange(it)
                        },
                        enabled = !uiState.isAnyTransferBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.backup_password_label)) },
                        placeholder = { Text(stringResource(R.string.backup_password_placeholder)) },
                        visualTransformation = if (showPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    onUserInteraction()
                                    showPassword = !showPassword
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("backup_toggle_password_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showPassword) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (showPassword) R.string.backup_password_hide_cd
                                        else R.string.backup_password_show_cd
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_password_input")
                    )

                    OutlinedTextField(
                        value = uiState.confirmPasswordInput,
                        onValueChange = {
                            onUserInteraction()
                            onConfirmPasswordChange(it)
                        },
                        enabled = !uiState.isAnyTransferBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.backup_confirm_password_label)) },
                        placeholder = { Text(stringResource(R.string.backup_confirm_password_placeholder)) },
                        visualTransformation = if (showConfirmPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    onUserInteraction()
                                    showConfirmPassword = !showConfirmPassword
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("backup_toggle_confirm_password_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showConfirmPassword) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (showConfirmPassword) R.string.backup_password_hide_cd
                                        else R.string.backup_password_show_cd
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_confirm_password_input")
                    )

                    if (!uiState.validationError.isNullOrBlank()) {
                        Text(
                            text = uiState.validationError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("backup_validation_error_text")
                        )
                    }

                    Button(
                        onClick = {
                            onUserInteraction()
                            if (onValidateBeforeSaf()) {
                                safCreateDocumentLauncher.launch(suggestBackupFileName())
                            }
                        },
                        enabled = !uiState.isAnyTransferBusy && activeUser != null,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("backup_create_export_button")
                    ) {
                        if (uiState.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.backup_create_export_running_cta))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Backup,
                                contentDescription = stringResource(R.string.backup_create_export_cta),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.backup_create_export_cta))
                        }
                    }

                    if (!uiState.feedbackError.isNullOrBlank() && !uiState.isAnyTransferBusy) {
                        OutlinedButton(
                            onClick = {
                                onUserInteraction()
                                if (onValidateBeforeSaf()) {
                                    safCreateDocumentLauncher.launch(suggestBackupFileName())
                                }
                            },
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("backup_retry_button")
                        ) {
                            Text(text = stringResource(R.string.backup_retry_cta))
                        }
                    }
                }
            }

            // M6-02 Restore Section (Owner only)
            if (isActiveOwner) {
                RestoreSectionCard(
                    activeUser = activeUser,
                    uiState = uiState,
                    showRestorePassword = showRestorePassword,
                    onToggleRestorePasswordVisibility = { showRestorePassword = !showRestorePassword },
                    onRestorePasswordChange = onRestorePasswordChange,
                    onPickArchiveClick = {
                        if (onValidateRestoreBeforeSaf()) {
                            safOpenRestoreLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                        }
                    },
                    onCancelRestorePrepare = onCancelRestorePrepare,
                    onConfirmScheduledRestore = onConfirmScheduledRestore,
                    onCancelPreparedRestore = onCancelPreparedRestore,
                    onCancelScheduledRestoreBeforeRestart = onCancelScheduledRestoreBeforeRestart,
                    onRequestCloseAppForRestart = onRequestCloseAppForRestart,
                    onDismissRestoreFeedback = onDismissRestoreFeedback,
                    onUserInteraction = onUserInteraction
                )
            }

            // Retention notice outside OS/app auto-backup
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_retention_notice_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = stringResource(R.string.backup_saf_retention_notice),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.backup_saf_retention_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Last backup job metadata (strictly non-sensitive)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_history_card"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.backup_history_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    BackupInfoRow(
                        label = stringResource(R.string.backup_last_completed_label),
                        value = uiState.lastCompletedAtUtcMillis?.let { M2Formatting.formatTimestamp(it) }
                            ?: stringResource(R.string.backup_never_backed_up)
                    )
                    val lastJob = uiState.lastJobRecord
                    if (lastJob != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        BackupInfoRow(
                            label = stringResource(R.string.backup_last_job_status_label),
                            value = when (lastJob.status) {
                                BackupJobStatus.RUNNING -> "BERJALAN"
                                BackupJobStatus.COMPLETED -> "BERHASIL"
                                BackupJobStatus.FAILED -> "GAGAL"
                                BackupJobStatus.CANCELLED -> "DIBATALKAN"
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        BackupInfoRow(
                            label = stringResource(R.string.backup_last_job_attachments_label),
                            value = lastJob.attachmentCount.toString()
                        )
                        if (lastJob.archiveSizeBytes > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            BackupInfoRow(
                                label = stringResource(R.string.backup_last_job_size_label),
                                value = Formatter.formatShortFileSize(context, lastJob.archiveSizeBytes)
                            )
                        }
                        if (lastJob.safVerificationStatus != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            BackupInfoRow(
                                label = stringResource(R.string.backup_saf_verification_label),
                                value = stringResource(
                                    when (lastJob.safVerificationStatus) {
                                        SafVerificationStatus.VERIFIED_RE_READ ->
                                            R.string.backup_saf_status_verified
                                        SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ ->
                                            R.string.backup_saf_status_unverifiable
                                    }
                                )
                            )
                        }
                    }
                }
            }

            if (isActiveOwner) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_kdf_diagnostic_card"),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Speed,
                                contentDescription = stringResource(R.string.backup_kdf_diag_title),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.backup_kdf_diag_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = stringResource(R.string.backup_kdf_diag_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("backup_kdf_diag_desc_text")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Box(modifier = Modifier.testTag("backup_kdf_active_param_row")) {
                            BackupInfoRow(
                                label = stringResource(R.string.backup_kdf_active_param_label),
                                value = stringResource(
                                    R.string.backup_kdf_active_param_value,
                                    uiState.activeKdfIterations
                                )
                            )
                        }
                        Box(modifier = Modifier.testTag("backup_kdf_hardware_status_row")) {
                            BackupInfoRow(
                                label = stringResource(R.string.backup_kdf_hardware_status_label),
                                value = stringResource(R.string.backup_kdf_hardware_status_pending)
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onUserInteraction()
                                onRunKdfBenchmark()
                            },
                            enabled = !uiState.isAnyTransferBusy && !uiState.isKdfBenchmarkRunning,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("backup_run_kdf_benchmark_button")
                        ) {
                            if (uiState.isKdfBenchmarkRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = stringResource(R.string.backup_kdf_diag_running_cta))
                            } else {
                                Text(text = stringResource(R.string.backup_kdf_diag_cta))
                            }
                        }

                        if (!uiState.kdfBenchmarkError.isNullOrBlank()) {
                            Text(
                                text = uiState.kdfBenchmarkError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("backup_kdf_benchmark_error_text")
                            )
                        }

                        val report = uiState.kdfBenchmarkReport
                        if (report != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            if (report.deviceSummary.isNotBlank()) {
                                BackupInfoRow(
                                    label = stringResource(R.string.backup_kdf_diag_device_label),
                                    value = report.deviceSummary
                                )
                            }
                            BackupInfoRow(
                                label = stringResource(R.string.backup_kdf_diag_recommended_label),
                                value = stringResource(
                                    R.string.backup_kdf_diag_recommended_value,
                                    report.recommendedIterations
                                )
                            )
                            BackupInfoRow(
                                label = stringResource(R.string.backup_kdf_diag_elapsed_label),
                                value = "${report.totalElapsedMillis} ms"
                            )
                            for (sample in report.samples) {
                                BackupInfoRow(
                                    label = "${sample.iterations} iterasi",
                                    value = "${sample.durationMillis} ms"
                                )
                            }
                            if (report.budgetExhausted) {
                                Text(
                                    text = stringResource(R.string.backup_kdf_diag_budget_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LaundryTheme.colors.warning,
                                    modifier = Modifier.testTag("backup_kdf_budget_notice")
                                )
                            }
                        }
                        if (report == null || report.hardwareCalibrationOnMinSdk26Pending) {
                            Text(
                                text = stringResource(R.string.backup_kdf_diag_pending_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("backup_kdf_pending_notice")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RestoreSectionCard(
    activeUser: User?,
    uiState: BackupUiState,
    showRestorePassword: Boolean,
    onToggleRestorePasswordVisibility: () -> Unit,
    onRestorePasswordChange: (String) -> Unit,
    onPickArchiveClick: () -> Unit,
    onCancelRestorePrepare: () -> Unit,
    onConfirmScheduledRestore: () -> Unit,
    onCancelPreparedRestore: () -> Unit,
    onCancelScheduledRestoreBeforeRestart: () -> Unit,
    onRequestCloseAppForRestart: () -> Unit,
    onDismissRestoreFeedback: () -> Unit,
    onUserInteraction: () -> Unit
) {
    val context = LocalContext.current
    val restore = uiState.restoreState

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("restore_section_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Restore,
                    contentDescription = stringResource(R.string.restore_section_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.restore_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = stringResource(R.string.restore_section_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Active preparation progress
            if (restore.isBusy) {
                Surface(
                    color = LaundryTheme.colors.infoContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_progress_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.restore_preparing_banner_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = LaundryTheme.colors.onInfoContainer
                            )
                        }
                        Text(
                            text = restore.progress.statusDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onInfoContainer,
                            modifier = Modifier.testTag("restore_progress_detail_text")
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        if (restore.isPreparing &&
                            restore.progress.stage != RestoreStage.SCHEDULING_ACTIVATION
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onUserInteraction()
                                    onCancelRestorePrepare()
                                },
                                shape = LaundryTheme.shapes.button,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("restore_cancel_prepare_button")
                            ) {
                                Text(text = stringResource(R.string.restore_cancel_prepare_cta))
                            }
                        }
                    }
                }
            }

            // State 1: Awaiting Cold-Start Restart
            if (restore.hasPendingActivation) {
                Surface(
                    color = LaundryTheme.colors.infoContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_awaiting_restart_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = stringResource(R.string.restore_awaiting_restart_title),
                                tint = LaundryTheme.colors.onInfoContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.restore_awaiting_restart_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = LaundryTheme.colors.onInfoContainer
                            )
                        }
                        Text(
                            text = stringResource(R.string.restore_awaiting_restart_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onInfoContainer
                        )
                        Button(
                            onClick = {
                                onUserInteraction()
                                onRequestCloseAppForRestart()
                            },
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("restore_close_app_button")
                        ) {
                            Text(text = stringResource(R.string.restore_close_app_cta))
                        }
                        OutlinedButton(
                            onClick = {
                                onUserInteraction()
                                onCancelScheduledRestoreBeforeRestart()
                            },
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("restore_cancel_scheduled_button")
                        ) {
                            Text(text = stringResource(R.string.restore_cancel_scheduled_cta))
                        }
                    }
                }
            } else if (restore.preparedSummary != null) {
                // State 2: Authenticated & Validated Summary + Destructive Replacement Confirmation
                val summary = restore.preparedSummary
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_summary_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.restore_summary_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        BackupInfoRow(
                            label = stringResource(R.string.restore_summary_business_label),
                            value = summary.businessName
                        )
                        BackupInfoRow(
                            label = stringResource(R.string.restore_summary_created_at_label),
                            value = M2Formatting.formatTimestamp(summary.createdAtUtcMillis)
                        )
                        BackupInfoRow(
                            label = stringResource(R.string.restore_summary_app_version_label),
                            value = summary.appVersionName
                        )
                        BackupInfoRow(
                            label = stringResource(R.string.restore_summary_schema_label),
                            value = "v${summary.sourceSchemaVersion} -> v${summary.targetSchemaVersion}"
                        )
                        BackupInfoRow(
                            label = stringResource(R.string.restore_summary_attachments_label),
                            value = "${summary.attachmentCount} (${Formatter.formatShortFileSize(context, summary.totalAttachmentBytes)})"
                        )
                        BackupInfoRow(
                            label = stringResource(R.string.restore_summary_db_size_label),
                            value = Formatter.formatShortFileSize(context, summary.databaseSizeBytes)
                        )
                    }
                }

                Surface(
                    color = LaundryTheme.colors.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_destructive_warning_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = stringResource(R.string.restore_destructive_warning_title),
                            tint = LaundryTheme.colors.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.restore_destructive_warning_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = LaundryTheme.colors.onErrorContainer
                            )
                            Text(
                                text = stringResource(R.string.restore_destructive_warning_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = LaundryTheme.colors.onErrorContainer
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        onUserInteraction()
                        onConfirmScheduledRestore()
                    },
                    enabled = !uiState.isAnyTransferBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("restore_confirm_replace_button")
                ) {
                    if (restore.isConfirming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.restore_confirm_running_cta))
                    } else {
                        Text(text = stringResource(R.string.restore_confirm_replace_cta))
                    }
                }

                OutlinedButton(
                    onClick = {
                        onUserInteraction()
                        onCancelPreparedRestore()
                    },
                    enabled = !uiState.isAnyTransferBusy,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("restore_cancel_staged_button")
                ) {
                    Text(text = stringResource(R.string.restore_cancel_staged_cta))
                }
            } else {
                // State 3: Idle restore input + SAF picker
                if (!restore.feedbackError.isNullOrBlank()) {
                    Surface(
                        color = LaundryTheme.colors.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_error_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = stringResource(R.string.restore_failure_title),
                                    tint = LaundryTheme.colors.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.restore_failure_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LaundryTheme.colors.onErrorContainer
                                )
                            }
                            Text(
                                text = restore.feedbackError,
                                style = MaterialTheme.typography.bodySmall,
                                color = LaundryTheme.colors.onErrorContainer,
                                modifier = Modifier.testTag("restore_error_message")
                            )
                            TextButton(
                                onClick = {
                                    onUserInteraction()
                                    onDismissRestoreFeedback()
                                },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("restore_dismiss_error_button")
                            ) {
                                Text(text = stringResource(R.string.backup_dismiss_feedback_cta))
                            }
                        }
                    }
                } else if (restore.wasSafPickerCancelled) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_cancelled_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.restore_picker_cancelled_message),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.restore_picker_cancelled_message),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = restore.passwordInput,
                    onValueChange = {
                        onUserInteraction()
                        onRestorePasswordChange(it)
                    },
                    enabled = !uiState.isAnyTransferBusy,
                    singleLine = true,
                    label = { Text(stringResource(R.string.restore_password_label)) },
                    placeholder = { Text(stringResource(R.string.restore_password_placeholder)) },
                    visualTransformation = if (showRestorePassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                onUserInteraction()
                                onToggleRestorePasswordVisibility()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("restore_toggle_password_visibility")
                        ) {
                            Icon(
                                imageVector = if (showRestorePassword) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(
                                    if (showRestorePassword) R.string.backup_password_hide_cd
                                    else R.string.backup_password_show_cd
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_password_input")
                )

                if (!restore.validationError.isNullOrBlank()) {
                    Text(
                        text = restore.validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("restore_validation_error_text")
                    )
                }

                OutlinedButton(
                    onClick = {
                        onUserInteraction()
                        onPickArchiveClick()
                    },
                    enabled = !uiState.isAnyTransferBusy && activeUser != null,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("restore_pick_archive_button")
                ) {
                    if (restore.isPreparing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.restore_pick_archive_running_cta))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Restore,
                            contentDescription = stringResource(R.string.restore_pick_archive_cta),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.restore_pick_archive_cta))
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f)
        )
    }
}

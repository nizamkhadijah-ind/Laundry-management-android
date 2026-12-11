package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepProgress
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingProgressUiState

@Composable
fun OnboardingProgressScreen(
    activeUser: User?,
    uiState: OnboardingProgressUiState,
    onRetry: () -> Unit,
    onStartStep: (OnboardingStepCode) -> Unit,
    onCompleteStep: (OnboardingStepCode) -> Unit,
    onRequestSkipStep: (OnboardingStepCode) -> Unit,
    onConfirmSkipStep: () -> Unit,
    onDismissSkipDialog: () -> Unit,
    onResumeSkippedStep: (OnboardingStepCode) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = true) {
        if (uiState.pendingSkipStep != null) {
            onDismissSkipDialog()
        } else {
            onClose()
        }
    }

    if (activeUser?.role != UserRole.OWNER || activeUser.status != UserStatus.ACTIVE) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(20.dp)
                .testTag("onboarding_progress_blocked"),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.widthIn(max = 460.dp),
                shape = LaundryTheme.shapes.card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, LaundryTheme.colors.border)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_owner_only_blocked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("onboarding_progress_blocked_back_button")
                    ) {
                        Text(text = stringResource(R.string.onboarding_progress_back_cd))
                    }
                }
            }
        }
        return
    }

    uiState.pendingSkipStep?.let { stepToSkip ->
        val stepTitle = stepTitle(stepToSkip)
        AlertDialog(
            onDismissRequest = onDismissSkipDialog,
            modifier = Modifier.testTag("onboarding_skip_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.onboarding_skip_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.onboarding_skip_dialog_message, stepTitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmSkipStep,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("onboarding_skip_confirm_button")
                ) {
                    Text(text = stringResource(R.string.onboarding_skip_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissSkipDialog,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("onboarding_skip_cancel_button")
                ) {
                    Text(text = stringResource(R.string.onboarding_skip_dialog_cancel))
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("onboarding_progress_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp),
            contentPadding = PaddingValues(
                horizontal = if (isWideTablet) 24.dp else 16.dp,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "onboarding_progress_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("onboarding_progress_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.onboarding_progress_back_cd)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_progress_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.onboarding_progress_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!uiState.errorMessage.isNullOrBlank() && uiState.summary != null) {
                item(key = "onboarding_progress_error_banner") {
                    Surface(
                        shape = LaundryTheme.shapes.button,
                        color = LaundryTheme.colors.errorContainer,
                        border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_progress_error_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = stringResource(R.string.cd_state_icon),
                                tint = LaundryTheme.colors.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = LaundryTheme.colors.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRetry,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("onboarding_progress_retry_button")
                            ) {
                                Text(text = stringResource(R.string.state_error_retry))
                            }
                        }
                    }
                }
            }

            val summary = uiState.summary
            when {
                uiState.isLoading && summary == null -> {
                    item(key = "onboarding_progress_loading") {
                        LoadingStateCard(
                            message = stringResource(R.string.state_loading_title),
                            description = stringResource(R.string.state_loading_desc),
                            modifier = Modifier.testTag("onboarding_progress_loading_card")
                        )
                    }
                }
                summary == null && !uiState.errorMessage.isNullOrBlank() -> {
                    item(key = "onboarding_progress_error_state") {
                        ErrorStateCard(
                            title = stringResource(R.string.state_error_title),
                            description = uiState.errorMessage,
                            retryLabel = stringResource(R.string.state_error_retry),
                            onRetry = onRetry,
                            modifier = Modifier.testTag("onboarding_progress_error_card")
                        )
                    }
                }
                summary == null || summary.steps.isEmpty() -> {
                    item(key = "onboarding_progress_empty_state") {
                        EmptyStateCard(
                            icon = Icons.Outlined.Checklist,
                            title = stringResource(R.string.state_empty_title),
                            description = stringResource(R.string.state_empty_desc),
                            modifier = Modifier.testTag("onboarding_progress_empty_card")
                        )
                    }
                }
                else -> {
                    item(key = "onboarding_progress_summary") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_progress_summary_card"),
                            shape = LaundryTheme.shapes.card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
                            border = BorderStroke(1.dp, LaundryTheme.colors.border)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.onboarding_progress_summary_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.onboarding_progress_summary_count,
                                            summary.completedCount,
                                            summary.totalCount
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.testTag("onboarding_progress_summary_count")
                                    )
                                }

                                val progressFraction = if (summary.totalCount > 0) {
                                    summary.completedCount.toFloat() / summary.totalCount.toFloat()
                                } else {
                                    0f
                                }
                                LinearProgressIndicator(
                                    progress = { progressFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                )

                                if (summary.skippedCount > 0) {
                                    Text(
                                        text = stringResource(
                                            R.string.onboarding_progress_summary_skipped,
                                            summary.skippedCount
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("onboarding_progress_skipped_note")
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = summary.steps,
                        key = { it.stepCode.name }
                    ) { step ->
                        OnboardingStepCard(
                            step = step,
                            isMutating = uiState.mutatingStep == step.stepCode,
                            isAnyMutationRunning = uiState.mutatingStep != null,
                            onStart = { onStartStep(step.stepCode) },
                            onComplete = { onCompleteStep(step.stepCode) },
                            onSkip = { onRequestSkipStep(step.stepCode) },
                            onResume = { onResumeSkippedStep(step.stepCode) }
                        )
                    }
                }
            }

            item(key = "onboarding_progress_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingStepCard(
    step: OnboardingStepProgress,
    isMutating: Boolean,
    isAnyMutationRunning: Boolean,
    onStart: () -> Unit,
    onComplete: () -> Unit,
    onSkip: () -> Unit,
    onResume: () -> Unit
) {
    val stepCode = step.stepCode
    val statusLabel = when (step.status) {
        OnboardingStepStatus.NOT_STARTED -> stringResource(R.string.onboarding_status_not_started)
        OnboardingStepStatus.IN_PROGRESS -> stringResource(R.string.onboarding_status_in_progress)
        OnboardingStepStatus.COMPLETED -> stringResource(R.string.onboarding_status_completed)
        OnboardingStepStatus.SKIPPED -> stringResource(R.string.onboarding_status_skipped)
    }
    val statusTone = when (step.status) {
        OnboardingStepStatus.NOT_STARTED -> StatusTone.NEUTRAL
        OnboardingStepStatus.IN_PROGRESS -> StatusTone.INFO
        OnboardingStepStatus.COMPLETED -> StatusTone.SUCCESS
        OnboardingStepStatus.SKIPPED -> StatusTone.WARNING
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding_step_card_${stepCode.name}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (step.status == OnboardingStepStatus.COMPLETED) {
                LaundryTheme.colors.success.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stepTitle(stepCode),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = stepDescription(stepCode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusIndicator(
                        label = statusLabel,
                        tone = statusTone,
                        modifier = Modifier.testTag("onboarding_step_status_${stepCode.name}")
                    )
                    StatusIndicator(
                        label = stringResource(
                            if (step.isOptional) {
                                R.string.onboarding_progress_optional_badge
                            } else {
                                R.string.onboarding_progress_mandatory_badge
                            }
                        ),
                        tone = StatusTone.NEUTRAL
                    )
                }
            }

            val noteText = when {
                !step.isModuleAvailable -> stringResource(R.string.onboarding_module_unavailable_note)
                stepCode == OnboardingStepCode.STAFF_SETUP && !step.isConfigurationSatisfied ->
                    stringResource(R.string.onboarding_staff_prereq_note)
                stepCode == OnboardingStepCode.STAFF_SETUP && step.isConfigurationSatisfied ->
                    stringResource(R.string.onboarding_staff_ready_note)
                stepCode == OnboardingStepCode.BUSINESS_PROFILE && step.isConfigurationSatisfied ->
                    stringResource(R.string.onboarding_business_ready_note)
                else -> null
            }

            if (noteText != null) {
                Surface(
                    shape = LaundryTheme.shapes.button,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.cd_state_icon),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = noteText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (step.status != OnboardingStepStatus.COMPLETED) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val buttonsEnabled = !isAnyMutationRunning
                    if (step.status == OnboardingStepStatus.NOT_STARTED) {
                        FilledTonalButton(
                            onClick = onStart,
                            enabled = buttonsEnabled,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("onboarding_step_start_${stepCode.name}")
                        ) {
                            if (isMutating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(text = stringResource(R.string.onboarding_action_start))
                            }
                        }
                    }

                    if (step.status == OnboardingStepStatus.NOT_STARTED || step.status == OnboardingStepStatus.IN_PROGRESS) {
                        if (step.isModuleAvailable && step.isConfigurationSatisfied) {
                            Button(
                                onClick = onComplete,
                                enabled = buttonsEnabled,
                                shape = LaundryTheme.shapes.button,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("onboarding_step_complete_${stepCode.name}")
                            ) {
                                Text(text = stringResource(R.string.onboarding_action_complete))
                            }
                        }

                        if (step.isOptional) {
                            OutlinedButton(
                                onClick = onSkip,
                                enabled = buttonsEnabled,
                                shape = LaundryTheme.shapes.button,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("onboarding_step_skip_${stepCode.name}")
                            ) {
                                Text(text = stringResource(R.string.onboarding_action_skip))
                            }
                        }
                    }

                    if (step.status == OnboardingStepStatus.SKIPPED) {
                        FilledTonalButton(
                            onClick = onResume,
                            enabled = buttonsEnabled,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("onboarding_step_resume_${stepCode.name}")
                        ) {
                            Text(text = stringResource(R.string.onboarding_action_resume))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun stepTitle(stepCode: OnboardingStepCode): String {
    return when (stepCode) {
        OnboardingStepCode.BUSINESS_PROFILE -> stringResource(R.string.onboarding_step_business_profile_title)
        OnboardingStepCode.SERVICE_SETUP -> stringResource(R.string.onboarding_step_service_setup_title)
        OnboardingStepCode.PRODUCTION_SETUP -> stringResource(R.string.onboarding_step_production_setup_title)
        OnboardingStepCode.FINANCE_SETUP -> stringResource(R.string.onboarding_step_finance_setup_title)
        OnboardingStepCode.STAFF_SETUP -> stringResource(R.string.onboarding_step_staff_setup_title)
        OnboardingStepCode.RECEIPT_SETUP -> stringResource(R.string.onboarding_step_receipt_setup_title)
        OnboardingStepCode.BACKUP_SETUP -> stringResource(R.string.onboarding_step_backup_setup_title)
    }
}

@Composable
private fun stepDescription(stepCode: OnboardingStepCode): String {
    return when (stepCode) {
        OnboardingStepCode.BUSINESS_PROFILE -> stringResource(R.string.onboarding_step_business_profile_desc)
        OnboardingStepCode.SERVICE_SETUP -> stringResource(R.string.onboarding_step_service_setup_desc)
        OnboardingStepCode.PRODUCTION_SETUP -> stringResource(R.string.onboarding_step_production_setup_desc)
        OnboardingStepCode.FINANCE_SETUP -> stringResource(R.string.onboarding_step_finance_setup_desc)
        OnboardingStepCode.STAFF_SETUP -> stringResource(R.string.onboarding_step_staff_setup_desc)
        OnboardingStepCode.RECEIPT_SETUP -> stringResource(R.string.onboarding_step_receipt_setup_desc)
        OnboardingStepCode.BACKUP_SETUP -> stringResource(R.string.onboarding_step_backup_setup_desc)
    }
}

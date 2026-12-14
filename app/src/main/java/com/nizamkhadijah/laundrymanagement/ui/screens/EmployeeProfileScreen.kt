package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeProfileUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun EmployeeProfileScreen(
    activeUser: User?,
    profileState: EmployeeProfileUiState,
    isUpdatingStatus: Boolean,
    onBack: () -> Unit,
    onToggleStatus: (User) -> Unit,
    onTogglePermission: (PermissionCode, Boolean) -> Unit,
    onRetryLoadPermissions: () -> Unit,
    onRequestResetPin: () -> Unit,
    onConfirmResetPin: () -> Unit,
    onDismissResetPinDialog: () -> Unit,
    onDismissResetTemporaryPin: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = true) {
        if (profileState.isResetPinConfirmationVisible) {
            onDismissResetPinDialog()
        } else {
            onBack()
        }
    }

    if (activeUser?.role != UserRole.OWNER || activeUser.status != UserStatus.ACTIVE) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(20.dp)
                .testTag("employee_profile_blocked"),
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
                        text = stringResource(R.string.employee_owner_only_blocked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("employee_profile_blocked_back_button")
                    ) {
                        Text(text = stringResource(R.string.employee_profile_back_cd))
                    }
                }
            }
        }
        return
    }

    val employee = profileState.employee
    val isActive = employee.status == UserStatus.ACTIVE
    val jakartaFormatter = remember {
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
            .withZone(ZoneId.of("Asia/Jakarta"))
    }
    val createdText = remember(employee.createdAt) {
        jakartaFormatter.format(Instant.ofEpochMilli(employee.createdAt)) + " WIB"
    }
    val lastLoginText = remember(employee.lastLoginAt) {
        employee.lastLoginAt?.let { jakartaFormatter.format(Instant.ofEpochMilli(it)) + " WIB" }
    } ?: stringResource(R.string.employee_profile_never_logged_in)

    if (profileState.isResetPinConfirmationVisible) {
        AlertDialog(
            onDismissRequest = onDismissResetPinDialog,
            modifier = Modifier.testTag("employee_reset_pin_confirm_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.employee_reset_pin_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.employee_reset_pin_dialog_message, employee.displayName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmResetPin,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("employee_reset_pin_dialog_confirm_button")
                ) {
                    Text(text = stringResource(R.string.employee_reset_pin_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissResetPinDialog,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("employee_reset_pin_dialog_cancel_button")
                ) {
                    Text(text = stringResource(R.string.employee_reset_pin_dialog_cancel))
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("employee_profile_screen"),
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "profile_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("employee_profile_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.employee_profile_back_cd)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.employee_profile_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.employee_profile_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (profileState.resetPinTemporaryPin != null) {
                item(key = "reset_pin_one_time_reveal") {
                    ResetTemporaryPinRevealCard(
                        employeeName = employee.displayName,
                        temporaryPin = profileState.resetPinTemporaryPin,
                        revokedSessionsCount = profileState.resetPinRevokedSessionsCount ?: 0,
                        onDismiss = onDismissResetTemporaryPin
                    )
                }
            }

            item(key = "profile_info_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("employee_profile_info_card"),
                    shape = LaundryTheme.shapes.card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
                    border = BorderStroke(1.dp, LaundryTheme.colors.border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Badge,
                                        contentDescription = stringResource(R.string.employee_profile_info_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.employee_profile_info_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = employee.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusIndicator(
                                label = stringResource(
                                    if (isActive) R.string.employee_status_active else R.string.employee_status_inactive
                                ),
                                tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL,
                                modifier = Modifier.testTag("employee_profile_status_badge")
                            )
                        }

                        HorizontalDivider(color = LaundryTheme.colors.divider)

                        ProfileInfoRow(
                            label = stringResource(R.string.employee_profile_name_label),
                            value = employee.displayName
                        )
                        ProfileInfoRow(
                            label = stringResource(R.string.employee_profile_role_label),
                            value = stringResource(R.string.role_employee_label)
                        )
                        ProfileInfoRow(
                            label = stringResource(R.string.employee_profile_phone_label),
                            value = employee.phone?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.employee_profile_phone_empty)
                        )
                        ProfileInfoRow(
                            label = stringResource(R.string.employee_profile_pin_status_label),
                            value = stringResource(
                                if (employee.mustChangePin) {
                                    R.string.employee_profile_pin_must_change
                                } else {
                                    R.string.employee_profile_pin_personal_active
                                }
                            ),
                            valueTag = "employee_profile_pin_status"
                        )
                        ProfileInfoRow(
                            label = stringResource(R.string.employee_profile_created_at_label),
                            value = createdText
                        )
                        ProfileInfoRow(
                            label = stringResource(R.string.employee_profile_last_login_label),
                            value = lastLoginText
                        )

                        HorizontalDivider(color = LaundryTheme.colors.divider)

                        OutlinedButton(
                            onClick = { onToggleStatus(employee) },
                            enabled = !isUpdatingStatus,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("employee_profile_toggle_status_button")
                        ) {
                            Text(
                                text = stringResource(
                                    if (isActive) R.string.employee_action_deactivate else R.string.employee_action_activate
                                )
                            )
                        }
                    }
                }
            }

            item(key = "profile_permissions_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("employee_profile_permissions_card"),
                    shape = LaundryTheme.shapes.card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
                    border = BorderStroke(1.dp, LaundryTheme.colors.border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Security,
                                        contentDescription = stringResource(R.string.employee_permissions_section_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.employee_permissions_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.employee_permissions_section_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!isActive) {
                            Surface(
                                shape = LaundryTheme.shapes.button,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("employee_permissions_inactive_notice")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = stringResource(R.string.cd_state_icon),
                                        tint = LaundryTheme.colors.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.employee_permissions_inactive_notice),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (!profileState.permissionsErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = LaundryTheme.shapes.button,
                                color = LaundryTheme.colors.errorContainer,
                                border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("employee_permissions_error_banner")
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
                                        text = profileState.permissionsErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LaundryTheme.colors.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = onRetryLoadPermissions,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("employee_permissions_retry_button")
                                    ) {
                                        Text(text = stringResource(R.string.employee_permissions_retry))
                                    }
                                }
                            }
                        }

                        if (profileState.isPermissionsLoading) {
                            LoadingStateCard(
                                message = stringResource(R.string.employee_permissions_loading),
                                description = stringResource(R.string.state_loading_desc),
                                modifier = Modifier.testTag("employee_permissions_loading")
                            )
                        } else {
                            HorizontalDivider(color = LaundryTheme.colors.divider)

                            PermissionCode.entries.forEachIndexed { index, permissionCode ->
                                val isAllowed = profileState.permissions[permissionCode] ?: false
                                val isMutatingThis = profileState.mutatingPermissionCode == permissionCode
                                val switchEnabled = profileState.mutatingPermissionCode == null &&
                                    !profileState.isPermissionsLoading

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = permissionTitle(permissionCode),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = permissionDescription(permissionCode),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (isMutatingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .testTag("employee_permission_progress_${permissionCode.name}"),
                                            strokeWidth = 2.dp
                                        )
                                    }

                                    Switch(
                                        checked = isAllowed,
                                        onCheckedChange = { newAllowed ->
                                            onTogglePermission(permissionCode, newAllowed)
                                        },
                                        enabled = switchEnabled,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("employee_permission_switch_${permissionCode.name}")
                                    )
                                }

                                if (index < PermissionCode.entries.lastIndex) {
                                    HorizontalDivider(color = LaundryTheme.colors.divider)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "profile_reset_pin_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("employee_profile_reset_pin_card"),
                    shape = LaundryTheme.shapes.card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
                    border = BorderStroke(1.dp, LaundryTheme.colors.border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = LaundryTheme.colors.warning.copy(alpha = 0.14f),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.LockReset,
                                        contentDescription = stringResource(R.string.employee_reset_pin_section_title),
                                        tint = LaundryTheme.colors.warning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.employee_reset_pin_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.employee_reset_pin_section_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!profileState.resetPinErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = LaundryTheme.shapes.button,
                                color = LaundryTheme.colors.errorContainer,
                                border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("employee_profile_reset_pin_error_banner")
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
                                        text = profileState.resetPinErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LaundryTheme.colors.onErrorContainer
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onRequestResetPin,
                            enabled = !profileState.isResettingPin,
                            shape = LaundryTheme.shapes.button,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = LaundryTheme.colors.error
                            ),
                            border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("employee_profile_reset_pin_button")
                        ) {
                            if (profileState.isResettingPin) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = stringResource(R.string.employee_reset_pin_submitting))
                            } else {
                                Text(text = stringResource(R.string.employee_reset_pin_button))
                            }
                        }
                    }
                }
            }

            item(key = "profile_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ResetTemporaryPinRevealCard(
    employeeName: String,
    temporaryPin: String,
    revokedSessionsCount: Int,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("employee_profile_reset_pin_result_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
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
                    imageVector = Icons.Outlined.Key,
                    contentDescription = stringResource(R.string.employee_temp_pin_label),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.employee_reset_pin_result_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Text(
                text = stringResource(
                    R.string.employee_reset_pin_result_subtitle,
                    employeeName,
                    revokedSessionsCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            Surface(
                shape = LaundryTheme.shapes.button,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.employee_temp_pin_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = temporaryPin,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 6.sp
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("employee_profile_reset_pin_value")
                    )
                }
            }

            Text(
                text = stringResource(R.string.employee_temp_pin_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            OutlinedButton(
                onClick = onDismiss,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("employee_profile_reset_pin_dismiss_button")
            ) {
                Text(text = stringResource(R.string.employee_reset_pin_dismiss))
            }
        }
    }
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    valueTag: String? = null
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
            modifier = Modifier
                .weight(0.55f)
                .let { mod -> if (valueTag != null) mod.testTag(valueTag) else mod }
        )
    }
}

@Composable
private fun permissionTitle(code: PermissionCode): String {
    return when (code) {
        PermissionCode.ORDER_CREATE -> stringResource(R.string.perm_order_create_title)
        PermissionCode.ORDER_EDIT -> stringResource(R.string.perm_order_edit_title)
        PermissionCode.ORDER_CANCEL -> stringResource(R.string.perm_order_cancel_title)
        PermissionCode.PAYMENT_RECEIVE -> stringResource(R.string.perm_payment_receive_title)
        PermissionCode.PAYMENT_REFUND_REQUEST -> stringResource(R.string.perm_payment_refund_request_title)
        PermissionCode.CUSTOMER_VIEW -> stringResource(R.string.perm_customer_view_title)
        PermissionCode.INVENTORY_ADJUST -> stringResource(R.string.perm_inventory_adjust_title)
        PermissionCode.REPORT_VIEW -> stringResource(R.string.perm_report_view_title)
        PermissionCode.SETTINGS_MANAGE -> stringResource(R.string.perm_settings_manage_title)
        PermissionCode.PRODUCTION_QUEUE_VIEW -> stringResource(R.string.perm_production_queue_view_title)
        PermissionCode.PRODUCTION_WORKFLOW_CONFIGURE -> stringResource(R.string.perm_production_workflow_configure_title)
        PermissionCode.PRODUCTION_STAGE_UPDATE -> stringResource(R.string.perm_production_stage_update_title)
        PermissionCode.PRODUCTION_STAGE_REOPEN -> stringResource(R.string.perm_production_stage_reopen_title)
        PermissionCode.PRODUCTION_TASK_MANAGE -> stringResource(R.string.perm_production_task_manage_title)
        PermissionCode.PRODUCTION_QC_RECORD -> stringResource(R.string.perm_production_qc_record_title)
        PermissionCode.PRODUCTION_QC_ACCEPT_FINDING -> stringResource(R.string.perm_production_qc_accept_finding_title)
        PermissionCode.PRODUCTION_PACKING_CONFIRM -> stringResource(R.string.perm_production_packing_confirm_title)
        PermissionCode.PRODUCTION_INCIDENT_REPORT -> stringResource(R.string.perm_production_incident_report_title)
        PermissionCode.PRODUCTION_INCIDENT_MANAGE -> stringResource(R.string.perm_production_incident_manage_title)
        PermissionCode.PRODUCTION_REWORK_MANAGE -> stringResource(R.string.perm_production_rework_manage_title)
        PermissionCode.HANDOVER_EXECUTE -> stringResource(R.string.perm_handover_execute_title)
        PermissionCode.HANDOVER_CANCEL -> stringResource(R.string.perm_handover_cancel_title)
        PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE -> stringResource(R.string.perm_production_handover_payment_override_title)
    }
}

@Composable
private fun permissionDescription(code: PermissionCode): String {
    return when (code) {
        PermissionCode.ORDER_CREATE -> stringResource(R.string.perm_order_create_desc)
        PermissionCode.ORDER_EDIT -> stringResource(R.string.perm_order_edit_desc)
        PermissionCode.ORDER_CANCEL -> stringResource(R.string.perm_order_cancel_desc)
        PermissionCode.PAYMENT_RECEIVE -> stringResource(R.string.perm_payment_receive_desc)
        PermissionCode.PAYMENT_REFUND_REQUEST -> stringResource(R.string.perm_payment_refund_request_desc)
        PermissionCode.CUSTOMER_VIEW -> stringResource(R.string.perm_customer_view_desc)
        PermissionCode.INVENTORY_ADJUST -> stringResource(R.string.perm_inventory_adjust_desc)
        PermissionCode.REPORT_VIEW -> stringResource(R.string.perm_report_view_desc)
        PermissionCode.SETTINGS_MANAGE -> stringResource(R.string.perm_settings_manage_desc)
        PermissionCode.PRODUCTION_QUEUE_VIEW -> stringResource(R.string.perm_production_queue_view_desc)
        PermissionCode.PRODUCTION_WORKFLOW_CONFIGURE -> stringResource(R.string.perm_production_workflow_configure_desc)
        PermissionCode.PRODUCTION_STAGE_UPDATE -> stringResource(R.string.perm_production_stage_update_desc)
        PermissionCode.PRODUCTION_STAGE_REOPEN -> stringResource(R.string.perm_production_stage_reopen_desc)
        PermissionCode.PRODUCTION_TASK_MANAGE -> stringResource(R.string.perm_production_task_manage_desc)
        PermissionCode.PRODUCTION_QC_RECORD -> stringResource(R.string.perm_production_qc_record_desc)
        PermissionCode.PRODUCTION_QC_ACCEPT_FINDING -> stringResource(R.string.perm_production_qc_accept_finding_desc)
        PermissionCode.PRODUCTION_PACKING_CONFIRM -> stringResource(R.string.perm_production_packing_confirm_desc)
        PermissionCode.PRODUCTION_INCIDENT_REPORT -> stringResource(R.string.perm_production_incident_report_desc)
        PermissionCode.PRODUCTION_INCIDENT_MANAGE -> stringResource(R.string.perm_production_incident_manage_desc)
        PermissionCode.PRODUCTION_REWORK_MANAGE -> stringResource(R.string.perm_production_rework_manage_desc)
        PermissionCode.HANDOVER_EXECUTE -> stringResource(R.string.perm_handover_execute_desc)
        PermissionCode.HANDOVER_CANCEL -> stringResource(R.string.perm_handover_cancel_desc)
        PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE -> stringResource(R.string.perm_production_handover_payment_override_desc)
    }
}

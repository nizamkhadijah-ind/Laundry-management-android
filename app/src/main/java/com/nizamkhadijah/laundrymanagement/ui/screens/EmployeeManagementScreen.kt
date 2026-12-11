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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Phone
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementUiState

@Composable
fun EmployeeManagementScreen(
    activeUser: User?,
    uiState: EmployeeManagementUiState,
    onDisplayNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onCreateEmployee: () -> Unit,
    onDismissTemporaryPin: () -> Unit,
    onToggleEmployeeStatus: (User) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectEmployee: (User) -> Unit = {},
    onCloseEmployeeProfile: () -> Unit = {},
    onToggleEmployeePermission: (PermissionCode, Boolean) -> Unit = { _, _ -> },
    onRetryLoadEmployeePermissions: () -> Unit = {},
    onRequestResetEmployeePin: () -> Unit = {},
    onConfirmResetEmployeePin: () -> Unit = {},
    onDismissResetEmployeePinDialog: () -> Unit = {},
    onDismissResetTemporaryPin: () -> Unit = {}
) {
    if (activeUser?.role != UserRole.OWNER || activeUser.status != UserStatus.ACTIVE) {
        BackHandler(enabled = true) {
            onClose()
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(20.dp)
                .testTag("employee_mgmt_blocked"),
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
                        onClick = onClose,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("employee_mgmt_blocked_back_button")
                    ) {
                        Text(text = stringResource(R.string.employee_mgmt_back_cd))
                    }
                }
            }
        }
        return
    }

    val selectedProfile = uiState.selectedProfile
    if (selectedProfile != null) {
        EmployeeProfileScreen(
            activeUser = activeUser,
            profileState = selectedProfile,
            isUpdatingStatus = uiState.updatingEmployeeId == selectedProfile.employee.id,
            onBack = onCloseEmployeeProfile,
            onToggleStatus = onToggleEmployeeStatus,
            onTogglePermission = onToggleEmployeePermission,
            onRetryLoadPermissions = onRetryLoadEmployeePermissions,
            onRequestResetPin = onRequestResetEmployeePin,
            onConfirmResetPin = onConfirmResetEmployeePin,
            onDismissResetPinDialog = onDismissResetEmployeePinDialog,
            onDismissResetTemporaryPin = onDismissResetTemporaryPin,
            modifier = modifier
        )
        return
    }

    BackHandler(enabled = true) {
        onClose()
    }

    val focusManager = LocalFocusManager.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("employee_mgmt_screen"),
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
            item(key = "employee_mgmt_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("employee_mgmt_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.employee_mgmt_back_cd)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.employee_mgmt_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.employee_mgmt_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (uiState.revealedTemporaryPin != null && uiState.revealedEmployeeName != null) {
                item(key = "employee_temp_pin_reveal") {
                    TemporaryPinRevealCard(
                        employeeName = uiState.revealedEmployeeName,
                        temporaryPin = uiState.revealedTemporaryPin,
                        onDismiss = onDismissTemporaryPin
                    )
                }
            }

            item(key = "employee_create_form") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("employee_create_form_card"),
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
                                        imageVector = Icons.Outlined.PersonAdd,
                                        contentDescription = stringResource(R.string.employee_mgmt_form_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.employee_mgmt_form_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.employee_mgmt_form_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = LaundryTheme.colors.divider)

                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = LaundryTheme.colors.border,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        )

                        OutlinedTextField(
                            value = uiState.displayName,
                            onValueChange = onDisplayNameChange,
                            enabled = !uiState.isCreating,
                            singleLine = true,
                            label = { Text(stringResource(R.string.employee_mgmt_name_label)) },
                            placeholder = { Text(stringResource(R.string.employee_mgmt_name_placeholder)) },
                            isError = uiState.nameError != null,
                            supportingText = uiState.nameError?.let { err ->
                                { Text(err, modifier = Modifier.testTag("employee_name_error")) }
                            },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            colors = fieldColors,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("employee_name_input")
                        )

                        OutlinedTextField(
                            value = uiState.phone,
                            onValueChange = onPhoneChange,
                            enabled = !uiState.isCreating,
                            singleLine = true,
                            label = { Text(stringResource(R.string.employee_mgmt_phone_label)) },
                            placeholder = { Text(stringResource(R.string.employee_mgmt_phone_placeholder)) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    onCreateEmployee()
                                }
                            ),
                            colors = fieldColors,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("employee_phone_input")
                        )

                        if (!uiState.feedbackErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = LaundryTheme.shapes.button,
                                color = LaundryTheme.colors.errorContainer,
                                border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("employee_mgmt_error_banner")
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
                                        text = uiState.feedbackErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LaundryTheme.colors.onErrorContainer
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onCreateEmployee()
                            },
                            enabled = !uiState.isCreating,
                            shape = LaundryTheme.shapes.button,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("employee_create_button")
                        ) {
                            if (uiState.isCreating) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .testTag("employee_create_progress"),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.employee_mgmt_creating_button),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.employee_mgmt_create_button),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }
                    }
                }
            }

            item(key = "employee_list_header") {
                SectionHeader(
                    title = stringResource(R.string.employee_list_title),
                    trailingLabel = stringResource(R.string.employee_list_count_badge, uiState.employees.size)
                )
            }

            if (uiState.isLoading && uiState.employees.isEmpty()) {
                item(key = "employee_list_loading") {
                    LoadingStateCard(
                        message = stringResource(R.string.state_loading_title),
                        description = stringResource(R.string.state_loading_desc)
                    )
                }
            } else if (uiState.employees.isEmpty()) {
                item(key = "employee_list_empty") {
                    EmptyStateCard(
                        icon = Icons.Outlined.Badge,
                        title = stringResource(R.string.employee_list_empty_title),
                        description = stringResource(R.string.employee_list_empty_desc),
                        modifier = Modifier.testTag("employee_list_empty_card")
                    )
                }
            } else {
                items(
                    items = uiState.employees,
                    key = { it.id }
                ) { employee ->
                    EmployeeListItemCard(
                        employee = employee,
                        isUpdating = uiState.updatingEmployeeId == employee.id,
                        onSelect = { onSelectEmployee(employee) },
                        onToggleStatus = { onToggleEmployeeStatus(employee) }
                    )
                }
            }

            item(key = "employee_mgmt_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun TemporaryPinRevealCard(
    employeeName: String,
    temporaryPin: String,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("employee_temp_pin_card"),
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
                    text = stringResource(R.string.employee_temp_pin_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Text(
                text = stringResource(R.string.employee_temp_pin_subtitle, employeeName),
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
                        modifier = Modifier.testTag("employee_temp_pin_value")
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
                    .testTag("employee_temp_pin_dismiss_button")
            ) {
                Text(text = stringResource(R.string.employee_temp_pin_dismiss))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmployeeListItemCard(
    employee: User,
    isUpdating: Boolean,
    onSelect: () -> Unit,
    onToggleStatus: () -> Unit
) {
    val isActive = employee.status == UserStatus.ACTIVE
    Card(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("employee_card_${employee.id}"),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = employee.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!employee.phone.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = employee.phone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.employee_card_profile_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.employee_status_active else R.string.employee_status_inactive
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (employee.mustChangePin) {
                    StatusIndicator(
                        label = stringResource(R.string.employee_must_change_pin_badge),
                        tone = StatusTone.WARNING,
                        modifier = Modifier.testTag("employee_must_change_pin_badge_${employee.id}")
                    )
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                OutlinedButton(
                    onClick = onToggleStatus,
                    enabled = !isUpdating,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("employee_toggle_status_${employee.id}")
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
}

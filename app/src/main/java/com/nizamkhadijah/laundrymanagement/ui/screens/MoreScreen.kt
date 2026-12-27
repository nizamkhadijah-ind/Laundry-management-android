package com.nizamkhadijah.laundrymanagement.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.platform.testTag
import com.nizamkhadijah.laundrymanagement.debuglicense.DebugH2LicenseFeature
import com.nizamkhadijah.laundrymanagement.diagnostics.DebugSqliteDiagnosticsFeature
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusSnapshot
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.LocalLicenseUiState

@Composable
fun MoreScreen(
    activeUser: User? = null,
    registeredDevice: RegisteredDevice? = null,
    activeSession: UserSession? = null,
    autoLockSettings: AutoLockSettings = AutoLockSettings(),
    settingsFeedbackMessage: String? = null,
    licenseUiState: LocalLicenseUiState = LocalLicenseUiState(),
    onLockSession: () -> Unit = {},
    onSwitchUser: () -> Unit = {},
    onLogout: () -> Unit = {},
    onSelectIdleAutoLock: (AutoLockDurationOption) -> Unit = {},
    onSelectBackgroundAutoLock: (AutoLockDurationOption) -> Unit = {},
    onOpenEmployeeManagement: () -> Unit = {},
    onOpenOnboardingProgress: () -> Unit = {},
    onOpenServiceCatalog: () -> Unit = {},
    onOpenBackupRestore: () -> Unit = {},
    onOpenReminders: () -> Unit = {},
    onOpenReports: () -> Unit = {},
    unreadNotificationCount: Int = 0,
    onOpenSqliteDiagnostics: () -> Unit = {},
    onOpenDeveloperTools: () -> Unit = {},
    onOpenTenantRegistration: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(
                horizontal = if (isWideTablet) 24.dp else 16.dp,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "more_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.more_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.more_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isWideTablet) {
                item(key = "more_tablet_columns") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            SessionSecurityGroup(
                                activeUser = activeUser,
                                registeredDevice = registeredDevice,
                                activeSession = activeSession,
                                onLockSession = onLockSession,
                                onSwitchUser = onSwitchUser,
                                onLogout = onLogout
                            )
                            OperationsModuleGroup(
                                onOpenServiceCatalog = onOpenServiceCatalog,
                                onOpenReminders = onOpenReminders,
                                onOpenReports = onOpenReports,
                                unreadNotificationCount = unreadNotificationCount
                            )
                            AppInfoCard()
                            if (DebugSqliteDiagnosticsFeature.isAvailable) {
                                DebugSqliteDiagnosticsFeature.MoreEntryCard(
                                    onClick = onOpenSqliteDiagnostics
                                )
                            }
                            if (DebugH2LicenseFeature.isAvailable) {
                                DebugH2LicenseFeature.MoreEntryCard(
                                    onClick = onOpenDeveloperTools
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            if (isActiveOwner) {
                                OwnerEmployeeManagementGroup(
                                    onOpenEmployeeManagement = onOpenEmployeeManagement
                                )
                                OwnerOnboardingProgressGroup(
                                    onOpenOnboardingProgress = onOpenOnboardingProgress
                                )
                                OwnerBackupRestoreGroup(
                                    onOpenBackupRestore = onOpenBackupRestore
                                )
                            }
                            AutoLockPolicyGroup(
                                activeUser = activeUser,
                                autoLockSettings = autoLockSettings,
                                feedbackMessage = settingsFeedbackMessage,
                                onSelectIdleAutoLock = onSelectIdleAutoLock,
                                onSelectBackgroundAutoLock = onSelectBackgroundAutoLock
                            )
                            TeamPartnerModuleGroup()
                            LocalLicenseStatusGroup(
                                licenseUiState = licenseUiState,
                                isActiveOwner = isActiveOwner,
                                onOpenTenantRegistration = onOpenTenantRegistration
                            )
                            BusinessSettingsGroup()
                        }
                    }
                }
            } else {
                item(key = "session_security_group") {
                    SessionSecurityGroup(
                        activeUser = activeUser,
                        registeredDevice = registeredDevice,
                        activeSession = activeSession,
                        onLockSession = onLockSession,
                        onSwitchUser = onSwitchUser,
                        onLogout = onLogout
                    )
                }

                if (isActiveOwner) {
                    item(key = "owner_employee_management_group") {
                        OwnerEmployeeManagementGroup(
                            onOpenEmployeeManagement = onOpenEmployeeManagement
                        )
                    }
                    item(key = "owner_onboarding_progress_group") {
                        OwnerOnboardingProgressGroup(
                            onOpenOnboardingProgress = onOpenOnboardingProgress
                        )
                    }
                    item(key = "owner_backup_restore_group") {
                        OwnerBackupRestoreGroup(
                            onOpenBackupRestore = onOpenBackupRestore
                        )
                    }
                }

                item(key = "autolock_policy_group") {
                    AutoLockPolicyGroup(
                        activeUser = activeUser,
                        autoLockSettings = autoLockSettings,
                        feedbackMessage = settingsFeedbackMessage,
                        onSelectIdleAutoLock = onSelectIdleAutoLock,
                        onSelectBackgroundAutoLock = onSelectBackgroundAutoLock
                    )
                }

                item(key = "operations_group") {
                    OperationsModuleGroup(
                        onOpenServiceCatalog = onOpenServiceCatalog,
                        onOpenReminders = onOpenReminders,
                        onOpenReports = onOpenReports,
                        unreadNotificationCount = unreadNotificationCount
                    )
                }

                item(key = "team_partner_group") {
                    TeamPartnerModuleGroup()
                }

                item(key = "local_license_status_group") {
                    LocalLicenseStatusGroup(
                        licenseUiState = licenseUiState,
                        isActiveOwner = isActiveOwner,
                        onOpenTenantRegistration = onOpenTenantRegistration
                    )
                }

                item(key = "business_settings_group") {
                    BusinessSettingsGroup()
                }

                item(key = "app_info") {
                    AppInfoCard()
                }

                if (DebugSqliteDiagnosticsFeature.isAvailable) {
                    item(key = "debug_sqlite_diagnostics") {
                        DebugSqliteDiagnosticsFeature.MoreEntryCard(
                            onClick = onOpenSqliteDiagnostics
                        )
                    }
                }

                if (DebugH2LicenseFeature.isAvailable) {
                    item(key = "debug_developer_tools") {
                        DebugH2LicenseFeature.MoreEntryCard(
                            onClick = onOpenDeveloperTools
                        )
                    }
                }
            }

            item(key = "more_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionSecurityGroup(
    activeUser: User?,
    registeredDevice: RegisteredDevice?,
    activeSession: UserSession?,
    onLockSession: () -> Unit,
    onSwitchUser: () -> Unit,
    onLogout: () -> Unit
) {
    val activeBadge = if (activeSession != null || activeUser != null) {
        stringResource(R.string.more_session_active_badge)
    } else {
        null
    }
    val roleLabel = when (activeUser?.role) {
        UserRole.OWNER -> stringResource(R.string.role_owner_label)
        UserRole.EMPLOYEE -> stringResource(R.string.role_employee_label)
        null -> stringResource(R.string.placeholder_value_dash)
    }
    val userDisplay = if (activeUser != null) {
        "${activeUser.displayName} ($roleLabel)"
    } else {
        stringResource(R.string.placeholder_value_dash)
    }
    val deviceDisplay = if (registeredDevice != null) {
        val typeText = when (registeredDevice.deviceType) {
            DeviceType.PHONE -> "HP"
            DeviceType.TABLET -> "Tablet"
            DeviceType.OTHER -> "Lainnya"
        }
        if (registeredDevice.isPrimary) {
            stringResource(R.string.more_session_device_primary_value, registeredDevice.deviceName, typeText)
        } else {
            "${registeredDevice.deviceName} ($typeText)"
        }
    } else {
        stringResource(R.string.placeholder_value_dash)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.more_group_session_security),
            trailingLabel = activeBadge
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("more_session_security_card"),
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
                InfoRow(
                    label = stringResource(R.string.more_session_user_label),
                    value = userDisplay
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                InfoRow(
                    label = stringResource(R.string.more_session_device_label),
                    value = deviceDisplay
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onLockSession,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("more_lock_session_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.more_session_action_lock),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(text = stringResource(R.string.more_session_action_lock))
                    }

                    FilledTonalButton(
                        onClick = onSwitchUser,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("more_switch_user_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = stringResource(R.string.more_session_action_switch),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(text = stringResource(R.string.more_session_action_switch))
                    }

                    OutlinedButton(
                        onClick = onLogout,
                        shape = LaundryTheme.shapes.button,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = LaundryTheme.colors.error
                        ),
                        border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("more_logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = stringResource(R.string.more_session_action_logout),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(text = stringResource(R.string.more_session_action_logout))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoLockPolicyGroup(
    activeUser: User?,
    autoLockSettings: AutoLockSettings,
    feedbackMessage: String?,
    onSelectIdleAutoLock: (AutoLockDurationOption) -> Unit,
    onSelectBackgroundAutoLock: (AutoLockDurationOption) -> Unit
) {
    val isOwner = activeUser?.role == UserRole.OWNER
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("more_autolock_card"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("more_autolock_header"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhonelinkLock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.more_autolock_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(R.string.more_autolock_owner_only_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Tutup pengaturan Auto-Lock" else "Buka pengaturan Auto-Lock",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                if (!isOwner) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("more_autolock_owner_only_notice")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhonelinkLock,
                                contentDescription = stringResource(R.string.cd_state_icon),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.more_autolock_owner_only_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.more_autolock_idle_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_autolock_idle_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AutoLockOptionRow(
                        selectedOption = autoLockSettings.idleTimeout,
                        enabled = isOwner,
                        tagPrefix = "idle_autolock_option",
                        onSelect = onSelectIdleAutoLock
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.more_autolock_background_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_autolock_background_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AutoLockOptionRow(
                        selectedOption = autoLockSettings.backgroundTimeout,
                        enabled = isOwner,
                        tagPrefix = "background_autolock_option",
                        onSelect = onSelectBackgroundAutoLock
                    )
                }

                Text(
                    text = stringResource(R.string.more_autolock_cold_start_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!feedbackMessage.isNullOrBlank()) {
                    Surface(
                        color = LaundryTheme.colors.errorContainer,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("more_autolock_feedback")
                    ) {
                        Text(
                            text = feedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoLockOptionRow(
    selectedOption: AutoLockDurationOption,
    enabled: Boolean,
    tagPrefix: String,
    onSelect: (AutoLockDurationOption) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AutoLockOptionChip(
            label = stringResource(R.string.more_autolock_option_5m),
            selected = selectedOption == AutoLockDurationOption.FIVE_MINUTES,
            enabled = enabled,
            tag = "${tagPrefix}_5m",
            onClick = { onSelect(AutoLockDurationOption.FIVE_MINUTES) }
        )
        AutoLockOptionChip(
            label = stringResource(R.string.more_autolock_option_10m),
            selected = selectedOption == AutoLockDurationOption.TEN_MINUTES,
            enabled = enabled,
            tag = "${tagPrefix}_10m",
            onClick = { onSelect(AutoLockDurationOption.TEN_MINUTES) }
        )
        AutoLockOptionChip(
            label = stringResource(R.string.more_autolock_option_never),
            selected = selectedOption == AutoLockDurationOption.NEVER,
            enabled = enabled,
            tag = "${tagPrefix}_never",
            onClick = { onSelect(AutoLockDurationOption.NEVER) }
        )
    }
}

@Composable
private fun AutoLockOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(text = label) },
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
    )
}

@Composable
private fun OperationsModuleGroup(
    onOpenServiceCatalog: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenReports: () -> Unit,
    unreadNotificationCount: Int
) {
    val upcomingLabel = stringResource(R.string.more_status_upcoming)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.more_group_operations)
        )
        Card(
            onClick = onOpenReports,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .minimumInteractiveComponentSize()
                .testTag("more_reports_button"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Assessment,
                            contentDescription = stringResource(R.string.more_item_reports_title),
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
                        text = stringResource(R.string.more_item_reports_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_item_reports_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = stringResource(R.string.more_item_reports_badge),
                    tone = StatusTone.INFO
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.more_item_reports_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Card(
            onClick = onOpenReminders,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .minimumInteractiveComponentSize()
                .testTag("more_reminders_button"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = stringResource(R.string.more_item_reminders_title),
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
                        text = stringResource(R.string.more_item_reminders_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_item_reminders_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = if (unreadNotificationCount > 0) {
                        "$unreadNotificationCount baru"
                    } else {
                        stringResource(R.string.more_item_reminders_badge)
                    },
                    tone = if (unreadNotificationCount > 0) StatusTone.WARNING else StatusTone.INFO
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.more_item_reminders_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Card(
            onClick = onOpenServiceCatalog,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .minimumInteractiveComponentSize()
                .testTag("more_service_catalog_button"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.LocalOffer,
                            contentDescription = stringResource(R.string.more_item_services),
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
                        text = stringResource(R.string.more_item_services),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_item_services_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusIndicator(
                    label = stringResource(R.string.more_service_catalog_badge),
                    tone = StatusTone.INFO
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.more_item_services),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Inventory2,
                            contentDescription = stringResource(R.string.more_item_inventory),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.more_item_inventory),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_item_inventory_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusIndicator(
                    label = upcomingLabel,
                    tone = StatusTone.NEUTRAL
                )
            }
        }
    }
}

@Composable
private fun OwnerEmployeeManagementGroup(
    onOpenEmployeeManagement: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.more_group_team),
            trailingLabel = stringResource(R.string.more_autolock_owner_only_badge)
        )
        Card(
            onClick = onOpenEmployeeManagement,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .minimumInteractiveComponentSize()
                .testTag("more_manage_employees_button"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Badge,
                            contentDescription = stringResource(R.string.more_manage_employees_title),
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
                        text = stringResource(R.string.more_manage_employees_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_manage_employees_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusIndicator(
                    label = stringResource(R.string.more_manage_employees_badge),
                    tone = StatusTone.INFO
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.more_manage_employees_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun OwnerOnboardingProgressGroup(
    onOpenOnboardingProgress: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.more_group_settings),
            trailingLabel = stringResource(R.string.more_autolock_owner_only_badge)
        )
        Card(
            onClick = onOpenOnboardingProgress,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .minimumInteractiveComponentSize()
                .testTag("more_onboarding_progress_button"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Checklist,
                            contentDescription = stringResource(R.string.more_onboarding_progress_title),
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
                        text = stringResource(R.string.more_onboarding_progress_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_onboarding_progress_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusIndicator(
                    label = stringResource(R.string.more_onboarding_progress_badge),
                    tone = StatusTone.INFO
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.more_onboarding_progress_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TeamPartnerModuleGroup() {
    ModuleGroupCard(
        groupTitle = stringResource(R.string.more_item_partner),
        items = listOf(
            ModuleRowSpec(
                icon = Icons.Outlined.VerifiedUser,
                title = stringResource(R.string.more_item_partner),
                description = stringResource(R.string.more_item_partner_desc)
            )
        )
    )
}

@Composable
private fun OwnerBackupRestoreGroup(
    onOpenBackupRestore: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.more_group_backup_title),
            trailingLabel = stringResource(R.string.more_autolock_owner_only_badge)
        )
        Card(
            onClick = onOpenBackupRestore,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .minimumInteractiveComponentSize()
                .testTag("more_backup_restore_button"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Backup,
                            contentDescription = stringResource(R.string.more_item_backup_restore_title),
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
                        text = stringResource(R.string.more_item_backup_restore_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.more_item_backup_restore_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusIndicator(
                    label = stringResource(R.string.more_item_backup_restore_badge),
                    tone = StatusTone.INFO
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.more_item_backup_restore_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun BusinessSettingsGroup() {
    ModuleGroupCard(
        groupTitle = stringResource(R.string.more_group_settings),
        items = listOf(
            ModuleRowSpec(
                icon = Icons.Outlined.Storefront,
                title = stringResource(R.string.more_item_business_profile),
                description = stringResource(R.string.more_item_business_profile_desc)
            )
        )
    )
}

private data class ModuleRowSpec(
    val icon: ImageVector,
    val title: String,
    val description: String
)

@Composable
private fun ModuleGroupCard(
    groupTitle: String,
    items: List<ModuleRowSpec>
) {
    val upcomingLabel = stringResource(R.string.more_status_upcoming)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = groupTitle,
            trailingLabel = upcomingLabel
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, spec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = spec.icon,
                                    contentDescription = spec.title,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = spec.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = spec.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        StatusIndicator(
                            label = upcomingLabel,
                            tone = StatusTone.NEUTRAL
                        )
                    }

                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppInfoCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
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
            Text(
                text = stringResource(R.string.app_info_section),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            InfoRow(
                label = stringResource(R.string.app_info_name_label),
                value = stringResource(R.string.app_name)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_id_label),
                value = stringResource(R.string.app_info_id_value)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_stage_label),
                value = stringResource(R.string.app_info_stage_value)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_locale_label),
                value = stringResource(R.string.app_info_locale_value)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_memory_label),
                value = stringResource(R.string.app_info_memory_value)
            )
        }
    }
}

@Composable
private fun LocalLicenseStatusGroup(
    licenseUiState: LocalLicenseUiState,
    isActiveOwner: Boolean,
    onOpenTenantRegistration: () -> Unit
) {
    val snapshot = licenseUiState.snapshot
    val category = snapshot?.statusCategory ?: H2LocalLicenseStatusCategory.NOT_AVAILABLE

    val (badgeLabel, badgeTone, description) = if (licenseUiState.isLoading && snapshot == null) {
        Triple(
            stringResource(R.string.more_license_status_loading),
            StatusTone.NEUTRAL,
            stringResource(R.string.state_loading_desc)
        )
    } else {
        when (category) {
            H2LocalLicenseStatusCategory.NOT_AVAILABLE -> Triple(
                stringResource(R.string.more_license_status_not_available),
                StatusTone.WARNING,
                stringResource(R.string.more_license_desc_not_available)
            )
            H2LocalLicenseStatusCategory.VALID -> {
                val modeText = when (snapshot?.orderCreateMode) {
                    H2OrderCreateMode.UNLIMITED -> stringResource(R.string.more_license_mode_unlimited)
                    H2OrderCreateMode.PARTNER_CREDIT -> stringResource(R.string.more_license_mode_partner_credit)
                    null -> stringResource(R.string.placeholder_value_dash)
                }
                Triple(
                    stringResource(R.string.more_license_status_valid),
                    StatusTone.SUCCESS,
                    stringResource(R.string.more_license_desc_valid, modeText)
                )
            }
            H2LocalLicenseStatusCategory.EXPIRED -> Triple(
                stringResource(R.string.more_license_status_expired),
                StatusTone.ERROR,
                stringResource(R.string.more_license_desc_expired)
            )
            H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED -> {
                val statusLabel = (snapshot?.failure as? H2VerificationFailure.LicenseStatusNotActive)
                    ?.status
                    ?.name
                    ?: "NONAKTIF"
                Triple(
                    stringResource(R.string.more_license_status_revoked),
                    StatusTone.ERROR,
                    stringResource(R.string.more_license_desc_revoked, statusLabel)
                )
            }
            H2LocalLicenseStatusCategory.INVALID -> {
                val reason = snapshot?.failure?.reason ?: stringResource(R.string.placeholder_value_dash)
                Triple(
                    stringResource(R.string.more_license_status_invalid),
                    StatusTone.ERROR,
                    stringResource(R.string.more_license_desc_invalid, reason)
                )
            }
        }
    }

    val infraNote: String? = snapshot?.let { current ->
        when {
            !current.isSigningKeyTrustConfigured && !current.isSyncEndpointConfigured ->
                stringResource(R.string.more_license_infra_unconfigured_note)
            current.isSigningKeyTrustConfigured && !current.isSyncEndpointConfigured ->
                stringResource(R.string.more_license_endpoint_unconfigured_note)
            !current.isSigningKeyTrustConfigured && current.isSyncEndpointConfigured ->
                stringResource(R.string.more_license_trust_unconfigured_note)
            else -> null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.more_group_license)
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("more_license_status_card"),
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.VerifiedUser,
                                contentDescription = stringResource(R.string.more_group_license),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    StatusIndicator(
                        label = badgeLabel,
                        tone = badgeTone,
                        modifier = Modifier.testTag("more_license_status_badge")
                    )
                }

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (snapshot != null && category == H2LocalLicenseStatusCategory.VALID) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    InfoRow(
                        label = stringResource(R.string.more_license_package_label),
                        value = snapshot.packageCode ?: stringResource(R.string.placeholder_value_dash)
                    )
                    InfoRow(
                        label = stringResource(R.string.more_license_version_label),
                        value = snapshot.licenseVersion?.let { "v$it" }
                            ?: stringResource(R.string.placeholder_value_dash)
                    )
                    InfoRow(
                        label = stringResource(R.string.more_license_offline_until_label),
                        value = snapshot.effectiveOfflineExpiresAtMillis?.let {
                            M2Formatting.formatTimestamp(it)
                        } ?: stringResource(R.string.placeholder_value_dash)
                    )
                }

                if (infraNote != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("more_license_status_infra_note")
                    ) {
                        Text(
                            text = infraNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                if (isActiveOwner) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FilledTonalButton(
                        onClick = onOpenTenantRegistration,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("more_open_tenant_registration_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCode2,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.more_license_open_registration_cta)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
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
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}

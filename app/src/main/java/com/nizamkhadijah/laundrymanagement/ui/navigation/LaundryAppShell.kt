package com.nizamkhadijah.laundrymanagement.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.debuglicense.DebugH2LicenseFeature
import com.nizamkhadijah.laundrymanagement.diagnostics.DebugSqliteDiagnosticsFeature
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.ui.components.AppTopBar
import com.nizamkhadijah.laundrymanagement.ui.components.OfflineIndicator
import com.nizamkhadijah.laundrymanagement.ui.screens.BackupRestoreScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.CustomersScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.EmployeeManagementScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.FinanceScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.HomeScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.MoreScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.OnboardingProgressScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.OrdersScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.ReminderNotificationHubScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.ReminderUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.ReportScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.ServiceCatalogScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.TenantRegistrationQrScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.TenantRegistrationUiActions
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerManagementUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.LocalLicenseUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingProgressUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderHubTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderNotificationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReportUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.TenantRegistrationUiState

internal enum class NavigationLayoutMode {
    BOTTOM_BAR,
    RAIL,
    EXTENDED_RAIL
}

internal fun resolveNavigationLayoutMode(
    windowWidth: Dp,
    windowHeight: Dp
): NavigationLayoutMode {
    val isLandscape = windowWidth > windowHeight
    if (!isLandscape) {
        return NavigationLayoutMode.BOTTOM_BAR
    }
    return when {
        windowWidth >= 840.dp && windowHeight >= 480.dp -> NavigationLayoutMode.EXTENDED_RAIL
        windowWidth >= 600.dp -> NavigationLayoutMode.RAIL
        else -> NavigationLayoutMode.BOTTOM_BAR
    }
}

@Composable
fun LaundryAppShell(
    selectedDestination: MainDestination,
    onSelectDestination: (MainDestination) -> Unit,
    homeUiState: HomeUiState,
    onRefreshHome: () -> Unit = {},
    onRetryHomeCashInToday: () -> Unit = {},
    onRetryHomeOrdersToday: () -> Unit = {},
    selectedOrderFilter: OrderFilter,
    onSelectOrderFilter: (OrderFilter) -> Unit,
    onOpenOrdersWithFilter: (OrderFilter) -> Unit,
    customerSearchQuery: String,
    onCustomerSearchQueryChange: (String) -> Unit,
    activeUser: User? = null,
    registeredDevice: RegisteredDevice? = null,
    activeSession: UserSession? = null,
    autoLockSettings: AutoLockSettings = AutoLockSettings(),
    settingsFeedbackMessage: String? = null,
    licenseUiState: LocalLicenseUiState = LocalLicenseUiState(),
    onUserInteraction: () -> Unit = {},
    onLockSession: () -> Unit = {},
    onSwitchUser: () -> Unit = {},
    onLogout: () -> Unit = {},
    onSelectIdleAutoLock: (AutoLockDurationOption) -> Unit = {},
    onSelectBackgroundAutoLock: (AutoLockDurationOption) -> Unit = {},
    employeeManagementUiState: EmployeeManagementUiState = EmployeeManagementUiState(),
    onOpenEmployeeManagement: () -> Unit = {},
    onCloseEmployeeManagement: () -> Unit = {},
    onEmployeeNameChange: (String) -> Unit = {},
    onEmployeePhoneChange: (String) -> Unit = {},
    onCreateEmployee: () -> Unit = {},
    onDismissTemporaryPin: () -> Unit = {},
    onToggleEmployeeStatus: (User) -> Unit = {},
    onSelectEmployee: (User) -> Unit = {},
    onCloseEmployeeProfile: () -> Unit = {},
    onToggleEmployeePermission: (PermissionCode, Boolean) -> Unit = { _, _ -> },
    onRetryLoadEmployeePermissions: () -> Unit = {},
    onRequestResetEmployeePin: () -> Unit = {},
    onConfirmResetEmployeePin: () -> Unit = {},
    onDismissResetEmployeePinDialog: () -> Unit = {},
    onDismissResetTemporaryPin: () -> Unit = {},
    onboardingProgressUiState: OnboardingProgressUiState = OnboardingProgressUiState(),
    onOpenOnboardingProgress: () -> Unit = {},
    onCloseOnboardingProgress: () -> Unit = {},
    onRetryOnboardingProgress: () -> Unit = {},
    onStartOnboardingStep: (OnboardingStepCode) -> Unit = {},
    onCompleteOnboardingStep: (OnboardingStepCode) -> Unit = {},
    onRequestSkipOnboardingStep: (OnboardingStepCode) -> Unit = {},
    onConfirmSkipOnboardingStep: () -> Unit = {},
    onDismissOnboardingSkipDialog: () -> Unit = {},
    onResumeSkippedOnboardingStep: (OnboardingStepCode) -> Unit = {},
    customerManagementUiState: CustomerManagementUiState = CustomerManagementUiState(),
    customerUiActions: CustomerUiActions = CustomerUiActions(),
    serviceCatalogUiState: ServiceCatalogUiState = ServiceCatalogUiState(),
    serviceCatalogUiActions: ServiceCatalogUiActions = ServiceCatalogUiActions(),
    orderCreationUiState: OrderCreationUiState = OrderCreationUiState(),
    orderCreationUiActions: OrderCreationUiActions = OrderCreationUiActions(),
    receiptUiState: ReceiptUiState = ReceiptUiState(),
    receiptUiActions: ReceiptUiActions = ReceiptUiActions(),
    orderExtendedPaymentUiState: com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentUiState = com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentUiState(),
    orderExtendedPaymentActions: com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions = com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions(),
    financeUiState: FinanceUiState = FinanceUiState(),
    onRefreshFinance: () -> Unit = {},
    onRetryFinanceCashBalance: () -> Unit = {},
    onRetryFinancePendingPayments: () -> Unit = {},
    financeUiActions: com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions = com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions(),
    databaseProvider: () -> AppDatabase? = { null },
    databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null },
    h2LicenseVerificationServiceProvider: () -> H2LicenseVerificationService? = { null },
    h2JcsCanonicalizerProvider: () -> H2JcsCanonicalizer? = { null },
    onLicenseStateChanged: () -> Unit = {},
    backupUiState: BackupUiState = BackupUiState(),
    backupUiActions: BackupUiActions = BackupUiActions(),
    reminderUiState: ReminderNotificationUiState = ReminderNotificationUiState(),
    reminderUiActions: ReminderUiActions = ReminderUiActions(),
    reportUiState: ReportUiState = ReportUiState(),
    reportUiActions: ReportUiActions = ReportUiActions(),
    tenantRegistrationUiState: TenantRegistrationUiState = TenantRegistrationUiState(),
    tenantRegistrationUiActions: TenantRegistrationUiActions = TenantRegistrationUiActions()
) {
    var isSqliteDiagnosticsOpen by rememberSaveable { mutableStateOf(false) }
    var isDeveloperToolsOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(activeUser?.id, activeSession?.id) {
        isSqliteDiagnosticsOpen = false
        isDeveloperToolsOpen = false
    }

    val isFinanceAllowed = canAccessFinance(activeUser, activeSession)
    val visibleDestinations = visibleDestinationsFor(activeUser, activeSession)
    val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE

    LaunchedEffect(
        activeUser?.id,
        activeUser?.businessId,
        activeUser?.role,
        activeUser?.status,
        activeSession?.id,
        activeSession?.businessId,
        activeSession?.userId,
        activeSession?.status,
        selectedDestination
    ) {
        if (selectedDestination == MainDestination.KEUANGAN && !isFinanceAllowed) {
            onSelectDestination(MainDestination.BERANDA)
        }
    }
    val isOrderCreationVisible = selectedDestination == MainDestination.PESANAN &&
        orderCreationUiState.isCreatingOrder
    val isOrderDetailVisible = selectedDestination == MainDestination.PESANAN &&
        !isOrderCreationVisible &&
        orderCreationUiState.isOrderDetailVisible
    val isReminderHubVisible = reminderUiState.isOpen && activeUser != null
    val isOnboardingProgressVisible = !isReminderHubVisible &&
        onboardingProgressUiState.isOpen && isActiveOwner
    val isServiceCatalogVisible = !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        selectedDestination == MainDestination.LAINNYA &&
        serviceCatalogUiState.isOpen
    val isEmployeeManagementVisible = !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        !isServiceCatalogVisible &&
        selectedDestination == MainDestination.LAINNYA &&
        employeeManagementUiState.isOpen &&
        isActiveOwner
    val isBackupRestoreVisible = !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        !isServiceCatalogVisible &&
        !isEmployeeManagementVisible &&
        selectedDestination == MainDestination.LAINNYA &&
        backupUiState.isOpen &&
        isActiveOwner
    val isReportVisible = !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        !isServiceCatalogVisible &&
        !isEmployeeManagementVisible &&
        !isBackupRestoreVisible &&
        selectedDestination == MainDestination.LAINNYA &&
        reportUiState.isOpen
    val isSqliteDiagnosticsVisible = DebugSqliteDiagnosticsFeature.isAvailable &&
        isSqliteDiagnosticsOpen &&
        !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        !isServiceCatalogVisible &&
        !isEmployeeManagementVisible &&
        !isBackupRestoreVisible &&
        !isReportVisible &&
        selectedDestination == MainDestination.LAINNYA
    val isDeveloperToolsVisible = DebugH2LicenseFeature.isAvailable &&
        isDeveloperToolsOpen &&
        !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        !isServiceCatalogVisible &&
        !isEmployeeManagementVisible &&
        !isBackupRestoreVisible &&
        !isReportVisible &&
        !isSqliteDiagnosticsVisible &&
        selectedDestination == MainDestination.LAINNYA

    val isTenantRegistrationVisible = tenantRegistrationUiState.isOpen &&
        isActiveOwner &&
        !isReminderHubVisible &&
        !isOnboardingProgressVisible &&
        !isServiceCatalogVisible &&
        !isEmployeeManagementVisible &&
        !isBackupRestoreVisible &&
        !isReportVisible &&
        !isSqliteDiagnosticsVisible &&
        !isDeveloperToolsVisible &&
        selectedDestination == MainDestination.LAINNYA

    BackHandler(
        enabled = selectedDestination != MainDestination.BERANDA &&
            !isOrderCreationVisible &&
            !isOrderDetailVisible &&
            !isEmployeeManagementVisible &&
            !isServiceCatalogVisible &&
            !isBackupRestoreVisible &&
            !isReportVisible &&
            !isOnboardingProgressVisible &&
            !isReminderHubVisible &&
            !isSqliteDiagnosticsVisible &&
            !isDeveloperToolsVisible &&
            !isTenantRegistrationVisible
    ) {
        onUserInteraction()
        onSelectDestination(MainDestination.BERANDA)
    }

    val handleSelectDestination: (MainDestination) -> Unit = { dest ->
        onUserInteraction()
        if (dest == MainDestination.KEUANGAN && !isFinanceAllowed) {
            if (selectedDestination == MainDestination.KEUANGAN) {
                onSelectDestination(MainDestination.BERANDA)
            }
        } else {
            if (reminderUiState.isOpen) {
                reminderUiActions.onCloseHub()
            }
            if (onboardingProgressUiState.isOpen) {
                onCloseOnboardingProgress()
            }
            if (dest != MainDestination.LAINNYA && employeeManagementUiState.isOpen) {
                onCloseEmployeeManagement()
            }
            if (dest != MainDestination.LAINNYA && serviceCatalogUiState.isOpen) {
                serviceCatalogUiActions.onCloseCatalog()
            }
            if (dest != MainDestination.LAINNYA && backupUiState.isOpen && !backupUiState.isRunning) {
                backupUiActions.onCloseBackupRestore()
            }
            if (dest != MainDestination.LAINNYA && reportUiState.isOpen && !reportUiState.exportInProgress) {
                reportUiActions.onCloseReports()
            }
            if (dest != MainDestination.LAINNYA && isSqliteDiagnosticsOpen) {
                isSqliteDiagnosticsOpen = false
            }
            if (dest != MainDestination.LAINNYA && isDeveloperToolsOpen) {
                isDeveloperToolsOpen = false
            }
            if (dest != MainDestination.LAINNYA && tenantRegistrationUiState.isOpen) {
                tenantRegistrationUiActions.onCloseScreen()
            }
            onSelectDestination(dest)
        }
    }
    val handleSelectOrderFilter: (OrderFilter) -> Unit = { filter ->
        onUserInteraction()
        onSelectOrderFilter(filter)
    }
    val handleOpenOrdersWithFilter: (OrderFilter) -> Unit = { filter ->
        onUserInteraction()
        onOpenOrdersWithFilter(filter)
    }
    val handleCustomerSearchChange: (String) -> Unit = { query ->
        onUserInteraction()
        onCustomerSearchQueryChange(query)
    }
    val handleOpenEmployeeManagement: () -> Unit = {
        onUserInteraction()
        onOpenEmployeeManagement()
    }
    val handleCloseEmployeeManagement: () -> Unit = {
        onUserInteraction()
        onCloseEmployeeManagement()
    }
    val handleEmployeeNameChange: (String) -> Unit = { value ->
        onUserInteraction()
        onEmployeeNameChange(value)
    }
    val handleEmployeePhoneChange: (String) -> Unit = { value ->
        onUserInteraction()
        onEmployeePhoneChange(value)
    }
    val handleCreateEmployee: () -> Unit = {
        onUserInteraction()
        onCreateEmployee()
    }
    val handleDismissTemporaryPin: () -> Unit = {
        onUserInteraction()
        onDismissTemporaryPin()
    }
    val handleToggleEmployeeStatus: (User) -> Unit = { user ->
        onUserInteraction()
        onToggleEmployeeStatus(user)
    }
    val handleSelectEmployee: (User) -> Unit = { user ->
        onUserInteraction()
        onSelectEmployee(user)
    }
    val handleCloseEmployeeProfile: () -> Unit = {
        onUserInteraction()
        onCloseEmployeeProfile()
    }
    val handleToggleEmployeePermission: (PermissionCode, Boolean) -> Unit = { code, allowed ->
        onUserInteraction()
        onToggleEmployeePermission(code, allowed)
    }
    val handleRetryLoadEmployeePermissions: () -> Unit = {
        onUserInteraction()
        onRetryLoadEmployeePermissions()
    }
    val handleRequestResetEmployeePin: () -> Unit = {
        onUserInteraction()
        onRequestResetEmployeePin()
    }
    val handleConfirmResetEmployeePin: () -> Unit = {
        onUserInteraction()
        onConfirmResetEmployeePin()
    }
    val handleDismissResetEmployeePinDialog: () -> Unit = {
        onUserInteraction()
        onDismissResetEmployeePinDialog()
    }
    val handleDismissResetTemporaryPin: () -> Unit = {
        onUserInteraction()
        onDismissResetTemporaryPin()
    }
    val handleOpenOnboardingProgress: () -> Unit = {
        onUserInteraction()
        onOpenOnboardingProgress()
    }
    val handleCloseOnboardingProgress: () -> Unit = {
        onUserInteraction()
        onCloseOnboardingProgress()
    }
    val handleRetryOnboardingProgress: () -> Unit = {
        onUserInteraction()
        onRetryOnboardingProgress()
    }
    val handleStartOnboardingStep: (OnboardingStepCode) -> Unit = { code ->
        onUserInteraction()
        onStartOnboardingStep(code)
    }
    val handleCompleteOnboardingStep: (OnboardingStepCode) -> Unit = { code ->
        onUserInteraction()
        onCompleteOnboardingStep(code)
    }
    val handleRequestSkipOnboardingStep: (OnboardingStepCode) -> Unit = { code ->
        onUserInteraction()
        onRequestSkipOnboardingStep(code)
    }
    val handleConfirmSkipOnboardingStep: () -> Unit = {
        onUserInteraction()
        onConfirmSkipOnboardingStep()
    }
    val handleDismissOnboardingSkipDialog: () -> Unit = {
        onUserInteraction()
        onDismissOnboardingSkipDialog()
    }
    val handleResumeSkippedOnboardingStep: (OnboardingStepCode) -> Unit = { code ->
        onUserInteraction()
        onResumeSkippedOnboardingStep(code)
    }

    val showStandardTopBar = selectedDestination != MainDestination.BERANDA ||
        isOnboardingProgressVisible ||
        isReminderHubVisible

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(onUserInteraction) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        onUserInteraction()
                    }
                }
            }
    ) {
        val layoutMode = resolveNavigationLayoutMode(
            windowWidth = maxWidth,
            windowHeight = maxHeight
        )

        when (layoutMode) {
            NavigationLayoutMode.BOTTOM_BAR -> {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = if (showStandardTopBar) {
                        WindowInsets.safeDrawing
                    } else {
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                        )
                    },
                    topBar = {
                        if (showStandardTopBar) {
                            ShellTopBar()
                        }
                    },
                    bottomBar = {
                        PhoneBottomNavigationBar(
                            destinations = visibleDestinations,
                            selectedDestination = selectedDestination,
                            onSelectDestination = handleSelectDestination
                        )
                    }
                ) { innerPadding ->
                    DestinationContentHost(
                        selectedDestination = selectedDestination,
                        onSelectDestination = handleSelectDestination,
                        homeUiState = homeUiState,
                        onRefreshHome = onRefreshHome,
                        onRetryHomeCashInToday = onRetryHomeCashInToday,
                        onRetryHomeOrdersToday = onRetryHomeOrdersToday,
                        selectedOrderFilter = selectedOrderFilter,
                        onSelectOrderFilter = handleSelectOrderFilter,
                        onOpenOrdersWithFilter = handleOpenOrdersWithFilter,
                        customerSearchQuery = customerSearchQuery,
                        onCustomerSearchQueryChange = handleCustomerSearchChange,
                        activeUser = activeUser,
                        registeredDevice = registeredDevice,
                        activeSession = activeSession,
                        autoLockSettings = autoLockSettings,
                        settingsFeedbackMessage = settingsFeedbackMessage,
                        licenseUiState = licenseUiState,
                        onLockSession = onLockSession,
                        onSwitchUser = onSwitchUser,
                        onLogout = onLogout,
                        onSelectIdleAutoLock = onSelectIdleAutoLock,
                        onSelectBackgroundAutoLock = onSelectBackgroundAutoLock,
                        employeeManagementUiState = employeeManagementUiState,
                        onOpenEmployeeManagement = handleOpenEmployeeManagement,
                        onCloseEmployeeManagement = handleCloseEmployeeManagement,
                        onEmployeeNameChange = handleEmployeeNameChange,
                        onEmployeePhoneChange = handleEmployeePhoneChange,
                        onCreateEmployee = handleCreateEmployee,
                        onDismissTemporaryPin = handleDismissTemporaryPin,
                        onToggleEmployeeStatus = handleToggleEmployeeStatus,
                        onSelectEmployee = handleSelectEmployee,
                        onCloseEmployeeProfile = handleCloseEmployeeProfile,
                        onToggleEmployeePermission = handleToggleEmployeePermission,
                        onRetryLoadEmployeePermissions = handleRetryLoadEmployeePermissions,
                        onRequestResetEmployeePin = handleRequestResetEmployeePin,
                        onConfirmResetEmployeePin = handleConfirmResetEmployeePin,
                        onDismissResetEmployeePinDialog = handleDismissResetEmployeePinDialog,
                        onDismissResetTemporaryPin = handleDismissResetTemporaryPin,
                        onboardingProgressUiState = onboardingProgressUiState,
                        onOpenOnboardingProgress = handleOpenOnboardingProgress,
                        onCloseOnboardingProgress = handleCloseOnboardingProgress,
                        onRetryOnboardingProgress = handleRetryOnboardingProgress,
                        onStartOnboardingStep = handleStartOnboardingStep,
                        onCompleteOnboardingStep = handleCompleteOnboardingStep,
                        onRequestSkipOnboardingStep = handleRequestSkipOnboardingStep,
                        onConfirmSkipOnboardingStep = handleConfirmSkipOnboardingStep,
                        onDismissOnboardingSkipDialog = handleDismissOnboardingSkipDialog,
                        onResumeSkippedOnboardingStep = handleResumeSkippedOnboardingStep,
                        customerManagementUiState = customerManagementUiState,
                        customerUiActions = customerUiActions,
                        serviceCatalogUiState = serviceCatalogUiState,
                        serviceCatalogUiActions = serviceCatalogUiActions,
                        orderCreationUiState = orderCreationUiState,
                        orderCreationUiActions = orderCreationUiActions,
                        receiptUiState = receiptUiState,
                        receiptUiActions = receiptUiActions,
                        orderExtendedPaymentUiState = orderExtendedPaymentUiState,
                        orderExtendedPaymentActions = orderExtendedPaymentActions,
                        financeUiState = financeUiState,
                        onRefreshFinance = onRefreshFinance,
                        onRetryFinanceCashBalance = onRetryFinanceCashBalance,
                        onRetryFinancePendingPayments = onRetryFinancePendingPayments,
                        financeUiActions = financeUiActions,
                        isSqliteDiagnosticsOpen = isSqliteDiagnosticsVisible,
                        onOpenSqliteDiagnostics = {
                            onUserInteraction()
                            isSqliteDiagnosticsOpen = true
                        },
                        onCloseSqliteDiagnostics = {
                            onUserInteraction()
                            isSqliteDiagnosticsOpen = false
                        },
                        isDeveloperToolsOpen = isDeveloperToolsVisible,
                        onOpenDeveloperTools = {
                            onUserInteraction()
                            isDeveloperToolsOpen = true
                        },
                        onCloseDeveloperTools = {
                            onUserInteraction()
                            isDeveloperToolsOpen = false
                        },
                        databaseProvider = databaseProvider,
                        databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider,
                        h2LicenseVerificationServiceProvider = h2LicenseVerificationServiceProvider,
                        h2JcsCanonicalizerProvider = h2JcsCanonicalizerProvider,
                        onLicenseStateChanged = onLicenseStateChanged,
                        backupUiState = backupUiState,
                        backupUiActions = backupUiActions,
                        reminderUiState = reminderUiState,
                        reminderUiActions = reminderUiActions,
                        reportUiState = reportUiState,
                        reportUiActions = reportUiActions,
                        tenantRegistrationUiState = tenantRegistrationUiState,
                        tenantRegistrationUiActions = tenantRegistrationUiActions,
                        onUserInteraction = onUserInteraction,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }

            NavigationLayoutMode.RAIL -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    TabletNavigationRail(
                        destinations = visibleDestinations,
                        selectedDestination = selectedDestination,
                        onSelectDestination = handleSelectDestination
                    )
                    VerticalDivider(color = LaundryTheme.colors.border)
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = if (showStandardTopBar) {
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom
                            )
                        } else {
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.End + WindowInsetsSides.Bottom
                            )
                        },
                        topBar = {
                            if (showStandardTopBar) {
                                ShellTopBar()
                            }
                        }
                    ) { innerPadding ->
                        DestinationContentHost(
                            selectedDestination = selectedDestination,
                            onSelectDestination = handleSelectDestination,
                            homeUiState = homeUiState,
                            onRefreshHome = onRefreshHome,
                            onRetryHomeCashInToday = onRetryHomeCashInToday,
                            onRetryHomeOrdersToday = onRetryHomeOrdersToday,
                            selectedOrderFilter = selectedOrderFilter,
                            onSelectOrderFilter = handleSelectOrderFilter,
                            onOpenOrdersWithFilter = handleOpenOrdersWithFilter,
                            customerSearchQuery = customerSearchQuery,
                            onCustomerSearchQueryChange = handleCustomerSearchChange,
                            activeUser = activeUser,
                            registeredDevice = registeredDevice,
                            activeSession = activeSession,
                            autoLockSettings = autoLockSettings,
                            settingsFeedbackMessage = settingsFeedbackMessage,
                            licenseUiState = licenseUiState,
                            onLockSession = onLockSession,
                            onSwitchUser = onSwitchUser,
                            onLogout = onLogout,
                            onSelectIdleAutoLock = onSelectIdleAutoLock,
                            onSelectBackgroundAutoLock = onSelectBackgroundAutoLock,
                            employeeManagementUiState = employeeManagementUiState,
                            onOpenEmployeeManagement = handleOpenEmployeeManagement,
                            onCloseEmployeeManagement = handleCloseEmployeeManagement,
                            onEmployeeNameChange = handleEmployeeNameChange,
                            onEmployeePhoneChange = handleEmployeePhoneChange,
                            onCreateEmployee = handleCreateEmployee,
                            onDismissTemporaryPin = handleDismissTemporaryPin,
                            onToggleEmployeeStatus = handleToggleEmployeeStatus,
                            onSelectEmployee = handleSelectEmployee,
                            onCloseEmployeeProfile = handleCloseEmployeeProfile,
                            onToggleEmployeePermission = handleToggleEmployeePermission,
                            onRetryLoadEmployeePermissions = handleRetryLoadEmployeePermissions,
                            onRequestResetEmployeePin = handleRequestResetEmployeePin,
                            onConfirmResetEmployeePin = handleConfirmResetEmployeePin,
                            onDismissResetEmployeePinDialog = handleDismissResetEmployeePinDialog,
                            onDismissResetTemporaryPin = handleDismissResetTemporaryPin,
                            onboardingProgressUiState = onboardingProgressUiState,
                            onOpenOnboardingProgress = handleOpenOnboardingProgress,
                            onCloseOnboardingProgress = handleCloseOnboardingProgress,
                            onRetryOnboardingProgress = handleRetryOnboardingProgress,
                            onStartOnboardingStep = handleStartOnboardingStep,
                            onCompleteOnboardingStep = handleCompleteOnboardingStep,
                            onRequestSkipOnboardingStep = handleRequestSkipOnboardingStep,
                            onConfirmSkipOnboardingStep = handleConfirmSkipOnboardingStep,
                            onDismissOnboardingSkipDialog = handleDismissOnboardingSkipDialog,
                            onResumeSkippedOnboardingStep = handleResumeSkippedOnboardingStep,
                            customerManagementUiState = customerManagementUiState,
                            customerUiActions = customerUiActions,
                            serviceCatalogUiState = serviceCatalogUiState,
                            serviceCatalogUiActions = serviceCatalogUiActions,
                            orderCreationUiState = orderCreationUiState,
                            orderCreationUiActions = orderCreationUiActions,
                            receiptUiState = receiptUiState,
                            receiptUiActions = receiptUiActions,
                            orderExtendedPaymentUiState = orderExtendedPaymentUiState,
                            orderExtendedPaymentActions = orderExtendedPaymentActions,
                            financeUiState = financeUiState,
                            onRefreshFinance = onRefreshFinance,
                            onRetryFinanceCashBalance = onRetryFinanceCashBalance,
                            onRetryFinancePendingPayments = onRetryFinancePendingPayments,
                            financeUiActions = financeUiActions,
                            isSqliteDiagnosticsOpen = isSqliteDiagnosticsVisible,
                            onOpenSqliteDiagnostics = {
                                onUserInteraction()
                                isSqliteDiagnosticsOpen = true
                            },
                            onCloseSqliteDiagnostics = {
                                onUserInteraction()
                                isSqliteDiagnosticsOpen = false
                            },
                            isDeveloperToolsOpen = isDeveloperToolsVisible,
                            onOpenDeveloperTools = {
                                onUserInteraction()
                                isDeveloperToolsOpen = true
                            },
                            onCloseDeveloperTools = {
                                onUserInteraction()
                                isDeveloperToolsOpen = false
                            },
                            databaseProvider = databaseProvider,
                            databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider,
                            h2LicenseVerificationServiceProvider = h2LicenseVerificationServiceProvider,
                            h2JcsCanonicalizerProvider = h2JcsCanonicalizerProvider,
                            onLicenseStateChanged = onLicenseStateChanged,
                            backupUiState = backupUiState,
                            backupUiActions = backupUiActions,
                            reminderUiState = reminderUiState,
                            reminderUiActions = reminderUiActions,
                            reportUiState = reportUiState,
                            reportUiActions = reportUiActions,
                            tenantRegistrationUiState = tenantRegistrationUiState,
                            tenantRegistrationUiActions = tenantRegistrationUiActions,
                            onUserInteraction = onUserInteraction,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    }
                }
            }

            NavigationLayoutMode.EXTENDED_RAIL -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    ExtendedTabletRail(
                        destinations = visibleDestinations,
                        selectedDestination = selectedDestination,
                        onSelectDestination = handleSelectDestination
                    )
                    VerticalDivider(color = LaundryTheme.colors.border)
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = if (showStandardTopBar) {
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom
                            )
                        } else {
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.End + WindowInsetsSides.Bottom
                            )
                        },
                        topBar = {
                            if (showStandardTopBar) {
                                ShellTopBar(showBrandTitle = false)
                            }
                        }
                    ) { innerPadding ->
                        DestinationContentHost(
                            selectedDestination = selectedDestination,
                            onSelectDestination = handleSelectDestination,
                            homeUiState = homeUiState,
                            onRefreshHome = onRefreshHome,
                            onRetryHomeCashInToday = onRetryHomeCashInToday,
                            onRetryHomeOrdersToday = onRetryHomeOrdersToday,
                            selectedOrderFilter = selectedOrderFilter,
                            onSelectOrderFilter = handleSelectOrderFilter,
                            onOpenOrdersWithFilter = handleOpenOrdersWithFilter,
                            customerSearchQuery = customerSearchQuery,
                            onCustomerSearchQueryChange = handleCustomerSearchChange,
                            activeUser = activeUser,
                            registeredDevice = registeredDevice,
                            activeSession = activeSession,
                            autoLockSettings = autoLockSettings,
                            settingsFeedbackMessage = settingsFeedbackMessage,
                            licenseUiState = licenseUiState,
                            onLockSession = onLockSession,
                            onSwitchUser = onSwitchUser,
                            onLogout = onLogout,
                            onSelectIdleAutoLock = onSelectIdleAutoLock,
                            onSelectBackgroundAutoLock = onSelectBackgroundAutoLock,
                            employeeManagementUiState = employeeManagementUiState,
                            onOpenEmployeeManagement = handleOpenEmployeeManagement,
                            onCloseEmployeeManagement = handleCloseEmployeeManagement,
                            onEmployeeNameChange = handleEmployeeNameChange,
                            onEmployeePhoneChange = handleEmployeePhoneChange,
                            onCreateEmployee = handleCreateEmployee,
                            onDismissTemporaryPin = handleDismissTemporaryPin,
                            onToggleEmployeeStatus = handleToggleEmployeeStatus,
                            onSelectEmployee = handleSelectEmployee,
                            onCloseEmployeeProfile = handleCloseEmployeeProfile,
                            onToggleEmployeePermission = handleToggleEmployeePermission,
                            onRetryLoadEmployeePermissions = handleRetryLoadEmployeePermissions,
                            onRequestResetEmployeePin = handleRequestResetEmployeePin,
                            onConfirmResetEmployeePin = handleConfirmResetEmployeePin,
                            onDismissResetEmployeePinDialog = handleDismissResetEmployeePinDialog,
                            onDismissResetTemporaryPin = handleDismissResetTemporaryPin,
                            onboardingProgressUiState = onboardingProgressUiState,
                            onOpenOnboardingProgress = handleOpenOnboardingProgress,
                            onCloseOnboardingProgress = handleCloseOnboardingProgress,
                            onRetryOnboardingProgress = handleRetryOnboardingProgress,
                            onStartOnboardingStep = handleStartOnboardingStep,
                            onCompleteOnboardingStep = handleCompleteOnboardingStep,
                            onRequestSkipOnboardingStep = handleRequestSkipOnboardingStep,
                            onConfirmSkipOnboardingStep = handleConfirmSkipOnboardingStep,
                            onDismissOnboardingSkipDialog = handleDismissOnboardingSkipDialog,
                            onResumeSkippedOnboardingStep = handleResumeSkippedOnboardingStep,
                            customerManagementUiState = customerManagementUiState,
                            customerUiActions = customerUiActions,
                            serviceCatalogUiState = serviceCatalogUiState,
                            serviceCatalogUiActions = serviceCatalogUiActions,
                            orderCreationUiState = orderCreationUiState,
                            orderCreationUiActions = orderCreationUiActions,
                            receiptUiState = receiptUiState,
                            receiptUiActions = receiptUiActions,
                            orderExtendedPaymentUiState = orderExtendedPaymentUiState,
                            orderExtendedPaymentActions = orderExtendedPaymentActions,
                            financeUiState = financeUiState,
                            onRefreshFinance = onRefreshFinance,
                            onRetryFinanceCashBalance = onRetryFinanceCashBalance,
                            onRetryFinancePendingPayments = onRetryFinancePendingPayments,
                            financeUiActions = financeUiActions,
                            isSqliteDiagnosticsOpen = isSqliteDiagnosticsVisible,
                            onOpenSqliteDiagnostics = {
                                onUserInteraction()
                                isSqliteDiagnosticsOpen = true
                            },
                            onCloseSqliteDiagnostics = {
                                onUserInteraction()
                                isSqliteDiagnosticsOpen = false
                            },
                            isDeveloperToolsOpen = isDeveloperToolsVisible,
                            onOpenDeveloperTools = {
                                onUserInteraction()
                                isDeveloperToolsOpen = true
                            },
                            onCloseDeveloperTools = {
                                onUserInteraction()
                                isDeveloperToolsOpen = false
                            },
                            databaseProvider = databaseProvider,
                            databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider,
                            h2LicenseVerificationServiceProvider = h2LicenseVerificationServiceProvider,
                            h2JcsCanonicalizerProvider = h2JcsCanonicalizerProvider,
                            onLicenseStateChanged = onLicenseStateChanged,
                            backupUiState = backupUiState,
                            backupUiActions = backupUiActions,
                            reminderUiState = reminderUiState,
                            reminderUiActions = reminderUiActions,
                            reportUiState = reportUiState,
                            reportUiActions = reportUiActions,
                            tenantRegistrationUiState = tenantRegistrationUiState,
                            tenantRegistrationUiActions = tenantRegistrationUiActions,
                            onUserInteraction = onUserInteraction,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShellTopBar(
    showBrandTitle: Boolean = true
) {
    AppTopBar(
        title = if (showBrandTitle) {
            stringResource(R.string.app_name)
        } else {
            stringResource(R.string.app_shell_subtitle)
        },
        subtitle = if (showBrandTitle) {
            stringResource(R.string.app_shell_subtitle)
        } else {
            null
        },
        trailingContent = {
            OfflineIndicator()
        }
    )
}

@Composable
private fun PhoneBottomNavigationBar(
    destinations: List<MainDestination>,
    selectedDestination: MainDestination,
    onSelectDestination: (MainDestination) -> Unit
) {
    val semantic = LaundryTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = semantic.border)
        NavigationBar(
            containerColor = semantic.navBackground,
            tonalElevation = LaundryTheme.elevation.none
        ) {
            destinations.forEach { destination ->
                val isSelected = destination == selectedDestination
                val label = stringResource(destination.labelRes)
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onSelectDestination(destination) },
                    alwaysShowLabel = true,
                    icon = {
                        Icon(
                            imageVector = if (isSelected) {
                                destination.selectedIcon
                            } else {
                                destination.unselectedIcon
                            },
                            contentDescription = label
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = semantic.navActiveContent,
                        selectedTextColor = semantic.navInactive,
                        indicatorColor = semantic.navActiveIndicator,
                        unselectedIconColor = semantic.navInactive,
                        unselectedTextColor = semantic.navInactive
                    ),
                    modifier = Modifier.testTag(destination.testTag)
                )
            }
        }
    }
}

@Composable
private fun TabletNavigationRail(
    destinations: List<MainDestination>,
    selectedDestination: MainDestination,
    onSelectDestination: (MainDestination) -> Unit
) {
    val semantic = LaundryTheme.colors
    NavigationRail(
        containerColor = semantic.navBackground,
        windowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Vertical + WindowInsetsSides.Start
        ),
        modifier = Modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            destinations.forEach { destination ->
                val isSelected = destination == selectedDestination
                val label = stringResource(destination.labelRes)
                NavigationRailItem(
                    selected = isSelected,
                    onClick = { onSelectDestination(destination) },
                    alwaysShowLabel = true,
                    icon = {
                        Icon(
                            imageVector = if (isSelected) {
                                destination.selectedIcon
                            } else {
                                destination.unselectedIcon
                            },
                            contentDescription = label
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = semantic.navActiveContent,
                        selectedTextColor = semantic.navInactive,
                        indicatorColor = semantic.navActiveIndicator,
                        unselectedIconColor = semantic.navInactive,
                        unselectedTextColor = semantic.navInactive
                    ),
                    modifier = Modifier.testTag(destination.testTag)
                )
            }
        }
    }
}

@Composable
private fun ExtendedTabletRail(
    destinations: List<MainDestination>,
    selectedDestination: MainDestination,
    onSelectDestination: (MainDestination) -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        color = semantic.navBackground,
        modifier = Modifier
            .width(216.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Vertical + WindowInsetsSides.Start
                    )
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(semantic.navActiveIndicator),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocalLaundryService,
                        contentDescription = stringResource(R.string.cd_app_logo),
                        tint = semantic.navActiveContent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleSmall,
                    color = semantic.navInactive,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(
                color = semantic.navDivider,
                modifier = Modifier.padding(vertical = 6.dp)
            )

            destinations.forEach { destination ->
                val isSelected = destination == selectedDestination
                val label = stringResource(destination.labelRes)
                NavigationDrawerItem(
                    selected = isSelected,
                    onClick = { onSelectDestination(destination) },
                    icon = {
                        Icon(
                            imageVector = if (isSelected) {
                                destination.selectedIcon
                            } else {
                                destination.unselectedIcon
                            },
                            contentDescription = label
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    shape = LaundryTheme.shapes.button,
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = semantic.navActiveIndicator,
                        selectedIconColor = semantic.navActiveContent,
                        selectedTextColor = semantic.navActiveContent,
                        unselectedContainerColor = semantic.navBackground,
                        unselectedIconColor = semantic.navInactive,
                        unselectedTextColor = semantic.navInactive
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(destination.testTag)
                )
            }
        }
    }
}

@Composable
private fun DestinationContentHost(
    selectedDestination: MainDestination,
    onSelectDestination: (MainDestination) -> Unit,
    homeUiState: HomeUiState,
    onRefreshHome: () -> Unit,
    onRetryHomeCashInToday: () -> Unit,
    onRetryHomeOrdersToday: () -> Unit,
    selectedOrderFilter: OrderFilter,
    onSelectOrderFilter: (OrderFilter) -> Unit,
    onOpenOrdersWithFilter: (OrderFilter) -> Unit,
    customerSearchQuery: String,
    onCustomerSearchQueryChange: (String) -> Unit,
    activeUser: User?,
    registeredDevice: RegisteredDevice?,
    activeSession: UserSession?,
    autoLockSettings: AutoLockSettings,
    settingsFeedbackMessage: String?,
    licenseUiState: LocalLicenseUiState,
    onLockSession: () -> Unit,
    onSwitchUser: () -> Unit,
    onLogout: () -> Unit,
    onSelectIdleAutoLock: (AutoLockDurationOption) -> Unit,
    onSelectBackgroundAutoLock: (AutoLockDurationOption) -> Unit,
    employeeManagementUiState: EmployeeManagementUiState,
    onOpenEmployeeManagement: () -> Unit,
    onCloseEmployeeManagement: () -> Unit,
    onEmployeeNameChange: (String) -> Unit,
    onEmployeePhoneChange: (String) -> Unit,
    onCreateEmployee: () -> Unit,
    onDismissTemporaryPin: () -> Unit,
    onToggleEmployeeStatus: (User) -> Unit,
    onSelectEmployee: (User) -> Unit,
    onCloseEmployeeProfile: () -> Unit,
    onToggleEmployeePermission: (PermissionCode, Boolean) -> Unit,
    onRetryLoadEmployeePermissions: () -> Unit,
    onRequestResetEmployeePin: () -> Unit,
    onConfirmResetEmployeePin: () -> Unit,
    onDismissResetEmployeePinDialog: () -> Unit,
    onDismissResetTemporaryPin: () -> Unit,
    onboardingProgressUiState: OnboardingProgressUiState,
    onOpenOnboardingProgress: () -> Unit,
    onCloseOnboardingProgress: () -> Unit,
    onRetryOnboardingProgress: () -> Unit,
    onStartOnboardingStep: (OnboardingStepCode) -> Unit,
    onCompleteOnboardingStep: (OnboardingStepCode) -> Unit,
    onRequestSkipOnboardingStep: (OnboardingStepCode) -> Unit,
    onConfirmSkipOnboardingStep: () -> Unit,
    onDismissOnboardingSkipDialog: () -> Unit,
    onResumeSkippedOnboardingStep: (OnboardingStepCode) -> Unit,
    customerManagementUiState: CustomerManagementUiState,
    customerUiActions: CustomerUiActions,
    serviceCatalogUiState: ServiceCatalogUiState,
    serviceCatalogUiActions: ServiceCatalogUiActions,
    orderCreationUiState: OrderCreationUiState,
    orderCreationUiActions: OrderCreationUiActions,
    receiptUiState: ReceiptUiState = ReceiptUiState(),
    receiptUiActions: ReceiptUiActions = ReceiptUiActions(),
    orderExtendedPaymentUiState: com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentUiState = com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentUiState(),
    orderExtendedPaymentActions: com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions = com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions(),
    financeUiState: FinanceUiState,
    onRefreshFinance: () -> Unit,
    onRetryFinanceCashBalance: () -> Unit,
    onRetryFinancePendingPayments: () -> Unit,
    financeUiActions: com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions = com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions(),
    isSqliteDiagnosticsOpen: Boolean,
    onOpenSqliteDiagnostics: () -> Unit,
    onCloseSqliteDiagnostics: () -> Unit,
    isDeveloperToolsOpen: Boolean,
    onOpenDeveloperTools: () -> Unit,
    onCloseDeveloperTools: () -> Unit,
    databaseProvider: () -> AppDatabase?,
    databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator?,
    h2LicenseVerificationServiceProvider: () -> H2LicenseVerificationService?,
    h2JcsCanonicalizerProvider: () -> H2JcsCanonicalizer?,
    onLicenseStateChanged: () -> Unit,
    backupUiState: BackupUiState = BackupUiState(),
    backupUiActions: BackupUiActions = BackupUiActions(),
    reminderUiState: ReminderNotificationUiState = ReminderNotificationUiState(),
    reminderUiActions: ReminderUiActions = ReminderUiActions(),
    reportUiState: ReportUiState = ReportUiState(),
    reportUiActions: ReportUiActions = ReportUiActions(),
    tenantRegistrationUiState: TenantRegistrationUiState = TenantRegistrationUiState(),
    tenantRegistrationUiActions: TenantRegistrationUiActions = TenantRegistrationUiActions(),
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFinanceAllowed = canAccessFinance(activeUser, activeSession)
    val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE

    if (reminderUiState.isOpen && activeUser != null) {
        ReminderNotificationHubScreen(
            activeUser = activeUser,
            canAccessFinance = isFinanceAllowed,
            uiState = reminderUiState,
            actions = reminderUiActions.copy(
                onNavigateToOrders = {
                    onUserInteraction()
                    onSelectDestination(MainDestination.PESANAN)
                },
                onNavigateToFinance = {
                    onUserInteraction()
                    if (isFinanceAllowed) {
                        onSelectDestination(MainDestination.KEUANGAN)
                    }
                }
            ),
            modifier = modifier
        )
        return
    }

    if (onboardingProgressUiState.isOpen && isActiveOwner) {
        OnboardingProgressScreen(
            activeUser = activeUser,
            uiState = onboardingProgressUiState,
            onRetry = onRetryOnboardingProgress,
            onStartStep = onStartOnboardingStep,
            onCompleteStep = onCompleteOnboardingStep,
            onRequestSkipStep = onRequestSkipOnboardingStep,
            onConfirmSkipStep = onConfirmSkipOnboardingStep,
            onDismissSkipDialog = onDismissOnboardingSkipDialog,
            onResumeSkippedStep = onResumeSkippedOnboardingStep,
            onClose = onCloseOnboardingProgress,
            modifier = modifier
        )
        return
    }

    AnimatedContent(
        targetState = selectedDestination,
        transitionSpec = {
            fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
        },
        label = "main_destination_transition",
        modifier = modifier
    ) { destination ->
        when (destination) {
            MainDestination.BERANDA -> HomeScreen(
                uiState = homeUiState,
                onNavigateToOrders = onOpenOrdersWithFilter,
                onNavigateToDestination = onSelectDestination,
                isFinanceAccessEnabled = isFinanceAllowed,
                isOwnerOnboardingAccessEnabled = isActiveOwner,
                onboardingProgressSummary = onboardingProgressUiState.summary,
                onOpenOnboardingProgress = if (isActiveOwner) onOpenOnboardingProgress else null,
                refreshSessionKey = "${activeUser?.businessId.orEmpty()}:${activeUser?.id.orEmpty()}:${activeSession?.id.orEmpty()}",
                onRefresh = onRefreshHome,
                onRetryCashInToday = {
                    onUserInteraction()
                    onRetryHomeCashInToday()
                },
                onRetryOrdersToday = {
                    onUserInteraction()
                    onRetryHomeOrdersToday()
                },
                unreadNotificationCount = reminderUiState.unreadNotificationCount,
                onOpenNotifications = {
                    onUserInteraction()
                    reminderUiActions.onOpenHub(ReminderHubTab.NOTIFICATIONS)
                }
            )
            MainDestination.PESANAN -> OrdersScreen(
                selectedFilter = selectedOrderFilter,
                onSelectFilter = onSelectOrderFilter,
                activeUser = activeUser,
                orderCreationUiState = orderCreationUiState,
                orderCreationUiActions = orderCreationUiActions,
                receiptUiState = receiptUiState,
                receiptUiActions = receiptUiActions,
                orderExtendedPaymentUiState = orderExtendedPaymentUiState,
                orderExtendedPaymentActions = orderExtendedPaymentActions
            )
            MainDestination.PELANGGAN -> CustomersScreen(
                searchQuery = customerSearchQuery,
                onSearchQueryChange = onCustomerSearchQueryChange,
                activeUser = activeUser,
                uiState = customerManagementUiState,
                onEnsureLoaded = customerUiActions.onEnsureLoaded,
                onRefresh = customerUiActions.onRefresh,
                onStatusFilterSelect = customerUiActions.onStatusFilterSelect,
                onLoadMore = customerUiActions.onLoadMore,
                onSelectCustomer = customerUiActions.onSelectCustomer,
                onCloseDetail = customerUiActions.onCloseDetail,
                onRetryDetail = customerUiActions.onRetryDetail,
                onOpenCreateCustomer = customerUiActions.onOpenCreateCustomer,
                onOpenEditCustomer = customerUiActions.onOpenEditCustomer,
                onCustomerFormNameChange = customerUiActions.onCustomerFormNameChange,
                onCustomerFormPhoneChange = customerUiActions.onCustomerFormPhoneChange,
                onCustomerFormAddressChange = customerUiActions.onCustomerFormAddressChange,
                onCustomerFormNotesChange = customerUiActions.onCustomerFormNotesChange,
                onCustomerFormCreditModeChange = customerUiActions.onCustomerFormCreditModeChange,
                onCustomerFormCreditAmountChange = customerUiActions.onCustomerFormCreditAmountChange,
                onCustomerFormCreditReasonChange = customerUiActions.onCustomerFormCreditReasonChange,
                onOpenDuplicateCandidate = customerUiActions.onOpenDuplicateCandidate,
                onSubmitCustomerForm = customerUiActions.onSubmitCustomerForm,
                onDismissCustomerForm = customerUiActions.onDismissCustomerForm,
                onRequestArchiveOrReactivate = customerUiActions.onRequestArchiveOrReactivate,
                onConfirmStatusChange = customerUiActions.onConfirmStatusChange,
                onDismissStatusConfirm = customerUiActions.onDismissStatusConfirm,
                onOpenCreditLimitDialog = customerUiActions.onOpenCreditLimitDialog,
                onCreditLimitModeChange = customerUiActions.onCreditLimitModeChange,
                onCreditLimitAmountChange = customerUiActions.onCreditLimitAmountChange,
                onCreditLimitReasonChange = customerUiActions.onCreditLimitReasonChange,
                onSubmitCreditLimit = customerUiActions.onSubmitCreditLimit,
                onDismissCreditLimit = customerUiActions.onDismissCreditLimit,
                onSelectCrmTab = customerUiActions.onSelectCrmTab,
                onOpenAddNote = customerUiActions.onOpenAddNote,
                onOpenEditNote = customerUiActions.onOpenEditNote,
                onNoteTypeChange = customerUiActions.onNoteTypeChange,
                onNoteContentChange = customerUiActions.onNoteContentChange,
                onSubmitNote = customerUiActions.onSubmitNote,
                onDismissNote = customerUiActions.onDismissNote,
                onArchiveNote = customerUiActions.onArchiveNote,
                 onDeleteNote = customerUiActions.onDeleteNote,
                 onConfirmDeleteNote = customerUiActions.onConfirmDeleteNote,
                 onDismissDeleteNote = customerUiActions.onDismissDeleteNote,
                onOpenOperationalPreferences = customerUiActions.onOpenOperationalPreferences,
                onSelectAromaPreference = customerUiActions.onSelectAromaPreference,
                onToggleWashHandlingPreference = customerUiActions.onToggleWashHandlingPreference,
                onSelectFinishingPreference = customerUiActions.onSelectFinishingPreference,
                onSpecialNotesPreferenceChange = customerUiActions.onSpecialNotesPreferenceChange,
                onSubmitPreference = customerUiActions.onSubmitPreference,
                onDismissPreference = customerUiActions.onDismissPreference,
                onDeletePreference = customerUiActions.onDeletePreference,
                onOpenAddFollowUp = customerUiActions.onOpenAddFollowUp,
                onFollowUpTypeChange = customerUiActions.onFollowUpTypeChange,
                onFollowUpDescriptionChange = customerUiActions.onFollowUpDescriptionChange,
                onFollowUpDuePresetChange = customerUiActions.onFollowUpDuePresetChange,
                onFollowUpAssigneeChange = customerUiActions.onFollowUpAssigneeChange,
                onSubmitFollowUp = customerUiActions.onSubmitFollowUp,
                onDismissFollowUp = customerUiActions.onDismissFollowUp,
                onCompleteFollowUp = customerUiActions.onCompleteFollowUp,
                onCancelFollowUp = customerUiActions.onCancelFollowUp,
                onDismissFeedback = customerUiActions.onDismissFeedback
            )
            MainDestination.KEUANGAN -> {
                if (isFinanceAllowed) {
                    FinanceScreen(
                        uiState = financeUiState,
                        onRefresh = onRefreshFinance,
                        onRetryCashBalance = {
                            onUserInteraction()
                            onRetryFinanceCashBalance()
                        },
                        onRetryPendingPayments = {
                            onUserInteraction()
                            onRetryFinancePendingPayments()
                        },
                        financeActions = financeUiActions
                    )
                } else {
                    FinanceAccessDeniedScreen(
                        onBackToHome = { onSelectDestination(MainDestination.BERANDA) }
                    )
                }
            }
            MainDestination.LAINNYA -> {
                if (serviceCatalogUiState.isOpen) {
                    ServiceCatalogScreen(
                        uiState = serviceCatalogUiState,
                        onClose = {
                            onUserInteraction()
                            serviceCatalogUiActions.onCloseCatalog()
                        },
                        onRefresh = serviceCatalogUiActions.onRefresh,
                        onSelectTab = serviceCatalogUiActions.onSelectTab,
                        onSelectCategoryFilter = serviceCatalogUiActions.onSelectCategoryFilter,
                        onDismissFeedback = serviceCatalogUiActions.onDismissFeedback,
                        onOpenAddService = serviceCatalogUiActions.onOpenAddService,
                        onOpenEditService = serviceCatalogUiActions.onOpenEditService,
                        onServiceCategoryChange = serviceCatalogUiActions.onServiceCategoryChange,
                        onServiceCodeChange = serviceCatalogUiActions.onServiceCodeChange,
                        onServiceNameChange = serviceCatalogUiActions.onServiceNameChange,
                        onServiceUnitChange = serviceCatalogUiActions.onServiceUnitChange,
                        onServicePricingModeChange = serviceCatalogUiActions.onServicePricingModeChange,
                        onServiceBasePriceChange = serviceCatalogUiActions.onServiceBasePriceChange,
                        onServiceDurationChange = serviceCatalogUiActions.onServiceDurationChange,
                        onServiceDescriptionChange = serviceCatalogUiActions.onServiceDescriptionChange,
                        onServiceOtherNoteChange = serviceCatalogUiActions.onServiceOtherNoteChange,
                        onSubmitService = serviceCatalogUiActions.onSubmitService,
                        onDismissService = serviceCatalogUiActions.onDismissService,
                        onToggleServiceStatus = serviceCatalogUiActions.onToggleServiceStatus,
                        onDeleteService = serviceCatalogUiActions.onDeleteService,
                        onOpenAddVariant = serviceCatalogUiActions.onOpenAddVariant,
                        onOpenEditVariant = serviceCatalogUiActions.onOpenEditVariant,
                        onVariantCodeChange = serviceCatalogUiActions.onVariantCodeChange,
                        onVariantNameChange = serviceCatalogUiActions.onVariantNameChange,
                        onVariantPricingModeChange = serviceCatalogUiActions.onVariantPricingModeChange,
                        onVariantFixedPriceChange = serviceCatalogUiActions.onVariantFixedPriceChange,
                        onVariantAdjustmentTypeChange = serviceCatalogUiActions.onVariantAdjustmentTypeChange,
                        onVariantAdjustmentValueChange = serviceCatalogUiActions.onVariantAdjustmentValueChange,
                        onVariantRoundingModeChange = serviceCatalogUiActions.onVariantRoundingModeChange,
                        onVariantRoundingIncrementChange = serviceCatalogUiActions.onVariantRoundingIncrementChange,
                        onVariantMinWeightChange = serviceCatalogUiActions.onVariantMinWeightChange,
                        onVariantMinFeeChange = serviceCatalogUiActions.onVariantMinFeeChange,
                        onVariantCutoffTimeChange = serviceCatalogUiActions.onVariantCutoffTimeChange,
                        onSubmitVariant = serviceCatalogUiActions.onSubmitVariant,
                        onDismissVariant = serviceCatalogUiActions.onDismissVariant,
                        onToggleVariantStatus = serviceCatalogUiActions.onToggleVariantStatus,
                        onDeleteVariant = serviceCatalogUiActions.onDeleteVariant,
                        onOpenAddFee = serviceCatalogUiActions.onOpenAddFee,
                        onOpenEditFee = serviceCatalogUiActions.onOpenEditFee,
                        onFeeScopeChange = serviceCatalogUiActions.onFeeScopeChange,
                        onFeeServiceChange = serviceCatalogUiActions.onFeeServiceChange,
                        onFeeCodeChange = serviceCatalogUiActions.onFeeCodeChange,
                        onFeeNameChange = serviceCatalogUiActions.onFeeNameChange,
                        onFeeCalcTypeChange = serviceCatalogUiActions.onFeeCalcTypeChange,
                        onFeeAmountChange = serviceCatalogUiActions.onFeeAmountChange,
                        onFeePercentageChange = serviceCatalogUiActions.onFeePercentageChange,
                        onFeeModeChange = serviceCatalogUiActions.onFeeModeChange,
                        onFeeOptionalChange = serviceCatalogUiActions.onFeeOptionalChange,
                        onFeeDescriptionChange = serviceCatalogUiActions.onFeeDescriptionChange,
                        onSubmitFee = serviceCatalogUiActions.onSubmitFee,
                        onDismissFee = serviceCatalogUiActions.onDismissFee,
                        onToggleFeeStatus = serviceCatalogUiActions.onToggleFeeStatus,
                        onDeleteFee = serviceCatalogUiActions.onDeleteFee,
                        onSimSelectService = serviceCatalogUiActions.onSimSelectService,
                        onSimSelectVariant = serviceCatalogUiActions.onSimSelectVariant,
                        onSimWeightChange = serviceCatalogUiActions.onSimWeightChange,
                        onSimQuantityChange = serviceCatalogUiActions.onSimQuantityChange,
                        onSimToggleFee = serviceCatalogUiActions.onSimToggleFee
                    )
                } else if (employeeManagementUiState.isOpen && isActiveOwner) {
                    EmployeeManagementScreen(
                        activeUser = activeUser,
                        uiState = employeeManagementUiState,
                        onDisplayNameChange = onEmployeeNameChange,
                        onPhoneChange = onEmployeePhoneChange,
                        onCreateEmployee = onCreateEmployee,
                        onDismissTemporaryPin = onDismissTemporaryPin,
                        onToggleEmployeeStatus = onToggleEmployeeStatus,
                        onClose = onCloseEmployeeManagement,
                        onSelectEmployee = onSelectEmployee,
                        onCloseEmployeeProfile = onCloseEmployeeProfile,
                        onToggleEmployeePermission = onToggleEmployeePermission,
                        onRetryLoadEmployeePermissions = onRetryLoadEmployeePermissions,
                        onRequestResetEmployeePin = onRequestResetEmployeePin,
                        onConfirmResetEmployeePin = onConfirmResetEmployeePin,
                        onDismissResetEmployeePinDialog = onDismissResetEmployeePinDialog,
                        onDismissResetTemporaryPin = onDismissResetTemporaryPin
                    )
                } else if (backupUiState.isOpen && isActiveOwner) {
                    BackupRestoreScreen(
                        activeUser = activeUser,
                        uiState = backupUiState,
                        onPasswordChange = backupUiActions.onPasswordChange,
                        onConfirmPasswordChange = backupUiActions.onConfirmPasswordChange,
                        onValidateBeforeSaf = backupUiActions.onValidateBeforeSaf,
                        suggestBackupFileName = backupUiActions.suggestBackupFileName,
                        onSafExportUriSelected = backupUiActions.onSafExportUriSelected,
                        onDismissFeedback = backupUiActions.onDismissFeedback,
                        onClose = backupUiActions.onCloseBackupRestore,
                        onUserInteraction = onUserInteraction,
                        onRunKdfBenchmark = backupUiActions.onRunKdfBenchmark,
                        onRestorePasswordChange = backupUiActions.onRestorePasswordChange,
                        onValidateRestoreBeforeSaf = backupUiActions.onValidateRestoreBeforeSaf,
                        onSafRestoreUriSelected = backupUiActions.onSafRestoreUriSelected,
                        onCancelRestorePrepare = backupUiActions.onCancelRestorePrepare,
                        onConfirmScheduledRestore = backupUiActions.onConfirmScheduledRestore,
                        onCancelPreparedRestore = backupUiActions.onCancelPreparedRestore,
                        onCancelScheduledRestoreBeforeRestart = backupUiActions.onCancelScheduledRestoreBeforeRestart,
                        onRequestCloseAppForRestart = backupUiActions.onRequestCloseAppForRestart,
                        onDismissRestoreFeedback = backupUiActions.onDismissRestoreFeedback,
                        onDismissPostStartupRestoreOutcome = backupUiActions.onDismissPostStartupRestoreOutcome
                    )
                } else if (reportUiState.isOpen) {
                    ReportScreen(
                        uiState = reportUiState,
                        actions = reportUiActions,
                        onUserInteraction = onUserInteraction
                    )
                } else if (isSqliteDiagnosticsOpen && DebugSqliteDiagnosticsFeature.isAvailable) {
                    DebugSqliteDiagnosticsFeature.Screen(
                        databaseProvider = databaseProvider,
                        onClose = onCloseSqliteDiagnostics,
                        onUserInteraction = onUserInteraction,
                        databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider
                    )
                } else if (isDeveloperToolsOpen && DebugH2LicenseFeature.isAvailable) {
                    DebugH2LicenseFeature.Host(
                        activeBusinessId = activeUser?.businessId,
                        databaseProvider = databaseProvider,
                        h2LicenseVerificationServiceProvider = h2LicenseVerificationServiceProvider,
                        h2JcsCanonicalizerProvider = h2JcsCanonicalizerProvider,
                        onLicenseStateChanged = onLicenseStateChanged,
                        onClose = onCloseDeveloperTools,
                        onUserInteraction = onUserInteraction,
                        databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider
                    )
                } else if (tenantRegistrationUiState.isOpen && isActiveOwner) {
                    TenantRegistrationQrScreen(
                        uiState = tenantRegistrationUiState,
                        onCreateRequest = tenantRegistrationUiActions.onCreateRequest,
                        onRegenerateExpiredRequest = tenantRegistrationUiActions.onRegenerateExpiredRequest,
                        onRefreshExpiry = tenantRegistrationUiActions.onRefreshExpiry,
                        onClose = tenantRegistrationUiActions.onCloseScreen,
                        onUserInteraction = onUserInteraction
                    )
                } else {
                    MoreScreen(
                        activeUser = activeUser,
                        registeredDevice = registeredDevice,
                        activeSession = activeSession,
                        autoLockSettings = autoLockSettings,
                        settingsFeedbackMessage = settingsFeedbackMessage,
                        licenseUiState = licenseUiState,
                        onLockSession = onLockSession,
                        onSwitchUser = onSwitchUser,
                        onLogout = onLogout,
                        onSelectIdleAutoLock = onSelectIdleAutoLock,
                        onSelectBackgroundAutoLock = onSelectBackgroundAutoLock,
                        onOpenEmployeeManagement = onOpenEmployeeManagement,
                        onOpenOnboardingProgress = onOpenOnboardingProgress,
                        onOpenServiceCatalog = {
                            onUserInteraction()
                            serviceCatalogUiActions.onOpenCatalog()
                        },
                        onOpenBackupRestore = {
                            onUserInteraction()
                            backupUiActions.onOpenBackupRestore()
                        },
                        onOpenReminders = {
                            onUserInteraction()
                            reminderUiActions.onOpenHub(ReminderHubTab.REMINDERS)
                        },
                        onOpenReports = {
                            onUserInteraction()
                            reportUiActions.onOpenReports()
                        },
                        unreadNotificationCount = reminderUiState.unreadNotificationCount,
                        onOpenSqliteDiagnostics = onOpenSqliteDiagnostics,
                        onOpenDeveloperTools = onOpenDeveloperTools,
                        onOpenTenantRegistration = {
                            onUserInteraction()
                            tenantRegistrationUiActions.onOpenScreen()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FinanceAccessDeniedScreen(
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp)
            .testTag("finance_access_denied"),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 460.dp),
            shape = LaundryTheme.shapes.card,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, LaundryTheme.colors.border)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = stringResource(R.string.finance_access_denied_title),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = stringResource(R.string.finance_access_denied_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.finance_access_denied_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onBackToHome,
                    modifier = Modifier.testTag("finance_access_denied_back_button")
                ) {
                    Text(text = stringResource(R.string.finance_access_denied_back))
                }
            }
        }
    }
}

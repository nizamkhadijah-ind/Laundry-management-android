package com.nizamkhadijah.laundrymanagement

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.security.MainLooperIdleTimerScheduler
import com.nizamkhadijah.laundrymanagement.ui.navigation.CustomerUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReceiptUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReportUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.ServiceCatalogUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.ForcePinChangeScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PendingRestoreRestartScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PinLoginScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.ReminderUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.SetupScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupErrorScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupLoadingScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupRecoveryBlockedScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.navigation.BackupUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.AppShellViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerManagementViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.LicenseStatusViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingProgressViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderNotificationViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderNotificationViewModelFactory
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReportViewModel
import com.nizamkhadijah.laundrymanagement.ui.screens.TenantRegistrationUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.StartupUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.TenantRegistrationViewModel

class MainActivity : ComponentActivity() {

    private val onboardingViewModel: OnboardingViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        OnboardingViewModel.Factory(
            onboardingRepositoryProvider = { container.onboardingRepository },
            sessionStoreProvider = { container.processAuthSessionStore },
            deviceRepositoryProvider = { container.deviceRepository },
            userSessionRepositoryProvider = { container.userSessionRepository },
            securitySettingsRepositoryProvider = { container.securitySettingsRepository },
            userRepositoryProvider = { container.userRepository },
            appLockCoordinatorProvider = { container.appLockCoordinator },
            idleTimerSchedulerProvider = { MainLooperIdleTimerScheduler() },
            deviceTypeProvider = {
                if (resources.configuration.smallestScreenWidthDp >= 600) {
                    DeviceType.TABLET
                } else {
                    DeviceType.PHONE
                }
            },
            pendingRestoreJournalProvider = {
                container.coldStartRestoreActivationManager.journalStore.readJournalOrNull()
            },
            postDatabaseOpenHealthCheck = {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    container.coldStartRestoreActivationManager.verifyStartupHealthCheckAndComplete(
                        container.database
                    )
                }
            },
            markRestoreRollbackOnStartupDbError = { reason ->
                container.coldStartRestoreActivationManager.scheduleRollbackIfAwaitingHealthCheck(reason)
            },
            cancelScheduledRestoreProvider = {
                container.restoreRepository.cancelScheduledActivationBeforeRestart()
            },
            postRestoreOutcomeRefreshedHook = {
                backupViewModel.refreshRestoreStateFromWorkspace()
            },
            pendingRestoreJournalResultProvider = {
                container.coldStartRestoreActivationManager.journalStore.readJournalClassified()
            }
        )
    }
    private val employeeManagementViewModel: EmployeeManagementViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        EmployeeManagementViewModel.Factory(
            userRepositoryProvider = { container.userRepository },
            userPermissionRepositoryProvider = { container.userPermissionRepository }
        )
    }
    private val onboardingProgressViewModel: OnboardingProgressViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        OnboardingProgressViewModel.Factory { container.onboardingProgressRepository }
    }
    private val customerManagementViewModel: CustomerManagementViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        CustomerManagementViewModel.Factory { container.customerRepository }
    }
    private val serviceCatalogViewModel: ServiceCatalogViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        ServiceCatalogViewModel.Factory { container.serviceCatalogRepository }
    }
    private val orderCreationViewModel: OrderCreationViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        OrderCreationViewModel.Factory(
            customerRepositoryProvider = { container.customerRepository },
            serviceCatalogRepositoryProvider = { container.serviceCatalogRepository },
            orderCreationCalculatorProvider = { container.orderCreationCalculator },
            orderCreationRepositoryProvider = { container.orderCreationRepository },
            orderReadRepositoryProvider = { container.orderReadRepository },
            productionStageRepositoryProvider = { container.productionStageRepository },
            userPermissionRepositoryProvider = { container.userPermissionRepository },
            qualityControlRepositoryProvider = { container.qualityControlRepository },
            orderHandoverRepositoryProvider = { container.orderHandoverRepository },
            handoverPolicyStoreProvider = { container.handoverPolicyStore },
            paymentRepositoryProvider = { container.paymentRepository }
        )
    }
    private val appShellViewModel: AppShellViewModel by viewModels()
    private val homeViewModel: HomeViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        HomeViewModel.Factory { container.homeDashboardRepository }
    }
    private val licenseStatusViewModel: LicenseStatusViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        LicenseStatusViewModel.Factory { container.h2LicenseProvisioningService }
    }
    private val tenantRegistrationViewModel: TenantRegistrationViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        TenantRegistrationViewModel.Factory { container.tenantRegistrationRepository }
    }
    private val financeViewModel: FinanceViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        FinanceViewModel.Factory(
            paymentRepositoryProvider = { container.paymentRepository },
            refundRepositoryProvider = { container.refundRepository },
            receivableRepositoryProvider = { container.receivableRepository },
            customerBalanceRepositoryProvider = { container.customerBalanceRepository },
            financeManagementRepositoryProvider = { container.financeManagementRepository },
            receiptTemplateRepositoryProvider = { container.receiptTemplateRepository },
            customerRepositoryProvider = { container.customerRepository }
        )
    }
    private val receiptViewModel: ReceiptViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        ReceiptViewModel.Factory(
            receiptDocumentRepositoryProvider = { container.receiptDocumentRepository },
            paymentRepositoryProvider = { container.paymentRepository },
            receiptOutputHandlerProvider = { container.receiptOutputHandler },
            userPermissionRepositoryProvider = { container.userPermissionRepository }
        )
    }
    private val orderExtendedPaymentViewModel: OrderExtendedPaymentViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        OrderExtendedPaymentViewModel.Factory(
            paymentRepositoryProvider = { container.paymentRepository },
            refundRepositoryProvider = { container.refundRepository },
            customerBalanceRepositoryProvider = { container.customerBalanceRepository },
            onOrderPaymentMutated = {
                orderCreationViewModel.retryOrderPaymentSummary()
                financeViewModel.refresh()
            }
        )
    }
    private val backupViewModel: BackupViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        BackupViewModel.Factory(
            fullBackupRepositoryProvider = { container.fullBackupRepository },
            databaseOperationCoordinatorProvider = { container.databaseOperationCoordinator },
            restoreRepositoryProvider = { container.restoreRepository }
        )
    }
    private val reminderNotificationViewModel: ReminderNotificationViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        ReminderNotificationViewModelFactory(
            reminderRepository = container.reminderRepository,
            notificationRepository = container.notificationRepository,
            messageTemplateRepository = container.messageTemplateRepository,
            communicationRepository = container.communicationRepository,
            localNotificationDispatcher = container.localNotificationDispatcher,
            whatsAppIntentLauncher = container.whatsAppIntentLauncher,
            reminderScheduler = container.reminderScheduler
        )
    }
    private val reportViewModel: ReportViewModel by viewModels {
        val container = (application as ZamiraWashApplication).appContainer
        ReportViewModel.Factory(
            reportRepositoryProvider = { container.reportRepository },
            exportRepositoryProvider = { container.exportRepository },
            sessionStoreProvider = { container.processAuthSessionStore }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            val zamiraApp = application as ZamiraWashApplication
            val startupGateState by zamiraApp.startupGateState.collectAsStateWithLifecycle()

            when (val currentGate = startupGateState) {
                is ColdStartStartupGateState.Blocked -> {
                    DisposableEffect(Unit) {
                        enableEdgeToEdge(
                            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        )
                        onDispose {}
                    }
                    LaundryManagementTheme {
                        StartupRecoveryBlockedScreen(
                            state = currentGate,
                            onRetryRecovery = { zamiraApp.retryColdStartRecovery() },
                            onCloseApp = { finishAndRemoveTask() }
                        )
                    }
                }
                is ColdStartStartupGateState.Ready -> {
                    ReadyAppContent(zamiraApp = zamiraApp)
                }
            }
        }
    }

    @Composable
    private fun ReadyAppContent(zamiraApp: ZamiraWashApplication) {
        LaunchedEffect(Unit) {
            zamiraApp.appContainer.scheduleStartupBackupLedgerReconciliation()
            zamiraApp.appContainer.scheduleStartupExportJobReconciliation()
        }
        val startupState by onboardingViewModel.startupState.collectAsStateWithLifecycle()
            val employeeManagementState by employeeManagementViewModel.uiState.collectAsStateWithLifecycle()
            val onboardingProgressState by onboardingProgressViewModel.uiState.collectAsStateWithLifecycle()
            val customerManagementState by customerManagementViewModel.uiState.collectAsStateWithLifecycle()
            val serviceCatalogState by serviceCatalogViewModel.uiState.collectAsStateWithLifecycle()
            val orderCreationState by orderCreationViewModel.uiState.collectAsStateWithLifecycle()
            val selectedDestination by appShellViewModel.selectedDestination.collectAsStateWithLifecycle()
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val selectedOrderFilter by appShellViewModel.selectedOrderFilter.collectAsStateWithLifecycle()
            val customerSearchQuery by appShellViewModel.customerSearchQuery.collectAsStateWithLifecycle()
            val licenseUiState by licenseStatusViewModel.uiState.collectAsStateWithLifecycle()
            val tenantRegistrationUiState by tenantRegistrationViewModel.uiState.collectAsStateWithLifecycle()
            val financeUiState by financeViewModel.uiState.collectAsStateWithLifecycle()
            val receiptUiState by receiptViewModel.uiState.collectAsStateWithLifecycle()
            val orderExtendedPaymentUiState by orderExtendedPaymentViewModel.uiState.collectAsStateWithLifecycle()
            val backupUiState by backupViewModel.uiState.collectAsStateWithLifecycle()
            val reminderUiState by reminderNotificationViewModel.uiState.collectAsStateWithLifecycle()
            val reportUiState by reportViewModel.uiState.collectAsStateWithLifecycle()

            val activeSessionUserKey = (startupState as? StartupUiState.Ready)?.let {
                "${it.business.id}:${it.activeUser.id}:${it.activeUser.role}:${it.activeUser.status}:" +
                    "${it.currentSession?.id}:${it.currentSession?.businessId}:${it.currentSession?.userId}:${it.currentSession?.status}"
            }
            LaunchedEffect(activeSessionUserKey) {
                val ready = startupState as? StartupUiState.Ready
                appShellViewModel.resetForSessionChange()
                appShellViewModel.syncSessionContext(
                    activeUser = ready?.activeUser,
                    activeSession = ready?.currentSession
                )
                employeeManagementViewModel.resetForSessionChange()
                onboardingProgressViewModel.resetForSessionChange()
                customerManagementViewModel.resetForSessionChange()
                serviceCatalogViewModel.resetForSessionChange()
                orderCreationViewModel.resetForSessionChange()
                orderCreationViewModel.syncSessionContext(ready?.activeUser)
                homeViewModel.resetForSessionChange()
                financeViewModel.resetForSessionChange()
                financeViewModel.syncBusinessContext(ready?.business?.id)
                receiptViewModel.resetForSessionChange()
                orderExtendedPaymentViewModel.resetForSessionChange()
                backupViewModel.resetForSessionChange()
                reminderNotificationViewModel.bindSession(ready?.activeUser)
                reportViewModel.resetForSessionChange()
                licenseStatusViewModel.resetForSessionChange()
                tenantRegistrationViewModel.resetForSessionChange()
                ready?.let {
                    licenseStatusViewModel.refresh(it.business.id)
                    zamiraApp.appContainer.scheduleResumeQueuedExportsAfterLogin()
                }
            }
            LaunchedEffect(
                activeSessionUserKey,
                orderCreationState.isOrderDetailVisible,
                orderCreationState.selectedOrderId,
                orderCreationState.selectedOrderDetail?.customerId,
                orderCreationState.createdOrderPayments
            ) {
                val ready = startupState as? StartupUiState.Ready
                val activeOrderId = if (orderCreationState.isOrderDetailVisible) {
                    orderCreationState.selectedOrderId
                } else {
                    null
                }
                receiptViewModel.syncSessionAndOrderContext(
                    activeUser = ready?.activeUser,
                    orderId = activeOrderId,
                    createdPaymentsForOrder = orderCreationState.createdOrderPayments
                )
                orderExtendedPaymentViewModel.bindOrderContext(
                    orderId = activeOrderId,
                    customerId = if (orderCreationState.isOrderDetailVisible) {
                        orderCreationState.selectedOrderDetail?.customerId
                    } else {
                        null
                    },
                    role = ready?.activeUser?.role
                )
            }
            LaunchedEffect(
                activeSessionUserKey,
                selectedDestination,
                orderCreationState.submissionSuccess,
                orderCreationState.submitErrorMessage
            ) {
                val ready = startupState as? StartupUiState.Ready
                if (ready != null && selectedDestination == MainDestination.LAINNYA) {
                    licenseStatusViewModel.refresh(ready.business.id)
                }
            }

            val isHeroHeaderActive = when (startupState) {
                is StartupUiState.NeedsFullSetup,
                is StartupUiState.NeedsOwnerSetup,
                is StartupUiState.NeedsPinLogin,
                is StartupUiState.MustChangePin -> true
                is StartupUiState.Ready -> selectedDestination == MainDestination.BERANDA &&
                    !onboardingProgressState.isOpen &&
                    !reminderUiState.isOpen
                StartupUiState.Loading,
                is StartupUiState.PendingRestoreRestart,
                is StartupUiState.Error -> false
            }
            DisposableEffect(isHeroHeaderActive) {
                enableEdgeToEdge(
                    statusBarStyle = if (isHeroHeaderActive) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                )
                onDispose {}
            }

            LaundryManagementTheme {
                when (val currentStartup = startupState) {
                    StartupUiState.Loading -> {
                        StartupLoadingScreen()
                    }
                    is StartupUiState.PendingRestoreRestart -> {
                        PendingRestoreRestartScreen(
                            journal = currentStartup.journal,
                            isCancelling = currentStartup.isCancelling,
                            errorMessage = currentStartup.errorMessage,
                            onCloseAppForRestart = { finishAndRemoveTask() },
                            onCancelScheduledRestore = onboardingViewModel::cancelPendingRestoreBeforeRestart
                        )
                    }
                    is StartupUiState.Error -> {
                        StartupErrorScreen(
                            message = currentStartup.message,
                            onRetry = onboardingViewModel::loadStartupStatus
                        )
                    }
                    is StartupUiState.NeedsFullSetup -> {
                        SetupScreen(
                            formState = currentStartup.form,
                            existingBusiness = null,
                            onBusinessNameChange = onboardingViewModel::onBusinessNameChanged,
                            onBusinessAddressChange = onboardingViewModel::onBusinessAddressChanged,
                            onBusinessTimezoneChange = onboardingViewModel::onBusinessTimezoneChanged,
                            onOwnerNameChange = onboardingViewModel::onOwnerNameChanged,
                            onOwnerPhoneChange = onboardingViewModel::onOwnerPhoneChanged,
                            onPinChange = onboardingViewModel::onPinChanged,
                            onConfirmPinChange = onboardingViewModel::onConfirmPinChanged,
                            onSubmit = onboardingViewModel::submitSetup
                        )
                    }
                    is StartupUiState.NeedsOwnerSetup -> {
                        SetupScreen(
                            formState = currentStartup.form,
                            existingBusiness = currentStartup.existingBusiness,
                            onBusinessNameChange = onboardingViewModel::onBusinessNameChanged,
                            onBusinessAddressChange = onboardingViewModel::onBusinessAddressChanged,
                            onBusinessTimezoneChange = onboardingViewModel::onBusinessTimezoneChanged,
                            onOwnerNameChange = onboardingViewModel::onOwnerNameChanged,
                            onOwnerPhoneChange = onboardingViewModel::onOwnerPhoneChanged,
                            onPinChange = onboardingViewModel::onPinChanged,
                            onConfirmPinChange = onboardingViewModel::onConfirmPinChanged,
                            onSubmit = onboardingViewModel::submitSetup
                        )
                    }
                    is StartupUiState.NeedsPinLogin -> {
                        PinLoginScreen(
                            business = currentStartup.business,
                            owner = currentStartup.owner,
                            loginState = currentStartup.loginState,
                            onDigitPress = onboardingViewModel::onLoginPinDigitPressed,
                            onBackspace = onboardingViewModel::onLoginPinBackspace,
                            onClear = onboardingViewModel::onLoginPinClear,
                            onConfirm = onboardingViewModel::submitPinLogin,
                            availableUsers = currentStartup.availableUsers,
                            lockMode = currentStartup.lockMode,
                            onSelectUser = onboardingViewModel::selectPinLoginUser
                        )
                    }
                    is StartupUiState.MustChangePin -> {
                        ForcePinChangeScreen(
                            business = currentStartup.business,
                            user = currentStartup.user,
                            formState = currentStartup.form,
                            onNewPinChange = onboardingViewModel::onForceNewPinChanged,
                            onConfirmPinChange = onboardingViewModel::onForceConfirmPinChanged,
                            onSubmit = onboardingViewModel::submitForcePinChange,
                            onLogout = onboardingViewModel::logoutFromForcePinChange
                        )
                    }
                    is StartupUiState.Ready -> {
                        val customerUiActions = remember(currentStartup.activeUser) {
                            CustomerUiActions(
                                onEnsureLoaded = customerManagementViewModel::ensureLoaded,
                                onRefresh = customerManagementViewModel::refreshCustomers,
                                onStatusFilterSelect = customerManagementViewModel::onStatusFilterSelected,
                                onLoadMore = customerManagementViewModel::loadMoreCustomers,
                                onSelectCustomer = customerManagementViewModel::selectCustomer,
                                onCloseDetail = customerManagementViewModel::closeCustomerDetail,
                                onRetryDetail = customerManagementViewModel::retryCustomerDetail,
                                onOpenCreateCustomer = {
                                    customerManagementViewModel.openCreateCustomerDialog(currentStartup.activeUser)
                                },
                                onOpenEditCustomer = customerManagementViewModel::openEditCustomerDialog,
                                onCustomerFormNameChange = customerManagementViewModel::onCustomerFormNameChange,
                                onCustomerFormPhoneChange = customerManagementViewModel::onCustomerFormPhoneChange,
                                onCustomerFormAddressChange = customerManagementViewModel::onCustomerFormAddressChange,
                                onCustomerFormNotesChange = customerManagementViewModel::onCustomerFormNotesChange,
                                onCustomerFormCreditModeChange = customerManagementViewModel::onCustomerFormCreditModeChange,
                                onCustomerFormCreditAmountChange = customerManagementViewModel::onCustomerFormCreditAmountChange,
                                onCustomerFormCreditReasonChange = customerManagementViewModel::onCustomerFormCreditReasonChange,
                                onOpenDuplicateCandidate = customerManagementViewModel::openDuplicateCandidateProfile,
                                onSubmitCustomerForm = customerManagementViewModel::submitCustomerForm,
                                onDismissCustomerForm = customerManagementViewModel::dismissCustomerFormDialog,
                                onRequestArchiveOrReactivate = customerManagementViewModel::requestArchiveOrReactivate,
                                onConfirmStatusChange = customerManagementViewModel::confirmStatusChange,
                                onDismissStatusConfirm = customerManagementViewModel::dismissStatusConfirmDialog,
                                onOpenCreditLimitDialog = customerManagementViewModel::openCreditLimitDialog,
                                onCreditLimitModeChange = customerManagementViewModel::onCreditLimitModeChange,
                                onCreditLimitAmountChange = customerManagementViewModel::onCreditLimitAmountChange,
                                onCreditLimitReasonChange = customerManagementViewModel::onCreditLimitReasonChange,
                                onSubmitCreditLimit = customerManagementViewModel::submitCreditLimitChange,
                                onDismissCreditLimit = customerManagementViewModel::dismissCreditLimitDialog,
                                onSelectCrmTab = customerManagementViewModel::selectCrmTab,
                                onOpenAddNote = customerManagementViewModel::openAddNoteDialog,
                                onOpenEditNote = customerManagementViewModel::openEditNoteDialog,
                                onNoteTypeChange = customerManagementViewModel::onNoteTypeChange,
                                onNoteContentChange = customerManagementViewModel::onNoteContentChange,
                                onSubmitNote = customerManagementViewModel::submitNoteForm,
                                onDismissNote = customerManagementViewModel::dismissNoteDialog,
                                onArchiveNote = customerManagementViewModel::archiveNote,
                                 onDeleteNote = customerManagementViewModel::requestDeleteNote,
                                 onConfirmDeleteNote = customerManagementViewModel::confirmDeleteNote,
                                 onDismissDeleteNote = customerManagementViewModel::dismissDeleteNoteDialog,
                                onOpenOperationalPreferences = customerManagementViewModel::openOperationalPreferencesDialog,
                                onSelectAromaPreference = customerManagementViewModel::onSelectAromaPreference,
                                onToggleWashHandlingPreference = customerManagementViewModel::onToggleWashHandlingPreference,
                                onSelectFinishingPreference = customerManagementViewModel::onSelectFinishingPreference,
                                onSpecialNotesPreferenceChange = customerManagementViewModel::onSpecialNotesPreferenceChange,
                                onSubmitPreference = customerManagementViewModel::submitPreferenceForm,
                                onDismissPreference = customerManagementViewModel::dismissPreferenceDialog,
                                onDeletePreference = customerManagementViewModel::deletePreference,
                                onOpenAddFollowUp = customerManagementViewModel::openAddFollowUpDialog,
                                onFollowUpTypeChange = customerManagementViewModel::onFollowUpTypeChange,
                                onFollowUpDescriptionChange = customerManagementViewModel::onFollowUpDescriptionChange,
                                onFollowUpDuePresetChange = customerManagementViewModel::onFollowUpDuePresetChange,
                                onFollowUpAssigneeChange = customerManagementViewModel::onFollowUpAssigneeChange,
                                onSubmitFollowUp = customerManagementViewModel::submitFollowUpForm,
                                onDismissFollowUp = customerManagementViewModel::dismissFollowUpDialog,
                                onCompleteFollowUp = customerManagementViewModel::completeFollowUp,
                                onCancelFollowUp = customerManagementViewModel::cancelFollowUp,
                                onDismissFeedback = customerManagementViewModel::dismissFeedback
                            )
                        }
                        val serviceCatalogUiActions = remember {
                            ServiceCatalogUiActions(
                                onOpenCatalog = serviceCatalogViewModel::openCatalog,
                                onCloseCatalog = serviceCatalogViewModel::closeCatalog,
                                onRefresh = serviceCatalogViewModel::refreshCatalog,
                                onSelectTab = serviceCatalogViewModel::selectTab,
                                onSelectCategoryFilter = serviceCatalogViewModel::selectCategoryFilter,
                                onDismissFeedback = serviceCatalogViewModel::dismissFeedback,
                                onOpenAddService = serviceCatalogViewModel::openAddServiceDialog,
                                onOpenEditService = serviceCatalogViewModel::openEditServiceDialog,
                                onServiceCategoryChange = serviceCatalogViewModel::onServiceCategoryChange,
                                onServiceCodeChange = serviceCatalogViewModel::onServiceCodeChange,
                                onServiceNameChange = serviceCatalogViewModel::onServiceNameChange,
                                onServiceUnitChange = serviceCatalogViewModel::onServiceUnitChange,
                                onServicePricingModeChange = serviceCatalogViewModel::onServicePricingModeChange,
                                onServiceBasePriceChange = serviceCatalogViewModel::onServiceBasePriceChange,
                                onServiceDurationChange = serviceCatalogViewModel::onServiceDurationChange,
                                onServiceDescriptionChange = serviceCatalogViewModel::onServiceDescriptionChange,
                                onServiceOtherNoteChange = serviceCatalogViewModel::onServiceOtherNoteChange,
                                onSubmitService = serviceCatalogViewModel::submitServiceForm,
                                onDismissService = serviceCatalogViewModel::dismissServiceDialog,
                                onToggleServiceStatus = serviceCatalogViewModel::toggleServiceStatus,
                                onDeleteService = serviceCatalogViewModel::deleteUnusedService,
                                onOpenAddVariant = serviceCatalogViewModel::openAddVariantDialog,
                                onOpenEditVariant = serviceCatalogViewModel::openEditVariantDialog,
                                onVariantCodeChange = serviceCatalogViewModel::onVariantCodeChange,
                                onVariantNameChange = serviceCatalogViewModel::onVariantNameChange,
                                onVariantPricingModeChange = serviceCatalogViewModel::onVariantPricingModeChange,
                                onVariantFixedPriceChange = serviceCatalogViewModel::onVariantFixedPriceChange,
                                onVariantAdjustmentTypeChange = serviceCatalogViewModel::onVariantAdjustmentTypeChange,
                                onVariantAdjustmentValueChange = serviceCatalogViewModel::onVariantAdjustmentValueChange,
                                onVariantRoundingModeChange = serviceCatalogViewModel::onVariantRoundingModeChange,
                                onVariantRoundingIncrementChange = serviceCatalogViewModel::onVariantRoundingIncrementChange,
                                onVariantMinWeightChange = serviceCatalogViewModel::onVariantMinWeightChange,
                                onVariantMinFeeChange = serviceCatalogViewModel::onVariantMinFeeChange,
                                onVariantCutoffTimeChange = serviceCatalogViewModel::onVariantCutoffTimeChange,
                                onSubmitVariant = serviceCatalogViewModel::submitVariantForm,
                                onDismissVariant = serviceCatalogViewModel::dismissVariantDialog,
                                onToggleVariantStatus = serviceCatalogViewModel::toggleVariantStatus,
                                onDeleteVariant = serviceCatalogViewModel::deleteUnusedVariant,
                                onOpenAddFee = serviceCatalogViewModel::openAddFeeDialog,
                                onOpenEditFee = serviceCatalogViewModel::openEditFeeDialog,
                                onFeeScopeChange = serviceCatalogViewModel::onFeeScopeChange,
                                onFeeServiceChange = serviceCatalogViewModel::onFeeServiceChange,
                                onFeeCodeChange = serviceCatalogViewModel::onFeeCodeChange,
                                onFeeNameChange = serviceCatalogViewModel::onFeeNameChange,
                                onFeeCalcTypeChange = serviceCatalogViewModel::onFeeCalculationTypeChange,
                                onFeeAmountChange = serviceCatalogViewModel::onFeeAmountChange,
                                onFeePercentageChange = serviceCatalogViewModel::onFeePercentageChange,
                                onFeeModeChange = serviceCatalogViewModel::onFeeApplicationModeChange,
                                onFeeOptionalChange = serviceCatalogViewModel::onFeeOptionalChange,
                                onFeeDescriptionChange = serviceCatalogViewModel::onFeeDescriptionChange,
                                onSubmitFee = serviceCatalogViewModel::submitFeeForm,
                                onDismissFee = serviceCatalogViewModel::dismissFeeDialog,
                                onToggleFeeStatus = serviceCatalogViewModel::toggleFeeStatus,
                                onDeleteFee = serviceCatalogViewModel::deleteUnusedFee,
                                onSimSelectService = serviceCatalogViewModel::selectSimulatorService,
                                onSimSelectVariant = serviceCatalogViewModel::selectSimulatorVariant,
                                onSimWeightChange = serviceCatalogViewModel::onSimulatorWeightKgChange,
                                onSimQuantityChange = serviceCatalogViewModel::onSimulatorQuantityChange,
                                onSimToggleFee = serviceCatalogViewModel::toggleSimulatorFee
                            )
                        }
                        val orderCreationUiActions = remember(currentStartup.activeUser) {
                            OrderCreationUiActions(
                                onEnsureOrdersLoaded = orderCreationViewModel::ensureOrdersLoaded,
                                onRefreshOrders = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.refreshOrdersList()
                                },
                                onOpenOrderDetail = { orderId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openOrderDetail(orderId)
                                },
                                onCloseOrderDetail = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.closeOrderDetail()
                                },
                                onRetryOrderDetail = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryOrderDetail()
                                },
                                onRetryOrderProductionProgress = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryOrderProductionProgress()
                                },
                                onStartProductionStage = { stageId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.startProductionStage(stageId)
                                },
                                onCompleteProductionStage = { stageId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.completeProductionStage(stageId)
                                },
                                onRetryFailedProductionStageAction = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryFailedProductionStageAction()
                                },
                                onDismissProductionActionFeedback = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissProductionActionFeedback()
                                },
                                onRetryOrderQualityControl = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryOrderQualityControl()
                                },
                                onOpenRecordQcDialog = { orderItemId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openRecordQcDialog(orderItemId)
                                },
                                onDismissRecordQcDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissRecordQcDialog()
                                },
                                onSelectRecordQcStatus = { status ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.selectRecordQcStatus(status)
                                },
                                onUpdateRecordQcNotes = { notes ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateRecordQcNotes(notes)
                                },
                                onAddDraftQcFinding = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.addDraftQcFinding()
                                },
                                onRemoveDraftQcFinding = { draftId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.removeDraftQcFinding(draftId)
                                },
                                onUpdateDraftQcFindingCode = { draftId, code ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateDraftQcFindingCode(draftId, code)
                                },
                                onUpdateDraftQcFindingType = { draftId, type ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateDraftQcFindingType(draftId, type)
                                },
                                onUpdateDraftQcFindingSeverity = { draftId, severity ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateDraftQcFindingSeverity(draftId, severity)
                                },
                                onUpdateDraftQcFindingDescription = { draftId, desc ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateDraftQcFindingDescription(draftId, desc)
                                },
                                onRegenerateQcIdempotencyKey = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.regenerateQcIdempotencyKey()
                                },
                                onSubmitRecordQc = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.submitRecordQc()
                                },
                                onOpenResolveFindingDialog = { orderItemId, finding ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openResolveFindingDialog(orderItemId, finding)
                                },
                                onOpenAcceptFindingDialog = { orderItemId, finding ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openAcceptFindingDialog(orderItemId, finding)
                                },
                                onDismissFindingActionDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissFindingActionDialog()
                                },
                                onUpdateFindingActionNotes = { notes ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateFindingActionNotes(notes)
                                },
                                onSubmitFindingAction = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.submitFindingAction()
                                },
                                onConfirmPackingReady = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.confirmPackingReady()
                                },
                                onRetryFailedQcAction = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryFailedQcAction()
                                },
                                onDismissQcFeedback = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissQcFeedback()
                                },
                                onRetryOrderHandoverSummary = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryOrderHandoverSummary()
                                },
                                onOpenExecuteHandoverDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openExecuteHandoverDialog()
                                },
                                onDismissExecuteHandoverDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissExecuteHandoverDialog()
                                },
                                onToggleExecuteHandoverItem = { orderItemId, selected ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.toggleExecuteHandoverItem(orderItemId, selected)
                                },
                                onUpdateExecuteHandoverItemQuantity = { orderItemId, qty ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateExecuteHandoverItemQuantity(orderItemId, qty)
                                },
                                onUpdateExecuteHandoverRecipientName = { name ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateExecuteHandoverRecipientName(name)
                                },
                                onUpdateExecuteHandoverRecipientRelation = { relation ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateExecuteHandoverRecipientRelation(relation)
                                },
                                onUpdateExecuteHandoverNotes = { notes ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateExecuteHandoverNotes(notes)
                                },
                                onToggleExecuteHandoverPaymentOverride = { enabled ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.toggleExecuteHandoverPaymentOverride(enabled)
                                },
                                onUpdateExecuteHandoverOverrideReason = { reason ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateExecuteHandoverOverrideReason(reason)
                                },
                                onProceedToExecuteHandoverConfirmation = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.proceedToExecuteHandoverConfirmation()
                                },
                                onBackToExecuteHandoverForm = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.backToExecuteHandoverForm()
                                },
                                onRegenerateHandoverIdempotencyKey = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.regenerateHandoverIdempotencyKey()
                                },
                                onSubmitExecuteHandover = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.submitExecuteHandover()
                                },
                                onOpenCancelHandoverDialog = { handover ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openCancelHandoverDialog(handover)
                                },
                                onDismissCancelHandoverDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissCancelHandoverDialog()
                                },
                                onUpdateCancelHandoverReason = { reason ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updateCancelHandoverReason(reason)
                                },
                                onProceedToCancelHandoverConfirmation = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.proceedToCancelHandoverConfirmation()
                                },
                                onBackToCancelHandoverForm = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.backToCancelHandoverForm()
                                },
                                onRegenerateCancelHandoverIdempotencyKey = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.regenerateCancelHandoverIdempotencyKey()
                                },
                                onSubmitCancelHandover = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.submitCancelHandover()
                                },
                                onRetryFailedHandoverAction = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryFailedHandoverAction()
                                },
                                onDismissHandoverFeedback = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissHandoverFeedback()
                                },
                                onRetryOrderPaymentSummary = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryOrderPaymentSummary()
                                },
                                onOpenReceiveCashPaymentDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openReceiveCashPaymentDialog()
                                },
                                onRetryLoadCashPaymentOptions = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryLoadCashPaymentOptions()
                                },
                                onDismissReceiveCashPaymentDialog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissReceiveCashPaymentDialog()
                                },
                                onSelectPaymentMethod = { methodId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.selectPaymentMethod(methodId)
                                },
                                onSelectPaymentAccount = { accountId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.selectPaymentAccount(accountId)
                                },
                                onUpdatePaymentReceivedAmount = { raw ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updatePaymentReceivedAmount(raw)
                                },
                                onUpdatePaymentNotes = { raw ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.updatePaymentNotes(raw)
                                },
                                onRegeneratePaymentIdempotencyKey = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.regeneratePaymentIdempotencyKey()
                                },
                                onSubmitCashPayment = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.submitCashPayment()
                                },
                                onDismissPaymentFeedback = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissPaymentFeedback()
                                },
                                onOpenCreateOrder = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.openCreateOrder(currentStartup.activeUser)
                                },
                                onStartAnotherOrder = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.startAnotherOrder()
                                },
                                onCloseCreateOrder = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.closeCreateOrder()
                                },
                                onCustomerSearchChange = { query ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.onCustomerSearchQueryChange(query)
                                },
                                onRetryCustomers = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryLoadCustomers()
                                },
                                onLoadMoreCustomers = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.loadMoreCustomers()
                                },
                                onToggleCustomerPicker = { expanded ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.toggleCustomerPickerExpanded(expanded)
                                },
                                onSelectCustomer = { customer ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.selectCustomer(customer)
                                },
                                onRetryCatalog = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.retryLoadCatalog()
                                },
                                onAddDraftItem = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.addDraftItem()
                                },
                                onRemoveDraftItem = { lineId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.removeDraftItem(lineId)
                                },
                                onSelectItemService = { lineId, serviceId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.selectItemService(lineId, serviceId)
                                },
                                onSelectItemVariant = { lineId, variantId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.selectItemVariant(lineId, variantId)
                                },
                                onItemWeightKgChange = { lineId, weight ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.onItemWeightKgChange(lineId, weight)
                                },
                                onItemQuantityChange = { lineId, qty ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.onItemQuantityChange(lineId, qty)
                                },
                                onStepItemQuantity = { lineId, delta ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.stepItemQuantity(lineId, delta)
                                },
                                onToggleItemFee = { lineId, feeId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.toggleItemFee(lineId, feeId)
                                },
                                onToggleOrderFee = { feeId ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.toggleOrderFee(feeId)
                                },
                                onNotesChange = { notes ->
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.onNotesChange(notes)
                                },
                                onRegenerateIdempotencyKey = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.regenerateIdempotencyKeyAfterConflict()
                                },
                                onDismissSubmitError = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.dismissSubmitError()
                                },
                                onSubmitOrder = {
                                    onboardingViewModel.onUserInteraction()
                                    orderCreationViewModel.submitOrder()
                                }
                            )
                        }
                        val receiptUiActions = remember(activeSessionUserKey) {
                            ReceiptUiActions(
                                onIssueOrderReceipt = { orderId ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.issueOrderReceipt(orderId)
                                },
                                onIssuePaymentReceipt = { paymentId ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.issuePaymentReceipt(paymentId)
                                },
                                onLoadOrderReceiptHistory = { orderId ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.loadOrderReceiptHistory(orderId)
                                },
                                onLoadPaymentReceiptHistory = { paymentId ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.loadPaymentReceiptHistory(paymentId)
                                },
                                onRefreshHistory = {
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.refreshAllHistory()
                                },
                                onOpenHistoricalReceipt = { documentId ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.openHistoricalReceiptForPreview(documentId)
                                },
                                onDismissPreview = {
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.dismissPreview()
                                },
                                onRequestOutput = { channel ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.requestOutput(channel)
                                },
                                onDismissOutputFeedback = {
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.dismissOutputFeedback()
                                },
                                onDismissIssueFeedback = {
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.dismissIssueFeedback()
                                },
                                onOpenPrinterPicker = {
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.openThermalPrinterPicker()
                                },
                                onDismissPrinterPicker = {
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.dismissThermalPrinterPicker()
                                },
                                onSelectThermalPrinter = { address ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.printToThermalPrinter(address)
                                },
                                onBluetoothPermissionResult = { granted ->
                                    onboardingViewModel.onUserInteraction()
                                    receiptViewModel.onBluetoothPermissionResult(granted)
                                }
                            )
                        }
                        LaundryAppShell(
                            selectedDestination = selectedDestination,
                            onSelectDestination = appShellViewModel::selectDestination,
                            homeUiState = homeUiState.copy(
                                configuredBusinessName = currentStartup.business.businessName
                            ),
                            onRefreshHome = homeViewModel::refresh,
                            onRetryHomeCashInToday = homeViewModel::retryCashInToday,
                            onRetryHomeOrdersToday = homeViewModel::retryOrdersToday,
                            selectedOrderFilter = selectedOrderFilter,
                            onSelectOrderFilter = appShellViewModel::selectOrderFilter,
                            onOpenOrdersWithFilter = appShellViewModel::openOrdersWithFilter,
                            customerSearchQuery = customerSearchQuery,
                            onCustomerSearchQueryChange = { query ->
                                appShellViewModel.updateCustomerSearchQuery(query)
                                customerManagementViewModel.onSearchQueryChanged(query)
                            },
                            activeUser = currentStartup.activeUser,
                            registeredDevice = currentStartup.currentDevice,
                            activeSession = currentStartup.currentSession,
                            autoLockSettings = currentStartup.autoLockSettings,
                            settingsFeedbackMessage = currentStartup.settingsFeedbackMessage,
                            licenseUiState = licenseUiState,
                            onUserInteraction = onboardingViewModel::onUserInteraction,
                            onLockSession = onboardingViewModel::lockCurrentSession,
                            onSwitchUser = onboardingViewModel::initiateSwitchUser,
                            onLogout = onboardingViewModel::logoutCurrentSession,
                            onSelectIdleAutoLock = onboardingViewModel::updateIdleAutoLockOption,
                            onSelectBackgroundAutoLock = onboardingViewModel::updateBackgroundAutoLockOption,
                            employeeManagementUiState = employeeManagementState,
                            onOpenEmployeeManagement = {
                                employeeManagementViewModel.openManagement(currentStartup.activeUser)
                            },
                            onCloseEmployeeManagement = employeeManagementViewModel::closeManagement,
                            onEmployeeNameChange = employeeManagementViewModel::onDisplayNameChanged,
                            onEmployeePhoneChange = employeeManagementViewModel::onPhoneChanged,
                            onCreateEmployee = employeeManagementViewModel::createEmployee,
                            onDismissTemporaryPin = employeeManagementViewModel::dismissTemporaryPin,
                            onToggleEmployeeStatus = employeeManagementViewModel::toggleEmployeeStatus,
                            onSelectEmployee = employeeManagementViewModel::selectEmployee,
                            onCloseEmployeeProfile = employeeManagementViewModel::closeEmployeeProfile,
                            onToggleEmployeePermission = employeeManagementViewModel::toggleEmployeePermission,
                            onRetryLoadEmployeePermissions = employeeManagementViewModel::retryLoadSelectedEmployeePermissions,
                            onRequestResetEmployeePin = employeeManagementViewModel::requestResetEmployeePin,
                            onConfirmResetEmployeePin = employeeManagementViewModel::confirmResetEmployeePin,
                            onDismissResetEmployeePinDialog = employeeManagementViewModel::dismissResetEmployeePinDialog,
                            onDismissResetTemporaryPin = employeeManagementViewModel::dismissResetTemporaryPin,
                            onboardingProgressUiState = onboardingProgressState,
                            onOpenOnboardingProgress = {
                                onboardingProgressViewModel.openProgress(currentStartup.activeUser)
                            },
                            onCloseOnboardingProgress = onboardingProgressViewModel::closeProgress,
                            onRetryOnboardingProgress = onboardingProgressViewModel::refresh,
                            onStartOnboardingStep = onboardingProgressViewModel::startStep,
                            onCompleteOnboardingStep = onboardingProgressViewModel::completeStep,
                            onRequestSkipOnboardingStep = onboardingProgressViewModel::requestSkipStep,
                            onConfirmSkipOnboardingStep = onboardingProgressViewModel::confirmSkipStep,
                            onDismissOnboardingSkipDialog = onboardingProgressViewModel::dismissSkipDialog,
                            onResumeSkippedOnboardingStep = onboardingProgressViewModel::resumeSkippedStep,
                            customerManagementUiState = customerManagementState,
                            customerUiActions = customerUiActions,
                            serviceCatalogUiState = serviceCatalogState,
                            serviceCatalogUiActions = serviceCatalogUiActions,
                            orderCreationUiState = orderCreationState,
                            orderCreationUiActions = orderCreationUiActions,
                            receiptUiState = receiptUiState,
                            receiptUiActions = receiptUiActions,
                            orderExtendedPaymentUiState = orderExtendedPaymentUiState,
                            orderExtendedPaymentActions = remember(activeSessionUserKey) {
                                OrderExtendedPaymentActions(
                                    onRefresh = orderExtendedPaymentViewModel::refresh,
                                    onDismissFeedback = orderExtendedPaymentViewModel::dismissFeedback,
                                    onSubmitNonCashPending = orderExtendedPaymentViewModel::submitNonCashPending,
                                    onPayWithDeposit = orderExtendedPaymentViewModel::payWithDeposit,
                                    onPayWithCredit = orderExtendedPaymentViewModel::payWithCredit,
                                    onRequestRefund = orderExtendedPaymentViewModel::requestRefund,
                                    onReversePayment = orderExtendedPaymentViewModel::reversePayment
                                )
                            },
                            financeUiState = financeUiState,
                            onRefreshFinance = financeViewModel::refresh,
                            onRetryFinanceCashBalance = financeViewModel::retryCashBalance,
                            onRetryFinancePendingPayments = financeViewModel::retryPendingPayments,
                            financeUiActions = remember(activeSessionUserKey) {
                                com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions(
                                    onSelectTab = financeViewModel::selectTab,
                                    onRefreshWorkspace = financeViewModel::loadWorkspace,
                                    onDismissFeedback = financeViewModel::dismissFeedback,
                                    onConfirmPendingPayment = financeViewModel::confirmPendingPayment,
                                    onRejectPendingPayment = financeViewModel::rejectPendingPayment,
                                    onReversePayment = financeViewModel::reversePayment,
                                    onApproveRefund = financeViewModel::approveRefund,
                                    onRejectRefund = financeViewModel::rejectRefund,
                                    onPayRefund = financeViewModel::payRefund,
                                    onWriteOffReceivable = financeViewModel::writeOffReceivable,
                                    onCreateDepositAccount = financeViewModel::createDepositAccount,
                                    onAdjustDeposit = financeViewModel::adjustDeposit,
                                    onSetDepositStatus = financeViewModel::setDepositStatus,
                                    onCreateCreditAccount = financeViewModel::createCreditAccount,
                                    onAdjustCredit = financeViewModel::adjustCredit,
                                    onSetCreditStatus = financeViewModel::setCreditStatus,
                                    onSaveFinancialAccount = financeViewModel::saveFinancialAccount,
                                    onSavePaymentMethod = financeViewModel::savePaymentMethod,
                                    onSaveExpenseCategory = financeViewModel::saveExpenseCategory,
                                    onCreateExpense = financeViewModel::createExpense,
                                    onPayExpense = financeViewModel::payExpense,
                                    onCreateAccountTransfer = financeViewModel::createAccountTransfer,
                                    onCreateAccountAdjustment = financeViewModel::createAccountAdjustment,
                                    onPostAccountAdjustment = financeViewModel::postAccountAdjustment,
                                    onRejectAccountAdjustment = financeViewModel::rejectAccountAdjustment,
                                    onCreateOwnerFunding = financeViewModel::createOwnerFunding,
                                    onPostOwnerFunding = financeViewModel::postOwnerFunding,
                                    onRejectOwnerFunding = financeViewModel::rejectOwnerFunding,
                                    onRecordCashCount = financeViewModel::recordCashCount,
                                    onApproveCashCount = financeViewModel::approveCashCount,
                                    onRejectCashCount = financeViewModel::rejectCashCount,
                                    onCreateReceiptTemplate = financeViewModel::createReceiptTemplate,
                                    onPublishReceiptTemplateVersion = financeViewModel::publishReceiptTemplateVersion,
                                    onSetDefaultReceiptTemplate = financeViewModel::setDefaultReceiptTemplate,
                                    onSetReceiptTemplateStatus = financeViewModel::setReceiptTemplateStatus
                                )
                            },
                            databaseProvider = {
                                (application as? ZamiraWashApplication)?.appContainer?.database
                            },
                            databaseOperationCoordinatorProvider = {
                                (application as? ZamiraWashApplication)?.appContainer?.databaseOperationCoordinator
                            },
                            h2LicenseVerificationServiceProvider = {
                                (application as? ZamiraWashApplication)?.appContainer?.h2LicenseVerificationService
                            },
                            h2JcsCanonicalizerProvider = {
                                (application as? ZamiraWashApplication)?.appContainer?.h2JcsCanonicalizer
                            },
                            onLicenseStateChanged = {
                                licenseStatusViewModel.refresh(currentStartup.business.id)
                            },
                            backupUiState = backupUiState,
                            backupUiActions = remember(activeSessionUserKey) {
                                BackupUiActions(
                                    onOpenBackupRestore = {
                                        backupViewModel.openScreen(currentStartup.activeUser)
                                    },
                                    onCloseBackupRestore = backupViewModel::closeScreen,
                                    onPasswordChange = backupViewModel::onPasswordChanged,
                                    onConfirmPasswordChange = backupViewModel::onConfirmPasswordChanged,
                                    onValidateBeforeSaf = {
                                        backupViewModel.validateReadyForSafPicker(currentStartup.activeUser)
                                    },
                                    suggestBackupFileName = {
                                        backupViewModel.suggestBackupFileName()
                                    },
                                    onSafExportUriSelected = { uri ->
                                        backupViewModel.onSafExportUriResult(uri, currentStartup.activeUser)
                                    },
                                    onDismissFeedback = backupViewModel::dismissFeedback,
                                    onRunKdfBenchmark = {
                                        backupViewModel.runKdfBenchmark(currentStartup.activeUser)
                                    },
                                    onRestorePasswordChange = backupViewModel::onRestorePasswordChanged,
                                    onValidateRestoreBeforeSaf = {
                                        backupViewModel.validateReadyForRestoreSafPicker(currentStartup.activeUser)
                                    },
                                    onSafRestoreUriSelected = { uri ->
                                        backupViewModel.onSafRestoreUriResult(uri, currentStartup.activeUser)
                                    },
                                    onCancelRestorePrepare = backupViewModel::cancelRestorePreparation,
                                    onConfirmScheduledRestore = {
                                        backupViewModel.confirmScheduledRestore(currentStartup.activeUser)
                                    },
                                    onCancelPreparedRestore = backupViewModel::cancelPreparedRestore,
                                    onCancelScheduledRestoreBeforeRestart = backupViewModel::cancelScheduledRestoreBeforeRestart,
                                    onRequestCloseAppForRestart = { finishAndRemoveTask() },
                                    onDismissRestoreFeedback = backupViewModel::dismissRestoreFeedback,
                                    onDismissPostStartupRestoreOutcome = backupViewModel::dismissPostStartupRestoreOutcome
                                )
                            },
                            reminderUiState = reminderUiState,
                            reminderUiActions = remember(activeSessionUserKey) {
                                ReminderUiActions(
                                    onOpenHub = { tab ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openHub(tab)
                                    },
                                    onCloseHub = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.closeHub()
                                    },
                                    onSelectTab = { tab ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.selectTab(tab)
                                    },
                                    onRefreshAndEvaluate = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.evaluateAndRefreshAll()
                                    },
                                    onPermissionResult = reminderNotificationViewModel::refreshPermissionStatus,
                                    onDismissFeedback = reminderNotificationViewModel::dismissFeedback,
                                    onSetReminderStatusFilter = reminderNotificationViewModel::setReminderStatusFilter,
                                    onSetReminderTargetFilter = reminderNotificationViewModel::setReminderTargetFilter,
                                    onLoadMoreReminders = reminderNotificationViewModel::loadMoreReminders,
                                    onSelectReminder = reminderNotificationViewModel::selectReminder,
                                    onCompleteReminder = { id ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.completeReminder(id)
                                    },
                                    onDismissReminder = { id ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.dismissReminder(id)
                                    },
                                    onOpenWhatsAppForReminder = { item ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openWhatsAppForReminder(item)
                                    },
                                    onToggleOnlyUnread = reminderNotificationViewModel::toggleOnlyUnreadNotifications,
                                    onLoadMoreNotifications = reminderNotificationViewModel::loadMoreNotifications,
                                    onMarkNotificationRead = { id ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.markNotificationRead(id)
                                    },
                                    onMarkAllNotificationsRead = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.markAllNotificationsRead()
                                    },
                                    onOpenCreateRule = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openCreateRuleForm()
                                    },
                                    onOpenEditRule = { rule ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openEditRuleForm(rule)
                                    },
                                    onUpdateRuleForm = reminderNotificationViewModel::updateRuleForm,
                                    onSaveRuleForm = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.saveRuleForm()
                                    },
                                    onCloseRuleForm = reminderNotificationViewModel::closeRuleForm,
                                    onToggleRuleEnabled = { rule, enabled ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.toggleRuleEnabled(rule, enabled)
                                    },
                                    onOpenCreateTemplate = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openCreateTemplateForm()
                                    },
                                    onOpenEditTemplate = { template ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openEditTemplateForm(template)
                                    },
                                    onUpdateTemplateForm = reminderNotificationViewModel::updateTemplateForm,
                                    onSaveTemplateForm = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.saveTemplateForm()
                                    },
                                    onCloseTemplateForm = reminderNotificationViewModel::closeTemplateForm,
                                    onToggleTemplateStatus = { template, active ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.toggleTemplateStatus(template, active)
                                    },
                                    onOpenWhatsAppForTemplate = { template ->
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.openWhatsAppForTemplate(template)
                                    },
                                    onSelectComposerTemplate = reminderNotificationViewModel::selectComposerTemplate,
                                    onUpdateComposerPhone = reminderNotificationViewModel::updateComposerPhone,
                                    onUpdateComposerMessage = reminderNotificationViewModel::updateComposerMessage,
                                    onOpenWhatsAppIntent = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.prepareAndOpenWhatsApp()
                                    },
                                    onCopyComposerMessage = reminderNotificationViewModel::copyComposerMessage,
                                    onConfirmWhatsAppSent = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.confirmWhatsAppSent()
                                    },
                                    onCancelWhatsAppCommunication = {
                                        onboardingViewModel.onUserInteraction()
                                        reminderNotificationViewModel.cancelWhatsAppCommunication()
                                    },
                                    onCloseWhatsAppComposer = reminderNotificationViewModel::closeWhatsAppComposer,
                                    onSetHistoryStatusFilter = reminderNotificationViewModel::setHistoryStatusFilter,
                                    onLoadMoreHistory = reminderNotificationViewModel::loadMoreHistory
                                )
                            },
                            reportUiState = reportUiState,
                            reportUiActions = remember(activeSessionUserKey) {
                                ReportUiActions(
                                    onOpenReports = {
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.openReports()
                                    },
                                    onCloseReports = {
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.closeReports()
                                    },
                                    onRefresh = {
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.loadReport()
                                    },
                                    onSelectPeriod = { period ->
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.selectPeriod(period)
                                    },
                                    onCustomStartDateChange = reportViewModel::onCustomStartDateChanged,
                                    onCustomEndDateChange = reportViewModel::onCustomEndDateChanged,
                                    onApplyCustomDateRange = {
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.applyCustomDateRange()
                                    },
                                    onSelectExportType = reportViewModel::selectExportType,
                                    onSelectExportFormat = reportViewModel::selectExportFormat,
                                    onPrepareSafSaveForJob = { jobId ->
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.prepareSafSaveForJob(jobId)
                                    },
                                    onSafExportUriSelected = { uri ->
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.onSafExportUriSelected(uri)
                                    },
                                    onExportPrivateAppStorage = { type, format ->
                                        onboardingViewModel.onUserInteraction()
                                        reportViewModel.requestExport(type, format)
                                    },
                                    onDismissFeedback = reportViewModel::dismissFeedback
                                )
                            },
                            tenantRegistrationUiState = tenantRegistrationUiState,
                            tenantRegistrationUiActions = remember(activeSessionUserKey) {
                                TenantRegistrationUiActions(
                                    onOpenScreen = {
                                        onboardingViewModel.onUserInteraction()
                                        tenantRegistrationViewModel.openScreen()
                                    },
                                    onCloseScreen = {
                                        onboardingViewModel.onUserInteraction()
                                        tenantRegistrationViewModel.closeScreen()
                                    },
                                    onCreateRequest = {
                                        onboardingViewModel.onUserInteraction()
                                        tenantRegistrationViewModel.createRequest()
                                    },
                                    onRegenerateExpiredRequest = {
                                        onboardingViewModel.onUserInteraction()
                                        tenantRegistrationViewModel.regenerateExpiredRequest()
                                    },
                                    onRefreshExpiry = {
                                        tenantRegistrationViewModel.refreshExpiry()
                                    }
                                )
                            }
                        )
                    }
                }
            }
    }
}

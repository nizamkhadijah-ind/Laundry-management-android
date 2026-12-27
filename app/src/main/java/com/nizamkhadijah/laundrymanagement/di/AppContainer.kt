package com.nizamkhadijah.laundrymanagement.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.nizamkhadijah.laundrymanagement.BuildConfig
import com.nizamkhadijah.laundrymanagement.data.backup.BackupJobLedgerStore
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartRestoreActivationManager
import com.nizamkhadijah.laundrymanagement.data.backup.FullBackupCoordinator
import com.nizamkhadijah.laundrymanagement.data.backup.RestoreCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.receipt.AndroidReceiptOutputHandler
import com.nizamkhadijah.laundrymanagement.data.reminder.AndroidLocalNotificationDispatcher
import com.nizamkhadijah.laundrymanagement.data.reminder.AndroidWhatsAppIntentLauncher
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationEngine
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderScheduler
import com.nizamkhadijah.laundrymanagement.debuglicense.DebugH2LicenseFeature
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepository
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.AuditLogRepository
import com.nizamkhadijah.laundrymanagement.data.repository.AuditLogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepository
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessSettingsRepository
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessSettingsRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.CommunicationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerDepositTransferRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepository
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.HomeDashboardRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.MessageTemplateRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.NotificationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingProgressRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingProgressRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerBalanceRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceManagementRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceivableRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.RefundRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptTemplateRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptTemplateRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReminderRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.SecuritySettingsRepository
import com.nizamkhadijah.laundrymanagement.data.repository.SecuritySettingsRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserSessionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserSessionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.repository.ReportRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReportRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.export.WorkManagerExportWorkScheduler
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ExportRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.data.repository.IncidentAndReworkRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderHandoverRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ProductionStageRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ProductionTaskRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ProductionWorkflowRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.QualityControlRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.backup.FullBackupRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreRepository
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardRepository
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferRepository
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2ClaimsValidator
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2OfflineValidityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseRemoteSource
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.StrictJsonH2ClaimsParser
import com.nizamkhadijah.laundrymanagement.domain.license.SystemH2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.UnprovisionedH2LicenseRemoteSource
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.AppPartnerGrantPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.partner.EcdsaPartnerCreditGrantVerifier
import com.nizamkhadijah.laundrymanagement.domain.partner.EcdsaPartnerProfileSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditGrantVerifier
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerGrantPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.SystemPartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.UncontractedCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.UnprovisionedPartnerProgramRuleSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.UtcCalendarCreditExpiryCalculator
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceManagementRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputHandler
import com.nizamkhadijah.laundrymanagement.domain.production.DataStoreHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentAndReworkRepository
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowRepository
import com.nizamkhadijah.laundrymanagement.domain.production.QualityControlRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.CommunicationRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher
import com.nizamkhadijah.laundrymanagement.domain.reminder.MessageTemplateRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.NotificationRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.ReminderRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.WhatsAppIntentLauncher
import com.nizamkhadijah.laundrymanagement.domain.security.AppLockCoordinator
import com.nizamkhadijah.laundrymanagement.domain.security.DataStoreInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.data.repository.TenantRegistrationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.repository.TenantRegistrationRepository
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(
    context: Context,
    val coldStartRestoreActivationManager: ColdStartRestoreActivationManager = ColdStartRestoreActivationManager(context.applicationContext)
) {
    private val appContext = context.applicationContext
    private val startupLedgerReconcileStarted = AtomicBoolean(false)
    private val startupExportReconcileStarted = AtomicBoolean(false)
    private val startupReconciliationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy {
        com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseStartupDiagnostics.logContainerInitStart()
        try {
            AppDatabase.getInstance(appContext).also {
                com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseStartupDiagnostics.logContainerInitReady()
            }
        } catch (t: Throwable) {
            com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseStartupDiagnostics.logFailure(
                stage = com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseStartupDiagnostics.Stage.DATABASE_INITIALIZATION,
                throwable = t,
                extraContext = "origin=AppContainer.database"
            )
            throw t
        }
    }

    private val securityDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = { appContext.preferencesDataStoreFile(SECURITY_PREFS_NAME) }
        )
    }

    val installationIdentityStore: InstallationIdentityStore by lazy {
        DataStoreInstallationIdentityStore(dataStore = securityDataStore)
    }

    val processAuthSessionStore: ProcessAuthSessionStore by lazy {
        ProcessAuthSessionStore()
    }

    val appLockCoordinator: AppLockCoordinator by lazy {
        AppLockCoordinator()
    }

    val databaseOperationCoordinator: DatabaseOperationCoordinator by lazy {
        DatabaseOperationCoordinator()
    }

    val businessRepository: BusinessRepository by lazy {
        BusinessRepositoryImpl(
            businessDao = database.businessDao(),
            database = database,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val businessSettingsRepository: BusinessSettingsRepository by lazy {
        BusinessSettingsRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val attachmentOperationCoordinator: AttachmentOperationCoordinator by lazy {
        AttachmentOperationCoordinator()
    }

    val attachmentStorageManager: AttachmentStorageManager by lazy {
        AttachmentStorageManager(appContext)
    }

    val attachmentRepository: AttachmentRepository by lazy {
        AttachmentRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            storageManager = attachmentStorageManager,
            contentResolver = appContext.contentResolver,
            databaseOperationCoordinator = databaseOperationCoordinator,
            attachmentOperationCoordinator = attachmentOperationCoordinator
        )
    }

    val receiptTemplateRepository: ReceiptTemplateRepository by lazy {
        ReceiptTemplateRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val receiptDocumentRepository: ReceiptDocumentRepository by lazy {
        ReceiptDocumentRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val pinHasher: PinHasher by lazy {
        PinHasher()
    }

    val userRepository: UserRepository by lazy {
        UserRepositoryImpl(
            userDao = database.userDao(),
            databaseOperationCoordinator = databaseOperationCoordinator,
            pinHasher = pinHasher,
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val userPermissionRepository: UserPermissionRepository by lazy {
        UserPermissionRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val deviceRepository: DeviceRepository by lazy {
        DeviceRepositoryImpl(
            database = database,
            installationIdentityStore = installationIdentityStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val tenantRegistrationRepository: TenantRegistrationRepository by lazy {
        TenantRegistrationRepositoryImpl(
            database = database,
            installationIdentityStore = installationIdentityStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val userSessionRepository: UserSessionRepository by lazy {
        UserSessionRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            pinHasher = pinHasher
        )
    }

    val securitySettingsRepository: SecuritySettingsRepository by lazy {
        SecuritySettingsRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val auditLogRepository: AuditLogRepository by lazy {
        AuditLogRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val onboardingRepository: OnboardingRepository by lazy {
        OnboardingRepositoryImpl(
            database = database,
            pinHasher = pinHasher,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val onboardingProgressRepository: OnboardingProgressRepository by lazy {
        OnboardingProgressRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val customerRepository: CustomerRepository by lazy {
        CustomerRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val customerDepositTransferRepository: CustomerDepositTransferRepository by lazy {
        CustomerDepositTransferRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator,
            jcsCanonicalizer = h2JcsCanonicalizer
        )
    }

    val paymentRepository: PaymentRepository by lazy {
        PaymentRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator,
            jcsCanonicalizer = h2JcsCanonicalizer
        )
    }

    val refundRepository: RefundRepository by lazy {
        RefundRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val receivableRepository: ReceivableRepository by lazy {
        ReceivableRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val customerBalanceRepository: CustomerBalanceRepository by lazy {
        CustomerBalanceRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val financeManagementRepository: FinanceManagementRepository by lazy {
        FinanceManagementRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val receiptOutputHandler: ReceiptOutputHandler by lazy {
        AndroidReceiptOutputHandler(context = appContext)
    }

    val homeDashboardRepository: HomeDashboardRepository by lazy {
        HomeDashboardRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val serviceCatalogRepository: ServiceCatalogRepository by lazy {
        ServiceCatalogRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val documentNumberSequenceAllocator: DocumentNumberSequenceAllocator by lazy {
        DocumentNumberSequenceAllocator(database = database)
    }

    val h2JcsCanonicalizer: H2JcsCanonicalizer by lazy {
        Rfc8785JcsCanonicalizer()
    }

    private val appH2PinnedPublicKeyRegistry: AppPinnedPublicKeyRegistry by lazy {
        AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS)
    }

    val h2PinnedPublicKeyRegistry: H2PinnedPublicKeyRegistry by lazy {
        DebugH2LicenseFeature.createVerifierRegistry(appH2PinnedPublicKeyRegistry)
    }

    val h2LicenseVerificationService: H2LicenseVerificationService by lazy {
        val parser = StrictJsonH2ClaimsParser(jcsCanonicalizer = h2JcsCanonicalizer)
        DefaultH2LicenseVerificationService(
            strictClaimsParser = parser,
            jcsCanonicalizer = h2JcsCanonicalizer,
            signatureVerifier = EcdsaP256Sha256SignatureVerifier(h2PinnedPublicKeyRegistry),
            claimsValidator = DefaultH2ClaimsValidator(strictClaimsParser = parser),
            offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
            persistenceBoundary = RoomH2LicensePersistenceBoundary(
                database = database,
                jcsCanonicalizer = h2JcsCanonicalizer,
                databaseOperationCoordinator = databaseOperationCoordinator
            ),
            clock = SystemH2Clock
        )
    }

    val h2LicenseRemoteSource: H2LicenseRemoteSource by lazy {
        UnprovisionedH2LicenseRemoteSource()
    }

    val h2LicenseProvisioningService: H2LicenseProvisioningService by lazy {
        RoomH2LicenseProvisioningService(
            database = database,
            h2LicenseVerificationService = h2LicenseVerificationService,
            remoteSource = h2LicenseRemoteSource,
            installationIdentityStore = installationIdentityStore,
            isSigningKeyTrustConfigured = { appH2PinnedPublicKeyRegistry.isConfigured },
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val partnerProfileSyncAuthenticator: PartnerProfileSyncAuthenticator by lazy {
        EcdsaPartnerProfileSyncAuthenticator(
            jcsCanonicalizer = h2JcsCanonicalizer,
            keyRegistry = appH2PinnedPublicKeyRegistry
        )
    }

    val perfumePartnerProfileRepository: PerfumePartnerProfileRepository by lazy {
        RoomPerfumePartnerProfileRepository(
            database = database,
            syncAuthenticator = partnerProfileSyncAuthenticator,
            clock = SystemPartnerClock,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val partnerProgramRuleSyncAuthenticator: PartnerProgramRuleSyncAuthenticator by lazy {
        UnprovisionedPartnerProgramRuleSyncAuthenticator()
    }

    val partnerCreditRuleBusinessValidator: PartnerCreditRuleBusinessValidator by lazy {
        UncontractedCreditRuleBusinessValidator
    }

    val partnerProgramRuleRepository: PartnerProgramRuleRepository by lazy {
        RoomPartnerProgramRuleRepository(
            database = database,
            jcsCanonicalizer = h2JcsCanonicalizer,
            centralSyncAuthenticator = partnerProgramRuleSyncAuthenticator,
            creditBusinessValidator = partnerCreditRuleBusinessValidator,
            clock = SystemPartnerClock,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val partnerGrantPinnedPublicKeyRegistry: PartnerGrantPinnedPublicKeyRegistry by lazy {
        AppPartnerGrantPinnedPublicKeyRegistry()
    }

    val partnerCreditGrantVerifier: PartnerCreditGrantVerifier by lazy {
        EcdsaPartnerCreditGrantVerifier(
            jcsCanonicalizer = h2JcsCanonicalizer,
            keyRegistry = partnerGrantPinnedPublicKeyRegistry,
            expiryCalculator = UtcCalendarCreditExpiryCalculator
        )
    }

    val partnerCreditLotRepository: PartnerCreditLotRepository by lazy {
        RoomPartnerCreditLotRepository(
            database = database,
            jcsCanonicalizer = h2JcsCanonicalizer,
            grantVerifier = partnerCreditGrantVerifier,
            clock = SystemPartnerClock,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val partnerCreditLedgerRepository: PartnerCreditLedgerRepository by lazy {
        RoomPartnerCreditLedgerRepository(
            database = database,
            grantVerifier = partnerCreditGrantVerifier,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val orderCreationCalculator: OrderCreationCalculator by lazy {
        OrderCreationCalculator(
            payloadHasher = OrderCanonicalPayloadHasher(jcsCanonicalizer = h2JcsCanonicalizer),
            jcsCanonicalizer = h2JcsCanonicalizer
        )
    }

    val orderCreationRepository: OrderCreationRepository by lazy {
        OrderCreationRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            documentNumberSequenceAllocator = documentNumberSequenceAllocator,
            h2LicenseVerificationService = h2LicenseVerificationService,
            perfumePartnerProfileRepository = perfumePartnerProfileRepository,
            partnerProgramRuleRepository = partnerProgramRuleRepository,
            partnerCreditLotRepository = partnerCreditLotRepository,
            partnerCreditLedgerRepository = partnerCreditLedgerRepository,
            databaseOperationCoordinator = databaseOperationCoordinator,
            calculator = orderCreationCalculator
        )
    }

    val orderReadRepository: OrderReadRepository by lazy {
        OrderReadRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val handoverPolicyStore: HandoverPolicyStore by lazy {
        DataStoreHandoverPolicyStore(dataStore = securityDataStore)
    }

    val domainCCanonicalPayloadHasher: DomainCCanonicalPayloadHasher by lazy {
        DomainCCanonicalPayloadHasher(jcsCanonicalizer = h2JcsCanonicalizer)
    }

    val productionWorkflowRepository: ProductionWorkflowRepository by lazy {
        ProductionWorkflowRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            handoverPolicyStore = handoverPolicyStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val productionStageRepository: ProductionStageRepository by lazy {
        ProductionStageRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val productionTaskRepository: ProductionTaskRepository by lazy {
        ProductionTaskRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            payloadHasher = domainCCanonicalPayloadHasher
        )
    }

    val qualityControlRepository: QualityControlRepository by lazy {
        QualityControlRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            payloadHasher = domainCCanonicalPayloadHasher
        )
    }

    val incidentAndReworkRepository: IncidentAndReworkRepository by lazy {
        IncidentAndReworkRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            payloadHasher = domainCCanonicalPayloadHasher
        )
    }

    val orderHandoverRepository: OrderHandoverRepository by lazy {
        OrderHandoverRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            handoverPolicyStore = handoverPolicyStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            payloadHasher = domainCCanonicalPayloadHasher
        )
    }

    private val backupDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = { appContext.preferencesDataStoreFile(BACKUP_PREFS_NAME) }
        )
    }

    val backupJobLedgerStore: BackupJobLedgerStore by lazy {
        BackupJobLedgerStore(
            database = database,
            databaseOperationCoordinator = databaseOperationCoordinator,
            dataStore = backupDataStore
        )
    }

    val fullBackupRepository: FullBackupRepository by lazy {
        FullBackupCoordinator(
            context = appContext,
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            attachmentOperationCoordinator = attachmentOperationCoordinator,
            attachmentStorageManager = attachmentStorageManager,
            jobLedgerStore = backupJobLedgerStore,
            isRestoreBlockingProvider = {
                restoreRepository.progress.value.isInProgress ||
                    coldStartRestoreActivationManager.hasPendingJournal()
            }
        )
    }

    val restoreRepository: RestoreRepository by lazy {
        RestoreCoordinator(
            context = appContext,
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            attachmentOperationCoordinator = attachmentOperationCoordinator,
            activationManager = coldStartRestoreActivationManager
        )
    }

    val localNotificationDispatcher: LocalNotificationDispatcher by lazy {
        AndroidLocalNotificationDispatcher(appContext)
    }

    val whatsAppIntentLauncher: WhatsAppIntentLauncher by lazy {
        AndroidWhatsAppIntentLauncher(appContext)
    }

    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(appContext)
    }

    val reminderEvaluationEngine: ReminderEvaluationEngine by lazy {
        ReminderEvaluationEngine(
            database = database,
            databaseOperationCoordinator = databaseOperationCoordinator,
            localNotificationDispatcher = localNotificationDispatcher
        )
    }

    val reminderRepository: ReminderRepository by lazy {
        ReminderRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator,
            evaluationEngine = reminderEvaluationEngine
        )
    }

    val notificationRepository: NotificationRepository by lazy {
        NotificationRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val messageTemplateRepository: MessageTemplateRepository by lazy {
        MessageTemplateRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val communicationRepository: CommunicationRepository by lazy {
        CommunicationRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val reportRepository: ReportRepository by lazy {
        ReportRepositoryImpl(
            database = database,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    val exportWorkScheduler: WorkManagerExportWorkScheduler by lazy {
        WorkManagerExportWorkScheduler(appContext)
    }

    val exportRepository: ExportRepository by lazy {
        ExportRepositoryImpl(
            context = appContext,
            database = database,
            reportRepository = reportRepository,
            sessionProvider = { processAuthSessionStore.getAuthenticatedSession() },
            workScheduler = exportWorkScheduler,
            databaseOperationCoordinator = databaseOperationCoordinator
        )
    }

    /**
     * Runs once per process from app startup without blocking the main thread or interfering
     * with an active backup job. Transitions any crashed RUNNING backup rows in Room -> FAILED.
     */
    fun scheduleStartupBackupLedgerReconciliation(
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): Job? {
        if (coldStartRestoreActivationManager.hasUnstartedPendingActivation()) {
            return null
        }
        if (!startupLedgerReconcileStarted.compareAndSet(false, true)) {
            return null
        }
        return startupReconciliationScope.launch(dispatcher) {
            fullBackupRepository.reconcileStaleRunningJobsOnStartup()
        }
    }

    /**
     * Runs once per process from app startup to reconcile stale RUNNING export_jobs
     * left behind after force-close or reboot, while keeping QUEUED jobs intact and
     * re-scheduling any missing WorkManager jobs via ExistingWorkPolicy.KEEP.
     */
    fun scheduleStartupExportJobReconciliation(
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): Job? {
        if (coldStartRestoreActivationManager.hasUnstartedPendingActivation()) {
            return null
        }
        if (!startupExportReconcileStarted.compareAndSet(false, true)) {
            return null
        }
        return startupReconciliationScope.launch(dispatcher) {
            exportRepository.reconcileStaleJobsOnStartup()
        }
    }

    /**
     * Wakes up and resumes QUEUED export_jobs created by the newly authenticated user after
     * login/unlock using a non-destructive wake-up WorkManager request (ExistingWorkPolicy.KEEP),
     * never replacing or cancelling any running or unrelated export jobs. Skips if cold-start
     * restore activation is pending or if no authenticated session is present.
     */
    fun scheduleResumeQueuedExportsAfterLogin(
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): Job? {
        if (coldStartRestoreActivationManager.hasUnstartedPendingActivation()) {
            return null
        }
        val session = processAuthSessionStore.getAuthenticatedSession() ?: return null
        return startupReconciliationScope.launch(dispatcher) {
            exportRepository.resumeQueuedExportsForSession(session)
        }
    }

    fun scheduleStartupReminderEvaluation() {
        if (coldStartRestoreActivationManager.hasUnstartedPendingActivation()) {
            return
        }
        runCatching {
            localNotificationDispatcher.ensureChannel()
            reminderScheduler.schedulePeriodicEvaluation()
        }
    }

    companion object {
        private const val SECURITY_PREFS_NAME = "zamira_wash_security_prefs"
        private const val BACKUP_PREFS_NAME = "zamira_wash_backup_prefs"
    }
}

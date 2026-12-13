package com.nizamkhadijah.laundrymanagement.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.AuditLogRepository
import com.nizamkhadijah.laundrymanagement.data.repository.AuditLogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepository
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepository
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingProgressRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingProgressRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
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
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.AppLockCoordinator
import com.nizamkhadijah.laundrymanagement.domain.security.DataStoreInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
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

    val businessRepository: BusinessRepository by lazy {
        BusinessRepositoryImpl(businessDao = database.businessDao())
    }

    val pinHasher: PinHasher by lazy {
        PinHasher()
    }

    val userRepository: UserRepository by lazy {
        UserRepositoryImpl(
            userDao = database.userDao(),
            pinHasher = pinHasher,
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val userPermissionRepository: UserPermissionRepository by lazy {
        UserPermissionRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val deviceRepository: DeviceRepository by lazy {
        DeviceRepositoryImpl(
            database = database,
            installationIdentityStore = installationIdentityStore
        )
    }

    val userSessionRepository: UserSessionRepository by lazy {
        UserSessionRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore,
            pinHasher = pinHasher
        )
    }

    val securitySettingsRepository: SecuritySettingsRepository by lazy {
        SecuritySettingsRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val auditLogRepository: AuditLogRepository by lazy {
        AuditLogRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val onboardingRepository: OnboardingRepository by lazy {
        OnboardingRepositoryImpl(
            database = database,
            pinHasher = pinHasher
        )
    }

    val onboardingProgressRepository: OnboardingProgressRepository by lazy {
        OnboardingProgressRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val customerRepository: CustomerRepository by lazy {
        CustomerRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val serviceCatalogRepository: ServiceCatalogRepository by lazy {
        ServiceCatalogRepositoryImpl(
            database = database,
            sessionStore = processAuthSessionStore
        )
    }

    val documentNumberSequenceAllocator: DocumentNumberSequenceAllocator by lazy {
        DocumentNumberSequenceAllocator(database = database)
    }

    companion object {
        private const val SECURITY_PREFS_NAME = "zamira_wash_security_prefs"
    }
}

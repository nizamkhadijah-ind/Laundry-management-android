package com.nizamkhadijah.laundrymanagement

import android.app.Application
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartRestoreActivationManager
import com.nizamkhadijah.laundrymanagement.di.AppContainer

class ZamiraWashApplication : Application() {
    val coldStartRestoreActivationManager: ColdStartRestoreActivationManager by lazy {
        ColdStartRestoreActivationManager(applicationContext)
    }

    val appContainer: AppContainer by lazy {
        AppContainer(
            context = applicationContext,
            coldStartRestoreActivationManager = coldStartRestoreActivationManager
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Execute pending cold-start restore activation / crash recovery strictly BEFORE
        // AppContainer or AppDatabase initializes.
        coldStartRestoreActivationManager.executeOnApplicationCreate()
        appContainer.appLockCoordinator.registerWithApplication(this)
    }
}

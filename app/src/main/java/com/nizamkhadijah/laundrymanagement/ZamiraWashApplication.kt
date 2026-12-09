package com.nizamkhadijah.laundrymanagement

import android.app.Application
import com.nizamkhadijah.laundrymanagement.di.AppContainer

class ZamiraWashApplication : Application() {
    val appContainer: AppContainer by lazy {
        AppContainer(applicationContext)
    }
}

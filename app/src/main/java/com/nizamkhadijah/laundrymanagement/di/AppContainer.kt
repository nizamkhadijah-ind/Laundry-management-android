package com.nizamkhadijah.laundrymanagement.di

import android.content.Context
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepository
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepositoryImpl

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    val businessRepository: BusinessRepository by lazy {
        BusinessRepositoryImpl(businessDao = database.businessDao())
    }
}

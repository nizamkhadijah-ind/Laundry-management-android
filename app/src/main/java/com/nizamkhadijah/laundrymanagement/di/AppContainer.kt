package com.nizamkhadijah.laundrymanagement.di

import android.content.Context
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepository
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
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
            pinHasher = pinHasher
        )
    }

    val userPermissionRepository: UserPermissionRepository by lazy {
        UserPermissionRepositoryImpl(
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

    val processAuthSessionStore: ProcessAuthSessionStore by lazy {
        ProcessAuthSessionStore()
    }
}

package com.workpay.offline.di

import android.content.Context
import com.workpay.offline.data.db.AppDatabase
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository

/**
 * Manual Dependency Injection gọn nhẹ thay thế Hilt/Dagger, giúp tối giản dung lượng APK và tăng tốc mở app.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.build(appContext)
    }

    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }

    val repository: WorkPayRepository by lazy {
        WorkPayRepository(database)
    }
}

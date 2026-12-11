package com.workpay.offline.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.workpay.offline.data.db.AppDatabase
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.ui.jobs.JobsViewModel
import com.workpay.offline.ui.payroll.PayrollViewModel
import com.workpay.offline.ui.schedule.ScheduleViewModel
import com.workpay.offline.ui.tracker.TimeTrackerViewModel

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

    val viewModelFactory: ViewModelProvider.Factory by lazy {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(TimeTrackerViewModel::class.java) -> {
                        TimeTrackerViewModel(repository, preferencesRepository) as T
                    }
                    modelClass.isAssignableFrom(ScheduleViewModel::class.java) -> {
                        ScheduleViewModel(repository) as T
                    }
                    modelClass.isAssignableFrom(PayrollViewModel::class.java) -> {
                        PayrollViewModel(repository, preferencesRepository) as T
                    }
                    modelClass.isAssignableFrom(JobsViewModel::class.java) -> {
                        JobsViewModel(repository, preferencesRepository) as T
                    }
                    else -> throw IllegalArgumentException("Chưa đăng ký ViewModel: ${modelClass.name}")
                }
            }
        }
    }
}

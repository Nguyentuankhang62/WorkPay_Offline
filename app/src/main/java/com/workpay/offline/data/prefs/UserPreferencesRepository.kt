package com.workpay.offline.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.workpay.offline.domain.model.ActiveShiftState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.workPayDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "workpay_prefs"
)

/**
 * Lưu trữ siêu nhẹ cho trạng thái ca đang bấm giờ (Timestamp Diffing) và tùy chọn khóa bảo mật.
 * Tuyệt đối không chạy bất kỳ dịch vụ nền nào khi tắt màn hình.
 */
class UserPreferencesRepository(context: Context) {

    private val dataStore = context.applicationContext.workPayDataStore

    private object Keys {
        val ACTIVE_JOB_ID = longPreferencesKey("active_job_id")
        val ACTIVE_START_EPOCH_MILLIS = longPreferencesKey("active_start_epoch_millis")
        val BIOMETRIC_PAYROLL_ENABLED = booleanPreferencesKey("biometric_payroll_enabled")
    }

    private val safeData: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val activeShiftFlow: Flow<ActiveShiftState?> = safeData.map { prefs ->
        val jobId = prefs[Keys.ACTIVE_JOB_ID]
        val startMillis = prefs[Keys.ACTIVE_START_EPOCH_MILLIS]
        if (jobId != null && startMillis != null && jobId > 0L && startMillis > 0L) {
            ActiveShiftState(jobId = jobId, startEpochMillis = startMillis)
        } else {
            null
        }
    }

    val biometricPayrollEnabledFlow: Flow<Boolean> = safeData.map { prefs ->
        prefs[Keys.BIOMETRIC_PAYROLL_ENABLED] ?: false
    }

    suspend fun startShift(jobId: Long, startEpochMillis: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_JOB_ID] = jobId
            prefs[Keys.ACTIVE_START_EPOCH_MILLIS] = startEpochMillis
        }
    }

    suspend fun clearActiveShift() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_JOB_ID)
            prefs.remove(Keys.ACTIVE_START_EPOCH_MILLIS)
        }
    }

    suspend fun setBiometricPayrollEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_PAYROLL_ENABLED] = enabled
        }
    }
}

package com.workpay.offline.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.workpay.offline.domain.logic.WallpaperOverlayLayoutMath
import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.domain.model.AppColorPreset
import com.workpay.offline.domain.model.AppIconStyle
import com.workpay.offline.domain.model.AppThemeMode
import com.workpay.offline.domain.model.WidgetBgColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.workPayDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "workpay_prefs"
)

/**
 * Lưu trữ siêu nhẹ cho trạng thái ca đang bấm giờ (Timestamp Diffing), khóa sinh trắc học
 * và tùy chọn hiển thị lịch hôm nay trên màn hình khóa.
 */
class UserPreferencesRepository(context: Context) {

    private val dataStore = context.applicationContext.workPayDataStore

    private object Keys {
        val ACTIVE_JOB_ID = longPreferencesKey("active_job_id")
        val ACTIVE_START_EPOCH_MILLIS = longPreferencesKey("active_start_epoch_millis")
        val ACTIVE_PLANNED_SHIFT_ID = longPreferencesKey("active_planned_shift_id")
        val BIOMETRIC_PAYROLL_ENABLED = booleanPreferencesKey("biometric_payroll_enabled")
        val LOCKSCREEN_SCHEDULE_ENABLED = booleanPreferencesKey("lockscreen_schedule_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_PRESET = stringPreferencesKey("color_preset")
        val ICON_STYLE = stringPreferencesKey("icon_style")
        val WIDGET_BG_COLOR = stringPreferencesKey("widget_bg_color")
        val WIDGET_OPACITY = longPreferencesKey("widget_opacity")
        val LOCKSCREEN_CARD_CENTER_X = floatPreferencesKey("lockscreen_card_center_x")
        val LOCKSCREEN_CARD_TOP_Y = floatPreferencesKey("lockscreen_card_top_y")
        val LOCKSCREEN_CARD_WIDTH_FRACTION = floatPreferencesKey("lockscreen_card_width_fraction")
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
        val plannedId = prefs[Keys.ACTIVE_PLANNED_SHIFT_ID]?.takeIf { it > 0L }
        if (jobId != null && startMillis != null && jobId > 0L && startMillis > 0L) {
            ActiveShiftState(
                jobId = jobId,
                startEpochMillis = startMillis,
                linkedPlannedShiftId = plannedId
            )
        } else {
            null
        }
    }

    val biometricPayrollEnabledFlow: Flow<Boolean> = safeData.map { prefs ->
        prefs[Keys.BIOMETRIC_PAYROLL_ENABLED] ?: false
    }

    val lockscreenScheduleEnabledFlow: Flow<Boolean> = safeData.map { prefs ->
        prefs[Keys.LOCKSCREEN_SCHEDULE_ENABLED] ?: false
    }

    val appearanceConfigFlow: Flow<AppAppearanceConfig> = safeData.map { prefs ->
        val mode = prefs[Keys.THEME_MODE]?.let { name ->
            runCatching { AppThemeMode.valueOf(name) }.getOrNull()
        } ?: AppThemeMode.SYSTEM
        val preset = prefs[Keys.COLOR_PRESET]?.let { name ->
            runCatching { AppColorPreset.valueOf(name) }.getOrNull()
        } ?: AppColorPreset.EMERALD
        val icon = prefs[Keys.ICON_STYLE]?.let { name ->
            runCatching { AppIconStyle.valueOf(name) }.getOrNull()
        } ?: AppIconStyle.ROUNDED
        val widgetColor = prefs[Keys.WIDGET_BG_COLOR]?.let { name ->
            runCatching { WidgetBgColor.valueOf(name) }.getOrNull()
        } ?: WidgetBgColor.DARK_GLASS
        val widgetOpacity = (prefs[Keys.WIDGET_OPACITY] ?: 55L).toInt().coerceIn(0, 100)
        val cardCenterX = prefs[Keys.LOCKSCREEN_CARD_CENTER_X]
            ?.takeIf { it.isFinite() }
            ?.coerceIn(0f, 1f)
            ?: WallpaperOverlayLayoutMath.DEFAULT_CENTER_X_RATIO
        val cardTopY = prefs[Keys.LOCKSCREEN_CARD_TOP_Y]
            ?.takeIf { it.isFinite() }
            ?.coerceIn(0f, 1f)
            ?: WallpaperOverlayLayoutMath.DEFAULT_TOP_RATIO
        val cardWidthFrac = prefs[Keys.LOCKSCREEN_CARD_WIDTH_FRACTION]
            ?.takeIf { it.isFinite() }
            ?.coerceIn(
                WallpaperOverlayLayoutMath.MIN_WIDTH_FRACTION,
                WallpaperOverlayLayoutMath.MAX_WIDTH_FRACTION
            )
            ?: WallpaperOverlayLayoutMath.DEFAULT_WIDTH_FRACTION
        AppAppearanceConfig(
            themeMode = mode,
            colorPreset = preset,
            iconStyle = icon,
            widgetBgColor = widgetColor,
            widgetOpacityPercent = widgetOpacity,
            lockscreenCardCenterXRatio = cardCenterX,
            lockscreenCardTopRatio = cardTopY,
            lockscreenCardWidthFraction = cardWidthFrac
        )
    }

    suspend fun startShift(
        jobId: Long,
        startEpochMillis: Long,
        linkedPlannedShiftId: Long? = null
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_JOB_ID] = jobId
            prefs[Keys.ACTIVE_START_EPOCH_MILLIS] = startEpochMillis
            if (linkedPlannedShiftId != null && linkedPlannedShiftId > 0L) {
                prefs[Keys.ACTIVE_PLANNED_SHIFT_ID] = linkedPlannedShiftId
            } else {
                prefs.remove(Keys.ACTIVE_PLANNED_SHIFT_ID)
            }
        }
    }

    suspend fun clearActiveShift() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_JOB_ID)
            prefs.remove(Keys.ACTIVE_START_EPOCH_MILLIS)
            prefs.remove(Keys.ACTIVE_PLANNED_SHIFT_ID)
        }
    }

    suspend fun setBiometricPayrollEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_PAYROLL_ENABLED] = enabled
        }
    }

    suspend fun setLockscreenScheduleEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.LOCKSCREEN_SCHEDULE_ENABLED] = enabled
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorPreset(preset: AppColorPreset) {
        dataStore.edit { prefs -> prefs[Keys.COLOR_PRESET] = preset.name }
    }

    suspend fun setIconStyle(style: AppIconStyle) {
        dataStore.edit { prefs -> prefs[Keys.ICON_STYLE] = style.name }
    }

    suspend fun setWidgetBgColor(color: WidgetBgColor) {
        dataStore.edit { prefs -> prefs[Keys.WIDGET_BG_COLOR] = color.name }
    }

    suspend fun setWidgetOpacityPercent(percent: Int) {
        dataStore.edit { prefs -> prefs[Keys.WIDGET_OPACITY] = percent.coerceIn(0, 100).toLong() }
    }

    suspend fun setLockscreenOverlayPlacement(
        centerXRatio: Float,
        topRatio: Float,
        widthFraction: Float
    ) {
        val safeX = centerXRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            ?: WallpaperOverlayLayoutMath.DEFAULT_CENTER_X_RATIO
        val safeY = topRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            ?: WallpaperOverlayLayoutMath.DEFAULT_TOP_RATIO
        val safeW = widthFraction.takeIf { it.isFinite() }?.coerceIn(
            WallpaperOverlayLayoutMath.MIN_WIDTH_FRACTION,
            WallpaperOverlayLayoutMath.MAX_WIDTH_FRACTION
        ) ?: WallpaperOverlayLayoutMath.DEFAULT_WIDTH_FRACTION

        dataStore.edit { prefs ->
            prefs[Keys.LOCKSCREEN_CARD_CENTER_X] = safeX
            prefs[Keys.LOCKSCREEN_CARD_TOP_Y] = safeY
            prefs[Keys.LOCKSCREEN_CARD_WIDTH_FRACTION] = safeW
        }
    }

    suspend fun getLockscreenSnapshotOnce(): Pair<Boolean, ActiveShiftState?> {
        val enabled = lockscreenScheduleEnabledFlow.first()
        val active = activeShiftFlow.first()
        return enabled to active
    }
}

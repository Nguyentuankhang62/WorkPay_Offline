package com.workpay.offline.notification

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

/**
 * Đặc tả thuần JVM mô tả Intent gửi sang ứng dụng Đồng hồ (Samsung Clock / Google Clock).
 * Giúp kiểm thử logic giờ/phút/nhãn/thứ lặp bằng unit test không phụ thuộc Android framework stub.
 */
data class AlarmIntentSpec(
    val hour: Int,
    val minutes: Int,
    val message: String,
    val days: ArrayList<Int>? = null,
    val skipUi: Boolean = true
)

/**
 * Yêu cầu đồng bộ báo thức một lần phát từ ViewModel ra UI foreground khi lưu ca.
 */
data class AlarmSyncCommand(
    val spec: AlarmIntentSpec,
    val confirmationMessage: String
)

/**
 * Kết quả thực tế khi WorkPay gọi Intent cài báo thức sang Đồng hồ hệ thống.
 */
sealed interface AlarmDispatchResult {
    data object Dispatched : AlarmDispatchResult
    data object NoClockApp : AlarmDispatchResult
    data class Error(val detail: String) : AlarmDispatchResult
}

/**
 * Bộ liên kết an toàn với ứng dụng Đồng hồ hệ thống qua chuẩn Android AlarmClock.
 * Không chạy dịch vụ ngầm, không giữ WakeLock và không xin quyền mạng.
 */
object AlarmClockLinker {

    fun buildAlarmIntentSpec(
        alarmMinuteOfDay: Int,
        label: String,
        weekdaysCalendarDays: List<Int>? = null
    ): AlarmIntentSpec {
        val safeMinute = alarmMinuteOfDay.coerceIn(0, 1439)
        val cleanDays = weekdaysCalendarDays
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?.let { ArrayList(it) }
        return AlarmIntentSpec(
            hour = safeMinute / 60,
            minutes = safeMinute % 60,
            message = label.trim().ifEmpty { "Ca làm" },
            days = cleanDays,
            skipUi = true
        )
    }

    fun buildSetAlarmIntent(spec: AlarmIntentSpec): Intent {
        return Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, spec.hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, spec.minutes.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, spec.message)
            putExtra(AlarmClock.EXTRA_SKIP_UI, spec.skipUi)
            spec.days?.takeIf { it.isNotEmpty() }?.let { days ->
                putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, days)
            }
        }
    }

    fun dispatchSetAlarm(context: Context, spec: AlarmIntentSpec): AlarmDispatchResult {
        val intent = buildSetAlarmIntent(spec).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                AlarmDispatchResult.NoClockApp
            } else {
                context.startActivity(intent)
                AlarmDispatchResult.Dispatched
            }
        } catch (_: ActivityNotFoundException) {
            AlarmDispatchResult.NoClockApp
        } catch (e: SecurityException) {
            AlarmDispatchResult.Error(e.message ?: "Thiếu quyền đặt báo thức")
        } catch (e: Exception) {
            AlarmDispatchResult.Error(e.message ?: "Không thể mở Đồng hồ")
        }
    }

    fun openClockApp(context: Context): Boolean {
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}

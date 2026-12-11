package com.workpay.offline.notification

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.workpay.offline.MainActivity
import com.workpay.offline.R
import com.workpay.offline.WorkPayApplication
import com.workpay.offline.domain.logic.LockscreenScheduleFormatter
import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import java.time.LocalDate
import java.time.ZoneId

/**
 * Hiển thị thông báo tĩnh lịch làm & học hôm nay trên màn hình khóa (VISIBILITY_PUBLIC).
 * - TUYỆT ĐỐI KHÔNG chạy ForegroundService, không giữ WakeLock, không chạy vòng lặp đếm giờ ngầm.
 * - Dùng AlarmManager.RTC (không đánh thức CPU khi tắt màn hình) để cập nhật nhẹ sang ngày mới sau 00:00.
 */
object LockscreenScheduleNotifier {

    private const val CHANNEL_ID = "workpay_lockscreen_schedule"
    private const val NOTIFICATION_ID = 2026
    private const val ROLLOVER_REQUEST_CODE = 2027

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun renderOrCancel(
        context: Context,
        enabled: Boolean,
        todayDate: String,
        todayShifts: List<Shift>,
        jobsById: Map<Long, Job>,
        activeShift: ActiveShiftState?
    ) {
        val appContext = context.applicationContext
        if (!enabled || !hasNotificationPermission(appContext)) {
            NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
            cancelMidnightRollover(appContext)
            return
        }

        ensureSilentChannel(appContext)

        val content = LockscreenScheduleFormatter.formatTodaySchedule(
            todayDate = todayDate,
            todayShifts = todayShifts,
            jobsById = jobsById,
            activeShift = activeShift
        )

        val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bigText = if (content.expandedLines.isEmpty()) {
            content.collapsedText
        } else {
            content.expandedLines.joinToString("\n")
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_schedule)
            .setContentTitle(content.title)
            .setContentText(content.collapsedText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(contentPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
        scheduleNonWakeupMidnightRollover(appContext)
    }

    /**
     * Đọc nhanh một lần từ Room & DataStore để làm mới thông báo màn hình khóa khi bước sang ngày mới.
     */
    suspend fun syncFromStorageOnce(context: Context) {
        val app = context.applicationContext as? WorkPayApplication ?: return
        val container = app.container
        val (enabled, activeShift) = container.preferencesRepository.getLockscreenSnapshotOnce()
        if (!enabled) {
            renderOrCancel(app, false, "", emptyList(), emptyMap(), null)
            return
        }
        val today = LocalDate.now().toString()
        val jobsById = container.repository.getAllJobsOnce().associateBy { it.id }
        val todayShifts = container.repository.getShiftsInRangeOnce(today, today)
        renderOrCancel(
            context = app,
            enabled = true,
            todayDate = today,
            todayShifts = todayShifts,
            jobsById = jobsById,
            activeShift = activeShift
        )
    }

    private fun ensureSilentChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Lịch làm & học hôm nay",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hiển thị tĩnh lịch làm việc và lịch học trong ngày trên màn hình khóa (ẩn tiền lương)"
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Đặt hẹn giờ RTC (NON-WAKEUP): Không đánh thức CPU khi điện thoại đang tắt màn hình ngủ đêm;
     * chỉ kích hoạt làm mới lịch vào lần đầu tiên thiết bị thức dậy sau mốc 00:01 ngày mới.
     */
    private fun scheduleNonWakeupMidnightRollover(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val zone = ZoneId.systemDefault()
        val nextMidnightPlusOneMin = LocalDate.now(zone)
            .plusDays(1)
            .atStartOfDay(zone)
            .plusMinutes(1)
            .toInstant()
            .toEpochMilli()

        alarmManager.set(
            AlarmManager.RTC,
            nextMidnightPlusOneMin,
            buildRolloverPendingIntent(context)
        )
    }

    private fun cancelMidnightRollover(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildRolloverPendingIntent(context))
    }

    private fun buildRolloverPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, LockscreenDateRolloverReceiver::class.java).apply {
            action = LockscreenDateRolloverReceiver.ACTION_MIDNIGHT_ROLLOVER
        }
        return PendingIntent.getBroadcast(
            context,
            ROLLOVER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

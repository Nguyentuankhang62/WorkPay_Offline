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
import android.provider.Settings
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
import com.workpay.offline.widget.WorkPayTodayWidgetProvider
import java.time.LocalDate
import java.time.ZoneId

/**
 * Hiển thị thông báo lịch hôm nay trên màn hình khóa tương thích Samsung One UI 8.5:
 * - Dùng kênh IMPORTANCE_DEFAULT nhưng tắt hoàn toàn âm thanh & rung (setSound(null, null), enableVibration(false))
 *   để Samsung One UI không xếp vào nhóm thông báo thu nhỏ bị ẩn khỏi màn hình khóa.
 * - Đồng bộ cập nhật cả AppWidget ngoài màn hình chính.
 */
object LockscreenScheduleNotifier {

    private const val LEGACY_CHANNEL_ID = "workpay_lockscreen_schedule"
    private const val CHANNEL_ID = "workpay_lockscreen_public_v2"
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

    fun areSystemNotificationsEnabled(context: Context): Boolean {
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun canPostNotificationsNow(context: Context): Boolean {
        if (!hasNotificationPermission(context) || !areSystemNotificationsEnabled(context)) {
            return false
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun renderOrCancel(
        context: Context,
        enabled: Boolean,
        todayDate: String,
        todayShifts: List<Shift>,
        jobsById: Map<Long, Job>,
        activeShift: ActiveShiftState? = null
    ) {
        val appContext = context.applicationContext
        val content = LockscreenScheduleFormatter.formatTodaySchedule(
            todayDate = todayDate.ifBlank { LocalDate.now().toString() },
            todayShifts = todayShifts,
            jobsById = jobsById,
            activeShift = activeShift
        )

        // Luôn đồng bộ Widget màn hình chính/khóa (0% pin ngầm)
        WorkPayTodayWidgetProvider.pushWidgetContent(appContext, content)

        if (!enabled || !canPostNotificationsNow(appContext)) {
            NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
            cancelMidnightRollover(appContext)
            return
        }

        ensureOneUiVisibleSilentChannel(appContext)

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

        val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(content.title)
        if (content.expandedLines.isEmpty()) {
            inboxStyle.addLine(content.collapsedText)
        } else {
            content.expandedLines.take(6).forEach { inboxStyle.addLine(it) }
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_schedule)
            .setContentTitle(content.title)
            .setContentText(content.collapsedText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText).setBigContentTitle(content.title))
            .setPublicVersion(
                NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_schedule)
                    .setContentTitle(content.title)
                    .setContentText(content.collapsedText)
                    .setStyle(inboxStyle)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .build()
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(contentPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
        scheduleNonWakeupMidnightRollover(appContext)
    }

    suspend fun syncFromStorageOnce(context: Context) {
        val app = context.applicationContext as? WorkPayApplication ?: return
        val container = app.container
        val (enabled, _) = container.preferencesRepository.getLockscreenSnapshotOnce()
        val today = LocalDate.now().toString()
        val jobsById = container.repository.getAllJobsOnce().associateBy { it.id }
        val todayShifts = container.repository.getShiftsInRangeOnce(today, today)
        renderOrCancel(
            context = app,
            enabled = enabled,
            todayDate = today,
            todayShifts = todayShifts,
            jobsById = jobsById,
            activeShift = null
        )
    }

    private fun ensureOneUiVisibleSilentChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ghim lịch làm & học hôm nay",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Hiện thẻ lịch hôm nay trên màn hình khóa (tắt âm & tắt rung, ẩn tiền lương)"
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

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

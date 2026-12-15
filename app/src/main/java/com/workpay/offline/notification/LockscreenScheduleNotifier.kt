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
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.workpay.offline.MainActivity
import com.workpay.offline.R
import com.workpay.offline.WorkPayApplication
import com.workpay.offline.domain.logic.LockscreenScheduleFormatter
import com.workpay.offline.domain.logic.TodayTomorrowNotificationContent
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.widget.WorkPayTodayWidgetProvider
import com.workpay.offline.widget.WorkPayWeekWidgetProvider
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

/**
 * Hiển thị:
 * 1) Thông báo trên thanh thông báo: Lịch Hôm nay và Ngày mai (ẩn tiền lương).
 * 2) Widget trong suốt ngoài màn hình chính và màn hình khóa: Khung 1 tuần (T.2..CN) + thẻ Hôm nay.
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
        shiftsInWindow: List<Shift>,
        jobsById: Map<Long, Job>,
        appearance: AppAppearanceConfig = AppAppearanceConfig()
    ) {
        val appContext = context.applicationContext
        val todayLocal = runCatching { LocalDate.parse(todayDate) }.getOrElse { LocalDate.now() }

        val todayOnlyShifts = shiftsInWindow.filter { it.date == todayLocal.toString() }
        val todayWidgetContent = LockscreenScheduleFormatter.formatTodaySchedule(
            todayDate = todayLocal.toString(),
            todayShifts = todayOnlyShifts,
            jobsById = jobsById
        )
        val weekColumns = LockscreenScheduleFormatter.formatWeekColumns(
            anchorDate = todayLocal,
            shifts = shiftsInWindow,
            jobsById = jobsById
        )

        // Luôn cập nhật cả Widget Hôm nay và Widget Khung 1 tuần trong suốt đè lên ảnh nền
        WorkPayTodayWidgetProvider.pushWidgetContent(appContext, todayWidgetContent)
        WorkPayWeekWidgetProvider.pushWeekWidget(appContext, weekColumns, appearance)

        if (!enabled || !canPostNotificationsNow(appContext)) {
            NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
            cancelMidnightRollover(appContext)
            return
        }

        ensureOneUiVisibleSilentChannel(appContext)

        val notifSections = LockscreenScheduleFormatter.formatTodayAndTomorrowSections(
            today = todayLocal,
            shifts = shiftsInWindow,
            jobsById = jobsById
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

        val bigText = buildBoldTodaySpannedText(notifSections)

        val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(notifSections.title)
        buildStyledInboxLines(notifSections).forEach { inboxStyle.addLine(it) }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_schedule)
            .setContentTitle(notifSections.title)
            .setContentText(notifSections.collapsedText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText).setBigContentTitle(notifSections.title))
            .setPublicVersion(
                NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_schedule)
                    .setContentTitle(notifSections.title)
                    .setContentText(notifSections.collapsedText)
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
        val appearance = container.preferencesRepository.appearanceConfigFlow.first()
        val today = LocalDate.now()
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val sunday = monday.plusDays(6)
        val rangeStart = minOf(monday, today).toString()
        val rangeEnd = maxOf(sunday, today.plusDays(1)).toString()

        val jobsById = container.repository.getAllJobsOnce().associateBy { it.id }
        val shifts = container.repository.getShiftsInRangeOnce(rangeStart, rangeEnd)
        renderOrCancel(
            context = app,
            enabled = enabled,
            todayDate = today.toString(),
            shiftsInWindow = shifts,
            jobsById = jobsById,
            appearance = appearance
        )
    }

    private fun ensureOneUiVisibleSilentChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ghim lịch hôm nay và ngày mai",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Hiện lịch hôm nay và ngày mai trên thanh thông báo (tắt âm và tắt rung, ẩn tiền lương)"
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

    private fun buildBoldTodaySpannedText(content: TodayTomorrowNotificationContent): CharSequence {
        val builder = SpannableStringBuilder()
        appendBoldLine(builder, content.todayHeader)
        content.todayLines.forEach { line ->
            builder.append('\n')
            appendBoldLine(builder, line)
        }
        builder.append('\n')
        builder.append(content.tomorrowHeader)
        content.tomorrowLines.forEach { line ->
            builder.append('\n')
            builder.append(line)
        }
        return builder
    }

    private fun buildStyledInboxLines(content: TodayTomorrowNotificationContent): List<CharSequence> {
        val lines = mutableListOf<CharSequence>()
        lines.add(boldSpan(content.todayHeader))
        content.todayLines.forEach { lines.add(boldSpan(it)) }
        lines.add(content.tomorrowHeader)
        content.tomorrowLines.forEach { lines.add(it) }
        return lines.take(8)
    }

    private fun appendBoldLine(builder: SpannableStringBuilder, text: String) {
        val start = builder.length
        builder.append(text)
        builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun boldSpan(text: String): CharSequence {
        return SpannableString(text).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

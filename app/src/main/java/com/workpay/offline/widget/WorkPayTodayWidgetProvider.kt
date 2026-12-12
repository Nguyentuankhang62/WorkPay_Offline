package com.workpay.offline.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.workpay.offline.MainActivity
import com.workpay.offline.R
import com.workpay.offline.domain.logic.LockscreenScheduleContent
import com.workpay.offline.notification.LockscreenScheduleNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Widget "Lịch hôm nay" siêu nhẹ bằng RemoteViews gốc của Android (0 KB thư viện phụ),
 * cho phép ghim lịch làm & lịch học ra Màn hình chính / khu vực Widget mà không lộ bất kỳ con số lương nào.
 */
class WorkPayTodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LockscreenScheduleNotifier.syncFromStorageOnce(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun pushWidgetContent(context: Context, content: LockscreenScheduleContent) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, WorkPayTodayWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                10,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val bodyText = if (content.expandedLines.isEmpty()) {
                content.collapsedText
            } else {
                content.expandedLines.take(5).joinToString("\n")
            }

            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_today_schedule).apply {
                    setTextViewText(R.id.widget_title, content.title)
                    setTextViewText(R.id.widget_body, bodyText)
                    setOnClickPendingIntent(R.id.widget_root, pendingIntent)
                }
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}

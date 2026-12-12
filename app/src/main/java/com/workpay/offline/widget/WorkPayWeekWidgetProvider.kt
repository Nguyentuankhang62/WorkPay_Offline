package com.workpay.offline.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.workpay.offline.MainActivity
import com.workpay.offline.R
import com.workpay.offline.domain.logic.WeekWidgetDayColumn
import com.workpay.offline.notification.LockscreenScheduleNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Widget khung 1 tuần trong suốt (7 ngày T.2..CN) đè trực tiếp lên ảnh nền màn hình khóa / màn hình chính,
 * giúp xem nhanh lịch cả tuần mà không cần mở khóa hay vào app (ẩn hoàn toàn số tiền lương).
 */
class WorkPayWeekWidgetProvider : AppWidgetProvider() {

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
        private val HEADER_IDS = intArrayOf(R.id.hdr_0, R.id.hdr_1, R.id.hdr_2, R.id.hdr_3, R.id.hdr_4, R.id.hdr_5, R.id.hdr_6)
        private val DOW_IDS = intArrayOf(R.id.dow_0, R.id.dow_1, R.id.dow_2, R.id.dow_3, R.id.dow_4, R.id.dow_5, R.id.dow_6)
        private val DAY_IDS = intArrayOf(R.id.day_0, R.id.day_1, R.id.day_2, R.id.day_3, R.id.day_4, R.id.day_5, R.id.day_6)
        private val SLOT_IDS = arrayOf(
            intArrayOf(R.id.slot_0_0, R.id.slot_0_1, R.id.slot_0_2),
            intArrayOf(R.id.slot_1_0, R.id.slot_1_1, R.id.slot_1_2),
            intArrayOf(R.id.slot_2_0, R.id.slot_2_1, R.id.slot_2_2),
            intArrayOf(R.id.slot_3_0, R.id.slot_3_1, R.id.slot_3_2),
            intArrayOf(R.id.slot_4_0, R.id.slot_4_1, R.id.slot_4_2),
            intArrayOf(R.id.slot_5_0, R.id.slot_5_1, R.id.slot_5_2),
            intArrayOf(R.id.slot_6_0, R.id.slot_6_1, R.id.slot_6_2)
        )

        fun pushWeekWidget(context: Context, columns: List<WeekWidgetDayColumn>) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, WorkPayWeekWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty() || columns.size != 7) return

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                11,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_week_schedule)
                views.setOnClickPendingIntent(R.id.week_widget_root, pendingIntent)

                for (colIdx in 0..6) {
                    val col = columns[colIdx]
                    views.setTextViewText(DOW_IDS[colIdx], col.dayShortLabel)
                    views.setTextViewText(DAY_IDS[colIdx], col.dayNumberText)
                    views.setInt(
                        HEADER_IDS[colIdx],
                        "setBackgroundResource",
                        if (col.isToday) R.drawable.bg_week_today_header else 0
                    )

                    val slotIds = SLOT_IDS[colIdx]
                    for (slotIdx in slotIds.indices) {
                        val slotViewId = slotIds[slotIdx]
                        if (slotIdx < col.entries.size) {
                            val entry = col.entries[slotIdx]
                            views.setViewVisibility(slotViewId, View.VISIBLE)
                            views.setTextViewText(slotViewId, "${entry.label}\n${entry.timeShort}")
                            val parsed = runCatching { Color.parseColor(entry.colorHex) }.getOrDefault(0xFF0A6B4C.toInt())
                            // Pha màu trong suốt 82% để hòa đẹp trên ảnh nền màn hình khóa
                            val translucentColor = (parsed and 0x00FFFFFF) or (0xD2 shl 24)
                            views.setInt(slotViewId, "setBackgroundColor", translucentColor)
                        } else {
                            views.setViewVisibility(slotViewId, View.GONE)
                        }
                    }
                }
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}

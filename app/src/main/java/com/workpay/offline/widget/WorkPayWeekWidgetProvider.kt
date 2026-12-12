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
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.notification.LockscreenScheduleNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Widget khung 1 tuần trong suốt (7 ngày T.2..CN) đè trực tiếp lên ảnh nền màn hình khóa / màn hình chính,
 * hỗ trợ tùy chỉnh màu nền và độ trong suốt (0%..80%) từ Tab Công việc.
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

        fun pushWeekWidget(
            context: Context,
            columns: List<WeekWidgetDayColumn>,
            appearance: AppAppearanceConfig = AppAppearanceConfig()
        ) {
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

            val bgAlpha = ((appearance.widgetOpacityPercent.coerceIn(0, 100) / 100f) * 255f).toInt()
            val bgColor = appearance.widgetBgColor.colorInt
            val headerMainColor = if (appearance.widgetBgColor.isLightText) Color.WHITE else 0xFF141A18.toInt()
            val headerSubColor = if (appearance.widgetBgColor.isLightText) 0xD0FFFFFF.toInt() else 0xC02A3430.toInt()

            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_week_schedule)
                views.setOnClickPendingIntent(R.id.week_widget_root, pendingIntent)
                views.setInt(R.id.week_widget_bg, "setColorFilter", bgColor)
                views.setInt(R.id.week_widget_bg, "setImageAlpha", bgAlpha)

                for (colIdx in 0..6) {
                    val col = columns[colIdx]
                    views.setTextViewText(DOW_IDS[colIdx], col.dayShortLabel)
                    views.setTextViewText(DAY_IDS[colIdx], col.dayNumberText)
                    views.setTextColor(DOW_IDS[colIdx], headerSubColor)
                    views.setTextColor(DAY_IDS[colIdx], headerMainColor)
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

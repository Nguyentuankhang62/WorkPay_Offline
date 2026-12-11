package com.workpay.offline.ui.common

import androidx.compose.ui.graphics.Color
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/**
 * Các hàm định dạng tiền tệ VNĐ, khung giờ trong ngày/qua đêm và ngày tháng tiếng Việt.
 * Tự xử lý tách nhóm hàng nghìn bằng dấu chấm để không phụ thuộc Locale mặc định của thiết bị.
 */
object Formatters {

    fun formatVnd(amount: Long): String {
        val isNegative = amount < 0L
        // Dùng chuỗi của giá trị tuyệt đối (xử lý an toàn kể cả Long.MIN_VALUE)
        val digits = if (amount == Long.MIN_VALUE) {
            "9223372036854775808"
        } else {
            abs(amount).toString()
        }
        val grouped = buildString {
            val len = digits.length
            for (i in 0 until len) {
                if (i > 0 && (len - i) % 3 == 0) {
                    append('.')
                }
                append(digits[i])
            }
        }
        return if (isNegative) "-$grouped đ" else "$grouped đ"
    }

    /**
     * Định dạng phút (0..2879):
     * - 360 -> "06:00"
     * - 1440 -> "24:00"
     * - 1530 -> "01:30 (+1)"
     */
    fun formatMinuteOfDay(minute: Int): String {
        return when {
            minute < 0 -> "00:00"
            minute < 1440 -> "%02d:%02d".format(minute / 60, minute % 60)
            minute == 1440 -> "24:00"
            else -> {
                val nextDayMin = (minute - 1440).coerceAtMost(1439)
                "%02d:%02d (+1)".format(nextDayMin / 60, nextDayMin % 60)
            }
        }
    }

    fun formatTimeRange(startMinute: Int, endMinute: Int): String {
        return "${formatMinuteOfDay(startMinute)} – ${formatMinuteOfDay(endMinute)}"
    }

    fun formatDurationMinutes(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours == 0 -> "${mins}p"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}p"
        }
    }

    fun formatElapsedMillis(elapsedMillis: Long): String {
        val totalSeconds = (elapsedMillis.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return "%02d:%02d:%02d".format(hours, minutes, seconds)
    }

    fun shortDayOfWeekVi(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "T2"
        DayOfWeek.TUESDAY -> "T3"
        DayOfWeek.WEDNESDAY -> "T4"
        DayOfWeek.THURSDAY -> "T5"
        DayOfWeek.FRIDAY -> "T6"
        DayOfWeek.SATURDAY -> "T7"
        DayOfWeek.SUNDAY -> "CN"
    }

    fun formatVietnameseDate(dateStr: String): String {
        return runCatching {
            val d = LocalDate.parse(dateStr)
            "${shortDayOfWeekVi(d.dayOfWeek)}, %02d/%02d/%04d".format(d.dayOfMonth, d.monthValue, d.year)
        }.getOrDefault(dateStr)
    }

    fun formatYearMonthTitle(yearMonth: YearMonth): String {
        return "Tháng %02d/%04d".format(yearMonth.monthValue, yearMonth.year)
    }

    fun parseColorHex(hex: String): Color {
        val cleaned = hex.trim().removePrefix("#")
        return runCatching {
            val rgb = cleaned.toLong(16)
            when (cleaned.length) {
                6 -> Color(0xFF000000 or rgb)
                8 -> Color(rgb)
                else -> Color(0xFF0B6E4F)
            }
        }.getOrDefault(Color(0xFF0B6E4F))
    }
}

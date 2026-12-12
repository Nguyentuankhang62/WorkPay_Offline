package com.workpay.offline.ui.common

/**
 * Toán học chuyển đổi và kiểm tra dữ liệu nhập cho bộ chọn giờ 3 trong 1 (Lướt cuộn / Tự gõ số / Mốc nhanh).
 */
object TimePickerMath {

    fun parseTypedHourMinute(hourText: String, minuteText: String): Int? {
        if (hourText.isBlank() || minuteText.isBlank()) return null
        val h = hourText.trim().toIntOrNull() ?: return null
        val m = minuteText.trim().toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun splitToHourAndMinute(minuteOfDay: Int): Pair<Int, Int> {
        val clamped = minuteOfDay.coerceIn(0, 1439)
        return (clamped / 60) to (clamped % 60)
    }
}

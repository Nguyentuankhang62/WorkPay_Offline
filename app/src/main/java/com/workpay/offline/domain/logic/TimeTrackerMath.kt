package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.ClockOutDraft
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Xử lý toán học cho cơ chế chấm công Timestamp Diffing (0% CPU & 0% pin chạy ngầm).
 */
object TimeTrackerMath {

    private const val MAX_END_MINUTE_OF_SHIFT = 2879 // Tối đa 23:59 của ngày kế tiếp

    fun computeElapsedMillis(startEpochMillis: Long, nowEpochMillis: Long): Long {
        return (nowEpochMillis - startEpochMillis).coerceAtLeast(0L)
    }

    /**
     * Quy đổi mốc bắt đầu và mốc bấm kết thúc thành bản nháp ca làm để người dùng xác nhận/chỉnh lại giờ ra.
     */
    fun computeClockOutDraft(
        startEpochMillis: Long,
        endEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ClockOutDraft {
        val safeEndMillis = maxOf(startEpochMillis, endEpochMillis)
        val startZdt = Instant.ofEpochMilli(startEpochMillis).atZone(zoneId)
        val endZdt = Instant.ofEpochMilli(safeEndMillis).atZone(zoneId)

        val startDate = startZdt.toLocalDate()
        val startOfDayZdt = startDate.atStartOfDay(zoneId)

        val startMinute = (startZdt.hour * 60 + startZdt.minute).coerceIn(0, 1439)
        val rawEndMinuteFromStartDay = Duration.between(startOfDayZdt, endZdt).toMinutes()

        val exceededMax = rawEndMinuteFromStartDay > MAX_END_MINUTE_OF_SHIFT
        val clampedEndMinute = rawEndMinuteFromStartDay
            .coerceAtLeast((startMinute + 1).toLong())
            .coerceAtMost(MAX_END_MINUTE_OF_SHIFT.toLong())
            .toInt()

        return ClockOutDraft(
            date = startDate.toString(),
            startMinuteOfDay = startMinute,
            endMinuteOfDay = clampedEndMinute,
            elapsedMillis = safeEndMillis - startEpochMillis,
            exceededMaxWindow = exceededMax
        )
    }
}

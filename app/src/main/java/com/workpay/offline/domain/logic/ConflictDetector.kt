package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Thuật toán phát hiện trùng lịch cho cả ca trong ngày (06:00 - 21:00) lẫn lịch lấn qua đêm (> 1440 phút),
 * đồng thời hỗ trợ sinh chuỗi ngày lặp lại hàng tuần.
 */
object ConflictDetector {

    private const val MINUTES_PER_DAY = 1440

    /**
     * Quy chiếu mọi ca lân cận [targetDate - 1, targetDate, targetDate + 1] về trục thời gian của targetDate (00:00 = 0)
     * rồi kiểm tra điều kiện giao nhau chuẩn: (newStart < existingEnd) && (newEnd > existingStart).
     */
    fun findConflicts(
        candidateDate: String,
        newStartMinute: Int,
        newEndMinute: Int,
        nearbyShifts: List<Shift>,
        jobsById: Map<Long, Job>,
        excludeShiftId: Long? = null
    ): List<ShiftConflict> {
        if (newEndMinute <= newStartMinute) return emptyList()
        val targetLocalDate = LocalDate.parse(candidateDate)

        return nearbyShifts
            .asSequence()
            .filter { shift -> excludeShiftId == null || shift.id != excludeShiftId }
            .mapNotNull { existing ->
                val existingDate = runCatching { LocalDate.parse(existing.date) }.getOrNull()
                    ?: return@mapNotNull null
                val dayDelta = ChronoUnit.DAYS.between(targetLocalDate, existingDate)
                if (dayDelta !in -1L..1L) return@mapNotNull null

                val minuteOffset = dayDelta.toInt() * MINUTES_PER_DAY
                val shiftedStart = existing.startMinuteOfDay + minuteOffset
                val shiftedEnd = existing.endMinuteOfDay + minuteOffset

                if (newStartMinute < shiftedEnd && newEndMinute > shiftedStart) {
                    val jobName = jobsById[existing.jobId]?.name ?: "Lịch đã lưu"
                    ShiftConflict(
                        conflictingShift = existing,
                        conflictingJobName = jobName,
                        candidateDate = candidateDate
                    )
                } else {
                    null
                }
            }
            .sortedBy { it.conflictingShift.startMinuteOfDay }
            .toList()
    }

    /**
     * Sinh danh sách các ngày theo tuần bắt đầu từ tuần chứa anchorDate (không lùi về trước anchorDate)
     * cho các thứ được chọn (T2..CN) trong weeksCount tuần liên tiếp.
     */
    fun generateWeeklyDates(
        anchorDate: LocalDate,
        selectedDays: Set<DayOfWeek>,
        weeksCount: Int
    ): List<LocalDate> {
        if (selectedDays.isEmpty() || weeksCount <= 0) return emptyList()
        val clampedWeeks = weeksCount.coerceAtMost(16)
        val mondayOfAnchorWeek = anchorDate.minusDays((anchorDate.dayOfWeek.value - 1).toLong())
        val results = mutableListOf<LocalDate>()

        for (weekIndex in 0 until clampedWeeks) {
            val weekStart = mondayOfAnchorWeek.plusWeeks(weekIndex.toLong())
            for (day in DayOfWeek.entries) {
                if (day in selectedDays) {
                    val candidate = weekStart.plusDays((day.value - 1).toLong())
                    if (!candidate.isBefore(anchorDate)) {
                        results.add(candidate)
                    }
                }
            }
        }
        return results
    }
}

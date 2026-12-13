package com.workpay.offline.ui.schedule

import com.workpay.offline.domain.model.Shift
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs

data class DayCellShiftSummary(
    val visibleShifts: List<Shift>,
    val overflowCount: Int
)

enum class VerticalSwipeAction {
    EXPAND_TO_MONTH,
    COLLAPSE_TO_WEEK,
    AWAIT_THRESHOLD,
    PASS_THROUGH_TO_PARENT
}

/**
 * Tính toán danh sách 7 ngày trong tuần (T2..CN), ma trận ô lịch tháng căn đầu tuần từ Thứ Hai,
 * quy tắc cử chỉ vuốt dọc và bộ rút gọn nhãn hiển thị trực tiếp bên trong từng ô của lưới tháng chi tiết.
 */
object CalendarGridMath {

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun weekDaysForDate(date: LocalDate): List<LocalDate> {
        val monday = date.minusDays((date.dayOfWeek.value - 1).toLong())
        return (0L..6L).map { monday.plusDays(it) }
    }

    fun monthGridCells(yearMonth: YearMonth): List<LocalDate?> {
        val firstDay = yearMonth.atDay(1)
        val leadingBlanks = firstDay.dayOfWeek.value - 1 // T2 = 0, CN = 6
        val totalDays = yearMonth.lengthOfMonth()

        val cells = ArrayList<LocalDate?>(leadingBlanks + totalDays + 6)
        repeat(leadingBlanks) { cells.add(null) }
        for (day in 1..totalDays) {
            cells.add(yearMonth.atDay(day))
        }
        while (cells.size % 7 != 0) {
            cells.add(null)
        }
        return cells
    }

    fun formatCompactJobName(jobName: String): String {
        val trimmed = jobName.trim()
        if (trimmed.isEmpty()) return "Làm"
        if (trimmed.length <= 6) return trimmed
        val firstToken = trimmed.split(WHITESPACE_REGEX).firstOrNull().orEmpty()
        return if (firstToken.length in 2..6) firstToken else trimmed.take(5)
    }

    fun formatCompactHour(minuteOfDay: Int): String {
        val clamped = minuteOfDay.coerceIn(0, 2879)
        if (clamped == 1440) return "24"
        val clockMinute = clamped % 1440
        val hour = clockMinute / 60
        val minute = clockMinute % 60
        return if (minute == 0) {
            hour.toString()
        } else {
            "%d:%02d".format(Locale.US, hour, minute)
        }
    }

    fun formatCompactHourRange(
        startMinuteOfDay: Int,
        endMinuteOfDay: Int
    ): String {
        return "${formatCompactHour(startMinuteOfDay)}-${formatCompactHour(endMinuteOfDay)}"
    }

    fun formatCompactShiftLabel(
        jobName: String,
        startMinuteOfDay: Int,
        endMinuteOfDay: Int
    ): String {
        return "${formatCompactJobName(jobName)} ${formatCompactHourRange(startMinuteOfDay, endMinuteOfDay)}"
    }

    fun summarizeDayCellShifts(
        shifts: List<Shift>,
        maxVisible: Int = 2
    ): DayCellShiftSummary {
        if (shifts.isEmpty() || maxVisible <= 0) {
            return DayCellShiftSummary(emptyList(), shifts.size.coerceAtLeast(0))
        }
        val sorted = shifts.sortedWith(
            compareBy<Shift> { it.startMinuteOfDay }
                .thenBy { it.endMinuteOfDay }
                .thenBy { it.id }
        )
        val visible = sorted.take(maxVisible)
        val overflow = (sorted.size - visible.size).coerceAtLeast(0)
        return DayCellShiftSummary(visibleShifts = visible, overflowCount = overflow)
    }

    /**
     * Quyết định nhận hoặc nhường lại cử chỉ kéo dọc cho LazyColumn cha:
     * chỉ tiêu thụ khi hướng kéo khớp chuyển đổi hợp lệ (kéo xuống ở Tuần hoặc kéo lên ở Tháng).
     */
    fun decideVerticalSwipeAction(
        isMonthExpanded: Boolean,
        totalDx: Float,
        totalDy: Float,
        thresholdPx: Float
    ): VerticalSwipeAction {
        if (abs(totalDx) > abs(totalDy)) return VerticalSwipeAction.PASS_THROUGH_TO_PARENT
        if (!isMonthExpanded && totalDy < 0f) return VerticalSwipeAction.PASS_THROUGH_TO_PARENT
        if (isMonthExpanded && totalDy > 0f) return VerticalSwipeAction.PASS_THROUGH_TO_PARENT
        return when {
            !isMonthExpanded && totalDy >= thresholdPx -> VerticalSwipeAction.EXPAND_TO_MONTH
            isMonthExpanded && totalDy <= -thresholdPx -> VerticalSwipeAction.COLLAPSE_TO_WEEK
            else -> VerticalSwipeAction.AWAIT_THRESHOLD
        }
    }

    fun computeNextPeriodSelection(
        displayedMonth: YearMonth,
        selectedDate: LocalDate,
        isMonthExpanded: Boolean,
        step: Int
    ): Pair<YearMonth, LocalDate> {
        return if (isMonthExpanded) {
            val nextYm = displayedMonth.plusMonths(step.toLong())
            val clampedDay = selectedDate.dayOfMonth.coerceAtMost(nextYm.lengthOfMonth())
            nextYm to nextYm.atDay(clampedDay)
        } else {
            val nextDate = selectedDate.plusWeeks(step.toLong())
            YearMonth.from(nextDate) to nextDate
        }
    }
}

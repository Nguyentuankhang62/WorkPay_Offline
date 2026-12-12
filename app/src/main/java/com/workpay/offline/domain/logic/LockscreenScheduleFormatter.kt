package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.ui.common.Formatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class LockscreenScheduleContent(
    val title: String,
    val collapsedText: String,
    val expandedLines: List<String>
)

data class WeekWidgetEntry(
    val label: String,
    val timeShort: String,
    val colorHex: String,
    val isCompleted: Boolean
)

data class WeekWidgetDayColumn(
    val date: LocalDate,
    val dayShortLabel: String,
    val dayNumberText: String,
    val isToday: Boolean,
    val entries: List<WeekWidgetEntry>
)

/**
 * Định dạng nội dung lịch hiển thị công khai trên thanh thông báo (Hôm nay và Ngày mai)
 * và khung lịch 1 tuần trên màn hình khóa.
 * QUY TẮC BẢO MẬT: Tuyệt đối không xuất đơn giá lương, phụ cấp hay tiền thưởng.
 */
object LockscreenScheduleFormatter {

    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun formatTodaySchedule(
        todayDate: String,
        todayShifts: List<Shift>,
        jobsById: Map<Long, Job>,
        activeShift: ActiveShiftState? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): LockscreenScheduleContent {
        val dateLabel = Formatters.formatVietnameseDate(todayDate)
        val sortedShifts = todayShifts.sortedBy { it.startMinuteOfDay }
        val lines = mutableListOf<String>()

        if (activeShift != null) {
            val activeJobName = jobsById[activeShift.jobId]?.name ?: "Ca hiện tại"
            val startClock = Instant.ofEpochMilli(activeShift.startEpochMillis)
                .atZone(zoneId)
                .format(clockFormatter)
            lines.add("▶ Đang vào ca: $activeJobName (từ $startClock)")
        }

        sortedShifts.forEach { shift ->
            val job = jobsById[shift.jobId]
            val name = job?.name ?: "Lịch đã xếp"
            val range = Formatters.formatTimeRange(shift.startMinuteOfDay, shift.endMinuteOfDay)
            val doneTag = if (shift.status == ShiftStatus.COMPLETED && job?.isPaid == true) " ✓" else ""
            lines.add("$range • $name$doneTag")
        }

        val title = if (sortedShifts.isEmpty() && activeShift == null) {
            "Lịch hôm nay ($dateLabel)"
        } else {
            "Lịch hôm nay (${sortedShifts.size} mục) • $dateLabel"
        }

        val collapsed = when {
            lines.isEmpty() -> "Hôm nay trống lịch làm và lịch học"
            lines.size == 1 -> lines.first()
            else -> "${lines.first()} (+${lines.size - 1} mục khác)"
        }

        return LockscreenScheduleContent(title = title, collapsedText = collapsed, expandedLines = lines)
    }

    /**
     * Định dạng thông báo cho thanh thông báo: Hiển thị đầy đủ lịch Hôm nay và Ngày mai.
     */
    fun formatTodayAndTomorrow(
        today: LocalDate,
        shifts: List<Shift>,
        jobsById: Map<Long, Job>
    ): LockscreenScheduleContent {
        val todayStr = today.toString()
        val tomorrow = today.plusDays(1)
        val tomorrowStr = tomorrow.toString()

        val todayShifts = shifts.filter { it.date == todayStr }.sortedBy { it.startMinuteOfDay }
        val tomorrowShifts = shifts.filter { it.date == tomorrowStr }.sortedBy { it.startMinuteOfDay }

        val lines = mutableListOf<String>()
        if (todayShifts.isEmpty()) {
            lines.add("Hôm nay: Trống lịch")
        } else {
            todayShifts.forEach { s ->
                val job = jobsById[s.jobId]
                val done = if (s.status == ShiftStatus.COMPLETED && job?.isPaid == true) " ✓" else ""
                lines.add("Hôm nay • ${Formatters.formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)} • ${job?.name ?: "Lịch"}$done")
            }
        }

        if (tomorrowShifts.isEmpty()) {
            lines.add("Ngày mai: Trống lịch")
        } else {
            tomorrowShifts.forEach { s ->
                val job = jobsById[s.jobId]
                lines.add("Ngày mai • ${Formatters.formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)} • ${job?.name ?: "Lịch"}")
            }
        }

        val title = "Hôm nay (${todayShifts.size}) và Ngày mai (${tomorrowShifts.size})"
        val collapsed = when {
            todayShifts.isNotEmpty() -> {
                val first = todayShifts.first()
                "Nay: ${Formatters.formatTimeRange(first.startMinuteOfDay, first.endMinuteOfDay)} ${jobsById[first.jobId]?.name ?: ""}" +
                    if (tomorrowShifts.isNotEmpty()) " | Mai: ${tomorrowShifts.size} mục" else ""
            }
            tomorrowShifts.isNotEmpty() -> {
                val first = tomorrowShifts.first()
                "Nay trống | Mai: ${Formatters.formatTimeRange(first.startMinuteOfDay, first.endMinuteOfDay)} ${jobsById[first.jobId]?.name ?: ""}"
            }
            else -> "Hôm nay và Ngày mai trống lịch làm và học"
        }

        return LockscreenScheduleContent(title = title, collapsedText = collapsed, expandedLines = lines)
    }

    /**
     * Dựng dữ liệu 7 cột (T.2 -> CN) cho Widget lịch tuần trong suốt đè lên ảnh nền màn hình khóa.
     */
    fun formatWeekColumns(
        anchorDate: LocalDate,
        shifts: List<Shift>,
        jobsById: Map<Long, Job>
    ): List<WeekWidgetDayColumn> {
        val monday = anchorDate.minusDays((anchorDate.dayOfWeek.value - 1).toLong())
        val shiftsByDate = shifts.groupBy { it.date }
        val dayLabels = listOf("T.2", "T.3", "T.4", "T.5", "T.6", "T.7", "CN")

        return (0..6).map { offset ->
            val d = monday.plusDays(offset.toLong())
            val dayShifts = shiftsByDate[d.toString()].orEmpty().sortedBy { it.startMinuteOfDay }
            val entries = dayShifts.map { s ->
                val job = jobsById[s.jobId]
                WeekWidgetEntry(
                    label = job?.name ?: "Lịch",
                    timeShort = "${Formatters.formatMinuteOfDay(s.startMinuteOfDay)}-${Formatters.formatMinuteOfDay(s.endMinuteOfDay)}",
                    colorHex = job?.colorHex ?: "#0A6B4C",
                    isCompleted = s.status == ShiftStatus.COMPLETED && job?.isPaid == true
                )
            }
            WeekWidgetDayColumn(
                date = d,
                dayShortLabel = dayLabels[offset],
                dayNumberText = d.dayOfMonth.toString(),
                isToday = d == anchorDate,
                entries = entries
            )
        }
    }
}

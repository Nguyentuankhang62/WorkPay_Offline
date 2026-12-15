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

data class TodayTomorrowNotificationContent(
    val title: String,
    val collapsedText: String,
    val todayHeader: String,
    val todayLines: List<String>,
    val tomorrowHeader: String,
    val tomorrowLines: List<String>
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
     * Định dạng thông báo cho thanh thông báo: Nhóm đúng 1 tiêu đề "Hôm nay" và 1 tiêu đề "Ngày mai",
     * không lặp lại tiền tố ở từng dòng ca bên dưới và ẩn hoàn toàn thông tin lương.
     */
    fun formatTodayAndTomorrowSections(
        today: LocalDate,
        shifts: List<Shift>,
        jobsById: Map<Long, Job>
    ): TodayTomorrowNotificationContent {
        val todayStr = today.toString()
        val tomorrowStr = today.plusDays(1).toString()

        val todayShifts = shifts.filter { it.date == todayStr }.sortedBy { it.startMinuteOfDay }
        val tomorrowShifts = shifts.filter { it.date == tomorrowStr }.sortedBy { it.startMinuteOfDay }

        val todayLines = if (todayShifts.isEmpty()) {
            listOf("• Trống lịch")
        } else {
            todayShifts.map { s ->
                val job = jobsById[s.jobId]
                val done = if (s.status == ShiftStatus.COMPLETED && job?.isPaid == true) " ✓" else ""
                "• ${Formatters.formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)} — ${job?.name ?: "Lịch"}$done"
            }
        }

        val tomorrowLines = if (tomorrowShifts.isEmpty()) {
            listOf("• Trống lịch")
        } else {
            tomorrowShifts.map { s ->
                val job = jobsById[s.jobId]
                "• ${Formatters.formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)} — ${job?.name ?: "Lịch"}"
            }
        }

        val collapsed = when {
            todayShifts.isNotEmpty() -> {
                val first = todayShifts.first()
                val extraToday = if (todayShifts.size > 1) " (+${todayShifts.size - 1})" else ""
                val tomorrowHint = if (tomorrowShifts.isNotEmpty()) " • Mai: ${tomorrowShifts.size} mục" else ""
                "Hôm nay: ${Formatters.formatTimeRange(first.startMinuteOfDay, first.endMinuteOfDay)} ${jobsById[first.jobId]?.name ?: ""}$extraToday$tomorrowHint"
            }
            tomorrowShifts.isNotEmpty() -> {
                val first = tomorrowShifts.first()
                "Hôm nay trống • Mai: ${Formatters.formatTimeRange(first.startMinuteOfDay, first.endMinuteOfDay)} ${jobsById[first.jobId]?.name ?: ""}"
            }
            else -> "Hôm nay và Ngày mai trống lịch làm và học"
        }

        return TodayTomorrowNotificationContent(
            title = "Lịch Hôm nay và Ngày mai",
            collapsedText = collapsed,
            todayHeader = "Hôm nay",
            todayLines = todayLines,
            tomorrowHeader = "Ngày mai",
            tomorrowLines = tomorrowLines
        )
    }

    fun formatTodayAndTomorrow(
        today: LocalDate,
        shifts: List<Shift>,
        jobsById: Map<Long, Job>
    ): LockscreenScheduleContent {
        val sections = formatTodayAndTomorrowSections(today, shifts, jobsById)
        val lines = buildList {
            add(sections.todayHeader)
            addAll(sections.todayLines)
            add(sections.tomorrowHeader)
            addAll(sections.tomorrowLines)
        }
        return LockscreenScheduleContent(
            title = sections.title,
            collapsedText = sections.collapsedText,
            expandedLines = lines
        )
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

package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.ui.common.Formatters
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class LockscreenScheduleContent(
    val title: String,
    val collapsedText: String,
    val expandedLines: List<String>
)

/**
 * Định dạng nội dung lịch hôm nay hiển thị công khai trên màn hình khóa (VISIBILITY_PUBLIC).
 * QUY TẮC BẢO MẬT: Chỉ xuất khung giờ và tên Công việc / Lịch học; tuyệt đối không xuất đơn giá lương,
 * tiền thưởng/tip, hệ số OT hay ghi chú cá nhân.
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

        // Dòng trạng thái tĩnh nếu đang bấm giờ vào ca (chỉ hiện mốc bắt đầu, không đếm giây ngầm)
        if (activeShift != null) {
            val activeJobName = jobsById[activeShift.jobId]?.name ?: "Ca làm hiện tại"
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
            lines.isEmpty() -> "Hôm nay trống lịch làm & lịch học"
            lines.size == 1 -> lines.first()
            else -> "${lines.first()} (+${lines.size - 1} mục khác)"
        }

        return LockscreenScheduleContent(
            title = title,
            collapsedText = collapsed,
            expandedLines = lines
        )
    }
}

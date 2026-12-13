package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.ui.common.Formatters
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Calendar

/**
 * Kết quả quyết định đồng bộ lại giờ báo thức của một ca PLANNED khi Công việc đổi cài đặt mặc định.
 * Dùng wrapper để phân biệt giữa "không thay đổi ca này" (null) và "xóa báo thức về null" (AlarmSyncUpdate(null)).
 */
data class AlarmSyncUpdate(val newAlarmMinute: Int?)

/**
 * Toàn bộ nghiệp vụ thuần JVM tính giờ báo thức đánh thức trước giờ vào ca, xử lý lùi qua nửa đêm,
 * lọc cửa sổ 24 giờ cho lệnh ACTION_SET_ALARM và đồng bộ quy tắc từ Công việc / Ca mẫu.
 */
object ShiftAlarmCalculator {

    const val MAX_ALARM_LEAD_MINUTES = 360

    fun sanitizeLeadMinutes(leadMinutes: Int?): Int? {
        return leadMinutes?.coerceIn(0, MAX_ALARM_LEAD_MINUTES)
    }

    fun resolveEffectiveLeadMinutes(job: Job, template: ShiftTemplate?): Int? {
        if (template?.disableAlarm == true) return null
        val rawLead = template?.alarmLeadMinutes ?: job.defaultAlarmLeadMinutes
        return sanitizeLeadMinutes(rawLead)
    }

    fun computeAlarmMinuteOfDay(startMinuteOfDay: Int, leadMinutes: Int): Int {
        val safeStart = startMinuteOfDay.coerceIn(0, 1439)
        val safeLead = leadMinutes.coerceIn(0, MAX_ALARM_LEAD_MINUTES)
        return Math.floorMod(safeStart - safeLead, 1440)
    }

    /**
     * Vì báo thức đánh thức luôn diễn ra trước giờ vào ca, nếu alarmMinuteOfDay > startMinuteOfDay
     * nghĩa là giờ báo thức lùi sang tối ngày hôm trước (VD: ca 00:20 báo trước 45p -> 23:35 hôm trước).
     */
    fun isPreviousDayAlarm(startMinuteOfDay: Int, alarmMinuteOfDay: Int): Boolean {
        return alarmMinuteOfDay.coerceIn(0, 1439) > startMinuteOfDay.coerceIn(0, 1439)
    }

    fun resolveAlarmTriggerDateTime(
        shiftDate: LocalDate,
        startMinuteOfDay: Int,
        alarmMinuteOfDay: Int
    ): LocalDateTime {
        val safeAlarm = alarmMinuteOfDay.coerceIn(0, 1439)
        val triggerDate = if (isPreviousDayAlarm(startMinuteOfDay, safeAlarm)) {
            shiftDate.minusDays(1)
        } else {
            shiftDate
        }
        return triggerDate.atTime(safeAlarm / 60, safeAlarm % 60)
    }

    /**
     * Kiểm tra ca lẻ có rơi vào cửa sổ 24 giờ tới để đẩy trực tiếp sang Đồng hồ qua ACTION_SET_ALARM hay không.
     */
    fun shouldAutoDispatchSingleShift(
        shiftDate: LocalDate,
        startMinuteOfDay: Int,
        alarmMinuteOfDay: Int,
        now: LocalDateTime
    ): Boolean {
        val trigger = resolveAlarmTriggerDateTime(shiftDate, startMinuteOfDay, alarmMinuteOfDay)
        return !trigger.isBefore(now) && !trigger.isAfter(now.plusHours(24))
    }

    fun resolveAlarmCalendarDays(
        shiftDays: Set<DayOfWeek>,
        startMinuteOfDay: Int,
        alarmMinuteOfDay: Int
    ): ArrayList<Int> {
        if (shiftDays.isEmpty()) return arrayListOf()
        val shiftBackOneDay = isPreviousDayAlarm(startMinuteOfDay, alarmMinuteOfDay)
        val ordered = shiftDays
            .map { day -> if (shiftBackOneDay) day.minus(1) else day }
            .map { toCalendarDay(it) }
            .distinct()
            .sorted()
        return ArrayList(ordered)
    }

    fun buildAlarmLabel(jobName: String, startMinuteOfDay: Int): String {
        val safeName = jobName.trim().ifEmpty { "Ca làm" }
        return "$safeName (${Formatters.formatMinuteOfDay(startMinuteOfDay.coerceIn(0, 1439))})"
    }

    /**
     * Đồng bộ giờ báo thức các ca PLANNED từ hôm nay trở đi nếu ca vẫn giữ đúng giờ tự động cũ
     * (chưa từng được người dùng tùy chỉnh giờ báo thức khác).
     */
    fun computeSyncableShiftAlarmAfterJobLeadChange(
        shift: Shift,
        prevJob: Job,
        newJob: Job,
        todayDate: String
    ): AlarmSyncUpdate? {
        if (shift.status != ShiftStatus.PLANNED) return null
        if (shift.date < todayDate) return null

        val prevLead = sanitizeLeadMinutes(prevJob.defaultAlarmLeadMinutes)
        val newLead = sanitizeLeadMinutes(newJob.defaultAlarmLeadMinutes)
        if (prevLead == newLead) return null

        val oldAutoAlarm = prevLead?.let { computeAlarmMinuteOfDay(shift.startMinuteOfDay, it) }
        if (shift.alarmMinuteOfDay != oldAutoAlarm) return null

        val newAutoAlarm = newLead?.let { computeAlarmMinuteOfDay(shift.startMinuteOfDay, it) }
        return if (newAutoAlarm != shift.alarmMinuteOfDay) {
            AlarmSyncUpdate(newAutoAlarm)
        } else {
            null
        }
    }

    private fun toCalendarDay(day: DayOfWeek): Int = when (day) {
        DayOfWeek.MONDAY -> Calendar.MONDAY
        DayOfWeek.TUESDAY -> Calendar.TUESDAY
        DayOfWeek.WEDNESDAY -> Calendar.WEDNESDAY
        DayOfWeek.THURSDAY -> Calendar.THURSDAY
        DayOfWeek.FRIDAY -> Calendar.FRIDAY
        DayOfWeek.SATURDAY -> Calendar.SATURDAY
        DayOfWeek.SUNDAY -> Calendar.SUNDAY
    }
}

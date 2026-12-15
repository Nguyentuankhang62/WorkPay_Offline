package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.notification.AlarmClockLinker
import com.workpay.offline.notification.AlarmIntentSpec
import com.workpay.offline.ui.common.Formatters
import java.time.LocalDate
import java.time.LocalDateTime

data class OcrImportDraftItem(
    val date: LocalDate,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val jobId: Long,
    val note: String
)

data class OcrBatchImportPlan(
    val shiftsToInsert: List<Shift>,
    val skippedConflictDescriptions: List<String>,
    val nearestAlarmSpec: AlarmIntentSpec?,
    val nearestAlarmMinute: Int?
)

/**
 * Chuẩn hóa danh sách ca quét được từ OCR:
 * - Nhân bản theo repeatWeeks (nếu cần).
 * - Gắn đơn giá, phụ cấp tự động và giờ báo thức mặc định theo từng Job.
 * - Kiểm tra trùng giờ tuần tự với cả ca đã có trong DB và các ca trước đó trong cùng lô.
 * - Chọn tối đa 1 báo thức gần nhất trong 24 giờ tới để đẩy sang Đồng hồ hệ thống.
 */
object OcrBatchImportMath {

    fun buildBatchImportPlan(
        drafts: List<OcrImportDraftItem>,
        repeatWeeks: Int,
        jobsById: Map<Long, Job>,
        existingNearbyShifts: List<Shift>,
        now: LocalDateTime = LocalDateTime.now()
    ): OcrBatchImportPlan {
        val safeWeeks = repeatWeeks.coerceIn(1, 12)
        val workingPool = existingNearbyShifts.toMutableList()
        val toInsert = mutableListOf<Shift>()
        val skipped = mutableListOf<String>()

        var nearestTrigger: LocalDateTime? = null
        var nearestAlarmSpec: AlarmIntentSpec? = null
        var nearestAlarmMinute: Int? = null

        for (weekIdx in 0 until safeWeeks) {
            drafts.forEach { draft ->
                val job = jobsById[draft.jobId] ?: return@forEach
                if (draft.endMinuteOfDay <= draft.startMinuteOfDay || draft.endMinuteOfDay > 2879) {
                    return@forEach
                }

                val targetDate = draft.date.plusWeeks(weekIdx.toLong())
                val targetDateStr = targetDate.toString()

                val conflicts = ConflictDetector.findConflicts(
                    candidateDate = targetDateStr,
                    newStartMinute = draft.startMinuteOfDay,
                    newEndMinute = draft.endMinuteOfDay,
                    nearbyShifts = workingPool,
                    jobsById = jobsById,
                    excludeShiftId = null
                )
                if (conflicts.isNotEmpty()) {
                    skipped.add(
                        "${Formatters.formatVietnameseDate(targetDateStr)} (${
                            Formatters.formatTimeRange(draft.startMinuteOfDay, draft.endMinuteOfDay)
                        })"
                    )
                    return@forEach
                }

                val rateSnapshot = if (job.isPaid) job.hourlyRate else 0L
                val bonus = if (job.isPaid) {
                    ShiftAllowanceMatcher.computeAutoAllowance(job, draft.startMinuteOfDay)
                } else {
                    0L
                }
                val alarmMin = job.defaultAlarmLeadMinutes?.let { lead ->
                    ShiftAlarmCalculator.computeAlarmMinuteOfDay(draft.startMinuteOfDay, lead)
                }

                val shift = Shift(
                    id = 0L,
                    jobId = job.id,
                    date = targetDateStr,
                    startMinuteOfDay = draft.startMinuteOfDay,
                    endMinuteOfDay = draft.endMinuteOfDay,
                    hourlyRateSnapshot = rateSnapshot,
                    multiplier = 1.0,
                    bonusAmount = bonus,
                    status = ShiftStatus.PLANNED,
                    note = draft.note.trim(),
                    alarmMinuteOfDay = alarmMin
                )
                toInsert.add(shift)
                workingPool.add(shift)

                if (alarmMin != null) {
                    val trigger = ShiftAlarmCalculator.resolveAlarmTriggerDateTime(
                        shiftDate = targetDate,
                        startMinuteOfDay = draft.startMinuteOfDay,
                        alarmMinuteOfDay = alarmMin
                    )
                    if (!trigger.isBefore(now) && !trigger.isAfter(now.plusHours(24))) {
                        if (nearestTrigger == null || trigger.isBefore(nearestTrigger)) {
                            nearestTrigger = trigger
                            nearestAlarmMinute = alarmMin
                            nearestAlarmSpec = AlarmClockLinker.buildAlarmIntentSpec(
                                alarmMinuteOfDay = alarmMin,
                                label = ShiftAlarmCalculator.buildAlarmLabel(job.name, draft.startMinuteOfDay),
                                weekdaysCalendarDays = null
                            )
                        }
                    }
                }
            }
        }

        return OcrBatchImportPlan(
            shiftsToInsert = toInsert,
            skippedConflictDescriptions = skipped,
            nearestAlarmSpec = nearestAlarmSpec,
            nearestAlarmMinute = nearestAlarmMinute
        )
    }

    fun checkSingleDraftConflicts(
        date: LocalDate,
        startMinuteOfDay: Int,
        endMinuteOfDay: Int,
        existingNearbyShifts: List<Shift>,
        jobsById: Map<Long, Job>
    ): List<ShiftConflict> {
        return ConflictDetector.findConflicts(
            candidateDate = date.toString(),
            newStartMinute = startMinuteOfDay,
            newEndMinute = endMinuteOfDay,
            nearbyShifts = existingNearbyShifts,
            jobsById = jobsById
        )
    }
}

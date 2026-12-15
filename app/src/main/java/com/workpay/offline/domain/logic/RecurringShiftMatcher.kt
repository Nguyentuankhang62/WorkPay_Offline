package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.ui.common.Formatters
import java.time.LocalDate

data class ShiftEditPatch(
    val jobId: Long?,
    val hourlyRateSnapshot: Long?,
    val timeRange: Pair<Int, Int>?,
    val multiplier: Double?,
    val bonusAmount: Long?,
    val note: String?,
    val alarmMinuteOfDay: Int?,
    val alarmChanged: Boolean
) {
    val hasAnyChange: Boolean
        get() = jobId != null ||
            timeRange != null ||
            multiplier != null ||
            bonusAmount != null ||
            note != null ||
            alarmChanged
}

data class SimilarShiftCandidate(
    val shift: Shift,
    val sameDayOfWeekAsOriginal: Boolean
)

data class RecurringSyncBatchResult(
    val primaryShift: Shift,
    val updatedTargets: List<Shift>,
    val skippedConflictDates: List<String>
)

/**
 * Bộ quét và đồng bộ thông minh cho các ca dự kiến (PLANNED) tương tự khi người dùng chỉnh sửa 1 ca.
 * Chỉ áp dụng các trường thực sự thay đổi sang những buổi đích được chọn và kiểm tra trùng giờ từng ngày.
 */
object RecurringShiftMatcher {

    fun findMatchingFuturePlannedShifts(
        originalShift: Shift,
        candidateShifts: List<Shift>,
        todayDate: String
    ): List<SimilarShiftCandidate> {
        val originalDow = runCatching { LocalDate.parse(originalShift.date).dayOfWeek }.getOrNull()

        return candidateShifts
            .asSequence()
            .filter { candidate ->
                candidate.id != originalShift.id &&
                    candidate.status == ShiftStatus.PLANNED &&
                    candidate.date >= todayDate &&
                    candidate.jobId == originalShift.jobId &&
                    candidate.startMinuteOfDay == originalShift.startMinuteOfDay &&
                    candidate.endMinuteOfDay == originalShift.endMinuteOfDay
            }
            .sortedWith(compareBy<Shift> { it.date }.thenBy { it.startMinuteOfDay }.thenBy { it.id })
            .map { candidate ->
                val candidateDow = runCatching { LocalDate.parse(candidate.date).dayOfWeek }.getOrNull()
                SimilarShiftCandidate(
                    shift = candidate,
                    sameDayOfWeekAsOriginal = originalDow != null && originalDow == candidateDow
                )
            }
            .toList()
    }

    fun computeEditPatch(
        originalShift: Shift,
        editedJobId: Long,
        editedRateSnapshot: Long,
        editedStartMinute: Int,
        editedEndMinute: Int,
        editedMultiplier: Double,
        editedBonusAmount: Long,
        editedNote: String,
        editedAlarmMinuteOfDay: Int?
    ): ShiftEditPatch {
        val jobChanged = editedJobId != originalShift.jobId
        val timeChanged = editedStartMinute != originalShift.startMinuteOfDay ||
            editedEndMinute != originalShift.endMinuteOfDay
        val multiplierChanged = editedMultiplier != originalShift.multiplier
        val bonusChanged = editedBonusAmount != originalShift.bonusAmount
        val noteChanged = editedNote != originalShift.note
        val alarmChanged = editedAlarmMinuteOfDay != originalShift.alarmMinuteOfDay

        return ShiftEditPatch(
            jobId = if (jobChanged) editedJobId else null,
            hourlyRateSnapshot = if (jobChanged) editedRateSnapshot else null,
            timeRange = if (timeChanged) (editedStartMinute to editedEndMinute) else null,
            multiplier = if (multiplierChanged) editedMultiplier else null,
            bonusAmount = if (bonusChanged) editedBonusAmount else null,
            note = if (noteChanged) editedNote else null,
            alarmMinuteOfDay = if (alarmChanged) editedAlarmMinuteOfDay else null,
            alarmChanged = alarmChanged
        )
    }

    fun summarizePatchChanges(patch: ShiftEditPatch, jobsById: Map<Long, Job>): List<String> {
        val items = mutableListOf<String>()
        patch.jobId?.let { newJobId ->
            val name = jobsById[newJobId]?.name ?: "Danh mục mới"
            items.add("Đổi sang: $name")
        }
        patch.timeRange?.let { (startMin, endMin) ->
            items.add("Khung giờ: ${Formatters.formatTimeRange(startMin, endMin)}")
        }
        if (patch.alarmChanged) {
            val alarmLabel = patch.alarmMinuteOfDay?.let {
                "Báo thức lúc ${Formatters.formatMinuteOfDay(it)}"
            } ?: "Tắt báo thức"
            items.add(alarmLabel)
        }
        patch.multiplier?.let { mult ->
            items.add("Hệ số tăng ca: ${mult}x")
        }
        patch.bonusAmount?.let { bonus ->
            items.add("Phụ cấp và thưởng ca: ${Formatters.formatVnd(bonus)}")
        }
        patch.note?.let { note ->
            val preview = if (note.isBlank()) "(Xóa ghi chú)" else note.trim()
            items.add("Ghi chú: $preview")
        }
        return items
    }

    fun applySyncBatch(
        originalShift: Shift,
        editedDate: String,
        patch: ShiftEditPatch,
        selectedTargets: List<Shift>,
        nearbyExistingShifts: List<Shift>,
        jobsById: Map<Long, Job>
    ): RecurringSyncBatchResult {
        val primaryUpdated = applyPatchToShift(
            shift = originalShift,
            patch = patch,
            overrideDate = editedDate
        )

        if (selectedTargets.isEmpty()) {
            return RecurringSyncBatchResult(
                primaryShift = primaryUpdated,
                updatedTargets = emptyList(),
                skippedConflictDates = emptyList()
            )
        }

        // Luôn đối chiếu dựa trên tập ca lân cận đã phản ánh bản lưu của ca chính
        val workingShiftsById = nearbyExistingShifts.associateBy { it.id }.toMutableMap()
        workingShiftsById[primaryUpdated.id] = primaryUpdated

        val updatedTargets = mutableListOf<Shift>()
        val skippedDates = mutableListOf<String>()

        selectedTargets.forEach { target ->
            val patchedTarget = applyPatchToShift(
                shift = target,
                patch = patch,
                overrideDate = null
            )
            if (patch.timeRange != null) {
                val conflicts = ConflictDetector.findConflicts(
                    candidateDate = patchedTarget.date,
                    newStartMinute = patchedTarget.startMinuteOfDay,
                    newEndMinute = patchedTarget.endMinuteOfDay,
                    nearbyShifts = workingShiftsById.values.toList(),
                    jobsById = jobsById,
                    excludeShiftId = patchedTarget.id
                )
                if (conflicts.isNotEmpty()) {
                    skippedDates.add(patchedTarget.date)
                    return@forEach
                }
            }
            workingShiftsById[patchedTarget.id] = patchedTarget
            updatedTargets.add(patchedTarget)
        }

        return RecurringSyncBatchResult(
            primaryShift = primaryUpdated,
            updatedTargets = updatedTargets,
            skippedConflictDates = skippedDates
        )
    }

    fun formatSyncResultMessage(
        jobName: String,
        syncedTotalCount: Int,
        skippedConflictDates: List<String>
    ): String {
        return buildString {
            if (syncedTotalCount <= 1) {
                append("Đã cập nhật lịch $jobName.")
            } else {
                append("Đã đồng bộ $syncedTotalCount buổi lịch $jobName.")
            }
            if (skippedConflictDates.isNotEmpty()) {
                val previewDates = skippedConflictDates
                    .take(3)
                    .joinToString(", ") { isoDate ->
                        runCatching {
                            val d = LocalDate.parse(isoDate)
                            "%02d/%02d".format(d.dayOfMonth, d.monthValue)
                        }.getOrDefault(isoDate)
                    }
                val suffix = if (skippedConflictDates.size > 3) ", ..." else ""
                append(" Bỏ qua ${skippedConflictDates.size} ngày bị trùng giờ ($previewDates$suffix).")
            }
        }
    }

    private fun applyPatchToShift(
        shift: Shift,
        patch: ShiftEditPatch,
        overrideDate: String?
    ): Shift {
        val nextJobId = patch.jobId ?: shift.jobId
        val nextRate = patch.hourlyRateSnapshot ?: shift.hourlyRateSnapshot
        val nextStart = patch.timeRange?.first ?: shift.startMinuteOfDay
        val nextEnd = patch.timeRange?.second ?: shift.endMinuteOfDay
        val nextMultiplier = patch.multiplier ?: shift.multiplier
        val nextBonus = patch.bonusAmount ?: shift.bonusAmount
        val nextNote = patch.note ?: shift.note
        val nextAlarm = if (patch.alarmChanged) patch.alarmMinuteOfDay else shift.alarmMinuteOfDay

        return shift.copy(
            jobId = nextJobId,
            date = overrideDate ?: shift.date,
            startMinuteOfDay = nextStart,
            endMinuteOfDay = nextEnd,
            hourlyRateSnapshot = nextRate,
            multiplier = nextMultiplier,
            bonusAmount = nextBonus,
            note = nextNote,
            alarmMinuteOfDay = nextAlarm
        )
    }
}

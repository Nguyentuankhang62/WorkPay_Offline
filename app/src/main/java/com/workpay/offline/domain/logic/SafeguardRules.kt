package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.ShiftConflict

/**
 * Các hàm kiểm tra an toàn cho luồng xóa Job, tách mốc 24:00 (1440 phút), chặn race-condition lưu ca đơn
 * và làm mới ngày hiện tại khi qua mốc nửa đêm.
 */
object SafeguardRules {

    data class EndMinuteSplit(
        val endsNextDay: Boolean,
        val endClockMinute: Int
    ) {
        val effectiveEndMinute: Int
            get() = if (endsNextDay) 1440 + endClockMinute else endClockMinute
    }

    fun canHardDeleteJob(
        jobId: Long,
        shiftCount: Int,
        adjustmentCount: Int,
        activeShift: ActiveShiftState?
    ): Boolean {
        if (activeShift?.jobId == jobId) return false
        return shiftCount == 0 && adjustmentCount == 0
    }

    /**
     * Bảo toàn mốc 1440 (24:00 = 00:00 +1 ngày) không bị cắt hụt xuống 1439 (23:59).
     */
    fun splitEndMinuteForEditor(initialEndMinute: Int): EndMinuteSplit {
        return if (initialEndMinute >= 1440) {
            EndMinuteSplit(
                endsNextDay = true,
                endClockMinute = (initialEndMinute - 1440).coerceIn(0, 1439)
            )
        } else {
            EndMinuteSplit(
                endsNextDay = false,
                endClockMinute = initialEndMinute.coerceIn(0, 1439)
            )
        }
    }

    fun canPersistSingleShift(
        conflicts: List<ShiftConflict>,
        allowPlannedOverride: Boolean = false
    ): Boolean {
        return if (allowPlannedOverride) {
            TimeTrackerMath.filterBlockingClockOutConflicts(conflicts).isEmpty()
        } else {
            conflicts.isEmpty()
        }
    }

    fun resolveObservedToday(previousSubscribedDate: String, currentSystemDate: String): String {
        return if (currentSystemDate != previousSubscribedDate) currentSystemDate else previousSubscribedDate
    }
}

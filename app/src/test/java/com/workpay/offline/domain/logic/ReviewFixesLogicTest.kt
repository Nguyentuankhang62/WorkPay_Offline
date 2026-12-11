package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewFixesLogicTest {

    @Test
    fun resolveClockOutTargetShiftId_upgradesLinkedOrMatchingSameJobPlannedShift() {
        val plannedMorning = Shift(
            id = 42L,
            jobId = 1L,
            date = "2026-12-11",
            startMinuteOfDay = 8 * 60,
            endMinuteOfDay = 12 * 60,
            hourlyRateSnapshot = 25_000L,
            status = ShiftStatus.PLANNED
        )
        // Trường hợp 1: Bấm "Vào ca" trực tiếp từ thẻ ca dự kiến (linkedPlannedShiftId = 42L)
        assertEquals(
            42L,
            TimeTrackerMath.resolveClockOutTargetShiftId(
                jobId = 1L,
                candidateDate = "2026-12-11",
                startMinuteOfDay = 8 * 60 + 5,
                endMinuteOfDay = 12 * 60 + 10,
                nearbyShifts = listOf(plannedMorning),
                linkedPlannedShiftId = 42L
            )
        )

        // Trường hợp 2: Bấm nút lớn "BẮT ĐẦU CA LÀM" (linkedPlannedShiftId = null) trùng khung ca PLANNED của chính Job đó -> tự khớp id=42L để nâng cấp thành COMPLETED
        assertEquals(
            42L,
            TimeTrackerMath.resolveClockOutTargetShiftId(
                jobId = 1L,
                candidateDate = "2026-12-11",
                startMinuteOfDay = 8 * 60 + 2,
                endMinuteOfDay = 12 * 60 + 15,
                nearbyShifts = listOf(plannedMorning),
                linkedPlannedShiftId = null
            )
        )
    }

    @Test
    fun filterBlockingClockOutConflicts_allowsOverridingPlannedBlocks_blocksCompletedDuplicates() {
        val plannedHangoutConflict = ShiftConflict(
            conflictingShift = Shift(
                id = 50L, jobId = 2L, date = "2026-12-11",
                startMinuteOfDay = 18 * 60, endMinuteOfDay = 21 * 60,
                hourlyRateSnapshot = 0L, status = ShiftStatus.PLANNED
            ),
            conflictingJobName = "Đi chơi tối",
            candidateDate = "2026-12-11"
        )
        val completedShiftConflict = ShiftConflict(
            conflictingShift = Shift(
                id = 51L, jobId = 1L, date = "2026-12-11",
                startMinuteOfDay = 14 * 60, endMinuteOfDay = 18 * 60,
                hourlyRateSnapshot = 25_000L, status = ShiftStatus.COMPLETED
            ),
            conflictingJobName = "Phục vụ Cafe",
            candidateDate = "2026-12-11"
        )

        // Khi tan ca thực tế lấn vào lịch dự kiến PLANNED -> cảnh báo nhưng KHÔNG khóa nút Chốt công
        assertTrue(TimeTrackerMath.filterBlockingClockOutConflicts(listOf(plannedHangoutConflict)).isEmpty())
        // Nhưng nếu đè lên một ca COMPLETED đã chốt tiền rồi -> giữ chặn để không tính lương 2 lần
        assertEquals(
            1,
            TimeTrackerMath.filterBlockingClockOutConflicts(
                listOf(plannedHangoutConflict, completedShiftConflict)
            ).size
        )
    }

    @Test
    fun canHardDeleteJob_blocksDeletingJobCurrentlyRunningActiveTimer() {
        val runningTimer = ActiveShiftState(jobId = 7L, startEpochMillis = 1_765_000_000_000L)
        assertFalse(
            SafeguardRules.canHardDeleteJob(
                jobId = 7L,
                shiftCount = 0,
                adjustmentCount = 0,
                activeShift = runningTimer
            )
        )
        assertTrue(
            SafeguardRules.canHardDeleteJob(
                jobId = 8L,
                shiftCount = 0,
                adjustmentCount = 0,
                activeShift = runningTimer
            )
        )
    }

    @Test
    fun splitEndMinuteForEditor_preservesExactMidnight1440WithoutTruncatingTo1439() {
        val split1440 = SafeguardRules.splitEndMinuteForEditor(1440)
        assertTrue(split1440.endsNextDay)
        assertEquals(0, split1440.endClockMinute)
        assertEquals(1440, split1440.effectiveEndMinute)

        val splitSameDay = SafeguardRules.splitEndMinuteForEditor(21 * 60)
        assertFalse(splitSameDay.endsNextDay)
        assertEquals(21 * 60, splitSameDay.endClockMinute)
        assertEquals(21 * 60, splitSameDay.effectiveEndMinute)
    }

    @Test
    fun canPersistSingleShift_blocksConflictingSaveAtViewModelGate_andDateRolloverAdvances() {
        val conflict = ShiftConflict(
            conflictingShift = Shift(
                id = 99L, jobId = 1L, date = "2026-12-11",
                startMinuteOfDay = 480, endMinuteOfDay = 720,
                hourlyRateSnapshot = 25_000L, status = ShiftStatus.PLANNED
            ),
            conflictingJobName = "Cafe",
            candidateDate = "2026-12-11"
        )
        assertFalse(SafeguardRules.canPersistSingleShift(listOf(conflict), allowPlannedOverride = false))
        assertTrue(SafeguardRules.canPersistSingleShift(listOf(conflict), allowPlannedOverride = true))
        assertEquals("2026-12-12", SafeguardRules.resolveObservedToday("2026-12-11", "2026-12-12"))
    }
}

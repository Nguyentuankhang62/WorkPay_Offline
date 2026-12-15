package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringShiftMatcherTest {

    private val studyJob = Job(id = 2L, name = "Lịch học T4", hourlyRate = 0L, colorHex = "#334155", isPaid = false)
    private val cafeJob = Job(id = 1L, name = "Cafe", hourlyRate = 25_000L, colorHex = "#0A6B4C", isPaid = true)
    private val jobsById = mapOf(1L to cafeJob, 2L to studyJob)

    @Test
    fun findMatchingFuturePlannedShifts_excludesPastCompletedSameIdAndDifferentSlots() {
        val original = Shift(
            id = 10L, jobId = 2L, date = "2026-12-16",
            startMinuteOfDay = 420, endMinuteOfDay = 660,
            hourlyRateSnapshot = 0L, status = ShiftStatus.PLANNED, alarmMinuteOfDay = 360
        )
        val candidates = listOf(
            original,
            original.copy(id = 9L, date = "2026-12-09"),
            original.copy(id = 11L, date = "2026-12-23", status = ShiftStatus.COMPLETED),
            original.copy(id = 12L, date = "2026-12-23", note = "Mang laptop"),
            original.copy(id = 13L, date = "2026-12-25"),
            original.copy(id = 14L, date = "2026-12-30", endMinuteOfDay = 720)
        )

        val matched = RecurringShiftMatcher.findMatchingFuturePlannedShifts(
            originalShift = original,
            candidateShifts = candidates,
            todayDate = "2026-12-15"
        )

        assertEquals(listOf(12L, 13L), matched.map { it.shift.id })
        assertEquals(listOf(true, false), matched.map { it.sameDayOfWeekAsOriginal })
    }

    @Test
    fun computeEditPatch_andApplySyncBatch_onlyOverwritesChangedFields_andSkipsConflictingDates() {
        val original = Shift(
            id = 10L, jobId = 2L, date = "2026-12-16",
            startMinuteOfDay = 420, endMinuteOfDay = 660,
            hourlyRateSnapshot = 0L, status = ShiftStatus.PLANNED,
            note = "", alarmMinuteOfDay = 360
        )
        val nextWed = original.copy(id = 12L, date = "2026-12-23", note = "Thuyết trình nhóm")

        val alarmOnlyPatch = RecurringShiftMatcher.computeEditPatch(
            originalShift = original,
            editedJobId = 2L,
            editedRateSnapshot = 0L,
            editedStartMinute = 420,
            editedEndMinute = 660,
            editedMultiplier = 1.0,
            editedBonusAmount = 0L,
            editedNote = "",
            editedAlarmMinuteOfDay = 330
        )
        assertTrue(alarmOnlyPatch.hasAnyChange)

        val res1 = RecurringShiftMatcher.applySyncBatch(
            originalShift = original,
            editedDate = "2026-12-17",
            patch = alarmOnlyPatch,
            selectedTargets = listOf(nextWed),
            nearbyExistingShifts = listOf(original, nextWed),
            jobsById = jobsById
        )
        assertEquals("2026-12-17", res1.primaryShift.date)
        assertEquals("2026-12-23", res1.updatedTargets.single().date)
        assertEquals(330, res1.updatedTargets.single().alarmMinuteOfDay)
        assertEquals("Thuyết trình nhóm", res1.updatedTargets.single().note)

        val wed2Conflict = Shift(
            id = 99L, jobId = 1L, date = "2026-12-30",
            startMinuteOfDay = 660, endMinuteOfDay = 840,
            hourlyRateSnapshot = 25_000L, status = ShiftStatus.PLANNED
        )
        val wed2Target = original.copy(id = 15L, date = "2026-12-30")
        val timeAndAlarmOffPatch = RecurringShiftMatcher.computeEditPatch(
            originalShift = original,
            editedJobId = 2L,
            editedRateSnapshot = 0L,
            editedStartMinute = 420,
            editedEndMinute = 720,
            editedMultiplier = 1.0,
            editedBonusAmount = 0L,
            editedNote = "",
            editedAlarmMinuteOfDay = null
        )
        val res2 = RecurringShiftMatcher.applySyncBatch(
            originalShift = original,
            editedDate = "2026-12-16",
            patch = timeAndAlarmOffPatch,
            selectedTargets = listOf(nextWed, wed2Target),
            nearbyExistingShifts = listOf(original, nextWed, wed2Target, wed2Conflict),
            jobsById = jobsById
        )
        assertEquals(listOf(12L), res2.updatedTargets.map { it.id })
        assertNull(res2.updatedTargets.single().alarmMinuteOfDay)
        assertEquals(listOf("2026-12-30"), res2.skippedConflictDates)
    }

    @Test
    fun computeEditPatch_noOpEditReportsHasAnyChangeFalse() {
        val original = Shift(
            id = 10L, jobId = 1L, date = "2026-12-16",
            startMinuteOfDay = 420, endMinuteOfDay = 660,
            hourlyRateSnapshot = 25_000L, multiplier = 1.5, bonusAmount = 10_000L,
            status = ShiftStatus.PLANNED, note = "Ca sáng", alarmMinuteOfDay = 375
        )
        val patch = RecurringShiftMatcher.computeEditPatch(
            originalShift = original,
            editedJobId = 1L,
            editedRateSnapshot = 25_000L,
            editedStartMinute = 420,
            editedEndMinute = 660,
            editedMultiplier = 1.5,
            editedBonusAmount = 10_000L,
            editedNote = "Ca sáng",
            editedAlarmMinuteOfDay = 375
        )
        assertFalse(patch.hasAnyChange)
    }

    @Test
    fun formatSyncResultMessage_includesSpecificSkippedConflictDates() {
        val msg = RecurringShiftMatcher.formatSyncResultMessage(
            jobName = "Lịch học T4",
            syncedTotalCount = 3,
            skippedConflictDates = listOf("2026-12-23", "2026-12-30")
        )
        assertTrue(msg.contains("Đã đồng bộ 3 buổi lịch Lịch học T4"))
        assertTrue(msg.contains("23/12"))
        assertTrue(msg.contains("30/12"))
    }
}

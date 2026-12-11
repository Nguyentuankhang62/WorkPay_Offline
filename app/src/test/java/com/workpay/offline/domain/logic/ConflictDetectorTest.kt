package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class ConflictDetectorTest {

    private val jobs = mapOf(
        1L to Job(id = 1L, name = "Phục vụ Cafe", hourlyRate = 25_000L, colorHex = "#0B6E4F", isPaid = true),
        2L to Job(id = 2L, name = "Lịch học ĐH", hourlyRate = 0L, colorHex = "#1D4ED8", isPaid = false),
        3L to Job(id = 3L, name = "Đi chơi tối", hourlyRate = 0L, colorHex = "#9333EA", isPaid = false)
    )

    @Test
    fun findConflicts_detectsSameDayOverlap_andAllowsTouchingBoundaries() {
        val studyShift = Shift(
            id = 10L, jobId = 2L, date = "2026-12-14",
            startMinuteOfDay = 7 * 60 + 30, // 07:30
            endMinuteOfDay = 11 * 60 + 30,  // 11:30
            hourlyRateSnapshot = 0L,
            status = ShiftStatus.PLANNED
        )

        // Ca mới 11:00 - 15:00 đè lên 30 phút cuối của lịch học (11:00 < 11:30 && 15:00 > 07:30)
        val conflicts = ConflictDetector.findConflicts(
            candidateDate = "2026-12-14",
            newStartMinute = 11 * 60,
            newEndMinute = 15 * 60,
            nearbyShifts = listOf(studyShift),
            jobsById = jobs
        )
        assertEquals(1, conflicts.size)
        assertEquals("Lịch học ĐH", conflicts.single().conflictingJobName)

        // Ca mới 11:30 - 16:00 nối tiếp sát biên -> KHÔNG trùng lịch
        val touching = ConflictDetector.findConflicts(
            candidateDate = "2026-12-14",
            newStartMinute = 11 * 60 + 30,
            newEndMinute = 16 * 60,
            nearbyShifts = listOf(studyShift),
            jobsById = jobs
        )
        assertTrue(touching.isEmpty())

        // Khi sửa chính ca id=10L -> bỏ qua chính nó
        val selfEdit = ConflictDetector.findConflicts(
            candidateDate = "2026-12-14",
            newStartMinute = 8 * 60,
            newEndMinute = 11 * 60,
            nearbyShifts = listOf(studyShift),
            jobsById = jobs,
            excludeShiftId = 10L
        )
        assertTrue(selfEdit.isEmpty())
    }

    @Test
    fun findConflicts_detectsOvernightOverlapAcrossMonthBoundary_bothDirections() {
        // Đêm 30/11 đi chơi từ 21:00 tới 01:30 sáng 01/12 (1260..1530)
        val prevNightHangout = Shift(
            id = 20L, jobId = 3L, date = "2026-11-30",
            startMinuteOfDay = 21 * 60,
            endMinuteOfDay = 24 * 60 + 90, // 1530 = 01:30 (+1)
            hourlyRateSnapshot = 0L,
            status = ShiftStatus.PLANNED
        )

        // Sáng sớm 01/12 thêm ca 01:00 - 06:00 -> phải báo trùng với lịch đi chơi từ đêm 30/11 tràn sang
        val morningConflicts = ConflictDetector.findConflicts(
            candidateDate = "2026-12-01",
            newStartMinute = 60,
            newEndMinute = 6 * 60,
            nearbyShifts = listOf(prevNightHangout),
            jobsById = jobs
        )
        assertEquals(1, morningConflicts.size)
        assertEquals("Đi chơi tối", morningConflicts.single().conflictingJobName)

        // Ngược lại: sáng 02/12 đã có ca Cafe 06:00 - 10:00; tối 01/12 tạo lịch lấn sang 06:30 sáng 02/12 (1440+390=1830) -> phải báo trùng
        val nextMorningCafe = Shift(
            id = 21L, jobId = 1L, date = "2026-12-02",
            startMinuteOfDay = 6 * 60,
            endMinuteOfDay = 10 * 60,
            hourlyRateSnapshot = 25_000L,
            status = ShiftStatus.PLANNED
        )
        val reverseConflicts = ConflictDetector.findConflicts(
            candidateDate = "2026-12-01",
            newStartMinute = 22 * 60,
            newEndMinute = 24 * 60 + 6 * 60 + 30,
            nearbyShifts = listOf(nextMorningCafe),
            jobsById = jobs
        )
        assertEquals(1, reverseConflicts.size)
        assertEquals("Phục vụ Cafe", reverseConflicts.single().conflictingJobName)
    }

    @Test
    fun generateWeeklyDates_producesOrderedDatesForSelectedWeekdays() {
        val anchor = LocalDate.of(2026, 12, 7) // Thứ Hai
        val dates = ConflictDetector.generateWeeklyDates(
            anchorDate = anchor,
            selectedDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            weeksCount = 2
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 7),
                LocalDate.of(2026, 12, 9),
                LocalDate.of(2026, 12, 11),
                LocalDate.of(2026, 12, 14),
                LocalDate.of(2026, 12, 16),
                LocalDate.of(2026, 12, 18)
            ),
            dates
        )
    }
}

package com.workpay.offline.ui.schedule

import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class CalendarGridMathTest {

    @Test
    fun weekDaysAround_returnsMondayToSundayContainingTargetDate() {
        // Thứ Sáu 2026-12-11 nằm trong tuần T2 07/12 .. CN 13/12
        val days = CalendarGridMath.weekDaysForDate(LocalDate.of(2026, 12, 11))
        assertEquals(7, days.size)
        assertEquals(LocalDate.of(2026, 12, 7), days.first())
        assertEquals(DayOfWeek.MONDAY, days.first().dayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 13), days.last())
        assertEquals(DayOfWeek.SUNDAY, days.last().dayOfWeek)
    }

    @Test
    fun monthCells_padsLeadingAndTrailingNullsToMultipleOf7StartingMonday() {
        // Tháng 12/2026: ngày 01/12 là Thứ Ba -> ô đầu tiên (Thứ Hai) phải là null, tổng số ô chia hết cho 7
        val cells = CalendarGridMath.monthGridCells(YearMonth.of(2026, 12))
        assertEquals(0, cells.size % 7)
        assertNull(cells[0])
        assertEquals(LocalDate.of(2026, 12, 1), cells[1])
        assertEquals(LocalDate.of(2026, 12, 31), cells.filterNotNull().last())
    }

    @Test
    fun formatCompactShiftLabel_shortensNamesAndFormatsExactAndRoundHours() {
        assertEquals("Cafe 7-14", CalendarGridMath.formatCompactShiftLabel("Cafe", 420, 840))
        assertEquals("Koi 6:30-9", CalendarGridMath.formatCompactShiftLabel("Koi chiều", 390, 540))
        assertEquals("Gia sư 22-1:30", CalendarGridMath.formatCompactShiftLabel("Gia sư", 1320, 1530))
        assertEquals("Làm 18-24", CalendarGridMath.formatCompactShiftLabel("", 1080, 1440))
    }

    @Test
    fun summarizeDayCellShifts_sortsAndCapsVisibleShiftsWithOverflowCount() {
        val s1 = Shift(1L, 1L, "2026-12-13", 840, 1080, 25_000L, status = ShiftStatus.PLANNED)
        val s2 = Shift(2L, 1L, "2026-12-13", 360, 660, 25_000L, status = ShiftStatus.COMPLETED)
        val s3 = Shift(3L, 2L, "2026-12-13", 1140, 1260, 0L, status = ShiftStatus.PLANNED)

        val empty = CalendarGridMath.summarizeDayCellShifts(emptyList())
        assertEquals(0, empty.visibleShifts.size)
        assertEquals(0, empty.overflowCount)

        val two = CalendarGridMath.summarizeDayCellShifts(listOf(s1, s2))
        assertEquals(listOf(s2, s1), two.visibleShifts)
        assertEquals(0, two.overflowCount)

        val three = CalendarGridMath.summarizeDayCellShifts(listOf(s1, s2, s3), maxVisible = 2)
        assertEquals(listOf(s2, s1), three.visibleShifts)
        assertEquals(1, three.overflowCount)
    }
}

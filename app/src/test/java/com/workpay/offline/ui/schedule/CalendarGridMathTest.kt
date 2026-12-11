package com.workpay.offline.ui.schedule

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
}

package com.workpay.offline.ui.schedule

import java.time.LocalDate
import java.time.YearMonth

/**
 * Tính toán danh sách 7 ngày trong tuần (T2..CN) và ma trận ô lịch tháng căn đầu tuần từ Thứ Hai.
 */
object CalendarGridMath {

    fun weekDaysForDate(date: LocalDate): List<LocalDate> {
        val monday = date.minusDays((date.dayOfWeek.value - 1).toLong())
        return (0L..6L).map { monday.plusDays(it) }
    }

    fun monthGridCells(yearMonth: YearMonth): List<LocalDate?> {
        val firstDay = yearMonth.atDay(1)
        val leadingBlanks = firstDay.dayOfWeek.value - 1 // T2 = 0, CN = 6
        val totalDays = yearMonth.lengthOfMonth()

        val cells = ArrayList<LocalDate?>(leadingBlanks + totalDays + 6)
        repeat(leadingBlanks) { cells.add(null) }
        for (day in 1..totalDays) {
            cells.add(yearMonth.atDay(day))
        }
        while (cells.size % 7 != 0) {
            cells.add(null)
        }
        return cells
    }
}

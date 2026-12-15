package com.workpay.offline.domain.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScheduleOcrParserTest {

    @Test
    fun parseScheduleBlocks_cafeMultiStaffWorkingTable_extractsColumnsAndGroupsByStaffRow() {
        // Mô phỏng ảnh 1: WORKING TIME TABLE Tháng 12 với 2 hàng Khang và Hế Mì, 7 cột Mon..Sun
        val blocks = listOf(
            OcrTextBlock("WORKING TIME TABLE Tháng 12", 260f, 30f, 820f, 70f),
            // Tiêu đề cột Mon..Sun kèm ngày viết tay lộn xộn / thiếu ở cuối
            OcrTextBlock("Mon", 250f, 100f, 330f, 130f),
            OcrTextBlock("(14/12)", 245f, 132f, 335f, 155f),
            OcrTextBlock("Tue", 360f, 100f, 440f, 130f),
            OcrTextBlock("(15/12)", 355f, 132f, 445f, 155f),
            OcrTextBlock("Wed", 470f, 100f, 550f, 130f),
            OcrTextBlock("Thur", 580f, 100f, 660f, 130f),
            OcrTextBlock("Fri", 690f, 100f, 770f, 130f),
            OcrTextBlock("Sat", 800f, 100f, 880f, 130f),
            OcrTextBlock("Sun", 910f, 100f, 990f, 130f),
            // Hàng 1: Khang
            OcrTextBlock("CA SÁNG", 40f, 200f, 110f, 260f),
            OcrTextBlock("Khang", 125f, 195f, 210f, 225f),
            OcrTextBlock("14h-21h", 240f, 195f, 340f, 225f),
            OcrTextBlock("14h-21h", 350f, 195f, 450f, 225f),
            OcrTextBlock("17h-21h", 460f, 195f, 560f, 225f),
            OcrTextBlock("14h-21h", 570f, 195f, 670f, 225f),
            OcrTextBlock("15h30-21h", 680f, 195f, 780f, 225f),
            OcrTextBlock("14h-21h", 790f, 195f, 890f, 225f),
            OcrTextBlock("7h-14h", 900f, 195f, 1000f, 225f),
            // Hàng 2: Hế Mì
            OcrTextBlock("Hế Mì", 125f, 275f, 210f, 305f),
            OcrTextBlock("7h-14h", 240f, 275f, 340f, 305f),
            OcrTextBlock("7h-14h", 350f, 275f, 450f, 305f),
            OcrTextBlock("7h-17h", 460f, 275f, 560f, 305f),
            OcrTextBlock("7h-14h", 570f, 275f, 670f, 305f),
            OcrTextBlock("7h-15h30", 680f, 275f, 780f, 305f),
            OcrTextBlock("7h-14h", 790f, 275f, 890f, 305f),
            OcrTextBlock("14h-21h", 900f, 275f, 1000f, 305f),
            // Ghi chú phạt dưới cùng không được nhận nhầm thành ca
            OcrTextBlock("SẼ LẬP BIÊN BẢN PHẠT 50K/NGƯỜI", 100f, 420f, 900f, 450f)
        )

        val result = ScheduleOcrParser.parseScheduleBlocks(
            blocks = blocks,
            anchorWeekMonday = LocalDate.of(2026, 12, 14)
        )

        assertTrue(result.usedGridColumns)
        assertFalse(result.looksLikeSchoolSchedule)
        assertEquals(listOf("Khang", "Hế Mì"), result.detectedRowLabels)
        assertEquals(14, result.shifts.size)

        val khangShifts = result.shifts.filter { it.rowLabel == "Khang" }
        assertEquals(7, khangShifts.size)
        assertEquals(LocalDate.of(2026, 12, 18), khangShifts[4].date)
        assertEquals(15 * 60 + 30, khangShifts[4].startMinuteOfDay)
        assertEquals(21 * 60, khangShifts[4].endMinuteOfDay)
        assertEquals(LocalDate.of(2026, 12, 20), khangShifts[6].date)
        assertEquals(7 * 60, khangShifts[6].startMinuteOfDay)
        assertEquals(14 * 60, khangShifts[6].endMinuteOfDay)
    }

    @Test
    fun parseScheduleBlocks_universityTimetableGrid_extractsExactDatesSubjectsAndRooms() {
        // Mô phỏng ảnh 2: Thời khóa biểu lưới web có Thứ 2 14/12/2026 .. Chủ nhật 20/12/2026
        val blocks = listOf(
            OcrTextBlock("Thứ 2", 140f, 40f, 220f, 65f),
            OcrTextBlock("14/12/2026", 130f, 66f, 230f, 88f),
            OcrTextBlock("Thứ 3", 280f, 40f, 360f, 65f),
            OcrTextBlock("15/12/2026", 270f, 66f, 370f, 88f),
            OcrTextBlock("Thứ 4", 420f, 40f, 500f, 65f),
            OcrTextBlock("16/12/2026", 410f, 66f, 510f, 88f),
            OcrTextBlock("Thứ 6", 700f, 40f, 780f, 65f),
            OcrTextBlock("18/12/2026", 690f, 66f, 790f, 88f),
            OcrTextBlock("Chủ nhật", 960f, 40f, 1050f, 65f),
            OcrTextBlock("20/12/2026", 955f, 66f, 1055f, 88f),

            // Cột trái
            OcrTextBlock("Sáng", 20f, 140f, 80f, 165f),
            OcrTextBlock("Ca 1", 85f, 140f, 125f, 165f),
            OcrTextBlock("Chiều", 20f, 340f, 80f, 365f),
            OcrTextBlock("Ca 3", 85f, 340f, 125f, 365f),

            // Thẻ môn Thứ 3 Ca 1
            OcrTextBlock("Quản trị dự án CNTT", 265f, 120f, 395f, 142f),
            OcrTextBlock("012012301508", 265f, 145f, 360f, 162f),
            OcrTextBlock("Tiết: 1 - 3", 265f, 165f, 350f, 182f),
            OcrTextBlock("06:45 - 09:15", 265f, 185f, 375f, 205f),
            OcrTextBlock("Phòng: B302 - CS1", 265f, 208f, 395f, 228f),
            OcrTextBlock("LMS", 265f, 232f, 310f, 248f),

            // Thẻ môn Thứ 4 Ca 1
            OcrTextBlock("Lập trình Web", 405f, 120f, 535f, 142f),
            OcrTextBlock("012012103108", 405f, 145f, 500f, 162f),
            OcrTextBlock("Tiết: 1 - 3", 405f, 165f, 490f, 182f),
            OcrTextBlock("06:45 - 09:15", 405f, 185f, 515f, 205f),
            OcrTextBlock("Phòng: B304 - CS1", 405f, 208f, 535f, 228f),

            // Thẻ môn Thứ 6 Ca 3
            OcrTextBlock("An ninh mạng", 685f, 320f, 815f, 342f),
            OcrTextBlock("012012303807", 685f, 345f, 780f, 362f),
            OcrTextBlock("Tiết: 7 - 9", 685f, 365f, 770f, 382f),
            OcrTextBlock("12:10 - 14:40", 685f, 385f, 795f, 405f),
            OcrTextBlock("Phòng: C208 - CS1", 685f, 408f, 815f, 428f)
        )

        // Cho anchor khác hẳn tuần ảnh để kiểm chứng ưu tiên dùng ngày dd/MM/yyyy đọc được từ tiêu đề cột
        val result = ScheduleOcrParser.parseScheduleBlocks(
            blocks = blocks,
            anchorWeekMonday = LocalDate.of(2026, 12, 7)
        )

        assertTrue(result.usedGridColumns)
        assertTrue(result.looksLikeSchoolSchedule)
        assertEquals(3, result.shifts.size)

        val first = result.shifts[0]
        assertEquals(LocalDate.of(2026, 12, 15), first.date)
        assertEquals(6 * 60 + 45, first.startMinuteOfDay)
        assertEquals(9 * 60 + 15, first.endMinuteOfDay)
        assertTrue(first.suggestedNote.contains("Quản trị dự án CNTT"))
        assertTrue(first.suggestedNote.contains("B302"))
        assertFalse(first.suggestedNote.contains("012012301508"))

        val third = result.shifts[2]
        assertEquals(LocalDate.of(2026, 12, 18), third.date)
        assertEquals(12 * 60 + 10, third.startMinuteOfDay)
        assertEquals(14 * 60 + 40, third.endMinuteOfDay)
        assertTrue(third.suggestedNote.contains("An ninh mạng"))
        assertTrue(third.suggestedNote.contains("C208"))
    }

    @Test
    fun parseScheduleBlocks_linearTextFallback_andOcrDigitQuirks() {
        val blocks = listOf(
            OcrTextBlock("Lịch làm tuần mới", 40f, 20f, 300f, 50f),
            OcrTextBlock("Thứ 4 (16/12): Cafe sáng 07:00 - 11:30", 40f, 80f, 500f, 110f),
            OcrTextBlock("T5: l4h30 - 2lh00 trực quầy", 40f, 130f, 500f, 160f)
        )

        val result = ScheduleOcrParser.parseScheduleBlocks(
            blocks = blocks,
            anchorWeekMonday = LocalDate.of(2026, 12, 14)
        )

        assertFalse(result.usedGridColumns)
        assertEquals(2, result.shifts.size)
        assertEquals(LocalDate.of(2026, 12, 16), result.shifts[0].date)
        assertEquals(7 * 60, result.shifts[0].startMinuteOfDay)
        assertEquals(11 * 60 + 30, result.shifts[0].endMinuteOfDay)

        assertEquals(LocalDate.of(2026, 12, 17), result.shifts[1].date)
        assertEquals(14 * 60 + 30, result.shifts[1].startMinuteOfDay)
        assertEquals(21 * 60, result.shifts[1].endMinuteOfDay)
    }

    @Test
    fun parseScheduleBlocks_compactRowsPreferClosestVerticalStaffLabel_andExcludeTimeStringsFromLabels() {
        // Hàng sát nhau (khoảng cách ~36px, cao 30px): "Nguyễn Khang" dài sang phải hơn "Hế Mì",
        // nằm gần mép dung sai của hàng 2 -> phải chọn đúng "Hế Mì" cho hàng 2 thay vì "Nguyễn Khang"
        val blocks = listOf(
            OcrTextBlock("Mon", 260f, 40f, 340f, 70f),
            OcrTextBlock("Tue", 380f, 40f, 460f, 70f),
            OcrTextBlock("Nguyễn Khang", 90f, 100f, 220f, 130f),
            OcrTextBlock("14h-21h", 260f, 100f, 340f, 130f),
            OcrTextBlock("Hế Mì", 110f, 138f, 185f, 168f),
            OcrTextBlock("7h-14h", 260f, 138f, 340f, 168f),
            // Chuỗi giờ lỡ nằm bên trái lưới không được nhận làm tên nhân viên
            OcrTextBlock("07:00-11:00", 100f, 190f, 210f, 220f),
            OcrTextBlock("14h-18h", 260f, 190f, 340f, 220f)
        )

        val result = ScheduleOcrParser.parseScheduleBlocks(blocks, LocalDate.of(2026, 12, 14))
        assertEquals(3, result.shifts.size)
        val row2Shift = result.shifts.first { it.startMinuteOfDay == 7 * 60 }
        assertEquals("Hế Mì", row2Shift.rowLabel)
        val row3Shift = result.shifts.first { it.startMinuteOfDay == 14 * 60 && it.endMinuteOfDay == 18 * 60 }
        assertEquals(null, row3Shift.rowLabel)
    }

    @Test
    fun parseScheduleBlocks_tightTopSchoolCardIgnoresColumnHeaderDateWhenExtractingSubjectNote() {
        // Bảng thời khóa biểu khít chiều dọc: ngày 15/12/2026 nằm sát trên tên môn "Kỹ thuật phần mềm"
        val blocks = listOf(
            OcrTextBlock("Thứ 2", 140f, 20f, 220f, 45f),
            OcrTextBlock("14/12/2026", 130f, 46f, 230f, 68f),
            OcrTextBlock("Thứ 3", 280f, 20f, 360f, 45f),
            OcrTextBlock("15/12/2026", 270f, 46f, 370f, 68f),

            OcrTextBlock("Kỹ thuật phần mềm", 265f, 74f, 395f, 96f),
            OcrTextBlock("Tiết: 1 - 3", 265f, 98f, 350f, 114f),
            OcrTextBlock("06:45 - 09:15", 265f, 116f, 375f, 136f),
            OcrTextBlock("Phòng: A102", 265f, 138f, 375f, 158f)
        )

        val result = ScheduleOcrParser.parseScheduleBlocks(blocks, LocalDate.of(2026, 12, 7))
        assertEquals(1, result.shifts.size)
        val shift = result.shifts.single()
        assertEquals(LocalDate.of(2026, 12, 15), shift.date)
        assertTrue("Note was: ${shift.suggestedNote}", shift.suggestedNote.contains("Kỹ thuật phần mềm"))
        assertFalse("Date leaked into note: ${shift.suggestedNote}", shift.suggestedNote.contains("15/12/2026"))
    }
}

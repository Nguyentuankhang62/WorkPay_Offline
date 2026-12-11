package com.workpay.offline.data.backup

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupAndCsvTest {

    @Test
    fun backupSerializer_roundTripPreservesPaidUnpaidOvernightAndNegativeAdjustments() {
        val original = BackupPayload(
            schemaVersion = 1,
            exportedAtEpochMillis = 1_765_450_000_000L,
            jobs = listOf(
                Job(id = 1L, name = "Phục vụ Cafe", hourlyRate = 25_000L, colorHex = "#0B6E4F", isPaid = true, isActive = true),
                Job(id = 2L, name = "Lịch học ĐH", hourlyRate = 0L, colorHex = "#475569", isPaid = false, isActive = true),
                Job(id = 3L, name = "Job cũ đã nghỉ", hourlyRate = 20_000L, colorHex = "#1D4ED8", isPaid = true, isActive = false)
            ),
            shifts = listOf(
                Shift(
                    id = 10L, jobId = 1L, date = "2026-12-05",
                    startMinuteOfDay = 420, endMinuteOfDay = 690,
                    hourlyRateSnapshot = 24_000L, multiplier = 1.5, bonusAmount = 15_000L,
                    status = ShiftStatus.COMPLETED, note = "Ca sáng đông khách"
                ),
                Shift(
                    id = 11L, jobId = 2L, date = "2026-12-06",
                    startMinuteOfDay = 1260, endMinuteOfDay = 1530, // Qua đêm 01:30 (+1)
                    hourlyRateSnapshot = 0L, multiplier = 1.0, bonusAmount = 0L,
                    status = ShiftStatus.PLANNED, note = "Đi chơi cuối tuần"
                )
            ),
            monthlyAdjustments = listOf(
                MonthlyAdjustment(id = 100L, jobId = 1L, yearMonth = "2026-12", title = "Thưởng chuyên cần", amount = 100_000L),
                MonthlyAdjustment(id = 101L, jobId = 1L, yearMonth = "2026-12", title = "Phạt đi trễ", amount = -20_000L)
            )
        )

        val json = BackupSerializer.serialize(original)
        val restored = BackupSerializer.deserialize(json)
        assertEquals(original, restored)
    }

    @Test(expected = IllegalArgumentException::class)
    fun backupSerializer_rejectsOrphanShiftJobId() {
        val badPayload = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMillis": 1000,
              "jobs": [{"id": 1, "name": "Cafe", "hourlyRate": 25000, "colorHex": "#0B6E4F", "isPaid": true, "isActive": true}],
              "shifts": [{"id": 1, "jobId": 999, "date": "2026-12-01", "startMinuteOfDay": 480, "endMinuteOfDay": 720, "hourlyRateSnapshot": 25000, "multiplier": 1.0, "bonusAmount": 0, "status": "COMPLETED", "note": ""}],
              "monthlyAdjustments": []
            }
        """.trimIndent()
        BackupSerializer.deserialize(badPayload)
    }

    @Test
    fun csvExporter_prependsUtf8Bom_escapesSpecialCharsAndNeutralizesFormulaInjection() {
        val jobs = listOf(
            Job(id = 1L, name = "Phục vụ, \"Cafe\"", hourlyRate = 25_000L, colorHex = "#0B6E4F", isPaid = true),
            Job(id = 2L, name = "Lịch học", hourlyRate = 0L, colorHex = "#475569", isPaid = false)
        )
        val shifts = listOf(
            Shift(
                id = 1L, jobId = 1L, date = "2026-12-10",
                startMinuteOfDay = 480, endMinuteOfDay = 720,
                hourlyRateSnapshot = 25_000L, multiplier = 1.0, bonusAmount = 10_000L,
                status = ShiftStatus.COMPLETED,
                note = "=SUM(A1:A5), khách \"VIP\"\nTip mặt"
            ),
            Shift(
                id = 2L, jobId = 1L, date = "2026-12-15",
                startMinuteOfDay = 480, endMinuteOfDay = 720,
                hourlyRateSnapshot = 25_000L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.PLANNED,
                note = "Ca chưa làm"
            ),
            Shift(
                id = 3L, jobId = 2L, date = "2026-12-10",
                startMinuteOfDay = 780, endMinuteOfDay = 960,
                hourlyRateSnapshot = 0L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.COMPLETED,
                note = "Lịch học không lương"
            )
        )
        val adjustments = listOf(
            MonthlyAdjustment(id = 1L, jobId = 1L, yearMonth = "2026-12", title = "Phụ cấp gửi xe", amount = 50_000L)
        )

        val csv = CsvExporter.generateMonthlyCsv("2026-12", jobs, shifts, adjustments)

        // 1. Bắt buộc mở đầu bằng UTF-8 BOM để Microsoft Excel hiển thị đúng dấu tiếng Việt
        assertTrue(csv.startsWith("\uFEFF"))
        // 2. Escape dấu ngoặc kép và xuống dòng theo chuẩn RFC-4180 + chặn công thức độc hại '=SUM
        assertTrue(csv.contains("\"Phục vụ, \"\"Cafe\"\"\""))
        assertTrue(csv.contains("\"'=SUM(A1:A5), khách \"\"VIP\"\"\nTip mặt\""))
        // 3. Không xuất ca PLANNED hay lịch học không lương
        assertFalse(csv.contains("Ca chưa làm"))
        assertFalse(csv.contains("Lịch học không lương"))
        // 4. Có tổng thu nhập chuẩn (4h * 25.000 + 10.000 tip + 50.000 phụ cấp = 160000)
        assertTrue(csv.contains("160000"))
    }
}

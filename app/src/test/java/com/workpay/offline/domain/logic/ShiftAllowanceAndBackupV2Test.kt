package com.workpay.offline.domain.logic

import com.workpay.offline.data.backup.BackupPayload
import com.workpay.offline.data.backup.BackupSerializer
import com.workpay.offline.domain.model.Job
import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftAllowanceAndBackupV2Test {

    private val morningAllowanceJob = Job(
        id = 1L,
        name = "Phục vụ Cafe",
        hourlyRate = 25_000L,
        colorHex = "#0B6E4F",
        isPaid = true,
        allowanceAmount = 20_000L,
        allowanceStartMinute = 5 * 60,  // 05:00
        allowanceEndMinute = 12 * 60    // 12:00
    )

    @Test
    fun computeAutoAllowance_matchesMorningStartWindow_ignoresAfternoonAndEvening() {
        // Ca sáng vào lúc 06:00 (kể cả tan ca trễ sang 12:20 vẫn tính theo giờ vào 06:00) -> +20.000đ
        assertEquals(20_000L, ShiftAllowanceMatcher.computeAutoAllowance(morningAllowanceJob, 6 * 60))
        // Ca sáng muộn vào lúc 09:30 -> +20.000đ
        assertEquals(20_000L, ShiftAllowanceMatcher.computeAutoAllowance(morningAllowanceJob, 9 * 60 + 30))
        // Ca chiều bắt đầu đúng mốc biên 12:00 -> KHÔNG cộng phụ cấp sáng
        assertEquals(0L, ShiftAllowanceMatcher.computeAutoAllowance(morningAllowanceJob, 12 * 60))
        // Ca tối 17:00 -> KHÔNG cộng phụ cấp sáng
        assertEquals(0L, ShiftAllowanceMatcher.computeAutoAllowance(morningAllowanceJob, 17 * 60))
    }

    @Test
    fun backupSerializer_roundTripsV2AllowanceFields_andRemainsBackwardCompatibleWithV1Json() {
        val v2Payload = BackupPayload(
            schemaVersion = 2,
            exportedAtEpochMillis = 1_765_500_000_000L,
            jobs = listOf(morningAllowanceJob),
            shifts = emptyList(),
            monthlyAdjustments = emptyList()
        )
        val jsonV2 = BackupSerializer.serialize(v2Payload)
        val restoredV2 = BackupSerializer.deserialize(jsonV2)
        assertEquals(20_000L, restoredV2.jobs.single().allowanceAmount)
        assertEquals(300, restoredV2.jobs.single().allowanceStartMinute)
        assertEquals(720, restoredV2.jobs.single().allowanceEndMinute)

        // Tương thích ngược: Đọc bản sao lưu JSON v1.0 chưa có 3 trường allowance*
        val legacyV1Json = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMillis": 1000,
              "jobs": [{"id": 1, "name": "Gia sư", "hourlyRate": 100000, "colorHex": "#1D4ED8", "isPaid": true, "isActive": true}],
              "shifts": [],
              "monthlyAdjustments": []
            }
        """.trimIndent()
        val restoredV1 = BackupSerializer.deserialize(legacyV1Json)
        assertEquals(0L, restoredV1.jobs.single().allowanceAmount)
        assertEquals(300, restoredV1.jobs.single().allowanceStartMinute)
        assertEquals(720, restoredV1.jobs.single().allowanceEndMinute)
    }
}

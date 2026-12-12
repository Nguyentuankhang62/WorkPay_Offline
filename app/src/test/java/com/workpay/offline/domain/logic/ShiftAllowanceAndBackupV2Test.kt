package com.workpay.offline.domain.logic

import com.workpay.offline.data.backup.BackupPayload
import com.workpay.offline.data.backup.BackupSerializer
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.ShiftTemplate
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

    @Test
    fun resolveEffectiveAllowance_combinesShiftTemplateAndCustomOutsideTemplateShifts() {
        // Nút tự điền "Ca 1 / Sáng: 07:00 - 14:00" không cần nhập lại phụ cấp riêng vẫn tự nhận +20.000đ từ khung sáng của Job
        val ca1Sang = ShiftTemplate(
            id = 1L,
            jobId = 1L,
            name = "Ca 1 / Sáng",
            startMinuteOfDay = 7 * 60,
            endMinuteOfDay = 14 * 60,
            defaultAllowance = 0L
        )
        assertEquals(
            20_000L,
            ShiftAllowanceMatcher.resolveEffectiveAllowance(
                job = morningAllowanceJob,
                startMinuteOfDay = ca1Sang.startMinuteOfDay,
                appliedTemplate = ca1Sang
            )
        )

        // Hoặc ca mẫu có mức phụ cấp đặc biệt riêng (VD: Ca gãy +30.000đ) thì ưu tiên mức của ca mẫu đó
        val caGay = ShiftTemplate(
            id = 2L,
            jobId = 1L,
            name = "Ca gãy đặc biệt",
            startMinuteOfDay = 11 * 60,
            endMinuteOfDay = 19 * 60,
            defaultAllowance = 30_000L
        )
        assertEquals(
            30_000L,
            ShiftAllowanceMatcher.resolveEffectiveAllowance(
                job = morningAllowanceJob,
                startMinuteOfDay = caGay.startMinuteOfDay,
                appliedTemplate = caGay
            )
        )

        // Khi người dùng tự thêm ca lẻ NGOÀI khung ca mẫu (appliedTemplate = null):
        // 08:30 - 13:30 (vẫn là sáng) -> tự nhận +20.000đ; 15:00 - 20:00 (chiều) -> 0đ
        assertEquals(
            20_000L,
            ShiftAllowanceMatcher.resolveEffectiveAllowance(
                job = morningAllowanceJob,
                startMinuteOfDay = 8 * 60 + 30,
                appliedTemplate = null
            )
        )
        assertEquals(
            0L,
            ShiftAllowanceMatcher.resolveEffectiveAllowance(
                job = morningAllowanceJob,
                startMinuteOfDay = 15 * 60,
                appliedTemplate = null
            )
        )
    }
}

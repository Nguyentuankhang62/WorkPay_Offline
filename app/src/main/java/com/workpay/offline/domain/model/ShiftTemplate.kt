package com.workpay.offline.domain.model

/**
 * Mẫu ca cố định gắn với từng Công việc hoặc Lịch học (VD: "Ca 1 / Sáng: 07:00 – 14:00").
 * Bấm 1 chạm sẽ tự điền khung giờ và phụ cấp; người dùng vẫn luôn chỉnh hoặc thêm ca tự do ngoài ca mẫu.
 * - disableAlarm = true: luôn tắt báo thức cho ca mẫu này, kể cả khi Job có cài mặc định.
 * - alarmLeadMinutes != null (khi disableAlarm = false): ghi đè số phút báo trước riêng cho ca mẫu này.
 */
data class ShiftTemplate(
    val id: Long = 0L,
    val jobId: Long,
    val name: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val defaultAllowance: Long = 0L,
    val alarmLeadMinutes: Int? = null,
    val disableAlarm: Boolean = false
)

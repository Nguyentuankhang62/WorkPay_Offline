package com.workpay.offline.domain.model

/**
 * Mẫu ca cố định gắn với từng Công việc hoặc Lịch học (VD: "Ca 1 / Sáng: 07:00 – 14:00").
 * Bấm 1 chạm sẽ tự điền khung giờ và phụ cấp; người dùng vẫn luôn chỉnh hoặc thêm ca tự do ngoài ca mẫu.
 */
data class ShiftTemplate(
    val id: Long = 0L,
    val jobId: Long,
    val name: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val defaultAllowance: Long = 0L
)

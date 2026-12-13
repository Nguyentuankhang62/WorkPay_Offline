package com.workpay.offline.domain.model

/**
 * Mô hình ca làm việc / khung giờ lịch trình.
 * - date: Ngày bắt đầu ca (định dạng YYYY-MM-DD).
 * - startMinuteOfDay: Phút bắt đầu trong ngày (0..1439).
 * - endMinuteOfDay: Phút kết thúc (1..2879; > 1440 biểu diễn ca/lịch vắt sang ngày kế tiếp).
 * - hourlyRateSnapshot: Đơn giá lương (VNĐ/giờ) lưu cứng tại thời điểm làm để bảo toàn lịch sử lương.
 * - alarmMinuteOfDay: Phút báo thức dự kiến (0..1439, null = không bật). Nếu > startMinuteOfDay nghĩa là tối hôm trước.
 */
data class Shift(
    val id: Long = 0L,
    val jobId: Long,
    val date: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val hourlyRateSnapshot: Long,
    val multiplier: Double = 1.0,
    val bonusAmount: Long = 0L,
    val status: ShiftStatus,
    val note: String = "",
    val alarmMinuteOfDay: Int? = null
) {
    val durationMinutes: Int
        get() = (endMinuteOfDay - startMinuteOfDay).coerceAtLeast(0)
}

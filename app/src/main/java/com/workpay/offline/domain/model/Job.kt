package com.workpay.offline.domain.model

/**
 * Mô hình công việc hoặc lịch học & cá nhân.
 * - Khi isPaid = false (Lịch học & cá nhân): chỉ hiển thị trên Xếp lịch & Hôm nay để chống trùng giờ.
 * - allowanceAmount > 0L: tự động điền tiền phụ cấp ca khi giờ bắt đầu nằm trong khung [allowanceStartMinute, allowanceEndMinute).
 * - defaultAlarmLeadMinutes: số phút báo thức mặc định trước giờ vào ca (null = tắt; 0..360 phút).
 */
data class Job(
    val id: Long = 0L,
    val name: String,
    val hourlyRate: Long,
    val colorHex: String,
    val isPaid: Boolean = true,
    val isActive: Boolean = true,
    val allowanceAmount: Long = 0L,
    val allowanceStartMinute: Int = 300, // Mặc định 05:00
    val allowanceEndMinute: Int = 720,   // Mặc định 12:00
    val defaultAlarmLeadMinutes: Int? = null
)

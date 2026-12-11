package com.workpay.offline.domain.model

/**
 * Mô hình công việc hoặc lịch bận cá nhân.
 * Khi isPaid = false (ví dụ: Lịch học, Đi chơi), mục này chỉ dùng để chống trùng lịch trên Tab Xếp lịch
 * và tự động ẩn khỏi Tab Bấm công cũng như Tab Bảng lương.
 */
data class Job(
    val id: Long = 0L,
    val name: String,
    val hourlyRate: Long,
    val colorHex: String,
    val isPaid: Boolean = true,
    val isActive: Boolean = true
)

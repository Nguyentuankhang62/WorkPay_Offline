package com.workpay.offline.domain.model

/**
 * Trạng thái của ca làm việc hoặc lịch cá nhân.
 * - PLANNED: Lịch dự kiến chưa tính vào bảng lương.
 * - COMPLETED: Đã chốt công thực tế và được tính lương (nếu là công việc có lương).
 */
enum class ShiftStatus {
    PLANNED,
    COMPLETED
}

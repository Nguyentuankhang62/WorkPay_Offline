package com.workpay.offline.ui.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import com.workpay.offline.ui.common.WorkPayIcons

enum class WorkPayDestination(
    val title: String,
    val icon: ImageVector
) {
    TRACKER("Bấm công", WorkPayIcons.Timer),
    SCHEDULE("Xếp lịch", WorkPayIcons.Calendar),
    PAYROLL("Bảng lương", WorkPayIcons.Wallet),
    JOBS("Công việc", WorkPayIcons.Briefcase)
}

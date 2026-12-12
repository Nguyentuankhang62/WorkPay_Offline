package com.workpay.offline.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * Hệ thống Design Tokens tập trung tuân thủ docs/design-system-rules.md:
 * - Thang khoảng cách chuẩn bội số 4dp
 * - Độ bo góc đồng nhất cho Thẻ, Nút, Chip và BottomSheet
 * - Viền mảnh tinh tế phân tách bề mặt thẻ thay cho đổ bóng nặng
 */
object WorkPaySpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val bottomFabClearance = 92.dp
    val primaryButtonHeight = 54.dp
}

object WorkPayShapes {
    val badge = RoundedCornerShape(8.dp)
    val chip = RoundedCornerShape(12.dp)
    val button = RoundedCornerShape(14.dp)
    val card = RoundedCornerShape(18.dp)
    val hero = RoundedCornerShape(24.dp)
    val sheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

object WorkPayBorders {
    @Composable
    fun subtleCardBorder(): BorderStroke = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
}

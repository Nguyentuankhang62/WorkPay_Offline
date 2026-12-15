package com.workpay.offline.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwipeVertical
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.workpay.offline.domain.model.AppIconStyle

val LocalWorkPayIconStyle = staticCompositionLocalOf { AppIconStyle.ROUNDED }

/**
 * Hệ thống Icon chuẩn chính thức từ Google Material Icons, hỗ trợ đổi 3 phong cách (Bo tròn / Nét mảnh / Đậm nét).
 */
object WorkPayIcons {
    @Composable private fun pick(
        rounded: ImageVector,
        outlined: ImageVector,
        filled: ImageVector
    ): ImageVector = when (LocalWorkPayIconStyle.current) {
        AppIconStyle.ROUNDED -> rounded
        AppIconStyle.OUTLINED -> outlined
        AppIconStyle.FILLED -> filled
    }

    val Today: ImageVector @Composable get() = pick(Icons.Rounded.Today, Icons.Outlined.Today, Icons.Filled.Today)
    val Timer: ImageVector @Composable get() = pick(Icons.Rounded.Schedule, Icons.Outlined.Schedule, Icons.Filled.Schedule)
    val Calendar: ImageVector @Composable get() = pick(Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth)
    val Wallet: ImageVector @Composable get() = pick(Icons.Rounded.Payments, Icons.Outlined.Payments, Icons.Filled.Payments)
    val Briefcase: ImageVector @Composable get() = pick(Icons.Rounded.WorkOutline, Icons.Outlined.WorkOutline, Icons.Filled.WorkOutline)

    val Plus: ImageVector @Composable get() = pick(Icons.Rounded.Add, Icons.Outlined.Add, Icons.Filled.Add)
    val Check: ImageVector @Composable get() = pick(Icons.Rounded.Check, Icons.Outlined.Check, Icons.Filled.Check)
    val CheckCircle: ImageVector @Composable get() = pick(Icons.Rounded.CheckCircle, Icons.Outlined.CheckCircle, Icons.Filled.CheckCircle)
    val Warning: ImageVector @Composable get() = pick(Icons.Rounded.WarningAmber, Icons.Outlined.WarningAmber, Icons.Filled.WarningAmber)
    val Edit: ImageVector @Composable get() = pick(Icons.Rounded.Edit, Icons.Outlined.Edit, Icons.Filled.Edit)
    val Delete: ImageVector @Composable get() = pick(Icons.Rounded.DeleteOutline, Icons.Outlined.DeleteOutline, Icons.Filled.DeleteOutline)
    val Lock: ImageVector @Composable get() = pick(Icons.Rounded.Lock, Icons.Outlined.Lock, Icons.Filled.Lock)
    val LockscreenPin: ImageVector @Composable get() = pick(Icons.Rounded.NotificationsActive, Icons.Outlined.NotificationsActive, Icons.Filled.NotificationsActive)
    val Alarm: ImageVector @Composable get() = pick(Icons.Rounded.Alarm, Icons.Outlined.Alarm, Icons.Filled.Alarm)
    val AutoAllowance: ImageVector @Composable get() = pick(Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, Icons.Filled.AutoAwesome)
    val WheelScroll: ImageVector @Composable get() = pick(Icons.Rounded.SwipeVertical, Icons.Outlined.SwipeVertical, Icons.Filled.SwipeVertical)
    val KeyboardInput: ImageVector @Composable get() = pick(Icons.Rounded.Keyboard, Icons.Outlined.Keyboard, Icons.Filled.Keyboard)
    val Palette: ImageVector @Composable get() = pick(Icons.Rounded.Palette, Icons.Outlined.Palette, Icons.Filled.Palette)

    val ChevronLeft: ImageVector @Composable get() = pick(
        Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
        Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
        Icons.AutoMirrored.Filled.KeyboardArrowLeft
    )
    val ChevronRight: ImageVector @Composable get() = pick(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
        Icons.AutoMirrored.Filled.KeyboardArrowRight
    )
    val Download: ImageVector @Composable get() = pick(Icons.Rounded.Download, Icons.Outlined.Download, Icons.Filled.Download)
    val Upload: ImageVector @Composable get() = pick(Icons.Rounded.Upload, Icons.Outlined.Upload, Icons.Filled.Upload)
    val Camera: ImageVector @Composable get() = pick(Icons.Rounded.PhotoCamera, Icons.Outlined.PhotoCamera, Icons.Filled.PhotoCamera)
    val Gallery: ImageVector @Composable get() = pick(Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary, Icons.Filled.PhotoLibrary)
    val RotateRight: ImageVector @Composable get() = pick(
        Icons.AutoMirrored.Rounded.RotateRight,
        Icons.AutoMirrored.Outlined.RotateRight,
        Icons.AutoMirrored.Filled.RotateRight
    )
}

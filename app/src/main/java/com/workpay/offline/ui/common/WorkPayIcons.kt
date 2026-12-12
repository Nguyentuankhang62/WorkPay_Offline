package com.workpay.offline.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkOutline

/**
 * Hệ thống Icon chuẩn chính thức từ thư viện Google Material Icons (Icons.Rounded),
 * tuyệt đối không vẽ tay tọa độ Vector Path. R8 tự động lược bỏ các icon không dùng khi đóng gói APK.
 */
object WorkPayIcons {
    val Today = Icons.Rounded.Today
    val Timer = Icons.Rounded.Schedule
    val Calendar = Icons.Rounded.CalendarMonth
    val Wallet = Icons.Rounded.Payments
    val Briefcase = Icons.Rounded.WorkOutline

    val Plus = Icons.Rounded.Add
    val Check = Icons.Rounded.Check
    val CheckCircle = Icons.Rounded.CheckCircle
    val Warning = Icons.Rounded.WarningAmber
    val Edit = Icons.Rounded.Edit
    val Delete = Icons.Rounded.DeleteOutline
    val Lock = Icons.Rounded.Lock
    val LockscreenPin = Icons.Rounded.NotificationsActive
    val AutoAllowance = Icons.Rounded.AutoAwesome
    val WheelScroll = Icons.Rounded.SwipeVertical
    val KeyboardInput = Icons.Rounded.Keyboard

    val ChevronLeft = Icons.AutoMirrored.Rounded.KeyboardArrowLeft
    val ChevronRight = Icons.AutoMirrored.Rounded.KeyboardArrowRight
    val Download = Icons.Rounded.Download
    val Upload = Icons.Rounded.Upload
}

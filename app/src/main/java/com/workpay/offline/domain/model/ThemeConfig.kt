package com.workpay.offline.domain.model

import com.workpay.offline.domain.logic.WallpaperOverlayLayoutMath

enum class AppThemeMode(val label: String) {
    SYSTEM("Theo hệ thống"),
    LIGHT("Giao diện Sáng"),
    DARK("Giao diện Tối")
}

enum class AppColorPreset(
    val label: String,
    val primaryHex: Long,
    val lightBackgroundHex: Long,
    val darkBackgroundHex: Long
) {
    EMERALD("Xanh Ngọc", 0xFF0A6B4C, 0xFFF3F6F4, 0xFF0E1311),
    OCEAN_BLUE("Xanh Dương", 0xFF1D4ED8, 0xFFF2F6FC, 0xFF0D121C),
    ROYAL_PURPLE("Tím Hoàng Gia", 0xFF6D28D9, 0xFFF6F3FC, 0xFF120E1B),
    AMBER_SUNSET("Cam Hổ Phách", 0xFFB45309, 0xFFFCF7F0, 0xFF19130D),
    CORAL_ROSE("Hồng San Hô", 0xFFBE185D, 0xFFFCF3F7, 0xFF1A0E14),
    SLATE_MINIMAL("Xám Tối Giản", 0xFF334155, 0xFFF4F6F8, 0xFF101317)
}

enum class AppIconStyle(val label: String) {
    ROUNDED("Bo tròn"),
    OUTLINED("Nét mảnh"),
    FILLED("Đậm nét")
}

enum class WidgetBgColor(val label: String, val colorInt: Int, val isLightText: Boolean) {
    DARK_GLASS("Đen kính mờ", 0xFF121816.toInt(), true),
    SLATE_BLUE("Xanh than", 0xFF151C28.toInt(), true),
    WHITE_FROST("Trắng sữa", 0xFFFFFFFF.toInt(), false)
}

data class AppAppearanceConfig(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val colorPreset: AppColorPreset = AppColorPreset.EMERALD,
    val iconStyle: AppIconStyle = AppIconStyle.ROUNDED,
    val widgetBgColor: WidgetBgColor = WidgetBgColor.DARK_GLASS,
    val widgetOpacityPercent: Int = 55,
    val lockscreenCardCenterXRatio: Float = WallpaperOverlayLayoutMath.DEFAULT_CENTER_X_RATIO,
    val lockscreenCardTopRatio: Float = WallpaperOverlayLayoutMath.DEFAULT_TOP_RATIO,
    val lockscreenCardWidthFraction: Float = WallpaperOverlayLayoutMath.DEFAULT_WIDTH_FRACTION
)

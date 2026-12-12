package com.workpay.offline.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.domain.model.AppThemeMode
import com.workpay.offline.ui.common.LocalWorkPayIconStyle

private val AppShapes = Shapes(
    extraSmall = WorkPayShapes.badge,
    small = WorkPayShapes.chip,
    medium = WorkPayShapes.card,
    large = WorkPayShapes.hero,
    extraLarge = WorkPayShapes.sheetTop
)

@Composable
fun WorkPayTheme(
    appearance: AppAppearanceConfig = AppAppearanceConfig(),
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (appearance.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val preset = appearance.colorPreset
    val basePrimary = Color(preset.primaryHex)

    val colorScheme = if (useDarkTheme) {
        val darkPrimary = lerp(basePrimary, Color.White, 0.42f)
        val darkContainer = lerp(basePrimary, Color.Black, 0.58f)
        val darkBg = Color(preset.darkBackgroundHex)
        darkColorScheme(
            primary = darkPrimary,
            onPrimary = Color(0xFF002116),
            primaryContainer = darkContainer,
            onPrimaryContainer = lerp(basePrimary, Color.White, 0.78f),
            secondary = lerp(darkPrimary, SlateSecondaryDark, 0.5f),
            onSecondary = OnSlateSecondaryDark,
            secondaryContainer = lerp(darkBg, Color.White, 0.12f),
            onSecondaryContainer = OnSlateContainerDark,
            background = darkBg,
            surface = lerp(darkBg, Color.White, 0.05f),
            surfaceVariant = lerp(darkBg, Color.White, 0.11f),
            outlineVariant = lerp(darkBg, Color.White, 0.22f)
        )
    } else {
        val lightBg = Color(preset.lightBackgroundHex)
        lightColorScheme(
            primary = basePrimary,
            onPrimary = Color.White,
            primaryContainer = lerp(basePrimary, Color.White, 0.80f),
            onPrimaryContainer = lerp(basePrimary, Color.Black, 0.65f),
            secondary = lerp(basePrimary, SlateSecondaryLight, 0.55f),
            onSecondary = Color.White,
            secondaryContainer = lerp(basePrimary, Color.White, 0.85f),
            onSecondaryContainer = lerp(basePrimary, Color.Black, 0.6f),
            tertiary = AmberTertiaryLight,
            tertiaryContainer = AmberContainerLight,
            error = CoralDanger,
            errorContainer = CoralDangerContainer,
            background = lightBg,
            surface = SurfaceLight,
            surfaceVariant = lerp(lightBg, basePrimary, 0.07f),
            outlineVariant = lerp(lightBg, Color.Black, 0.16f)
        )
    }

    CompositionLocalProvider(LocalWorkPayIconStyle provides appearance.iconStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = WorkPayTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

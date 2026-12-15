package com.workpay.offline.ui.jobs

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.workpay.offline.domain.logic.WallpaperOverlayLayoutMath
import com.workpay.offline.domain.logic.WeekWidgetDayColumn
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.domain.model.WidgetBgColor
import com.workpay.offline.notification.LockscreenWallpaperRenderer
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import kotlin.math.roundToInt

/**
 * Màn hình xem trước và tự căn chỉnh trực quan khung lịch 1 tuần đè lên ảnh nền Màn hình khóa.
 * Hỗ trợ kéo 1 ngón đặt vị trí, chụm 2 ngón hoặc kéo thanh trượt đổi kích thước,
 * chỉnh màu và độ mờ ngay tại chỗ trước khi áp dụng riêng cho Màn hình khóa (FLAG_LOCK).
 */
@Composable
fun LockscreenWallpaperEditorDialog(
    previewBitmap: Bitmap,
    weekColumns: List<WeekWidgetDayColumn>,
    initialAppearance: AppAppearanceConfig,
    isApplying: Boolean,
    onDismiss: () -> Unit,
    onConfirmApply: (AppAppearanceConfig) -> Unit
) {
    val imageBitmap = remember(previewBitmap) { previewBitmap.asImageBitmap() }
    val density = LocalDensity.current

    var centerXRatio by remember(initialAppearance) {
        mutableFloatStateOf(initialAppearance.lockscreenCardCenterXRatio)
    }
    var topRatio by remember(initialAppearance) {
        mutableFloatStateOf(initialAppearance.lockscreenCardTopRatio)
    }
    var widthFraction by remember(initialAppearance) {
        mutableFloatStateOf(initialAppearance.lockscreenCardWidthFraction)
    }
    var bgColor by remember(initialAppearance) {
        mutableStateOf(initialAppearance.widgetBgColor)
    }
    var opacityPercent by remember(initialAppearance) {
        mutableIntStateOf(initialAppearance.widgetOpacityPercent)
    }

    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    val maxEntries = remember(weekColumns) {
        weekColumns.maxOfOrNull { it.entries.size.coerceAtMost(4) } ?: 0
    }
    val maxEntriesState by rememberUpdatedState(maxEntries)

    val overlayLayout = remember(previewSize, maxEntries, centerXRatio, topRatio, widthFraction) {
        if (previewSize.width > 0 && previewSize.height > 0) {
            WallpaperOverlayLayoutMath.computeOverlayLayout(
                canvasWidth = previewSize.width.toFloat(),
                canvasHeight = previewSize.height.toFloat(),
                maxEntries = maxEntries,
                centerXRatio = centerXRatio,
                topRatio = topRatio,
                widthFraction = widthFraction
            )
        } else {
            null
        }
    }

    Dialog(
        onDismissRequest = { if (!isApplying) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0F0E)),
            color = Color(0xFF0B0F0E),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = WorkPaySpacing.md, vertical = WorkPaySpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Căn chỉnh khung lịch Màn hình khóa",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        enabled = !isApplying,
                        onClick = {
                            centerXRatio = WallpaperOverlayLayoutMath.DEFAULT_CENTER_X_RATIO
                            topRatio = WallpaperOverlayLayoutMath.DEFAULT_TOP_RATIO
                            widthFraction = WallpaperOverlayLayoutMath.DEFAULT_WIDTH_FRACTION
                        }
                    ) {
                        Text("Căn giữa", color = Color(0xFF86EFAC), maxLines = 1)
                    }
                }

                // Khung mô phỏng màn hình khóa đúng tỷ lệ 1080:2400
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .aspectRatio(
                                ratio = LockscreenWallpaperRenderer.TARGET_WIDTH.toFloat() /
                                    LockscreenWallpaperRenderer.TARGET_HEIGHT.toFloat(),
                                matchHeightConstraintsFirst = true
                            )
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                            .onSizeChanged { previewSize = it }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    if (previewSize.width <= 0 || previewSize.height <= 0) return@detectTransformGestures
                                    val next = WallpaperOverlayLayoutMath.applyDragAndScale(
                                        canvasWidth = previewSize.width.toFloat(),
                                        canvasHeight = previewSize.height.toFloat(),
                                        maxEntries = maxEntriesState,
                                        currentCenterXRatio = centerXRatio,
                                        currentTopRatio = topRatio,
                                        currentWidthFraction = widthFraction,
                                        dragDeltaPxX = pan.x,
                                        dragDeltaPxY = pan.y,
                                        zoomFactor = zoom
                                    )
                                    centerXRatio = next.centerXRatio
                                    topRatio = next.topRatio
                                    widthFraction = next.widthFraction
                                }
                            }
                    ) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Ảnh nền màn hình khóa xem trước",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Khung mờ gợi ý vùng Đồng hồ phía trên và Phím tắt phía dưới
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 18.dp, horizontal = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.24f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = "15:45 • Vùng đồng hồ",
                                    color = Color.White.copy(alpha = 0.72f),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.28f))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.28f))
                                )
                            }
                        }

                        if (overlayLayout != null && weekColumns.size == 7) {
                            val widthDp = with(density) { (overlayLayout.rightPx - overlayLayout.leftPx).toDp() }
                            val heightDp = with(density) { (overlayLayout.bottomPx - overlayLayout.topPx).toDp() }
                            val s = overlayLayout.scaleRatio

                            PreviewWeekScheduleCard(
                                weekColumns = weekColumns,
                                bgColor = bgColor,
                                opacityPercent = opacityPercent,
                                scaleRatio = s,
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            overlayLayout.leftPx.roundToInt(),
                                            overlayLayout.topPx.roundToInt()
                                        )
                                    }
                                    .size(width = widthDp, height = heightDp)
                            )
                        }
                    }
                }

                // Thanh chỉnh kích thước và tùy biến nhanh bên dưới
                Surface(
                    shape = WorkPayShapes.card,
                    color = Color(0xFF171E1C),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = WorkPaySpacing.sm, vertical = WorkPaySpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Kéo để dời vị trí • Kích thước ${(widthFraction * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Slider(
                            value = widthFraction,
                            onValueChange = { newW ->
                                widthFraction = newW.coerceIn(
                                    WallpaperOverlayLayoutMath.MIN_WIDTH_FRACTION,
                                    WallpaperOverlayLayoutMath.MAX_WIDTH_FRACTION
                                )
                            },
                            valueRange = WallpaperOverlayLayoutMath.MIN_WIDTH_FRACTION..WallpaperOverlayLayoutMath.MAX_WIDTH_FRACTION,
                            modifier = Modifier.height(28.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WidgetBgColor.entries.forEach { bg ->
                                FilterChip(
                                    selected = bgColor == bg,
                                    onClick = { bgColor = bg },
                                    label = { Text(bg.label, maxLines = 1) }
                                )
                            }
                            listOf(0 to "Trong suốt", 35 to "35%", 55 to "55%", 80 to "80%").forEach { (pct, lbl) ->
                                FilterChip(
                                    selected = opacityPercent == pct,
                                    onClick = { opacityPercent = pct },
                                    label = { Text(lbl, maxLines = 1) }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                ) {
                    OutlinedButton(
                        enabled = !isApplying,
                        onClick = onDismiss,
                        shape = WorkPayShapes.button,
                        modifier = Modifier
                            .weight(1f)
                            .height(WorkPaySpacing.primaryButtonHeight)
                    ) {
                        Text("Hủy", color = Color.White, maxLines = 1)
                    }
                    Button(
                        enabled = !isApplying,
                        onClick = {
                            onConfirmApply(
                                initialAppearance.copy(
                                    widgetBgColor = bgColor,
                                    widgetOpacityPercent = opacityPercent,
                                    lockscreenCardCenterXRatio = overlayLayout?.centerXRatio ?: centerXRatio,
                                    lockscreenCardTopRatio = overlayLayout?.topRatio ?: topRatio,
                                    lockscreenCardWidthFraction = overlayLayout?.widthFraction ?: widthFraction
                                )
                            )
                        },
                        shape = WorkPayShapes.button,
                        modifier = Modifier
                            .weight(1.7f)
                            .height(WorkPaySpacing.primaryButtonHeight)
                    ) {
                        Text(
                            text = if (isApplying) "Đang đặt ảnh khóa..." else "Đặt làm Màn hình khóa",
                            maxLines = 1,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewWeekScheduleCard(
    weekColumns: List<WeekWidgetDayColumn>,
    bgColor: WidgetBgColor,
    opacityPercent: Int,
    scaleRatio: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val cornerDp = with(density) { (42f * scaleRatio).toDp() }
    val innerPadDp = with(density) { (24f * scaleRatio).toDp() }
    val colSpaceDp = with(density) { (4f * scaleRatio).toDp() }
    val alphaFactor = opacityPercent.coerceIn(0, 100) / 100f
    val fillColor = Color(bgColor.colorInt).copy(alpha = alphaFactor)
    val mainTextColor = if (bgColor.isLightText) Color.White else Color(0xFF141A18)
    val subTextColor = if (bgColor.isLightText) Color.White.copy(alpha = 0.82f) else Color(0xFF2A3430).copy(alpha = 0.75f)
    val todayHighlight = if (bgColor.isLightText) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.14f)

    val dowSp = with(density) { (27f * scaleRatio).coerceAtLeast(6f).toSp() }
    val daySp = with(density) { (35f * scaleRatio).coerceAtLeast(7f).toSp() }
    val pillTitleSp = with(density) { (22f * scaleRatio).coerceAtLeast(5f).toSp() }
    val pillTimeSp = with(density) { (19f * scaleRatio).coerceAtLeast(4.5f).toSp() }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerDp))
            .background(fillColor)
            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(cornerDp))
            .padding(horizontal = innerPadDp, vertical = with(density) { (16f * scaleRatio).toDp() })
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(colSpaceDp)
        ) {
            weekColumns.forEach { col ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(with(density) { (6f * scaleRatio).toDp() })
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(with(density) { (14f * scaleRatio).toDp() }))
                            .background(if (col.isToday) todayHighlight else Color.Transparent)
                            .padding(vertical = with(density) { (4f * scaleRatio).toDp() })
                    ) {
                        Text(
                            text = col.dayShortLabel,
                            color = subTextColor,
                            fontSize = dowSp,
                            lineHeight = dowSp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = col.dayNumberText,
                            color = mainTextColor,
                            fontSize = daySp,
                            lineHeight = daySp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    col.entries.take(4).forEach { entry ->
                        val pillColor = remember(entry.colorHex) {
                            val parsed = runCatching { android.graphics.Color.parseColor(entry.colorHex) }
                                .getOrDefault(0xFF0A6B4C.toInt())
                            Color(parsed).copy(alpha = 0.86f)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(with(density) { (12f * scaleRatio).toDp() }))
                                .background(pillColor)
                                .padding(
                                    horizontal = with(density) { (5f * scaleRatio).toDp() },
                                    vertical = with(density) { (4f * scaleRatio).toDp() }
                                )
                        ) {
                            Text(
                                text = entry.label,
                                color = Color.White,
                                fontSize = pillTitleSp,
                                lineHeight = pillTitleSp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = entry.timeShort,
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = pillTimeSp,
                                lineHeight = pillTimeSp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            }
        }
    }
}

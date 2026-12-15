package com.workpay.offline.domain.logic

/**
 * Kết quả bố cục đã kẹp biên an toàn cho khung lịch tuần trên màn hình khóa,
 * dùng chung 1 công thức giữa màn xem trước Compose và LockscreenWallpaperRenderer (Bitmap).
 */
data class OverlayBoxLayout(
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float,
    val scaleRatio: Float,
    val centerXRatio: Float,
    val topRatio: Float,
    val widthFraction: Float
)

data class BitmapDecodePlan(
    val inSampleSize: Int,
    val postScale: Float
)

object WallpaperOverlayLayoutMath {

    const val REFERENCE_WIDTH_PX = 1080f
    const val REFERENCE_HEIGHT_PX = 2400f

    const val DEFAULT_CENTER_X_RATIO = 0.50f
    const val DEFAULT_TOP_RATIO = 0.48f
    const val DEFAULT_WIDTH_FRACTION = 0.92f

    const val MIN_WIDTH_FRACTION = 0.60f
    const val MAX_WIDTH_FRACTION = 0.96f

    fun computeOverlayLayout(
        canvasWidth: Float,
        canvasHeight: Float,
        maxEntries: Int,
        centerXRatio: Float,
        topRatio: Float,
        widthFraction: Float
    ): OverlayBoxLayout {
        val safeCanvasW = canvasWidth.takeIf { it.isFinite() && it > 0f } ?: REFERENCE_WIDTH_PX
        val safeCanvasH = canvasHeight.takeIf { it.isFinite() && it > 0f } ?: REFERENCE_HEIGHT_PX

        val safeCenterX = centerXRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: DEFAULT_CENTER_X_RATIO
        val safeTopRatio = topRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: DEFAULT_TOP_RATIO
        val clampedWidth = widthFraction
            .takeIf { it.isFinite() }
            ?.coerceIn(MIN_WIDTH_FRACTION, MAX_WIDTH_FRACTION)
            ?: DEFAULT_WIDTH_FRACTION

        val userScale = clampedWidth / DEFAULT_WIDTH_FRACTION
        val canvasUnitScale = safeCanvasW / REFERENCE_WIDTH_PX
        val combinedScale = canvasUnitScale * userScale

        val clampedEntries = maxEntries.coerceIn(1, 4)
        val cardWidth = safeCanvasW * clampedWidth
        val cardHeight = ((148f + clampedEntries * 86f) * combinedScale)
            .coerceAtMost(safeCanvasH * 0.48f)

        val sideMargin = safeCanvasW * 0.02f
        val topSafe = safeCanvasH * 0.05f
        val bottomSafe = safeCanvasH * 0.04f

        val minLeft = sideMargin
        val maxLeft = (safeCanvasW - sideMargin - cardWidth).coerceAtLeast(minLeft)
        val rawLeft = (safeCenterX * safeCanvasW) - (cardWidth / 2f)
        val clampedLeft = rawLeft.coerceIn(minLeft, maxLeft)

        val minTop = topSafe
        val maxTop = (safeCanvasH - bottomSafe - cardHeight).coerceAtLeast(minTop)
        val rawTop = safeTopRatio * safeCanvasH
        val clampedTop = rawTop.coerceIn(minTop, maxTop)

        val normalizedCenterX = ((clampedLeft + cardWidth / 2f) / safeCanvasW).coerceIn(0f, 1f)
        val normalizedTop = (clampedTop / safeCanvasH).coerceIn(0f, 1f)

        return OverlayBoxLayout(
            leftPx = clampedLeft,
            topPx = clampedTop,
            rightPx = clampedLeft + cardWidth,
            bottomPx = clampedTop + cardHeight,
            scaleRatio = combinedScale,
            centerXRatio = normalizedCenterX,
            topRatio = normalizedTop,
            widthFraction = clampedWidth
        )
    }

    fun applyDragAndScale(
        canvasWidth: Float,
        canvasHeight: Float,
        maxEntries: Int,
        currentCenterXRatio: Float,
        currentTopRatio: Float,
        currentWidthFraction: Float,
        dragDeltaPxX: Float,
        dragDeltaPxY: Float,
        zoomFactor: Float
    ): OverlayBoxLayout {
        val safeCanvasW = canvasWidth.takeIf { it.isFinite() && it > 0f } ?: REFERENCE_WIDTH_PX
        val safeCanvasH = canvasHeight.takeIf { it.isFinite() && it > 0f } ?: REFERENCE_HEIGHT_PX
        val safeDx = dragDeltaPxX.takeIf { it.isFinite() } ?: 0f
        val safeDy = dragDeltaPxY.takeIf { it.isFinite() } ?: 0f
        val safeZoom = zoomFactor.takeIf { it.isFinite() && it > 0f } ?: 1f

        val safePrevCenterX = currentCenterXRatio.takeIf { it.isFinite() } ?: DEFAULT_CENTER_X_RATIO
        val safePrevTop = currentTopRatio.takeIf { it.isFinite() } ?: DEFAULT_TOP_RATIO
        val safePrevWidth = currentWidthFraction.takeIf { it.isFinite() } ?: DEFAULT_WIDTH_FRACTION

        val nextCenterX = safePrevCenterX + (safeDx / safeCanvasW)
        val nextTop = safePrevTop + (safeDy / safeCanvasH)
        val nextWidth = safePrevWidth * safeZoom

        return computeOverlayLayout(
            canvasWidth = safeCanvasW,
            canvasHeight = safeCanvasH,
            maxEntries = maxEntries,
            centerXRatio = nextCenterX,
            topRatio = nextTop,
            widthFraction = nextWidth
        )
    }

    /**
     * Tính mức inSampleSize (lũy thừa 2) và hệ số co bổ sung (nếu tỷ lệ ảnh quá dị biệt)
     * dựa theo chiều đã xoay EXIF, bảo đảm ảnh không bao giờ vượt maxLongEdgePx gây OOM / lỗi GPU texture.
     */
    fun computeDecodePlan(
        rawWidth: Int,
        rawHeight: Int,
        swapAxesForExifRotation: Boolean,
        targetWidth: Int,
        targetHeight: Int,
        maxLongEdgePx: Int
    ): BitmapDecodePlan {
        if (rawWidth <= 0 || rawHeight <= 0 || maxLongEdgePx <= 0) {
            return BitmapDecodePlan(inSampleSize = 1, postScale = 1f)
        }
        val orientedW = if (swapAxesForExifRotation) rawHeight else rawWidth
        val orientedH = if (swapAxesForExifRotation) rawWidth else rawHeight
        val maxOrientedEdge = maxOf(orientedW, orientedH)

        var sampleSize = 1
        while (
            ((orientedW / (sampleSize * 2)) >= targetWidth && (orientedH / (sampleSize * 2)) >= targetHeight) ||
            (maxOrientedEdge / sampleSize) > maxLongEdgePx
        ) {
            sampleSize *= 2
        }

        val sampledMaxEdge = maxOrientedEdge.toFloat() / sampleSize.toFloat()
        val postScale = if (sampledMaxEdge > maxLongEdgePx.toFloat()) {
            (maxLongEdgePx.toFloat() / sampledMaxEdge).coerceIn(0.05f, 1f)
        } else {
            1f
        }
        return BitmapDecodePlan(inSampleSize = sampleSize, postScale = postScale)
    }
}

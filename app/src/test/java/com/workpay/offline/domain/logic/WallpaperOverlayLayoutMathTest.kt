package com.workpay.offline.domain.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperOverlayLayoutMathTest {

    @Test
    fun computeOverlayLayout_defaultPlacementCentersHorizontallyAndStaysWithinBounds() {
        val layout = WallpaperOverlayLayoutMath.computeOverlayLayout(
            canvasWidth = 1080f,
            canvasHeight = 2400f,
            maxEntries = 3,
            centerXRatio = WallpaperOverlayLayoutMath.DEFAULT_CENTER_X_RATIO,
            topRatio = WallpaperOverlayLayoutMath.DEFAULT_TOP_RATIO,
            widthFraction = WallpaperOverlayLayoutMath.DEFAULT_WIDTH_FRACTION
        )

        val expectedWidth = 1080f * 0.92f
        assertEquals(expectedWidth, layout.rightPx - layout.leftPx, 1.5f)
        assertEquals(540f, (layout.leftPx + layout.rightPx) / 2f, 1.5f)
        assertEquals(1.0f, layout.scaleRatio, 0.01f)
        assertTrue(layout.topPx >= 2400f * 0.45f)
        assertTrue(layout.bottomPx <= 2400f * 0.96f)
    }

    @Test
    fun computeOverlayLayout_andApplyDragAndScale_clampExtremeValuesAndNonFiniteInputs() {
        // Kéo vượt quá mép trái-trên + phóng to quá ngưỡng 0.96f
        val topLeft = WallpaperOverlayLayoutMath.applyDragAndScale(
            canvasWidth = 1080f,
            canvasHeight = 2400f,
            maxEntries = 4,
            currentCenterXRatio = 0.20f,
            currentTopRatio = 0.10f,
            currentWidthFraction = 0.90f,
            dragDeltaPxX = -900f,
            dragDeltaPxY = -900f,
            zoomFactor = 3.0f
        )
        assertEquals(WallpaperOverlayLayoutMath.MAX_WIDTH_FRACTION, topLeft.widthFraction, 0.001f)
        assertTrue(topLeft.leftPx >= 1080f * 0.019f)
        assertTrue(topLeft.topPx >= 2400f * 0.049f)

        // Kéo vượt quá mép phải-dưới + thu nhỏ dưới 0.60f
        val bottomRight = WallpaperOverlayLayoutMath.applyDragAndScale(
            canvasWidth = 1080f,
            canvasHeight = 2400f,
            maxEntries = 4,
            currentCenterXRatio = 0.80f,
            currentTopRatio = 0.85f,
            currentWidthFraction = 0.70f,
            dragDeltaPxX = 900f,
            dragDeltaPxY = 900f,
            zoomFactor = 0.2f
        )
        assertEquals(WallpaperOverlayLayoutMath.MIN_WIDTH_FRACTION, bottomRight.widthFraction, 0.001f)
        assertTrue(bottomRight.rightPx <= 1080f * 0.981f)
        assertTrue(bottomRight.bottomPx <= 2400f * 0.961f)
        assertTrue(bottomRight.scaleRatio < 0.70f)

        // Giá trị NaN / Infinity không làm sập hàm tính
        val safeNaN = WallpaperOverlayLayoutMath.computeOverlayLayout(
            canvasWidth = 1080f,
            canvasHeight = 2400f,
            maxEntries = 2,
            centerXRatio = Float.NaN,
            topRatio = Float.POSITIVE_INFINITY,
            widthFraction = Float.NEGATIVE_INFINITY
        )
        assertTrue(safeNaN.leftPx.isFinite())
        assertTrue(safeNaN.topPx.isFinite())
        assertTrue(safeNaN.rightPx > safeNaN.leftPx)
        assertTrue(safeNaN.bottomPx > safeNaN.topPx)
    }
}

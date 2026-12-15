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

    @Test
    fun computeDecodePlan_boundsExtremeAspectRatiosAndRespectsExifRotation() {
        // Ảnh cuộn màn hình cực dài (1080 x 14000) -> phải downsample mạnh để không vượt giới hạn GPU texture 2048px
        val longScreenshotPlan = WallpaperOverlayLayoutMath.computeDecodePlan(
            rawWidth = 1080,
            rawHeight = 14000,
            swapAxesForExifRotation = false,
            targetWidth = 720,
            targetHeight = 1600,
            maxLongEdgePx = 2048
        )
        assertTrue(longScreenshotPlan.inSampleSize >= 8)
        assertTrue((14000 / longScreenshotPlan.inSampleSize) <= 2048)

        // Ảnh 12MP xoay EXIF 90 độ (raw 4000x3000 -> sau xoay thành 3000x4000) cho bản xem trước 720x1600
        val previewCameraPlan = WallpaperOverlayLayoutMath.computeDecodePlan(
            rawWidth = 4000,
            rawHeight = 3000,
            swapAxesForExifRotation = true,
            targetWidth = 720,
            targetHeight = 1600,
            maxLongEdgePx = 2048
        )
        assertEquals(2, previewCameraPlan.inSampleSize)
        assertEquals(1.0f, previewCameraPlan.postScale, 0.001f)

        // Ảnh 48MP (8000x6000 xoay 90 độ -> 6000x8000) cho bản xuất 1080x2400
        val outputHighResPlan = WallpaperOverlayLayoutMath.computeDecodePlan(
            rawWidth = 8000,
            rawHeight = 6000,
            swapAxesForExifRotation = true,
            targetWidth = 1080,
            targetHeight = 2400,
            maxLongEdgePx = 4096
        )
        assertEquals(2, outputHighResPlan.inSampleSize)
        assertEquals(1.0f, outputHighResPlan.postScale, 0.001f)
    }
}

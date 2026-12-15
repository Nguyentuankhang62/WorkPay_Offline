package com.workpay.offline.notification

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import com.workpay.offline.domain.logic.LockscreenScheduleFormatter
import com.workpay.offline.domain.logic.WallpaperOverlayLayoutMath
import com.workpay.offline.domain.logic.WeekWidgetDayColumn
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import java.time.LocalDate
import kotlin.math.max

/**
 * Vẽ khung lịch 1 tuần (T.2 -> CN) trong suốt đè trực tiếp lên ảnh nền cá nhân của người dùng
 * và đặt làm Ảnh nền Màn hình khóa (WallpaperManager.FLAG_LOCK) — hoạt động tức thì trên mọi dòng máy
 * Samsung / Android mà không cần cài thêm app ngoài hay mở khóa để xem lịch tuần.
 */
object LockscreenWallpaperRenderer {

    const val TARGET_WIDTH = 1080
    const val TARGET_HEIGHT = 2400

    fun decodePreviewBitmap(context: Context, imageUri: Uri): Bitmap? {
        return decodeScaledBitmap(
            context = context,
            uri = imageUri,
            maxWidth = 720,
            maxHeight = 1600,
            maxLongEdgePx = 2048
        )
    }

    fun applyWeekScheduleToLockscreenWallpaper(
        context: Context,
        imageUri: Uri,
        columns: List<WeekWidgetDayColumn>,
        appearance: AppAppearanceConfig
    ) {
        val rawBitmap = decodeScaledBitmap(
            context = context,
            uri = imageUri,
            maxWidth = TARGET_WIDTH,
            maxHeight = TARGET_HEIGHT,
            maxLongEdgePx = 4096
        ) ?: error("Không thể đọc file ảnh đã chọn.")

        val output = Bitmap.createBitmap(TARGET_WIDTH, TARGET_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // 1. Vẽ ảnh nền người dùng theo tỷ lệ lấp đầy (Center-Crop)
        val scale = max(
            TARGET_WIDTH.toFloat() / rawBitmap.width.toFloat(),
            TARGET_HEIGHT.toFloat() / rawBitmap.height.toFloat()
        )
        val dx = (TARGET_WIDTH - rawBitmap.width * scale) / 2f
        val dy = (TARGET_HEIGHT - rawBitmap.height * scale) / 2f
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
        canvas.drawBitmap(rawBitmap, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (!rawBitmap.isRecycled) rawBitmap.recycle()

        // 2. Vẽ khung lịch 1 tuần ở vùng giữa-dưới màn hình khóa (tránh đồng hồ ở trên và nút tắt ở đáy)
        drawTranslucentWeekOverlay(canvas, columns, appearance)

        // 3. Đặt làm ảnh nền riêng cho Màn hình khóa (giữ nguyên ảnh nền Màn hình chính)
        val wallpaperManager = WallpaperManager.getInstance(context.applicationContext)
        wallpaperManager.setBitmap(output, null, true, WallpaperManager.FLAG_LOCK)
        if (!output.isRecycled) output.recycle()
    }

    private fun drawTranslucentWeekOverlay(
        canvas: Canvas,
        columns: List<WeekWidgetDayColumn>,
        appearance: AppAppearanceConfig
    ) {
        if (columns.size != 7) return

        val maxEntries = columns.maxOfOrNull { it.entries.size.coerceAtMost(4) } ?: 0
        val layout = WallpaperOverlayLayoutMath.computeOverlayLayout(
            canvasWidth = TARGET_WIDTH.toFloat(),
            canvasHeight = TARGET_HEIGHT.toFloat(),
            maxEntries = maxEntries,
            centerXRatio = appearance.lockscreenCardCenterXRatio,
            topRatio = appearance.lockscreenCardTopRatio,
            widthFraction = appearance.lockscreenCardWidthFraction
        )
        val s = layout.scaleRatio
        val cardRect = RectF(layout.leftPx, layout.topPx, layout.rightPx, layout.bottomPx)

        val bgAlpha = ((appearance.widgetOpacityPercent.coerceIn(0, 100) / 100f) * 255f).toInt()
        val baseColor = appearance.widgetBgColor.colorInt
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (baseColor and 0x00FFFFFF) or (bgAlpha shl 24)
        }
        canvas.drawRoundRect(cardRect, 42f * s, 42f * s, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (2.5f * s).coerceAtLeast(1.5f)
            color = if (appearance.widgetBgColor.isLightText) 0x45FFFFFF else 0x35000000
        }
        canvas.drawRoundRect(cardRect, 42f * s, 42f * s, borderPaint)

        val innerPad = 24f * s
        val colWidth = (cardRect.width() - innerPad * 2f) / 7f

        val mainTextColor = if (appearance.widgetBgColor.isLightText) Color.WHITE else 0xFF141A18.toInt()
        val subTextColor = if (appearance.widgetBgColor.isLightText) 0xD0FFFFFF.toInt() else 0xB82A3430.toInt()

        val dowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = subTextColor
            textSize = 27f * s
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainTextColor
            textSize = 35f * s
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val todayBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (appearance.widgetBgColor.isLightText) 0x38FFFFFF else 0x22000000
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pillTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 23f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xEEFFFFFF.toInt()
            textSize = 20f * s
        }

        columns.forEachIndexed { idx, col ->
            val colLeft = cardRect.left + innerPad + idx * colWidth
            val colCenterX = colLeft + colWidth / 2f
            val headerTop = cardRect.top + 22f * s

            if (col.isToday) {
                val hlRect = RectF(
                    colLeft + 4f * s,
                    headerTop - 6f * s,
                    colLeft + colWidth - 4f * s,
                    headerTop + 86f * s
                )
                canvas.drawRoundRect(hlRect, 18f * s, 18f * s, todayBgPaint)
            }

            canvas.drawText(col.dayShortLabel, colCenterX, headerTop + 26f * s, dowPaint)
            canvas.drawText(col.dayNumberText, colCenterX, headerTop + 68f * s, dayPaint)

            var yCursor = headerTop + 102f * s
            col.entries.take(4).forEach { entry ->
                val pillRect = RectF(
                    colLeft + 4f * s,
                    yCursor,
                    colLeft + colWidth - 4f * s,
                    yCursor + 76f * s
                )
                if (pillRect.bottom <= cardRect.bottom - 14f * s) {
                    val parsed = runCatching { Color.parseColor(entry.colorHex) }.getOrDefault(0xFF0A6B4C.toInt())
                    pillPaint.color = (parsed and 0x00FFFFFF) or (0xDB shl 24)
                    canvas.drawRoundRect(pillRect, 14f * s, 14f * s, pillPaint)

                    val maxChars = 9
                    val shortTitle = if (entry.label.length > maxChars) {
                        entry.label.take(maxChars - 1) + "…"
                    } else {
                        entry.label
                    }
                    canvas.drawText(shortTitle, pillRect.left + 8f * s, pillRect.top + 31f * s, pillTitlePaint)
                    canvas.drawText(entry.timeShort.take(11), pillRect.left + 8f * s, pillRect.top + 59f * s, pillTimePaint)
                }
                yCursor += 84f * s
            }
        }
    }

    private fun decodeScaledBitmap(
        context: Context,
        uri: Uri,
        maxWidth: Int,
        maxHeight: Int,
        maxLongEdgePx: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // Đọc EXIF trước khi tính inSampleSize để đúng với chiều hiển thị thực tế
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotationDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val swapAxes = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270

        val plan = WallpaperOverlayLayoutMath.computeDecodePlan(
            rawWidth = bounds.outWidth,
            rawHeight = bounds.outHeight,
            swapAxesForExifRotation = swapAxes,
            targetWidth = maxWidth,
            targetHeight = maxHeight,
            maxLongEdgePx = maxLongEdgePx
        )

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = plan.inSampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        if (rotationDegrees == 0f && plan.postScale >= 0.999f) return decoded

        val matrix = Matrix().apply {
            if (plan.postScale < 0.999f) postScale(plan.postScale, plan.postScale)
            if (rotationDegrees != 0f) postRotate(rotationDegrees)
        }
        return try {
            val transformed = Bitmap.createBitmap(
                decoded, 0, 0, decoded.width, decoded.height, matrix, true
            )
            if (transformed !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            transformed
        } catch (t: Throwable) {
            if (!decoded.isRecycled) decoded.recycle()
            throw t
        }
    }

    fun buildColumnsForToday(shifts: List<Shift>, jobs: List<Job>): List<WeekWidgetDayColumn> {
        return LockscreenScheduleFormatter.formatWeekColumns(
            anchorDate = LocalDate.now(),
            shifts = shifts,
            jobsById = jobs.associateBy { it.id }
        )
    }
}

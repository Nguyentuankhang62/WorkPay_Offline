package com.workpay.offline.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.workpay.offline.domain.logic.OcrTextBlock
import com.workpay.offline.domain.logic.WallpaperOverlayLayoutMath
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Bộ quét chữ (OCR) hoàn toàn offline chạy trên thiết bị bằng ML Kit đóng gói sẵn.
 * Hỗ trợ xoay ảnh 0/90/180/270 độ khi người dùng chụp ngang và xuất danh sách OcrTextBlock kèm tọa độ.
 */
object OcrBitmapScanner {

    private const val MAX_OCR_LONG_EDGE_PX = 2048

    fun decodeRotatedBitmapForOcr(
        context: Context,
        imageUri: Uri,
        extraRotationDegrees: Int
    ): Bitmap? {
        val appContext = context.applicationContext
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(imageUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val exifOrientation = appContext.contentResolver.openInputStream(imageUri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val exifDeg = when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
        val totalRotation = ((exifDeg + extraRotationDegrees) % 360 + 360) % 360
        val swapAxes = totalRotation == 90 || totalRotation == 270

        val plan = WallpaperOverlayLayoutMath.computeDecodePlan(
            rawWidth = bounds.outWidth,
            rawHeight = bounds.outHeight,
            swapAxesForExifRotation = swapAxes,
            targetWidth = 1440,
            targetHeight = 1920,
            maxLongEdgePx = MAX_OCR_LONG_EDGE_PX
        )

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = plan.inSampleSize }
        val decoded = appContext.contentResolver.openInputStream(imageUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        if (totalRotation == 0 && plan.postScale >= 0.999f) return decoded

        val matrix = Matrix().apply {
            if (plan.postScale < 0.999f) postScale(plan.postScale, plan.postScale)
            if (totalRotation != 0) postRotate(totalRotation.toFloat())
        }
        return try {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded && !decoded.isRecycled) decoded.recycle()
            rotated
        } catch (t: Throwable) {
            if (!decoded.isRecycled) decoded.recycle()
            throw t
        }
    }

    suspend fun recognizeBlocks(bitmap: Bitmap): List<OcrTextBlock> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val visionText = try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            awaitVisionText(recognizer.process(inputImage))
        } finally {
            runCatching { recognizer.close() }
        }

        val blocks = mutableListOf<OcrTextBlock>()
        visionText.textBlocks.forEach { block ->
            if (block.lines.isEmpty()) {
                val rect = block.boundingBox
                if (rect != null && block.text.isNotBlank()) {
                    blocks.add(
                        OcrTextBlock(
                            text = block.text,
                            left = rect.left.toFloat(),
                            top = rect.top.toFloat(),
                            right = rect.right.toFloat(),
                            bottom = rect.bottom.toFloat()
                        )
                    )
                }
            } else {
                block.lines.forEach { line ->
                    val rect = line.boundingBox
                    if (rect != null && line.text.isNotBlank()) {
                        blocks.add(
                            OcrTextBlock(
                                text = line.text,
                                left = rect.left.toFloat(),
                                top = rect.top.toFloat(),
                                right = rect.right.toFloat(),
                                bottom = rect.bottom.toFloat()
                            )
                        )
                    }
                }
            }
        }
        return blocks
    }

    private suspend fun awaitVisionText(task: com.google.android.gms.tasks.Task<Text>): Text {
        return suspendCancellableCoroutine { cont ->
            task
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resumeWithException(err)
                }
                .addOnCanceledListener {
                    if (cont.isActive) cont.cancel()
                }
        }
    }
}

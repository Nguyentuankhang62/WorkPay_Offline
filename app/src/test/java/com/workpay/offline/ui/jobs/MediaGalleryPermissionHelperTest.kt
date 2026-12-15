package com.workpay.offline.ui.jobs

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaGalleryPermissionHelperTest {

    @Test
    fun requiredPhotoPermissionsForSdk_returnsExpectedPermissionsAcrossAndroidVersions() {
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk(26)
        )
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk(32)
        )
        assertEquals(
            listOf(Manifest.permission.READ_MEDIA_IMAGES),
            MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk(33)
        )
        assertEquals(
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ),
            MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk(34)
        )
        assertEquals(
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ),
            MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk(36)
        )
    }

    @Test
    fun hasGrantedPhotoAccess_supportsFullAccessPartialAccessAndRejectsFullDenial() {
        // Android 8..12
        assertTrue(
            MediaGalleryPermissionHelper.hasGrantedPhotoAccess(
                32,
                mapOf(Manifest.permission.READ_EXTERNAL_STORAGE to true)
            )
        )
        assertFalse(
            MediaGalleryPermissionHelper.hasGrantedPhotoAccess(
                32,
                mapOf(Manifest.permission.READ_EXTERNAL_STORAGE to false)
            )
        )

        // Android 13
        assertTrue(
            MediaGalleryPermissionHelper.hasGrantedPhotoAccess(
                33,
                mapOf(Manifest.permission.READ_MEDIA_IMAGES to true)
            )
        )
        assertFalse(
            MediaGalleryPermissionHelper.hasGrantedPhotoAccess(
                33,
                mapOf(Manifest.permission.READ_MEDIA_IMAGES to false)
            )
        )

        // Android 14+ Partial Photo Access (user selected specific photos)
        assertTrue(
            MediaGalleryPermissionHelper.hasGrantedPhotoAccess(
                34,
                mapOf(
                    Manifest.permission.READ_MEDIA_IMAGES to false,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to true
                )
            )
        )
        assertFalse(
            MediaGalleryPermissionHelper.hasGrantedPhotoAccess(
                34,
                mapOf(
                    Manifest.permission.READ_MEDIA_IMAGES to false,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to false
                )
            )
        )
    }

    @Test
    fun ocrCaptureDirHelpers_createInsideSubfolderAndDeleteAllFilesOnCleanup() {
        val tempRoot = java.nio.file.Files.createTempDirectory("workpay_ocr_test").toFile()
        try {
            val captureDir = java.io.File(tempRoot, "ocr_captures")
            val f1 = MediaGalleryPermissionHelper.createOcrCaptureFileInDir(captureDir)
            f1.writeText("dummy")
            assertTrue(f1.exists())
            assertEquals("ocr_captures", f1.parentFile?.name)

            MediaGalleryPermissionHelper.cleanupOcrCaptureDir(captureDir)
            assertFalse(f1.exists())
            assertEquals(0, captureDir.listFiles()?.size ?: 0)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

package com.workpay.offline.ui.jobs

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Hỗ trợ xin phép và kiểm tra quyền truy cập Bộ sưu tầm ảnh theo đúng từng đời Android:
 * - Android 14+ (API 34+): READ_MEDIA_IMAGES hoặc quyền chọn lọc READ_MEDIA_VISUAL_USER_SELECTED
 * - Android 13 (API 33): READ_MEDIA_IMAGES
 * - Android 8–12 (API <= 32): READ_EXTERNAL_STORAGE
 */
object MediaGalleryPermissionHelper {

    fun requiredPhotoPermissionsForSdk(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
        return when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            sdkInt == Build.VERSION_CODES.TIRAMISU -> listOf(
                Manifest.permission.READ_MEDIA_IMAGES
            )
            else -> listOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun hasGrantedPhotoAccess(
        sdkInt: Int = Build.VERSION.SDK_INT,
        grantResults: Map<String, Boolean>
    ): Boolean {
        return when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                grantResults[Manifest.permission.READ_MEDIA_IMAGES] == true ||
                    grantResults[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true
            }
            sdkInt == Build.VERSION_CODES.TIRAMISU -> {
                grantResults[Manifest.permission.READ_MEDIA_IMAGES] == true
            }
            else -> {
                grantResults[Manifest.permission.READ_EXTERNAL_STORAGE] == true
            }
        }
    }

    fun hasUsablePhotoAccess(context: Context): Boolean {
        val perms = requiredPhotoPermissionsForSdk(Build.VERSION.SDK_INT)
        val map = perms.associateWith { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
        return hasGrantedPhotoAccess(Build.VERSION.SDK_INT, map)
    }

    fun openAppPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

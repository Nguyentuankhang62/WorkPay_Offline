package com.workpay.offline.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Bộ Vector Icons thuần định nghĩa trực tiếp bằng Path, giúp tránh kéo thư viện material-icons-extended (~10MB)
 * và đảm bảo kích thước APK siêu nhẹ.
 */
object WorkPayIcons {

    val Timer: ImageVector by lazy {
        vectorIcon("Timer") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15f, 1f); horizontalLineTo(9f); verticalLineTo(3f); horizontalLineTo(15f); close()
                moveTo(11f, 14f); horizontalLineTo(13f); verticalLineTo(8f); horizontalLineTo(11f); close()
                moveTo(19.03f, 7.39f); lineTo(20.45f, 5.97f)
                curveTo(20f, 5.46f, 19.55f, 5f, 19.04f, 4.56f); lineTo(17.62f, 5.98f)
                curveTo(16.07f, 4.74f, 14.12f, 4f, 12f, 4f)
                curveTo(7.03f, 4f, 3f, 8.03f, 3f, 13f)
                reflectiveCurveTo(7.02f, 22f, 12f, 22f)
                reflectiveCurveTo(21f, 17.97f, 21f, 13f)
                curveTo(21f, 10.88f, 20.26f, 8.93f, 19.03f, 7.39f); close()
                moveTo(12f, 20f)
                curveTo(8.13f, 20f, 5f, 16.87f, 5f, 13f)
                reflectiveCurveTo(8.13f, 6f, 12f, 6f)
                reflectiveCurveTo(19f, 9.13f, 19f, 13f)
                reflectiveCurveTo(15.87f, 20f, 12f, 20f); close()
            }
        }
    }

    val Calendar: ImageVector by lazy {
        vectorIcon("Calendar") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 4f); horizontalLineTo(18f); verticalLineTo(2f); horizontalLineTo(16f); verticalLineTo(4f)
                horizontalLineTo(8f); verticalLineTo(2f); horizontalLineTo(6f); verticalLineTo(4f); horizontalLineTo(5f)
                curveTo(3.89f, 4f, 3.01f, 4.9f, 3.01f, 6f); lineTo(3f, 20f)
                curveTo(3f, 21.1f, 3.89f, 22f, 5f, 22f); horizontalLineTo(19f)
                curveTo(20.1f, 22f, 21f, 21.1f, 21f, 20f); verticalLineTo(6f)
                curveTo(21f, 4.9f, 20.1f, 4f, 19f, 4f); close()
                moveTo(19f, 20f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineTo(19f); verticalLineTo(20f); close()
                moveTo(19f, 8f); horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(19f); verticalLineTo(8f); close()
            }
        }
    }

    val Wallet: ImageVector by lazy {
        vectorIcon("Wallet") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(21f, 18f); verticalLineTo(19f)
                curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f); horizontalLineTo(5f)
                curveTo(3.89f, 21f, 3f, 20.1f, 3f, 19f); verticalLineTo(5f)
                curveTo(3f, 3.9f, 3.89f, 3f, 5f, 3f); horizontalLineTo(19f)
                curveTo(20.1f, 3f, 21f, 3.9f, 21f, 5f); verticalLineTo(6f); horizontalLineTo(12f)
                curveTo(10.89f, 6f, 10f, 6.9f, 10f, 8f); verticalLineTo(16f)
                curveTo(10f, 17.1f, 10.89f, 18f, 12f, 18f); horizontalLineTo(21f); close()
                moveTo(12f, 16f); horizontalLineTo(22f); verticalLineTo(8f); horizontalLineTo(12f); verticalLineTo(16f); close()
                moveTo(16f, 13.5f)
                curveTo(15.17f, 13.5f, 14.5f, 12.83f, 14.5f, 12f)
                reflectiveCurveTo(15.17f, 10.5f, 16f, 10.5f)
                reflectiveCurveTo(17.5f, 11.17f, 17.5f, 12f)
                reflectiveCurveTo(16.83f, 13.5f, 16f, 13.5f); close()
            }
        }
    }

    val Briefcase: ImageVector by lazy {
        vectorIcon("Briefcase") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 6f); horizontalLineTo(16f); verticalLineTo(4f)
                curveTo(16f, 2.89f, 15.11f, 2f, 14f, 2f); horizontalLineTo(10f)
                curveTo(8.89f, 2f, 8f, 2.89f, 8f, 4f); verticalLineTo(6f); horizontalLineTo(4f)
                curveTo(2.89f, 6f, 2.01f, 6.89f, 2.01f, 8f); lineTo(2f, 19f)
                curveTo(2f, 20.11f, 2.89f, 21f, 4f, 21f); horizontalLineTo(20f)
                curveTo(21.11f, 21f, 22f, 20.11f, 22f, 19f); verticalLineTo(8f)
                curveTo(22f, 6.89f, 21.11f, 6f, 20f, 6f); close()
                moveTo(14f, 6f); horizontalLineTo(10f); verticalLineTo(4f); horizontalLineTo(14f); verticalLineTo(6f); close()
            }
        }
    }

    val Plus: ImageVector by lazy {
        vectorIcon("Plus") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 13f); horizontalLineTo(13f); verticalLineTo(19f); horizontalLineTo(11f)
                verticalLineTo(13f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(11f)
                verticalLineTo(5f); horizontalLineTo(13f); verticalLineTo(11f); horizontalLineTo(19f); close()
            }
        }
    }

    val Check: ImageVector by lazy {
        vectorIcon("Check") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 16.17f); lineTo(4.83f, 12f); lineTo(3.41f, 13.41f); lineTo(9f, 19f)
                lineTo(21f, 7f); lineTo(19.59f, 5.59f); close()
            }
        }
    }

    val Warning: ImageVector by lazy {
        vectorIcon("Warning") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(1f, 21f); horizontalLineTo(23f); lineTo(12f, 2f); lineTo(1f, 21f); close()
                moveTo(13f, 18f); horizontalLineTo(11f); verticalLineTo(16f); horizontalLineTo(13f); verticalLineTo(18f); close()
                moveTo(13f, 14f); horizontalLineTo(11f); verticalLineTo(10f); horizontalLineTo(13f); verticalLineTo(14f); close()
            }
        }
    }

    val Edit: ImageVector by lazy {
        vectorIcon("Edit") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineTo(6.75f); lineTo(17.81f, 9.94f)
                lineTo(14.06f, 6.19f); lineTo(3f, 17.25f); close()
                moveTo(20.71f, 7.04f)
                curveTo(21.1f, 6.65f, 21.1f, 6.02f, 20.71f, 5.63f); lineTo(18.37f, 3.29f)
                curveTo(17.98f, 2.9f, 17.35f, 2.9f, 16.96f, 3.29f); lineTo(15.13f, 5.12f)
                lineTo(18.88f, 8.87f); lineTo(20.71f, 7.04f); close()
            }
        }
    }

    val Delete: ImageVector by lazy {
        vectorIcon("Delete") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 19f)
                curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f); horizontalLineTo(16f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f); verticalLineTo(7f); horizontalLineTo(6f); verticalLineTo(19f); close()
                moveTo(19f, 4f); horizontalLineTo(15.5f); lineTo(14.5f, 3f); horizontalLineTo(9.5f)
                lineTo(8.5f, 4f); horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(19f); verticalLineTo(4f); close()
            }
        }
    }

    val Lock: ImageVector by lazy {
        vectorIcon("Lock") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f)
                curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f)
                reflectiveCurveTo(7f, 3.24f, 7f, 6f); verticalLineTo(8f); horizontalLineTo(6f)
                curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f); verticalLineTo(20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f)
                curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
                moveTo(12f, 17f)
                curveTo(10.9f, 17f, 10f, 16.1f, 10f, 15f)
                reflectiveCurveTo(10.9f, 13f, 12f, 13f)
                reflectiveCurveTo(14f, 13.9f, 14f, 15f)
                reflectiveCurveTo(13.1f, 17f, 12f, 17f); close()
                moveTo(15.1f, 8f); horizontalLineTo(8.9f); verticalLineTo(6f)
                curveTo(8.9f, 4.29f, 10.29f, 2.9f, 12f, 2.9f)
                reflectiveCurveTo(15.1f, 4.29f, 15.1f, 6f); verticalLineTo(8f); close()
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        vectorIcon("ChevronLeft") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15.41f, 7.41f); lineTo(14f, 6f); lineTo(8f, 12f); lineTo(14f, 18f)
                lineTo(15.41f, 16.59f); lineTo(10.83f, 12f); close()
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        vectorIcon("ChevronRight") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(10f, 6f); lineTo(8.59f, 7.41f); lineTo(13.17f, 12f)
                lineTo(8.59f, 16.59f); lineTo(10f, 18f); lineTo(16f, 12f); close()
            }
        }
    }

    val Download: ImageVector by lazy {
        vectorIcon("Download") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f)
                verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); lineTo(19f, 9f); close()
                moveTo(5f, 18f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(5f); close()
            }
        }
    }

    val Upload: ImageVector by lazy {
        vectorIcon("Upload") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 16f); horizontalLineTo(15f); verticalLineTo(10f); horizontalLineTo(19f)
                lineTo(12f, 3f); lineTo(5f, 10f); horizontalLineTo(9f); verticalLineTo(16f); close()
                moveTo(5f, 18f); horizontalLineTo(19f); verticalLineTo(20f); horizontalLineTo(5f); verticalLineTo(18f); close()
            }
        }
    }

    private inline fun vectorIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }
}

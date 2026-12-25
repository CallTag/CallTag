package id.calltag.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Kumpulan ikon vektor 24×24 ringan bergaya garis bersih (stroke 2dp, rounded cap/join)
 * agar aplikasi tidak perlu menarik dependensi berat `material-icons-extended`.
 */
object CallTagIcons {

    private fun strokeIcon(
        name: String,
        strokeWidth: Float = 2f,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

    private fun PathBuilder.circlePath(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, false, true, cx + r, cy)
        arcTo(r, r, 0f, false, true, cx - r, cy)
        close()
    }

    private fun PathBuilder.roundRectPath(x: Float, y: Float, w: Float, h: Float, r: Float) {
        moveTo(x + r, y)
        lineTo(x + w - r, y)
        arcTo(r, r, 0f, false, true, x + w, y + r)
        lineTo(x + w, y + h - r)
        arcTo(r, r, 0f, false, true, x + w - r, y + h)
        lineTo(x + r, y + h)
        arcTo(r, r, 0f, false, true, x, y + h - r)
        lineTo(x, y + r)
        arcTo(r, r, 0f, false, true, x + r, y)
        close()
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            moveTo(12f, 22f)
            curveTo(12f, 22f, 20f, 18f, 20f, 12f)
            lineTo(20f, 5f)
            lineTo(12f, 2f)
            lineTo(4f, 5f)
            lineTo(4f, 12f)
            curveTo(4f, 18f, 12f, 22f, 12f, 22f)
            close()
        }
    }

    val ShieldCheck: ImageVector by lazy {
        strokeIcon("ShieldCheck") {
            moveTo(12f, 22f)
            curveTo(12f, 22f, 20f, 18f, 20f, 12f)
            lineTo(20f, 5f)
            lineTo(12f, 2f)
            lineTo(4f, 5f)
            lineTo(4f, 12f)
            curveTo(4f, 18f, 12f, 22f, 12f, 22f)
            close()
            moveTo(9f, 12f)
            lineTo(11f, 14f)
            lineTo(15f, 10f)
        }
    }

    val ShieldOff: ImageVector by lazy {
        strokeIcon("ShieldOff") {
            moveTo(12f, 22f)
            curveTo(12f, 22f, 20f, 18f, 20f, 12f)
            lineTo(20f, 5f)
            lineTo(12f, 2f)
            lineTo(4f, 5f)
            lineTo(4f, 12f)
            curveTo(4f, 18f, 12f, 22f, 12f, 22f)
            close()
            moveTo(9.5f, 9.5f)
            lineTo(14.5f, 14.5f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            moveTo(21f, 12.79f)
            arcTo(9f, 9f, 0f, true, true, 11.21f, 3f)
            arcTo(7f, 7f, 0f, false, false, 21f, 12.79f)
            close()
        }
    }

    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            moveTo(18f, 8f)
            arcTo(6f, 6f, 0f, false, false, 6f, 8f)
            curveTo(6f, 15f, 3f, 17f, 3f, 17f)
            lineTo(21f, 17f)
            curveTo(21f, 17f, 18f, 15f, 18f, 8f)
            moveTo(13.73f, 21f)
            arcTo(2f, 2f, 0f, false, true, 10.27f, 21f)
        }
    }

    val BellOff: ImageVector by lazy {
        strokeIcon("BellOff") {
            moveTo(13.73f, 21f)
            arcTo(2f, 2f, 0f, false, true, 10.27f, 21f)
            moveTo(18.63f, 13f)
            arcTo(17.89f, 17.89f, 0f, false, true, 18f, 8f)
            moveTo(6.26f, 6.26f)
            arcTo(5.86f, 5.86f, 0f, false, false, 6f, 8f)
            curveTo(6f, 15f, 3f, 17f, 3f, 17f)
            lineTo(17f, 17f)
            moveTo(18f, 8f)
            arcTo(6f, 6f, 0f, false, false, 9.33f, 2.67f)
            moveTo(2f, 2f)
            lineTo(22f, 22f)
        }
    }

    val PhoneOff: ImageVector by lazy {
        strokeIcon("PhoneOff") {
            moveTo(10.68f, 13.31f)
            arcTo(16f, 16f, 0f, false, false, 14.09f, 16.72f)
            lineTo(15.36f, 15.45f)
            arcTo(2f, 2f, 0f, false, true, 17.47f, 15f)
            arcTo(12.84f, 12.84f, 0f, false, false, 20.28f, 15.45f)
            arcTo(2f, 2f, 0f, false, true, 22f, 17.45f)
            lineTo(22f, 20f)
            arcTo(2f, 2f, 0f, false, true, 19.82f, 22f)
            arcTo(19.79f, 19.79f, 0f, false, true, 11.19f, 18.93f)
            moveTo(5.4f, 10.6f)
            arcTo(19.79f, 19.79f, 0f, false, true, 2f, 4.18f)
            arcTo(2f, 2f, 0f, false, true, 4f, 2f)
            lineTo(7f, 2f)
            arcTo(2f, 2f, 0f, false, true, 9f, 3.72f)
            arcTo(12.84f, 12.84f, 0f, false, false, 9.45f, 6.53f)
            arcTo(2f, 2f, 0f, false, true, 9f, 8.64f)
            lineTo(7.73f, 9.91f)
            moveTo(22f, 2f)
            lineTo(2f, 22f)
        }
    }

    val Repeat: ImageVector by lazy {
        strokeIcon("Repeat") {
            moveTo(17f, 1f)
            lineTo(21f, 5f)
            lineTo(17f, 9f)
            moveTo(3f, 11f)
            lineTo(3f, 9f)
            arcTo(4f, 4f, 0f, false, true, 7f, 5f)
            lineTo(21f, 5f)
            moveTo(7f, 23f)
            lineTo(3f, 19f)
            lineTo(7f, 15f)
            moveTo(21f, 13f)
            lineTo(21f, 15f)
            arcTo(4f, 4f, 0f, false, true, 17f, 19f)
            lineTo(3f, 19f)
        }
    }

    val Truck: ImageVector by lazy {
        strokeIcon("Truck") {
            moveTo(1f, 3f)
            lineTo(15f, 3f)
            lineTo(15f, 16f)
            lineTo(1f, 16f)
            close()
            moveTo(15f, 8f)
            lineTo(20f, 8f)
            lineTo(23f, 11f)
            lineTo(23f, 16f)
            lineTo(15f, 16f)
            close()
            circlePath(5.5f, 18.5f, 2.5f)
            circlePath(18.5f, 18.5f, 2.5f)
        }
    }

    val Database: ImageVector by lazy {
        strokeIcon("Database") {
            moveTo(3f, 5f)
            arcTo(9f, 3f, 0f, true, true, 21f, 5f)
            arcTo(9f, 3f, 0f, true, true, 3f, 5f)
            moveTo(21f, 12f)
            curveTo(21f, 13.66f, 17f, 15f, 12f, 15f)
            curveTo(7f, 15f, 3f, 13.66f, 3f, 12f)
            moveTo(3f, 5f)
            lineTo(3f, 19f)
            curveTo(3f, 20.66f, 7f, 22f, 12f, 22f)
            curveTo(17f, 22f, 21f, 20.66f, 21f, 19f)
            lineTo(21f, 5f)
        }
    }

    val Eye: ImageVector by lazy {
        strokeIcon("Eye") {
            moveTo(1f, 12f)
            curveTo(1f, 12f, 5f, 4f, 12f, 4f)
            curveTo(19f, 4f, 23f, 12f, 23f, 12f)
            curveTo(23f, 12f, 19f, 20f, 12f, 20f)
            curveTo(5f, 20f, 1f, 12f, 1f, 12f)
            close()
            circlePath(12f, 12f, 3f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            moveTo(3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 6f, 5.3f)
            lineTo(3f, 8f)
            moveTo(3f, 3f)
            lineTo(3f, 8f)
            lineTo(8f, 8f)
            moveTo(12f, 7f)
            lineTo(12f, 12f)
            lineTo(15f, 15f)
        }
    }

    val Flag: ImageVector by lazy {
        strokeIcon("Flag") {
            moveTo(4f, 15f)
            curveTo(4f, 15f, 5f, 14f, 8f, 14f)
            curveTo(11f, 14f, 13f, 16f, 16f, 16f)
            curveTo(19f, 16f, 20f, 15f, 20f, 15f)
            lineTo(20f, 3f)
            curveTo(20f, 3f, 19f, 4f, 16f, 4f)
            curveTo(13f, 4f, 11f, 2f, 8f, 2f)
            curveTo(5f, 2f, 4f, 3f, 4f, 3f)
            close()
            moveTo(4f, 22f)
            lineTo(4f, 15f)
        }
    }

    val Tag: ImageVector by lazy {
        strokeIcon("Tag") {
            moveTo(20.59f, 13.41f)
            lineTo(13.42f, 20.58f)
            arcTo(2f, 2f, 0f, false, true, 10.59f, 20.58f)
            lineTo(2f, 12f)
            lineTo(2f, 2f)
            lineTo(12f, 2f)
            lineTo(20.59f, 10.59f)
            arcTo(2f, 2f, 0f, false, true, 20.59f, 13.41f)
            close()
            moveTo(7f, 7f)
            lineTo(7.01f, 7f)
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            roundRectPath(9f, 9f, 13f, 13f, 2f)
            moveTo(5f, 15f)
            lineTo(4f, 15f)
            arcTo(2f, 2f, 0f, false, true, 2f, 13f)
            lineTo(2f, 4f)
            arcTo(2f, 2f, 0f, false, true, 4f, 2f)
            lineTo(13f, 2f)
            arcTo(2f, 2f, 0f, false, true, 15f, 4f)
            lineTo(15f, 5f)
        }
    }

    val Paste: ImageVector by lazy {
        strokeIcon("Paste") {
            moveTo(16f, 4f)
            lineTo(18f, 4f)
            arcTo(2f, 2f, 0f, false, true, 20f, 6f)
            lineTo(20f, 20f)
            arcTo(2f, 2f, 0f, false, true, 18f, 22f)
            lineTo(6f, 22f)
            arcTo(2f, 2f, 0f, false, true, 4f, 20f)
            lineTo(4f, 6f)
            arcTo(2f, 2f, 0f, false, true, 6f, 4f)
            lineTo(8f, 4f)
            roundRectPath(8f, 2f, 8f, 4f, 1f)
        }
    }

    val MessageCircle: ImageVector by lazy {
        strokeIcon("MessageCircle") {
            moveTo(21f, 11.5f)
            arcTo(8.38f, 8.38f, 0f, false, true, 20.1f, 15.3f)
            arcTo(8.5f, 8.5f, 0f, false, true, 12.5f, 20f)
            arcTo(8.38f, 8.38f, 0f, false, true, 8.7f, 19.1f)
            lineTo(3f, 21f)
            lineTo(4.9f, 15.3f)
            arcTo(8.38f, 8.38f, 0f, false, true, 4f, 11.5f)
            arcTo(8.5f, 8.5f, 0f, false, true, 8.7f, 3.9f)
            arcTo(8.38f, 8.38f, 0f, false, true, 12.5f, 3f)
            lineTo(13f, 3f)
            arcTo(8.48f, 8.48f, 0f, false, true, 21f, 11f)
            close()
        }
    }

    val Smartphone: ImageVector by lazy {
        strokeIcon("Smartphone") {
            roundRectPath(5f, 2f, 14f, 20f, 2f)
            moveTo(12f, 18f)
            lineTo(12.01f, 18f)
        }
    }

    val Edit: ImageVector by lazy {
        strokeIcon("Edit") {
            moveTo(17f, 3f)
            arcTo(2.83f, 2.83f, 0f, true, true, 21f, 7f)
            lineTo(7.5f, 20.5f)
            lineTo(2f, 22f)
            lineTo(3.5f, 16.5f)
            close()
        }
    }

    val Clock: ImageVector by lazy {
        strokeIcon("Clock") {
            circlePath(12f, 12f, 9f)
            moveTo(12f, 7f)
            lineTo(12f, 12f)
            lineTo(15f, 14f)
        }
    }

    val Flame: ImageVector by lazy {
        strokeIcon("Flame") {
            moveTo(12f, 22f)
            curveTo(16f, 22f, 19f, 19f, 19f, 15f)
            curveTo(19f, 11.5f, 16.5f, 9f, 15f, 7f)
            curveTo(15f, 9f, 14f, 10f, 13f, 10f)
            curveTo(13f, 6f, 11f, 3f, 9f, 2f)
            curveTo(9f, 5f, 5f, 9f, 5f, 15f)
            curveTo(5f, 19f, 8f, 22f, 12f, 22f)
            close()
        }
    }

    val MedicalCross: ImageVector by lazy {
        strokeIcon("MedicalCross") {
            moveTo(9f, 4f)
            lineTo(15f, 4f)
            lineTo(15f, 9f)
            lineTo(20f, 9f)
            lineTo(20f, 15f)
            lineTo(15f, 15f)
            lineTo(15f, 20f)
            lineTo(9f, 20f)
            lineTo(9f, 15f)
            lineTo(4f, 15f)
            lineTo(4f, 9f)
            lineTo(9f, 9f)
            close()
        }
    }

    val Lifebuoy: ImageVector by lazy {
        strokeIcon("Lifebuoy") {
            circlePath(12f, 12f, 9f)
            circlePath(12f, 12f, 4f)
            moveTo(5.64f, 5.64f)
            lineTo(9.17f, 9.17f)
            moveTo(14.83f, 14.83f)
            lineTo(18.36f, 18.36f)
            moveTo(18.36f, 5.64f)
            lineTo(14.83f, 9.17f)
            moveTo(9.17f, 14.83f)
            lineTo(5.64f, 18.36f)
        }
    }

    val Zap: ImageVector by lazy {
        strokeIcon("Zap") {
            moveTo(13f, 2f)
            lineTo(3f, 14f)
            lineTo(12f, 14f)
            lineTo(11f, 22f)
            lineTo(21f, 10f)
            lineTo(12f, 10f)
            close()
        }
    }

    val Road: ImageVector by lazy {
        strokeIcon("Road") {
            moveTo(7f, 3f)
            lineTo(3f, 21f)
            moveTo(17f, 3f)
            lineTo(21f, 21f)
            moveTo(12f, 4f)
            lineTo(12f, 7f)
            moveTo(12f, 10.5f)
            lineTo(12f, 13.5f)
            moveTo(12f, 17f)
            lineTo(12f, 20f)
        }
    }

    val MapPin: ImageVector by lazy {
        strokeIcon("MapPin") {
            moveTo(21f, 10f)
            curveTo(21f, 17f, 12f, 23f, 12f, 23f)
            curveTo(12f, 23f, 3f, 17f, 3f, 10f)
            arcTo(9f, 9f, 0f, true, true, 21f, 10f)
            close()
            circlePath(12f, 10f, 3f)
        }
    }

    val Crosshair: ImageVector by lazy {
        strokeIcon("Crosshair") {
            circlePath(12f, 12f, 7f)
            moveTo(12f, 2f)
            lineTo(12f, 5f)
            moveTo(12f, 19f)
            lineTo(12f, 22f)
            moveTo(2f, 12f)
            lineTo(5f, 12f)
            moveTo(19f, 12f)
            lineTo(22f, 12f)
            circlePath(12f, 12f, 1.5f)
        }
    }

    val Siren: ImageVector by lazy {
        strokeIcon("Siren") {
            moveTo(7f, 18f)
            lineTo(7f, 12f)
            arcTo(5f, 5f, 0f, true, true, 17f, 12f)
            lineTo(17f, 18f)
            moveTo(5f, 21f)
            lineTo(19f, 21f)
            lineTo(19f, 18f)
            lineTo(5f, 18f)
            close()
            moveTo(12f, 2f)
            lineTo(12f, 4f)
            moveTo(4.93f, 4.93f)
            lineTo(6.34f, 6.34f)
            moveTo(19.07f, 4.93f)
            lineTo(17.66f, 6.34f)
            moveTo(2f, 12f)
            lineTo(4f, 12f)
            moveTo(20f, 12f)
            lineTo(22f, 12f)
        }
    }

    val Building: ImageVector by lazy {
        strokeIcon("Building") {
            moveTo(3f, 21f)
            lineTo(21f, 21f)
            moveTo(5f, 21f)
            lineTo(5f, 10f)
            moveTo(19f, 21f)
            lineTo(19f, 10f)
            moveTo(9f, 21f)
            lineTo(9f, 14f)
            moveTo(15f, 21f)
            lineTo(15f, 14f)
            moveTo(12f, 21f)
            lineTo(12f, 14f)
            moveTo(2f, 10f)
            lineTo(12f, 3f)
            lineTo(22f, 10f)
            close()
        }
    }

    val ExternalLink: ImageVector by lazy {
        strokeIcon("ExternalLink") {
            moveTo(18f, 13f)
            lineTo(18f, 19f)
            arcTo(2f, 2f, 0f, false, true, 16f, 21f)
            lineTo(5f, 21f)
            arcTo(2f, 2f, 0f, false, true, 3f, 19f)
            lineTo(3f, 8f)
            arcTo(2f, 2f, 0f, false, true, 5f, 6f)
            lineTo(11f, 6f)
            moveTo(15f, 3f)
            lineTo(21f, 3f)
            lineTo(21f, 9f)
            moveTo(10f, 14f)
            lineTo(21f, 3f)
        }
    }

    val Calendar: ImageVector by lazy {
        strokeIcon("Calendar") {
            roundRectPath(3f, 4f, 18f, 18f, 2f)
            moveTo(16f, 2f)
            lineTo(16f, 6f)
            moveTo(8f, 2f)
            lineTo(8f, 6f)
            moveTo(3f, 10f)
            lineTo(21f, 10f)
        }
    }

    val ImagePhoto: ImageVector by lazy {
        strokeIcon("ImagePhoto") {
            roundRectPath(3f, 3f, 18f, 18f, 2f)
            circlePath(8.5f, 8.5f, 1.5f)
            moveTo(21f, 15f)
            lineTo(16f, 10f)
            lineTo(5f, 21f)
        }
    }

    val Users: ImageVector by lazy {
        strokeIcon("Users") {
            circlePath(9f, 7f, 4f)
            moveTo(2f, 21f)
            lineTo(2f, 19f)
            arcTo(4f, 4f, 0f, false, true, 6f, 15f)
            lineTo(12f, 15f)
            arcTo(4f, 4f, 0f, false, true, 16f, 19f)
            lineTo(16f, 21f)
            moveTo(16f, 3.13f)
            arcTo(4f, 4f, 0f, false, true, 16f, 10.87f)
            moveTo(22f, 21f)
            lineTo(22f, 19f)
            arcTo(4f, 4f, 0f, false, false, 19f, 15.13f)
        }
    }

    val UserCheck: ImageVector by lazy {
        strokeIcon("UserCheck") {
            circlePath(8.5f, 7f, 4f)
            moveTo(2f, 21f)
            lineTo(2f, 19f)
            arcTo(4f, 4f, 0f, false, true, 6f, 15f)
            lineTo(11f, 15f)
            arcTo(4f, 4f, 0f, false, true, 15f, 19f)
            lineTo(15f, 21f)
            moveTo(16f, 11f)
            lineTo(18f, 13f)
            lineTo(22f, 9f)
        }
    }

    val Palette: ImageVector by lazy {
        strokeIcon("Palette") {
            moveTo(12f, 2f)
            arcTo(10f, 10f, 0f, true, false, 22f, 12f)
            curveTo(22f, 10.34f, 20.66f, 9f, 19f, 9f)
            lineTo(17f, 9f)
            arcTo(2f, 2f, 0f, false, true, 15f, 7f)
            lineTo(15f, 5f)
            arcTo(3f, 3f, 0f, false, false, 12f, 2f)
            close()
            moveTo(7.5f, 10.5f)
            lineTo(7.51f, 10.5f)
            moveTo(10.5f, 7.5f)
            lineTo(10.51f, 7.5f)
            moveTo(7.5f, 14.5f)
            lineTo(7.51f, 14.5f)
        }
    }

    val BookOpen: ImageVector by lazy {
        strokeIcon("BookOpen") {
            moveTo(2f, 3f)
            lineTo(8f, 3f)
            arcTo(4f, 4f, 0f, false, true, 12f, 7f)
            lineTo(12f, 21f)
            arcTo(3f, 3f, 0f, false, false, 9f, 18f)
            lineTo(2f, 18f)
            close()
            moveTo(22f, 3f)
            lineTo(16f, 3f)
            arcTo(4f, 4f, 0f, false, false, 12f, 7f)
            lineTo(12f, 21f)
            arcTo(3f, 3f, 0f, false, true, 15f, 18f)
            lineTo(22f, 18f)
            close()
        }
    }

    val Share2: ImageVector by lazy {
        strokeIcon("Share2") {
            circlePath(18f, 5f, 3f)
            circlePath(6f, 12f, 3f)
            circlePath(18f, 19f, 3f)
            moveTo(8.59f, 13.51f)
            lineTo(15.42f, 17.49f)
            moveTo(15.41f, 6.51f)
            lineTo(8.59f, 10.49f)
        }
    }

    val Download: ImageVector by lazy {
        strokeIcon("Download") {
            moveTo(21f, 15f)
            lineTo(21f, 19f)
            arcTo(2f, 2f, 0f, false, true, 19f, 21f)
            lineTo(5f, 21f)
            arcTo(2f, 2f, 0f, false, true, 3f, 19f)
            lineTo(3f, 15f)
            moveTo(7f, 10f)
            lineTo(12f, 15f)
            lineTo(17f, 10f)
            moveTo(12f, 15f)
            lineTo(12f, 3f)
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            roundRectPath(4f, 11f, 16f, 10f, 2f)
            moveTo(8f, 11f)
            lineTo(8f, 7f)
            arcTo(4f, 4f, 0f, false, true, 16f, 7f)
            lineTo(16f, 11f)
        }
    }

    val FileWarning: ImageVector by lazy {
        strokeIcon("FileWarning") {
            moveTo(14f, 2f)
            lineTo(6f, 2f)
            arcTo(2f, 2f, 0f, false, false, 4f, 4f)
            lineTo(4f, 20f)
            arcTo(2f, 2f, 0f, false, false, 6f, 22f)
            lineTo(18f, 22f)
            arcTo(2f, 2f, 0f, false, false, 20f, 20f)
            lineTo(20f, 8f)
            close()
            moveTo(14f, 2f)
            lineTo(14f, 8f)
            lineTo(20f, 8f)
            moveTo(12f, 11f)
            lineTo(12f, 15f)
            moveTo(12f, 18f)
            lineTo(12.01f, 18f)
        }
    }

    val Banknote: ImageVector by lazy {
        strokeIcon("Banknote") {
            roundRectPath(2f, 6f, 20f, 12f, 2f)
            circlePath(12f, 12f, 2.5f)
            moveTo(6f, 12f)
            lineTo(6.01f, 12f)
            moveTo(18f, 12f)
            lineTo(18.01f, 12f)
        }
    }

    val Ban: ImageVector by lazy {
        strokeIcon("Ban") {
            circlePath(12f, 12f, 9f)
            moveTo(5.64f, 5.64f)
            lineTo(18.36f, 18.36f)
        }
    }

    val Megaphone: ImageVector by lazy {
        strokeIcon("Megaphone") {
            moveTo(3f, 11f)
            lineTo(3f, 13f)
            arcTo(2f, 2f, 0f, false, false, 5f, 15f)
            lineTo(7f, 15f)
            lineTo(18f, 20f)
            lineTo(18f, 4f)
            lineTo(7f, 9f)
            lineTo(5f, 9f)
            arcTo(2f, 2f, 0f, false, false, 3f, 11f)
            close()
            moveTo(7f, 15f)
            lineTo(8.5f, 20f)
        }
    }

    val WifiOff: ImageVector by lazy {
        strokeIcon("WifiOff") {
            moveTo(2f, 2f)
            lineTo(22f, 22f)
            moveTo(8.5f, 16.5f)
            arcTo(5f, 5f, 0f, false, true, 15.5f, 16.5f)
            moveTo(5f, 12.86f)
            arcTo(10f, 10f, 0f, false, true, 10.17f, 10.17f)
            moveTo(16.72f, 11.06f)
            arcTo(10.94f, 10.94f, 0f, false, true, 19f, 12.55f)
            moveTo(1.42f, 9f)
            arcTo(16f, 16f, 0f, false, true, 6.12f, 6.12f)
            moveTo(10.71f, 5.05f)
            arcTo(16f, 16f, 0f, false, true, 22.58f, 9f)
            moveTo(12f, 20f)
            lineTo(12.01f, 20f)
        }
    }

    val ArrowRight: ImageVector by lazy {
        strokeIcon("ArrowRight") {
            moveTo(5f, 12f)
            lineTo(19f, 12f)
            moveTo(12f, 5f)
            lineTo(19f, 12f)
            lineTo(12f, 19f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check", strokeWidth = 2.4f) {
            moveTo(20f, 6f)
            lineTo(9f, 17f)
            lineTo(4f, 12f)
        }
    }
}

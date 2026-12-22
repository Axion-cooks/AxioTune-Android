package com.axiotune.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Minimal crisp vector icons — avoids bundling 6–10 MB material-icons-extended.
 */
object AxioIcons {
    private val white = SolidColor(Color.White)

    private fun stroked(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    val Home: ImageVector by lazy {
        stroked("Home") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 11f); lineTo(12f, 3f); lineTo(21f, 11f); lineTo(21f, 20f)
                quadTo(21f, 21f, 20f, 21f); lineTo(15f, 21f); lineTo(15f, 14f)
                lineTo(9f, 14f); lineTo(9f, 21f); lineTo(4f, 21f)
                quadTo(3f, 21f, 3f, 20f); close()
            }
        }
    }

    val Grid: ImageVector by lazy {
        stroked("Grid") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
                moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
                moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
                moveTo(14f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(14f, 20f); close()
            }
        }
    }

    val Library: ImageVector by lazy {
        stroked("Library") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 18f); lineTo(9f, 6f); lineTo(19f, 4f); lineTo(19f, 16f)
                moveTo(9f, 18f); arcTo(3f, 3f, 0f, true, true, 3f, 18f); arcTo(3f, 3f, 0f, true, true, 9f, 18f)
                moveTo(19f, 16f); arcTo(3f, 3f, 0f, true, true, 13f, 16f); arcTo(3f, 3f, 0f, true, true, 19f, 16f)
            }
        }
    }

    val Search: ImageVector by lazy {
        stroked("Search") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(18f, 11f); arcTo(7f, 7f, 0f, true, true, 4f, 11f); arcTo(7f, 7f, 0f, true, true, 18f, 11f)
                moveTo(20.5f, 20.5f); lineTo(16f, 16f)
            }
        }
    }

    val Play: ImageVector by lazy {
        stroked("Play") {
            path(fill = white) {
                moveTo(7f, 4f); lineTo(20f, 12f); lineTo(7f, 20f); close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        stroked("Pause") {
            path(fill = white) {
                moveTo(6f, 4f); lineTo(10f, 4f); lineTo(10f, 20f); lineTo(6f, 20f); close()
                moveTo(14f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(14f, 20f); close()
            }
        }
    }

    val Next: ImageVector by lazy {
        stroked("Next") {
            path(fill = white) {
                moveTo(5f, 5f); lineTo(15f, 12f); lineTo(5f, 19f); close()
                moveTo(17.5f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(17.5f, 19f); close()
            }
        }
    }

    val Prev: ImageVector by lazy {
        stroked("Prev") {
            path(fill = white) {
                moveTo(19f, 5f); lineTo(9f, 12f); lineTo(19f, 19f); close()
                moveTo(4f, 5f); lineTo(6.5f, 5f); lineTo(6.5f, 19f); lineTo(4f, 19f); close()
            }
        }
    }

    val HeartOutline: ImageVector by lazy {
        stroked("HeartOutline") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 20f)
                curveTo(12f, 20f, 4f, 15f, 4f, 9f)
                arcTo(4.5f, 4.5f, 0f, false, true, 12f, 6.5f)
                arcTo(4.5f, 4.5f, 0f, false, true, 20f, 9f)
                curveTo(20f, 15f, 12f, 20f, 12f, 20f); close()
            }
        }
    }

    val HeartFilled: ImageVector by lazy {
        stroked("HeartFilled") {
            path(fill = white) {
                moveTo(12f, 20f)
                curveTo(12f, 20f, 4f, 15f, 4f, 9f)
                arcTo(4.5f, 4.5f, 0f, false, true, 12f, 6.5f)
                arcTo(4.5f, 4.5f, 0f, false, true, 20f, 9f)
                curveTo(20f, 15f, 12f, 20f, 12f, 20f); close()
            }
        }
    }

    val Queue: ImageVector by lazy {
        stroked("Queue") {
            path(stroke = white, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 6f); lineTo(20f, 6f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 18f); lineTo(14f, 18f)
            }
        }
    }

    val Lyrics: ImageVector by lazy {
        stroked("Lyrics") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 16f); lineTo(9f, 16f); lineTo(4f, 20f); close()
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        stroked("Shuffle") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 6f); lineTo(7f, 6f); lineTo(17f, 18f); lineTo(21f, 18f)
                moveTo(18f, 3f); lineTo(21f, 6f); lineTo(18f, 9f)
                moveTo(18f, 15f); lineTo(21f, 18f); lineTo(18f, 21f)
                moveTo(3f, 18f); lineTo(7f, 18f); lineTo(10f, 14f)
                moveTo(14f, 10f); lineTo(17f, 6f); lineTo(21f, 6f)
            }
        }
    }

    val Repeat: ImageVector by lazy {
        stroked("Repeat") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 11f); lineTo(4f, 9f); quadTo(4f, 6f, 7f, 6f); lineTo(20f, 6f)
                moveTo(17f, 3f); lineTo(20f, 6f); lineTo(17f, 9f)
                moveTo(20f, 13f); lineTo(20f, 15f); quadTo(20f, 18f, 17f, 18f); lineTo(4f, 18f)
                moveTo(7f, 15f); lineTo(4f, 18f); lineTo(7f, 21f)
            }
        }
    }

    val Down: ImageVector by lazy {
        stroked("Down") {
            path(stroke = white, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 9f); lineTo(12f, 16f); lineTo(19f, 9f)
            }
        }
    }

    val More: ImageVector by lazy {
        stroked("More") {
            path(fill = white) {
                moveTo(7f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 3.6f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 7f, 12f)
                moveTo(13.7f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 10.3f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 13.7f, 12f)
                moveTo(20.4f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 17f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 20.4f, 12f)
            }
        }
    }

    val Download: ImageVector by lazy {
        stroked("Download") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f); lineTo(12f, 16f)
                moveTo(7f, 11f); lineTo(12f, 16f); lineTo(17f, 11f)
                moveTo(5f, 20f); lineTo(19f, 20f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        stroked("Sliders") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 21f); lineTo(4f, 14f); moveTo(4f, 10f); lineTo(4f, 3f)
                moveTo(12f, 21f); lineTo(12f, 12f); moveTo(12f, 8f); lineTo(12f, 3f)
                moveTo(20f, 21f); lineTo(20f, 16f); moveTo(20f, 12f); lineTo(20f, 3f)
                moveTo(1f, 14f); lineTo(7f, 14f); moveTo(9f, 8f); lineTo(15f, 8f); moveTo(17f, 16f); lineTo(23f, 16f)
            }
        }
    }

    val User: ImageVector by lazy {
        stroked("User") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(16f, 8f); arcTo(4f, 4f, 0f, true, true, 8f, 8f); arcTo(4f, 4f, 0f, true, true, 16f, 8f)
                moveTo(4f, 21f); curveTo(4f, 16.5f, 7.5f, 14f, 12f, 14f); curveTo(16.5f, 14f, 20f, 16.5f, 20f, 21f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        stroked("ChevronRight") {
            path(stroke = white, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f)
            }
        }
    }

    val Back: ImageVector by lazy {
        stroked("Back") {
            path(stroke = white, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        stroked("Plus") {
            path(stroke = white, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Check: ImageVector by lazy {
        stroked("Check") {
            path(stroke = white, strokeLineWidth = 2.3f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        stroked("Refresh") {
            path(stroke = white, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 12f); arcTo(8f, 8f, 0f, true, true, 17.7f, 6.3f)
                moveTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f)
            }
        }
    }

    val Sparkle: ImageVector by lazy {
        stroked("Sparkle") {
            path(stroke = white, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(14.5f, 9.5f); lineTo(21f, 12f); lineTo(14.5f, 14.5f)
                lineTo(12f, 21f); lineTo(9.5f, 14.5f); lineTo(3f, 12f); lineTo(9.5f, 9.5f); close()
            }
        }
    }
}

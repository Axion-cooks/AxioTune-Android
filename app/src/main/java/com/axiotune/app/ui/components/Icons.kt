package com.axiotune.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Unified AxioTune vector icon set:
 * Consistent 2.0px rounded strokes across outlined glyphs, crisp filled tab & transport shapes.
 */
object AxioIcons {
    private const val STROKE = 2.0f
    private val ink = SolidColor(Color.Black)

    private fun fontGlyph(name: String, pathData: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 512f, 512f)
            .addPath(pathData = addPathNodes(pathData), fill = ink)
            .build()

    // --- Tab bar (BitChord exact: solid Home house + Cupertino Grid / Library / Search) ---

    val Home: ImageVector by lazy {
        ImageVector.Builder("bc_home", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = ink, stroke = ink, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4.05f); lineTo(19.75f, 11.35f); lineTo(19.75f, 19.65f)
                lineTo(14.95f, 19.65f); lineTo(14.95f, 15.6f); lineTo(9.05f, 15.6f); lineTo(9.05f, 19.65f)
                lineTo(4.25f, 19.65f); lineTo(4.25f, 11.35f); close()
            }
        }.build()
    }

    val Grid: ImageVector by lazy {
        fontGlyph(
            "bc_tab_explore",
            "M99.5 230.24Q58.5 230.24 58.5 188.24V93.24Q58.5 51.24 99.5 51.24H197.5Q238.5 51.24 238.5 93.24V188.24Q238.5 230.24 197.5 230.24Z" +
                "M314.5 230.24Q273.5 230.24 273.5 188.24V93.24Q273.5 51.24 314.5 51.24H412.5Q453.5 51.24 453.5 93.24V188.24Q453.5 230.24 412.5 230.24Z" +
                "M99.5 445.24Q58.5 445.24 58.5 403.24V307.24Q58.5 266.24 99.5 266.24H197.5Q238.5 266.24 238.5 307.24V403.24Q238.5 445.24 197.5 445.24Z" +
                "M314.5 445.24Q273.5 445.24 273.5 403.24V307.24Q273.5 266.24 314.5 266.24H412.5Q453.5 266.24 453.5 307.24V403.24Q453.5 445.24 412.5 445.24Z"
        )
    }

    val Library: ImageVector by lazy {
        fontGlyph(
            "bc_tab_library",
            "M154 27.24Q156 0.24 185 0.24H322Q352 0.24 353 27.24Z" +
                "M116 87.24Q121 56.24 150 56.24H356Q385 56.24 390 87.24Z" +
                "M133 500.24Q66 500.24 66 434.24V187.24Q66 121.24 133 121.24H378Q446 121.24 446 187.24V434.24Q446 500.24 385 500.24Z"
        )
    }

    val Search: ImageVector by lazy {
        fontGlyph(
            "bc_tab_search",
            "M219 374.24Q151 374.24 102.5 325.74Q54 277.24 54 209.24Q54 141.24 102.5 92.74Q151 44.24 219 44.24Q287 44.24 335.5 92.74Q384 141.24 384 209.24Q384 264.24 350 309.24L451 410.24Q458 417.24 458 427.24Q458 438.24 451 445.24Q444 452.24 434 452.24Q423 452.24 416 445.24L315 343.24Q271 374.24 219 374.24Z" +
                "M128 300.24Q166 338.24 219 338.24Q272 338.24 310 300.24Q348 262.24 348 209.24Q348 156.24 310 118.24Q272 80.24 219 80.24Q166 80.24 128 118.24Q90 156.24 90 209.24Q90 262.24 128 300.24Z"
        )
    }

    // --- Transport (exact ic_player_*.xml in 960x960) ---

    val Play: ImageVector by lazy {
        ImageVector.Builder("bc_play_960", 24.dp, 24.dp, 960f, 960f).addPath(
            pathData = addPathNodes("M406.6,242.0 L699.6,433.1 A56,56 0 0 1 699.6,526.9 L406.6,718.0 A56,56 0 0 1 320.0,671.0 L320.0,289.0 A56,56 0 0 1 406.6,242.0 Z"),
            fill = ink
        ).build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder("bc_pause_960", 24.dp, 24.dp, 960f, 960f).addPath(
            pathData = addPathNodes("M325,240 L405,240 A40,40 0 0 1 445,280 L445,680 A40,40 0 0 1 405,720 L325,720 A40,40 0 0 1 285,680 L285,280 A40,40 0 0 1 325,240 Z M555,240 L635,240 A40,40 0 0 1 675,280 L675,680 A40,40 0 0 1 635,720 L555,720 A40,40 0 0 1 515,680 L515,280 A40,40 0 0 1 555,240 Z"),
            fill = ink
        ).build()
    }

    val Next: ImageVector by lazy {
        ImageVector.Builder("bc_next_960", 24.dp, 24.dp, 960f, 960f).addPath(
            pathData = addPathNodes("M144.5,207.9 L462.0,434.4 A56,56 0 0 1 462.0,525.6 L144.5,752.1 A56,56 0 0 1 55.9,706.5 L55.9,253.5 A56,56 0 0 1 144.5,207.9 Z M563.7,207.9 L881.3,434.4 A56,56 0 0 1 881.3,525.6 L563.7,752.1 A56,56 0 0 1 475.2,706.5 L475.2,253.5 A56,56 0 0 1 563.7,207.9 Z"),
            fill = ink
        ).build()
    }

    val Prev: ImageVector by lazy {
        ImageVector.Builder("bc_prev_960", 24.dp, 24.dp, 960f, 960f).addPath(
            pathData = addPathNodes("M814.2,207.9 L496.7,434.4 A56,56 0 0 0 496.7,525.6 L814.2,752.1 A56,56 0 0 0 902.7,706.5 L902.7,253.5 A56,56 0 0 0 814.2,207.9 Z M398.3,207.9 L80.7,434.4 A56,56 0 0 0 80.7,525.6 L398.3,752.1 A56,56 0 0 0 486.8,706.5 L486.8,253.5 A56,56 0 0 0 398.3,207.9 Z"),
            fill = ink
        ).build()
    }

    // --- Player Chrome & Bottom Row (exact BitChordIcons.kt) ---

    val Lyrics: ImageVector by lazy {
        ImageVector.Builder("bc_lyrics_quote", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 3.5f); lineTo(18f, 3.5f)
                quadTo(21f, 3.5f, 21f, 6.5f); lineTo(21f, 15f)
                quadTo(21f, 18f, 18f, 18f); lineTo(10f, 18f)
                lineTo(6f, 21f); lineTo(6f, 18f)
                quadTo(3f, 18f, 3f, 15f); lineTo(3f, 6.5f)
                quadTo(3f, 3.5f, 6f, 3.5f); close()
            }
            path(fill = ink) {
                for (x in listOf(7.6f, 12.8f)) {
                    moveTo(x, 8f); lineTo(x + 3f, 8f); lineTo(x + 3f, 11.1f)
                    quadTo(x + 3f, 13.2f, x + 0.5f, 13.7f)
                    lineTo(x + 0.5f, 12.3f)
                    quadTo(x + 1.7f, 12f, x + 1.7f, 11f)
                    lineTo(x, 11f); close()
                }
            }
        }.build()
    }

    val Queue: ImageVector by lazy {
        ImageVector.Builder("bc_queue", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                for (y in listOf(6f, 12f, 18f)) {
                    moveTo(8f, y); lineTo(21f, y)
                }
            }
            path(fill = ink) {
                for (y in listOf(6f, 12f, 18f)) {
                    moveTo(4.35f, y)
                    arcToRelative(1.25f, 1.25f, 0f, true, true, -2.5f, 0f)
                    arcToRelative(1.25f, 1.25f, 0f, true, true, 2.5f, 0f)
                    close()
                }
            }
        }.build()
    }

    val StarOutline: ImageVector by lazy { star("bc_star", filled = false) }
    val StarFilled: ImageVector by lazy { star("bc_star_filled", filled = true) }

    private fun star(name: String, filled: Boolean): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = ink,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                fill = if (filled) ink else null
            ) {
                moveTo(12f, 3.86f); lineTo(14.33f, 9.66f); lineTo(20.56f, 10.08f)
                lineTo(15.77f, 14.08f); lineTo(17.29f, 20.14f); lineTo(12f, 16.82f)
                lineTo(6.71f, 20.14f); lineTo(8.23f, 14.08f); lineTo(3.44f, 10.08f)
                lineTo(9.67f, 9.66f); close()
            }
        }.build()

    val HeartOutline: ImageVector by lazy { heart("bc_heart", filled = false) }
    val HeartFilled: ImageVector by lazy { heart("bc_heart_filled", filled = true) }

    private fun heart(name: String, filled: Boolean): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = ink,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                fill = if (filled) ink else null
            ) {
                moveTo(12f, 20f)
                curveTo(12f, 20f, 3.2f, 14.6f, 3.2f, 8.9f)
                arcToRelative(4.5f, 4.5f, 0f, false, true, 8.8f, -1.5f)
                arcToRelative(4.5f, 4.5f, 0f, false, true, 8.8f, 1.5f)
                curveTo(20.8f, 14.6f, 12f, 20f, 12f, 20f); close()
            }
        }.build()

    val Shuffle: ImageVector by lazy {
        ImageVector.Builder("bc_queue_shuffle", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 8.4f); lineTo(7.4f, 8.4f); lineTo(15.6f, 15.6f); lineTo(20f, 15.6f)
                moveTo(17.9f, 13.5f); lineTo(20f, 15.6f); lineTo(17.9f, 17.7f)
                moveTo(4f, 15.6f); lineTo(7.4f, 15.6f); lineTo(9.9f, 13.4f)
                moveTo(13.1f, 10.6f); lineTo(15.6f, 8.4f); lineTo(20f, 8.4f)
                moveTo(17.9f, 6.3f); lineTo(20f, 8.4f); lineTo(17.9f, 10.5f)
            }
        }.build()
    }

    val Repeat: ImageVector by lazy { repeatGlyph("bc_queue_repeat", one = false) }
    val RepeatOne: ImageVector by lazy { repeatGlyph("bc_queue_repeat_one", one = true) }

    private fun repeatGlyph(name: String, one: Boolean): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            val upperTip = if (one) 15.6f else 19.5f
            val upperShoulder = upperTip - 2.2f
            path(stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 11.2f); curveTo(4.5f, 9.4f, 5.9f, 8f, 7.7f, 8f); lineTo(upperTip, 8f)
                moveTo(upperShoulder, 5.8f); lineTo(upperTip, 8f); lineTo(upperShoulder, 10.2f)
                moveTo(19.5f, 12.8f); curveTo(19.5f, 14.6f, 18.1f, 16f, 16.3f, 16f); lineTo(4.5f, 16f)
                moveTo(6.7f, 13.8f); lineTo(4.5f, 16f); lineTo(6.7f, 18.2f)
            }
            if (one) {
                path(stroke = ink, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                    moveTo(18.1f, 6.6f); lineTo(19.6f, 5.6f); lineTo(19.6f, 10.4f)
                }
            }
        }.build()

    val Infinity: ImageVector by lazy {
        ImageVector.Builder("bc_infinity", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 12f)
                curveTo(10.1f, 9.1f, 8.7f, 8f, 7.1f, 8f)
                arcToRelative(4f, 4f, 0f, false, false, 0f, 8f)
                curveTo(8.7f, 16f, 10.1f, 14.9f, 12f, 12f)
                curveTo(13.9f, 9.1f, 15.3f, 8f, 16.9f, 8f)
                arcToRelative(4f, 4f, 0f, false, true, 0f, 8f)
                curveTo(15.3f, 16f, 13.9f, 14.9f, 12f, 12f)
            }
        }.build()
    }

    val Instrumental: ImageVector by lazy {
        ImageVector.Builder("bc_instrumental", 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = addPathNodes(
                "M19.952 1.651a.75.75 0 0 1 .298.599V16.303a3 3 0 0 1-2.176 2.884l-1.32.377a2.553 2.553 0 1 1-1.403-4.909" +
                    "l2.311-.66a1.5 1.5 0 0 0 1.088-1.442V6.994l-9 2.572v9.737a3 3 0 0 1-2.176 2.884l-1.32.377" +
                    "a2.553 2.553 0 1 1-1.402-4.909l2.31-.66a1.5 1.5 0 0 0 1.088-1.442V5.25a.75.75 0 0 1 .544-.721l10.5-3a.75.75 0 0 1 .658.122Z"
            ),
            pathFillType = PathFillType.EvenOdd,
            fill = ink
        ).build()
    }

    val Down: ImageVector by lazy {
        ImageVector.Builder("bc_down", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 9.2f); lineTo(12f, 15.6f); lineTo(18.5f, 9.2f)
            }
        }.build()
    }

    val More: ImageVector by lazy {
        ImageVector.Builder("bc_more", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = ink) {
                moveTo(7f, 12f); arcTo(1.65f, 1.65f, 0f, true, true, 3.7f, 12f); arcTo(1.65f, 1.65f, 0f, true, true, 7f, 12f)
                moveTo(13.65f, 12f); arcTo(1.65f, 1.65f, 0f, true, true, 10.35f, 12f); arcTo(1.65f, 1.65f, 0f, true, true, 13.65f, 12f)
                moveTo(20.3f, 12f); arcTo(1.65f, 1.65f, 0f, true, true, 17f, 12f); arcTo(1.65f, 1.65f, 0f, true, true, 20.3f, 12f)
            }
        }.build()
    }

    val Download: ImageVector by lazy {
        ImageVector.Builder("bc_download", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4.5f); lineTo(12f, 15.5f)
                moveTo(7.5f, 11f); lineTo(12f, 15.5f); lineTo(16.5f, 11f)
                moveTo(4.5f, 18f); lineTo(19.5f, 18f)
            }
        }.build()
    }

    val Sliders: ImageVector by lazy {
        ImageVector.Builder("bc_sliders", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 21f); lineTo(4f, 14f); moveTo(4f, 10f); lineTo(4f, 3f)
                moveTo(12f, 21f); lineTo(12f, 12f); moveTo(12f, 8f); lineTo(12f, 3f)
                moveTo(20f, 21f); lineTo(20f, 16f); moveTo(20f, 12f); lineTo(20f, 3f)
                moveTo(1.5f, 14f); lineTo(6.5f, 14f); moveTo(9.5f, 8f); lineTo(14.5f, 8f); moveTo(17.5f, 16f); lineTo(22.5f, 16f)
            }
        }.build()
    }

    val User: ImageVector by lazy {
        ImageVector.Builder("bc_user", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round) {
                moveTo(16f, 8f); arcTo(4f, 4f, 0f, true, true, 8f, 8f); arcTo(4f, 4f, 0f, true, true, 16f, 8f)
                moveTo(4f, 20.5f); curveTo(4f, 16.5f, 7.5f, 14f, 12f, 14f); curveTo(16.5f, 14f, 20f, 16.5f, 20f, 20.5f)
            }
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        ImageVector.Builder("bc_chevron_right", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 6.2f); lineTo(15.3f, 12f); lineTo(9.5f, 17.8f)
            }
        }.build()
    }

    val Back: ImageVector by lazy {
        ImageVector.Builder("bc_back", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.8f, 6.2f); lineTo(9f, 12f); lineTo(14.8f, 17.8f)
            }
        }.build()
    }

    val Plus: ImageVector by lazy {
        ImageVector.Builder("bc_plus", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder("bc_check", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.8f); lineTo(9.6f, 17.4f); lineTo(19f, 6.9f)
            }
        }.build()
    }

    val Refresh: ImageVector by lazy {
        ImageVector.Builder("bc_refresh", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 12f); arcTo(8f, 8f, 0f, true, true, 17.7f, 6.3f)
                moveTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f)
            }
        }.build()
    }

    val DragHandle: ImageVector by lazy {
        ImageVector.Builder("bc_drag", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round) {
                moveTo(5f, 9.5f); lineTo(19f, 9.5f)
                moveTo(5f, 14.5f); lineTo(19f, 14.5f)
            }
        }.build()
    }

    val OfflineCheck: ImageVector by lazy {
        ImageVector.Builder("ax_offline_check", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f); close()
                moveTo(8.3f, 12.2f); lineTo(10.8f, 14.7f); lineTo(15.8f, 9.6f)
            }
        }.build()
    }

    val Headphones: ImageVector by lazy {
        ImageVector.Builder("bc_headphones", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 14f); lineTo(4f, 12f)
                arcTo(8f, 8f, 0f, true, true, 20f, 12f); lineTo(20f, 14f)
                moveTo(4f, 14.5f); quadTo(4f, 13f, 5.5f, 13f); lineTo(7f, 13f)
                quadTo(8f, 13f, 8f, 14f); lineTo(8f, 18.5f)
                quadTo(8f, 19.5f, 7f, 19.5f); lineTo(5.5f, 19.5f)
                quadTo(4f, 19.5f, 4f, 18f); close()
                moveTo(20f, 14.5f); quadTo(20f, 13f, 18.5f, 13f); lineTo(17f, 13f)
                quadTo(16f, 13f, 16f, 14f); lineTo(16f, 18.5f)
                quadTo(16f, 19.5f, 17f, 19.5f); lineTo(18.5f, 19.5f)
                quadTo(20f, 19.5f, 20f, 18f); close()
            }
        }.build()
    }

    val Globe: ImageVector by lazy {
        ImageVector.Builder("bc_globe", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f); close()
                moveTo(3.5f, 12f); lineTo(20.5f, 12f)
                moveTo(12f, 3f); quadTo(16f, 12f, 12f, 21f)
                moveTo(12f, 3f); quadTo(8f, 12f, 12f, 21f)
            }
        }.build()
    }

    val DotsGrid: ImageVector by lazy {
        ImageVector.Builder("bc_dots_grid", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = ink) {
                for (cy in listOf(5.5f, 12f, 18.5f)) {
                    for (cx in listOf(5.5f, 12f, 18.5f)) {
                        moveTo(cx + 1.85f, cy)
                        arcTo(1.85f, 1.85f, 0f, true, true, cx - 1.85f, cy)
                        arcTo(1.85f, 1.85f, 0f, true, true, cx + 1.85f, cy)
                        close()
                    }
                }
            }
        }.build()
    }
}

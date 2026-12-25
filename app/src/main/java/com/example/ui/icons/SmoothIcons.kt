package com.example.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Unified smooth-edge, thick-stroke, rounded-join iconography inspired by the
 * DMXplay dark media control set. All glyphs use generous corner radii and
 * uniform stroke weight so every control feels soft, tactile, and cohesive.
 */
object SmoothIcons {
    private val white = SolidColor(Color.White)

    private fun strokedIcon(
        name: String,
        strokeWidth: Float = 2.15f,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    private fun filledIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    // Soft rounded triangle Play (matches top-row glyph #1)
    val Play: ImageVector by lazy {
        filledIcon("SmoothPlay") {
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8f, 6.2f)
                lineTo(18f, 12f)
                lineTo(8f, 17.8f)
                close()
            }
        }
    }

    // Play inside dotted/dashed circular ring (matches movie card "Watch now" button)
    val PlayRing: ImageVector by lazy {
        strokedIcon("SmoothPlayRing") {
            path(
                stroke = white,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Top-right arc
                moveTo(12f, 3.2f)
                curveTo(16.86f, 3.2f, 20.8f, 7.14f, 20.8f, 12f)
                // Bottom arc gap
                moveTo(18.2f, 18.2f)
                curveTo(16.6f, 19.8f, 14.4f, 20.8f, 12f, 20.8f)
                // Left arc
                moveTo(5.8f, 18.2f)
                curveTo(4.2f, 16.6f, 3.2f, 14.4f, 3.2f, 12f)
                curveTo(3.2f, 8.7f, 5f, 5.8f, 7.7f, 4.3f)
            }
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.3f, 8.8f)
                lineTo(15.6f, 12f)
                lineTo(10.3f, 15.2f)
                close()
            }
        }
    }

    // Soft pill Pause bars (matches top-row glyph #2)
    val Pause: ImageVector by lazy {
        filledIcon("SmoothPause") {
            path(fill = white) {
                moveTo(7.2f, 5.2f)
                horizontalLineTo(9.4f)
                curveTo(10.28f, 5.2f, 11f, 5.92f, 11f, 6.8f)
                verticalLineTo(17.2f)
                curveTo(11f, 18.08f, 10.28f, 18.8f, 9.4f, 18.8f)
                horizontalLineTo(7.2f)
                curveTo(6.32f, 18.8f, 5.6f, 18.08f, 5.6f, 17.2f)
                verticalLineTo(6.8f)
                curveTo(5.6f, 5.92f, 6.32f, 5.2f, 7.2f, 5.2f)
                close()
                moveTo(14.6f, 5.2f)
                horizontalLineTo(16.8f)
                curveTo(17.68f, 5.2f, 18.4f, 5.92f, 18.4f, 6.8f)
                verticalLineTo(17.2f)
                curveTo(18.4f, 18.08f, 17.68f, 18.8f, 16.8f, 18.8f)
                horizontalLineTo(14.6f)
                curveTo(13.72f, 18.8f, 13f, 18.08f, 13f, 17.2f)
                verticalLineTo(6.8f)
                curveTo(13f, 5.92f, 13.72f, 5.2f, 14.6f, 5.2f)
                close()
            }
        }
    }

    // Double rounded fast-forward (matches top-row glyph #3)
    val FastForward: ImageVector by lazy {
        filledIcon("SmoothFastForward") {
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 7.2f); lineTo(11f, 12f); lineTo(4.5f, 16.8f); close()
                moveTo(12.5f, 7.2f); lineTo(19f, 12f); lineTo(12.5f, 16.8f); close()
            }
        }
    }

    // Double rounded rewind (matches top-row glyph #4)
    val Rewind: ImageVector by lazy {
        filledIcon("SmoothRewind") {
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19.5f, 7.2f); lineTo(13f, 12f); lineTo(19.5f, 16.8f); close()
                moveTo(11.5f, 7.2f); lineTo(5f, 12f); lineTo(11.5f, 16.8f); close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        filledIcon("SmoothSkipNext") {
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 6.8f); lineTo(14.5f, 12f); lineTo(5.5f, 17.2f); close()
            }
            path(stroke = white, strokeLineWidth = 2.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(18f, 6.5f); verticalLineTo(17.5f)
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        filledIcon("SmoothSkipPrevious") {
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18.5f, 6.8f); lineTo(9.5f, 12f); lineTo(18.5f, 17.2f); close()
            }
            path(stroke = white, strokeLineWidth = 2.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 6.5f); verticalLineTo(17.5f)
            }
        }
    }

    val Download: ImageVector by lazy {
        strokedIcon("SmoothDownload") {
            path(
                stroke = white,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4.2f); verticalLineTo(14.5f)
                moveTo(7.8f, 10.6f); lineTo(12f, 14.8f); lineTo(16.2f, 10.6f)
                moveTo(5f, 19.2f); horizontalLineTo(19f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokedIcon("SmoothClose") {
            path(
                stroke = white,
                strokeLineWidth = 2.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }
    }

    val Back: ImageVector by lazy {
        strokedIcon("SmoothBack") {
            path(
                stroke = white,
                strokeLineWidth = 2.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 5.5f); lineTo(8.5f, 12f); lineTo(15f, 18.5f)
            }
        }
    }

    val StarRounded: ImageVector by lazy {
        filledIcon("SmoothStar") {
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.6f)
                lineTo(14.6f, 8.9f)
                lineTo(20.4f, 9.7f)
                lineTo(16.2f, 13.8f)
                lineTo(17.2f, 19.6f)
                lineTo(12f, 16.8f)
                lineTo(6.8f, 19.6f)
                lineTo(7.8f, 13.8f)
                lineTo(3.6f, 9.7f)
                lineTo(9.4f, 8.9f)
                close()
            }
        }
    }

    val VolumeOn: ImageVector by lazy {
        strokedIcon("SmoothVolumeOn") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 9.5f); horizontalLineTo(7.6f); lineTo(12.2f, 5.8f)
                verticalLineTo(18.2f); lineTo(7.6f, 14.5f); horizontalLineTo(4.2f); close()
                moveTo(15.6f, 9.2f); curveTo(16.8f, 10.6f, 16.8f, 13.4f, 15.6f, 14.8f)
                moveTo(18.4f, 6.8f); curveTo(20.8f, 9.6f, 20.8f, 14.4f, 18.4f, 17.2f)
            }
        }
    }

    val VolumeMute: ImageVector by lazy {
        strokedIcon("SmoothVolumeMute") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 9.5f); horizontalLineTo(7.6f); lineTo(12.2f, 5.8f)
                verticalLineTo(18.2f); lineTo(7.6f, 14.5f); horizontalLineTo(4.2f); close()
                moveTo(15.5f, 9.5f); lineTo(20f, 14.5f)
                moveTo(20f, 9.5f); lineTo(15.5f, 14.5f)
            }
        }
    }

    val Fullscreen: ImageVector by lazy {
        strokedIcon("SmoothFullscreen") {
            path(
                stroke = white,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 9.2f); verticalLineTo(6.2f); curveTo(4.5f, 5.26f, 5.26f, 4.5f, 6.2f, 4.5f); horizontalLineTo(9.2f)
                moveTo(14.8f, 4.5f); horizontalLineTo(17.8f); curveTo(18.74f, 4.5f, 19.5f, 5.26f, 19.5f, 6.2f); verticalLineTo(9.2f)
                moveTo(19.5f, 14.8f); verticalLineTo(17.8f); curveTo(19.5f, 18.74f, 18.74f, 19.5f, 17.8f, 19.5f); horizontalLineTo(14.8f)
                moveTo(9.2f, 19.5f); horizontalLineTo(6.2f); curveTo(5.26f, 19.5f, 4.5f, 18.74f, 4.5f, 17.8f); verticalLineTo(14.8f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        strokedIcon("SmoothLock") {
            path(
                stroke = white,
                strokeLineWidth = 2.15f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 10.5f); horizontalLineTo(17f)
                curveTo(18.1f, 10.5f, 19f, 11.4f, 19f, 12.5f)
                verticalLineTo(17.5f)
                curveTo(19f, 18.6f, 18.1f, 19.5f, 17f, 19.5f)
                horizontalLineTo(7f)
                curveTo(5.9f, 19.5f, 5f, 18.6f, 5f, 17.5f)
                verticalLineTo(12.5f)
                curveTo(5f, 11.4f, 5.9f, 10.5f, 7f, 10.5f); close()
                moveTo(8.5f, 10.5f); verticalLineTo(7.8f)
                curveTo(8.5f, 5.7f, 10.07f, 4.2f, 12f, 4.2f)
                curveTo(13.93f, 4.2f, 15.5f, 5.7f, 15.5f, 7.8f)
                verticalLineTo(10.5f)
            }
        }
    }

    val Unlock: ImageVector by lazy {
        strokedIcon("SmoothUnlock") {
            path(
                stroke = white,
                strokeLineWidth = 2.15f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 10.8f); horizontalLineTo(15.5f)
                curveTo(16.6f, 10.8f, 17.5f, 11.7f, 17.5f, 12.8f)
                verticalLineTo(17.5f)
                curveTo(17.5f, 18.6f, 16.6f, 19.5f, 15.5f, 19.5f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 19.5f, 4.5f, 18.6f, 4.5f, 17.5f)
                verticalLineTo(12.8f)
                curveTo(4.5f, 11.7f, 5.4f, 10.8f, 6.5f, 10.8f); close()
                moveTo(12f, 10.8f); verticalLineTo(7.5f)
                curveTo(12f, 5.6f, 13.5f, 4.2f, 15.5f, 4.2f)
                curveTo(17.5f, 4.2f, 19f, 5.6f, 19f, 7.5f)
            }
        }
    }

    val Subtitles: ImageVector by lazy {
        strokedIcon("SmoothSubtitles") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 6f); horizontalLineTo(18.5f)
                curveTo(19.6f, 6f, 20.5f, 6.9f, 20.5f, 8f)
                verticalLineTo(16f)
                curveTo(20.5f, 17.1f, 19.6f, 18f, 18.5f, 18f)
                horizontalLineTo(5.5f)
                curveTo(4.4f, 18f, 3.5f, 17.1f, 3.5f, 16f)
                verticalLineTo(8f)
                curveTo(3.5f, 6.9f, 4.4f, 6f, 5.5f, 6f); close()
                moveTo(7.2f, 11.2f); horizontalLineTo(11f)
                moveTo(14f, 11.2f); horizontalLineTo(16.8f)
                moveTo(7.2f, 14.5f); horizontalLineTo(9.2f)
                moveTo(12f, 14.5f); horizontalLineTo(16.8f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokedIcon("SmoothSettings") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 8.6f)
                curveTo(13.88f, 8.6f, 15.4f, 10.12f, 15.4f, 12f)
                curveTo(15.4f, 13.88f, 13.88f, 15.4f, 12f, 15.4f)
                curveTo(10.12f, 15.4f, 8.6f, 13.88f, 8.6f, 12f)
                curveTo(8.6f, 10.12f, 10.12f, 8.6f, 12f, 8.6f); close()
                moveTo(12f, 3.4f)
                curveTo(13.8f, 3.4f, 14.3f, 5.1f, 15.6f, 5.6f)
                curveTo(16.9f, 6.1f, 18.4f, 5.1f, 19.6f, 6.4f)
                curveTo(20.9f, 7.6f, 19.9f, 9.1f, 20.4f, 10.4f)
                curveTo(20.9f, 11.7f, 20.9f, 12.3f, 20.4f, 13.6f)
                curveTo(19.9f, 14.9f, 20.9f, 16.4f, 19.6f, 17.6f)
                curveTo(18.4f, 18.9f, 16.9f, 17.9f, 15.6f, 18.4f)
                curveTo(14.3f, 18.9f, 13.8f, 20.6f, 12f, 20.6f)
                curveTo(10.2f, 20.6f, 9.7f, 18.9f, 8.4f, 18.4f)
                curveTo(7.1f, 17.9f, 5.6f, 18.9f, 4.4f, 17.6f)
                curveTo(3.1f, 16.4f, 4.1f, 14.9f, 3.6f, 13.6f)
                curveTo(3.1f, 12.3f, 3.1f, 11.7f, 3.6f, 10.4f)
                curveTo(4.1f, 9.1f, 3.1f, 7.6f, 4.4f, 6.4f)
                curveTo(5.6f, 5.1f, 7.1f, 6.1f, 8.4f, 5.6f)
                curveTo(9.7f, 5.1f, 10.2f, 3.4f, 12f, 3.4f); close()
            }
        }
    }

    val Cast: ImageVector by lazy {
        strokedIcon("SmoothCast") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 8.5f); verticalLineTo(6.8f); curveTo(3.5f, 5.53f, 4.53f, 4.5f, 5.8f, 4.5f)
                horizontalLineTo(18.2f); curveTo(19.47f, 4.5f, 20.5f, 5.53f, 20.5f, 6.8f)
                verticalLineTo(16.2f); curveTo(20.5f, 17.47f, 19.47f, 18.5f, 18.2f, 18.5f); horizontalLineTo(13.5f)
                moveTo(3.5f, 12.2f); curveTo(7.2f, 12.2f, 10.2f, 15.2f, 10.2f, 18.8f)
                moveTo(3.5f, 15.6f); curveTo(5.3f, 15.6f, 6.8f, 17.1f, 6.8f, 18.8f)
            }
        }
    }

    val Pip: ImageVector by lazy {
        strokedIcon("SmoothPip") {
            path(
                stroke = white,
                strokeLineWidth = 2.15f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 5.5f); horizontalLineTo(18f)
                curveTo(19.3f, 5.5f, 20.2f, 6.4f, 20.2f, 7.7f)
                verticalLineTo(11f)
                moveTo(10f, 18.5f); horizontalLineTo(6f)
                curveTo(4.7f, 18.5f, 3.8f, 17.6f, 3.8f, 16.3f)
                verticalLineTo(7.7f)
            }
            path(fill = white) {
                moveTo(12.2f, 12f); horizontalLineTo(19.6f)
                curveTo(20.6f, 12f, 21.2f, 12.6f, 21.2f, 13.6f)
                verticalLineTo(17.8f)
                curveTo(21.2f, 18.8f, 20.6f, 19.4f, 19.6f, 19.4f)
                horizontalLineTo(12.2f)
                curveTo(11.2f, 19.4f, 10.6f, 18.8f, 10.6f, 17.8f)
                verticalLineTo(13.6f)
                curveTo(10.6f, 12.6f, 11.2f, 12f, 12.2f, 12f); close()
            }
        }
    }

    // Row 2 #4: AirPlay / Cast-up (rounded screen + filled rounded triangle pointing up)
    val AirPlay: ImageVector by lazy {
        strokedIcon("SmoothAirPlay") {
            path(
                stroke = white,
                strokeLineWidth = 2.15f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.2f, 16.5f); horizontalLineTo(5.6f)
                curveTo(4.4f, 16.5f, 3.5f, 15.6f, 3.5f, 14.4f)
                verticalLineTo(7.2f)
                curveTo(3.5f, 6f, 4.4f, 5.1f, 5.6f, 5.1f)
                horizontalLineTo(18.4f)
                curveTo(19.6f, 5.1f, 20.5f, 6f, 20.5f, 7.2f)
                verticalLineTo(14.4f)
                curveTo(20.5f, 15.6f, 19.6f, 16.5f, 18.4f, 16.5f)
                horizontalLineTo(17.8f)
            }
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 13.6f)
                lineTo(16.2f, 19f)
                horizontalLineTo(7.8f)
                close()
            }
        }
    }

    // Row 2 #5: Mini-player / Dock (alias of Pip for exact sheet naming)
    val MiniPlayerDock: ImageVector by lazy { Pip }

    // Row 3 #2: Shuffle / S-Loop (smooth horizontal S-curve ribbon stroke)
    val ShuffleLoop: ImageVector by lazy {
        strokedIcon("SmoothShuffleLoop") {
            path(
                stroke = white,
                strokeLineWidth = 2.25f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.2f, 8.6f)
                curveTo(4.6f, 8.6f, 3.6f, 10.2f, 3.6f, 12f)
                curveTo(3.6f, 13.8f, 4.6f, 15.4f, 7.2f, 15.4f)
                curveTo(10.6f, 15.4f, 13.4f, 8.6f, 16.8f, 8.6f)
                curveTo(19.4f, 8.6f, 20.4f, 10.2f, 20.4f, 12f)
                curveTo(20.4f, 13.8f, 19.4f, 15.4f, 16.8f, 15.4f)
            }
        }
    }

    // Row 3 #4: Speed / Replay-Play (circular rounded arc with motion dashes + filled play)
    val SpeedPlay: ImageVector by lazy {
        strokedIcon("SmoothSpeedPlay") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 5.6f)
                curveTo(12.2f, 3.5f, 17.2f, 4.6f, 19.3f, 8.4f)
                curveTo(21.4f, 12.2f, 20f, 17f, 16.2f, 19f)
                curveTo(13.3f, 20.5f, 9.8f, 20f, 7.5f, 18f)
                moveTo(3.6f, 9.5f); horizontalLineTo(6.5f)
                moveTo(4.6f, 13f); horizontalLineTo(7f)
                moveTo(6.2f, 16.2f); horizontalLineTo(7.8f)
            }
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 1.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11.1f, 9.1f)
                lineTo(15.6f, 12f)
                lineTo(11.1f, 14.9f)
                close()
            }
        }
    }

    // Row 3 #5: Stacked Videos / Playlist (two overlapping rounded frames + play triangle)
    val StackedVideos: ImageVector by lazy {
        strokedIcon("SmoothStackedVideos") {
            path(
                stroke = white,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.8f, 6.2f)
                curveTo(7.1f, 4.9f, 8.2f, 4.2f, 9.6f, 4.2f)
                horizontalLineTo(17.8f)
                curveTo(19.2f, 4.2f, 20.2f, 5.2f, 20.2f, 6.6f)
                verticalLineTo(12.8f)
                curveTo(20.2f, 14f, 19.4f, 14.9f, 18.2f, 15.1f)
            }
            path(
                stroke = white,
                strokeLineWidth = 2.05f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 8.6f); horizontalLineTo(14.8f)
                curveTo(16.1f, 8.6f, 17f, 9.5f, 17f, 10.8f)
                verticalLineTo(17.4f)
                curveTo(17f, 18.7f, 16.1f, 19.6f, 14.8f, 19.6f)
                horizontalLineTo(6f)
                curveTo(4.7f, 19.6f, 3.8f, 18.7f, 3.8f, 17.4f)
                verticalLineTo(10.8f)
                curveTo(3.8f, 9.5f, 4.7f, 8.6f, 6f, 8.6f); close()
            }
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 0.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.1f, 11.9f); lineTo(12.6f, 14.1f); lineTo(9.1f, 16.3f); close()
            }
        }
    }

    // Row 3 #6: Expand Up / Chevron Box (rounded square + thick upward chevron)
    val ChevronBoxUp: ImageVector by lazy {
        strokedIcon("SmoothChevronBoxUp") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 4.2f); horizontalLineTo(17f)
                curveTo(18.6f, 4.2f, 19.8f, 5.4f, 19.8f, 7f)
                verticalLineTo(17f)
                curveTo(19.8f, 18.6f, 18.6f, 19.8f, 17f, 19.8f)
                horizontalLineTo(7f)
                curveTo(5.4f, 19.8f, 4.2f, 18.6f, 4.2f, 17f)
                verticalLineTo(7f)
                curveTo(4.2f, 5.4f, 5.4f, 4.2f, 7f, 4.2f); close()
                moveTo(8.5f, 13.6f); lineTo(12f, 10f); lineTo(15.5f, 13.6f)
            }
        }
    }

    // Row 4 #3: Rotate / Dual Screen (back frame + front rounded pill screen with two dots)
    val RotateDualScreen: ImageVector by lazy {
        strokedIcon("SmoothRotateDualScreen") {
            path(
                stroke = white,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 14.2f); verticalLineTo(7.4f)
                curveTo(4.2f, 6.1f, 5.2f, 5.1f, 6.5f, 5.1f)
                horizontalLineTo(13.2f)
            }
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.8f, 9.6f); horizontalLineTo(18.2f)
                curveTo(19.4f, 9.6f, 20.3f, 10.5f, 20.3f, 11.7f)
                verticalLineTo(16.7f)
                curveTo(20.3f, 17.9f, 19.4f, 18.8f, 18.2f, 18.8f)
                horizontalLineTo(9.8f)
                curveTo(8.6f, 18.8f, 7.7f, 17.9f, 7.7f, 16.7f)
                verticalLineTo(11.7f)
                curveTo(7.7f, 10.5f, 8.6f, 9.6f, 9.8f, 9.6f); close()
            }
            path(fill = white) {
                moveTo(11.2f, 13.4f); curveTo(11.65f, 13.4f, 12f, 13.75f, 12f, 14.2f)
                curveTo(12f, 14.65f, 11.65f, 15f, 11.2f, 15f)
                curveTo(10.75f, 15f, 10.4f, 14.65f, 10.4f, 14.2f)
                curveTo(10.4f, 13.75f, 10.75f, 13.4f, 11.2f, 13.4f); close()
                moveTo(16.8f, 13.4f); curveTo(17.25f, 13.4f, 17.6f, 13.75f, 17.6f, 14.2f)
                curveTo(17.6f, 14.65f, 17.25f, 15f, 16.8f, 15f)
                curveTo(16.35f, 15f, 16f, 14.65f, 16f, 14.2f)
                curveTo(16f, 13.75f, 16.35f, 13.4f, 16.8f, 13.4f); close()
            }
        }
    }

    // Row 4 #4: PiP Lock (rounded screen outline + small closed padlock on top-right)
    val PipLock: ImageVector by lazy {
        strokedIcon("SmoothPipLock") {
            path(
                stroke = white,
                strokeLineWidth = 2.05f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11f, 8.2f); horizontalLineTo(6.2f)
                curveTo(5f, 8.2f, 4f, 9.2f, 4f, 10.4f)
                verticalLineTo(16.6f)
                curveTo(4f, 17.8f, 5f, 18.8f, 6.2f, 18.8f)
                horizontalLineTo(15.6f)
                curveTo(16.8f, 18.8f, 17.8f, 17.8f, 17.8f, 16.6f)
                verticalLineTo(15f)
            }
            path(
                stroke = white,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15.2f, 7.6f); horizontalLineTo(19f)
                curveTo(19.7f, 7.6f, 20.3f, 8.2f, 20.3f, 8.9f)
                verticalLineTo(11.3f)
                curveTo(20.3f, 12f, 19.7f, 12.6f, 19f, 12.6f)
                horizontalLineTo(15.2f)
                curveTo(14.5f, 12.6f, 13.9f, 12f, 13.9f, 11.3f)
                verticalLineTo(8.9f)
                curveTo(13.9f, 8.2f, 14.5f, 7.6f, 15.2f, 7.6f); close()
                moveTo(15.4f, 7.6f); verticalLineTo(5.9f)
                curveTo(15.4f, 4.9f, 16.2f, 4.1f, 17.1f, 4.1f)
                curveTo(18f, 4.1f, 18.8f, 4.9f, 18.8f, 5.9f)
                verticalLineTo(7.6f)
            }
        }
    }

    // Row 4 #5: Quality / Sort Up-Down (rounded square + two filled tiny triangles)
    val SortArrows: ImageVector by lazy {
        strokedIcon("SmoothSortArrows") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 4.2f); horizontalLineTo(17f)
                curveTo(18.6f, 4.2f, 19.8f, 5.4f, 19.8f, 7f)
                verticalLineTo(17f)
                curveTo(19.8f, 18.6f, 18.6f, 19.8f, 17f, 19.8f)
                horizontalLineTo(7f)
                curveTo(5.4f, 19.8f, 4.2f, 18.6f, 4.2f, 17f)
                verticalLineTo(7f)
                curveTo(4.2f, 5.4f, 5.4f, 4.2f, 7f, 4.2f); close()
            }
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 0.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 7.6f); lineTo(14.6f, 10.6f); horizontalLineTo(9.4f); close()
                moveTo(12f, 16.4f); lineTo(14.6f, 13.4f); horizontalLineTo(9.4f); close()
            }
        }
    }

    val AlertTriangle: ImageVector by lazy {
        strokedIcon("SmoothAlert") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4.2f); lineTo(20.2f, 18.8f); horizontalLineTo(3.8f); close()
                moveTo(12f, 9.8f); verticalLineTo(13.4f)
                moveTo(12f, 16.3f); verticalLineTo(16.4f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        strokedIcon("SmoothBookmark") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 4.5f); horizontalLineTo(17f)
                curveTo(17.8f, 4.5f, 18.5f, 5.2f, 18.5f, 6f)
                verticalLineTo(19.5f); lineTo(12f, 15.2f); lineTo(5.5f, 19.5f)
                verticalLineTo(6f); curveTo(5.5f, 5.2f, 6.2f, 4.5f, 7f, 4.5f); close()
            }
        }
    }

    val Share: ImageVector by lazy {
        strokedIcon("SmoothShare") {
            path(
                stroke = white,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16.5f, 7f); lineTo(8.5f, 11.4f)
                moveTo(8.5f, 12.6f); lineTo(16.5f, 17f)
            }
            path(fill = white) {
                moveTo(18f, 4f); curveTo(19.38f, 4f, 20.5f, 5.12f, 20.5f, 6.5f)
                curveTo(20.5f, 7.88f, 19.38f, 9f, 18f, 9f)
                curveTo(16.62f, 9f, 15.5f, 7.88f, 15.5f, 6.5f)
                curveTo(15.5f, 5.12f, 16.62f, 4f, 18f, 4f); close()
                moveTo(6f, 9.5f); curveTo(7.38f, 9.5f, 8.5f, 10.62f, 8.5f, 12f)
                curveTo(8.5f, 13.38f, 7.38f, 14.5f, 6f, 14.5f)
                curveTo(4.62f, 14.5f, 3.5f, 13.38f, 3.5f, 12f)
                curveTo(3.5f, 10.62f, 4.62f, 9.5f, 6f, 9.5f); close()
                moveTo(18f, 15f); curveTo(19.38f, 15f, 20.5f, 16.12f, 20.5f, 17.5f)
                curveTo(20.5f, 18.88f, 19.38f, 20f, 18f, 20f)
                curveTo(16.62f, 20f, 15.5f, 18.88f, 15.5f, 17.5f)
                curveTo(15.5f, 16.12f, 16.62f, 15f, 18f, 15f); close()
            }
        }
    }

    // Essential retained brand mark: YouTube Music (borderless flat ring + rounded triangle)
    val YouTubeMusicMark: ImageVector by lazy {
        filledIcon("YouTubeMusicMark") {
            path(
                fill = SolidColor(Color(0xFFFF0033)),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(12f, 2.5f)
                curveTo(17.25f, 2.5f, 21.5f, 6.75f, 21.5f, 12f)
                curveTo(21.5f, 17.25f, 17.25f, 21.5f, 12f, 21.5f)
                curveTo(6.75f, 21.5f, 2.5f, 17.25f, 2.5f, 12f)
                curveTo(2.5f, 6.75f, 6.75f, 2.5f, 12f, 2.5f); close()
            }
            path(
                stroke = white,
                strokeLineWidth = 1.4f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 6.4f)
                curveTo(15.09f, 6.4f, 17.6f, 8.91f, 17.6f, 12f)
                curveTo(17.6f, 15.09f, 15.09f, 17.6f, 12f, 17.6f)
                curveTo(8.91f, 17.6f, 6.4f, 15.09f, 6.4f, 12f)
                curveTo(6.4f, 8.91f, 8.91f, 6.4f, 12f, 6.4f); close()
            }
            path(
                fill = white,
                stroke = white,
                strokeLineWidth = 0.9f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.6f, 9.5f); lineTo(14.8f, 12f); lineTo(10.6f, 14.5f); close()
            }
        }
    }

    // Essential retained brand mark: IMDb compact emblem (no extra outer card/box)
    val ImdbBadge: ImageVector by lazy {
        ImageVector.Builder(
            name = "ImdbMark",
            defaultWidth = 36.dp,
            defaultHeight = 18.dp,
            viewportWidth = 48f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFF5C518))) {
                moveTo(4f, 3f); horizontalLineTo(44f)
                curveTo(45.66f, 3f, 47f, 4.34f, 47f, 6f)
                verticalLineTo(18f)
                curveTo(47f, 19.66f, 45.66f, 21f, 44f, 21f)
                horizontalLineTo(4f)
                curveTo(2.34f, 21f, 1f, 19.66f, 1f, 18f)
                verticalLineTo(6f)
                curveTo(1f, 4.34f, 2.34f, 3f, 4f, 3f); close()
            }
            path(fill = SolidColor(Color(0xFF000000))) {
                // I
                moveTo(7.5f, 7.5f); horizontalLineTo(10.2f); verticalLineTo(16.5f); horizontalLineTo(7.5f); close()
                // M
                moveTo(12.2f, 7.5f); horizontalLineTo(15.2f); lineTo(16.8f, 12.6f); lineTo(18.4f, 7.5f); horizontalLineTo(21.4f); verticalLineTo(16.5f); horizontalLineTo(19.1f); verticalLineTo(11f); lineTo(17.6f, 16.5f); horizontalLineTo(16f); lineTo(14.5f, 11f); verticalLineTo(16.5f); horizontalLineTo(12.2f); close()
                // D
                moveTo(23.5f, 7.5f); horizontalLineTo(27.5f); curveTo(29.8f, 7.5f, 31f, 9f, 31f, 12f); curveTo(31f, 15f, 29.8f, 16.5f, 27.5f, 16.5f); horizontalLineTo(23.5f); close()
                // b
                moveTo(33f, 7.5f); horizontalLineTo(35.6f); verticalLineTo(10.4f); curveTo(36.3f, 9.7f, 37.2f, 9.4f, 38.2f, 9.4f); curveTo(39.8f, 9.4f, 40.7f, 10.6f, 40.7f, 13f); curveTo(40.7f, 15.4f, 39.8f, 16.6f, 38.2f, 16.6f); curveTo(37.2f, 16.6f, 36.3f, 16.2f, 35.6f, 15.5f); verticalLineTo(16.5f); horizontalLineTo(33f); close()
            }
        }.build()
    }
}


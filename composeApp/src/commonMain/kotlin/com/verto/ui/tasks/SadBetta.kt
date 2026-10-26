package com.verto.ui.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Outlines only, because the icon is tinted with a single colour: a filled body would swallow the face.
 * The head takes most of the drawing and the face is drawn bold (brow, eye, tear, frown) so the sadness
 * still reads at the 18dp it is shown at; the tail is just enough to say "betta".
 */
val SadBetta: ImageVector by lazy {
    ImageVector.Builder(
        name = "SadBetta",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val line = SolidColor(Color.Black)
        // Body: a big round head-and-body facing left.
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(1.8f, 12.5f)
            curveTo(1.8f, 7.6f, 5.4f, 5.2f, 9f, 5.2f)
            curveTo(12.8f, 5.2f, 15.6f, 8.2f, 15.6f, 12.5f)
            curveTo(15.6f, 16.6f, 12.6f, 19.2f, 9f, 19.2f)
            curveTo(5.4f, 19.2f, 1.8f, 17f, 1.8f, 12.5f)
            close()
        }
        // Tail: a drooping fan, bettas let their fins hang when they are low.
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(15.4f, 11f)
            curveTo(18f, 9f, 21f, 9.5f, 22.4f, 11.5f)
            curveTo(22.6f, 15.5f, 21.4f, 19.6f, 19f, 21.6f)
            curveTo(17.6f, 19f, 16.6f, 16.4f, 15.2f, 14.6f)
        }
        // Brow: slanting down towards the outside, the classic sad brow.
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
            moveTo(4.6f, 9.4f)
            lineTo(8.4f, 8f)
        }
        // Eye.
        path(fill = line) {
            moveTo(5.4f, 11.4f)
            arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
            arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f)
            close()
        }
        // Tear under the eye.
        path(fill = line) {
            moveTo(9.4f, 12.6f)
            curveTo(9.9f, 13.5f, 10.4f, 14.1f, 10.4f, 14.6f)
            arcToRelative(1f, 1f, 0f, false, true, -2f, 0f)
            curveTo(8.4f, 14.1f, 8.9f, 13.5f, 9.4f, 12.6f)
            close()
        }
        // Frown: a clear downturned arc at the front.
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
            moveTo(3.4f, 16.4f)
            quadTo(5.2f, 14.2f, 7f, 16.4f)
        }
    }.build()
}

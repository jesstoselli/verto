package com.verto.ui.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Drawn as outlines because the icon is tinted with a single colour: a filled body would swallow the eye and mouth.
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
        // Body: a rounded oval facing left.
        path(stroke = line, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3.5f, 12f)
            curveTo(3.5f, 8.8f, 6.2f, 7.5f, 9f, 7.5f)
            curveTo(11.8f, 7.5f, 14f, 9.2f, 14f, 12f)
            curveTo(14f, 14.8f, 11.8f, 16.5f, 9f, 16.5f)
            curveTo(6.2f, 16.5f, 3.5f, 15.2f, 3.5f, 12f)
            close()
        }
        // Tail: a big fan flowing out and down, as bettas droop when they are low.
        path(stroke = line, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(14f, 12f)
            curveTo(16.5f, 7f, 19.5f, 4.5f, 21.5f, 5.5f)
            curveTo(22.5f, 9.5f, 22.5f, 15.5f, 20.5f, 19.5f)
            curveTo(18.5f, 20.5f, 16f, 17f, 14f, 12f)
            close()
        }
        // Eye.
        path(fill = line) {
            moveTo(6.2f, 10.2f)
            arcToRelative(0.9f, 0.9f, 0f, true, true, 1.8f, 0f)
            arcToRelative(0.9f, 0.9f, 0f, true, true, -1.8f, 0f)
            close()
        }
        // Mouth: ends lower than the middle, so it frowns.
        path(stroke = line, strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round) {
            moveTo(4.9f, 14.6f)
            quadTo(6f, 13.4f, 7.2f, 14.6f)
        }
    }.build()
}

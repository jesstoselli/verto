package com.verto.ui.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** [SadBetta]'s body and tail at ease: no brow, no tear, a small smile. For the quiet, empty moments. */
val CalmBetta: ImageVector by lazy {
    ImageVector.Builder(
        name = "CalmBetta",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val line = SolidColor(Color.Black)
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(1.8f, 12.5f)
            curveTo(1.8f, 7.6f, 5.4f, 5.2f, 9f, 5.2f)
            curveTo(12.8f, 5.2f, 15.6f, 8.2f, 15.6f, 12.5f)
            curveTo(15.6f, 16.6f, 12.6f, 19.2f, 9f, 19.2f)
            curveTo(5.4f, 19.2f, 1.8f, 17f, 1.8f, 12.5f)
            close()
        }
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(15.4f, 11f)
            curveTo(18f, 9f, 21f, 9.5f, 22.4f, 11.5f)
            curveTo(22.6f, 15.5f, 21.4f, 19.6f, 19f, 21.6f)
            curveTo(17.6f, 19f, 16.6f, 16.4f, 15.2f, 14.6f)
        }
        path(fill = line) {
            moveTo(5.4f, 11.4f)
            arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
            arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f)
            close()
        }
        path(stroke = line, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
            moveTo(3.4f, 15.2f)
            quadTo(5.2f, 17.2f, 7f, 15.2f)
        }
    }.build()
}

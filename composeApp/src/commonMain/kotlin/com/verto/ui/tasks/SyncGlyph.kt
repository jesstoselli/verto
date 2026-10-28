package com.verto.ui.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Two arrows chasing each other round a circle. Not the Material refresh arrow: the cards already use that
 * one for "repeats", and the two must not be confused.
 */
val SyncGlyph: ImageVector by lazy {
    ImageVector.Builder(name = "SyncGlyph", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            val line = SolidColor(Color.Black)
            // Top arc, left to right, with its head at the right.
            path(stroke = line, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 10f)
                arcTo(7.8f, 7.8f, 0f, false, true, 18.6f, 7.4f)
                moveTo(19.2f, 3.6f)
                lineTo(18.6f, 7.4f)
                lineTo(14.8f, 6.8f)
            }
            // Bottom arc, right to left, with its head at the left.
            path(stroke = line, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.5f, 14f)
                arcTo(7.8f, 7.8f, 0f, false, true, 5.4f, 16.6f)
                moveTo(4.8f, 20.4f)
                lineTo(5.4f, 16.6f)
                lineTo(9.2f, 17.2f)
            }
        }
        .build()
}

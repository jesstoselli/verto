package com.verto.ui.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A page with a folded corner, like the cards, and two lines of writing. Outlines only, tinted with one colour. */
val NoteGlyph: ImageVector by lazy {
    ImageVector.Builder(
        name = "NoteGlyph",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val line = SolidColor(Color.Black)
        path(stroke = line, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(5f, 3f)
            lineTo(14.5f, 3f)
            lineTo(19f, 7.5f)
            lineTo(19f, 21f)
            lineTo(5f, 21f)
            close()
            moveTo(14.5f, 3f)
            lineTo(14.5f, 7.5f)
            lineTo(19f, 7.5f)
        }
        path(stroke = line, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
            moveTo(8.5f, 12f)
            lineTo(15.5f, 12f)
            moveTo(8.5f, 16f)
            lineTo(13.5f, 16f)
        }
    }.build()
}

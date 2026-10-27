package com.verto.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The logo from docs/brand/verto-logo.svg, drawn in code for the window and the menu bar: a coloured
 * square reads on both a light and a dark menu bar, where a one-colour glyph would vanish on one of them.
 */
val VertoMark: ImageVector by lazy {
    ImageVector.Builder(name = "VertoMark", defaultWidth = 192.dp, defaultHeight = 192.dp, viewportWidth = 192f, viewportHeight = 192f)
        .apply {
            path(fill = SolidColor(Color(0xFF8A79B8))) {
                moveTo(0f, 0f)
                lineTo(192f, 0f)
                lineTo(192f, 192f)
                lineTo(0f, 192f)
                close()
            }
            addPath(
                pathData = addPathNodes(V_PATH),
                fill = SolidColor(Color(0xFFF6F2F9)),
                stroke = SolidColor(Color(0xFF1A1231)),
                strokeLineWidth = 1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        .build()
}

private const val V_PATH =
    "M95.73,126.72h.54l18.61-92.72c.25-1.24,1.33-2.12,2.59-2.12h21.28c1.7,0,2.96,1.58,2.58,3.24l-28.24,122.97" +
        "c-.28,1.2-1.35,2.05-2.58,2.05h-29.02c-1.23,0-2.3-.85-2.58-2.05l-28.24-122.97c-.38-1.66.88-3.24,2.58-3.24" +
        "h22.15c1.27,0,2.36.9,2.6,2.15l17.73,92.7Z"

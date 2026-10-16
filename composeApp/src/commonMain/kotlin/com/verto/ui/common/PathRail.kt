package com.verto.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class PathNodeState { Past, Current, Future }

@Composable
fun PathRail(
    nodeState: PathNodeState,
    drawBefore: Boolean,
    drawAfter: Boolean,
    modifier: Modifier = Modifier,
    // Where the node sits; null centres it. Cards pass the middle of their title line.
    nodeCenterY: Dp? = null,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val nodeColor = when (nodeState) {
        PathNodeState.Past -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        PathNodeState.Current -> MaterialTheme.colorScheme.primary
        PathNodeState.Future -> MaterialTheme.colorScheme.outline
    }
    Canvas(modifier.width(28.dp).defaultMinSize(minHeight = 48.dp)) {
        val center = Offset(size.width / 2f, nodeCenterY?.toPx()?.coerceAtMost(size.height) ?: (size.height / 2f))
        val stroke = 2.dp.toPx()
        if (drawBefore) drawLine(lineColor, Offset(center.x, 0f), center, stroke)
        if (drawAfter) drawLine(lineColor, center, Offset(center.x, size.height), stroke)
        if (nodeState == PathNodeState.Future) {
            // A ring, not a dot: still to come, and visible against the dark background.
            drawCircle(nodeColor, 5.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
        } else {
            drawCircle(
                color = nodeColor,
                radius = if (nodeState == PathNodeState.Current) 7.dp.toPx() else 5.dp.toPx(),
                center = center,
            )
        }
        if (nodeState == PathNodeState.Current) {
            drawCircle(Color.White.copy(alpha = 0.72f), 2.dp.toPx(), center)
        }
    }
}

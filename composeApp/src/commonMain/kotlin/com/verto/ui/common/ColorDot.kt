package com.verto.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** A small square of a category's colour, next to its name. */
@Composable
fun ColorDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(14.dp).background(color, MaterialTheme.shapes.extraSmall))
}

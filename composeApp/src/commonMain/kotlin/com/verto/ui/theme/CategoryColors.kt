package com.verto.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.verto.domain.model.CategoryColor

// The pale betta tones sink into a light surface, so the light theme gets deeper takes on them (each above 3:1).
private val LagoonOnLight = Color(0xFF3B8FA8)
private val OrchidOnLight = Color(0xFFB460C6)
private val BlushOnLight = Color(0xFFC26E80)

fun CategoryColor.swatch(dark: Boolean): Color = when (this) {
    CategoryColor.Lagoon -> if (dark) BettaLagoon else LagoonOnLight
    CategoryColor.Violet -> BettaViolet
    CategoryColor.Orchid -> if (dark) BettaOrchid else OrchidOnLight
    CategoryColor.Blush -> if (dark) BettaBlush else BlushOnLight
    CategoryColor.Periwinkle -> BettaPeriwinkle
    CategoryColor.Blue -> BettaBlue
}

@Composable
fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
fun CategoryColor.accent(): Color = swatch(isDarkSurface())

/** Ink or white, whichever reads on top of [background]. */
fun contentOn(background: Color): Color = if (background.luminance() > 0.35f) BettaInk else Color.White

fun CategoryColor.label(): String = when (this) {
    CategoryColor.Lagoon -> "Lagoa"
    CategoryColor.Violet -> "Violeta"
    CategoryColor.Orchid -> "Orquídea"
    CategoryColor.Blush -> "Rosado"
    CategoryColor.Periwinkle -> "Pervinca"
    CategoryColor.Blue -> "Azul"
}

/** Uncategorised tasks stay neutral, so no category colour reads as "the default". */
@Composable
fun uncategorisedColor(): Color = MaterialTheme.colorScheme.outline

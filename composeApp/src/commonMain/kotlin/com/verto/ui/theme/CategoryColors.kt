package com.verto.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.verto.domain.model.CategoryColor

fun CategoryColor.swatch(): Color = when (this) {
    CategoryColor.Lagoon -> BettaLagoon
    CategoryColor.Violet -> BettaViolet
    CategoryColor.Orchid -> BettaOrchid
    CategoryColor.Blush -> BettaBlush
    CategoryColor.Periwinkle -> BettaPeriwinkle
    CategoryColor.Blue -> BettaBlue
}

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

package com.adityamathur.treattown.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Cosy pastel bakery palette. Placeholder until the full art pass in M7. */
private val TreatTownColors = lightColorScheme(
    primary = Color(0xFFE85D8F),       // strawberry frosting
    onPrimary = Color.White,
    secondary = Color(0xFFF3A04B),     // caramel
    onSecondary = Color(0xFF3B2412),
    tertiary = Color(0xFF6FBF8E),      // pistachio
    background = Color(0xFFFFF6EC),    // cream
    onBackground = Color(0xFF4A2E22),  // cocoa
    surface = Color(0xFFFFFBF6),
    onSurface = Color(0xFF4A2E22),
)

object TreatTownTheme {
    val backgroundBrush: Brush = Brush.verticalGradient(
        listOf(Color(0xFFFFE3EC), Color(0xFFFFF6EC), Color(0xFFE6F6FF)),
    )
}

@Composable
fun TreatTownTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TreatTownColors, content = content)
}

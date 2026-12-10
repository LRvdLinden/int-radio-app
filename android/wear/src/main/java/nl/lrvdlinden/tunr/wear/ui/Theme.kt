package nl.lrvdlinden.tunr.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

/** Huisstijl van Tunr (zelfde waarden als WTheme op de Apple Watch) */
object WTheme {
    val bg = Color(0xFF0A0A0C)
    val surface = Color(0xFF202026)
    val accent = Color(0xFFFF5A1F)
    val accent2 = Color(0xFFFFB020)
    val secondary = Color(0xFFA8A8B3)
    val gradient = Brush.linearGradient(listOf(accent, accent2))

    private val palettes = listOf(
        Color(1f, 0.35f, 0.12f) to Color(1f, 0.69f, 0.13f),
        Color(0.49f, 0.23f, 0.93f) to Color(0.86f, 0.15f, 0.47f),
        Color(0.05f, 0.65f, 0.91f) to Color(0.13f, 0.83f, 0.93f),
        Color(0.06f, 0.73f, 0.51f) to Color(0.52f, 0.8f, 0.09f),
        Color(0.96f, 0.25f, 0.37f) to Color(0.98f, 0.57f, 0.24f),
        Color(0.39f, 0.4f, 0.95f) to Color(0.02f, 0.71f, 0.83f),
    )

    fun palette(name: String): Brush {
        var h = 0
        for (c in name) h = h * 31 + c.code
        val p = palettes[Math.floorMod(h, palettes.size)]
        return Brush.linearGradient(listOf(p.first, p.second))
    }
}

/** Huisstijl van de ontwikkelaar (lrvdlinden.app), zoals DeveloperBrand in MoreAppsCard.swift */
object DeveloperBrand {
    const val URL = "https://lrvdlinden.app"
    val accent = Color(0xFF8A9DFF)
    val onAccent = Color(0xFF0D1018)
    val muted = Color(0xFF98A0B3)
    val surface = Color(0xFF161B27)
    val line = Color(0xFF262D3D)
    val logoTile = Color(0xFF121726)
    val logoDot = Color(0xFF4C6BFF)
}

@Composable
fun TunrTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = Colors(
            primary = WTheme.accent,
            primaryVariant = WTheme.accent2,
            secondary = WTheme.accent2,
            background = WTheme.bg,
            surface = WTheme.surface,
            onPrimary = Color.White,
            onSurface = Color.White,
            onSurfaceVariant = WTheme.secondary,
        ),
        content = content,
    )
}

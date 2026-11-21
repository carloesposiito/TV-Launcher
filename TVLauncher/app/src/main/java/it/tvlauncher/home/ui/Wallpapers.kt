package it.tvlauncher.home.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** A soft glow, positioned and sized as fractions of the screen. */
class Glow(val x: Float, val y: Float, val radius: Float, val color: Color)

/** Wallpapers are drawn in code: no image assets, instant to load, sharp at any resolution. */
class Wallpaper(
    val name: String,
    val base: List<Color>,
    val glows: List<Glow>,
    /** Focus ring and highlights on this wallpaper. */
    val accent: Color,
)

private fun c(argb: Long, alpha: Float = 1f) = Color(argb).copy(alpha = alpha)

val Wallpapers = listOf(
    Wallpaper(
        "Aurora",
        listOf(c(0xFF0B1026), c(0xFF111C3D), c(0xFF0A2A3A)),
        listOf(Glow(0.80f, 0.18f, 0.65f, c(0xFF2EE6B8, .38f)), Glow(0.22f, 0.88f, 0.75f, c(0xFF7B5CFF, .34f)), Glow(0.55f, 0.50f, 0.50f, c(0xFF2D7DFF, .22f))),
        c(0xFF6EF0D0),
    ),
    Wallpaper(
        "Crepuscolo",
        listOf(c(0xFF1A0B2E), c(0xFF3B1450), c(0xFF1B2556)),
        listOf(Glow(0.18f, 0.14f, 0.65f, c(0xFFFF6FA5, .38f)), Glow(0.86f, 0.90f, 0.65f, c(0xFFFFA45C, .30f)), Glow(0.60f, 0.40f, 0.45f, c(0xFF8E5BFF, .20f))),
        c(0xFFFFB3C9),
    ),
    Wallpaper(
        "Oceano",
        listOf(c(0xFF04121F), c(0xFF06364F), c(0xFF0A5A6B)),
        listOf(Glow(0.82f, 0.14f, 0.65f, c(0xFF39D0FF, .32f)), Glow(0.12f, 0.90f, 0.75f, c(0xFF1C5BFF, .38f)), Glow(0.55f, 0.55f, 0.45f, c(0xFF22E0C0, .16f))),
        c(0xFF7BE0FF),
    ),
    Wallpaper(
        "Foresta",
        listOf(c(0xFF07140E), c(0xFF0F2B1D), c(0xFF1A3D2A)),
        listOf(Glow(0.84f, 0.22f, 0.65f, c(0xFF4CD08A, .30f)), Glow(0.20f, 0.90f, 0.70f, c(0xFFB6E36B, .20f)), Glow(0.50f, 0.45f, 0.45f, c(0xFF1FA67A, .20f))),
        c(0xFFA6F0B8),
    ),
    Wallpaper(
        "Brace",
        listOf(c(0xFF160808), c(0xFF2E0F10), c(0xFF4A1A0E)),
        listOf(Glow(0.86f, 0.86f, 0.70f, c(0xFFFF7A3D, .36f)), Glow(0.14f, 0.18f, 0.65f, c(0xFFFF3D5A, .28f)), Glow(0.55f, 0.50f, 0.40f, c(0xFFFFB347, .14f))),
        c(0xFFFFB38A),
    ),
    Wallpaper(
        "Grafite",
        listOf(c(0xFF0D0F13), c(0xFF1A1E27), c(0xFF232836)),
        listOf(Glow(0.84f, 0.20f, 0.65f, c(0xFF8EA2C8, .20f)), Glow(0.18f, 0.90f, 0.70f, c(0xFF5C6A88, .24f))),
        c(0xFFC9D6F2),
    ),
)

@Composable
fun WallpaperBackground(wallpaper: Wallpaper, modifier: Modifier = Modifier.fillMaxSize()) {
    Canvas(modifier) {
        drawRect(Brush.linearGradient(wallpaper.base, start = Offset.Zero, end = Offset(size.width, size.height)))
        for (g in wallpaper.glows) {
            val center = Offset(g.x * size.width, g.y * size.height)
            val radius = g.radius * size.maxDimension
            drawCircle(
                brush = Brush.radialGradient(listOf(g.color, Color.Transparent), center = center, radius = radius),
                radius = radius,
                center = center,
            )
        }
    }
}

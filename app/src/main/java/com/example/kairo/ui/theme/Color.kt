package com.example.kairo.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** One look: the sky, the panels, the ink and the colour for actions. */
class Palette(
    val night: Boolean, val space: Color, val panel: Color, val panelDeep: Color, val track: Color, val halo: Color,
    val starlight: Color, val muted: Color, val dim: Color, val skyEnd: Color,
    val commute: Color, val study: Color, val meal: Color, val routine: Color, val rest: Color, val moon: Color,
    val star: Color?   // the drifting stars; null means none
)

// The three RedServer themes, with the same colours as the iPhone's, each with a day and a night.
private fun night(space: Long, panel: Long, deep: Long, track: Long, halo: Long, ink: Long, soft: Long, study: Long, star: Long = 0xFFFFFFFF) = Palette(
    true, Color(space), Color(panel), Color(deep), Color(track), Color(halo), Color(ink), Color(soft), Color(0xFF6B7096), Color(deep),
    Color(0xFF2FC4F5), Color(study), Color(0xFFFFC46B), Color(0xFF6EE7B7), Color(0xFF97A1CC), Color(0xFFFF7A6B), Color(star))
private fun day(space: Long, panel: Long, deep: Long, track: Long, halo: Long, ink: Long, soft: Long, study: Long, star: Long? = null) = Palette(
    false, Color(space), Color(panel), Color(deep), Color(track), Color(halo), Color(ink), Color(soft), Color(0xFF8A8598), Color(space),
    Color(0xFF00708F), Color(study), Color(0xFF8A5A00), Color(0xFF1C7A55), Color(0xFF5C6690), Color(0xFFD8483A), star?.let { Color(it) })

object Palettes {
    val names = listOf("contract" to "Contract", "haruki" to "Haruki", "neutral" to "Neutral")
    fun of(look: String, dark: Boolean): Palette = when (look) {
        "haruki" -> if (dark) night(0xFF1A1114, 0xFF2A1D23, 0xFF33242B, 0xFF4A3840, 0xFFF2A7C3, 0xFFEEDFE4, 0xFFD2BFC6, 0xFFC6B3FF, 0xFFF7C6D9)
            else day(0xFFFFF5F7, 0xFFFDEBF0, 0xFFFBE4EA, 0xFFEFCFD9, 0xFF8C3A5E, 0xFF2E1E24, 0xFF6F5660, 0xFF6B4FC0, 0x8CC2527A)
        "neutral" -> if (dark) night(0xFF141517, 0xFF222427, 0xFF2A2D31, 0xFF33363B, 0xFF9DB7D6, 0xFFECEEF0, 0xFFBCC0C6, 0xFFC6B3FF, 0xFFC5D6EC)
            else day(0xFFF3F4F6, 0xFFEAECEF, 0xFFE6E8EC, 0xFFDADDE2, 0xFF3D5A80, 0xFF1D2024, 0xFF4A4F57, 0xFF6B4FC0, 0x8C4F6F99)
        else -> if (dark) night(0xFF110C1B, 0xFF211932, 0xFF2A2040, 0xFF3B2F55, 0xFFB69BFF, 0xFFF3F5FC, 0xFFB4BDD6, 0xFF8EA2FF)
            else day(0xFFF6F3FB, 0xFFEDE7F6, 0xFFE7E0F2, 0xFFD8CFE6, 0xFF6544B0, 0xFF1D1726, 0xFF5E5470, 0xFF3F5BC4)
    }
    /** Read by every colour below, so changing it redraws the screen. */
    var now by mutableStateOf(of("contract", true))
}

// Orbit: the day as a ring. One halo colour for actions, one moon colour for "you are here".
val OrbitSpace: Color get() = Palettes.now.space
val OrbitPanel: Color get() = Palettes.now.panel
val OrbitPanelDeep: Color get() = Palettes.now.panelDeep
val OrbitTrack: Color get() = Palettes.now.track
val OrbitHalo: Color get() = Palettes.now.halo
val OrbitMoon: Color get() = Palettes.now.moon
val OrbitStarlight: Color get() = Palettes.now.starlight
val OrbitMuted: Color get() = Palettes.now.muted
val OrbitDim: Color get() = Palettes.now.dim
val DarkBackgroundStart: Color get() = Palettes.now.space
val DarkBackgroundEnd: Color get() = Palettes.now.skyEnd
val KairoEvent: Color get() = Palettes.now.halo
val KairoCommute: Color get() = Palettes.now.commute
val KairoStudy: Color get() = Palettes.now.study
val KairoMeal: Color get() = Palettes.now.meal
val KairoRoutine: Color get() = Palettes.now.routine
val KairoRest: Color get() = Palettes.now.rest

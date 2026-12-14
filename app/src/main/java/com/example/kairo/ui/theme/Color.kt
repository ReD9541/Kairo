package com.example.kairo.ui.theme

import androidx.compose.ui.graphics.Color

// Orbit: the day as a ring in a night sky. One halo colour for actions, one moon colour for "you are here".
val OrbitSpace = Color(0xFF070B1A)       // the sky
val OrbitPanel = Color(0xFF121933)       // cards, rows, the nav pill
val OrbitPanelDeep = Color(0xFF0E1428)   // rows inside a panel, text fields
val OrbitTrack = Color(0xFF2A3156)       // empty ring track, outlines, sleep
val OrbitHalo = Color(0xFF8EA2FF)        // primary: actions, selection, the logo ring
val OrbitMoon = Color(0xFFFF7A6B)        // you: the now marker, alerts worth a glance
val OrbitStarlight = Color(0xFFE8ECFF)   // text
val OrbitMuted = Color(0xFF9AA3C7)       // secondary text (6.4:1 on the panel)
val OrbitDim = Color(0xFF5B6694)         // ring ticks and disabled only, never body text

// Background gradient behind the stars
val DarkBackgroundStart = OrbitSpace
val DarkBackgroundEnd = Color(0xFF0D1430)

// What things are (each differs in lightness too, so they work without colour vision)
val KairoEvent = OrbitHalo                 // fixed calendar events
val KairoCommute = Color(0xFF00B5EF)       // trips: Sydney bus blue; legs use their own mode colour
val KairoStudy = Color(0xFFC6B3FF)         // deep study & prep
val KairoMeal = Color(0xFFFFC46B)          // meals
val KairoRoutine = Color(0xFF6EE7B7)       // routines, get ready, decompress
val KairoRest = Color(0xFF7F8AB8)          // breaks & sleep

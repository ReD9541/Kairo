package com.example.kairo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.kairo.R

/** Space Grotesk: titles and every number (times, minutes, dates). */
val DisplayFontFamily = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold)
)

/** Inter: everything you read. */
val BodyFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold)
)

/** Japanese (朝 昼 夜, カイロ) only; Inter and Space Grotesk have no kana. */
val NotoSansJPFontFamily = FontFamily(
    Font(R.font.noto_sans_jp, FontWeight.Normal),
    Font(R.font.noto_sans_jp, FontWeight.Medium),
    Font(R.font.noto_sans_jp, FontWeight.Bold)
)

private fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp)

val Typography = Typography(
    displayLarge = style(DisplayFontFamily, FontWeight.Bold, 56, 60, -1.0),
    displayMedium = style(DisplayFontFamily, FontWeight.Bold, 44, 48, -0.8),
    displaySmall = style(DisplayFontFamily, FontWeight.Bold, 36, 40, -0.5),
    headlineLarge = style(DisplayFontFamily, FontWeight.Bold, 32, 36, -0.4),
    headlineMedium = style(DisplayFontFamily, FontWeight.Bold, 28, 32, -0.3),
    headlineSmall = style(DisplayFontFamily, FontWeight.Bold, 24, 28, -0.2),
    titleLarge = style(DisplayFontFamily, FontWeight.Bold, 20, 24),
    titleMedium = style(BodyFontFamily, FontWeight.SemiBold, 15, 20),
    titleSmall = style(BodyFontFamily, FontWeight.Medium, 14, 20),
    bodyLarge = style(BodyFontFamily, FontWeight.Normal, 16, 24),
    bodyMedium = style(BodyFontFamily, FontWeight.Normal, 14, 20),
    bodySmall = style(BodyFontFamily, FontWeight.Normal, 12, 16),
    labelLarge = style(BodyFontFamily, FontWeight.SemiBold, 14, 20),
    labelMedium = style(BodyFontFamily, FontWeight.Medium, 12, 16),
    labelSmall = style(DisplayFontFamily, FontWeight.Bold, 11, 14, 1.6)
)

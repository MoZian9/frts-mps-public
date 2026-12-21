package com.frts.mps.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Both apps take their colours from the company mark: the green of the word and
 * the red of the cherries. Light is the default; the dark scheme is the same two
 * colours lifted for a dark ground, not a different palette.
 */
object Palette {
    val Green = Color(0xFF08A800)
    val GreenDeep = Color(0xFF067A00)
    val GreenLight = Color(0xFF3FC53F)
    val Red = Color(0xFFD32027)
    val RedDeep = Color(0xFF9E1319)
    val RedLight = Color(0xFFFF5A61)
    val Ink = Color(0xFF16181A)
    val InkSoft = Color(0xFF4A4F55)
    val Line = Color(0xFFE3E6E8)
    val Paper = Color(0xFFFFFFFF)
    val PaperSoft = Color(0xFFF7F9F7)
    val Amber = Color(0xFFE0A400)
    val Blue = Color(0xFF1F6FEB)
}

private val Light = lightColorScheme(
    primary = Palette.Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDFF3DF),
    onPrimaryContainer = Palette.GreenDeep,
    secondary = Palette.Red,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBDDDF),
    onSecondaryContainer = Palette.RedDeep,
    background = Palette.PaperSoft,
    onBackground = Palette.Ink,
    surface = Palette.Paper,
    onSurface = Palette.Ink,
    surfaceVariant = Color(0xFFEFF2EF),
    onSurfaceVariant = Palette.InkSoft,
    outline = Palette.Line,
    error = Palette.Red
)

private val Dark = darkColorScheme(
    primary = Palette.GreenLight,
    onPrimary = Color(0xFF04220A),
    primaryContainer = Color(0xFF0B3D12),
    onPrimaryContainer = Color(0xFFC8EFC8),
    secondary = Palette.RedLight,
    onSecondary = Color(0xFF2A0406),
    secondaryContainer = Color(0xFF4A0C0F),
    onSecondaryContainer = Color(0xFFFFD9DB),
    background = Color(0xFF0E1012),
    onBackground = Color(0xFFF1F3F2),
    surface = Color(0xFF171A1C),
    onSurface = Color(0xFFF1F3F2),
    surfaceVariant = Color(0xFF23272A),
    onSurfaceVariant = Color(0xFFC2C7C4),
    outline = Color(0xFF2E3336),
    error = Palette.RedLight
)

/** A properly drawn Arabic face, bundled so no phone's default decides it. */
val CairoFamily = FontFamily(
    androidx.compose.ui.text.font.Font(com.frts.mps.core.R.font.cairo, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.frts.mps.core.R.font.cairo, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(com.frts.mps.core.R.font.cairo, FontWeight.Bold)
)

private fun type(family: FontFamily) = Typography(
    displaySmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 30.sp),
    headlineSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
)

@Composable
fun FrtsTheme(dark: Boolean = false, arabic: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = type(if (arabic) CairoFamily else FontFamily.Default),
        content = content
    )
}

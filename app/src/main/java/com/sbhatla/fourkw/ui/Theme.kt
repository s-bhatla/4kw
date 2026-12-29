package com.sbhatla.fourkw.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sbhatla.fourkw.R

/** Black-grey ground; colour belongs to categories, red to unaccounted time. */
object Ink {
    val Ground = Color(0xFF0E0E0F)
    val Surface1 = Color(0xFF151517)
    val Surface2 = Color(0xFF1C1D20)
    val Surface3 = Color(0xFF24252A)
    val Outline = Color(0xFF33353B)
    val Hairline = Color(0xFF2A2C31)
    val Text = Color(0xFFE9E9EC)
    val Text2 = Color(0xFF9C9EA6)
    /** Quietest text that still clears 4.5:1 on the ground and on Surface1. */
    val Text3 = Color(0xFF7E818A)
    val Red = Color(0xFFE5483D)
    /** Observed but unexplained time: drawn as minute dashes, never filled. */
    val Unknown = Color(0xFF4A4C53)
}

private val colors = darkColorScheme(
    primary = Ink.Text,
    onPrimary = Ink.Ground,
    primaryContainer = Ink.Surface3,
    onPrimaryContainer = Ink.Text,
    secondary = Ink.Text2,
    onSecondary = Ink.Ground,
    secondaryContainer = Ink.Surface3,
    onSecondaryContainer = Ink.Text,
    tertiary = Ink.Text2,
    background = Ink.Ground,
    onBackground = Ink.Text,
    surface = Ink.Ground,
    onSurface = Ink.Text,
    surfaceVariant = Ink.Surface2,
    onSurfaceVariant = Ink.Text2,
    surfaceTint = Ink.Ground,
    surfaceContainerLowest = Ink.Ground,
    surfaceContainerLow = Ink.Surface1,
    surfaceContainer = Ink.Surface2,
    surfaceContainerHigh = Ink.Surface3,
    surfaceContainerHighest = Color(0xFF2C2D33),
    surfaceBright = Color(0xFF2C2D33),
    surfaceDim = Ink.Ground,
    inverseSurface = Ink.Text,
    inverseOnSurface = Ink.Ground,
    // Snackbar actions sit on the light inverse surface; ink, never M3's default purple.
    inversePrimary = Ink.Surface3,
    outline = Ink.Outline,
    outlineVariant = Ink.Hairline,
    error = Ink.Red,
    onError = Color.White,
    scrim = Color.Black,
)

@OptIn(ExperimentalTextApi::class)
private fun martian(weight: Int, width: Float) = Font(
    R.font.martian_mono,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

@OptIn(ExperimentalTextApi::class)
private fun flex(weight: Int) = Font(
    R.font.roboto_flex,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Roboto Flex for every word: titles, labels, body. */
val SansFamily = FontFamily(flex(300), flex(400), flex(500), flex(600), flex(700))

private val typography = Typography().run {
    Typography(
        displayLarge = displayLarge.copy(fontFamily = SansFamily),
        displayMedium = displayMedium.copy(fontFamily = SansFamily),
        displaySmall = displaySmall.copy(fontFamily = SansFamily),
        headlineLarge = headlineLarge.copy(fontFamily = SansFamily),
        headlineMedium = headlineMedium.copy(fontFamily = SansFamily),
        headlineSmall = headlineSmall.copy(fontFamily = SansFamily),
        titleLarge = titleLarge.copy(fontFamily = SansFamily),
        titleMedium = titleMedium.copy(fontFamily = SansFamily),
        titleSmall = titleSmall.copy(fontFamily = SansFamily),
        bodyLarge = bodyLarge.copy(fontFamily = SansFamily),
        bodyMedium = bodyMedium.copy(fontFamily = SansFamily),
        bodySmall = bodySmall.copy(fontFamily = SansFamily),
        labelLarge = labelLarge.copy(fontFamily = SansFamily),
        labelMedium = labelMedium.copy(fontFamily = SansFamily),
        labelSmall = labelSmall.copy(fontFamily = SansFamily),
    )
}

/** Martian Mono, slightly condensed: times, codes and small measurements. */
val MonoFamily = FontFamily(martian(300, 87.5f), martian(400, 87.5f), martian(500, 87.5f), martian(700, 87.5f))

/** Martian Mono at full width: the date and the numbers that lead. */
val MonoWideFamily = FontFamily(martian(300, 112.5f), martian(400, 112.5f), martian(500, 112.5f))

/** Measurement voice. Monospace is used only for numbers, times and codes, never for prose. */
object Mono {
    val Tiny = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight(500), fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = 0.06.em)
    val Small = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight(400), fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.06.em)
    val Label = TextStyle(fontFamily = MonoWideFamily, fontWeight = FontWeight(500), fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.06.em)
    val Figure = TextStyle(fontFamily = MonoWideFamily, fontWeight = FontWeight(500), fontSize = 11.sp, lineHeight = 13.sp)
    val Display = TextStyle(fontFamily = MonoWideFamily, fontWeight = FontWeight(300), fontSize = 44.sp, lineHeight = 44.sp, letterSpacing = (-0.02).em)
}

@Composable
fun FourKwTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

package com.meganotes.undercover.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Palette « Nuit infiltration » : fond violet profond, accent lavande et
 * une couleur d'accent par rôle pour une lecture immédiate des écrans.
 */
object UndercoverPalette {
    // Fonds et surfaces
    val Night = Color(0xFF1A1030)               // fond violet profond
    val NightDeep = Color(0xFF120A24)           // bas du dégradé de fond
    val NightSurface = Color(0xFF251A42)        // cartes
    val NightSurfaceVariant = Color(0xFF322552) // surfaces variantes

    // Textes
    val OnNight = Color(0xFFEFEAFB)             // texte principal
    val OnNightVariant = Color(0xFFCFC3E8)      // texte secondaire (contraste renforcé)

    // Contours des champs et boutons (lisibles sur fond nuit, ratio >= 3:1)
    val Outline = Color(0xFF7A66A8)

    // Accent principal lavande
    val Lavender = Color(0xFFB79CED)
    val OnLavender = Color(0xFF2A1B4A)
    val LavenderContainer = Color(0xFF3D2A63)
    val OnLavenderContainer = Color(0xFFE6DCFF)

    // Accents par rôle
    val Undercover = Color(0xFFEF5350) // rouge
    val White = Color(0xFFF4F1FF)      // blanc
    val Goddess = Color(0xFFE3B341)    // or
    val Lovers = Color(0xFFF48FB1)     // rose
    val Meme = Color(0xFF4FC38A)       // vert
    val Avenger = Color(0xFFF2994A)    // orange
    val Ghost = Color(0xFF9AA3B2)      // gris
    val Duelists = Color(0xFF5B8DEF)   // bleu
}

private val NightColorScheme = darkColorScheme(
    primary = UndercoverPalette.Lavender,
    onPrimary = UndercoverPalette.OnLavender,
    primaryContainer = UndercoverPalette.LavenderContainer,
    onPrimaryContainer = UndercoverPalette.OnLavenderContainer,
    secondary = Color(0xFF9D8BC7),
    onSecondary = Color(0xFF1E1533),
    secondaryContainer = Color(0xFF3A2B57),
    onSecondaryContainer = Color(0xFFE0D6F5),
    background = UndercoverPalette.Night,
    onBackground = UndercoverPalette.OnNight,
    surface = UndercoverPalette.Night,
    onSurface = UndercoverPalette.OnNight,
    surfaceVariant = UndercoverPalette.NightSurfaceVariant,
    onSurfaceVariant = UndercoverPalette.OnNightVariant,
    outline = UndercoverPalette.Outline,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

/**
 * Typographie lisible : titres affirmés, texte courant aéré, labels espacés.
 * bodySmall, bodyMedium et labelMedium sont définis explicitement pour ne
 * pas retomber sur les petits défauts Material3 (12.sp).
 */
internal val NightTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 1.25.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun UndercoverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NightColorScheme,
        typography = NightTypography,
        content = content
    )
}

package com.meganotes.undercover.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fous de la palette « Nuit infiltration » : fond violet profond
 * attendu, contrastes WCAG lisibles et couleurs de rôle distinctes.
 */
class UndercoverPaletteTest {

    /** Luminosité relative WCAG d'une couleur. */
    private fun relativeLuminance(color: Color): Double {
        val argb = color.toArgb()
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Ratio de contraste WCAG entre deux couleurs (1..21). */
    private fun contrastRatio(first: Color, second: Color): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private val roleColors = mapOf(
        "Undercover" to UndercoverPalette.Undercover,
        "White" to UndercoverPalette.White,
        "Goddess" to UndercoverPalette.Goddess,
        "Lovers" to UndercoverPalette.Lovers,
        "Meme" to UndercoverPalette.Meme,
        "Avenger" to UndercoverPalette.Avenger,
        "Ghost" to UndercoverPalette.Ghost,
        "Duelists" to UndercoverPalette.Duelists
    )

    @Test
    fun fondNuitEstLeVioletProfondAttendu() {
        assertEquals(0xFF1A1030.toInt(), UndercoverPalette.Night.toArgb())
    }

    @Test
    fun textePrincipalEstLisibleSurFondNuit() {
        val ratio = contrastRatio(UndercoverPalette.OnNight, UndercoverPalette.Night)
        assertTrue("Contraste texte/fond insuffisant : $ratio", ratio >= 7.0)
    }

    @Test
    fun texteSecondaireEstLisibleSurFondNuit() {
        val ratio = contrastRatio(UndercoverPalette.OnNightVariant, UndercoverPalette.Night)
        assertTrue("Contraste texte secondaire/fond insuffisant : $ratio", ratio >= 7.0)
    }

    @Test
    fun texteSecondaireEstLisibleSurLesCartes() {
        val surCarte = contrastRatio(UndercoverPalette.OnNightVariant, UndercoverPalette.NightSurface)
        assertTrue("Contraste texte secondaire/carte insuffisant : $surCarte", surCarte >= 7.0)
        val surVariante = contrastRatio(UndercoverPalette.OnNightVariant, UndercoverPalette.NightSurfaceVariant)
        assertTrue("Contraste texte secondaire/surface variante insuffisant : $surVariante", surVariante >= 4.5)
    }

    @Test
    fun contourEstVisibleSurLesFondsNuit() {
        val surFond = contrastRatio(UndercoverPalette.Outline, UndercoverPalette.Night)
        assertTrue("Contour peu visible sur le fond nuit : $surFond", surFond >= 3.0)
        val surCarte = contrastRatio(UndercoverPalette.Outline, UndercoverPalette.NightSurface)
        assertTrue("Contour peu visible sur les cartes : $surCarte", surCarte >= 3.0)
    }

    @Test
    fun accentLavandeEstLisibleSurFondNuit() {
        val ratio = contrastRatio(UndercoverPalette.Lavender, UndercoverPalette.Night)
        assertTrue("Contraste accent/fond insuffisant : $ratio", ratio >= 4.5)
    }

    @Test
    fun couleursDeRolesSontDistinctesDeuxADuex() {
        assertEquals(8, roleColors.size)
        val argbValues = roleColors.values.map { it.toArgb() }
        assertEquals(argbValues.size, argbValues.toSet().size)
    }

    @Test
    fun chaqueCouleurDeRoleResteVisibleSurFondNuit() {
        roleColors.forEach { (role, color) ->
            val ratio = contrastRatio(color, UndercoverPalette.Night)
            assertTrue("Rôle $role peu visible sur le fond nuit : $ratio", ratio >= 3.0)
        }
    }

    @Test
    fun chaqueCouleurDeRoleResteVisibleSurLesCartes() {
        roleColors.forEach { (role, color) ->
            val ratio = contrastRatio(color, UndercoverPalette.NightSurface)
            assertTrue("Rôle $role peu visible sur les cartes : $ratio", ratio >= 3.0)
        }
    }
}

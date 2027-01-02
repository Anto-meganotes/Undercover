package com.meganotes.undercover.ui.theme

import androidx.compose.ui.unit.sp
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fous de lisibilité sur la typographie « Nuit infiltration » :
 * les petits styles (bodySmall, labelMedium) doivent être définis
 * explicitement et rester au-dessus des petits défauts Material3 (12.sp),
 * sous peine de textes secondaires illisibles sur mobile.
 */
class NightTypographyTest {

    @Test
    fun bodySmallResteLisible() {
        val style = NightTypography.bodySmall
        assertTrue("bodySmall trop petit : ${style.fontSize}", style.fontSize >= 14.sp)
        assertTrue("Interligne bodySmall insuffisant : ${style.lineHeight}", style.lineHeight >= 20.sp)
    }

    @Test
    fun bodyMediumResteLisible() {
        val style = NightTypography.bodyMedium
        assertTrue("bodyMedium trop petit : ${style.fontSize}", style.fontSize >= 15.sp)
        assertTrue("Interligne bodyMedium insuffisant : ${style.lineHeight}", style.lineHeight >= 22.sp)
    }

    @Test
    fun labelMediumResteLisible() {
        val style = NightTypography.labelMedium
        assertTrue("labelMedium trop petit : ${style.fontSize}", style.fontSize >= 13.sp)
        assertTrue("Interligne labelMedium insuffisant : ${style.lineHeight}", style.lineHeight >= 18.sp)
    }

    @Test
    fun hierarchieDesTaillesEstCoherente() {
        assertTrue(NightTypography.bodySmall.fontSize < NightTypography.bodyMedium.fontSize)
        assertTrue(NightTypography.bodyMedium.fontSize <= NightTypography.bodyLarge.fontSize)
        assertTrue(NightTypography.labelMedium.fontSize <= NightTypography.labelLarge.fontSize)
    }
}

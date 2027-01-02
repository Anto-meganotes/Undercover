package com.meganotes.undercover.ui

import com.meganotes.undercover.game.GamePhase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSecurityTest {

    @Test
    fun privatePhasesBlockScreenshots() {
        // Révélation du mot secret, vote secret, devinette finale.
        assertTrue(GamePhase.WORD_REVEAL.blocksScreenshots())
        assertTrue(GamePhase.VOTE.blocksScreenshots())
        assertTrue(GamePhase.FINAL_GUESS.blocksScreenshots())
    }

    @Test
    fun allOtherPhasesAllowScreenshots() {
        val privatePhases = setOf(
            GamePhase.WORD_REVEAL,
            GamePhase.VOTE,
            GamePhase.FINAL_GUESS
        )
        // Garde-fou exhaustif : toute phase nouvelle ou oubliée dans la
        // liste privée reste capturable par défaut.
        GamePhase.entries.filterNot { it in privatePhases }.forEach { phase ->
            assertFalse("La phase $phase doit rester capturable", phase.blocksScreenshots())
        }
    }
}

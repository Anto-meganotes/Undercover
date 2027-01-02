package com.meganotes.undercover.ui

import com.meganotes.undercover.game.GamePhase
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.UndercoverGameEngine
import com.meganotes.undercover.game.WordPair
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSecurityTest {

    @Test
    fun privatePhasesBlockScreenshots() {
        // Révélation du mot secret, vote secret, verdict secret de la
        // Déesse, choix secret de la Vengeuse, devinette finale.
        assertTrue(GamePhase.WORD_REVEAL.blocksScreenshots())
        assertTrue(GamePhase.VOTE.blocksScreenshots())
        assertTrue(GamePhase.GODDESS_VERDICT.blocksScreenshots())
        assertTrue(GamePhase.VENGEANCE.blocksScreenshots())
        assertTrue(GamePhase.FINAL_GUESS.blocksScreenshots())
    }

    @Test
    fun allOtherPhasesAllowScreenshots() {
        val privatePhases = setOf(
            GamePhase.WORD_REVEAL,
            GamePhase.VOTE,
            GamePhase.GODDESS_VERDICT,
            GamePhase.VENGEANCE,
            GamePhase.FINAL_GUESS
        )
        // Garde-fou exhaustif : toute phase nouvelle ou oubliée dans la
        // liste privée reste capturable par défaut.
        GamePhase.entries.filterNot { it in privatePhases }.forEach { phase ->
            assertFalse("La phase $phase doit rester capturable", phase.blocksScreenshots())
        }
    }

    @Test
    fun engineConcealedPhasesBlockScreenshots() {
        // Garde-fou croisé avec le moteur : toute phase que
        // concealPrivateScreen masque au passage en arrière-plan (écran
        // privé) doit aussi bloquer les captures d'écran. La réciproque
        // n'est pas exigée : VENGEANCE bloque les captures sans être
        // masquée par le moteur (pas de phase de passage de relais dédiée).
        val engine = UndercoverGameEngine()
        GamePhase.entries.forEach { phase ->
            val state = GameState(
                phase = phase,
                players = emptyList(),
                pair = WordPair(civilian = "civil", undercover = "under"),
                activePlayerId = 0,
                finalOptions = emptyList(),
                themeName = "theme"
            )
            val concealed = engine.concealPrivateScreen(state)
            if (concealed.phase != phase) {
                assertTrue(
                    "La phase $phase est masquée par le moteur : elle doit bloquer les captures",
                    phase.blocksScreenshots()
                )
            }
        }
    }
}

package com.meganotes.undercover.game

import com.meganotes.undercover.data.WordRepository
import com.meganotes.undercover.ui.SetupUiState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameStateSerializationTest {
    private val names = listOf("Alice", "Bruno", "Chloé")

    @Test
    fun gameStateCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            names,
            WordRepository.themes
        )

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun gameStateWithVotesCanBeSerialized() {
        val engine = UndercoverGameEngine(Random(7))
        val voteState = advanceToVote(engine, engine.start(names, WordRepository.themes))
        val voter = voteState.activePlayer
        val suspect = voteState.activePlayers.first { it.id != voter.id }
        val state = engine.vote(voteState, suspect.id)

        assertTrue(state.votes.isNotEmpty())
        assertEquals(state, roundTrip(state))
    }

    @Test
    fun setupStateCanBeSerialized() {
        assertEquals(SetupUiState(), roundTrip(SetupUiState()))
    }

    private fun advanceToVote(
        engine: UndercoverGameEngine,
        initialState: GameState
    ): GameState {
        var state = initialState
        while (state.phase != GamePhase.VOTE) {
            state = when (state.phase) {
                GamePhase.WORD_HANDOFF -> engine.revealWord(state)
                GamePhase.WORD_REVEAL -> engine.wordHidden(state)
                GamePhase.CLUE -> engine.clueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> engine.votingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
        }
        return state
    }

    private fun roundTrip(value: Any): Any {
        val output = ByteArrayOutputStream()
        ObjectOutputStream(output).use { stream ->
            stream.writeObject(value)
        }
        return ObjectInputStream(ByteArrayInputStream(output.toByteArray())).use { stream ->
            stream.readObject()
        }
    }
}

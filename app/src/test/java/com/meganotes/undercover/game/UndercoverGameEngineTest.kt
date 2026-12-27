package com.meganotes.undercover.game

import com.meganotes.undercover.data.WordRepository
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class UndercoverGameEngineTest {
    private val names = listOf("Alice", "Bruno", "Chloé", "David", "Emma")
    private val themes = WordRepository.themes

    @Test
    fun startAssignsOneUndercoverAndConsistentWords() {
        val state = engine().start(names.take(4), listOf(themes.first()))

        assertEquals(GamePhase.WORD_HANDOFF, state.phase)
        assertEquals(4, state.players.size)
        assertEquals(1, state.players.count { it.isUndercover })
        assertEquals(4, state.finalOptions.distinct().size)
        assertTrue(state.pair.civilian in state.finalOptions)
        state.players.forEach { player ->
            val expectedWord = if (player.isUndercover) {
                state.pair.undercover
            } else {
                state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun wordRevealVisitsEveryPlayerBeforeClues() {
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()))
        val revealedIds = mutableListOf<Int>()

        repeat(4) {
            revealedIds += state.activePlayerId
            state = gameEngine.revealWord(state)
            assertEquals(GamePhase.WORD_REVEAL, state.phase)
            state = gameEngine.wordHidden(state)
        }

        assertEquals(state.players.map { it.id }, revealedIds)
        assertEquals(GamePhase.CLUE, state.phase)
        assertEquals(state.players.first().id, state.activePlayerId)
    }

    @Test
    fun undercoverCanWinWithCorrectFinalGuess() {
        val gameEngine = engine()
        val finalState = reachFinalGuess(gameEngine, names.take(4))

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            finalState.pair.civilian
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.UNDERCOVER, result.winner)
        assertEquals(finalState.pair.civilian, result.finalGuess)
    }

    @Test
    fun civiliansWinWhenUndercoverGuessIsWrong() {
        val gameEngine = engine()
        val finalState = reachFinalGuess(gameEngine, names.take(4))
        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.CIVILIANS, result.winner)
        assertEquals(wrongGuess, result.finalGuess)
    }

    @Test
    fun undercoverWinsWhenCiviliansAreNoLongerMajority() {
        val gameEngine = engine()
        val voteState = reachVote(gameEngine, gameEngine.start(names.take(3), listOf(themes.first())))
        val target = voteState.players.first { !it.isUndercover }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.players.single { it.isUndercover }
            } else {
                target
            }
        }

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.UNDERCOVER, result.winner)
        assertTrue(result.playerById(target.id).eliminated)
    }

    @Test
    fun civilianEliminationContinuesWhenCiviliansRemainMajority() {
        val gameEngine = engine()
        val voteState = reachVote(gameEngine, gameEngine.start(names, listOf(themes.first())))
        val target = voteState.players.first { !it.isUndercover }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.players.single { it.isUndercover }
            } else {
                target
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertEquals(4, result.activePlayers.size)

        val nextRound = gameEngine.nextRound(result)
        assertEquals(GamePhase.CLUE, nextRound.phase)
        assertEquals(2, nextRound.round)
        assertTrue(nextRound.votes.isEmpty())
        assertNull(nextRound.eliminatedPlayerId)
        assertTrue(nextRound.playerById(target.id).eliminated)
    }

    @Test
    fun tiedVoteStartsAnotherRoundWithoutElimination() {
        val gameEngine = engine()
        val voteState = reachVote(gameEngine, gameEngine.start(names.take(3), listOf(themes.first())))

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            val activePlayers = currentState.activePlayers
            val voterIndex = activePlayers.indexOfFirst { it.id == voter.id }
            activePlayers[(voterIndex + 1) % activePlayers.size]
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertTrue(result.voteTie)
        assertNull(result.eliminatedPlayerId)
        assertTrue(result.players.none { it.eliminated })

        val nextRound = gameEngine.nextRound(result)
        assertEquals(GamePhase.CLUE, nextRound.phase)
        assertEquals(2, nextRound.round)
        assertFalse(nextRound.voteTie)
    }

    @Test
    fun startValidatesPlayersAndThemes() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(2), listOf(themes.first()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(listOf("Alice", "Alice", "Bruno"), listOf(themes.first()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(listOf("Alice", "", "Bruno"), listOf(themes.first()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(3), emptyList())
        }
    }

    @Test
    fun everyThemeCanStartAGame() {
        val gameEngine = engine()

        themes.forEach { theme ->
            val state = gameEngine.start(names.take(3), listOf(theme))
            assertEquals(3, state.players.size)
            assertEquals(4, state.finalOptions.size)
        }
    }

    private fun reachFinalGuess(
        gameEngine: UndercoverGameEngine,
        playerNames: List<String>
    ): GameState {
        val voteState = reachVote(gameEngine, gameEngine.start(playerNames, listOf(themes.first())))
        val undercover = voteState.players.single { it.isUndercover }
        return castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.isUndercover) {
                currentState.activePlayers.first { !it.isUndercover }
            } else {
                undercover
            }
        }.also { result ->
            assertEquals(GamePhase.FINAL_HANDOFF, result.phase)
            assertEquals(undercover.id, result.eliminatedPlayerId)
            assertTrue(result.playerById(undercover.id).eliminated)
        }
    }

    private fun reachVote(
        gameEngine: UndercoverGameEngine,
        initialState: GameState
    ): GameState {
        var state = initialState
        while (state.phase != GamePhase.VOTE) {
            state = when (state.phase) {
                GamePhase.WORD_HANDOFF -> gameEngine.revealWord(state)
                GamePhase.WORD_REVEAL -> gameEngine.wordHidden(state)
                GamePhase.CLUE -> gameEngine.clueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> gameEngine.votingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
        }
        return state
    }

    private fun castVotes(
        gameEngine: UndercoverGameEngine,
        initialState: GameState,
        suspectSelector: (GameState, Player) -> Player
    ): GameState {
        var state = initialState
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                gameEngine.votingStarted(state)
            } else {
                val suspect = suspectSelector(state, state.activePlayer)
                gameEngine.vote(state, suspect.id)
            }
        }
        return state
    }

    private fun engine() = UndercoverGameEngine(Random(42))
}

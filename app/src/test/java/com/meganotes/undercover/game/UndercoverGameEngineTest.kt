package com.meganotes.undercover.game

import com.meganotes.undercover.data.WordRepository
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class UndercoverGameEngineTest {
    private val names = listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas")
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
        val voteState = reachVote(gameEngine, gameEngine.start(names.take(5), listOf(themes.first())))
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

    @Test
    fun startStoresThemeName() {
        val state = engine().start(names.take(3), listOf(themes.first()))

        assertEquals(themes.first().name, state.themeName)
    }

    @Test
    fun startRejectsNamesThatAreTooLong() {
        val gameEngine = engine()
        val longName = "A".repeat(UndercoverGameEngine.MAX_PLAYER_NAME_LENGTH + 1)

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(listOf(longName, "Bruno", "Chloé"), listOf(themes.first()))
        }
    }

    @Test
    fun privateWordCanBeConcealedWithoutAdvancingPlayer() {
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()))
        state = gameEngine.revealWord(state)
        val playerId = state.activePlayerId

        state = gameEngine.concealPrivateScreen(state)

        assertEquals(GamePhase.WORD_HANDOFF, state.phase)
        assertEquals(playerId, state.activePlayerId)

        state = gameEngine.revealWord(state)
        state = gameEngine.wordHidden(state)
        assertEquals(1, state.activePlayerId)
    }

    @Test
    fun privateVoteCanBeConcealedWithoutAddingVote() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(3), listOf(themes.first()))
        )
        val voterId = voteState.activePlayerId

        val concealedState = gameEngine.concealPrivateScreen(voteState)

        assertEquals(GamePhase.VOTE_HANDOFF, concealedState.phase)
        assertEquals(voterId, concealedState.activePlayerId)
        assertTrue(concealedState.votes.isEmpty())
    }

    @Test
    fun finalGuessCanBeConcealedWithoutLosingPlayer() {
        val gameEngine = engine()
        val finalState = reachFinalGuess(gameEngine, names.take(4))
        val guessState = gameEngine.finalGuessStarted(finalState)

        val concealedState = gameEngine.concealPrivateScreen(guessState)

        assertEquals(GamePhase.FINAL_HANDOFF, concealedState.phase)
        assertEquals(finalState.activePlayerId, concealedState.activePlayerId)
    }

    @Test
    fun rematchAvoidsPreviousPairAndUndercover() {
        val gameEngine = engine()
        val firstState = gameEngine.start(names.take(4), themes)

        val secondState = gameEngine.start(names.take(4), themes, firstState)

        assertNotEquals(firstState.pair, secondState.pair)
        assertNotEquals(
            firstState.players.single { it.isUndercover }.name,
            secondState.players.single { it.isUndercover }.name
        )
    }

    @Test
    fun rematchExcludesAllPreviousUndercovers() {
        val gameEngine = engine()
        val firstState = gameEngine.start(
            names.take(6),
            themes,
            undercoverCount = 2
        )
        val firstUndercoverNames = firstState.players
            .filter { it.isUndercover }
            .map { it.name }
            .toSet()
        assertEquals(2, firstUndercoverNames.size)

        val secondState = gameEngine.start(
            names.take(6),
            themes,
            firstState,
            undercoverCount = 2
        )
        val secondUndercoverNames = secondState.players
            .filter { it.isUndercover }
            .map { it.name }
            .toSet()

        assertEquals(2, secondUndercoverNames.size)
        assertTrue(secondUndercoverNames.intersect(firstUndercoverNames).isEmpty())
    }

    @Test
    fun rematchFallsBackWhenPreviousUndercoversLeaveTooFewCandidates() {
        val gameEngine = engine()
        val firstState = gameEngine.start(
            names.take(3),
            themes,
            undercoverCount = 2
        )

        val secondState = gameEngine.start(
            names.take(3),
            themes,
            firstState,
            undercoverCount = 2
        )

        assertEquals(2, secondState.players.count { it.isUndercover })
    }

    @Test
    fun startAssignsConfiguredUndercoverAndWhiteCounts() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            undercoverCount = 2,
            whiteCount = 1
        )

        assertEquals(2, state.players.count { it.isUndercover })
        assertEquals(1, state.players.count { it.isWhite })
        assertEquals(3, state.players.count { !it.isUndercover && !it.isWhite })
        val white = state.players.single { it.isWhite }
        assertEquals(UndercoverGameEngine.WHITE_WORD, white.word)
        state.players.filter { !it.isWhite }.forEach { player ->
            val expectedWord = if (player.isUndercover) {
                state.pair.undercover
            } else {
                state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun startRejectsInvalidRoleCounts() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), undercoverCount = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), whiteCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), undercoverCount = 3, whiteCount = 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(3), listOf(themes.first()), undercoverCount = 2, whiteCount = 1)
        }
    }

    @Test
    fun startRejectsMoreThanOneWhite() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), whiteCount = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 2,
                whiteCount = 2
            )
        }
    }

    @Test
    fun whiteWinsWhenEliminated() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(5), listOf(themes.first()), whiteCount = 1)
        )
        val white = voteState.players.single { it.isWhite }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == white.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                white
            }
        }

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.WHITE, result.winner)
        assertTrue(result.playerById(white.id).eliminated)
    }

    @Test
    fun multipleUndercoversTriggerFinalGuessOnlyWhenAllAreEliminated() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(6), listOf(themes.first()), undercoverCount = 2)
        )
        val undercovers = voteState.players.filter { it.isUndercover }

        val firstResult = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == undercovers.first().id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                undercovers.first()
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, firstResult.phase)
        assertTrue(firstResult.playerById(undercovers.first().id).eliminated)

        val secondVote = reachVote(gameEngine, gameEngine.nextRound(firstResult))
        val secondResult = castVotes(gameEngine, secondVote) { currentState, voter ->
            if (voter.id == undercovers.last().id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                undercovers.last()
            }
        }

        assertEquals(GamePhase.FINAL_HANDOFF, secondResult.phase)
        assertEquals(undercovers.last().id, secondResult.eliminatedPlayerId)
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

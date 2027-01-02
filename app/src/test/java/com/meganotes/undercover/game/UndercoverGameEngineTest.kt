package com.meganotes.undercover.game

import com.meganotes.undercover.data.WordRepository
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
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
    fun rapidDoubleActionOnAdvancedStateIsASafeNoOp() {
        // Régression (double-clic rapide) : rejouer une transition sur un
        // état déjà avancé doit être un no-op idempotent (état inchangé,
        // aucune exception) et non une IllegalArgumentException.
        val gameEngine = engine()
        val initial = gameEngine.start(names.take(4), listOf(themes.first()))

        // revealWord rejoué sur l'état avancé (WORD_REVEAL).
        val revealed = gameEngine.revealWord(initial)
        assertEquals(GamePhase.WORD_REVEAL, revealed.phase)
        assertSame(revealed, gameEngine.revealWord(revealed))

        // wordHidden rejoué sur l'état avancé (WORD_HANDOFF du joueur
        // suivant), et clueSubmitted hors de sa phase CLUE.
        val hidden = gameEngine.wordHidden(revealed)
        assertEquals(GamePhase.WORD_HANDOFF, hidden.phase)
        assertSame(hidden, gameEngine.wordHidden(hidden))
        assertSame(hidden, gameEngine.clueSubmitted(hidden))

        // votingStarted rejoué sur l'état avancé (VOTE) ; revealWord et
        // nextRound hors de leur phase.
        val voteState = reachVote(gameEngine, initial)
        assertEquals(GamePhase.VOTE, voteState.phase)
        assertSame(voteState, gameEngine.votingStarted(voteState))
        assertSame(voteState, gameEngine.revealWord(voteState))
        assertSame(voteState, gameEngine.nextRound(voteState))

        // vote rejoué sur l'état avancé à chaque tour : no-op. Tout le
        // monde vote pour le même civil, éliminé sans faire basculer la
        // partie (il reste 2 civils contre 1 Undercover).
        val target = voteState.activePlayers.first { !it.isUndercover && !it.isWhite }
        var state = voteState
        while (state.phase == GamePhase.VOTE) {
            val suspect = if (state.activePlayerId == target.id) {
                state.activePlayers.first { it.id != target.id }
            } else {
                target
            }
            val advanced = gameEngine.vote(state, suspect.id)
            assertSame(advanced, gameEngine.vote(advanced, suspect.id))
            state = if (advanced.phase == GamePhase.VOTE_HANDOFF) {
                gameEngine.votingStarted(advanced)
            } else {
                advanced
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, state.phase)
        assertEquals(target.id, state.eliminatedPlayerId)

        // nextRound rejoué sur l'état avancé (CLUE) : no-op.
        val round2 = gameEngine.nextRound(state)
        assertEquals(GamePhase.CLUE, round2.phase)
        assertSame(round2, gameEngine.nextRound(round2))

        // Manche 2 : tout le monde vote contre l'Undercover, dernier
        // infiltré éliminé -> FINAL_HANDOFF.
        val undercover = round2.players.single { it.isUndercover }
        var finalHandoff = reachVote(gameEngine, round2)
        while (finalHandoff.phase == GamePhase.VOTE || finalHandoff.phase == GamePhase.VOTE_HANDOFF) {
            finalHandoff = if (finalHandoff.phase == GamePhase.VOTE_HANDOFF) {
                gameEngine.votingStarted(finalHandoff)
            } else {
                val suspect = if (finalHandoff.activePlayerId == undercover.id) {
                    finalHandoff.activePlayers.first { it.id != undercover.id }
                } else {
                    undercover
                }
                gameEngine.vote(finalHandoff, suspect.id)
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, finalHandoff.phase)

        // finalGuessStarted rejoué sur l'état avancé (FINAL_GUESS) : no-op.
        val guessState = gameEngine.finalGuessStarted(finalHandoff)
        assertEquals(GamePhase.FINAL_GUESS, guessState.phase)
        assertSame(guessState, gameEngine.finalGuessStarted(guessState))

        // submitFinalGuess rejoué sur l'état avancé (GAME_OVER) : no-op.
        val wrongGuess = guessState.finalOptions.first { it != guessState.pair.civilian }
        val gameOver = gameEngine.submitFinalGuess(guessState, wrongGuess)
        assertEquals(GamePhase.GAME_OVER, gameOver.phase)
        assertSame(gameOver, gameEngine.submitFinalGuess(gameOver, wrongGuess))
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
    fun startAcceptsMultipleWhites() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            undercoverCount = 1,
            whiteCount = 3
        )

        assertEquals(1, state.players.count { it.isUndercover })
        assertEquals(3, state.players.count { it.isWhite })
        assertEquals(2, state.players.count { !it.isUndercover && !it.isWhite })
        state.players.filter { it.isWhite }.forEach { white ->
            assertEquals(UndercoverGameEngine.WHITE_WORD, white.word)
        }
    }

    @Test
    fun startRejectsTooManySpecialRoles() {
        val gameEngine = engine()

        // 4 joueurs : 1 Undercover + 3 Whites ne laisse aucun civil.
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(
                names.take(4),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 3
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 2,
                whiteCount = 4
            )
        }
    }

    @Test
    fun eliminatedWhiteGetsFinalGuessChance() {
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

        assertEquals(GamePhase.FINAL_HANDOFF, result.phase)
        assertEquals(white.id, result.activePlayerId)
        assertEquals(white.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(white.id).eliminated)
        assertNull(result.winner)
    }

    @Test
    fun whiteWinsWithCorrectFinalGuess() {
        val gameEngine = engine()
        val finalState = reachWhiteFinalGuess(gameEngine, names.take(5), whiteCount = 1)
        val white = finalState.activePlayer
        assertTrue(white.isWhite)

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            finalState.pair.civilian
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.WHITE, result.winner)
        assertEquals(finalState.pair.civilian, result.finalGuess)
    }

    @Test
    fun whiteFailedFinalGuessContinuesGameWhenCiviliansRemainMajority() {
        val gameEngine = engine()
        val finalState = reachWhiteFinalGuess(gameEngine, names.take(5), whiteCount = 1)
        val white = finalState.activePlayer
        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertNull(result.winner)
        assertEquals(white.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(white.id).eliminated)

        val nextRound = gameEngine.nextRound(result)
        assertEquals(GamePhase.CLUE, nextRound.phase)
        assertEquals(2, nextRound.round)
        assertTrue(nextRound.playerById(white.id).eliminated)
    }

    @Test
    fun whiteFailedFinalGuessEndsGameWhenUndercoversAreMajority() {
        val gameEngine = engine()
        // 5 joueurs : 2 Undercovers, 1 White, 2 civils. Une fois le White
        // éliminé, les Undercovers sont aussi nombreux que les civils.
        val finalState = reachWhiteFinalGuess(
            gameEngine,
            names.take(5),
            undercoverCount = 2,
            whiteCount = 1
        )
        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.UNDERCOVER, result.winner)
        assertEquals(wrongGuess, result.finalGuess)
    }

    @Test
    fun survivingWhiteWinsWhenOtherWhiteFailsFinalGuess() {
        val gameEngine = engine()
        // 5 joueurs : 2 Undercovers, 2 Whites, 1 civil. Le premier White
        // éliminé rate sa dernière chance ; le second, survivant, gagne.
        val finalState = reachWhiteFinalGuess(
            gameEngine,
            names.take(5),
            undercoverCount = 2,
            whiteCount = 2
        )
        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.WHITE, result.winner)
        assertEquals(1, result.players.count { !it.eliminated && it.isWhite })
    }

    @Test
    fun whiteWinsBySurvivalWhenCiviliansLoseMajority() {
        val gameEngine = engine()
        // 3 joueurs : 1 Undercover, 1 White, 1 civil. Le civil est éliminé :
        // les Undercovers sont majoritaires mais le White survivant gagne.
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(
                names.take(3),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1
            )
        )
        val civilian = voteState.players.first { !it.isUndercover && !it.isWhite }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == civilian.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                civilian
            }
        }

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.WHITE, result.winner)
        assertTrue(result.playerById(civilian.id).eliminated)
    }

    @Test
    fun whiteWinsBySurvivalWhenUndercoverFailsFinalGuess() {
        val gameEngine = engine()
        // 4 joueurs : 1 Undercover, 1 White, 2 civils. L'Undercover est
        // éliminé et rate sa dernière chance : le White survivant gagne.
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(
                names.take(4),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1
            )
        )
        val undercover = voteState.players.single { it.isUndercover }
        val finalState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.isUndercover) {
                currentState.activePlayers.first { !it.isUndercover }
            } else {
                undercover
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, finalState.phase)
        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.WHITE, result.winner)
    }

    @Test
    fun undercoverCorrectFinalGuessWinsDespiteSurvivingWhite() {
        val gameEngine = engine()
        // Même configuration : une dernière chance réussie par l'Undercover
        // lui donne la victoire, même si un White est encore en jeu.
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(
                names.take(4),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1
            )
        )
        val undercover = voteState.players.single { it.isUndercover }
        val finalState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.isUndercover) {
                currentState.activePlayers.first { !it.isUndercover }
            } else {
                undercover
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, finalState.phase)

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            finalState.pair.civilian
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.UNDERCOVER, result.winner)
    }

    @Test
    fun multipleWhitesEachGetTheirOwnFinalGuessChance() {
        val gameEngine = engine()
        // 6 joueurs : 1 Undercover, 2 Whites, 3 civils.
        val firstVote = reachVote(
            gameEngine,
            gameEngine.start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 2
            )
        )
        val whites = firstVote.players.filter { it.isWhite }
        val firstWhite = whites.first()

        val firstResult = castVotes(gameEngine, firstVote) { currentState, voter ->
            if (voter.id == firstWhite.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                firstWhite
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, firstResult.phase)
        assertEquals(firstWhite.id, firstResult.activePlayerId)

        // Le premier White rate : la partie continue (civils majoritaires).
        val wrongGuess = firstResult.finalOptions.first { it != firstResult.pair.civilian }
        val afterFailure = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(firstResult),
            wrongGuess
        )
        assertEquals(GamePhase.ROUND_RESULT, afterFailure.phase)

        // Au tour suivant, le second White est éliminé à son tour et gagne
        // avec sa propre dernière chance.
        val secondVote = reachVote(gameEngine, gameEngine.nextRound(afterFailure))
        val secondWhite = secondVote.players.filter { it.isWhite && !it.eliminated }.single()
        val secondResult = castVotes(gameEngine, secondVote) { currentState, voter ->
            if (voter.id == secondWhite.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                secondWhite
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, secondResult.phase)
        assertEquals(secondWhite.id, secondResult.activePlayerId)

        val gameOver = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(secondResult),
            secondResult.pair.civilian
        )
        assertEquals(GamePhase.GAME_OVER, gameOver.phase)
        assertEquals(Winner.WHITE, gameOver.winner)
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

    @Test
    fun startAssignsGoddessWhenEnabled() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            goddessCount = 1
        )

        assertEquals(1, state.players.count { it.isGoddess })
        // La Déesse conserve le mot de son camp, quel que soit son rôle.
        state.players.forEach { player ->
            val expectedWord = when {
                player.isUndercover -> state.pair.undercover
                player.isWhite -> UndercoverGameEngine.WHITE_WORD
                else -> state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun startWithoutGoddessAssignsNone() {
        val state = engine().start(names.take(4), listOf(themes.first()))

        assertEquals(0, state.players.count { it.isGoddess })
    }

    @Test
    fun startRejectsInvalidGoddessCount() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 2)
        }
    }

    @Test
    fun wordDistributionEndsWithPublicGoddessAnnouncement() {
        // Règle officielle : une fois tous les mots secrets distribués, la
        // Déesse de la Justice est annoncée publiquement avant les indices.
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        val goddess = state.players.single { it.isGoddess }

        repeat(4) {
            state = gameEngine.revealWord(state)
            state = gameEngine.wordHidden(state)
        }

        assertEquals(GamePhase.GODDESS_ANNOUNCEMENT, state.phase)
        assertEquals(goddess.id, state.activePlayerId)
    }

    @Test
    fun wordDistributionWithoutGoddessGoesStraightToClues() {
        // Sans Déesse en jeu, la distribution enchaîne directement sur les
        // indices (comportement inchangé).
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()))

        repeat(4) {
            state = gameEngine.revealWord(state)
            state = gameEngine.wordHidden(state)
        }

        assertEquals(GamePhase.CLUE, state.phase)
        assertEquals(state.players.first().id, state.activePlayerId)
    }

    @Test
    fun goddessAnnouncedOpensCluePhaseWithFirstActivePlayer() {
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        repeat(4) {
            state = gameEngine.revealWord(state)
            state = gameEngine.wordHidden(state)
        }
        assertEquals(GamePhase.GODDESS_ANNOUNCEMENT, state.phase)

        val clueState = gameEngine.goddessAnnounced(state)

        assertEquals(GamePhase.CLUE, clueState.phase)
        assertEquals(clueState.players.first().id, clueState.activePlayerId)
    }

    @Test
    fun goddessAnnouncementDoubleActionIsASafeNoOp() {
        // Régression (double-clic) : rejouer les transitions sur l'état
        // avancé est un no-op idempotent.
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        repeat(4) {
            state = gameEngine.revealWord(state)
            state = gameEngine.wordHidden(state)
        }
        val clueState = gameEngine.goddessAnnounced(state)

        assertSame(clueState, gameEngine.goddessAnnounced(clueState))
        assertSame(state, gameEngine.revealWord(state))
        assertSame(state, gameEngine.wordHidden(state))
    }

    @Test
    fun concealingPrivateScreenKeepsPublicGoddessAnnouncement() {
        // L'annonce de la Déesse est publique : passer en arrière-plan ne
        // la masque pas, contrairement aux écrans privés.
        val gameEngine = engine()
        var state = gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        repeat(4) {
            state = gameEngine.revealWord(state)
            state = gameEngine.wordHidden(state)
        }
        assertEquals(GamePhase.GODDESS_ANNOUNCEMENT, state.phase)

        assertSame(state, gameEngine.concealPrivateScreen(state))
    }

    @Test
    fun tiedVoteWithGoddessGoesToGoddessHandoff() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        )
        val goddess = voteState.players.single { it.isGoddess }

        val result = castCyclicVotes(gameEngine, voteState)

        assertEquals(GamePhase.GODDESS_HANDOFF, result.phase)
        assertEquals(goddess.id, result.activePlayerId)
        assertTrue(result.voteTie)
        assertNull(result.eliminatedPlayerId)
        assertTrue(result.players.none { it.eliminated })
        // Chacun a reçu une voix : les quatre joueurs sont à égalité.
        assertEquals(4, result.tieCandidates.size)
    }

    @Test
    fun goddessCondemnsOneOfTheTiedPlayers() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        )
        val handoffState = castCyclicVotes(gameEngine, voteState)
        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        assertEquals(GamePhase.GODDESS_VERDICT, verdictState.phase)

        // 4 joueurs, 1 Undercover : condamner un civil laisse les civils
        // majoritaires (2 contre 1).
        val target = verdictState.tieCandidates.first { !it.isUndercover && !it.isWhite }
        val result = gameEngine.goddessCondemn(verdictState, target.id)

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(target.id).eliminated)
        assertFalse(result.voteTie)
        assertNull(result.winner)
    }

    @Test
    fun goddessDoubleActionOnAdvancedStateIsASafeNoOp() {
        // Régression (double-clic rapide) : les transitions de la Déesse
        // rejouées sur un état déjà avancé sont des no-ops idempotents.
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        )
        val handoffState = castCyclicVotes(gameEngine, voteState)
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)

        // goddessVerdictStarted rejoué sur l'état avancé (GODDESS_VERDICT).
        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        assertEquals(GamePhase.GODDESS_VERDICT, verdictState.phase)
        assertSame(verdictState, gameEngine.goddessVerdictStarted(verdictState))

        // goddessCondemn rejoué sur l'état avancé (ROUND_RESULT) : no-op.
        val target = verdictState.tieCandidates.first { !it.isUndercover && !it.isWhite }
        val result = gameEngine.goddessCondemn(verdictState, target.id)
        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertSame(result, gameEngine.goddessCondemn(result, target.id))
    }

    @Test
    fun goddessCannotCondemnAPlayerOutsideTheTie() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(5), listOf(themes.first()), goddessCount = 1)
        )
        // Joueurs 0 et 1 à égalité avec 2 voix chacun, joueur 2 avec 1 voix,
        // joueurs 3 et 4 sans voix.
        val suspectByVoter = mapOf(0 to 1, 1 to 0, 2 to 0, 3 to 1, 4 to 2)
        val handoffState = castVotes(gameEngine, voteState) { currentState, voter ->
            currentState.playerById(suspectByVoter.getValue(voter.id))
        }
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)

        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        assertEquals(setOf(0, 1), verdictState.tieCandidates.map { it.id }.toSet())

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.goddessCondemn(verdictState, 3)
        }
    }

    @Test
    fun goddessCondemnationOfWhiteTriggersFinalGuess() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(
                names.take(5),
                listOf(themes.first()),
                whiteCount = 1,
                goddessCount = 1
            )
        )
        val white = voteState.players.single { it.isWhite }
        val other = voteState.players.first { it.id != white.id }
        val rest = voteState.players.filter { it.id != white.id && it.id != other.id }
        // Égalité entre le White et un autre joueur : 2 voix chacun.
        val suspectByVoter = mapOf(
            white.id to other.id,
            other.id to white.id,
            rest[0].id to white.id,
            rest[1].id to other.id,
            rest[2].id to rest[0].id
        )
        val handoffState = castVotes(gameEngine, voteState) { currentState, voter ->
            currentState.playerById(suspectByVoter.getValue(voter.id))
        }
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)

        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        val result = gameEngine.goddessCondemn(verdictState, white.id)

        assertEquals(GamePhase.FINAL_HANDOFF, result.phase)
        assertEquals(white.id, result.activePlayerId)
        assertEquals(white.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(white.id).eliminated)
    }

    @Test
    fun goddessCondemnationCanEndTheGame() {
        val gameEngine = engine()
        // 3 joueurs : 1 Undercover, 2 civils. Égalité à trois ; la Déesse
        // condamne un civil et les Undercovers deviennent majoritaires.
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(3), listOf(themes.first()), goddessCount = 1)
        )
        val handoffState = castCyclicVotes(gameEngine, voteState)
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)

        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        val target = verdictState.tieCandidates.first { !it.isUndercover && !it.isWhite }
        val result = gameEngine.goddessCondemn(verdictState, target.id)

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.UNDERCOVER, result.winner)
        assertTrue(result.playerById(target.id).eliminated)
    }

    @Test
    fun eliminatedGoddessKeepsHerPower() {
        val gameEngine = engine()
        // 6 joueurs, 2 Undercovers : éliminer la Déesse au premier tour laisse
        // toujours les civils majoritaires, quel que soit son camp.
        val firstVote = reachVote(
            gameEngine,
            gameEngine.start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 2,
                goddessCount = 1
            )
        )
        val goddess = firstVote.players.single { it.isGoddess }

        // Tout le monde vote contre la Déesse, qui vote pour un autre joueur.
        val firstResult = castVotes(gameEngine, firstVote) { currentState, voter ->
            if (voter.id == goddess.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                goddess
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, firstResult.phase)
        assertTrue(firstResult.playerById(goddess.id).eliminated)

        // Au tour suivant, une égalité redonne la parole à la Déesse éliminée.
        val secondVote = reachVote(gameEngine, gameEngine.nextRound(firstResult))
        val handoffState = castCyclicVotes(gameEngine, secondVote)
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)
        assertEquals(goddess.id, handoffState.activePlayerId)
        assertTrue(handoffState.playerById(goddess.id).eliminated)

        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        val target = verdictState.tieCandidates.first { !it.isUndercover && !it.isWhite }
        val result = gameEngine.goddessCondemn(verdictState, target.id)

        assertTrue(result.playerById(target.id).eliminated)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertFalse(result.voteTie)
    }

    @Test
    fun goddessVerdictCanBeConcealedWithoutLosingGoddess() {
        val gameEngine = engine()
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(names.take(4), listOf(themes.first()), goddessCount = 1)
        )
        val handoffState = castCyclicVotes(gameEngine, voteState)
        val verdictState = gameEngine.goddessVerdictStarted(handoffState)

        val concealedState = gameEngine.concealPrivateScreen(verdictState)

        assertEquals(GamePhase.GODDESS_HANDOFF, concealedState.phase)
        assertEquals(handoffState.activePlayerId, concealedState.activePlayerId)
        assertEquals(verdictState.votes, concealedState.votes)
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

    @Test
    fun whiteFailedFinalGuessThenLaterVoteEndsGame() {
        val gameEngine = engine()
        // 4 joueurs : 1 Undercover, 1 White, 2 civils. Le White rate sa
        // dernière chance au tour 1 (la partie continue), puis un civil est
        // éliminé au tour 2 : les Undercovers deviennent majoritaires.
        val finalState = reachWhiteFinalGuess(gameEngine, names.take(4), whiteCount = 1)
        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }

        val afterFailure = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )
        assertEquals(GamePhase.ROUND_RESULT, afterFailure.phase)
        assertNull(afterFailure.finalGuess)

        val nextRound = gameEngine.nextRound(afterFailure)
        assertNull(nextRound.finalGuess)

        val secondVote = reachVote(gameEngine, nextRound)
        val civilian = secondVote.players.first { !it.isUndercover && !it.isWhite && !it.eliminated }
        val result = castVotes(gameEngine, secondVote) { currentState, voter ->
            if (voter.id == civilian.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                civilian
            }
        }

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.UNDERCOVER, result.winner)
        // Aucune dernière chance n'a abouti : finalGuess reste null pour
        // que l'écran de fin n'affiche pas de fausse devinette.
        assertNull(result.finalGuess)
    }

    private fun reachWhiteFinalGuess(
        gameEngine: UndercoverGameEngine,
        playerNames: List<String>,
        undercoverCount: Int = 1,
        whiteCount: Int = 1
    ): GameState {
        val voteState = reachVote(
            gameEngine,
            gameEngine.start(
                playerNames,
                listOf(themes.first()),
                undercoverCount = undercoverCount,
                whiteCount = whiteCount
            )
        )
        val white = voteState.players.filter { it.isWhite }.first()
        return castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == white.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                white
            }
        }.also { result ->
            assertEquals(GamePhase.FINAL_HANDOFF, result.phase)
            assertEquals(white.id, result.eliminatedPlayerId)
            assertTrue(result.playerById(white.id).eliminated)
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
                GamePhase.GODDESS_ANNOUNCEMENT -> gameEngine.goddessAnnounced(state)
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

    private fun castCyclicVotes(
        gameEngine: UndercoverGameEngine,
        initialState: GameState
    ): GameState = castVotes(gameEngine, initialState) { currentState, voter ->
        val activePlayers = currentState.activePlayers
        val voterIndex = activePlayers.indexOfFirst { it.id == voter.id }
        activePlayers[(voterIndex + 1) % activePlayers.size]
    }

    @Test
    fun startAssignsTwoLoversWhenEnabled() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            loversCount = 1
        )

        assertEquals(2, state.players.count { it.isLover })
        // Les amoureux conservent le mot et le camp de leur rôle.
        state.players.forEach { player ->
            val expectedWord = when {
                player.isUndercover -> state.pair.undercover
                player.isWhite -> UndercoverGameEngine.WHITE_WORD
                else -> state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun startWithoutLoversAssignsNone() {
        val state = engine().start(names.take(6), listOf(themes.first()))

        assertEquals(0, state.players.count { it.isLover })
    }

    @Test
    fun startRejectsInvalidLoversCount() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), loversCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), loversCount = 2)
        }
    }

    @Test
    fun startRejectsLoversBelowFivePlayers() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), loversCount = 1)
        }
        // À 5 joueurs, le rôle est accepté.
        val state = gameEngine.start(names.take(5), listOf(themes.first()), loversCount = 1)
        assertEquals(2, state.players.count { it.isLover })
    }

    @Test
    fun loversCanComeFromAnyTeam() {
        // Sur plusieurs graines, le tirage doit parfois unir un Undercover et
        // parfois un Mister White : le lien amoureux ne dépend pas du camp.
        var seenUndercoverLover = false
        var seenWhiteLover = false
        for (seed in 1..200) {
            val state = UndercoverGameEngine(Random(seed)).start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1,
                loversCount = 1
            )
            val lovers = state.players.filter { it.isLover }
            assertEquals(2, lovers.size)
            if (lovers.any { it.isUndercover }) seenUndercoverLover = true
            if (lovers.any { it.isWhite }) seenWhiteLover = true
        }
        assertTrue(seenUndercoverLover)
        assertTrue(seenWhiteLover)
    }

    @Test
    fun eliminationOfLoverAlsoEliminatesPartner() {
        // Deux amoureux civils (6 joueurs, 1 Undercover) : le vote emporte les
        // deux, et les civils restent majoritaires (3 contre 1).
        val (gameEngine, initial) = startWithLovers { state ->
            state.players.filter { it.isLover }.all { !it.isUndercover && !it.isWhite }
        }
        val voteState = reachVote(gameEngine, initial)
        val lovers = voteState.players.filter { it.isLover }
        val target = lovers.first()
        val partner = lovers.last()

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                target
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertEquals(partner.id, result.eliminatedLoverId)
        assertTrue(result.playerById(target.id).eliminated)
        assertTrue(result.playerById(partner.id).eliminated)
        assertEquals(4, result.activePlayers.size)

        // La révélation ne survit pas à la manche suivante, mais les deux
        // amoureux restent éliminés.
        val nextRound = gameEngine.nextRound(result)
        assertNull(nextRound.eliminatedLoverId)
        assertTrue(nextRound.playerById(target.id).eliminated)
        assertTrue(nextRound.playerById(partner.id).eliminated)
    }

    @Test
    fun eliminationOfNonLoverKeepsLoversLinkSecret() {
        val (gameEngine, initial) = startWithLovers { state ->
            state.players.filter { it.isLover }.all { !it.isUndercover && !it.isWhite }
        }
        val voteState = reachVote(gameEngine, initial)
        val target = voteState.players.first { !it.isLover && !it.isUndercover && !it.isWhite }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                target
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertNull(result.eliminatedLoverId)
        assertEquals(2, result.players.count { it.isLover && !it.eliminated })
    }

    @Test
    fun chainEliminationOfLastUndercoverEndsGame() {
        // Amoureux civils + unique Undercover : éliminer le civil emporte
        // l'Undercover par le lien ; plus aucun infiltré, les civils gagnent.
        val (gameEngine, initial) = startWithLovers { state ->
            val lovers = state.players.filter { it.isLover }
            lovers.count { it.isUndercover } == 1 &&
                lovers.count { !it.isUndercover && !it.isWhite } == 1
        }
        val voteState = reachVote(gameEngine, initial)
        val civilianLover = voteState.players.first { it.isLover && !it.isUndercover && !it.isWhite }
        val undercoverLover = voteState.players.first { it.isLover && it.isUndercover }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == civilianLover.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                civilianLover
            }
        }

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.CIVILIANS, result.winner)
        assertEquals(civilianLover.id, result.eliminatedPlayerId)
        assertEquals(undercoverLover.id, result.eliminatedLoverId)
        assertTrue(result.playerById(undercoverLover.id).eliminated)
    }

    @Test
    fun votedWhiteLoverKeepsFinalGuessWhilePartnerIsEliminated() {
        // Amoureux Mister White + civil : le White voté garde sa dernière
        // chance, son partenaire est éliminé en chaîne dès le vote.
        val (gameEngine, initial) = startWithLovers(whiteCount = 1) { state ->
            val lovers = state.players.filter { it.isLover }
            lovers.count { it.isWhite } == 1 &&
                lovers.count { !it.isUndercover && !it.isWhite } == 1
        }
        val voteState = reachVote(gameEngine, initial)
        val whiteLover = voteState.players.first { it.isLover && it.isWhite }
        val partner = voteState.players.first { it.isLover && !it.isWhite }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == whiteLover.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                whiteLover
            }
        }

        assertEquals(GamePhase.FINAL_HANDOFF, result.phase)
        assertEquals(whiteLover.id, result.activePlayerId)
        assertEquals(whiteLover.id, result.eliminatedPlayerId)
        assertEquals(partner.id, result.eliminatedLoverId)
        assertTrue(result.playerById(whiteLover.id).eliminated)
        assertTrue(result.playerById(partner.id).eliminated)

        // La révélation du lien survit à la dernière chance ratée du White :
        // les civils restent majoritaires (3 contre 1), la partie continue.
        val wrongGuess = result.finalOptions.first { it != result.pair.civilian }
        val afterGuess = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(result),
            wrongGuess
        )
        assertEquals(GamePhase.ROUND_RESULT, afterGuess.phase)
        assertEquals(partner.id, afterGuess.eliminatedLoverId)
    }

    @Test
    fun whiteLoverFailedGuessEndsGameWhenChainTookLastUndercover() {
        // Amoureux Mister White + unique Undercover : le White est voté, son
        // lien emporte l'Undercover. Sa dernière chance ratée ne peut pas
        // rouvrir une manche sans aucun infiltré.
        val (gameEngine, initial) = startWithLovers(whiteCount = 1) { state ->
            val lovers = state.players.filter { it.isLover }
            lovers.count { it.isWhite } == 1 && lovers.count { it.isUndercover } == 1
        }
        val voteState = reachVote(gameEngine, initial)
        val whiteLover = voteState.players.first { it.isLover && it.isWhite }
        val undercoverLover = voteState.players.first { it.isLover && it.isUndercover }

        val finalState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == whiteLover.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                whiteLover
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, finalState.phase)
        assertEquals(undercoverLover.id, finalState.eliminatedLoverId)

        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }
        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.CIVILIANS, result.winner)
    }

    @Test
    fun goddessCondemnationOfLoverAlsoEliminatesPartner() {
        // Cinq joueurs, égalité complète : la Déesse condamne un amoureux
        // civil, son partenaire civil est éliminé en chaîne (2 civils contre
        // 1 Undercover, la partie continue).
        val (gameEngine, initial) = startWithLovers(playerCount = 5, goddessCount = 1) { state ->
            state.players.filter { it.isLover }.all { !it.isUndercover && !it.isWhite }
        }
        val voteState = reachVote(gameEngine, initial)
        val handoffState = castCyclicVotes(gameEngine, voteState)
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)

        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        val target = verdictState.tieCandidates.first { it.isLover }
        val partner = verdictState.players.first { it.isLover && it.id != target.id }
        val result = gameEngine.goddessCondemn(verdictState, target.id)

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertEquals(partner.id, result.eliminatedLoverId)
        assertTrue(result.playerById(target.id).eliminated)
        assertTrue(result.playerById(partner.id).eliminated)
    }

    @Test
    fun votedUndercoverLoverFailedGuessEndsGameDespiteChainElimination() {
        // Amoureux Undercover (le seul) + civil : l'Undercover est voté,
        // son partenaire civil est emporté par le lien, et sa dernière chance
        // ratée donne la victoire aux civils.
        val (gameEngine, initial) = startWithLovers { state ->
            val lovers = state.players.filter { it.isLover }
            lovers.count { it.isUndercover } == 1 &&
                lovers.count { !it.isUndercover && !it.isWhite } == 1
        }
        val voteState = reachVote(gameEngine, initial)
        val undercoverLover = voteState.players.first { it.isLover && it.isUndercover }
        val partner = voteState.players.first { it.isLover && !it.isUndercover }

        val finalState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == undercoverLover.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                undercoverLover
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, finalState.phase)
        assertEquals(undercoverLover.id, finalState.activePlayerId)
        assertEquals(partner.id, finalState.eliminatedLoverId)
        assertTrue(finalState.playerById(partner.id).eliminated)

        val wrongGuess = finalState.finalOptions.first { it != finalState.pair.civilian }
        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            wrongGuess
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.CIVILIANS, result.winner)
    }

    @Test
    fun votedWhiteLoverWinsWithCorrectFinalGuess() {
        // Amoureux Mister White + civil : le White voté réussit sa dernière
        // chance et gagne, même si son partenaire a été emporté par le lien.
        val (gameEngine, initial) = startWithLovers(whiteCount = 1) { state ->
            val lovers = state.players.filter { it.isLover }
            lovers.count { it.isWhite } == 1 &&
                lovers.count { !it.isUndercover && !it.isWhite } == 1
        }
        val voteState = reachVote(gameEngine, initial)
        val whiteLover = voteState.players.first { it.isLover && it.isWhite }

        val finalState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == whiteLover.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                whiteLover
            }
        }
        assertEquals(GamePhase.FINAL_HANDOFF, finalState.phase)

        val result = gameEngine.submitFinalGuess(
            gameEngine.finalGuessStarted(finalState),
            finalState.pair.civilian
        )

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.WHITE, result.winner)
        assertEquals(finalState.pair.civilian, result.finalGuess)
    }

    @Test
    fun loverPartnerLookupKeepsLinkSecretForNonLovers() {
        val (_, state) = startWithLovers { true }
        val lovers = state.players.filter { it.isLover }
        assertEquals(2, lovers.size)
        val nonLover = state.players.first { !it.isLover }

        // Un joueur non amoureux ne doit jamais apprendre qui sont les
        // amoureux (fuite d'information dans la révélation de mot).
        assertNull(state.loverPartnerOf(nonLover.id))
        // Chaque amoureux connaît son partenaire, symétriquement.
        assertEquals(lovers[1].id, state.loverPartnerOf(lovers[0].id)?.id)
        assertEquals(lovers[0].id, state.loverPartnerOf(lovers[1].id)?.id)
        // Un identifiant inconnu ne renvoie rien.
        assertNull(state.loverPartnerOf(-1))
    }

    /**
     * Cherche une graine dont le tirage des Amoureux satisfait le prédicat,
     * pour tester des configurations de camps précis sans les figer.
     */
    private fun startWithLovers(
        playerCount: Int = 6,
        undercoverCount: Int = 1,
        whiteCount: Int = 0,
        goddessCount: Int = 0,
        predicate: (GameState) -> Boolean
    ): Pair<UndercoverGameEngine, GameState> {
        for (seed in 1..5000) {
            val gameEngine = UndercoverGameEngine(Random(seed))
            val state = gameEngine.start(
                names.take(playerCount),
                listOf(themes.first()),
                undercoverCount = undercoverCount,
                whiteCount = whiteCount,
                goddessCount = goddessCount,
                loversCount = 1
            )
            if (predicate(state)) return gameEngine to state
        }
        error("Aucune graine ne satisfait le prédicat")
    }

    @Test
    fun startAssignsMemeWhenEnabled() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            memeCount = 1
        )

        assertEquals(1, state.players.count { it.isMeme })
        // Mr. Meme conserve le mot et le camp de son rôle.
        state.players.forEach { player ->
            val expectedWord = when {
                player.isUndercover -> state.pair.undercover
                player.isWhite -> UndercoverGameEngine.WHITE_WORD
                else -> state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun startWithoutMemeAssignsNone() {
        val state = engine().start(names.take(4), listOf(themes.first()))

        assertEquals(0, state.players.count { it.isMeme })
    }

    @Test
    fun startRejectsInvalidMemeCount() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), memeCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), memeCount = 2)
        }
    }

    @Test
    fun memeCanComeFromAnyTeam() {
        // Sur plusieurs graines, le tirage doit parfois désigner un
        // Undercover, parfois un Mister White, parfois un civil : le rôle
        // ne dépend pas du camp.
        var seenUndercoverMeme = false
        var seenWhiteMeme = false
        var seenCivilianMeme = false
        for (seed in 1..200) {
            val state = UndercoverGameEngine(Random(seed)).start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1,
                memeCount = 1
            )
            val meme = state.players.single { it.isMeme }
            if (meme.isUndercover) seenUndercoverMeme = true
            if (meme.isWhite) seenWhiteMeme = true
            if (!meme.isUndercover && !meme.isWhite) seenCivilianMeme = true
        }
        assertTrue(seenUndercoverMeme)
        assertTrue(seenWhiteMeme)
        assertTrue(seenCivilianMeme)
    }

    @Test
    fun memePlayerKeepsHisClueTurnInCluePhase() {
        // La contrainte de silence de Mr. Meme est d'honneur : la rotation
        // des tours de la phase CLUE reste identique, y compris pour lui.
        val gameEngine = engine()
        var state = gameEngine.start(
            names.take(4),
            listOf(themes.first()),
            memeCount = 1
        )
        val memeId = state.players.single { it.isMeme }.id
        while (state.phase != GamePhase.CLUE) {
            state = when (state.phase) {
                GamePhase.WORD_HANDOFF -> gameEngine.revealWord(state)
                GamePhase.WORD_REVEAL -> gameEngine.wordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> gameEngine.goddessAnnounced(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
        }

        val clueTurnIds = mutableListOf<Int>()
        while (state.phase == GamePhase.CLUE) {
            clueTurnIds += state.activePlayerId
            state = gameEngine.clueSubmitted(state)
        }

        assertEquals(state.players.map { it.id }, clueTurnIds)
        assertTrue(memeId in clueTurnIds)
        assertEquals(GamePhase.VOTE_HANDOFF, state.phase)
    }

    @Test
    fun startAssignsAvengerWhenEnabled() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            vengeanceCount = 1
        )

        assertEquals(1, state.players.count { it.isAvenger })
        // La Vengeuse conserve le mot et le camp de son rôle.
        state.players.forEach { player ->
            val expectedWord = when {
                player.isUndercover -> state.pair.undercover
                player.isWhite -> UndercoverGameEngine.WHITE_WORD
                else -> state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun startWithoutAvengerAssignsNone() {
        val state = engine().start(names.take(6), listOf(themes.first()))

        assertEquals(0, state.players.count { it.isAvenger })
    }

    @Test
    fun startRejectsInvalidVengeanceCount() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), vengeanceCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), vengeanceCount = 2)
        }
    }

    @Test
    fun startRejectsAvengerBelowFivePlayers() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), vengeanceCount = 1)
        }
        // À 5 joueurs, le rôle est accepté.
        val state = gameEngine.start(names.take(5), listOf(themes.first()), vengeanceCount = 1)
        assertEquals(1, state.players.count { it.isAvenger })
    }

    @Test
    fun avengerCanComeFromAnyTeam() {
        // Sur plusieurs graines, le tirage doit parfois désigner un
        // Undercover, parfois un Mister White, parfois un civil : le rôle
        // ne dépend pas du camp.
        var seenUndercoverAvenger = false
        var seenWhiteAvenger = false
        var seenCivilianAvenger = false
        for (seed in 1..200) {
            val state = UndercoverGameEngine(Random(seed)).start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1,
                vengeanceCount = 1
            )
            val avenger = state.players.single { it.isAvenger }
            if (avenger.isUndercover) seenUndercoverAvenger = true
            if (avenger.isWhite) seenWhiteAvenger = true
            if (!avenger.isUndercover && !avenger.isWhite) seenCivilianAvenger = true
        }
        assertTrue(seenUndercoverAvenger)
        assertTrue(seenWhiteAvenger)
        assertTrue(seenCivilianAvenger)
    }

    @Test
    fun eliminatedAvengerTriggersVengeancePhase() {
        // 6 joueurs, 1 Undercover : la Vengeuse civile est éliminée par le
        // vote, sa vengeance se déclenche immédiatement.
        val (gameEngine, initial) = startWithAvenger { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isUndercover && !avenger.isWhite
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }

        assertEquals(GamePhase.VENGEANCE, result.phase)
        assertEquals(avenger.id, result.activePlayerId)
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(avenger.id).eliminated)
        assertNull(result.winner)
        assertNull(result.vengeanceVictimId)
    }

    @Test
    fun avengerVengeanceEliminatesDesignatedVictim() {
        // 6 joueurs, 1 Undercover : éliminée, la Vengeuse désigne un autre
        // civil ; les civils restent majoritaires (3 contre 1).
        val (gameEngine, initial) = startWithAvenger { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isUndercover && !avenger.isWhite
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val vengeanceState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)

        val victim = vengeanceState.activePlayers.first { !it.isUndercover && !it.isWhite }
        val result = gameEngine.avengerVengeance(vengeanceState, victim.id)

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertEquals(victim.id, result.vengeanceVictimId)
        assertTrue(result.playerById(avenger.id).eliminated)
        assertTrue(result.playerById(victim.id).eliminated)
        assertEquals(4, result.activePlayers.size)
        assertNull(result.winner)

        // La révélation ne survit pas à la manche suivante, mais les deux
        // joueurs restent éliminés.
        val nextRound = gameEngine.nextRound(result)
        assertNull(nextRound.vengeanceVictimId)
        assertNull(nextRound.eliminatedPlayerId)
        assertTrue(nextRound.playerById(avenger.id).eliminated)
        assertTrue(nextRound.playerById(victim.id).eliminated)
    }

    @Test
    fun avengerCannotDesignateHerselfOrAPreviouslyEliminatedPlayer() {
        val (gameEngine, initial) = startWithAvenger { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isUndercover && !avenger.isWhite
        }
        val avenger = initial.players.single { it.isAvenger }

        // Manche 1 : un autre civil est éliminé.
        val firstVote = reachVote(gameEngine, initial)
        val firstTarget = firstVote.players.first {
            !it.isUndercover && !it.isWhite && it.id != avenger.id
        }
        val firstResult = castVotes(gameEngine, firstVote) { currentState, voter ->
            if (voter.id == firstTarget.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                firstTarget
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, firstResult.phase)

        // Manche 2 : la Vengeuse est éliminée à son tour.
        val secondVote = reachVote(gameEngine, gameEngine.nextRound(firstResult))
        val vengeanceState = castVotes(gameEngine, secondVote) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)

        // Ni elle-même (déjà éliminée), ni un joueur déjà éliminé : ces
        // entrées invalides restent rejetées.
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.avengerVengeance(vengeanceState, avenger.id)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.avengerVengeance(vengeanceState, firstTarget.id)
        }
        // Une action hors phase VENGEANCE (état déjà avancé, double action
        // rapide) est en revanche un no-op idempotent : l'état est
        // retourné inchangé, sans exception.
        assertSame(secondVote, gameEngine.avengerVengeance(secondVote, firstTarget.id))
    }

    @Test
    fun vengeanceVictimGetsNoLastChance() {
        // 6 joueurs : 1 Undercover, 1 White, 4 civils dont la Vengeuse.
        // Éliminée, elle désigne le Mister White : celui-ci est éliminé en
        // chaîne, sans dernière chance (comme le partenaire amoureux).
        val (gameEngine, initial) = startWithAvenger(whiteCount = 1) { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isUndercover && !avenger.isWhite
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val white = voteState.players.single { it.isWhite }
        val vengeanceState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)

        val result = gameEngine.avengerVengeance(vengeanceState, white.id)

        // Pas de FINAL_HANDOFF pour la victime : il reste 1 Undercover et
        // 3 civils, les civils sont majoritaires, la partie continue.
        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertEquals(white.id, result.vengeanceVictimId)
        assertTrue(result.playerById(white.id).eliminated)
        assertNull(result.winner)
    }

    @Test
    fun avengerWhiteLastChanceIsReplacedByVengeance() {
        // La Vengeuse est ici Mister White : éliminée, sa vengeance est
        // immédiate et prioritaire sur sa dernière chance de deviner le mot.
        val (gameEngine, initial) = startWithAvenger(whiteCount = 1) { state ->
            state.players.single { it.isAvenger }.isWhite
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        assertTrue(avenger.isWhite)

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }

        assertEquals(GamePhase.VENGEANCE, result.phase)
        assertEquals(avenger.id, result.activePlayerId)
        assertTrue(result.playerById(avenger.id).eliminated)
    }

    @Test
    fun avengerLastUndercoverLastChanceIsReplacedByVengeance() {
        // La Vengeuse est ici l'unique Undercover : éliminée, sa vengeance
        // remplace sa dernière chance de deviner le mot des civils.
        val (gameEngine, initial) = startWithAvenger { state ->
            state.players.single { it.isAvenger }.isUndercover
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        assertTrue(avenger.isUndercover)

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }

        assertEquals(GamePhase.VENGEANCE, result.phase)
        assertEquals(avenger.id, result.activePlayerId)
        assertTrue(result.playerById(avenger.id).eliminated)
    }

    @Test
    fun vengeanceTakingLastUndercoverEndsGame() {
        // 6 joueurs : 1 Undercover, 5 civils dont la Vengeuse. Éliminée,
        // elle désigne l'Undercover : plus aucun infiltré en jeu, les
        // civils gagnent aussitôt.
        val (gameEngine, initial) = startWithAvenger { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isUndercover && !avenger.isWhite
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val undercover = voteState.players.single { it.isUndercover }
        val vengeanceState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)

        val result = gameEngine.avengerVengeance(vengeanceState, undercover.id)

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.CIVILIANS, result.winner)
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertEquals(undercover.id, result.vengeanceVictimId)
        assertTrue(result.playerById(undercover.id).eliminated)
    }

    @Test
    fun vengeanceCanLeaveNoActivePlayerWithoutCrashing() {
        // 5 joueurs : la Vengeuse est amoureuse, son partenaire aussi, et
        // l'unique Undercover n'est pas amoureux. Aux deux premières
        // manches les deux autres civils sont éliminés ; à la troisième, le
        // vote emporte la Vengeuse : le lien emporte son partenaire, puis sa
        // vengeance désigne le dernier joueur. Plus personne n'est actif :
        // la partie s'arrête sans planter (victoire des civils).
        val (gameEngine, initial) = startWithAvenger(
            playerCount = 5,
            loversCount = 1
        ) { state ->
            val avenger = state.players.single { it.isAvenger }
            val undercover = state.players.single { it.isUndercover }
            avenger.isLover && !avenger.isUndercover && !undercover.isLover
        }
        val avenger = initial.players.single { it.isAvenger }
        val partner = initial.players.first { it.isLover && it.id != avenger.id }
        val undercover = initial.players.single { it.isUndercover }
        val civilians = initial.players.filter { !it.isLover && !it.isUndercover }
        assertEquals(2, civilians.size)

        // Manches 1 et 2 : les deux civils non amoureux sont éliminés.
        var state = initial
        civilians.forEach { target ->
            val voteState = reachVote(gameEngine, state)
            val result = castVotes(gameEngine, voteState) { currentState, voter ->
                if (voter.id == target.id) {
                    currentState.activePlayers.first { it.id != voter.id }
                } else {
                    target
                }
            }
            assertEquals(GamePhase.ROUND_RESULT, result.phase)
            state = gameEngine.nextRound(result)
        }

        // Manche 3 : il ne reste que la Vengeuse, son partenaire et
        // l'Undercover.
        val voteState = reachVote(gameEngine, state)
        assertEquals(
            setOf(avenger.id, partner.id, undercover.id),
            voteState.activePlayers.map { it.id }.toSet()
        )
        val vengeanceState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)
        // Le lien amoureux a déjà emporté le partenaire.
        assertEquals(partner.id, vengeanceState.eliminatedLoverId)

        val result = gameEngine.avengerVengeance(vengeanceState, undercover.id)

        assertEquals(GamePhase.GAME_OVER, result.phase)
        assertEquals(Winner.CIVILIANS, result.winner)
        assertTrue(result.players.all { it.eliminated })
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertEquals(undercover.id, result.vengeanceVictimId)
        // La révélation du lien amoureux survit à la vengeance.
        assertEquals(partner.id, result.eliminatedLoverId)
    }

    @Test
    fun goddessCondemnationOfAvengerTriggersVengeance() {
        // 5 joueurs, Déesse et Vengeuse : égalité complète, la Déesse
        // condamne la Vengeuse, dont la vengeance se déclenche aussitôt.
        val (gameEngine, initial) = startWithAvenger(
            playerCount = 5,
            goddessCount = 1
        ) { true }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val handoffState = castCyclicVotes(gameEngine, voteState)
        assertEquals(GamePhase.GODDESS_HANDOFF, handoffState.phase)

        val verdictState = gameEngine.goddessVerdictStarted(handoffState)
        val result = gameEngine.goddessCondemn(verdictState, avenger.id)

        assertEquals(GamePhase.VENGEANCE, result.phase)
        assertEquals(avenger.id, result.activePlayerId)
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(avenger.id).eliminated)
    }

    @Test
    fun vengeanceScreenIsNotConcealedWhenAppIsBackgrounded() {
        // Le choix de la vengeance est public (il est révélé à tous dès
        // qu'il est fait) : la mise en arrière-plan ne change pas la phase,
        // contrairement aux écrans réellement privés.
        val (gameEngine, initial) = startWithAvenger { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isUndercover && !avenger.isWhite
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val vengeanceState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)

        val concealedState = gameEngine.concealPrivateScreen(vengeanceState)

        assertEquals(GamePhase.VENGEANCE, concealedState.phase)
        assertEquals(avenger.id, concealedState.activePlayerId)
    }

    @Test
    fun avengerChainEliminatedAsLoverDoesNotTriggerVengeance() {
        // La Vengeuse est amoureuse : son partenaire est éliminé par le
        // vote et le lien l'emporte en chaîne. Une élimination en chaîne ne
        // déclenche pas sa vengeance (suggestion de la relecture de
        // l'unité 1).
        val (gameEngine, initial) = startWithAvenger(loversCount = 1) { state ->
            val avenger = state.players.single { it.isAvenger }
            val partner = state.players.first { it.isLover && it.id != avenger.id }
            avenger.isLover && !avenger.isUndercover && !partner.isUndercover
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val partner = voteState.players.first { it.isLover && it.id != avenger.id }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == partner.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                partner
            }
        }

        // Pas de phase VENGEANCE : les deux amoureux sont éliminés, il
        // reste 1 Undercover et 3 civils, la partie continue.
        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(partner.id, result.eliminatedPlayerId)
        assertEquals(avenger.id, result.eliminatedLoverId)
        assertTrue(result.playerById(avenger.id).eliminated)
        assertNull(result.vengeanceVictimId)
    }

    @Test
    fun vengeanceVictimLoverAlsoChainsHerPartner() {
        // La victime désignée par la Vengeuse est amoureuse : le lien
        // emporte aussi son partenaire, et la révélation du lien est
        // conservée (suggestion de la relecture de l'unité 1).
        val (gameEngine, initial) = startWithAvenger(loversCount = 1) { state ->
            val avenger = state.players.single { it.isAvenger }
            !avenger.isLover && !avenger.isUndercover &&
                state.players.filter { it.isLover }.all { !it.isUndercover }
        }
        val voteState = reachVote(gameEngine, initial)
        val avenger = voteState.players.single { it.isAvenger }
        val vengeanceState = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == avenger.id) {
                currentState.activePlayers.first { it.id != voter.id }
            } else {
                avenger
            }
        }
        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)

        val victim = vengeanceState.activePlayers.first { it.isLover }
        val partner = vengeanceState.players.first { it.isLover && it.id != victim.id }
        val result = gameEngine.avengerVengeance(vengeanceState, victim.id)

        // Triple élimination : la Vengeuse, sa victime et le partenaire de
        // celle-ci. Il reste 1 Undercover et 2 civils : la partie continue.
        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertEquals(victim.id, result.vengeanceVictimId)
        assertEquals(partner.id, result.eliminatedLoverId)
        assertTrue(result.playerById(victim.id).eliminated)
        assertTrue(result.playerById(partner.id).eliminated)
        assertEquals(3, result.activePlayers.size)
        assertNull(result.winner)
    }

    @Test
    fun startAssignsTwoDuelistsWhenEnabled() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            duelistsCount = 1
        )

        assertEquals(2, state.players.count { it.isDuelist })
        assertEquals(2, state.duelPoints.size)
        // Chaque duelliste démarre avec 1 point et conserve son mot et son
        // camp.
        state.players.filter { it.isDuelist }.forEach { player ->
            assertEquals(UndercoverGameEngine.DUEL_STARTING_POINTS, state.duelPoints[player.id])
            val expectedWord = when {
                player.isUndercover -> state.pair.undercover
                player.isWhite -> UndercoverGameEngine.WHITE_WORD
                else -> state.pair.civilian
            }
            assertEquals(expectedWord, player.word)
        }
    }

    @Test
    fun startWithoutDuelistsAssignsNone() {
        val state = engine().start(names.take(6), listOf(themes.first()))

        assertEquals(0, state.players.count { it.isDuelist })
        assertTrue(state.duelPoints.isEmpty())
    }

    @Test
    fun startRejectsInvalidDuelistsCount() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), duelistsCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), duelistsCount = 2)
        }
    }

    @Test
    fun startRejectsDuelistsBelowFivePlayers() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(4), listOf(themes.first()), duelistsCount = 1)
        }
        // À 5 joueurs, le rôle est accepté.
        val state = gameEngine.start(names.take(5), listOf(themes.first()), duelistsCount = 1)
        assertEquals(2, state.players.count { it.isDuelist })
    }

    @Test
    fun duelistsCanComeFromAnyTeam() {
        // Sur plusieurs graines, le tirage doit parfois désigner un
        // Undercover, parfois un Mister White, parfois un civil parmi les
        // duellistes : le rôle ne dépend pas du camp.
        var seenUndercoverDuelist = false
        var seenWhiteDuelist = false
        var seenCivilianDuelist = false
        for (seed in 1..200) {
            val state = UndercoverGameEngine(Random(seed)).start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1,
                duelistsCount = 1
            )
            state.players.filter { it.isDuelist }.forEach { duelist ->
                if (duelist.isUndercover) seenUndercoverDuelist = true
                if (duelist.isWhite) seenWhiteDuelist = true
                if (!duelist.isUndercover && !duelist.isWhite) seenCivilianDuelist = true
            }
        }
        assertTrue(seenUndercoverDuelist)
        assertTrue(seenWhiteDuelist)
        assertTrue(seenCivilianDuelist)
    }

    @Test
    fun duelistsVotingDifferentlyEarnEachAPoint() {
        // 6 joueurs, 1 Undercover, deux duellistes civils : au premier
        // tour, ils votent pour des suspects différents et gagnent chacun
        // 1 point, tandis que le vote élimine un civil sans rapport.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState = reachVote(gameEngine, initial)
        val target = voteState.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertEquals(2, result.duelPoints[first.id])
        assertEquals(2, result.duelPoints[second.id])
        assertNull(result.duelLoserId)
    }

    @Test
    fun duelistsVotingSameSuspectEarnNoPoint() {
        // Mêmes duellistes, mais cette fois ils votent pour la même cible
        // que tout le monde : aucun point n est attribué.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState = reachVote(gameEngine, initial)
        val target = voteState.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.players.single { it.isUndercover }
            } else {
                currentState.playerById(target.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertEquals(1, result.duelPoints[first.id])
        assertEquals(1, result.duelPoints[second.id])
        assertNull(result.duelLoserId)
    }

    @Test
    fun duelistsVotingDifferentlyMarkTheRoundAsScored() {
        // Le drapeau d'affichage duelScoredThisRound est posé sur la manche
        // où le duel marque, puis réinitialisé à la manche suivante (les
        // points eux-mêmes sont conservés).
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState = reachVote(gameEngine, initial)
        val target = voteState.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertTrue(result.duelScoredThisRound)

        val nextRound = gameEngine.nextRound(result)
        assertFalse(nextRound.duelScoredThisRound)
        assertEquals(2, nextRound.duelPoints[first.id])
        assertEquals(2, nextRound.duelPoints[second.id])
    }

    @Test
    fun duelistsVotingSameSuspectLeaveTheRoundUnmarked() {
        // Sans point marqué, le drapeau d'affichage reste à faux : l'écran
        // de résultat n'affichera pas le score du duel cette manche-là.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState = reachVote(gameEngine, initial)
        val target = voteState.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }

        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.players.single { it.isUndercover }
            } else {
                currentState.playerById(target.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertFalse(result.duelScoredThisRound)
        assertEquals(1, result.duelPoints[first.id])
        assertEquals(1, result.duelPoints[second.id])
    }

    @Test
    fun duelCannotMarkNewRoundsAfterItEnds() {
        // Régression (revue) : une fois le duel terminé (un duelliste
        // éliminé), les manches suivantes ne posent plus le drapeau
        // d'affichage — le score ne doit plus apparaître à l'écran de
        // résultat, même si duelPoints reste conservé dans l'état.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]

        // Tour 1 : votes différents, chacun passe à 2 points.
        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertTrue(round1.duelScoredThisRound)

        // Tour 2 : le duel est remporté (3 points), second est éliminé.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val round2 = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(undercover.id)
                else -> currentState.playerById(first.id)
            }
        }
        assertEquals(second.id, round2.duelLoserId)
        assertTrue(round2.duelScoredThisRound)

        // Tour 3 : le duel est terminé, plus aucun point ne peut être marqué.
        val voteState3 = reachVote(gameEngine, gameEngine.nextRound(round2))
        val civilian = voteState3.activePlayers.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round3 = castVotes(gameEngine, voteState3) { currentState, voter ->
            if (voter.id == civilian.id) {
                currentState.players.single { it.isUndercover }
            } else {
                currentState.playerById(civilian.id)
            }
        }

        assertFalse(round3.duelScoredThisRound)
        assertEquals(3, round3.duelPoints[first.id])
        assertEquals(3, round3.duelPoints[second.id])
    }

    @Test
    fun duelWonAtWinningScoreEliminatesOpponentAndOverridesVote() {
        // Tour 1 : votes différents, chacun passe à 2 points, un civil est
        // éliminé par le vote. Tour 2 : les duellistes atteignent 3 points
        // ensemble ; le départage désigne celui qui a voté contre son
        // adversaire, qui l élimine — le vote normal est court-circuité.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]

        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(2, round1.duelPoints[first.id])
        assertEquals(2, round1.duelPoints[second.id])

        // Tour 2 : first vote contre son adversaire, second vote pour
        // l'Undercover, tous les autres votent pour first.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val result = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(undercover.id)
                else -> currentState.playerById(first.id)
            }
        }

        // first menait le vote normal (3 voix) : sans le duel, first aurait
        // été éliminé. Le duel est prioritaire : second est éliminé.
        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(second.id, result.eliminatedPlayerId)
        assertEquals(second.id, result.duelLoserId)
        assertTrue(result.playerById(second.id).eliminated)
        assertFalse(result.playerById(first.id).eliminated)
        assertEquals(3, result.duelPoints[first.id])
        assertEquals(3, result.duelPoints[second.id])

        // La manche suivante conserve les points du duel mais réinitialise
        // sa révélation.
        val nextRound = gameEngine.nextRound(result)
        assertEquals(3, nextRound.duelPoints[first.id])
        assertEquals(3, nextRound.duelPoints[second.id])
        assertNull(nextRound.duelLoserId)
        assertNull(nextRound.eliminatedPlayerId)
    }

    @Test
    fun duelTieAtWinningScoreWithMutualVotesKeepsDuelGoing() {
        // Mêmes deux tours, mais au tour décisif les duellistes se votent
        // mutuellement : personne n est « premier », le duel continue et le
        // vote se résout normalement.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]

        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)

        // Tour 2 : les duellistes se votent mutuellement ; les autres
        // désignent un civil hors duel.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val others = voteState2.activePlayers.filter { !it.isUndercover && !it.isDuelist }
        val result = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(first.id)
                undercover.id -> currentState.playerById(others[0].id)
                others[0].id -> currentState.playerById(undercover.id)
                else -> currentState.playerById(others[0].id)
            }
        }

        // Égalité au score gagnant avec votes mutuels : pas d élimination
        // par duel, le vote élimine others[0] et les deux duellistes
        // restent en jeu avec leurs points.
        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(others[0].id, result.eliminatedPlayerId)
        assertNull(result.duelLoserId)
        assertEquals(3, result.duelPoints[first.id])
        assertEquals(3, result.duelPoints[second.id])
        assertFalse(result.playerById(first.id).eliminated)
        assertFalse(result.playerById(second.id).eliminated)
    }

    @Test
    fun duelWonAloneAtWinningScoreEliminatesOpponent() {
        // Scores divergents (injectés) : first à 2 points, second à 1. Des
        // votes différents portent first à 3 seul : il élimine second sans
        // départage.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState = reachVote(gameEngine, initial)
        val boosted = voteState.copy(
            duelPoints = mapOf(first.id to 2, second.id to 1)
        )
        val undercover = boosted.players.single { it.isUndercover }

        val result = castVotes(gameEngine, boosted) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(undercover.id)
                else -> currentState.playerById(first.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(3, result.duelPoints[first.id])
        assertEquals(2, result.duelPoints[second.id])
        assertEquals(second.id, result.eliminatedPlayerId)
        assertEquals(second.id, result.duelLoserId)
        assertTrue(result.playerById(second.id).eliminated)
    }

    @Test
    fun duelStopsWhenADuelistIsEliminated() {
        // Tour 1 : le vote élimine first (duelliste) ; les points du tour
        // sont comptés avant l élimination. Tour 2 : second est le seul
        // duelliste encore en jeu, plus aucun point n est attribué.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState1 = reachVote(gameEngine, initial)
        val undercover = voteState1.players.single { it.isUndercover }

        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            if (voter.id == first.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(first.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(first.id, round1.eliminatedPlayerId)
        assertEquals(2, round1.duelPoints[first.id])
        assertEquals(2, round1.duelPoints[second.id])

        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val target = voteState2.activePlayers.first { !it.isUndercover && !it.isDuelist }
        val round2 = castVotes(gameEngine, voteState2) { currentState, voter ->
            if (voter.id == target.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(target.id)
            }
        }

        assertEquals(target.id, round2.eliminatedPlayerId)
        assertEquals(2, round2.duelPoints[first.id])
        assertEquals(2, round2.duelPoints[second.id])
        assertNull(round2.duelLoserId)
    }

    @Test
    fun duelEliminationOfWhiteVictimTriggersFinalGuess() {
        // La victime d'un duel conserve ses droits : si c est un Mister
        // White, il bénéficie de sa dernière chance comme après un vote.
        val (gameEngine, initial) = startWithDuelists(
            undercoverCount = 1,
            whiteCount = 1
        ) { state ->
            val duelists = state.players.filter { it.isDuelist }
            duelists.any { it.isWhite } && duelists.any { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists.first { !it.isUndercover && !it.isWhite }
        val second = duelists.first { it.isWhite }

        // Tour 1 : votes différents (2-2), un civil hors duel est éliminé.
        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(2, round1.duelPoints[first.id])
        assertEquals(2, round1.duelPoints[second.id])

        // Tour 2 : first vote contre son adversaire White et remporte le
        // départage à 3-3 ; le White éliminé a sa dernière chance.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val result = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(undercover.id)
                else -> currentState.playerById(first.id)
            }
        }

        assertEquals(GamePhase.FINAL_HANDOFF, result.phase)
        assertEquals(second.id, result.activePlayerId)
        assertEquals(second.id, result.eliminatedPlayerId)
        assertEquals(second.id, result.duelLoserId)
        assertTrue(result.playerById(second.id).eliminated)
    }

    @Test
    fun duelOpponentLookupKeepsLinkSecretForNonDuelists() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            duelistsCount = 1
        )
        val duelists = state.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]

        assertEquals(second.id, state.duelOpponentOf(first.id)?.id)
        assertEquals(first.id, state.duelOpponentOf(second.id)?.id)
        // Le lien reste secret pour les autres joueurs.
        state.players.filterNot { it.isDuelist }.forEach { player ->
            assertNull(state.duelOpponentOf(player.id))
        }
    }

    @Test
    fun duelWonOnTiedVoteOverridesGoddess() {
        // Tour 2 : le vote normal aboutit à une égalité que la Déesse
        // devrait trancher, mais le duel est remporté : il est prioritaire
        // et court-circuite à la fois le vote et le verdict de la Déesse.
        val (gameEngine, initial) = startWithDuelists(goddessCount = 1) { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]

        // Tour 1 : votes différents (2-2), un civil hors duel est éliminé.
        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(2, round1.duelPoints[first.id])
        assertEquals(2, round1.duelPoints[second.id])

        // Tour 2 : first et second finissent à égalité en tête des votes
        // (2 voix chacun), que la Déesse devrait trancher ; mais first vote
        // contre son adversaire et remporte le départage à 3-3.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val others = voteState2.activePlayers.filter {
            it.id != undercover.id && it.id != first.id && it.id != second.id
        }
        val result = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(undercover.id)
                undercover.id -> currentState.playerById(first.id)
                others[0].id -> currentState.playerById(first.id)
                else -> currentState.playerById(second.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertFalse(result.voteTie)
        assertEquals(second.id, result.eliminatedPlayerId)
        assertEquals(second.id, result.duelLoserId)
        assertTrue(result.playerById(second.id).eliminated)
    }

    @Test
    fun duelPointsScoredOnTiedVoteRound() {
        // Tour à égalité sans Déesse : personne n est éliminé, mais les
        // duellistes qui ont voté différemment marquent quand même leurs
        // points.
        val (gameEngine, initial) = startWithDuelists { state ->
            state.players.filter { it.isDuelist }.all { !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val voteState = reachVote(gameEngine, initial)
        val undercover = voteState.players.single { it.isUndercover }
        val target = voteState.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }

        // first, second et target finissent à 2 voix chacun : égalité.
        // Les comptes ne dépendent pas de l'ordre de rotation, le plan de
        // votes est donc fixe.
        val others = voteState.activePlayers.filter {
            it.id != undercover.id && it.id != first.id && it.id != second.id && it.id != target.id
        }
        val result = castVotes(gameEngine, voteState) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                undercover.id -> currentState.playerById(first.id)
                target.id -> currentState.playerById(second.id)
                others[0].id -> currentState.playerById(target.id)
                else -> currentState.playerById(first.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertTrue(result.voteTie)
        assertNull(result.eliminatedPlayerId)
        assertTrue(result.players.none { it.eliminated })
        // Votes différents entre les duellistes : points comptés malgré le
        // tour nul.
        assertEquals(2, result.duelPoints[first.id])
        assertEquals(2, result.duelPoints[second.id])
        assertNull(result.duelLoserId)

        // La manche suivante conserve les points et réinitialise le tour.
        val nextRound = gameEngine.nextRound(result)
        assertEquals(2, nextRound.duelPoints[first.id])
        assertEquals(2, nextRound.duelPoints[second.id])
        assertFalse(nextRound.voteTie)
    }

    @Test
    fun duelLoserAvengerTriggersVengeance() {
        // Le perdant du duel est la Vengeuse : son élimination déclenche sa
        // vengeance comme après un vote, et le duel remporté reste mémorisé.
        val (gameEngine, initial) = startWithDuelists(vengeanceCount = 1) { state ->
            val duelists = state.players.filter { it.isDuelist }
            duelists.any { it.isAvenger && !it.isUndercover && !it.isWhite } &&
                duelists.any { !it.isAvenger && !it.isUndercover && !it.isWhite }
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists.first { !it.isAvenger && !it.isUndercover && !it.isWhite }
        val second = duelists.first { it.isAvenger }

        // Tour 1 : votes différents (2-2), un civil hors duel est éliminé.
        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)

        // Tour 2 : first remporte le départage à 3-3 et élimine second,
        // la Vengeuse, dont la vengeance se déclenche immédiatement.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val vengeanceState = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(undercover.id)
                else -> currentState.playerById(first.id)
            }
        }

        assertEquals(GamePhase.VENGEANCE, vengeanceState.phase)
        assertEquals(second.id, vengeanceState.activePlayerId)
        assertEquals(second.id, vengeanceState.eliminatedPlayerId)
        assertEquals(second.id, vengeanceState.duelLoserId)
        assertTrue(vengeanceState.playerById(second.id).eliminated)

        // La vengeance s'applique ensuite normalement, sans perdre la
        // mémoire du duel remporté.
        val victim = vengeanceState.activePlayers.first { !it.isUndercover }
        val result = gameEngine.avengerVengeance(vengeanceState, victim.id)
        assertEquals(victim.id, result.vengeanceVictimId)
        assertEquals(second.id, result.duelLoserId)
        assertTrue(result.playerById(victim.id).eliminated)
    }

    @Test
    fun duelLoserLoverChainsPartner() {
        // Le perdant du duel est amoureux : son partenaire est éliminé en
        // chaîne comme après un vote, et le duel remporté est révélé.
        val (gameEngine, initial) = startWithDuelists(loversCount = 1) { state ->
            val duelists = state.players.filter { it.isDuelist }
            val loverDuelist = duelists.firstOrNull { it.isLover }
            loverDuelist != null &&
                !loverDuelist.isUndercover &&
                duelists.any { !it.isLover && !it.isUndercover && !it.isWhite } &&
                state.loverPartnerOf(loverDuelist.id)
                    ?.let { !it.isUndercover && !it.isWhite && !it.isDuelist } == true
        }
        val duelists = initial.players.filter { it.isDuelist }
        val first = duelists.first { it.isLover }
        val second = duelists.first { !it.isLover }
        val partner = initial.loverPartnerOf(first.id)!!

        // Tour 1 : votes différents (2-2), un civil hors duel et hors lien
        // amoureux est éliminé.
        val voteState1 = reachVote(gameEngine, initial)
        val target = voteState1.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist && !it.isLover
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(second.id)
                second.id -> currentState.playerById(target.id)
                target.id -> currentState.players.single { it.isUndercover }
                else -> currentState.playerById(target.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(2, round1.duelPoints[first.id])
        assertEquals(2, round1.duelPoints[second.id])

        // Tour 2 : second vote contre son adversaire et remporte le
        // départage à 3-3 ; first, amoureux, est éliminé et entraîne son
        // partenaire dans sa chute.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val undercover = voteState2.players.single { it.isUndercover }
        val result = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                first.id -> currentState.playerById(undercover.id)
                second.id -> currentState.playerById(first.id)
                else -> currentState.playerById(second.id)
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(first.id, result.eliminatedPlayerId)
        assertEquals(first.id, result.duelLoserId)
        assertEquals(partner.id, result.eliminatedLoverId)
        assertTrue(result.playerById(first.id).eliminated)
        assertTrue(result.playerById(partner.id).eliminated)
        assertFalse(result.playerById(second.id).eliminated)
    }

    /**
     * Cherche une graine dont le tirage des Duelistes satisfait le
     * prédicat, pour tester des configurations de camps précis sans les
     * figer.
     */
    private fun startWithDuelists(
        playerCount: Int = 6,
        undercoverCount: Int = 1,
        whiteCount: Int = 0,
        goddessCount: Int = 0,
        loversCount: Int = 0,
        vengeanceCount: Int = 0,
        predicate: (GameState) -> Boolean
    ): Pair<UndercoverGameEngine, GameState> {
        for (seed in 1..5000) {
            val gameEngine = UndercoverGameEngine(Random(seed))
            val state = gameEngine.start(
                names.take(playerCount),
                listOf(themes.first()),
                undercoverCount = undercoverCount,
                whiteCount = whiteCount,
                goddessCount = goddessCount,
                loversCount = loversCount,
                vengeanceCount = vengeanceCount,
                duelistsCount = 1
            )
            if (predicate(state)) return gameEngine to state
        }
        error("Aucune graine ne satisfait le prédicat")
    }

    @Test
    fun startAssignsGhostWhenEnabled() {
        val state = engine().start(
            names.take(6),
            listOf(themes.first()),
            ghostCount = 1
        )

        assertEquals(1, state.players.count { it.isGhost })
        // Le Fantôme conserve le mot et le camp de son rôle.
        val ghost = state.players.single { it.isGhost }
        val expectedWord = when {
            ghost.isUndercover -> state.pair.undercover
            ghost.isWhite -> UndercoverGameEngine.WHITE_WORD
            else -> state.pair.civilian
        }
        assertEquals(expectedWord, ghost.word)
    }

    @Test
    fun startWithoutGhostAssignsNone() {
        val state = engine().start(names.take(6), listOf(themes.first()))

        assertEquals(0, state.players.count { it.isGhost })
    }

    @Test
    fun startRejectsInvalidGhostCount() {
        val gameEngine = engine()

        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), ghostCount = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.start(names.take(6), listOf(themes.first()), ghostCount = 2)
        }
    }

    @Test
    fun ghostCanComeFromAnyTeam() {
        // Sur plusieurs graines, le tirage doit parfois désigner un
        // Undercover, parfois un Mister White, parfois un civil : le rôle
        // ne dépend pas du camp.
        var seenUndercoverGhost = false
        var seenWhiteGhost = false
        var seenCivilianGhost = false
        for (seed in 1..200) {
            val state = UndercoverGameEngine(Random(seed)).start(
                names.take(6),
                listOf(themes.first()),
                undercoverCount = 1,
                whiteCount = 1,
                ghostCount = 1
            )
            val ghost = state.players.single { it.isGhost }
            if (ghost.isUndercover) seenUndercoverGhost = true
            if (ghost.isWhite) seenWhiteGhost = true
            if (!ghost.isUndercover && !ghost.isWhite) seenCivilianGhost = true
        }
        assertTrue(seenUndercoverGhost)
        assertTrue(seenWhiteGhost)
        assertTrue(seenCivilianGhost)
    }

    @Test
    fun eliminatedGhostKeepsVotingRight() {
        // 5 joueurs, 1 Undercover, un Fantôme civil. Tour 1 : le vote
        // élimine le Fantôme. Tour 2 : il ne donne pas d'indice mais vote
        // quand même, et son vote fantôme est compté dans les résultats :
        // il crée une égalité qui n'existerait pas sans lui.
        val (gameEngine, initial) = startWithGhost(playerCount = 5) { state ->
            val ghost = state.players.single { it.isGhost }
            !ghost.isUndercover && !ghost.isWhite
        }
        val ghost = initial.players.single { it.isGhost }
        val undercover = initial.players.single { it.isUndercover }

        // Tour 1 : tout le monde vote contre le Fantôme, qui vote pour
        // l'Undercover.
        val voteState1 = reachVote(gameEngine, initial)
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            if (voter.id == ghost.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(ghost.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(ghost.id, round1.eliminatedPlayerId)
        assertTrue(round1.playerById(ghost.id).eliminated)

        // Tour 2 : la rotation des indices ignore le Fantôme éliminé...
        var state = gameEngine.nextRound(round1)
        val cluePlayerIds = mutableListOf<Int>()
        while (state.phase != GamePhase.VOTE) {
            when (state.phase) {
                GamePhase.CLUE -> {
                    cluePlayerIds += state.activePlayerId
                    state = gameEngine.clueSubmitted(state)
                }
                GamePhase.VOTE_HANDOFF -> state = gameEngine.votingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
        }
        assertEquals(4, cluePlayerIds.size)
        assertFalse(ghost.id in cluePlayerIds)

        // ... mais pas celle des votes. Le Fantôme éliminé ne peut pas
        // être désigné comme suspect.
        assertThrows(IllegalArgumentException::class.java) {
            gameEngine.vote(state, ghost.id)
        }

        // Les 4 actifs et le Fantôme votent. Sans le vote fantôme,
        // civilians[0] serait éliminé (2 voix contre 1) ; avec lui,
        // civilians[0] et civilians[1] finissent à égalité.
        val civilians = state.activePlayers.filter { !it.isUndercover }
        val result = castVotes(gameEngine, state) { currentState, voter ->
            when (voter.id) {
                undercover.id -> currentState.playerById(civilians[0].id)
                civilians[0].id -> currentState.playerById(undercover.id)
                civilians[1].id -> currentState.playerById(civilians[0].id)
                civilians[2].id -> currentState.playerById(civilians[1].id)
                ghost.id -> currentState.playerById(civilians[1].id)
                else -> error("Votant inattendu : ${voter.id}")
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertTrue(result.voteTie)
        assertNull(result.eliminatedPlayerId)
        // 5 votants : les 4 actifs plus le Fantôme éliminé.
        assertEquals(5, result.votes.size)
        assertEquals(civilians[1].id, result.votes[ghost.id])
        assertEquals(
            setOf(civilians[0].id, civilians[1].id),
            result.tieCandidates.map { it.id }.toSet()
        )
        assertTrue(result.playerById(ghost.id).eliminated)
    }

    @Test
    fun eliminatedNonGhostDoesNotVoteButGhostStillVotes() {
        // 6 joueurs, 1 Undercover, un Fantôme civil. Tour 1 : un civil
        // normal est éliminé. Tour 2 : le Fantôme est éliminé. Tour 3 : le
        // Fantôme vote encore, pas le civil éliminé — et son vote fantôme
        // est décisif : sans lui, égalité ; avec lui, civilians[0] est
        // éliminé.
        val (gameEngine, initial) = startWithGhost(playerCount = 6) { state ->
            val ghost = state.players.single { it.isGhost }
            !ghost.isUndercover && !ghost.isWhite
        }
        val ghost = initial.players.single { it.isGhost }
        val undercover = initial.players.single { it.isUndercover }

        // Tour 1 : tout le monde vote contre un civil normal (pas le
        // Fantôme), qui vote pour l'Undercover.
        val voteState1 = reachVote(gameEngine, initial)
        val firstTarget = voteState1.players.first {
            !it.isUndercover && !it.isWhite && it.id != ghost.id
        }
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            if (voter.id == firstTarget.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(firstTarget.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertEquals(firstTarget.id, round1.eliminatedPlayerId)

        // Tour 2 : tout le monde vote contre le Fantôme, qui vote pour
        // l'Undercover.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val round2 = castVotes(gameEngine, voteState2) { currentState, voter ->
            if (voter.id == ghost.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(ghost.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round2.phase)
        assertEquals(ghost.id, round2.eliminatedPlayerId)
        assertTrue(round2.playerById(ghost.id).eliminated)

        // Tour 3 : les 4 actifs et le Fantôme votent ; le civil éliminé au
        // tour 1 ne vote pas.
        val voteState3 = reachVote(gameEngine, gameEngine.nextRound(round2))
        val civilians = voteState3.activePlayers.filter { !it.isUndercover }
        val result = castVotes(gameEngine, voteState3) { currentState, voter ->
            when (voter.id) {
                undercover.id -> currentState.playerById(civilians[0].id)
                civilians[0].id -> currentState.playerById(civilians[1].id)
                civilians[1].id -> currentState.playerById(civilians[0].id)
                civilians[2].id -> currentState.playerById(civilians[1].id)
                ghost.id -> currentState.playerById(civilians[0].id)
                else -> error("Votant inattendu : ${voter.id}")
            }
        }

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertFalse(result.voteTie)
        assertEquals(civilians[0].id, result.eliminatedPlayerId)
        assertEquals(5, result.votes.size)
        assertEquals(civilians[0].id, result.votes[ghost.id])
        assertFalse(result.votes.containsKey(firstTarget.id))
    }

    @Test
    fun eliminatedGhostFirstInVotingRotationVotesFirst() {
        // Le Fantôme éliminé porte l'identifiant le plus faible : il ouvre
        // la rotation des votes du tour suivant, avant les joueurs actifs.
        val (gameEngine, initial) = startWithGhost(playerCount = 5) { state ->
            val ghost = state.players.single { it.isGhost }
            ghost.id == 0 && !ghost.isUndercover && !ghost.isWhite
        }
        val ghost = initial.players.single { it.isGhost }
        val undercover = initial.players.single { it.isUndercover }

        // Tour 1 : le Fantôme est éliminé.
        val voteState1 = reachVote(gameEngine, initial)
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            if (voter.id == ghost.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(ghost.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertTrue(round1.playerById(ghost.id).eliminated)

        // Tour 2 : après les indices des 4 actifs, le Fantôme éliminé
        // ouvre le vote.
        var state = gameEngine.nextRound(round1)
        repeat(4) {
            assertEquals(GamePhase.CLUE, state.phase)
            state = gameEngine.clueSubmitted(state)
        }
        assertEquals(GamePhase.VOTE_HANDOFF, state.phase)
        assertEquals(ghost.id, state.activePlayerId)
        state = gameEngine.votingStarted(state)
        assertEquals(GamePhase.VOTE, state.phase)
        assertEquals(ghost.id, state.activePlayerId)

        // Le Fantôme vote en premier, puis la rotation passe aux actifs.
        val firstSuspect = state.activePlayers.first()
        state = gameEngine.vote(state, firstSuspect.id)
        assertEquals(firstSuspect.id, state.votes[ghost.id])
        assertEquals(GamePhase.VOTE_HANDOFF, state.phase)
        assertFalse(state.activePlayerId == ghost.id)
    }

    @Test
    fun eliminatedGhostGoddessKeepsBothPowers() {
        // Le Fantôme est aussi la Déesse de la Justice. Éliminé au tour 1,
        // il vote encore au tour 2 (son vote fantôme crée l'égalité) et
        // tranche cette égalité, son pouvoir de Déesse lui survivant.
        val (gameEngine, initial) = startWithGhost(playerCount = 5, goddessCount = 1) { state ->
            val ghost = state.players.single { it.isGhost }
            ghost.isGoddess && !ghost.isUndercover && !ghost.isWhite
        }
        val ghost = initial.players.single { it.isGhost }
        val undercover = initial.players.single { it.isUndercover }

        // Tour 1 : tout le monde vote contre le Fantôme-Déesse, qui vote
        // pour l'Undercover.
        val voteState1 = reachVote(gameEngine, initial)
        val round1 = castVotes(gameEngine, voteState1) { currentState, voter ->
            if (voter.id == ghost.id) {
                currentState.playerById(undercover.id)
            } else {
                currentState.playerById(ghost.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, round1.phase)
        assertTrue(round1.playerById(ghost.id).eliminated)

        // Tour 2 : le vote fantôme de ghost crée une égalité entre
        // civilians[0] et civilians[1] ; la Déesse éliminée la tranche.
        val voteState2 = reachVote(gameEngine, gameEngine.nextRound(round1))
        val civilians = voteState2.activePlayers.filter { !it.isUndercover }
        val result = castVotes(gameEngine, voteState2) { currentState, voter ->
            when (voter.id) {
                undercover.id -> currentState.playerById(civilians[0].id)
                civilians[0].id -> currentState.playerById(undercover.id)
                civilians[1].id -> currentState.playerById(civilians[0].id)
                civilians[2].id -> currentState.playerById(civilians[1].id)
                ghost.id -> currentState.playerById(civilians[1].id)
                else -> error("Votant inattendu : ${voter.id}")
            }
        }

        assertEquals(GamePhase.GODDESS_HANDOFF, result.phase)
        assertEquals(ghost.id, result.activePlayerId)
        assertTrue(result.playerById(ghost.id).eliminated)
        assertTrue(result.voteTie)
        assertEquals(civilians[1].id, result.votes[ghost.id])
        assertEquals(
            setOf(civilians[0].id, civilians[1].id),
            result.tieCandidates.map { it.id }.toSet()
        )

        // La Déesse éliminée désigne le condamné parmi les joueurs à
        // égalité, comme si elle était encore en jeu.
        val verdict = gameEngine.goddessVerdictStarted(result)
        assertEquals(GamePhase.GODDESS_VERDICT, verdict.phase)
        val condemned = gameEngine.goddessCondemn(verdict, civilians[0].id)
        assertEquals(civilians[0].id, condemned.eliminatedPlayerId)
        assertTrue(condemned.playerById(civilians[0].id).eliminated)
    }

    /**
     * Cherche une graine dont le tirage du Fantôme satisfait le prédicat,
     * pour tester des configurations de camps précis sans les figer.
     */
    private fun startWithGhost(
        playerCount: Int = 6,
        undercoverCount: Int = 1,
        whiteCount: Int = 0,
        goddessCount: Int = 0,
        predicate: (GameState) -> Boolean
    ): Pair<UndercoverGameEngine, GameState> {
        for (seed in 1..5000) {
            val gameEngine = UndercoverGameEngine(Random(seed))
            val state = gameEngine.start(
                names.take(playerCount),
                listOf(themes.first()),
                undercoverCount = undercoverCount,
                whiteCount = whiteCount,
                goddessCount = goddessCount,
                ghostCount = 1
            )
            if (predicate(state)) return gameEngine to state
        }
        error("Aucune graine ne satisfait le prédicat")
    }

    /**
     * Cherche une graine dont le tirage de la Vengeuse satisfait le
     * prédicat, pour tester des configurations de camps précis sans les
     * figer.
     */
    private fun startWithAvenger(
        playerCount: Int = 6,
        undercoverCount: Int = 1,
        whiteCount: Int = 0,
        goddessCount: Int = 0,
        loversCount: Int = 0,
        predicate: (GameState) -> Boolean
    ): Pair<UndercoverGameEngine, GameState> {
        for (seed in 1..5000) {
            val gameEngine = UndercoverGameEngine(Random(seed))
            val state = gameEngine.start(
                names.take(playerCount),
                listOf(themes.first()),
                undercoverCount = undercoverCount,
                whiteCount = whiteCount,
                goddessCount = goddessCount,
                loversCount = loversCount,
                vengeanceCount = 1
            )
            if (predicate(state)) return gameEngine to state
        }
        error("Aucune graine ne satisfait le prédicat")
    }

    private fun engine() = UndercoverGameEngine(Random(42))
}

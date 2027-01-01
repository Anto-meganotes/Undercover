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

    private fun engine() = UndercoverGameEngine(Random(42))
}

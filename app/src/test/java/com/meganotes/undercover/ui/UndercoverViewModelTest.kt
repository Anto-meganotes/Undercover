package com.meganotes.undercover.ui

import androidx.lifecycle.SavedStateHandle
import com.meganotes.undercover.game.GamePhase
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.Player
import com.meganotes.undercover.game.UndercoverGameEngine
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UndercoverViewModelTest {
    private lateinit var savedStateHandle: SavedStateHandle
    private lateinit var viewModel: UndercoverViewModel

    @Before
    fun setUp() {
        savedStateHandle = SavedStateHandle()
        viewModel = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(42))
        )
        installAutoAdvancingClock(viewModel)
    }

    /**
     * Horloge factice auto-incrémentée (1 s par lecture) : les tests ne
     * dépendent pas de l'horloge réelle et la fenêtre anti double action
     * ne les freine jamais.
     */
    private fun installAutoAdvancingClock(vm: UndercoverViewModel) {
        var fakeNow = 0L
        vm.nowMs = { fakeNow += 1000L; fakeNow }
    }

    @Test
    fun staleActionIsIgnored() {
        viewModel.startGame()
        val initialState = viewModel.gameState!!

        viewModel.onRevealWord(initialState)
        val revealedState = viewModel.gameState!!
        viewModel.onRevealWord(initialState)

        assertSame(revealedState, viewModel.gameState)
        assertEquals(GamePhase.WORD_REVEAL, viewModel.gameState?.phase)
    }

    @Test
    fun repeatedClueActionDoesNotSkipPlayer() {
        viewModel.startGame()
        val clueState = advanceToClue()
        val firstPlayerId = clueState.activePlayerId

        viewModel.onClueSubmitted(clueState)
        val afterFirstAction = viewModel.gameState!!
        viewModel.onClueSubmitted(clueState)

        assertSame(afterFirstAction, viewModel.gameState)
        assertNotEquals(firstPlayerId, afterFirstAction.activePlayerId)
    }

    @Test
    fun rapidDoubleClueActionDoesNotSkipPlayer() {
        // Régression (double-clic) : clueSubmitted peut réussir sans changer
        // de phase (rotation CLUE -> CLUE). Rejouée immédiatement avec l'état
        // avancé, elle est ignorée par la fenêtre anti double action ;
        // passée la fenêtre, elle redevient acceptée.
        viewModel.startGame()
        val clueState = advanceToClue()
        val firstPlayerId = clueState.activePlayerId

        var now = 10_000L
        viewModel.nowMs = { now }

        viewModel.onClueSubmitted(clueState)
        val afterFirst = viewModel.gameState!!
        assertEquals(GamePhase.CLUE, afterFirst.phase)
        assertNotEquals(firstPlayerId, afterFirst.activePlayerId)

        // Second temps du double-clic, avec l'état avancé : ignoré, la
        // rotation ne bouge pas.
        now += 100L
        viewModel.onClueSubmitted(afterFirst)
        assertSame(afterFirst, viewModel.gameState)

        // Passé la fenêtre, la soumission du joueur suivant est acceptée.
        now += UndercoverViewModel.DOUBLE_ACTION_WINDOW_MS
        viewModel.onClueSubmitted(afterFirst)
        val afterSecond = viewModel.gameState!!
        assertNotEquals(afterFirst.activePlayerId, afterSecond.activePlayerId)
    }

    @Test
    fun doubleActionOnAdvancedStateIsIgnored() {
        // Régression (double-clic rapide) : la seconde exécution arrive
        // avec l'état déjà avancé comme état attendu. La garde d'identité
        // la laisse passer (même référence courante) : la transition doit
        // être un no-op idempotent, pas une IllegalArgumentException.
        viewModel.startGame()
        val initialState = viewModel.gameState!!

        viewModel.onRevealWord(initialState)
        val advancedState = viewModel.gameState!!
        viewModel.onRevealWord(advancedState)

        assertSame(advancedState, viewModel.gameState)
        assertEquals(GamePhase.WORD_REVEAL, viewModel.gameState?.phase)
    }

    @Test
    fun doubleActionOnAdvancedStateKeepsSavedStateInSync() {
        // Même scénario en cours de partie : ni l'état courant ni la
        // sauvegarde ne doivent avancer une seconde fois.
        viewModel.startGame()
        var state = advanceToClue()
        while (state.phase != GamePhase.ROUND_RESULT) {
            when (state.phase) {
                GamePhase.CLUE -> viewModel.onClueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> viewModel.onVotingStarted(state)
                GamePhase.VOTE -> {
                    val active = state.activePlayers
                    val voterIndex = active.indexOfFirst { it.id == state.activePlayerId }
                    viewModel.onVote(state, active[(voterIndex + 1) % active.size].id)
                }
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }

        viewModel.onNextRound(state)
        val advancedState = viewModel.gameState!!
        viewModel.onNextRound(advancedState)

        assertSame(advancedState, viewModel.gameState)
        assertEquals(GamePhase.CLUE, advancedState.phase)
        assertEquals(
            advancedState,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun savedStateIsRestored() {
        viewModel.onWhiteCountChange(1)
        viewModel.startGame()
        val expectedSetup = viewModel.setupUiState
        val expectedGame = viewModel.gameState

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(expectedSetup, restored.setupUiState)
        assertEquals(expectedGame, restored.gameState)
    }

    @Test
    fun backgroundConcealsWordWithoutAdvancingPlayer() {
        viewModel.startGame()
        val initialState = viewModel.gameState!!
        viewModel.onRevealWord(initialState)
        val revealedState = viewModel.gameState!!

        viewModel.onAppBackgrounded()
        val concealedState = viewModel.gameState!!

        assertEquals(GamePhase.WORD_HANDOFF, concealedState.phase)
        assertEquals(revealedState.activePlayerId, concealedState.activePlayerId)
        assertEquals(
            concealedState,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun rematchChangesPairAndUndercover() {
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)
        val secondState = viewModel.gameState!!

        assertNotEquals(firstState.pair, secondState.pair)
        assertNotEquals(
            firstState.players.single { it.isUndercover }.name,
            secondState.players.single { it.isUndercover }.name
        )
    }

    @Test
    fun whiteCountCanExceedOne() {
        viewModel.onWhiteCountChange(2)

        assertEquals(2, viewModel.setupUiState.whiteCount)
    }

    @Test
    fun whiteCountIsCappedByAvailableSlots() {
        // 4 joueurs et 1 Undercover : au plus 2 Whites (au moins 1 civil requis).
        viewModel.onWhiteCountChange(5)

        assertEquals(2, viewModel.setupUiState.whiteCount)
    }

    @Test
    fun whiteCountRespectsSlotsLeftByUndercovers() {
        viewModel.onUndercoverCountChange(3)
        viewModel.onWhiteCountChange(1)

        assertEquals(3, viewModel.setupUiState.undercoverCount)
        assertEquals(0, viewModel.setupUiState.whiteCount)
    }

    @Test
    fun removingPlayerClampsRoleCounts() {
        viewModel.onUndercoverCountChange(3)
        assertEquals(3, viewModel.setupUiState.undercoverCount)

        viewModel.removePlayer()

        assertEquals(3, viewModel.setupUiState.playerNames.size)
        assertEquals(2, viewModel.setupUiState.undercoverCount)
    }

    @Test
    fun restoredSetupStateIsClampedToValidRoles() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(
            playerNames = List(6) { "Joueur ${it + 1}" },
            whiteCount = 9
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        // 6 joueurs et 1 Undercover : au plus 4 Whites (au moins 1 civil requis).
        assertEquals(4, restored.setupUiState.whiteCount)
        assertEquals(1, restored.setupUiState.undercoverCount)
    }

    @Test
    fun removingPlayerClampsWhiteCount() {
        viewModel.onWhiteCountChange(2)
        assertEquals(2, viewModel.setupUiState.whiteCount)

        viewModel.removePlayer()

        assertEquals(3, viewModel.setupUiState.playerNames.size)
        assertEquals(1, viewModel.setupUiState.undercoverCount)
        // 3 joueurs et 1 Undercover : au plus 1 White.
        assertEquals(1, viewModel.setupUiState.whiteCount)
    }

    @Test
    fun gameStartsWithMultipleWhites() {
        viewModel.onWhiteCountChange(2)

        viewModel.startGame()

        val state = viewModel.gameState!!
        assertEquals(2, state.players.count { it.isWhite })
        assertEquals(1, state.players.count { it.isUndercover })
        assertEquals(1, state.players.count { !it.isUndercover && !it.isWhite })
    }

    @Test
    fun undercoverCountIsCappedByPlayerCount() {
        // 4 joueurs : au plus 3 rôles spéciaux (au moins 1 civil requis).
        viewModel.onUndercoverCountChange(5)

        assertEquals(3, viewModel.setupUiState.undercoverCount)
    }

    @Test
    fun undercoverCountIsFlooredAtOne() {
        viewModel.onUndercoverCountChange(0)

        assertEquals(1, viewModel.setupUiState.undercoverCount)
    }

    @Test
    fun restoredSetupStateClampsExcessUndercovers() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(
            playerNames = List(3) { "Joueur ${it + 1}" },
            undercoverCount = 5,
            whiteCount = 1
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        // 3 joueurs : 2 rôles spéciaux maximum, le White passe à 0 faute de place.
        assertEquals(2, restored.setupUiState.undercoverCount)
        assertEquals(0, restored.setupUiState.whiteCount)
        // L'état borné est réécrit dans la sauvegarde pour rester synchronisé.
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun unreadableSetupStateIsInvalidated() {
        // Simule une sauvegarde v1.1 illisible : la désérialisation échoue à la
        // lecture (BadParcelableException sur Android, ClassCastException ici).
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = "état v1.1 illisible"

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(SetupUiState(), restored.setupUiState)
        assertNull(savedStateHandle.get<Any?>(UndercoverViewModel.SETUP_STATE_KEY))
    }

    @Test
    fun unreadableGameStateIsInvalidated() {
        savedStateHandle[UndercoverViewModel.GAME_STATE_KEY] = "état v1.1 illisible"

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertNull(restored.gameState)
        assertNull(savedStateHandle.get<Any?>(UndercoverViewModel.GAME_STATE_KEY))
    }

    @Test
    fun unreadableSetupStateDoesNotInvalidateSavedGame() {
        viewModel.startGame()
        val expectedGame = viewModel.gameState
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = "état v1.1 illisible"

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(SetupUiState(), restored.setupUiState)
        assertEquals(expectedGame, restored.gameState)
        assertEquals(
            expectedGame,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun unreadableGameStateDoesNotInvalidateSavedSetup() {
        viewModel.onWhiteCountChange(1)
        val expectedSetup = viewModel.setupUiState
        savedStateHandle[UndercoverViewModel.GAME_STATE_KEY] = "état v1.1 illisible"

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertNull(restored.gameState)
        assertEquals(expectedSetup, restored.setupUiState)
        assertEquals(
            expectedSetup,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun gameCanStartAfterUnreadableStateIsInvalidated() {
        savedStateHandle[UndercoverViewModel.GAME_STATE_KEY] = "état v1.1 illisible"
        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        restored.startGame()

        assertNotNull(restored.gameState)
        assertEquals(
            restored.gameState,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun longRegistrationNameIsTruncated() {
        // Les pseudos ne se saisissent plus dans l'écran de configuration :
        // la troncature est garantie à la saisie pendant l'inscription.
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()

        viewModel.onRegistrationNameChange("A".repeat(100))

        assertEquals(
            UndercoverGameEngine.MAX_PLAYER_NAME_LENGTH,
            viewModel.gameState!!.activePlayer.name.length
        )
    }

    @Test
    fun editGameClearsSavedGame() {
        viewModel.startGame()

        viewModel.editGame()

        assertNull(viewModel.gameState)
        assertNull(savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY))
    }

    @Test
    fun goddessCountIsCoercedBetweenZeroAndOne() {
        viewModel.onGoddessCountChange(5)
        assertEquals(1, viewModel.setupUiState.goddessCount)

        viewModel.onGoddessCountChange(-1)
        assertEquals(0, viewModel.setupUiState.goddessCount)
    }

    @Test
    fun gameStartsWithGoddessWhenEnabled() {
        viewModel.onGoddessCountChange(1)

        viewModel.startGame()

        assertEquals(1, viewModel.gameState!!.players.count { it.isGoddess })
    }

    @Test
    fun goddessCountIsPersistedAndRestored() {
        viewModel.onGoddessCountChange(1)

        assertEquals(
            1,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)?.goddessCount
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertEquals(1, restored.setupUiState.goddessCount)
    }

    @Test
    fun restoredSetupStateClampsGoddessCount() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(goddessCount = 7)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.goddessCount)
        // L'état borné est réécrit dans la sauvegarde pour rester synchronisé.
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun rematchKeepsGoddessEnabled() {
        viewModel.onGoddessCountChange(1)
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)

        assertEquals(1, viewModel.gameState!!.players.count { it.isGoddess })
    }

    @Test
    fun goddessBreaksTieThroughViewModel() {
        viewModel.onGoddessCountChange(1)
        viewModel.startGame()
        var state = viewModel.gameState!!
        while (state.phase != GamePhase.VOTE) {
            when (state.phase) {
                GamePhase.WORD_HANDOFF -> viewModel.onRevealWord(state)
                GamePhase.WORD_REVEAL -> viewModel.onWordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> viewModel.onGoddessAnnounced(state)
                GamePhase.CLUE -> viewModel.onClueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> viewModel.onVotingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }

        // Votes cycliques : égalité entre les quatre joueurs.
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            if (state.phase == GamePhase.VOTE_HANDOFF) {
                viewModel.onVotingStarted(state)
            } else {
                val active = state.activePlayers
                val voterIndex = active.indexOfFirst { it.id == state.activePlayerId }
                viewModel.onVote(state, active[(voterIndex + 1) % active.size].id)
            }
            state = viewModel.gameState!!
        }

        assertEquals(GamePhase.GODDESS_HANDOFF, state.phase)
        val goddess = state.players.single { it.isGoddess }
        assertEquals(goddess.id, state.activePlayerId)

        viewModel.onGoddessVerdictStarted(state)
        val verdictState = viewModel.gameState!!
        assertEquals(GamePhase.GODDESS_VERDICT, verdictState.phase)

        // 4 joueurs, 1 Undercover : condamner un civil laisse les civils
        // majoritaires (2 contre 1).
        val target = verdictState.tieCandidates.first { !it.isUndercover && !it.isWhite }
        viewModel.onGoddessCondemn(verdictState, target.id)
        val result = viewModel.gameState!!

        assertEquals(GamePhase.ROUND_RESULT, result.phase)
        assertEquals(target.id, result.eliminatedPlayerId)
        assertTrue(result.playerById(target.id).eliminated)
        assertEquals(
            result,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun goddessIsPubliclyAnnouncedAfterWordDistribution() {
        viewModel.onGoddessCountChange(1)
        viewModel.startGame()
        var state = viewModel.gameState!!
        val goddess = state.players.single { it.isGoddess }

        // Distribution des mots aux 4 joueurs par défaut.
        repeat(4) {
            viewModel.onRevealWord(state)
            state = viewModel.gameState!!
            viewModel.onWordHidden(state)
            state = viewModel.gameState!!
        }

        // Règle officielle : annonce publique avant la phase d'indices.
        assertEquals(GamePhase.GODDESS_ANNOUNCEMENT, state.phase)
        assertEquals(goddess.id, state.activePlayerId)

        viewModel.onGoddessAnnounced(state)
        val clueState = viewModel.gameState!!
        assertEquals(GamePhase.CLUE, clueState.phase)
        assertEquals(
            clueState,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun staleGoddessAnnouncedActionIsIgnored() {
        // Double-clic : rejouer l'annonce avec l'état périmé est ignoré.
        viewModel.onGoddessCountChange(1)
        viewModel.startGame()
        var state = viewModel.gameState!!
        repeat(4) {
            viewModel.onRevealWord(state)
            state = viewModel.gameState!!
            viewModel.onWordHidden(state)
            state = viewModel.gameState!!
        }
        viewModel.onGoddessAnnounced(state)
        val clueState = viewModel.gameState!!

        viewModel.onGoddessAnnounced(state)

        assertSame(clueState, viewModel.gameState)
    }

    @Test
    fun loversCountIsCoercedBetweenZeroAndOne() {
        viewModel.addPlayer() // 5 joueurs : le rôle est débloqué.
        viewModel.onLoversCountChange(5)
        assertEquals(1, viewModel.setupUiState.loversCount)

        viewModel.onLoversCountChange(-1)
        assertEquals(0, viewModel.setupUiState.loversCount)
    }

    @Test
    fun loversCountRequiresFivePlayers() {
        // 4 joueurs par défaut : le rôle reste désactivé.
        viewModel.onLoversCountChange(1)
        assertEquals(0, viewModel.setupUiState.loversCount)

        viewModel.addPlayer()
        viewModel.onLoversCountChange(1)
        assertEquals(1, viewModel.setupUiState.loversCount)

        // Retirer un joueur repasse sous le minimum : le rôle est borné à 0.
        viewModel.removePlayer()
        assertEquals(4, viewModel.setupUiState.playerNames.size)
        assertEquals(0, viewModel.setupUiState.loversCount)
    }

    @Test
    fun gameStartsWithLoversWhenEnabled() {
        viewModel.addPlayer()
        viewModel.onLoversCountChange(1)

        viewModel.startGame()

        assertEquals(2, viewModel.gameState!!.players.count { it.isLover })
    }

    @Test
    fun loversCountIsPersistedAndRestored() {
        viewModel.addPlayer()
        viewModel.onLoversCountChange(1)

        assertEquals(
            1,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)?.loversCount
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertEquals(1, restored.setupUiState.loversCount)
    }

    @Test
    fun restoredSetupStateClampsLoversCount() {
        // Moins de 5 joueurs : le rôle est borné à 0.
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(loversCount = 1)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(0, restored.setupUiState.loversCount)
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun restoredSetupStateClampsExcessLoversCount() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(
            playerNames = List(6) { "Joueur ${it + 1}" },
            loversCount = 7
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.loversCount)
    }

    @Test
    fun rematchKeepsLoversEnabled() {
        viewModel.addPlayer()
        viewModel.onLoversCountChange(1)
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)

        assertEquals(2, viewModel.gameState!!.players.count { it.isLover })
    }

    @Test
    fun loversChainEliminationThroughViewModel() {
        viewModel.addPlayer()
        viewModel.onLoversCountChange(1)
        viewModel.startGame()
        var state = viewModel.gameState!!
        while (state.phase != GamePhase.VOTE) {
            when (state.phase) {
                GamePhase.WORD_HANDOFF -> viewModel.onRevealWord(state)
                GamePhase.WORD_REVEAL -> viewModel.onWordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> viewModel.onGoddessAnnounced(state)
                GamePhase.CLUE -> viewModel.onClueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> viewModel.onVotingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }

        // 5 joueurs, 1 Undercover : au moins un amoureux est civil.
        val lovers = state.players.filter { it.isLover }
        assertEquals(2, lovers.size)
        val target = lovers.first { !it.isUndercover && !it.isWhite }
        val partner = lovers.first { it.id != target.id }

        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            if (state.phase == GamePhase.VOTE_HANDOFF) {
                viewModel.onVotingStarted(state)
            } else {
                val suspect = if (state.activePlayerId == target.id) {
                    state.activePlayers.first { it.id != target.id }
                } else {
                    target
                }
                viewModel.onVote(state, suspect.id)
            }
            state = viewModel.gameState!!
        }

        // Le vote emporte les deux amoureux et révèle leur lien.
        assertEquals(target.id, state.eliminatedPlayerId)
        assertEquals(partner.id, state.eliminatedLoverId)
        assertTrue(state.playerById(target.id).eliminated)
        assertTrue(state.playerById(partner.id).eliminated)
        assertTrue(
            state.phase == GamePhase.ROUND_RESULT || state.phase == GamePhase.GAME_OVER
        )
        assertEquals(
            state,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun memeCountIsCoercedBetweenZeroAndOne() {
        viewModel.onMemeCountChange(5)
        assertEquals(1, viewModel.setupUiState.memeCount)

        viewModel.onMemeCountChange(-1)
        assertEquals(0, viewModel.setupUiState.memeCount)
    }

    @Test
    fun gameStartsWithMemeWhenEnabled() {
        viewModel.onMemeCountChange(1)

        viewModel.startGame()

        assertEquals(1, viewModel.gameState!!.players.count { it.isMeme })
    }

    @Test
    fun memeCountIsPersistedAndRestored() {
        viewModel.onMemeCountChange(1)

        assertEquals(
            1,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)?.memeCount
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertEquals(1, restored.setupUiState.memeCount)
    }

    @Test
    fun restoredSetupStateClampsMemeCount() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(memeCount = 7)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.memeCount)
        // L'état borné est réécrit dans la sauvegarde pour rester synchronisé.
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun rematchKeepsMemeEnabled() {
        viewModel.onMemeCountChange(1)
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)

        assertEquals(1, viewModel.gameState!!.players.count { it.isMeme })
    }

    @Test
    fun vengeuseCountIsCoercedBetweenZeroAndOne() {
        viewModel.addPlayer() // 5 joueurs : le rôle est débloqué.
        viewModel.onVengeuseCountChange(5)
        assertEquals(1, viewModel.setupUiState.vengeuseCount)

        viewModel.onVengeuseCountChange(-1)
        assertEquals(0, viewModel.setupUiState.vengeuseCount)
    }

    @Test
    fun vengeuseCountRequiresFivePlayers() {
        // 4 joueurs par défaut : le rôle reste désactivé.
        viewModel.onVengeuseCountChange(1)
        assertEquals(0, viewModel.setupUiState.vengeuseCount)

        viewModel.addPlayer()
        viewModel.onVengeuseCountChange(1)
        assertEquals(1, viewModel.setupUiState.vengeuseCount)

        // Retirer un joueur repasse sous le minimum : le rôle est borné à 0.
        viewModel.removePlayer()
        assertEquals(4, viewModel.setupUiState.playerNames.size)
        assertEquals(0, viewModel.setupUiState.vengeuseCount)
    }

    @Test
    fun gameStartsWithAvengerWhenEnabled() {
        viewModel.addPlayer()
        viewModel.onVengeuseCountChange(1)

        viewModel.startGame()

        assertEquals(1, viewModel.gameState!!.players.count { it.isAvenger })
    }

    @Test
    fun vengeuseCountIsPersistedAndRestored() {
        viewModel.addPlayer()
        viewModel.onVengeuseCountChange(1)

        assertEquals(
            1,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)?.vengeuseCount
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertEquals(1, restored.setupUiState.vengeuseCount)
    }

    @Test
    fun restoredSetupStateClampsVengeuseCount() {
        // Moins de 5 joueurs : le rôle est borné à 0.
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(vengeuseCount = 1)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(0, restored.setupUiState.vengeuseCount)
        // L'état borné est réécrit dans la sauvegarde pour rester synchronisé.
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun restoredSetupStateClampsExcessVengeuseCount() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(
            playerNames = List(6) { "Joueur ${it + 1}" },
            vengeuseCount = 7
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.vengeuseCount)
    }

    @Test
    fun rematchKeepsAvengerEnabled() {
        viewModel.addPlayer()
        viewModel.onVengeuseCountChange(1)
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)

        assertEquals(1, viewModel.gameState!!.players.count { it.isAvenger })
    }

    @Test
    fun avengerVengeanceThroughViewModel() {
        viewModel.addPlayer() // 5 joueurs : le rôle est débloqué.
        viewModel.onVengeuseCountChange(1)
        viewModel.startGame()
        var state = viewModel.gameState!!
        val avenger = state.players.single { it.isAvenger }
        while (state.phase != GamePhase.VOTE) {
            when (state.phase) {
                GamePhase.WORD_HANDOFF -> viewModel.onRevealWord(state)
                GamePhase.WORD_REVEAL -> viewModel.onWordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> viewModel.onGoddessAnnounced(state)
                GamePhase.CLUE -> viewModel.onClueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> viewModel.onVotingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }

        // Tout le monde vote contre la Vengeuse, qui vote pour un autre.
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            if (state.phase == GamePhase.VOTE_HANDOFF) {
                viewModel.onVotingStarted(state)
            } else {
                val suspect = if (state.activePlayerId == avenger.id) {
                    state.activePlayers.first { it.id != avenger.id }
                } else {
                    avenger
                }
                viewModel.onVote(state, suspect.id)
            }
            state = viewModel.gameState!!
        }

        // La vengeance se déclenche immédiatement.
        assertEquals(GamePhase.VENGEANCE, state.phase)
        assertEquals(avenger.id, state.activePlayerId)
        assertTrue(state.playerById(avenger.id).eliminated)

        // La Vengeuse désigne sa victime : double élimination révélée.
        val victim = state.activePlayers.first()
        viewModel.onAvengerVengeance(state, victim.id)
        val result = viewModel.gameState!!

        assertEquals(avenger.id, result.eliminatedPlayerId)
        assertEquals(victim.id, result.vengeanceVictimId)
        assertTrue(result.playerById(avenger.id).eliminated)
        assertTrue(result.playerById(victim.id).eliminated)
        assertTrue(
            result.phase == GamePhase.ROUND_RESULT || result.phase == GamePhase.GAME_OVER
        )
        assertEquals(
            result,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun duelistsCountIsCoercedBetweenZeroAndOne() {
        viewModel.addPlayer() // 5 joueurs : le rôle est débloqué.
        viewModel.onDuelistsCountChange(5)
        assertEquals(1, viewModel.setupUiState.duelistsCount)

        viewModel.onDuelistsCountChange(-1)
        assertEquals(0, viewModel.setupUiState.duelistsCount)
    }

    @Test
    fun duelistsCountRequiresFivePlayers() {
        // 4 joueurs par défaut : le rôle reste désactivé.
        viewModel.onDuelistsCountChange(1)
        assertEquals(0, viewModel.setupUiState.duelistsCount)

        viewModel.addPlayer()
        viewModel.onDuelistsCountChange(1)
        assertEquals(1, viewModel.setupUiState.duelistsCount)

        // Retirer un joueur repasse sous le minimum : le rôle est borné à 0.
        viewModel.removePlayer()
        assertEquals(4, viewModel.setupUiState.playerNames.size)
        assertEquals(0, viewModel.setupUiState.duelistsCount)
    }

    @Test
    fun gameStartsWithDuelistsWhenEnabled() {
        viewModel.addPlayer()
        viewModel.onDuelistsCountChange(1)

        viewModel.startGame()

        val state = viewModel.gameState!!
        assertEquals(2, state.players.count { it.isDuelist })
        assertEquals(2, state.duelPoints.size)
        state.players.filter { it.isDuelist }.forEach { player ->
            assertEquals(UndercoverGameEngine.DUEL_STARTING_POINTS, state.duelPoints[player.id])
        }
    }

    @Test
    fun duelistsCountIsPersistedAndRestored() {
        viewModel.addPlayer()
        viewModel.onDuelistsCountChange(1)

        assertEquals(
            1,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)?.duelistsCount
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertEquals(1, restored.setupUiState.duelistsCount)
    }

    @Test
    fun restoredSetupStateClampsDuelistsCount() {
        // Moins de 5 joueurs : le rôle est borné à 0.
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(duelistsCount = 1)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(0, restored.setupUiState.duelistsCount)
        // L'état borné est réécrit dans la sauvegarde pour rester synchronisé.
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun restoredSetupStateClampsExcessDuelistsCount() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(
            playerNames = List(6) { "Joueur ${it + 1}" },
            duelistsCount = 7
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.duelistsCount)
    }

    @Test
    fun rematchKeepsDuelistsEnabled() {
        viewModel.addPlayer()
        viewModel.onDuelistsCountChange(1)
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)

        assertEquals(2, viewModel.gameState!!.players.count { it.isDuelist })
    }

    @Test
    fun ghostCountIsCoercedBetweenZeroAndOne() {
        viewModel.onGhostCountChange(5)
        assertEquals(1, viewModel.setupUiState.ghostCount)

        viewModel.onGhostCountChange(-1)
        assertEquals(0, viewModel.setupUiState.ghostCount)
    }

    @Test
    fun gameStartsWithGhostWhenEnabled() {
        viewModel.onGhostCountChange(1)

        viewModel.startGame()

        assertEquals(1, viewModel.gameState!!.players.count { it.isGhost })
    }

    @Test
    fun ghostCountIsPersistedAndRestored() {
        viewModel.onGhostCountChange(1)

        assertEquals(
            1,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)?.ghostCount
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertEquals(1, restored.setupUiState.ghostCount)
    }

    @Test
    fun restoredSetupStateClampsGhostCount() {
        savedStateHandle[UndercoverViewModel.SETUP_STATE_KEY] = SetupUiState(ghostCount = 7)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.ghostCount)
        // L'état borné est réécrit dans la sauvegarde pour rester synchronisé.
        assertEquals(
            restored.setupUiState,
            savedStateHandle.get<SetupUiState>(UndercoverViewModel.SETUP_STATE_KEY)
        )
    }

    @Test
    fun rematchKeepsGhostEnabled() {
        viewModel.onGhostCountChange(1)
        viewModel.startGame()
        val firstState = viewModel.gameState!!

        viewModel.rematch(firstState)

        assertEquals(1, viewModel.gameState!!.players.count { it.isGhost })
    }

    @Test
    fun ghostVoteThroughViewModel() {
        // Cherche une graine dont le Fantôme est civil, pour un déroulé
        // déterministe : tour 1 il est éliminé, tour 2 il vote encore.
        var ghost: Player? = null
        for (seed in 1..5000) {
            val handle = SavedStateHandle()
            val candidate = UndercoverViewModel(handle, UndercoverGameEngine(Random(seed)))
            candidate.addPlayer() // 5 joueurs.
            candidate.onGhostCountChange(1)
            candidate.startGame()
            val drawn = candidate.gameState!!.players.single { it.isGhost }
            if (!drawn.isUndercover && !drawn.isWhite) {
                savedStateHandle = handle
                viewModel = candidate
                ghost = drawn
                break
            }
        }
        // Ce ViewModel est créé hors du setUp : on y installe aussi
        // l'horloge factice pour rester neutre vis-à-vis de la fenêtre
        // anti double action.
        installAutoAdvancingClock(viewModel)
        val ghostPlayer = ghost ?: error("Aucune graine ne donne un Fantôme civil")
        val undercover = viewModel.gameState!!.players.single { it.isUndercover }
        var state = viewModel.gameState!!

        // Avance jusqu'au premier vote.
        while (state.phase != GamePhase.VOTE) {
            when (state.phase) {
                GamePhase.WORD_HANDOFF -> viewModel.onRevealWord(state)
                GamePhase.WORD_REVEAL -> viewModel.onWordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> viewModel.onGoddessAnnounced(state)
                GamePhase.CLUE -> viewModel.onClueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> viewModel.onVotingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }

        // Tour 1 : tout le monde vote contre le Fantôme, qui vote pour
        // l'Undercover.
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            if (state.phase == GamePhase.VOTE_HANDOFF) {
                viewModel.onVotingStarted(state)
            } else {
                val suspect = if (state.activePlayerId == ghostPlayer.id) {
                    undercover
                } else {
                    ghostPlayer
                }
                viewModel.onVote(state, suspect.id)
            }
            state = viewModel.gameState!!
        }
        assertEquals(GamePhase.ROUND_RESULT, state.phase)
        assertTrue(state.playerById(ghostPlayer.id).eliminated)

        // Tour 2 : le Fantôme éliminé vote encore, et son vote compte.
        viewModel.onNextRound(state)
        state = viewModel.gameState!!
        while (state.phase != GamePhase.VOTE) {
            when (state.phase) {
                GamePhase.CLUE -> viewModel.onClueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> viewModel.onVotingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }
        val civilians = state.activePlayers.filter { !it.isUndercover }
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            if (state.phase == GamePhase.VOTE_HANDOFF) {
                viewModel.onVotingStarted(state)
            } else {
                val suspect = when (state.activePlayerId) {
                    undercover.id -> civilians[0]
                    civilians[0].id -> undercover
                    civilians[1].id -> civilians[0]
                    civilians[2].id -> civilians[1]
                    ghostPlayer.id -> civilians[1]
                    else -> error("Votant inattendu : ${state.activePlayerId}")
                }
                viewModel.onVote(state, suspect.id)
            }
            state = viewModel.gameState!!
        }

        // Sans le vote fantôme, civilians[0] serait éliminé ; avec lui,
        // égalité entre civilians[0] et civilians[1].
        assertEquals(GamePhase.ROUND_RESULT, state.phase)
        assertTrue(state.voteTie)
        assertNull(state.eliminatedPlayerId)
        assertEquals(5, state.votes.size)
        assertEquals(civilians[1].id, state.votes[ghostPlayer.id])
        assertEquals(
            state,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun startGamePendingAnnouncementIsPersisted() {
        viewModel.startGame()

        assertTrue(viewModel.announcementPending)
        assertEquals(
            true,
            savedStateHandle.get<Boolean>(UndercoverViewModel.ANNOUNCEMENT_PENDING_KEY)
        )
        assertEquals(GamePhase.WORD_HANDOFF, viewModel.gameState!!.phase)

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertTrue(restored.announcementPending)
    }

    @Test
    fun announcementConfirmedIsPersisted() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()

        assertFalse(viewModel.announcementPending)
        assertEquals(
            false,
            savedStateHandle.get<Boolean>(UndercoverViewModel.ANNOUNCEMENT_PENDING_KEY)
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )
        assertFalse(restored.announcementPending)
        assertEquals(GamePhase.WORD_HANDOFF, restored.gameState!!.phase)
    }

    @Test
    fun pendingAnnouncementIsClearedWhenGameStateIsUnreadable() {
        // Cohérence des clés : une annonce pendante sans partie restaurable
        // (sauvegarde invalidée) est effacée au lieu de rester bloquée.
        savedStateHandle[UndercoverViewModel.GAME_STATE_KEY] = "état v1.1 illisible"
        savedStateHandle[UndercoverViewModel.ANNOUNCEMENT_PENDING_KEY] = true

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertNull(restored.gameState)
        assertFalse(restored.announcementPending)
        assertNull(savedStateHandle.get<Any?>(UndercoverViewModel.ANNOUNCEMENT_PENDING_KEY))
    }

    @Test
    fun registrationNameChangeUpdatesActivePlayerAndPersists() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()

        viewModel.onRegistrationNameChange("Alice")

        val state = viewModel.gameState!!
        assertEquals("Alice", state.activePlayer.name)
        assertEquals("Joueur 2", state.players[1].name)
        assertEquals(
            state,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun registrationNameChangeIsIgnoredOutsideWordHandoff() {
        viewModel.startGame()
        val clueState = advanceToClue()

        viewModel.onRegistrationNameChange("NouveauNom")

        assertSame(clueState, viewModel.gameState)
    }

    @Test
    fun blankRegistrationNameBlocksReveal() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        viewModel.onRegistrationNameChange("   ")
        val state = viewModel.gameState!!

        assertNotNull(registrationNameError(state))

        viewModel.onRevealWord(state)

        assertSame(state, viewModel.gameState)
        assertEquals(GamePhase.WORD_HANDOFF, viewModel.gameState!!.phase)
    }

    @Test
    fun duplicateRegistrationNameBlocksReveal() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        // « Joueur 2 » est déjà porté par le deuxième joueur (casse et
        // espaces ignorés, comme le moteur).
        viewModel.onRegistrationNameChange("  JOUEUR 2  ")
        val state = viewModel.gameState!!

        assertNotNull(registrationNameError(state))

        viewModel.onRevealWord(state)

        assertSame(state, viewModel.gameState)
        assertEquals(GamePhase.WORD_HANDOFF, viewModel.gameState!!.phase)
    }

    @Test
    fun duplicateRegistrationNameIsDetectedAcrossPlayers() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        // Le premier joueur s'inscrire « Alice » et révèle son mot.
        viewModel.onRegistrationNameChange("Alice")
        var state = viewModel.gameState!!
        viewModel.onRevealWord(state)
        state = viewModel.gameState!!
        viewModel.onWordHidden(state)
        state = viewModel.gameState!!
        assertEquals(1, state.activePlayerId)

        // Le deuxième tente « alice » : refusé.
        viewModel.onRegistrationNameChange(" alice ")
        state = viewModel.gameState!!

        assertNotNull(registrationNameError(state))
    }

    @Test
    fun revealTrimsRegistrationName() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        viewModel.onRegistrationNameChange("  Alice  ")
        var state = viewModel.gameState!!
        assertNull(registrationNameError(state))

        viewModel.onRevealWord(state)
        state = viewModel.gameState!!

        assertEquals(GamePhase.WORD_REVEAL, state.phase)
        assertEquals("Alice", state.activePlayer.name)
    }

    @Test
    fun registrationNameErrorIsNullOutsideWordHandoff() {
        viewModel.startGame()
        val clueState = advanceToClue()

        assertNull(registrationNameError(clueState))
    }

    @Test
    fun photoChangeUpdatesActivePlayerAndPersists() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        val uri = "content://com.meganotes.undercover.fileprovider/profile_photos/player_1.jpg"

        viewModel.onPlayerPhotoChange(uri)

        val state = viewModel.gameState!!
        assertEquals(uri, state.activePlayer.photoUri)
        assertTrue(state.players.drop(1).all { it.photoUri == null })
        assertEquals(
            state,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun photoChangeIsIgnoredOutsideWordHandoff() {
        viewModel.startGame()
        val clueState = advanceToClue()

        viewModel.onPlayerPhotoChange("content://photo/x")

        assertSame(clueState, viewModel.gameState)
    }

    @Test
    fun photoCanBeRemovedDuringRegistration() {
        viewModel.startGame()
        viewModel.onPlayerPhotoChange("content://photo/x")
        assertNotNull(viewModel.gameState!!.activePlayer.photoUri)

        viewModel.onPlayerPhotoChange(null)

        assertNull(viewModel.gameState!!.activePlayer.photoUri)
    }

    @Test
    fun backgroundDuringCaptureKeepsPhotoAndPhase() {
        // Non-régression (photo invisible à l'inscription) : l'ouverture de
        // l'app caméra passe l'app en arrière-plan (ON_STOP ->
        // onAppBackgrounded). En phase WORD_HANDOFF, cela ne doit ni changer
        // la phase, ni avancer le joueur, ni perdre la photo persistée.
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        val uri = "content://com.meganotes.undercover.fileprovider/profile_photos/player_1.jpg"
        viewModel.onPlayerPhotoChange(uri)
        val before = viewModel.gameState!!

        viewModel.onAppBackgrounded()

        val after = viewModel.gameState!!
        assertEquals(GamePhase.WORD_HANDOFF, after.phase)
        assertEquals(before.activePlayerId, after.activePlayerId)
        assertEquals(uri, after.activePlayer.photoUri)
    }

    @Test
    fun rematchCarriesNamesAndPhotosAndPendingAnnouncement() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        viewModel.onRegistrationNameChange("Alice")
        viewModel.onPlayerPhotoChange("content://photo/0")
        val previous = viewModel.gameState!!

        viewModel.rematch(previous)

        val newState = viewModel.gameState!!
        assertTrue(newState !== previous)
        assertEquals(GamePhase.WORD_HANDOFF, newState.phase)
        assertTrue(viewModel.announcementPending)
        assertEquals("Alice", newState.players[0].name)
        assertEquals("content://photo/0", newState.players[0].photoUri)
        assertEquals("Joueur 2", newState.players[1].name)
        assertNull(newState.players[1].photoUri)
        assertEquals(
            newState,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun editGameSyncsRegistrationNamesBackToSetup() {
        viewModel.startGame()
        viewModel.onAnnouncementConfirmed()
        viewModel.onRegistrationNameChange("Alice")

        viewModel.editGame()

        assertNull(viewModel.gameState)
        assertFalse(viewModel.announcementPending)
        assertEquals("Alice", viewModel.setupUiState.playerNames[0])
        assertNull(savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY))
        assertEquals(
            false,
            savedStateHandle.get<Boolean>(UndercoverViewModel.ANNOUNCEMENT_PENDING_KEY)
        )
    }

    @Test
    fun fullRegistrationFlowReachesClueWithNamesAndPhotos() {
        viewModel.startGame()
        assertTrue(viewModel.announcementPending)
        viewModel.onAnnouncementConfirmed()
        var state = viewModel.gameState!!
        val total = state.players.size

        for (index in 0 until total) {
            assertEquals(GamePhase.WORD_HANDOFF, state.phase)
            assertEquals(index, state.activePlayerId)
            viewModel.onRegistrationNameChange("P$index")
            viewModel.onPlayerPhotoChange("content://photo/$index")
            state = viewModel.gameState!!
            assertNull(registrationNameError(state))

            viewModel.onRevealWord(state)
            state = viewModel.gameState!!
            assertEquals(GamePhase.WORD_REVEAL, state.phase)

            viewModel.onWordHidden(state)
            state = viewModel.gameState!!
        }

        // Sans Déesse en jeu (configuration par défaut), les indices suivent.
        assertEquals(GamePhase.CLUE, state.phase)
        assertFalse(viewModel.announcementPending)
        state.players.forEachIndexed { index, player ->
            assertEquals("P$index", player.name)
            assertEquals("content://photo/$index", player.photoUri)
        }
        assertEquals(
            state,
            savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY)
        )
    }

    @Test
    fun roleDistributionTextMatchesAnnouncementFormat() {
        val players = listOf(
            Player(id = 0, name = "A", word = "mot", isUndercover = true),
            Player(id = 1, name = "B", word = "???", isUndercover = false, isWhite = true),
            Player(id = 2, name = "C", word = "mot", isUndercover = false),
            Player(id = 3, name = "D", word = "mot", isUndercover = false),
            Player(id = 4, name = "E", word = "mot", isUndercover = false),
            Player(id = 5, name = "F", word = "mot", isUndercover = false)
        )

        assertEquals(
            "6 joueurs : 1 Undercover, 1 Mister White, 4 civils",
            roleDistributionText(players)
        )
    }

    @Test
    fun roleDistributionTextPluralizesAndOmitsEmptyCamps() {
        val twoEach = listOf(
            Player(id = 0, name = "A", word = "mot", isUndercover = true),
            Player(id = 1, name = "B", word = "mot", isUndercover = true),
            Player(id = 2, name = "C", word = "???", isUndercover = false, isWhite = true),
            Player(id = 3, name = "D", word = "???", isUndercover = false, isWhite = true),
            Player(id = 4, name = "E", word = "mot", isUndercover = false),
            Player(id = 5, name = "F", word = "mot", isUndercover = false)
        )
        assertEquals(
            "6 joueurs : 2 Undercovers, 2 Mister Whites, 2 civils",
            roleDistributionText(twoEach)
        )

        val noWhite = listOf(
            Player(id = 0, name = "A", word = "mot", isUndercover = true),
            Player(id = 1, name = "B", word = "mot", isUndercover = false),
            Player(id = 2, name = "C", word = "mot", isUndercover = false),
            Player(id = 3, name = "D", word = "mot", isUndercover = false)
        )
        assertEquals("4 joueurs : 1 Undercover, 3 civils", roleDistributionText(noWhite))

        val singleCivil = listOf(
            Player(id = 0, name = "A", word = "mot", isUndercover = true),
            Player(id = 1, name = "B", word = "mot", isUndercover = true),
            Player(id = 2, name = "C", word = "mot", isUndercover = false)
        )
        assertEquals("3 joueurs : 2 Undercovers, 1 civil", roleDistributionText(singleCivil))
    }

    private fun advanceToClue(): GameState {
        var state = viewModel.gameState!!
        while (state.phase != GamePhase.CLUE) {
            when (state.phase) {
                GamePhase.WORD_HANDOFF -> viewModel.onRevealWord(state)
                GamePhase.WORD_REVEAL -> viewModel.onWordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> viewModel.onGoddessAnnounced(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }
        return state
    }
}

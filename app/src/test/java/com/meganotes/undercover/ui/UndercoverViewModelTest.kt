package com.meganotes.undercover.ui

import androidx.lifecycle.SavedStateHandle
import com.meganotes.undercover.game.GamePhase
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.UndercoverGameEngine
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun savedStateIsRestored() {
        viewModel.onPlayerNameChange(0, "Alice")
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
    fun whiteCountIsCappedAtOne() {
        viewModel.onWhiteCountChange(5)

        assertEquals(1, viewModel.setupUiState.whiteCount)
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
            whiteCount = 3
        )

        val restored = UndercoverViewModel(
            savedStateHandle,
            UndercoverGameEngine(Random(1))
        )

        assertEquals(1, restored.setupUiState.whiteCount)
        assertEquals(1, restored.setupUiState.undercoverCount)
    }

    @Test
    fun longPlayerNameIsTruncated() {
        viewModel.onPlayerNameChange(0, "A".repeat(100))

        assertEquals(
            UndercoverGameEngine.MAX_PLAYER_NAME_LENGTH,
            viewModel.setupUiState.playerNames.first().length
        )
    }

    @Test
    fun editGameClearsSavedGame() {
        viewModel.startGame()

        viewModel.editGame()

        assertNull(viewModel.gameState)
        assertNull(savedStateHandle.get<GameState>(UndercoverViewModel.GAME_STATE_KEY))
    }

    private fun advanceToClue(): GameState {
        var state = viewModel.gameState!!
        while (state.phase != GamePhase.CLUE) {
            when (state.phase) {
                GamePhase.WORD_HANDOFF -> viewModel.onRevealWord(state)
                GamePhase.WORD_REVEAL -> viewModel.onWordHidden(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
            state = viewModel.gameState!!
        }
        return state
    }
}

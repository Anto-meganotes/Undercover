package com.meganotes.undercover.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.meganotes.undercover.data.WordRepository
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.UndercoverGameEngine

data class SetupUiState(
    val playerNames: List<String> = List(4) { "Joueur ${it + 1}" },
    val selectedThemeIds: Set<String> = WordRepository.themes.map { it.id }.toSet(),
    val errorMessage: String? = null
)

class UndercoverViewModel : ViewModel() {
    private val engine = UndercoverGameEngine()

    var setupUiState: SetupUiState by mutableStateOf(SetupUiState())
        private set

    var gameState: GameState? by mutableStateOf<GameState?>(null)
        private set

    fun onPlayerNameChange(index: Int, name: String) {
        setupUiState = setupUiState.copy(
            playerNames = setupUiState.playerNames.mapIndexed { playerIndex, currentName ->
                if (playerIndex == index) name else currentName
            },
            errorMessage = null
        )
    }

    fun addPlayer() {
        if (setupUiState.playerNames.size < UndercoverGameEngine.MAX_PLAYERS) {
            setupUiState = setupUiState.copy(
                playerNames = setupUiState.playerNames + "Joueur ${setupUiState.playerNames.size + 1}",
                errorMessage = null
            )
        }
    }

    fun removePlayer() {
        if (setupUiState.playerNames.size > UndercoverGameEngine.MIN_PLAYERS) {
            setupUiState = setupUiState.copy(
                playerNames = setupUiState.playerNames.dropLast(1),
                errorMessage = null
            )
        }
    }

    fun toggleTheme(themeId: String) {
        val selectedThemes = setupUiState.selectedThemeIds.toMutableSet()
        if (!selectedThemes.add(themeId)) {
            selectedThemes.remove(themeId)
        }
        setupUiState = setupUiState.copy(
            selectedThemeIds = selectedThemes,
            errorMessage = null
        )
    }

    fun selectAllThemes() {
        setupUiState = setupUiState.copy(
            selectedThemeIds = WordRepository.themes.map { it.id }.toSet(),
            errorMessage = null
        )
    }

    fun clearThemes() {
        setupUiState = setupUiState.copy(
            selectedThemeIds = emptySet(),
            errorMessage = null
        )
    }

    fun startGame() {
        val names = setupUiState.playerNames.map { it.trim() }
        val themes = WordRepository.themes.filter { it.id in setupUiState.selectedThemeIds }
        try {
            gameState = engine.start(names, themes)
            setupUiState = setupUiState.copy(
                playerNames = names,
                errorMessage = null
            )
        } catch (error: IllegalArgumentException) {
            setupUiState = setupUiState.copy(errorMessage = error.message)
        }
    }

    fun editGame() {
        gameState = null
        setupUiState = setupUiState.copy(errorMessage = null)
    }

    fun onRevealWord() = updateGame { engine.revealWord(it) }

    fun onWordHidden() = updateGame { engine.wordHidden(it) }

    fun onClueSubmitted() = updateGame { engine.clueSubmitted(it) }

    fun onVotingStarted() = updateGame { engine.votingStarted(it) }

    fun onVote(suspectId: Int) = updateGame { engine.vote(it, suspectId) }

    fun onNextRound() = updateGame { engine.nextRound(it) }

    fun onFinalGuessStarted() = updateGame { engine.finalGuessStarted(it) }

    fun onFinalGuess(guess: String) = updateGame { engine.submitFinalGuess(it, guess) }

    private fun updateGame(transform: (GameState) -> GameState) {
        gameState = gameState?.let(transform)
    }
}

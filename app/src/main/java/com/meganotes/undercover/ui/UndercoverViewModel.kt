package com.meganotes.undercover.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.meganotes.undercover.data.WordRepository
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.STATE_SERIAL_VERSION
import com.meganotes.undercover.game.UndercoverGameEngine
import java.io.Serializable

data class SetupUiState(
    val playerNames: List<String> = List(4) { "Joueur ${it + 1}" },
    val selectedThemeIds: Set<String> = WordRepository.themes.map { it.id }.toSet(),
    val undercoverCount: Int = UndercoverGameEngine.DEFAULT_UNDERCOVER_COUNT,
    val whiteCount: Int = UndercoverGameEngine.DEFAULT_WHITE_COUNT,
    val goddessCount: Int = UndercoverGameEngine.DEFAULT_GODDESS_COUNT,
    val loversCount: Int = UndercoverGameEngine.DEFAULT_LOVERS_COUNT,
    val memeCount: Int = UndercoverGameEngine.DEFAULT_MEME_COUNT,
    val vengeuseCount: Int = UndercoverGameEngine.DEFAULT_VENGEANCE_COUNT,
    val duelistsCount: Int = UndercoverGameEngine.DEFAULT_DUELISTS_COUNT,
    val ghostCount: Int = UndercoverGameEngine.DEFAULT_GHOST_COUNT,
    val errorMessage: String? = null
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = STATE_SERIAL_VERSION
    }
}

class UndercoverViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private var engine = UndercoverGameEngine()

    /** Horloge injectable (tests) pour la fenêtre anti double action. */
    internal var nowMs: () -> Long = { System.currentTimeMillis() }

    /** Horodatage de la dernière soumission d'indice acceptée (anti double-clic). */
    private var lastClueSubmittedAtMs: Long? = null

    internal constructor(
        savedStateHandle: SavedStateHandle,
        engine: UndercoverGameEngine
    ) : this(savedStateHandle) {
        this.engine = engine
    }

    var setupUiState: SetupUiState by mutableStateOf(restoreSetupState())
        private set

    var gameState: GameState? by mutableStateOf(restoreGameState())
        private set

    fun onPlayerNameChange(index: Int, name: String) {
        updateSetup { current ->
            current.copy(
                playerNames = current.playerNames.mapIndexed { playerIndex, currentName ->
                    if (playerIndex == index) {
                        name.take(UndercoverGameEngine.MAX_PLAYER_NAME_LENGTH)
                    } else {
                        currentName
                    }
                },
                errorMessage = null
            )
        }
    }

    fun addPlayer() {
        updateSetup { current ->
            if (current.playerNames.size < UndercoverGameEngine.MAX_PLAYERS) {
                current.copy(
                    playerNames = current.playerNames + "Joueur ${current.playerNames.size + 1}",
                    errorMessage = null
                )
            } else {
                current
            }
        }
    }

    fun removePlayer() {
        updateSetup { current ->
            if (current.playerNames.size > UndercoverGameEngine.MIN_PLAYERS) {
                current.copy(
                    playerNames = current.playerNames.dropLast(1),
                    errorMessage = null
                ).withClampedRoles()
            } else {
                current
            }
        }
    }

    fun onUndercoverCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                undercoverCount = count.coerceIn(1, maxSpecialRoles(current.playerNames.size)),
                errorMessage = null
            ).withClampedRoles()
        }
    }

    fun onWhiteCountChange(count: Int) {
        updateSetup { current ->
            val maxWhite =
                (maxSpecialRoles(current.playerNames.size) - current.undercoverCount).coerceAtLeast(0)
            current.copy(
                whiteCount = count.coerceIn(0, maxWhite),
                errorMessage = null
            )
        }
    }

    fun onGoddessCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                goddessCount = count.coerceIn(0, 1),
                errorMessage = null
            )
        }
    }

    fun onLoversCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                loversCount = count.coerceIn(0, maxLoversCount(current.playerNames.size)),
                errorMessage = null
            )
        }
    }

    fun onMemeCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                memeCount = count.coerceIn(0, 1),
                errorMessage = null
            )
        }
    }

    fun onVengeuseCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                vengeuseCount = count.coerceIn(0, maxVengeuseCount(current.playerNames.size)),
                errorMessage = null
            )
        }
    }

    fun onDuelistsCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                duelistsCount = count.coerceIn(0, maxDuelistsCount(current.playerNames.size)),
                errorMessage = null
            )
        }
    }

    fun onGhostCountChange(count: Int) {
        updateSetup { current ->
            current.copy(
                ghostCount = count.coerceIn(0, 1),
                errorMessage = null
            )
        }
    }

    fun toggleTheme(themeId: String) {
        updateSetup { current ->
            val selectedThemes = current.selectedThemeIds.toMutableSet()
            if (!selectedThemes.add(themeId)) {
                selectedThemes.remove(themeId)
            }
            current.copy(
                selectedThemeIds = selectedThemes,
                errorMessage = null
            )
        }
    }

    fun selectAllThemes() {
        updateSetup { current ->
            current.copy(
                selectedThemeIds = WordRepository.themes.map { it.id }.toSet(),
                errorMessage = null
            )
        }
    }

    fun clearThemes() {
        updateSetup { current ->
            current.copy(
                selectedThemeIds = emptySet(),
                errorMessage = null
            )
        }
    }

    fun startGame() {
        startNewGame(previousState = null)
    }

    fun rematch(expectedState: GameState) {
        if (gameState !== expectedState) return
        startNewGame(previousState = expectedState)
    }

    fun editGame() {
        gameState = null
        savedStateHandle.remove<GameState>(GAME_STATE_KEY)
        updateSetup { current -> current.copy(errorMessage = null) }
    }

    fun onRevealWord(expectedState: GameState) =
        updateGame(expectedState) { engine.revealWord(it) }

    fun onWordHidden(expectedState: GameState) =
        updateGame(expectedState) { engine.wordHidden(it) }

    fun onGoddessAnnounced(expectedState: GameState) =
        updateGame(expectedState) { engine.goddessAnnounced(it) }

    fun onClueSubmitted(expectedState: GameState) {
        // Anti double-clic : clueSubmitted est la seule transition pouvant
        // réussir sans changer de phase (rotation CLUE -> CLUE). Rejouée sur
        // l'état avancé dans la fenêtre de double action, elle ferait sauter
        // l'indice d'un joueur — le moteur, pur, ne peut pas distinguer ce
        // cas d'une soumission légitime. Une action reçue dans la fenêtre
        // suivant une action acceptée est ignorée ; passée la fenêtre, elle
        // redevient acceptée (l'horloge est injectable pour les tests).
        if (gameState !== expectedState) return
        val now = nowMs()
        val last = lastClueSubmittedAtMs
        if (last != null && now - last < DOUBLE_ACTION_WINDOW_MS) return
        lastClueSubmittedAtMs = now
        updateGame(expectedState) { engine.clueSubmitted(it) }
    }

    fun onVotingStarted(expectedState: GameState) =
        updateGame(expectedState) { engine.votingStarted(it) }

    fun onVote(expectedState: GameState, suspectId: Int) =
        updateGame(expectedState) { engine.vote(it, suspectId) }

    fun onGoddessVerdictStarted(expectedState: GameState) =
        updateGame(expectedState) { engine.goddessVerdictStarted(it) }

    fun onGoddessCondemn(expectedState: GameState, suspectId: Int) =
        updateGame(expectedState) { engine.goddessCondemn(it, suspectId) }

    fun onAvengerVengeance(expectedState: GameState, victimId: Int) =
        updateGame(expectedState) { engine.avengerVengeance(it, victimId) }

    fun onNextRound(expectedState: GameState) =
        updateGame(expectedState) { engine.nextRound(it) }

    fun onFinalGuessStarted(expectedState: GameState) =
        updateGame(expectedState) { engine.finalGuessStarted(it) }

    fun onFinalGuess(expectedState: GameState, guess: String) =
        updateGame(expectedState) { engine.submitFinalGuess(it, guess) }

    fun onAppBackgrounded() {
        val current = gameState ?: return
        updateGame(current) { engine.concealPrivateScreen(it) }
    }

    private fun startNewGame(previousState: GameState?) {
        val names = setupUiState.playerNames.map { it.trim() }
        val themes = WordRepository.themes.filter { it.id in setupUiState.selectedThemeIds }
        try {
            val newGame = engine.start(
                names,
                themes,
                previousState,
                undercoverCount = setupUiState.undercoverCount,
                whiteCount = setupUiState.whiteCount,
                goddessCount = setupUiState.goddessCount,
                loversCount = setupUiState.loversCount,
                memeCount = setupUiState.memeCount,
                vengeanceCount = setupUiState.vengeuseCount,
                duelistsCount = setupUiState.duelistsCount,
                ghostCount = setupUiState.ghostCount
            )
            gameState = newGame
            savedStateHandle[GAME_STATE_KEY] = newGame
            updateSetup { current ->
                current.copy(
                    playerNames = names,
                    errorMessage = null
                )
            }
        } catch (error: IllegalArgumentException) {
            updateSetup { current -> current.copy(errorMessage = error.message) }
        }
    }

    private fun maxSpecialRoles(playerCount: Int): Int =
        (playerCount - 1).coerceAtLeast(1)

    /** Les Amoureux exigent au moins 5 joueurs : 0 ou 1 selon l'effectif. */
    private fun maxLoversCount(playerCount: Int): Int =
        if (playerCount >= UndercoverGameEngine.MIN_PLAYERS_FOR_LOVERS) 1 else 0

    /** La Vengeuse exige au moins 5 joueurs : 0 ou 1 selon l'effectif. */
    private fun maxVengeuseCount(playerCount: Int): Int =
        if (playerCount >= UndercoverGameEngine.MIN_PLAYERS_FOR_VENGEANCE) 1 else 0

    /** Les Duelistes exigent au moins 5 joueurs : 0 ou 1 selon l'effectif. */
    private fun maxDuelistsCount(playerCount: Int): Int =
        if (playerCount >= UndercoverGameEngine.MIN_PLAYERS_FOR_DUELISTS) 1 else 0

    /**
     * Restaure l'état de configuration, ou l'invalide explicitement s'il est
     * illisible (typiquement une sauvegarde v1.1 au schéma incompatible) : dans
     * ce cas la clé est supprimée et l'état par défaut est utilisé au lieu de
     * faire planter l'app. L'échec de désérialisation peut remonter directement
     * (InvalidClassException) ou enveloppé (BadParcelableException sur Android,
     * une RuntimeException) : d'où un catch large sur Exception.
     */
    private fun restoreSetupState(): SetupUiState =
        try {
            val saved = savedStateHandle.get<SetupUiState>(SETUP_STATE_KEY)
            if (saved == null) {
                SetupUiState()
            } else {
                val clamped = saved.withClampedRoles()
                if (clamped !== saved) {
                    // Réécrit l'état borné pour garder la sauvegarde synchronisée.
                    savedStateHandle[SETUP_STATE_KEY] = clamped
                }
                clamped
            }
        } catch (error: Exception) {
            savedStateHandle.remove<Any?>(SETUP_STATE_KEY)
            SetupUiState()
        }

    /**
     * Restaure la partie en cours, ou l'invalide explicitement si la sauvegarde
     * est illisible (schéma v1.1 incompatible, échec de désérialisation direct
     * ou enveloppé dans une BadParcelableException sur Android) : la clé est
     * supprimée et l'écran de configuration est affiché au lieu de planter.
     */
    private fun restoreGameState(): GameState? =
        try {
            savedStateHandle.get<GameState>(GAME_STATE_KEY)
        } catch (error: Exception) {
            savedStateHandle.remove<Any?>(GAME_STATE_KEY)
            null
        }

    private fun SetupUiState.withClampedRoles(): SetupUiState {
        val maxRoles = maxSpecialRoles(playerNames.size)
        val clampedUndercover = undercoverCount.coerceIn(1, maxRoles)
        val clampedWhite = whiteCount.coerceIn(0, maxRoles - clampedUndercover)
        val clampedGoddess = goddessCount.coerceIn(0, 1)
        val clampedLovers = loversCount.coerceIn(0, maxLoversCount(playerNames.size))
        val clampedMeme = memeCount.coerceIn(0, 1)
        val clampedVengeuse = vengeuseCount.coerceIn(0, maxVengeuseCount(playerNames.size))
        val clampedDuelists = duelistsCount.coerceIn(0, maxDuelistsCount(playerNames.size))
        val clampedGhost = ghostCount.coerceIn(0, 1)
        return if (clampedUndercover == undercoverCount &&
            clampedWhite == whiteCount &&
            clampedGoddess == goddessCount &&
            clampedLovers == loversCount &&
            clampedMeme == memeCount &&
            clampedVengeuse == vengeuseCount &&
            clampedDuelists == duelistsCount &&
            clampedGhost == ghostCount
        ) {
            this
        } else {
            copy(
                undercoverCount = clampedUndercover,
                whiteCount = clampedWhite,
                goddessCount = clampedGoddess,
                loversCount = clampedLovers,
                memeCount = clampedMeme,
                vengeuseCount = clampedVengeuse,
                duelistsCount = clampedDuelists,
                ghostCount = clampedGhost
            )
        }
    }

    private fun updateSetup(transform: (SetupUiState) -> SetupUiState) {
        val current = setupUiState
        val updated = transform(current)
        if (updated !== current) {
            setupUiState = updated
            savedStateHandle[SETUP_STATE_KEY] = updated
        }
    }

    private fun updateGame(
        expectedState: GameState,
        transform: (GameState) -> GameState
    ) {
        val current = gameState
        if (current !== expectedState) return
        val updated = transform(current)
        if (updated !== current) {
            gameState = updated
            savedStateHandle[GAME_STATE_KEY] = updated
        }
    }

    companion object {
        internal const val GAME_STATE_KEY = "undercover_game_state"
        internal const val SETUP_STATE_KEY = "undercover_setup_state"

        /** Fenêtre anti double action, supérieure au double-tap système (300 ms). */
        internal const val DOUBLE_ACTION_WINDOW_MS = 500L
    }
}

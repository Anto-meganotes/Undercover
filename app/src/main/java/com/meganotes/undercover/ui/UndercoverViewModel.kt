package com.meganotes.undercover.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.meganotes.undercover.data.WordRepository
import com.meganotes.undercover.game.GamePhase
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.Player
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

    /**
     * Tant que l'annonce de début de partie n'a pas été confirmée, l'UI
     * affiche l'écran d'annonce (effectif et répartition des rôles) au lieu
     * du jeu. Persisté pour reprendre sur le bon écran après une mort du
     * processus ; posé à chaque création de partie (y compris revanche).
     */
    var announcementPending: Boolean by mutableStateOf(restoreAnnouncementPending())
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

    /** Clôt l'écran d'annonce de début de partie et ouvre les inscriptions. */
    fun onAnnouncementConfirmed() {
        updateAnnouncementPending(false)
    }

    /**
     * Inscription individuelle (phase WORD_HANDOFF uniquement) : le joueur
     * actif saisit son pseudo. La saisie brute est conservée dans l'état,
     * persistée à chaque frappe comme les noms de l'écran de configuration ;
     * la validation (registrationNameError) conditionne la révélation et le
     * nom est nettoyé (trim) au moment de la révélation (onRevealWord).
     */
    fun onRegistrationNameChange(name: String) {
        val current = gameState ?: return
        if (current.phase != GamePhase.WORD_HANDOFF) return
        val activeId = current.activePlayerId
        val truncated = name.take(UndercoverGameEngine.MAX_PLAYER_NAME_LENGTH)
        updateGame(current) { state ->
            state.copy(
                players = state.players.map { player ->
                    if (player.id == activeId) player.copy(name = truncated) else player
                }
            )
        }
    }

    /**
     * Photo de profil du joueur actif pendant son inscription : seule l'URI
     * (fichier du stockage privé de l'app) est persistée, jamais le bitmap.
     * null retire la photo. Hors phase WORD_HANDOFF, l'action est ignorée.
     */
    fun onPlayerPhotoChange(photoUri: String?) {
        val current = gameState ?: return
        if (current.phase != GamePhase.WORD_HANDOFF) return
        val activeId = current.activePlayerId
        updateGame(current) { state ->
            state.copy(
                players = state.players.map { player ->
                    if (player.id == activeId) player.copy(photoUri = photoUri) else player
                }
            )
        }
    }

    fun rematch(expectedState: GameState) {
        if (gameState !== expectedState) return
        startNewGame(previousState = expectedState)
    }

    fun editGame() {
        val current = gameState
        gameState = null
        savedStateHandle.remove<GameState>(GAME_STATE_KEY)
        updateAnnouncementPending(false)
        updateSetup { setup ->
            // Les pseudos saisis pendant l'inscription vivent dans la partie :
            // on les reporte dans l'écran de configuration pour honorer
            // « les noms et les thèmes seront conservés ».
            val names = current?.players?.map { it.name }
            if (names == null) {
                setup.copy(errorMessage = null)
            } else {
                setup.copy(playerNames = names, errorMessage = null)
            }
        }
    }

    fun onRevealWord(expectedState: GameState) {
        // Garde-fou côté ViewModel en plus du bouton désactivé dans l'UI :
        // tant que le pseudo du joueur actif est invalide (vide ou déjà
        // porté), la révélation n'a pas lieu. Le nom est nettoyé (trim) à
        // la révélation. Hors WORD_HANDOFF, registrationNameError est null
        // et le moteur reste seul juge (transitions idempotentes).
        if (registrationNameError(expectedState) != null) return
        val activeId = expectedState.activePlayerId
        updateGame(expectedState) { state ->
            val cleaned = state.copy(
                players = state.players.map { player ->
                    if (player.id == activeId) player.copy(name = player.name.trim()) else player
                }
            )
            engine.revealWord(cleaned)
        }
    }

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
        // En revanche, les pseudos saisis pendant l'inscription vivent dans
        // la partie (gameState) et non dans l'écran de configuration : on
        // repart des noms de la partie précédente. Les photos de profil sont
        // reportées sur les nouveaux joueurs (mêmes identifiants, le moteur
        // ne les connaît pas).
        val names = previousState?.players?.map { it.name }
            ?: setupUiState.playerNames.map { it.trim() }
        val themes = WordRepository.themes.filter { it.id in setupUiState.selectedThemeIds }
        try {
            val started = engine.start(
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
            val newGame = if (previousState == null) {
                started
            } else {
                // Lookup tolérant : en revanche l'effectif est identique,
                // mais on ne présume pas de l'invariant pour le report.
                started.copy(
                    players = started.players.map { player ->
                        player.copy(
                            photoUri = previousState.players
                                .firstOrNull { it.id == player.id }
                                ?.photoUri
                        )
                    }
                )
            }
            gameState = newGame
            savedStateHandle[GAME_STATE_KEY] = newGame
            updateAnnouncementPending(true)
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

    private fun updateAnnouncementPending(pending: Boolean) {
        announcementPending = pending
        savedStateHandle[ANNOUNCEMENT_PENDING_KEY] = pending
    }

    /** Même politique d'invalidation explicite que les autres clés. */
    private fun restoreAnnouncementPending(): Boolean =
        try {
            val pending = savedStateHandle.get<Boolean>(ANNOUNCEMENT_PENDING_KEY) ?: false
            // Cohérence : sans partie restaurée (sauvegarde invalidée ou
            // aucune partie), l'annonce ne doit pas rester pendante. Lu après
            // l'initialisation de gameState (ordre de déclaration des
            // propriétés de la classe).
            if (pending && gameState == null) {
                savedStateHandle.remove<Any?>(ANNOUNCEMENT_PENDING_KEY)
                false
            } else {
                pending
            }
        } catch (error: Exception) {
            savedStateHandle.remove<Any?>(ANNOUNCEMENT_PENDING_KEY)
            false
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
        internal const val ANNOUNCEMENT_PENDING_KEY = "undercover_announcement_pending"

        /** Fenêtre anti double action, supérieure au double-tap système (300 ms). */
        internal const val DOUBLE_ACTION_WINDOW_MS = 500L
    }
}

/**
 * Erreur de validation du pseudo saisi pendant l'inscription individuelle
 * (phase WORD_HANDOFF) : null quand le joueur actif peut révéler son mot.
 * Hors inscription, null (aucune contrainte). La comparaison ignore la
 * casse et les espaces extrêmes, comme le moteur à la création de partie.
 */
internal fun registrationNameError(state: GameState): String? {
    if (state.phase != GamePhase.WORD_HANDOFF) return null
    val active = state.activePlayer
    val name = active.name.trim()
    if (name.isEmpty()) return "Saisis ton pseudo pour continuer."
    val taken = state.players.any { player ->
        player.id != active.id && player.name.trim().lowercase() == name.lowercase()
    }
    if (taken) return "Ce pseudo est déjà porté par un autre joueur."
    return null
}

/**
 * Récapitulatif public de la répartition des rôles pour l'écran d'annonce
 * (ex. « 6 joueurs : 1 Undercover, 1 Mister White, 4 civils »). Seuls les
 * camps sont annoncés : les rôles secrets (Déesse, Amoureux…) ne sont
 * révélés qu'au moment prévu par les règles. Les camps à zéro sont omis.
 */
internal fun roleDistributionText(players: List<Player>): String {
    val undercovers = players.count { it.isUndercover }
    val whites = players.count { it.isWhite }
    val civilians = players.size - undercovers - whites
    val parts = buildList {
        if (undercovers > 0) {
            add("$undercovers Undercover${if (undercovers > 1) "s" else ""}")
        }
        if (whites > 0) {
            add("$whites Mister White${if (whites > 1) "s" else ""}")
        }
        add("$civilians civil${if (civilians > 1) "s" else ""}")
    }
    return "${players.size} joueurs : ${parts.joinToString(", ")}"
}

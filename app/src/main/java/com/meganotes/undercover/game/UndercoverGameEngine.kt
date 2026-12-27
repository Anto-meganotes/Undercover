package com.meganotes.undercover.game

import kotlin.random.Random

class UndercoverGameEngine(
    private val random: Random = Random.Default
) {
    fun start(
        playerNames: List<String>,
        themes: List<WordTheme>,
        previousState: GameState? = null
    ): GameState {
        val names = playerNames.map { it.trim() }
        require(names.size in MIN_PLAYERS..MAX_PLAYERS) {
            "La partie doit réunir entre $MIN_PLAYERS et $MAX_PLAYERS joueurs."
        }
        require(names.all { it.isNotEmpty() }) {
            "Donne un nom à chaque joueur."
        }
        require(names.all { it.length <= MAX_PLAYER_NAME_LENGTH }) {
            "Les noms sont limités à $MAX_PLAYER_NAME_LENGTH caractères."
        }
        require(names.map { it.lowercase() }.distinct().size == names.size) {
            "Chaque joueur doit avoir un nom différent."
        }
        require(themes.isNotEmpty()) {
            "Sélectionne au moins un thème."
        }

        val pairs = themes.flatMap { it.pairs }
        val civilianWords = pairs.map { it.civilian }.distinct()
        require(civilianWords.size >= FINAL_OPTIONS_COUNT) {
            "Les thèmes sélectionnés ne contiennent pas assez de mots différents."
        }

        val themedPairs = themes.flatMap { theme ->
            theme.pairs.map { theme.name to it }
        }
        val pairChoices = previousState?.let { previous ->
            themedPairs.filterNot { it.second == previous.pair }
        } ?: themedPairs
        val selectedPair = if (pairChoices.isEmpty()) {
            themedPairs.random(random)
        } else {
            pairChoices.random(random)
        }
        val pair = selectedPair.second
        val distractors = civilianWords
            .filterNot { it == pair.civilian }
            .shuffled(random)
            .take(FINAL_OPTIONS_COUNT - 1)
        val finalOptions = (listOf(pair.civilian) + distractors).shuffled(random)
        val previousUndercoverName = previousState?.players
            ?.singleOrNull { it.isUndercover }
            ?.name
        val undercoverCandidates = names.indices.filter { index ->
            previousUndercoverName == null || names[index] != previousUndercoverName
        }
        val undercoverId = if (undercoverCandidates.isEmpty()) {
            random.nextInt(names.size)
        } else {
            undercoverCandidates[random.nextInt(undercoverCandidates.size)]
        }
        val players = names.mapIndexed { index, name ->
            val isUndercover = index == undercoverId
            Player(
                id = index,
                name = name,
                word = if (isUndercover) pair.undercover else pair.civilian,
                isUndercover = isUndercover
            )
        }

        return GameState(
            phase = GamePhase.WORD_HANDOFF,
            players = players,
            pair = pair,
            activePlayerId = players.first().id,
            finalOptions = finalOptions,
            themeName = selectedPair.first
        )
    }

    fun concealPrivateScreen(state: GameState): GameState = when (state.phase) {
        GamePhase.WORD_REVEAL -> state.copy(phase = GamePhase.WORD_HANDOFF)
        GamePhase.VOTE -> state.copy(phase = GamePhase.VOTE_HANDOFF)
        GamePhase.FINAL_GUESS -> state.copy(phase = GamePhase.FINAL_HANDOFF)
        else -> state
    }

    fun revealWord(state: GameState): GameState {
        requirePhase(state, GamePhase.WORD_HANDOFF)
        return state.copy(phase = GamePhase.WORD_REVEAL)
    }

    fun wordHidden(state: GameState): GameState {
        requirePhase(state, GamePhase.WORD_REVEAL)
        val nextPlayerId = nextActivePlayerId(state.players, state.activePlayerId)
        return if (nextPlayerId == null) {
            state.copy(
                phase = GamePhase.CLUE,
                activePlayerId = firstActivePlayerId(state.players)
            )
        } else {
            state.copy(
                phase = GamePhase.WORD_HANDOFF,
                activePlayerId = nextPlayerId
            )
        }
    }

    fun clueSubmitted(state: GameState): GameState {
        requirePhase(state, GamePhase.CLUE)
        val nextPlayerId = nextActivePlayerId(state.players, state.activePlayerId)
        return if (nextPlayerId == null) {
            state.copy(
                phase = GamePhase.VOTE_HANDOFF,
                activePlayerId = firstActivePlayerId(state.players)
            )
        } else {
            state.copy(activePlayerId = nextPlayerId)
        }
    }

    fun votingStarted(state: GameState): GameState {
        requirePhase(state, GamePhase.VOTE_HANDOFF)
        return state.copy(phase = GamePhase.VOTE)
    }

    fun vote(state: GameState, suspectId: Int): GameState {
        requirePhase(state, GamePhase.VOTE)
        require(suspectId != state.activePlayerId) {
            "Tu ne peux pas voter pour toi."
        }
        require(state.activePlayers.any { it.id == suspectId }) {
            "Ce joueur ne participe plus à la partie."
        }

        val votes = state.votes + (state.activePlayerId to suspectId)
        val nextPlayerId = nextActivePlayerId(state.players, state.activePlayerId)
        return if (nextPlayerId == null) {
            resolveVotes(state.copy(votes = votes))
        } else {
            state.copy(
                phase = GamePhase.VOTE_HANDOFF,
                activePlayerId = nextPlayerId,
                votes = votes
            )
        }
    }

    fun nextRound(state: GameState): GameState {
        requirePhase(state, GamePhase.ROUND_RESULT)
        return state.copy(
            phase = GamePhase.CLUE,
            activePlayerId = firstActivePlayerId(state.players),
            round = state.round + 1,
            votes = emptyMap(),
            eliminatedPlayerId = null,
            voteTie = false
        )
    }

    fun finalGuessStarted(state: GameState): GameState {
        requirePhase(state, GamePhase.FINAL_HANDOFF)
        return state.copy(phase = GamePhase.FINAL_GUESS)
    }

    fun submitFinalGuess(state: GameState, guess: String): GameState {
        requirePhase(state, GamePhase.FINAL_GUESS)
        require(guess in state.finalOptions) {
            "Ce mot ne fait pas partie des propositions."
        }
        val winner = if (guess == state.pair.civilian) {
            Winner.UNDERCOVER
        } else {
            Winner.CIVILIANS
        }
        return state.copy(
            phase = GamePhase.GAME_OVER,
            winner = winner,
            finalGuess = guess
        )
    }

    private fun resolveVotes(state: GameState): GameState {
        val counts = state.votes.values.groupingBy { it }.eachCount()
        val maxVotes = counts.values.maxOrNull()!!
        val leaders = counts.filterValues { it == maxVotes }.keys

        if (leaders.size > 1) {
            return state.copy(
                phase = GamePhase.ROUND_RESULT,
                activePlayerId = firstActivePlayerId(state.players),
                eliminatedPlayerId = null,
                voteTie = true
            )
        }

        val eliminatedId = leaders.single()
        val players = state.players.map { player ->
            if (player.id == eliminatedId) player.copy(eliminated = true) else player
        }
        val eliminatedPlayer = players.first { it.id == eliminatedId }

        if (eliminatedPlayer.isUndercover) {
            return state.copy(
                phase = GamePhase.FINAL_HANDOFF,
                players = players,
                activePlayerId = eliminatedId,
                eliminatedPlayerId = eliminatedId,
                voteTie = false
            )
        }

        val remainingCivilians = players.count { !it.eliminated && !it.isUndercover }
        val remainingUndercover = players.count { !it.eliminated && it.isUndercover }
        val result = state.copy(
            players = players,
            activePlayerId = firstActivePlayerId(players),
            eliminatedPlayerId = eliminatedId,
            voteTie = false
        )

        return if (remainingCivilians <= remainingUndercover) {
            result.copy(phase = GamePhase.GAME_OVER, winner = Winner.UNDERCOVER)
        } else {
            result.copy(phase = GamePhase.ROUND_RESULT)
        }
    }

    private fun nextActivePlayerId(players: List<Player>, currentId: Int): Int? {
        val activeIds = players.filterNot { it.eliminated }.map { it.id }
        val currentIndex = activeIds.indexOf(currentId)
        require(currentIndex >= 0) { "Le joueur actif ne participe plus à la partie." }
        return activeIds.getOrNull(currentIndex + 1)
    }

    private fun firstActivePlayerId(players: List<Player>): Int =
        players.first { !it.eliminated }.id

    private fun requirePhase(state: GameState, expected: GamePhase) {
        require(state.phase == expected) {
            "Action impossible pendant la phase ${state.phase}."
        }
    }

    companion object {
        const val MIN_PLAYERS = 3
        const val MAX_PLAYERS = 10
        const val MAX_PLAYER_NAME_LENGTH = 24
        const val FINAL_OPTIONS_COUNT = 4
    }
}

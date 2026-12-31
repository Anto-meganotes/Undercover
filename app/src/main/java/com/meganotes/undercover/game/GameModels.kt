package com.meganotes.undercover.game

import java.io.Serializable

data class WordPair(
    val civilian: String,
    val undercover: String
) : Serializable

data class WordTheme(
    val id: String,
    val name: String,
    val emoji: String,
    val pairs: List<WordPair>
) : Serializable

data class Player(
    val id: Int,
    val name: String,
    val word: String,
    val isUndercover: Boolean,
    val isWhite: Boolean = false,
    val eliminated: Boolean = false
) : Serializable

enum class GamePhase {
    WORD_HANDOFF,
    WORD_REVEAL,
    CLUE,
    VOTE_HANDOFF,
    VOTE,
    ROUND_RESULT,
    FINAL_HANDOFF,
    FINAL_GUESS,
    GAME_OVER
}

enum class Winner {
    CIVILIANS,
    UNDERCOVER,
    WHITE
}

data class GameState(
    val phase: GamePhase,
    val players: List<Player>,
    val pair: WordPair,
    val activePlayerId: Int,
    val finalOptions: List<String>,
    val themeName: String,
    val round: Int = 1,
    val votes: Map<Int, Int> = emptyMap(),
    val eliminatedPlayerId: Int? = null,
    val voteTie: Boolean = false,
    val winner: Winner? = null,
    val finalGuess: String? = null
) : Serializable {
    val activePlayer: Player
        get() = players.first { it.id == activePlayerId }

    val activePlayers: List<Player>
        get() = players.filterNot { it.eliminated }

    fun playerById(id: Int): Player = players.first { it.id == id }
}

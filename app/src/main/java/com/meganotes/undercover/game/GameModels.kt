package com.meganotes.undercover.game

import java.io.Serializable

/**
 * Version du schéma de sérialisation des états sauvegardés.
 * À incrémenter à chaque évolution incompatible : les flux écrits avec une
 * autre version sont rejetés à la désérialisation (InvalidClassException,
 * qui remonte au ViewModel directement ou enveloppé dans une
 * BadParcelableException sur Android) puis invalidés au lieu d'être lus
 * silencieusement.
 */
internal const val STATE_SERIAL_VERSION: Long = 11L

data class WordPair(
    val civilian: String,
    val undercover: String
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = STATE_SERIAL_VERSION
    }
}

data class WordTheme(
    val id: String,
    val name: String,
    val emoji: String,
    val pairs: List<WordPair>
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = STATE_SERIAL_VERSION
    }
}

data class Player(
    val id: Int,
    val name: String,
    val word: String,
    val isUndercover: Boolean,
    val isWhite: Boolean = false,
    val isGoddess: Boolean = false,
    val isLover: Boolean = false,
    /**
     * Mr. Meme : pendant la phase CLUE, ce joueur doit donner son indice
     * uniquement en gestes ou mimiques, sans parler. Contrainte d'honneur
     * que le moteur ne peut pas vérifier mécaniquement : elle est portée par
     * l'écran d'indice, qui adapte ses consignes quand le joueur actif est
     * Mr. Meme. Il conserve le mot et le camp de son rôle.
     */
    val isMeme: Boolean = false,
    /**
     * La Vengeuse : éliminée par le vote ou par le verdict de la Déesse,
     * elle désigne immédiatement un autre joueur, éliminé avec elle (phase
     * VENGEANCE). Pouvoir confié à l'un des joueurs, quel que soit son camp
     * (civil, Undercover ou Mister White) : elle conserve son mot et son
     * rôle. Sa vengeance est immédiate et prioritaire sur sa propre
     * dernière chance ; elle ne se déclenche pas lors d'une élimination en
     * chaîne (partenaire amoureux, victime d'une vengeance).
     */
    val isAvenger: Boolean = false,
    /**
     * Les Duelistes : deux joueurs tirés au sort qui s'affrontent, quel que
     * soit leur camp (civil, Undercover ou Mister White) — chacun conserve
     * son mot et son rôle. À chaque tour de vote où ils votent pour des
     * suspects différents, chacun gagne 1 point (GameState.duelPoints) ;
     * le premier à 3 points élimine son adversaire (voir scoreDuel et
     * resolveVotes dans le moteur). Chacun connaît l'identité de son
     * adversaire (GameState.duelOpponentOf).
     */
    val isDuelist: Boolean = false,
    /**
     * Le Fantôme : éliminé, ce joueur conserve son droit de vote — son
     * vote fantôme est compté dans les résultats (voir votingPlayerIds
     * dans le moteur). Pouvoir confié à l'un des joueurs, quel que soit
     * son camp (civil, Undercover ou Mister White) : il conserve son mot
     * et son rôle. Une fois éliminé, il ne donne plus d'indice et ne peut
     * plus être désigné par les votes.
     */
    val isGhost: Boolean = false,
    val eliminated: Boolean = false,
    /**
     * Photo de profil du joueur, stockée sous forme d'URI (jamais de bitmap)
     * dans le stockage privé de l'app : la chaîne est persistée telle quelle
     * dans GameState (SavedStateHandle) et survit à la mort du processus.
     * Renseignée lors de l'inscription individuelle (phase WORD_HANDOFF),
     * null tant que le joueur n'a pas choisi de photo. L'URI pointe vers un
     * fichier privé via le FileProvider de l'app (voir ProfilePhotoStore) ;
     * l'avatar affiche une initiale générique quand elle est null ou
     * illisible. Le moteur ne la lit jamais : elle est portée par l'UI.
     */
    val photoUri: String? = null
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = STATE_SERIAL_VERSION
    }
}

enum class GamePhase {
    WORD_HANDOFF,
    WORD_REVEAL,
    // Annonce publique de la Déesse de la Justice, une fois tous les mots
    // secrets distribués (règle officielle du jeu) : l'écran est visible
    // de tous et activePlayerId désigne la Déesse.
    GODDESS_ANNOUNCEMENT,
    CLUE,
    VOTE_HANDOFF,
    VOTE,
    // Pendant ces deux phases, activePlayerId désigne la Déesse de la
    // Justice, y compris si elle est éliminée : son pouvoir lui survit.
    GODDESS_HANDOFF,
    GODDESS_VERDICT,
    // Pendant cette phase, activePlayerId désigne la Vengeuse éliminée :
    // elle désigne le joueur qui sera éliminé avec elle.
    VENGEANCE,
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
    /**
     * Partenaire amoureux éliminé en chaîne lors de la dernière élimination
     * (règle des Amoureux) : non nul, le lien des deux amoureux est révélé
     * sur l'écran de résultat. Réinitialisé à chaque nouvelle manche.
     */
    val eliminatedLoverId: Int? = null,
    /**
     * Victime de la vengeance lors de la dernière élimination (règle de la
     * Vengeuse) : non nul, le rôle de la Vengeuse (eliminatedPlayerId) et
     * l'identité de sa victime sont révélés sur l'écran de résultat.
     * Réinitialisé à chaque nouvelle manche.
     */
    val vengeanceVictimId: Int? = null,
    /**
     * Points des Duelistes (identifiant de joueur → score), vides quand le
     * rôle n'est pas en jeu. Chaque duelliste démarre à 1 point ; à chaque
     * tour de vote où les deux duellistes encore en jeu votent pour des
     * suspects différents, chacun gagne 1 point. Conservés d'une manche à
     * l'autre : le premier à 3 points élimine son adversaire. L'affichage
     * du score sur l'écran de résultat est conditionné par
     * duelScoredThisRound (manche courante uniquement).
     */
    val duelPoints: Map<Int, Int> = emptyMap(),
    /**
     * Duelliste éliminé par le duel lors de la dernière résolution (règle
     * des Duelistes) : non nul, le duel remporté est révélé sur l'écran de
     * résultat. Réinitialisé à chaque nouvelle manche.
     */
    val duelLoserId: Int? = null,
    /**
     * Indique si les Duelistes ont marqué des points pendant la manche
     * courante (règle des Duelistes) : l'écran de résultat de manche
     * n'affiche le score du duel que sur les manches où il a été marqué,
     * sans le persister d'une manche à l'autre dans l'affichage — ni après
     * la fin du duel. Posé par scoreDuel quand des points sont attribués,
     * réinitialisé à chaque nouvelle manche (nextRound).
     */
    val duelScoredThisRound: Boolean = false,
    val voteTie: Boolean = false,
    val winner: Winner? = null,
    val finalGuess: String? = null
) : Serializable {
    val activePlayer: Player
        get() = players.first { it.id == activePlayerId }

    val activePlayers: List<Player>
        get() = players.filterNot { it.eliminated }

    /**
     * Joueurs à égalité en tête des votes, parmi lesquels la Déesse de la
     * Justice désigne le condamné (phases GODDESS_HANDOFF / GODDESS_VERDICT).
     * Vide quand les votes ne désignent pas d'égalité en tête.
     */
    val tieCandidates: List<Player>
        get() {
            val counts = votes.values.groupingBy { it }.eachCount()
            val maxVotes = counts.values.maxOrNull() ?: return emptyList()
            return players.filter { counts[it.id] == maxVotes }
        }

    fun playerById(id: Int): Player = players.first { it.id == id }

    /**
     * Partenaire amoureux du joueur désigné : null si ce joueur n'est pas
     * amoureux — le lien doit rester secret pour les autres joueurs — ou si
     * son partenaire est introuvable.
     */
    fun loverPartnerOf(playerId: Int): Player? {
        val player = players.firstOrNull { it.id == playerId } ?: return null
        if (!player.isLover) return null
        return players.firstOrNull { it.isLover && it.id != playerId }
    }

    /**
     * Adversaire du duelliste désigné : null si ce joueur n'est pas
     * duelliste — le lien doit rester secret pour les autres joueurs — ou
     * si son adversaire est introuvable.
     */
    fun duelOpponentOf(playerId: Int): Player? {
        val player = players.firstOrNull { it.id == playerId } ?: return null
        if (!player.isDuelist) return null
        return players.firstOrNull { it.isDuelist && it.id != playerId }
    }

    companion object {
        private const val serialVersionUID: Long = STATE_SERIAL_VERSION
    }
}

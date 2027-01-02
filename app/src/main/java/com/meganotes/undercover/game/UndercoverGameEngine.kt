package com.meganotes.undercover.game

import kotlin.random.Random

/**
 * Moteur de jeu pur : chaque transition prend un état et retourne un nouvel
 * état. Rejouée sur un état dont la phase a déjà avancé (action périmée,
 * second temps d'un double-clic), une transition retourne l'état inchangé
 * au lieu de lever IllegalArgumentException. Seules les validations d'entrée
 * utilisateur (noms, thèmes, compteurs de rôles, suspects, propositions)
 * restent strictes (require). Cas particulier : clueSubmitted peut réussir
 * sans changer de phase (rotation CLUE -> CLUE) ; le moteur, pur et sans
 * mémoire, ne peut pas y distinguer un double-clic d'une soumission
 * légitime du joueur suivant — la protection contre la double action rapide
 * y est portée par le ViewModel (fenêtre anti double action).
 */
class UndercoverGameEngine(
    private val random: Random = Random.Default
) {
    fun start(
        playerNames: List<String>,
        themes: List<WordTheme>,
        previousState: GameState? = null,
        undercoverCount: Int = DEFAULT_UNDERCOVER_COUNT,
        whiteCount: Int = DEFAULT_WHITE_COUNT,
        goddessCount: Int = DEFAULT_GODDESS_COUNT,
        loversCount: Int = DEFAULT_LOVERS_COUNT,
        memeCount: Int = DEFAULT_MEME_COUNT,
        vengeanceCount: Int = DEFAULT_VENGEANCE_COUNT,
        duelistsCount: Int = DEFAULT_DUELISTS_COUNT,
        ghostCount: Int = DEFAULT_GHOST_COUNT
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
        require(undercoverCount >= 1) {
            "Il faut au moins un Undercover."
        }
        require(whiteCount >= 0) {
            "Le nombre de Mister White ne peut pas être négatif."
        }
        require(goddessCount in 0..1) {
            "La Déesse de la Justice est un rôle unique (0 ou 1)."
        }
        require(loversCount in 0..1) {
            "Les Amoureux sont un rôle unique (0 ou 1) : il désigne toujours deux joueurs."
        }
        require(loversCount == 0 || names.size >= MIN_PLAYERS_FOR_LOVERS) {
            "Les Amoureux nécessitent au moins $MIN_PLAYERS_FOR_LOVERS joueurs."
        }
        require(memeCount in 0..1) {
            "Mr. Meme est un rôle unique (0 ou 1)."
        }
        require(vengeanceCount in 0..1) {
            "La Vengeuse est un rôle unique (0 ou 1)."
        }
        require(vengeanceCount == 0 || names.size >= MIN_PLAYERS_FOR_VENGEANCE) {
            "La Vengeuse nécessite au moins $MIN_PLAYERS_FOR_VENGEANCE joueurs."
        }
        require(duelistsCount in 0..1) {
            "Les Duelistes sont un rôle unique (0 ou 1) : il désigne toujours deux joueurs."
        }
        require(duelistsCount == 0 || names.size >= MIN_PLAYERS_FOR_DUELISTS) {
            "Les Duelistes nécessitent au moins $MIN_PLAYERS_FOR_DUELISTS joueurs."
        }
        require(ghostCount in 0..1) {
            "Le Fantôme est un rôle unique (0 ou 1)."
        }
        require(undercoverCount + whiteCount < names.size) {
            "Il doit rester au moins un civil (${names.size} joueurs, ${undercoverCount + whiteCount} rôles spéciaux)."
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
        val previousUndercoverNames = previousState?.players
            ?.filter { it.isUndercover }
            ?.map { it.name }
            ?.toSet()
            .orEmpty()
        val undercoverCandidates = names.indices.filter { index ->
            names[index] !in previousUndercoverNames
        }
        val shuffledIndices = names.indices.shuffled(random)
        val undercoverIds = mutableSetOf<Int>()
        for (index in shuffledIndices) {
            if (undercoverIds.size >= undercoverCount) break
            if (index in undercoverCandidates) {
                undercoverIds += index
            }
        }
        if (undercoverIds.size < undercoverCount) {
            for (index in shuffledIndices) {
                if (undercoverIds.size >= undercoverCount) break
                undercoverIds += index
            }
        }
        val remainingIndices = shuffledIndices.filterNot { it in undercoverIds }
        val whiteIds = remainingIndices.take(whiteCount).toSet()
        // La Déesse de la Justice est un pouvoir confié à l'un des joueurs,
        // quel que soit son rôle (civil, Undercover ou Mister White) : elle
        // conserve son mot et son camp.
        val goddessId = if (goddessCount == 1) names.indices.random(random) else null
        // Les Amoureux : exactement deux joueurs tirés au sort, quel que soit
        // leur camp (civil, Undercover ou Mister White). Chacun conserve son
        // mot et son rôle ; seul le lien les unit. Le tirage utilise une
        // permutation dédiée pour rester indépendant de l'attribution des
        // camps (shuffledIndices sert déjà aux Undercovers et aux Whites).
        val loverIds = if (loversCount == 1) {
            names.indices.shuffled(random).take(2).toSet()
        } else {
            emptySet()
        }
        // Mr. Meme : un pouvoir confié à l'un des joueurs, quel que soit son
        // rôle (civil, Undercover ou Mister White) — il conserve son mot et
        // son camp. Pendant la phase CLUE, il devra donner son indice
        // uniquement en gestes, sans parler (contrainte d'honneur affichée
        // par l'écran d'indice, voir Player.isMeme).
        val memeId = if (memeCount == 1) names.indices.random(random) else null
        // La Vengeuse : un pouvoir confié à l'un des joueurs, quel que soit
        // son rôle (civil, Undercover ou Mister White) — elle conserve son
        // mot et son camp. Éliminée par le vote ou par la Déesse, elle
        // désigne immédiatement un autre joueur, éliminé avec elle (voir
        // applyElimination et avengerVengeance).
        val avengerId = if (vengeanceCount == 1) names.indices.random(random) else null
        // Les Duelistes : exactement deux joueurs tirés au sort, quel que
        // soit leur camp (civil, Undercover ou Mister White). Chacun
        // conserve son mot et son rôle ; seul le duel les oppose. Le tirage
        // utilise une permutation dédiée, comme pour les Amoureux. Chaque
        // duelliste démarre avec 1 point (duelPoints) ; le premier à 3
        // points élimine l'autre (voir scoreDuel et resolveVotes).
        val duelistIds = if (duelistsCount == 1) {
            names.indices.shuffled(random).take(2).toSet()
        } else {
            emptySet()
        }
        // Le Fantôme : un pouvoir confié à l'un des joueurs, quel que soit
        // son rôle (civil, Undercover ou Mister White) — il conserve son
        // mot et son camp. Éliminé, il conserve son droit de vote : son
        // vote fantôme est compté dans les résultats (voir
        // votingPlayerIds, utilisé par la rotation des votes).
        val ghostId = if (ghostCount == 1) names.indices.random(random) else null
        val players = names.mapIndexed { index, name ->
            val isUndercover = index in undercoverIds
            val isWhite = index in whiteIds
            Player(
                id = index,
                name = name,
                word = when {
                    isUndercover -> pair.undercover
                    isWhite -> WHITE_WORD
                    else -> pair.civilian
                },
                isUndercover = isUndercover,
                isWhite = isWhite,
                isGoddess = index == goddessId,
                isLover = index in loverIds,
                isMeme = index == memeId,
                isAvenger = index == avengerId,
                isDuelist = index in duelistIds,
                isGhost = index == ghostId
            )
        }

        return GameState(
            phase = GamePhase.WORD_HANDOFF,
            players = players,
            pair = pair,
            activePlayerId = players.first().id,
            finalOptions = finalOptions,
            themeName = selectedPair.first,
            duelPoints = duelistIds.associateWith { DUEL_STARTING_POINTS }
        )
    }

    fun concealPrivateScreen(state: GameState): GameState = when (state.phase) {
        GamePhase.WORD_REVEAL -> state.copy(phase = GamePhase.WORD_HANDOFF)
        GamePhase.VOTE -> state.copy(phase = GamePhase.VOTE_HANDOFF)
        GamePhase.GODDESS_VERDICT -> state.copy(phase = GamePhase.GODDESS_HANDOFF)
        GamePhase.FINAL_GUESS -> state.copy(phase = GamePhase.FINAL_HANDOFF)
        else -> state
    }

    fun revealWord(state: GameState): GameState {
        if (state.phase != GamePhase.WORD_HANDOFF) return state
        return state.copy(phase = GamePhase.WORD_REVEAL)
    }

    fun wordHidden(state: GameState): GameState {
        if (state.phase != GamePhase.WORD_REVEAL) return state
        val nextPlayerId = nextActivePlayerId(state.players, state.activePlayerId)
        return if (nextPlayerId == null) {
            // Règle officielle : une fois tous les mots secrets distribués,
            // la Déesse de la Justice est annoncée publiquement avant la
            // phase d'indices. Sans Déesse en jeu, on enchaîne directement.
            val goddess = state.players.firstOrNull { it.isGoddess }
            if (goddess != null) {
                state.copy(
                    phase = GamePhase.GODDESS_ANNOUNCEMENT,
                    activePlayerId = goddess.id
                )
            } else {
                state.copy(
                    phase = GamePhase.CLUE,
                    activePlayerId = firstActivePlayerId(state.players)
                )
            }
        } else {
            state.copy(
                phase = GamePhase.WORD_HANDOFF,
                activePlayerId = nextPlayerId
            )
        }
    }

    /**
     * Clôt l'annonce publique de la Déesse de la Justice (règle officielle :
     * elle est révélée à tous une fois les mots distribués) et ouvre la
     * phase d'indices. Rejouée sur un état dont la phase a déjà avancé
     * (double-clic), elle retourne l'état inchangé.
     */
    fun goddessAnnounced(state: GameState): GameState {
        if (state.phase != GamePhase.GODDESS_ANNOUNCEMENT) return state
        return state.copy(
            phase = GamePhase.CLUE,
            activePlayerId = firstActivePlayerId(state.players)
        )
    }

    /**
     * Fait passer la parole au joueur actif suivant. Si le joueur actif est
     * Mr. Meme (Player.isMeme), son indice doit être donné uniquement en
     * gestes ou mimiques, sans parler : cette contrainte d'honneur ne peut
     * pas être vérifiée mécaniquement, elle est affichée par l'écran
     * d'indice ; la rotation des tours reste identique pour tous.
     */
    fun clueSubmitted(state: GameState): GameState {
        if (state.phase != GamePhase.CLUE) return state
        val nextPlayerId = nextActivePlayerId(state.players, state.activePlayerId)
        return if (nextPlayerId == null) {
            state.copy(
                phase = GamePhase.VOTE_HANDOFF,
                // La rotation des votes inclut le Fantôme même éliminé
                // (règle du Fantôme), contrairement à celle des indices.
                activePlayerId = firstVotingPlayerId(state.players)
            )
        } else {
            state.copy(activePlayerId = nextPlayerId)
        }
    }

    fun votingStarted(state: GameState): GameState {
        if (state.phase != GamePhase.VOTE_HANDOFF) return state
        return state.copy(phase = GamePhase.VOTE)
    }

    fun vote(state: GameState, suspectId: Int): GameState {
        if (state.phase != GamePhase.VOTE) return state
        require(suspectId != state.activePlayerId) {
            "Tu ne peux pas voter pour toi."
        }
        require(state.activePlayers.any { it.id == suspectId }) {
            "Ce joueur ne participe plus à la partie."
        }

        val votes = state.votes + (state.activePlayerId to suspectId)
        // Règle du Fantôme : la rotation des votes passe par tous les
        // votants, y compris le Fantôme éliminé (votingPlayerIds).
        val nextPlayerId = nextVotingPlayerId(state.players, state.activePlayerId)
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

    fun goddessVerdictStarted(state: GameState): GameState {
        if (state.phase != GamePhase.GODDESS_HANDOFF) return state
        return state.copy(phase = GamePhase.GODDESS_VERDICT)
    }

    fun goddessCondemn(state: GameState, suspectId: Int): GameState {
        if (state.phase != GamePhase.GODDESS_VERDICT) return state
        // La Déesse peut se désigner elle-même si elle fait partie de
        // l'égalité : seul le statut de candidat compte.
        require(state.tieCandidates.any { it.id == suspectId }) {
            "La Déesse ne peut désigner que l'un des joueurs à égalité."
        }
        return applyElimination(state, suspectId)
    }

    /**
     * Règle de la Vengeuse : éliminée, elle désigne immédiatement UNE autre
     * personne, éliminée avec elle. La victime est une élimination en chaîne
     * (comme le partenaire amoureux) : elle n'a pas de dernière chance, même
     * si elle est Mister White ou le dernier Undercover. Après la double
     * élimination, les règles de victoire habituelles s'appliquent — si la
     * victime emportée était le dernier Undercover, la partie s'arrête
     * aussitôt (victoire des civils, ou d'un Mister White survivant).
     *
     * Le rôle de la Vengeuse est révélé dès cette phase ; l'identité de la
     * victime est mémorisée (vengeanceVictimId) pour la révélation de
     * l'écran de résultat.
     */
    fun avengerVengeance(state: GameState, victimId: Int): GameState {
        if (state.phase != GamePhase.VENGEANCE) return state
        val avengerId = state.activePlayerId
        require(victimId != avengerId) {
            "La Vengeuse est déjà éliminée : elle désigne un autre joueur."
        }
        require(state.activePlayers.any { it.id == victimId }) {
            "Ce joueur ne participe plus à la partie."
        }
        val result = applyElimination(state, victimId, isChainElimination = true)
        // L'écran de résultat désigne la Vengeuse comme la victime du vote :
        // on restaure son identifiant, on conserve la révélation du lien
        // amoureux le cas échéant et on mémorise la victime pour la
        // révélation de la vengeance.
        return result.copy(
            eliminatedPlayerId = avengerId,
            eliminatedLoverId = result.eliminatedLoverId ?: state.eliminatedLoverId,
            vengeanceVictimId = victimId
        )
    }

    fun nextRound(state: GameState): GameState {
        if (state.phase != GamePhase.ROUND_RESULT) return state
        return state.copy(
            phase = GamePhase.CLUE,
            activePlayerId = firstActivePlayerId(state.players),
            round = state.round + 1,
            votes = emptyMap(),
            eliminatedPlayerId = null,
            eliminatedLoverId = null,
            vengeanceVictimId = null,
            duelLoserId = null,
            // Le score du duel n'est plus affiché d'une manche à l'autre :
            // seule la manche où il a été marqué le montre.
            duelScoredThisRound = false,
            voteTie = false
        )
    }

    fun finalGuessStarted(state: GameState): GameState {
        if (state.phase != GamePhase.FINAL_HANDOFF) return state
        return state.copy(phase = GamePhase.FINAL_GUESS)
    }

    fun submitFinalGuess(state: GameState, guess: String): GameState {
        if (state.phase != GamePhase.FINAL_GUESS) return state
        require(guess in state.finalOptions) {
            "Ce mot ne fait pas partie des propositions."
        }
        val guesser = state.activePlayer
        if (guess == state.pair.civilian) {
            // Dernière chance réussie : le devin gagne, qu'il soit Undercover
            // ou Mister White.
            val winner = if (guesser.isWhite) Winner.WHITE else Winner.UNDERCOVER
            return state.copy(
                phase = GamePhase.GAME_OVER,
                winner = winner,
                finalGuess = guess
            )
        }
        if (guesser.isUndercover) {
            // Dernier Undercover éliminé : sa dernière chance a échoué. Un
            // Mister White encore en jeu remporte la partie par survie.
            val winner = if (hasSurvivingWhite(state.players)) {
                Winner.WHITE
            } else {
                Winner.CIVILIANS
            }
            return state.copy(
                phase = GamePhase.GAME_OVER,
                winner = winner,
                finalGuess = guess
            )
        }
        // Mister White éliminé : sa dernière chance a échoué. La partie
        // continue, sauf si les Undercovers sont déjà aussi nombreux que les
        // civils : dans ce cas un Mister White survivant gagne par survie,
        // sinon les Undercovers l'emportent.
        val remainingUndercover = state.players.count { !it.eliminated && it.isUndercover }
        val remainingCivilians = state.players.count {
            !it.eliminated && !it.isUndercover && !it.isWhite
        }
        return if (remainingUndercover == 0) {
            // Plus aucun Undercover en jeu (le lien amoureux a pu emporter le
            // dernier pendant que ce White attendait sa dernière chance) : la
            // partie ne peut pas continuer sur un résultat de manche.
            val winner = if (hasSurvivingWhite(state.players)) {
                Winner.WHITE
            } else {
                Winner.CIVILIANS
            }
            state.copy(
                phase = GamePhase.GAME_OVER,
                winner = winner,
                finalGuess = guess
            )
        } else if (remainingCivilians <= remainingUndercover) {
            val winner = if (hasSurvivingWhite(state.players)) {
                Winner.WHITE
            } else {
                Winner.UNDERCOVER
            }
            state.copy(
                phase = GamePhase.GAME_OVER,
                winner = winner,
                finalGuess = guess
            )
        } else {
            state.copy(
                phase = GamePhase.ROUND_RESULT,
                activePlayerId = firstActivePlayerId(state.players),
                eliminatedPlayerId = guesser.id,
                voteTie = false
            )
        }
    }

    private fun resolveVotes(state: GameState): GameState {
        // Règle des Duelistes : les points sont comptés avant la résolution
        // du vote. Si un duelliste remporte le duel (score gagnant atteint,
        // départagé le cas échéant par le vote du tour décisif — voir
        // scoreDuel), il élimine son adversaire : cette élimination
        // remplace la résolution habituelle du vote, personne d'autre
        // n'étant éliminé par les votes ce tour-là. Sinon, le vote se
        // résout normalement et les points sont conservés.
        val (duelWinnerId, scoredState) = scoreDuel(state)
        if (duelWinnerId != null) {
            val loserId = scoredState.duelOpponentOf(duelWinnerId)!!.id
            return applyElimination(
                scoredState.copy(duelLoserId = loserId),
                loserId
            )
        }

        val counts = scoredState.votes.values.groupingBy { it }.eachCount()
        val maxVotes = counts.values.maxOrNull()!!
        val leaders = counts.filterValues { it == maxVotes }.keys

        if (leaders.size > 1) {
            val goddess = scoredState.players.firstOrNull { it.isGoddess }
            return if (goddess != null) {
                // La Déesse de la Justice tranche l'égalité à la place d'une
                // nouvelle manche, même si elle est elle-même éliminée : elle
                // désigne le condamné parmi les joueurs à égalité.
                scoredState.copy(
                    phase = GamePhase.GODDESS_HANDOFF,
                    activePlayerId = goddess.id,
                    eliminatedPlayerId = null,
                    voteTie = true
                )
            } else {
                scoredState.copy(
                    phase = GamePhase.ROUND_RESULT,
                    activePlayerId = firstActivePlayerId(scoredState.players),
                    eliminatedPlayerId = null,
                    voteTie = true
                )
            }
        }

        return applyElimination(scoredState, leaders.single())
    }

    /**
     * Règle des Duelistes : si les deux duellistes encore en jeu ont voté
     * pour des suspects différents, chacun gagne 1 point. Retourne le
     * duelliste qui remporte le duel (null sinon) ainsi que l'état avec les
     * points mis à jour.
     *
     * Les points étant attribués par paires, les duellistes atteignent le
     * score gagnant ensemble : le cas « un seul atteint 3 points » ne se
     * produit que si les scores ont divergé. En cas d'égalité au score
     * gagnant, le duel est départagé par le vote du tour décisif : celui
     * qui a désigné son adversaire comme suspect remporte le duel (il a
     * osé voter contre son rival au moment décisif) ; si les deux se sont
     * désignés mutuellement, ou si aucun ne l'a fait, personne n'est
     * « premier » et le duel continue.
     */
    private fun scoreDuel(state: GameState): Pair<Int?, GameState> {
        val duelists = state.players.filter { it.isDuelist && !it.eliminated }
        if (duelists.size != 2) return null to state
        val first = duelists[0]
        val second = duelists[1]
        val firstVote = state.votes[first.id]
        val secondVote = state.votes[second.id]
        if (firstVote == null || secondVote == null || firstVote == secondVote) {
            return null to state
        }
        val firstScore = (state.duelPoints[first.id] ?: DUEL_STARTING_POINTS) + 1
        val secondScore = (state.duelPoints[second.id] ?: DUEL_STARTING_POINTS) + 1
        val scoredState = state.copy(
            duelPoints = state.duelPoints +
                (first.id to firstScore) +
                (second.id to secondScore),
            // Le score du duel n'est affiché en résultat que sur la manche
            // où il vient d'être marqué (voir GameState.duelScoredThisRound).
            duelScoredThisRound = true
        )
        val winnerId = when {
            firstScore >= DUEL_WINNING_SCORE && secondScore < DUEL_WINNING_SCORE -> first.id
            secondScore >= DUEL_WINNING_SCORE && firstScore < DUEL_WINNING_SCORE -> second.id
            firstScore >= DUEL_WINNING_SCORE && secondScore >= DUEL_WINNING_SCORE -> {
                // Égalité au score gagnant : départage par le vote du tour
                // décisif (voir KDoc).
                val firstVotedAgainst = firstVote == second.id
                val secondVotedAgainst = secondVote == first.id
                when {
                    firstVotedAgainst && !secondVotedAgainst -> first.id
                    secondVotedAgainst && !firstVotedAgainst -> second.id
                    else -> null
                }
            }
            else -> null
        }
        return winnerId to scoredState
    }

    /**
     * Élimine le joueur désigné et enchaîne sur la phase appropriée : vengeance
     * de la Vengeuse, dernière chance d'un Mister White ou du dernier
     * Undercover, victoire si les civils ne sont plus majoritaires, sinon
     * résultat de manche.
     *
     * Règle des Amoureux : si le joueur éliminé est amoureux, son partenaire
     * est éliminé automatiquement dans la foulée et leur lien est révélé
     * (eliminatedLoverId). Le partenaire emporté par ce lien n'a pas de
     * dernière chance : seule la victime du vote (ou de la Déesse) en
     * bénéficie. Si ce lien emporte le dernier Undercover, la partie s'arrête
     * aussitôt (victoire des civils, ou d'un Mister White survivant).
     *
     * Règle de la Vengeuse : si le joueur éliminé est la Vengeuse, sa
     * vengeance se déclenche immédiatement (phase VENGEANCE) — elle désigne
     * un autre joueur, éliminé avec elle (voir avengerVengeance). La
     * vengeance est prioritaire sur sa propre dernière chance (Mister White
     * ou dernier Undercover) et ne se déclenche que pour la victime directe
     * du vote ou du verdict de la Déesse, jamais pour une élimination en
     * chaîne (isChainElimination) : ni le partenaire amoureux, ni la victime
     * d'une vengeance ne déclenchent de pouvoir.
     */
    private fun applyElimination(
        state: GameState,
        eliminatedId: Int,
        isChainElimination: Boolean = false
    ): GameState {
        var players = state.players.map { player ->
            if (player.id == eliminatedId) player.copy(eliminated = true) else player
        }
        val eliminatedPlayer = players.first { it.id == eliminatedId }

        var eliminatedLoverId: Int? = null
        if (eliminatedPlayer.isLover) {
            val partner = players.firstOrNull {
                it.isLover && it.id != eliminatedId && !it.eliminated
            }
            if (partner != null) {
                players = players.map {
                    if (it.id == partner.id) it.copy(eliminated = true) else it
                }
                eliminatedLoverId = partner.id
            }
        }

        // La vengeance est immédiate : elle remplace la propre dernière
        // chance de la Vengeuse. Sans autre joueur encore en jeu, il n'y a
        // personne à désigner : on applique les règles de victoire
        // habituelles.
        if (!isChainElimination && eliminatedPlayer.isAvenger && players.any { !it.eliminated }) {
            return state.copy(
                phase = GamePhase.VENGEANCE,
                players = players,
                activePlayerId = eliminatedId,
                eliminatedPlayerId = eliminatedId,
                eliminatedLoverId = eliminatedLoverId,
                vengeanceVictimId = null,
                voteTie = false
            )
        }

        // Un Mister White éliminé a sa dernière chance de deviner le mot des
        // civils, comme l'Undercover (voir submitFinalGuess) — jamais lors
        // d'une élimination en chaîne.
        if (!isChainElimination && eliminatedPlayer.isWhite) {
            return state.copy(
                phase = GamePhase.FINAL_HANDOFF,
                players = players,
                activePlayerId = eliminatedId,
                eliminatedPlayerId = eliminatedId,
                eliminatedLoverId = eliminatedLoverId,
                voteTie = false
            )
        }

        val remainingUndercover = players.count { !it.eliminated && it.isUndercover }
        if (!isChainElimination && eliminatedPlayer.isUndercover && remainingUndercover == 0) {
            return state.copy(
                phase = GamePhase.FINAL_HANDOFF,
                players = players,
                activePlayerId = eliminatedId,
                eliminatedPlayerId = eliminatedId,
                eliminatedLoverId = eliminatedLoverId,
                voteTie = false
            )
        }

        val remainingCivilians = players.count { !it.eliminated && !it.isUndercover && !it.isWhite }
        val result = state.copy(
            players = players,
            activePlayerId = firstActivePlayerId(players),
            eliminatedPlayerId = eliminatedId,
            eliminatedLoverId = eliminatedLoverId,
            voteTie = false
        )

        return if (remainingUndercover == 0) {
            // Le lien amoureux a emporté le dernier Undercover : plus aucun
            // infiltré en jeu, la partie ne peut pas continuer.
            val winner = if (hasSurvivingWhite(players)) Winner.WHITE else Winner.CIVILIANS
            result.copy(phase = GamePhase.GAME_OVER, winner = winner)
        } else if (remainingCivilians <= remainingUndercover) {
            // Les civils ne sont plus majoritaires : les Undercovers l'emportent,
            // sauf si un Mister White est encore en jeu — il gagne par survie.
            val winner = if (hasSurvivingWhite(players)) Winner.WHITE else Winner.UNDERCOVER
            result.copy(phase = GamePhase.GAME_OVER, winner = winner)
        } else {
            result.copy(phase = GamePhase.ROUND_RESULT)
        }
    }

    private fun hasSurvivingWhite(players: List<Player>): Boolean =
        players.any { !it.eliminated && it.isWhite }

    private fun nextActivePlayerId(players: List<Player>, currentId: Int): Int? {
        val activeIds = players.filterNot { it.eliminated }.map { it.id }
        val currentIndex = activeIds.indexOf(currentId)
        require(currentIndex >= 0) { "Le joueur actif ne participe plus à la partie." }
        return activeIds.getOrNull(currentIndex + 1)
    }

    /**
     * Identifiants des joueurs qui participent au vote, dans l'ordre de
     * rotation : les joueurs encore en jeu, plus le Fantôme même éliminé
     * (règle du Fantôme : il conserve son droit de vote, et son vote est
     * compté dans les résultats). Sans Fantôme en jeu, cette liste est
     * identique à celle des joueurs actifs.
     */
    private fun votingPlayerIds(players: List<Player>): List<Int> =
        players.filter { !it.eliminated || it.isGhost }.map { it.id }

    private fun nextVotingPlayerId(players: List<Player>, currentId: Int): Int? {
        val votingIds = votingPlayerIds(players)
        val currentIndex = votingIds.indexOf(currentId)
        require(currentIndex >= 0) { "Le joueur actif ne fait pas partie de la rotation des votes." }
        return votingIds.getOrNull(currentIndex + 1)
    }

    private fun firstVotingPlayerId(players: List<Player>): Int =
        votingPlayerIds(players).firstOrNull() ?: players.first().id

    private fun firstActivePlayerId(players: List<Player>): Int =
        // La double élimination de la Vengeuse (avec le lien amoureux) peut
        // ne laisser aucun joueur actif : la partie est alors terminée et
        // l'identifiant actif n'est plus lu, on retombe sur le premier
        // joueur plutôt que de planter.
        players.firstOrNull { !it.eliminated }?.id ?: players.first().id

    companion object {
        const val MIN_PLAYERS = 3
        const val MAX_PLAYERS = 10
        const val MAX_PLAYER_NAME_LENGTH = 24
        const val FINAL_OPTIONS_COUNT = 4
        const val DEFAULT_UNDERCOVER_COUNT = 1
        const val DEFAULT_WHITE_COUNT = 0
        const val DEFAULT_GODDESS_COUNT = 0
        const val DEFAULT_LOVERS_COUNT = 0
        const val DEFAULT_MEME_COUNT = 0
        const val DEFAULT_VENGEANCE_COUNT = 0
        const val DEFAULT_DUELISTS_COUNT = 0
        const val DEFAULT_GHOST_COUNT = 0
        const val MIN_PLAYERS_FOR_LOVERS = 5
        const val MIN_PLAYERS_FOR_VENGEANCE = 5
        const val MIN_PLAYERS_FOR_DUELISTS = 5
        const val DUEL_STARTING_POINTS = 1
        const val DUEL_WINNING_SCORE = 3
        const val WHITE_WORD = "???"
    }
}

package com.meganotes.undercover.game

import com.meganotes.undercover.data.WordRepository
import com.meganotes.undercover.ui.SetupUiState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GameStateSerializationTest {
    private val names = listOf("Alice", "Bruno", "Chloé")

    @Test
    fun gameStateCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            names,
            WordRepository.themes
        )

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun gameStateWithVotesCanBeSerialized() {
        val engine = UndercoverGameEngine(Random(7))
        val voteState = advanceToVote(engine, engine.start(names, WordRepository.themes))
        val voter = voteState.activePlayer
        val suspect = voteState.activePlayers.first { it.id != voter.id }
        val state = engine.vote(voteState, suspect.id)

        assertTrue(state.votes.isNotEmpty())
        assertEquals(state, roundTrip(state))
    }

    @Test
    fun setupStateCanBeSerialized() {
        assertEquals(SetupUiState(), roundTrip(SetupUiState()))
    }

    @Test
    fun configuredSetupStateCanBeSerialized() {
        val setup = SetupUiState(
            playerNames = listOf("Alice", "Bruno", "Chloé", "David"),
            undercoverCount = 2,
            whiteCount = 1
        )

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithWhiteAndMultipleUndercoversCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
            WordRepository.themes,
            undercoverCount = 2,
            whiteCount = 1
        )
        assertEquals(2, state.players.count { it.isUndercover })
        assertEquals(1, state.players.count { it.isWhite })

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun setupStateWithGoddessCanBeSerialized() {
        val setup = SetupUiState(goddessCount = 1)

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithGoddessCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David"),
            WordRepository.themes,
            goddessCount = 1
        )
        assertEquals(1, state.players.count { it.isGoddess })

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(1, restored.players.count { it.isGoddess })
    }

    @Test
    fun gameStateInGoddessVerdictCanBeSerialized() {
        val engine = UndercoverGameEngine(Random(7))
        var state = advanceToVote(
            engine,
            engine.start(names, WordRepository.themes, goddessCount = 1)
        )
        // 3 joueurs, votes cycliques : égalité à trois voix.
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                engine.votingStarted(state)
            } else {
                val active = state.activePlayers
                val voterIndex = active.indexOfFirst { it.id == state.activePlayerId }
                engine.vote(state, active[(voterIndex + 1) % active.size].id)
            }
        }
        assertEquals(GamePhase.GODDESS_HANDOFF, state.phase)
        state = engine.goddessVerdictStarted(state)
        assertEquals(GamePhase.GODDESS_VERDICT, state.phase)

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun gameStateInGoddessAnnouncementCanBeSerialized() {
        val engine = UndercoverGameEngine(Random(7))
        var state = engine.start(names, WordRepository.themes, goddessCount = 1)
        // 3 joueurs : la distribution des mots se termine sur l'annonce
        // publique de la Déesse.
        repeat(3) {
            state = engine.revealWord(state)
            state = engine.wordHidden(state)
        }
        assertEquals(GamePhase.GODDESS_ANNOUNCEMENT, state.phase)

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun setupStateWithLoversCanBeSerialized() {
        val setup = SetupUiState(loversCount = 1)

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithLoversCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
            WordRepository.themes,
            loversCount = 1
        )
        assertEquals(2, state.players.count { it.isLover })

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(2, restored.players.count { it.isLover })
    }

    @Test
    fun gameStateAfterLoverChainEliminationCanBeSerialized() {
        val engine = UndercoverGameEngine(Random(7))
        var state = advanceToVote(
            engine,
            engine.start(
                listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
                WordRepository.themes,
                loversCount = 1
            )
        )
        // Tout le monde vote contre un amoureux : le lien emporte son
        // partenaire, quelle que soit la phase qui suit.
        val target = state.players.first { it.isLover }
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                engine.votingStarted(state)
            } else {
                val suspect = if (state.activePlayerId == target.id) {
                    state.activePlayers.first { it.id != target.id }
                } else {
                    target
                }
                engine.vote(state, suspect.id)
            }
        }
        assertEquals(target.id, state.eliminatedPlayerId)
        assertTrue(state.eliminatedLoverId != null)

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun setupStateWithMemeCanBeSerialized() {
        val setup = SetupUiState(memeCount = 1)

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithMemeCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David"),
            WordRepository.themes,
            memeCount = 1
        )
        assertEquals(1, state.players.count { it.isMeme })

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(1, restored.players.count { it.isMeme })
    }

    @Test
    fun setupStateWithVengeuseCanBeSerialized() {
        val setup = SetupUiState(vengeuseCount = 1)

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithAvengerCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
            WordRepository.themes,
            vengeanceCount = 1
        )
        assertEquals(1, state.players.count { it.isAvenger })

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(1, restored.players.count { it.isAvenger })
    }

    @Test
    fun gameStateAfterVengeanceCanBeSerialized() {
        val engine = UndercoverGameEngine(Random(7))
        var state = advanceToVote(
            engine,
            engine.start(
                listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
                WordRepository.themes,
                vengeanceCount = 1
            )
        )
        // Tout le monde vote contre la Vengeuse : la phase VENGEANCE suit.
        val avenger = state.players.single { it.isAvenger }
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                engine.votingStarted(state)
            } else {
                val suspect = if (state.activePlayerId == avenger.id) {
                    state.activePlayers.first { it.id != avenger.id }
                } else {
                    avenger
                }
                engine.vote(state, suspect.id)
            }
        }
        assertEquals(GamePhase.VENGEANCE, state.phase)
        assertEquals(state, roundTrip(state))

        // Après le choix de la victime, la révélation est persistée.
        val victim = state.activePlayers.first()
        val result = engine.avengerVengeance(state, victim.id)
        assertEquals(victim.id, result.vengeanceVictimId)

        assertEquals(result, roundTrip(result))
    }

    @Test
    fun setupStateWithDuelistsCanBeSerialized() {
        val setup = SetupUiState(duelistsCount = 1)

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithDuelistsCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
            WordRepository.themes,
            duelistsCount = 1
        )
        assertEquals(2, state.players.count { it.isDuelist })
        assertEquals(2, state.duelPoints.size)

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(2, restored.players.count { it.isDuelist })
        assertEquals(state.duelPoints, restored.duelPoints)
    }

    @Test
    fun gameStateWithDuelScoreMarkedCanBeSerialized() {
        // Manche où les Duelistes marquent : le drapeau d'affichage
        // duelScoredThisRound doit survivre à l'aller-retour.
        val engine = UndercoverGameEngine(Random(7))
        var state = advanceToVote(
            engine,
            engine.start(
                listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
                WordRepository.themes,
                duelistsCount = 1
            )
        )
        val duelists = state.players.filter { it.isDuelist }
        val first = duelists[0]
        val second = duelists[1]
        val target = state.players.first {
            !it.isUndercover && !it.isWhite && !it.isDuelist
        }
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                engine.votingStarted(state)
            } else {
                val suspect = when (state.activePlayerId) {
                    first.id -> second
                    second.id -> target
                    target.id -> state.players.single { it.isUndercover }
                    else -> target
                }
                engine.vote(state, suspect.id)
            }
        }
        assertTrue(state.duelScoredThisRound)

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertTrue(restored.duelScoredThisRound)
        assertEquals(state.duelPoints, restored.duelPoints)
    }

    @Test
    fun setupStateWithGhostCanBeSerialized() {
        val setup = SetupUiState(ghostCount = 1)

        assertEquals(setup, roundTrip(setup))
    }

    @Test
    fun gameStateWithGhostCanBeSerialized() {
        val state = UndercoverGameEngine(Random(7)).start(
            listOf("Alice", "Bruno", "Chloé", "David", "Emma", "Lucas"),
            WordRepository.themes,
            ghostCount = 1
        )
        assertEquals(1, state.players.count { it.isGhost })

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(1, restored.players.count { it.isGhost })
    }

    @Test
    fun gameStateWithEliminatedGhostVoteCanBeSerialized() {
        // Cherche une graine dont le Fantôme est civil : tour 1 il est
        // éliminé, tour 2 son vote fantôme est persisté dans les votes.
        var gameEngine: UndercoverGameEngine? = null
        var initial: GameState? = null
        for (seed in 1..5000) {
            val candidate = UndercoverGameEngine(Random(seed))
            val started = candidate.start(
                listOf("Alice", "Bruno", "Chloé", "David", "Emma"),
                WordRepository.themes,
                ghostCount = 1
            )
            val drawn = started.players.single { it.isGhost }
            if (!drawn.isUndercover && !drawn.isWhite) {
                gameEngine = candidate
                initial = started
                break
            }
        }
        val engine = gameEngine ?: error("Aucune graine ne donne un Fantôme civil")
        var state = initial ?: error("Aucune graine ne donne un Fantôme civil")
        val ghost = state.players.single { it.isGhost }
        val undercover = state.players.single { it.isUndercover }

        // Tour 1 : tout le monde vote contre le Fantôme, qui vote pour
        // l'Undercover.
        state = advanceToVote(engine, state)
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                engine.votingStarted(state)
            } else {
                val suspect = if (state.activePlayerId == ghost.id) {
                    undercover
                } else {
                    ghost
                }
                engine.vote(state, suspect.id)
            }
        }
        assertEquals(GamePhase.ROUND_RESULT, state.phase)
        assertTrue(state.playerById(ghost.id).eliminated)

        // Tour 2 : le Fantôme éliminé vote encore ; son vote fantôme crée
        // une égalité qui n'existerait pas sans lui.
        state = advanceToVote(engine, engine.nextRound(state))
        val civilians = state.activePlayers.filter { !it.isUndercover }
        while (state.phase == GamePhase.VOTE || state.phase == GamePhase.VOTE_HANDOFF) {
            state = if (state.phase == GamePhase.VOTE_HANDOFF) {
                engine.votingStarted(state)
            } else {
                val suspect = when (state.activePlayerId) {
                    undercover.id -> civilians[0]
                    civilians[0].id -> undercover
                    civilians[1].id -> civilians[0]
                    civilians[2].id -> civilians[1]
                    ghost.id -> civilians[1]
                    else -> error("Votant inattendu : ${state.activePlayerId}")
                }
                engine.vote(state, suspect.id)
            }
        }
        assertTrue(state.voteTie)
        assertEquals(5, state.votes.size)
        assertEquals(civilians[1].id, state.votes[ghost.id])

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(civilians[1].id, restored.votes[ghost.id])
        assertTrue(restored.playerById(ghost.id).eliminated)
    }

    @Test
    fun gameStateWithPhotoUrisCanBeSerialized() {
        // L'URI de photo de profil (jamais de bitmap) doit survivre à
        // l'aller-retour de sérialisation de GameState.
        val started = UndercoverGameEngine(Random(7)).start(names, WordRepository.themes)
        val photoUri =
            "content://com.meganotes.undercover.fileprovider/profile_photos/player_0.jpg"
        val state = started.copy(
            players = started.players.mapIndexed { index, player ->
                player.copy(photoUri = if (index == 0) photoUri else null)
            }
        )

        val restored = roundTrip(state) as GameState

        assertEquals(state, restored)
        assertEquals(photoUri, restored.players[0].photoUri)
        assertNull(restored.players[1].photoUri)
    }

    @Test
    fun serialVersionUIDsArePinnedToStateSchemaVersion() {
        val classes = listOf(
            WordPair::class.java,
            WordTheme::class.java,
            Player::class.java,
            GameState::class.java,
            SetupUiState::class.java
        )

        classes.forEach { clazz ->
            val actual = ObjectStreamClass.lookup(clazz).serialVersionUID
            assertTrue(
                "serialVersionUID de ${clazz.simpleName} : attendu $STATE_SERIAL_VERSION, trouvé $actual",
                actual == STATE_SERIAL_VERSION
            )
        }
    }

    @Test
    fun streamWithLegacySchemaVersionIsRejected() {
        val bytes = serialize(SetupUiState())
        val className = SetupUiState::class.java.name.toByteArray(Charsets.UTF_8)
        val nameOffset = bytes.indexOf(className)
        assertTrue("Descripteur de classe introuvable dans le flux", nameOffset >= 0)
        // Dans le descripteur de classe, le serialVersionUID occupe les 8 octets
        // qui suivent le nom : on le corrompt pour simuler un flux écrit en v1.1.
        // Pour ce flux, le nom de classe n'apparaît que dans son descripteur,
        // donc la recherche par indexOf est sans ambiguïté.
        val suidOffset = nameOffset + className.size
        bytes[suidOffset] = (bytes[suidOffset].toInt() + 1).toByte()

        try {
            deserialize(bytes)
            fail("Un flux au schéma incompatible doit être rejeté (InvalidClassException)")
        } catch (expected: InvalidClassException) {
            // Attendu : le ViewModel invalide alors la sauvegarde illisible.
        }
    }

    private fun advanceToVote(
        engine: UndercoverGameEngine,
        initialState: GameState
    ): GameState {
        var state = initialState
        while (state.phase != GamePhase.VOTE) {
            state = when (state.phase) {
                GamePhase.WORD_HANDOFF -> engine.revealWord(state)
                GamePhase.WORD_REVEAL -> engine.wordHidden(state)
                GamePhase.GODDESS_ANNOUNCEMENT -> engine.goddessAnnounced(state)
                GamePhase.CLUE -> engine.clueSubmitted(state)
                GamePhase.VOTE_HANDOFF -> engine.votingStarted(state)
                else -> error("Phase inattendue : ${state.phase}")
            }
        }
        return state
    }

    private fun roundTrip(value: Any): Any = deserialize(serialize(value))

    private fun serialize(value: Any): ByteArray {
        val output = ByteArrayOutputStream()
        ObjectOutputStream(output).use { stream ->
            stream.writeObject(value)
        }
        return output.toByteArray()
    }

    private fun deserialize(bytes: ByteArray): Any =
        ObjectInputStream(ByteArrayInputStream(bytes)).use { stream ->
            stream.readObject()
        }

    private fun ByteArray.indexOf(pattern: ByteArray): Int {
        outer@ for (i in 0..size - pattern.size) {
            for (j in pattern.indices) {
                if (this[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }
}

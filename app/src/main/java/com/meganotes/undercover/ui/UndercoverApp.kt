package com.meganotes.undercover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.meganotes.undercover.R
import com.meganotes.undercover.data.WordRepository
import com.meganotes.undercover.game.GamePhase
import com.meganotes.undercover.game.GameState
import com.meganotes.undercover.game.Player
import com.meganotes.undercover.game.Winner
import com.meganotes.undercover.game.WordTheme
import com.meganotes.undercover.game.UndercoverGameEngine
import com.meganotes.undercover.ui.theme.UndercoverPalette

@Composable
fun UndercoverApp(viewModel: UndercoverViewModel) {
    val game = viewModel.gameState
    // Captures d'écran bloquées uniquement sur les écrans privés (mot
    // révélé, vote secret, devinette finale) ; tout le reste est capturable.
    ScreenshotSecurityEffect(game?.phase)
    var showQuitDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = game != null) {
        if (game?.phase == GamePhase.GAME_OVER) {
            viewModel.editGame()
        } else {
            viewModel.onAppBackgrounded()
            showQuitDialog = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(UndercoverPalette.Night, UndercoverPalette.NightDeep)
                )
            )
            .safeDrawingPadding()
    ) {
        if (game == null) {
            SetupScreen(
                state = viewModel.setupUiState,
                viewModel = viewModel,
                modifier = Modifier.padding(16.dp)
            )
        } else if (viewModel.announcementPending) {
            AnnouncementScreen(
                state = game,
                onContinue = viewModel::onAnnouncementConfirmed,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            GameScreen(
                state = game,
                viewModel = viewModel,
                modifier = Modifier.padding(16.dp)
            )
        }

        if (showQuitDialog) {
            AlertDialog(
                onDismissRequest = { showQuitDialog = false },
                title = { Text("Quitter la partie ?") },
                text = {
                    Text("La progression actuelle sera perdue. Les noms et les thèmes seront conservés.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showQuitDialog = false
                            viewModel.editGame()
                        }
                    ) {
                        Text("Quitter")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showQuitDialog = false }) {
                        Text("Continuer")
                    }
                }
            )
        }
    }
}

@Composable
private fun SetupScreen(
    state: SetupUiState,
    viewModel: UndercoverViewModel,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.mipmap.ic_launcher),
                    contentDescription = "Logo Undercover",
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(
                            1.dp,
                            UndercoverPalette.Lavender.copy(alpha = 0.4f),
                            RoundedCornerShape(24.dp)
                        )
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "UNDERCOVER",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Trouve l’infiltré parmi tes amis.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
            }
        }
        item {
            PlayersCard(
                playerNames = state.playerNames,
                onNameChange = viewModel::onPlayerNameChange,
                onAddPlayer = viewModel::addPlayer,
                onRemovePlayer = viewModel::removePlayer
            )
        }
        item {
            RolesCard(
                undercoverCount = state.undercoverCount,
                whiteCount = state.whiteCount,
                goddessCount = state.goddessCount,
                loversCount = state.loversCount,
                memeCount = state.memeCount,
                vengeuseCount = state.vengeuseCount,
                duelistsCount = state.duelistsCount,
                ghostCount = state.ghostCount,
                playerCount = state.playerNames.size,
                onUndercoverChange = viewModel::onUndercoverCountChange,
                onWhiteChange = viewModel::onWhiteCountChange,
                onGoddessChange = viewModel::onGoddessCountChange,
                onLoversChange = viewModel::onLoversCountChange,
                onMemeChange = viewModel::onMemeCountChange,
                onVengeuseChange = viewModel::onVengeuseCountChange,
                onDuelistsChange = viewModel::onDuelistsCountChange,
                onGhostChange = viewModel::onGhostCountChange
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Thèmes",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${state.selectedThemeIds.size}/${WordRepository.themes.size}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row {
                    TextButton(onClick = viewModel::selectAllThemes) {
                        Text("Tout sélectionner")
                    }
                    TextButton(onClick = viewModel::clearThemes) {
                        Text("Effacer")
                    }
                }
                Text(
                    text = "Choisis un ou plusieurs univers de mots.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(items = WordRepository.themes, key = { it.id }) { theme ->
            ThemeSelectionRow(
                theme = theme,
                selected = theme.id in state.selectedThemeIds,
                onToggle = { viewModel.toggleTheme(theme.id) }
            )
        }
        item {
            state.errorMessage?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            PrimaryButton(
                label = "Commencer la partie",
                onClick = viewModel::startGame
            )
        }
        item {
            Text(
                text = "${WordRepository.totalPairs} paires de mots • ${WordRepository.themes.size} thèmes • 100 % hors ligne",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PlayersCard(
    playerNames: List<String>,
    onNameChange: (Int, String) -> Unit,
    onAddPlayer: () -> Unit,
    onRemovePlayer: () -> Unit
) {
    UndercoverCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Joueurs",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onRemovePlayer,
                    enabled = playerNames.size > UndercoverGameEngine.MIN_PLAYERS
                ) {
                    Text("−", fontSize = 22.sp)
                }
                Text(
                    text = playerNames.size.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                FilledTonalIconButton(
                    onClick = onAddPlayer,
                    enabled = playerNames.size < UndercoverGameEngine.MAX_PLAYERS
                ) {
                    Text("+", fontSize = 22.sp)
                }
            }
            playerNames.forEachIndexed { index, name ->
                OutlinedTextField(
                    value = name,
                    onValueChange = { onNameChange(index, it) },
                    label = { Text("Nom du joueur ${index + 1}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = "De ${UndercoverGameEngine.MIN_PLAYERS} à ${UndercoverGameEngine.MAX_PLAYERS} joueurs sur le même appareil.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RoleStepper(
    emoji: String,
    label: String,
    description: String,
    color: Color,
    count: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoleEmojiBadge(emoji = emoji, color = color)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = color
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FilledTonalIconButton(
            onClick = { onChange(count - 1) },
            enabled = count > min
        ) {
            Text("−", fontSize = 22.sp)
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        FilledTonalIconButton(
            onClick = { onChange(count + 1) },
            enabled = count < max
        ) {
            Text("+", fontSize = 22.sp)
        }
    }
}

@Composable
private fun RolesCard(
    undercoverCount: Int,
    whiteCount: Int,
    goddessCount: Int,
    loversCount: Int,
    memeCount: Int,
    vengeuseCount: Int,
    duelistsCount: Int,
    ghostCount: Int,
    playerCount: Int,
    onUndercoverChange: (Int) -> Unit,
    onWhiteChange: (Int) -> Unit,
    onGoddessChange: (Int) -> Unit,
    onLoversChange: (Int) -> Unit,
    onMemeChange: (Int) -> Unit,
    onVengeuseChange: (Int) -> Unit,
    onDuelistsChange: (Int) -> Unit,
    onGhostChange: (Int) -> Unit
) {
    val maxSpecial = (playerCount - 1).coerceAtLeast(1)
    val maxWhite = (maxSpecial - undercoverCount).coerceAtLeast(0)
    UndercoverCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Rôles",
                style = MaterialTheme.typography.titleLarge
            )
            RoleStepper(
                emoji = "🕵️",
                label = "Undercover",
                description = "Reçoit un mot proche du mot des civils.",
                color = UndercoverPalette.Undercover,
                count = undercoverCount,
                min = 1,
                max = maxSpecial,
                onChange = onUndercoverChange
            )
            RoleStepper(
                emoji = "🤍",
                label = "Mister White",
                description = "N’a aucun mot. Éliminé, il peut deviner le mot des civils pour gagner ; sinon, il gagne en survivant.",
                color = UndercoverPalette.White,
                count = whiteCount,
                min = 0,
                max = maxWhite,
                onChange = onWhiteChange
            )
            RoleStepper(
                emoji = "⚖️",
                label = "Déesse de la Justice",
                description = "En cas d’égalité des votes, elle désigne qui est éliminé — même si elle est éliminée.",
                color = UndercoverPalette.Goddess,
                count = goddessCount,
                min = 0,
                max = 1,
                onChange = onGoddessChange
            )
            RoleStepper(
                emoji = "💕",
                label = "Les Amoureux",
                description = "Deux joueurs secrets liés, de n’importe quel camp : si l’un est éliminé, l’autre l’est aussi et leur lien est révélé.",
                color = UndercoverPalette.Lovers,
                count = loversCount,
                min = 0,
                max = if (playerCount >= UndercoverGameEngine.MIN_PLAYERS_FOR_LOVERS) 1 else 0,
                onChange = onLoversChange
            )
            RoleStepper(
                emoji = "🎭",
                label = "Mr. Meme",
                description = "Donne son indice en gestes ou mimiques uniquement, sans parler, tout en gardant son mot et son camp.",
                color = UndercoverPalette.Meme,
                count = memeCount,
                min = 0,
                max = 1,
                onChange = onMemeChange
            )
            RoleStepper(
                emoji = "🔥",
                label = "La Vengeuse",
                description = "Éliminée, elle désigne immédiatement un autre joueur, éliminé avec elle.",
                color = UndercoverPalette.Avenger,
                count = vengeuseCount,
                min = 0,
                max = if (playerCount >= UndercoverGameEngine.MIN_PLAYERS_FOR_VENGEANCE) 1 else 0,
                onChange = onVengeuseChange
            )
            RoleStepper(
                emoji = "⚔️",
                label = "Les Duelistes",
                description = "Deux joueurs rivaux : à chaque vote où ils votent différemment, chacun gagne 1 point. À 3 points, qui a désigné son rival l’élimine ; égalité parfaite, le duel continue.",
                color = UndercoverPalette.Duelists,
                count = duelistsCount,
                min = 0,
                max = if (playerCount >= UndercoverGameEngine.MIN_PLAYERS_FOR_DUELISTS) 1 else 0,
                onChange = onDuelistsChange
            )
            RoleStepper(
                emoji = "👻",
                label = "Le Fantôme",
                description = "Éliminé, il conserve son droit de vote : son vote fantôme compte dans les résultats.",
                color = UndercoverPalette.Ghost,
                count = ghostCount,
                min = 0,
                max = 1,
                onChange = onGhostChange
            )
            Text(
                text = "${playerCount - undercoverCount - whiteCount} civils • au moins 1 civil requis" +
                    (if (playerCount < UndercoverGameEngine.MIN_PLAYERS_FOR_LOVERS) {
                        " • Amoureux dès ${UndercoverGameEngine.MIN_PLAYERS_FOR_LOVERS} joueurs"
                    } else {
                        ""
                    }) +
                    (if (playerCount < UndercoverGameEngine.MIN_PLAYERS_FOR_VENGEANCE) {
                        " • Vengeuse dès ${UndercoverGameEngine.MIN_PLAYERS_FOR_VENGEANCE} joueurs"
                    } else {
                        ""
                    }) +
                    (if (playerCount < UndercoverGameEngine.MIN_PLAYERS_FOR_DUELISTS) {
                        " • Duelistes dès ${UndercoverGameEngine.MIN_PLAYERS_FOR_DUELISTS} joueurs"
                    } else {
                        ""
                    }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ThemeSelectionRow(
    theme: WordTheme,
    selected: Boolean,
    onToggle: () -> Unit
) {
    UndercoverCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
            Text(text = theme.emoji, fontSize = 26.sp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Text(text = theme.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${theme.pairs.size} paires",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GameScreen(
    state: GameState,
    viewModel: UndercoverViewModel,
    modifier: Modifier = Modifier
) {
    when (state.phase) {
        // Inscription individuelle : chaque joueur, à son tour, saisit son
        // pseudo et sa photo de profil avant de révéler son mot en privé.
        // WORD_HANDOFF n'existe que pendant la distribution initiale des
        // mots : cet écran remplace l'ancien écran de passage de relais.
        GamePhase.WORD_HANDOFF -> RegistrationScreen(
            state = state,
            viewModel = viewModel,
            modifier = modifier
        )
        GamePhase.WORD_REVEAL -> WordRevealScreen(
            player = state.activePlayer,
            themeName = state.themeName,
            // Seuls les amoureux apprennent l'identité de leur partenaire.
            loverPartnerName = state.loverPartnerOf(state.activePlayerId)?.name,
            // Seuls les duellistes apprennent l'identité de leur adversaire
            // et le score du duel.
            duelOpponentName = state.duelOpponentOf(state.activePlayerId)?.name,
            duelScore = state.duelPoints[state.activePlayerId] ?: 0,
            duelOpponentScore = state.duelOpponentOf(state.activePlayerId)
                ?.let { state.duelPoints[it.id] } ?: 0,
            onWordHidden = { viewModel.onWordHidden(state) },
            modifier = modifier
        )
        // Règle officielle : la Déesse de la Justice est annoncée à tous
        // une fois les mots distribués (écran public ; pendant cette phase,
        // activePlayerId désigne la Déesse).
        GamePhase.GODDESS_ANNOUNCEMENT -> GoddessAnnouncementScreen(
            goddess = state.activePlayer,
            onContinue = { viewModel.onGoddessAnnounced(state) },
            modifier = modifier
        )
        GamePhase.CLUE -> ClueScreen(
            state = state,
            onClueSubmitted = { viewModel.onClueSubmitted(state) },
            modifier = modifier
        )
        GamePhase.VOTE_HANDOFF -> {
            val voter = state.activePlayer
            // Règle du Fantôme : le Fantôme éliminé vote encore.
            val isGhostVote = voter.eliminated && voter.isGhost
            HandoffScreen(
                emoji = if (isGhostVote) "👻" else "🗳️",
                title = "Vote secret",
                description = if (isGhostVote) {
                    "Passe l’appareil à ${voter.name}, le Fantôme : bien qu’éliminé, " +
                        "il conserve son droit de vote et son vote comptera dans les résultats."
                } else {
                    "Passe l’appareil à ${voter.name}. Chacun vote sans montrer son choix."
                },
                buttonLabel = "Choisir un suspect",
                onContinue = { viewModel.onVotingStarted(state) },
                modifier = modifier
            )
        }
        GamePhase.VOTE -> VoteScreen(
            state = state,
            onVote = { suspectId -> viewModel.onVote(state, suspectId) },
            modifier = modifier
        )
        GamePhase.GODDESS_HANDOFF -> {
            val goddess = state.activePlayer
            HandoffScreen(
                emoji = "⚖️",
                title = "Égalité des votes !",
                description = buildString {
                    append("Passe l’appareil à ${goddess.name}, la Déesse de la Justice : elle désigne qui est éliminé.")
                    if (goddess.eliminated) {
                        append(" Bien qu’éliminée, elle conserve ce pouvoir.")
                    }
                },
                buttonLabel = "Trancher l’égalité",
                onContinue = { viewModel.onGoddessVerdictStarted(state) },
                modifier = modifier
            )
        }
        GamePhase.GODDESS_VERDICT -> GoddessVerdictScreen(
            state = state,
            onCondemn = { suspectId -> viewModel.onGoddessCondemn(state, suspectId) },
            modifier = modifier
        )
        GamePhase.VENGEANCE -> AvengerVengeanceScreen(
            state = state,
            onVengeance = { victimId -> viewModel.onAvengerVengeance(state, victimId) },
            modifier = modifier
        )
        GamePhase.ROUND_RESULT -> RoundResultScreen(
            state = state,
            onNextRound = { viewModel.onNextRound(state) },
            modifier = modifier
        )
        GamePhase.FINAL_HANDOFF -> {
            val guesser = state.activePlayer
            HandoffScreen(
                emoji = if (guesser.isWhite) "🤍" else "🕵️",
                title = if (guesser.isWhite) {
                    "Mister White éliminé !"
                } else {
                    "L’Undercover a été éliminé !"
                },
                description = "${guesser.name} a une dernière chance : retrouver le mot des civils pour gagner.",
                buttonLabel = "Voir les propositions",
                onContinue = { viewModel.onFinalGuessStarted(state) },
                modifier = modifier
            )
        }
        GamePhase.FINAL_GUESS -> FinalGuessScreen(
            state = state,
            onFinalGuess = { guess -> viewModel.onFinalGuess(state, guess) },
            modifier = modifier
        )
        GamePhase.GAME_OVER -> GameOverScreen(
            state = state,
            onRematch = { viewModel.rematch(state) },
            onEditGame = viewModel::editGame,
            modifier = modifier
        )
    }
}

@Composable
private fun AnnouncementScreen(
    state: GameState,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    CenteredGameContent(modifier = modifier) {
        Text(text = "🎭", fontSize = 64.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "La partie commence !",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        // Récapitulatif public : effectif et répartition des camps uniquement
        // (les rôles secrets ne sont révélés qu'au moment prévu par les règles).
        Text(
            text = roleDistributionText(state.players),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Chacun s’inscrit à son tour — pseudo et photo de profil — " +
                "puis découvre son mot en privé. Passez-vous l’appareil.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(28.dp))
        PrimaryButton(label = "C’est parti", onClick = onContinue)
    }
}

@Composable
private fun RegistrationScreen(
    state: GameState,
    viewModel: UndercoverViewModel,
    modifier: Modifier = Modifier
) {
    val player = state.activePlayer
    val position = state.players.indexOfFirst { it.id == player.id } + 1
    val nameError = registrationNameError(state)
    CenteredGameContent(modifier = modifier) {
        Text(
            text = "INSCRIPTION",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Joueur $position/${state.players.size} — au tour de ${player.name}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        ProfilePhotoPicker(
            photoUri = player.photoUri,
            playerName = player.name,
            onPhotoChosen = viewModel::onPlayerPhotoChange,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        OutlinedTextField(
            value = player.name,
            onValueChange = viewModel::onRegistrationNameChange,
            label = { Text("Ton pseudo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (nameError != null) {
            Text(
                text = nameError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        Text(
            text = "Prends l’appareil en main : les autres ne doivent pas regarder l’écran. " +
                "Choisis ton pseudo et ta photo, puis découvre ton mot en privé.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        PrimaryButton(
            label = "Voir mon mot",
            onClick = { viewModel.onRevealWord(state) },
            enabled = nameError == null
        )
    }
}

@Composable
private fun HandoffScreen(
    emoji: String,
    title: String,
    description: String,
    buttonLabel: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    CenteredGameContent(modifier = modifier) {
        Text(text = emoji, fontSize = 64.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(28.dp))
        PrimaryButton(label = buttonLabel, onClick = onContinue)
    }
}

@Composable
private fun GoddessAnnouncementScreen(
    goddess: Player,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    CenteredGameContent(modifier = modifier) {
        Text(text = "⚖️", fontSize = 64.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "${goddess.name} est la Déesse de la Justice !",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = UndercoverPalette.Goddess,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Tous les mots ont été distribués : selon la règle officielle, " +
                "la Déesse est révélée à tous. En cas d’égalité des votes, c’est elle " +
                "qui désigne le joueur éliminé — et son pouvoir lui survit, même éliminée.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(28.dp))
        PrimaryButton(label = "Place aux indices", onClick = onContinue)
    }
}

@Composable
private fun WordRevealScreen(
    player: Player,
    themeName: String,
    loverPartnerName: String?,
    duelOpponentName: String?,
    duelScore: Int,
    duelOpponentScore: Int,
    onWordHidden: () -> Unit,
    modifier: Modifier = Modifier
) {
    CenteredGameContent(modifier = modifier) {
        Text(
            text = player.name,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Thème : $themeName",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            text = "Ton mot secret",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
        )
        UndercoverCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = player.word,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp)
            )
        }
        Text(
            text = if (player.isWhite) {
                "Tu es le Mister White : tu n’as aucun mot. Trouve ta place parmi les civils sans le prononcer."
            } else {
                "Mémorise ce mot sans le montrer. Tu devras donner un indice sans jamais le prononcer."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (player.isWhite) UndercoverPalette.White else Color.Unspecified,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 20.dp)
        )
        if (player.isGoddess) {
            Text(
                text = "Tu es la Déesse de la Justice : en cas d’égalité des votes, tu désignes qui est éliminé. Ce pouvoir te survit, même éliminée.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Goddess,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
        if (loverPartnerName != null) {
            Text(
                text = "💕 Tu fais partie des Amoureux : ton âme sœur est $loverPartnerName. Si l’un de vous deux est éliminé, l’autre l’est automatiquement aussi, et votre lien sera révélé !",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Lovers,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
        if (player.isMeme) {
            Text(
                text = "🎭 Tu es Mr. Meme : à ton tour d’indice, donne ton indice en gestes ou mimiques uniquement, sans parler.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Meme,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
        if (player.isAvenger) {
            Text(
                text = "🔥 Tu es la Vengeuse : si tu es éliminée, tu désignes immédiatement un autre joueur, qui est éliminé avec toi.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Avenger,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
        if (player.isDuelist && duelOpponentName != null) {
            Text(
                text = "⚔️ Tu es l’un des Duelistes : ton adversaire est $duelOpponentName. " +
                    "À chaque tour de vote où vous votez pour des suspects différents, vous gagnez chacun 1 point. " +
                    "À ${UndercoverGameEngine.DUEL_WINNING_SCORE} points, si vous y arrivez ensemble, celui qui a désigné son adversaire comme suspect l’élimine ; " +
                    "égalité parfaite (votes mutuels ou aucun des deux), le duel continue. " +
                    "Score : toi $duelScore – $duelOpponentScore $duelOpponentName.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Duelists,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
        if (player.isGhost) {
            Text(
                text = "👻 Tu es le Fantôme : si tu es éliminé, tu conserves ton droit de vote. " +
                    "Ton vote fantôme comptera dans les résultats, mais tu ne donneras plus d’indice " +
                    "et on ne pourra plus voter pour toi.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Ghost,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
        PrimaryButton(label = "J’ai mémorisé mon mot", onClick = onWordHidden)
    }
}

@Composable
private fun ClueScreen(
    state: GameState,
    onClueSubmitted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playerNumber = state.activePlayers.indexOfFirst { it.id == state.activePlayerId } + 1
    CenteredGameContent(modifier = modifier) {
        Text(
            text = "MANCHE ${state.round}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Thème : ${state.themeName}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = state.activePlayer.name,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Text(
            text = if (state.activePlayer.isMeme) {
                "🎭 Donne ton indice en gestes uniquement"
            } else {
                "Donne un indice à voix haute"
            },
            style = MaterialTheme.typography.titleLarge,
            color = if (state.activePlayer.isMeme) UndercoverPalette.Meme else Color.Unspecified,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (state.activePlayer.isMeme) {
                "Tu es Mr. Meme : mime ton mot sans parler, sans prononcer ton mot secret et sans montrer ton écran. Les autres doivent deviner à tes gestes."
            } else {
                "Utilise un mot ou une courte expression. Ne prononce jamais ton mot secret et ne montre pas ton écran."
            },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        Text(
            text = "Joueur $playerNumber sur ${state.activePlayers.size}",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(24.dp))
        PrimaryButton(label = "Indice donné", onClick = onClueSubmitted)
    }
}

@Composable
private fun VoteScreen(
    state: GameState,
    onVote: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedId by remember(state.activePlayerId) { mutableStateOf<Int?>(null) }
    ScrollingGameContent(modifier = modifier) {
        Text(
            text = "VOTE SECRET",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "${state.activePlayer.name}, qui est l’infiltré ?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        if (state.activePlayer.eliminated && state.activePlayer.isGhost) {
            Text(
                text = "👻 Vote fantôme : bien qu’éliminé, ton vote compte dans les résultats.",
                style = MaterialTheme.typography.bodyMedium,
                color = UndercoverPalette.Ghost,
                textAlign = TextAlign.Center
            )
        }
        Text(
            text = "Sélectionne un joueur puis confirme ton vote.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        state.activePlayers.filterNot { it.id == state.activePlayerId }.forEach { player ->
            val selected = selectedId == player.id
            UndercoverCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedId = player.id },
                border = if (selected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                },
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { selectedId = player.id }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    PlayerAvatar(
                        photoUri = player.photoUri,
                        playerName = player.name,
                        size = 40.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = player.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        PrimaryButton(
            label = "Confirmer mon vote",
            onClick = { selectedId?.let(onVote) },
            enabled = selectedId != null
        )
    }
}

@Composable
private fun GoddessVerdictScreen(
    state: GameState,
    onCondemn: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedId by remember(state.activePlayerId) { mutableStateOf<Int?>(null) }
    ScrollingGameContent(modifier = modifier) {
        Text(
            text = "VERDICT DE LA DÉESSE",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "${state.activePlayer.name}, qui est éliminé ?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Les votes sont à égalité. Désigne le joueur condamné parmi ceux à égalité.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        state.tieCandidates.forEach { player ->
            val selected = selectedId == player.id
            UndercoverCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedId = player.id },
                border = if (selected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                },
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { selectedId = player.id }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    PlayerAvatar(
                        photoUri = player.photoUri,
                        playerName = player.name,
                        size = 40.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = player.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        PrimaryButton(
            label = "Condamner ce joueur",
            onClick = { selectedId?.let(onCondemn) },
            enabled = selectedId != null
        )
    }
}

@Composable
private fun AvengerVengeanceScreen(
    state: GameState,
    onVengeance: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedId by remember(state.activePlayerId) { mutableStateOf<Int?>(null) }
    ScrollingGameContent(modifier = modifier) {
        Text(
            text = "LA VENGEANCE",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "${state.activePlayer.name} emporte quelqu’un avec elle",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Éliminée, ${state.activePlayer.name} était la Vengeuse : passe-lui l’appareil, " +
                "elle désigne immédiatement le joueur éliminé avec elle. Son choix sera révélé à tous.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        // La Vengeuse est éliminée : seuls les joueurs encore en jeu peuvent
        // être désignés.
        state.activePlayers.forEach { player ->
            val selected = selectedId == player.id
            UndercoverCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedId = player.id },
                border = if (selected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                },
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { selectedId = player.id }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    PlayerAvatar(
                        photoUri = player.photoUri,
                        playerName = player.name,
                        size = 40.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = player.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        PrimaryButton(
            label = "Éliminer ce joueur avec elle",
            onClick = { selectedId?.let(onVengeance) },
            enabled = selectedId != null
        )
    }
}

@Composable
private fun RoundResultScreen(
    state: GameState,
    onNextRound: () -> Unit,
    modifier: Modifier = Modifier
) {
    val eliminatedPlayer = state.eliminatedPlayerId?.let(state::playerById)
    ScrollingGameContent(modifier = modifier) {
        Text(
            text = if (state.voteTie) "Égalité !" else "${eliminatedPlayer?.name} est éliminé",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (state.voteTie) {
                "Les votes sont à égalité. Personne ne quitte la partie."
            } else {
                val role = when {
                    eliminatedPlayer?.isWhite == true -> "C’était le Mister White."
                    eliminatedPlayer?.isUndercover == true -> "C’était un Undercover !"
                    else -> "C’était un civil. Les infiltrés sont toujours parmi vous !"
                }
                role
            },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Règle des Amoureux : le partenaire emporté par le lien est révélé.
        state.eliminatedLoverId?.let { partnerId ->
            val partner = state.playerById(partnerId)
            Text(
                text = "💔 ${partner.name} est éliminé aussi : ${eliminatedPlayer?.name} et ${partner.name} étaient les Amoureux, et leur lien est désormais révélé !",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Lovers,
                textAlign = TextAlign.Center
            )
        }
        // Règle de la Vengeuse : la victime de la vengeance est révélée.
        state.vengeanceVictimId?.let { victimId ->
            val victim = state.playerById(victimId)
            Text(
                text = "🔥 ${victim.name} est éliminé aussi : ${eliminatedPlayer?.name} était la Vengeuse, et elle l’emporte avec elle !",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Avenger,
                textAlign = TextAlign.Center
            )
        }
        // Règle des Duelistes : le score du duel n'est affiché que sur la
        // manche où il a été marqué (duelScoredThisRound), sans être
        // persisté d'une manche à l'autre dans l'affichage ; le duel
        // remporté est révélé.
        if (state.duelScoredThisRound) {
            val duelists = state.players.filter { it.isDuelist }
            if (duelists.size == 2) {
                val first = duelists[0]
                val second = duelists[1]
                Text(
                    text = "⚔️ Duel : ${first.name} ${state.duelPoints[first.id] ?: 0} – ${state.duelPoints[second.id] ?: 0} ${second.name}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = UndercoverPalette.Duelists,
                    textAlign = TextAlign.Center
                )
            }
        }
        state.duelLoserId?.let { loserId ->
            val loser = state.playerById(loserId)
            val winner = state.duelOpponentOf(loserId)
            Text(
                text = "⚔️ ${winner?.name} remporte son duel contre ${loser.name} (${UndercoverGameEngine.DUEL_WINNING_SCORE} points) : ${loser.name} est éliminé !",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Duelists,
                textAlign = TextAlign.Center
            )
        }
        VoteSummary(state)
        PrimaryButton(label = "Manche suivante", onClick = onNextRound)
    }
}

@Composable
private fun FinalGuessScreen(
    state: GameState,
    onFinalGuess: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    ScrollingGameContent(modifier = modifier) {
        Text(
            text = "DERNIÈRE CHANCE",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = state.activePlayer.name,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        Text(
            text = "Quel était le mot des civils ?",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        state.finalOptions.forEach { option ->
            OutlinedButton(
                onClick = { onFinalGuess(option) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .heightIn(min = 52.dp)
            ) {
                Text(text = option, textAlign = TextAlign.Center)
            }
        }
        Text(
            text = "Ta réponse est définitive.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
private fun GameOverScreen(
    state: GameState,
    onRematch: () -> Unit,
    onEditGame: () -> Unit,
    modifier: Modifier = Modifier
) {
    val undercoverWins = state.winner == Winner.UNDERCOVER
    val whiteWins = state.winner == Winner.WHITE
    // En fin de partie après une dernière chance, activePlayerId désigne le
    // joueur qui a deviné (submitFinalGuess ne le change pas).
    val guesser = if (state.finalGuess != null) state.activePlayer else null
    val civilianWordGuessed = state.finalGuess == state.pair.civilian
    ScrollingGameContent(modifier = modifier) {
        Text(
            text = when (state.winner) {
                Winner.WHITE -> "🤍"
                Winner.UNDERCOVER -> "🕵️"
                else -> "😇"
            },
            fontSize = 56.sp
        )
        Text(
            text = when (state.winner) {
                Winner.WHITE -> if (state.players.count { it.isWhite } > 1) {
                    "Les Mister White gagnent !"
                } else {
                    "Mister White gagne !"
                }
                Winner.UNDERCOVER -> "Les Undercovers gagnent !"
                else -> "Les civils gagnent !"
            },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = when (state.winner) {
                Winner.WHITE -> UndercoverPalette.White
                Winner.UNDERCOVER -> UndercoverPalette.Undercover
                else -> MaterialTheme.colorScheme.primary
            },
            textAlign = TextAlign.Center
        )
        Text(
            text = when {
                whiteWins && guesser?.isWhite == true && civilianWordGuessed ->
                    "Le Mister White a deviné le mot des civils lors de sa dernière chance."
                whiteWins ->
                    "Au moins un Mister White a survécu jusqu’à la fin."
                undercoverWins && guesser?.isUndercover == true && civilianWordGuessed ->
                    "L’Undercover a trouvé le mot des civils."
                undercoverWins && guesser != null ->
                    "Le Mister White a raté sa dernière chance : les Undercovers sont majoritaires."
                undercoverWins ->
                    "Les civils ne sont plus assez nombreux."
                guesser?.isUndercover == true ->
                    "L’Undercover a choisi le mauvais mot."
                guesser?.isWhite == true ->
                    "Le Mister White a raté sa dernière chance."
                else ->
                    "Tous les infiltrés ont été démasqués."
            },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        // Règle des Amoureux : si le lien a emporté un joueur lors de la
        // dernière élimination, la révélation reste affichée en fin de partie.
        state.eliminatedLoverId?.let { partnerId ->
            val partner = state.playerById(partnerId)
            val voted = state.eliminatedPlayerId?.let(state::playerById)
            Text(
                text = "💔 ${partner.name} a suivi ${voted?.name} dans la mort : ils étaient les Amoureux, et leur lien est révélé.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Lovers,
                textAlign = TextAlign.Center
            )
        }
        // Règle de la Vengeuse : la victime de la vengeance reste révélée
        // en fin de partie.
        state.vengeanceVictimId?.let { victimId ->
            val victim = state.playerById(victimId)
            val avenger = state.eliminatedPlayerId?.let(state::playerById)
            Text(
                text = "🔥 ${victim.name} a suivi ${avenger?.name} dans la mort : c’était la Vengeuse, et sa vengeance est révélée.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Avenger,
                textAlign = TextAlign.Center
            )
        }
        // Règle des Duelistes : le duel remporté est révélé en fin de
        // partie si la partie s'est terminée sur le tour du duel
        // (duelLoserId est réinitialisé à chaque nouvelle manche).
        state.duelLoserId?.let { loserId ->
            val loser = state.playerById(loserId)
            val winner = state.duelOpponentOf(loserId)
            Text(
                text = "⚔️ ${winner?.name} a remporté son duel contre ${loser.name} : c’étaient les Duelistes, et ${loser.name} est éliminé.",
                style = MaterialTheme.typography.bodyLarge,
                color = UndercoverPalette.Duelists,
                textAlign = TextAlign.Center
            )
        }
        UndercoverCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Mot des civils",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = state.pair.civilian,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "Mot de l’Undercover",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = state.pair.undercover,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                state.finalGuess?.let { guess ->
                    Text(
                        text = "Dernière proposition : $guess",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        VoteSummary(state)
        Text(
            text = "Les rôles",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.fillMaxWidth()
        )
        UndercoverCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.players.forEach { player ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(
                            photoUri = player.photoUri,
                            playerName = player.name,
                            size = 40.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = player.name,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = when {
                                    player.isWhite -> "🤍 Mister White"
                                    player.isUndercover -> "🕵️ Undercover"
                                    else -> "😇 Civil"
                                } + (if (player.isGoddess) " ⚖️" else "") +
                                    (if (player.isLover) " 💕" else "") +
                                    (if (player.isMeme) " 🎭" else "") +
                                    (if (player.isAvenger) " 🔥" else "") +
                                    (if (player.isDuelist) " ⚔️" else "") +
                                    (if (player.isGhost) " 👻" else ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = when {
                                    player.isWhite -> UndercoverPalette.White
                                    player.isUndercover -> UndercoverPalette.Undercover
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            if (player.eliminated) {
                                Text(
                                    text = "Éliminé",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
        PrimaryButton(label = "Revanche", onClick = onRematch)
        OutlinedButton(
            onClick = onEditGame,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            Text("Modifier les joueurs ou les thèmes")
        }
    }
}

@Composable
private fun VoteSummary(state: GameState) {
    val counts = state.votes.values.groupingBy { it }.eachCount()
    if (counts.isEmpty()) return
    val rankedPlayers = state.players
        .filter { counts.containsKey(it.id) }
        .sortedByDescending { counts.getValue(it.id) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Résultat des votes",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth()
        )
        UndercoverCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rankedPlayers.forEach { player ->
                    val count = counts.getValue(player.id)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(
                            photoUri = player.photoUri,
                            playerName = player.name,
                            size = 32.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = player.name,
                            modifier = Modifier.weight(1f)
                        )
                        Text("$count ${if (count > 1) "votes" else "vote"}")
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredGameContent(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

@Composable
private fun ScrollingGameContent(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

/** Carte DA : coins arrondis 20.dp, élévation légère, fond nuit surélevé. */
@Composable
private fun UndercoverCard(
    modifier: Modifier = Modifier,
    containerColor: Color = UndercoverPalette.NightSurface,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = border,
        content = content
    )
}

/**
 * Émoji de rôle dans un badge circulaire teinté de la couleur du rôle :
 * l'émoji natif garde ses couleurs, le halo porte l'accent du rôle.
 */
@Composable
private fun RoleEmojiBadge(
    emoji: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.5.dp, color.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(text = emoji, fontSize = 22.sp)
    }
}

@Composable
private fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
    }
}

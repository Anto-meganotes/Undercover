package com.meganotes.undercover.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.meganotes.undercover.game.GamePhase

/**
 * Phases dont l'écran est privé : son contenu (mot secret révélé, vote
 * secret, verdict secret de la Déesse, choix secret de la Vengeuse,
 * devinette finale) ne doit pas fuiter par capture d'écran ou partage.
 * Toutes les autres phases (configuration, inscription, indices, résultats
 * publics…) restent capturables.
 */
internal fun GamePhase.blocksScreenshots(): Boolean = when (this) {
    GamePhase.WORD_REVEAL,
    GamePhase.VOTE,
    GamePhase.GODDESS_VERDICT,
    GamePhase.VENGEANCE,
    GamePhase.FINAL_GUESS -> true
    else -> false
}

/**
 * Applique [WindowManager.LayoutParams.FLAG_SECURE] à la fenêtre de
 * l'activité quand la phase courante est privée, et le retire sinon : seules
 * les révélations secrètes bloquent les captures, le reste de l'app reste
 * capturable. Le flag est retiré à la disposition de l'effet (changement de
 * phase ou destruction de la composition), donc jamais laissé posé sur un
 * écran public.
 */
@Composable
internal fun ScreenshotSecurityEffect(phase: GamePhase?) {
    val context = LocalContext.current
    DisposableEffect(context, phase) {
        val window = context.findActivity()?.window
        if (phase != null && phase.blocksScreenshots()) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/** Retrouve l'activité derrière d'éventuels ContextWrapper (thème, etc.). */
private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

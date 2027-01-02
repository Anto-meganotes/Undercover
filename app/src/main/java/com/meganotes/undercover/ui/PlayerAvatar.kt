package com.meganotes.undercover.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meganotes.undercover.ui.theme.UndercoverPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cible de décodage (px) : couvre un avatar de 96 dp sur un écran xxxhdpi. */
private const val AVATAR_DECODE_TARGET_PX = 384

/**
 * Avatar rond d'un joueur : sa photo de profil quand [photoUri] est
 * renseignée et lisible, sinon une initiale générique sur fond lavande.
 * Le décodage est rééchantillonné et mené hors du thread principal ; une
 * URI illisible (fichier supprimé, par exemple) retombe sur l'initiale
 * sans planter. Utilisé dans les écrans de vote, de résultats et de fin.
 *
 * Gestion mémoire : les bitmaps décodés ne sont pas recyclés explicitement.
 * Depuis l'API 26 (minSdk du projet), les pixels sont alloués en mémoire
 * native et libérés par le GC ; un recycle() eager risquerait de toucher un
 * bitmap encore dessiné par une composition en cours. Le state est indexé
 * par [photoUri] (remember(photoUri)) : au changement, l'ancien bitmap
 * devient immédiatement inatteignable et ramassable.
 */
@Composable
fun PlayerAvatar(
    photoUri: String?,
    playerName: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var photo by remember(photoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photoUri, context) {
        photo = if (photoUri == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                decodeAvatar(context.contentResolver, Uri.parse(photoUri))
            }
        }
    }
    val bitmap = photo
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(UndercoverPalette.LavenderContainer)
            .border(1.5.dp, UndercoverPalette.Lavender.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Photo de $playerName",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = playerName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = UndercoverPalette.OnLavenderContainer,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.4f).sp
            )
        }
    }
}

/**
 * Décodage rééchantillonné (puissance de deux) d'une photo privée.
 * Les photos importées par ProfilePhotoStore sont réencodées sans EXIF :
 * BitmapFactory suffit à l'affichage, sur tous les niveaux d'API.
 */
internal fun decodeAvatar(resolver: ContentResolver, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    try {
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: return null
    } catch (error: Exception) {
        return null
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= AVATAR_DECODE_TARGET_PX &&
        bounds.outHeight / (sample * 2) >= AVATAR_DECODE_TARGET_PX
    ) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return try {
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        }
    } catch (error: Exception) {
        null
    }
}

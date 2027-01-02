package com.meganotes.undercover.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.meganotes.undercover.data.ProfilePhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sélecteur de photo de profil pour l'inscription individuelle.
 *
 * Une seule voie : la capture via l'application appareil photo
 * (MediaStore.ACTION_IMAGE_CAPTURE, permission CAMÉRA demandée à l'exécution,
 * fichier temporaire privé exposé par FileProvider avec grants de
 * lecture/écriture). La capture est réencodée dans le stockage privé de
 * l'app (ProfilePhotoStore) et le fichier temporaire est supprimé.
 *
 * Seule l'URI du fichier privé est remontée via [onPhotoChosen] — jamais de
 * bitmap — pour persistance dans GameState (SavedStateHandle). Si le
 * fichier temporaire de capture est inexploitable, l'image rendue par
 * l'app photo dans result.data sert de repli ; à défaut, un message
 * d'erreur explicite est affiché au lieu d'abandonner silencieusement.
 */
@Composable
fun ProfilePhotoPicker(
    photoUri: String?,
    playerName: String,
    onPhotoChosen: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { ProfilePhotoStore(context) }
    // Saveable : une rotation pendant la capture ne perd pas l'URI du
    // fichier temporaire (sinon le callback ne pourrait plus le supprimer).
    var pendingCaptureUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }

    /** Supprime le fichier privé d'une URI de ce store, hors thread principal. */
    fun deletePrivately(uri: Uri) {
        scope.launch {
            withContext(Dispatchers.IO) { store.delete(uri) }
        }
    }

    /**
     * Importe la capture dans le stockage privé, supprime le fichier
     * temporaire (dans tous les cas, même si l'import échoue) puis remet
     * l'URI privée via [onPhotoChosen]. Si l'import de [source] échoue,
     * [fallback] (image rendue par l'app photo dans result.data) est tentée
     * avant d'afficher une erreur. La suppression de [source] est sans
     * effet sur une URI externe (garde-fou d'autorité de ProfilePhotoStore).
     */
    fun deliverImported(source: Uri, fallback: Uri? = null) {
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                val result = store.importPhoto(source)
                store.delete(source)
                if (result == null && fallback != null && fallback != source) {
                    store.importPhoto(fallback)
                } else {
                    result
                }
            }
            if (imported != null) {
                errorMessage = null
                // L'ancienne photo est remplacée : son fichier privé est
                // supprimé une fois la nouvelle URI persistée.
                val replaced = replacedPhotoToDelete(photoUri, imported.toString())
                onPhotoChosen(imported.toString())
                if (replaced != null) {
                    deletePrivately(Uri.parse(replaced))
                }
            } else {
                errorMessage = "Impossible de lire cette image. Réessaie avec une autre photo."
            }
        }
    }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val captureUri = pendingCaptureUri
        pendingCaptureUri = null
        if (result.resultCode == Activity.RESULT_OK) {
            // Source de vérité : le fichier temporaire visé par
            // EXTRA_OUTPUT. Repli : certaines apps photo rendent l'image
            // dans result.data au lieu d'y écrire, ou le temporaire a été
            // perdu (processus recréé pendant la capture) — dans tous les
            // cas on ne doit pas abandonner silencieusement : sans
            // onPhotoChosen, l'avatar resterait indéfiniment sur l'initiale.
            val source = captureUri ?: result.data?.data
            if (source != null) {
                deliverImported(source, fallback = result.data?.data)
            } else {
                errorMessage = "La photo n'a pas pu être récupérée. Réessaie."
            }
        } else {
            // Capture annulée : le fichier temporaire est supprimé.
            if (captureUri != null) deletePrivately(captureUri)
        }
    }

    /** Ouvre l'appareil photo sur un fichier privé neuf (créé hors thread principal). */
    fun launchCamera() {
        scope.launch {
            val captureUri = withContext(Dispatchers.IO) {
                runCatching { store.createCaptureUri() }.getOrNull()
            }
            if (captureUri == null) {
                errorMessage = "Impossible de préparer le fichier photo."
                return@launch
            }
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, captureUri)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                // Certains clients photo exigent le grant via ClipData.
                clipData = ClipData.newRawUri("profile_photo", captureUri)
            }
            pendingCaptureUri = captureUri
            try {
                captureLauncher.launch(intent)
            } catch (error: Exception) {
                pendingCaptureUri = null
                deletePrivately(captureUri)
                errorMessage = "Aucune application appareil photo ne peut être ouverte."
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            errorMessage =
                "Permission caméra refusée : autorise l’accès dans les réglages pour prendre une photo."
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PlayerAvatar(photoUri = photoUri, playerName = playerName, size = 96.dp)
        OutlinedButton(
            onClick = {
                errorMessage = null
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    launchCamera()
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Prendre une photo")
        }
        if (photoUri != null) {
            TextButton(
                onClick = {
                    // Retrait : l'URI est effacée de l'état, puis le fichier
                    // privé est supprimé.
                    val removed = photoUri
                    onPhotoChosen(null)
                    deletePrivately(Uri.parse(removed))
                }
            ) {
                Text("Retirer la photo")
            }
        }
        errorMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * URI de l'ancienne photo à supprimer après un remplacement par une
 * nouvelle importée : null s'il n'y avait pas de photo précédente, ou si
 * la nouvelle URI est identique à l'ancienne (le fichier est alors encore
 * référencé et ne doit pas être supprimé). Fonction pure extraite pour
 * être testable hors Android.
 */
internal fun replacedPhotoToDelete(previous: String?, imported: String): String? =
    if (previous != null && previous != imported) previous else null

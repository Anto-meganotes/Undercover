package com.meganotes.undercover.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Stockage privé des photos de profil.
 *
 * Les images vivent dans [Context.getFilesDir]/profile_photos et ne sont
 * exposées que via le FileProvider de l'app (authority
 * « <packageName>.fileprovider », voir AndroidManifest et res/xml/file_paths).
 * Seule l'URI d'un fichier privé est persistée (Player.photoUri, donc
 * GameState dans le SavedStateHandle) — jamais de bitmap.
 *
 * À l'import d'une capture appareil photo, l'image est
 * décodée en tenant compte de l'orientation EXIF (ImageDecoder sur API 28+,
 * qui l'applique nativement), rééchantillonnée à [MAX_DIMENSION_PX] puis
 * réencodée en JPEG sans métadonnées : les fichiers restent légers et
 * l'affichage ultérieur n'a plus à gérer l'orientation. Sur API 26-27
 * (repli BitmapFactory), l'orientation EXIF n'est pas appliquée.
 *
 * Toutes les méthodes font des I/O : à appeler hors du thread principal.
 */
class ProfilePhotoStore(private val context: Context) {

    private val directory: File
        get() = File(context.filesDir, DIRECTORY_NAME).apply { mkdirs() }

    private val authority: String
        get() = "${context.packageName}$AUTHORITY_SUFFIX"

    /**
     * Crée le fichier cible d'une capture appareil photo et retourne son URI
     * FileProvider. Les captures abandonnées (processus tué en pleine
     * capture) sont nettoyées au passage, mais seulement les plus anciennes
     * ([CAPTURE_MAX_AGE_MS]) : un résultat de capture peut être redistribué
     * après la mort du processus et référencer un fichier temporaire encore
     * récent, qu'il ne faut pas supprimer avant son import. Le fichier
     * temporaire est à supprimer (via [delete]) après import ou en cas
     * d'annulation.
     */
    fun createCaptureUri(): Uri {
        val oldestKeptMs = System.currentTimeMillis() - CAPTURE_MAX_AGE_MS
        directory.listFiles { file -> file.name.startsWith(CAPTURE_PREFIX) }
            ?.forEach { file ->
                if (file.lastModified() < oldestKeptMs) file.delete()
            }
        val file = File(directory, "$CAPTURE_PREFIX${uniqueSuffix()}.jpg")
        file.createNewFile()
        return FileProvider.getUriForFile(context, authority, file)
    }

    /**
     * Importe une capture (URI du fichier temporaire créé par
     * [createCaptureUri]) dans le stockage privé : décodage,
     * rééchantillonnage et réencodage JPEG. Retourne l'URI FileProvider du
     * fichier privé créé, ou null si la source est illisible ou si
     * l'encodage échoue (aucun fichier invalide ne fuit dans ce cas).
     */
    fun importPhoto(source: Uri): Uri? {
        val decoded = decode(source) ?: return null
        val scaled = scaleToFit(decoded, MAX_DIMENSION_PX)
        try {
            val file = File(directory, "player_${uniqueSuffix()}.jpg")
            val encoded = try {
                FileOutputStream(file).use { output ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
                }
            } catch (error: Exception) {
                false
            }
            if (!encoded) {
                // Encodage incomplet : ne jamais persister un fichier invalide.
                file.delete()
                return null
            }
            return FileProvider.getUriForFile(context, authority, file)
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    /**
     * Supprime le fichier privé désigné par une URI de ce store (best effort).
     * Garde-fou : seule une URI de l'authority FileProvider de l'app est
     * touchée — une URI externe (galerie, autre app) n'est jamais supprimée.
     */
    fun delete(uri: Uri) {
        if (uri.authority != authority) return
        runCatching { context.contentResolver.delete(uri, null, null) }
    }

    private fun decode(source: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val imageSource = ImageDecoder.createSource(context.contentResolver, source)
            ImageDecoder.decodeBitmap(imageSource) { decoder, info, _ ->
                // Bitmap logiciel : requis pour le rééchantillonnage par Matrix.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // Échantillonnage en puissance de deux pour borner la mémoire,
                // demandé dans le callback d'en-tête (seul moment autorisé).
                val width = info.size.width
                val height = info.size.height
                if (width > 0 && height > 0) {
                    val largest = maxOf(width, height)
                    var sample = 1
                    while (largest / (sample * 2) >= MAX_DIMENSION_PX) sample *= 2
                    if (sample > 1) decoder.setTargetSampleSize(sample)
                }
            }
        } else {
            decodeWithFactory(source)
        }
    } catch (error: Exception) {
        null
    }

    /** Repli API 26-27 : BitmapFactory (l'orientation EXIF n'est pas appliquée). */
    private fun decodeWithFactory(source: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_DIMENSION_PX &&
            bounds.outHeight / (sample * 2) >= MAX_DIMENSION_PX
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(source)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        }
    }

    /** Réduit l'image pour que sa plus grande dimension vienne à maxDimensionPx. */
    private fun scaleToFit(bitmap: Bitmap, maxDimensionPx: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDimensionPx) return bitmap
        val scale = maxDimensionPx.toFloat() / largest
        val matrix = Matrix().apply { postScale(scale, scale) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun uniqueSuffix(): String =
        "${System.currentTimeMillis()}_${(1000..9999).random()}"

    companion object {
        private const val DIRECTORY_NAME = "profile_photos"
        private const val AUTHORITY_SUFFIX = ".fileprovider"
        private const val CAPTURE_PREFIX = "capture_"

        /** Âge maximal (ms) d'un fichier temporaire de capture conservé. */
        private const val CAPTURE_MAX_AGE_MS = 60 * 60 * 1000L

        /** Plus grande dimension (px) des photos stockées. */
        const val MAX_DIMENSION_PX = 512

        private const val JPEG_QUALITY = 85
    }
}

package com.zettelium.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.zettelium.app.parser.Attachments
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/** Lecture (orientation EXIF comprise), réduction, import et renommage des images d'un dépôt. */
object ImageFiles {
    const val MAX_SIDE = 4096

    /** Bitmap dont le grand côté ne dépasse pas [maxSide], redressé selon l'EXIF. */
    fun decode(bytes: ByteArray, maxSide: Int = 2048): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val matrix = Matrix()
        when (runCatching { ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            2 -> matrix.setScale(-1f, 1f)
            3 -> matrix.setRotate(180f)
            4 -> matrix.setScale(1f, -1f)
            5 -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            6 -> matrix.setRotate(90f)
            7 -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            8 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun decode(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { decode(it, maxSide) }
    }.getOrNull()

    /** Largeur et hauteur affichées (EXIF compris), sans décoder l'image ; `null` si illisible. */
    fun dimensions(bytes: ByteArray): Pair<Int, Int>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val orientation = runCatching { ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
        return if (orientation in 5..8) bounds.outHeight to bounds.outWidth else bounds.outWidth to bounds.outHeight
    }

    /**
     * Version d'au plus [maxBytes] (JPEG, ou PNG si [png]) ; `null` si impossible. Pas pour les GIF.
     * [maxSide] > 0 : grand côté ramené à [maxSide] pixels, un seul encodage, [maxBytes] ignoré.
     */
    fun shrink(bytes: ByteArray, png: Boolean, maxBytes: Int, maxSide: Int = 0): ByteArray? {
        var bitmap = decode(bytes, MAX_SIDE) ?: return null
        val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        if (maxSide > 0) {
            val (width, height) = Attachments.fitSide(bitmap.width, bitmap.height, maxSide)
            if (width != bitmap.width) bitmap = Bitmap.createScaledBitmap(bitmap, width, height, true)
            return ByteArrayOutputStream().also { bitmap.compress(format, 85, it) }.toByteArray()
        }
        repeat(10) {
            val out = ByteArrayOutputStream()
            bitmap.compress(format, 85, out)
            if (out.size() <= maxBytes) return out.toByteArray()
            val ratio = (sqrt(maxBytes.toDouble() / out.size()) * 0.95).coerceAtMost(0.9)
            bitmap = Bitmap.createScaledBitmap(
                bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true,
            )
        }
        return null
    }

    /**
     * Écrit une image importée pour la note du dossier [noteFolder] et renvoie le chemin à mettre
     * dans la note (relatif), `null` en cas d'échec. [idBase] non nul : nom `idBase.NN.ext`.
     */
    fun import(
        context: Context,
        access: SafRepositoryAccess,
        noteFolder: String,
        bytes: ByteArray,
        stem: String,
        ext: String,
        mimeType: String,
        idBase: String?,
    ): String? {
        val inMedia = AppSettings.getInstance(context).imageLocation.value == "media"
        val folder = if (inMedia) Attachments.MEDIA_DIR else noteFolder
        if (inMedia && access.ensureRootFolder(folder) == null) return null
        val documentId = access.folderDocumentId(folder) ?: return null
        val taken = access.childNames(documentId)
        val name = if (idBase != null) Attachments.indexedName(idBase, ext, taken) else Attachments.freeName(stem, ext, taken)
        val saved = access.copyFileInto(folder, name, mimeType, ByteArrayInputStream(bytes)) ?: return null
        return Attachments.relativePath(noteFolder, folder, saved)
    }

    /**
     * Renomme des images ([renames] : chemin relatif au dépôt -> nouveau nom) sans jamais écraser.
     * Renvoie ceux réellement faits, avec le nom effectivement donné.
     */
    fun renameFiles(context: Context, access: SafRepositoryAccess, renames: Map<String, String>): Map<String, String> {
        val done = LinkedHashMap<String, String>()
        for ((path, newName) in renames) {
            val folder = path.substringBeforeLast('/', "")
            val files = access.folderFiles(folder)
            val uri = files[path.substringAfterLast('/')] ?: continue
            if (files.keys.any { it.equals(newName, ignoreCase = true) }) continue
            val renamed = runCatching {
                android.provider.DocumentsContract.renameDocument(context.contentResolver, uri, newName)
            }.getOrNull()
            // Le fournisseur peut suffixer le nom : les liens suivent le nom réel.
            if (renamed != null) done[path] = DocumentFile.fromSingleUri(context, renamed)?.name ?: newName
        }
        return done
    }
}

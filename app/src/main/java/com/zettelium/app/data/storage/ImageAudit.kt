package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import com.zettelium.app.crypto.NoteCrypto
import com.zettelium.app.parser.Attachments

/**
 * Images d'un dépôt et notes qui les citent : pour effacer une image à la main et repérer les
 * images orphelines. Lit les fichiers par SAF (pas l'index Room, qui peut être périmé).
 */
object ImageAudit {
    class ImageInfo(val path: String, val uri: Uri, val sizeBytes: Long) {
        val name: String get() = path.substringAfterLast('/')
    }

    /**
     * [usage] : nom normalisé ([Attachments.normalizedName]) -> chemins des notes qui le citent.
     * [encrypted] : notes avec un bloc chiffré ; [unreadable] : illisibles, binaires ou trop grosses.
     */
    class Result(val images: List<ImageInfo>, val usage: Map<String, List<String>>, val noteCount: Int, val encrypted: Int, val unreadable: Int) {
        fun usedBy(image: ImageInfo, exceptNote: String? = null): List<String> =
            usage[Attachments.normalizedName(image.name)].orEmpty().filter { it != exceptNote }

        val orphans: List<ImageInfo> get() = images.filter { usage[Attachments.normalizedName(it.name)].isNullOrEmpty() }
    }

    private const val MAX_NOTE_BYTES = 4L * 1024 * 1024

    /** `null` si [cancelled]. [progress] reçoit le nombre de notes lues. */
    fun scan(context: Context, access: SafRepositoryAccess, progress: (Int) -> Unit = {}, cancelled: () -> Boolean = { false }): Result? {
        val found = access.scanImagesAndNotes()
        val usage = HashMap<String, MutableList<String>>()
        var encrypted = 0
        var unreadable = 0
        for ((index, note) in found.notes.withIndex()) {
            if (cancelled()) return null
            val path = if (note.folderPath.isEmpty()) note.name else "${note.folderPath}/${note.name}"
            val text = if (note.sizeBytes > MAX_NOTE_BYTES) null else runCatching { SafRepositoryAccess.readDocument(context, note.uri) }.getOrNull()
            if (text == null || Attachments.looksBinary(text)) {
                unreadable++
            } else {
                if (NoteCrypto.findEncryptedBlock(text) != null) encrypted++
                for (name in Attachments.mentionedImageNames(text)) usage.getOrPut(name) { ArrayList() }.add(path)
            }
            progress(index + 1)
        }
        return Result(found.images.map { ImageInfo(it.path, it.uri, it.sizeBytes) }, usage, found.notes.size, encrypted, unreadable)
    }
}

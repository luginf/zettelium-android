package com.zettelium.app.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Polices importées par l'utilisateur (Réglages > importer une police), copiées dans le
 * stockage privé de l'app (`filesDir/fonts/`, pas dans un dépôt de notes). Une police
 * importée est référencée par `"custom:<nom de fichier>"` dans les réglages de police
 * (éditeur et aperçu), à côté des alias génériques de [EDITOR_FONTS].
 */
object CustomFonts {
    const val PREFIX = "custom:"
    private val EXTENSIONS = setOf("ttf", "otf", "ttc")
    private val cache = HashMap<String, Typeface>()

    private fun dir(context: Context) = File(context.filesDir, "fonts")

    fun list(context: Context): List<String> =
        dir(context).listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.map { it.name }?.sorted() ?: emptyList()

    fun familyName(fileName: String) = PREFIX + fileName

    fun label(fileName: String) = fileName.substringBeforeLast('.')

    /** Copie la police choisie ; renvoie son nom de fichier, ou `null` si invalide/illisible. */
    fun import(context: Context, uri: Uri): String? {
        val displayName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
        val name = displayName.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        if (name.substringAfterLast('.', "").lowercase() !in EXTENSIONS) return null
        val fontsDir = dir(context).apply { mkdirs() }
        val tmp = File(fontsDir, "$name.tmp")
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                ?: return null
            if (loadTypeface(tmp) == null) return null
            val target = File(fontsDir, name)
            target.delete()
            if (!tmp.renameTo(target)) return null
            cache.remove(name)
            name
        }.getOrNull().also { tmp.delete() }
    }

    private fun loadTypeface(file: File): Typeface? =
        if (android.os.Build.VERSION.SDK_INT >= 26) Typeface.Builder(file).build()
        else runCatching { Typeface.createFromFile(file) }.getOrNull()

    fun delete(context: Context, fileName: String) {
        File(dir(context), fileName).delete()
        cache.remove(fileName)
    }

    /** `null` si [familyName] n'est pas une police importée, ou si son fichier est absent/illisible. */
    fun customTypeface(context: Context, familyName: String): Typeface? {
        if (!familyName.startsWith(PREFIX)) return null
        val name = familyName.removePrefix(PREFIX)
        return cache[name] ?: File(dir(context), name).takeIf { it.isFile }
            ?.let { loadTypeface(it) }?.also { cache[name] = it }
    }

    /** Alias générique ou police importée ; monospace si la police importée a disparu. */
    fun typeface(context: Context, familyName: String): Typeface =
        if (familyName.startsWith(PREFIX)) customTypeface(context, familyName) ?: Typeface.MONOSPACE
        else Typeface.create(familyName, Typeface.NORMAL)
}

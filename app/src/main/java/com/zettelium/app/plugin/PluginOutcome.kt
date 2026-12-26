package com.zettelium.app.plugin

// Choix proposé par un greffon (Plugin.choices) avant son exécution.
data class PluginChoice(val id: String, val label: String)

// Ce que Plugin.action peut produire (contrat v2, voir zettelium-plugins/CLAUDE.md).
sealed interface PluginOutcome {
    /** Le greffon exige un Zettelium plus récent (voir [PluginApi]) : il n'a pas été exécuté. */
    data object NeedsNewerApp : PluginOutcome

    // Texte de remplacement de la note (contrat v1, marqueur de curseur éventuel inclus).
    data class Replace(val text: String) : PluginOutcome

    // Simple message à afficher, la note n'est pas modifiée.
    data class Message(val text: String) : PluginOutcome

    // Image faite de modules noir/blanc ("1"/"0") : [bars] = une seule ligne étirée en
    // hauteur (code-barres), sinon matrice de modules carrés (QR code).
    data class Display(val bars: Boolean, val title: String, val caption: String, val modules: List<String>) : PluginOutcome

    // Proposition de nouvelle note : nom sans extension, sélectionné à partir de [selectStart].
    data class NewNote(val name: String, val selectStart: Int) : PluginOutcome

    // Demande de renommage des images citées dans la note : [mode] `note`, `id` ou `free`.
    data class RenameImages(val mode: String) : PluginOutcome

    // Minuteur affiché dans l'éditeur (chronomètre, compte à rebours, pomodoro), voir PluginTimer.
    data class Timer(val spec: TimerSpec) : PluginOutcome

    // Contenu HTML (corps de page, scripts inline compris) à afficher dans une vue isolée sans
    // réseau (ex. partition ABC). Pas encore porté sur desktop/web.
    data class Html(val title: String, val html: String) : PluginOutcome
}

// Le script d'enveloppe côté JS (PluginHost) sérialise le résultat en lignes : "T\n<texte>",
// "M\n<message>" ou "D\n<kind>\n<titre>\n<légende>\n<ligne de modules>..." ou "H\n<titre>\n<html>".
fun parsePluginOutput(raw: String?): PluginOutcome? {
    if (raw == null) return null
    val newline = raw.indexOf('\n')
    if (newline < 0) return null
    val body = raw.substring(newline + 1)
    return when (raw.substring(0, newline)) {
        "T" -> PluginOutcome.Replace(body)
        "M" -> PluginOutcome.Message(body)
        "C" -> parseTimerSpec(body)?.let { PluginOutcome.Timer(it) }
        "R" -> if (body == "note" || body == "id" || body == "free") PluginOutcome.RenameImages(body) else null
        "N" -> {
            val startEnd = body.indexOf('\n')
            if (startEnd < 0) return null
            val start = body.substring(0, startEnd).toIntOrNull() ?: return null
            val name = body.substring(startEnd + 1).trim()
            // Un nom, pas un chemin : la note reste dans le dossier courant.
            if (name.isEmpty() || name.startsWith(".") || name.contains('/') || name.contains('\\')) return null
            PluginOutcome.NewNote(name, start.coerceIn(0, name.length))
        }
        "D" -> {
            val lines = body.split('\n')
            if (lines.size < 4) return null
            val modules = lines.drop(3).filter { it.isNotEmpty() && it.all { c -> c == '0' || c == '1' } }
            if (modules.isEmpty()) return null
            PluginOutcome.Display(lines[0] == "bars", lines[1], lines[2], modules)
        }
        "H" -> {
            val titleEnd = body.indexOf('\n')
            if (titleEnd < 0 || body.length == titleEnd + 1) return null
            PluginOutcome.Html(body.substring(0, titleEnd), body.substring(titleEnd + 1))
        }
        else -> null
    }
}

// "id<TAB>libellé" par ligne (voir CHOICES_SCRIPT dans PluginHost).
fun parsePluginChoices(raw: String?): List<PluginChoice> =
    raw.orEmpty().lines().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0) null else PluginChoice(line.substring(0, tab), line.substring(tab + 1).ifBlank { line.substring(0, tab) })
    }

// [name] complété par la première extension configurée s'il n'en porte aucune.
fun withNoteExtension(name: String, extensions: List<String>): String =
    if (extensions.any { name.endsWith(it, ignoreCase = true) }) name else name + extensions.first()

// Premier nom libre à partir de [name], en incrémentant son numéro final (x01, x02...).
// [existing] = noms de fichiers du dossier, en minuscules.
fun freeNoteName(name: String, existing: Set<String>, extensions: List<String>): String {
    val digits = name.takeLastWhile { it.isDigit() }
    if (digits.isEmpty() || digits.length > 9) return name
    val stem = name.dropLast(digits.length)
    var number = digits.toInt()
    var candidate = name
    while (withNoteExtension(candidate, extensions).lowercase() in existing) {
        candidate = stem + (++number).toString().padStart(digits.length, '0')
    }
    return candidate
}

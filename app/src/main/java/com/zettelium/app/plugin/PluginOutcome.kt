package com.zettelium.app.plugin

// Choix proposé par un greffon (Plugin.choices) avant son exécution.
data class PluginChoice(val id: String, val label: String)

// Ce que Plugin.action peut produire (contrat v2, voir zettelium-plugins/CLAUDE.md).
sealed interface PluginOutcome {
    // Texte de remplacement de la note (contrat v1, marqueur de curseur éventuel inclus).
    data class Replace(val text: String) : PluginOutcome

    // Simple message à afficher, la note n'est pas modifiée.
    data class Message(val text: String) : PluginOutcome

    // Image faite de modules noir/blanc ("1"/"0") : [bars] = une seule ligne étirée en
    // hauteur (code-barres), sinon matrice de modules carrés (QR code).
    data class Display(val bars: Boolean, val title: String, val caption: String, val modules: List<String>) : PluginOutcome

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

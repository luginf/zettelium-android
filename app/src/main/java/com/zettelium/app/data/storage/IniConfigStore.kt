package com.zettelium.app.data.storage

/**
 * Format `.ini` minimal (une section, lignes `clé = valeur`, commentaires `#`) — porté
 * (le format texte, pas le mécanisme d'accès disque) de `writhdeck-android/writhdeck.ini`
 * : ce dernier utilise `java.io.File` sur un dossier fixe, explicitement interdit ici
 * (CLAUDE.md, "Ne jamais faire") — voir [DurableConfigSync] pour l'écriture réelle via
 * SAF dans le dépôt primaire.
 */
object IniConfigStore {
    private const val SECTION_HEADER = "[settings]"

    /** Booléens écrits `yes`/`no` (convention commune aux ports) ; `true`/`false` restent lus. */
    fun yesNo(value: Boolean): String = if (value) "yes" else "no"

    fun bool(value: String?): Boolean? = when (value?.trim()?.lowercase()) {
        "yes", "true", "1", "on" -> true
        "no", "false", "0", "off" -> false
        else -> null
    }

    fun write(settings: Map<String, String>): String {
        val sb = StringBuilder()
        sb.append(SECTION_HEADER).append('\n')
        settings.forEach { (key, value) -> sb.append(key).append(" = ").append(value.iniEscape()).append('\n') }
        return sb.toString()
    }

    fun parse(text: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("[")) return@forEach
            val separator = line.indexOf('=')
            if (separator <= 0) return@forEach
            val key = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim().iniUnescape()
            result[key] = value
        }
        return result
    }

    private fun String.iniEscape(): String = replace("\\", "\\\\").replace("\n", "\\n")
    private fun String.iniUnescape(): String = replace("\\n", "\n").replace("\\\\", "\\")
}

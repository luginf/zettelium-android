package com.zettelium.app.plugin

/**
 * Niveau du contrat des greffons (liste des niveaux : zettelium-plugins/CLAUDE.md). Un greffon déclare
 * le niveau qu'il exige par `api: N`, lu comme texte (sans exécuter le script). À augmenter sur les
 * trois ports à chaque ajout au contrat.
 */
object PluginApi {
    const val CURRENT = 6

    private val pattern = Regex("""(?:^|[{,])\s*api\s*:\s*(\d{1,6})\b""", RegexOption.MULTILINE)

    /** 1 si le greffon ne déclare rien (greffons antérieurs à `api`). */
    fun required(source: String): Int = pattern.find(source)?.groupValues?.get(1)?.toInt() ?: 1

    /** Le greffon exige une version de Zettelium plus récente que celle-ci. */
    fun needsNewerApp(source: String): Boolean = required(source) > CURRENT
}

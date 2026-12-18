package com.zettelium.app.parser

/**
 * Balisage personnalisé (réglage "balisage préféré" = `custom`) : une table de délimiteurs
 * pour les styles en ligne, le titre et le commentaire. Les listes, tableaux, liens, images
 * et blocs de code restent ceux de txt2tags.
 *
 * [CustomSyntax.active] est lu par le parseur, la coloration, la table des matières et les
 * menus de mise en forme : une seule préférence pour toute l'application.
 */
data class CustomSyntaxConfig(
    val bold: String = "**",
    val italic: String = "//",
    val underline: String = "__",
    val strike: String = "--",
    val mono: String = "``",
    /** Caractère du titre : `=` en mode encadré (`== T ==`), `#` en mode préfixe (`## T`). */
    val headingMarker: String = "=",
    val headingPrefix: Boolean = false,
    /** Préfixe de ligne commentée ; vide = pas de commentaire. */
    val comment: String = "%",
) {
    fun encode(): String = listOf(bold, italic, underline, strike, mono, headingMarker, if (headingPrefix) "1" else "0", comment)
        .joinToString(SEP)

    /** Message d'erreur (clé i18n) si la table est inutilisable, sinon `null`. */
    fun validate(): String? {
        val styles = listOf(bold, italic, underline, strike, mono).filter { it.isNotEmpty() }
        if (styles.any { s -> s.any { it.isWhitespace() } }) return "custom.errSpace"
        if (styles.toSet().size != styles.size) return "custom.errDuplicate"
        if (headingMarker.length != 1 || headingMarker[0].isWhitespace()) return "custom.errHeading"
        if (comment.any { it.isWhitespace() }) return "custom.errSpace"
        return null
    }

    companion object {
        private const val SEP = "\u00A6"

        fun decode(s: String?): CustomSyntaxConfig {
            val p = s?.split(SEP) ?: return CustomSyntaxConfig()
            if (p.size < 8) return CustomSyntaxConfig()
            return CustomSyntaxConfig(p[0], p[1], p[2], p[3], p[4], p[5], p[6] == "1", p[7])
        }
    }
}

object CustomSyntax {
    class Compiled(val config: CustomSyntaxConfig) {
        val bold = inline(config.bold)
        val italic = inline(config.italic)
        val underline = inline(config.underline)
        val strike = inline(config.strike)
        val mono = inline(config.mono)
        /** Groupe 1 = marqueurs (longueur = niveau), groupe 2 = texte. */
        val heading: Regex = run {
            val m = classEscape(config.headingMarker[0])
            if (config.headingPrefix) Regex("""^($m{1,6})\s+(.*?)\s*$m*\s*$""")
            else Regex("""^ *($m{1,5})([^$m](?:.*[^$m])?)\1\s*$""")
        }
        /** Dans l'ordre de priorité de la coloration. */
        val markupRegexes: List<Regex> = listOfNotNull(bold, italic, underline, strike)
    }

    @Volatile
    var active: Compiled? = null
        private set

    /** `null` désactive le mode ; une table invalide le désactive aussi. */
    fun set(config: CustomSyntaxConfig?) {
        active = config?.takeIf { it.validate() == null }?.let { Compiled(it) }
    }

    fun bold(): String = active?.config?.bold ?: "**"
    fun underline(): String = active?.config?.underline ?: "__"
    fun strike(markdown: Boolean): String = active?.config?.strike ?: if (markdown) "~~" else "--"

    fun commentPrefix(): String? = active?.config?.comment?.takeIf { it.isNotEmpty() }

    private fun classEscape(c: Char): String = if (c.isLetterOrDigit()) c.toString() else "\\" + c

    private fun inline(d: String): Regex? {
        if (d.isEmpty()) return null
        if (d.length == 1) {
            val c = classEscape(d[0])
            return Regex("""(?<![\w\\$c])$c(?![\s$c])([^$c]*(?<![\s$c]))$c(?![\w$c])""")
        }
        val last = Regex.escape(d.last().toString())
        return Regex(Regex.escape(d) + """([^\s](?:.*?[^\s])?""" + last + "*)" + Regex.escape(d))
    }
}

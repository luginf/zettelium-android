package com.zettelium.app.parser

/**
 * Parseur inline txt2tags : transforme le texte d'une ligne logique
 * (paragraphe, item de liste, cellule de tableau, titre...) en liste
 * d'[Inline]. Fonctionne par recherche du construit reconnu le plus à
 * gauche parmi tous les types (lien-marque, image, autolien, mono/raw/tagged,
 * gras/italique/souligné/barré), pour permettre l'imbrication (gras
 * contenant de l'italique, etc.) — contrairement au moteur txt2tags
 * d'origine qui masque/démasque passe par passe, mais avec le même résultat
 * pour la syntaxe usuelle.
 *
 * Cas "répétition gourmande" (`****bold****` -> gras contenant le texte
 * littéral `**bold**`, pas un gras imbriqué dans un gras) : quand on reparse
 * le contenu capturé d'une marque, cette même marque est exclue de la
 * recherche à ce niveau de récursion — sinon `**bold**` capturé par le
 * `**` externe serait aussitôt réinterprété comme un gras imbriqué. Les
 * autres types de marque restent pleinement actifs (imbrication
 * gras/italique normale).
 */
object Txt2TagsInline {
    /** [markdown] (réglage "balisage préféré") : `*italique*`/`~~barré~~` à la place de `//`,
     *  `--` et des marques propres à txt2tags (`""`, `''`). */
    fun parse(text: String, exclude: Regex? = null, markdown: Boolean = false): List<Inline> {
        if (text.isEmpty()) return emptyList()
        val result = mutableListOf<Inline>()
        var pos = 0
        while (pos < text.length) {
            val remaining = text.substring(pos)
            val candidate = findEarliest(remaining, exclude, markdown)
            if (candidate == null) {
                result.add(Text(remaining))
                break
            }
            if (candidate.range.first > 0) {
                result.add(Text(remaining.substring(0, candidate.range.first)))
            }
            result.add(candidate.inline)
            pos += candidate.range.last + 1
        }
        return coalesceText(result)
    }

    private data class Candidate(val range: IntRange, val inline: Inline)

    private fun findEarliest(text: String, exclude: Regex?, markdown: Boolean): Candidate? {
        var best: Candidate? = null
        fun consider(regex: Regex, range: IntRange?, build: () -> Inline) {
            if (range == null || regex === exclude) return
            if (best == null || range.first < best!!.range.first) {
                best = Candidate(range, build())
            }
        }

        Txt2TagsRegexes.zkLink.find(text)?.let { m ->
            consider(Txt2TagsRegexes.zkLink, m.range) {
                ZkLink(target = m.namedGroup(Txt2TagsRegexes.zkLink, "target") ?: "", zkId = m.namedGroup(Txt2TagsRegexes.zkLink, "zkId") ?: "")
            }
        }
        Txt2TagsRegexes.hashTag.find(text)?.let { m ->
            consider(Txt2TagsRegexes.hashTag, m.range) { HashTag(m.namedGroup(Txt2TagsRegexes.hashTag, "name") ?: "") }
        }
        Txt2TagsRegexes.linkmark.find(text)?.let { m ->
            consider(Txt2TagsRegexes.linkmark, m.range) {
                val label = m.namedGroup(Txt2TagsRegexes.linkmark, "label") ?: ""
                val target = m.namedGroup(Txt2TagsRegexes.linkmark, "link") ?: ""
                Link(parse(label, markdown = markdown), target)
            }
        }
        Txt2TagsRegexes.img.find(text)?.let { m ->
            consider(Txt2TagsRegexes.img, m.range) { Image(m.namedGroup(Txt2TagsRegexes.img, "path") ?: "") }
        }
        Txt2TagsRegexes.markdownImg.find(text)?.let { m ->
            consider(Txt2TagsRegexes.markdownImg, m.range) { Image(m.namedGroup(Txt2TagsRegexes.markdownImg, "path") ?: m.namedGroup(Txt2TagsRegexes.markdownImg, "apath") ?: "") }
        }
        Txt2TagsRegexes.link.find(text)?.let { m ->
            consider(Txt2TagsRegexes.link, m.range) { Link(listOf(Text(m.value)), m.value) }
        }
        val custom = CustomSyntax.active
        if (custom != null) {
            fun style(regex: Regex?, build: (List<Inline>) -> Inline) {
                regex ?: return
                regex.find(text)?.let { m -> consider(regex, m.range) { build(parse(m.groupValues[1], regex, markdown)) } }
            }
            custom.mono?.let { regex -> regex.find(text)?.let { m -> consider(regex, m.range) { Mono(m.groupValues[1]) } } }
            style(custom.bold) { Bold(it) }
            style(custom.underline) { Underline(it) }
            style(custom.italic) { Italic(it) }
            style(custom.strike) { Strike(it) }
            return best
        }
        Txt2TagsRegexes.fontMono.find(text)?.let { m ->
            consider(Txt2TagsRegexes.fontMono, m.range) { Mono(m.groupValues[1]) }
        }
        Txt2TagsRegexes.fontBold.find(text)?.let { m ->
            consider(Txt2TagsRegexes.fontBold, m.range) { Bold(parse(m.groupValues[1], Txt2TagsRegexes.fontBold, markdown)) }
        }
        Txt2TagsRegexes.fontUnderline.find(text)?.let { m ->
            consider(Txt2TagsRegexes.fontUnderline, m.range) { Underline(parse(m.groupValues[1], Txt2TagsRegexes.fontUnderline, markdown)) }
        }
        if (markdown) {
            Txt2TagsRegexes.markdownItalic.find(text)?.let { m ->
                consider(Txt2TagsRegexes.markdownItalic, m.range) { Italic(parse(m.groupValues[1], Txt2TagsRegexes.markdownItalic, markdown)) }
            }
            Txt2TagsRegexes.markdownStrike.find(text)?.let { m ->
                consider(Txt2TagsRegexes.markdownStrike, m.range) { Strike(parse(m.groupValues[1], Txt2TagsRegexes.markdownStrike, markdown)) }
            }
        } else {
            Txt2TagsRegexes.raw.find(text)?.let { m ->
                consider(Txt2TagsRegexes.raw, m.range) { RawInline(m.groupValues[1]) }
            }
            Txt2TagsRegexes.tagged.find(text)?.let { m ->
                consider(Txt2TagsRegexes.tagged, m.range) { TaggedInline(m.groupValues[1]) }
            }
            Txt2TagsRegexes.fontItalic.find(text)?.let { m ->
                consider(Txt2TagsRegexes.fontItalic, m.range) { Italic(parse(m.groupValues[1], Txt2TagsRegexes.fontItalic, markdown)) }
            }
            Txt2TagsRegexes.fontStrike.find(text)?.let { m ->
                consider(Txt2TagsRegexes.fontStrike, m.range) { Strike(parse(m.groupValues[1], Txt2TagsRegexes.fontStrike, markdown)) }
            }
        }
        return best
    }

    private fun coalesceText(inlines: List<Inline>): List<Inline> {
        val out = mutableListOf<Inline>()
        for (inline in inlines) {
            val last = out.lastOrNull()
            if (inline is Text && last is Text) {
                out[out.size - 1] = Text(last.text + inline.text)
            } else {
                out.add(inline)
            }
        }
        return out
    }
}

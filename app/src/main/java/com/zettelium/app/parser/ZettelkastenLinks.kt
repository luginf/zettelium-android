package com.zettelium.app.parser

import java.util.Calendar
import java.util.Date

/**
 * Fonctions Zettelkasten — génération/détection d'ID, syntaxe de lien
 * `[[fichier|id]]`, réparation des liens obsolètes. Modèle repris de
 * `zettelkasten.qml` de QOwnNotes (voir PLAN.md section 5, SKILLS.md).
 *
 * La cible d'un lien peut inclure ou non l'extension de fichier
 * (`Note.fileName` complet, ou son nom "déshabillé") — voir [linkTarget].
 * Réglable par dépôt (`Repository.includeExtensionInLinks`) : certains outils
 * Zettelkasten tiers (QOwnNotes, Zettelnotes) résolvent leurs liens wiki sans
 * extension.
 */
object ZettelkastenLinks {
    /** Format d'ID par défaut : `id` + date + `x` + heure, ex. `id20260702x143012` (voir [DEFAULT_ID_FORMAT]). */
    val DEFAULT_ID_REGEX = Regex("id\\d{8}x\\d{6}")

    /** Format de génération par défaut (voir [generateId]) — correspond exactement à [DEFAULT_ID_REGEX]. */
    const val DEFAULT_ID_FORMAT = "id%Y%M%Dx%h%m%s"

    /**
     * Extensions de note par défaut, utilisées ici seulement si l'appelant n'en fournit
     * pas de configurées explicitement — voir `AppSettings.noteExtensionsList()`, la
     * source de vérité réelle une fois l'app démarrée (ce module reste pur/sans
     * `Context`, pour rester testable en JVM pur).
     */
    val DEFAULT_NOTE_EXTENSIONS = listOf(".txt", ".t2t", ".md")

    private val LINK_REGEX = Regex("\\[\\[([^\\]|]*)\\|([^\\]]*)\\]\\]")

    data class LinkRef(val rawTarget: String, val target: String, val zkId: String, val range: IntRange)

    /**
     * Génère un ID Zettelkasten à partir d'un [format] à tokens (`%Y` année sur 4 chiffres,
     * `%M`/`%D`/`%h`/`%m`/`%s` mois/jour/heure/minute/seconde sur 2 chiffres, tout le reste
     * recopié tel quel) — voir `AppSettings.idGenerationFormat`. Corrige un décalage réel :
     * avant ce paramètre, l'ID inséré était TOUJOURS un horodatage nu à 14 chiffres, sans
     * lien avec le motif de détection (`AppSettings.idPattern`, une regex arbitraire)
     * configuré par l'utilisateur — un motif personnalisé du type `id%Y%M%Dx%h%m%s` (déjà
     * vu en usage réel, voir CLAUDE.md) ne reconnaissait alors jamais l'ID de sa PROPRE
     * note, cassant la résolution de ses propres backlinks. Générer un ID ne "devine" pas
     * le motif de détection (regex arbitraire, non inversible en général) : c'est à
     * l'utilisateur de garder les deux réglages cohérents, `SettingsScreen` affiche un
     * aperçu en direct des deux pour l'aider.
     */
    fun generateId(now: Date = Date(), format: String = DEFAULT_ID_FORMAT): String {
        val cal = Calendar.getInstance()
        cal.time = now
        fun p(n: Int) = n.toString().padStart(2, '0')
        return format
            .replace("%Y", cal.get(Calendar.YEAR).toString())
            .replace("%M", p(cal.get(Calendar.MONTH) + 1))
            .replace("%D", p(cal.get(Calendar.DAY_OF_MONTH)))
            .replace("%h", p(cal.get(Calendar.HOUR_OF_DAY)))
            .replace("%m", p(cal.get(Calendar.MINUTE)))
            .replace("%s", p(cal.get(Calendar.SECOND)))
    }

    /** Retire tous les liens `[[cible|id]]` du texte — passe préalable avant de chercher l'ID propre d'une note. */
    fun stripLinks(content: String): String = LINK_REGEX.replace(content, "")

    /**
     * Détecte l'ID Zettelkasten d'une note : d'abord dans le nom de fichier,
     * sinon dans le corps du texte, **après avoir retiré les liens
     * `[[cible|id]]` existants** — sinon un ID *référencé* serait confondu
     * avec l'ID *propre* de la note (piège documenté dans `zettelkasten.qml`,
     * voir CLAUDE.md/SKILLS.md).
     */
    fun extractId(fileName: String, content: String, idRegex: Regex = DEFAULT_ID_REGEX): String? {
        idRegex.find(fileName)?.let { return it.value }
        val body = stripLinks(content)
        val urls = URL_REGEX.findAll(body).map { it.range }.toList()
        return idRegex.findAll(body).firstOrNull { isIsolatedMatch(body, it.range, urls) }?.value
    }

    private val URL_REGEX = Regex("""https?://\S+|www\.\S+""")

    /** Un ID trouvé dans le TEXTE doit être isolé (ni lettre ni chiffre collé de chaque côté) et
     *  hors d'une URL : sinon `\d{14}` prenait 14 chiffres d'un lien ou d'un numéro plus long. */
    private fun isIsolatedMatch(text: String, range: IntRange, urls: List<IntRange>): Boolean {
        val before = text.getOrNull(range.first - 1)
        val after = text.getOrNull(range.last + 1)
        return (before == null || !before.isLetterOrDigit()) &&
            (after == null || !after.isLetterOrDigit()) &&
            urls.none { range.first in it }
    }

    /** Trouve tous les liens `[[cible|id]]` d'un texte, dans l'ordre d'apparition. */
    fun findLinks(content: String): List<LinkRef> =
        LINK_REGEX.findAll(content).map {
            LinkRef(rawTarget = it.value, target = it.groupValues[1], zkId = it.groupValues[2], range = it.range)
        }.toList()

    /**
     * Lien `[[cible|id]]` chevauchant la sélection ou la position de curseur donnée,
     * s'il existe — pour "suivre le lien" depuis le menu contextuel de l'éditeur.
     * Un curseur posé juste avant `[[` ou juste après `]]` compte comme "dans" le
     * lien (critère de chevauchement inclusif, volontairement généreux : le long
     * appui n'a pas la précision d'un clic souris).
     */
    fun linkAt(content: String, selStart: Int, selEnd: Int): LinkRef? {
        if (selStart < 0 || selEnd < 0) return null
        val from = minOf(selStart, selEnd)
        val to = maxOf(selStart, selEnd)
        return findLinks(content).firstOrNull { from <= it.range.last + 1 && to >= it.range.first }
    }

    fun formatLink(target: String, zkId: String): String = "[[$target|$zkId]]"

    /**
     * Localise la première occurrence d'un ID Zettelkasten DANS LE CORPS du texte, en
     * sautant celles qui chevauchent un lien `[[cible|id]]` existant (l'ID propre d'une
     * note ne doit jamais être confondu avec un ID simplement référencé — même précédence
     * qu'[extractId]) — pour "aller à l'ID" depuis le menu de l'éditeur. Contrairement à
     * [stripLinks] (qui décale les offsets en retirant le texte des liens), la POSITION
     * réelle dans [content] compte ici, donc on filtre les correspondances par chevauchement
     * plutôt que de rechercher dans un texte amputé.
     */
    fun findBodyIdOccurrence(content: String, idRegex: Regex): IntRange? {
        val linkRanges = findLinks(content).map { it.range }
        val urls = URL_REGEX.findAll(content).map { it.range }.toList()
        return idRegex.findAll(content).firstOrNull { match ->
            linkRanges.none { link -> match.range.first <= link.last && match.range.last >= link.first } &&
                isIsolatedMatch(content, match.range, urls)
        }?.range
    }

    /** [fileName] sans son extension de note reconnue ([extensions]), ou tel quel si elle n'y figure pas. */
    fun stripNoteExtension(fileName: String, extensions: List<String> = DEFAULT_NOTE_EXTENSIONS): String {
        val ext = extensions.firstOrNull { fileName.endsWith(it, ignoreCase = true) } ?: return fileName
        return fileName.substring(0, fileName.length - ext.length)
    }

    /** Cible à utiliser dans un lien `[[cible|zkId]]` pour [fileName], selon la préférence d'extension du dépôt. */
    fun linkTarget(fileName: String, includeExtension: Boolean, extensions: List<String> = DEFAULT_NOTE_EXTENSIONS): String =
        if (includeExtension) fileName else stripNoteExtension(fileName, extensions)

    /**
     * Réécrit dans [content] tout lien `[[ancienneCible|zkId]]` vers
     * `[[currentTarget|zkId]]` — ne touche que les liens ciblant [zkId], et
     * laisse inchangés ceux qui pointent déjà vers [currentTarget].
     */
    fun repairLinks(content: String, zkId: String, currentTarget: String): String {
        val pattern = Regex("\\[\\[([^\\]|]*)\\|" + Regex.escape(zkId) + "\\]\\]")
        return pattern.replace(content) { match ->
            val oldTarget = match.groupValues[1]
            if (oldTarget == currentTarget) match.value else formatLink(currentTarget, zkId)
        }
    }
}

package com.zettelium.app.parser

import kotlin.math.roundToInt

/** Images jointes : extensions, noms de fichiers, chemins relatifs et réécriture des liens. Sans E/S. */
object Attachments {
    const val MEDIA_DIR = "media"
    val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "jpe", "jfif", "gif")

    fun isImageName(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS

    /** Un contenu avec un octet nul n'est pas une note : ne pas l'ouvrir comme texte. */
    fun looksBinary(content: String): Boolean = content.take(8000).indexOf('\u0000') >= 0

    /** Nom sans extension utilisable dans un lien : lettres, chiffres, `_ . -` seulement. */
    fun sanitize(base: String): String = base.trim()
        .replace(Regex("""[^\p{L}\p{M}\p{N}_.\-]+"""), "-")
        .replace(Regex("-{2,}"), "-")
        .trim('-', '.')
        .ifEmpty { "image" }

    /** `nom.ext`, sinon `nom-2.ext`, `nom-3.ext`... [taken] : noms en minuscules. */
    fun freeName(base: String, ext: String, taken: Set<String>): String {
        val clean = sanitize(base)
        var candidate = "$clean.$ext"
        var n = 2
        while (candidate.lowercase() in taken) candidate = "$clean-${n++}.$ext"
        return candidate
    }

    /** `nom.01.ext`, premier indice libre. */
    fun indexedName(base: String, ext: String, taken: Set<String>): String {
        val clean = sanitize(base)
        var n = 1
        while (true) {
            val candidate = "$clean.${n.toString().padStart(2, '0')}.$ext"
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }

    /**
     * Nouveaux noms pour [paths] (relatifs au dépôt) d'après [base], sans collision avec les fichiers
     * du dossier ([filesIn]) ni entre eux. Une image déjà bien nommée est laissée telle quelle.
     */
    fun planRenames(paths: List<String>, base: String, indexed: Boolean, filesIn: (String) -> Set<String>): Map<String, String> {
        val clean = sanitize(base)
        val taken = HashMap<String, MutableSet<String>>()
        val plan = LinkedHashMap<String, String>()
        for (path in paths) {
            val folder = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val ext = name.substringAfterLast('.').lowercase()
            val stem = name.substringBeforeLast('.')
            val done = if (indexed) stem.matches(Regex(Regex.escape(clean) + """\.\d{2,}""")) else stem == clean
            if (done) continue
            val used = taken.getOrPut(folder) { filesIn(folder).mapTo(HashSet()) { it.lowercase() } }
            val newName = if (indexed) indexedName(clean, ext, used) else freeName(clean, ext, used)
            used.add(newName.lowercase())
            plan[path] = newName
        }
        return plan
    }

    // Cible d'un lien : après `[`, `(` ou un blanc, avant `]` ou `)` ; ou entre `(<` et `>)`.
    private val TARGET = Regex(
        """(?<=[\[(\s])[\p{L}\p{M}\p{N}_,.+%$#@!?~/\-]+\.(?:png|jpe?g|jpe|jfif|gif)(?=[\])])""" +
            """|(?<=\(<)[^<>\n]+\.(?:png|jpe?g|jpe|jfif|gif)(?=>\))""",
        RegexOption.IGNORE_CASE,
    )

    /** Positions des images locales citées dans [content] (les URL sont ignorées). */
    fun imageRefs(content: String): List<Pair<IntRange, String>> =
        TARGET.findAll(content).filter { "//" !in it.value }.map { it.range to it.value }.toList()

    /** Chemin (relatif à la racine du dépôt) visé par [path] depuis le dossier [noteFolder] ; `null` s'il sort du dépôt. */
    fun resolve(noteFolder: String, path: String): String? {
        val out = ArrayList<String>()
        if (!path.startsWith("/")) noteFolder.split('/').filterTo(out) { it.isNotEmpty() }
        for (segment in decode(path).split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (out.isEmpty()) return null else out.removeAt(out.lastIndex)
                else -> out.add(segment)
            }
        }
        return out.joinToString("/")
    }

    /** Chemin à écrire dans une note de [noteFolder] pour atteindre [targetFolder]/[name]. */
    fun relativePath(noteFolder: String, targetFolder: String, name: String): String {
        val from = noteFolder.split('/').filter { it.isNotEmpty() }
        val to = targetFolder.split('/').filter { it.isNotEmpty() }
        var common = 0
        while (common < from.size && common < to.size && from[common] == to[common]) common++
        return (List(from.size - common) { ".." } + to.drop(common) + name).joinToString("/")
    }

    /** Remplace le nom de fichier dans chaque lien de [content] visant une clé de [renames] (chemin dépôt -> nouveau nom). */
    fun rewrite(content: String, noteFolder: String, renames: Map<String, String>): String {
        val sb = StringBuilder(content)
        for ((range, path) in imageRefs(content).asReversed()) {
            val newName = resolve(noteFolder, path)?.let(renames::get) ?: continue
            sb.replace(range.first, range.last + 1, path.substring(0, path.lastIndexOf('/') + 1) + newName)
        }
        return sb.toString()
    }

    /** `%20` et autres `%XX` d'un chemin (forme markdown d'un nom avec espace) ; tel quel si invalide. */
    fun decode(path: String): String =
        if ('%' !in path) path else runCatching { java.net.URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrDefault(path)

    private val IMAGE_MENTION = Regex("""\.(?:png|jpe?g|jpe|jfif|gif)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)

    /** Nom de fichier comparable : `%XX` décodés, NFC, minuscules. */
    fun normalizedName(name: String): String =
        java.text.Normalizer.normalize(decode(name), java.text.Normalizer.Form.NFC).lowercase()

    /**
     * Noms d'images (voir [normalizedName]) cités dans [text], liens reconnus ou non : tout nom se
     * terminant par une extension d'image, sans le dossier, et aussi chaque fin de nom après une
     * espace (un nom écrit en clair dans une phrase). Large exprès : citer à tort une image ne coûte
     * rien, la déclarer orpheline à tort la fait effacer.
     */
    fun mentionedImageNames(text: String): Set<String> {
        val names = HashSet<String>()
        for (match in IMAGE_MENTION.findAll(text)) {
            val lineStart = text.lastIndexOf('\n', match.range.first) + 1
            var start = match.range.first
            while (start > lineStart && match.range.first - start < 300 && text[start - 1] !in "[]()<>|\"'\t") start--
            val base = text.substring(start, match.range.last + 1).substringAfterLast('/')
            names.add(normalizedName(base))
            var space = base.indexOf(' ')
            while (space >= 0) {
                if (space + 1 < base.length) names.add(normalizedName(base.substring(space + 1)))
                space = base.indexOf(' ', space + 1)
            }
        }
        return names
    }

    /** [text] sans les lignes réduites à l'image [repoPath] (relatif au dépôt) ; une citation dans une phrase reste. */
    fun removeImageLines(text: String, noteFolder: String, repoPath: String): String {
        val lines = imageLines(text).filter { resolve(noteFolder, it.path) == repoPath }
        if (lines.isEmpty()) return text
        val out = StringBuilder(text)
        for (line in lines.asReversed()) out.delete(line.start, if (line.end < out.length) line.end + 1 else line.end)
        return out.toString()
    }

    /** Ligne réduite à une seule image : [start] et [end] (fin de ligne, `\n` non compris), chemin tel qu'écrit. */
    data class ImageLine(val start: Int, val end: Int, val path: String)

    /** Lignes qui ne contiennent qu'une image, `[chemin]` ou `![alt](chemin)` (même règle que l'aperçu). */
    fun imageLines(text: String): List<ImageLine> {
        val result = ArrayList<ImageLine>()
        var start = 0
        while (start <= text.length) {
            val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
            val line = text.substring(start, end).trim()
            if (line.length > 6 && (line[0] == '[' || line[0] == '!')) {
                val path = Txt2TagsRegexes.img.matchEntire(line)?.namedGroup(Txt2TagsRegexes.img, "path")
                    ?: Txt2TagsRegexes.markdownImg.matchEntire(line)?.let {
                        it.namedGroup(Txt2TagsRegexes.markdownImg, "path") ?: it.namedGroup(Txt2TagsRegexes.markdownImg, "apath")
                    }
                if (path != null) result.add(ImageLine(start, end, path))
            }
            start = end + 1
        }
        return result
    }

    /** Taille ramenée pour que le grand côté ne dépasse pas [maxSide] (proportions gardées). */
    fun fitSide(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (maxSide <= 0 || longest <= maxSide) return width to height
        val ratio = maxSide.toDouble() / longest
        return (width * ratio).roundToInt().coerceAtLeast(1) to (height * ratio).roundToInt().coerceAtLeast(1)
    }

    /** Grand côté proposé pour une image trop lourde : 1600 px au plus, sinon les trois quarts. */
    fun suggestedSide(longest: Int): Int = minOf(1600, longest * 3 / 4).coerceAtLeast(1)

    fun syntax(path: String, markdown: Boolean): String = if (markdown) "![]($path)" else "[$path]"
}

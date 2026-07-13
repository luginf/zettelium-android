package com.zettelium.app.parser

/**
 * Banque de regex pour la syntaxe txt2tags, portée depuis
 * `txt2tags3_mod/regexes.py` (voir PLAN.md section 6). Source de vérité
 * unique pour la reconnaissance de la syntaxe — utilisée à la fois par le
 * parseur bloc/inline ([Txt2TagsParser], [Txt2TagsInline]) et par la
 * coloration syntaxique de l'éditeur ([com.zettelium.app.ui.SyntaxHighlighting]),
 * pour éviter d'avoir deux implémentations divergentes de la syntaxe.
 *
 * Traduction `(|X)` (Python, "vide ou X") -> `(?:X)?` (Kotlin/Java) partout :
 * strictement équivalent, juste la syntaxe standard des groupes optionnels.
 */
object Txt2TagsRegexes {
    // --- Délimiteurs de blocs ---------------------------------------------
    val blockVerbOpen = Regex("""^```\s*$""")
    val blockVerbClose = blockVerbOpen
    val blockRawOpen = Regex("^\"\"\"\\s*\$")
    val blockRawClose = blockRawOpen
    val blockTaggedOpen = Regex("""^'''\s*$""")
    val blockTaggedClose = blockTaggedOpen
    val blockCommentOpen = Regex("""^%%%\s*$""")
    val blockCommentClose = blockCommentOpen

    val oneLineVerb = Regex("""^``` (?=.)""")
    val oneLineRaw = Regex("^\"\"\" (?=.)")
    val oneLineTagged = Regex("""^''' (?=.)""")

    // --- Formatage inline ---------------------------------------------------
    // Les marques doivent coller au contenu (pas d'espace en bordure) ; elles
    // sont gourmandes, donc dans ****gras****, ça devient **<b>gras</b>**.
    val fontMono = Regex("""``([^\s](?:.*?[^\s])?`*)``""")
    val raw = Regex("\"\"([^\\s](?:.*?[^\\s])?\"*)\"\"")
    val tagged = Regex("""''([^\s](?:.*?[^\s])?'*)''""")
    val math = Regex("""\$\$([^\s](?:.*?[^\s])?\$*)\$\$""")
    val fontBold = Regex("""\*\*([^\s](?:.*?[^\s])?\**)\*\*""")
    val fontItalic = Regex("""//([^\s](?:.*?[^\s])?/*)//""")
    val fontUnderline = Regex("""__([^\s](?:.*?[^\s])?_*)__""")
    val fontStrike = Regex("""--([^\s](?:.*?[^\s])?-*)--""")

    // --- Listes ---------------------------------------------------------------
    val list = Regex("""^( *)(-) (?=[^ ])""")
    val numlist = Regex("""^( *)(\+) (?=[^ ])""")
    val deflist = Regex("""^( *)(:) (.*)$""")
    val listClose = Regex("""^( *)([-+:])\s*$""")

    // --- Divers blocs -----------------------------------------------------
    val bar = Regex("""^(\s*)([_=-]{20,})\s*$""")
    val table = Regex("""^ *\|([|_/])? """)
    val blankLine = Regex("""^\s*$""")
    val comment = Regex("""^%""")

    // Extension Zettelium (pas dans txt2tags d'origine) : titres markdown ATX,
    // en plus des titres txt2tags — voir CLAUDE.md, "Décisions structurantes".
    val markdownHeading = Regex("""^(#{1,6})\s+(.*?)\s*#*\s*$""")

    // --- Titres txt2tags ---------------------------------------------------
    // "= Titre =" (numéroté) et "+ Titre +" (non numéroté), niveaux 1 à 5,
    // avec label optionnel "[mon-id]". Les marqueurs ouvrant/fermant doivent
    // avoir exactement la même longueur (backreference \1).
    val title = Regex("""^ *(={1,5})([^=](?:.*[^=])?)\1(?:\[([\w-]*)\])?\s*$""")
    val numtitle = Regex("""^ *(\+{1,5})([^+](?:.*[^+])?)\1(?:\[([\w-]*)\])?\s*$""")

    // --- Liens, images, emails ---------------------------------------------
    // Portage direct des fragments d'URL de regexes.py (urlskel).
    private const val URL_PROTO = """(https?|ftp|news|telnet|gopher|wais)://"""
    private const val URL_GUESS = """(www[23]?|ftp)\."""
    private const val URL_LOGIN = """A-Za-z0-9_.-"""
    private const val URL_PASS = """[^ @]*"""
    private const val URL_CHARS = """A-Za-z0-9%._/~:,=$@&+-"""
    private const val URL_ANCHOR = """A-Za-z0-9%._-"""
    private const val URL_FORM = """A-Za-z0-9/%&=+:;.,$@*_-"""

    // [image.ext] — groupe nommé "path" pour extraire le chemin sans compter les indices
    // à la main (alternative d'extension volontairement non capturante).
    private const val PATT_IMG = """\[(?<path>[\w_,.+%$#@!?+~/-]+\.(?:png|jpe?g|gif|eps|bmp|svg))\]"""

    // nom[:mot_de_passe] @
    private val urlLoginPatt = """([$URL_LOGIN]+(:$URL_PASS)?@)?"""

    // [ http:// ] [ user:pass@ ] domaine.com [ / ] [ #ancre | ?form=data ]
    private val retxtUrl =
        """\b($URL_PROTO$urlLoginPatt|$URL_GUESS)[$URL_CHARS]+\b/*(\?[$URL_FORM]+)?(#[$URL_ANCHOR]*)?"""

    // fichier | [fichier] #ancre
    private val retxtUrlLocal = """[$URL_CHARS]+|[$URL_CHARS]*(#[$URL_ANCHOR]*)"""

    // user@domaine [ ?form=data ]
    private val pattEmail = """\b[$URL_LOGIN]+@([A-Za-z0-9_-]+\.)+[A-Za-z]{2,4}\b(\?[$URL_FORM]+)?"""

    val email = Regex(pattEmail, RegexOption.IGNORE_CASE)
    val link = Regex("$retxtUrl|$pattEmail", RegexOption.IGNORE_CASE)

    // [ label  url|email|fichier ] — groupes nommés "label"/"link". Simplification vs.
    // txt2tags d'origine : le label ne peut pas être lui-même une image imbriquée
    // (`[[img.png] url]`), cas rare non supporté ici (voir SKILLS.md).
    val linkmark = Regex(
        """\[(?<label>[^]]+) (?<link>$retxtUrl|$pattEmail|$retxtUrlLocal)\]""",
        RegexOption.IGNORE_CASE,
    )
    val img = Regex(PATT_IMG, RegexOption.IGNORE_CASE)

    // [[ cible | zkId ]] — convention Zettelium (pas de la syntaxe txt2tags d'origine),
    // voir `ZettelkastenLinks`. Double crochets + `|`, jamais confondu avec `linkmark`
    // (qui exige un espace, pas de `|`) ni `img` (crochets simples).
    val zkLink = Regex("""\[\[(?<target>[^\]|]*)\|(?<zkId>[^\]]*)\]\]""")
}

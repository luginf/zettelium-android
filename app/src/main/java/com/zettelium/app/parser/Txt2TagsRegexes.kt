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
    // Ouverture tolère un identifiant de langage collé aux ``` (ex. "```kotlin", convention
    // Markdown/GitHub) en plus de la forme nue txt2tags "```" — [blockVerbOpen] n'est donc
    // plus un simple alias de [blockVerbClose] comme pour les deux autres délimiteurs
    // (`"""`/`'''`, qui n'ont pas cette convention de langage) : la FERMETURE doit rester
    // stricte (nue), sinon une ligne de fermeture avec du texte parasite ne serait jamais
    // reconnue comme fermant le bloc.
    val blockVerbOpen = Regex("""^```(\S*)\s*$""")
    val blockVerbClose = Regex("""^```\s*$""")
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

    // Markdown (réglage "balisage préféré") : `*italique*` collé à aucun mot ni autre `*`, `~~barré~~`.
    val markdownItalic = Regex("""(?<![\w*\\])\*(?![\s*])([^*]*(?<![\s*]))\*(?![\w*])""")
    val markdownStrike = Regex("""~~(?![\s~])((?:(?!~~).)*(?<![\s~]))~~""")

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
    // Commentaire HTML (markdown) tenant sur une ligne.
    val htmlCommentLine = Regex("""^\s*<!--(?:(?!-->).)*-->\s*$""")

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

    // Extensions d'image reconnues, factorisées pour être partagées entre la syntaxe
    // txt2tags d'origine ([PATT_IMG]) et la syntaxe markdown ([PATT_MARKDOWN_IMG]) ci-dessous.
    private const val IMG_EXTENSIONS = """png|jpe?g|jpe|jfif|gif|eps|bmp|svg"""

    // [image.ext] — groupe nommé "path" pour extraire le chemin sans compter les indices
    // à la main (alternative d'extension volontairement non capturante).
    private val PATT_IMG = """\[(?<path>[\p{L}\p{M}\p{N}\w_,.+%$#@!?+~/-]+\.(?:$IMG_EXTENSIONS))\]"""

    // Extension Zettelium (pas dans txt2tags d'origine) : image markdown `![alt](chemin)`, en
    // plus du `[chemin]` txt2tags natif ci-dessus — demande explicite (voir CLAUDE.md,
    // "Décisions structurantes"). Le texte alternatif est ignoré : l'AST `Image` ne porte
    // qu'un chemin, comme pour [PATT_IMG]. `![](<nom avec espaces.png>)` : forme CommonMark.
    private val PATT_MARKDOWN_IMG = """!\[[^\]]*\]\((?:<(?<apath>[^<>\n]+\.(?:$IMG_EXTENSIONS))>|(?<path>[\p{L}\p{M}\p{N}\w_,.+%$#@!?+~/-]+\.(?:$IMG_EXTENSIONS)))\)"""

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
    val markdownImg = Regex(PATT_MARKDOWN_IMG, RegexOption.IGNORE_CASE)

    // [[ cible | zkId ]] — convention Zettelium (pas de la syntaxe txt2tags d'origine),
    // voir `ZettelkastenLinks`. Double crochets + `|`, jamais confondu avec `linkmark`
    // (qui exige un espace, pas de `|`) ni `img` (crochets simples).
    val zkLink = Regex("""\[\[(?<target>[^\]|]*)\|(?<zkId>[^\]]*)\]\]""")

    // #tag — convention Zettelium (pas la syntaxe txt2tags d'origine), voir
    // `data/storage/TagExtractor.kt` (indexation) et `parser/Txt2TagsInline.kt` (rendu
    // cliquable en aperçu) : les deux partagent CETTE regex plutôt que d'en maintenir
    // deux copies qui pourraient diverger silencieusement (un tag cliquable en aperçu
    // devant montrer exactement les mêmes notes que celles indexées avec ce tag).
    // `#` ne doit être précédé ni d'un caractère de mot ni d'un autre `#` — exclut les
    // ancres d'URL (`page#section`) et les titres markdown (`## Titre`, qui ont de toute
    // façon un espace juste après le `#`, hors du groupe nommé).
    val hashTag = Regex("""(?<![\w#])#(?<name>[\p{L}\p{M}0-9_-]+)""")
}

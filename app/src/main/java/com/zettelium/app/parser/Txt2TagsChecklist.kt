package com.zettelium.app.parser

/**
 * Cases à cocher (`- [ ] tâche` / `- [x] tâche`) : convention Zettelium, pas de la syntaxe
 * txt2tags d'origine — comme `#tag`/`[[cible|zkId]]`, appliquée sur le contenu d'un item de
 * liste NON ordonnée, jamais sur l'AST directement (une case à cocher reste un `ListItem`
 * ordinaire pour le parseur ; [parseCheckbox] la reconnaît a posteriori à partir de son texte).
 *
 * [toggle] et [assignIndices] doivent rester d'accord sur l'ORDRE dans lequel les cases sont
 * numérotées : [toggle] scanne le texte source ligne par ligne (haut en bas, peu importe
 * l'imbrication) et [assignIndices] parcourt l'AST en profondeur (item courant avant ses
 * enfants) — les deux parcours visitent les cases dans le même ordre par construction (un
 * item enfant est toujours situé APRÈS la ligne de son parent dans le texte source), même
 * technique que [Txt2TagsToc] pour faire correspondre une entrée de TOC à son bloc `Heading`
 * sans stocker de position dans l'AST lui-même.
 */
object Txt2TagsChecklist {
    // Groupe OPTIONNEL (`?`) : "[]" (rien entre les crochets) doit aussi être reconnu comme
    // case à cocher décochée, pas seulement "[ ]" avec une espace explicite — demande
    // utilisateur explicite, les deux formes doivent se comporter à l'identique.
    private val CHECKBOX_MARK = Regex("""^\[([ xX]?)\]""")

    /**
     * [content] : texte d'un item de liste non ordonnée après son marqueur "- " (ce que porte
     * `ListItem.inlines[0]` une fois parsé comme texte, ou la partie d'une ligne source après
     * le marqueur). `null` si ce n'est pas une case à cocher. Retourne l'état coché ("[x]"/
     * "[X]" seulement — "[ ]" et "[]" comptent tous les deux comme décoché) et le libellé,
     * débarrassé du marqueur et d'UN espace séparateur éventuel.
     */
    fun parseCheckbox(content: String): Pair<Boolean, String>? {
        val match = CHECKBOX_MARK.find(content) ?: return null
        if (match.range.first != 0) return null
        val checked = match.groupValues[1].equals("x", ignoreCase = true)
        val label = content.substring(match.range.last + 1).removePrefix(" ")
        return checked to label
    }

    /**
     * Bascule la case à cocher d'indice [index] (0-based, ordre haut-en-bas du texte source,
     * listes imbriquées comprises) entre coché/décoché. `null` si l'indice est hors limites
     * (aucune case à cet indice) — l'appelant ne modifie alors rien.
     */
    fun toggle(source: String, index: Int): String? {
        val lines = source.split("\n").toMutableList()
        var count = 0
        for (i in lines.indices) {
            val line = lines[i]
            val listMatch = Txt2TagsRegexes.list.find(line) ?: continue
            val contentStart = listMatch.range.last + 1
            val content = line.substring(contentStart)
            val match = CHECKBOX_MARK.find(content) ?: continue
            if (match.range.first != 0) continue
            if (count == index) {
                val checked = match.groupValues[1].equals("x", ignoreCase = true)
                val newMark = if (checked) " " else "x"
                lines[i] = line.substring(0, contentStart) + "[" + newMark + "]" + content.substring(match.range.last + 1)
                return lines.joinToString("\n")
            }
            count++
        }
        return null
    }

    /**
     * Associe chaque [ListItem] "case à cocher" (liste non ordonnée uniquement — une liste
     * numérotée n'a pas vocation à porter des tâches) à son indice [toggle] correspondant.
     * `IdentityHashMap` (pas d'égalité structurelle) : deux items au texte strictement
     * identique (ex. deux "- [ ] " vides) sont des occurrences DISTINCTES dans le document,
     * une `Map` par égalité les confondrait et ferait basculer la mauvaise ligne au clic.
     * Calculé une seule fois sur l'AST complet (pas pendant la composition Compose d'une
     * `LazyColumn`, dont les items hors-écran ne sont pas composés — un compteur incrémenté
     * pendant le rendu donnerait des indices faux dès qu'un bloc au-dessus n'est pas encore
     * composé), voir l'appelant (`EditorScreen`, `remember(blocks)`).
     */
    fun assignIndices(blocks: List<Block>): Map<ListItem, Int> {
        val result = java.util.IdentityHashMap<ListItem, Int>()
        var next = 0
        fun visit(items: List<Block>) {
            for (block in items) {
                if (block !is ListNode) continue
                for (item in block.items) {
                    if (!block.ordered) {
                        val first = item.inlines.firstOrNull() as? Text
                        if (first != null && parseCheckbox(first.text) != null) {
                            result[item] = next++
                        }
                    }
                    visit(item.children)
                }
            }
        }
        visit(blocks)
        return result
    }
}

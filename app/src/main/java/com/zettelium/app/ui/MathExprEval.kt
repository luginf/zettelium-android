package com.zettelium.app.ui

/**
 * Point d'entrée unique de l'action "Évaluer" du menu contextuel du long appui
 * (`EditorScreen`) : choisit la notation d'après la FORME de la sélection, sans ambiguïté
 * possible entre les trois formes supportées :
 * - un "=" final -> notation infixe façon calculatrice ([InfixEval], ex. `34-12=`) — le "="
 *   est OBLIGATOIRE pour cette forme précisément pour lever l'ambiguïté avec le RPN, qui n'en
 *   porte jamais ;
 * - sinon, une parenthèse ouvrante en tête -> s-expression préfixe façon Lisp ([SExprEval],
 *   ex. `(+ 75 1581 1000)`) ;
 * - sinon -> RPN/notation polonaise inversée façon Forth ([RpnEval], ex. `34 12 -`).
 *
 * [formatResult] réutilise la MÊME classification pour décider comment le résultat est inséré
 * dans le texte (voir [Notation]) — un seul point de vérité, pas deux `when` qui pourraient
 * diverger entre [evaluate] et [formatResult].
 */
object MathExprEval {
    private enum class Notation { INFIX, PREFIX, RPN }

    private fun notationOf(expression: String): Notation {
        val trimmed = expression.trim()
        return when {
            trimmed.endsWith("=") -> Notation.INFIX
            trimmed.startsWith("(") -> Notation.PREFIX
            else -> Notation.RPN
        }
    }

    fun evaluate(rawExpression: String): SExprEval.Result {
        val trimmed = rawExpression.trim()
        return when (notationOf(trimmed)) {
            Notation.INFIX -> InfixEval.evaluate(trimmed)
            Notation.PREFIX -> SExprEval.evaluate(trimmed)
            Notation.RPN -> RpnEval.evaluate(trimmed)
        }
    }

    /**
     * Texte de remplacement de la sélection après une évaluation réussie — la mise en forme
     * dépend de la notation (retour utilisateur explicite, une seule convention pour les trois
     * ne convenait pas) :
     * - infixe : le "=" fait déjà partie de [expression] (obligatoire pour cette forme, voir
     *   [notationOf]) — on ajoute juste le résultat à sa droite après un espace, PAS un second
     *   "=" (ex. `34-12=` -> `34-12= 22`) ;
     * - RPN : le résultat est ajouté sur une NOUVELLE LIGNE sous [expression], sans "=" —
     *   cohérent avec la logique de pile Forth (une suite d'opérations qui se lit de haut en
     *   bas, pas une égalité algébrique) ;
     * - préfixe (Lisp) : comportement historique inchangé, `expression = résultat` sur la même
     *   ligne (ex. `(+ 1 2)` -> `(+ 1 2) = 3`).
     */
    fun formatResult(expression: String, result: SExprEval.Result.Success): String = when (notationOf(expression)) {
        Notation.INFIX -> "$expression ${result.resultText}"
        Notation.PREFIX -> "$expression = ${result.resultText}"
        Notation.RPN -> "$expression\n${result.resultText}"
    }
}

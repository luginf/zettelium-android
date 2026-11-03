package com.zettelium.app.ui

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Évaluation d'expressions style Lisp (s-expressions) — port direct de
 * `~/src/scite/sexpr_eval.lua` (tokenizer/parser/évaluateur, même grammaire :
 * `expr := nombre | symbole | "(" expr* ")"`, une liste `(f x y ...)` appelle la fonction
 * `f` sur `x y ...`). Une des trois notations dispatchées par [MathExprEval] depuis le menu
 * contextuel du long appui de l'éditeur (`EditorScreen`, sélection non vide requise) :
 * sélectionner `(+ 75 1581 1000)`, "Évaluer", la sélection est remplacée par
 * `(+ 75 1581 1000) = 2656` — comportement identique à la version SciTE. Table de fonctions
 * ouverte, comme l'original (`SEXPR_FUNCS`) : ajouter une entrée à [FUNCTIONS] suffit à
 * exposer une nouvelle fonction.
 */
object SExprEval {
    sealed interface Result {
        /** [resultText] : uniquement le résultat formaté (ex. "2656") — c'est à l'appelant de
         *  construire `"$expression = $resultText"`, voir `EditorScreen`. */
        data class Success(val resultText: String) : Result
        data class Failure(val message: String) : Result
    }

    private class EvalException(message: String) : Exception(message)

    private sealed interface SExpr {
        data class Num(val value: Double) : SExpr
        data class Sym(val name: String) : SExpr
        data class ListExpr(val items: List<SExpr>) : SExpr
    }

    private val FUNCTIONS: Map<String, (List<Double>) -> Double> = mapOf(
        "+" to { args -> args.sum() },
        "*" to { args -> args.fold(1.0) { acc, v -> acc * v } },
        "-" to { args ->
            if (args.isEmpty()) throw EvalException("- attend au moins un argument")
            if (args.size == 1) -args[0] else args.drop(1).fold(args[0]) { acc, v -> acc - v }
        },
        "/" to { args ->
            if (args.isEmpty()) throw EvalException("/ attend au moins un argument")
            if (args.size == 1) 1.0 / args[0] else args.drop(1).fold(args[0]) { acc, v -> acc / v }
        },
        "mod" to { args -> requireArity(args, 2, "mod"); args[0].mod(args[1]) },
        "min" to { args -> args.minOrNull() ?: throw EvalException("min attend au moins un argument") },
        "max" to { args -> args.maxOrNull() ?: throw EvalException("max attend au moins un argument") },
        "abs" to { args -> requireArity(args, 1, "abs"); abs(args[0]) },
        "sqrt" to { args -> requireArity(args, 1, "sqrt"); sqrt(args[0]) },
        "expt" to { args -> requireArity(args, 2, "expt"); args[0].pow(args[1]) },
        "floor" to { args -> requireArity(args, 1, "floor"); floor(args[0]) },
        "ceil" to { args -> requireArity(args, 1, "ceil"); ceil(args[0]) },
    )

    private fun requireArity(args: List<Double>, expected: Int, name: String) {
        if (args.size != expected) throw EvalException("$name attend $expected argument(s), ${args.size} reçu(s)")
    }

    fun evaluate(rawExpression: String): Result {
        val text = rawExpression.trim()
        if (text.isEmpty()) return Result.Failure("sélection vide")
        return try {
            val tokens = tokenize(text)
            var pos = 0
            fun parseExpr(): SExpr {
                val tok = tokens.getOrNull(pos) ?: throw EvalException("expression incomplète")
                return when (tok) {
                    "(" -> {
                        pos++
                        val items = mutableListOf<SExpr>()
                        while (tokens.getOrNull(pos) != ")") {
                            if (pos >= tokens.size) throw EvalException("parenthèse fermante manquante")
                            items += parseExpr()
                        }
                        pos++ // consomme ")"
                        SExpr.ListExpr(items)
                    }
                    ")" -> throw EvalException("parenthèse fermante inattendue")
                    else -> {
                        pos++
                        tok.toDoubleOrNull()?.let(SExpr::Num) ?: SExpr.Sym(tok)
                    }
                }
            }
            val expr = parseExpr()
            if (pos != tokens.size) throw EvalException("caractères en trop après l'expression")
            Result.Success(formatNumber(eval(expr)))
        } catch (e: EvalException) {
            Result.Failure(e.message ?: "erreur d'évaluation")
        } catch (e: Exception) {
            Result.Failure(e.message ?: "erreur d'évaluation")
        }
    }

    private fun tokenize(text: String): List<String> {
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c == '(' || c == ')' -> {
                    tokens += c.toString()
                    i++
                }
                else -> {
                    var j = i
                    while (j < text.length && !text[j].isWhitespace() && text[j] != '(' && text[j] != ')') j++
                    tokens += text.substring(i, j)
                    i = j
                }
            }
        }
        return tokens
    }

    private fun eval(node: SExpr): Double = when (node) {
        is SExpr.Num -> node.value
        is SExpr.Sym -> throw EvalException("élément non évaluable : ${node.name}")
        is SExpr.ListExpr -> {
            if (node.items.isEmpty()) throw EvalException("liste vide non évaluable")
            val head = node.items.first()
            if (head !is SExpr.Sym) throw EvalException("fonction attendue en tête de liste")
            val fn = FUNCTIONS[head.name] ?: throw EvalException("fonction inconnue : ${head.name}")
            fn(node.items.drop(1).map(::eval))
        }
    }

    /** Nombre de chiffres significatifs conservés pour un résultat non entier — assez pour la
     *  précision réelle d'un `Double` (~15-17 chiffres significatifs), assez peu pour absorber
     *  le bruit binaire résiduel d'une opération comme `3.5 - 3.2` (stocké en mémoire comme
     *  `0.29999999999999982...`, pas `0.3` exactement — limite inhérente à IEEE 754, pas un bug
     *  d'arrondi de ce code). */
    private const val SIGNIFICANT_DIGITS = 12

    /** `internal` (pas `private`) : partagé avec [RpnEval]/[InfixEval] pour un formatage de
     *  résultat identique quelle que soit la notation choisie — voir [MathExprEval]. */
    internal fun formatNumber(n: Double): String {
        if (n.isNaN() || n.isInfinite()) return n.toString()
        if (n == floor(n) && abs(n) < 1e15) return n.toLong().toString()
        val rounded = BigDecimal(n).round(MathContext(SIGNIFICANT_DIGITS)).stripTrailingZeros()
        return rounded.toPlainString()
    }
}

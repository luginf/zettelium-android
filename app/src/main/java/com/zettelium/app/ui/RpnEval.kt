package com.zettelium.app.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Évaluation RPN (notation polonaise inversée, façon Forth) : `34 12 -` = 34 - 12. Pile
 * classique — chaque nombre est empilé, chaque opérateur dépile ses opérandes (2 pour les
 * opérateurs binaires, 1 pour les fonctions unaires) et empile le résultat ; le résultat final
 * est le seul élément restant sur la pile. Une des trois notations dispatchées par
 * [MathExprEval] : reconnue quand la sélection ne commence pas par "(" (forme préfixe,
 * [SExprEval]) et ne finit pas par "=" (forme infixe, [InfixEval]).
 */
object RpnEval {
    private class EvalException(message: String) : Exception(message)

    private val BINARY_OPS: Map<String, (Double, Double) -> Double> = mapOf(
        "+" to { a, b -> a + b },
        "-" to { a, b -> a - b },
        "*" to { a, b -> a * b },
        "/" to { a, b -> a / b },
        "mod" to { a, b -> a.mod(b) },
        "min" to { a, b -> minOf(a, b) },
        "max" to { a, b -> maxOf(a, b) },
        "expt" to { a, b -> a.pow(b) },
    )

    private val UNARY_OPS: Map<String, (Double) -> Double> = mapOf(
        "abs" to ::abs,
        "sqrt" to ::sqrt,
        "floor" to ::floor,
        "ceil" to ::ceil,
    )

    fun evaluate(rawExpression: String): SExprEval.Result {
        val text = rawExpression.trim()
        if (text.isEmpty()) return SExprEval.Result.Failure("sélection vide")
        return try {
            val stack = ArrayDeque<Double>()
            for (tok in text.split(Regex("\\s+"))) {
                val num = tok.toDoubleOrNull()
                when {
                    num != null -> stack.addLast(num)
                    BINARY_OPS.containsKey(tok) -> {
                        if (stack.size < 2) throw EvalException("$tok attend deux opérandes sur la pile")
                        val b = stack.removeLast()
                        val a = stack.removeLast()
                        stack.addLast(BINARY_OPS.getValue(tok)(a, b))
                    }
                    UNARY_OPS.containsKey(tok) -> {
                        if (stack.isEmpty()) throw EvalException("$tok attend un opérande sur la pile")
                        stack.addLast(UNARY_OPS.getValue(tok)(stack.removeLast()))
                    }
                    else -> throw EvalException("jeton inconnu : $tok")
                }
            }
            if (stack.size != 1) {
                throw EvalException("expression incomplète (${stack.size} élément(s) restant(s) sur la pile)")
            }
            SExprEval.Result.Success(SExprEval.formatNumber(stack.last()))
        } catch (e: EvalException) {
            SExprEval.Result.Failure(e.message ?: "erreur d'évaluation")
        } catch (e: Exception) {
            SExprEval.Result.Failure(e.message ?: "erreur d'évaluation")
        }
    }
}

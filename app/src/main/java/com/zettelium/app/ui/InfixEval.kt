package com.zettelium.app.ui

import kotlin.math.pow

/**
 * Évaluation infixe façon calculatrice : `34-12=`. Le `=` final est OBLIGATOIRE — c'est ce qui
 * permet à [MathExprEval] de distinguer cette forme du RPN ([RpnEval]) sans ambiguïté, une
 * expression RPN valide (`34 12 -`) ne se terminant jamais par "=". Précédence classique
 * (`^` > `* / mod` > `+ -`, associativité à droite pour `^`), parenthèses de regroupement,
 * moins unaire. Analyseur descendant récursif standard : la précédence est encodée dans
 * l'imbrication des fonctions locales `parseExpr` -> `parseTerm` -> `parsePower` ->
 * `parseUnary` -> `parseAtom` (chacune délègue à la suivante, plus prioritaire, avant de
 * consommer son propre opérateur).
 */
object InfixEval {
    private class EvalException(message: String) : Exception(message)

    fun evaluate(rawExpression: String): SExprEval.Result {
        val trimmed = rawExpression.trim()
        if (!trimmed.endsWith("=")) {
            return SExprEval.Result.Failure("notation infixe : '=' final requis")
        }
        val text = trimmed.removeSuffix("=").trim()
        if (text.isEmpty()) return SExprEval.Result.Failure("sélection vide")
        return try {
            val tokens = tokenize(text)
            var pos = 0
            fun peek(): String? = tokens.getOrNull(pos)

            fun parseExpr(): Double {
                fun parseAtom(): Double = when (val tok = peek()) {
                    "(" -> {
                        pos++
                        val value = parseExpr()
                        if (peek() != ")") throw EvalException("parenthèse fermante manquante")
                        pos++
                        value
                    }
                    null -> throw EvalException("expression incomplète")
                    else -> {
                        pos++
                        tok.toDoubleOrNull() ?: throw EvalException("nombre attendu : $tok")
                    }
                }
                fun parseUnary(): Double = when (peek()) {
                    "-" -> { pos++; -parseUnary() }
                    "+" -> { pos++; parseUnary() }
                    else -> parseAtom()
                }
                fun parsePower(): Double {
                    val base = parseUnary()
                    return if (peek() == "^") { pos++; base.pow(parsePower()) } else base
                }
                fun parseTerm(): Double {
                    var value = parsePower()
                    while (peek() == "*" || peek() == "/" || peek() == "mod") {
                        val op = tokens[pos]
                        pos++
                        val rhs = parsePower()
                        value = when (op) {
                            "*" -> value * rhs
                            "/" -> value / rhs
                            else -> value.mod(rhs)
                        }
                    }
                    return value
                }
                var value = parseTerm()
                while (peek() == "+" || peek() == "-") {
                    val op = tokens[pos]
                    pos++
                    val rhs = parseTerm()
                    value = if (op == "+") value + rhs else value - rhs
                }
                return value
            }

            val result = parseExpr()
            if (pos != tokens.size) throw EvalException("caractères en trop après l'expression")
            SExprEval.Result.Success(SExprEval.formatNumber(result))
        } catch (e: EvalException) {
            SExprEval.Result.Failure(e.message ?: "erreur d'évaluation")
        } catch (e: Exception) {
            SExprEval.Result.Failure(e.message ?: "erreur d'évaluation")
        }
    }

    private fun tokenize(text: String): List<String> {
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c in "()+-*/^" -> {
                    tokens += c.toString()
                    i++
                }
                else -> {
                    var j = i
                    while (j < text.length && (text[j].isDigit() || text[j] == '.' || text[j].isLetter())) j++
                    if (j == i) throw EvalException("caractère inattendu : ${text[i]}")
                    tokens += text.substring(i, j)
                    i = j
                }
            }
        }
        return tokens
    }
}

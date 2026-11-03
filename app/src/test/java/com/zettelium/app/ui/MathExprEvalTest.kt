package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MathExprEvalTest {
    private fun success(expr: String): String {
        val result = MathExprEval.evaluate(expr)
        check(result is SExprEval.Result.Success) { "expected success, got $result" }
        return result.resultText
    }

    @Test
    fun `routes a leading-paren selection to the prefix evaluator`() {
        assertEquals("2656", success("(+ 75 1581 1000)"))
    }

    @Test
    fun `routes a trailing-equals selection to the infix evaluator`() {
        assertEquals("22", success("34-12="))
    }

    @Test
    fun `routes anything else to the RPN evaluator`() {
        assertEquals("22", success("34 12 -"))
    }

    @Test
    fun `trailing equals wins even if the expression is also parenthesised`() {
        assertEquals("14", success("(3+4)*2="))
    }

    @Test
    fun `an unrecognized bare word still fails, not silently no-ops`() {
        val result = MathExprEval.evaluate("foo")
        assertTrue(result is SExprEval.Result.Failure)
    }

    private fun format(expr: String): String {
        val result = MathExprEval.evaluate(expr)
        check(result is SExprEval.Result.Success) { "expected success, got $result" }
        return MathExprEval.formatResult(expr, result)
    }

    @Test
    fun `formatResult keeps the historical 'expr = result' form for prefix Lisp expressions`() {
        assertEquals("(+ 1 2) = 3", format("(+ 1 2)"))
    }

    @Test
    fun `formatResult appends just the result after the existing equals sign for infix`() {
        assertEquals("34-12= 22", format("34-12="))
    }

    @Test
    fun `formatResult puts the RPN result on a new line below, without an equals sign`() {
        assertEquals("34 12 -\n22", format("34 12 -"))
    }
}

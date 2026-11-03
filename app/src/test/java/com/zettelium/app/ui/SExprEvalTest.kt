package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SExprEvalTest {
    private fun success(expr: String): String {
        val result = SExprEval.evaluate(expr)
        check(result is SExprEval.Result.Success) { "expected success, got $result" }
        return result.resultText
    }

    private fun failureMessage(expr: String): String {
        val result = SExprEval.evaluate(expr)
        check(result is SExprEval.Result.Failure) { "expected failure, got $result" }
        return result.message
    }

    @Test
    fun `evaluates basic addition like the SciTE reference example`() {
        assertEquals("2656", success("(+ 75 1581 1000)"))
    }

    @Test
    fun `evaluates nested expressions`() {
        assertEquals("14", success("(+ 2 (* 3 4))"))
    }

    @Test
    fun `subtraction with a single argument negates it`() {
        assertEquals("-5", success("(- 5)"))
    }

    @Test
    fun `division with a single argument inverts it`() {
        assertEquals("0.5", success("(/ 2)"))
    }

    @Test
    fun `subtraction and division fold left to right over multiple arguments`() {
        assertEquals("4", success("(- 10 3 3)"))
        assertEquals("2", success("(/ 20 5 2)"))
    }

    @Test
    fun `mod min max abs sqrt expt floor ceil all work`() {
        assertEquals("1", success("(mod 7 3)"))
        assertEquals("2", success("(min 5 2 9)"))
        assertEquals("9", success("(max 5 2 9)"))
        assertEquals("5", success("(abs -5)"))
        assertEquals("3", success("(sqrt 9)"))
        assertEquals("8", success("(expt 2 3)"))
        assertEquals("2", success("(floor 2.7)"))
        assertEquals("3", success("(ceil 2.1)"))
    }

    @Test
    fun `formats whole-number results without a decimal point`() {
        assertEquals("6", success("(+ 1 2 3)"))
    }

    @Test
    fun `keeps a fractional result as-is`() {
        assertEquals("2.5", success("(/ 5 2)"))
    }

    @Test
    fun `rounds away binary floating-point noise from a subtraction`() {
        // 3.5 - 3.2 vaut en réalité 0.29999999999999982... en Double (IEEE 754) —
        // le résultat affiché doit rester "0.3", pas le bruit binaire brut.
        assertEquals("0.3", success("(- 3.5 3.2)"))
    }

    @Test
    fun `trims surrounding whitespace before evaluating`() {
        assertEquals("3", success("  (+ 1 2)  "))
    }

    @Test
    fun `fails on an empty selection`() {
        assertTrue(failureMessage("").isNotEmpty())
        assertTrue(failureMessage("   ").isNotEmpty())
    }

    @Test
    fun `fails on an unknown function`() {
        assertTrue(failureMessage("(pow 2 3)").contains("pow"))
    }

    @Test
    fun `fails on a missing closing parenthesis`() {
        assertTrue((SExprEval.evaluate("(+ 1 2") as SExprEval.Result.Failure).message.isNotEmpty())
    }

    @Test
    fun `fails on an unexpected closing parenthesis`() {
        assertTrue((SExprEval.evaluate("+ 1 2)") as SExprEval.Result.Failure).message.isNotEmpty())
    }

    @Test
    fun `fails on trailing characters after a complete expression`() {
        assertTrue((SExprEval.evaluate("(+ 1 2) (+ 3 4)") as SExprEval.Result.Failure).message.isNotEmpty())
    }

    @Test
    fun `fails on a bare number-less symbol`() {
        assertTrue((SExprEval.evaluate("foo") as SExprEval.Result.Failure).message.isNotEmpty())
    }

    @Test
    fun `fails on an empty list`() {
        assertTrue((SExprEval.evaluate("()") as SExprEval.Result.Failure).message.isNotEmpty())
    }
}

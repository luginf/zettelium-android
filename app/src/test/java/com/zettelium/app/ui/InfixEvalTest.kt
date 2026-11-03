package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InfixEvalTest {
    private fun success(expr: String): String {
        val result = InfixEval.evaluate(expr)
        check(result is SExprEval.Result.Success) { "expected success, got $result" }
        return result.resultText
    }

    private fun failureMessage(expr: String): String {
        val result = InfixEval.evaluate(expr)
        check(result is SExprEval.Result.Failure) { "expected failure, got $result" }
        return result.message
    }

    @Test
    fun `evaluates a simple subtraction with the trailing equals sign`() {
        assertEquals("22", success("34-12="))
    }

    @Test
    fun `rounds away binary floating-point noise from a subtraction`() {
        assertEquals("0.3", success("3.5-3.2="))
    }

    @Test
    fun `respects operator precedence`() {
        assertEquals("11", success("3+4*2="))
    }

    @Test
    fun `parentheses override precedence`() {
        assertEquals("14", success("(3+4)*2="))
    }

    @Test
    fun `power is right-associative`() {
        assertEquals("512", success("2^3^2="))
    }

    @Test
    fun `unary minus works at the start of an expression`() {
        assertEquals("-5", success("-5="))
        assertEquals("-1", success("-5+4="))
    }

    @Test
    fun `tolerates surrounding whitespace`() {
        assertEquals("7", success("  3 + 4 =  "))
    }

    @Test
    fun `requires a trailing equals sign to disambiguate from RPN`() {
        assertTrue(failureMessage("34-12").isNotEmpty())
    }

    @Test
    fun `fails on an empty expression before the equals sign`() {
        assertTrue(failureMessage("=").isNotEmpty())
    }

    @Test
    fun `fails on a missing closing parenthesis`() {
        assertTrue(failureMessage("(3+4=").isNotEmpty())
    }

    @Test
    fun `fails on trailing characters after a complete expression`() {
        assertTrue(failureMessage("3+4 5=").isNotEmpty())
    }
}

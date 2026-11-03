package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RpnEvalTest {
    private fun success(expr: String): String {
        val result = RpnEval.evaluate(expr)
        check(result is SExprEval.Result.Success) { "expected success, got $result" }
        return result.resultText
    }

    private fun failureMessage(expr: String): String {
        val result = RpnEval.evaluate(expr)
        check(result is SExprEval.Result.Failure) { "expected failure, got $result" }
        return result.message
    }

    @Test
    fun `subtracts in push order, like a physical Forth stack`() {
        assertEquals("22", success("34 12 -"))
    }

    @Test
    fun `chains binary operators without parentheses`() {
        assertEquals("15", success("34 12 - 5 12 - +"))
    }

    @Test
    fun `divides in push order`() {
        assertEquals("2.5", success("5 2 /"))
    }

    @Test
    fun `rounds away binary floating-point noise from a subtraction`() {
        assertEquals("0.3", success("3.5 3.2 -"))
    }

    @Test
    fun `unary functions pop a single operand`() {
        assertEquals("3", success("9 sqrt"))
        assertEquals("5", success("-5 abs"))
    }

    @Test
    fun `formats whole-number results without a decimal point`() {
        assertEquals("6", success("1 2 3 + +"))
    }

    @Test
    fun `fails on an empty selection`() {
        assertTrue(failureMessage("").isNotEmpty())
        assertTrue(failureMessage("   ").isNotEmpty())
    }

    @Test
    fun `fails when a binary operator is missing an operand`() {
        assertTrue(failureMessage("34 -").isNotEmpty())
    }

    @Test
    fun `fails when the stack has leftover values`() {
        assertTrue(failureMessage("34 12").isNotEmpty())
    }

    @Test
    fun `fails on an unknown token`() {
        assertTrue(failureMessage("34 12 pow").contains("pow"))
    }
}

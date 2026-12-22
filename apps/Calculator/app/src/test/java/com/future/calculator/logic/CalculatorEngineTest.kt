package com.future.calculator.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {
    private fun type(vararg keys: String): CalcState {
        var s = CalcState()
        for (k in keys) {
            s = when (k) {
                "+" -> CalculatorEngine.operator(s, CalcOp.ADD)
                "-" -> CalculatorEngine.operator(s, CalcOp.SUB)
                "*" -> CalculatorEngine.operator(s, CalcOp.MUL)
                "/" -> CalculatorEngine.operator(s, CalcOp.DIV)
                "=" -> CalculatorEngine.equals(s).first
                "%" -> CalculatorEngine.percent(s)
                "." -> CalculatorEngine.inputDot(s)
                else -> k.fold(s) { acc, c -> CalculatorEngine.inputDigit(acc, c.toString()) }
            }
        }
        return s
    }

    @Test fun addition() = assertEquals("5", type("2", "+", "3", "=").display)

    @Test fun chainedOperatorsApplyLeftToRight() = assertEquals("20", type("2", "+", "3", "*", "4", "=").display)

    @Test fun secondOperatorReplacesFirst() = assertEquals("6", type("2", "+", "*", "3", "=").display)

    @Test fun decimals() = assertEquals("0.3", type("0", ".", "1", "+", "0", ".", "2", "=").display)

    @Test fun divisionByZeroIsError() = assertTrue(type("5", "/", "0", "=").isError)

    @Test fun equalsWithErrorHasNoHistory() = assertNull(CalculatorEngine.equals(type("5", "/", "0")).second)

    @Test fun powerKeepsAllDigits() {
        var s = CalculatorEngine.operator(type("2"), CalcOp.POW)
        for (c in "40") s = CalculatorEngine.inputDigit(s, c.toString())
        assertEquals("1099511627776", CalculatorEngine.equals(s).first.display)
    }

    @Test fun squareKeepsAllDigits() = assertEquals("1234321", CalculatorEngine.integerPower(CalcState(display = "1111"), 2).display)

    @Test fun operatorAfterErrorDoesNotContinueFromZero() {
        val s = CalculatorEngine.operator(type("5", "/", "0", "="), CalcOp.ADD)
        assertTrue(s.isError)
        assertNull(s.pendingOp)
    }

    @Test fun digitAfterErrorStartsFresh() = assertEquals("7", CalculatorEngine.inputDigit(type("5", "/", "0", "="), "7").display)

    @Test fun percentAlone() = assertEquals("0.5", type("50", "%").display)

    @Test fun percentOfFirstOperandWithAddition() = assertEquals("220", type("200", "+", "10", "%", "=").display)

    @Test fun percentWithSubtraction() = assertEquals("180", type("200", "-", "10", "%", "=").display)

    @Test fun percentWithMultiplication() = assertEquals("20", type("200", "*", "10", "%", "=").display)

    @Test fun digitAfterPercentStartsNewNumber() = assertEquals("3", type("50", "%", "3").display)

    @Test fun inputIsCappedAt15Digits() = assertEquals(15, type("1234567890123456789").display.length)

    @Test fun hugeResultsUseScientificNotation() {
        val s = CalculatorEngine.factorial(type("170"))
        assertTrue(s.display, s.display.length <= 20 && s.display.contains("E+306"))
    }

    /** x² שוב ושוב: נגמר בשגיאה ולא בחריגת זיכרון. */
    @Test fun repeatedSquaringEndsInError() {
        var s = type("9")
        repeat(40) { s = CalculatorEngine.integerPower(s, 2) }
        assertTrue(s.isError)
    }

    @Test fun repeatedSquaringOfFractionEndsInZero() {
        var s = type("0", ".", "1")
        repeat(40) { s = CalculatorEngine.integerPower(s, 2) }
        assertEquals("0", s.display)
    }

    @Test fun equalsReturnsHistoryEntry() {
        val (state, entry) = CalculatorEngine.equals(type("6", "*", "7"))
        assertEquals("42", state.display)
        assertEquals("6 × 7", entry?.expression)
    }

    @Test fun equalsWithoutOperationHasNoHistory() = assertNull(CalculatorEngine.equals(type("6")).second)

    @Test fun backspaceToZero() = assertEquals("0", CalculatorEngine.backspace(type("7")).display)

    @Test fun addingFifteenDigitsKeepsEveryDigit() = assertEquals("1234567890124", CalculatorEngine.equals(type("1234567890123", "+", "1")).first.display)

    @Test fun negateKeepsSignWhenTypingNextOperand() = assertEquals("2", CalculatorEngine.equals(CalculatorEngine.inputDigit(CalculatorEngine.negate(type("5", "+")), "3")).first.display)

    @Test fun percentThenOperatorAppliesPendingAddition() = assertEquals("225", type("200", "+", "10", "%", "+", "5", "=").display)

    @Test fun oddRootOfNegativeNumber() {
        // ∛-8 = -2. קודם ה-3 שהוקלד אחרי הפעולה "ירש" את המינוס של -8 (ונבדק -0.5).
        val s = CalculatorEngine.operator(CalcState(display = "-8", startFresh = false), CalcOp.ROOT)
        assertEquals("-2", CalculatorEngine.equals(CalculatorEngine.inputDigit(s, "3")).first.display)
    }
}

package com.future.calculator.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEdgeCasesTest {
    private fun type(start: CalcState = CalcState(), vararg keys: String): CalcState {
        var s = start
        for (k in keys) {
            s = when (k) {
                "+" -> CalculatorEngine.operator(s, CalcOp.ADD)
                "-" -> CalculatorEngine.operator(s, CalcOp.SUB)
                "*" -> CalculatorEngine.operator(s, CalcOp.MUL)
                "/" -> CalculatorEngine.operator(s, CalcOp.DIV)
                "^" -> CalculatorEngine.operator(s, CalcOp.POW)
                "mod" -> CalculatorEngine.operator(s, CalcOp.MOD)
                "=" -> CalculatorEngine.equals(s).first
                "%" -> CalculatorEngine.percent(s)
                "." -> CalculatorEngine.inputDot(s)
                "±" -> CalculatorEngine.negate(s)
                "<" -> CalculatorEngine.backspace(s)
                else -> k.fold(s) { acc, c -> CalculatorEngine.inputDigit(acc, c.toString()) }
            }
        }
        return s
    }

    private fun calc(vararg keys: String) = type(CalcState(), *keys)

    // --- באג: סימן של תוצאה שלילית דלף למספר הבא ---

    @Test fun negativeIntermediateResultDoesNotNegateNextOperand() =
        assertEquals("-2", calc("0", "-", "5", "+", "3", "=").display)

    @Test fun digitAfterNegativeResultStartsPositiveNumber() =
        assertEquals("7", calc("0", "-", "5", "=", "7").display)

    @Test fun dotAfterNegativeIntermediateResultIsPositive() =
        assertEquals("-4.5", calc("0", "-", "5", "+", ".", "5", "=").display)

    @Test fun plusMinusAfterOperatorStillNegatesNextOperand() =
        assertEquals("7", calc("10", "+", "±", "3", "=").display)

    @Test fun negativeZeroThenDigitDoesNotShowLeadingZero() =
        assertEquals("-5", calc("5", "+", "±", "0", "5").display)

    @Test fun negativeExponent() = assertEquals("0.5", calc("2", "^", "±", "1", "=").display)

    // --- באג: 10ˣ אחרי שגיאה חישב מ-0 ---

    @Test fun tenPowAfterErrorStaysError() =
        assertTrue(CalculatorEngine.tenPow(calc("5", "/", "0", "=")).isError)

    @Test fun tenPowIntegerIsExact() =
        assertEquals("1000", CalculatorEngine.tenPow(calc("3")).display)

    // --- דיוק ופעולות ברצף ---

    @Test fun oneThirdRoundsToTwelveSignificantDigits() =
        assertEquals("0.333333333333", calc("1", "/", "3", "=").display)

    @Test fun twoThirdsRoundsHalfUp() =
        assertEquals("0.666666666667", calc("2", "/", "3", "=").display)

    @Test fun chainedSubtractionIsLeftToRight() = assertEquals("5", calc("10", "-", "2", "-", "3", "=").display)

    @Test fun noOperatorPrecedenceLikePocketCalculator() =
        assertEquals("50", calc("2", "*", "3", "+", "4", "*", "5", "=").display)

    @Test fun operatorAfterEqualsContinuesFromResult() =
        assertEquals("20", calc("2", "+", "3", "=", "*", "4", "=").display)

    @Test fun zeroDividedByNumber() = assertEquals("0", calc("0", "/", "5", "=").display)

    @Test fun modulo() {
        assertEquals("1", calc("7", "mod", "3", "=").display)
        assertTrue(calc("7", "mod", "0", "=").isError)
    }

    @Test fun percentOfZeroThenDivideIsError() = assertTrue(calc("50", "/", "0", "%", "=").isError)

    // --- קלט ---

    @Test fun secondDotIsIgnored() = assertEquals("1.5", calc("1", ".", ".", "5").display)

    @Test fun backspaceDoesNotTouchAResult() = assertEquals("5", calc("2", "+", "3", "=", "<").display)

    @Test fun backspaceOnSingleNegativeDigitGivesZero() =
        assertEquals("0", CalculatorEngine.backspace(CalcState(display = "-5", startFresh = false)).display)

    @Test fun newNumberAfterEqualsClearsExpressionLine() {
        val afterEquals = calc("2", "+", "3", "=")
        assertEquals("2 + 3 =", afterEquals.expressionLine)
        assertEquals("", type(afterEquals, "9").expressionLine)
    }

    // --- פונקציות ---

    @Test fun factorialEdges() {
        assertEquals("1", CalculatorEngine.factorial(calc("0")).display)
        assertEquals("120", CalculatorEngine.factorial(calc("5")).display)
        assertTrue(CalculatorEngine.factorial(calc("2", ".", "5")).isError)
        assertTrue(CalculatorEngine.factorial(calc("171")).isError)
    }

    @Test fun squareRootOfNegativeIsError() =
        assertTrue(CalculatorEngine.unary(calc("4", "±")) { Math.sqrt(it) }.isError)

    @Test fun reciprocalOfZeroIsError() =
        assertTrue(CalculatorEngine.unary(calc("0")) { 1.0 / it }.isError)

    // --- היסטוריה ---

    @Test fun historyRoundTripAndSkipsBrokenLines() {
        val entries = listOf(CalcHistoryEntry("2 + 3", "5"), CalcHistoryEntry("1 ÷ 3", "0.333333333333"))
        val raw = CalcHistoryFormat.serialize(entries)
        assertEquals(entries, CalcHistoryFormat.parse(raw))
        assertEquals(entries, CalcHistoryFormat.parse(raw + "\nbroken line\n\n"))
        assertEquals(emptyList<CalcHistoryEntry>(), CalcHistoryFormat.parse(""))
    }
}

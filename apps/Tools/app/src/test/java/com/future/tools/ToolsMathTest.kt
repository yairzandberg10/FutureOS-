package com.future.tools

import com.future.tools.logic.FinanceMath
import com.future.tools.logic.PasswordGen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ToolsMathTest {

    @Test
    fun percentOf_discountAndVat() {
        assertEquals(25.0, FinanceMath.percentOf(100.0, 25.0), 1e-9)
        assertEquals(18.0, FinanceMath.percentOf(100.0, 18.0), 1e-9)
        assertEquals(0.0, FinanceMath.percentOf(0.0, 50.0), 1e-9)
    }

    @Test
    fun loan_knownSpitzerValue() {
        // 100,000 ב-5% ל-30 שנה: 536.82 לחודש (ערך מוכר של לוח שפיצר)
        assertEquals(536.82, FinanceMath.loanMonthlyPayment(100_000.0, 5.0, 360), 0.01)
    }

    @Test
    fun loan_zeroRateSplitsEvenly() {
        assertEquals(1000.0, FinanceMath.loanMonthlyPayment(12_000.0, 0.0, 12), 1e-9)
    }

    @Test
    fun loan_zeroMonthsDoesNotDivideByZero() {
        val p = FinanceMath.loanMonthlyPayment(1200.0, 0.0, 0)
        assertTrue(p.isFinite())
        assertEquals(1200.0, p, 1e-9)
    }

    @Test
    fun loan_totalIsAtLeastPrincipal() {
        for (rate in listOf(0.0, 1.5, 4.0, 12.0)) {
            val pay = FinanceMath.loanMonthlyPayment(50_000.0, rate, 60)
            assertTrue(pay * 60 >= 50_000.0 - 1e-6)
        }
    }

    @Test
    fun password_hasRequestedLength() {
        for (len in listOf(4, 8, 12, 32)) {
            assertEquals(len, PasswordGen.generate(len, true, true, true, Random(len.toLong())).length)
        }
    }

    @Test
    fun password_containsEverySelectedGroup() {
        repeat(200) { seed ->
            val pw = PasswordGen.generate(6, true, true, true, Random(seed.toLong()))
            assertTrue(pw.any { it in PasswordGen.LOWER })
            assertTrue(pw.any { it in PasswordGen.UPPER })
            assertTrue(pw.any { it in PasswordGen.DIGITS })
            assertTrue(pw.any { it in PasswordGen.SYMBOLS })
        }
    }

    @Test
    fun password_onlyLowercaseWhenNothingElseSelected() {
        val pw = PasswordGen.generate(20, false, false, false, Random(7))
        assertTrue(pw.all { it in PasswordGen.LOWER })
    }

    @Test
    fun password_tooShortForGroupsStillFitsAllGroups() {
        val pw = PasswordGen.generate(2, true, true, true, Random(1))
        assertEquals(4, pw.length)
    }

    @Test
    fun strength_levels() {
        assertEquals(0, PasswordGen.strengthLevel(8, false, false, false))
        assertEquals(1, PasswordGen.strengthLevel(20, true, false, false))
        assertEquals(2, PasswordGen.strengthLevel(18, true, true, true))
    }
}

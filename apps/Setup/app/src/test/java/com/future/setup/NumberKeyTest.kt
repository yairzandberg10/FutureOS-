package com.future.setup

import com.future.setup.importers.numberKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NumberKeyTest {
    @Test fun oneNumberInItsManyForms() {
        val key = numberKey("050-123-4567")
        listOf("+972 50 123 4567", "00972501234567", "0501234567").forEach { assertEquals(it, key, numberKey(it)) }
        assertNotEquals(key, numberKey("0501234568"))
    }
    @Test fun shortNumbersAndNamesStayWhole() {
        assertEquals("*100", numberKey("*100"))
        assertNotEquals(numberKey("100"), numberKey("*100"))
        assertEquals("bank", numberKey("Bank"))
    }
}

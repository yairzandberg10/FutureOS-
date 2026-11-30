package com.future.messages

import com.future.messages.data.SmsTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsTargetTest {
    @Test fun plainNumber() = assertEquals("0501234567" to "", SmsTarget.parse("0501234567"))

    @Test fun internationalNumberKeepsPlus() = assertEquals("+972501234567" to "", SmsTarget.parse("+972501234567"))

    @Test fun bodyFromQuery() = assertEquals("050" to "שלום עולם", SmsTarget.parse("050?body=שלום עולם"))

    @Test fun bodyAmongOtherParams() = assertEquals("050" to "hi", SmsTarget.parse("050?subject=x&body=hi"))

    @Test fun trimsSpaces() = assertEquals("050 123" to "", SmsTarget.parse("  050 123 "))

    @Test fun emptyAddress() = assertEquals("" to "", SmsTarget.parse(""))

    @Test fun groupDetection() {
        assertTrue(SmsTarget.isGroup("050,052"))
        assertTrue(SmsTarget.isGroup("050;052"))
        assertFalse(SmsTarget.isGroup("0501234567"))
    }
}

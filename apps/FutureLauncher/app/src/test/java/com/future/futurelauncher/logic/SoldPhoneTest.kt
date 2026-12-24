package com.future.futurelauncher.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoldPhoneTest {
    @Test
    fun onlyOneMeansLocked() {
        assertTrue(SoldPhone.isLockedValue("1"))
        assertTrue(SoldPhone.isLockedValue(" 1\n"))
        assertFalse(SoldPhone.isLockedValue("0"))
        assertFalse(SoldPhone.isLockedValue(""))
        assertFalse(SoldPhone.isLockedValue(null))
    }
}

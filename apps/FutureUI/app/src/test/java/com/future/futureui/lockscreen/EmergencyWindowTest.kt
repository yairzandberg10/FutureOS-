package com.future.futureui.lockscreen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyWindowTest {
    @Test
    fun onlyTheEmergencyDialerMayReplaceTheLock() {
        assertTrue(EmergencyWindow.isEmergencyDialer("com.android.phone", "com.android.phone.EmergencyDialer"))
        assertFalse(EmergencyWindow.isEmergencyDialer("com.android.phone", "android.app.AlertDialog"))
        assertFalse(EmergencyWindow.isEmergencyDialer("com.android.phone", "com.android.phone.settings.PhoneAccountSettingsActivity"))
        assertFalse(EmergencyWindow.isEmergencyDialer("com.android.phone", null))
        assertFalse(EmergencyWindow.isEmergencyDialer("com.evil", "com.evil.EmergencyDialer"))
        assertFalse(EmergencyWindow.isEmergencyDialer(null, "com.android.phone.EmergencyDialer"))
    }

    @Test
    fun itsOwnDialogsMayStayButOtherPhoneScreensMayNot() {
        assertTrue(EmergencyWindow.mayStay("com.android.phone", "com.android.phone.EmergencyDialer"))
        assertTrue(EmergencyWindow.mayStay("com.android.phone", "android.app.AlertDialog"))
        assertFalse(EmergencyWindow.mayStay("com.android.phone", "com.android.phone.MobileNetworkSettings"))
        assertFalse(EmergencyWindow.mayStay("com.future.settings", "android.app.AlertDialog"))
    }
}

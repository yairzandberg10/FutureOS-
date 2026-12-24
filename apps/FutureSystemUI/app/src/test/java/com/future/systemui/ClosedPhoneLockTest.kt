package com.future.systemui

import com.future.systemui.security.ClosedPhoneLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClosedPhoneLockTest {
    @Test
    fun onlyOneMeansLocked() {
        assertTrue(ClosedPhoneLock.isLockedValue("1"))
        assertTrue(ClosedPhoneLock.isLockedValue(" 1\n"))
        assertFalse(ClosedPhoneLock.isLockedValue(null))
        assertFalse(ClosedPhoneLock.isLockedValue("0"))
        assertFalse(ClosedPhoneLock.isLockedValue(""))
    }

    @Test
    fun devPhoneIsNotLocked() {
        // JVM: no android.os.SystemProperties -> not locked, nothing is applied
        assertFalse(ClosedPhoneLock.isLocked())
    }

    @Test
    fun coversTheSoldPhoneRestrictions() {
        val r = ClosedPhoneLock.RESTRICTIONS
        for (key in listOf(
            "no_install_unknown_sources_globally", "no_install_unknown_sources", "no_debugging_features",
            "no_safe_boot", "no_add_user", "no_add_managed_profile", "no_config_credentials", "no_config_vpn",
            "no_physical_media", "no_usb_file_transfer",
        )) assertTrue(key, key in r)
        assertFalse("no_factory_reset" in r)
        assertEquals(r.size, r.toSet().size)
    }
}

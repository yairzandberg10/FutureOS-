package com.future.futureui

import com.future.futureui.security.ClosedPhoneLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClosedPhoneLockTest {
    @Test
    fun onlyOneMeansLocked() {
        assertTrue(ClosedPhoneLock.isLockedValue("1"))
        assertFalse(ClosedPhoneLock.isLockedValue(null))
        assertFalse(ClosedPhoneLock.isLockedValue("0"))
        assertFalse(ClosedPhoneLock.isLockedValue(""))
    }

    @Test
    fun devPhoneIsNotLocked() {
        assertFalse(ClosedPhoneLock.isLocked())
    }

    @Test
    fun coversInstallAndDebugging() {
        val r = ClosedPhoneLock.RESTRICTIONS
        assertTrue("no_install_unknown_sources_globally" in r)
        assertTrue("no_debugging_features" in r)
        assertTrue("no_add_user" in r)
        assertTrue("no_add_managed_profile" in r)
    }

    @Test
    fun coversCredentialsVpnAndUsbMedia() {
        val r = ClosedPhoneLock.RESTRICTIONS
        assertTrue("no_config_credentials" in r)
        assertTrue("no_config_vpn" in r)
        assertTrue("no_physical_media" in r)
        assertTrue("no_usb_file_transfer" in r)
        // איפוס יצרן נשאר אפשרי בכוונה (טלפון שננעל בקוד שנשכח)
        assertFalse("no_factory_reset" in r)
    }
}

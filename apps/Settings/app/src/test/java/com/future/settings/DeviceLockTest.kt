package com.future.settings

import com.future.settings.utils.DeviceLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLockTest {
    @Test
    fun onlyOneMeansLocked() {
        assertTrue(DeviceLock.isLockedValue("1"))
        assertTrue(DeviceLock.isLockedValue(" 1\n"))
        assertFalse(DeviceLock.isLockedValue(null))
        assertFalse(DeviceLock.isLockedValue(""))
        assertFalse(DeviceLock.isLockedValue("0"))
        assertFalse(DeviceLock.isLockedValue("true"))
    }

    @Test
    fun unreadablePropertyOnTheJvmIsUnlocked() {
        // בבדיקת יחידה אין android.os.SystemProperties: הטלפון נחשב פתוח, כמו טלפון פיתוח
        assertFalse(DeviceLock.locked)
    }
}

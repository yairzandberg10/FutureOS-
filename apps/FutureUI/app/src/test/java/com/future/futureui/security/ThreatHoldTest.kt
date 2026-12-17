package com.future.futureui.security

import com.future.futureui.security.ThreatScanner.Kind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreatHoldTest {
    @Test
    fun sideloadedIsHeldOnlyOnTheSoldPhone() {
        assertTrue(ThreatBlocker.isHold(Kind.SIDELOADED, locked = true))
        assertFalse(ThreatBlocker.isHold(Kind.SIDELOADED, locked = false))
    }

    @Test
    fun malwareAndSuspiciousAreAlwaysHeld() {
        for (locked in listOf(true, false)) {
            assertTrue(ThreatBlocker.isHold(Kind.KNOWN_MALWARE, locked))
            assertTrue(ThreatBlocker.isHold(Kind.SUSPICIOUS, locked))
        }
    }

    @Test
    fun capabilitiesAreBlockedNotHeld() {
        for (k in listOf(Kind.ACCESSIBILITY, Kind.NOTIFICATION_LISTENER, Kind.SMS_READER, Kind.OVERLAY, Kind.INSTALLER, Kind.PROXY)) {
            assertFalse(k.name, ThreatBlocker.isHold(k, locked = true))
        }
    }

    @Test
    fun devPhoneDefaultIsUnchanged() {
        // JVM has no ro.futureos.locked: the default argument reads "not locked"
        assertFalse(ThreatBlocker.isHold(Kind.SIDELOADED))
    }
}

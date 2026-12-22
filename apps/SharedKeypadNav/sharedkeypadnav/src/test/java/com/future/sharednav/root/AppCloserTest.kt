package com.future.sharednav.root

import org.junit.Assert.assertEquals
import org.junit.Test

class AppCloserTest {
    @Test fun appsWithAlarmsAreNotForceStopped() =
        assertEquals("am kill 'com.future.clock'", AppCloser.command("com.future.clock", hasScheduledWork = true))

    @Test fun otherAppsAreForceStopped() =
        assertEquals("am force-stop 'com.future.notes'", AppCloser.command("com.future.notes", hasScheduledWork = false))
}

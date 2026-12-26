package com.future.futurelauncher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstSetupTest {
    @Test fun setupOfTheRomOpens() = assertTrue(FirstSetup.trusted(system = true, waiting = false) { false })

    @Test fun setupFromTheFlashKitOpensOnANewPhone() = assertTrue(FirstSetup.trusted(system = false, waiting = true) { true })

    @Test fun setupInstalledOnAPhoneInUseStaysClosed() = assertFalse(FirstSetup.trusted(system = false, waiting = false) { true })

    @Test fun anotherAppWithThisNameStaysClosed() = assertFalse(FirstSetup.trusted(system = false, waiting = true) { false })

    @Test fun iconOnlyOnAPhoneThatWasInUse() {
        assertTrue(FirstSetup.inUse(system = false, done = null))
        // A phone that is sold: the setup in its system, or a kit that wrote 0 (waiting) and the setup that wrote 1 (finished).
        assertFalse(FirstSetup.inUse(system = true, done = null))
        assertFalse(FirstSetup.inUse(system = false, done = "0"))
        assertFalse(FirstSetup.inUse(system = false, done = "1"))
    }
}

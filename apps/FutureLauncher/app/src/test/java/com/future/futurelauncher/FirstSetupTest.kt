package com.future.futurelauncher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstSetupTest {
    @Test fun setupOfTheRomOpens() = assertTrue(FirstSetup.trusted(system = true, waiting = false) { false })

    @Test fun setupFromTheFlashKitOpensOnANewPhone() = assertTrue(FirstSetup.trusted(system = false, waiting = true) { true })

    @Test fun setupInstalledOnAPhoneInUseStaysClosed() = assertFalse(FirstSetup.trusted(system = false, waiting = false) { true })

    @Test fun anotherAppWithThisNameStaysClosed() = assertFalse(FirstSetup.trusted(system = false, waiting = true) { false })
}

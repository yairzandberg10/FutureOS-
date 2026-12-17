package com.future.settings.update

import com.future.settings.update.UpdatePolicy.InstallPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** איזו דרך התקנה נבחרת (security review C6): ב-ROM לעולם לא דרך "מקורות לא ידועים". */
class InstallPathTest {

    @Test
    fun `INSTALL_PACKAGES granted always means the privileged path, whatever else is true`() {
        for (canRequest in listOf(true, false)) {
            for (restricted in listOf(true, false)) {
                assertEquals(InstallPath.Privileged, UpdatePolicy.installPath(true, canRequest, restricted))
            }
        }
    }

    @Test
    fun `locked phone without INSTALL_PACKAGES is blocked and never offered the unknown sources setting`() {
        for (canRequest in listOf(true, false)) {
            val path = UpdatePolicy.installPath(false, canRequest, true)
            assertEquals(InstallPath.Blocked, path)
            assertFalse(UpdatePolicy.canStartInstall(path))
            assertFalse(UpdatePolicy.offerUnknownSourcesSetting(path))
        }
    }

    @Test
    fun `dev phone that allowed Settings to install keeps the confirm screen flow`() {
        val path = UpdatePolicy.installPath(false, true, false)
        assertEquals(InstallPath.UserConfirm, path)
        assertTrue(UpdatePolicy.canStartInstall(path))
        assertFalse(UpdatePolicy.offerUnknownSourcesSetting(path))
    }

    @Test
    fun `dev phone that did not allow it yet is offered the setting and cannot install`() {
        val path = UpdatePolicy.installPath(false, false, false)
        assertEquals(InstallPath.NeedsUnknownSources, path)
        assertFalse(UpdatePolicy.canStartInstall(path))
        assertTrue(UpdatePolicy.offerUnknownSourcesSetting(path))
    }

    @Test
    fun `the privileged path installs and never sends the user to the unknown sources setting`() {
        assertTrue(UpdatePolicy.canStartInstall(InstallPath.Privileged))
        assertFalse(UpdatePolicy.offerUnknownSourcesSetting(InstallPath.Privileged))
    }

    @Test
    fun `only the dev phone path without permission offers the setting`() {
        val offering = InstallPath.values().filter { UpdatePolicy.offerUnknownSourcesSetting(it) }
        assertEquals(listOf(InstallPath.NeedsUnknownSources), offering)
    }

    @Test
    fun `blocked has its own failure label`() {
        assertEquals("התקנת עדכונים חסומה בטלפון הזה", UpdatePolicy.failureLabel("blocked"))
    }
}

package com.future.assistant.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowedAppsTest {
    @Test
    fun voiceOpensOnlyWhatTheHomeScreenShows() {
        assertTrue(AllowedApps.isAllowed("com.future.music", developerMode = false))
        assertTrue(AllowedApps.isAllowed("com.alert.meserhadash", developerMode = false))
        for (pkg in listOf("com.android.browser", "com.android.chrome", "com.android.settings", "com.android.vending", "com.future.unknown")) {
            assertFalse(pkg, AllowedApps.isAllowed(pkg, developerMode = false))
            assertFalse(pkg, AllowedApps.isAllowed(pkg, developerMode = true))
        }
    }

    @Test
    fun developerAppsNeedDeveloperMode() {
        assertFalse(AllowedApps.isAllowed("com.future.terminal", developerMode = false))
        assertTrue(AllowedApps.isAllowed("com.future.terminal", developerMode = true))
    }
}

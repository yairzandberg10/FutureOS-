package com.future.futureui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.future.futureui.lockscreen.logic.LockSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** הקוד נשמר ונבדק מול ה-Keystore. משאיר את הקוד 1234 מוגדר בשביל .github/scripts/lock-smoke.sh. */
@RunWith(AndroidJUnit4::class)
class LockSetupTest {
    @Test
    fun pinIsStoredAndVerified() {
        val settings = LockSettings(InstrumentationRegistry.getInstrumentation().targetContext)
        settings.enabled = true
        assertTrue(settings.pin.setPin("1234"))
        assertFalse(settings.pin.verifyPin("4321"))
        assertTrue(settings.pin.verifyPin("1234"))
        // apply() רץ ברקע, והתהליך של הבדיקה נסגר מיד אחריה
        settings.prefs.edit().putBoolean("lock_smoke", true).commit()
    }
}

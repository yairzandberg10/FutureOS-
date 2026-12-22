package com.future.settings

import android.view.KeyEvent
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.future.sharednav.i18n.tr
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Settings with keys only (docs/TEST-PLAN.md section 3). The main menu starts on "חיבורים";
 * two DOWN presses reach "צלילים", OK opens it, BACK returns, and focus must come back to the
 * same row: a second OK opens "צלילים" again (from "חיבורים" it would open another screen).
 * Texts go through tr(), so the test passes in any emulator language.
 */
@RunWith(AndroidJUnit4::class)
class SettingsKeypadTest {

    @get:Rule(order = 0)
    val keypad = KeypadModeRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /** A header that exists only on the sound screen. */
    private val soundScreenOnly get() = tr("עוצמת שמע")
    private val mainMenuOnly get() = tr("עיקרי")

    @Test
    fun downOkOpensSubScreenAndBackRestoresFocus() {
        Keypad.waitFor(compose, mainMenuOnly)
        compose.waitUntil(Keypad.TIMEOUT_MS) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }

        // חיבורים -> Wi-Fi -> צלילים, OK
        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        Keypad.waitFor(compose, soundScreenOnly)
        Keypad.waitGone(compose, mainMenuOnly)

        Keypad.press(compose, KeyEvent.KEYCODE_BACK)
        Keypad.waitFor(compose, mainMenuOnly)
        Keypad.waitGone(compose, soundScreenOnly)
        compose.waitUntil(Keypad.TIMEOUT_MS) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("Settings closed on BACK from a sub-screen", !compose.activity.isFinishing)

        // Temporary: repeat to catch the intermittent failure with its log
        repeat(8) { round ->
            if (round > 0) {
                Keypad.press(compose, KeyEvent.KEYCODE_DPAD_CENTER)
                Keypad.waitFor(compose, soundScreenOnly)
                Keypad.press(compose, KeyEvent.KEYCODE_BACK)
                Keypad.waitFor(compose, mainMenuOnly)
                Keypad.waitGone(compose, soundScreenOnly)
            }
        }

        // Focus was restored to "צלילים": OK opens the same screen again
        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_CENTER)
        Keypad.waitFor(compose, soundScreenOnly)
        Keypad.press(compose, KeyEvent.KEYCODE_BACK)
        Keypad.waitFor(compose, mainMenuOnly)
    }
}

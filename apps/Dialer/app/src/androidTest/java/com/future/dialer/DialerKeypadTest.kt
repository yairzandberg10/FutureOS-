package com.future.dialer

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.future.sharednav.i18n.tr
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The dialer with keys only (docs/TEST-PLAN.md section 3). Digits come through
 * MainActivity.onKeyDown: a digit in the call log opens the dialpad with it, BACK deletes one
 * digit, and BACK on an empty dialpad goes back to the call log.
 *
 * Hermetic: the emulator has no SIM, contacts or call log. The app is made the default dialer
 * (it shows only "set as default" otherwise) and gets its permissions up front, so no system
 * dialog takes the keys. No call is placed: OK/CALL are never pressed with digits typed.
 */
@RunWith(AndroidJUnit4::class)
class DialerKeypadTest {

    @get:Rule(order = 0)
    val keypad = KeypadModeRule(
        permissions = listOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.RECORD_AUDIO,
        ),
        shellSetup = listOf(
            "cmd role add-role-holder android.app.role.DIALER " +
                InstrumentationRegistry.getInstrumentation().targetContext.packageName,
        ),
    )

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun digitsAppearAndBackClearsThenLeavesTheDialpad() {
        val roles = compose.activity.getSystemService(Context.ROLE_SERVICE) as RoleManager
        compose.waitUntil(Keypad.TIMEOUT_MS) { roles.isRoleHeld(RoleManager.ROLE_DIALER) }
        assertTrue("the test could not make the app the default dialer", roles.isRoleHeld(RoleManager.ROLE_DIALER))

        val placeholder = tr("הקלד מספר")
        // A digit in the call log opens the dialpad with that digit
        Keypad.press(compose, KeyEvent.KEYCODE_0)
        Keypad.waitFor(compose, "0")
        Keypad.press(compose, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_7)
        Keypad.waitFor(compose, "0527")
        compose.onNodeWithText("0527").assertIsDisplayed()

        // BACK deletes one digit at a time
        Keypad.press(compose, KeyEvent.KEYCODE_BACK)
        Keypad.waitFor(compose, "052")
        Keypad.press(compose, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BACK)
        Keypad.waitFor(compose, placeholder)
        compose.onNodeWithText(placeholder).assertIsDisplayed()

        // BACK on an empty dialpad returns to the call log, the app stays open
        Keypad.press(compose, KeyEvent.KEYCODE_BACK)
        Keypad.waitGone(compose, placeholder)
        assertFalse("BACK on the empty dialpad closed the dialer", compose.activity.isFinishing)
    }
}

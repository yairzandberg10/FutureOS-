package com.future.calculator

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The calculator with keys only (docs/TEST-PLAN.md section 3): digits from the keypad,
 * UP = +, OK = "=", BACK clears. No touch.
 */
@RunWith(AndroidJUnit4::class)
class CalculatorKeypadTest {

    @get:Rule(order = 0)
    val keypad = KeypadModeRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun typeTwoPlusThree() {
        Keypad.waitFor(compose, "=")
        Keypad.press(compose, KeyEvent.KEYCODE_2)
        Keypad.waitFor(compose, "2")
        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_DPAD_CENTER)
    }

    @Test
    fun twoPlusThreeWithKeysShowsFive() {
        typeTwoPlusThree()
        Keypad.waitFor(compose, "5")
        compose.onNodeWithText("5").assertIsDisplayed()
    }

    @Test
    fun backAfterAResultClearsTheDisplay() {
        typeTwoPlusThree()
        Keypad.waitFor(compose, "5")
        Keypad.press(compose, KeyEvent.KEYCODE_BACK)
        Keypad.waitGone(compose, "5")
        compose.onNodeWithText("0").assertIsDisplayed()
    }
}

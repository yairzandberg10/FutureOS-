package com.future.contact

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.future.contact.data.ContactsRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/**
 * A long contact list with keys only: every DOWN and UP moves the focus by exactly one row, and
 * UP gets all the way back to the first contact. The phone is 640x960; both densities that the
 * project uses are checked.
 */
@RunWith(AndroidJUnit4::class)
class ContactsScrollTest {

    private val names = (1..24).map { "Test %02d".format(it) }

    /** Filled as the test walks, so it is reported even when the activity fails to close. */
    private val trace = StringBuilder()

    @get:Rule(order = 0)
    val keypad = KeypadModeRule(
        permissions = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS),
    )

    @get:Rule(order = 1)
    val seed = TestRule { base: Statement, description: Description ->
        object : Statement() {
            override fun evaluate() {
                // Before the activity starts: a density change recreates a running one
                Keypad.shell("wm density ${if (description.methodName.endsWith("320")) 320 else 240}")
                Thread.sleep(2000)
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                val repository = ContactsRepository(context)
                if (repository.getAllContacts().none { it.name == names.first() }) {
                    names.forEachIndexed { i, name -> repository.addContact(name, "05012300%02d".format(i)) }
                }
                // Temporary: report the trace from CI, whatever happens
                try {
                    base.evaluate()
                } catch (e: Throwable) {
                    throw AssertionError("TRACE $trace :: ${e.stackTraceToString().take(1500)} :: ${e.suppressed.joinToString { it.toString() }}", e)
                }
                throw AssertionError("TRACE $trace :: passed")
            }
        }
    }

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    /** The focused node: the first text of the row (or button) and where it is on screen. */
    private fun focus(): Pair<String, Int> {
        val node = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return "-" to -1
        // A row's first text is the avatar's initials; the contact name starts with "Test"
        val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        val text = texts.firstOrNull { it.startsWith("Test") } ?: texts.firstOrNull()
            ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: "?"
        return text to node.boundsInRoot.top.toInt()
    }

    private fun walk(density: Int) {
        trace.append("density $density launched")
        Keypad.waitFor(compose, names.first())
        trace.append(" | list shown, focus ${focus()}")
        compose.waitUntil(Keypad.TIMEOUT_MS) { focus().first == names.first() }
        trace.append(" | start ${focus()}")
        val seen = mutableListOf(focus().first)
        repeat(15) {
            Keypad.press(compose, KeyEvent.KEYCODE_DPAD_DOWN)
            Thread.sleep(250)
            compose.waitForIdle()
            trace.append(" | D ${focus()}")
            seen += focus().first
        }
        repeat(15) {
            Keypad.press(compose, KeyEvent.KEYCODE_DPAD_UP)
            Thread.sleep(250)
            compose.waitForIdle()
            trace.append(" | U ${focus()}")
            seen += focus().first
        }
        val expected = names.take(16) + names.take(15).reversed()
        assertEquals("density $density: $trace", expected, seen)
    }

    @Test
    fun upAndDownMoveOneRowAt240() = walk(240)

    @Test
    fun upAndDownMoveOneRowAt320() = walk(320)
}

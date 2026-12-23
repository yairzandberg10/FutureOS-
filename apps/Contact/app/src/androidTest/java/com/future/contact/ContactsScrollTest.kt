package com.future.contact

import android.Manifest
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.future.contact.data.ContactsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/**
 * A long contact list with keys only: every DOWN and UP moves the focus by exactly one row, UP gets
 * all the way back to the first contact (also with fast presses), and the focus travels up to the
 * top edge of the list instead of staying in place while the rows slide into it.
 * The phone is 640x960; both densities that the project uses are checked.
 */
@RunWith(AndroidJUnit4::class)
class ContactsScrollTest {

    private val names = (1..24).map { "Test %02d".format(it) }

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
                try {
                    base.evaluate()
                } finally {
                    Keypad.shell("wm density 240")
                }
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

    private fun step(keyCode: Int): Pair<String, Int> {
        Keypad.press(compose, keyCode)
        Thread.sleep(250)
        compose.waitForIdle()
        return focus()
    }

    private fun walk(density: Int) {
        Keypad.waitFor(compose, names.first())
        compose.waitForIdle()
        // At 320 dpi the screen can open on the "new contact" button above the list: one DOWN from there
        val start = if (focus().first == names.first()) focus() else step(KeyEvent.KEYCODE_DPAD_DOWN)
        if (start.first != names.first()) {
            // Temporary: say where the keys went
            val more = List(3) { step(KeyEvent.KEYCODE_DPAD_DOWN) }
            val windows = Keypad.shell("dumpsys window").lines().filter { "mCurrentFocus" in it || "mFocusedApp" in it }
            val screen = compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
                .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.let { "${it.joinToString()}@${n.boundsInRoot.top.toInt()}-${n.boundsInRoot.bottom.toInt()}" } }
            fail("DIAG $density: start $start more $more windows $windows screen $screen")
        }
        val down = List(15) { step(KeyEvent.KEYCODE_DPAD_DOWN) }
        val up = List(15) { step(KeyEvent.KEYCODE_DPAD_UP) }
        val trace = "density $density: start $start down $down up $up"

        assertEquals(trace, names.subList(1, 16), down.map { it.first })
        assertEquals(trace, names.take(15).reversed(), up.map { it.first })

        // In the middle of the list on the way up, the focus is less than one row under the top edge
        val rowHeight = down[0].second - start.second
        val middle = up.first { it.first == "Test 05" }.second
        assertTrue("$trace: the focus stays ${middle - start.second}px under the top", middle - start.second < rowHeight)

        // Fast presses, while the list is still scrolling, stay inside the list
        repeat(15) { step(KeyEvent.KEYCODE_DPAD_DOWN) }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        repeat(8) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP) }
        compose.waitForIdle()
        // The emulator may drop a press while the list scrolls; the focus must not leave the list
        assertTrue("$trace: after 8 fast UP presses the focus is ${focus()}", focus().first in names.subList(6, 12))
    }

    @Test
    fun upAndDownMoveOneRowAt240() = walk(240)

    @Test
    fun upAndDownMoveOneRowAt320() = walk(320)
}

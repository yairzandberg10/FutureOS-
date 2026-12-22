package com.future.settings

import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Key presses for UI tests on a keys-only phone (docs/TEST-PLAN.md section 3).
 *
 * Every press is a real KeyEvent injected into the focused window, the same path as
 * `adb shell input keyevent`: Activity.dispatchKeyEvent -> Compose focus (onKeyEvent, clickable)
 * -> Activity.onKeyDown -> BackHandler. Compose's performKeyInput would skip the Activity and
 * BackHandler, which is where the Dialer reads digits and every app reads BACK. No touch, ever.
 */
object Keypad {
    const val TIMEOUT_MS = 10_000L

    fun press(rule: ComposeTestRule, vararg keyCodes: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        for (code in keyCodes) {
            rule.waitForIdle()
            instrumentation.sendKeyDownUpSync(code)
        }
        rule.waitForIdle()
    }

    fun exists(rule: ComposeTestRule, text: String): Boolean =
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    fun waitFor(rule: ComposeTestRule, text: String) {
        runCatching { rule.waitUntil(TIMEOUT_MS) { exists(rule, text) } }
            .onFailure {
                val first = "Screen: ${screen(rule)}. Log: ${System.getProperty("backdbg")}."
                press(rule, android.view.KeyEvent.KEYCODE_BACK)
                Thread.sleep(3000)
                rule.waitForIdle()
                throw AssertionError("\"$text\" not on screen. $first ${windows()}. AFTER SECOND BACK: ${screen(rule)}. Log: ${System.getProperty("backdbg")}", it)
            }
    }

    private fun windows(): String =
        (shell("dumpsys input_method") + shell("dumpsys window")).lines()
            .filter { "mInputShown" in it || "mCurrentFocus" in it || "mFocusedApp" in it }
            .joinToString(" ; ") { it.trim() }

    /** The texts and the focused node on screen, so a timeout in CI says where the app was. */
    private fun screen(rule: ComposeTestRule): String =
        rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                val focused = node.config.getOrNull(SemanticsProperties.Focused) == true
                if (text == null && !focused) null else (if (focused) "[focused] " else "") + text.orEmpty()
            }
            .joinToString(" | ")

    fun waitGone(rule: ComposeTestRule, text: String) = rule.waitUntil(TIMEOUT_MS) { !exists(rule, text) }

    /** Runs a shell command as the shell user and waits for it to finish. */
    fun shell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }
}

/**
 * Runs before the activity starts (use it with a lower rule order than the compose rule):
 * - leaves touch mode, like the phone, so `clickable` rows can take focus at all;
 * - grants the given runtime permissions, so no system dialog takes the window (and the keys);
 * - runs setup shell commands (for example a default-app role).
 */
class KeypadModeRule(
    private val permissions: List<String> = emptyList(),
    private val shellSetup: List<String> = emptyList(),
) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.setInTouchMode(false)
            val pkg = instrumentation.targetContext.packageName
            permissions.forEach { instrumentation.uiAutomation.grantRuntimePermission(pkg, it) }
            shellSetup.forEach { Keypad.shell(it) }
            base.evaluate()
        }
    }
}

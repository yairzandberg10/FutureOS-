package com.future.messages

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.future.messages.data.Contact
import com.future.messages.data.Conversation
import com.future.messages.ui.screens.ConversationListScreen
import com.future.sharednav.i18n.tr
import com.future.sharednav.theme.FutureTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The conversation list with keys only (docs/TEST-PLAN.md section 3), hermetic: the screen gets
 * fake data, the way MainActivity hands it the inbox, so no SMS, contacts, permission or
 * default-app role is needed. It first shows the loading state (as on the phone), then the data.
 */
@RunWith(AndroidJUnit4::class)
class ConversationListKeypadTest {

    @get:Rule(order = 0)
    val keypad = KeypadModeRule()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val opened = mutableListOf<Long>()
    private var composeClicks = 0

    private fun show(data: List<Conversation>) {
        var conversations by mutableStateOf(emptyList<Conversation>())
        var loading by mutableStateOf(true)
        compose.setContent {
            ConversationListScreen(
                conversations = conversations,
                theme = FutureTheme(isDarkMode = true, accentColor = Color.White),
                isLoading = loading,
                onConversationClick = { opened += it.threadId },
                onComposeClick = { composeClicks++ },
                onGroupComposeClick = {},
                onChatSetupClick = {},
                onCallConversation = {},
                onAddToContacts = {},
                onDeleteConversation = {},
            )
        }
        compose.waitForIdle()
        conversations = data
        loading = false
        compose.waitForIdle()
        // The phone always has something in focus: wait for it, and it must be on screen
        compose.waitUntil(Keypad.TIMEOUT_MS) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(isFocused()).assertIsDisplayed()
    }

    @Test
    fun emptyInboxShowsEmptyStateAndOkStartsANewMessage() {
        show(emptyList())
        compose.onNodeWithText(tr("אין הודעות")).assertIsDisplayed()
        compose.onNode(isFocused()).assert(hasText(tr("הודעה חדשה")))

        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitUntil(Keypad.TIMEOUT_MS) { composeClicks == 1 }
    }

    @Test
    fun downAndOkOpenTheFocusedConversation() {
        show(
            listOf(
                Conversation(11L, Contact("Dana", "+972501111111"), "first", 2_000L, 1),
                Conversation(22L, Contact("Yossi", "+972502222222"), "second", 1_000L, 0),
            ),
        )
        // Focus may stay on "new message" (the button above the list) until the first DOWN
        if (compose.onAllNodes(isFocused() and hasText(tr("הודעה חדשה"))).fetchSemanticsNodes().isNotEmpty()) {
            Keypad.press(compose, KeyEvent.KEYCODE_DPAD_DOWN)
        }
        compose.onNode(isFocused()).assert(hasText("Dana")).assertIsDisplayed()
        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitUntil(Keypad.TIMEOUT_MS) { opened == listOf(11L) }

        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNode(isFocused()).assert(hasText("Yossi")).assertIsDisplayed()
        Keypad.press(compose, KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitUntil(Keypad.TIMEOUT_MS) { opened == listOf(11L, 22L) }
        assertEquals(0, composeClicks)
    }
}

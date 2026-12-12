package com.future.sharednav.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShellWordsTest {

    private fun argv(line: String) = ShellWords.parse(line)?.map { it.argv }

    @Test fun plainWords() =
        assertEquals(listOf(listOf("settings", "put", "global", "low_power", "1")),
            argv("settings put global low_power 1"))

    @Test fun quotedArgumentStaysOneWord() =
        assertEquals(listOf(listOf("pm", "suspend", "--user", "0", "com.evil; reboot")),
            argv("pm suspend --user 0 ${RootShell.quote("com.evil; reboot")}"))

    @Test fun quoteWithApostrophe() =
        assertEquals(listOf(listOf("settings", "put", "system", "x", "it's")),
            argv("settings put system x ${RootShell.quote("it's")}"))

    @Test fun adjacentPiecesJoin() =
        assertEquals(listOf(listOf("echo", "@@com.app")), argv("echo '@@''com.app'"))

    @Test fun andChain() =
        assertEquals(
            listOf(ShellWords.Step(listOf("pm", "revoke", "a", "b"), false), ShellWords.Step(listOf("pm", "revoke", "a", "c"), true)),
            ShellWords.parse("pm revoke 'a' b && pm revoke 'a' c"),
        )

    @Test fun semicolonSequence() =
        assertEquals(
            listOf(ShellWords.Step(listOf("am", "force-stop", "a"), false), ShellWords.Step(listOf("am", "force-stop", "b"), false)),
            ShellWords.parse("am force-stop 'a'; am force-stop 'b';"),
        )

    @Test fun emptyQuotedWordKept() =
        assertEquals(listOf(listOf("settings", "put", "secure", "k", "")), argv("settings put secure k ''"))

    @Test fun shellSyntaxIsRefused() {
        assertNull(ShellWords.parse("du -sk /sdcard 2>/dev/null"))
        assertNull(ShellWords.parse("a | b"))
        assertNull(ShellWords.parse("a && "))
        assertNull(ShellWords.parse("; a"))
        assertNull(ShellWords.parse("echo \$HOME"))
        assertNull(ShellWords.parse("a & b"))
        assertNull(ShellWords.parse("&& a"))
        assertNull(ShellWords.parse("'open"))
        assertNull(ShellWords.parse("   "))
    }
}

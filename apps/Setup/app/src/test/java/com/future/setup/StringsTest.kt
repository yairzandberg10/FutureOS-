package com.future.setup

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StringsTest {
    private val call = Regex("\\bs\\(\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Someone who picked another language on the first screen never meets a Hebrew sentence on the next one. */
    @Test fun everyTextIsTranslated() {
        val used = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> call.findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assert(used.size > 100)
        for (lang in listOf("en", "ar", "ru")) {
            // No JSON library in local tests; a key is written exactly as it is in the code.
            val table = File("src/main/assets/setup_i18n/$lang.json").readText()
            assertEquals(lang, emptyList<String>(), used.filter { "\"$it\":" !in table })
        }
    }
}

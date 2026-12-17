package com.future.contact.util

import com.future.sharednav.t9.T9DigitMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T9Search עבר להשתמש ב-T9 המשותף. כאן ההוכחה שההתנהגות זהה למימוש הקודם (מועתק למטה). */
class T9SearchTest {

    /** המימוש הקודם של T9Search באפליקציה הזו, מילה במילה. */
    private object Legacy {
        private val T9_MAP_HE = T9DigitMap.HEBREW
        private val T9_MAP_EN = T9DigitMap.ENGLISH

        fun matches(name: String, query: String): Boolean {
            if (query.isEmpty()) return true
            val normalized = name.trim()
            val map = if (normalized.any { T9DigitMap.isHebrew(it) }) T9_MAP_HE else T9_MAP_EN
            return matchesSequence(if (map === T9_MAP_EN) normalized.lowercase() else normalized, query, map)
        }

        private fun matchesSequence(name: String, query: String, map: Map<Char, String>): Boolean {
            if (query.length > name.length) return false
            for (i in query.indices) {
                val digit = query[i]
                val charAtName = name[i]
                val possibleChars = map[digit] ?: digit.toString()
                if (charAtName !in possibleChars) return false
            }
            return true
        }

        fun matchesAnyWord(name: String, query: String): Boolean {
            if (query.isEmpty()) return true
            return name.split(' ', '-', '"', '\'').any { word -> word.isNotEmpty() && matches(word, query) }
        }
    }

    @Test fun sameResultsAsLegacy() {
        val alphabet = "אבגדהוזחטיכךלמםנןסעפףצץקרשת" + "abcdefghijklmnopqrstuvwxyzABZ" + "0123456789" + " -'\".*#é"
        val rnd = java.util.Random(11)
        repeat(20_000) {
            val text = String(CharArray(rnd.nextInt(14)) { alphabet[rnd.nextInt(alphabet.length)] })
            val q = String(CharArray(rnd.nextInt(5)) { "0123456789*#"[rnd.nextInt(12)] })
            assertEquals("[$text] [$q]", Legacy.matches(text, q), T9Search.matches(text, q))
            assertEquals("[$text] [$q]", Legacy.matchesAnyWord(text, q), T9Search.matchesAnyWord(text, q))
        }
    }

    @Test fun knownCases() {
        assertTrue(T9Search.matchesAnyWord("זאב כהן", "524"))
        assertTrue(T9Search.matches("Dana", "3262"))
        assertFalse(T9Search.matches("Dana", "3263"))
        assertTrue(T9Search.matches("", ""))
    }
}

package com.future.sharednav.t9

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class T9Test {

    /**
     * העתק מילה במילה של T9Search הישן מ-Music/Contact (לפני שעברו ל-T9) -
     * מקור האמת לבדיקת השקילות.
     */
    private object LegacyT9Search {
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

    private val alphabet = "אבגדהוזחטיכךלמםנןסעפףצץקרשת" + "abcdefghijklmnopqrstuvwxyz" + "ABCXYZ" + "0123456789" + " -'\".*#" + "éñ"

    @Test fun `matches is identical to the old Music and Contact T9Search`() {
        val rnd = java.util.Random(7)
        repeat(20_000) {
            val text = String(CharArray(rnd.nextInt(14)) { alphabet[rnd.nextInt(alphabet.length)] })
            val digits = String(CharArray(rnd.nextInt(5)) { "0123456789*#a"[rnd.nextInt(13)] })
            assertEquals("text=[$text] digits=[$digits]", LegacyT9Search.matches(text, digits), T9.matches(text, digits))
            assertEquals("text=[$text] digits=[$digits]", LegacyT9Search.matchesAnyWord(text, digits), T9.matchesAnyWord(text, digits))
        }
    }

    @Test fun `matches hebrew and latin prefixes`() {
        assertTrue(T9.matches("זאב", "63"))
        assertTrue(T9.matches("  Dana ", "3262"))
        assertFalse(T9.matches("Dana", "3263"))
        assertTrue(T9.matches("anything", ""))
        assertFalse(T9.matches("ab", "222"))
        // שם עם אות עברית מותאם במיפוי העברי בלבד
        assertFalse(T9.matches("aב", "2"))
        assertTrue(T9.matchesAnyWord("זאב כהן", "524"))
        assertTrue(T9.matchesAnyWord("Mary-Jane", "5263"))
        assertFalse(T9.matchesAnyWord("Mary Jane", "999"))
    }

    @Test fun `digitOf and toDigits cover hebrew and latin`() {
        assertEquals('3', T9.digitOf('א'))
        assertEquals('4', T9.digitOf('ם'))
        assertEquals('2', T9.digitOf('a'))
        assertEquals('2', T9.digitOf('A'))
        assertEquals('9', T9.digitOf('z'))
        assertNull(T9.digitOf('!'))
        assertEquals("633", T9.toDigits("זאב"))
        assertEquals("326201", T9.toDigits("Dana 01!"))
        // כל אות בכל מיפוי חוזרת לספרה שלה
        for ((d, letters) in T9.HEBREW) for (c in letters) assertEquals(d, T9.digitOf(c))
        for ((d, letters) in T9.LATIN) for (c in letters) assertEquals(d, T9.digitOf(c))
    }
}

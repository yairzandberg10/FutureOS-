package com.future.clock.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldCitiesTest {
    private val defaults = listOf("Asia/Jerusalem", "Europe/London", "America/New_York", "Asia/Tokyo")

    @Test fun keysAreUnique() = assertEquals(WORLD_CITIES.size, WORLD_CITIES.map { it.key }.toSet().size)

    @Test fun nothingStoredGivesDefaults() = assertEquals(defaults, resolveCities(null).map { it.key })

    @Test fun keysRoundTripInOrder() {
        val keys = listOf("Asia/Tokyo", "America/New_York#Miami", "America/New_York")
        assertEquals(keys, resolveCities(keys.joinToString("|")).map { it.key })
    }

    @Test fun oldStoredNamesStillResolve() {
        val names = listOf(WORLD_CITIES[4], WORLD_CITIES[1]).joinToString("|") { it.name }
        assertEquals(listOf("Europe/Rome", "Europe/London"), resolveCities(names).map { it.key })
    }

    /** שמות שנשמרו בשפה אחרת לא מזוהים - ברירת מחדל במקום רשימה ריקה. */
    @Test fun namesFromAnotherLanguageFallBackToDefaults() =
        assertEquals(defaults, resolveCities("Нью-Йорк|Лондон").map { it.key })

    @Test fun listEmptiedByUserStaysEmpty() = assertTrue(resolveCities("").isEmpty())
}

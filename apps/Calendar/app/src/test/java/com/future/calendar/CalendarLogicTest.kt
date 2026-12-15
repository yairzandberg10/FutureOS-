package com.future.calendar

import com.future.calendar.data.DafYomi
import com.future.calendar.data.DafYomiEntry
import com.future.calendar.data.HebrewNumerals
import com.future.calendar.data.ZmanimCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class CalendarLogicTest {
    private val il = ZoneId.of("Asia/Jerusalem")
    private val jlmLat = ZmanimCalculator.DEFAULT_LAT
    private val jlmLon = ZmanimCalculator.DEFAULT_LON

    private fun assertNear(expected: LocalTime, actual: LocalTime?, minutes: Long = 4) {
        assertNotNull(actual)
        val diff = Math.abs(Duration.between(expected, actual).toMinutes())
        assertTrue("expected ~$expected, got $actual", diff <= minutes)
    }

    @Test
    fun gematria_basic() {
        assertEquals("א׳", HebrewNumerals.toHebrew(1))
        assertEquals("י׳", HebrewNumerals.toHebrew(10))
        assertEquals("כ״ב", HebrewNumerals.toHebrew(22))
        assertEquals("קע״ו", HebrewNumerals.toHebrew(176))
    }

    @Test
    fun gematria_avoidsDivineName() {
        assertEquals("ט״ו", HebrewNumerals.toHebrew(15))
        assertEquals("ט״ז", HebrewNumerals.toHebrew(16))
        assertEquals("קט״ו", HebrewNumerals.toHebrew(115))
    }

    @Test
    fun gematria_nonPositiveStaysDigits() {
        assertEquals("0", HebrewNumerals.toHebrew(0))
        assertEquals("-3", HebrewNumerals.toHebrew(-3))
    }

    @Test
    fun dafYomi_cycleStartAndShabbat() {
        assertEquals(DafYomiEntry("ברכות", 2), DafYomi.forDate(LocalDate.of(2020, 1, 5)))
        assertEquals(DafYomiEntry("ברכות", 64), DafYomi.forDate(LocalDate.of(2020, 3, 7)))
        assertEquals(DafYomiEntry("שבת", 2), DafYomi.forDate(LocalDate.of(2020, 3, 8)))
    }

    @Test
    fun dafYomi_afterNightfallIsNextDay() {
        val d = LocalDate.of(2026, 12, 16)
        assertEquals(DafYomi.forDate(d.plusDays(1)), DafYomi.forDate(d, afterNightfall = true))
    }

    @Test
    fun dafYomi_alwaysHasAnEntryAndValidDaf() {
        var d = LocalDate.of(2019, 1, 1)
        val end = LocalDate.of(2031, 1, 1)
        while (d.isBefore(end)) {
            val e = DafYomi.forDate(d)
            assertNotNull("no daf for $d", e)
            assertTrue("bad daf $e on $d", e!!.daf >= 2)
            d = d.plusDays(1)
        }
    }

    @Test
    fun zmanim_jerusalemWinterSolstice() {
        val z = ZmanimCalculator.calculate(LocalDate.of(2026, 12, 21), jlmLat, jlmLon, il)
        assertNear(LocalTime.of(6, 36), z.sunrise)
        assertNear(LocalTime.of(16, 39), z.sunset)
    }

    @Test
    fun zmanim_jerusalemSummerSolsticeUsesSummerTime() {
        val z = ZmanimCalculator.calculate(LocalDate.of(2026, 6, 21), jlmLat, jlmLon, il)
        assertNear(LocalTime.of(5, 33), z.sunrise)
        assertNear(LocalTime.of(19, 48), z.sunset)
    }

    @Test
    fun zmanim_orderOfTheDay() {
        val z = ZmanimCalculator.calculate(LocalDate.of(2026, 12, 16), jlmLat, jlmLon, il)
        assertTrue(z.sunrise!! < z.sofZmanShema!!)
        assertTrue(z.sofZmanShema!! < z.chatzot!!)
        assertTrue(z.chatzot!! < z.sunset!!)
    }

    @Test
    fun zmanim_candleLightingFridayOnly() {
        val friday = LocalDate.of(2026, 12, 18)
        val jlm = ZmanimCalculator.calculate(friday, jlmLat, jlmLon, il)
        assertEquals(jlm.sunset!!.minusMinutes(40), jlm.candleLighting)
        val telAviv = ZmanimCalculator.calculate(friday, 32.0853, 34.7818, il)
        assertEquals(telAviv.sunset!!.minusMinutes(18), telAviv.candleLighting)
        assertNull(ZmanimCalculator.calculate(friday.minusDays(1), jlmLat, jlmLon, il).candleLighting)
    }

    @Test
    fun zmanim_motzeiShabbatSaturdayOnly() {
        val sat = ZmanimCalculator.calculate(LocalDate.of(2026, 12, 19), jlmLat, jlmLon, il)
        assertEquals(sat.sunset!!.plusMinutes(40), sat.motzeiShabbat)
        assertNull(ZmanimCalculator.calculate(LocalDate.of(2026, 12, 20), jlmLat, jlmLon, il).motzeiShabbat)
    }
}

package com.future.navigation.data

import com.future.navigation.data.common.DurationText
import org.junit.Assert.assertEquals
import org.junit.Test

class DurationTextTest {
    @Test
    fun underAnHourStaysInMinutes() {
        assertEquals("0 דק׳", DurationText.minutes(0))
        assertEquals("59 דק׳", DurationText.minutes(59))
        assertEquals("0 דק׳", DurationText.minutes(-5))
    }

    @Test
    fun overAnHourShowsHoursAndMinutes() {
        assertEquals("שעה", DurationText.minutes(60))
        assertEquals("שעה ו-12 דק׳", DurationText.minutes(72))
        assertEquals("שעתיים", DurationText.minutes(120))
        assertEquals("שעתיים ו-5 דק׳", DurationText.minutes(125))
        assertEquals("3 שעות ו-38 דק׳", DurationText.minutes(218))
        assertEquals("4 שעות", DurationText.minutes(240))
        assertEquals("שעה ו-12 דק׳", DurationText.seconds(72 * 60 + 59))
    }
}

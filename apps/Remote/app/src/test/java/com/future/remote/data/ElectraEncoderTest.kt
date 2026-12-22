package com.future.remote.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ElectraEncoderTest {
    /** מפענח את הפולסים חזרה ל-13 בייטים (LSB קודם). */
    private fun bytes(state: AcState): List<Int> {
        val pulses = AcProtocols.encode(AcProtocol.ELECTRA, state)
        return List(13) { b -> (0 until 8).fold(0) { acc, bit -> if (pulses[2 + (b * 8 + bit) * 2 + 1] > 1000) acc or (1 shl bit) else acc } }
    }

    @Test fun swingIsSent() {
        assertEquals(0b111, bytes(AcState(power = true, swing = false))[1] and 0b111)
        assertEquals(0b000, bytes(AcState(power = true, swing = true))[1] and 0b111)
    }

    @Test fun swingDoesNotTouchTemperature() =
        assertEquals(24 - 8, bytes(AcState(power = true, temp = 24, swing = true))[1] shr 3)

    @Test fun checksumCoversAllBytes() {
        val b = bytes(AcState(power = true, swing = true))
        assertEquals(b.dropLast(1).sum() and 0xFF, b.last())
    }
}

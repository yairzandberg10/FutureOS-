package com.future.futureui.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongPressGestureTest {

    @Test
    fun `quick press is a short press`() {
        val g = LongPressGesture()
        assertTrue("first DOWN starts the timer", g.onDown(0))
        assertTrue(g.pending)
        assertTrue("UP before the timer = short press", g.onUp())
        assertFalse(g.pending)
    }

    @Test
    fun `hold past the timer is not also a short press`() {
        val g = LongPressGesture()
        g.onDown(0)
        g.onLongPress()
        assertFalse(g.onUp())
    }

    @Test
    fun `key repeats while holding do not restart the timer`() {
        val g = LongPressGesture()
        assertTrue(g.onDown(0))
        assertFalse(g.onDown(1))
        assertFalse(g.onDown(2))
        assertTrue(g.pending)
    }

    @Test
    fun `repeats after the long press fired stay a long press`() {
        val g = LongPressGesture()
        g.onDown(0)
        g.onLongPress()
        g.onDown(5)
        assertFalse(g.onUp())
    }

    @Test
    fun `stray UP without DOWN is ignored`() = assertFalse(LongPressGesture().onUp())

    @Test
    fun `each new press after a long press starts fresh`() {
        val g = LongPressGesture()
        g.onDown(0); g.onLongPress(); g.onUp()
        assertTrue(g.onDown(0))
        assertTrue(g.onUp())
    }
}

class DoubleClickDetectorTest {

    @Test
    fun `two presses inside the window are a double click`() {
        val d = DoubleClickDetector(300)
        assertFalse(d.onDown(1_000))
        assertFalse("first UP passes through", d.onUp())
        assertTrue(d.onDown(1_250))
        assertTrue("second UP is swallowed", d.onUp())
        assertFalse("only once", d.onUp())
    }

    @Test
    fun `presses at exactly the window are not a double click`() {
        val d = DoubleClickDetector(300)
        d.onDown(1_000)
        assertFalse(d.onDown(1_300))
    }

    @Test
    fun `third quick press starts a new pair instead of a second double click`() {
        val d = DoubleClickDetector(300)
        d.onDown(1_000)
        assertTrue(d.onDown(1_100))
        assertFalse(d.onDown(1_200))
        assertTrue(d.onDown(1_300))
    }

    @Test
    fun `slow presses keep sliding the window`() {
        val d = DoubleClickDetector(300)
        assertFalse(d.onDown(1_000))
        assertFalse(d.onDown(2_000))
        assertTrue(d.onDown(2_200))
    }
}

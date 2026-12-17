package com.future.assistant.asr

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelIdleTest {

    @Test
    fun `idle long enough and nobody holds it - release`() {
        assertEquals(ModelIdle.Decision.RELEASE, ModelIdle.decide(loaded = true, holds = 0, idleForMs = 60_000, limitMs = 60_000))
        assertEquals(ModelIdle.Decision.RELEASE, ModelIdle.decide(loaded = true, holds = 0, idleForMs = 600_000, limitMs = 60_000))
    }

    @Test
    fun `used recently - wait`() {
        assertEquals(ModelIdle.Decision.WAIT, ModelIdle.decide(loaded = true, holds = 0, idleForMs = 59_999, limitMs = 60_000))
    }

    @Test
    fun `assistant window or a recording holds it`() {
        assertEquals(ModelIdle.Decision.KEEP, ModelIdle.decide(loaded = true, holds = 1, idleForMs = 600_000, limitMs = 60_000))
    }

    @Test
    fun `nothing loaded - nothing to do`() {
        assertEquals(ModelIdle.Decision.KEEP, ModelIdle.decide(loaded = false, holds = 0, idleForMs = 600_000, limitMs = 60_000))
    }
}

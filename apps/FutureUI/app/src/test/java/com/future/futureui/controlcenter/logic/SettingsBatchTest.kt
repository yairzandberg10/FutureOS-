package com.future.futureui.controlcenter.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBatchTest {

    @Test
    fun `one command reads every key`() {
        val cmd = SettingsBatch.command(listOf("secure" to "reduce_bright_colors_activated", "system" to "font_scale"))!!
        assertEquals(
            "echo \"__FUI__secure/reduce_bright_colors_activated=\$(settings get secure reduce_bright_colors_activated)\"; " +
                "echo \"__FUI__system/font_scale=\$(settings get system font_scale)\"",
            cmd,
        )
    }

    @Test
    fun `duplicates and unsafe keys are dropped`() {
        val cmd = SettingsBatch.command(
            listOf("secure" to "a_b", "secure" to "a_b", "secure" to "x; reboot", "vendor" to "k")
        )!!
        assertEquals("echo \"__FUI__secure/a_b=\$(settings get secure a_b)\"", cmd)
    }

    @Test
    fun `nothing to read gives no command`() {
        assertNull(SettingsBatch.command(emptyList()))
        assertNull(SettingsBatch.command(listOf("secure" to "bad key")))
    }

    @Test
    fun `screen record probe joins the same session`() {
        val cmd = SettingsBatch.command(emptyList(), withScreenRecord = true)!!
        assertEquals("echo \"__FUI__pidof/screenrecord=\$(pidof screenrecord)\"", cmd)
    }

    @Test
    fun `parse reads values and null markers`() {
        val out = "__FUI__secure/reduce_bright_colors_activated=1\n" +
            "noise from su\n" +
            "__FUI__system/font_scale=1.15\n" +
            "__FUI__global/missing=null\n" +
            "__FUI__pidof/screenrecord=\n"
        val map = SettingsBatch.parse(out)
        assertEquals("1", map["secure/reduce_bright_colors_activated"])
        assertEquals("1.15", map["system/font_scale"])
        assertTrue(map.containsKey("global/missing"))
        assertNull(map["global/missing"])
        assertTrue(map.containsKey(SettingsBatch.SCREEN_RECORD))
        assertNull(map[SettingsBatch.SCREEN_RECORD])
    }

    @Test
    fun `failed shell yields no keys`() {
        val map = SettingsBatch.parse("")
        assertFalse(map.containsKey("secure/x"))
        assertTrue(map.isEmpty())
    }

    @Test
    fun `screen record pid counts as running`() {
        val map = SettingsBatch.parse("__FUI__pidof/screenrecord=4321\r\n")
        assertEquals("4321", map[SettingsBatch.SCREEN_RECORD])
    }
}

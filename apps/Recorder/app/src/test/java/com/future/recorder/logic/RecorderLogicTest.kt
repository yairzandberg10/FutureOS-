package com.future.recorder.logic

import com.future.recorder.data.RecorderState
import com.future.recorder.data.RecorderStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class RecorderLogicTest {

    private lateinit var savedLocale: Locale

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
    }

    @Test
    fun formatDurationUnderAnHour() {
        assertEquals("00:00", RecorderLogic.formatDuration(0))
        assertEquals("00:00", RecorderLogic.formatDuration(999))
        assertEquals("00:59", RecorderLogic.formatDuration(59_999))
        assertEquals("01:00", RecorderLogic.formatDuration(60_000))
        assertEquals("59:59", RecorderLogic.formatDuration(3_599_999))
    }

    @Test
    fun formatDurationHoursAndNegative() {
        assertEquals("1:00:00", RecorderLogic.formatDuration(3_600_000))
        assertEquals("10:02:03", RecorderLogic.formatDuration((10 * 3600 + 2 * 60 + 3) * 1000L))
        assertEquals("00:00", RecorderLogic.formatDuration(-5_000))
    }

    @Test
    fun isolatedWrapsWithFsiPdi() {
        assertEquals("⁨הקלטה 1⁩", RecorderLogic.isolated("הקלטה 1"))
    }

    @Test
    fun nextNumberStartsAtOneAndFillsGaps() {
        assertEquals(1, RecorderLogic.nextRecordingNumber(emptyList()))
        assertEquals(3, RecorderLogic.nextRecordingNumber(listOf("הקלטה 1", "הקלטה 2", "הקלטה 4")))
        assertEquals(1, RecorderLogic.nextRecordingNumber(listOf("הקלטה 2")))
    }

    @Test
    fun nextNumberIgnoresUnrelatedNames() {
        // שם שהמשתמש נתן ("7", "פגישה") או קובץ חלקי לא תופסים מספר
        assertEquals(1, RecorderLogic.nextRecordingNumber(listOf("7", "1", "פגישה", "הקלטה 1.m4a", "הקלטהX 1")))
        // אפסים מובילים עדיין תופסים את המספר
        assertEquals(2, RecorderLogic.nextRecordingNumber(listOf("הקלטה 01")))
    }

    @Test
    fun recordingFileName() {
        assertEquals("הקלטה 12.m4a", RecorderLogic.recordingFileName(12))
    }

    @Test
    fun sanitizeReplacesIllegalCharsAndTrims() {
        assertEquals("a_b_c_d_e_f_g_h_i", RecorderLogic.sanitizeRecordingName("  a/b\\c:d*e?f\"g<h>i  "))
        assertEquals("פגישה עם דני", RecorderLogic.sanitizeRecordingName("פגישה עם דני"))
        assertEquals("ab_", RecorderLogic.sanitizeRecordingName("ab|"))
    }

    @Test
    fun sanitizeRejectsEmpty() {
        assertNull(RecorderLogic.sanitizeRecordingName(""))
        assertNull(RecorderLogic.sanitizeRecordingName("    "))
        assertNull(RecorderLogic.sanitizeRecordingName(".m4a"))
    }

    @Test
    fun sanitizeDoesNotDoubleTheExtension() {
        // קודם "שיחה.m4a" נשמר כ"שיחה.m4a.m4a"
        assertEquals("שיחה", RecorderLogic.sanitizeRecordingName("שיחה.m4a"))
        assertEquals("שיחה", RecorderLogic.sanitizeRecordingName("שיחה .M4A"))
        assertEquals("a.mp3", RecorderLogic.sanitizeRecordingName("a.mp3"))
    }

    @Test
    fun keepRecordingRule() {
        assertTrue(RecorderLogic.shouldKeepRecording(stopSucceeded = true, elapsedMs = 10, minKeptMs = 1_000))
        assertTrue(RecorderLogic.shouldKeepRecording(stopSucceeded = false, elapsedMs = 1_000, minKeptMs = 1_000))
        assertFalse(RecorderLogic.shouldKeepRecording(stopSucceeded = false, elapsedMs = 999, minKeptMs = 1_000))
    }

    @Test
    fun seekStaysInsideTheRecording() {
        assertEquals(15_000, RecorderLogic.seekTarget(10_000, 5_000, 60_000))
        assertEquals(0, RecorderLogic.seekTarget(3_000, -5_000, 60_000))
        assertEquals(60_000, RecorderLogic.seekTarget(58_000, 30_000, 60_000))
    }

    @Test
    fun seekWithUnknownDurationDoesNotCrash() {
        // MediaPlayer.getDuration() מחזיר -1 כשהאורך לא ידוע; קודם coerceIn(0, -1) זרק חריגה
        assertEquals(0, RecorderLogic.seekTarget(0, 5_000, -1))
        assertEquals(0, RecorderLogic.seekTarget(0, 5_000, 0))
    }

    @Test
    fun seekDoesNotOverflow() {
        assertEquals(Int.MAX_VALUE, RecorderLogic.seekTarget(Int.MAX_VALUE - 10, 30_000, Int.MAX_VALUE))
    }

    @Test
    fun restartAndProgress() {
        assertTrue(RecorderLogic.shouldRestartFromBeginning(9_960, 10_000))
        assertFalse(RecorderLogic.shouldRestartFromBeginning(5_000, 10_000))
        assertEquals(0.5f, RecorderLogic.progressFraction(5_000, 10_000), 0.0001f)
        assertEquals(0f, RecorderLogic.progressFraction(5_000, 0), 0f)
        assertEquals(0f, RecorderLogic.progressFraction(5_000, -1), 0f)
        assertEquals(1f, RecorderLogic.progressFraction(12_000, 10_000), 0f)
    }

    @Test
    fun speedCyclesThroughAllAndWraps() {
        var s = 1f
        val seen = mutableListOf(s)
        repeat(5) { s = RecorderLogic.nextSpeed(s); seen += s }
        assertEquals(listOf(1f, 1.25f, 1.5f, 2f, 0.75f, 1f), seen)
        // מהירות לא מוכרת חוזרת ל-1×
        assertEquals(1f, RecorderLogic.nextSpeed(3f), 0f)
    }

    @Test
    fun speedLabels() {
        assertEquals("⁦1×⁩", RecorderLogic.speedLabel(1f))
        assertEquals("⁦2×⁩", RecorderLogic.speedLabel(2f))
        assertEquals("⁦1.5×⁩", RecorderLogic.speedLabel(1.5f))
        assertEquals("⁦0.75×⁩", RecorderLogic.speedLabel(0.75f))
        assertEquals("⁦1.25×⁩", RecorderLogic.speedLabel(1.25f))
    }

    @Test
    fun elapsedTimeWhileRecordingAndPaused() {
        val recording = RecorderState(status = RecorderStatus.Recording, accumulatedMs = 4_000, resumedAt = 10_000)
        assertEquals(6_500L, recording.elapsedMs(now = 12_500))
        val paused = recording.copy(status = RecorderStatus.Paused)
        assertEquals(4_000L, paused.elapsedMs(now = 99_999))
        assertEquals(0L, RecorderState().elapsedMs(now = 5_000))
    }
}

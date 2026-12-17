package com.future.music.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaScanPlanTest {

    private val files = listOf("/s/Music/a.mp3" to 100L, "/s/Music/b.mp3" to 500L, "/s/Download/c.m4a" to 50L)

    @Test fun firstScanTakesEverything() {
        assertEquals(files.map { it.first }, MediaScanPlan.pathsToScan(files, null))
    }

    @Test fun onlyNewOrModifiedFiles() {
        val state = MediaScanPlan.State(since = 200L, seen = setOf("/s/Music/a.mp3", "/s/Music/b.mp3"))
        // b השתנה אחרי הסריקה הקודמת, c חדש (גם עם תאריך ישן - למשל הועתק עם תאריך מקורי), a לא השתנה
        assertEquals(listOf("/s/Music/b.mp3", "/s/Download/c.m4a"), MediaScanPlan.pathsToScan(files, state))
    }

    @Test fun nothingChangedNothingScanned() {
        val state = MediaScanPlan.State(since = 1_000L, seen = files.map { it.first }.toSet())
        assertEquals(emptyList<String>(), MediaScanPlan.pathsToScan(files, state))
    }

    @Test fun encodeDecodeRoundTrip() {
        val state = MediaScanPlan.State(12345L, setOf("/s/Music/שיר.mp3", "/s/WhatsApp/Media/WhatsApp Audio/x.opus"))
        assertEquals(state, MediaScanPlan.decode(MediaScanPlan.encode(state)))
        assertEquals(MediaScanPlan.State(7L, emptySet()), MediaScanPlan.decode(MediaScanPlan.encode(MediaScanPlan.State(7L, emptySet()))))
    }

    @Test fun corruptStateMeansFullScan() {
        assertNull(MediaScanPlan.decode(null))
        assertNull(MediaScanPlan.decode(""))
        assertNull(MediaScanPlan.decode("not-a-number\n/a.mp3"))
    }
}

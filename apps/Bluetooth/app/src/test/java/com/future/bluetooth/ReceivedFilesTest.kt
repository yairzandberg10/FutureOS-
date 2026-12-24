package com.future.bluetooth

import com.future.bluetooth.data.ReceivedFiles
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceivedFilesTest {
    @Test
    fun appPackagesAreRecognized() {
        for (name in listOf("a.apk", "A.APK", "b.apks", "c.xapk", "d.apkm", "e.apk ")) {
            assertTrue(name, ReceivedFiles.isAppPackage(name))
        }
        assertFalse(ReceivedFiles.isAppPackage("photo.jpg"))
        assertFalse(ReceivedFiles.isAppPackage("apk"))
        assertFalse(ReceivedFiles.isAppPackage("apk.pdf"))
    }
}

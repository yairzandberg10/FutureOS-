package com.future.transfer.data

import android.Manifest.permission as P
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.future.transfer.protocol.Kinds

/** Which permission each kind needs. Asked for only for what the person chose to move. */
object Permissions {
    fun of(kind: String): List<String> = when (kind) {
        Kinds.CONTACTS -> listOf(P.READ_CONTACTS)
        Kinds.CALLS -> listOf(P.READ_CALL_LOG)
        Kinds.SMS -> listOf(P.READ_SMS)
        Kinds.CALENDAR -> listOf(P.READ_CALENDAR)
        Kinds.PHOTOS -> if (Build.VERSION.SDK_INT >= 33) listOf(P.READ_MEDIA_IMAGES, P.ACCESS_MEDIA_LOCATION) else legacy() + if (Build.VERSION.SDK_INT >= 29) listOf(P.ACCESS_MEDIA_LOCATION) else emptyList()
        Kinds.VIDEOS -> if (Build.VERSION.SDK_INT >= 33) listOf(P.READ_MEDIA_VIDEO) else legacy()
        Kinds.MUSIC -> if (Build.VERSION.SDK_INT >= 33) listOf(P.READ_MEDIA_AUDIO) else legacy()
        Kinds.DOCS, Kinds.WALLPAPER -> if (needsAllFiles(kind)) emptyList() else legacy()
        else -> emptyList()
    }

    private fun legacy() = listOf(P.READ_EXTERNAL_STORAGE)

    /** Documents since Android 11, the wallpaper since Android 13: a switch in the phone's settings, not a dialog. */
    fun needsAllFiles(kind: String) = (kind == Kinds.DOCS && Build.VERSION.SDK_INT >= 30) || (kind == Kinds.WALLPAPER && Build.VERSION.SDK_INT >= 33)

    fun hasAllFiles() = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    fun granted(context: Context, kind: String): Boolean =
        of(kind).filter { it != P.ACCESS_MEDIA_LOCATION }.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } &&
            (!needsAllFiles(kind) || hasAllFiles())
}

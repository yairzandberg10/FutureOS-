package com.future.transfer.protocol

import org.json.JSONObject

/** Everything that can move. The names travel between the phones, so they never change. */
object Kinds {
    const val CONTACTS = "contacts"
    const val CALLS = "calls"
    const val SMS = "sms"
    const val CALENDAR = "calendar"
    const val SETTINGS = "settings"
    const val WALLPAPER = "wallpaper"
    const val SOUNDS = "sounds"
    const val PHOTOS = "photos"
    const val VIDEOS = "videos"
    const val MUSIC = "music"
    const val DOCS = "docs"

    /** Sent as JSON records. */
    val ITEMS = listOf(CONTACTS, CALLS, SMS, CALENDAR, SETTINGS)
    /** Sent as files. */
    val FILES = listOf(WALLPAPER, SOUNDS, PHOTOS, DOCS, MUSIC, VIDEOS)
    /** Small and important first: if the connection drops, contacts are already there. */
    val ORDER = ITEMS + FILES
}

/**
 * One file on offer. [uid] is the old phone's own id for it, so an interrupted transfer goes on
 * from where it stopped. [size] is -1 when the old phone can't know it up front (iPhone photos).
 * [role] is only for sounds (ringtone/notification/alarm) and wallpapers (home/lock).
 */
data class FileMeta(
    val id: Int,
    val name: String,
    val size: Long,
    val modified: Long,
    val uid: String,
    val folder: String = "",
    val role: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("size", size).put("mtime", modified).put("uid", uid)
        .put("dir", folder).put("role", role)

    companion object {
        fun from(o: JSONObject) = FileMeta(
            id = o.getInt("id"),
            name = o.getString("name"),
            size = o.optLong("size", -1),
            modified = o.optLong("mtime", 0),
            uid = o.optString("uid").ifEmpty { o.getString("name") },
            folder = o.optString("dir"),
            role = o.optString("role"),
        )
    }
}

/** What happened to one kind: written, already on the new phone, or not accepted. */
data class Tally(val added: Int = 0, val existing: Int = 0, val refused: Int = 0, val failed: Int = 0) {
    operator fun plus(o: Tally) = Tally(added + o.added, existing + o.existing, refused + o.refused, failed + o.failed)
    val total: Int get() = added + existing + refused + failed
    fun toJson(): JSONObject = JSONObject().put("added", added).put("existing", existing).put("refused", refused).put("failed", failed)

    companion object {
        fun from(o: JSONObject?) =
            if (o == null) Tally() else Tally(o.optInt("added"), o.optInt("existing"), o.optInt("refused"), o.optInt("failed"))
    }
}

data class Part(val kind: String, val count: Int, val bytes: Long = 0)

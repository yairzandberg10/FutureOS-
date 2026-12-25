package com.future.setup.importers

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import com.future.setup.SetupState
import com.future.sharednav.systemui.SystemUiTarget
import com.future.sharednav.systemui.TrustedProviders
import com.future.sharednav.theme.ThemeClient
import com.future.transfer.protocol.Tally
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The settings both phones have. The language and the name aren't here: they were just chosen in the
 * setup itself. Only the keys below can change, whatever else the old phone sends.
 */
class SettingsImporter(private val context: Context) {
    private val timeouts = listOf(15_000, 30_000, 60_000, 120_000, 300_000, 600_000)

    fun add(items: JSONArray): Tally {
        val o = items.optJSONObject(0) ?: return Tally()
        var done = 0
        var failed = 0
        fun <T : Any> apply(value: T?, set: (T) -> Boolean) {
            if (value == null) return
            if (runCatching { set(value) }.getOrDefault(false)) done++ else failed++
        }
        fun bool(key: String) = if (o.has(key)) o.optBoolean(key) else null
        fun num(key: String) = o.optDouble(key).takeIf { !it.isNaN() }
        fun system(key: String, value: Any) = SetupState.put(context, "system", key, value.toString())
        fun flag(b: Boolean) = if (b) 1 else 0
        val audio = context.getSystemService(AudioManager::class.java)
        fun volume(stream: Int, v: Double): Boolean {
            val min = audio.getStreamMinVolume(stream)
            audio.setStreamVolume(stream, (v.coerceIn(0.0, 1.0) * audio.getStreamMaxVolume(stream)).roundToInt().coerceAtLeast(min), 0)
            return true
        }

        val autoZone = bool("autoZone")
        apply(autoZone) { SetupState.put(context, "global", Settings.Global.AUTO_TIME_ZONE, "${flag(it)}") }
        apply(bool("autoTime")) { SetupState.put(context, "global", Settings.Global.AUTO_TIME, "${flag(it)}") }
        apply(o.optString("tz").takeIf { it in TimeZone.getAvailableIDs() }) { context.getSystemService(AlarmManager::class.java).setTimeZone(it); true }
        apply(bool("h24")) { on ->
            if (TrustedProviders.isTrusted(context, SystemUiTarget.SETTINGS_AUTHORITY)) runCatching {
                context.contentResolver.update(Uri.parse("content://${SystemUiTarget.SETTINGS_AUTHORITY}/settings"), ContentValues().apply { put("use_24_hour_clock", flag(on)) }, null, null)
            }
            system(Settings.System.TIME_12_24, if (on) "24" else "12")
        }
        apply(bool("dark")) { ThemeClient.setDarkMode(context, it); true }
        apply(num("font")) { ThemeClient.setFontSizeMultiplier(context, it.toFloat().coerceIn(0.85f, 1.4f)); true }
        apply(bool("autoBright")) { system(Settings.System.SCREEN_BRIGHTNESS_MODE, flag(it)) }
        apply(num("bright")) { system(Settings.System.SCREEN_BRIGHTNESS, (it * 255).roundToInt().coerceIn(20, 255)) }
        apply(o.optInt("timeout").takeIf { it > 0 }) { t -> system(Settings.System.SCREEN_OFF_TIMEOUT, timeouts.minBy { abs(it.toLong() - t) }) }
        apply(num("volMedia")) { volume(AudioManager.STREAM_MUSIC, it) }
        apply(num("volAlarm")) { volume(AudioManager.STREAM_ALARM, it.coerceAtLeast(0.15)) } // an alarm that can't be heard isn't one
        apply(num("volCall")) { volume(AudioManager.STREAM_VOICE_CALL, it) }
        val ringer = o.optString("ringer").takeIf { it in setOf("normal", "vibrate", "silent") }
        if (ringer == null || ringer == "normal") apply(num("volRing")) { volume(AudioManager.STREAM_RING, it) }
        apply(ringer) {
            val nm = context.getSystemService(NotificationManager::class.java)
            // Going silent goes through "do not disturb", which needs its own access; without it, vibrate.
            audio.ringerMode = when {
                it == "silent" && nm.isNotificationPolicyAccessGranted -> AudioManager.RINGER_MODE_SILENT
                it == "normal" -> AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_VIBRATE
            }
            true
        }
        apply(bool("vibrateRing")) { system("vibrate_when_ringing", flag(it)) }
        apply(bool("dtmf")) { system(Settings.System.DTMF_TONE_WHEN_DIALING, flag(it)) }
        apply(bool("keySounds")) { system(Settings.System.SOUND_EFFECTS_ENABLED, flag(it)) }
        apply(bool("haptic")) { system(Settings.System.HAPTIC_FEEDBACK_ENABLED, flag(it)) }
        apply(bool("invert")) { SetupState.put(context, "secure", Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED, "${flag(it)}") }
        return Tally(added = done, failed = failed)
    }
}

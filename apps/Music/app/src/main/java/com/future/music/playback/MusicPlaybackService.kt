package com.future.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Foreground service שמחזיק את ה-ExoPlayer האמיתי + MediaSession - כדי
 * שהניגון ימשיך ברקע/מסך נעול, עם התראת מדיה שהמערכת מייצרת אוטומטית
 * מה-session (אין צורך לבנות Notification בעצמנו). גם מחזיק Equalizer
 * אמיתי (לא מדומה) הקשור ל-audioSessionId של הנגן, נשלט דרך custom session
 * command כי MediaController בצד ה-Activity לא חשוף ל-ExoPlayer עצמו.
 */
class MusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus= */ true
            )
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // ניתוק אוזניות/בלוטות' עוצר את הנגינה - בלי זה המוזיקה עברה לרמקול באמצע הרחוב
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(SkipBrokenSongs(player))

        // אקולייזר מלא, באס, 3D והגברה - ופרופיל סאונד לכל התקן פלט (ר' AudioFx).
        AudioFx.attach(this, player.audioSessionId)
        AudioFx.onResumeRequested = {
            if (player.mediaItemCount > 0 && !player.isPlaying) player.play()
        }

        val sessionActivityIntent = packageManager?.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .apply { sessionActivityIntent?.let { setSessionActivity(it) } }
            .build()
    }

    /**
     * שיר שלא ניתן לנגן (נמחק, פגום, פורמט לא נתמך) עצר את כל התור, ובמסך כבוי המוזיקה פשוט
     * נפסקה. עוברים לשיר הבא, עד [MAX_BROKEN_IN_A_ROW] ברצף - אם כולם נכשלים הבעיה לא בשיר.
     */
    private inner class SkipBrokenSongs(private val player: Player) : Player.Listener {
        private var brokenInARow = 0

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) brokenInARow = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            val title = player.currentMediaItem?.mediaMetadata?.title
            android.util.Log.w("MusicPlaybackService", "cannot play: ${error.errorCodeName}", error)
            if (!player.playWhenReady || !player.hasNextMediaItem() || ++brokenInARow > MAX_BROKEN_IN_A_ROW) return
            android.widget.Toast.makeText(
                this@MusicPlaybackService,
                if (title.isNullOrBlank()) "השיר לא ניתן לניגון, עוברים לבא" else "\"$title\" לא ניתן לניגון, עוברים לבא",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player ?: return
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        AudioFx.onResumeRequested = null
        AudioFx.release()
        // M-27: קודם ה-session ואז הנגן שהוא מחזיק
        val session = mediaSession
        mediaSession = null
        session?.let {
            val p = it.player
            it.release()
            p.release()
        }
        super.onDestroy()
    }

    /** הפריסטים הישנים (פקודת session) ממופים לאפקטים של AudioFx. */
    private fun applyEqPreset(preset: Int) {
        _currentEqPreset.value = preset
        AudioFx.useEffect(
            when (preset) {
                EQ_PRESET_BASS -> AudioFx.Effect.BASS
                EQ_PRESET_TREBLE -> AudioFx.Effect.CLEAR
                EQ_PRESET_VOCAL -> AudioFx.Effect.VOCAL
                else -> AudioFx.Effect.FLAT
            }
        )
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val defaultResult = super.onConnect(session, controller)
            // השירות חשוף לכל אפליקציה (כך עובדים בקרי מדיה) - אבל שינוי האקולייזר
            // שמור לאפליקציית המוזיקה עצמה, לא לכל מי שמתחבר.
            if (controller.packageName != packageName) return defaultResult
            val sessionCommands = defaultResult.availableSessionCommands.buildUpon()
                .add(SessionCommand(CMD_SET_EQ_PRESET, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.accept(sessionCommands, defaultResult.availablePlayerCommands)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CMD_SET_EQ_PRESET && controller.packageName == packageName) {
                applyEqPreset(args.getInt(ARG_PRESET, EQ_PRESET_NORMAL).coerceIn(EQ_PRESET_NORMAL, EQ_PRESET_VOCAL))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    companion object {
        const val CMD_SET_EQ_PRESET = "com.future.music.SET_EQ_PRESET"
        const val ARG_PRESET = "preset"
        private const val MAX_BROKEN_IN_A_ROW = 10
        const val EQ_PRESET_NORMAL = 0
        const val EQ_PRESET_BASS = 1
        const val EQ_PRESET_TREBLE = 2
        const val EQ_PRESET_VOCAL = 3

        private val _currentEqPreset = MutableStateFlow(EQ_PRESET_NORMAL)
        /** הפריסט האמיתי הפעיל כרגע ב-Equalizer - ראו applyEqPreset. */
        val currentEqPreset: StateFlow<Int> = _currentEqPreset
    }
}

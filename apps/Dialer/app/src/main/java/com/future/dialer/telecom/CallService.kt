package com.future.dialer.telecom

import com.future.sharednav.i18n.tr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Intent
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.util.Log
import androidx.core.app.NotificationCompat
import com.future.dialer.MainActivity
import com.future.sharednav.systemui.SystemUiTarget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * שירות ה-InCallService האמיתי של המערכת - נקשר אליו ע"י Telecom Framework כשהאפליקציה
 * הזו מוגדרת כאפליקציית הטלפון המשלימה (ROLE_DIALER). כאן מגיעה כל שיחה אמיתית -
 * נכנסת או יוצאת - ולא רק כשמתקשרים דרך המסך שלנו.
 */
class CallService : InCallService() {

    // DL-05 (#8, בסיסי, לא נבדק במכשיר - אסור לבצע שיחות אמיתיות): עד כה כל שיחה חדשה דרסה את
    // הקודמת. עכשיו רשימת שיחות; שיחה שעוברת להמתנה כשיש עוד שיחה לא גוזלת את מקום הפעילה.
    private val calls = mutableListOf<Call>()

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_HOLDING && calls.size > 1) return
            _activeCall.value = call
            _callState.value = state
            onCallStateKnown(state)
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        call.registerCallback(callCallback)
        calls.add(call)
        _activeCall.value = call
        _callState.value = call.details.state
        instance = this
        onCallStateKnown(call.details.state)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        calls.remove(call)
        val remaining = calls.lastOrNull()
        if (remaining != null) {
            if (_activeCall.value == call) {
                // נשארה שיחה אחרת (בהמתנה או פעילה) - היא הופכת לפעילה, ומשחררים אותה מהמתנה
                _activeCall.value = remaining
                _callState.value = remaining.details.state
                if (remaining.details.state == Call.STATE_HOLDING) remaining.unhold()
            }
            // הניתוק של השיחה שהסתיימה ביטל את ההתראות - מחזירים אותן לשיחה שנשארה.
            _callState.value?.let(::onCallStateKnown)
            return
        }
        if (_activeCall.value == call) {
            _activeCall.value = null
            _callState.value = null
            lastCallEndedAt = System.currentTimeMillis()
            stopRecording()
        }
        val active = _activeCall.value
        if (active != null) {
            // נותקה שיחה אחרת (בהמתנה), והשיחה הפעילה נמשכת
            onCallStateKnown(active.details.state)
            return
        }
        notifyCallNoLongerRinging()
        cancelOngoingNotification()
    }

    /**
     * onCallAdded/onStateChanged הם המקום היחיד שבו יש בכלל הזדמנות להציג משהו למשתמש -
     * InCallService לא מקבל שום דבר "בחינם" מהמערכת: אף Activity לא נפתח אוטומטית ואף
     * מסך לא מתעורר. שיחה נכנסת שהמכשיר לא פתוח באפליקציית הטלפון עליו נשארת בלתי
     * נראית לגמרי בלי הקוד הזה.
     */
    private fun onCallStateKnown(state: Int) {
        when (state) {
            Call.STATE_RINGING -> notifyCallRinging()
            Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_HOLDING -> {
                notifyCallNoLongerRinging()
                showOngoingNotification(state)
            }
            else -> {
                notifyCallNoLongerRinging()
                cancelOngoingNotification()
            }
        }
    }

    /**
     * שם איש הקשר של השיחה, ואם אין - המספר. קודם ההתראה הציגה תמיד מספר.
     * השם נשאלה מספק אנשי הקשר פעם אחת לכל מספר ונשמר - בלי זה כל מעבר מצב של Telecom
     * הריץ שאילתה סינכרונית על ה-main thread.
     */
    private fun callerLabel(): String {
        val number = _activeCall.value?.details?.handle?.schemeSpecificPart
        if (number.isNullOrBlank()) return tr("מספר חסוי")
        if (number != labelCacheNumber) {
            labelCacheNumber = number
            labelCacheName = com.future.sharednav.contacts.ContactLookup.nameForNumber(this, number)
        }
        return labelCacheName ?: number
    }

    private var labelCacheNumber: String? = null
    private var labelCacheName: String? = null

    private fun callUiIntent(requestCode: Int): PendingIntent {
        val launchIntent = Intent(applicationContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(applicationContext, requestCode, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
        applicationContext, requestCode,
        Intent(action).setClass(applicationContext, CallActionReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * שיחה פעילה מחוץ לאפליקציה: התראה קבועה עם השם, "חזרה לשיחה" ו"נתק".
     * בלעדיה, מי שיצא ממסך השיחה לא ראה שיש שיחה ולא היה לו איך לחזור אליה.
     */
    private fun showOngoingNotification(state: Int) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(ONGOING_CHANNEL_ID, tr("שיחה פעילה"), NotificationManager.IMPORTANCE_LOW))
        }
        val title = when (state) {
            Call.STATE_HOLDING -> tr("שיחה בהמתנה")
            Call.STATE_ACTIVE -> tr("שיחה פעילה")
            else -> tr("מחייג…")
        }
        val builder = NotificationCompat.Builder(applicationContext, ONGOING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(title)
            .setContentText(callerLabel())
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(callUiIntent(1))
            .addAction(0, tr("חזרה לשיחה"), callUiIntent(1))
            .addAction(0, tr("נתק"), actionIntent(CallActionReceiver.ACTION_HANGUP_CALL, 3))
        if (state == Call.STATE_ACTIVE) {
            builder.setUsesChronometer(true).setWhen(_activeCall.value?.details?.connectTimeMillis?.takeIf { it > 0 } ?: System.currentTimeMillis())
        }
        runCatching { manager.notify(ONGOING_NOTIFICATION_ID, builder.build()) }
            .onFailure { Log.e(TAG, "failed to post ongoing-call notification", it) }
    }

    private fun cancelOngoingNotification() {
        applicationContext.getSystemService(NotificationManager::class.java)?.cancel(ONGOING_NOTIFICATION_ID)
    }

    /**
     * שיחה נכנסת מוצגת דרך fullScreenIntent בהתראת CATEGORY_CALL בערוץ IMPORTANCE_HIGH -
     * זו הדרך התקנית היחידה שגורמת למערכת להציג את המסך במלואו כשהמסך כבוי/נעול; כשהמשתמש
     * כבר פעיל באפליקציה אחרת, אותה התראה מוצגת כ-heads-up בלבד במקום לקפוץ ולתפוס את המסך.
     * startActivity ישיר (כפי שהיה כאן קודם) לא נותן את ההבחנה הזו - הוא תמיד "קופץ" קדימה.
     */
    private fun notifyCallRinging() {
        if (ringingNotified) return
        ringingNotified = true

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            // SINGLE_TOP: מסך החיוג שכבר פתוח עובר למסך השיחה, במקום שיהרס ויבנה מחדש.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            applicationContext, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CALL_CHANNEL_ID, tr("שיחות נכנסות"), NotificationManager.IMPORTANCE_HIGH)
            manager.createNotificationChannel(channel)
        }

        // מענה ודחייה ישירות מההתראה - כשהמסך לא עבר לאפליקציה (למשל כשהמערכת
        // חסמה את פתיחת המסך מהרקע), זו הדרך לענות בלי לחפש את האפליקציה.
        val notification = NotificationCompat.Builder(applicationContext, CALL_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(tr("שיחה נכנסת"))
            .setContentText(callerLabel())
            .addAction(0, tr("דחה"), actionIntent(CallActionReceiver.ACTION_REJECT_CALL, 4))
            .addAction(0, tr("ענה"), actionIntent(CallActionReceiver.ACTION_ANSWER_CALL, 5))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .build()
        try {
            manager.notify(CALL_NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.e(TAG, "failed to post ringing-call notification", e)
        }

        // ההתראה לבדה מוצגת כ-heads-up בלבד כשהמסך דלוק ולא נעול - ובמכשיר הזה
        // אין פס מערכת שמציג אותה, כך שהשיחה הייתה בלתי נראית. במכשיר מקשים
        // שיחה נכנסת חייבת לתפוס את המסך, ולכן פותחים את מסך השיחה ישירות.
        // InCallService קשור ע"י המערכת פטור מהגבלת הפעלת Activity מהרקע.
        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "failed to bring the call screen up", e)
        }
        // גיבוי: דרך ה-PendingIntent של ההתראה, שהמערכת מתייחסת אליו כפעולה של
        // האפליקציה עצמה - אם startActivity הישיר נחסם בשקט ברקע.
        try {
            fullScreenPendingIntent.send()
        } catch (e: Exception) {
            Log.w(TAG, "failed to send the call screen intent", e)
        }

        // FutureUI (מסך הנעילה המותאם-אישית) לא בהכרח מותקן בכל build - אם השידור
        // נכשל, שיחה עדיין תיענה, פשוט בלי לפנות אוטומטית את מסך הנעילה שלו.
        try {
            val intent = Intent("${SystemUiTarget.PACKAGE}.ACTION_CALL_RINGING").setPackage(SystemUiTarget.PACKAGE)
            applicationContext.sendBroadcast(intent)
        } catch (e: Exception) {
            Log.w(TAG, "failed to notify System UI of ringing call", e)
        }
    }

    private fun notifyCallNoLongerRinging() {
        if (!ringingNotified) return
        ringingNotified = false
        applicationContext.getSystemService(NotificationManager::class.java)?.cancel(CALL_NOTIFICATION_ID)
        // למרות השם, ACTION_CALL_ENDED פירושו "הצלצול נגמר" - נשלח גם כשעונים.
        // מי שצריך לדעת שהשיחה באמת הסתיימה בודק TelephonyManager.callState.
        try {
            val intent = Intent("${SystemUiTarget.PACKAGE}.ACTION_CALL_ENDED").setPackage(SystemUiTarget.PACKAGE)
            applicationContext.sendBroadcast(intent)
        } catch (e: Exception) {
            Log.w(TAG, "failed to notify System UI that ringing ended", e)
        }
    }

    // CallAudioState/setAudioRoute מוחלפות ב-CallEndpoint (API 34+), אבל minSdk כאן הוא 31
    // (אנדרואיד 12) - נשארים עם ה-API הישן והתואם לכל הגרסאות הנתמכות, בכוונה.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        _isMuted.value = audioState.isMuted
        _isSpeakerOn.value = audioState.route == CallAudioState.ROUTE_SPEAKER
    }

    override fun onDestroy() {
        if (instance == this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CallService"
        private const val RECORDINGS_FOLDER = "הקלטות שיחה"
        private const val CALL_CHANNEL_ID = "incoming_call"
        private const val CALL_NOTIFICATION_ID = 7001
        private const val ONGOING_CHANNEL_ID = "ongoing_call"
        private const val ONGOING_NOTIFICATION_ID = 7002
        private var instance: CallService? = null

        private val _activeCall = MutableStateFlow<Call?>(null)
        val activeCall: StateFlow<Call?> = _activeCall.asStateFlow()

        private val _callState = MutableStateFlow<Int?>(null)
        val callState: StateFlow<Int?> = _callState.asStateFlow()

        private val _isMuted = MutableStateFlow(false)
        val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

        private val _isSpeakerOn = MutableStateFlow(false)
        val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private var recorder: MediaRecorder? = null
        private var recordingUri: Uri? = null
        private var recordingResolver: android.content.ContentResolver? = null
        private var recordingPfd: ParcelFileDescriptor? = null
        private var recordingContext: android.content.Context? = null

        @Volatile
        private var ringingNotified = false

        /** מתי נגמרה השיחה האחרונה (System.currentTimeMillis) - MainActivity לא מחייג מיד אחריה. */
        @Volatile
        var lastCallEndedAt = 0L
            private set

        fun answer() {
            _activeCall.value?.answer(VideoProfile.STATE_AUDIO_ONLY)
        }

        fun reject() {
            _activeCall.value?.reject(false, null)
        }

        fun disconnect() {
            _activeCall.value?.disconnect()
            stopRecording()
        }

        /** המתנה - השיחה נשארת פתוחה, השמע נעצר בשני הצדדים (Call.hold/unhold). */
        fun setOnHold(hold: Boolean) {
            val call = _activeCall.value ?: return
            // יש שיחה אחרת בהמתנה: כפתור ההמתנה מחליף ביניהן (השיחה הנוכחית עוברת להמתנה אוטומטית)
            val other = instance?.calls?.firstOrNull { it !== call && it.details.state == Call.STATE_HOLDING }
            if (hold && other != null) {
                other.unhold()
                _activeCall.value = other
                _callState.value = other.details.state
                return
            }
            if (hold) call.hold() else call.unhold()
        }

        /** האם השיחה תומכת בהמתנה - לא כל רשת/שיחה מאפשרת. */
        fun canHold(): Boolean =
            _activeCall.value?.details?.can(Call.Details.CAPABILITY_HOLD) == true

        fun setMuted(muted: Boolean) {
            instance?.setMuted(muted)
        }

        @Suppress("DEPRECATION")
        fun setSpeaker(enabled: Boolean) {
            instance?.setAudioRoute(if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE)
        }

        /** שולח טון DTMF בודד לצד השני של השיחה (למשל תפריטי IVR). */
        fun playDtmfTone(digit: Char) {
            _activeCall.value?.playDtmfTone(digit)
        }

        fun stopDtmfTone() {
            _activeCall.value?.stopDtmfTone()
        }

        /**
         * מתחיל הקלטת שיחה. הקובץ נשמר ב-MediaStore, בתיקייה "הקלטות שיחה" תחת הקלטות
         * (Recordings) - כך הוא נראה בקבצים ובנגן, בלי הרשאת אחסון. איכות ההקלטה תלויה במקור השמע
         * שהמכשיר מאפשר עבורו - VOICE_CALL אינו זמין בכל המכשירים (מוגבל ע"י ה-OEM/אבטחה),
         * ולכן יש נפילה חזרה למקור המיקרופון הרגיל אם היצירה נכשלת.
         */
        fun startRecording(context: android.content.Context): Boolean {
            if (_isRecording.value) return true
            if (_activeCall.value == null) return false

            val resolver = context.contentResolver
            val name = "call_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.m4a"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Recordings/$RECORDINGS_FOLDER")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = runCatching {
                resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            }.getOrNull() ?: return false

            val audioSources = intArrayOf(MediaRecorder.AudioSource.VOICE_CALL, MediaRecorder.AudioSource.MIC)
            for (source in audioSources) {
                val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                var pfd: ParcelFileDescriptor? = null
                try {
                    pfd = resolver.openFileDescriptor(uri, "w") ?: throw IllegalStateException("no output")
                    mr.setAudioSource(source)
                    mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    mr.setOutputFile(pfd.fileDescriptor)
                    mr.prepare()
                    mr.start()
                    recorder = mr
                    recordingUri = uri
                    recordingResolver = resolver
                    recordingContext = context.applicationContext
                    recordingPfd = pfd
                    _isRecording.value = true
                    return true
                } catch (e: Exception) {
                    Log.w(TAG, "recording start failed for source=$source", e)
                    mr.release()
                    runCatching { pfd?.close() }
                }
            }
            runCatching { resolver.delete(uri, null, null) }
            return false
        }

        fun stopRecording() {
            if (!_isRecording.value) return
            var saved = false
            try {
                recorder?.stop()
                saved = true
            } catch (e: Exception) {
                // stop() זורק כשלא נקלט שמע (הקלטה של רגע) - הקובץ לא ניתן להשמעה.
                Log.w(TAG, "recording stop failed", e)
            } finally {
                recorder?.release()
                recorder = null
                runCatching { recordingPfd?.close() }
                recordingPfd = null
                // הקובץ נגלה לכל האפליקציות רק אחרי שהסיום נרשם (IS_PENDING=0).
                val uri = recordingUri
                val resolver = recordingResolver
                if (uri != null && resolver != null) {
                    runCatching {
                        if (saved) resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                        else resolver.delete(uri, null, null)
                    }
                }
                // ההקלטה נשמרה בתיקייה שהמשתמש לא מכיר - אומרים לו איפה למצוא אותה (DL-27)
                recordingContext?.let { appContext ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        val message = if (saved) "ההקלטה נשמרה בתיקייה: הקלטות/$RECORDINGS_FOLDER" else tr("ההקלטה נכשלה")
                        android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                recordingContext = null
                recordingUri = null
                recordingResolver = null
                _isRecording.value = false
            }
        }
    }
}
